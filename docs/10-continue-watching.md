# 10. Continue watching and For you (optional)

A second page of Home, built from what your streaming apps already share with the TV: what you're partway through
in each app, with how far in you are, plus each app's own recommendation lists. It's optional and separate: a small
app of ours, **Continue** (`local.tvcontinue`), plus three small hooks in the launcher that are off until the theme
turns them on.

## What you get

- **Home looks the same.** On the bottom row, a quiet "⌄ CONTINUE WATCHING ⌄" fades in under the tiles. It's hidden
  everywhere else.
- **Down from the bottom row opens page 2.**
  - **Continue watching:** newest first across your apps, with progress and time left. A small app mark leads each
    card's line ("N S1 · E3 · 25 min left").
  - **For you:** below that, each app's own lists (YouTube's Recommended for you, Prime Video's picks, 7plus' featured
    shows…).
  - **The top of the page** shows the focused title, its episode and description, and its artwork.
- **A slim rail on the left** filters the page by app: Left from a row's first card opens it, Up and Down filter
  straight away, and Right goes back.
- **On Home, under a favourite's name:** that app's newest show with a progress bar, e.g. "Show title · S1 · E3 ·
  25 min left". Apps with nothing in progress keep "Last opened …".
- **Tile menu** (hold OK, or Menu): "Resume <title>" at the top, for any app with something in progress.
- **OK on a card** opens that exact episode in its own app.

## What each app shares

This depends on the app, not on us. Measured on our TV (December 2026); your apps may differ:

| App | Continue watching | For you lists |
|---|---|---|
| Netflix | Yes, with progress (a handful of titles) | None. Netflix only publishes them while Google TV's own home is present |
| Prime Video | Yes, with progress | "Prime Video" |
| Stremio | Yes, from its own "Continue Watching" list (with progress, but no dates; Continue dates them itself) | "Library - Series" |
| YouTube | None: YouTube doesn't publish it, and its online service hasn't shared watch history since 2016 | Recommended for you, Subscriptions, Trending, YouTube Music, Free movies |
| 7plus, 10 | Supported; shows once you've watched something in the last 60 days | 7plus: "Featured Shows" |
| 9Now | None (the app has no code for it) | Its list stays empty: only the system's own home can switch it on, and a sideloaded launcher can't |
| TiviMate | None | None |

- **Several Netflix profiles:** Netflix decides what it publishes. Expect the profile used last.
- **Prime Video** may open at its profile picker if it wasn't already running.

## How it works

- **The Continue app:**
  - Holds `READ_TV_LISTINGS` (granted once from the PC), which lets an app read the rows other apps publish to the
    TV ("Watch Next" and their own lists).
  - It shows page 2, and downloads only the artwork addresses the apps themselves published, scaled down and kept
    in a 40 MB cache.
  - It has no background service and does no polling.
- **The launcher stays offline.** Patch 0003 lets it ask Continue's signature-protected provider for a few lines of
  text when Home comes back; only apps signed with the same key may read that provider.
- **Failure-safe:** if anything fails, the launcher switches the link off for that session and Home works as
  before.
- **Source:** [`continue/`](../continue/); the design and its decisions: [`plans/continue-watching.md`](plans/continue-watching.md).

## Install

Needs the launcher from `apks/` (it includes patch 0003) and the TV free for a minute (Home restarts when you push
the theme).

### Install the Continue app

Start here whether you're setting up the kit for the first time or adding Continue to an existing setup.

```powershell
# from CleanYourTV, with $env:TV_HOST set
tools\venv\Scripts\python.exe -I tools\b64push.py ..\tcl-tv-kit\apks\continue-1.0.apk /data/local/tmp/tvcontinue.apk
tools\venv\Scripts\python.exe -I tools\tv.py "pm install /data/local/tmp/tvcontinue.apk; rm /data/local/tmp/tvcontinue.apk"
tools\venv\Scripts\python.exe -I tools\tv.py "pm grant local.tvcontinue android.permission.READ_TV_LISTINGS"
# look at it before hooking it up (Back returns):
tools\venv\Scripts\python.exe -I tools\tv.py "am start -n local.tvcontinue/.BrowseActivity"
```

### Install or update the launcher

The launcher gets permission to read from Continue only when the launcher is installed or updated **after**
Continue is already on the TV. Having patch 0003 is necessary, but it doesn't grant that permission on its own.

- **Fresh setup:** after installing Continue above, install the launcher in [Step 4](04-launcher-and-theme.md#install-it-as-an-app-first-google-tv-stays-home).
  Then continue the main guide. You don't need to reinstall the launcher in Step 10.
- **Launcher already installed before Continue:** update it to the supplied APK, or reinstall that same APK if it
  already includes patch 0003. If Google TV is still Home, repeat the install in
  [Step 4](04-launcher-and-theme.md#install-it-as-an-app-first-google-tv-stays-home) so Google TV stays Home.
  If CleanYourTV is already Home, copy `apks\cleanyourtv-launcher-3.3-tcl-c755.apk` to
  `launcher\app\build\outputs\apk\release\app-release.apk`, then with `$env:SKIP_BUILD = '1'` run
  `launcher\build-and-install.ps1 -TvHost $env:TV_HOST`. Home already belongs to the launcher, so nothing is
  disabled.

### Enable Continue in the theme

Make sure `theme\config.json` has `"continue_page": true` and `"continue_glance": true`, then push it:
`tools\theme.ps1 -TvHost $env:TV_HOST ..\tcl-tv-kit\theme`. Home restarts.

**Check:**
- The launcher's Continue permission shows `granted=true` (see [Troubleshooting](#troubleshooting)).
- **Down on the bottom row** opens page 2, and Back returns.
- **Under Netflix's name** (if you're watching something there) is a progress bar.
- **Hold OK on a tile with something in progress:** its menu starts with "Resume …".

Log it all in `work\my-tv\CHANGES.md`.

## On the remote

| Where | Button | Does |
|---|---|---|
| Home, bottom row | Down | opens page 2 |
| Home, any tile | hold OK / Menu | the tile menu, with "Resume <title>" first when there is one |
| Page 2 | Up / Down | the card directly above or below |
| Page 2 | Left on a row's first card | opens the rail; Up/Down filter; Right, OK or Back return to your row |
| Page 2 | Right on a row's last card | stays (never jumps rows) |
| Page 2 | OK | opens the episode in its app |
| Page 2 | hold OK / Menu on a Continue card | "Remove from Continue watching" (hidden here only; the app still has it) |
| Page 2 | Up on the top row | back to Home |
| Page 2 | Back | to the start (top row, first card); Back again, Home |

## Turn it off, or undo it

- **Quick off:** set both theme keys to `false` and push the theme. Home is exactly as before, and Continue stays
  installed but nothing opens it.
- **Remove:** `tv.py "pm uninstall local.tvcontinue"` (its artwork cache and hidden list go with it). The launcher's
  hooks stay asleep without it.
- **Launcher without patch 0003:** reinstall the earlier APK, from git history (commit `18eb118`,
  `apks/cleanyourtv-launcher-3.3-tcl-c755.apk`), the same way. It's the same versionCode and key, so `pm install -r` works.

## After a firmware update

- **Permission:** open page 2. If it says it can't read what your apps share, grant `READ_TV_LISTINGS` again
  (command above).
- **Apps:** an app update can change what that app publishes. The page then simply shows less; nothing breaks.

## Cost

Measured on the 75C755:

| Measure | Result |
|---|---|
| Open page 2 | 0.16–0.18 s when the app is still in memory, 0.3–0.4 s from stopped (about 0.9 s the very first time) |
| Memory while open | about 53 MB |
| After closing | it lets go of its artwork, and Android reclaims the rest when it needs memory |
| CPU when closed | none |
| Background jobs, alarms or services | none |
| Network | artwork only, mostly on first views (about 15 MB over an afternoon of testing every view) |

## Troubleshooting

- **Down does nothing on the bottom row:**
  - Continue isn't installed, or the theme keys are off.
  - The launcher predates patch 0003, or was installed before Continue (update it again).
- **No progress line under Netflix:** Netflix has nothing in progress right now, or the launcher can't read the
  provider. Check `dumpsys package com.gathin.tvhome | grep local.tvcontinue.permission.READ` (should be
  `granted=true`).
- **A grey card:** its artwork didn't download (offline, or the app's image server refused it). YouTube's
  high-resolution thumbnails don't exist for every video, so Continue falls back to the standard one.
- **9Now and Netflix lists are missing:** expected, see the table above.
