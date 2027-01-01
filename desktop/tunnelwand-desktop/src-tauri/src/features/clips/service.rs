use crate::features::clips::domain::{Clip, CropRect};
use crate::features::notifications::service as notifications;
use crate::shared::tools;
use crate::state::AppState;
use sqlx::SqlitePool;
use std::path::Path;
use std::sync::Arc;
use std::time::Duration;

/// Clip export re-encodes video when cropping, which can take a while for a
/// long clip. `Tool` requires a timeout, so this stands in for the previous
/// (implicitly unbounded) `.output().await` call — generous enough that no
/// real clip should ever hit it, while still guaranteeing a genuinely hung
/// ffmpeg process eventually gets killed instead of leaking forever.
const CLIP_EXPORT_TIMEOUT: Duration = Duration::from_secs(60 * 60);
/// Longest clip that may be requested.
pub const MAX_CLIP_SECS: f64 = 60.0 * 60.0;
pub const MAX_CLIP_TITLE_CHARS: usize = 120;
pub const INVALID_RANGE: &str = "Invalid clip time range";
/// ffmpeg exports run one after another.
static EXPORT_SLOT: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(1);

pub async fn list_clips(pool: &SqlitePool) -> Result<Vec<Clip>, String> {
    let rows: Vec<(
        i64,
        i64,
        String,
        String,
        f64,
        f64,
        f64,
        Option<String>,
        String,
        String,
    )> = sqlx::query_as(
        "SELECT c.id, c.video_id, v.name, c.title, c.start_secs, c.end_secs,
                (c.end_secs - c.start_secs), c.output_path, c.status, c.created_at
         FROM clips c
         JOIN videos v ON v.id = c.video_id
         ORDER BY c.created_at DESC",
    )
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
                title,
                start_secs,
                end_secs,
                duration_secs,
                output_path,
                status,
                created_at,
            )| {
                Clip {
                    id,
                    video_id,
                    video_name,
                    title,
                    start_secs,
                    end_secs,
                    duration_secs,
                    output_path,
                    status,
                    created_at,
                }
            },
        )
        .collect())
}

pub async fn create_clip(
    pool: &SqlitePool,
    video_id: i64,
    title: &str,
    start_secs: f64,
    end_secs: f64,
    output_dir: &Path,
    crop: Option<CropRect>,
    // Told when the export ends.
    notify: Option<Arc<AppState>>,
) -> Result<Clip, String> {
    let valid_range = start_secs.is_finite()
        && end_secs.is_finite()
        && start_secs >= 0.0
        && end_secs > start_secs
        && end_secs - start_secs <= MAX_CLIP_SECS;
    if !valid_range {
        return Err(INVALID_RANGE.to_string());
    }
    let title: String = title
        .chars()
        .filter(|c| !c.is_control())
        .take(MAX_CLIP_TITLE_CHARS)
        .collect();
    let title = title.as_str();

    // Get video path and name
    let (video_path, video_name): (String, String) =
        sqlx::query_as("SELECT path, name FROM videos WHERE id = ?")
            .bind(video_id)
            .fetch_one(pool)
            .await
            .map_err(|e| format!("Video not found: {}", e))?;

    // The title is only ever data: a name a phone chose must not reach the
    // filesystem or a shell.
    let output_filename = format!("{}.mp4", uuid::Uuid::new_v4());
    let output_path = output_dir.join(&output_filename);
    let output_path_str = output_path.to_string_lossy().to_string();

    // Insert clip with status 'processing'
    let result = sqlx::query(
        "INSERT INTO clips (video_id, title, start_secs, end_secs, output_path, status) VALUES (?, ?, ?, ?, ?, 'processing')"
    )
    .bind(video_id)
    .bind(title)
    .bind(start_secs)
    .bind(end_secs)
    .bind(&output_path_str)
    .execute(pool)
    .await
    .map_err(|e| e.to_string())?;

    let clip_id = result.last_insert_rowid();

    let row: (String,) = sqlx::query_as("SELECT created_at FROM clips WHERE id = ?")
        .bind(clip_id)
        .fetch_one(pool)
        .await
        .map_err(|e| e.to_string())?;

    let duration_secs = end_secs - start_secs;

    // Spawn ffmpeg in background.
    // - No crop: fast stream copy (-c copy)
    // - With crop: re-encode video with -vf crop=W:H:X:Y, audio stream copied
    let pool_clone = pool.clone();
    let video_path_clone = video_path.clone();
    let title_clone = title.to_string();
    let output_path_clone = output_path_str.clone();
    tokio::spawn(async move {
        let Ok(_slot) = EXPORT_SLOT.acquire().await else {
            return;
        };
        let mut args: Vec<String> = tools::MEDIA_INPUT_ARGS.map(String::from).to_vec();
        args.extend([
            "-i".into(),
            video_path_clone,
            "-ss".into(),
            start_secs.to_string(),
            "-to".into(),
            end_secs.to_string(),
        ]);
        if let Some(c) = crop {
            args.extend([
                "-vf".into(),
                format!("crop={}:{}:{}:{}", c.width, c.height, c.x, c.y),
                "-c:v".into(),
                "libx264".into(),
                "-preset".into(),
                "veryfast".into(),
                "-c:a".into(),
                "copy".into(),
            ]);
        } else {
            args.extend(["-c".into(), "copy".into()]);
        }
        args.extend(["-y".into(), output_path_clone.clone()]);
        let arg_refs: Vec<&str> = args.iter().map(String::as_str).collect();
        let result = tools::FFMPEG
            .run_with_timeout(&arg_refs, CLIP_EXPORT_TIMEOUT)
            .await;

        match result {
            Ok(_) => {
                let updated = sqlx::query(
                    "UPDATE clips SET status = 'completed', output_path = ? WHERE id = ?",
                )
                .bind(&output_path_clone)
                .bind(clip_id)
                .execute(&pool_clone)
                .await;
                // Deleted while it was being exported: nothing refers to the file.
                if updated.as_ref().is_ok_and(|r| r.rows_affected() == 0) {
                    let _ = std::fs::remove_file(&output_path_clone);
                } else if let (Ok(_), Some(state)) = (updated, &notify) {
                    notifications::notify(state, "download", "Clip ready", title_clone).await;
                }
            }
            Err(e) => {
                tracing::error!("Clip {clip_id} export failed: {e}");
                // ffmpeg may have left a partial file.
                let _ = std::fs::remove_file(&output_path_clone);
                let updated = sqlx::query("UPDATE clips SET status = 'failed' WHERE id = ?")
                    .bind(clip_id)
                    .execute(&pool_clone)
                    .await;
                // A clip deleted in the meantime is not news.
                let deleted = updated.is_ok_and(|r| r.rows_affected() == 0);
                if let (false, Some(state)) = (deleted, &notify) {
                    notifications::notify(state, "warning", "Clip export failed", title_clone)
                        .await;
                }
            }
        }
    });

    Ok(Clip {
        id: clip_id,
        video_id,
        video_name,
        title: title.to_string(),
        start_secs,
        end_secs,
        duration_secs,
        output_path: Some(output_path_str),
        status: "processing".to_string(),
        created_at: row.0,
    })
}

pub async fn delete_clip(pool: &SqlitePool, clip_id: i64) -> Result<(), String> {
    // Get output path before deleting
    let row: Option<(Option<String>,)> =
        sqlx::query_as("SELECT output_path FROM clips WHERE id = ?")
            .bind(clip_id)
            .fetch_optional(pool)
            .await
            .map_err(|e| e.to_string())?;

    if let Some((Some(output_path),)) = row {
        let path = Path::new(&output_path);
        if path.exists() {
            std::fs::remove_file(path).map_err(|e| format!("Failed to delete clip file: {}", e))?;
        }
    }

    sqlx::query("DELETE FROM clips WHERE id = ?")
        .bind(clip_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

pub async fn get_clip_output(
    pool: &SqlitePool,
    clip_id: i64,
) -> Result<Option<(Option<String>, String)>, String> {
    sqlx::query_as("SELECT output_path, status FROM clips WHERE id = ?")
        .bind(clip_id)
        .fetch_optional(pool)
        .await
        .map_err(|e| e.to_string())
}
