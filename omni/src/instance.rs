//! One Omni at a time. The first holds a named mutex and a hidden window; a second start finds that window, asks it to
//! show Omni and ends. The hidden window also hears when the Windows theme changes, for the tray icon.
use windows::Win32::Foundation::{ERROR_ALREADY_EXISTS, GetLastError, HANDLE, HWND, LPARAM, LRESULT, WPARAM};
use windows::Win32::System::LibraryLoader::GetModuleHandleW;
use windows::Win32::System::Threading::CreateMutexW;
use windows::Win32::UI::WindowsAndMessaging::*;
use windows::core::{PCWSTR, w};

const CLASS: PCWSTR = w!("OmniInstance");
const WM_SHOW: u32 = WM_APP + 1;

/// Held for Omni's life; Windows lets the mutex go when the process ends.
pub struct Instance(#[allow(dead_code)] HANDLE);

/// The first Omni gets Some; any later start knocks on the first one's window and gets None.
pub fn claim() -> Option<Instance> {
    unsafe {
        let mutex = CreateMutexW(None, false, w!(r"Local\Omni")).ok()?;
        if GetLastError() != ERROR_ALREADY_EXISTS {
            return Some(Instance(mutex));
        }
        if let Ok(first) = FindWindowW(CLASS, PCWSTR::null()) {
            let _ = AllowSetForegroundWindow(ASFW_ANY);
            let _ = PostMessageW(Some(first), WM_SHOW, WPARAM(0), LPARAM(0));
        }
        None
    }
}

/// The hidden window a second start knocks on. Top level (not message-only) so theme broadcasts reach it too.
pub fn listen() {
    unsafe {
        let module = GetModuleHandleW(None).expect("module");
        let class = WNDCLASSW { lpfnWndProc: Some(proc), hInstance: module.into(), lpszClassName: CLASS, ..Default::default() };
        RegisterClassW(&class);
        CreateWindowExW(WINDOW_EX_STYLE(0), CLASS, w!("Omni"), WS_POPUP, 0, 0, 0, 0, None, None, Some(module.into()), None)
            .expect("instance window");
    }
}

unsafe extern "system" fn proc(hwnd: HWND, msg: u32, wparam: WPARAM, lparam: LPARAM) -> LRESULT {
    match msg {
        WM_SHOW => {
            let _ = slint::invoke_from_event_loop(crate::shell::open);
            LRESULT(0)
        }
        WM_SETTINGCHANGE if theme_changed(lparam) => {
            let _ = slint::invoke_from_event_loop(crate::tray::retheme);
            LRESULT(0)
        }
        _ => unsafe { DefWindowProcW(hwnd, msg, wparam, lparam) },
    }
}

fn theme_changed(lparam: LPARAM) -> bool {
    lparam.0 != 0 && unsafe { PCWSTR(lparam.0 as *const u16).to_string() }.is_ok_and(|s| s == "ImmersiveColorSet")
}
