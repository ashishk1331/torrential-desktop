//! The native windows: a small local splash/boot-error window, and the main window that loads the
//! engine-served web UI from `http://127.0.0.1:<port>/`.
//!
//! The main window's page runs on the engine's origin and is kept unprivileged: it has no Tauri
//! capability, it may navigate only within the loopback engine origin, and any other http(s)
//! destination opens in the system browser.

use std::sync::Arc;

use tauri::window::Color;
use tauri::{AppHandle, Manager, WebviewUrl, WebviewWindow, WebviewWindowBuilder};
use url::Url;

use crate::engine::Supervisor;

/// The window background, matching DESIGN.md `paper`.
const PAPER: Color = Color(0x14, 0x12, 0x0f, 255);

/// Whether the main window may follow a link inside the app, send it to the system browser, or
/// refuse it.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Navigation {
    Allow,
    OpenExternal(String),
    Deny,
}

/// The engine's origin is the only place the app webview may load. Everything else that is HTTP(S)
/// opens in the system browser, and non-HTTP schemes are refused.
pub fn navigation(url: &Url, engine_port: u16) -> Navigation {
    if url.scheme() == "http" && url.host_str() == Some("127.0.0.1") && url.port_or_known_default() == Some(engine_port)
    {
        return Navigation::Allow;
    }
    if matches!(url.scheme(), "http" | "https") {
        return Navigation::OpenExternal(url.as_str().to_string());
    }
    Navigation::Deny
}

fn handle_navigation(target: &Url, engine_port: u16) -> bool {
    match navigation(target, engine_port) {
        Navigation::Allow => true,
        Navigation::OpenExternal(url) => {
            let _ = tauri_plugin_opener::open_url(url, None::<&str>);
            false
        }
        Navigation::Deny => false,
    }
}

/// Shows the local splash window, creating it when needed.
pub fn show_splash(app: &AppHandle, hidden: bool) -> tauri::Result<WebviewWindow> {
    if let Some(window) = app.get_webview_window("splash") {
        if !hidden {
            let _ = window.show();
            let _ = window.unminimize();
            let _ = window.set_focus();
        }
        return Ok(window);
    }
    WebviewWindowBuilder::new(app, "splash", WebviewUrl::App("index.html".into()))
        .title("torrential")
        .inner_size(480.0, 320.0)
        .resizable(false)
        .maximizable(false)
        .minimizable(false)
        .center()
        .background_color(PAPER)
        .visible(!hidden)
        .build()
}

fn close_splash(app: &AppHandle) {
    if let Some(splash) = app.get_webview_window("splash") {
        let _ = splash.destroy();
    }
}

fn close_main(app: &AppHandle) {
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.destroy();
    }
}

/// Opens the engine-served UI in the main window. The webview follows only the engine origin and
/// sends other links to the system browser.
pub fn show_engine(app: &AppHandle, url: &str, start_hidden: bool) -> tauri::Result<()> {
    let parsed = Url::parse(url).map_err(tauri::Error::InvalidUrl)?;
    let port = parsed.port_or_known_default().unwrap_or(crate::engine::DEFAULT_PORT);
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.navigate(parsed);
        if !start_hidden {
            let _ = main.show();
            let _ = main.unminimize();
            let _ = main.set_focus();
        }
        close_splash(app);
        return Ok(());
    }
    let main = WebviewWindowBuilder::new(app, "main", WebviewUrl::External(parsed))
        .title("torrential")
        .inner_size(1200.0, 800.0)
        .min_inner_size(720.0, 520.0)
        .background_color(PAPER)
        .visible(!start_hidden)
        .on_navigation(move |target| handle_navigation(target, port))
        .on_new_window(move |target, _features| {
            if matches!(target.scheme(), "http" | "https") {
                let _ = tauri_plugin_opener::open_url(target.as_str(), None::<&str>);
            }
            tauri::webview::NewWindowResponse::Deny
        })
        .build()?;
    close_splash(app);
    if !start_hidden {
        let _ = main.show();
        let _ = main.unminimize();
        let _ = main.set_focus();
    }
    Ok(())
}

/// Shows the splash in its boot-error/reconnect state, replacing a dead main window.
pub fn show_boot(app: &AppHandle) -> tauri::Result<()> {
    close_main(app);
    let splash = show_splash(app, false)?;
    let _ = splash.show();
    let _ = splash.set_focus();
    Ok(())
}

/// Brings the main window to the front, recreating it if the app is sitting in the tray.
pub fn show_main(app: &AppHandle) {
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.show();
        let _ = main.unminimize();
        let _ = main.set_focus();
        return;
    }
    if let Some(supervisor) = app.try_state::<Arc<Supervisor>>() {
        if let Some(origin) = supervisor.origin() {
            if let Err(error) = show_engine(app, &format!("{origin}/"), false) {
                eprintln!("torrential: cannot show the main window: {error}");
            }
            return;
        }
    }
    if let Err(error) = show_splash(app, false) {
        eprintln!("torrential: cannot show the splash window: {error}");
    }
}

/// Navigates the main window to a route on the engine origin, creating the window if needed.
pub fn navigate_main(app: &AppHandle, path: &str) {
    let Some(origin) = app.try_state::<Arc<Supervisor>>().and_then(|supervisor| supervisor.origin()) else {
        return;
    };
    let target = if path.starts_with('/') { format!("{origin}{path}") } else { format!("{origin}/{path}") };
    if let Some(main) = app.get_webview_window("main") {
        if let Ok(url) = Url::parse(&target) {
            let _ = main.navigate(url);
        }
        let _ = main.show();
        let _ = main.unminimize();
        let _ = main.set_focus();
    } else if let Err(error) = show_engine(app, &target, false) {
        eprintln!("torrential: cannot open {target}: {error}");
    }
}

pub fn reload_main(app: &AppHandle) {
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.reload();
    }
}

pub fn toggle_fullscreen(app: &AppHandle) {
    if let Some(main) = app.get_webview_window("main") {
        let full = main.is_fullscreen().unwrap_or(false);
        let _ = main.set_fullscreen(!full);
    }
}

/// Shows the splash while a new engine attempt starts, so the app never shows a dead main window.
pub fn show_restart_splash(app: &AppHandle) {
    close_main(app);
    if let Err(error) = show_splash(app, false) {
        eprintln!("torrential: cannot show the splash window: {error}");
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn url(text: &str) -> Url {
        Url::parse(text).expect("parses")
    }

    #[test]
    fn allows_only_the_engine_origin() {
        assert_eq!(navigation(&url("http://127.0.0.1:47919/"), 47919), Navigation::Allow);
        assert_eq!(navigation(&url("http://127.0.0.1:47919/play?id=abc#t"), 47919), Navigation::Allow);
    }

    #[test]
    fn sends_other_web_links_to_the_browser() {
        assert_eq!(
            navigation(&url("https://github.com/nexxeln/torrential"), 47919),
            Navigation::OpenExternal("https://github.com/nexxeln/torrential".to_string())
        );
        assert_eq!(
            navigation(&url("http://127.0.0.1:52000/"), 47919),
            Navigation::OpenExternal("http://127.0.0.1:52000/".to_string())
        );
        assert_eq!(
            navigation(&url("http://localhost:47919/"), 47919),
            Navigation::OpenExternal("http://localhost:47919/".to_string())
        );
        assert_eq!(
            navigation(&url("http://127.0.0.1.evil.example/"), 47919),
            Navigation::OpenExternal("http://127.0.0.1.evil.example/".to_string())
        );
    }

    #[test]
    fn refuses_non_web_schemes() {
        assert_eq!(navigation(&url("file:///etc/passwd"), 47919), Navigation::Deny);
        assert_eq!(navigation(&url("tauri://localhost/"), 47919), Navigation::Deny);
        assert_eq!(navigation(&url("javascript:alert(1)"), 47919), Navigation::Deny);
    }
}
