use super::service;
use sqlx::SqlitePool;

async fn test_pool() -> SqlitePool {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");
    sqlx::query(
        "CREATE TABLE paired_devices (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            device_id TEXT NOT NULL UNIQUE,
            device_name TEXT NOT NULL,
            last_seen_at TEXT NOT NULL DEFAULT (datetime('now')),
            is_revoked INTEGER NOT NULL DEFAULT 0
        )",
    )
    .execute(&pool)
    .await
    .expect("create paired_devices table");
    sqlx::query(
        "CREATE TABLE chat_messages (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            device_id TEXT NOT NULL,
            device_name TEXT NOT NULL,
            direction TEXT NOT NULL DEFAULT 'outbound',
            content TEXT NOT NULL,
            file_name TEXT,
            file_size INTEGER,
            created_at TEXT NOT NULL DEFAULT (datetime('now'))
        )",
    )
    .execute(&pool)
    .await
    .expect("create chat_messages table");
    pool
}

async fn insert_device(pool: &SqlitePool, id: &str, name: &str, last_seen_at: &str, revoked: bool) {
    sqlx::query(
        "INSERT INTO paired_devices (device_id, device_name, last_seen_at, is_revoked)
         VALUES (?, ?, ?, ?)",
    )
    .bind(id)
    .bind(name)
    .bind(last_seen_at)
    .bind(revoked)
    .execute(pool)
    .await
    .expect("insert device");
}

async fn insert_message(
    pool: &SqlitePool,
    device_id: &str,
    direction: &str,
    content: &str,
    created_at: &str,
) {
    sqlx::query(
        "INSERT INTO chat_messages (device_id, device_name, direction, content, created_at)
         VALUES (?, 'Phone', ?, ?, ?)",
    )
    .bind(device_id)
    .bind(direction)
    .bind(content)
    .bind(created_at)
    .execute(pool)
    .await
    .expect("insert message");
}

#[tokio::test]
async fn list_devices_returns_empty_when_no_devices() {
    let pool = test_pool().await;

    let devices = service::list_chat_devices(&pool).await.unwrap();

    assert!(devices.is_empty());
}

#[tokio::test]
async fn list_devices_excludes_revoked_and_includes_last_message_and_unread_count() {
    let pool = test_pool().await;
    insert_device(&pool, "phone-1", "Phone", "datetime('now')", false).await;
    insert_device(&pool, "phone-2", "Revoked", "datetime('now')", true).await;
    insert_message(&pool, "phone-1", "outbound", "older", "2026-05-17T00:00:00Z").await;
    insert_message(&pool, "phone-1", "inbound", "latest", "2026-05-17T01:00:00Z").await;

    let devices = service::list_chat_devices(&pool).await.unwrap();

    assert_eq!(devices.len(), 1);
    assert_eq!(devices[0].device_id, "phone-1");
    assert_eq!(devices[0].last_message.as_deref(), Some("latest"));
    assert_eq!(devices[0].unread_count, 1);
}

#[tokio::test]
async fn get_chat_messages_orders_by_created_at_and_respects_limit() {
    let pool = test_pool().await;
    insert_message(&pool, "phone-1", "inbound", "first", "2026-05-17T00:00:00Z").await;
    insert_message(&pool, "phone-1", "outbound", "second", "2026-05-17T01:00:00Z").await;
    insert_message(&pool, "phone-1", "inbound", "third", "2026-05-17T02:00:00Z").await;

    let messages = service::get_chat_messages(&pool, "phone-1", Some(2))
        .await
        .unwrap();

    assert_eq!(messages.len(), 2);
    assert_eq!(messages[0].content, "second");
    assert_eq!(messages[1].content, "third");
}

#[tokio::test]
async fn get_chat_messages_for_unknown_device_returns_empty() {
    let pool = test_pool().await;

    let messages = service::get_chat_messages(&pool, "missing", None)
        .await
        .unwrap();

    assert!(messages.is_empty());
}

#[tokio::test]
async fn send_chat_message_inserts_outbound_message() {
    let pool = test_pool().await;

    let message = service::send_chat_message(
        &pool,
        "phone-1",
        "Phone",
        "hello",
        service::ChatDirection::Outbound,
    )
    .await
    .unwrap();

    assert_eq!(message.device_id, "phone-1");
    assert_eq!(message.device_name, "Phone");
    assert_eq!(message.direction, "outbound");
    assert_eq!(message.content, "hello");
    assert!(message.id > 0);
}

/// A message posted over the HTTP API is recorded as coming *from* the phone.
/// If this ever flipped back to a caller-supplied direction, a paired device
/// could forge messages attributed to the desktop.
#[tokio::test]
async fn send_chat_message_records_inbound_direction_for_device_senders() {
    let pool = test_pool().await;

    let message = service::send_chat_message(
        &pool,
        "phone-1",
        "Phone",
        "from the phone",
        service::ChatDirection::Inbound,
    )
    .await
    .unwrap();

    assert_eq!(message.direction, "inbound");
    assert_eq!(message.device_id, "phone-1");
}

#[tokio::test]
async fn send_chat_message_returns_error_when_schema_is_missing() {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");

    let result = service::send_chat_message(
        &pool,
        "phone-1",
        "Phone",
        "hello",
        service::ChatDirection::Outbound,
    )
    .await;

    assert!(result.is_err());
}

#[tokio::test]
async fn a_long_thread_returns_its_newest_messages_oldest_first() {
    let pool = test_pool().await;
    // All within one second, as a burst of messages is.
    for n in 0..60 {
        insert_message(&pool, "d1", "inbound", &format!("m{n}"), "2026-01-01 10:00:00").await;
    }

    let page = service::get_chat_messages(&pool, "d1", None).await.unwrap();

    assert_eq!(page.len(), 50);
    assert_eq!(page.first().unwrap().content, "m10");
    assert_eq!(page.last().unwrap().content, "m59");
}
