# Omni

The owner's Windows 11 multitool, in Rust. A tray icon that costs next to nothing, and a window of pages (modules) that
exists only while it is open. The phone app is Library; Omni works with it.

## Build and run

```powershell
cargo build --release
cargo test --release
& C:\Users\dkurocl\.cache\omni-target\release\omni.exe
```

`omni.exe --tray` starts with the window closed (how Windows starts it at sign-in). A second start shows the running
Omni. Built for x86-64-v3 (AVX2), so it runs on this PC and on any desktop CPU it may be upgraded to.

## Measured on the owner's PC (2026-12-20)

| State | Working set | Private | CPU |
|---|---|---|---|
| Tray only | 13 MB | 2 MB | 0.000 s in 30 s |
| Window open | 29 MB | 10 MB | 0.000 s in 10 s idle |
| Window closed again | 24 MB | 5 MB | |

Drawing is software (CPU) by default: with `OMNI_RENDERER=femtovg` (GPU, OpenGL) the window costs 122 MB
and about 100 MB stays after it closes, because the GPU driver stays loaded.

## Rules for every module

- Nothing runs while its page is closed. `open` reads what the page shows and starts what it watches; `close` stops all
  of it (drop timers, threads, handles).
- A module that must work in the background (a hotkey, a fan curve) says why in its docs, and waits on Windows' own
  events (a hook, a notification, a wait handle) instead of checking on a timer.
- Pages build from `ui/parts.slint` (PageTitle, SectionTitle, Card, Row, Value), so they all look like Windows 11
  Settings. A missing part goes there first.
- Glyphs are Segoe Fluent Icons code points (Windows 11 ships the font).

## Adding a module

1. `ui/pages/<name>.slint`: the page, exported as `<Name>Page`, with `in` properties for what it shows and callbacks for
   what it does.
2. `ui/app.slint`: import it, add its properties and callbacks to `AppWindow`, and one line in the page switch:
   `if pages[current].id == "<name>": <Name>Page { ... }`.
3. `src/modules/<name>.rs`: a struct that implements `Module` (`page`, `open`, `close`), added to `modules::all()` in
   `src/modules/mod.rs` where it should sit in the list.

`src/modules/settings.rs` is the example of a page that updates while open (a timer started in `open`, dropped in
`close`); `src/modules/overview.rs` of one read once per opening.

## Files

- `src/main.rs`: start, renderer, tray, event loop.
- `src/shell.rs`: the window and switching pages.
- `src/instance.rs`: one Omni at a time; theme changes for the tray.
- `src/tray.rs`: tray icon (a glyph drawn at the tray's pixel size, matching the taskbar theme) and its menu.
- `src/startup.rs`: Start with Windows (the per-user Run list).
- `src/win.rs`: registry helpers.
- `assets/omni.ico`, `assets/omni.png`: the app icon, drawn by `../desktop/icons/omni_icon.py`.
- `scripts/measure.ps1`: memory and CPU in the tray, with the window open and after it closes.
- `AGENTS.md`: decisions, limits and checks for anyone working on Omni.
