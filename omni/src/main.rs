//! Omni, the owner's Windows 11 multitool. A tray icon that costs next to nothing, and a window of pages (modules) that
//! exists only while it is open: closing it frees the window, its renderer and every page.
#![windows_subsystem = "windows"]

slint::include_modules!();

mod instance;
mod modules;
mod shell;
mod startup;
mod tray;
mod win;

fn main() {
    // A second start (Start menu, a shortcut) shows the running Omni's window and ends.
    let Some(_instance) = instance::claim() else { return };
    // Software drawing by default: no GPU driver stays loaded in the tray once the window has been open.
    // OMNI_RENDERER=femtovg draws with the GPU (OpenGL) instead.
    let renderer = std::env::var("OMNI_RENDERER").unwrap_or_else(|_| "software".into());
    slint::BackendSelector::new()
        .backend_name("winit".into())
        .renderer_name(renderer)
        .select()
        .expect("Slint backend");
    let _tray = tray::Tray::create();
    instance::listen();
    if !std::env::args().any(|a| a == "--tray") {
        shell::open();
    }
    slint::run_event_loop_until_quit().expect("event loop");
}
