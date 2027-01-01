use super::domain::DownloadEntry;
use sqlx::SqlitePool;

pub async fn list_downloads(
    pool: &SqlitePool,
    status: Option<&str>,
) -> Result<Vec<DownloadEntry>, String> {
    let rows: Vec<(
        i64,
        String,
        String,
        i64,
        i64,
        String,
        i64,
        Option<String>,
        Option<String>,
        String,
        Option<String>,
    )> = if let Some(status) = status {
        sqlx::query_as(
            "SELECT id, url, file_name, file_size, downloaded_bytes, status, speed_bps, output_path, error, created_at, completed_at
             FROM downloads
             WHERE status = ?
             ORDER BY created_at DESC"
        )
        .bind(status)
        .fetch_all(pool)
        .await
        .map_err(|e| e.to_string())?
    } else {
        sqlx::query_as(
            "SELECT id, url, file_name, file_size, downloaded_bytes, status, speed_bps, output_path, error, created_at, completed_at
             FROM downloads
             ORDER BY created_at DESC"
        )
        .fetch_all(pool)
        .await
        .map_err(|e| e.to_string())?
    };

    Ok(rows
        .into_iter()
        .map(
            |(
                id,
                url,
                file_name,
                file_size,
                downloaded_bytes,
                status,
                speed_bps,
                output_path,
                error,
                created_at,
                completed_at,
            )| {
                DownloadEntry {
                    id,
                    url,
                    file_name,
                    file_size,
                    downloaded_bytes,
                    status,
                    speed_bps,
                    output_path,
                    error,
                    created_at,
                    completed_at,
                }
            },
        )
        .collect())
}

pub async fn delete_download(pool: &SqlitePool, id: i64) -> Result<(), String> {
    sqlx::query("DELETE FROM downloads WHERE id = ?")
        .bind(id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}
