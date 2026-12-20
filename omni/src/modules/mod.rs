//! Omni's modules: each one is a page in the window. To add one, see README.md.
use crate::{AppWindow, PageInfo};

mod overview;
mod settings;

/// A page of Omni. Nothing of a module runs while its page is closed: `open` reads what the page shows and starts what it
/// watches, `close` stops all of it. A module that must work in the background (a hotkey, a fan curve) says why in its
/// docs and reacts to Windows' own events instead of checking on a timer.
pub trait Module {
    /// Its place in the list: id (matches the page in ui/app.slint), title and a Segoe Fluent Icons glyph.
    fn page(&self) -> PageInfo;
    /// The page came into view.
    fn open(&mut self, ui: &AppWindow);
    /// The page left view, or the window closed.
    fn close(&mut self) {}
}

/// The pages in the order the window lists them.
pub fn all() -> Vec<Box<dyn Module>> {
    vec![Box::new(overview::Overview), Box::new(settings::Settings::default())]
}

pub(crate) fn page(id: &str, title: &str, glyph: &str) -> PageInfo {
    PageInfo { id: id.into(), title: title.into(), glyph: glyph.into() }
}
