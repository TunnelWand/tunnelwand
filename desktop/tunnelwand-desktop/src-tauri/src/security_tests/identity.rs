//! Who a phone is: pairing, device ids, revocation.

use super::harness::TestServer;

const SECRET_A: &str = "secret-of-phone-a-0001";
const SECRET_B: &str = "secret-of-phone-b-0002";

/// F2: the desktop's own id gives host rights in Watch Together.
#[tokio::test]
async fn a_phone_cannot_pair_as_the_desktop() {
    let server = TestServer::start().await;
    for id in ["desktop", "Desktop", " DESKTOP ", "desk top"] {
        let phone = server.pair(id, SECRET_A).await;
        assert!(!phone.device_id.eq_ignore_ascii_case("desktop"), "{id:?}");
    }
}

/// F13, F18, F20: a pairing code alone must not claim another phone's id.
#[tokio::test]
async fn pairing_with_another_phones_id_gives_a_new_identity() {
    let server = TestServer::start().await;
    let victim = server.pair("victim", SECRET_A).await;

    let thief = server.pair("victim", SECRET_B).await;
    assert_ne!(thief.device_id, victim.device_id);

    let no_secret: serde_json::Value = server
        .try_pair(serde_json::json!({ "device_id": "victim" }))
        .await
        .json()
        .await
        .unwrap();
    assert_ne!(no_secret["device_id"], "victim");

    // The victim is undisturbed.
    assert_eq!(server.status_of_get("/api/v1/videos", &victim.token).await, 200);
}

/// F16, F86: revoking and pairing again must not revive old tokens.
#[tokio::test]
async fn repairing_ends_every_earlier_token() {
    let server = TestServer::start().await;
    let first = server.pair("phone", SECRET_A).await;
    server
        .state
        .database
        .read()
        .await
        .as_ref()
        .unwrap()
        .revoke_device("phone")
        .await
        .unwrap();
    assert_eq!(server.status_of_get("/api/v1/videos", &first.token).await, 401);

    let second = server.pair("phone", SECRET_A).await;
    assert_eq!(second.device_id, "phone", "the same install keeps its id");
    assert_eq!(server.status_of_get("/api/v1/videos", &second.token).await, 200);
    assert_eq!(server.status_of_get("/api/v1/videos", &first.token).await, 401);
    assert_eq!(server.refresh_status(&first.refresh_token).await, 401);
    assert_eq!(server.refresh_status(&second.refresh_token).await, 200);

    // Pairing again without a revoke also ends the earlier session.
    server.pair("phone", SECRET_A).await;
    assert_eq!(server.status_of_get("/api/v1/videos", &second.token).await, 401);
}

/// F103, F104: two devices must not be indistinguishable to the owner.
#[tokio::test]
async fn device_names_stay_unique() {
    let server = TestServer::start().await;
    server.pair("Alice", SECRET_A).await;
    let other = server.pair("other", SECRET_B).await;

    for wanted in ["Alice", "alice", "Desktop"] {
        let body: serde_json::Value = server
            .client
            .post(format!("{}/api/v1/auth/device-name", server.base))
            .bearer_auth(&other.token)
            .json(&serde_json::json!({ "device_name": wanted }))
            .send()
            .await
            .unwrap()
            .json()
            .await
            .unwrap();
        let name = body["device_name"].as_str().unwrap();
        assert!(!name.eq_ignore_ascii_case("alice"), "{name}");
        assert!(!name.eq_ignore_ascii_case("desktop"), "{name}");
    }
}

/// F108: a name must not be able to forge log lines.
#[tokio::test]
async fn device_names_lose_control_characters() {
    let server = TestServer::start().await;
    let phone = server.pair("phone", SECRET_A).await;
    let body: serde_json::Value = server
        .client
        .post(format!("{}/api/v1/auth/device-name", server.base))
        .bearer_auth(&phone.token)
        .json(&serde_json::json!({ "device_name": "a\nWARN forged\rline" }))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert!(!body["device_name"].as_str().unwrap().chars().any(char::is_control));
}

/// F49: a guest does not get other phones' network addresses.
#[tokio::test]
async fn linked_devices_hide_other_addresses() {
    let server = TestServer::start().await;
    server.pair("first", SECRET_A).await;
    let second = server.pair("second", SECRET_B).await;
    let devices: Vec<serde_json::Value> = server
        .client
        .get(format!("{}/api/v1/syncplay/devices", server.base))
        .bearer_auth(&second.token)
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    for device in devices {
        assert_eq!(
            device["ip_address"].is_null(),
            device["device_id"] != second.device_id.as_str()
        );
    }
}

/// F36: only a device the owner chose may approve a PIN reset.
#[tokio::test]
async fn pin_reset_approval_needs_the_owners_permission() {
    let server = TestServer::start().await;
    let phone = server.pair("phone", SECRET_A).await;
    server
        .state
        .desktop_recovery_challenges
        .write()
        .await
        .push(crate::features::settings::domain::DesktopRecoveryChallenge {
            id: "c1".into(),
            code: "123456".into(),
            expires_at: chrono::Utc::now().timestamp() + 60,
            approved_by_device_id: None,
            approved_by_device_name: None,
            consumed: false,
        });
    let approve = || {
        server
            .client
            .post(format!("{}/api/v1/recovery/approve", server.base))
            .bearer_auth(&phone.token)
            .json(&serde_json::json!({ "challenge_id": "c1" }))
            .send()
    };
    assert_eq!(approve().await.unwrap().status(), 403);

    server
        .state
        .database
        .read()
        .await
        .as_ref()
        .unwrap()
        .set_can_recover("phone", true)
        .await
        .unwrap();
    assert_eq!(approve().await.unwrap().status(), 200);

    // Someone else pairing later does not inherit it.
    let other = server.pair("other", SECRET_B).await;
    assert!(!server
        .state
        .database
        .read()
        .await
        .as_ref()
        .unwrap()
        .can_recover(&other.device_id)
        .await
        .unwrap());
}

/// F62: a new code, or stopping the server, withdraws earlier codes.
#[tokio::test]
async fn old_pairing_codes_stop_working() {
    let server = TestServer::start().await;
    let codes = &server.state.pairing_codes;
    let first = codes.generate().await;
    let second = codes.generate().await;
    assert!(!codes.is_valid(&first).await);
    assert!(codes.is_valid(&second).await);
    crate::features::server::service::stop_server(&server.state)
        .await
        .unwrap();
    assert!(!codes.is_valid(&second).await);
}

/// F4, F80, F84, F85: the public health check reveals nothing.
#[tokio::test]
async fn health_is_liveness_only() {
    let server = TestServer::start().await;
    let body: serde_json::Value = server
        .client
        .get(format!("{}/health", server.base))
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert_eq!(body, serde_json::json!({ "status": "healthy", "app": "TunnelWand" }));
}
