use crate::features::fileshare::domain::SharedFile;
use sqlx::SqlitePool;
use std::path::Path;

pub async fn list_shared_files(pool: &SqlitePool) -> Result<Vec<SharedFile>, String> {
    let rows: Vec<(
        i64,
        String,
        String,
        i64,
        Option<String>,
        Option<String>,
        String,
    )> = sqlx::query_as(
        "SELECT id, file_name, file_path, file_size, mime_type, shared_by, created_at
         FROM shared_files
         ORDER BY created_at DESC",
    )
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(id, file_name, file_path, file_size, mime_type, shared_by, created_at)| SharedFile {
                id,
                file_name,
                file_path,
                file_size,
                mime_type,
                shared_by,
                created_at,
            },
        )
        .collect())
}

pub async fn share_file(pool: &SqlitePool, file_path: &str) -> Result<SharedFile, String> {
    let path = Path::new(file_path);

    let file_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .ok_or("Invalid file path")?
        .to_string();

    let metadata =
        std::fs::metadata(path).map_err(|e| format!("Failed to read file metadata: {}", e))?;
    let file_size = metadata.len() as i64;

    let mime_type = mime_guess::from_path(path).first().map(|m| m.to_string());

    let result = sqlx::query(
        "INSERT INTO shared_files (file_name, file_path, file_size, mime_type) VALUES (?, ?, ?, ?)",
    )
    .bind(&file_name)
    .bind(file_path)
    .bind(file_size)
    .bind(&mime_type)
    .execute(pool)
    .await
    .map_err(|e| e.to_string())?;

    let id = result.last_insert_rowid();

    let row: (String,) = sqlx::query_as("SELECT created_at FROM shared_files WHERE id = ?")
        .bind(id)
        .fetch_one(pool)
        .await
        .map_err(|e| e.to_string())?;

    Ok(SharedFile {
        id,
        file_name,
        file_path: file_path.to_string(),
        file_size,
        mime_type,
        shared_by: None,
        created_at: row.0,
    })
}

pub async fn remove_shared_file(pool: &SqlitePool, file_id: i64) -> Result<(), String> {
    sqlx::query("DELETE FROM shared_files WHERE id = ?")
        .bind(file_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}
