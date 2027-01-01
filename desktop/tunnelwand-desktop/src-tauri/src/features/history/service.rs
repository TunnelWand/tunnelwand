use super::domain::HistoryEntry;
use sqlx::SqlitePool;

pub async fn get_full_history(
    pool: &SqlitePool,
    device_id: &str,
    time_filter: Option<&str>,
    limit: Option<usize>,
    offset: Option<usize>,
) -> Result<Vec<HistoryEntry>, String> {
    let where_clause = match time_filter {
        Some("today") => "WHERE h.device_id = ? AND h.watched_at >= date('now')",
        Some("week") => "WHERE h.device_id = ? AND h.watched_at >= date('now', '-7 days')",
        Some("month") => "WHERE h.device_id = ? AND h.watched_at >= date('now', '-30 days')",
        _ => "WHERE h.device_id = ?",
    };

    let limit = limit.unwrap_or(50) as i64;
    let offset = offset.unwrap_or(0) as i64;

    let sql = format!(
        "SELECT h.id, h.video_id, v.name, v.path, h.progress_secs, COALESCE(NULLIF(v.duration_secs, 0), h.duration_secs), v.thumbnail_path, h.watched_at
         FROM watch_history h
         JOIN videos v ON v.id = h.video_id
         {}
         ORDER BY h.watched_at DESC
         LIMIT ? OFFSET ?",
        where_clause
    );

    let rows: Vec<(
        i64,
        i64,
        String,
        String,
        f64,
        Option<f64>,
        Option<String>,
        String,
    )> = sqlx::query_as(&sql)
        .bind(device_id)
        .bind(limit)
        .bind(offset)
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
                progress_secs,
                duration_secs,
                thumbnail_path,
                watched_at,
            )| {
                HistoryEntry {
                    id,
                    video_id,
                    video_name,
                    video_path,
                    progress_secs,
                    duration_secs,
                    thumbnail_path,
                    watched_at,
                }
            },
        )
        .collect())
}

/// This device's saved entry for one video, finished or not.
pub async fn get_video_history(
    pool: &SqlitePool,
    device_id: &str,
    video_id: i64,
) -> Result<Option<HistoryEntry>, String> {
    let row: Option<(i64, i64, String, String, f64, Option<f64>, Option<String>, String)> =
        sqlx::query_as(
            "SELECT h.id, h.video_id, v.name, v.path, h.progress_secs, COALESCE(NULLIF(v.duration_secs, 0), h.duration_secs), v.thumbnail_path, h.watched_at
             FROM watch_history h
             JOIN videos v ON v.id = h.video_id
             WHERE h.device_id = ? AND h.video_id = ?
             ORDER BY h.watched_at DESC, h.id DESC
             LIMIT 1",
        )
        .bind(device_id)
        .bind(video_id)
        .fetch_optional(pool)
        .await
        .map_err(|e| e.to_string())?;

    Ok(row.map(
        |(
            id,
            video_id,
            video_name,
            video_path,
            progress_secs,
            duration_secs,
            thumbnail_path,
            watched_at,
        )| HistoryEntry {
            id,
            video_id,
            video_name,
            video_path,
            progress_secs,
            duration_secs,
            thumbnail_path,
            watched_at,
        },
    ))
}

pub async fn get_continue_watching(
    pool: &SqlitePool,
    device_id: &str,
) -> Result<Vec<HistoryEntry>, String> {
    let rows: Vec<(i64, i64, String, String, f64, Option<f64>, Option<String>, String)> =
        sqlx::query_as(
            "SELECT h.id, h.video_id, v.name, v.path, h.progress_secs, COALESCE(NULLIF(v.duration_secs, 0), h.duration_secs), v.thumbnail_path, h.watched_at
             FROM watch_history h
             JOIN videos v ON v.id = h.video_id
             WHERE h.id IN (
                 SELECT MAX(id)
                 FROM watch_history
                 WHERE device_id = ?
                 GROUP BY video_id
             )
               AND h.progress_secs > 0
               AND (COALESCE(NULLIF(v.duration_secs, 0), h.duration_secs) IS NULL
                    OR h.progress_secs < COALESCE(NULLIF(v.duration_secs, 0), h.duration_secs) * 0.95)
             ORDER BY h.watched_at DESC
             LIMIT 6"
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
                progress_secs,
                duration_secs,
                thumbnail_path,
                watched_at,
            )| {
                HistoryEntry {
                    id,
                    video_id,
                    video_name,
                    video_path,
                    progress_secs,
                    duration_secs,
                    thumbnail_path,
                    watched_at,
                }
            },
        )
        .collect())
}

pub async fn clear_history(pool: &SqlitePool, device_id: &str) -> Result<(), String> {
    sqlx::query("DELETE FROM watch_history WHERE device_id = ?")
        .bind(device_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn delete_history_entry(
    pool: &SqlitePool,
    device_id: &str,
    entry_id: i64,
) -> Result<(), String> {
    sqlx::query("DELETE FROM watch_history WHERE device_id = ? AND id = ?")
        .bind(device_id)
        .bind(entry_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn record_watch_progress(
    pool: &SqlitePool,
    device_id: &str,
    video_id: i64,
    progress_secs: f64,
) -> Result<(), String> {
    let existing_id: Option<i64> = sqlx::query_scalar(
        "SELECT id FROM watch_history
         WHERE device_id = ? AND video_id = ?
         ORDER BY watched_at DESC
         LIMIT 1",
    )
    .bind(device_id)
    .bind(video_id)
    .fetch_optional(pool)
    .await
    .map_err(|e| e.to_string())?;

    if let Some(id) = existing_id {
        sqlx::query(
            "UPDATE watch_history SET progress_secs = ?, watched_at = datetime('now') WHERE id = ?",
        )
        .bind(progress_secs)
        .bind(id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    } else {
        sqlx::query(
            "INSERT INTO watch_history (device_id, video_id, progress_secs) VALUES (?, ?, ?)",
        )
        .bind(device_id)
        .bind(video_id)
        .bind(progress_secs)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    }
    Ok(())
}
