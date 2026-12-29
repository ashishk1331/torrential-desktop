//! Talking to the Torrential engine, and supervising the engine the desktop app owns.
//!
//! The engine's own `engine-token` file is the authoritative locator: it holds the loopback port
//! and the bearer token that lets this user's torrential in. Readiness, identity, and control all
//! use the engine's framed `/engine` protocol, with `Hello` to probe and `Shutdown{asked:true}` to
//! stop it, exactly as the CLI does.

use std::fmt;
use std::fs::{self, File, OpenOptions};
use std::io::{ErrorKind, Read, Write};
use std::net::{Ipv4Addr, SocketAddr, SocketAddrV4, TcpStream};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, ExitStatus, Stdio};
use std::sync::Mutex;
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};

use crate::paths::Paths;
use crate::platform;

/// The engine's own HTTP port on loopback.
pub const DEFAULT_PORT: u16 = 47919;
/// Where framed requests go on the engine's HTTP port.
pub const ENGINE_PATH: &str = "/engine";
/// The largest frame the engine may send.
pub const MAX_FRAME: usize = 33_554_432;
/// The CLI rotates the engine's log at this size; the desktop shell does the same.
pub const MAX_LOG: u64 = 10 * 1024 * 1024;
/// How long a freshly spawned engine has to answer `Hello`.
pub const START_WITHIN: Duration = Duration::from_secs(15);
/// How long a probe waits for the engine to answer.
pub const PROBE_WITHIN: Duration = Duration::from_millis(1500);
/// How long a graceful stop may take before the shell kills its own child.
pub const STOP_WITHIN: Duration = Duration::from_secs(10);
/// A health check of an attached engine waits at most this long.
pub const HEALTH_WITHIN: Duration = Duration::from_millis(2000);
/// The environment flag that tells the engine the desktop app manages it: the engine must not add a
/// login service. Self-update stays enabled; when the engine exits to restart for an update, the
/// shell starts or reattaches to the replacement.
pub const DESKTOP_ENV: &str = "TORRENTIAL_DESKTOP";
/// The exit status the engine uses when it installed an update and wants the next engine started.
pub const RESTART_CODE: i32 = 75;

/// What the engine writes in its state folder: where it listens, and the token that lets a request in.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Access {
    /// The engine's HTTP port on 127.0.0.1.
    pub port: u16,
    /// 32 random bytes as 64 hex digits, new each time the engine starts.
    pub token: String,
}

impl Access {
    /// What an engine left at `path`. None when the file is absent; an error when it cannot be read
    /// or parsed.
    pub fn read(path: &Path) -> Result<Option<Access>, String> {
        let bytes = match fs::read(path) {
            Ok(bytes) => bytes,
            Err(error) if error.kind() == ErrorKind::NotFound => return Ok(None),
            Err(error) => return Err(format!("cannot read {}: {error}", path.display())),
        };
        match serde_json::from_slice(&bytes) {
            Ok(access) => Ok(Some(access)),
            Err(error) => Err(format!("cannot read {}: {error}", path.display())),
        }
    }

    /// The engine's web origin, always the IPv4 loopback literal the engine serves on.
    pub fn origin(&self) -> String {
        format!("http://127.0.0.1:{}", self.port)
    }

    /// A URL under the engine's origin.
    pub fn url(&self, path: &str) -> String {
        format!("{}{}", self.origin(), path)
    }
}

/// What `Hello` tells us about the running engine.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Hello {
    pub engine_version: String,
    pub wire: u32,
    pub pid: u32,
}

/// Why an engine did not answer a request.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ProbeError {
    /// Nothing listens at the port, or the connection ended before an answer.
    Unreachable,
    /// The engine took too long to answer.
    Late,
    /// The engine answered with a status other than 200, such as 401 for a token it does not take.
    Refused(u16),
    /// What came back is not an answer an engine gives.
    Unreadable(String),
    /// Another local failure, in plain words.
    Other(String),
}

impl fmt::Display for ProbeError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            ProbeError::Unreachable => f.write_str("the engine is not reachable"),
            ProbeError::Late => f.write_str("the engine did not respond in time"),
            ProbeError::Refused(status) => write!(f, "the engine answered HTTP {status}"),
            ProbeError::Unreadable(why) | ProbeError::Other(why) => f.write_str(why),
        }
    }
}

impl std::error::Error for ProbeError {}

#[derive(Debug, Deserialize)]
struct HelloReply {
    #[serde(rename = "type")]
    kind: String,
    engine_version: String,
    wire: u32,
    pid: u32,
}

#[derive(Debug, Deserialize)]
struct OkReply {
    #[serde(rename = "type")]
    kind: String,
}

fn map_io(error: std::io::Error) -> ProbeError {
    match error.kind() {
        ErrorKind::TimedOut | ErrorKind::WouldBlock => ProbeError::Late,
        ErrorKind::ConnectionRefused
        | ErrorKind::ConnectionReset
        | ErrorKind::ConnectionAborted
        | ErrorKind::UnexpectedEof
        | ErrorKind::BrokenPipe => ProbeError::Unreachable,
        _ => ProbeError::Other(error.to_string()),
    }
}

/// Percent-encodes `value` for the query string, leaving only unreserved characters alone.
fn encode_query(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    for byte in value.bytes() {
        let plain = byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'.' | b'_' | b'~');
        if plain {
            out.push(byte as char);
        } else {
            out.push_str(&format!("%{byte:02X}"));
        }
    }
    out
}

fn agent() -> &'static str {
    if cfg!(target_os = "macos") {
        "Macintosh"
    } else if cfg!(windows) {
        "Windows"
    } else {
        "Linux"
    }
}

/// The bytes of an HTTP/1.0 POST carrying one framed request. HTTP/1.0 keeps the engine's answer
/// unframed by chunked transfer encoding, so the frames follow the head as they are.
pub fn build_request(access: &Access, version: &str, body: &str) -> Vec<u8> {
    let target = format!("{ENGINE_PATH}?version={}&wire=0", encode_query(version));
    let head = format!(
        "POST {target} HTTP/1.0\r\nHost: 127.0.0.1:{}\r\nUser-Agent: torrential/{version} ({})\r\nAuthorization: Bearer {}\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n",
        access.port,
        agent(),
        access.token,
        body.len()
    );
    let mut out = head.into_bytes();
    out.extend_from_slice(body.as_bytes());
    out
}

/// Splits an HTTP answer into its status and its body. The answer to our HTTP/1.0 request ends
/// when the engine closes the connection.
pub fn parse_answer(raw: &[u8]) -> Result<(u16, &[u8]), ProbeError> {
    let split = raw
        .windows(4)
        .position(|window| window == b"\r\n\r\n")
        .map(|at| (at, at + 4))
        .or_else(|| raw.windows(2).position(|window| window == b"\n\n").map(|at| (at, at + 2)));
    let Some((head_end, body_start)) = split else {
        return Err(ProbeError::Unreadable("the engine's answer ended before its head".to_string()));
    };
    let head = std::str::from_utf8(&raw[..head_end])
        .map_err(|_| ProbeError::Unreadable("the engine's answer is not valid UTF-8".to_string()))?;
    let status_line = head.lines().next().unwrap_or("");
    let status = status_line
        .split_whitespace()
        .nth(1)
        .and_then(|code| code.parse::<u16>().ok())
        .ok_or_else(|| ProbeError::Unreadable(format!("not an HTTP answer: {}", status_line.trim())))?;
    Ok((status, &raw[body_start..]))
}

/// Decodes the first frame of an answer: a 4-byte big-endian length, then that many bytes of JSON.
pub fn decode_frame<T: for<'de> Deserialize<'de>>(body: &[u8]) -> Result<T, ProbeError> {
    if body.len() < 4 {
        return Err(ProbeError::Unreadable("the engine's reply ended before its frame".to_string()));
    }
    let length = u32::from_be_bytes([body[0], body[1], body[2], body[3]]) as usize;
    if length > MAX_FRAME {
        return Err(ProbeError::Unreadable(format!("a {length}-byte frame is over the {MAX_FRAME}-byte limit")));
    }
    if body.len() < 4 + length {
        return Err(ProbeError::Unreadable("the engine's reply ended inside its frame".to_string()));
    }
    serde_json::from_slice(&body[4..4 + length])
        .map_err(|error| ProbeError::Unreadable(format!("the engine's frame is not valid JSON: {error}")))
}

/// Sends one request to the engine and reads the whole answer.
fn exchange(access: &Access, version: &str, body: &str, within: Duration) -> Result<(u16, Vec<u8>), ProbeError> {
    let address = SocketAddr::V4(SocketAddrV4::new(Ipv4Addr::LOCALHOST, access.port));
    let mut stream = TcpStream::connect_timeout(&address, within).map_err(map_io)?;
    let _ = stream.set_read_timeout(Some(within));
    let _ = stream.set_write_timeout(Some(within));
    stream.write_all(&build_request(access, version, body)).map_err(map_io)?;
    let _ = stream.flush();

    let mut raw = Vec::new();
    let mut buffer = [0u8; 4096];
    loop {
        match stream.read(&mut buffer) {
            Ok(0) => break,
            Ok(count) => {
                raw.extend_from_slice(&buffer[..count]);
                if raw.len() > MAX_FRAME + 64 * 1024 {
                    return Err(ProbeError::Unreadable("the engine's answer is too long".to_string()));
                }
            }
            Err(error) if error.kind() == ErrorKind::Interrupted => continue,
            Err(error) => return Err(map_io(error)),
        }
    }
    let (status, body) = parse_answer(&raw)?;
    Ok((status, body.to_vec()))
}

/// Asks the engine for its version, protocol, and process ID. `Hello` is answered whatever wire
/// version the caller speaks, so the shell sends `0`.
pub fn hello(access: &Access, version: &str, within: Duration) -> Result<Hello, ProbeError> {
    let (status, body) = exchange(access, version, r#"{"op":"hello"}"#, within)?;
    if status != 200 {
        return Err(ProbeError::Refused(status));
    }
    let reply: HelloReply = decode_frame(&body)?;
    if reply.kind != "hello" {
        return Err(ProbeError::Unreadable(format!("the engine sent a {} reply to Hello", reply.kind)));
    }
    Ok(Hello { engine_version: reply.engine_version, wire: reply.wire, pid: reply.pid })
}

/// Asks the engine to save its state and stop. The person asked for it, so the engine stops even
/// while a film plays.
pub fn shutdown(access: &Access, version: &str, within: Duration) -> Result<(), ProbeError> {
    let (status, body) = exchange(access, version, r#"{"op":"shutdown","asked":true}"#, within)?;
    if status != 200 {
        return Err(ProbeError::Refused(status));
    }
    let reply: OkReply = decode_frame(&body)?;
    if reply.kind != "ok" {
        return Err(ProbeError::Unreadable(format!("the engine sent a {} reply to Shutdown", reply.kind)));
    }
    Ok(())
}

/// Whether two engine versions are the same release.
pub fn versions_match(shell: &str, engine: &str) -> bool {
    shell.trim().trim_start_matches('v') == engine.trim().trim_start_matches('v')
}

/// Rotates the engine's log when it grew past `MAX_LOG`, keeping the previous one as `.1`.
pub fn rotate_log(log: &Path, previous: &Path) -> std::io::Result<()> {
    if let Ok(metadata) = fs::metadata(log) {
        if metadata.len() > MAX_LOG {
            let _ = fs::remove_file(previous);
            fs::rename(log, previous)?;
        }
    }
    Ok(())
}

/// The last `limit` bytes of a file, as UTF-8 where possible.
pub fn tail(path: &Path, limit: u64) -> Option<String> {
    let bytes = fs::read(path).ok()?;
    let start = bytes.len().saturating_sub(limit as usize);
    Some(String::from_utf8_lossy(&bytes[start..]).to_string())
}

/// What the engine left in `engine.error`, in plain words when it can be read.
pub fn startup_error(path: &Path) -> Option<String> {
    let text = fs::read_to_string(path).ok()?;
    let value: serde_json::Value = serde_json::from_str(&text).ok()?;
    value
        .get("message")
        .and_then(|message| message.as_str())
        .map(str::to_string)
        .or_else(|| Some(text.trim().to_string()))
}

/// A marker the shell writes while it owns an engine, so the next launch can adopt that engine
/// after a crash. A marker whose engine does not answer is ignored and removed.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct OwnerMarker {
    pub engine_pid: u32,
    pub shell_pid: u32,
    pub port: u16,
}

/// Reads the owner marker when it is present and valid.
pub fn read_marker(path: &Path) -> Option<OwnerMarker> {
    let bytes = fs::read(path).ok()?;
    serde_json::from_slice(&bytes).ok()
}

/// Writes the owner marker with user-only permissions, replacing any previous marker atomically.
pub fn write_marker(path: &Path, marker: &OwnerMarker) -> std::io::Result<()> {
    let bytes = serde_json::to_vec(marker).map_err(|error| std::io::Error::new(ErrorKind::InvalidData, error))?;
    let temporary = path.with_extension("tmp");
    let mut options = OpenOptions::new();
    options.write(true).create(true).truncate(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    let mut file = options.open(&temporary)?;
    file.write_all(&bytes)?;
    file.flush()?;
    fs::rename(&temporary, path)
}

/// Whether a marker names the engine that just answered.
pub fn marker_matches(marker: &OwnerMarker, hello: &Hello, port: u16) -> bool {
    marker.engine_pid == hello.pid && marker.port == port
}

/// Whether the engine binary the shell would spawn exists. `override_path` comes from
/// `TORRENTIAL_ENGINE`, when set; otherwise the bundled sidecar and then `PATH` are searched.
pub fn find_engine(
    override_path: Option<&Path>,
    exe_dir: Option<&Path>,
    manifest_dir: &Path,
    path_var: Option<&std::ffi::OsStr>,
    target: &str,
) -> Result<PathBuf, String> {
    let file_name = if cfg!(windows) { "torrential.exe" } else { "torrential" };
    if let Some(path) = override_path {
        if path.is_file() {
            return Ok(path.to_path_buf());
        }
        return Err(format!("TORRENTIAL_ENGINE points to {}, which is not a file", path.display()));
    }
    if let Some(dir) = exe_dir {
        let beside = dir.join(file_name);
        if beside.is_file() {
            return Ok(beside);
        }
    }
    let staged =
        manifest_dir.join("binaries").join(format!("torrential-{target}{}", if cfg!(windows) { ".exe" } else { "" }));
    if staged.is_file() {
        return Ok(staged);
    }
    if let Some(paths) = path_var {
        for dir in std::env::split_paths(paths) {
            let candidate = dir.join(file_name);
            if candidate.is_file() {
                return Ok(candidate);
            }
        }
    }
    Err("the torrential engine was not found. Run desktop/scripts/stage-engine.sh, or set TORRENTIAL_ENGINE to an engine binary".to_string())
}

/// What the splash and boot-error window shows.
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(tag = "status", rename_all = "snake_case")]
pub enum SplashState {
    Starting { message: String },
    Ready { url: String, version: String },
    Failed { message: String, detail: Option<String>, log: String },
}

/// How the shell reached the engine it is using.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Owner {
    /// The engine was already running when the app started (a CLI or login-service engine).
    External,
    /// The engine was spawned by this app, or adopted from this app's own crashed session.
    Owned,
}

/// A running engine the main window can load.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Running {
    pub access: Access,
    pub hello: Hello,
    pub owner: Owner,
    pub url: String,
}

/// Why the app could not show the engine.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct BootError {
    pub message: String,
    pub detail: Option<String>,
    pub log: PathBuf,
}

impl BootError {
    fn to_state(&self) -> SplashState {
        SplashState::Failed {
            message: self.message.clone(),
            detail: self.detail.clone(),
            log: self.log.display().to_string(),
        }
    }
}

impl fmt::Display for BootError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message)
    }
}

impl std::error::Error for BootError {}

/// What a health check of a running engine found.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Watch {
    Alive,
    /// The engine installed a self-update and exited for the next engine to take its place.
    Restart,
    Lost(BootError),
    Stale,
}

struct Inner {
    status: SplashState,
    child: Option<Child>,
    owner: Option<Owner>,
    engine_pid: Option<u32>,
    quitting: bool,
    generation: u64,
}

/// Supervises the engine: probes for one, spawns the bundled sidecar when none answers, watches it
/// while the app is open, and stops only the engines this app owns.
pub struct Supervisor {
    paths: Paths,
    version: String,
    engine: Result<PathBuf, String>,
    inner: Mutex<Inner>,
}

impl Supervisor {
    pub fn new(paths: Paths, version: String, engine: Result<PathBuf, String>) -> Supervisor {
        Supervisor {
            paths,
            version,
            engine,
            inner: Mutex::new(Inner {
                status: SplashState::Starting { message: "Starting torrential…".to_string() },
                child: None,
                owner: None,
                engine_pid: None,
                quitting: false,
                generation: 0,
            }),
        }
    }

    pub fn paths(&self) -> &Paths {
        &self.paths
    }

    pub fn version(&self) -> &str {
        &self.version
    }

    pub fn snapshot(&self) -> SplashState {
        self.inner.lock().unwrap().status.clone()
    }

    /// The engine's port while the app is showing the engine, used by the navigation guard.
    pub fn port(&self) -> Option<u16> {
        match &self.inner.lock().unwrap().status {
            SplashState::Ready { url, .. } => url
                .strip_prefix("http://127.0.0.1:")
                .and_then(|rest| rest.split('/').next())
                .and_then(|port| port.parse().ok()),
            _ => None,
        }
    }

    pub fn origin(&self) -> Option<String> {
        self.port().map(|port| format!("http://127.0.0.1:{port}"))
    }

    pub fn owner(&self) -> Option<Owner> {
        self.inner.lock().unwrap().owner
    }

    /// Starts or attaches to an engine. A failure is also recorded for the splash's retry view.
    pub fn start(&self) -> Result<Running, BootError> {
        let generation = {
            let mut inner = self.inner.lock().unwrap();
            if let Some(mut child) = inner.child.take() {
                let _ = child.kill();
                let _ = child.wait();
            }
            inner.owner = None;
            inner.engine_pid = None;
            inner.status = SplashState::Starting { message: "Starting torrential…".to_string() };
            inner.generation += 1;
            inner.generation
        };
        let result = self.start_inner();
        match result {
            Ok(running) => {
                let mut inner = self.inner.lock().unwrap();
                if inner.generation == generation {
                    inner.owner = Some(running.owner);
                    inner.engine_pid = Some(running.hello.pid);
                    inner.status =
                        SplashState::Ready { url: running.url.clone(), version: running.hello.engine_version.clone() };
                }
                Ok(running)
            }
            Err(error) => {
                let mut inner = self.inner.lock().unwrap();
                if inner.generation == generation {
                    inner.owner = None;
                    inner.engine_pid = None;
                    inner.status = error.to_state();
                }
                Err(error)
            }
        }
    }

    fn start_inner(&self) -> Result<Running, BootError> {
        self.paths.make_state().map_err(|error| BootError {
            message: "torrential could not prepare its state folder".to_string(),
            detail: Some(format!("{}: {error}", self.paths.state.display())),
            log: self.paths.log(),
        })?;

        match self.probe() {
            Ok(Some((access, hello))) => return Ok(self.attached(access, hello)),
            Ok(None) => {}
            Err(error) => {
                return Err(BootError {
                    message: format!("The Torrential engine did not answer: {error}"),
                    detail: self.boot_detail(),
                    log: self.paths.log(),
                });
            }
        }

        let _ = fs::remove_file(self.paths.owner_marker());
        let engine = match &self.engine {
            Ok(path) => path.clone(),
            Err(message) => {
                return Err(BootError { message: message.clone(), detail: None, log: self.paths.log() });
            }
        };
        self.spawn_and_wait(&engine)
    }

    fn attached(&self, access: Access, hello: Hello) -> Running {
        let marker = read_marker(&self.paths.owner_marker());
        let owned = marker.as_ref().is_some_and(|marker| marker_matches(marker, &hello, access.port));
        if !owned && marker.is_some() {
            let _ = fs::remove_file(self.paths.owner_marker());
        }
        let owner = if owned { Owner::Owned } else { Owner::External };
        if owned {
            self.inner.lock().unwrap().engine_pid = Some(hello.pid);
        }
        Running { url: access.url("/"), access, hello, owner }
    }

    fn spawn_and_wait(&self, engine: &Path) -> Result<Running, BootError> {
        if !engine.is_file() {
            return Err(BootError {
                message: format!("The Torrential engine is missing at {}", engine.display()),
                detail: Some(
                    "Run desktop/scripts/stage-engine.sh, or set TORRENTIAL_ENGINE to an engine binary.".to_string(),
                ),
                log: self.paths.log(),
            });
        }
        let _ = rotate_log(&self.paths.log(), &self.paths.previous_log());
        let _ = fs::remove_file(self.paths.startup_error());
        let log = match open_log(&self.paths.log()) {
            Ok(file) => file,
            Err(error) => {
                return Err(BootError {
                    message: "torrential could not write its engine log".to_string(),
                    detail: Some(format!("{}: {error}", self.paths.log().display())),
                    log: self.paths.log(),
                });
            }
        };
        let stderr = log.try_clone().map_err(|error| BootError {
            message: "torrential could not write its engine log".to_string(),
            detail: Some(error.to_string()),
            log: self.paths.log(),
        })?;
        let mut command = Command::new(engine);
        command
            .args(["daemon", "run", "--http-port", "0"])
            .env(DESKTOP_ENV, "1")
            .stdin(Stdio::null())
            .stdout(Stdio::from(log))
            .stderr(Stdio::from(stderr));
        platform::hide_console(&mut command);
        let child = command.spawn().map_err(|error| BootError {
            message: "torrential could not start its engine".to_string(),
            detail: Some(format!("{}: {error}", engine.display())),
            log: self.paths.log(),
        })?;
        self.inner.lock().unwrap().child = Some(child);

        let started = Instant::now();
        loop {
            if let Some(mut child) = self.inner.lock().unwrap().child.take() {
                match child.try_wait() {
                    Ok(Some(status)) => {
                        if status.success() {
                            // Another engine already owns the state folder. Attach to it.
                            match self.probe() {
                                Ok(Some((access, hello))) => {
                                    return Ok(self.attached(access, hello));
                                }
                                _ => {
                                    return Err(BootError {
                                        message: "The engine exited because another engine owns this state folder"
                                            .to_string(),
                                        detail: self.boot_detail(),
                                        log: self.paths.log(),
                                    });
                                }
                            }
                        }
                        return Err(BootError {
                            message: format!("The engine exited while starting ({})", describe_status(status)),
                            detail: self.boot_detail(),
                            log: self.paths.log(),
                        });
                    }
                    Ok(None) => {
                        self.inner.lock().unwrap().child = Some(child);
                    }
                    Err(error) => {
                        return Err(BootError {
                            message: "torrential lost track of its engine while starting".to_string(),
                            detail: Some(error.to_string()),
                            log: self.paths.log(),
                        });
                    }
                }
            }
            match self.probe() {
                Ok(Some((access, hello))) => {
                    let _ = write_marker(
                        &self.paths.owner_marker(),
                        &OwnerMarker { engine_pid: hello.pid, shell_pid: std::process::id(), port: access.port },
                    );
                    return Ok(Running { url: access.url("/"), access, hello, owner: Owner::Owned });
                }
                Ok(None) => {}
                Err(ProbeError::Late) => {}
                Err(_error) => {}
            }
            if started.elapsed() >= START_WITHIN {
                if let Some(mut child) = self.inner.lock().unwrap().child.take() {
                    let _ = child.kill();
                    let _ = child.wait();
                }
                return Err(BootError {
                    message: format!("The engine did not start within {} seconds", START_WITHIN.as_secs()),
                    detail: self.boot_detail(),
                    log: self.paths.log(),
                });
            }
            std::thread::sleep(Duration::from_millis(100));
        }
    }

    fn boot_detail(&self) -> Option<String> {
        let error = startup_error(&self.paths.startup_error());
        let tail = tail(&self.paths.log(), 4096).map(|text| text.trim().to_string());
        match (error, tail) {
            (Some(error), Some(tail)) if !tail.is_empty() => Some(format!("{error}\n\n{tail}")),
            (Some(error), _) => Some(error),
            (None, Some(tail)) if !tail.is_empty() => Some(tail),
            _ => None,
        }
    }

    /// Reads the token file and probes the engine at its port. A token that changes while probing
    /// means an engine restarted; the newer one is tried.
    fn probe(&self) -> Result<Option<(Access, Hello)>, ProbeError> {
        let file = self.paths.engine_token();
        let mut access = match Access::read(&file).map_err(ProbeError::Unreadable)? {
            Some(access) => access,
            None => return Ok(None),
        };
        loop {
            match hello(&access, &self.version, PROBE_WITHIN) {
                Ok(hello) => return Ok(Some((access, hello))),
                Err(ProbeError::Refused(_)) | Err(ProbeError::Unreachable) => {
                    let newer = match Access::read(&file).map_err(ProbeError::Unreadable)? {
                        Some(newer) => newer,
                        None => return Ok(None),
                    };
                    if newer == access {
                        return Ok(None);
                    }
                    access = newer;
                }
                Err(error) => return Err(error),
            }
        }
    }

    /// Checks whether the engine the main window is showing is still there.
    pub fn watch(&self, generation: u64) -> Watch {
        let (port, _owner) = {
            let mut inner = self.inner.lock().unwrap();
            if inner.generation != generation {
                return Watch::Stale;
            }
            if inner.quitting {
                return Watch::Stale;
            }
            if !matches!(inner.status, SplashState::Ready { .. }) {
                return Watch::Stale;
            }
            if let Some(child) = inner.child.as_mut() {
                match child.try_wait() {
                    Ok(Some(status)) if status.code() == Some(RESTART_CODE) => {
                        inner.child = None;
                        inner.owner = None;
                        inner.engine_pid = None;
                        inner.status =
                            SplashState::Starting { message: "Restarting the engine after an update…".to_string() };
                        return Watch::Restart;
                    }
                    Ok(Some(status)) => {
                        inner.child = None;
                        let message = format!("The engine stopped unexpectedly ({})", describe_status(status));
                        let error = BootError { message, detail: self.boot_detail(), log: self.paths.log() };
                        inner.status = error.to_state();
                        inner.owner = None;
                        inner.engine_pid = None;
                        return Watch::Lost(error);
                    }
                    Ok(None) => return Watch::Alive,
                    Err(error) => {
                        inner.child = None;
                        let error = BootError {
                            message: "torrential lost track of its engine".to_string(),
                            detail: Some(error.to_string()),
                            log: self.paths.log(),
                        };
                        inner.status = error.to_state();
                        inner.owner = None;
                        inner.engine_pid = None;
                        return Watch::Lost(error);
                    }
                }
            }
            (self.port_from_status(&inner.status), inner.owner)
        };
        let Some(port) = port else {
            return Watch::Stale;
        };
        let access = match Access::read(&self.paths.engine_token()) {
            Ok(Some(access)) if access.port == port => access,
            _ => {
                return self.lost(generation, "The engine's token file disappeared");
            }
        };
        match hello(&access, &self.version, HEALTH_WITHIN) {
            Ok(_) => Watch::Alive,
            Err(ProbeError::Late | ProbeError::Unreachable | ProbeError::Refused(_)) | Err(ProbeError::Other(_)) => {
                self.lost(generation, "The engine stopped answering")
            }
            Err(ProbeError::Unreadable(why)) => self.lost(generation, &why),
        }
    }

    fn port_from_status(&self, status: &SplashState) -> Option<u16> {
        match status {
            SplashState::Ready { url, .. } => url
                .strip_prefix("http://127.0.0.1:")
                .and_then(|rest| rest.split('/').next())
                .and_then(|port| port.parse().ok()),
            _ => None,
        }
    }

    fn lost(&self, generation: u64, message: &str) -> Watch {
        let mut inner = self.inner.lock().unwrap();
        if inner.generation != generation || inner.quitting {
            return Watch::Stale;
        }
        let error = BootError { message: message.to_string(), detail: self.boot_detail(), log: self.paths.log() };
        inner.status = error.to_state();
        inner.owner = None;
        inner.engine_pid = None;
        Watch::Lost(error)
    }

    pub fn generation(&self) -> u64 {
        self.inner.lock().unwrap().generation
    }

    /// Stops the engine when the app owns it. An external engine is left running.
    pub fn shutdown(&self) {
        let (owned, access) = {
            let mut inner = self.inner.lock().unwrap();
            inner.quitting = true;
            (inner.owner == Some(Owner::Owned), Access::read(&self.paths.engine_token()).ok().flatten())
        };
        if !owned {
            return;
        }
        self.stop_engine(access);
    }

    /// Stops the engine at `access`, waiting for it to go, with or without ownership. Used when the
    /// person confirms replacing a version-mismatched engine.
    pub fn stop_running(&self, access: &Access) -> bool {
        let _ = shutdown(access, &self.version, Duration::from_secs(2));
        self.wait_until_stopped(Some(access), None)
    }

    fn stop_engine(&self, access: Option<Access>) {
        if let Some(access) = &access {
            let _ = shutdown(access, &self.version, Duration::from_secs(2));
        }
        let mut child = self.inner.lock().unwrap().child.take();
        let stopped = self.wait_until_stopped(access.as_ref(), child.as_mut());
        if !stopped {
            if let Some(child) = child.as_mut() {
                let _ = child.kill();
            }
        }
        if let Some(mut child) = child {
            let _ = child.wait();
        }
        let _ = fs::remove_file(self.paths.owner_marker());
        let mut inner = self.inner.lock().unwrap();
        inner.owner = None;
        inner.engine_pid = None;
    }

    fn wait_until_stopped(&self, access: Option<&Access>, mut child: Option<&mut Child>) -> bool {
        let deadline = Instant::now() + STOP_WITHIN;
        loop {
            let done = match child.as_mut() {
                Some(child) => match child.try_wait() {
                    Ok(Some(_)) | Err(_) => true,
                    Ok(None) => false,
                },
                None => match access {
                    Some(access) => hello(access, &self.version, Duration::from_millis(400)).is_err(),
                    None => true,
                },
            };
            if done {
                return true;
            }
            if Instant::now() >= deadline {
                return false;
            }
            std::thread::sleep(Duration::from_millis(100));
        }
    }
}

fn open_log(path: &Path) -> std::io::Result<File> {
    let mut options = OpenOptions::new();
    options.create(true).append(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    options.open(path)
}

fn describe_status(status: ExitStatus) -> String {
    match status.code() {
        Some(code) => format!("exit code {code}"),
        None => "terminated by a signal".to_string(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;
    use std::sync::mpsc;
    use std::thread;

    const VERSION: &str = "0.9.3";

    fn frame(json: &str) -> Vec<u8> {
        let mut out = (json.len() as u32).to_be_bytes().to_vec();
        out.extend_from_slice(json.as_bytes());
        out
    }

    fn answer(status: &str, body: &[u8]) -> Vec<u8> {
        let head =
            format!("HTTP/1.1 {status}\r\nContent-Type: application/x-torrential-frames\r\nConnection: close\r\n\r\n");
        let mut out = head.into_bytes();
        out.extend_from_slice(body);
        out
    }

    struct Server {
        access: Access,
        seen: mpsc::Receiver<Vec<u8>>,
        handle: thread::JoinHandle<()>,
    }

    impl Server {
        fn start(reply: Vec<u8>) -> Server {
            let listener = TcpListener::bind("127.0.0.1:0").expect("binds");
            let port = listener.local_addr().unwrap().port();
            let (tx, rx) = mpsc::channel();
            let handle = thread::spawn(move || {
                let (mut stream, _) = listener.accept().expect("accepts");
                let mut request = Vec::new();
                let mut buffer = [0u8; 1024];
                loop {
                    let count = stream.read(&mut buffer).unwrap_or(0);
                    if count == 0 {
                        break;
                    }
                    request.extend_from_slice(&buffer[..count]);
                    if let Some(head_end) = request.windows(4).position(|window| window == b"\r\n\r\n") {
                        let head = String::from_utf8_lossy(&request[..head_end]).to_string();
                        let length = head
                            .lines()
                            .find_map(|line| {
                                line.strip_prefix("Content-Length:")
                                    .and_then(|value| value.trim().parse::<usize>().ok())
                            })
                            .unwrap_or(0);
                        if request.len() >= head_end + 4 + length {
                            break;
                        }
                    }
                }
                let _ = tx.send(request);
                let _ = stream.write_all(&reply);
                let _ = stream.flush();
            });
            Server { access: Access { port, token: "a".repeat(64) }, seen: rx, handle }
        }

        fn request(self) -> (Vec<u8>, Access) {
            let request = self.seen.recv_timeout(Duration::from_secs(2)).expect("request");
            self.handle.join().expect("server joins");
            (request, self.access)
        }
    }

    #[test]
    fn reads_and_writes_access() {
        let dir = std::env::temp_dir().join(format!("torrential-access-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join("engine-token");
        assert_eq!(Access::read(&path).unwrap(), None);
        fs::write(&path, br#"{"port":47919,"token":"abc"}"#).unwrap();
        assert_eq!(Access::read(&path).unwrap(), Some(Access { port: 47919, token: "abc".to_string() }));
        fs::write(&path, b"not json").unwrap();
        assert!(Access::read(&path).is_err());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn hello_speaks_the_engine_protocol() {
        let body = frame(r#"{"type":"hello","engine_version":"0.9.3","wire":12,"pid":4242}"#);
        let server = Server::start(answer("200 OK", &body));
        let access = server.access.clone();
        let hello = hello(&access, VERSION, Duration::from_secs(2)).expect("answers");
        assert_eq!(hello, Hello { engine_version: "0.9.3".to_string(), wire: 12, pid: 4242 });
        let (request, _) = server.request();
        let text = String::from_utf8_lossy(&request);
        assert!(text.starts_with("POST /engine?version=0.9.3&wire=0 HTTP/1.0\r\n"));
        assert!(text.contains(&format!("Host: 127.0.0.1:{}\r\n", access.port)));
        assert!(text.contains(&format!("Authorization: Bearer {}\r\n", access.token)));
        assert!(text.ends_with(r#"{"op":"hello"}"#));
    }

    #[test]
    fn shutdown_asks_for_stop() {
        let server = Server::start(answer("200 OK", &frame(r#"{"type":"ok"}"#)));
        let access = server.access.clone();
        shutdown(&access, VERSION, Duration::from_secs(2)).expect("stops");
        let (request, _) = server.request();
        let text = String::from_utf8_lossy(&request);
        assert!(text.ends_with(r#"{"op":"shutdown","asked":true}"#));
    }

    #[test]
    fn an_unauthenticated_engine_is_refused() {
        let server = Server::start(answer("401 Unauthorized", b""));
        let access = server.access.clone();
        assert_eq!(hello(&access, VERSION, Duration::from_secs(2)), Err(ProbeError::Refused(401)));
        let _ = server.request();
    }

    #[test]
    fn frames_refuse_a_truncated_body_and_oversized_length() {
        assert!(matches!(decode_frame::<HelloReply>(&[0, 0]), Err(ProbeError::Unreadable(_))));
        let big = [255u8, 255, 255, 255];
        assert!(matches!(decode_frame::<HelloReply>(&big), Err(ProbeError::Unreadable(_))));
        let mut cut = frame(r#"{"type":"ok"}"#);
        cut.pop();
        assert!(matches!(decode_frame::<OkReply>(&cut), Err(ProbeError::Unreadable(_))));
    }

    #[test]
    fn a_dead_port_is_unreachable_not_a_late_engine() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        drop(listener);
        let access = Access { port, token: "b".repeat(64) };
        assert_eq!(hello(&access, VERSION, Duration::from_millis(300)), Err(ProbeError::Unreachable));
    }

    #[test]
    fn versions_compare_as_the_cli_does() {
        assert!(versions_match("0.9.3", "0.9.3"));
        assert!(versions_match("v0.9.3", "0.9.3"));
        assert!(!versions_match("0.9.3", "0.9.2"));
    }

    #[test]
    fn log_rotation_keeps_one_previous_log() {
        let dir = std::env::temp_dir().join(format!("torrential-log-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let log = dir.join("engine.log");
        let previous = dir.join("engine.log.1");
        fs::write(&log, vec![b'x'; (MAX_LOG + 1) as usize]).unwrap();
        rotate_log(&log, &previous).unwrap();
        assert!(!log.exists());
        assert_eq!(fs::metadata(&previous).unwrap().len(), MAX_LOG + 1);
        fs::write(&log, b"small").unwrap();
        rotate_log(&log, &previous).unwrap();
        assert!(log.exists());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn owner_markers_round_trip_and_match() {
        let dir = std::env::temp_dir().join(format!("torrential-marker-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join("desktop-owner.json");
        let marker = OwnerMarker { engine_pid: 77, shell_pid: 12, port: 47919 };
        write_marker(&path, &marker).unwrap();
        assert_eq!(read_marker(&path), Some(marker.clone()));
        let hello = Hello { engine_version: VERSION.to_string(), wire: 12, pid: 77 };
        assert!(marker_matches(&marker, &hello, 47919));
        assert!(!marker_matches(&marker, &hello, 47920));
        let _ = fs::remove_dir_all(&dir);
    }

    fn temp_root(label: &str) -> PathBuf {
        let root = std::env::temp_dir().join(format!("torrential-{label}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&root);
        fs::create_dir_all(&root).unwrap();
        root
    }

    fn paths_under(root: &Path) -> Paths {
        let value = root.to_string_lossy().into_owned();
        let env = move |key: &str| {
            if key == "TORRENTIAL_HOME" { Some(value.clone()) } else { None }
        };
        Paths::resolve(&env, None, None, 0).expect("resolves")
    }

    #[test]
    fn supervisor_attaches_to_a_running_engine() {
        let root = temp_root("attach");
        let paths = paths_under(&root);
        paths.make_state().unwrap();
        let body = frame(r#"{"type":"hello","engine_version":"0.9.3","wire":12,"pid":4242}"#);
        let server = Server::start(answer("200 OK", &body));
        fs::write(paths.engine_token(), serde_json::to_vec(&server.access).unwrap()).unwrap();
        let supervisor = Supervisor::new(paths.clone(), VERSION.to_string(), Err("no engine".into()));
        let running = supervisor.start().expect("attaches");
        assert_eq!(running.owner, Owner::External);
        assert_eq!(running.url, format!("http://127.0.0.1:{}/", server.access.port));
        assert_eq!(running.hello.pid, 4242);
        assert_eq!(supervisor.owner(), Some(Owner::External));
        assert_eq!(
            supervisor.snapshot(),
            SplashState::Ready { url: running.url.clone(), version: VERSION.to_string() }
        );
        let _ = server.request();
        supervisor.shutdown();
        assert!(!paths.owner_marker().exists());
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn supervisor_adopts_the_engine_its_crashed_session_owned() {
        let root = temp_root("adopt");
        let paths = paths_under(&root);
        paths.make_state().unwrap();
        let body = frame(r#"{"type":"hello","engine_version":"0.9.3","wire":12,"pid":4242}"#);
        let server = Server::start(answer("200 OK", &body));
        fs::write(paths.engine_token(), serde_json::to_vec(&server.access).unwrap()).unwrap();
        write_marker(&paths.owner_marker(), &OwnerMarker { engine_pid: 4242, shell_pid: 1, port: server.access.port })
            .unwrap();
        let supervisor = Supervisor::new(paths.clone(), VERSION.to_string(), Err("no engine".into()));
        let running = supervisor.start().expect("attaches");
        assert_eq!(running.owner, Owner::Owned);
        assert_eq!(supervisor.owner(), Some(Owner::Owned));
        let _ = server.request();
        supervisor.shutdown();
        assert!(!paths.owner_marker().exists());
        let _ = fs::remove_dir_all(&root);
    }

    #[cfg(unix)]
    #[test]
    fn an_engine_exit_for_self_update_is_a_restart_not_a_failure() {
        let root = temp_root("restart");
        let paths = paths_under(&root);
        let supervisor = Supervisor::new(paths, VERSION.to_string(), Err("no engine".into()));
        let child = Command::new("sh")
            .args(["-c", "exit 75"])
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn()
            .expect("spawns");
        std::thread::sleep(Duration::from_millis(100));
        {
            let mut inner = supervisor.inner.lock().unwrap();
            inner.generation = 1;
            inner.owner = Some(Owner::Owned);
            inner.child = Some(child);
            inner.status =
                SplashState::Ready { url: "http://127.0.0.1:47919/".to_string(), version: VERSION.to_string() };
        }
        assert_eq!(supervisor.watch(1), Watch::Restart);
        assert!(matches!(supervisor.snapshot(), SplashState::Starting { .. }));
        assert_eq!(supervisor.owner(), None);
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn finds_a_staged_sidecar_or_an_override() {
        let root = temp_root("find");
        let manifest = root.join("crate");
        let binaries = manifest.join("binaries");
        fs::create_dir_all(&binaries).unwrap();
        let target = "test-target";
        let staged = binaries.join(format!("torrential-{target}{}", if cfg!(windows) { ".exe" } else { "" }));
        fs::write(&staged, b"").unwrap();
        assert_eq!(find_engine(None, None, &manifest, None, target).expect("finds staged"), staged);
        let override_path = root.join(if cfg!(windows) { "engine.exe" } else { "engine" });
        fs::write(&override_path, b"").unwrap();
        assert_eq!(
            find_engine(Some(&override_path), None, &manifest, None, target).expect("uses override"),
            override_path
        );
        assert!(find_engine(Some(&root.join("missing")), None, &manifest, None, target).is_err());
        let _ = fs::remove_dir_all(&root);
    }
}
