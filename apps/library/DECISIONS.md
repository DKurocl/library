# App decisions

- M0 (2026-12-17): Library shows its empty Home only; the record arrives in M1 and the screens in M2 (PLAN.md).
- The launcher icon is the PC icon (`assets/icons/pc/color.png`) until Library has its own, as PLAN.md M0 says.
- `:core` is Kotlin Multiplatform (JVM and Android through `com.android.kotlin.multiplatform.library`), so the
  record, merge and sync are one code base for both apps and are tested on both targets.
- PC: Compose Multiplatform 1.13.0 on Kotlin 2.4.0. The MSI installs per user (`%LOCALAPPDATA%\PC`), keeps one
  upgrade UUID for ever, and carries `java.instrument` and `jdk.unsupported` (from `suggestRuntimeModules`).
- PC smoke test: the jpackage launcher starts a second PC.exe that hosts the JVM; when the JVM fails, the launcher
  stays alive behind a "Failed to launch JVM" box. `scripts/smoke-pc.ps1` therefore checks for a window titled PC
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
