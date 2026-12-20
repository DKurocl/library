//! This PC at a glance: processor, graphics, memory, Windows, up time. Read once each time the page opens.
use super::{Module, page};
use crate::win::{reg_dword, reg_string};
use crate::{AppWindow, Fact, PageInfo};
use slint::{ModelRc, VecModel};
use windows::Win32::Graphics::Dxgi::{CreateDXGIFactory1, DXGI_ADAPTER_FLAG_SOFTWARE, IDXGIFactory1};
use windows::Win32::System::Registry::HKEY_LOCAL_MACHINE;
use windows::Win32::System::SystemInformation::{GetPhysicallyInstalledSystemMemory, GetTickCount64};

pub struct Overview;

impl Module for Overview {
    fn page(&self) -> PageInfo {
        page("overview", "This PC", "\u{E7F4}")
    }

    fn open(&mut self, ui: &AppWindow) {
        ui.set_facts(ModelRc::new(VecModel::from(facts())));
    }
}

fn fact(label: &str, value: String) -> Fact {
    Fact { label: label.into(), value: value.into() }
}

fn facts() -> Vec<Fact> {
    let mut out = Vec::new();
    if let Ok(name) = std::env::var("COMPUTERNAME") {
        out.push(fact("Name", name));
    }
    if let Some(cpu) = reg_string(HKEY_LOCAL_MACHINE, r"HARDWARE\DESCRIPTION\System\CentralProcessor\0", "ProcessorNameString") {
        let threads = std::thread::available_parallelism().map_or(0, |n| n.get());
        out.push(fact("Processor", format!("{}, {threads} threads", cpu.trim())));
    }
    for (name, vram) in graphics() {
        out.push(fact("Graphics", format!("{name}, {} GB", (vram as f64 / (1u64 << 30) as f64).round())));
    }
    let mut kb = 0u64;
    if unsafe { GetPhysicallyInstalledSystemMemory(&mut kb) }.is_ok() {
        out.push(fact("Memory", format!("{} GB", kb / (1 << 20))));
    }
    out.push(fact("Windows", windows_version()));
    out.push(fact("Up time", up_time(unsafe { GetTickCount64() } / 1000)));
    out
}

/// Hardware adapters as DirectX lists them (the GPU Windows prefers first), without Microsoft's software one.
fn graphics() -> Vec<(String, usize)> {
    let Ok(factory) = (unsafe { CreateDXGIFactory1::<IDXGIFactory1>() }) else { return Vec::new() };
    (0..)
        .map_while(|i| unsafe { factory.EnumAdapters1(i) }.ok())
        .filter_map(|a| unsafe { a.GetDesc1() }.ok())
        .filter(|d| d.Flags & DXGI_ADAPTER_FLAG_SOFTWARE.0 as u32 == 0)
        .map(|d| {
            let len = d.Description.iter().position(|&c| c == 0).unwrap_or(d.Description.len());
            (String::from_utf16_lossy(&d.Description[..len]), d.DedicatedVideoMemory)
        })
        .collect()
}

fn windows_version() -> String {
    let key = r"SOFTWARE\Microsoft\Windows NT\CurrentVersion";
    let build = reg_string(HKEY_LOCAL_MACHINE, key, "CurrentBuild").unwrap_or_default();
    let ubr = reg_dword(HKEY_LOCAL_MACHINE, key, "UBR").unwrap_or(0);
    let edition = match reg_string(HKEY_LOCAL_MACHINE, key, "EditionID").as_deref() {
        Some("Professional") => "Pro".to_string(),
        Some("Core") => "Home".to_string(),
        Some(other) => other.to_string(),
        None => String::new(),
    };
    let release = reg_string(HKEY_LOCAL_MACHINE, key, "DisplayVersion").unwrap_or_default();
    format!("Windows 11 {edition} {release}, build {build}.{ubr}").split_whitespace().collect::<Vec<_>>().join(" ")
}

fn up_time(seconds: u64) -> String {
    let (d, h, m) = (seconds / 86_400, seconds / 3_600 % 24, seconds / 60 % 60);
    match (d, h) {
        (0, 0) => format!("{m} min"),
        (0, _) => format!("{h} h {m} min"),
        _ => format!("{d} d {h} h"),
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn up_time_reads_short() {
        assert_eq!(super::up_time(59), "0 min");
        assert_eq!(super::up_time(3 * 3600 + 12 * 60), "3 h 12 min");
        assert_eq!(super::up_time(2 * 86_400 + 4 * 3600 + 5), "2 d 4 h");
    }
}
