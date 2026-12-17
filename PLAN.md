# Library and PC: build plan

Order of work and the proof each step needs. A milestone is done only when its proof is in CI or on
a device, never on paper. Ship complete features only.

## Architecture

- One Gradle repository, Kotlin Multiplatform where code is shared:
  - `core`: the record (items, finishes, statuses), the change log, hybrid logical clock and merge,
    the sync protocol, the database (SQLDelight), metadata clients. Targets: Android and JVM.
  - `family`: the owner's kit, from the skill. Android first; made multiplatform (Compose
    Multiplatform, `expect`/`actual` for haptics, fonts and splash) in M3 and given back to the skill.
  - `android`: Library. Compose, WorkManager for sync, NSD for discovery, CameraX for QR and ISBN.
  - `desktop`: PC. Compose for Desktop on JVM, JNA for Windows (registry, processes, display modes,
    DPAPI), a Ktor server for sync, packaged as MSI with jpackage.
- Versions follow the pixel-apk skill pins for Android (AGP, Kotlin, Compose BOM, Material 3).
  Compose Multiplatform and its Material 3 are chosen in M0 to match that Kotlin, after a build.

## M0. Scaffold and delivery

- Copy the pixel-apk skill to `.agents/skills/pixel-apk/` and `docs/FAMILY-STYLE.md`.
- `android` from the skill's `new_app.py` (family kit, icon from `assets/icons/pc/color.png` until
  Library has its own), `desktop` showing an empty family-style window, `core` with one test.
- CI: Android tests, lint, signed APK; desktop tests and an MSI on `windows-latest`; releases
  `library-v<code>` and `pc-v<code>`.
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

## M3. PC window and the multiplatform kit

- Make `family` compile for desktop; the same screens as M2 on the PC with a navigation rail and two
  panes; tray; light and dark from Windows.
- Done when: the desktop gallery test renders every screen, the kit change is proposed to the skill,
  and the MSI installs and starts on the `windows-latest` runner (smoke test).

## M4. Sync

- Pairing by QR, mDNS discovery, HTTPS with pinned certificates, device keys, change exchange,
  covers by hash, WorkManager on Wi-Fi, PC timer, unpair.
- Done when: a contract test runs a JVM server and client through pairing, edits on both sides,
  offline edits, unpair and re-pair; an emulator test syncs the Android app with the JVM server in CI.

## M5. Launcher

- Scanners for Steam, Epic, GOG first (tests on fixture files and registry dumps), then EA, Ubisoft,
  Battle.net, Xbox; manual add; launch through store links or exe; play time from processes;
  sessions; first start sets Playing.
- Done when: scanner tests pass on fixtures, a fake game exe on the Windows runner is started,
  timed and recorded, and the PC gallery shows the grid, list and game page.

## M6. Metadata and imports

- Steam store and artwork, Open Library, TMDB (owner key), AniList, Comic Vine (owner key), SteamGridDB and IGDB (optional keys),
  encrypted key storage; ISBN scan; TV and Books providers (a change in those apps, released with
  them); Steam owned games and time played.
- Done when: clients are tested against recorded responses, the providers have contract tests in
  each app, and keys never appear in logs (test).

## M7. Tools

- Per-game display and sound, save backups, phone remote (wake, running game, start on PC),
  session timer.
- Done when: each tool has tests at the Windows API boundary (fakes) and a run on the Windows runner
  where the API exists there; anything not provable in CI is listed for a check on the owner's PC.

## M8. Polish and release

- Accessibility, large fonts, motion per FAMILY-STYLE, baseline profile, cold start measured, lint
  clean, no TODO or placeholder text, update check on the PC.
- Report in Ukrainian: Перевірено, Лише на папері, Не вдалося.
