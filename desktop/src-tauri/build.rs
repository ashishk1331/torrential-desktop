fn main() {
    println!("cargo:rustc-env=TORRENTIAL_TARGET={}", std::env::var("TARGET").expect("cargo sets TARGET"));
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(tauri_build::AppManifest::new().commands(&[
        "splash_state",
        "splash_retry",
        "splash_open_log",
        "splash_quit",
    ])))
    .expect("failed to run tauri-build");
}
