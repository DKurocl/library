//! Start with Windows: Omni's line in the per-user Run list, the one Task Manager's Startup apps shows. Turning it off
//! there wins, as Windows keeps that choice apart from the line.
use crate::win::reg_string;
use windows::Win32::System::Registry::{HKEY_CURRENT_USER, REG_SZ, RegDeleteKeyValueW, RegSetKeyValueW};
use windows::core::{HSTRING, PCWSTR};

const RUN: &str = r"Software\Microsoft\Windows\CurrentVersion\Run";

fn command() -> Option<String> {
    Some(format!("\"{}\" --tray", std::env::current_exe().ok()?.display()))
}

/// On when the Run line starts this very program.
pub fn is_on() -> bool {
    is_on_as("Omni")
}

pub fn set(on: bool) -> windows::core::Result<()> {
    set_as("Omni", on)
}

fn is_on_as(name: &str) -> bool {
    command().is_some_and(|c| reg_string(HKEY_CURRENT_USER, RUN, name).is_some_and(|v| v.eq_ignore_ascii_case(&c)))
}

fn set_as(name: &str, on: bool) -> windows::core::Result<()> {
    let (key, name) = (HSTRING::from(RUN), HSTRING::from(name));
    unsafe {
        if on {
            let text: Vec<u16> = command().unwrap_or_default().encode_utf16().chain([0]).collect();
            RegSetKeyValueW(HKEY_CURRENT_USER, PCWSTR(key.as_ptr()), PCWSTR(name.as_ptr()), REG_SZ.0, Some(text.as_ptr().cast()), (text.len() * 2) as u32)
                .ok()
        } else {
            let r = RegDeleteKeyValueW(HKEY_CURRENT_USER, PCWSTR(key.as_ptr()), PCWSTR(name.as_ptr()));
            if r == windows::Win32::Foundation::ERROR_FILE_NOT_FOUND { Ok(()) } else { r.ok() }
        }
    }
}

#[cfg(test)]
mod tests {
    /// On, read back with the quotes around the path, off, and off again without an error. Under a test name, so the
    /// real Omni line is left alone.
    #[test]
    fn run_line_round_trip() {
        let name = "OmniTest";
        super::set_as(name, true).unwrap();
        assert!(super::is_on_as(name));
        let line = crate::win::reg_string(windows::Win32::System::Registry::HKEY_CURRENT_USER, super::RUN, name).unwrap();
        assert!(line.starts_with('"') && line.ends_with("\" --tray"), "{line}");
        super::set_as(name, false).unwrap();
        assert!(!super::is_on_as(name));
        super::set_as(name, false).unwrap();
    }
}
