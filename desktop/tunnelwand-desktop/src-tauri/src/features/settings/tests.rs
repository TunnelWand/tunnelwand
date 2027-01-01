use super::domain::*;

// =============================================================================
// Domain Tests
// =============================================================================

#[test]
fn test_settings_default() {
    let settings = Settings::default();
    assert_eq!(settings.server_name, "TunnelWand Server");
    assert_eq!(settings.server_port, 3030);
    assert!(settings.video_folders.is_empty());
    assert!(settings.auto_start_server);
    assert_eq!(settings.access_token_expiry_hours, 24);
    assert!(!settings.totp_enabled);
    assert!(settings.dark_mode);
}

#[test]
fn test_settings_serialize_deserialize() {
    let settings = Settings {
        server_name: "My Server".into(),
        server_port: 8080,
        video_folders: vec!["/home/user/Videos".into()],
        auto_start_server: false,
        access_token_expiry_hours: 48,
        totp_enabled: true,
        pin_failures: 0,
        dark_mode: false,
        desktop_password_hash: Some("hash".into()),
        desktop_recovery_key_hash: Some("recovery".into()),
        desktop_profile_name: Some("Alex".into()),
        unreadable: false,
    };

    let json = serde_json::to_string(&settings).unwrap();
    let deserialized: Settings = serde_json::from_str(&json).unwrap();

    assert_eq!(deserialized.server_name, "My Server");
    assert_eq!(deserialized.server_port, 8080);
    assert_eq!(deserialized.video_folders, vec!["/home/user/Videos"]);
    assert!(!deserialized.auto_start_server);
    assert_eq!(deserialized.access_token_expiry_hours, 48);
    assert!(deserialized.totp_enabled);
    assert!(!deserialized.dark_mode);
    assert_eq!(deserialized.desktop_password_hash, Some("hash".into()));
    assert_eq!(deserialized.desktop_recovery_key_hash, Some("recovery".into()));
    assert_eq!(deserialized.desktop_profile_name, Some("Alex".into()));
}

#[test]
fn test_settings_save_and_load() {
    let dir = tempfile::tempdir().unwrap();
    let config_path = dir.path().join("settings.json");

    let settings = Settings {
        server_name: "Test Server".into(),
        server_port: 9090,
        ..Settings::default()
    };

    // Save to temp file
    let json = serde_json::to_string_pretty(&settings).unwrap();
    std::fs::write(&config_path, &json).unwrap();

    // Load back
    let loaded: Settings =
        serde_json::from_str(&std::fs::read_to_string(&config_path).unwrap()).unwrap();
    assert_eq!(loaded.server_name, "Test Server");
    assert_eq!(loaded.server_port, 9090);
}

#[test]
fn test_port_check_result() {
    let result = PortCheckResult {
        available: true,
        port: 3030,
        message: "Port 3030 is available".into(),
    };
    assert!(result.available);
    assert_eq!(result.port, 3030);
}

#[test]
fn test_settings_partial_json_falls_back() {
    // If JSON is missing fields, deserialization should fail gracefully
    let partial_json = r#"{"server_name": "Partial"}"#;
    let result: Result<Settings, _> = serde_json::from_str(partial_json);
    // serde will error on missing required fields
    assert!(result.is_err());
}
