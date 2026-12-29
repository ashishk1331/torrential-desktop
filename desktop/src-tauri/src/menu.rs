//! The native app menu and tray icon.
//!
//! The menus are the only place the shell exposes desktop actions: the engine-served web UI has no
//! Tauri capability and cannot reach these handlers.

use std::sync::Arc;

use tauri::menu::{CheckMenuItemBuilder, Menu, MenuBuilder, MenuItemBuilder, PredefinedMenuItem, SubmenuBuilder};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{App, AppHandle, Manager, Wry};
use tauri_plugin_autostart::ManagerExt;
use tauri_plugin_dialog::{DialogExt, MessageDialogKind};

use crate::engine::Supervisor;
use crate::paths::Paths;

/// Builds the tray icon, and on macOS the app menu. Windows and Linux keep the window clean and expose the
/// actions in the tray instead.
pub fn install(app: &App) -> tauri::Result<()> {
    let menu = build_menu(app)?;
    if cfg!(target_os = "macos") {
        app.set_menu(menu)?;
        app.on_menu_event(|app, event| handle_menu_event(app, event.id().as_ref()));
    }
    build_tray(app)?;
    Ok(())
}

fn build_menu(app: &App) -> tauri::Result<Menu<Wry>> {
    let reload = MenuItemBuilder::with_id("reload", "Reload").accelerator("CmdOrCtrl+R").build(app)?;
    let fullscreen = MenuItemBuilder::with_id("fullscreen", "Toggle Full Screen").build(app)?;
    let logs = MenuItemBuilder::with_id("logs", "Open Logs").build(app)?;
    let updates = MenuItemBuilder::with_id("check-updates", "Check for Updates…").build(app)?;

    let undo = PredefinedMenuItem::undo(app, None)?;
    let redo = PredefinedMenuItem::redo(app, None)?;
    let cut = PredefinedMenuItem::cut(app, None)?;
    let copy = PredefinedMenuItem::copy(app, None)?;
    let paste = PredefinedMenuItem::paste(app, None)?;
    let select_all = PredefinedMenuItem::select_all(app, None)?;
    let edit = SubmenuBuilder::new(app, "Edit")
        .item(&undo)
        .item(&redo)
        .separator()
        .item(&cut)
        .item(&copy)
        .item(&paste)
        .item(&select_all)
        .build()?;

    let view = SubmenuBuilder::new(app, "View").item(&reload).item(&fullscreen).build()?;

    #[cfg(target_os = "macos")]
    {
        let about = MenuItemBuilder::with_id("about", "About torrential").build(app)?;
        let hide = PredefinedMenuItem::hide(app, None)?;
        let hide_others = PredefinedMenuItem::hide_others(app, None)?;
        let show_all = PredefinedMenuItem::show_all(app, None)?;
        let quit = MenuItemBuilder::with_id("quit", "Quit torrential").accelerator("CmdOrCtrl+Q").build(app)?;
        let app_menu = SubmenuBuilder::new(app, "torrential")
            .item(&about)
            .item(&updates)
            .separator()
            .item(&hide)
            .item(&hide_others)
            .item(&show_all)
            .separator()
            .item(&quit)
            .build()?;

        let minimize = PredefinedMenuItem::minimize(app, None)?;
        let zoom = PredefinedMenuItem::maximize(app, None)?;
        let window = SubmenuBuilder::new(app, "Window").item(&minimize).item(&zoom).build()?;

        let help = SubmenuBuilder::new(app, "Help").item(&logs).item(&updates).build()?;

        MenuBuilder::new(app).item(&app_menu).item(&edit).item(&view).item(&window).item(&help).build()
    }

    #[cfg(not(target_os = "macos"))]
    {
        let downloads = MenuItemBuilder::with_id("downloads", "Open Downloads Folder").build(app)?;
        let add_device = MenuItemBuilder::with_id("add-device", "Add a Device…").build(app)?;
        let quit = MenuItemBuilder::with_id("quit", "Quit torrential").accelerator("CmdOrCtrl+Q").build(app)?;
        let file =
            SubmenuBuilder::new(app, "File").item(&downloads).item(&add_device).separator().item(&quit).build()?;

        let about = MenuItemBuilder::with_id("about", "About torrential").build(app)?;
        let help = SubmenuBuilder::new(app, "Help").item(&updates).item(&logs).item(&about).build()?;

        MenuBuilder::new(app).item(&file).item(&edit).item(&view).item(&help).build()
    }
}

fn build_tray(app: &App) -> tauri::Result<()> {
    let open = MenuItemBuilder::with_id("open", "Open torrential").build(app)?;
    let downloads = MenuItemBuilder::with_id("downloads", "Open Downloads Folder").build(app)?;
    let add_device = MenuItemBuilder::with_id("add-device", "Add a Device…").build(app)?;
    let updates = MenuItemBuilder::with_id("check-updates", "Check for Updates…").build(app)?;
    let login_on = app.autolaunch().is_enabled().unwrap_or(false);
    let login = CheckMenuItemBuilder::with_id("login", "Start at Login").checked(login_on).build(app)?;
    let quit = MenuItemBuilder::with_id("quit", "Quit").build(app)?;
    let tray_menu = MenuBuilder::new(app)
        .item(&open)
        .item(&downloads)
        .item(&add_device)
        .item(&updates)
        .item(&login)
        .separator()
        .item(&quit)
        .build()?;

    let mut builder = TrayIconBuilder::with_id("torrential-tray")
        .tooltip("torrential")
        .menu(&tray_menu)
        .show_menu_on_left_click(false)
        .on_menu_event(|app, event| handle_menu_event(app, event.id().as_ref()))
        .on_tray_icon_event(|tray, event| {
            if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = event {
                crate::window::show_main(tray.app_handle());
            }
        });
    const TRAY_ICON: &[u8] = include_bytes!("../icons/tray.rgba");
    builder = builder.icon(tauri::image::Image::new_owned(TRAY_ICON.to_vec(), 64, 64));
    #[cfg(target_os = "macos")]
    {
        builder = builder.icon_as_template(true);
    }
    builder.build(app)?;
    Ok(())
}

/// Runs the action behind a menu or tray item id.
pub fn handle_menu_event(app: &AppHandle, id: &str) {
    match id {
        "open" => crate::window::show_main(app),
        "downloads" => open_downloads(app),
        "add-device" => crate::window::navigate_main(app, "/devices"),
        "logs" => open_logs(app),
        "reload" => crate::window::reload_main(app),
        "fullscreen" => crate::window::toggle_fullscreen(app),
        "check-updates" => crate::updater::check_for_updates(app),
        "login" => toggle_login(app),
        "about" => show_about(app),
        "quit" => crate::request_quit(app),
        _ => {}
    }
}

fn resolve_paths(app: &AppHandle) -> Option<Paths> {
    if let Some(supervisor) = app.try_state::<Arc<Supervisor>>() {
        return Some(supervisor.paths().clone());
    }
    Paths::from_process(app.path().download_dir().ok()).ok()
}

fn open_downloads(app: &AppHandle) {
    let Some(paths) = resolve_paths(app) else {
        eprintln!("torrential: cannot resolve the downloads folder");
        return;
    };
    if let Err(error) = std::fs::create_dir_all(&paths.downloads) {
        eprintln!("torrential: cannot create the downloads folder: {error}");
        return;
    }
    let target = paths.downloads.to_string_lossy().into_owned();
    if let Err(error) = tauri_plugin_opener::open_path(target, None::<&str>) {
        eprintln!("torrential: cannot open the downloads folder: {error}");
    }
}

fn open_logs(app: &AppHandle) {
    let Some(paths) = resolve_paths(app) else {
        eprintln!("torrential: cannot resolve the log location");
        return;
    };
    let log = paths.log();
    let target = if log.exists() {
        log
    } else {
        let _ = std::fs::create_dir_all(&paths.state);
        paths.state.clone()
    };
    let target = target.to_string_lossy().into_owned();
    if let Err(error) = tauri_plugin_opener::open_path(target, None::<&str>) {
        eprintln!("torrential: cannot open the log location: {error}");
    }
}

fn toggle_login(app: &AppHandle) {
    let autolaunch = app.autolaunch();
    let enabled = match autolaunch.is_enabled() {
        Ok(enabled) => enabled,
        Err(error) => {
            eprintln!("torrential: cannot read the start-at-login state: {error}");
            return;
        }
    };
    let changed = if enabled { autolaunch.disable() } else { autolaunch.enable() };
    let now = match changed {
        Ok(()) => !enabled,
        Err(error) => {
            eprintln!("torrential: cannot change the start-at-login state: {error}");
            enabled
        }
    };
    if let Some(item) = app.menu().and_then(|menu| menu.get("login")) {
        if let Some(check) = item.as_check_menuitem() {
            let _ = check.set_checked(now);
        }
    }
}

fn show_about(app: &AppHandle) {
    let version = app.package_info().version.to_string();
    let _ = app
        .dialog()
        .message(format!("torrential {version}\n\nFind films and shows and watch them while they download."))
        .title("About torrential")
        .kind(MessageDialogKind::Info)
        .blocking_show();
}
