# TV Buttons

An Android TV app (package `local.tvbuttons`, 2.5, ~510 KB, plain Java plus Google's Media3 player) that gives remote
buttons a job on TCL Google TVs: open apps, switch inputs, open TCL's quick-settings bar, show a live camera picture,
open a small game over whatever is on. It **never intercepts a key**, so held volume keeps ramping and held arrows
keep scrolling. How to install and use it: [docs/06](../docs/06-remote-buttons.md) and
[docs/07](../docs/07-camera-overlay.md). This page is how it's built.

> [!NOTE]
> Written for, and tested on, a TCL 75C755 with firmware `tcl9618-user 14 UTT2.250416.001 AU02`. It depends on that
> firmware's behaviour: every key press logged by `WindowManager`, ADB on `127.0.0.1:5555` with USB debugging, TCL's
> `ShowWindowService`, and the log lines in the table below. On another model or after a firmware update, check
> those with `tools/record_keys.py` and the commands in [docs/01](../docs/01-before-you-start.md#check-your-tv-against-ours).

## How it works

| Part | File | What it does |
|---|---|---|
| Service | `ButtonService.java` | An accessibility service with **no key filtering** (capabilities 0, `res/xml/button_service.xml`). Android binds it at boot; it starts the log reader, acts on mapped buttons, owns the camera overlay and the Back guard |
| ADB client | `AdbClient.java` | A minimal ADB protocol client to the TV's own port `127.0.0.1:5555` (CNXN, RSA AUTH with its own key stored in app files, `shell:` streams). Approved once on the TV ("Always allow") |
| Mappings | `Mappings.java` | The button → target map: built in (`res/values/strings.xml`) or a pushed `mappings.txt` that replaces it; camera target parsing; button names for hints |
| Camera overlay | `CameraOverlay.java` | A `TYPE_ACCESSIBILITY_OVERLAY` window (not focusable/touchable, 400×225 dp, bottom-right) showing one camera; camera *feeds* (one Media3 ExoPlayer each on the recorder's RTSP sub-stream, over TCP, video only) that run independently of the window; "Keep cameras ready" |
| Still | `Snapshot.java` | The recorder's still JPEG (`/cgi-bin/snapshot.cgi?channel=<n>`) with a hand-written HTTP Digest login (Android's HttpURLConnection has none), decoded downsampled; timings for the log |
| Notice | `Notice.java` | The small fading confirmation pill top-right (`cameras_ready`) |
| Games | `GameOverlay.java`, `GameView.java`, `PickerView.java`, `SnakeView.java`, `MergeView.java`, `MinesView.java`, `PairsView.java`, `ColourCopyView.java` | The game picker and the games, one `TYPE_ACCESSIBILITY_OVERLAY` window at a time ([below](#games)) |
| Game rules | `SnakeGame.java`, `MergeGame.java`, `MinesGame.java`, `PairsGame.java`, `ColourCopyGame.java` | Plain Java, no Android: moves, scoring, save/load strings. Unit-tested on the PC (`src/test/`: `SnakeGameTest`, `GamesTest`) |
| Setup screen | `CameraSetupActivity.java`, `layout/camera_setup.xml`, `layout/choice_row.xml`, `layout/camera_row.xml` | App Library → TV Buttons: what each colour button does (Left/Right, in force at once), the Games switch and records, the recorder address, login, one name + Try per camera, the "Keep cameras ready" switch. Stored in private `SharedPreferences`: `buttons` (`KEYCODE_PROG_RED`… → target, `games_on`), `camera` (`host`, `user`, `pass`, `name<n>`, `ready`) |

**The log it reads** (one ADB shell stream):
`logcat -v brief -T 1 -s WindowManager:D QSOptionMenusDialog:D InputDispatcher:D ActivityTaskManager:I`

| Source | Line it uses | For |
|---|---|---|
| `WindowManager` | `handleKeyBeforeQueueing event=KeyEvent { action=ACTION_DOWN\|UP, keyCode=…, … repeatCount=N,` | every button press and release (TCL logs them all) |
| `QSOptionMenusDialog` | `onWindowFocusChanged: hasFocus = true` / `dismiss` | whether TCL's quick-settings bar is open |
| `InputDispatcher` | `publishKeyEvent(inputChannel=… com.android.tv.settings/… action=0, keyCode=4)` | a Back press that went to TV Settings |
| `ActivityTaskManager` | `moveTaskToBack: Task{… #<id> … A=<uid>:…}` | an app sending itself away (YouTube on the stray Back release) |

All four are silent at idle. The reader costs ~0.3% of one core.

**Actions.** A mapped button acts on its first press (`repeatCount=0`), except `quick_settings`, which acts on the
**release** (TCL's bar closes on the gear's release) and not at all if the bar was open at the press (the bar's own
"close"). Targets:

| Target | Implementation |
|---|---|
| `input:<id>` | `ACTION_VIEW` on `TvContract.buildChannelUriForPassthroughInput(id)`, type `vnd.android.cursor.item/channel`, package `com.tcl.tv` (`live_tv_package`) |
| `<package>` | its leanback (else regular) launch intent. Needs `<queries>` in the manifest (Android 11 package visibility) |
| `settings` | `Settings.ACTION_SETTINGS` |
| `quick_settings` | `startService(com.tcl.settings.SHOW_WINDOW → com.android.tv.settings/com.tcl.settings.ShowWindowService, Type=quicksettings)`, else settings |
| `camera:<n>` / `camera:<a>,<b>,…` | the overlay: toggle one channel / step through a list, close after the last |
| `cameras_ready` | flips the `ready` preference ("Keep cameras ready") and shows a `Notice` |
| `games` | the game picker ([below](#games)); the same button closes it |
| `game:<id>` | that game straight away: `snake`, `merge`, `mines`, `pairs`, `colours` (`snake` alone, 2.4's name, means `game:snake`) |

**Back guard.** A Back press delivered to TV Settings arms it (until 1.5 s after the release); an app task moved to
the back while armed is put back with `ActivityManager.moveTaskToFront` (`REORDER_TASKS`), falling back to its
launch intent. Any other key press disarms it.

**Camera overlay.** URL `rtsp://<user>:<pass>@<host>:554/cam/realmonitor?channel=<n>&subtype=1` (Dahua; login
URL-encoded, so any characters work; **never logged**: only error codes are). Media3 `RtspMediaSource` with
`setForceUseRtpTcp(true)`, an 8 s timeout, audio disabled in the track selection, and a short live buffer
(`DefaultLoadControl` 500/2000/250/250 ms). Retries every 5 s; after 3 failures the message mentions the login.
Closes on the same button, on `ACTION_SCREEN_OFF`, and when the setup screen pauses. Another brand's recorder:
change the URL in `startPlayer()` (and the still's path in `Snapshot.fetch()`).

**Feeds and instant opening.** Each camera is a `Feed` (a player) kept in a map, not tied to the window. Only the
shown feed is attached to the window's `TextureView` (`setVideoTextureView`); detached feeds keep decoding into
Media3's placeholder surface (`clearVideoTextureView` → `MediaCodec.setOutputSurface`), so re-attaching shows the
next frame without a new connection or keyframe (20–200 ms here). `trimFeeds()` keeps exactly: the shown camera,
the likely next one (`nextWarm`: next in a stepping list, else the previous camera, else another mapped one; started
400 ms after the shown one is live), and with `ready` on, the first camera of each camera button (max 4). The
window's picture stays transparent until the new feed's first frame (`onRenderedFirstFrame`), so a switch never
shows the previous camera under the new name. A cold feed shows the still (grey dot) until then. Screen off: the
window closes and every feed is released; screen on (and service start): ready feeds start 15 s later. A ready feed
that fails retries from 30 s, backing off to 5 min. Logs: `camera N stream connected in …`, `still in … (…)`,
`live in … ms`, `running off screen`, `keep cameras ready: on/off`.

## Games

A button mapped to `games` opens the **picker**: a small see-through menu bottom-left (the camera window is
bottom-right) listing Snake, Merge, Mines, Pairs and Colour copy, each with its record. `game:<id>` opens one game
straight away. Turn-based games play in a panel bottom-left; Snake takes the whole screen, see-through.

- **One window, focusable.** `GameOverlay` shows one `GameView` at a time in a `TYPE_ACCESSIBILITY_OVERLAY` window
  that *is* focusable, so the arrows, OK and Back go to the game, not the app underneath (which keeps playing). The
  window is opened by the log reader like any other target; nothing filters keys, so volume, play/pause and Home
  work as always. A new screen's window is added before the old one is removed, so focus never drops to the app.
- **Keys** (`GameOverlay.onKey`, then `GameView.handleKey`): the opening button closes at once (on its press; the
  same press seen again in the log within 800 ms is ignored). Back acts on its release: game → picker when opened
  from the picker, else closed. Arrows act on the press. OK acts on the press, or, for screens with a held OK
  (`holdsOk()`: the picker, Merge, Mines), on the release, with the first auto-repeat (about half a second) as
  "held". The picker opens a game on OK's release, so the game never sees that OK.
- **Colour copy** plays on the colour buttons. They come from the log (`ButtonService.colourPress`), not the window,
  so it works whatever job each button has; while it shows, the colour buttons do nothing else and Back closes it.
- **Kept games and new games.** Merge, Mines, Pairs and Colour copy save after every move (prefs `games`:
  `<id>_state`) and carry on where they were, across closes and restarts; Snake starts afresh. In the picker a dot
  marks a game under way (`inProgress()`), and **holding OK** on it starts that game afresh (`restart()`). Mines and
  Pairs also have a **New game** button under the board: Down from the bottom row, then OK twice (the first asks).
  Merge: OK undoes the last move, held OK starts a new game.
- **Records:** prefs `games` (`merge_best`, `mines_won`/`mines_played`, `pairs_best` = fewest tries, `colours_best`,
  `last`) and Snake's best in prefs `snake` (`best`); shown in the picker and on the setup screen.
- **Cost:** the turn-based games draw only when something changes, so an open game waiting for a press costs
  nothing measurable; Snake running is about 2.5% of one core.
- **Switch:** Games on/off on the setup screen (`buttons` → `games_on`). Off, a games button shows a notice instead.

## Mappings

Built in: `res/values/strings.xml` → `mappings` (the 75C755 this was made on). On a TV with other inputs, codes or
cameras, push a `mappings.txt` instead (see [`mappings.example.txt`](mappings.example.txt)). It **replaces** the
built-in list and is re-read when it changes (checked on each button press). Path:
`/sdcard/Android/data/local.tvbuttons/files/mappings.txt`. The four colour buttons set on the setup screen win over
either list.

## Build

JDK 17, Android SDK platform 34 + build-tools 34.0.0. From this folder (PowerShell):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-17.0.21.21-hotspot'    # your JDK 17
# only if Gradle fails with "Unable to establish loopback connection":
# $env:JAVA_TOOL_OPTIONS = '-Djdk.net.unixdomain.tmpdir=C:\java-sockets'
.\gradlew.bat testReleaseUnitTest lintRelease assembleRelease --no-daemon
```

Output: `app\build\outputs\apk\release\app-release.apk` (R8 on; signed with this PC's debug key). Lint: 0 errors;
28 unit tests (the games' rules and the mappings). Raise `versionCode` in `app/build.gradle` for every build you
install over an older one (2.5 = 15). An APK signed
with a different key can't update an installed one: see `../apks/README.md`.

## Install, enable, undo

See [docs/06](../docs/06-remote-buttons.md#install-and-enable) (install + appops + accessibility + approving its
key) and [docs/08](../docs/08-maintenance-and-undo.md) (undo).

## Version history

| Version (code) | Change |
|---|---|
| 1.0 (1) | Disney+ → PS5 input, Stan → cameras input; log reader + non-filtering service |
| 1.1 (2) | a one-off on-screen message (removed again in 1.2) |
| 1.2 (3) | = 1.0 |
| 1.3 (4) | YouTube, Prime, gear, TCL buttons (Google TV's home was gone) |
| 1.4 (5) | `<queries>`: app targets were invisible to it (Android 11+) |
| 1.5 (6) | Netflix (`4062`); TCL → the TCL Channel *input* |
| 1.6 (7) | gear → TCL's quick-settings bar |
| 1.7 (8) | the bar opens on the gear's release, and the gear toggles it |
| 1.8 (9) | Back guard (YouTube exiting on the stray Back release) |
| 2.0 (10) | camera overlay (yellow/blue), setup screen, Media3, R8 |
| 2.1 (11) | `mappings.txt` without rebuilding; any number of cameras (`camera:a,b,c` steps through); setup lists every mapped camera; lint clean |
| 2.2 (12) | Instant cameras: independent feeds (switching ~0.05 s), "Keep cameras ready" (open ~0.1 s; switch + red button `cameras_ready` with a notice), the recorder's still on cold opens, timing logs. Measured cost in docs/07 |
| 2.3 (13) | the PS5 moved to HDMI 1: Disney+ → `HW15` |
| 2.4 (14) | Snake on green (`snake`), with an on/off switch; the four colour buttons set on the app's screen (prefs `buttons`, over the built-in list or `mappings.txt`) |
| 2.5 (15) | games: the picker on green (`games`) with Merge, Mines, Pairs and Colour copy beside Snake, each also mappable straight to a button (`game:<id>`); kept games, hold OK in the picker or a New game button for a fresh one; the Snake switch became a Games switch; unit tests |
