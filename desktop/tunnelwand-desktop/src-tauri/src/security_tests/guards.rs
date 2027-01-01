//! The rest of the audit's findings. Where the code needs a Tauri window or a
//! race to drive, the test pins the guard in the source; removing it fails here.

use super::harness::TestServer;

/// The text of one function, from its name to the next top-level item.
fn function<'a>(source: &'a str, name: &str) -> &'a str {
    let start = source.find(&format!("fn {name}(")).expect(name);
    let rest = &source[start..];
    &rest[..rest.find("\n}\n").expect(name)]
}

/// F38: the loopback player URL is unguessable and unreadable to web pages.
#[tokio::test]
async fn the_local_playback_url_is_secret_and_same_origin() {
    let file = tempfile::NamedTempFile::with_suffix(".mp4").unwrap();
    let url = crate::features::media::commands::get_local_video_url(
        file.path().to_string_lossy().into_owned(),
    )
    .await
    .unwrap();
    let (origin, secret) = url.split_once("/video/").unwrap();
    assert_eq!(secret.len(), 32);
    let guessed = reqwest::get(format!("{origin}/video")).await.unwrap();
    assert_eq!(guessed.status(), 404);
    let real = reqwest::get(&url).await.unwrap();
    assert!(real.headers().get("access-control-allow-origin").is_none());
}

/// F82: a client cannot choose the address recorded for it.
#[tokio::test]
async fn forwarded_headers_are_ignored() {
    let server = TestServer::start().await;
    server
        .client
        .post(format!("{}/api/v1/auth/pair", server.base))
        .header("x-forwarded-for", "203.0.113.77")
        .json(&serde_json::json!({ "pairing_code": "wrong" }))
        .send()
        .await
        .unwrap();
    tokio::time::sleep(std::time::Duration::from_millis(200)).await;
    let forged: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM audit_log WHERE ip_address = '203.0.113.77'")
            .fetch_one(&server.pool().await)
            .await
            .unwrap();
    assert_eq!(forged, 0);
}

/// F102: a tool's output cannot grow without end.
#[test]
fn tool_output_is_capped() {
    let tools = include_str!("../shared/tools.rs");
    assert!(tools.matches("take(MAX_TOOL_OUTPUT_BYTES)").count() >= 2, "sync and async");
}

/// F99: documents are thumbnailed with external links and macros off.
#[test]
fn office_documents_are_opened_restricted() {
    let service = include_str!("../features/media/service.rs");
    let profile = function(service, "restricted_office_profile");
    assert!(profile.contains("BlockUntrustedRefererLinks"));
    assert!(profile.contains("DisableMacrosExecution"));
    assert!(service.matches("restricted_office_profile(").count() >= 2, "it must be used");
}

/// F39, F48, F70: heavy work from phones is queued, not run all at once.
#[test]
fn phone_triggered_work_is_limited() {
    let media = include_str!("../features/media/handlers.rs");
    assert!(media.contains("SEARCH_SLOTS.acquire()") && media.contains("PROBE_SLOTS.acquire()"));
    assert!(media.contains("spawn_blocking"));
    let lookup = include_str!("../features/server/media_lookup.rs");
    assert!(lookup.contains("SLOTS.acquire()") && lookup.contains("spawn_blocking"));
}

/// F69: a rename that changes nothing must not announce a device change.
#[test]
fn a_noop_rename_is_silent() {
    let handler = function(include_str!("../features/auth/handlers.rs"), "rename_device_handler");
    assert!(handler.contains("if changed {"));
}

/// F61: the PIN cannot be changed or removed without the current one.
#[test]
fn changing_the_lock_requires_the_current_pin() {
    let commands = include_str!("../features/settings/commands.rs");
    for name in ["set_desktop_password", "remove_desktop_password"] {
        assert!(function(commands, name).contains("require_current_pin("), "{name}");
    }
}

/// F97: a reset wipes the data before it opens the lock.
#[test]
fn a_reset_unlocks_only_after_wiping() {
    let reset = function(
        include_str!("../features/settings/commands.rs"),
        "reset_local_app_profile",
    );
    assert!(reset.find("wipe_profile_data").unwrap() < reset.find("Settings::default").unwrap());
}

/// F106: an old server task must not clear the new server's handles.
#[test]
fn an_old_server_task_leaves_the_new_one_alone() {
    let service = include_str!("../features/server/service.rs");
    assert!(service.contains("let generation = *app_state.server_generation.borrow();"));
    assert!(service.contains("server_generation.borrow() != generation"));
}
