# Library: build plan

Library on the phone and Library for Windows, in DKurocl/library. PC, the owner's app for controlling the computer
from the phone, is a separate app in DKurocl/pc (2026-12-19); nothing here builds it.

Order of work and the proof each step needs. A milestone is done only when its proof is in CI or on
a device, never on paper. Ship complete features only.

## Architecture

- One Gradle repository, Kotlin Multiplatform where code is shared:
  - `core`: the record (items, finishes, statuses), the change log, hybrid logical clock and merge,
    the sync protocol, the database (SQLDelight), metadata clients. Targets: Android and JVM.
  - `family`: the owner's kit, from the skill. Android first; made multiplatform (Compose
    Multiplatform, `expect`/`actual` for haptics, fonts and splash) in M3 and given back to the skill.
  - `apps/library`: Library on the phone. Compose, JobScheduler for sync, NSD for discovery, Camera2 for QR and ISBN.
  - `desktop`: Library for Windows. Compose for Desktop on JVM, the same screens (`apps/library/src/shared`),
    Windows APIs for the launcher (registry, processes, DPAPI), the JDK's HTTPS server for sync, packaged as an MSI
    with jpackage. (The module keeps its folder name.)
- Versions follow the pixel-apk skill pins for Android (AGP, Kotlin, Compose BOM, Material 3).
  Compose Multiplatform and its Material 3 are chosen in M0 to match that Kotlin, after a build.

## M0. Scaffold and delivery

- Copy the pixel-apk skill to `.agents/skills/pixel-apk/` and `docs/FAMILY-STYLE.md`.
- `android` from the skill's `new_app.py` (family kit, icon from `assets/icons/pc/color.png` until
  Library has its own), `desktop` showing an empty family-style window, `core` with one test.
- CI: Android tests, lint, signed APK; desktop tests and an MSI on `windows-latest`; releases
  `library-v<code>` and `pc-v<code>` (2026-12-19: only `library-v`; Library for Windows is installed by hand).
- Needs the owner: the Android signing secrets added to this repository (the same names as in the
  other owner apps).
- Done when: CI publishes a signed APK and an MSI of the empty screens.

## M1. The record

- Model, statuses per kind, finishes, change log, HLC, merge (newest per field, tombstones),
  SQLDelight schema with migrations from the first version, JSON export and import.
- Done when: unit tests cover merge order, clock skew, concurrent edits, deletes, re-adds, and
  export then import gives the same record, on both targets.

## M2. Library on the phone

- Home, Library (search pill, kind and status chips, sorts), Item page, Add (manual), Year, Settings.
- Done when: every screen is in `GalleryTest` (light, dark, 200 % font), UI tests add, mark, finish
  twice, rate, search, filter and delete, and the gallery sheet from CI has been looked at.

## M3. Library for Windows and the multiplatform kit

- Make `family` compile for desktop; the same screens as M2 on Windows with a navigation rail and two
  panes; tray; light and dark from Windows.
- Done when: the desktop gallery test renders every screen, the kit change is proposed to the skill,
  and the MSI installs and starts on the `windows-latest` runner (smoke test).

## M4. Sync

- Pairing by QR, mDNS discovery, HTTPS with pinned certificates, device keys, change exchange,
  covers by hash, JobScheduler on Wi-Fi, unpair.
- Done when: a contract test runs a JVM server and client through pairing, edits on both sides,
  offline edits, unpair and re-pair; an emulator test syncs the Android app with the JVM server in CI.

## M5. Launcher

- Built 2026-12-19: every scanner below and Riot, launch through store links or programs, play time from
  processes, sessions, first start sets Playing, the game page with Play, the tray's recent games. Left in M5: the
  game manager line below.
- Scanners for Steam, Epic, GOG first (tests on fixture files and registry dumps), then EA, Ubisoft,
  Battle.net, Xbox; manual add; launch through store links or exe; play time from processes;
  sessions; first start sets Playing.
- Game manager (SPEC.md, "Game manager features"): games folders and archives, folders that move, launch options,
  the game fields, shelves and smart shelves (both apps), the new filters and groups, What should I play.
- Done when: scanner tests pass on fixtures, folder and archive tests pass on fixture folders (moved, renamed,
  missing drive), smart shelf rules have tests, a fake game exe on the Windows runner is started,
  timed and recorded, and the Windows gallery shows the grid, list and game page.

## M6. Metadata and imports

- Moved forward on 2026-12-18 at the owner's word (the app looked bare without covers): the keyless clients (Steam
  store, Open Library, AniList) and Add by search with covers ship before M3. M6 keeps the keyed sources, artwork
  choice, ISBN scan, imports and the providers.
- Steam store and artwork, Open Library, TMDB (owner key), AniList, Comic Vine (owner key), SteamGridDB and IGDB (optional keys),
  encrypted key storage; ISBN scan; Steam owned games and time played.
- Linked pages and the update watch (SPEC.md, "Game manager features"): F95zone, itch.io and Steam pages; versions,
  changelogs, quiet re-uploads, skip and remind; updates from Downloads with saves backed up first; imports from
  Playnite, F95Checker and the F95zone Library app; moving the library to a new PC.
- The Books and TV bridge (SPEC.md, "Books and TV"): the contract in the pixel-apk skill first; then Books (one
  file is one item, already named by its hash), then TV (episodes are harder to match). Each engine's event log
  and Continue intent are a change in that app, released with it, and made only with the owner's word for that
  repository. In Library: reading the logs, the one-time match, automatic statuses with Undo, Continue.
- Done when: clients are tested against recorded responses, the providers have contract tests in
  each app (event log read from a sequence number, replay changes nothing, old and new schema versions), an
  emulator test installs a fake engine signed with the test key and sees an item reach Read through the log and
  Continue open it, and keys never appear in logs (test).

## M7. Game tools

- Built 2026-12-19 (SPEC.md section 4): the upscaler swap with signature checks, OptiScaler, ReShade and mods, with
  versions read again every 6 hours. Tested against recorded responses and fixture games; the real Windows
  signature check runs in the tests. Left for a check on the owner's PC: a real download and install into a game.
- Save backups (with the additions in "Game manager features"), screenshots on F12, mods on and off, the Defender
  scan before first play, Add to Steam. (Display and sound modes, waking the PC and timers went to the PC app.)
- Done when: each tool has tests at the Windows API boundary (fakes) and a run on the Windows runner
  where the API exists there; anything not provable in CI is listed for a check on the owner's PC.

## M8. Polish and release

- Privacy (PIN or Windows Hello, blur covers, Alt+Q, left out of screen sharing, request log) and controller mode.
- Accessibility, large fonts, motion per FAMILY-STYLE, baseline profile, cold start measured, lint
  clean, no TODO or placeholder text.
- Report in Ukrainian: Перевірено, Лише на папері, Не вдалося.
