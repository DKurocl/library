//! Settings: start with Windows, and About (version, the memory Omni uses now, updated while the page is open).
use super::{Module, page};
use crate::{AppWindow, PageInfo, startup};
use slint::{ComponentHandle, Timer, TimerMode};
use std::time::Duration;
use windows::Win32::System::ProcessStatus::{GetProcessMemoryInfo, PROCESS_MEMORY_COUNTERS};
use windows::Win32::System::Threading::GetCurrentProcess;

#[derive(Default)]
pub struct Settings {
    memory: Option<Timer>,
}

impl Module for Settings {
    fn page(&self) -> PageInfo {
        page("settings", "Settings", "\u{E713}")
    }

    fn open(&mut self, ui: &AppWindow) {
        ui.set_version(env!("CARGO_PKG_VERSION").into());
        ui.set_startup(startup::is_on());
        let weak = ui.as_weak();
        ui.on_startup_toggled(move |on| {
            let _ = startup::set(on);
            if let Some(ui) = weak.upgrade() {
                ui.set_startup(startup::is_on());
            }
        });
        ui.set_memory(memory().into());
        let weak = ui.as_weak();
        let timer = Timer::default();
        timer.start(TimerMode::Repeated, Duration::from_secs(2), move || {
            if let Some(ui) = weak.upgrade() {
                ui.set_memory(memory().into());
            }
        });
        self.memory = Some(timer);
    }

    fn close(&mut self) {
        self.memory = None;
    }
}

/// Omni's working set, the memory Task Manager shows for it.
fn memory() -> String {
    let mut c = PROCESS_MEMORY_COUNTERS { cb: size_of::<PROCESS_MEMORY_COUNTERS>() as u32, ..Default::default() };
    if unsafe { GetProcessMemoryInfo(GetCurrentProcess(), &mut c, c.cb) }.is_ok() {
        format!("{} MB", c.WorkingSetSize / (1 << 20))
    } else {
        "Unknown".into()
    }
}
