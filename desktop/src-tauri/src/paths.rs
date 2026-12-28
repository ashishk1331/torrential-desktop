//! Where the desktop shell finds the engine's files, resolved the same way the engine resolves them.
//!
//! The desktop app shares the engine's per-user paths with the CLI and the TUI, so downloads,
//! config, saved titles, watch positions, and paired devices are common to every frontend.

use std::fmt;
use std::fs;
use std::path::{Path, PathBuf};

/// The engine's files for one user.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Paths {
    pub config: PathBuf,
    pub state: PathBuf,
    pub cache: PathBuf,
    /// What torrential keeps for the person, such as the plays it is downloading.
    pub data: PathBuf,
    pub runtime: PathBuf,
    pub downloads: PathBuf,
}

/// Why the default locations could not be resolved.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PathError {
    pub message: String,
}

impl fmt::Display for PathError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message)
    }
}

impl std::error::Error for PathError {}

fn no_home() -> PathError {
    PathError { message: "HOME is not set, so torrential has no default location for its files".to_string() }
}

impl Paths {
    /// The paths the engine uses for this user, resolved from the process environment.
    ///
    /// `downloads_hint` is the operating system's Downloads folder when the caller can ask for it
    /// (for example through Tauri's path resolver). The engine uses the same folder for plays.
    pub fn from_process(downloads_hint: Option<PathBuf>) -> Result<Paths, PathError> {
        let env = |key: &str| std::env::var(key).ok();
        let home = std::env::var_os("HOME")
            .filter(|value| !value.is_empty())
            .or_else(|| std::env::var_os("USERPROFILE").filter(|value| !value.is_empty()))
            .map(PathBuf::from);
        let os_downloads = downloads_hint.or_else(|| os_downloads(&env, home.as_deref()));
        Self::resolve(&env, home, os_downloads, uid())
    }

    /// Resolves the paths from an environment lookup, a home folder, the operating system's
    /// Downloads folder, and the user's ID. The engine's `daemon.Paths.resolve` is the reference.
    pub fn resolve(
        env: &dyn Fn(&str) -> Option<String>,
        home: Option<PathBuf>,
        os_downloads: Option<PathBuf>,
        uid: u32,
    ) -> Result<Paths, PathError> {
        let own = env("TORRENTIAL_HOME").filter(|value| !value.is_empty()).map(PathBuf::from);
        let downloads = match (os_downloads, home.as_ref()) {
            (Some(dir), _) => dir.join("torrential"),
            (None, Some(home)) => home.join("Downloads").join("torrential"),
            (None, None) => match &own {
                Some(root) => root.join("downloads"),
                None => return Err(no_home()),
            },
        };
        if let Some(root) = own {
            return Ok(Paths::under(&root, downloads));
        }
        if cfg!(windows) {
            let local = env("LOCALAPPDATA").filter(|value| !value.is_empty()).map(PathBuf::from).ok_or_else(no_home)?;
            return Ok(Paths::under(&local.join("torrential"), downloads));
        }
        let home = home.ok_or_else(no_home)?;
        let xdg = |key: &str, fallback: &str| {
            env(key)
                .filter(|value| !value.is_empty())
                .map(PathBuf::from)
                .unwrap_or_else(|| home.join(fallback))
                .join("torrential")
        };
        let runtime = match env("XDG_RUNTIME_DIR").filter(|value| !value.is_empty()) {
            Some(dir) => PathBuf::from(dir).join("torrential"),
            None => PathBuf::from(format!("/tmp/torrential-{uid}")),
        };
        Ok(Paths {
            config: xdg("XDG_CONFIG_HOME", ".config"),
            state: xdg("XDG_STATE_HOME", ".local/state"),
            cache: xdg("XDG_CACHE_HOME", ".cache"),
            data: xdg("XDG_DATA_HOME", ".local/share"),
            runtime,
            downloads,
        })
    }

    fn under(root: &Path, downloads: PathBuf) -> Paths {
        Paths {
            config: root.join("config"),
            state: root.join("state"),
            cache: root.join("cache"),
            data: root.join("data"),
            runtime: root.join("run"),
            downloads,
        }
    }

    /// Where the engine keeps the lock that makes one engine the owner of a state folder.
    pub fn lock(&self) -> PathBuf {
        self.state.join("engine.lock")
    }

    /// Where the engine writes its process ID on Windows, beside the locked file.
    pub fn pid_file(&self) -> PathBuf {
        if cfg!(windows) { self.state.join("engine.lock.pid") } else { self.lock() }
    }

    /// The engine's log.
    pub fn log(&self) -> PathBuf {
        self.state.join("engine.log")
    }

    /// The log before the last time it grew too long.
    pub fn previous_log(&self) -> PathBuf {
        self.state.join("engine.log.1")
    }

    pub fn database(&self) -> PathBuf {
        self.state.join("state.db")
    }

    /// Why the engine last could not start, written by the engine for the client that started it.
    pub fn startup_error(&self) -> PathBuf {
        self.state.join("engine.error")
    }

    /// Left by `torrential engine uninstall`, so the engine never adds the login service again.
    pub fn login_service_declined(&self) -> PathBuf {
        self.state.join("no-login-service")
    }

    /// Holds the port the engine last served the web app on.
    pub fn http_port(&self) -> PathBuf {
        self.state.join("http-port")
    }

    /// The authoritative locator: the port the engine serves on now and the token that lets this
    /// user's torrential in.
    pub fn engine_token(&self) -> PathBuf {
        self.state.join("engine-token")
    }

    /// The shell's marker for an engine it started, used to adopt it after a crash.
    pub fn owner_marker(&self) -> PathBuf {
        self.state.join("desktop-owner.json")
    }

    /// Remembers that the hide-to-tray notice has been shown.
    pub fn tray_notice(&self) -> PathBuf {
        self.state.join("desktop-tray-notice")
    }

    /// Makes the state folder with permissions only this user has.
    pub fn make_state(&self) -> std::io::Result<()> {
        #[cfg(unix)]
        {
            use std::os::unix::fs::DirBuilderExt;
            fs::DirBuilder::new().recursive(true).mode(0o700).create(&self.state)
        }
        #[cfg(not(unix))]
        {
            fs::create_dir_all(&self.state)
        }
    }
}

/// The person's Downloads folder as the operating system names it: `XDG_DOWNLOAD_DIR` in
/// `user-dirs.dirs` on Linux, `Downloads` on macOS, and `Downloads` under the home folder on
/// Windows when the caller has no better hint.
fn os_downloads(env: &dyn Fn(&str) -> Option<String>, home: Option<&Path>) -> Option<PathBuf> {
    let home = home?;
    if cfg!(windows) || cfg!(target_os = "macos") {
        return Some(home.join("Downloads"));
    }
    let config = env("XDG_CONFIG_HOME")
        .filter(|value| !value.is_empty())
        .map(PathBuf::from)
        .unwrap_or_else(|| home.join(".config"));
    let text = fs::read_to_string(config.join("user-dirs.dirs")).ok()?;
    download_dir(home, &text)
}

/// The download folder in the text of `user-dirs.dirs`, as the engine reads it.
fn download_dir(home: &Path, text: &str) -> Option<PathBuf> {
    for line in text.lines() {
        let Some((key, value)) = line.split_once('=') else {
            continue;
        };
        if key.trim() != "XDG_DOWNLOAD_DIR" {
            continue;
        }
        let value = value.trim();
        if value.len() < 2 || !value.starts_with('"') || !value.ends_with('"') {
            continue;
        }
        let inner = &value[1..value.len() - 1];
        if inner == "$HOME/" {
            continue;
        }
        if let Some(rest) = inner.strip_prefix("$HOME/") {
            return Some(home.join(unescape(rest)));
        }
        if inner.starts_with('/') {
            return Some(PathBuf::from(unescape(inner)));
        }
    }
    None
}

fn unescape(path: &str) -> String {
    let mut out = String::with_capacity(path.len());
    let mut chars = path.chars();
    while let Some(c) = chars.next() {
        if c == '\\' {
            if let Some(next) = chars.next() {
                out.push(next);
            }
        } else {
            out.push(c);
        }
    }
    out
}

fn uid() -> u32 {
    #[cfg(unix)]
    {
        unsafe { libc::getuid() }
    }
    #[cfg(not(unix))]
    {
        0
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    fn lookup<'a>(pairs: &'a [(&'a str, &'a str)]) -> impl Fn(&str) -> Option<String> + 'a {
        let map: HashMap<&str, &str> = pairs.iter().copied().collect();
        move |key| map.get(key).map(|value| value.to_string())
    }

    #[test]
    fn resolves_torrential_home_under_one_root() {
        let env = lookup(&[("TORRENTIAL_HOME", "/srv/torrential")]);
        let home = Some(PathBuf::from("/home/ana"));
        let paths = Paths::resolve(&env, home, None, 1000).expect("resolves");
        assert_eq!(paths.config, PathBuf::from("/srv/torrential/config"));
        assert_eq!(paths.state, PathBuf::from("/srv/torrential/state"));
        assert_eq!(paths.cache, PathBuf::from("/srv/torrential/cache"));
        assert_eq!(paths.data, PathBuf::from("/srv/torrential/data"));
        assert_eq!(paths.runtime, PathBuf::from("/srv/torrential/run"));
        assert_eq!(paths.downloads, PathBuf::from("/home/ana/Downloads/torrential"));
    }

    #[test]
    fn torrential_home_without_a_home_keeps_downloads_inside_it() {
        let env = lookup(&[("TORRENTIAL_HOME", "/srv/torrential")]);
        let paths = Paths::resolve(&env, None, None, 1000).expect("resolves");
        assert_eq!(paths.downloads, PathBuf::from("/srv/torrential/downloads"));
    }

    #[test]
    fn uses_xdg_folders_and_runtime_dir() {
        let env = lookup(&[
            ("XDG_CONFIG_HOME", "/tmp/cfg"),
            ("XDG_STATE_HOME", "/tmp/state"),
            ("XDG_CACHE_HOME", "/tmp/cache"),
            ("XDG_DATA_HOME", "/tmp/data"),
            ("XDG_RUNTIME_DIR", "/run/user/1000"),
        ]);
        let paths =
            Paths::resolve(&env, Some(PathBuf::from("/home/ana")), Some(PathBuf::from("/home/ana/Downloads")), 1000)
                .expect("resolves");
        assert_eq!(paths.config, PathBuf::from("/tmp/cfg/torrential"));
        assert_eq!(paths.state, PathBuf::from("/tmp/state/torrential"));
        assert_eq!(paths.cache, PathBuf::from("/tmp/cache/torrential"));
        assert_eq!(paths.data, PathBuf::from("/tmp/data/torrential"));
        assert_eq!(paths.runtime, PathBuf::from("/run/user/1000/torrential"));
        assert_eq!(paths.downloads, PathBuf::from("/home/ana/Downloads/torrential"));
    }

    #[test]
    fn keeps_the_engine_file_layout() {
        let env = lookup(&[]);
        let paths = Paths::resolve(&env, Some(PathBuf::from("/home/ana")), None, 1000).expect("resolves");
        assert_eq!(paths.engine_token(), paths.state.join("engine-token"));
        assert_eq!(paths.log(), paths.state.join("engine.log"));
        assert_eq!(paths.previous_log(), paths.state.join("engine.log.1"));
        assert_eq!(paths.startup_error(), paths.state.join("engine.error"));
        assert_eq!(paths.lock(), paths.state.join("engine.lock"));
    }

    #[test]
    fn reads_download_dir_from_user_dirs() {
        let home = Path::new("/home/ana");
        let text = "XDG_DESKTOP_DIR=\"$HOME/Desktop\"\nXDG_DOWNLOAD_DIR=\"$HOME/Media/Downloads\"\n";
        assert_eq!(download_dir(home, text), Some(PathBuf::from("/home/ana/Media/Downloads")));
        assert_eq!(download_dir(home, "XDG_DOWNLOAD_DIR=\"$HOME/\"\n"), None);
        assert_eq!(
            download_dir(home, "XDG_DOWNLOAD_DIR=\"/mnt/disk/media\"\n"),
            Some(PathBuf::from("/mnt/disk/media"))
        );
    }

    #[test]
    fn refuses_when_there_is_no_home() {
        let env = lookup(&[]);
        assert_eq!(Paths::resolve(&env, None, None, 1000).unwrap_err(), no_home());
    }
}
