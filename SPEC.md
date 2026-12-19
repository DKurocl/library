# Library: what to build

One record of what the owner has finished: games completed; books, manga and comics read; films, shows and anime
watched.
The same record lives on the Pixel and on the Windows PC and keeps itself in step, with no cloud and
no account. On Windows the same app is also the game library and launcher: every installed game from every store
and every games folder in one library, started from one place, with time played counted, and a few game tools that are
better than what Steam offers.

One app on two devices, one repository:

| App | Device | What it is |
|---|---|---|
| **Library** | Pixel 10 Pro XL, newest Android | The record: add, mark, rate, find, see the year. Pairs with Library for Windows. |
| **Library for Windows** | Windows 11 x64 | The same record, plus the game library, the launcher and the game tools. |

**PC**, the owner's app for controlling the computer from the phone, is a separate app in its own repository
(DKurocl/pc). It is not part of this repository (DKurocl/library) or this plan (2026-12-19, at the owner's word). In this spec "the PC" means the computer.

App UI is English. Both apps follow `docs/FAMILY-STYLE.md` and are built from the `:family` kit.

## 1. The record

### Items

| Kind | Statuses (words shown) | Progress | From |
|---|---|---|---|
| Game | Want to play, Playing, Completed, Dropped | hours played | Library for Windows (stores and games folders), Steam store search, manual |
| Book | Want to read, Reading, Read, Dropped | page or percent | Open Library search, ISBN, Books app, manual |
| Manga | Want to read, Reading, Read, Dropped | chapters or volumes | AniList search (no key), manual |
| Comic | Want to read, Reading, Read, Dropped | issues or volumes | Comic Vine search (owner's key), manual |
| Film | Want to watch, Watched | none | TMDB search (owner's key), TV app, manual |
| Show | Want to watch, Watching, Watched, Dropped | episodes | TMDB search (owner's key), TV app, manual |
| Anime | Want to watch, Watching, Watched, Dropped | episodes | AniList search (no key), TV app, manual |

Every item: title, kind, year, creator (studio, author, director), cover, status, rating (one to five
stars, optional), notes, and **finishes**: each completion, reading or viewing is a dated entry, so
a replay or a re-read counts again. Started and finished dates are editable. External ids (Steam app,
Epic, GOG, ISBN, TMDB, AniList, Comic Vine, a TV or Books entry) are kept to avoid duplicates and to refresh covers.

### Screens (both apps)

- **Home**: Now (Playing, Reading, Watching), Recently finished, and this year's count per kind.
- **Library**: every item in one list or grid, one search pill, filter chips for kind and status
  (they may scroll), sort by recent, title, rating, time played.
- **Item page**: cover, status as a row that opens its own choice page, rating, finishes, notes,
  progress; for a game on Windows: Play, time played, last played, store, folder.
- **Add**: one search pill over the metadata sources for the chosen kind, then a result page to
  confirm; manual entry when nothing matches. On the phone, a book's ISBN barcode can be scanned.
- **Year**: what was finished each year, per kind, with totals and time played.
- **Settings**: paired devices, metadata keys, imports, export (JSON and CSV).

### Imports

- **TV and Books on the phone** (owner apps, same signing key): see "Books and TV" below.
- **Steam on Windows**: installed and owned games with Steam's own time played, read from the local
  Steam files; owned but not installed games need the owner's Steam Web API key (optional).
- **Export and import** of the whole record as JSON, so nothing is locked in.

### Books and TV (decided 2026-12-18)

Library is the front and the record of everything; Books (the EPUB reader) and TV (the video player) are engines,
the way a game is to a launcher. They stay separate apps: their readers, players and network sources would break
Library's size and speed budgets, a crash in a player must never touch the record, and the PC can hold the record but
not the engines. Each app works alone; with both installed they behave as one.

- **One owner per field.** Books and TV own the file, the exact place (Readium locator, playback position), bookmarks
  and subtitles; these never leave the phone. Library owns status, rating, finishes, notes, metadata, covers and
  catalogue ids; these sync with the PC. Coarse progress (page or percent, episodes watched) is sent by the engine
  and kept by Library.
- **Engine to Library: an event log.** Each engine keeps an append-only log (opened, progress, reached the end or
  the last episode, file removed), exposed by a content provider guarded by a signature permission. Library reads
  it from the last sequence number it saw, on start and when the engine notifies a change, and again before each
  PC sync. Nothing is lost while Library is not installed; reading twice changes nothing. Progress is logged on
  pause or close, not continuously.
- **Library to engine: Continue.** On Home's Now shelf and on the item page, Continue opens the book at its place
  or the show at its next episode, by an explicit intent with the engine's id. Without the engine, there is no
  Continue. Library for Windows shows the record only.
- **Matching.** An engine's id is an external id: `books:<sha256 of the file>` (Books already names a book so),
  `tv:<source and path, or Jellyfin id>`. The first time, Library reads the EPUB's ISBN, title and author, or
  parses the video's file name, searches the catalogues and asks once ("Is this Piranesi, Susanna Clarke, 2020?").
  After that it is automatic. Only Library matches; it holds the catalogues and keys.
- **Statuses, as for games.** Opening for the first time sets Reading or Watching (setting, on by default). The end
  of the text, or the last episode, sets Read or Watched with today's finish and a message with Undo. An episode
  counts as watched at about 90 %. A later finish counts as another one only if the last was more than a day
  before. Removing a file in an engine keeps the record and hides Continue. Dropped is never set automatically.
- **Covers.** Books sends the EPUB's cover bytes; Library keeps them by hash like any other cover.
- **The contract** (provider authorities, columns, schema version, intent actions) is a small shared part kept in
  the pixel-apk skill like the family kit, with contract tests in each app. Library reads both older and newer
  schema versions.
- Torrent needs nothing of its own: its files land in TV's folders. Music is not part of this spec.

## 2. Sync without a cloud

- Devices pair once on the home network: the PC shows a QR code with its address, port, a one-time
  pairing secret and its certificate fingerprint; the phone scans it. Either side can unpair.
- Discovery: mDNS (`_library._tcp`). Transport: HTTPS on the local network with the pinned
  self-signed certificate; each request carries the device key agreed at pairing.
- The record is a log of changes: item, field, value, hybrid logical clock, device. Merging keeps the
  newest value per field; a deletion is a tombstone; covers travel by content hash.
- When: on start and resume, a few seconds after a change, and every 15 minutes while Library runs on the PC.
  The phone syncs only on Wi-Fi through JobScheduler (the skill's choice for background work). Both work fully offline; nothing is lost when
  they meet again. Settings show the last sync time and each device.
- Away from home there is no sync. (A relay through the owner's own server is a later option, not
  part of this spec.)

## 3. Windows: the game library and launcher

Decided 2026-12-19 by the owner: Library for Windows is a launcher of its own that replaces Playnite, not a mod of
the Steam client. Add to Steam stays a small tool (section 4).

- **Finds installed games**: Steam (`libraryfolders.vdf`, `appmanifest_*.acf`, time played from
  `localconfig.vdf`), Epic Games (launcher manifests), GOG Galaxy (registry), Riot Client (its installs file and
  product settings), EA app, Ubisoft Connect, Battle.net, Xbox and Microsoft Store, plus any `.exe` or shortcut
  added by hand. A scan runs at start and on Find games now. A new game is added to the record (matched to an
  item already there by store id, then by title); a game that leaves the PC stays in the record, only its Play goes.
- **Starts them** through the store's own link (for example `steam://rungameid/<id>`) or the exe, and
  counts time played from the game's processes (those running from its install folder). Sessions are
  kept, so time played per day, per game and per year is shown.
- **Library view**: the app opens on it: a grid of covers across the whole window (Steam's public artwork, or
  SteamGridDB with the owner's key), and a list; filters for installed, store, status; sort by last played, title,
  time played. Opening a game replaces the covers with its page across the window; Back returns (decided 2026-12-19
  by the owner, as Steam's library works).
- **Game page**: a banner of the game's wide art (the store's, or its cover blurred) with cover and title; Play with
  time played, last played and the store beside it; the tools as tiles; this PC (folder, program, sessions, store
  page, uninstall, which opens the store's own uninstaller); and status, rating, finishes and details (shared with
  the phone) in a column on the right.
- Starting a game the first time sets it to Playing (setting, on by default). Completed is set by hand.
- Runs from the tray: recent games one click away; closes to the tray; starts with Windows (setting).

## 4. Windows: game tools

Each tool is finished or not shipped. Asked by the owner on 2026-12-19, and built first:

- **Upscalers**: the DLSS (Super Resolution, Frame Generation, Ray Reconstruction), FSR 3.1 and XeSS DLLs in a game
  are listed with their versions and can be changed to any version in the DLSS Swapper manifest (a public list on
  GitHub, read again every 6 hours). Each DLL is downloaded once, and used only when its MD5 matches the list and
  Windows says NVIDIA, AMD or Intel signed it. The game's own DLL is kept beside it and can be put back. One page
  updates every game at once; games with anti-cheat (Easy Anti-Cheat, BattlEye, Vanguard, FACEIT) are left alone
  there and warned about on their own page. "DLSS 5" is the newest version in the list (310.9.16 on 2026-12-19).
- **Frame generation**: through OptiScaler (its newest GitHub release, read every 6 hours), installed beside the
  game's program under a free proxy name (dxgi, winmm, version, dbghelp, wininet or winhttp) without overwriting any
  game file, updated and removed in one click. It adds FSR frame generation on cards without DLSS Frame Generation
  (the owner's RTX 3070 Ti). DLSS Frame Generation itself is the upscaler swap above, for RTX 40 and 50 cards.
- **ReShade**: the newest version from reshade.me (read every 6 hours), taken from the setup's own archive,
  installed under the DLL the game's graphics API needs (read from the program, or chosen), with the standard
  shaders if wanted; updated and removed in one click. Vulkan is refused (it needs a layer for the whole PC).
- **Mods**: a mod from an archive (zip, 7z, rar) or a folder is kept apart, put into the game while it is on, in an
  order the owner sets (later wins), into a folder of the game the owner picks; a game file a mod replaces is kept
  and put back when the mod goes. Files two mods share are shown.

The rest of the first set is in the table below (save backups, screenshots, the Defender scan, Add to Steam). Save backups: for a game whose saves folder is known or set by hand, back up to a
chosen folder on demand and after each session, and restore one.

Tools for the computer itself (display and sound modes, waking the PC from the phone, timers) belong to the PC app,
not here. More game tools are added only after the owner chooses them.

### Game manager features (asked 2026-12-18)

The owner asked for what the F95zone Library app does (f95zone.to/library-app), so Library for Windows manages games from folders
and archives as well as from stores. Each line says where it lands. Games and their fields sync to the phone like
every other item; only files and launching stay on Windows.

| Feature | What Library for Windows does | Milestone |
|---|---|---|
| Games folders | Watches folders the owner chooses (with sub-folders, and folders to skip); each game in them is found on its own and asked about when unsure. New games appear on return to the app. | M5 |
| Add from an archive | A zip, 7z or rar dropped on the window, or picked, is unpacked to the chosen games folder and becomes a game. | M5 |
| Folders that move | A game whose folder moved or is missing is flagged with Fix; a folder renamed outside the app keeps its game; a game on a drive that is not plugged in waits for it; games not on this PC are listed apart (Not on this PC). | M5 |
| Launch options | Several start files per game, arguments, commands run before and after, environment variables, Locale Emulator, a custom command (a Java game, an HTML game in the browser). | M5 |
| Screenshots | F12 while a game runs saves a picture to the game's page. | M7 |
| Game fields | Version, engine, developer, tags (the source's and the owner's own), notes in Markdown, a display name of the owner's own. | M5 (fields), M6 (from the source) |
| Linked page | A game can be linked to its page at a source (an F95zone thread, an itch.io page, a Steam page): cover, developer, engine, tags and version come from it; the link can be changed when the match is wrong. | M6 |
| Update watch | For a linked game, the source is asked for the newest version every 20 minutes (adjustable, never more often); new versions are listed with the changelogs missed since last played, and a warning when old saves may not carry over. The same version written differently is not new; a quiet re-upload (same version, new files) is. Skip this version, or remind later. | M6 |
| Updates from Downloads | A newer archive of a game in Downloads (or a chosen folder) is offered; one click backs up the saves and puts it in place; old versions can be tidied to the Recycle Bin. The PC never downloads games itself. | M6 |
| Shelves | Shelves the owner fills, and smart shelves filled by rules (kind, status, tag, engine, rating, time played, developer, source status, with groups of rules); drag items onto shelves; select many with Undo. On both apps, for every kind. | M5 |
| Filters and groups | Update available, Playing, Waiting for update, Completed, Not on a shelf; group by year, engine, status, developer, shelf. | M5 |
| What should I play | Picks one game from Want to play (or never started), with Another and Play. | M5 |
| Mods | A mod from an archive or folder is added to a game and switched on or off without changing the game's own files (they are put back as they were). | M7 |
| Save backups | As in tool 2, plus a backup before each new version, a note per backup, the number kept chosen by the owner, and all of a game's backups exported as one zip. | M7 |
| Scan before first play | A new game or version is scanned with Microsoft Defender before it can start (setting, on by default). | M7 |
| Add to Steam | Games can be added to Steam as shortcuts with their covers, to start them from Steam or Big Picture. | M7 |
| Imports | Playnite, F95Checker and the F95zone Library app's export, with time played where they keep it; and the whole library moved to a new PC. | M6 |
| Privacy | A PIN or Windows Hello to open the app; blur covers (setting); Alt+Q hides the window at once; the window is left out of screen sharing and screenshots (setting); a log of every request the PC sent in the last 7 days. | M8 |
| Controller | A controller mode with large tiles; the whole app works with a controller. | M8 |

Not taken, and why: Discover lists, "members also play", forum alerts, messages and reviews (the forum's social
side; section 8); cheat and save editing tools (engine by engine, and they change files the owner did not make);
Wine, Proton, Linux and macOS (the PC is Windows 11); a built-in web game player (the browser opens them); themes
beyond light, dark and the Windows accent, and other languages (FAMILY-STYLE and English UI). Any of these comes back
only at the owner's word. How each source is read (a public page, a feed, or a key from the owner's own sign-in in
the browser) is decided in M6 against recorded responses, before any client is written.

## 5. Look

- Phone: the `:family` kit as in every owner app (top bar, rows, switches, chips, search pill, FAB
  for Add, ChoicePage, empty states, haptics, splash). Every screen is in `GalleryTest`.
- Windows: the same kit on Compose for Desktop: the same type, colours (Material You roles from a seed;
  Windows accent as the seed), shapes, motion and components, laid out for a window: a navigation
  rail instead of the bottom bar and one page at a time across the window. Light and dark
  follow Windows. Every Windows screen is in the desktop gallery test.
- Covers keep their own colours; nothing is recoloured from artwork.

## 6. Privacy and safety

- All data stays on the two devices. No analytics, no backend, no account.
- Metadata searches send only the searched words or id to the public source (Open Library, Steam
  store, TMDB, AniList, Comic Vine, SteamGridDB, IGDB). Keys are the owner's, stored encrypted (Android Keystore on the
  phone, Windows DPAPI on the PC) and excluded from backups.
- Library for Windows listens only on the local network, only for paired devices.

## 7. Delivery

- Library: signed with the owner key, released as `library-v<versionCode>` for Obtainium.
- Library for Windows: not released. CI builds and tests it (and installs the MSI on a Windows runner); the agent
  builds it and installs it on the owner's PC when the owner asks (decided 2026-12-19).
- CI on GitHub Actions builds and tests both apps on every push to main and publishes releases.

## 8. Not in this spec

The PC app (managing the computer), cloud sync, accounts, social features, achievements from stores, consoles other than through manual
entry, streaming services' watch history, a store or downloads of games.
