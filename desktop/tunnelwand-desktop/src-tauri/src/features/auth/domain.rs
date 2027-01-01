use pasetors::claims::{Claims as PasetoClaims, ClaimsValidationRules};
use pasetors::keys::SymmetricKey;
use pasetors::token::{Local, UntrustedToken};
use pasetors::version4::{LocalToken, V4};
use rand::Rng;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::convert::TryFrom;
use std::time::{SystemTime, UNIX_EPOCH};
use tokio::sync::RwLock;

// =============================================================================
// Constants
// =============================================================================

/// Pairing code validity duration in seconds (5 minutes)
pub const PAIRING_CODE_TTL_SECONDS: u64 = 300;
/// Maximum storage duration for pairing codes (2x TTL for cleanup buffer)
const PAIRING_CODE_MAX_AGE_SECONDS: u64 = PAIRING_CODE_TTL_SECONDS * 2;
/// Maximum device name length
const MAX_DEVICE_NAME_LENGTH: usize = 100;
/// Maximum externally supplied device id length
const MAX_DEVICE_ID_LENGTH: usize = 128;
/// Maximum optional device metadata field length
const MAX_DEVICE_METADATA_LENGTH: usize = 100;

// =============================================================================
// PASETO access tokens
// =============================================================================

#[derive(Debug, Serialize, Deserialize, Clone)]
pub struct Claims {
    pub sub: String, // device_id
    pub device_name: String,
    /// Pairing session the token belongs to; a new pairing replaces it.
    pub sid: Option<String>,
}

/// Ids the server uses for itself. A phone may never pair under one.
const RESERVED_DEVICE_IDS: [&str; 4] = ["desktop", "host", "system", "server"];

pub fn create_access_token(
    key_bytes: &[u8],
    device_id: &str,
    device_name: &str,
    expiry_hours: u32,
) -> Result<(String, i64), String> {
    create_session_token(key_bytes, device_id, device_name, None, expiry_hours)
}

pub fn create_session_token(
    key_bytes: &[u8],
    device_id: &str,
    device_name: &str,
    session_id: Option<&str>,
    expiry_hours: u32,
) -> Result<(String, i64), String> {
    let expires_in_secs = (expiry_hours as i64) * 3600;
    let key = SymmetricKey::<V4>::from(key_bytes).map_err(|e| e.to_string())?;
    let duration = core::time::Duration::from_secs(expires_in_secs as u64);

    let mut claims = PasetoClaims::new_expires_in(&duration).map_err(|e| e.to_string())?;
    claims.subject(device_id).map_err(|e| e.to_string())?;
    claims
        .add_additional("device_name", device_name)
        .map_err(|e| e.to_string())?;
    if let Some(session_id) = session_id {
        claims
            .add_additional("sid", session_id)
            .map_err(|e| e.to_string())?;
    }

    let payload = claims.to_string().map_err(|e| e.to_string())?;
    let token =
        LocalToken::encrypt(&key, payload.as_bytes(), None, None).map_err(|e| e.to_string())?;

    Ok((token, expires_in_secs))
}

pub fn validate_access_token(key_bytes: &[u8], token: &str) -> Result<Claims, String> {
    let key = SymmetricKey::<V4>::from(key_bytes).map_err(|e| e.to_string())?;
    let untrusted = UntrustedToken::<Local, V4>::try_from(token).map_err(|e| e.to_string())?;
    let trusted = LocalToken::decrypt(&key, &untrusted, None, None).map_err(|e| e.to_string())?;
    let claims =
        PasetoClaims::from_bytes(trusted.payload().as_bytes()).map_err(|e| e.to_string())?;
    ClaimsValidationRules::new()
        .validate_claims(&claims)
        .map_err(|e| e.to_string())?;

    let sub = claims
        .get_claim("sub")
        .and_then(|value| value.as_str())
        .ok_or_else(|| "Missing token subject".to_string())?
        .to_string();
    let device_name = claims
        .get_claim("device_name")
        .and_then(|value| value.as_str())
        .unwrap_or("Android Device")
        .to_string();

    let sid = claims
        .get_claim("sid")
        .and_then(|value| value.as_str())
        .map(str::to_string);

    Ok(Claims {
        sub,
        device_name,
        sid,
    })
}

// =============================================================================
// Device Name Sanitization
// =============================================================================

/// Sanitize device name to prevent injection and ensure reasonable length
pub fn sanitize_device_name(name: Option<String>) -> String {
    let name = name.unwrap_or_else(|| "Android Device".to_string());

    // Truncate to max length
    let name = if name.len() > MAX_DEVICE_NAME_LENGTH {
        name.chars().take(MAX_DEVICE_NAME_LENGTH).collect()
    } else {
        name
    };

    // Remove control characters and normalize whitespace
    let sanitized: String = name
        .chars()
        .filter(|c| !c.is_control())
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");

    if sanitized.is_empty() {
        "Android Device".to_string()
    } else {
        sanitized
    }
}

/// Sanitize an externally supplied device id. Android sends its app-scoped
/// Settings.Secure.ANDROID_ID here; older clients can omit it and get a UUID.
pub fn sanitize_device_id(device_id: Option<String>) -> Option<String> {
    let value = device_id?;
    let sanitized: String = value
        .trim()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.' | ':'))
        .take(MAX_DEVICE_ID_LENGTH)
        .collect();

    let reserved = RESERVED_DEVICE_IDS
        .iter()
        .any(|id| sanitized.eq_ignore_ascii_case(id));
    if sanitized.is_empty() || reserved {
        None
    } else {
        Some(sanitized)
    }
}

pub fn sanitize_device_metadata(value: Option<String>) -> Option<String> {
    let value = value?;
    let sanitized: String = value
        .chars()
        .filter(|c| !c.is_control())
        .collect::<String>()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .chars()
        .take(MAX_DEVICE_METADATA_LENGTH)
        .collect();

    if sanitized.is_empty() {
        None
    } else {
        Some(sanitized)
    }
}

// =============================================================================
// Pairing Code Store
// =============================================================================

struct PairingCodeEntry {
    created_at: u64,
    used: bool,
}

pub struct PairingCodeStore {
    codes: RwLock<HashMap<String, PairingCodeEntry>>,
}

impl PairingCodeStore {
    pub fn new() -> Self {
        Self {
            codes: RwLock::new(HashMap::new()),
        }
    }

    /// Prune stale entries (used or expired)
    fn prune_stale(codes: &mut HashMap<String, PairingCodeEntry>) {
        let now = unix_now();
        codes.retain(|_, v| {
            let age = now.saturating_sub(v.created_at);
            !v.used && age < PAIRING_CODE_MAX_AGE_SECONDS
        });
    }

    /// Generate a new one-time pairing code and register it.
    pub async fn generate(&self) -> String {
        let code = random_code();
        let now = unix_now();

        let mut codes = self.codes.write().await;
        // A new code withdraws the one shown before.
        codes.clear();
        codes.insert(
            code.clone(),
            PairingCodeEntry {
                created_at: now,
                used: false,
            },
        );
        code
    }

    /// Withdraw every outstanding code.
    pub async fn clear(&self) {
        self.codes.write().await.clear();
    }

    /// Check if a code exists and is valid (without consuming it)
    pub async fn is_valid(&self, code: &str) -> bool {
        let now = unix_now();
        let mut codes = self.codes.write().await;
        Self::prune_stale(&mut codes);

        if let Some(entry) = codes.get(code) {
            let age = now.saturating_sub(entry.created_at);
            !entry.used && age <= PAIRING_CODE_TTL_SECONDS
        } else {
            false
        }
    }

    /// Validate a code and atomically mark it as used.
    /// Returns true only once per valid code.
    pub async fn validate_and_consume(&self, code: &str) -> bool {
        let now = unix_now();
        let mut codes = self.codes.write().await;
        Self::prune_stale(&mut codes);

        if let Some(entry) = codes.get_mut(code) {
            let age = now.saturating_sub(entry.created_at);
            if !entry.used && age <= PAIRING_CODE_TTL_SECONDS {
                entry.used = true;
                return true;
            }
        }
        false
    }

    /// Get the number of active (unused, unexpired) codes
    pub async fn active_code_count(&self) -> usize {
        let mut codes = self.codes.write().await;
        Self::prune_stale(&mut codes);
        codes.len()
    }
}

/// Generate a cryptographically random 64-char hex refresh token
pub fn generate_refresh_token() -> String {
    let mut rng = rand::rngs::OsRng;
    let bytes: Vec<u8> = (0..32).map(|_| rng.gen::<u8>()).collect();
    bytes.iter().map(|b| format!("{:02x}", b)).collect()
}

fn random_code() -> String {
    let mut rng = rand::rngs::OsRng;
    let chars: Vec<char> = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".chars().collect();
    let part1: String = (0..4)
        .map(|_| chars[rng.gen_range(0..chars.len())])
        .collect();
    let part2: String = (0..4)
        .map(|_| chars[rng.gen_range(0..chars.len())])
        .collect();
    format!("{}-{}", part1, part2)
}

pub fn unix_now() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}
