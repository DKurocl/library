# App decisions

- M0 (2026-12-17): Library shows its empty Home only; the record arrives in M1 and the screens in M2 (PLAN.md).
- The launcher icon is the PC icon (`assets/icons/pc/color.png`) until Library has its own, as PLAN.md M0 says.
- `:core` is Kotlin Multiplatform (JVM and Android through `com.android.kotlin.multiplatform.library`), so the
  record, merge and sync are one code base for both apps and are tested on both targets.
- Windows (called PC until 2026-12-19): Compose Multiplatform 1.13.0 on Kotlin 2.4.0. The MSI installs per user (`%LOCALAPPDATA%\Library` now), keeps one
  upgrade UUID for ever, and carries `java.instrument` and `jdk.unsupported` (from `suggestRuntimeModules`).
- Windows smoke test: the jpackage launcher starts a second Library.exe that hosts the JVM; when the JVM fails, the launcher
  stays alive behind a "Failed to launch JVM" box. `scripts/smoke-windows.ps1` therefore checks for a window titled Library
  in a process with jvm.dll loaded. Seen on 2026-12-17: an app image under a path near 260 characters fails exactly so.
- M1 (2026-12-17): the record is a log of changes compacted to the newest change of each field (entity, id, field,
  value, HLC, device, local sequence number). Merging keeps the change with the newest HLC; the device id breaks ties.
  A deletion is a `deleted` field, so an edit never brings an item back and a restore brings back every field.
  Each external id is its own field (`ext.steam`, `ext.isbn`), so two catalogues never overwrite each other.
- The JSON export holds items as the apps show them, not the log; importing writes only the fields that differ,
  so importing the same file twice changes nothing, and items not in the file are kept.

Library: app.cash.sqldelight:runtime:2.4.1 | The record lives in `:core`, shared with the PC app on the JVM, where SQLiteOpenHelper does not exist; SQLDelight gives one schema, one set of checked queries and versioned migrations on both (PLAN.md M1).
Library: app.cash.sqldelight:android-driver:2.4.1 | The Android side of the shared schema; it runs on the platform SQLiteOpenHelper.
Library: org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0 | The JSON export is read and written in `:core` on both Android and the JVM, where android.util.JsonReader does not exist; serialization is generated at compile time, without reflection. 1.11.0 is the newest release built for Kotlin 2.3/2.4.0; 1.12 and later raise kotlin-stdlib to 2.4.10.
Library: com.google.zxing:core:3.5.4 | Pairing with the PC scans a QR code (SPEC.md section 2) and Android has no QR decoder. The camera is the platform's Camera2; zxing decodes its frames, and R8 keeps only the QR reader. Google's code scanner (Play services) was tried first: it added 358 KB and put the APK over the skill's size limit.
- 2026-12-17, the owner: manga, comics and anime are kinds of their own (Manga and Comic read like books, Anime is
  watched like a show). Progress: chapters or volumes, issues or volumes, episodes. SPEC.md and PLAN.md M6 name
  AniList (no key) and Comic Vine (owner's key) as their search sources.
- M2 (2026-12-17): the kit's FamilyChip is never let go by a second tap, so each filter row starts with a chip that
  lets everything through ("All kinds", "Any status"). The Year row has none: one year is always shown.
- Kit addition: `FamilyDatePickerDialog` (in `:family` and the skill's family kit, with a line in FAMILY-STYLE), for
  the started day and each finish. It goes upstream to `DKurocl/pixel-apk` only with the owner's word.
- A message that comes with leaving a page (the Undo after a delete) is posted once the tab page is back: the page's
  own message host is leaving the composition and would take the message with it.
- The first read of the record starts in a LaunchedEffect: launched while the screen was still being composed, it
  never ran under Robolectric, and the app stayed on its loading rows.
- Under Robolectric a text field in a dialog never goes idle on a screen wider than 320 dp (a bare Material
  AlertDialog with an OutlinedTextField: 320 dp passes at any height; 360, 400 and 448 dp hang). The gallery renders
  those two dialogs, and the flow and persistence tests run, 320 dp wide.
- 2026-12-18, the owner: the Library looked bare ("not a rival to Steam, RAWG or Playnite"). Covers lead every
  screen: shelves on Home (Now, Recently finished, Up next) and Year, a cover grid in Library (a list on request),
  a cover header on the item page. The keyless catalogues moved forward from M6 so Add finds the title, year,
  creator, length and cover: Steam store search and appdetails, Open Library search, AniList GraphQL. Comic, Film
  and Show are added by hand until the owner's Comic Vine and TMDB keys (M6).
- A search sends only the typed words; the client sends `User-Agent: Library/1 (personal app)`, https only, and
  refuses answers above 8 MB. The clients are tested against responses recorded on 2026-12-18 (`core/src/commonTest/.../Recorded.kt`).
- A cover is stored once, by the SHA-256 of its downscaled JPEG (at most 600 px wide), in the app's files; the record
  keeps only the hash, so covers can travel between devices by hash later. Search result pictures stay in memory.
- An item keeps a `length` (pages, episodes, chapters...), so progress reads "Page 120 of 272" with a flat bar.
- Kit addition: `Covers.kt` (CoverArt, CoverCard, FlatProgress, Shelf, ShelfTitle, CoverGrid, CoverHeader, bleed),
  in `:family`, the skill's family kit and FAMILY-STYLE. It goes upstream only with the owner's word.
- The gallery's covers are drawn by the tests (a gradient, two discs, the title): made up, not the works' real art.
- M3 (2026-12-18): the kit is shared by source, not made a Kotlin Multiplatform module. On Android, Compose
  Multiplatform 1.13.0 maps to androidx Compose UI 1.13.0 and Material 3 1.5.0, which would lift the phone above the
  skill's pins (BOM 2026.09.00: UI 1.12.1; Material 3 1.5.0-rc01). So `family/src/main` is built twice: by `:family` for
  the phone with `src/android`, and by `:family-desktop` (family/desktop) with Compose Multiplatform for the PC. The
  phone's kit tests (118) pass unchanged. The Android-only parts moved to `src/android` byte for byte; the shared drawing
  of MorphSymbol and MotionSymbol now goes through Compose's DrawScope instead of the native canvas.
- The Library screens are shared the same way: `apps/library/src/shared` is built by the phone app and by `:desktop`,
  with each side's picture decoding (`Pictures.kt`: Android's BitmapFactory, Skia on the PC). The test record and the
  gallery's screen list are shared too (`src/sharedTest`), so every phone screen is in the PC gallery.
- A window 840 dp or wider shows the rail and two panes (kit addition `FamilyNavRail`, and `FamilyBack` made public);
  the PC opens 1180 x 760 dp. The PC keeps its record and covers in `%APPDATA%\PC`, closes to the tray, and quits from
  the tray's menu. Its colours grow from Windows' accent with `com.materialkolor:material-color-utilities` 5.0.0 (a
  Kotlin port of Google's library, built for Kotlin 2.4.0; PC only).
- The MSI carries `java.sql` as well (from `suggestRuntimeModules`): without it the PC could not open its record.
- 2026-12-18, the owner: Books and TV stay separate apps joined to Library by an event log and Continue intents
  (SPEC.md, "Books and TV"; PLAN.md M6).
- M4 (2026-12-19): the phone is always the client and the PC the host, because the PC is the one that stays on and
  can listen. So the "PC timer" of SPEC.md is the phone's own 15-minute JobScheduler job on an unmetered network (the
  skill names JobScheduler for background work, not WorkManager); the phone also syncs on resume and four seconds after
  the last edit. The PC serves only while a phone is paired or its pairing page is open, so Windows asks to allow it
  through the firewall at the first pairing and never on a PC that does not pair.
- Pairing: the PC's QR code carries its addresses, port, device id, certificate fingerprint and a one-time secret that
  expires in ten minutes. The phone pins that certificate (SHA-256 of the whole certificate); the PC gives the phone a
  random key and keeps only its hash in `%APPDATA%\PC\peers.json`. The certificate is EC P-256, self-signed and
  written by the app itself (no library), kept in `pc.p12`. The server refuses addresses outside the local network.
- Discovery: the PC names itself `Library-<first 8 of its id>` over mDNS with `org.jmdns:jmdns` 3.6.5 (PC only); the
  phone looks for it with the platform's NsdManager only when the stored address no longer answers.
- Android 17 asks before an app reaches the home network (ACCESS_LOCAL_NETWORK, enforced when targeting 37); the
  phone asks at pairing. The camera permission is asked when the scanner opens; the scanner is Camera2 and zxing.
- The JVM and Android share `core/src/javaMain` (HttpWeb, the pinned HTTPS client, cover files) through a source set
  group, instead of two identical copies.
- 2026-12-19, the owner: the Windows app is Library, not PC. PC is the owner's separate app for managing the
  computer, with its own spec. So the Windows app is renamed everywhere (window, tray, MSI `Library`, `Library.exe`,
  data in `%APPDATA%\Library`, package `ua.olex.library.windows`) and gets a new
  MSI upgrade code, leaving the old one unused. Nothing was released as PC, so no data is moved. The computer tools
  (display and sound modes, waking the PC from the phone, the session timer) left SPEC.md and PLAN.md for the PC app.
  Library on both devices still uses the PC icon until it has its own (M0).
- 2026-12-19, the owner: Library lives in DKurocl/library (made for it, empty until now); DKurocl/pc is the PC app
  (controlling the computer from the phone). Only the phone is released (`library-v`, Obtainium). Library for Windows
  is not released: CI still builds, tests and installs its MSI on a runner, and the agent installs it on the owner's
  PC by hand.
