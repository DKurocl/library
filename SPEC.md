# Library and PC: what to build

One record of what the owner has finished: games completed; books, manga and comics read; films, shows and anime
watched.
The same record lives on the Pixel and on the Windows PC and keeps itself in step, with no cloud and
no account. On the PC the same app is also the game launcher: every installed game from every store
in one library, started from one place, with time played counted, and a few PC tools that are
better than what Steam offers.

Two apps, one repository:

| App | Device | What it is |
|---|---|---|
| **Library** | Pixel 10 Pro XL, newest Android | The record: add, mark, rate, find, see the year. Pairs with the PC. |
| **PC** | Windows 11 x64 | The same record, plus the launcher and the tools. |

App UI is English. Both apps follow `docs/FAMILY-STYLE.md` and are built from the `:family` kit.

## 1. The record

### Items

| Kind | Statuses (words shown) | Progress | From |
|---|---|---|---|
| Game | Want to play, Playing, Completed, Dropped | hours played | PC launcher, Steam store search, manual |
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
  progress; for a game on the PC: Play, time played, last played, store, folder.
- **Add**: one search pill over the metadata sources for the chosen kind, then a result page to
  confirm; manual entry when nothing matches. On the phone, a book's ISBN barcode can be scanned.
- **Year**: what was finished each year, per kind, with totals and time played.
- **Settings**: paired devices, metadata keys, imports, export (JSON and CSV).

### Imports

- **TV and Books on the phone** (owner apps, same signing key): their watched and finished items
  arrive through a content provider guarded by a signature permission, so no other app can read it.
- **Steam on the PC**: installed and owned games with Steam's own time played, read from the local
  Steam files; owned but not installed games need the owner's Steam Web API key (optional).
- **Export and import** of the whole record as JSON, so nothing is locked in.

## 2. Sync without a cloud

- Devices pair once on the home network: the PC shows a QR code with its address, port, a one-time
  pairing secret and its certificate fingerprint; the phone scans it. Either side can unpair.
- Discovery: mDNS (`_library._tcp`). Transport: HTTPS on the local network with the pinned
  self-signed certificate; each request carries the device key agreed at pairing.
- The record is a log of changes: item, field, value, hybrid logical clock, device. Merging keeps the
  newest value per field; a deletion is a tombstone; covers travel by content hash.
- When: on start and resume, a few seconds after a change, and every 15 minutes while the PC app runs.
  The phone syncs only on Wi-Fi through WorkManager. Both work fully offline; nothing is lost when
  they meet again. Settings show the last sync time and each device.
- Away from home there is no sync. (A relay through the owner's own server is a later option, not
  part of this spec.)

## 3. PC: the launcher

- **Finds installed games**: Steam (`libraryfolders.vdf`, `appmanifest_*.acf`), Epic Games
  (launcher manifests), GOG Galaxy (registry), EA app, Ubisoft Connect, Battle.net, Xbox and
  Microsoft Store, plus any `.exe` or shortcut added by hand. A rescan finds new and removed games.
- **Starts them** through the store's own link (for example `steam://rungameid/<id>`) or the exe, and
  counts time played from the game's processes (those running from its install folder). Sessions are
  kept, so time played per day, per game and per year is shown.
- **Library view**: a grid of covers (Steam's public artwork, or SteamGridDB with the owner's key),
  and a list; filters for installed, store, status; sort by last played, title, time played.
- **Game page**: Play, time played, last played, status and rating (shared with the phone),
  install folder, saves folder, store page, uninstall (opens the store's own uninstaller).
- Starting a game the first time sets it to Playing (setting, on by default). Completed is set by hand.
- Runs from the tray: recent games one click away; closes to the tray; starts with Windows (setting).

## 4. PC: tools

Each tool is finished or not shipped. The first set:

1. **Per-game display and sound**: a game can carry a screen mode (resolution, refresh rate, HDR on
   or off) and a sound output; the launcher applies it on start and restores the previous one on exit.
2. **Save backups**: for a game whose saves folder is known or set by hand, back up to a chosen folder
   on demand and after each session (last 10 kept), and restore one.
3. **From the phone**: wake the PC (Wake-on-LAN from the phone), see what is running and for how
   long, start a game on the PC from the phone's item page.
4. **Session timer**: today's play time in the tray tooltip and an optional reminder after a set time.

More tools are added only after the owner chooses them.

## 5. Look

- Phone: the `:family` kit as in every owner app (top bar, rows, switches, chips, search pill, FAB
  for Add, ChoicePage, empty states, haptics, splash). Every screen is in `GalleryTest`.
- PC: the same kit on Compose for Desktop: the same type, colours (Material You roles from a seed;
  Windows accent as the seed), shapes, motion and components, laid out for a window: a navigation
  rail instead of the bottom bar, two panes (list and item) when the window is wide. Light and dark
  follow Windows. Every PC screen is in the desktop gallery test.
- Covers keep their own colours; nothing is recoloured from artwork.

## 6. Privacy and safety

- All data stays on the two devices. No analytics, no backend, no account.
- Metadata searches send only the searched words or id to the public source (Open Library, Steam
  store, TMDB, AniList, Comic Vine, SteamGridDB, IGDB). Keys are the owner's, stored encrypted (Android Keystore on the
  phone, Windows DPAPI on the PC) and excluded from backups.
- The PC listens only on the local network, only for paired devices.

## 7. Delivery

- Library: signed with the owner key, released as `library-v<versionCode>` for Obtainium.
- PC: an MSI installer released as `pc-v<versionCode>`; the PC app checks this repository's releases
  and offers the update. The MSI is not code-signed (Windows SmartScreen asks once).
- CI on GitHub Actions builds and tests both apps on every push to main and publishes releases.

## 8. Not in this spec

Cloud sync, accounts, social features, achievements from stores, consoles other than through manual
entry, streaming services' watch history, a store or downloads of games.
