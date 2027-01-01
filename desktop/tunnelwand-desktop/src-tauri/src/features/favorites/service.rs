use super::domain::FavoriteEntry;
use sqlx::SqlitePool;

pub async fn list_favorites(
    pool: &SqlitePool,
    device_id: &str,
) -> Result<Vec<FavoriteEntry>, String> {
    let rows: Vec<(i64, i64, String, String, i64, Option<String>, Option<String>, Option<f64>, String)> = sqlx::query_as(
        "SELECT f.id, f.video_id, v.name, v.path, v.size, v.mime_type, v.thumbnail_path, v.duration_secs, f.created_at
         FROM device_favorites f
         JOIN videos v ON v.id = f.video_id
         WHERE f.device_id = ?
         ORDER BY f.created_at DESC"
    )
    .bind(device_id)
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(
                id,
                video_id,
                video_name,
                video_path,
                size,
                mime_type,
                thumbnail_path,
                duration_secs,
                created_at,
            )| {
                FavoriteEntry {
                    id,
                    video_id,
                    video_name,
                    video_path,
                    size,
                    mime_type,
                    thumbnail_path,
                    duration_secs,
                    created_at,
                }
            },
        )
        .collect())
}

pub async fn add_favorite(pool: &SqlitePool, device_id: &str, video_id: i64) -> Result<(), String> {
    sqlx::query("INSERT OR IGNORE INTO device_favorites (device_id, video_id) VALUES (?, ?)")
        .bind(device_id)
        .bind(video_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn remove_favorite(
    pool: &SqlitePool,
    device_id: &str,
    video_id: i64,
) -> Result<(), String> {
    sqlx::query("DELETE FROM device_favorites WHERE device_id = ? AND video_id = ?")
        .bind(device_id)
        .bind(video_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn is_favorite(
    pool: &SqlitePool,
    device_id: &str,
    video_id: i64,
) -> Result<bool, String> {
    let (count,): (i64,) = sqlx::query_as(
        "SELECT COUNT(*) FROM device_favorites WHERE device_id = ? AND video_id = ?",
    )
    .bind(device_id)
    .bind(video_id)
    .fetch_one(pool)
    .await
    .map_err(|e| e.to_string())?;
    Ok(count > 0)
}
