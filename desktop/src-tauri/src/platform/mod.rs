//! Small platform-specific pieces of the shell.

use std::process::Command;

/// Keeps a spawned sidecar from opening a console window on Windows. Elsewhere this is a no-op.
pub fn hide_console(_command: &mut Command) {
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        _command.creation_flags(CREATE_NO_WINDOW);
    }
}
