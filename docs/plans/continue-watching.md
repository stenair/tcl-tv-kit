# Continue watching and For you: build plan

Status: **built and in use (2026-12-01).** How to install and use it: [docs/10](../10-continue-watching.md). Layout
agreed with the owner: **scroll-down page + glance on the tile + filter rail**. Every TV step was asked first, and
each stage ended with a working TV and a tested undo.

## What changed from the plan while building it

- **App marks:**
  - Badges on the artwork looked busy over the apps' own banners, and the apps' launcher icons differ wildly (Netflix's
    is its wordmark on white). The cards now keep clean artwork, with a small drawn mark (Netflix's N, Stremio's
    diamond, "prime", "7+"…) leading the line under the title.
  - Trimming Netflix's printed N out of its artwork was tried and dropped: it cropped images off-centre.
- **Home hint:** "⌄ CONTINUE WATCHING ⌄" on one line, in the header date's style, shown only while focus is on the
  bottom row. An always-on line with font arrows looked cheap, and two lines didn't fit under a focused tile's name.
- **Glance:** only the four favourites have the title area under which it sits. Bottom-row apps (Prime Video) get
  "Resume" in their tile menu instead.
- **Page 2's D-pad** is handled by the page itself:
  - Android's own focus search, moving up into a row, picked that row's last visible card. Up/Down now go to the
    nearest card above or below.
  - Rows keep their scroll position.
  - Back goes to the start first.
- **The Stremio clock** only re-dates the apps it read, so a Resume for one app can't reset Stremio's dates.
- **Measured** (stage 2): see docs/10's Cost section.

## What the owner sees

- **Home is unchanged**, apart from one quiet line at the bottom: `⌄ Continue watching · For you`.
- **Glance on the tile:** resting on an app that has something in progress shows its newest item under the
  app's name, for example `Show title · S1 · E3 · 23 min left`, with a thin progress bar. The tile menu
  (Menu key, or hold OK) gets `Resume <title>` as its first item. OK on the tile still just opens the app.
- **Down from the bottom row opens page 2.** It slides up and focus lands on the first Continue card.
  - **Left:** a slim rail of app badges (All, then each app that has something to show).
  - **Right:** a Continue row (newest first, with progress and time left) and For you rows below it. The focused
    card's artwork shows behind the title line.
  - **OK** resumes or opens the item in its app. **Up** from the top row, or **Back**, returns to Home.
- **The rail:** Left from the first card opens it, with names. Moving up and down filters straight away, with no
  OK. Right goes back to the cards. Back closes the rail, and Back again goes Home.
  - **All:** Continue across every app, then the first list of each app (YouTube's Recommended first).
  - **One app:** its Continue row (if any), all of its lists, then an `Open <app>` card.
  - Apps with nothing to show are left out of the rail.

## What each app gives (measured on this TV, 2026-12-01)

Measured with a temporary read-only test app (see CleanYourTV `docs/watch-next.md` for the method).

| App | Continue | For you lists |
|---|---|---|
| Netflix | Yes, with progress (4 items) | None: Netflix only publishes them alongside Google TV's own home |
| YouTube | None (doesn't publish it) | Recommended for you (default), Subscriptions, Trending, YouTube Music, Free movies (7 each) |
| Prime Video | Yes, with progress (5) | "Prime Video" (31) |
| Stremio | Yes, from its own "Continue Watching" list (19, with progress, **no dates**) | "Library - Series" |
| 7plus | Supported; only old items (not used lately) | "7plus: Featured Shows" (24) |
| 10 | Supported; only old items | None |
| 9Now | None (no code for it) | List exists but stays empty: only the system's own home can switch it on |
| TiviMate | None | None |

Also installed and publishing, but not on Home: ABC iview, SBS On Demand, Crunchyroll (off by default).
The TCL browser publishes promotions into Continue: always excluded.

## Architecture

### 1. A new app: "Continue" (`local.tvcontinue`), in `tcl-tv-kit/continue/`

- **Build and key:** the same build set-up and PC signing key as TV Buttons.
- **Permissions:**
  - `android.permission.READ_TV_LISTINGS`, granted once with `pm grant`.
  - `INTERNET`, used for posters only.
  - A signature-level permission that protects its data provider (only apps signed with the same key, i.e. our
    launcher, can read it).
- **Data:**
  - Reads Watch Next and preview programs from the TV provider, naming its columns and passing no selection (the
    provider rejects one).
  - Turns the rows into one list per app, following the rules below.
- **Page 2:** its own activity (`BrowseActivity`) with plain RecyclerViews and no Leanback library, to stay small
  and fast.
- **Posters:**
  - Downloads only the `https` poster addresses the apps themselves published.
  - Scales them down (cards up to 480 px wide, backdrop up to 1280 px) into a memory cache and a disk cache of
    40 MB at most, oldest dropped first.
  - Offline, a card shows the app's colour and the title instead.
- **Provider for the launcher:** `content://local.tvcontinue/continue` gives the newest Continue items per app
  (app, title, season and episode, position, duration, last watched, link) to the launcher's glance line.
- **No background work:** no service and no polling. It reads when page 2 opens or the launcher asks, and
  listens for changes only while its process is alive.

### 2. Launcher hooks (personal build on CleanYourTV branch `local/tcl-75c755`)

- **Down from the bottom row** starts `BrowseActivity` with a slide-up transition. If the Continue app isn't
  installed, Down does nothing, as today.
- **The bottom hint line:** a theme key, hidden when the app is missing.
- **Glance line:**
  - Reuses the hero's existing secondary line (`heroMeta`, today the "Last opened" line) plus a thin progress bar.
  - Asks the provider when Home resumes. That also starts the Continue app's process early, so page 2 opens warm.
- **Tile menu:** `Resume <title>` added as the first item when the app has one.
- **Guarded** like the module cards feature (`CardFeature`): the first failure switches the feature off for that
  session, so Home keeps working exactly as today.
- **Theme keys:** `continue_page`, `continue_glance`. Either can be turned off without a rebuild.
- **versionCode stays 12** (3.3), so the undo is `pm install -r` of the kit's
  `apks/cleanyourtv-launcher-3.3-tcl-c755.apk`. It's the same key, and that APK matches the TV's launcher today.

**Why a separate app:**
- Home stays offline and almost unchanged.
- A crash on page 2 can't take Home down.
- Undoing it is one uninstall.
- The launcher's APK size limit isn't affected.
- The shared key keeps the provider private to our launcher.

## Rules for what shows

- **Which entries count:**
  - Continue = Watch Next "continue" entries.
  - "Next episode" entries (no progress yet) show as `Next: S1 · E4`.
  - "New" and "watchlist" entries go to the app's For you view, never to Continue.
- **Hidden entries:**
  - 95% watched or more.
  - Last watched more than 60 days ago. 7plus and 10 reappear as soon as they're used again.
  - No duration, or under 3 minutes (Stremio publishes a few trailers like that).
- **One card per show:** the newest entry wins.
- **Order:** newest first across apps.
  - Stremio has no dates, so the app records when each of its entries first appears or its progress changes, and
    sorts by that.
  - All shows up to 12 Continue cards; an app's own view shows all of them.
- **Links:**
  - Each link is pinned to its own app. Netflix's are web links, and unpinned they bring up Android's
    "Open with" chooser (seen in the test).
  - Prime Video may open at its profile picker when it wasn't already running.
- **Removing a card:** hold OK on it and pick `Remove`. It's hidden locally, because the entries belong to the
  apps.
- **Netflix with several profiles:** untested (the owner skipped the test). Start with what Netflix publishes.
  Option for later: keep items Netflix drops for a few weeks.

## Stages

Each stage: ask first, make the change, check it, and log it in `CleanYourTV/work/tcl-75c755/CHANGES.md` with its
undo.

0. **Before anything (read-only):** record versions. The launcher APK in the kit already matches the TV
   (sha256 starts `2d24fd20`).
1. **Build the Continue app.** Unit tests for the rules above (filtering, ordering, Stremio dates, link pinning).
   Install it on the TV as a new app, grant `READ_TV_LISTINGS`, and open page 2 from the PC with `am start`.
   The owner tries it with the remote. Undo: `pm uninstall local.tvcontinue`.
2. **Measure:** page 2 open time (cold and warm), memory, poster cache size, network use (only while page 2 is
   open) and idle CPU (should be zero).
3. **Launcher hooks.** Build with versionCode 12 and install over launcher 3.3. The owner tests Down, the
   glance line and Resume; then reboot and check again. Undo: `pm install -r` the kit's launcher APK.
4. **Polish** from the owner's feedback: card sizes, the hint line, colours, the age limit.
5. **Kit and docs:**
   - `docs/10-continue-watching.md`.
   - README versions table, `apks/` plus `SHA256SUMS.txt`.
   - The launcher change as `cleanyourtv/patches/0003-…`.
   - Commit and push only when the owner asks. No IPs, titles or screenshots of their viewing in the public repo.

## Risks and how they're handled

- **Apps change what they publish:** an app update can stop it. The page simply shows less: rows vanish, nothing
  breaks.
- **Home:** the launcher is the only Home-touching step. It's guarded, the theme keys can turn it off, and the
  undo is one reinstall of a known-good APK.
- **A firmware update** could drop the `READ_TV_LISTINGS` grant. The page then shows an empty state that names the
  fix, and the after-update checklist in `docs/08` gets the re-grant command.
- **Network:** poster downloads go to the apps' own image servers, the same ones the apps use. Nothing else goes
  online, and the launcher itself stays offline.
- **Page 2 opening slowly:** a cold app start. The glance query warms the process on every Home resume.

## Open decisions (defaults in brackets)

1. App name and package [`Continue`, `local.tvcontinue`].
2. Age limit for Continue items [60 days].
3. A thin progress bar on app tiles too, besides the glance line [off].
4. Apps that are installed but not on Home (ABC iview, SBS, Crunchyroll) [left out].
5. "Next episode" cards with no progress yet [shown].
