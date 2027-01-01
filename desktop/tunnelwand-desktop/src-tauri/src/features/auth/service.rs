use crate::features::auth::domain::{
    create_session_token, generate_refresh_token, sanitize_device_id, sanitize_device_metadata,
    sanitize_device_name, PairingCodeStore,
};
use crate::shared::database::Database;
use crate::shared::network::get_local_ip;
use crate::shared::qr::generate_qr_base64;

/// Generate a QR code for pairing with the mobile app.
///
/// `cert_fingerprint_sha256` is the lowercase hex SHA-256 of the server's
/// self-signed certificate. It rides in the QR because **the QR is the
/// out-of-band channel that bootstraps trust**: there is no CA to validate the
/// certificate against, so the phone pins exactly this fingerprint and refuses
/// anything else for the life of the pairing. Someone who can read the screen
/// is already trusted; everything after that is checked against what they
/// scanned.
pub async fn generate_pairing_qr(
    pairing_codes: &PairingCodeStore,
    port: u16,
    cert_fingerprint_sha256: &str,
) -> Result<serde_json::Value, String> {
    let ip = get_local_ip();
    let code = pairing_codes.generate().await;

    let payload = serde_json::json!({
        "host": ip,
        "port": port,
        "name": "TunnelWand",
        "pairing_code": code,
        // Explicit so an older client that ignores `cert_sha256` at least does
        // not silently dial plaintext and appear to work.
        "scheme": "https",
        "cert_sha256": cert_fingerprint_sha256,
    });

    let qr_base64 = generate_qr_base64(&payload.to_string())?;

    Ok(serde_json::json!({
        "qr_base64": qr_base64,
        "pairing_code": code,
        "server_url": format!("{}:{}", ip, port),
        "scheme": "https",
        "cert_sha256": cert_fingerprint_sha256,
    }))
}

/// Execute the device pairing flow: validate code, create PASETO access token, persist device.
pub async fn pair_device(
    pairing_codes: &PairingCodeStore,
    db: &Database,
    paseto_key: &[u8],
    pairing_code: &str,
    requested_device_id: Option<String>,
    device_secret: Option<String>,
    device_name: Option<String>,
    manufacturer: Option<String>,
    model: Option<String>,
    android_version: Option<String>,
    sdk_int: Option<i64>,
    ip_address: &str,
    expiry_hours: u32,
) -> Result<(String, String, String, i64), String> {
    // Validate and consume the pairing code atomically
    let valid = pairing_codes.validate_and_consume(pairing_code).await;
    if !valid {
        return Err("Invalid or expired pairing code".to_string());
    }

    let device_secret = device_secret.filter(|s| (16..=128).contains(&s.len()));
    // A pairing code proves the owner let *a* phone in, not which phone it is.
    // Reusing an existing id needs the secret that install registered with it.
    let mut device_id = sanitize_device_id(requested_device_id);
    if let Some(id) = &device_id {
        let claimable = db
            .may_claim_device_id(id, device_secret.as_deref())
            .await
            .map_err(|e| format!("Failed to check device identity: {}", e))?;
        if !claimable {
            device_id = None;
        }
    }
    let device_id = device_id.unwrap_or_else(|| uuid::Uuid::new_v4().to_string());
    let device_name = db
        .unique_device_name(&sanitize_device_name(device_name), &device_id)
        .await
        .map_err(|e| format!("Failed to check device name: {}", e))?;
    let manufacturer = sanitize_device_metadata(manufacturer);
    let model = sanitize_device_metadata(model);
    let android_version = sanitize_device_metadata(android_version);

    let session_id = uuid::Uuid::new_v4().to_string();
    let (token, expires_in) = create_session_token(
        paseto_key,
        &device_id,
        &device_name,
        Some(&session_id),
        expiry_hours,
    )?;

    // Generate refresh token
    let refresh_token = generate_refresh_token();

    // Persist paired device and refresh token to DB
    db.insert_paired_device(
        &device_id,
        &device_name,
        Some(ip_address),
        manufacturer.as_deref(),
        model.as_deref(),
        android_version.as_deref(),
        sdk_int,
    )
    .await
    .map_err(|e| format!("Failed to persist paired device: {}", e))?;

    db.begin_pairing_session(&device_id, device_secret.as_deref(), &session_id)
        .await
        .map_err(|e| format!("Failed to start pairing session: {}", e))?;

    db.insert_refresh_token(&refresh_token, &device_id, &device_name)
        .await
        .map_err(|e| format!("Failed to store refresh token: {}", e))?;

    tracing::info!(
        "Device paired: {} ({}) from IP: {}",
        device_name,
        device_id,
        ip_address
    );

    Ok((device_id, token, refresh_token, expires_in))
}
