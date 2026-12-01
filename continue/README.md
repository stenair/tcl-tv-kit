# Continue

Page 2 of Home: **Continue watching** across your streaming apps (progress, time left, newest first) and each app's
own **For you** lists, with a slim rail that filters by app. Built for the TCL 75C755 in this kit; how to install
and use it: [docs/10](../docs/10-continue-watching.md).

- **Package `local.tvcontinue`**, version 1.0 (versionCode 1), minSdk 26. Plain Java and RecyclerView, no Leanback
  library.
- **Reads** what apps publish to the TV provider (Watch Next and preview programs) with `READ_TV_LISTINGS`, granted
  once from the PC.
- **Goes online** only for the artwork addresses the apps themselves published: scaled down, kept in a 40 MB cache,
  and let go of from memory when the page closes. No background service, no polling.
- **For the launcher:**
  - A provider, `content://local.tvcontinue/continue?apps=a,b,c`, gives the newest Continue entry per app.
  - `ResumeActivity` opens one entry.
  - Both are protected by `local.tvcontinue.permission.READ` (signature), so only a launcher signed with the same key
    can use them.
- **Opened by** the launcher's Down on the bottom row (patch 0003, theme key `continue_page`), or from the PC:
  `am start -n local.tvcontinue/.BrowseActivity`. It has no tile on Home and no entry in the App Library.

| File | What |
|---|---|
| `Rules.java` | What shows and in what order, plus the wording. Plain Java, unit-tested (`RulesTest`) |
| `TvSource.java` | Reads the TV provider: named columns, no selection (the provider refuses one) |
| `Catalog.java` | One read into a model; the clock for Stremio's undated list; the hidden ("Remove") list |
| `BrowseActivity.java` | The page: rail, rows, cards, title area, and its own D-pad handling |
| `Posters.java` | Artwork download, scaling, memory and disk cache; YouTube thumbnail fallback |
| `Badges.java` | The small app marks beside a Continue card's line |
| `ContinueProvider.java`, `ResumeActivity.java` | The launcher's link |

**Rules in short:**
- **Hidden:** entries 95% watched or more, entries last watched more than 60 days ago, and clips under 3 minutes.
- **One card per show:** the newest entry wins.
- **Newest first across apps;** Stremio entries are dated when Continue first sees them or sees their progress
  change.
- **Links open only in their own app.** Netflix's are web links, and unpinned they'd bring up Android's "Open with"
  chooser.

**Build:** JDK 17, Android SDK platform 34. Run `.\gradlew.bat --no-daemon testReleaseUnitTest lintRelease
assembleRelease` (set `JAVA_TOOL_OPTIONS` as [docs/09](../docs/09-learnings.md) says if Gradle can't open its loopback
socket). The release build is signed with your PC's debug key, the same key as the launcher you install, or the
launcher can't read the provider.

The font is Outfit, the launcher's ([OFL](FONT-LICENSE-OFL.txt)).
