//! The torrential desktop shell: application lifecycle, the engine supervisor, native menus and
//! tray, and the bridge between the local splash window and the engine-served web UI.

mod engine;
mod menu;
mod paths;
mod platform;
mod updater;
mod window;

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;

use tauri::{AppHandle, Manager, RunEvent, State};
use tauri_plugin_dialog::{DialogExt, MessageDialogButtons, MessageDialogKind, MessageDialogResult};

use crate::engine::{Access, SplashState, Supervisor, Watch, find_engine, versions_match};
use crate::paths::Paths;

/// State shared by the splash commands, the menu, and the lifecycle handlers.
pub struct DesktopState {
    pub supervisor: Arc<Supervisor>,
    pub start_hidden: bool,
    pub quitting: AtomicBool,
}

/// Runs the desktop app.
pub fn run() {
    let start_hidden = std::env::args().any(|arg| arg == "--hidden");
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            window::show_main(app);
        }))
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(
            tauri_plugin_window_state::Builder::default()
                .with_state_flags(
                    tauri_plugin_window_state::StateFlags::POSITION
                        | tauri_plugin_window_state::StateFlags::SIZE
                        | tauri_plugin_window_state::StateFlags::MAXIMIZED
                        | tauri_plugin_window_state::StateFlags::FULLSCREEN,
                )
                .with_denylist(&["splash"])
                .build(),
        )
        .plugin(tauri_plugin_autostart::Builder::new().arg("--hidden").build())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .invoke_handler(tauri::generate_handler![splash_state, splash_retry, splash_open_log, splash_quit])
        .setup(move |app| {
            let handle = app.handle().clone();
            let downloads_hint = app.path().download_dir().ok();
            let paths = Paths::from_process(downloads_hint)?;
            let exe_dir = std::env::current_exe().ok().and_then(|exe| exe.parent().map(Path::to_path_buf));
            let override_path = std::env::var_os("TORRENTIAL_ENGINE").map(PathBuf::from);
            let engine = find_engine(
                override_path.as_deref(),
                exe_dir.as_deref(),
                Path::new(env!("CARGO_MANIFEST_DIR")),
                std::env::var_os("PATH").as_deref(),
                env!("TORRENTIAL_TARGET"),
            );
            let supervisor = Arc::new(Supervisor::new(paths, env!("CARGO_PKG_VERSION").to_string(), engine));
            app.manage(supervisor.clone());
            app.manage(DesktopState { supervisor: supervisor.clone(), start_hidden, quitting: AtomicBool::new(false) });
            if let Err(error) = window::show_splash(&handle, start_hidden) {
                eprintln!("torrential: cannot show the splash window: {error}");
            }
            menu::install(app)?;
            spawn_start(&handle, supervisor, start_hidden);
            Ok(())
        })
        .on_window_event(|window, event| {
            let tauri::WindowEvent::CloseRequested { api, .. } = event else {
                return;
            };
            let handle = window.app_handle();
            let quitting =
                handle.try_state::<DesktopState>().is_some_and(|state| state.quitting.load(Ordering::SeqCst));
            if quitting {
                return;
            }
            match window.label() {
                "main" => {
                    api.prevent_close();
                    show_tray_notice_once(handle);
                    let _ = window.hide();
                }
                "splash" => {
                    api.prevent_close();
                    request_quit(handle);
                }
                _ => {}
            }
        })
        .build(tauri::generate_context!())
        .expect("error while building torrential")
        .run(|app, event| match event {
            RunEvent::ExitRequested { api, .. } => {
                let quitting =
                    app.try_state::<DesktopState>().is_some_and(|state| state.quitting.load(Ordering::SeqCst));
                if !quitting {
                    api.prevent_exit();
                    request_quit(app);
                }
            }
            #[cfg(target_os = "macos")]
            RunEvent::Reopen { .. } => window::show_main(app),
            _ => {}
        });
}

/// Stops an app-owned engine gracefully, then exits. An external engine is left running.
pub fn request_quit(app: &AppHandle) {
    let Some(state) = app.try_state::<DesktopState>() else {
        app.exit(0);
        return;
    };
    if state.quitting.swap(true, Ordering::SeqCst) {
        return;
    }
    let supervisor = state.supervisor.clone();
    let handle = app.clone();
    std::thread::spawn(move || {
        supervisor.shutdown();
        handle.exit(0);
    });
}

fn show_tray_notice_once(app: &AppHandle) {
    let Some(supervisor) = app.try_state::<Arc<Supervisor>>() else {
        return;
    };
    let marker = supervisor.paths().tray_notice();
    if marker.exists() {
        return;
    }
    let _ = fs::write(&marker, b"shown");
    app.dialog()
        .message(
            "torrential keeps running in the tray so downloads and phone or TV access continue.\n\nUse Quit in the tray or app menu to stop torrential and its engine.",
        )
        .title("torrential")
        .kind(MessageDialogKind::Info)
        .buttons(MessageDialogButtons::Ok)
        .show(|_| {});
}

fn spawn_start(app: &AppHandle, supervisor: Arc<Supervisor>, start_hidden: bool) {
    let handle = app.clone();
    std::thread::spawn(move || match supervisor.start() {
        Ok(running) => {
            let app_for_ui = handle.clone();
            let sup = supervisor.clone();
            let _ = handle.run_on_main_thread(move || {
                if let Err(error) = window::show_engine(&app_for_ui, &running.url, start_hidden) {
                    eprintln!("torrential: cannot show the main window: {error}");
                }
                if !versions_match(env!("CARGO_PKG_VERSION"), &running.hello.engine_version) {
                    version_mismatch_dialog(&app_for_ui, sup.clone(), &running.hello.engine_version);
                }
                spawn_monitor(&app_for_ui, sup);
            });
        }
        Err(error) => {
            eprintln!("torrential: {error}");
            let app_for_ui = handle.clone();
            let _ = handle.run_on_main_thread(move || {
                if let Err(show) = window::show_splash(&app_for_ui, false) {
                    eprintln!("torrential: cannot show the boot-error window: {show}");
                }
            });
        }
    });
}

fn spawn_monitor(app: &AppHandle, supervisor: Arc<Supervisor>) {
    let generation = supervisor.generation();
    let handle = app.clone();
    std::thread::spawn(move || {
        loop {
            std::thread::sleep(Duration::from_secs(1));
            match supervisor.watch(generation) {
                Watch::Alive => continue,
                Watch::Stale => return,
                Watch::Restart => {
                    let app_for_ui = handle.clone();
                    let _ = handle.run_on_main_thread(move || {
                        window::show_restart_splash(&app_for_ui);
                    });
                    spawn_start(&handle, supervisor.clone(), false);
                    return;
                }
                Watch::Lost(error) => {
                    eprintln!("torrential: {}", error.message);
                    let app_for_ui = handle.clone();
                    let _ = handle.run_on_main_thread(move || {
                        if let Err(show) = window::show_boot(&app_for_ui) {
                            eprintln!("torrential: cannot show the reconnect window: {show}");
                        }
                    });
                    return;
                }
            }
        }
    });
}

fn version_mismatch_dialog(app: &AppHandle, supervisor: Arc<Supervisor>, engine_version: &str) {
    let shell_version = env!("CARGO_PKG_VERSION");
    let message = format!(
        "The running Torrential engine is version {engine_version}, while this app bundles version {shell_version}.\n\nKeep using the running engine, or stop it and start the bundled engine."
    );
    let handle = app.clone();
    app.dialog()
        .message(message)
        .title("torrential")
        .kind(MessageDialogKind::Warning)
        .buttons(MessageDialogButtons::OkCancelCustom("Keep Running".to_string(), "Stop Engine".to_string()))
        .show_with_result(move |result| {
            let stop = matches!(&result, MessageDialogResult::Custom(label) if label == "Stop Engine");
            if !stop {
                return;
            }
            let app_for_ui = handle.clone();
            let _ = handle.run_on_main_thread(move || {
                window::show_restart_splash(&app_for_ui);
            });
            let restart_app = handle.clone();
            let sup = supervisor.clone();
            std::thread::spawn(move || {
                if let Ok(Some(access)) = Access::read(&sup.paths().engine_token()) {
                    sup.stop_running(&access);
                }
                spawn_start(&restart_app, sup, false);
            });
        });
}

#[tauri::command]
fn splash_state(supervisor: State<'_, Arc<Supervisor>>) -> SplashState {
    supervisor.snapshot()
}

#[tauri::command]
fn splash_retry(app: AppHandle, state: State<'_, DesktopState>) {
    if state.quitting.load(Ordering::SeqCst) {
        return;
    }
    if !matches!(state.supervisor.snapshot(), SplashState::Failed { .. }) {
        return;
    }
    let supervisor = state.supervisor.clone();
    let start_hidden = state.start_hidden;
    spawn_start(&app, supervisor, start_hidden);
}

#[tauri::command]
fn splash_open_log(app: AppHandle) -> Result<(), String> {
    let supervisor = app.try_state::<Arc<Supervisor>>().ok_or_else(|| "torrential is not ready".to_string())?;
    let log = supervisor.paths().log();
    let target = if log.exists() { log } else { supervisor.paths().state.clone() };
    tauri_plugin_opener::open_path(target.to_string_lossy().into_owned(), None::<&str>)
        .map_err(|error| error.to_string())
}

#[tauri::command]
fn splash_quit(app: AppHandle) {
    request_quit(&app);
}
