use sha2::{Digest, Sha256};

use crate::features::device::domain::PairedDevice;
use crate::shared::database::Database;

/// Hash a raw refresh token before it touches storage or a WHERE clause.
///
/// Callers (handlers.rs) only ever generate and present the raw 64-char hex
/// token; hashing is entirely an implementation detail of persistence, so a
/// leaked/dumped `refresh_tokens` table (or a read-only DB compromise) cannot
/// be replayed to mint access tokens the way a plaintext table would allow.
fn hash_token(token: &str) -> String {
    let digest = Sha256::digest(token.as_bytes());
    hex::encode(digest)
}

/// Internal row type for sqlx mapping
#[derive(sqlx::FromRow)]
struct PairedDeviceRow {
    id: i64,
    device_id: String,
    device_name: String,
    ip_address: Option<String>,
    manufacturer: Option<String>,
    model: Option<String>,
    android_version: Option<String>,
    sdk_int: Option<i64>,
    paired_at: String,
    last_seen_at: String,
    is_revoked: bool,
    can_recover: bool,
}

impl From<PairedDeviceRow> for PairedDevice {
    fn from(row: PairedDeviceRow) -> Self {
        PairedDevice {
            id: row.id,
            device_id: row.device_id,
            device_name: row.device_name,
            ip_address: row.ip_address,
            manufacturer: row.manufacturer,
            model: row.model,
            android_version: row.android_version,
            sdk_int: row.sdk_int,
            paired_at: row.paired_at,
            last_seen_at: row.last_seen_at,
            is_revoked: row.is_revoked,
            can_recover: row.can_recover,
        }
    }
}

impl Database {
    pub async fn insert_paired_device(
        &self,
        device_id: &str,
        device_name: &str,
        ip_address: Option<&str>,
        manufacturer: Option<&str>,
        model: Option<&str>,
        android_version: Option<&str>,
        sdk_int: Option<i64>,
    ) -> Result<(), sqlx::Error> {
        sqlx::query(
            "INSERT INTO paired_devices (
                device_id, device_name, ip_address, manufacturer, model, android_version, sdk_int
             )
             VALUES (?, ?, ?, ?, ?, ?, ?)
             ON CONFLICT(device_id) DO UPDATE SET
               device_name = excluded.device_name,
               ip_address = excluded.ip_address,
               manufacturer = excluded.manufacturer,
               model = excluded.model,
               android_version = excluded.android_version,
               sdk_int = excluded.sdk_int,
               last_seen_at = datetime('now'),
               is_revoked = 0",
        )
        .bind(device_id)
        .bind(device_name)
        .bind(ip_address)
        .bind(manufacturer)
        .bind(model)
        .bind(android_version)
        .bind(sdk_int)
        .execute(&self.pool)
        .await?;
        Ok(())
    }

    pub async fn list_paired_devices(&self) -> Result<Vec<PairedDevice>, sqlx::Error> {
        let rows = sqlx::query_as::<_, PairedDeviceRow>(
            "SELECT id, device_id, device_name, ip_address, manufacturer, model,
                    android_version, sdk_int, paired_at, last_seen_at, is_revoked, can_recover
             FROM paired_devices
             ORDER BY last_seen_at DESC",
        )
        .fetch_all(&self.pool)
        .await?;
        Ok(rows.into_iter().map(PairedDevice::from).collect())
    }

    /// Revoking ends the device's refresh tokens too, so that pairing the same
    /// phone again can never bring an old (possibly copied) token back to life.
    pub async fn revoke_device(&self, device_id: &str) -> Result<(), sqlx::Error> {
        let mut tx = self.pool.begin().await?;
        sqlx::query("UPDATE paired_devices SET is_revoked = 1, can_recover = 0 WHERE device_id = ?")
            .bind(device_id)
            .execute(&mut *tx)
            .await?;
        sqlx::query("UPDATE refresh_tokens SET revoked = 1 WHERE device_id = ?")
            .bind(device_id)
            .execute(&mut *tx)
            .await?;
        tx.commit().await
    }

    /// Erases every phone record and refresh token. Without a record a phone's
    /// access token is rejected, so this also cuts off any that were active.
    pub async fn delete_all_devices(&self) -> Result<(), sqlx::Error> {
        let mut tx = self.pool.begin().await?;
        sqlx::query("DELETE FROM refresh_tokens")
            .execute(&mut *tx)
            .await?;
        sqlx::query("DELETE FROM paired_devices")
            .execute(&mut *tx)
            .await?;
        tx.commit().await
    }

    /// Whether pairing under `device_id` with this secret is allowed: either
    /// nobody has the id yet, or the caller proves it is the same install.
    pub async fn may_claim_device_id(
        &self,
        device_id: &str,
        secret: Option<&str>,
    ) -> Result<bool, sqlx::Error> {
        let row: Option<(Option<String>,)> =
            sqlx::query_as("SELECT secret_hash FROM paired_devices WHERE device_id = ?")
                .bind(device_id)
                .fetch_optional(&self.pool)
                .await?;
        Ok(match row {
            None => true,
            Some((stored,)) => stored
                .zip(secret)
                .is_some_and(|(stored, secret)| stored == hash_token(secret)),
        })
    }

    /// Start a new pairing session: records the proof for next time and ends
    /// every token issued under an earlier pairing of this device.
    pub async fn begin_pairing_session(
        &self,
        device_id: &str,
        secret: Option<&str>,
        session_id: &str,
    ) -> Result<(), sqlx::Error> {
        // The recovery right survives only for the install that was given it,
        // and never a revocation.
        sqlx::query(
            "UPDATE paired_devices SET secret_hash = ?, session_id = ? WHERE device_id = ?",
        )
            .bind(secret.map(hash_token))
            .bind(session_id)
            .bind(device_id)
            .execute(&self.pool)
            .await?;
        self.revoke_all_refresh_tokens_for_device(device_id).await
    }

    pub async fn pairing_session_id(&self, device_id: &str) -> Result<Option<String>, sqlx::Error> {
        let row: Option<(Option<String>,)> =
            sqlx::query_as("SELECT session_id FROM paired_devices WHERE device_id = ?")
                .bind(device_id)
                .fetch_optional(&self.pool)
                .await?;
        Ok(row.and_then(|(id,)| id))
    }

    /// Ends the current pairing session, access and refresh tokens alike. The
    /// phone stays in the device list and has to pair again.
    pub async fn end_session(&self, device_id: &str) -> Result<(), sqlx::Error> {
        let mut tx = self.pool.begin().await?;
        // A new id rather than NULL, which a token without one would match.
        sqlx::query("UPDATE paired_devices SET session_id = ? WHERE device_id = ?")
            .bind(uuid::Uuid::new_v4().to_string())
            .bind(device_id)
            .execute(&mut *tx)
            .await?;
        sqlx::query("UPDATE refresh_tokens SET revoked = 1 WHERE device_id = ?")
            .bind(device_id)
            .execute(&mut *tx)
            .await?;
        tx.commit().await
    }

    /// Whether a token issued for `session_id` still grants access.
    pub async fn is_session_current(
        &self,
        device_id: &str,
        session_id: Option<&str>,
    ) -> Result<bool, sqlx::Error> {
        let row: Option<(i64, Option<String>)> = sqlx::query_as(
            "SELECT is_revoked, session_id FROM paired_devices WHERE device_id = ?",
        )
        .bind(device_id)
        .fetch_optional(&self.pool)
        .await?;
        Ok(row.is_some_and(|(revoked, current)| revoked == 0 && current.as_deref() == session_id))
    }

    /// `name`, suffixed if another active device already uses it: the owner
    /// tells devices apart by name in chat and the audit log.
    pub async fn unique_device_name(
        &self,
        name: &str,
        device_id: &str,
    ) -> Result<String, sqlx::Error> {
        let taken: Vec<(String,)> = sqlx::query_as(
            "SELECT device_name FROM paired_devices WHERE is_revoked = 0 AND device_id != ?",
        )
        .bind(device_id)
        .fetch_all(&self.pool)
        .await?;
        let used = |candidate: &str| {
            candidate.eq_ignore_ascii_case("desktop")
                || taken.iter().any(|(n,)| n.eq_ignore_ascii_case(candidate))
        };
        let mut candidate = name.to_string();
        let mut n = 2;
        while used(&candidate) {
            candidate = format!("{name} ({n})");
            n += 1;
        }
        Ok(candidate)
    }

    pub async fn update_last_seen(&self, device_id: &str) -> Result<(), sqlx::Error> {
        sqlx::query("UPDATE paired_devices SET last_seen_at = datetime('now') WHERE device_id = ?")
            .bind(device_id)
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    pub async fn is_device_revoked(&self, device_id: &str) -> Result<bool, sqlx::Error> {
        let row: Option<(i64,)> =
            sqlx::query_as("SELECT is_revoked FROM paired_devices WHERE device_id = ?")
                .bind(device_id)
                .fetch_optional(&self.pool)
                .await?;

        Ok(row.map(|(v,)| v != 0).unwrap_or(true))
    }

    /// Whether the owner allowed this device to approve a forgotten-PIN reset.
    pub async fn can_recover(&self, device_id: &str) -> Result<bool, sqlx::Error> {
        let row: Option<(bool,)> = sqlx::query_as(
            "SELECT can_recover FROM paired_devices WHERE device_id = ? AND is_revoked = 0",
        )
        .bind(device_id)
        .fetch_optional(&self.pool)
        .await?;
        Ok(row.is_some_and(|(allowed,)| allowed))
    }

    pub async fn set_can_recover(&self, device_id: &str, allowed: bool) -> Result<(), sqlx::Error> {
        sqlx::query("UPDATE paired_devices SET can_recover = ? WHERE device_id = ?")
            .bind(allowed)
            .bind(device_id)
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    pub async fn get_paired_device_count(&self) -> Result<i64, sqlx::Error> {
        let count: (i64,) =
            sqlx::query_as("SELECT COUNT(*) FROM paired_devices WHERE is_revoked = 0")
                .fetch_one(&self.pool)
                .await?;

        Ok(count.0)
    }

    /// Store a new refresh token (30-day TTL)
    pub async fn insert_refresh_token(
        &self,
        token: &str,
        device_id: &str,
        device_name: &str,
    ) -> Result<(), sqlx::Error> {
        sqlx::query(
            "INSERT INTO refresh_tokens (token, device_id, device_name, expires_at)
             VALUES (?, ?, ?, datetime('now', '+30 days'))",
        )
        .bind(hash_token(token))
        .bind(device_id)
        .bind(device_name)
        .execute(&self.pool)
        .await?;
        Ok(())
    }

    /// Look up a valid (non-revoked, non-expired) refresh token.
    /// Returns (device_id, device_name) if found.
    ///
    /// `refresh_tokens.token` stores SHA-256(token), not the raw value (see
    /// `hash_token`), so the lookup hashes the presented token to match.
    /// A row whose `token` column still looks like a raw 64-char hex value
    /// (leftover from before this column was hashed) is treated as stale:
    /// it will not match `hash_token(token)` and so simply fails to
    /// authenticate, requiring the device to re-pair. This is the deliberate
    /// "invalidate legacy tokens" choice rather than a silent re-hash-on-use,
    /// since a plaintext row cannot be trusted to actually belong to the
    /// presented token without first accepting it unhashed.
    pub async fn get_valid_refresh_token(
        &self,
        token: &str,
    ) -> Result<Option<(String, String)>, sqlx::Error> {
        let row: Option<(String, String)> = sqlx::query_as(
            "SELECT device_id, device_name FROM refresh_tokens
             WHERE token = ? AND revoked = 0 AND expires_at > datetime('now')",
        )
        .bind(hash_token(token))
        .fetch_optional(&self.pool)
        .await?;
        Ok(row)
    }

    /// Rename a paired device.
    ///
    /// Updates `refresh_tokens` too: that table keeps its OWN snapshot of the
    /// device name (taken at pair time) and is what `refresh_handler` reads
    /// when minting a new access token — so updating only `paired_devices`
    /// would let the next refresh silently restore the old name.
    pub async fn update_device_name(
        &self,
        device_id: &str,
        device_name: &str,
    ) -> Result<(), sqlx::Error> {
        sqlx::query("UPDATE paired_devices SET device_name = ? WHERE device_id = ?")
            .bind(device_name)
            .bind(device_id)
            .execute(&self.pool)
            .await?;
        sqlx::query("UPDATE refresh_tokens SET device_name = ? WHERE device_id = ?")
            .bind(device_name)
            .bind(device_id)
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    /// Revoke a specific refresh token (token rotation: old token invalidated on use)
    pub async fn revoke_refresh_token(&self, token: &str) -> Result<(), sqlx::Error> {
        sqlx::query("UPDATE refresh_tokens SET revoked = 1 WHERE token = ?")
            .bind(hash_token(token))
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    /// Revoke all refresh tokens for a device (called on device revocation)
    pub async fn revoke_all_refresh_tokens_for_device(
        &self,
        device_id: &str,
    ) -> Result<(), sqlx::Error> {
        sqlx::query("UPDATE refresh_tokens SET revoked = 1 WHERE device_id = ?")
            .bind(device_id)
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    /// Delete expired/revoked refresh tokens (housekeeping)
    pub async fn purge_stale_refresh_tokens(&self) -> Result<(), sqlx::Error> {
        sqlx::query(
            "DELETE FROM refresh_tokens WHERE revoked = 1 OR expires_at <= datetime('now')",
        )
        .execute(&self.pool)
        .await?;
        Ok(())
    }
}
