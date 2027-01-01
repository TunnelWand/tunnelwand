//! What a phone can reach on disk, and what a file in the library can do.

use super::harness::{Phone, TestServer};
use crate::features::media::{commands::opens_as_media, service::walk_dir};
use crate::features::server::media_lookup::lookup_video_id;
use crate::shared::tools;
use std::path::Path;

fn write(path: &Path, content: &[u8]) -> String {
    std::fs::create_dir_all(path.parent().unwrap()).unwrap();
    std::fs::write(path, content).unwrap();
    std::fs::canonicalize(path).unwrap().to_string_lossy().into_owned()
}

async fn phone(server: &TestServer) -> Phone {
    server.pair("phone", "secret-of-the-phone-01").await
}

async fn index(server: &TestServer, id: i64, path: &str) {
    sqlx::query("INSERT INTO videos (id, path, name, size) VALUES (?, ?, 'v.mp4', 1)")
        .bind(id)
        .bind(path)
        .execute(&server.pool().await)
        .await
        .unwrap();
}

async fn stream_status(server: &TestServer, phone: &Phone, path: &str) -> u16 {
    let encoded: String = path.bytes().map(|b| format!("%{b:02X}")).collect();
    server
        .status_of_get(&format!("/api/v1/video/{encoded}"), &phone.token)
        .await
}

/// F5, F24, F47, F63, F64: outside the library, "exists" and "missing" look
/// the same, so a phone cannot map the desktop.
#[tokio::test]
async fn paths_outside_the_library_all_answer_alike() {
    let server = TestServer::start().await;
    let phone = phone(&server).await;
    let outside = write(&server.dir.path().join("outside.mp4"), b"x");
    let missing = server.dir.path().join("nope.mp4").to_string_lossy().into_owned();
    let traversal = format!("{}/../outside.mp4", server.library().display());

    for path in [&outside, &missing, &traversal, &r"\\attacker\share\a.mp4".to_string()] {
        assert_eq!(stream_status(&server, &phone, path).await, 403, "{path}");
        for route in ["/api/v1/browse?path=", "/api/v1/thumbnail?path="] {
            let response = server
                .client
                .get(format!("{}{}", server.base, route.split('?').next().unwrap()))
                .query(&[("path", path)])
                .bearer_auth(&phone.token)
                .send()
                .await
                .unwrap();
            assert_eq!(response.status(), 403, "{route}{path}");
        }
    }
}

/// F27: hidden files and the app's own data are never served.
#[tokio::test]
async fn private_files_inside_a_shared_folder_are_refused() {
    let server = TestServer::start().await;
    let phone = phone(&server).await;
    let hidden = write(&server.library().join(".ssh/id_rsa"), b"key");
    let app_data = write(&server.library().join("com.tunnelwand.desktop/tls-key.pem"), b"key");
    let movie = write(&server.library().join("movie.mp4"), b"movie");

    assert_eq!(stream_status(&server, &phone, &hidden).await, 403);
    assert_eq!(stream_status(&server, &phone, &app_data).await, 403);
    assert_eq!(stream_status(&server, &phone, &movie).await, 200);
}

/// F3, F9, F10, F46, F50, F52, F53, F54, F59: a folder that is no longer
/// shared stays unreachable even though its rows are still indexed.
#[tokio::test]
async fn unshared_files_are_unreachable_by_row_id() {
    let server = TestServer::start().await;
    let phone = phone(&server).await;
    let removed = write(&server.dir.path().join("removed/old.mp4"), b"x");
    index(&server, 7, &removed).await;
    let thumbs = server.dir.path().join("data/thumbnails");
    let thumb = write(&thumbs.join("t.jpg"), b"jpg");
    sqlx::query("UPDATE videos SET thumbnail_path = ? WHERE id = 7")
        .bind(thumbs.join("t.jpg").to_string_lossy().into_owned())
        .execute(&server.pool().await)
        .await
        .unwrap();
    for sql in [
        "INSERT INTO watch_history (device_id, video_id, progress_secs) VALUES ('phone', 7, 3.0)",
        "INSERT INTO device_favorites (device_id, video_id) VALUES ('phone', 7)",
    ] {
        sqlx::query(sql).execute(&server.pool().await).await.unwrap();
    }

    let roots = vec![server.library().to_string_lossy().into_owned()];
    let pool = server.pool().await;
    assert_eq!(lookup_video_id(&pool, "7", &roots).await.unwrap(), None);

    for route in [
        "/api/v1/history",
        "/api/v1/history/recent",
        "/api/v1/history/continue",
        "/api/v1/favorites",
        "/api/v1/history/progress?video_id=7",
    ] {
        let body = server
            .client
            .get(format!("{}{route}", server.base))
            .bearer_auth(&phone.token)
            .send()
            .await
            .unwrap()
            .text()
            .await
            .unwrap();
        assert!(!body.contains("old.mp4"), "{route}: {body}");
    }

    let thumbnail = server
        .client
        .get(format!("{}/api/v1/thumbnail", server.base))
        .query(&[("path", &thumb)])
        .bearer_auth(&phone.token)
        .send()
        .await
        .unwrap();
    assert_eq!(thumbnail.status(), 403);

    for body in [
        serde_json::json!({ "video_id": 7, "title": "t", "start_secs": 0, "end_secs": 1 }),
    ] {
        let response = server
            .client
            .post(format!("{}/api/v1/clips", server.base))
            .bearer_auth(&phone.token)
            .json(&body)
            .send()
            .await
            .unwrap();
        assert_eq!(response.status(), 403);
    }
    let session = server
        .client
        .post(format!("{}/api/v1/syncplay/sessions", server.base))
        .bearer_auth(&phone.token)
        .json(&serde_json::json!({ "video_id": "7" }))
        .send()
        .await
        .unwrap();
    assert_eq!(session.status(), 403);
}

/// F28: the scan neither loops through nor escapes by symlinks.
#[cfg(unix)]
#[tokio::test]
async fn the_scan_does_not_follow_symlinks_out_of_the_library() {
    use std::os::unix::fs::symlink;
    let dir = tempfile::tempdir().unwrap();
    let library = dir.path().join("library");
    write(&library.join("real.mp4"), b"x");
    write(&dir.path().join("private/secret.mp4"), b"x");
    symlink(dir.path().join("private"), library.join("folder-link")).unwrap();
    symlink(dir.path().join("private/secret.mp4"), library.join("file-link.mp4")).unwrap();
    symlink(&library, library.join("loop")).unwrap();

    let mut files = Vec::new();
    walk_dir(&library.to_string_lossy(), &library, 0, &mut files);
    assert_eq!(files, vec![library.join("real.mp4")]);
}

/// F1, F26: only media and documents go to the system's default handler.
#[test]
fn programs_and_scripts_are_not_opened() {
    for name in ["a.exe", "a.bat", "a.lnk", "a.desktop", "a.sh", "a.jar", "a.svg", "a.html", "a"] {
        assert!(!opens_as_media(name), "{name}");
    }
    for name in ["a.mp4", "a.MKV", "a.mp3", "a.jpg", "a.pdf", "a.docx"] {
        assert!(opens_as_media(name), "{name}");
    }
}

/// F1: Windows must not route file names through `cmd.exe`.
#[test]
fn windows_open_does_not_use_the_shell() {
    let source = include_str!("../features/platform/windows.rs");
    assert!(!source.contains("tools::CMD"));
    assert!(!source.contains("\"/c\""));
}

/// F29: tools are not picked up from folders any local user can create.
#[test]
fn tools_are_not_loaded_from_world_creatable_folders() {
    let source = include_str!("../shared/tools.rs");
    assert!(!source.contains(r"C:\ffmpeg"));
    assert!(!source.contains(r"C:\poppler"));
}

/// F101: a playlist dressed up as a video cannot pull in other files.
#[tokio::test]
async fn a_disguised_playlist_is_not_followed() {
    if tools::FFMPEG.locate().is_none() {
        eprintln!("skipped: ffmpeg is not installed");
        return;
    }
    let dir = tempfile::tempdir().unwrap();
    let segment = dir.path().join("outside.ts");
    tools::FFMPEG
        .run_sync(&[
            "-f", "lavfi", "-i", "testsrc=duration=1:size=64x64:rate=5", "-f", "mpegts", "-y",
            &segment.to_string_lossy(),
        ])
        .unwrap();
    let playlist = write(
        &dir.path().join("movie.mp4"),
        format!(
            "#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:1,\n{}\n#EXT-X-ENDLIST\n",
            segment.display()
        )
        .as_bytes(),
    );
    let out = dir.path().join("out.mp4").to_string_lossy().into_owned();
    let mut args = tools::MEDIA_INPUT_ARGS.to_vec();
    args.extend(["-i", &playlist, "-y", &out]);
    assert!(tools::FFMPEG.run_sync(&args).is_err());

    // The same guard still reads real media.
    let mut args = tools::MEDIA_INPUT_ARGS.to_vec();
    let segment = segment.to_string_lossy().into_owned();
    args.extend(["-i", &segment, "-y", &out]);
    tools::FFMPEG.run_sync(&args).unwrap();
}

/// F11, F17, F43, F45, F88, F91, F92: clips are named by the server, bounded,
/// owned, and leave a record.
#[tokio::test]
async fn clips_are_private_to_the_phone_that_made_them() {
    let server = TestServer::start().await;
    let owner = phone(&server).await;
    let other = server.pair("other", "secret-of-the-other-01").await;
    let movie = write(&server.library().join("movie.mp4"), b"movie");
    let create = |end: f64| {
        server
            .client
            .post(format!("{}/api/v1/clips", server.base))
            .bearer_auth(&owner.token)
            .json(&serde_json::json!({
                "video_path": movie, "title": "../../a&calc&b", "start_secs": 0, "end_secs": end
            }))
            .send()
    };

    assert!(!create(1e9).await.unwrap().status().is_success());
    let clip: serde_json::Value = create(1.0).await.unwrap().json().await.unwrap();
    let id = clip["id"].as_i64().unwrap();
    assert!(clip["output_path"].is_null());
    let (stored,): (String,) = sqlx::query_as("SELECT output_path FROM clips WHERE id = ?")
        .bind(id)
        .fetch_one(&server.pool().await)
        .await
        .unwrap();
    assert_eq!(Path::new(&stored).parent().unwrap(), server.dir.path().join("data/clips"));
    assert!(!stored.contains("calc"));

    let listed: serde_json::Value = server
        .client
        .get(format!("{}/api/v1/clips", server.base))
        .bearer_auth(&other.token)
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert_eq!(listed.as_array().unwrap().len(), 0);
    for request in [
        server.client.delete(format!("{}/api/v1/clips/{id}", server.base)),
        server.client.get(format!("{}/api/v1/clips/{id}/stream", server.base)),
    ] {
        let response = request.bearer_auth(&other.token).send().await.unwrap();
        assert_eq!(response.status(), 404);
    }
}

/// F66, F68, F79, F89, F94: a reset removes the previous owner's files and rows.
#[tokio::test]
async fn a_profile_reset_leaves_nothing_behind() {
    let server = TestServer::start().await;
    phone(&server).await;
    let data = server.dir.path().join("data");
    let scan = write(&data.join("documents/scan.jpg"), b"x");
    let clip = write(&data.join("clips/clip.mp4"), b"x");
    index(&server, 1, &write(&server.library().join("v.mp4"), b"x")).await;
    crate::features::documents::service::save_scanned_page(
        &server.pool().await,
        &data,
        "phone",
        "id card",
        vec![1],
    )
    .await
    .unwrap();

    crate::features::settings::commands::wipe_profile_data(&server.state)
        .await
        .unwrap();

    assert!(!Path::new(&scan).exists() && !Path::new(&clip).exists());
    for table in ["documents", "videos", "paired_devices", "refresh_tokens"] {
        let rows: i64 = sqlx::query_scalar(&format!("SELECT COUNT(*) FROM {table}"))
            .fetch_one(&server.pool().await)
            .await
            .unwrap();
        assert_eq!(rows, 0, "{table}");
    }
}

/// F75, F78, F83, F87, F100: other local users cannot read the app's data.
#[cfg(unix)]
#[tokio::test]
async fn the_data_directory_is_owner_only() {
    use std::os::unix::fs::PermissionsExt;
    let server = TestServer::start().await;
    let mode = std::fs::metadata(server.dir.path().join("data"))
        .unwrap()
        .permissions()
        .mode();
    assert_eq!(mode & 0o077, 0);
}
