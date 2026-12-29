//! Checking for and installing signed app updates.
//!
//! The updater owns the whole desktop app; an app-managed engine is stopped before the install so
//! its files are not running while the bundle is replaced, and the relaunched app starts a fresh
//! engine.

use std::sync::Arc;

use tauri::{AppHandle, Manager};
use tauri_plugin_dialog::{DialogExt, MessageDialogButtons, MessageDialogKind, MessageDialogResult};
use tauri_plugin_updater::{Update, UpdaterExt};

use crate::engine::Supervisor;

/// Checks the configured update endpoint and offers to install a newer release.
///
/// Runs off the main thread; every user-facing failure becomes a dialog rather than a panic.
pub fn check_for_updates(app: &AppHandle) {
    let handle = app.clone();
    tauri::async_runtime::spawn(async move {
        let updater = match handle.updater() {
            Ok(updater) => updater,
            Err(error) => {
                notice(&handle, "Could not check for updates", error.to_string());
                return;
            }
        };
        match updater.check().await {
            Ok(None) => notice(
                &handle,
                "torrential is up to date",
                "You are running the latest version of torrential.".to_string(),
            ),
            Err(error) => notice(&handle, "Could not check for updates", error.to_string()),
            Ok(Some(update)) => prompt_install(&handle, update),
        }
    });
}

fn notice(app: &AppHandle, title: &str, message: String) {
    app.dialog()
        .message(message)
        .title(title)
        .kind(MessageDialogKind::Info)
        .buttons(MessageDialogButtons::Ok)
        .show(|_| {});
}

fn prompt_install(app: &AppHandle, update: Update) {
    let version = update.version.clone();
    let handle = app.clone();
    app.dialog()
        .message(format!(
            "torrential {version} is available.\n\nInstall the update now? torrential will stop its engine, install the update, and restart."
        ))
        .title("Update Available")
        .kind(MessageDialogKind::Info)
        .buttons(MessageDialogButtons::OkCancelCustom(
            "Install Update".to_string(),
            "Later".to_string(),
        ))
        .show_with_result(move |result| {
            let install =
                matches!(&result, MessageDialogResult::Custom(label) if label == "Install Update");
            if !install {
                return;
            }
            let app = handle.clone();
            tauri::async_runtime::spawn(async move {
                install_update(&app, update).await;
            });
        });
}

async fn install_update(app: &AppHandle, update: Update) {
    if let Some(supervisor) = app.try_state::<Arc<Supervisor>>() {
        let supervisor = Arc::clone(&supervisor);
        let _ = tauri::async_runtime::spawn_blocking(move || supervisor.shutdown()).await;
    }
    match update.download_and_install(|_, _| {}, || {}).await {
        Ok(()) => app.restart(),
        Err(error) => {
            notice(app, "Could not install the update", format!("The update could not be installed: {error}"))
        }
    }
}
