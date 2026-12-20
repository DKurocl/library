# Omni: instructions for coding agents

Read this whole file before changing anything under `omni/`. The repository's root `CLAUDE.md` rules apply too.

## What Omni is

The owner's Windows 11 multitool with a full interface: in time peripherals, lighting, an in-game overlay, fans,
temperatures, the owner's library and game launcher, and settings. It works with **Library**, the owner's phone app,
only to share the library (watched, read, played). Controlling the PC from the phone is a different product, **PC**, in
the repository `DKurocl/pc`: never build phone-remote features here.

The owner names the next module. Do not pick or start modules on your own.

## Why Rust, and the rules that follow from it

The owner's first requirement: **as little running in the background and as little effect on the PC as possible.**
Omni was first built in Kotlin on the JVM (`desktop/`, still installed as Omni 1.0.3 with the game launcher). Measured on
the owner's PC on 2026-12-20, that build used 350 MB sitting in the tray. This Rust build, same machine:

| State | Working set | Private | CPU |
|---|---|---|---|
| Tray only | 13 MB | 2 MB | 0.000 s in 30 s |
| Window open | 29 MB | 10 MB | 0.000 s in 10 s idle |
| Window closed again | 24 MB | 5 MB | |

So every change keeps these limits; measure with `scripts/measure.ps1` and put the numbers in the report:

- Tray: at most 20 MB working set, **zero** CPU over 30 s idle.
- Window open on an idle page: zero CPU; memory under 60 MB unless a module needs more and says why.
- Closing the window frees it: memory back near the tray figure.
- A second start shows the running Omni and leaves one process.

## Decisions already made (keep them unless the owner says otherwise)

- **Target**: only Windows 11 x64 on the owner's PC (Ryzen 7 7800X3D, 32 GB, RTX 3070 Ti, 4K-class display with
  scaling) and newer hardware. No fallbacks for old Windows, old GPUs or old CPUs. Downgrade is not expected.
- **CPU level** `x86-64-v3` (AVX2) in `.cargo/config.toml`. Not v4: AVX-512 is on this Ryzen but missing from Intel's
  current desktop chips, so a v4 build could stop starting after an upgrade.
- **UI**: Slint 1.19, `fluent` style, **software renderer** by default. Measured: the GPU renderer (femtovg, OpenGL)
  made the window cost 122 MB and left about 100 MB after it closed, because the GPU driver stays loaded.
  `OMNI_RENDERER=femtovg` still switches for testing.
- **The window exists only while open.** `src/shell.rs` makes it on open and drops it on close; a page is created only
  while it is the open one (`if pages[current].id == ...` in `ui/app.slint`).
- **Tray**: `tray-icon` 0.28; the icon is a glyph drawn in code at the tray's pixel size, white on a dark taskbar and
  near black on a light one, redrawn when the theme changes (`src/tray.rs`, `src/instance.rs`).
- **Windows APIs**: the `windows` crate 0.101 (the same as PC Agent). Prefer Windows' own APIs and events over extra
  crates or helper processes.
- **Toolchain on this PC**: rustc 1.99, target `x86_64-pc-windows-gnu`, `windres` from mingw-winlibs for the icon. No
  MSVC. The build folder is `C:/Users/dkurocl/.cache/omni-target` (set in `.cargo/config.toml`), because paths under
  the current checkout pass Windows' 260 character limit.
- **Exe resources**: only the icon (`omni.rc`). Rust already embeds a manifest; a second one breaks the link.
- **Start with Windows**: the per-user Run value `Omni` = `"<exe>" --tray`. The installed Kotlin Omni writes the same
  value on every start, so do not click the switch on the real PC until the Rust Omni replaces it; the round trip is
  tested under a test name (`src/startup.rs`).
- **Icon**: `assets/omni.ico` and `assets/omni.png`, drawn by `../desktop/icons/omni_icon.py` (four tools: three rounded
  squares and a circle, the family blue to lilac gradient). The book icon belongs to Library, the monitor to PC.

## Module rules

See `README.md` for the three steps of adding one. In short:

- Nothing of a module runs while its page is closed: `open` reads and starts, `close` stops everything (drop timers,
  threads, handles).
- Work that must go on with the window closed (a hotkey, a fan curve, play time) waits on Windows' own events (hooks,
  notifications, wait handles, WMI or ETW events), never a polling loop, and its docs say why it runs.
- Pages build from `ui/parts.slint` (PageTitle, SectionTitle, Card, Row, Value) and look like Windows 11 Settings.
  Glyphs are Segoe Fluent Icons code points.
- UI text is English. Never write U+2013 or U+2014 anywhere.

## Checks before reporting a change

1. `cargo build --release` with no warnings.
2. `cargo clippy --release --all-targets -- -D warnings`.
3. `cargo test --release`. Logic that can be tested without a window gets a test (see `tray.rs`, `startup.rs`,
   `modules/overview.rs`).
4. `scripts/measure.ps1` against the limits above.
5. Open the changed page and look at it (a screenshot of the window); check it at the owner's display scaling.
6. Report what ran and what did not. Never say a check passed unless it ran.

## Working mode

- Reply to the owner in Ukrainian, short, no filler.
- Work locally. Commit under the owner's identity configured in git. Do not push, open PRs or wait for CI until the
  owner says the work is ready.
- No placeholders, TODOs or half-built pages.
- Stop only processes you started. The installed Kotlin Omni (`%LOCALAPPDATA%\Omni\Omni.exe`) is the owner's.

## Still to do (only when the owner asks)

- An installer for the Rust Omni, then removing the Kotlin `desktop/` Omni (its MSI upgrade code is
  `a18956e5-8869-4dce-a71c-9fe61627afb3`; data is in `%APPDATA%\Omni`).
- Carrying over the Kotlin parts: the library and game launcher (`desktop/src/main/kotlin/ua/olex/library/windows/`:
  store scanners, play time, DLSS swap, ReShade, OptiScaler, mods) and sync with the phone's Library (protocol in
  `core/src/commonMain/kotlin/ua/olex/library/core/Sync.kt`; the PC announces itself as `_library._tcp` over mDNS).
- For the phone later: Library's launcher icon is still PC's monitor and must become the book
  (`.agents/skills/pixel-apk/assets/icons/books`).
