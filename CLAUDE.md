# Instructions for coding agents

1. Read [SPEC.md](SPEC.md) (what to build) and [PLAN.md](PLAN.md) (order and proof) in full before writing code.
2. Follow the owner's pixel-apk skill for pins, signing, CI and Obtainium delivery. Its canonical copy is in the
   repository `DKurocl/pixel-apk` under `.agents/skills/pixel-apk/`. Copy it into this repository at the same path in
   M0 and keep it in sync. Where the skill and SPEC.md disagree on build or delivery, the skill wins; on product and
   design, SPEC.md wins.
3. Look and motion follow `docs/FAMILY-STYLE.md` on the phone and on the PC. Build every screen from the `:family`
   kit; never write a second version of a part. If a part is missing, add it to the kit first (and tell the owner),
   then use it. Every screen goes into the gallery test; look at the gallery CI publishes before reporting done.
4. The owner's phone is a Pixel 10 Pro XL on the newest Android; the PC runs Windows 11 x64. This repository
   (DKurocl/library) builds Library for both. PC, the owner's app for controlling the computer from the phone, is a
   separate app in DKurocl/pc: do not build it here. Library for Windows is not released: build and install it on the
   owner's PC when asked.
5. Reply to the owner in Ukrainian. App UI is English. Never write U+2013 or U+2014 anywhere.
6. Commits are authored by the owner's identity configured in the environment; do not add other identities.
7. Never claim a check passed unless CI, an emulator or a device run shows it. Never fabricate goldens, baseline
   profiles, measurements or screenshots. Report what was not run.
8. Ship complete features only: no placeholders, no TODOs, no partial screens. If something in SPEC.md cannot be
   built, stop and say why instead of shipping a stub.

For Pixel APK tasks, read .agents/skills/pixel-apk/SKILL.md.

## Working mode (owner, 2026-12-19)

- Work on Omni (the Windows app; the phone app is Library) locally. Do not push, open PRs or wait for CI until the owner says it is ready; then push
  once. Install it on the owner's PC with a higher `OMNI_BUILD` each time.
- Run only the checks the change touches (desktop tests, the gallery screens it changes); the full gate before the push.
- Target only Windows 11 x64 on the owner's hardware (Ryzen 7 7800X3D, 32 GB, RTX 3070 Ti) and newer: no fallbacks for
  old Windows, old GPUs or old JDKs.
- Replies: short, no filler; think as much as needed.
- Omni is being rebuilt in Rust in `omni/` (README there: rules for modules, how to add one). `desktop/` (Kotlin) stays
  installed until its parts are carried over, then it goes.
