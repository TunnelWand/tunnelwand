use super::domain::*;
use super::service;
use crate::shared::tools;
use std::fs;

// =============================================================================
// Domain Tests
// =============================================================================

#[test]
fn test_file_entry_creation() {
    let entry = FileEntry {
        name: "test.mp4".to_string(),
        path: "/tmp/test.mp4".to_string(),
        is_dir: false,
        size: 1024,
        mime_type: Some("video/mp4".to_string()),
        modified: Some("2024-01-01 12:00".to_string()),
    };
    assert_eq!(entry.name, "test.mp4");
    assert!(!entry.is_dir);
    assert_eq!(entry.size, 1024);
}

#[test]
fn test_video_info_creation() {
    let info = VideoInfo {
        path: "/tmp/video.mp4".to_string(),
        name: "video.mp4".to_string(),
        size: 2048,
        mime_type: "video/mp4".to_string(),
    };
    assert_eq!(info.name, "video.mp4");
    assert_eq!(info.mime_type, "video/mp4");
}

// =============================================================================
// Service Tests
// =============================================================================

#[test]
fn test_list_folder_contents() {
    let dir = tempfile::tempdir().unwrap();
    let dir_path = dir.path().to_string_lossy().to_string();

    // Create test files and directories
    fs::create_dir(dir.path().join("subdir")).unwrap();
    fs::write(dir.path().join("file_b.txt"), "content").unwrap();
    fs::write(dir.path().join("file_a.txt"), "content").unwrap();

    let entries = service::list_folder_contents(&dir_path).unwrap();
    assert_eq!(entries.len(), 3);

    // Directories should come first
    assert!(entries[0].is_dir);
    assert_eq!(entries[0].name, "subdir");

    // Then files sorted alphabetically
    assert!(!entries[1].is_dir);
    assert_eq!(entries[1].name, "file_a.txt");
    assert_eq!(entries[2].name, "file_b.txt");
}

#[test]
fn test_list_folder_nonexistent() {
    let result = service::list_folder_contents("/nonexistent/path/that/doesnt/exist");
    assert!(result.is_err());
    assert!(result.unwrap_err().contains("PATH_NOT_FOUND"));
}

#[test]
fn test_get_video_info() {
    let dir = tempfile::tempdir().unwrap();
    let file_path = dir.path().join("test_video.mp4");
    fs::write(&file_path, "fake video content").unwrap();

    let info = service::get_video_info(&file_path.to_string_lossy()).unwrap();
    assert_eq!(info.name, "test_video.mp4");
    assert_eq!(info.mime_type, "video/mp4");
    assert!(info.size > 0);
}

#[test]
fn test_get_video_info_nonexistent() {
    let result = service::get_video_info("/nonexistent/video.mp4");
    assert!(result.is_err());
    assert!(result.unwrap_err().contains("File not found"));
}

#[test]
fn test_mime_type_detection() {
    let dir = tempfile::tempdir().unwrap();

    // Create files with different extensions
    let mp4 = dir.path().join("video.mp4");
    let mkv = dir.path().join("video.mkv");
    let txt = dir.path().join("notes.txt");

    fs::write(&mp4, "content").unwrap();
    fs::write(&mkv, "content").unwrap();
    fs::write(&txt, "content").unwrap();

    let info = service::get_video_info(&mp4.to_string_lossy()).unwrap();
    assert_eq!(info.mime_type, "video/mp4");

    let info = service::get_video_info(&mkv.to_string_lossy()).unwrap();
    assert!(info.mime_type.contains("matroska") || info.mime_type.contains("video"));

    let info = service::get_video_info(&txt.to_string_lossy()).unwrap();
    assert!(info.mime_type.contains("text"));
}

// =============================================================================
// probe_video_metadata (ffprobe-backed: duration/resolution/codec/chapters)
// =============================================================================
//
// These generate tiny synthetic clips with ffmpeg (same tool already
// required for thumbnailing/transcoding elsewhere in this module) and skip
// gracefully if ffmpeg/ffprobe aren't on PATH, so this test module doesn't
// hard-fail on a machine without them installed.

fn media_tools_available() -> bool {
    tools::FFMPEG.run_sync(&["-version"]).is_ok() && tools::FFPROBE.run_sync(&["-version"]).is_ok()
}

#[test]
fn test_probe_video_metadata_with_chapters() {
    if !media_tools_available() {
        eprintln!("skipping: ffmpeg/ffprobe not on PATH");
        return;
    }
    let dir = tempfile::tempdir().unwrap();
    let mkv_path = dir.path().join("chaptered.mkv");
    let chap_meta_path = dir.path().join("chapters.txt");

    fs::write(
        &chap_meta_path,
        ";FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=0\nEND=1000\ntitle=Intro\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=1000\nEND=2000\ntitle=Main\n",
    )
    .unwrap();

    let chap_meta_str = chap_meta_path.to_string_lossy();
    let mkv_path_str = mkv_path.to_string_lossy();
    let result = tools::FFMPEG.run_sync(&[
        "-hide_banner",
        "-v",
        "error",
        "-y",
        "-nostdin",
        "-f",
        "lavfi",
        "-i",
        "testsrc=size=320x240:rate=10",
        "-i",
        &chap_meta_str,
        "-map_metadata",
        "1",
        "-t",
        "2",
        "-c:v",
        "libx264",
        "-preset",
        "ultrafast",
        "-pix_fmt",
        "yuv420p",
        &mkv_path_str,
    ]);
    assert!(
        result.is_ok(),
        "ffmpeg failed to generate test fixture: {:?}",
        result.err()
    );

    let info = service::probe_video_metadata(&mkv_path.to_string_lossy()).unwrap();
    assert_eq!(info.name, "chaptered.mkv");
    assert!(info.duration > 0, "expected a nonzero duration");
    assert_eq!(info.resolution, "320x240");
    assert!(!info.codec.is_empty());
    assert_eq!(info.chapters.len(), 2);
    assert_eq!(info.chapters[0].title, "Intro");
    assert_eq!(info.chapters[0].start_time, 0);
    assert_eq!(info.chapters[0].end_time, 1000);
    assert_eq!(info.chapters[1].title, "Main");
    assert_eq!(info.chapters[1].start_time, 1000);
    assert_eq!(info.chapters[1].end_time, 2000);
}

#[test]
fn test_probe_video_metadata_without_chapters() {
    if !media_tools_available() {
        eprintln!("skipping: ffmpeg/ffprobe not on PATH");
        return;
    }
    let dir = tempfile::tempdir().unwrap();
    let mp4_path = dir.path().join("plain.mp4");

    let mp4_path_str = mp4_path.to_string_lossy();
    let result = tools::FFMPEG.run_sync(&[
        "-hide_banner",
        "-v",
        "error",
        "-y",
        "-nostdin",
        "-f",
        "lavfi",
        "-i",
        "testsrc=size=320x240:rate=10",
        "-t",
        "1",
        "-c:v",
        "libx264",
        "-preset",
        "ultrafast",
        "-pix_fmt",
        "yuv420p",
        &mp4_path_str,
    ]);
    assert!(
        result.is_ok(),
        "ffmpeg failed to generate test fixture: {:?}",
        result.err()
    );

    let info = service::probe_video_metadata(&mp4_path.to_string_lossy()).unwrap();
    assert!(info.duration > 0);
    assert_eq!(info.resolution, "320x240");
    // No chapters embedded — must be an empty list, not an error.
    assert!(info.chapters.is_empty());
}

#[test]
fn test_probe_video_metadata_nonexistent() {
    let result = service::probe_video_metadata("/nonexistent/video.mkv");
    assert!(result.is_err());
    assert!(result.unwrap_err().contains("File not found"));
}

#[tokio::test]
async fn subfolders_ignore_folders_that_only_match_as_a_pattern() {
    let dir = tempfile::tempdir().unwrap();
    let pool = crate::shared::database::Database::new(&dir.path().join("t.db"))
        .await
        .unwrap()
        .pool;
    // `_` in the parent is a wildcard to LIKE.
    for path in ["/m/a_b/in/x.mp4", "/m/aXb/other/y.mp4"] {
        sqlx::query("INSERT INTO videos (path, name) VALUES (?1, ?1)")
            .bind(path)
            .execute(&pool)
            .await
            .unwrap();
    }

    let folders = crate::features::media::service::get_subfolders(&pool, "/m/a_b")
        .await
        .unwrap();

    let names: Vec<_> = folders.iter().map(|f| f.name.as_str()).collect();
    assert_eq!(names, ["in"]);
}
