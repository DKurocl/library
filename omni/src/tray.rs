//! The tray icon: Omni's four tools as one flat glyph, white on a dark taskbar and near black on a light one, drawn at
//! the tray's own pixel size so it stays sharp at every scale. Left click opens Omni; the menu has Open and Quit.
// Clippy 0.1.99 flags the const thread_local initializer below as not const.
#![allow(clippy::missing_const_for_thread_local)]

use crate::win::reg_dword;
use std::cell::RefCell;
use tray_icon::menu::{Menu, MenuEvent, MenuItem, PredefinedMenuItem};
use tray_icon::{Icon, MouseButton, MouseButtonState, TrayIcon, TrayIconBuilder, TrayIconEvent};
use windows::Win32::System::Registry::HKEY_CURRENT_USER;
use windows::Win32::UI::HiDpi::{GetDpiForSystem, GetSystemMetricsForDpi};
use windows::Win32::UI::WindowsAndMessaging::SM_CXSMICON;

thread_local! {
    static ICON: RefCell<Option<TrayIcon>> = const { RefCell::new(None) };
}

pub struct Tray;

impl Tray {
    pub fn create() -> Tray {
        let menu = Menu::new();
        let open = MenuItem::with_id("open", "Open Omni", true, None);
        let quit = MenuItem::with_id("quit", "Quit", true, None);
        menu.append_items(&[&open, &PredefinedMenuItem::separator(), &quit]).expect("tray menu");
        let icon = TrayIconBuilder::new()
            .with_tooltip("Omni")
            .with_icon(glyph())
            .with_menu(Box::new(menu))
            .with_menu_on_left_click(false)
            .build()
            .expect("tray icon");
        ICON.set(Some(icon));
        TrayIconEvent::set_event_handler(Some(|event: TrayIconEvent| {
            if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = event {
                let _ = slint::invoke_from_event_loop(crate::shell::open);
            }
        }));
        MenuEvent::set_event_handler(Some(std::sync::Arc::new(|event: MenuEvent| {
            if event.id == "open" {
                let _ = slint::invoke_from_event_loop(crate::shell::open);
            } else if event.id == "quit" {
                let _ = slint::invoke_from_event_loop(|| {
                    crate::shell::close();
                    let _ = slint::quit_event_loop();
                });
            }
        })));
        Tray
    }
}

impl Drop for Tray {
    fn drop(&mut self) {
        ICON.take();
    }
}

/// The taskbar's theme changed: redraw the glyph in its colour.
pub fn retheme() {
    ICON.with_borrow(|icon| {
        if let Some(icon) = icon {
            let _ = icon.set_icon(Some(glyph()));
        }
    });
}

fn glyph() -> Icon {
    let px = unsafe { GetSystemMetricsForDpi(SM_CXSMICON, GetDpiForSystem()) }.max(16) as u32;
    let light = reg_dword(HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize", "SystemUsesLightTheme") == Some(1);
    let rgb = if light { [0x1C, 0x1C, 0x1C] } else { [0xFF, 0xFF, 0xFF] };
    Icon::from_rgba(draw(px, rgb), px, px).expect("tray glyph")
}

/// Three rounded squares and a circle on whole pixels, edges smoothed by 4 x 4 samples per pixel.
pub fn draw(px: u32, rgb: [u8; 3]) -> Vec<u8> {
    let p = px as f32;
    let margin = (p / 16.0).floor().max(1.0);
    let gap = (p / 8.0).floor().max(2.0);
    let tile = ((p - 2.0 * margin - gap) / 2.0).floor();
    let start = ((p - 2.0 * tile - gap) / 2.0).floor();
    let far = start + tile + gap;
    let r = (tile * 0.3).floor().max(1.0);
    let square = |x: f32, y: f32, x0: f32, y0: f32| {
        if x < x0 || y < y0 || x > x0 + tile || y > y0 + tile {
            return false;
        }
        let (cx, cy) = (x.clamp(x0 + r, x0 + tile - r), y.clamp(y0 + r, y0 + tile - r));
        (x - cx).powi(2) + (y - cy).powi(2) <= r * r
    };
    let half = tile / 2.0;
    let inside = |x: f32, y: f32| {
        square(x, y, start, start)
            || (x - (far + half)).powi(2) + (y - (start + half)).powi(2) <= half * half
            || square(x, y, start, far)
            || square(x, y, far, far)
    };
    let mut out = Vec::with_capacity((px * px * 4) as usize);
    for y in 0..px {
        for x in 0..px {
            let mut hits = 0;
            for sy in 0..4 {
                for sx in 0..4 {
                    if inside(x as f32 + (sx as f32 + 0.5) / 4.0, y as f32 + (sy as f32 + 0.5) / 4.0) {
                        hits += 1;
                    }
                }
            }
            out.extend_from_slice(&[rgb[0], rgb[1], rgb[2], (hits * 255 / 16) as u8]);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::draw;

    /// Every tray size from 100 % to 200 %: corners and the middle empty, each tool solid, the edges kept clear.
    #[test]
    fn sharp_at_every_tray_size() {
        for px in [16u32, 20, 24, 32] {
            let image = draw(px, [255, 255, 255]);
            let alpha = |x: u32, y: u32| image[((y * px + x) * 4 + 3) as usize];
            assert_eq!(alpha(0, 0), 0, "corner at {px}");
            assert_eq!(alpha(px / 2, px / 2), 0, "gap at {px}");
            for (x, y) in [(px / 4, px / 4), (3 * px / 4, px / 4), (px / 4, 3 * px / 4), (3 * px / 4, 3 * px / 4)] {
                assert_eq!(alpha(x, y), 255, "tool at {x},{y} of {px}");
            }
            for i in 0..px {
                assert_eq!(alpha(i, px - 1).max(alpha(px - 1, i)), 0, "edge at {px}");
            }
        }
    }
}
