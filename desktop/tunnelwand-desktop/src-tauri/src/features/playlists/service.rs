use crate::features::playlists::domain::{Playlist, PlaylistItem};
use sqlx::SqlitePool;

pub async fn list_playlists(pool: &SqlitePool) -> Result<Vec<Playlist>, String> {
    let rows: Vec<(i64, String, Option<String>, i64, f64, String, String)> = sqlx::query_as(
        "SELECT p.id, p.name, p.description, COUNT(pi.id) as video_count,
                COALESCE(SUM(v.duration_secs), 0) as total_duration_secs,
                p.created_at, p.updated_at
         FROM playlists p
         LEFT JOIN playlist_items pi ON pi.playlist_id = p.id
         LEFT JOIN videos v ON v.id = pi.video_id
         GROUP BY p.id
         ORDER BY p.updated_at DESC",
    )
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(id, name, description, video_count, total_duration_secs, created_at, updated_at)| {
                Playlist {
                    id,
                    name,
                    description,
                    video_count,
                    total_duration_secs,
                    created_at,
                    updated_at,
                }
            },
        )
        .collect())
}

pub async fn create_playlist(
    pool: &SqlitePool,
    name: &str,
    description: Option<&str>,
) -> Result<i64, String> {
    let result = sqlx::query("INSERT INTO playlists (name, description) VALUES (?, ?)")
        .bind(name)
        .bind(description)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(result.last_insert_rowid())
}

pub async fn delete_playlist(pool: &SqlitePool, playlist_id: i64) -> Result<(), String> {
    sqlx::query("DELETE FROM playlists WHERE id = ?")
        .bind(playlist_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn rename_playlist(
    pool: &SqlitePool,
    playlist_id: i64,
    name: &str,
) -> Result<(), String> {
    sqlx::query("UPDATE playlists SET name = ?, updated_at = datetime('now') WHERE id = ?")
        .bind(name)
        .bind(playlist_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn get_playlist_items(
    pool: &SqlitePool,
    playlist_id: i64,
) -> Result<Vec<PlaylistItem>, String> {
    let rows: Vec<(i64, i64, i32, String, String, Option<f64>, Option<String>)> = sqlx::query_as(
        "SELECT pi.id, pi.video_id, pi.position, v.name, v.path, v.duration_secs, v.thumbnail_path
         FROM playlist_items pi
         JOIN videos v ON v.id = pi.video_id
         WHERE pi.playlist_id = ?
         ORDER BY pi.position ASC",
    )
    .bind(playlist_id)
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(id, video_id, position, video_name, video_path, duration_secs, thumbnail_path)| {
                PlaylistItem {
                    id,
                    video_id,
                    position,
                    video_name,
                    video_path,
                    duration_secs,
                    thumbnail_path,
                }
            },
        )
        .collect())
}

pub async fn add_to_playlist(
    pool: &SqlitePool,
    playlist_id: i64,
    video_id: i64,
) -> Result<(), String> {
    let (next_position,): (i32,) = sqlx::query_as(
        "SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_items WHERE playlist_id = ?",
    )
    .bind(playlist_id)
    .fetch_one(pool)
    .await
    .map_err(|e| e.to_string())?;

    sqlx::query("INSERT INTO playlist_items (playlist_id, video_id, position) VALUES (?, ?, ?)")
        .bind(playlist_id)
        .bind(video_id)
        .bind(next_position)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;

    sqlx::query("UPDATE playlists SET updated_at = datetime('now') WHERE id = ?")
        .bind(playlist_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;

    Ok(())
}

pub async fn remove_from_playlist(pool: &SqlitePool, item_id: i64) -> Result<(), String> {
    sqlx::query("DELETE FROM playlist_items WHERE id = ?")
        .bind(item_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn reorder_playlist(
    pool: &SqlitePool,
    playlist_id: i64,
    item_ids: &[i64],
) -> Result<(), String> {
    // All or nothing: a half-applied order repeats positions.
    let mut tx = pool.begin().await.map_err(|e| e.to_string())?;
    for (index, item_id) in item_ids.iter().enumerate() {
        sqlx::query("UPDATE playlist_items SET position = ? WHERE id = ? AND playlist_id = ?")
            .bind(index as i32)
            .bind(item_id)
            .bind(playlist_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| e.to_string())?;
    }
    tx.commit().await.map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::shared::database::Database;

    #[tokio::test]
    async fn a_failed_reorder_changes_nothing() {
        let dir = tempfile::tempdir().unwrap();
        let pool = Database::new(&dir.path().join("t.db")).await.unwrap().pool;
        let playlist = create_playlist(&pool, "p", None).await.unwrap();
        for name in ["a", "b"] {
            let video = sqlx::query("INSERT INTO videos (path, name) VALUES (?1, ?1)")
                .bind(name)
                .execute(&pool)
                .await
                .unwrap()
                .last_insert_rowid();
            add_to_playlist(&pool, playlist, video).await.unwrap();
        }
        let before: Vec<i64> = get_playlist_items(&pool, playlist)
            .await
            .unwrap()
            .iter()
            .map(|item| item.id)
            .collect();
        // The second update of the new order fails.
        sqlx::query(&format!(
            "CREATE TRIGGER stop BEFORE UPDATE ON playlist_items WHEN old.id = {} \
             BEGIN SELECT RAISE(ABORT, 'stop'); END",
            before[0]
        ))
        .execute(&pool)
        .await
        .unwrap();

        assert!(reorder_playlist(&pool, playlist, &[before[1], before[0]])
            .await
            .is_err());

        let items = get_playlist_items(&pool, playlist).await.unwrap();
        assert_eq!(items.iter().map(|i| i.position).collect::<Vec<_>>(), [0, 1]);
    }
}
