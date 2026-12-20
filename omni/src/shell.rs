//! The window and its pages. The window exists only while it is open; closing it closes the open page and drops the
//! window, so nothing of it stays in memory and nothing of it runs in the tray.
use crate::modules::{self, Module};
use crate::{AppWindow, PageInfo};
use raw_window_handle::{HasWindowHandle, RawWindowHandle};
use slint::{CloseRequestResponse, ComponentHandle, ModelRc, VecModel};
use std::cell::RefCell;
use std::time::Duration;
use windows::Win32::Foundation::HWND;
use windows::Win32::UI::WindowsAndMessaging::{IsIconic, SW_RESTORE, SetForegroundWindow, ShowWindow};

struct Shell {
    window: Option<AppWindow>,
    modules: Vec<Box<dyn Module>>,
    current: usize,
}

thread_local! {
    static SHELL: RefCell<Shell> = RefCell::new(Shell { window: None, modules: modules::all(), current: 0 });
}

/// Shows Omni's window, making it if it is closed, and brings it to the front.
pub fn open() {
    let made = SHELL.with_borrow_mut(|s| {
        if s.window.is_some() {
            return None;
        }
        let ui = AppWindow::new().expect("window");
        let pages: Vec<PageInfo> = s.modules.iter().map(|m| m.page()).collect();
        ui.set_pages(ModelRc::new(VecModel::from(pages)));
        ui.set_current(s.current as i32);
        ui.on_page_chosen(|i| choose(i as usize));
        ui.window().on_close_requested(|| {
            // Dropped once this event is over, not inside its own handler.
            slint::Timer::single_shot(Duration::ZERO, close);
            CloseRequestResponse::HideWindow
        });
        let current = s.current;
        s.modules[current].open(&ui);
        s.window = Some(ui.clone_strong());
        Some(ui)
    });
    if let Some(ui) = made {
        ui.show().expect("show window");
    }
    slint::Timer::single_shot(Duration::ZERO, front);
}

/// Closes the open page and drops the window.
pub fn close() {
    let ui = SHELL.with_borrow_mut(|s| {
        let ui = s.window.take()?;
        let current = s.current;
        s.modules[current].close();
        Some(ui)
    });
    if let Some(ui) = ui {
        let _ = ui.hide();
    }
}

fn choose(i: usize) {
    SHELL.with_borrow_mut(|s| {
        let Some(ui) = s.window.as_ref().map(|w| w.clone_strong()) else { return };
        if i == s.current || i >= s.modules.len() {
            return;
        }
        let old = s.current;
        s.modules[old].close();
        s.current = i;
        ui.set_current(i as i32);
        s.modules[i].open(&ui);
    });
}

fn front() {
    SHELL.with_borrow(|s| {
        let Some(ui) = &s.window else { return };
        let window = ui.window().window_handle();
        let Ok(handle) = window.window_handle() else { return };
        if let RawWindowHandle::Win32(h) = handle.as_raw() {
            let hwnd = HWND(h.hwnd.get() as *mut _);
            unsafe {
                if IsIconic(hwnd).as_bool() {
                    let _ = ShowWindow(hwnd, SW_RESTORE);
                }
                let _ = SetForegroundWindow(hwnd);
            }
        }
    });
}
