use crate::features::chat::domain::{ChatDevice, ChatMessage};
use sqlx::SqlitePool;

/// Most messages one request loads.
pub const MAX_CHAT_PAGE: usize = 500;

pub async fn list_chat_devices(pool: &SqlitePool) -> Result<Vec<ChatDevice>, String> {
    let rows: Vec<(String, String, Option<String>, i64, bool)> = sqlx::query_as(
        "SELECT pd.device_id, pd.device_name, \
         (SELECT content FROM chat_messages WHERE device_id = pd.device_id ORDER BY created_at DESC, id DESC LIMIT 1) as last_msg, \
         (SELECT COUNT(*) FROM chat_messages WHERE device_id = pd.device_id AND direction = 'inbound') as unread, \
         CASE WHEN (julianday('now') - julianday(pd.last_seen_at)) * 24 * 60 < 5 THEN 1 ELSE 0 END as is_online \
         FROM paired_devices pd WHERE pd.is_revoked = 0"
    ).fetch_all(pool).await.map_err(|e| e.to_string())?;
    Ok(rows
        .into_iter()
        .map(
            |(device_id, device_name, last_message, unread_count, is_online)| ChatDevice {
                device_id,
                device_name,
                last_message,
                unread_count,
                is_online,
            },
        )
        .collect())
}

pub async fn get_chat_messages(
    pool: &SqlitePool,
    device_id: &str,
    limit: Option<usize>,
) -> Result<Vec<ChatMessage>, String> {
    let limit = limit.unwrap_or(50).min(MAX_CHAT_PAGE) as i64;
    let rows: Vec<(
        i64,
        String,
        String,
        String,
        String,
        Option<String>,
        Option<i64>,
        String,
    )> = sqlx::query_as(
        // The newest `limit` messages, returned oldest first for display.
        // `id` orders messages sent within the same second.
        "SELECT * FROM (\
             SELECT id, device_id, device_name, direction, content, file_name, file_size, created_at \
             FROM chat_messages WHERE device_id = ? ORDER BY created_at DESC, id DESC LIMIT ?\
         ) ORDER BY created_at ASC, id ASC",
    )
    .bind(device_id)
    .bind(limit)
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;
    Ok(rows
        .into_iter()
        .map(
            |(id, device_id, device_name, direction, content, file_name, file_size, created_at)| {
                ChatMessage {
                    id,
                    device_id,
                    device_name,
                    direction,
                    content,
                    file_name,
                    file_size,
                    created_at,
                }
            },
        )
        .collect())
}

/// Direction of a chat message relative to the desktop.
///
/// The `chat_messages.device_id` column names the *phone* side of the thread;
/// the desktop is always the other party. So the direction is not a free-form
/// client-supplied field: a message written by the desktop UI is `outbound`,
/// and one posted over HTTP by a paired phone is `inbound`. Letting the caller
/// pick would let a phone forge messages attributed to the desktop.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ChatDirection {
    /// Desktop -> phone (written by the Tauri UI).
    Outbound,
    /// Phone -> desktop (posted over the authenticated HTTP API).
    Inbound,
}

impl ChatDirection {
    fn as_str(self) -> &'static str {
        match self {
            ChatDirection::Outbound => "outbound",
            ChatDirection::Inbound => "inbound",
        }
    }
}

pub async fn send_chat_message(
    pool: &SqlitePool,
    device_id: &str,
    device_name: &str,
    content: &str,
    direction: ChatDirection,
) -> Result<ChatMessage, String> {
    let row: (
        i64,
        String,
        String,
        String,
        String,
        Option<String>,
        Option<i64>,
        String,
    ) = sqlx::query_as(
        "INSERT INTO chat_messages (device_id, device_name, direction, content)
         VALUES (?, ?, ?, ?)
         RETURNING id, device_id, device_name, direction, content, file_name, file_size, created_at",
    )
    .bind(device_id)
    .bind(device_name)
    .bind(direction.as_str())
    .bind(content)
    .fetch_one(pool)
    .await
    .map_err(|e| e.to_string())?;
    let (id, device_id, device_name, direction, content, file_name, file_size, created_at) = row;
    Ok(ChatMessage {
        id,
        device_id,
        device_name,
        direction,
        content,
        file_name,
        file_size,
        created_at,
    })
}
