//! External-tool abstraction: a single place that knows how to find and run
//! every third-party binary this app shells out to (ffmpeg, ffprobe,
//! pdftoppm, LibreOffice, ImageMagick's `convert`, plus a handful of
//! OS-native utilities used by the platform bridge and TLS key hardening).
//!
//! Every call site that used to build a raw `std::process::Command` /
//! `tokio::process::Command` directly now goes through a [`Tool`] instead,
//! so binary resolution, timeouts, and "not installed" reporting are
//! consistent everywhere rather than reimplemented per call site.
//!
//! ```text
//! Tool::locate()  -> PATH, then a short list of common per-OS install
//!                    locations, cached per tool name so a busy scan does
//!                    not re-stat the filesystem for every file.
//! Tool::run_sync  -> for callers that are not already in an async context
//!                    (the `PlatformBridge` trait is sync).
//! Tool::run       -> for callers already inside an async fn/task.
//! ```

use std::collections::HashMap;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::process::Stdio;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

// =============================================================================
// Errors / output
// =============================================================================

/// Everything that can go wrong running a [`Tool`], split out so callers can
/// tell "not installed" (usually worth a friendly message / install hint)
/// apart from a generic spawn failure or the tool simply failing.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ToolError {
    /// Neither PATH nor any known install location had the binary.
    NotInstalled(String),
    /// The binary was located but the OS could not start it (permissions,
    /// exec-format error, the file vanished between locate() and spawn, …).
    SpawnFailed(String),
    /// The process ran to completion but exited non-zero.
    NonZeroExit {
        tool: String,
        status: Option<i32>,
        stderr: String,
    },
    /// The process did not finish inside the configured timeout and was
    /// killed.
    TimedOut(String),
}

impl std::fmt::Display for ToolError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            ToolError::NotInstalled(name) => write!(
                f,
                "{name} is not installed (not found on PATH or in common install locations)"
            ),
            ToolError::SpawnFailed(msg) => write!(f, "failed to run: {msg}"),
            ToolError::NonZeroExit {
                tool,
                status,
                stderr,
            } => {
                let stderr = stderr.trim();
                match (status, stderr.is_empty()) {
                    (Some(code), true) => write!(f, "{tool} exited with status {code}"),
                    (Some(code), false) => write!(f, "{tool} exited with status {code}: {stderr}"),
                    (None, true) => write!(f, "{tool} was terminated"),
                    (None, false) => write!(f, "{tool} was terminated: {stderr}"),
                }
            }
            ToolError::TimedOut(name) => write!(f, "{name} timed out"),
        }
    }
}

impl std::error::Error for ToolError {}

/// Lets call sites keep using `.map_err(|e| e.to_string())`-shaped code, or
/// just `?` straight into a `Result<_, String>`.
impl From<ToolError> for String {
    fn from(e: ToolError) -> String {
        e.to_string()
    }
}

/// Captured output of a tool invocation that exited successfully.
#[derive(Debug, Clone, Default)]
pub struct ToolOutput {
    pub stdout: Vec<u8>,
    pub stderr: Vec<u8>,
}

impl ToolOutput {
    pub fn stdout_string(&self) -> String {
        String::from_utf8_lossy(&self.stdout).into_owned()
    }

    pub fn stderr_string(&self) -> String {
        String::from_utf8_lossy(&self.stderr).into_owned()
    }
}

/// Put before every `-i` that reads a library file. A file's content, not its
/// name, picks the demuxer, so without this a "video" can be a playlist that
/// pulls in other files or URLs.
pub const MEDIA_INPUT_ARGS: [&str; 4] = [
    "-protocol_whitelist",
    "file,pipe",
    "-format_whitelist",
    "mov,matroska,webm,avi,mpegts,mpeg,mpegvideo,h264,hevc,flv,asf,ogg,wav,mp3,flac,aac,ac3,amr,aiff,ape,wv,image2,jpeg_pipe,png_pipe,gif,webp_pipe,bmp_pipe,tiff_pipe,heif",
];

/// Most output kept from one tool run. A crafted file can make a tool print
/// without end.
const MAX_TOOL_OUTPUT_BYTES: u64 = 16 * 1024 * 1024;

/// Keeps the first [`MAX_TOOL_OUTPUT_BYTES`] and drains the rest so the child
/// never blocks on a full pipe.
fn read_capped(mut pipe: impl Read) -> Vec<u8> {
    let mut buf = Vec::new();
    let _ = pipe.by_ref().take(MAX_TOOL_OUTPUT_BYTES).read_to_end(&mut buf);
    let _ = std::io::copy(&mut pipe, &mut std::io::sink());
    buf
}

async fn read_capped_async(pipe: Option<impl tokio::io::AsyncRead + Unpin>) -> Vec<u8> {
    use tokio::io::AsyncReadExt;
    let mut buf = Vec::new();
    if let Some(mut pipe) = pipe {
        let _ = (&mut pipe)
            .take(MAX_TOOL_OUTPUT_BYTES)
            .read_to_end(&mut buf)
            .await;
        let _ = tokio::io::copy(&mut pipe, &mut tokio::io::sink()).await;
    }
    buf
}

/// Kills the tool and whatever it started. A surviving grandchild would keep
/// the output pipes open and hang the caller for good.
fn kill_tree(pid: u32) {
    #[cfg(unix)]
    let result = std::process::Command::new("kill")
        .args(["-KILL", "--", &format!("-{pid}")])
        .stderr(Stdio::null())
        .status();
    #[cfg(windows)]
    let result = std::process::Command::new("taskkill")
        .args(["/T", "/F", "/PID", &pid.to_string()])
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status();
    if let Err(e) = result {
        tracing::warn!("Could not stop tool process {pid}: {e}");
    }
}

// =============================================================================
// Tool
// =============================================================================

/// A single external binary this app knows how to find and invoke.
///
/// All fields are plain `'static` data so the known tools below can be
/// declared as `const`s — there is nothing here that needs to be built at
/// runtime.
#[derive(Debug, Clone, Copy)]
pub struct Tool {
    /// Stable identifier, also the cache key and the name shown in errors
    /// and in the `list_tools` UI.
    pub name: &'static str,
    /// Bare binary names tried on PATH, in order. An entry containing a
    /// path separator is instead checked directly (used for the couple of
    /// OS-versioned defaults, e.g. VLC's default install path).
    candidates: &'static [&'static str],
    /// Extra absolute paths to check after PATH comes up empty — common
    /// per-OS install locations (Homebrew prefixes, Program Files, …).
    /// Harmless to list locations for an OS other than the one currently
    /// running: `Path::is_file()` on a path that doesn't exist on this
    /// platform just returns `false`.
    extra_paths: &'static [&'static str],
    /// Default timeout applied by [`Tool::run`] / [`Tool::run_sync`]. A
    /// call site that needs a different bound (e.g. a long clip export)
    /// can use [`Tool::run_with_timeout`] / [`Tool::run_sync_with_timeout`]
    /// instead.
    pub timeout: Duration,
    /// Flag/argument that prints a version string cheaply (used by
    /// `list_tools`), if the tool supports one.
    version_flag: Option<&'static str>,
    /// Whether this tool is a user-installable dependency worth surfacing
    /// in the desktop UI's "External tools" settings section. OS-native
    /// plumbing (lsblk, xdg-open, `which`, icacls, …) still goes through
    /// this same abstraction but is not something a user installs, so it's
    /// left out of that list.
    pub user_facing: bool,
    apt_pkg: &'static str,
    brew_pkg: &'static str,
    windows_hint: &'static str,
}

impl Tool {
    /// Resolve this tool to a concrete path, checking PATH first and then
    /// `extra_paths`. Results are cached per tool name (see [`tool_cache`])
    /// so a hot loop (thumbnail generation over a large scan, say) does not
    /// re-stat the filesystem once per file.
    pub fn locate(&self) -> Option<PathBuf> {
        if let Some(hit) = tool_cache().lock().unwrap().get(self.name) {
            return hit.clone();
        }
        let found = self.probe();
        tool_cache()
            .lock()
            .unwrap()
            .insert(self.name, found.clone());
        found
    }

    fn probe(&self) -> Option<PathBuf> {
        for candidate in self.candidates {
            if candidate.contains('/') || candidate.contains('\\') {
                let p = Path::new(candidate);
                if p.is_file() {
                    return Some(p.to_path_buf());
                }
                continue;
            }
            if let Some(p) = find_on_path(candidate) {
                return Some(p);
            }
        }
        for extra in self.extra_paths {
            let p = Path::new(extra);
            if p.is_file() {
                return Some(p.to_path_buf());
            }
        }
        None
    }

    /// Run synchronously (for callers that are not already inside an async
    /// fn — the `PlatformBridge` trait and most of `media::service` are
    /// plain sync code) using this tool's default timeout.
    pub fn run_sync(&self, args: &[&str]) -> Result<ToolOutput, ToolError> {
        self.run_sync_with_timeout(args, self.timeout)
    }

    /// Same as [`Tool::run_sync`] with an explicit timeout override.
    pub fn run_sync_with_timeout(
        &self,
        args: &[&str],
        timeout: Duration,
    ) -> Result<ToolOutput, ToolError> {
        let path = self
            .locate()
            .ok_or_else(|| ToolError::NotInstalled(self.name.to_string()))?;

        let mut cmd = std::process::Command::new(&path);
        cmd.args(args)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped());
        #[cfg(unix)]
        std::os::unix::process::CommandExt::process_group(&mut cmd, 0);
        let mut child = cmd
            .spawn()
            .map_err(|e| ToolError::SpawnFailed(format!("{}: {e}", self.name)))?;

        let stdout_pipe = child.stdout.take();
        let stderr_pipe = child.stderr.take();
        let stdout_reader = std::thread::spawn(move || stdout_pipe.map(read_capped).unwrap_or_default());
        let stderr_reader = std::thread::spawn(move || stderr_pipe.map(read_capped).unwrap_or_default());

        enum WaitOutcome {
            Exited(std::process::ExitStatus),
            TimedOut,
            WaitFailed(std::io::Error),
        }

        let deadline = Instant::now() + timeout;
        let wait_result = loop {
            match child.try_wait() {
                Ok(Some(status)) => break WaitOutcome::Exited(status),
                Ok(None) => {
                    if Instant::now() >= deadline {
                        kill_tree(child.id());
                        let _ = child.kill();
                        let _ = child.wait();
                        break WaitOutcome::TimedOut;
                    }
                    std::thread::sleep(Duration::from_millis(50));
                }
                Err(e) => break WaitOutcome::WaitFailed(e),
            }
        };

        let stdout = stdout_reader.join().unwrap_or_default();
        let stderr = stderr_reader.join().unwrap_or_default();

        match wait_result {
            WaitOutcome::Exited(status) if status.success() => Ok(ToolOutput { stdout, stderr }),
            WaitOutcome::Exited(status) => Err(ToolError::NonZeroExit {
                tool: self.name.to_string(),
                status: status.code(),
                stderr: String::from_utf8_lossy(&stderr).into_owned(),
            }),
            WaitOutcome::TimedOut => Err(ToolError::TimedOut(self.name.to_string())),
            WaitOutcome::WaitFailed(e) => Err(ToolError::SpawnFailed(format!(
                "{}: wait failed: {e}",
                self.name
            ))),
        }
    }

    /// Run asynchronously (for callers already inside an async fn/task,
    /// e.g. clip export) using this tool's default timeout.
    pub async fn run(&self, args: &[&str]) -> Result<ToolOutput, ToolError> {
        self.run_with_timeout(args, self.timeout).await
    }

    /// Same as [`Tool::run`] with an explicit timeout override.
    pub async fn run_with_timeout(
        &self,
        args: &[&str],
        timeout: Duration,
    ) -> Result<ToolOutput, ToolError> {
        let path = self
            .locate()
            .ok_or_else(|| ToolError::NotInstalled(self.name.to_string()))?;

        let mut cmd = tokio::process::Command::new(&path);
        cmd.args(args)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            // Make sure a timed-out child doesn't outlive the future that
            // was waiting on it.
            .kill_on_drop(true);
        #[cfg(unix)]
        cmd.process_group(0);
        let mut child = cmd
            .spawn()
            .map_err(|e| ToolError::SpawnFailed(format!("{}: {e}", self.name)))?;
        let pid = child.id();
        let stdout_pipe = child.stdout.take();
        let stderr_pipe = child.stderr.take();

        let run = async {
            let (stdout, stderr, status) = tokio::join!(
                read_capped_async(stdout_pipe),
                read_capped_async(stderr_pipe),
                child.wait(),
            );
            status.map(|status| (status, stdout, stderr))
        };
        match tokio::time::timeout(timeout, run).await {
            Ok(Ok((status, stdout, stderr))) if status.success() => {
                Ok(ToolOutput { stdout, stderr })
            }
            Ok(Ok((status, _, stderr))) => Err(ToolError::NonZeroExit {
                tool: self.name.to_string(),
                status: status.code(),
                stderr: String::from_utf8_lossy(&stderr).into_owned(),
            }),
            Ok(Err(e)) => Err(ToolError::SpawnFailed(format!("{}: {e}", self.name))),
            Err(_) => {
                if let Some(pid) = pid {
                    kill_tree(pid);
                }
                Err(ToolError::TimedOut(self.name.to_string()))
            }
        }
    }

    /// Spawn without waiting for completion — for launching a GUI app the OS
    /// is expected to keep running well after this call returns (`xdg-open`,
    /// macOS `open`, Windows `cmd /c start`). stdout/stderr are discarded,
    /// matching every pre-existing "open this file" call site, which never
    /// waited on or captured the child either.
    pub fn spawn_detached(&self, args: &[&str]) -> Result<(), ToolError> {
        let path = self
            .locate()
            .ok_or_else(|| ToolError::NotInstalled(self.name.to_string()))?;
        std::process::Command::new(&path)
            .args(args)
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn()
            .map_err(|e| ToolError::SpawnFailed(format!("{}: {e}", self.name)))?;
        Ok(())
    }

    /// Best-effort first line of `<tool> <version_flag>`. Some tools (e.g.
    /// `pdftoppm -v`) print their version and exit non-zero, so this looks
    /// at stderr too rather than only trusting a clean exit.
    fn probe_version(&self) -> Option<String> {
        let flag = self.version_flag?;
        let first_line = |bytes: &[u8]| {
            String::from_utf8_lossy(bytes)
                .lines()
                .find(|l| !l.trim().is_empty())
                .map(|l| l.trim().to_string())
        };
        match self.run_sync_with_timeout(&[flag], Duration::from_secs(5)) {
            Ok(out) => first_line(&out.stdout).or_else(|| first_line(&out.stderr)),
            Err(ToolError::NonZeroExit { stderr, .. }) => first_line(stderr.as_bytes()),
            Err(_) => None,
        }
    }

    /// OS-appropriate one-liner suggesting how to install this tool.
    ///
    /// Branches on `std::env::consts::OS` (checked at runtime) rather than
    /// `#[cfg(target_os = ...)]` so every field is exercised by whichever
    /// platform this actually builds on — a `#[cfg]`-per-branch version would
    /// leave e.g. `brew_pkg` dead code (and clippy's `-D warnings` unhappy)
    /// on every non-macOS build.
    pub fn install_hint(&self) -> String {
        match std::env::consts::OS {
            "macos" => {
                if self.brew_pkg.is_empty() {
                    self.windows_hint.to_string() // generic fallback note
                } else {
                    format!("brew install {}", self.brew_pkg)
                }
            }
            "linux" => {
                if self.apt_pkg.is_empty() {
                    self.windows_hint.to_string()
                } else {
                    format!("sudo apt install {}", self.apt_pkg)
                }
            }
            "windows" => self.windows_hint.to_string(),
            _ => format!("Install {} for your platform.", self.name),
        }
    }
}

/// Spawn an arbitrary, caller-provided program without waiting for
/// completion. Used for "open with a specific player" call sites, where the
/// binary is a user-selected name/path (already checked against a whitelist
/// by the caller) rather than one of the fixed entries in [`KNOWN_TOOLS`],
/// so there is nothing to resolve through [`Tool::locate`]'s cache — the OS
/// does its own PATH resolution at spawn time exactly as it did before this
/// module existed.
pub fn spawn_program_detached(program: &str, args: &[&str]) -> Result<(), ToolError> {
    std::process::Command::new(program)
        .args(args)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn()
        .map_err(|e| ToolError::SpawnFailed(format!("{program}: {e}")))?;
    Ok(())
}

/// Search `PATH` for `bin`, returning the first match. On Windows a bare
/// name with no extension also tries `<name>.exe`, since `CreateProcess`
/// does not do `PATHEXT` resolution for us the way a shell would.
fn find_on_path(bin: &str) -> Option<PathBuf> {
    let path_var = std::env::var_os("PATH")?;
    for dir in std::env::split_paths(&path_var) {
        let candidate = dir.join(bin);
        if candidate.is_file() {
            return Some(candidate);
        }
        #[cfg(windows)]
        {
            if Path::new(bin).extension().is_none() {
                let with_exe = dir.join(format!("{bin}.exe"));
                if with_exe.is_file() {
                    return Some(with_exe);
                }
            }
        }
    }
    None
}

/// Per-tool-name cache of `locate()` results, so a scan touching thousands
/// of files doesn't re-probe PATH once per file.
fn tool_cache() -> &'static Mutex<HashMap<&'static str, Option<PathBuf>>> {
    static CACHE: OnceLock<Mutex<HashMap<&'static str, Option<PathBuf>>>> = OnceLock::new();
    CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

// =============================================================================
// Known tools
// =============================================================================
//
// One `const Tool` per binary this app ever shells out to. Grouped as
// "content tools" (user-installable, surfaced in Settings → External tools)
// and "OS plumbing" (always expected to ship with the OS, still routed
// through `Tool` for consistent locate()/timeout/error handling, but not
// shown to the user as something to install).

/// Video/audio thumbnailing, clip export, duration/subtitle/chapter probing.
pub const FFMPEG: Tool = Tool {
    name: "ffmpeg",
    candidates: &["ffmpeg"],
    extra_paths: &[
        "/opt/homebrew/bin/ffmpeg",
        "/usr/local/bin/ffmpeg",
        "/usr/bin/ffmpeg",
        r"C:\Program Files\ffmpeg\bin\ffmpeg.exe",
    ],
    timeout: Duration::from_secs(30),
    version_flag: Some("-version"),
    user_facing: true,
    apt_pkg: "ffmpeg",
    brew_pkg: "ffmpeg",
    windows_hint: "No package-manager build on Windows — download a release from https://ffmpeg.org/download.html and add its bin folder to PATH.",
};

/// Video metadata probing (`GET /api/v1/videos/:id`). Ships in the same
/// package as ffmpeg on every platform.
pub const FFPROBE: Tool = Tool {
    name: "ffprobe",
    candidates: &["ffprobe"],
    extra_paths: &[
        "/opt/homebrew/bin/ffprobe",
        "/usr/local/bin/ffprobe",
        "/usr/bin/ffprobe",
        r"C:\Program Files\ffmpeg\bin\ffprobe.exe",
    ],
    timeout: Duration::from_secs(15),
    version_flag: Some("-version"),
    user_facing: true,
    apt_pkg: "ffmpeg",
    brew_pkg: "ffmpeg",
    windows_hint: "Bundled with the ffmpeg Windows build — see https://ffmpeg.org/download.html.",
};

/// PDF → JPEG thumbnails (poppler-utils).
pub const PDFTOPPM: Tool = Tool {
    name: "pdftoppm",
    candidates: &["pdftoppm"],
    extra_paths: &[
        "/opt/homebrew/bin/pdftoppm",
        "/usr/local/bin/pdftoppm",
        "/usr/bin/pdftoppm",
        r"C:\Program Files\poppler\Library\bin\pdftoppm.exe",
    ],
    timeout: Duration::from_secs(30),
    version_flag: Some("-v"),
    user_facing: true,
    apt_pkg: "poppler-utils",
    brew_pkg: "poppler",
    windows_hint: "Install poppler for Windows (e.g. the oschwartz10612/poppler-windows releases on GitHub) and add its bin folder to PATH.",
};

/// Headless document → PNG export for thumbnailing docx/pptx/odt/etc.
pub const LIBREOFFICE: Tool = Tool {
    name: "libreoffice",
    candidates: &["libreoffice", "soffice"],
    extra_paths: &[
        "/Applications/LibreOffice.app/Contents/MacOS/soffice",
        "/usr/bin/libreoffice",
        "/usr/bin/soffice",
        r"C:\Program Files\LibreOffice\program\soffice.exe",
    ],
    timeout: Duration::from_secs(60),
    version_flag: Some("--version"),
    user_facing: true,
    apt_pkg: "libreoffice",
    brew_pkg: "libreoffice",
    windows_hint: "Download the installer from https://www.libreoffice.org/download/download/.",
};

/// ImageMagick's `convert`: image thumbnails for formats ffmpeg doesn't
/// handle well, and the resize step after a LibreOffice PNG export.
pub const CONVERT: Tool = Tool {
    name: "convert",
    candidates: &["convert"],
    extra_paths: &[
        "/opt/homebrew/bin/convert",
        "/usr/local/bin/convert",
        "/usr/bin/convert",
    ],
    timeout: Duration::from_secs(30),
    version_flag: Some("-version"),
    user_facing: true,
    apt_pkg: "imagemagick",
    brew_pkg: "imagemagick",
    windows_hint: "Download the installer from https://imagemagick.org/script/download.php#windows.",
};

/// Linux: enumerate mounted + unmounted block devices for the drive picker.
pub const LSBLK: Tool = Tool {
    name: "lsblk",
    candidates: &["lsblk"],
    extra_paths: &["/usr/bin/lsblk", "/bin/lsblk"],
    timeout: Duration::from_secs(5),
    version_flag: None,
    user_facing: false,
    apt_pkg: "util-linux",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Linux: mount a block device via polkit, no password prompt needed on a
/// logged-in desktop session.
pub const UDISKSCTL: Tool = Tool {
    name: "udisksctl",
    candidates: &["udisksctl"],
    extra_paths: &["/usr/bin/udisksctl"],
    timeout: Duration::from_secs(10),
    version_flag: None,
    user_facing: false,
    apt_pkg: "udisks2",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Linux: open a file with the desktop's registered default application.
pub const XDG_OPEN: Tool = Tool {
    name: "xdg-open",
    candidates: &["xdg-open"],
    extra_paths: &["/usr/bin/xdg-open"],
    timeout: Duration::from_secs(5),
    version_flag: None,
    user_facing: false,
    apt_pkg: "xdg-utils",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Linux/macOS: PATH lookup used by `PlatformBridge::is_app_installed`.
pub const WHICH: Tool = Tool {
    name: "which",
    candidates: &["which"],
    extra_paths: &["/usr/bin/which"],
    timeout: Duration::from_secs(5),
    version_flag: None,
    user_facing: false,
    apt_pkg: "debianutils",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// macOS: mount a volume.
pub const DISKUTIL: Tool = Tool {
    name: "diskutil",
    candidates: &["diskutil"],
    extra_paths: &["/usr/sbin/diskutil"],
    timeout: Duration::from_secs(15),
    version_flag: None,
    user_facing: false,
    apt_pkg: "",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// macOS: open a file with the registered default application.
pub const OPEN: Tool = Tool {
    name: "open",
    candidates: &["open"],
    extra_paths: &["/usr/bin/open"],
    timeout: Duration::from_secs(5),
    version_flag: None,
    user_facing: false,
    apt_pkg: "",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Windows: `cmd /c start` opens a file with its default handler.
pub const CMD: Tool = Tool {
    name: "cmd",
    candidates: &["cmd"],
    extra_paths: &[r"C:\Windows\System32\cmd.exe"],
    timeout: Duration::from_secs(10),
    version_flag: None,
    user_facing: false,
    apt_pkg: "",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Windows: PATH lookup used by `PlatformBridge::is_app_installed`.
pub const WHERE: Tool = Tool {
    name: "where",
    candidates: &["where"],
    extra_paths: &[r"C:\Windows\System32\where.exe"],
    timeout: Duration::from_secs(5),
    version_flag: None,
    user_facing: false,
    apt_pkg: "",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Windows: owner-only ACL lock-down for the TLS private key.
pub const ICACLS: Tool = Tool {
    name: "icacls",
    candidates: &["icacls"],
    extra_paths: &[r"C:\Windows\System32\icacls.exe"],
    timeout: Duration::from_secs(10),
    version_flag: None,
    user_facing: false,
    apt_pkg: "",
    brew_pkg: "",
    windows_hint: "Not applicable on this OS.",
};

/// Every tool the app knows about — the source of truth for `list_tools`
/// (filtered to `user_facing`) and for anything that wants to enumerate the
/// full registry.
pub const KNOWN_TOOLS: &[Tool] = &[
    FFMPEG, FFPROBE, PDFTOPPM, LIBREOFFICE, CONVERT, LSBLK, UDISKSCTL, XDG_OPEN, WHICH, DISKUTIL,
    OPEN, CMD, WHERE, ICACLS,
];

// =============================================================================
// Tauri command
// =============================================================================

/// One row of the `list_tools` report.
#[derive(Debug, Clone, serde::Serialize)]
pub struct ToolStatus {
    pub name: String,
    pub found: bool,
    pub path: Option<String>,
    pub version: Option<String>,
    pub install_hint: Option<String>,
}

/// Report on every user-facing external tool (ffmpeg, ffprobe, pdftoppm,
/// LibreOffice, ImageMagick): whether it's installed, where, its version if
/// cheaply obtainable, and an install hint when it's missing. Backs the
/// Settings → "External tools" panel.
#[tauri::command]
pub async fn list_tools() -> Result<Vec<ToolStatus>, String> {
    // Every step here is a local filesystem stat plus, at most, one quick
    // `--version` invocation per tool — cheap enough to run inline on the
    // async executor without a `spawn_blocking`.
    Ok(KNOWN_TOOLS
        .iter()
        .filter(|t| t.user_facing)
        .map(|tool| {
            let path = tool.locate();
            let found = path.is_some();
            ToolStatus {
                name: tool.name.to_string(),
                found,
                path: path.map(|p| p.to_string_lossy().into_owned()),
                version: if found { tool.probe_version() } else { None },
                install_hint: if found {
                    None
                } else {
                    Some(tool.install_hint())
                },
            }
        })
        .collect())
}

// =============================================================================
// Tests
// =============================================================================

#[cfg(test)]
mod tests {
    /// Audit F71: a tool's children must not keep the caller waiting past the
    /// timeout.
    #[cfg(unix)]
    /// F71.
    #[test]
    fn a_timeout_also_ends_grandchildren() {
        let shell = Tool {
            name: "test-shell",
            candidates: &["sh"],
            ..FFMPEG
        };
        let started = std::time::Instant::now();
        let result = shell.run_sync_with_timeout(
            &["-c", "sleep 30 & sleep 30"],
            std::time::Duration::from_millis(300),
        );
        assert!(result.is_err());
        assert!(started.elapsed() < std::time::Duration::from_secs(5));
    }

    use super::*;

    /// `locate()`/`run_sync` tests build one-off `Tool`s pointing at an
    /// absolute path in a tempdir rather than mutating `PATH`, so they stay
    /// hermetic under `cargo test`'s parallel execution.
    fn tool_at(name: &'static str, path: &'static str, timeout: Duration) -> Tool {
        Tool {
            name,
            candidates: Box::leak(vec![path].into_boxed_slice()),
            extra_paths: &[],
            timeout,
            version_flag: None,
            user_facing: false,
            apt_pkg: "",
            brew_pkg: "",
            windows_hint: "",
        }
    }

    #[test]
    fn locate_returns_none_for_a_missing_binary() {
        let tool = tool_at(
            "tw_test_missing_tool",
            "/definitely/not/a/real/path/binary_xyz",
            Duration::from_secs(1),
        );
        assert_eq!(tool.locate(), None);
    }

    #[test]
    fn locate_finds_an_absolute_path_candidate() {
        let dir = tempfile::tempdir().unwrap();
        let bin = dir.path().join("tw_test_present_tool");
        std::fs::write(&bin, "#!/bin/sh\nexit 0\n").unwrap();
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            std::fs::set_permissions(&bin, std::fs::Permissions::from_mode(0o755)).unwrap();
        }
        let bin_str: &'static str = Box::leak(bin.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at("tw_test_present_tool", bin_str, Duration::from_secs(1));
        assert_eq!(tool.locate(), Some(bin));
    }

    #[test]
    fn locate_caches_the_result() {
        let dir = tempfile::tempdir().unwrap();
        let bin = dir.path().join("tw_test_cache_tool");
        std::fs::write(&bin, "#!/bin/sh\nexit 0\n").unwrap();
        let bin_str: &'static str = Box::leak(bin.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at("tw_test_cache_tool", bin_str, Duration::from_secs(1));

        assert_eq!(tool.locate(), Some(bin.clone()));

        // Delete the binary — a cache-backed second call must still report
        // the old path rather than re-probing and finding nothing.
        std::fs::remove_file(&bin).unwrap();
        assert_eq!(tool.locate(), Some(bin));
    }

    #[cfg(unix)]
    #[test]
    fn run_sync_reports_not_installed() {
        let tool = tool_at(
            "tw_test_run_missing",
            "/definitely/not/a/real/path/binary_xyz",
            Duration::from_secs(1),
        );
        let err = tool.run_sync(&[]).unwrap_err();
        assert!(matches!(err, ToolError::NotInstalled(_)));
        assert!(err.to_string().contains("tw_test_run_missing"));
    }

    #[cfg(unix)]
    fn write_script(dir: &std::path::Path, name: &str, body: &str) -> PathBuf {
        use std::os::unix::fs::PermissionsExt;
        let path = dir.join(name);
        std::fs::write(&path, body).unwrap();
        std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o755)).unwrap();
        path
    }

    #[cfg(unix)]
    #[test]
    fn run_sync_captures_success_output() {
        let dir = tempfile::tempdir().unwrap();
        let script = write_script(
            dir.path(),
            "ok.sh",
            "#!/bin/sh\necho hello-stdout\necho hello-stderr 1>&2\nexit 0\n",
        );
        let script_str: &'static str =
            Box::leak(script.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at("tw_test_ok_script", script_str, Duration::from_secs(5));

        let out = tool.run_sync(&[]).unwrap();
        assert_eq!(out.stdout_string().trim(), "hello-stdout");
        assert_eq!(out.stderr_string().trim(), "hello-stderr");
    }

    #[cfg(unix)]
    #[test]
    fn run_sync_reports_non_zero_exit() {
        let dir = tempfile::tempdir().unwrap();
        let script = write_script(dir.path(), "fail.sh", "#!/bin/sh\nexit 7\n");
        let script_str: &'static str =
            Box::leak(script.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at("tw_test_fail_script", script_str, Duration::from_secs(5));

        let err = tool.run_sync(&[]).unwrap_err();
        match err {
            ToolError::NonZeroExit { status, .. } => assert_eq!(status, Some(7)),
            other => panic!("expected NonZeroExit, got {other:?}"),
        }
    }

    #[cfg(unix)]
    #[test]
    fn run_sync_times_out_and_kills_the_child() {
        let dir = tempfile::tempdir().unwrap();
        let script = write_script(dir.path(), "slow.sh", "#!/bin/sh\nsleep 5\n");
        let script_str: &'static str =
            Box::leak(script.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at(
            "tw_test_slow_script",
            script_str,
            Duration::from_millis(100),
        );

        let err = tool.run_sync(&[]).unwrap_err();
        assert!(matches!(err, ToolError::TimedOut(_)));
    }

    #[cfg(unix)]
    #[tokio::test]
    async fn async_run_captures_success_output() {
        let dir = tempfile::tempdir().unwrap();
        let script = write_script(dir.path(), "ok_async.sh", "#!/bin/sh\necho async-ok\n");
        let script_str: &'static str =
            Box::leak(script.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at("tw_test_async_ok", script_str, Duration::from_secs(5));

        let out = tool.run(&[]).await.unwrap();
        assert_eq!(out.stdout_string().trim(), "async-ok");
    }

    #[cfg(unix)]
    #[tokio::test]
    async fn async_run_times_out() {
        let dir = tempfile::tempdir().unwrap();
        let script = write_script(dir.path(), "slow_async.sh", "#!/bin/sh\nsleep 5\n");
        let script_str: &'static str =
            Box::leak(script.to_string_lossy().into_owned().into_boxed_str());
        let tool = tool_at(
            "tw_test_async_slow",
            script_str,
            Duration::from_millis(100),
        );

        let err = tool.run(&[]).await.unwrap_err();
        assert!(matches!(err, ToolError::TimedOut(_)));
    }

    #[test]
    fn known_tools_names_are_unique() {
        let mut names: Vec<&str> = KNOWN_TOOLS.iter().map(|t| t.name).collect();
        let before = names.len();
        names.sort_unstable();
        names.dedup();
        assert_eq!(names.len(), before, "duplicate tool name in KNOWN_TOOLS");
    }

    #[tokio::test]
    async fn list_tools_reports_only_user_facing_tools() {
        let statuses = list_tools().await.unwrap();
        let expected_facing = KNOWN_TOOLS.iter().filter(|t| t.user_facing).count();
        assert_eq!(statuses.len(), expected_facing);
        for status in &statuses {
            assert!(KNOWN_TOOLS
                .iter()
                .any(|t| t.user_facing && t.name == status.name));
            if !status.found {
                assert!(status.install_hint.is_some());
                assert!(status.path.is_none());
            }
        }
    }
}
