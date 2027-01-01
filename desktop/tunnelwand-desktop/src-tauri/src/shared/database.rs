use sqlx::sqlite::{
    SqliteConnectOptions, SqliteJournalMode, SqlitePool, SqlitePoolOptions, SqliteSynchronous,
};
use sqlx::{Executor, Sqlite, Transaction};
use std::path::Path;
use std::time::Duration;

use crate::shared::tls::restrict_to_owner;

/// SQLite database wrapper handling pool and migrations
#[derive(Clone)]
pub struct Database {
    pub pool: SqlitePool,
}

impl Database {
    pub async fn new(db_path: &Path) -> Result<Self, sqlx::Error> {
        if let Some(parent) = db_path.parent() {
            std::fs::create_dir_all(parent).ok();
            // Everything in here is private: the database and its WAL, the TLS
            // key, the PIN hash, scans and clips. Closing the directory covers
            // files created later with default permissions too.
            crate::shared::tls::restrict_dir_to_owner(parent);
        }

        // WAL + a real busy timeout are required: this pool is shared by the
        // UI (query_indexed_library), the library scan, the background
        // thumbnail pass, and HTTP audit-log writes. With the default
        // rollback journal and busy_timeout=0 any overlap fails instantly
        // with "database is locked", which surfaced as the scan doing
        // nothing and the Library page showing no video/audio.
        //
        // `foreign_keys` is off by default in SQLite, which silently made every
        // `REFERENCES videos(id) ON DELETE CASCADE` below a no-op: deleting a
        // video left orphaned rows in device_favorites, watch_history,
        // playlist_items and clips forever. It is a per-connection pragma, so
        // it has to be set on the connect options rather than executed once.
        let connect_options = SqliteConnectOptions::new()
            .filename(db_path)
            .create_if_missing(true)
            .journal_mode(SqliteJournalMode::Wal)
            .synchronous(SqliteSynchronous::Normal)
            .foreign_keys(true)
            .busy_timeout(Duration::from_secs(10));
        let pool = SqlitePoolOptions::new()
            .max_connections(5)
            .connect_with(connect_options)
            .await?;

        // The database file holds the same kind of sensitive local state as
        // the TLS private key (see shared::tls::generate_and_persist, which
        // does this for the key right after writing it) and must not be
        // left world-readable. Best-effort and cheap to repeat on every
        // launch -- it just re-asserts owner-only permissions, whether this
        // call created the file just now or reopened one from a previous run.
        restrict_to_owner(db_path);

        // App config table (key-value store for secrets/settings)
        sqlx::query(
            "CREATE TABLE IF NOT EXISTS app_config (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL,
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS videos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                path TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                library_folder TEXT,
                size INTEGER NOT NULL DEFAULT 0,
                mime_type TEXT,
                media_type TEXT,
                duration_secs REAL,
                width INTEGER,
                height INTEGER,
                thumbnail_path TEXT,
                modified_at TEXT,
                indexed_at TEXT NOT NULL DEFAULT (datetime('now')),
                created_at TEXT NOT NULL DEFAULT (datetime('now')),
                updated_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS playlists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                description TEXT,
                created_at TEXT NOT NULL DEFAULT (datetime('now')),
                updated_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS playlist_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
                video_id INTEGER NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
                position INTEGER NOT NULL DEFAULT 0
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS favorites (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_id TEXT NOT NULL DEFAULT '',
                video_id INTEGER NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
                created_at TEXT NOT NULL DEFAULT (datetime('now')),
                UNIQUE(device_id, video_id)
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS watch_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_id TEXT NOT NULL DEFAULT '',
                video_id INTEGER NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
                progress_secs REAL NOT NULL DEFAULT 0,
                duration_secs REAL,
                watched_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        create_device_scoped_favorites_table(&pool).await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS paired_devices (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_id TEXT NOT NULL UNIQUE,
                device_name TEXT NOT NULL,
                ip_address TEXT,
                manufacturer TEXT,
                model TEXT,
                android_version TEXT,
                sdk_int INTEGER,
                secret_hash TEXT,
                session_id TEXT,
                can_recover INTEGER NOT NULL DEFAULT 0,
                paired_at TEXT NOT NULL DEFAULT (datetime('now')),
                last_seen_at TEXT NOT NULL DEFAULT (datetime('now')),
                is_revoked INTEGER NOT NULL DEFAULT 0
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS audit_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                event_type TEXT NOT NULL,
                action TEXT NOT NULL,
                severity TEXT NOT NULL DEFAULT 'info',
                detail TEXT,
                ip_address TEXT,
                device_id TEXT,
                device_name TEXT,
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_id TEXT NOT NULL,
                device_name TEXT NOT NULL,
                direction TEXT NOT NULL DEFAULT 'outbound',
                content TEXT NOT NULL,
                file_name TEXT,
                file_size INTEGER,
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS shared_files (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                file_name TEXT NOT NULL,
                file_path TEXT NOT NULL,
                file_size INTEGER NOT NULL DEFAULT 0,
                mime_type TEXT,
                shared_by TEXT,
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS clips (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                video_id INTEGER NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
                title TEXT NOT NULL,
                start_secs REAL NOT NULL,
                end_secs REAL NOT NULL,
                output_path TEXT,
                status TEXT NOT NULL DEFAULT 'pending',
                device_id TEXT,
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS documents (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_id TEXT NOT NULL,
                title TEXT NOT NULL,
                doc_type TEXT NOT NULL DEFAULT 'scan',
                file_path TEXT NOT NULL,
                mime_type TEXT NOT NULL DEFAULT 'image/jpeg',
                page_count INTEGER NOT NULL DEFAULT 1,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                source_document_ids TEXT,
                status TEXT NOT NULL DEFAULT 'ready',
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                file_name TEXT NOT NULL,
                file_size INTEGER NOT NULL DEFAULT 0,
                downloaded_bytes INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'pending',
                speed_bps INTEGER NOT NULL DEFAULT 0,
                output_path TEXT,
                error TEXT,
                created_at TEXT NOT NULL DEFAULT (datetime('now')),
                completed_at TEXT
            )",
        )
        .execute(&pool)
        .await?;

        sqlx::query(
            "CREATE TABLE IF NOT EXISTS refresh_tokens (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                token TEXT NOT NULL UNIQUE,
                device_id TEXT NOT NULL,
                device_name TEXT NOT NULL,
                expires_at TEXT NOT NULL,
                revoked INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL DEFAULT (datetime('now'))
            )",
        )
        .execute(&pool)
        .await?;

        // Every table above is created with `IF NOT EXISTS`, which is
        // naturally idempotent -- safe to run unconditionally on every
        // startup. Schema *changes* to tables that already shipped (adding a
        // column, backfilling data into a new one) are not naturally
        // idempotent the same way, which is what the versioned migrations
        // below are for.
        run_migrations(&pool).await?;

        // Rows orphaned while `foreign_keys` was off — the cascades above never
        // fired for them, so they have to be swept once by hand. Cheap and
        // idempotent: after the first run these all match zero rows.
        purge_orphaned_rows(&pool).await?;

        create_indexes(&pool).await?;

        // Exports and merges run in memory, so one still "processing" here was cut
        // off when the app closed. Left alone it would never finish and would
        // count against the phone's limit of pending jobs for good.
        for sql in [
            "UPDATE clips SET status = 'failed' WHERE status = 'processing'",
            "UPDATE documents SET status = 'failed' WHERE status = 'processing'",
        ] {
            sqlx::query(sql).execute(&pool).await?;
        }

        Ok(Database { pool })
    }
}

/// Delete rows whose referenced video no longer exists. See the call site.
async fn purge_orphaned_rows(pool: &SqlitePool) -> Result<(), sqlx::Error> {
    for table in ["device_favorites", "favorites", "watch_history", "clips"] {
        if !table_exists(pool, table).await? {
            continue;
        }
        let sql = format!("DELETE FROM {table} WHERE video_id NOT IN (SELECT id FROM videos)");
        sqlx::query(&sql).execute(pool).await?;
    }

    if table_exists(pool, "playlist_items").await? {
        sqlx::query(
            "DELETE FROM playlist_items
             WHERE video_id NOT IN (SELECT id FROM videos)
                OR playlist_id NOT IN (SELECT id FROM playlists)",
        )
        .execute(pool)
        .await?;
    }

    Ok(())
}

/// Indexes for the access patterns the app actually has. Several of these
/// existed in the pre-rewrite schema and were lost; the rest cover queries
/// added since (audit log paging, per-device chat and documents, refresh-token
/// lookup by device).
async fn create_indexes(pool: &SqlitePool) -> Result<(), sqlx::Error> {
    const INDEXES: &[&str] = &[
        // Library browse/filter. `path` is already UNIQUE, so it needs none.
        "CREATE INDEX IF NOT EXISTS idx_videos_media_type ON videos(media_type)",
        "CREATE INDEX IF NOT EXISTS idx_videos_library_folder ON videos(library_folder)",
        "CREATE INDEX IF NOT EXISTS idx_videos_name ON videos(name)",
        // Cascade targets: without an index on the child's FK column, SQLite
        // table-scans every child row on each parent delete.
        "CREATE INDEX IF NOT EXISTS idx_device_favorites_video ON device_favorites(video_id)",
        "CREATE INDEX IF NOT EXISTS idx_watch_history_video ON watch_history(video_id)",
        "CREATE INDEX IF NOT EXISTS idx_clips_video ON clips(video_id)",
        "CREATE INDEX IF NOT EXISTS idx_playlist_items_playlist ON playlist_items(playlist_id, position)",
        "CREATE INDEX IF NOT EXISTS idx_playlist_items_video ON playlist_items(video_id)",
        // Audit log is read newest-first and filtered by severity.
        "CREATE INDEX IF NOT EXISTS idx_audit_log_created ON audit_log(created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_audit_log_severity ON audit_log(severity)",
        // Per-device reads added with the chat/documents authz fixes.
        "CREATE INDEX IF NOT EXISTS idx_chat_messages_device_created ON chat_messages(device_id, created_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_documents_device_created ON documents(device_id, created_at DESC)",
        // Token lookup on every authenticated request path.
        "CREATE INDEX IF NOT EXISTS idx_refresh_tokens_device ON refresh_tokens(device_id)",
        "CREATE INDEX IF NOT EXISTS idx_downloads_status ON downloads(status)",
    ];

    for statement in INDEXES {
        sqlx::query(statement).execute(pool).await?;
    }
    Ok(())
}

/// `device_favorites` and its own index. Split out from the versioned
/// migrations below because, unlike them, nothing here alters a table that
/// might already have shipped without this column -- it is a brand new
/// table, and `CREATE TABLE`/`CREATE INDEX ... IF NOT EXISTS` are safe to
/// run unconditionally on every startup like the rest of the tables above.
async fn create_device_scoped_favorites_table(pool: &SqlitePool) -> Result<(), sqlx::Error> {
    sqlx::query(
        "CREATE TABLE IF NOT EXISTS device_favorites (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            device_id TEXT NOT NULL DEFAULT '',
            video_id INTEGER NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
            created_at TEXT NOT NULL DEFAULT (datetime('now')),
            UNIQUE(device_id, video_id)
        )",
    )
    .execute(pool)
    .await?;

    sqlx::query(
        "CREATE INDEX IF NOT EXISTS idx_device_favorites_device_created
         ON device_favorites(device_id, created_at DESC)",
    )
    .execute(pool)
    .await?;

    Ok(())
}

// =============================================================================
// Numbered schema migrations
// =============================================================================
//
// This replaces what used to be a pile of `ALTER TABLE ... ADD COLUMN`
// statements re-run on every single startup, each wrapped in "ignore the
// error if the column already exists" -- functionally fine, but it meant
// every launch re-attempted (and re-failed) every historical schema change
// forever, and a genuinely failed ALTER could not be told apart from a
// harmless "already applied" one.
//
// `PRAGMA user_version` is SQLite's built-in slot for exactly this: a plain
// integer stored in the database file's own header page, which makes it
// transactional like any other page in the file. Each migration below runs
// inside its own transaction that also bumps the version, so a crash between
// "the schema change was made" and "the version was recorded" can't happen:
// either both are committed together, or (transaction rolled back) neither
// is, and the migration is simply retried on the next launch.
//
// Every column these migrations add already exists in the `CREATE TABLE`
// statements above for a brand new database, so on a fresh install they are
// all no-ops (guarded by `add_column_if_missing`'s existence check) that
// still advance `user_version` to `CURRENT_SCHEMA_VERSION` the first time the
// app runs. They only do real work against a database created by an older
// version of the app.
//
// Adding a new migration: bump `CURRENT_SCHEMA_VERSION`, add a
// `migration_0NN_*` function, and add its match arm in `apply_migration`.
// Never edit a migration that has already shipped -- existing databases have
// already recorded that they ran it, so a later fix belongs in a new
// migration instead.

/// Number of the last migration below.
const CURRENT_SCHEMA_VERSION: i64 = 17;

/// Shorthand for the transaction type every migration function operates on.
type Tx<'a> = Transaction<'a, Sqlite>;

/// Bring `pool`'s schema up to [`CURRENT_SCHEMA_VERSION`], running only the
/// migrations newer than whatever version is already recorded.
async fn run_migrations(pool: &SqlitePool) -> Result<(), sqlx::Error> {
    let current_version: i64 = sqlx::query_scalar("PRAGMA user_version")
        .fetch_one(pool)
        .await?;

    for version in (current_version + 1)..=CURRENT_SCHEMA_VERSION {
        let mut tx = pool.begin().await?;
        apply_migration(&mut tx, version).await?;
        // PRAGMA statements don't accept bound parameters in SQLite;
        // `version` is our own loop counter (never user input), so
        // interpolating it directly is safe. Setting it inside the same
        // transaction as the schema change is what makes the pair atomic --
        // see the module doc above.
        sqlx::query(&format!("PRAGMA user_version = {version}"))
            .execute(&mut *tx)
            .await?;
        tx.commit().await?;
    }

    Ok(())
}

/// Dispatch to the migration function for one version number.
async fn apply_migration(tx: &mut Tx<'_>, version: i64) -> Result<(), sqlx::Error> {
    match version {
        1 => migration_001_videos_library_folder(tx).await,
        2 => migration_002_videos_media_type(tx).await,
        3 => migration_003_videos_modified_at(tx).await,
        4 => migration_004_videos_indexed_at(tx).await,
        5 => migration_005_device_scoped_favorites(tx).await,
        6 => migration_006_device_scoped_watch_history(tx).await,
        7 => migration_007_paired_devices_manufacturer(tx).await,
        8 => migration_008_paired_devices_model(tx).await,
        9 => migration_009_paired_devices_android_version(tx).await,
        10 => migration_010_paired_devices_sdk_int(tx).await,
        11 => migration_011_audit_log_severity(tx).await,
        12 => migration_012_audit_log_device_name(tx).await,
        13 => migration_013_paired_devices_secret_hash(tx).await,
        14 => migration_014_paired_devices_session_id(tx).await,
        15 => migration_015_clips_device_id(tx).await,
        16 => migration_016_paired_devices_can_recover(tx).await,
        17 => migration_017_reprobe_video_durations(tx).await,
        other => {
            // Unreachable given `run_migrations`' loop bounds; guards against
            // `CURRENT_SCHEMA_VERSION` being bumped without a matching arm.
            debug_assert!(
                false,
                "no migration function registered for version {other}"
            );
            Ok(())
        }
    }
}

/// `ALTER TABLE <table> ADD COLUMN <column_def>`, skipped if the column is
/// already there. Every migration below that adds a column goes through
/// this rather than relying on SQLite's "duplicate column name" error, which
/// is how the pre-migration code used to detect "already applied" -- see the
/// module doc above.
async fn add_column_if_missing(
    tx: &mut Tx<'_>,
    table: &str,
    column: &str,
    column_def: &str,
) -> Result<(), sqlx::Error> {
    if table_column_exists(&mut **tx, table, column).await? {
        return Ok(());
    }
    let alter = format!("ALTER TABLE {table} ADD COLUMN {column_def}");
    sqlx::query(&alter).execute(&mut **tx).await?;
    Ok(())
}

async fn migration_001_videos_library_folder(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "videos", "library_folder", "library_folder TEXT").await
}

async fn migration_002_videos_media_type(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "videos", "media_type", "media_type TEXT").await
}

async fn migration_003_videos_modified_at(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "videos", "modified_at", "modified_at TEXT").await
}

/// `indexed_at`'s natural default (`datetime('now')`) is not a SQLite
/// constant, so `ALTER TABLE ... ADD COLUMN indexed_at TEXT DEFAULT
/// (datetime('now'))` -- what this migration looked like as a plain ALTER
/// before numbered migrations existed, and what a fresh `CREATE TABLE
/// videos` above still declares inline -- fails outright once the table has
/// any rows at all (SQLite: "Cannot add a column with non-constant
/// default"). Any pre-existing installation with an already-indexed library
/// hit that on every single launch; the old code discarded every ALTER's
/// error identically, so for those installs this column was simply never
/// added. Add it with no default instead, then backfill existing rows by
/// hand -- `indexed_at` is always set explicitly by application inserts
/// (see media_lookup.rs / media/service.rs), so the column having no
/// SQL-level default from here on changes nothing observable.
async fn migration_004_videos_indexed_at(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    if !table_column_exists(&mut **tx, "videos", "indexed_at").await? {
        sqlx::query("ALTER TABLE videos ADD COLUMN indexed_at TEXT")
            .execute(&mut **tx)
            .await?;
        sqlx::query("UPDATE videos SET indexed_at = datetime('now') WHERE indexed_at IS NULL")
            .execute(&mut **tx)
            .await?;
    }
    Ok(())
}

/// Makes `favorites` device-scoped: adds its `device_id` column (if an old
/// database doesn't already have one) and copies its rows -- plus any left
/// in a `favorites_migration` table from a still-earlier migration -- into
/// `device_favorites`, then drops that legacy table.
async fn migration_005_device_scoped_favorites(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(
        tx,
        "favorites",
        "device_id",
        "device_id TEXT NOT NULL DEFAULT ''",
    )
    .await?;

    migrate_favorites_rows(tx, "favorites").await?;
    migrate_favorites_rows(tx, "favorites_migration").await?;
    sqlx::query("DROP TABLE IF EXISTS favorites_migration")
        .execute(&mut **tx)
        .await?;

    Ok(())
}

/// Adds `watch_history`'s `device_id` column (if an old database doesn't
/// already have one) and its two device-scoped indexes. The indexes have to
/// wait until this migration because, on an old database, the column they
/// index does not exist until the `ALTER TABLE` above it has run.
async fn migration_006_device_scoped_watch_history(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(
        tx,
        "watch_history",
        "device_id",
        "device_id TEXT NOT NULL DEFAULT ''",
    )
    .await?;

    sqlx::query(
        "CREATE INDEX IF NOT EXISTS idx_watch_history_device_video_watched
         ON watch_history(device_id, video_id, watched_at DESC)",
    )
    .execute(&mut **tx)
    .await?;
    sqlx::query(
        "CREATE INDEX IF NOT EXISTS idx_watch_history_device_watched
         ON watch_history(device_id, watched_at DESC)",
    )
    .execute(&mut **tx)
    .await?;

    Ok(())
}

async fn migration_007_paired_devices_manufacturer(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "paired_devices", "manufacturer", "manufacturer TEXT").await
}

async fn migration_008_paired_devices_model(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "paired_devices", "model", "model TEXT").await
}

async fn migration_009_paired_devices_android_version(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(
        tx,
        "paired_devices",
        "android_version",
        "android_version TEXT",
    )
    .await
}

async fn migration_010_paired_devices_sdk_int(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "paired_devices", "sdk_int", "sdk_int INTEGER").await
}

async fn migration_011_audit_log_severity(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(
        tx,
        "audit_log",
        "severity",
        "severity TEXT NOT NULL DEFAULT 'info'",
    )
    .await
}

async fn migration_012_audit_log_device_name(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "audit_log", "device_name", "device_name TEXT").await
}

async fn migration_013_paired_devices_secret_hash(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "paired_devices", "secret_hash", "secret_hash TEXT").await
}

async fn migration_014_paired_devices_session_id(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "paired_devices", "session_id", "session_id TEXT").await
}

async fn migration_015_clips_device_id(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "clips", "device_id", "device_id TEXT").await
}

async fn migration_016_paired_devices_can_recover(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    add_column_if_missing(tx, "watch_history", "duration_secs", "duration_secs REAL").await?;
    add_column_if_missing(
        tx,
        "paired_devices",
        "can_recover",
        "can_recover INTEGER NOT NULL DEFAULT 0",
    )
    .await
}

/// Earlier builds stored probed durations in milliseconds. Clearing them makes
/// the next watch report probe the file again.
async fn migration_017_reprobe_video_durations(tx: &mut Tx<'_>) -> Result<(), sqlx::Error> {
    // A database from before the column existed has nothing to clear.
    if table_column_exists(&mut **tx, "videos", "duration_secs").await? {
        sqlx::query("UPDATE videos SET duration_secs = NULL")
            .execute(&mut **tx)
            .await?;
    }
    Ok(())
}

/// Copies rows from a legacy shared-favorites table into the per-device
/// `device_favorites` table. Used by migration 005 for both the current
/// `favorites` table (being made device-scoped by that migration) and, if
/// present, a `favorites_migration` table left over from a still-earlier
/// migration.
async fn migrate_favorites_rows(tx: &mut Tx<'_>, table: &str) -> Result<(), sqlx::Error> {
    if !table_exists(&mut **tx, table).await? {
        return Ok(());
    }

    let select_device_id = if table_column_exists(&mut **tx, table, "device_id").await? {
        "COALESCE(device_id, '')"
    } else {
        "''"
    };

    let sql = format!(
        "INSERT OR IGNORE INTO device_favorites (device_id, video_id, created_at)
         SELECT {}, video_id, created_at
         FROM {}
         ORDER BY id",
        select_device_id, table
    );
    sqlx::query(&sql).execute(&mut **tx).await?;
    Ok(())
}

async fn table_exists<'e, E>(executor: E, table: &str) -> Result<bool, sqlx::Error>
where
    E: Executor<'e, Database = Sqlite>,
{
    let count: i64 =
        sqlx::query_scalar("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?")
            .bind(table)
            .fetch_one(executor)
            .await?;
    Ok(count > 0)
}

async fn table_column_exists<'e, E>(
    executor: E,
    table: &str,
    column: &str,
) -> Result<bool, sqlx::Error>
where
    E: Executor<'e, Database = Sqlite>,
{
    let sql = format!(
        "SELECT COUNT(*) FROM pragma_table_info('{}') WHERE name = ?",
        table.replace('\'', "''")
    );
    let count: i64 = sqlx::query_scalar(&sql)
        .bind(column)
        .fetch_one(executor)
        .await?;
    Ok(count > 0)
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::tempdir;

    async fn temp_db() -> (tempfile::TempDir, Database) {
        let dir = tempdir().unwrap();
        let db = Database::new(&dir.path().join("test.db")).await.unwrap();
        (dir, db)
    }

    async fn insert_video(db: &Database, path: &str) -> i64 {
        sqlx::query_scalar::<_, i64>("INSERT INTO videos (path, name) VALUES (?, 'v') RETURNING id")
            .bind(path)
            .fetch_one(&db.pool)
            .await
            .unwrap()
    }

    /// `foreign_keys` is off by default in SQLite, which made every
    /// `ON DELETE CASCADE` in the schema inert.
    #[tokio::test]
    async fn deleting_a_video_cascades_to_its_dependent_rows() {
        let (_dir, db) = temp_db().await;
        let video_id = insert_video(&db, "/lib/a.mp4").await;

        sqlx::query("INSERT INTO device_favorites (device_id, video_id) VALUES ('phone', ?)")
            .bind(video_id)
            .execute(&db.pool)
            .await
            .unwrap();
        sqlx::query("INSERT INTO watch_history (device_id, video_id) VALUES ('phone', ?)")
            .bind(video_id)
            .execute(&db.pool)
            .await
            .unwrap();
        sqlx::query(
            "INSERT INTO clips (video_id, title, start_secs, end_secs) VALUES (?, 'c', 0, 1)",
        )
        .bind(video_id)
        .execute(&db.pool)
        .await
        .unwrap();

        sqlx::query("DELETE FROM videos WHERE id = ?")
            .bind(video_id)
            .execute(&db.pool)
            .await
            .unwrap();

        for table in ["device_favorites", "watch_history", "clips"] {
            let count: i64 = sqlx::query_scalar(&format!("SELECT COUNT(*) FROM {table}"))
                .fetch_one(&db.pool)
                .await
                .unwrap();
            assert_eq!(count, 0, "{table} should have been cascaded away");
        }
    }

    /// A row referencing a nonexistent video must now be rejected outright
    /// rather than silently becoming an orphan.
    #[tokio::test]
    async fn inserting_a_dangling_reference_is_rejected() {
        let (_dir, db) = temp_db().await;

        let result =
            sqlx::query("INSERT INTO device_favorites (device_id, video_id) VALUES ('phone', 999)")
                .execute(&db.pool)
                .await;

        assert!(result.is_err(), "dangling video_id should violate the FK");
    }

    /// Rows orphaned while the pragma was off are swept once on open.
    #[tokio::test]
    async fn orphans_from_before_the_pragma_are_purged_on_open() {
        let dir = tempdir().unwrap();
        let db_path = dir.path().join("test.db");

        {
            // Simulate the old behaviour: FKs off, so the orphan sticks.
            let db = Database::new(&db_path).await.unwrap();
            let video_id = insert_video(&db, "/lib/a.mp4").await;
            sqlx::query("PRAGMA foreign_keys = OFF")
                .execute(&db.pool)
                .await
                .unwrap();
            sqlx::query("INSERT INTO device_favorites (device_id, video_id) VALUES ('phone', ?)")
                .bind(video_id)
                .execute(&db.pool)
                .await
                .unwrap();
            sqlx::query("DELETE FROM videos WHERE id = ?")
                .bind(video_id)
                .execute(&db.pool)
                .await
                .unwrap();
            db.pool.close().await;
        }

        let db = Database::new(&db_path).await.unwrap();

        let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM device_favorites")
            .fetch_one(&db.pool)
            .await
            .unwrap();
        assert_eq!(count, 0, "orphan should have been purged on open");
    }

    #[tokio::test]
    async fn expected_indexes_are_created() {
        let (_dir, db) = temp_db().await;

        let names: Vec<String> =
            sqlx::query_scalar("SELECT name FROM sqlite_master WHERE type = 'index'")
                .fetch_all(&db.pool)
                .await
                .unwrap();

        for expected in [
            "idx_videos_media_type",
            "idx_audit_log_created",
            "idx_chat_messages_device_created",
            "idx_documents_device_created",
            "idx_refresh_tokens_device",
            "idx_playlist_items_playlist",
        ] {
            assert!(
                names.iter().any(|n| n == expected),
                "missing index {expected}; have {names:?}"
            );
        }
    }

    // =========================================================================
    // Numbered migrations
    // =========================================================================

    #[tokio::test]
    async fn fresh_database_ends_up_at_the_latest_schema_version() {
        let (_dir, db) = temp_db().await;

        let version: i64 = sqlx::query_scalar("PRAGMA user_version")
            .fetch_one(&db.pool)
            .await
            .unwrap();

        assert_eq!(version, CURRENT_SCHEMA_VERSION);
    }

    /// Reopening an already-migrated database must not error and must leave
    /// the version exactly where it was (the migration loop's range is empty
    /// once `current_version == CURRENT_SCHEMA_VERSION`).
    #[tokio::test]
    async fn reopening_an_up_to_date_database_is_a_no_op_for_the_version() {
        let dir = tempdir().unwrap();
        let db_path = dir.path().join("test.db");

        {
            let db = Database::new(&db_path).await.unwrap();
            db.pool.close().await;
        }
        let db = Database::new(&db_path).await.unwrap();

        let version: i64 = sqlx::query_scalar("PRAGMA user_version")
            .fetch_one(&db.pool)
            .await
            .unwrap();
        assert_eq!(version, CURRENT_SCHEMA_VERSION);
    }

    /// Simulates a database created before the `paired_devices` Android
    /// metadata columns existed -- exactly the case the old
    /// swallow-the-duplicate-column-error loop was for. Opening it through
    /// `Database::new` should add the missing column and record the new
    /// version, without needing to swallow any error to do so.
    #[tokio::test]
    async fn an_old_database_missing_a_migrated_column_gets_it_added_on_open() {
        let dir = tempdir().unwrap();
        let db_path = dir.path().join("test.db");

        {
            // A bare-bones pre-migration shape: no `manufacturer` column,
            // and `user_version` left at SQLite's default of 0.
            let pool = SqlitePoolOptions::new()
                .connect_with(
                    SqliteConnectOptions::new()
                        .filename(&db_path)
                        .create_if_missing(true),
                )
                .await
                .unwrap();
            sqlx::query(
                "CREATE TABLE paired_devices (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    device_id TEXT NOT NULL UNIQUE,
                    device_name TEXT NOT NULL
                )",
            )
            .execute(&pool)
            .await
            .unwrap();
            pool.close().await;
        }

        let db = Database::new(&db_path).await.unwrap();

        assert!(
            table_column_exists(&db.pool, "paired_devices", "manufacturer")
                .await
                .unwrap(),
            "migration 007 should have added the missing column"
        );
        let version: i64 = sqlx::query_scalar("PRAGMA user_version")
            .fetch_one(&db.pool)
            .await
            .unwrap();
        assert_eq!(version, CURRENT_SCHEMA_VERSION);
    }

    /// Migration 005's favorites -> device_favorites backfill is the one
    /// migration that moves data, not just adds a column. Simulate a
    /// pre-migration `favorites` row and confirm it lands in
    /// `device_favorites` after opening.
    #[tokio::test]
    async fn old_favorites_rows_are_backfilled_into_device_favorites_on_open() {
        let dir = tempdir().unwrap();
        let db_path = dir.path().join("test.db");

        {
            let pool = SqlitePoolOptions::new()
                .connect_with(
                    SqliteConnectOptions::new()
                        .filename(&db_path)
                        .create_if_missing(true),
                )
                .await
                .unwrap();
            sqlx::query(
                "CREATE TABLE videos (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    path TEXT NOT NULL UNIQUE,
                    name TEXT NOT NULL
                )",
            )
            .execute(&pool)
            .await
            .unwrap();
            // Pre-migration `favorites`: shared (no device_id column) rather
            // than device-scoped.
            sqlx::query(
                "CREATE TABLE favorites (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    video_id INTEGER NOT NULL,
                    created_at TEXT NOT NULL DEFAULT (datetime('now'))
                )",
            )
            .execute(&pool)
            .await
            .unwrap();
            let video_id: i64 = sqlx::query_scalar(
                "INSERT INTO videos (path, name) VALUES ('/lib/a.mp4', 'a') RETURNING id",
            )
            .fetch_one(&pool)
            .await
            .unwrap();
            sqlx::query("INSERT INTO favorites (video_id) VALUES (?)")
                .bind(video_id)
                .execute(&pool)
                .await
                .unwrap();
            pool.close().await;
        }

        let db = Database::new(&db_path).await.unwrap();

        let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM device_favorites")
            .fetch_one(&db.pool)
            .await
            .unwrap();
        assert_eq!(count, 1, "the pre-existing favorite should be backfilled");
    }
}

#[cfg(test)]
mod interrupted_job_tests {
    use super::*;

    #[tokio::test]
    async fn jobs_cut_off_by_a_restart_are_marked_failed() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("t.db");
        let pool = Database::new(&path).await.unwrap().pool;
        for sql in [
            "INSERT INTO videos (id, path, name) VALUES (1, 'a', 'a')",
            "INSERT INTO clips (video_id, title, start_secs, end_secs, status) VALUES (1, 't', 0, 1, 'processing')",
            "INSERT INTO documents (device_id, title, doc_type, file_path, mime_type, page_count, size_bytes, status) \
             VALUES ('d', 't', 'merged_pdf', 'p', 'application/pdf', 1, 0, 'processing')",
        ] {
            sqlx::query(sql).execute(&pool).await.unwrap();
        }
        pool.close().await;

        let pool = Database::new(&path).await.unwrap().pool;

        for table in ["clips", "documents"] {
            let (status,): (String,) = sqlx::query_as(&format!("SELECT status FROM {table}"))
                .fetch_one(&pool)
                .await
                .unwrap();
            assert_eq!(status, "failed", "{table}");
        }
    }
}
