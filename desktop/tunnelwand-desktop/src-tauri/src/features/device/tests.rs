use super::domain::*;

#[test]
fn test_paired_device_creation() {
    let device = PairedDevice {
        id: 1,
        device_id: "uuid-123".to_string(),
        device_name: "My Phone".to_string(),
        ip_address: Some("192.168.1.50".to_string()),
        manufacturer: Some("Google".to_string()),
        model: Some("Pixel 8".to_string()),
        android_version: Some("15".to_string()),
        sdk_int: Some(35),
        paired_at: "2024-01-01 12:00:00".to_string(),
        last_seen_at: "2024-01-01 12:30:00".to_string(),
        is_revoked: false,
        can_recover: false,
    };
    assert_eq!(device.device_name, "My Phone");
    assert!(!device.is_revoked);
    assert_eq!(device.ip_address, Some("192.168.1.50".to_string()));
}

#[test]
fn test_paired_device_serialization() {
    let device = PairedDevice {
        id: 1,
        device_id: "uuid-456".to_string(),
        device_name: "Tablet".to_string(),
        ip_address: None,
        manufacturer: None,
        model: Some("Galaxy Tab".to_string()),
        android_version: Some("14".to_string()),
        sdk_int: Some(34),
        paired_at: "2024-06-15 09:00:00".to_string(),
        last_seen_at: "2024-06-15 09:00:00".to_string(),
        is_revoked: true,
        can_recover: false,
    };
    let json = serde_json::to_string(&device).unwrap();
    assert!(json.contains("\"device_name\":\"Tablet\""));
    assert!(json.contains("\"model\":\"Galaxy Tab\""));
    assert!(json.contains("\"is_revoked\":true"));
    assert!(json.contains("\"ip_address\":null"));
}

#[test]
fn test_paired_device_clone() {
    let device = PairedDevice {
        id: 1,
        device_id: "uuid-789".to_string(),
        device_name: "Phone".to_string(),
        ip_address: Some("10.0.0.1".to_string()),
        manufacturer: Some("OnePlus".to_string()),
        model: Some("CPH".to_string()),
        android_version: Some("13".to_string()),
        sdk_int: Some(33),
        paired_at: "2024-01-01 00:00:00".to_string(),
        last_seen_at: "2024-01-01 00:00:00".to_string(),
        is_revoked: false,
        can_recover: false,
    };
    let cloned = device.clone();
    assert_eq!(cloned.device_id, device.device_id);
    assert_eq!(cloned.device_name, device.device_name);
}
