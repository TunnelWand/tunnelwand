use crate::features::media::domain::{
    DashboardStats, FileEntry, IndexedMedia, LibraryEntry, LibraryFolder, LibrarySubfolder,
    PaginatedIndexedLibrary, PaginatedLibrary, RecentHistoryEntry, ScanResult, VideoChapter,
    VideoInfo, VideoInfoResponse, VideoLibraryEntry, VideoSubtitleTrack,
};
use crate::shared::tools::{self, Tool};
use serde::Deserialize;
use sqlx::SqlitePool;
use std::collections::HashSet;
use std::path::{Path, PathBuf};

/// Query parameters for library listing
#[derive(Debug, Deserialize, Clone)]
pub struct LibraryQuery {
    pub page: Option<usize>,
    pub page_size: Option<usize>,
    pub sort_by: Option<String>,
    pub filter: Option<String>,
    pub search: Option<String>,
    pub folder: Option<String>,
}

/// List contents of a folder, sorted with directories first
pub fn list_folder_contents(folder_path: &str) -> Result<Vec<FileEntry>, String> {
    let path = PathBuf::from(folder_path);
    if !path.exists() {
        return Err("PATH_NOT_FOUND".into());
    }
    if !path.is_dir() {
        return Err("NOT_A_DIRECTORY".into());
    }

    let mut entries = Vec::new();
    let read_dir = std::fs::read_dir(&path).map_err(|e| e.to_string())?;

    for entry in read_dir.flatten() {
        let metadata = entry.metadata().map_err(|e| e.to_string())?;
        let name = entry.file_name().to_string_lossy().to_string();
        let entry_path = entry.path().to_string_lossy().to_string();

        let mime_type = if metadata.is_file() {
            mime_guess::from_path(entry.path())
                .first()
                .map(|m| m.to_string())
        } else {
            None
        };

        let modified = metadata.modified().ok().map(|m| {
            let datetime: chrono::DateTime<chrono::Utc> = m.into();
            datetime.format("%Y-%m-%d %H:%M").to_string()
        });

        entries.push(FileEntry {
            name,
            path: entry_path,
            is_dir: metadata.is_dir(),
            size: metadata.len(),
            mime_type,
            modified,
        });
    }

    // Sort: directories first, then by name
    entries.sort_by(|a, b| {
        b.is_dir
            .cmp(&a.is_dir)
            .then(a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });

    Ok(entries)
}

/// List contents of all library folders (from settings) combined, non-recursive.
/// Each entry includes which library folder it came from.
pub fn list_library_contents() -> Result<Vec<LibraryEntry>, String> {
    let settings = crate::features::settings::domain::Settings::load();
    let mut all: Vec<LibraryEntry> = Vec::new();

    for folder in &settings.video_folders {
        let path = PathBuf::from(folder);
        if !path.exists() || !path.is_dir() {
            continue;
        }
        let read_dir = match std::fs::read_dir(&path) {
            Ok(rd) => rd,
            Err(_) => continue,
        };
        for entry in read_dir.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            if name.starts_with('.') {
                continue;
            }
            let Ok(metadata) = entry.metadata() else {
                continue;
            };
            let entry_path = entry.path().to_string_lossy().to_string();
            let mime_type = if metadata.is_file() {
                mime_guess::from_path(entry.path())
                    .first()
                    .map(|m| m.to_string())
            } else {
                None
            };
            let modified = metadata.modified().ok().map(|m| {
                let dt: chrono::DateTime<chrono::Utc> = m.into();
                dt.format("%Y-%m-%d %H:%M").to_string()
            });
            all.push(LibraryEntry {
                library_folder: folder.clone(),
                name,
                path: entry_path,
                is_dir: metadata.is_dir(),
                size: metadata.len(),
                mime_type,
                modified,
            });
        }
    }

    // Directories first, then by name
    all.sort_by(|a, b| {
        b.is_dir
            .cmp(&a.is_dir)
            .then(a.library_folder.cmp(&b.library_folder))
            .then(a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });

    Ok(all)
}

/// Paginated library listing with server-side sort, filter, and search.
pub fn query_library(query: LibraryQuery) -> Result<PaginatedLibrary, String> {
    let mut all = list_library_contents()?;

    // Filter by type
    if let Some(ref filter) = query.filter {
        match filter.as_str() {
            "Videos" => all.retain(|e| {
                e.mime_type
                    .as_deref()
                    .map(|m| m.starts_with("video/"))
                    .unwrap_or(false)
            }),
            "Audio" => all.retain(|e| {
                e.mime_type
                    .as_deref()
                    .map(|m| m.starts_with("audio/"))
                    .unwrap_or(false)
            }),
            "Images" => all.retain(|e| {
                e.mime_type
                    .as_deref()
                    .map(|m| m.starts_with("image/"))
                    .unwrap_or(false)
            }),
            "Other" => all.retain(|e| {
                let m = e.mime_type.as_deref().unwrap_or("");
                !m.starts_with("video/") && !m.starts_with("audio/") && !m.starts_with("image/")
            }),
            _ => {} // "All"
        }
    }

    // Search
    if let Some(ref search) = query.search {
        if !search.is_empty() {
            let q = search.to_lowercase();
            all.retain(|e| e.name.to_lowercase().contains(&q));
        }
    }

    // Sort
    let sort_by = query.sort_by.as_deref().unwrap_or("Name");
    match sort_by {
        "Name" => all.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase())),
        "Size" => all.sort_by(|a, b| b.size.cmp(&a.size)),
        "Date Modified" => all.sort_by(|a, b| {
            let am = a.modified.as_deref().unwrap_or("");
            let bm = b.modified.as_deref().unwrap_or("");
            bm.cmp(am)
        }),
        "Type" => all.sort_by(|a, b| {
            let am = a.mime_type.as_deref().unwrap_or("");
            let bm = b.mime_type.as_deref().unwrap_or("");
            am.cmp(bm)
        }),
        _ => {}
    }

    let total = all.len();
    let page = query.page.unwrap_or(1).max(1);
    let page_size = query.page_size.unwrap_or(24).clamp(1, 100);
    let total_pages = if total == 0 {
        1
    } else {
        total.div_ceil(page_size)
    };
    let start = (page - 1) * page_size;
    let items: Vec<LibraryEntry> = all.into_iter().skip(start).take(page_size).collect();

    Ok(PaginatedLibrary {
        items,
        total,
        page,
        page_size,
        total_pages,
    })
}

// =============================================================================
// Indexed library (database-backed)
// =============================================================================

fn classify_media(mime: &str) -> &'static str {
    if mime.starts_with("video/") {
        "video"
    } else if mime.starts_with("audio/") {
        "audio"
    } else if mime.starts_with("image/") {
        "image"
    } else {
        "other"
    }
}

/// Run `tool` and check whether `expected_output` was created — the shared
/// pattern behind every thumbnail generator below. Locating the binary,
/// applying its timeout, and killing it if it overruns are all handled by
/// [`Tool::run_sync`]; a missing binary, a spawn failure, a non-zero exit,
/// and a timeout are all just "no thumbnail this time" here, since a single
/// unsupported/hung file must not stall the rest of the scan.
fn run_via_tool(tool: &Tool, args: &[&str], expected_output: &std::path::Path) -> Option<String> {
    if tool.run_sync(args).is_ok() && expected_output.exists() {
        Some(expected_output.to_string_lossy().to_string())
    } else {
        None
    }
}

/// Run an ffmpeg command and check if the output file was created
fn run_ffmpeg(args: &[&str], thumb_path: &std::path::Path) -> Option<String> {
    // Every call here starts with `-i <library file>`.
    let mut guarded = tools::MEDIA_INPUT_ARGS.to_vec();
    guarded.extend_from_slice(args);
    run_via_tool(&tools::FFMPEG, &guarded, thumb_path)
}

/// A LibreOffice profile with links from untrusted documents blocked and
/// macros at the highest security level. Returns the argument selecting it.
fn restricted_office_profile(thumb_dir: &std::path::Path) -> Option<String> {
    let profile = thumb_dir.join("office-profile");
    let user = profile.join("user");
    std::fs::create_dir_all(&user).ok()?;
    let setting = |name: &str, value: &str| {
        format!(
            "<item oor:path=\"/org.openoffice.Office.Common/Security/Scripting\"><prop oor:name=\"{name}\" oor:op=\"fuse\"><value>{value}</value></prop></item>"
        )
    };
    let xcu = format!(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?><oor:items xmlns:oor=\"http://openoffice.org/2001/registry\">{}{}{}</oor:items>",
        setting("BlockUntrustedRefererLinks", "true"),
        setting("MacroSecurityLevel", "3"),
        setting("DisableMacrosExecution", "true"),
    );
    std::fs::write(user.join("registrymodifications.xcu"), xcu).ok()?;
    let url = tauri::Url::from_directory_path(&profile).ok()?;
    Some(format!("-env:UserInstallation={url}"))
}

/// Generate a thumbnail for a media file. Returns the thumbnail path or None.
pub(crate) fn generate_thumbnail(
    file_path: &std::path::Path,
    thumb_dir: &std::path::Path,
    media_type: &str,
) -> Option<String> {
    let file_hash = {
        use std::hash::{Hash, Hasher};
        let mut hasher = std::collections::hash_map::DefaultHasher::new();
        file_path.to_string_lossy().hash(&mut hasher);
        format!("{:x}", hasher.finish())
    };
    let thumb_path = thumb_dir.join(format!("{}.jpg", file_hash));

    // Skip if thumbnail already exists
    if thumb_path.exists() {
        return Some(thumb_path.to_string_lossy().to_string());
    }

    let src = file_path.to_string_lossy();
    let dst = thumb_path.to_string_lossy();
    let ext = file_path
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_lowercase();

    match media_type {
        "video" => {
            // Extract a frame at 1 second
            run_ffmpeg(
                &[
                    "-i",
                    &src,
                    "-ss",
                    "00:00:01",
                    "-frames:v",
                    "1",
                    "-vf",
                    "scale=320:-1",
                    "-q:v",
                    "5",
                    "-y",
                    &dst,
                ],
                &thumb_path,
            )
        }
        "image" => {
            // Try ImageMagick convert first — handles more formats (HEIF, WebP, TIFF, SVG, etc.)
            let convert_result = run_via_tool(
                &tools::CONVERT,
                &[
                    &src,
                    "-thumbnail",
                    "320x320>",
                    "-quality",
                    "80",
                    &format!("jpg:{}", dst),
                ],
                &thumb_path,
            );
            if convert_result.is_some() {
                return convert_result;
            }

            // Fallback: ffmpeg
            run_ffmpeg(
                &[
                    "-i",
                    &src,
                    "-frames:v",
                    "1",
                    "-vf",
                    "scale=320:-1:force_original_aspect_ratio=decrease",
                    "-q:v",
                    "5",
                    "-y",
                    &dst,
                ],
                &thumb_path,
            )
        }
        "audio" => {
            // Try to extract embedded album art
            let got_art = run_ffmpeg(
                &[
                    "-i",
                    &src,
                    "-an",
                    "-frames:v",
                    "1",
                    "-vf",
                    "scale=320:-1:force_original_aspect_ratio=decrease",
                    "-q:v",
                    "5",
                    "-y",
                    &dst,
                ],
                &thumb_path,
            );
            if got_art.is_some() {
                return got_art;
            }
            // Fallback: generate waveform image
            run_ffmpeg(
                &[
                    "-i",
                    &src,
                    "-filter_complex",
                    "showwavespic=s=320x180:colors=#6366F1",
                    "-frames:v",
                    "1",
                    "-y",
                    &dst,
                ],
                &thumb_path,
            )
        }
        "other" => {
            // PDFs: pdftoppm → jpg
            if ext == "pdf" {
                // Try pdftoppm (poppler-utils)
                let prefix = thumb_dir.join(format!("{}_pdf", file_hash));
                let prefix_str = prefix.to_string_lossy();
                let pdftoppm_ok = tools::PDFTOPPM
                    .run_sync(&[
                        "-jpeg",
                        "-f",
                        "1",
                        "-l",
                        "1",
                        "-scale-to",
                        "320",
                        "-singlefile",
                        &src,
                        &prefix_str,
                    ])
                    .is_ok();

                if pdftoppm_ok {
                    // -singlefile + -jpeg outputs <prefix>.jpg
                    let out_file = thumb_dir.join(format!("{}_pdf.jpg", file_hash));
                    if out_file.exists() {
                        let _ = std::fs::rename(&out_file, &thumb_path);
                        if thumb_path.exists() {
                            return Some(thumb_path.to_string_lossy().to_string());
                        }
                    }
                }

                // Fallback: ImageMagick convert for PDFs
                let convert_result = run_via_tool(
                    &tools::CONVERT,
                    &[
                        &format!("{}[0]", src),
                        "-thumbnail",
                        "320x320>",
                        "-quality",
                        "80",
                        &format!("jpg:{}", dst),
                    ],
                    &thumb_path,
                );
                if convert_result.is_some() {
                    return convert_result;
                }
            }

            // Documents (docx, pptx, odt, odp, xlsx, etc.): use LibreOffice headless export
            // NOTE: txt/csv are intentionally excluded — they produce useless
            // thumbnails and each one cold-starts LibreOffice (~5s), which is
            // what froze scans on folders full of junk .txt spam files.
            let doc_exts = [
                "doc", "docx", "odt", "rtf", "ppt", "pptx", "odp", "xls", "xlsx", "ods",
            ];
            if doc_exts.iter().any(|e| ext == *e) {
                // Use a hash-based temp dir to avoid filename collisions between
                // files with the same stem in different folders
                let lo_tmpdir = thumb_dir.join(format!("lo_{}", file_hash));
                std::fs::create_dir_all(&lo_tmpdir).ok();

                let lo_profile = restricted_office_profile(thumb_dir)?;
                let lo_ok = tools::LIBREOFFICE
                    .run_sync(&[
                        &lo_profile,
                        "--headless",
                        "--convert-to",
                        "png",
                        "--outdir",
                        &lo_tmpdir.to_string_lossy(),
                        &src,
                    ])
                    .is_ok();

                if lo_ok {
                    // LibreOffice outputs <basename>.png in outdir
                    let stem = file_path.file_stem().unwrap_or_default().to_string_lossy();
                    let lo_output = lo_tmpdir.join(format!("{}.png", stem));
                    if lo_output.exists() {
                        // Resize and convert to jpg
                        let resized = run_via_tool(
                            &tools::CONVERT,
                            &[
                                &lo_output.to_string_lossy(),
                                "-thumbnail",
                                "320x320>",
                                "-quality",
                                "80",
                                &format!("jpg:{}", dst),
                            ],
                            &thumb_path,
                        );
                        let _ = std::fs::remove_file(&lo_output);
                        if resized.is_some() {
                            let _ = std::fs::remove_dir(&lo_tmpdir);
                            return resized;
                        }
                    }
                }
                let _ = std::fs::remove_dir_all(&lo_tmpdir);
            }

            None
        }
        _ => None,
    }
}

/// Deeper trees and larger libraries than this are not real media folders.
const MAX_SCAN_DEPTH: usize = 32;
const MAX_SCAN_FILES: usize = 200_000;

/// Recursively walk a directory and collect all files. Symlinked folders are
/// not followed (loops, and escapes from the library); a symlinked file is
/// kept only if its target is itself shared.
pub(crate) fn walk_dir(root: &str, dir: &std::path::Path, depth: usize, files: &mut Vec<PathBuf>) {
    let Ok(entries) = std::fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        if files.len() >= MAX_SCAN_FILES {
            return;
        }
        if entry.file_name().to_string_lossy().starts_with('.') {
            continue;
        }
        let path = entry.path();
        let Ok(kind) = entry.file_type() else {
            continue;
        };
        if kind.is_dir() {
            if depth < MAX_SCAN_DEPTH {
                walk_dir(root, &path, depth + 1, files);
            }
        } else if kind.is_file()
            || std::fs::canonicalize(&path).is_ok_and(|target| {
                target.is_file()
                    && crate::features::media::handlers::is_path_allowed(
                        &target,
                        &[root.to_string()],
                    )
            })
        {
            files.push(path);
        }
    }
}

/// Scan all library folders and index files into the database
pub async fn scan_library(
    pool: &SqlitePool,
    data_dir: &std::path::Path,
) -> Result<ScanResult, String> {
    let settings = crate::features::settings::domain::Settings::load();

    // Create thumbnails directory
    let thumb_dir = data_dir.join("thumbnails");
    std::fs::create_dir_all(&thumb_dir).ok();

    let mut all_paths: Vec<(String, PathBuf)> = Vec::new();

    // Roots that are actually readable right now. A configured folder on an
    // unmounted external drive is skipped rather than treated as empty — see
    // the prune loop below, which must not mistake "drive not plugged in" for
    // "user deleted these files".
    let mut accessible_roots: Vec<String> = Vec::new();

    for folder in &settings.video_folders {
        let dir = PathBuf::from(folder);
        if !dir.exists() || !dir.is_dir() {
            continue;
        }
        accessible_roots.push(folder.clone());
        let mut files = Vec::new();
        walk_dir(folder, &dir, 0, &mut files);
        for f in files {
            all_paths.push((folder.clone(), f));
        }
    }

    let scanned = all_paths.len();
    let mut added = 0usize;
    let mut updated = 0usize;

    let seen: HashSet<String> = all_paths
        .iter()
        .map(|(_, p)| p.to_string_lossy().to_string())
        .collect();

    // Build set of existing paths for accurate added/updated tracking
    let existing_paths: HashSet<String> = sqlx::query_as::<_, (String,)>("SELECT path FROM videos")
        .fetch_all(pool)
        .await
        .map_err(|e| e.to_string())?
        .into_iter()
        .map(|(p,)| p)
        .collect();

    for (library_folder, file_path) in &all_paths {
        let path_str = file_path.to_string_lossy().to_string();
        let name = file_path
            .file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .to_string();
        let meta = match std::fs::metadata(file_path) {
            Ok(m) => m,
            Err(_) => continue,
        };
        let size = meta.len() as i64;
        let mime_type = mime_guess::from_path(file_path)
            .first()
            .map(|m| m.to_string())
            .unwrap_or_default();
        let media_type = classify_media(&mime_type);
        let modified_at = meta
            .modified()
            .ok()
            .map(|m| {
                let dt: chrono::DateTime<chrono::Utc> = m.into();
                dt.format("%Y-%m-%d %H:%M").to_string()
            })
            .unwrap_or_default();

        let is_new = !existing_paths.contains(&path_str);

        // Upsert metadata only. Thumbnails are filled in afterward by a
        // background pass so the scan returns immediately. New rows get a
        // NULL thumbnail_path; existing thumbnails are preserved (the
        // upsert deliberately doesn't touch the column).
        sqlx::query(
            "INSERT INTO videos (path, name, library_folder, size, mime_type, media_type, modified_at, indexed_at, updated_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, datetime('now'), datetime('now'))
             ON CONFLICT(path) DO UPDATE SET
               name = excluded.name,
               library_folder = excluded.library_folder,
               size = excluded.size,
               mime_type = excluded.mime_type,
               media_type = excluded.media_type,
               modified_at = excluded.modified_at,
               updated_at = datetime('now')"
        )
        .bind(&path_str)
        .bind(&name)
        .bind(library_folder)
        .bind(size)
        .bind(&mime_type)
        .bind(media_type)
        .bind(&modified_at)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;

        if is_new {
            added += 1;
        } else {
            updated += 1;
        }
    }

    // Remove entries whose files no longer exist or aren't in library folders.
    //
    // Only prune rows that live under a root we could actually read this pass.
    // Deleting a video row cascades to the owning device's favorites, watch
    // history and clips, so pruning a root that merely failed to mount would
    // silently destroy that state for every file on the drive.
    let mut removed = 0usize;
    for path in &existing_paths {
        let under_accessible_root = accessible_roots
            .iter()
            .any(|root| Path::new(path).starts_with(root));
        // Still configured, just unreadable this pass (unmounted drive) —
        // leave it alone. A row under no configured root at all means the user
        // removed that folder from the library, which *is* intentional, so it
        // still gets pruned.
        let still_configured = settings
            .video_folders
            .iter()
            .any(|root| Path::new(path).starts_with(root));
        if still_configured && !under_accessible_root {
            continue;
        }
        if !seen.contains(path.as_str()) {
            // Delete thumbnail file if it exists
            let thumb: Option<(Option<String>,)> =
                sqlx::query_as("SELECT thumbnail_path FROM videos WHERE path = ?")
                    .bind(path)
                    .fetch_optional(pool)
                    .await
                    .map_err(|e| e.to_string())?;
            if let Some((Some(tp),)) = thumb {
                let _ = std::fs::remove_file(&tp);
            }
            sqlx::query("DELETE FROM videos WHERE path = ?")
                .bind(path)
                .execute(pool)
                .await
                .map_err(|e| e.to_string())?;
            removed += 1;
        }
    }

    // Generate thumbnails in the background so the scan command returns now.
    let bg_pool = pool.clone();
    let bg_thumb_dir = thumb_dir.clone();
    tokio::spawn(async move {
        generate_missing_thumbnails(bg_pool, bg_thumb_dir).await;
    });

    Ok(ScanResult {
        scanned,
        added,
        updated,
        removed,
    })
}

/// Background pass: generate thumbnails for indexed files that don't have one
/// yet, with bounded parallelism. Each external tool runs in a blocking thread
/// under a hard timeout, so one slow/hung file can't stall the rest. Failed
/// files keep a NULL thumbnail_path and are retried cheaply on the next scan.
async fn generate_missing_thumbnails(pool: SqlitePool, thumb_dir: PathBuf) {
    let rows: Vec<(i64, String, Option<String>)> = match sqlx::query_as(
        "SELECT id, path, media_type FROM videos WHERE thumbnail_path IS NULL",
    )
    .fetch_all(&pool)
    .await
    {
        Ok(r) => r,
        Err(e) => {
            eprintln!("[scan] thumbnail pass: query failed: {e}");
            return;
        }
    };

    if rows.is_empty() {
        return;
    }

    // Cap concurrency: enough to keep cores busy, low enough that we don't
    // spawn a swarm of ffmpeg/LibreOffice processes (LibreOffice in
    // particular contends on its shared user-profile lock).
    let concurrency = std::thread::available_parallelism()
        .map(|n| n.get())
        .unwrap_or(4)
        .clamp(1, 4);
    let sem = std::sync::Arc::new(tokio::sync::Semaphore::new(concurrency));
    let mut tasks = tokio::task::JoinSet::new();

    for (id, path, media_type) in rows {
        let Ok(permit) = sem.clone().acquire_owned().await else {
            break;
        };
        let pool = pool.clone();
        let thumb_dir = thumb_dir.clone();
        tasks.spawn(async move {
            let _permit = permit;
            let file_path = PathBuf::from(&path);
            if !file_path.exists() {
                return;
            }
            let media_type = media_type.unwrap_or_else(|| "other".to_string());
            let td = thumb_dir.clone();
            let thumb =
                tokio::task::spawn_blocking(move || generate_thumbnail(&file_path, &td, &media_type))
                    .await
                    .ok()
                    .flatten();

            if let Some(tp) = thumb {
                let _ = sqlx::query("UPDATE videos SET thumbnail_path = ? WHERE id = ?")
                    .bind(&tp)
                    .bind(id)
                    .execute(&pool)
                    .await;
            }
        });
    }

    while tasks.join_next().await.is_some() {}
}

/// Query indexed library from database with pagination, filtering, sorting, search
pub async fn query_indexed_library(
    pool: &SqlitePool,
    query: LibraryQuery,
) -> Result<PaginatedIndexedLibrary, String> {
    let page = query.page.unwrap_or(1).max(1);
    let page_size = query.page_size.unwrap_or(12).clamp(1, 100);
    let offset = (page - 1) * page_size;

    let mut where_clauses: Vec<String> = Vec::new();
    let mut bind_values: Vec<String> = Vec::new();

    // Filter by media type
    if let Some(ref filter) = query.filter {
        match filter.as_str() {
            "Videos" => where_clauses.push("media_type = 'video'".into()),
            "Audio" => where_clauses.push("media_type = 'audio'".into()),
            "Images" => where_clauses.push("media_type = 'image'".into()),
            "Other" => where_clauses.push("media_type = 'other'".into()),
            _ => {}
        }
    }

    // Filter by folder path — recursive: every file under the folder,
    // including nested subfolders. (Previously this matched only direct
    // children, so selecting a folder whose media lived in subfolders —
    // e.g. lectures/<course>/*.mp4 — showed no video/audio at all.)
    if let Some(ref folder) = query.folder {
        if !folder.is_empty() {
            let prefix = if folder.ends_with('/') {
                folder.clone()
            } else {
                format!("{}/", folder)
            };
            where_clauses.push("path LIKE ? || '%'".into());
            bind_values.push(prefix);
        }
    }

    // Search
    if let Some(ref search) = query.search {
        if !search.is_empty() {
            where_clauses.push("LOWER(name) LIKE ?".into());
            bind_values.push(format!("%{}%", search.to_lowercase()));
        }
    }

    let where_sql = if where_clauses.is_empty() {
        String::new()
    } else {
        format!("WHERE {}", where_clauses.join(" AND "))
    };

    let is_most_viewed = query.sort_by.as_deref() == Some("Most Viewed");

    let order_sql = match query.sort_by.as_deref().unwrap_or("Name") {
        "Size" => "size DESC",
        "Date Modified" => "modified_at DESC",
        "Type" => "media_type ASC, name ASC",
        _ => "LOWER(name) ASC",
    };

    // Count total
    let count_sql = format!("SELECT COUNT(*) as cnt FROM videos {}", where_sql);
    let total: i64 = if bind_values.is_empty() {
        sqlx::query_scalar(&count_sql)
            .fetch_one(pool)
            .await
            .map_err(|e| e.to_string())?
    } else {
        let mut q = sqlx::query_scalar(&count_sql);
        for v in &bind_values {
            q = q.bind(v);
        }
        q.fetch_one(pool).await.map_err(|e| e.to_string())?
    };
    let total = total as usize;
    let total_pages = if total == 0 {
        1
    } else {
        total.div_ceil(page_size)
    };

    // Fetch page. "Most Viewed" ranks by distinct-device watch_history count,
    // which needs a join + group-by; only `id` collides between the two
    // tables, so it's the only column that needs a `v.` qualifier — the
    // where-clause columns (media_type/path/name) are unambiguous either way.
    let select_sql = if is_most_viewed {
        format!(
            "SELECT v.id, v.path, v.name, v.library_folder, v.size, v.mime_type, v.media_type, v.thumbnail_path, v.modified_at, v.indexed_at
             FROM videos v LEFT JOIN watch_history h ON h.video_id = v.id
             {} GROUP BY v.id ORDER BY COUNT(h.id) DESC, LOWER(v.name) ASC LIMIT ? OFFSET ?",
            where_sql
        )
    } else {
        format!(
            "SELECT id, path, name, library_folder, size, mime_type, media_type, thumbnail_path, modified_at, indexed_at
             FROM videos {} ORDER BY {} LIMIT ? OFFSET ?",
            where_sql, order_sql
        )
    };

    type Row = (
        i64,
        String,
        String,
        Option<String>,
        i64,
        Option<String>,
        Option<String>,
        Option<String>,
        Option<String>,
        Option<String>,
    );
    let map_row = |(
        id,
        path,
        name,
        library_folder,
        size,
        mime_type,
        media_type,
        thumbnail_path,
        modified_at,
        indexed_at,
    ): Row| {
        IndexedMedia {
            id,
            path,
            name,
            library_folder,
            size,
            mime_type,
            media_type,
            thumbnail_path,
            modified_at,
            indexed_at,
        }
    };

    let items: Vec<IndexedMedia> = if bind_values.is_empty() {
        sqlx::query_as::<_, Row>(&select_sql)
            .bind(page_size as i64)
            .bind(offset as i64)
            .fetch_all(pool)
            .await
            .map_err(|e| e.to_string())?
            .into_iter()
            .map(map_row)
            .collect()
    } else {
        let mut q = sqlx::query_as::<_, Row>(&select_sql);
        for v in &bind_values {
            q = q.bind(v);
        }
        q.bind(page_size as i64)
            .bind(offset as i64)
            .fetch_all(pool)
            .await
            .map_err(|e| e.to_string())?
            .into_iter()
            .map(map_row)
            .collect()
    };

    Ok(PaginatedIndexedLibrary {
        items,
        total,
        page,
        page_size,
        total_pages,
    })
}

/// List every row of the shared `videos` table — the indexed media library
/// that already backs History, Favorites, Playlists and the desktop's own
/// Library page (via `query_indexed_library`), just not previously reachable
/// over HTTP. A row exists for anything the desktop has scanned (Tauri-only
/// `scan_library`) OR anything Android has ever streamed at least one
/// progress update for (`ensure_video_id` upserts on first playback), so
/// this is populated well before a desktop-side scan on a typical device.
///
/// Unlike `query_indexed_library` (Tauri-only, trusted local caller) this is
/// reachable from any paired device, so results are filtered to paths still
/// inside a *currently* configured/accessible library root — a root removed
/// from settings after indexing must not leak its old contents.
pub async fn list_all_videos(
    pool: &SqlitePool,
    allowed_roots: &[String],
) -> Result<Vec<VideoLibraryEntry>, String> {
    let rows: Vec<(
        i64,
        String,
        String,
        i64,
        Option<String>,
        Option<String>,
        Option<f64>,
        Option<String>,
        Option<String>,
    )> = sqlx::query_as(
        "SELECT id, path, name, size, mime_type, media_type, duration_secs, thumbnail_path, modified_at
         FROM videos ORDER BY LOWER(name) ASC LIMIT 5000",
    )
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .filter_map(
            |(
                _id,
                path,
                name,
                size,
                mime_type,
                media_type,
                duration_secs,
                thumbnail_path,
                modified_at,
            )| {
                let canonical = std::fs::canonicalize(&path).ok()?;
                if !crate::features::media::handlers::is_path_allowed(&canonical, allowed_roots) {
                    return None;
                }
                Some(VideoLibraryEntry {
                    id: path.clone(),
                    path,
                    name,
                    size,
                    mime_type,
                    media_type,
                    duration_secs,
                    thumbnail_path,
                    modified_at,
                })
            },
        )
        .collect())
}

/// Most-viewed videos, ranked by number of distinct devices with watch-history
/// on that video (one `watch_history` row per device+video, upserted on every
/// progress update — see `history::service::record_watch_progress`).
pub async fn get_most_viewed(
    pool: &SqlitePool,
    limit: usize,
) -> Result<Vec<crate::features::media::domain::MostViewedMedia>, String> {
    let limit = limit.clamp(1, 50);

    let rows: Vec<(i64, String, String, Option<String>, Option<String>, i64)> = sqlx::query_as(
        "SELECT v.id, v.path, v.name, v.media_type, v.thumbnail_path, COUNT(h.id) as view_count
         FROM videos v
         JOIN watch_history h ON h.video_id = v.id
         GROUP BY v.id
         ORDER BY view_count DESC, LOWER(v.name) ASC
         LIMIT ?",
    )
    .bind(limit as i64)
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(id, path, name, media_type, thumbnail_path, view_count)| {
                crate::features::media::domain::MostViewedMedia {
                    id,
                    path,
                    name,
                    media_type,
                    thumbnail_path,
                    view_count,
                }
            },
        )
        .collect())
}

/// Get all library folders: combines configured folders (from settings) with indexed stats (from DB).
/// Each folder reports whether it is currently accessible (mounted/readable).
pub async fn get_library_folders(pool: &SqlitePool) -> Result<Vec<LibraryFolder>, String> {
    // Get indexed stats from DB
    let rows: Vec<(String, i64, i64)> = sqlx::query_as(
        "SELECT library_folder, COUNT(*) as cnt, COALESCE(SUM(size), 0) as total_size
         FROM videos
         WHERE library_folder IS NOT NULL AND library_folder != ''
         GROUP BY library_folder
         ORDER BY library_folder ASC",
    )
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    let mut indexed: std::collections::HashMap<String, (i64, i64)> = rows
        .into_iter()
        .map(|(path, count, size)| (path, (count, size)))
        .collect();

    // Get configured video folders from settings
    let settings = crate::features::settings::domain::Settings::load();
    let mut result = Vec::new();

    for folder in &settings.video_folders {
        let (file_count, total_size) = indexed.remove(folder).unwrap_or((0, 0));
        let accessible = std::path::Path::new(folder).is_dir();
        let name = std::path::Path::new(folder)
            .file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .to_string();
        result.push(LibraryFolder {
            path: folder.clone(),
            name,
            file_count: file_count as usize,
            total_size,
            accessible,
        });
    }

    // Include any indexed folders not in current settings (e.g., folder was removed from settings but still indexed)
    for (path, (count, size)) in indexed {
        let accessible = std::path::Path::new(&path).is_dir();
        let name = std::path::Path::new(&path)
            .file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .to_string();
        result.push(LibraryFolder {
            path,
            name,
            file_count: count as usize,
            total_size: size,
            accessible,
        });
    }

    result.sort_by(|a, b| a.path.cmp(&b.path));
    Ok(result)
}

/// Get immediate subfolders under a given parent path, with file counts and sizes.
/// Scans the indexed `videos` table for paths that start with `parent_path/`.
pub async fn get_subfolders(
    pool: &SqlitePool,
    parent_path: &str,
) -> Result<Vec<LibrarySubfolder>, String> {
    // Ensure parent_path ends with /
    let prefix = if parent_path.ends_with('/') {
        parent_path.to_string()
    } else {
        format!("{}/", parent_path)
    };
    // Get all paths under this prefix
    let rows: Vec<(String, i64)> =
        sqlx::query_as("SELECT path, size FROM videos WHERE path LIKE ? || '%'")
            .bind(&prefix)
            .fetch_all(pool)
            .await
            .map_err(|e| e.to_string())?;

    // Group by immediate child directory
    let mut folder_stats: std::collections::HashMap<String, (usize, i64)> =
        std::collections::HashMap::new();

    for (path, size) in &rows {
        // LIKE also matches other folders (`_` and `%` are wildcards, case is
        // ignored), and slicing those by length can panic.
        let Some(relative) = path.strip_prefix(&prefix) else {
            continue;
        };
        // Check if there's a / in the relative path (meaning it's in a subfolder)
        if let Some(slash_pos) = relative.find('/') {
            let subfolder_name = &relative[..slash_pos];
            let entry = folder_stats
                .entry(subfolder_name.to_string())
                .or_insert((0, 0));
            entry.0 += 1;
            entry.1 += size;
        }
        // Files directly in parent are not subfolders, skip them
    }

    let mut result: Vec<LibrarySubfolder> = folder_stats
        .into_iter()
        .map(|(name, (file_count, total_size))| {
            let path = format!("{}{}", prefix, name);
            LibrarySubfolder {
                name,
                path,
                file_count,
                total_size,
            }
        })
        .collect();

    result.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()));
    Ok(result)
}

/// Get dashboard statistics from the database
pub async fn get_dashboard_stats(
    pool: &SqlitePool,
    device_id: &str,
) -> Result<DashboardStats, String> {
    let total_videos: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM videos WHERE media_type = 'video'")
            .fetch_one(pool)
            .await
            .map_err(|e| e.to_string())?;
    let total_audio: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM videos WHERE media_type = 'audio'")
            .fetch_one(pool)
            .await
            .map_err(|e| e.to_string())?;
    let total_images: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM videos WHERE media_type = 'image'")
            .fetch_one(pool)
            .await
            .map_err(|e| e.to_string())?;
    let total_media: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM videos")
        .fetch_one(pool)
        .await
        .map_err(|e| e.to_string())?;
    let total_favorites: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM device_favorites WHERE device_id = ?")
            .bind(device_id)
            .fetch_one(pool)
            .await
            .map_err(|e| e.to_string())?;
    let total_size: Option<i64> = sqlx::query_scalar("SELECT COALESCE(SUM(size), 0) FROM videos")
        .fetch_one(pool)
        .await
        .map_err(|e| e.to_string())?;

    Ok(DashboardStats {
        total_videos: total_videos as usize,
        total_audio: total_audio as usize,
        total_images: total_images as usize,
        total_media: total_media as usize,
        total_favorites: total_favorites as usize,
        total_size_bytes: total_size.unwrap_or(0),
    })
}

/// Get recent watch history entries joined with video info
pub async fn get_recent_history(
    pool: &SqlitePool,
    device_id: &str,
    limit: usize,
) -> Result<Vec<RecentHistoryEntry>, String> {
    let rows: Vec<(String, String, f64, Option<f64>, String)> = sqlx::query_as(
        "SELECT v.name, v.path, h.progress_secs, v.duration_secs, h.watched_at
         FROM watch_history h
         JOIN videos v ON v.id = h.video_id
         WHERE h.device_id = ?
         ORDER BY h.watched_at DESC
         LIMIT ?",
    )
    .bind(device_id)
    .bind(limit as i64)
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(video_name, video_path, progress_secs, duration_secs, watched_at)| {
                RecentHistoryEntry {
                    video_name,
                    video_path,
                    progress_secs,
                    duration_secs,
                    watched_at,
                }
            },
        )
        .collect())
}

/// Get metadata for a video file
pub fn get_video_info(video_path: &str) -> Result<VideoInfo, String> {
    let path = PathBuf::from(video_path);
    if !path.exists() {
        return Err("File not found".into());
    }

    let metadata = std::fs::metadata(&path).map_err(|e| e.to_string())?;
    let name = path
        .file_name()
        .unwrap_or_default()
        .to_string_lossy()
        .to_string();
    let mime_type = mime_guess::from_path(&path)
        .first()
        .map(|m| m.to_string())
        .unwrap_or_else(|| "application/octet-stream".into());

    Ok(VideoInfo {
        path: video_path.to_string(),
        name,
        size: metadata.len(),
        mime_type,
    })
}

/// Probe a video file's duration, resolution, codec, subtitle tracks, and
/// chapter markers via a single `ffprobe` call, for the Android player's
/// Video Info / Subtitles / Chapters screens (`GET /api/v1/videos/:id`).
///
/// Chapters are Matroska/MP4 container-level metadata (Matroska:
/// `Chapters` → `EditionEntry` → `ChapterAtom` → `ChapterTimeStart` /
/// `ChapterDisplay` → `ChapterString`) that `ffprobe -show_chapters`
/// resolves for us without needing a dedicated Matroska parser — ffmpeg is
/// already a hard dependency for thumbnailing/transcoding elsewhere in this
/// module, so shelling out keeps this consistent with the rest of the file
/// instead of adding a new crate.
///
/// If ffprobe is missing or fails, this degrades gracefully: duration/
/// resolution/codec come back empty/zero and subtitles/chapters come back
/// as empty lists, rather than failing the whole request (the file's basic
/// name/size/existence is still returned).
pub fn probe_video_metadata(video_path: &str) -> Result<VideoInfoResponse, String> {
    let path = PathBuf::from(video_path);
    if !path.exists() {
        return Err("File not found".into());
    }

    let metadata = std::fs::metadata(&path).map_err(|e| e.to_string())?;
    let name = path
        .file_name()
        .unwrap_or_default()
        .to_string_lossy()
        .to_string();

    let (duration, resolution, codec, subtitles, chapters) = match tools::FFPROBE.run_sync(&[
        tools::MEDIA_INPUT_ARGS[0],
        tools::MEDIA_INPUT_ARGS[1],
        tools::MEDIA_INPUT_ARGS[2],
        tools::MEDIA_INPUT_ARGS[3],
        "-v",
        "quiet",
        "-print_format",
        "json",
        "-show_format",
        "-show_streams",
        "-show_chapters",
        video_path,
    ]) {
        Ok(out) => parse_ffprobe_output(&out.stdout_string()),
        Err(_) => (0, String::new(), String::new(), Vec::new(), Vec::new()),
    };

    Ok(VideoInfoResponse {
        path: video_path.to_string(),
        name,
        duration,
        resolution,
        codec,
        size: metadata.len(),
        subtitles,
        chapters,
    })
}

/// Parse `ffprobe -show_format -show_streams -show_chapters` JSON output
/// into `(duration_ms, resolution, codec, subtitles, chapters)`. Any
/// individual field that's missing or malformed is skipped rather than
/// failing the whole parse.
fn parse_ffprobe_output(
    stdout: &str,
) -> (i64, String, String, Vec<VideoSubtitleTrack>, Vec<VideoChapter>) {
    let json: serde_json::Value = match serde_json::from_str(stdout) {
        Ok(v) => v,
        Err(_) => return (0, String::new(), String::new(), Vec::new(), Vec::new()),
    };

    let secs_to_ms = |s: &str| s.parse::<f64>().ok().map(|secs| (secs * 1000.0).round() as i64);

    let duration_ms = json["format"]["duration"]
        .as_str()
        .and_then(secs_to_ms)
        .unwrap_or(0);

    let mut resolution = String::new();
    let mut codec = String::new();
    let mut subtitles = Vec::new();

    if let Some(streams) = json["streams"].as_array() {
        for stream in streams {
            match stream["codec_type"].as_str().unwrap_or("") {
                "video" if resolution.is_empty() => {
                    let width = stream["width"].as_i64().unwrap_or(0);
                    let height = stream["height"].as_i64().unwrap_or(0);
                    if width > 0 && height > 0 {
                        resolution = format!("{}x{}", width, height);
                    }
                    codec = stream["codec_name"].as_str().unwrap_or("").to_string();
                }
                "subtitle" => {
                    let index = stream["index"].as_i64().unwrap_or(0) as i32;
                    let language = stream["tags"]["language"]
                        .as_str()
                        .unwrap_or("und")
                        .to_string();
                    let label = stream["tags"]["title"]
                        .as_str()
                        .map(|s| s.to_string())
                        .unwrap_or_else(|| language.clone());
                    let is_default = stream["disposition"]["default"].as_i64().unwrap_or(0) == 1;
                    let is_forced = stream["disposition"]["forced"].as_i64().unwrap_or(0) == 1;
                    subtitles.push(VideoSubtitleTrack {
                        index,
                        language,
                        label,
                        is_default,
                        is_forced,
                    });
                }
                _ => {}
            }
        }
    }

    let mut chapters = Vec::new();
    if let Some(chapter_array) = json["chapters"].as_array() {
        for (i, chapter) in chapter_array.iter().enumerate() {
            let start_time = chapter["start_time"]
                .as_str()
                .and_then(secs_to_ms)
                .unwrap_or(0);
            let end_time = chapter["end_time"]
                .as_str()
                .and_then(secs_to_ms)
                .unwrap_or(start_time);
            let title = chapter["tags"]["title"]
                .as_str()
                .filter(|s| !s.trim().is_empty())
                .map(|s| s.to_string())
                .unwrap_or_else(|| format!("Chapter {}", i + 1));
            chapters.push(VideoChapter {
                title,
                start_time,
                end_time,
                thumbnail_url: None,
            });
        }
    }

    (duration_ms, resolution, codec, subtitles, chapters)
}
