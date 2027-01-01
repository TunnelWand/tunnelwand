use super::domain::Notification;
use super::service;
use tokio::sync::RwLock;

fn make_store() -> RwLock<Vec<Notification>> {
    RwLock::new(Vec::new())
}

#[tokio::test]
async fn list_returns_empty_when_no_notifications() {
    let store = make_store();
    let items = service::list_notifications(&store).await;
    assert!(items.is_empty());
}

#[tokio::test]
async fn add_then_list_returns_unread_entry() {
    let store = make_store();
    service::add_notification(
        &store,
        "info".to_string(),
        "Hello".to_string(),
        "World".to_string(),
    )
    .await;

    let items = service::list_notifications(&store).await;
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].title, "Hello");
    assert_eq!(items[0].body, "World");
    assert_eq!(items[0].icon_type, "info");
    assert!(!items[0].read);
    assert!(!items[0].id.is_empty());
}

#[tokio::test]
async fn mark_all_read_flips_read_flag() {
    let store = make_store();
    for i in 0..3 {
        service::add_notification(
            &store,
            "info".to_string(),
            format!("t{}", i),
            "b".to_string(),
        )
        .await;
    }
    service::mark_all_read(&store).await;
    let items = service::list_notifications(&store).await;
    assert_eq!(items.len(), 3);
    assert!(items.iter().all(|n| n.read));
}

#[tokio::test]
async fn clear_removes_all_entries() {
    let store = make_store();
    for i in 0..2 {
        service::add_notification(
            &store,
            "info".to_string(),
            format!("t{}", i),
            "b".to_string(),
        )
        .await;
    }
    assert_eq!(service::list_notifications(&store).await.len(), 2);
    service::clear_notifications(&store).await;
    assert!(service::list_notifications(&store).await.is_empty());
}

#[tokio::test]
async fn capacity_caps_at_100_oldest_first_dropped() {
    let store = make_store();
    for i in 0..105 {
        service::add_notification(
            &store,
            "info".to_string(),
            format!("t{}", i),
            "b".to_string(),
        )
        .await;
    }
    let items = service::list_notifications(&store).await;
    // The current implementation truncates from the front after each insert past 100,
    // so we keep at most 100 entries with the most recent retained.
    assert!(items.len() <= 100);
    assert_eq!(items.last().unwrap().title, "t104");
}

#[tokio::test]
async fn a_phone_reading_or_clearing_changes_only_its_own_list() {
    let store = make_store();
    service::add_notification(&store, "info".into(), "t".into(), "b".into()).await;

    service::mark_all_read_for(&store, "phone-a").await;
    assert!(service::list_for_device(&store, "phone-a").await[0].read);
    assert!(!service::list_for_device(&store, "phone-b").await[0].read);

    service::hide_all_from(&store, "phone-a").await;
    assert!(service::list_for_device(&store, "phone-a").await.is_empty());
    assert_eq!(service::list_for_device(&store, "phone-b").await.len(), 1);
    let desktop = service::list_notifications(&store).await;
    assert_eq!(desktop.len(), 1);
    assert!(!desktop[0].read);
}
