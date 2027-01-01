//! Where the PASETO signing key lives: the OS keyring, or an owner-only file on
//! systems that have no keyring service (minimal Linux desktops).

use std::path::{Path, PathBuf};

use keyring::Entry;

const KEYRING_SERVICE: &str = "com.tunnelwand.desktop";
const KEYRING_USERNAME: &str = "paseto_local_key";
const KEY_FILE: &str = "paseto.key";
const KEY_LEN: usize = 32;

/// A place that holds one hex string. An error means it can't be used at all.
pub(crate) trait Secret {
    fn get(&self) -> Result<Option<String>, String>;
    fn set(&self, value: &str) -> Result<(), String>;
}

pub(crate) struct OsKeyring;

impl OsKeyring {
    fn entry() -> Result<Entry, String> {
        // Tests must not touch the user's keyring.
        if cfg!(test) {
            return Err("The keyring is not used in tests".to_string());
        }
        Entry::new(KEYRING_SERVICE, KEYRING_USERNAME).map_err(|e| e.to_string())
    }
}

impl Secret for OsKeyring {
    fn get(&self) -> Result<Option<String>, String> {
        match Self::entry()?.get_password() {
            Ok(value) => Ok(Some(value)),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(e) => Err(e.to_string()),
        }
    }

    fn set(&self, value: &str) -> Result<(), String> {
        Self::entry()?.set_password(value).map_err(|e| e.to_string())
    }
}

pub(crate) struct KeyStore<S: Secret> {
    keyring: S,
    file: PathBuf,
}

impl KeyStore<OsKeyring> {
    pub(crate) fn new(data_dir: &Path) -> Self {
        Self::with(OsKeyring, data_dir)
    }
}

impl<S: Secret> KeyStore<S> {
    fn with(keyring: S, data_dir: &Path) -> Self {
        Self { keyring, file: data_dir.join(KEY_FILE) }
    }

    /// The stored key, if there is one. A key left in the file moves to the
    /// keyring once one is available.
    pub(crate) fn load(&self) -> Result<Option<Vec<u8>>, String> {
        match self.keyring.get() {
            Ok(Some(value)) => return decode(&value).map(Some),
            Ok(None) => {}
            Err(e) => tracing::warn!("OS keyring unavailable: {e}"),
        }
        let value = match std::fs::read_to_string(&self.file) {
            Ok(value) => value,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(format!("Could not read the key file: {e}")),
        };
        let key = decode(value.trim())?;
        self.save(&key)?;
        Ok(Some(key))
    }

    /// Stores the key in exactly one of the two places.
    pub(crate) fn save(&self, key: &[u8]) -> Result<(), String> {
        let value = hex::encode(key);
        match self.keyring.set(&value) {
            Ok(()) => {
                match std::fs::remove_file(&self.file) {
                    Err(e) if e.kind() != std::io::ErrorKind::NotFound => {
                        Err(format!("Could not remove the old key file: {e}"))
                    }
                    _ => Ok(()),
                }
            }
            Err(e) => {
                tracing::warn!("Keeping the signing key in an owner-only file, no keyring: {e}");
                write_owner_only(&self.file, &value)
                    .map_err(|e| format!("Could not write the key file: {e}"))
            }
        }
    }
}

fn decode(value: &str) -> Result<Vec<u8>, String> {
    let key = hex::decode(value).map_err(|e| e.to_string())?;
    if key.len() != KEY_LEN {
        return Err("Stored PASETO key has invalid length".to_string());
    }
    Ok(key)
}

/// Restricted before the key goes in, so it is never readable by others.
fn write_owner_only(path: &Path, value: &str) -> std::io::Result<()> {
    std::fs::File::create(path)?;
    crate::shared::tls::restrict_to_owner(path);
    std::fs::write(path, value)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Mutex;

    #[derive(Default)]
    struct Fake {
        broken: bool,
        value: Mutex<Option<String>>,
    }

    impl Secret for Fake {
        fn get(&self) -> Result<Option<String>, String> {
            if self.broken {
                return Err("no service".into());
            }
            Ok(self.value.lock().unwrap().clone())
        }
        fn set(&self, value: &str) -> Result<(), String> {
            if self.broken {
                return Err("no service".into());
            }
            *self.value.lock().unwrap() = Some(value.into());
            Ok(())
        }
    }

    fn broken() -> Fake {
        Fake { broken: true, ..Fake::default() }
    }

    #[test]
    fn without_a_keyring_the_key_survives_in_a_file() {
        let dir = tempfile::tempdir().unwrap();
        let store = KeyStore::with(broken(), dir.path());

        assert_eq!(store.load().unwrap(), None);
        store.save(&[7; KEY_LEN]).unwrap();

        assert_eq!(store.load().unwrap(), Some(vec![7; KEY_LEN]));
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = std::fs::metadata(dir.path().join(KEY_FILE)).unwrap().permissions().mode();
            assert_eq!(mode & 0o777, 0o600);
        }
    }

    #[test]
    fn a_file_key_moves_to_the_keyring_when_one_appears() {
        let dir = tempfile::tempdir().unwrap();
        KeyStore::with(broken(), dir.path()).save(&[7; KEY_LEN]).unwrap();

        let store = KeyStore::with(Fake::default(), dir.path());

        assert_eq!(store.load().unwrap(), Some(vec![7; KEY_LEN]));
        assert!(!dir.path().join(KEY_FILE).exists());
        assert!(store.keyring.get().unwrap().is_some());
    }

    #[test]
    fn a_damaged_key_is_an_error_rather_than_replaced() {
        let dir = tempfile::tempdir().unwrap();
        std::fs::write(dir.path().join(KEY_FILE), "abcd").unwrap();

        assert!(KeyStore::with(broken(), dir.path()).load().is_err());
    }
}
