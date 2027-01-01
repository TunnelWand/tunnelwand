//! Self-signed TLS identity for the LAN HTTP server.
//!
//! The desktop serves HTTPS with a certificate it generates itself on first
//! run. There is no CA to validate it against, so Android does not try:
//! it pins the certificate's SHA-256 fingerprint, which it learns from the
//! pairing QR. The QR is the out-of-band channel that makes this sound —
//! whoever can read the screen is already trusted, and everything after that
//! is checked against the fingerprint they scanned.
//!
//! The consequence is that **the identity must be stable**. Regenerating it
//! invalidates every paired device's pin, so the cert and key are written once
//! and reloaded on every subsequent start.

use std::io::ErrorKind;
use std::path::{Path, PathBuf};

use sha2::{Digest, Sha256};

/// File names under the app data directory.
const CERT_FILE: &str = "server-cert.pem";
const KEY_FILE: &str = "server-key.pem";

/// The server's TLS identity: PEM material plus the fingerprint clients pin.
///
/// `Debug` deliberately omits the private key so it cannot reach a log line.
#[derive(Clone)]
pub struct TlsIdentity {
    pub cert_pem: String,
    pub key_pem: String,
    /// Lowercase hex SHA-256 of the certificate's DER encoding. This is what
    /// goes in the pairing QR and what Android compares against.
    pub fingerprint_sha256: String,
}

impl std::fmt::Debug for TlsIdentity {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("TlsIdentity")
            .field("fingerprint_sha256", &self.fingerprint_sha256)
            .field("key_pem", &"<redacted>")
            .finish()
    }
}

impl TlsIdentity {
    pub fn cert_path(data_dir: &Path) -> PathBuf {
        data_dir.join(CERT_FILE)
    }

    pub fn key_path(data_dir: &Path) -> PathBuf {
        data_dir.join(KEY_FILE)
    }
}

/// Install the process-level rustls `CryptoProvider`.
///
/// rustls 0.23 refuses to guess when more than one backend is reachable, and
/// this build has two (axum-server serves with one, reqwest dials with the
/// other), so it panics deep inside the handshake unless a provider is chosen
/// up front. Idempotent and safe to call from every entry point — the second
/// and later calls are no-ops.
pub fn init_crypto_provider() {
    static ONCE: std::sync::Once = std::sync::Once::new();
    ONCE.call_once(|| {
        // Errors here mean someone already installed one, which is fine.
        let _ = rustls::crypto::ring::default_provider().install_default();
    });
}

/// Load the existing identity, or generate and persist one if there is none.
///
/// `subject_alt_names` should list every address a client might dial — the
/// machine's LAN IPs plus loopback. They are recorded in the certificate for
/// completeness, but note that pinning clients match on the fingerprint, not
/// on the SAN list, so a machine whose IP changes later keeps working without
/// a re-pair.
pub fn load_or_generate(
    data_dir: &Path,
    subject_alt_names: &[String],
) -> Result<TlsIdentity, String> {
    if let Some(existing) = load(data_dir)? {
        return Ok(existing);
    }
    generate_and_persist(data_dir, subject_alt_names)
}

/// Read a previously generated identity. `Ok(None)` means "none stored yet";
/// a corrupt or unreadable pair is an error rather than a silent regeneration,
/// because regenerating would break every paired device's pin.
fn load(data_dir: &Path) -> Result<Option<TlsIdentity>, String> {
    let cert_path = TlsIdentity::cert_path(data_dir);
    let key_path = TlsIdentity::key_path(data_dir);

    let cert_pem = match std::fs::read_to_string(&cert_path) {
        Ok(contents) => contents,
        Err(e) if e.kind() == ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(format!("Failed to read {}: {e}", cert_path.display())),
    };
    let key_pem = match std::fs::read_to_string(&key_path) {
        Ok(contents) => contents,
        // A cert with no key is unusable and cannot be repaired by generating
        // a fresh pair (the old fingerprint is already pinned on phones), so
        // say so instead of quietly rotating the identity.
        Err(e) if e.kind() == ErrorKind::NotFound => {
            return Err(format!(
                "TLS certificate exists at {} but its key {} is missing. \
                 Delete both to generate a new identity — every paired device \
                 will then need to pair again.",
                cert_path.display(),
                key_path.display()
            ))
        }
        Err(e) => return Err(format!("Failed to read {}: {e}", key_path.display())),
    };

    let fingerprint_sha256 = fingerprint_from_pem(&cert_pem)?;
    Ok(Some(TlsIdentity {
        cert_pem,
        key_pem,
        fingerprint_sha256,
    }))
}

fn generate_and_persist(
    data_dir: &Path,
    subject_alt_names: &[String],
) -> Result<TlsIdentity, String> {
    std::fs::create_dir_all(data_dir)
        .map_err(|e| format!("Failed to create {}: {e}", data_dir.display()))?;

    // `generate_simple_self_signed` rejects an empty SAN list, and a cert with
    // no SANs would be useless anyway.
    let mut sans: Vec<String> = subject_alt_names
        .iter()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect();
    sans.sort();
    sans.dedup();
    if sans.is_empty() {
        sans.push("localhost".to_string());
    }

    let certified = rcgen::generate_simple_self_signed(sans)
        .map_err(|e| format!("Failed to generate TLS certificate: {e}"))?;

    let cert_pem = certified.cert.pem();
    let key_pem = certified.key_pair.serialize_pem();
    let fingerprint_sha256 = fingerprint_from_der(certified.cert.der());

    let cert_path = TlsIdentity::cert_path(data_dir);
    let key_path = TlsIdentity::key_path(data_dir);
    std::fs::write(&cert_path, &cert_pem)
        .map_err(|e| format!("Failed to write {}: {e}", cert_path.display()))?;
    std::fs::write(&key_path, &key_pem)
        .map_err(|e| format!("Failed to write {}: {e}", key_path.display()))?;
    // The private key must not be world-readable. Best-effort: on platforms
    // without Unix permissions this is a no-op.
    restrict_to_owner(&key_path);

    tracing::info!(
        "Generated TLS identity at {} (fingerprint {})",
        cert_path.display(),
        fingerprint_sha256
    );

    Ok(TlsIdentity {
        cert_pem,
        key_pem,
        fingerprint_sha256,
    })
}

/// Owner-only access to a directory and therefore to everything inside it.
pub(crate) fn restrict_dir_to_owner(path: &Path) {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        if let Err(e) = std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o700)) {
            tracing::warn!("Could not restrict {}: {e}", path.display());
        }
    }
    #[cfg(not(unix))]
    let _ = path;
}

/// Best-effort owner-only file lock-down, used for the TLS private key (see
/// call site above) and reusable for any other sensitive file this app
/// writes (e.g. the SQLite database) on the same platform-by-platform basis.
#[cfg(unix)]
pub fn restrict_to_owner(path: &Path) {
    use std::os::unix::fs::PermissionsExt;
    let _ = std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o600));
}

/// Windows equivalent of `chmod 0600`: strip inherited ACEs and grant full
/// control to the file owner only, mirroring "owner-only" on Unix.
///
/// Implemented by shelling out to `icacls` (present on every supported
/// Windows version) rather than pulling in a Windows ACL crate, since this
/// is a single, well-documented one-shot command and not something that
/// benefits from a typed API:
///   `icacls <path> /inheritance:r /grant:r "%USERDOMAIN%\%USERNAME%":F`
/// `/inheritance:r` removes inherited permissions, `/grant:r` replaces
/// (rather than adds to) the explicit ACL with full control for the
/// current user only.
///
/// Best-effort: this cannot be exercised on real Windows in this
/// environment, so treat it as unverified until it's been run there.
#[cfg(windows)]
pub fn restrict_to_owner(path: &Path) {
    use crate::shared::tools::{self, ToolError};

    let Some(path_str) = path.to_str() else {
        tracing::warn!("Cannot restrict ACL: path is not valid UTF-8: {path:?}");
        return;
    };

    // "%USERDOMAIN%\%USERNAME%" resolves the *current* account regardless of
    // its name, which is what icacls needs on the right-hand side of /grant.
    let owner = "%USERDOMAIN%\\%USERNAME%";
    let grant_arg = format!("{owner}:F");

    match tools::ICACLS.run_sync(&[path_str, "/inheritance:r", "/grant:r", &grant_arg]) {
        Ok(_) => {
            tracing::info!("Restricted {} to the current user via icacls", path_str);
        }
        Err(ToolError::NonZeroExit { stderr, .. }) => {
            tracing::warn!("icacls failed to restrict {}: {}", path_str, stderr);
        }
        Err(e) => {
            tracing::warn!("Failed to run icacls on {}: {}", path_str, e);
        }
    }
}

#[cfg(not(any(unix, windows)))]
pub fn restrict_to_owner(_path: &Path) {}

/// Lowercase hex SHA-256 over the certificate's DER bytes — the same value
/// Android computes from the cert the TLS handshake presents.
pub fn fingerprint_from_der(der: &[u8]) -> String {
    let digest = Sha256::digest(der);
    hex::encode(digest)
}

/// Decode a PEM certificate to DER and fingerprint it.
fn fingerprint_from_pem(cert_pem: &str) -> Result<String, String> {
    let der = first_certificate_der(cert_pem)?;
    Ok(fingerprint_from_der(&der))
}

/// Extract the first `CERTIFICATE` block's DER bytes from a PEM document.
fn first_certificate_der(cert_pem: &str) -> Result<Vec<u8>, String> {
    const BEGIN: &str = "-----BEGIN CERTIFICATE-----";
    const END: &str = "-----END CERTIFICATE-----";

    let start = cert_pem
        .find(BEGIN)
        .ok_or_else(|| "TLS certificate file contains no CERTIFICATE block".to_string())?
        + BEGIN.len();
    let end = cert_pem[start..]
        .find(END)
        .ok_or_else(|| "TLS certificate file has an unterminated CERTIFICATE block".to_string())?
        + start;

    let body: String = cert_pem[start..end]
        .chars()
        .filter(|c| !c.is_whitespace())
        .collect();

    base64::Engine::decode(&base64::engine::general_purpose::STANDARD, body)
        .map_err(|e| format!("TLS certificate is not valid base64: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::tempdir;

    #[test]
    fn generates_an_identity_when_none_exists() {
        let dir = tempdir().unwrap();

        let identity =
            load_or_generate(dir.path(), &["127.0.0.1".to_string()]).unwrap();

        assert!(identity.cert_pem.contains("BEGIN CERTIFICATE"));
        assert!(!identity.key_pem.is_empty());
        assert_eq!(identity.fingerprint_sha256.len(), 64);
        assert!(identity
            .fingerprint_sha256
            .chars()
            .all(|c| c.is_ascii_hexdigit()));
        assert!(TlsIdentity::cert_path(dir.path()).exists());
        assert!(TlsIdentity::key_path(dir.path()).exists());
    }

    /// The whole pinning scheme rests on this: if the identity changed across
    /// restarts, every paired device's pin would break on every launch.
    #[test]
    fn the_identity_is_stable_across_restarts() {
        let dir = tempdir().unwrap();

        let first = load_or_generate(dir.path(), &["127.0.0.1".to_string()]).unwrap();
        let second = load_or_generate(dir.path(), &["127.0.0.1".to_string()]).unwrap();

        assert_eq!(first.fingerprint_sha256, second.fingerprint_sha256);
        assert_eq!(first.cert_pem, second.cert_pem);
    }

    /// A changed SAN list must not silently rotate the identity either.
    #[test]
    fn different_subject_alt_names_do_not_rotate_an_existing_identity() {
        let dir = tempdir().unwrap();

        let first = load_or_generate(dir.path(), &["192.168.1.5".to_string()]).unwrap();
        let second = load_or_generate(dir.path(), &["10.0.0.9".to_string()]).unwrap();

        assert_eq!(first.fingerprint_sha256, second.fingerprint_sha256);
    }

    #[test]
    fn the_fingerprint_matches_the_certificate_der() {
        let dir = tempdir().unwrap();
        let identity = load_or_generate(dir.path(), &["localhost".to_string()]).unwrap();

        let der = first_certificate_der(&identity.cert_pem).unwrap();

        assert_eq!(fingerprint_from_der(&der), identity.fingerprint_sha256);
    }

    /// Regenerating behind the user's back would break every pinned device, so
    /// a half-written identity is surfaced instead of repaired.
    #[test]
    fn a_certificate_without_its_key_is_an_error_not_a_regeneration() {
        let dir = tempdir().unwrap();
        load_or_generate(dir.path(), &["localhost".to_string()]).unwrap();
        std::fs::remove_file(TlsIdentity::key_path(dir.path())).unwrap();

        let result = load_or_generate(dir.path(), &["localhost".to_string()]);

        assert!(result.unwrap_err().contains("key"));
    }

    #[cfg(unix)]
    #[test]
    fn the_private_key_is_not_world_readable() {
        use std::os::unix::fs::PermissionsExt;
        let dir = tempdir().unwrap();
        load_or_generate(dir.path(), &["localhost".to_string()]).unwrap();

        let mode = std::fs::metadata(TlsIdentity::key_path(dir.path()))
            .unwrap()
            .permissions()
            .mode();

        assert_eq!(mode & 0o077, 0, "key should be owner-only, got {mode:o}");
    }
}
