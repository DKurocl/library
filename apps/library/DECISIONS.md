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
