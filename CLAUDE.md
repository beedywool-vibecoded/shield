# Shield

Shield is an Android app that blocks short-video feeds: Instagram Reels, YouTube Shorts, TikTok's
feeds, Facebook Reels and Snapchat Spotlight. The rest of each app stays open. Per-app switches,
a daily allowance per app, a schedule, a 5-minute pause, an optional wait screen before chosen apps
open, daily stats, a **screen-time report** of the whole phone (weekly, opt-in), **modes** that
block whole apps from opening (by hand, on a schedule or from a Beacon tag), and a **strict mode**
that only an NFC key tag turns off. **Phone only**: no server, no sign-in, everything stays on the
phone.

It is a **Capacitor** app built like its sibling **Beacon** (`../beacon`): the UI is the owner's app
template on the kit, **`@beedywool/kit`** ([beedywool-vibecoded/kit](https://github.com/beedywool-vibecoded/kit)),
built from `web/` and wrapped by `android/`; the blocking is native Kotlin (an accessibility
service). **Read the kit's docs/design.md (`node_modules/@beedywool/kit/docs/design.md`) before
changing anything visible**, and keep the UI grandpa-simple: one clear path per page, few options.

How detection works, app by app: [docs/detection.md](docs/detection.md). Beacon's "Shield on / off"
action: [docs/shield-intent.md](docs/shield-intent.md) (the same file as in Beacon; change both).

## Layout

| Path                                                  | What                                                                                                                                                        |
| ----------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `web/src/app.ts`, `main.ts`, `icons.ts`, `styles.css` | Name, mark, sections, theme; the kit's install (`pwa: false`, no sign-in, `updates` from GitHub releases)                                                   |
| `web/src/views/`                                      | Shield (home, with the Modes card), Limits, Stats, Report, Settings (the kit's `SettingsPage`, no-auth: General, then Strict, Access, Backup tabs)          |
| `web/src/components/`                                 | PIN dialogs, the "hold your key tag" dialog, `ModesCard` (Home) and `ModeDialog` (a mode's editor: name, icon, apps, schedule)                              |
| `web/src/lib/config.ts`                               | The settings' shape (a contract with `core/Config.kt`) and "only stricter" (mirrors `core/Policy.kt`)                                                       |
| `web/src/lib/shield.ts`, `shieldFake.ts`              | The bridge's interface (`registerPlugin('Shield')`); the browser's stand-in (dev, screenshots, `window.shieldFake`)                                         |
| `web/src/lib/state.ts`, `keyScan.ts`, `themeSync.ts`  | The status from native, PIN prompts around changes; key tag scans; the theme's colors sent to native                                                        |
| `web/src/lib/stats.ts`, `backup.ts`                   | Stats sums; the backup file (Settings → Backup)                                                                                                             |
| `web/src/lib/report.ts`, `reportStore.ts`, `bento.ts` | The report's numbers (ISO weeks, averages, balance, peaks, top apps, changes); its data and icons while open; the week's image, 1080 wide (canvas)          |
| `web/src/components/report/`, `LastWeekCard.vue`      | The report's charts (week bars, hour bars, peak grid), headline, app icon, share dialog; Home's "Last week" card                                            |
| `android/app/src/main/assets/rules.json`              | **Every detection rule** (view ids, words, thresholds), versioned                                                                                           |
| `…/shield/detect/`                                    | Pure Kotlin: `Node` (abstract tree), one detector per app, `SingleAllow`, the strict-mode `Guard`, `Rules`                                                  |
| `…/shield/core/`                                      | Pure Kotlin: `Engine` (events → effects), `Config`, `Policy`, `Modes` (on now, blocking, listened apps, strict, Beacon), `Stats`, `Strict`, `Usage`         |
| `…/shield/report/`                                    | The report's Android side: `Report` (usage access, the kept day summaries, the weekly alarm, the notification), `ReportReceiver` (the alarm)                |
| `…/shield/service/`                                   | `ShieldService` (accessibility service), `AndroidNode`, `BlockOverlay` (the full-screen block screen)                                                       |
| `…/shield/ui/`                                        | The kit for native views: `KitShapes` (shapes.ts's polar shapes and their morph), `KitMotion` (motion.ts's springs), `KitFont`, `MorphShapeView`            |
| `…/shield/`                                           | `ShieldPlugin` (bridge), `State` (SharedPreferences), `FrictionActivity` (wait screen), `KeyActivity`, `ControlReceiver` (Beacon), `AdminReceiver`, `Theme` |
| `…/shield/nfc/`                                       | `Ndef` (Beacon's encoder, own package), `KeyRecord`, `KeyTagOps` (pair / read a key tag)                                                                    |
| `android/app/src/test/`                               | JVM tests: fixture trees per app, engine (limits, schedule, pause, wait screen), modes, strict mode, keys, PIN, usage (screen time, weeks, alarm)           |
| `android/app/build.gradle`                            | Version from `web/package.json`, release signing from `BEACONSHIELD_*` properties, R8 + resource shrink                                                     |
| `tools/build-app-icons.mjs`, `screenshots.mjs`        | Favicon and adaptive icon (shape at 55 %); screenshots with the fake bridge                                                                                 |
| `tools/spacing.mjs`, `build-native-font.mjs`          | Every screenshot measured against design.md's spacing; the kit's font as TrueType for the native screens (`assets/fonts`)                                   |
| `.github/workflows/release.yml`                       | A `v*` tag: checks, web and JVM tests, signed APK attached to the release                                                                                   |

## How the pieces talk

- **Native is the authority.** Settings, strict mode, stats and the pause live in SharedPreferences
  `shield` (`State.kt`), not in Capacitor Preferences: the service reads them without the WebView,
  and strict mode can't be bypassed by editing web storage. The web side calls `Shield.<method>()`
  and shows the `Status` it gets back. It mirrors `Policy.loosens` only to grey out what strict mode
  would refuse; the native side refuses again.
- **Errors** reject with a `code` (`ErrorCode` in `shield.ts`: `pin`, `wait` (PIN lockout), `strict`,
  `not_ready`, `wrong`, `wrong_tag`, the NFC ones, `io`) and a message written for people. `guarded()` in `state.ts` asks the PIN on
  `pin` and retries; other messages go to the snackbar as they are.
- **The service** (`ShieldService`) turns events into `Engine.note()` (cheap, every event) and, at
  most once per throttle window, `Engine.evaluate()` (reads the window). Effects come back: leave
  (Back, Home, a click, a tap gesture), show the wait screen, check again later. `apply()` re-reads
  `State` on every change (listeners) and sets the listened packages with `setServiceInfo`.
- **Strict mode**: needs a PIN, at least one key tag and the accessibility service (by key tag with
  Shield closed: uninstall protection too). While on: every
  change needs the PIN (a 5-minute session, cleared when the app goes to the background) and may only
  tighten; no pause; key tags can't be added or removed; Shield can't be turned off (Beacon's "turn
  off" is refused too); the service also listens to Settings and the installers and leaves Shield's
  App info, device admin, accessibility and uninstall screens. It ends with a paired key tag, or 24 h
  after "Lost your key?" (cancellable; settled lazily when State is read, no alarm).
- **Strict mode on a timer or a schedule** (`Strict.until`, `Strict.schedule`; Settings → Strict,
  `StrictTimeCard`; `Shield.strictTimer` / `strictSchedule`; owner's choices): a timer turns it on
  now and off at its end; a weekly schedule (a `Schedule`, overnight allowed) turns it on and off at
  its hours (`auto`: on by one of them, so a key's strict mode stays on after). Both need the PIN and
  the service (no key). While one runs it is **locked** (`Strict.locked`): no key tag ends it (the
  key tag screen says "Locked until 22:00", the in-app unlock rejects with code `locked`), only its
  end or the emergency unlock, which also skips the rest of that window (`skipped`). While strict
  mode is on a timer only gets longer and the schedule only longer (`scheduleChange`), never removed.
  No alarm: `Strict.settle(now, minuteOfWeek)` runs whenever `State.strict` is read (turning on:
  blocking on, pause ended); with a timer or schedule the service keeps Settings and the installers
  listened (`Engine.strictSoon`) and reads strict mode again when one of their windows shows.
- **A key tag with Shield closed toggles strict mode** (`KeyActivity` → `Control.toggleWithKey`,
  decided by `core/KeyToggle`): on → off; off → on (blocking on, pause ended) when the PIN,
  uninstall protection (the device admin) and the accessibility service are there. Otherwise nothing
  changes and Shield opens on the Strict tab (`ShieldPlugin.launch`, read once by `takeLaunch()` at
  start and on resume) with a note saying what's missing and a button for it. The result shows on a
  short screen in the block screen's look (`BlockOverlay.Look`: cookie into gem around a lock, into
  flower around an open lock, into clover around a key for "This tag isn't one of your keys.";
  about 1.65 s, tap to dismiss, light or dark) in `KeyActivity`'s own window, which then finishes.
  One tap often reaches `KeyActivity` two or more times (~140 ms apart: Android reads the tag again
  while it's near), so after a toggle every key tag dispatch is dropped silently for 3 s
  (`KeyToggle.DEBOUNCE_MS`, `State.lastKeyToggle` in elapsedRealtime, a time from before a reboot
  doesn't count), and a screen already showing plays on, never restarts.
  Turning strict mode off never removes the device admin. Inside the app, "Turn off with a key tag"
  (reader mode) still only turns it off.
- **Key tags**: pairing writes one external record `casa.mignon.shield:k` holding a random 16-byte
  secret; Shield keeps the tag's UID and SHA-256 of UID + secret, never the secret. Unlocking reads
  the tag (in the app with reader mode, or with the app closed through `KeyActivity`'s
  `NDEF_DISCOVERED` filter) and compares against every stored hash in constant time.
- **The block screen and the wait screen** are native views in the theme's colors: the web side sends
  the computed kit color roles for both light and dark (`setTheme`) whenever the theme changes;
  without them, the kit's baseline light and dark roles. Which set is used is decided at each show
  (`Theme.phoneIsDark`: the phone's night mode now, not the service's start-up configuration). The
  block screen (`BlockOverlay`, about 2.6 s: in, held about 1.5 s, 350 ms fade; a tap fades it out
  early; animations removed: still picture for 2.4 s; full screen, with a few large kit shapes in
  container tones drifting behind, `ui/DriftShapesView`, driven by the same animator) draws the
  kit's own shapes (`ui/KitShapes`: the polar formula of shapes.ts, cookie morphing into clover by
  blending radii; no androidx.graphics.shapes) on the kit's springs (`ui/KitMotion`), in Google Sans
  Flex (`ui/KitFont`, ASCII TrueType cut from the kit's file by `tools/build-native-font.mjs`). One
  ValueAnimator, views made once, the window only while it shows, a hard stop. Settings → Block
  screen → Show plays it (`Shield.showBlockScreen`). The wait screen (`FrictionActivity`) uses the
  same pieces: the drifting shapes, a shape that breathes (8 s: grows and morphs cookie into flower,
  back), turning slowly around the breathing figure, "Breathe in" / "Breathe out" in time with it,
  the countdown in the line, "Open <app>" with the app's own icon. An app counts as opened when its
  window comes to the front after another app's (or the launcher's) window: content and scroll
  events from an app just left don't keep it "open".
- **Videos you open** (`AppRule.all`, Instagram, TikTok, Facebook: `Platform.opens`): false (default)
  lets one video opened on purpose play (the detectors' `Verdict.allowed`, with the act to leave it);
  true makes the engine leave it like the feed. Turning it on tightens, off loosens (strict mode).
- **Modes** (`Config.modes`, `core/Modes`): whole apps, by package name, blocked from opening. A
  mode is on by its switch (`Mode.on`, also Beacon's MODE), or during its schedule (a `Schedule`
  with `always` false, overnight allowed), and only while Shield is on and not paused; several may be
  on, an app is blocked when any active mode lists it. Decided in `Engine.note()` on the package
  and the event's time alone (no tree, no alarm): every window-state event of a blocked app gives
  `Effect.BlockApp`, the service goes Home and shows the block screen ("<App> is blocked", the
  mode's name as the line); its other events are dropped, no pass, no wait screen. Never blocked:
  `Modes.NEVER` (Shield, Beacon, Settings, system UI, phone and emergency, installers, permission
  screens) plus the launchers and the default dialer at runtime (`Engine.excluded`); `Config.parse`
  drops `NEVER` apps and the picker leaves all of them out. Strict mode (`Modes.loosens`, mirrored
  by `modesLoosen` in config.ts): no switching a mode off, no app leaving, no deleting, no shorter or
  removed schedule; a schedule ending by itself is fine. The editor's app list (`Shield.apps()`:
  launcher apps, labels, 96 px PNG icons as data URLs, on a worker thread) is read when the editor
  opens and dropped when it closes; `Status.appNames` carries only the labels of the modes' apps.
  Blocks per mode and day are in the stats (`"modes"` under each day), shown on the mode's row.
  A mode switched on or off (its switch on Home, or Beacon's `MODE`) shows a short full screen in the
  key tag screen's look, not a toast (`ModeScreen`: "Focus on" over "5 apps blocked", or "Focus off"
  over "Apps open again"; cookie into gem or flower around the mode's icon, `ic_mode_*_glyph` from
  `tools/build-app-icons.mjs`), from the service's overlay; without the service, over Shield's own
  window (the switch) or a toast (Beacon).
- **Beacon**: `ControlReceiver` (`SET_ENABLED`, signature permission `casa.mignon.shield.permission.CONTROL`,
  same key as Beacon; `PAUSE` with `EXTRA_MINUTES` 1 to 240; `MODE` with a mode's id or name and
  on / off / toggle; `LIST_MODES`, an ordered broadcast answered with the modes as JSON in the
  result data; see `docs/shield-intent.md`). "Turn on" (Shield or a mode) always works; "turn off"
  and "pause" are refused in strict mode (a toast says so). A pause is the
  app's own (`State.pausedUntil`, the Home countdown), decided by `core/RemotePause`; ignored when
  Shield is off; turning on or off clears it.
- **Screen-time report** (`State.report`: on, the Monday time, the week last opened and the week last
  told; off by default; Settings → General): the whole phone's screen time from `UsageStatsManager`
  (usage access, `PACKAGE_USAGE_STATS`). `core/Usage.kt` turns events into day summaries (total, 24
  hours, apps used a minute or more, the awake span and the screen-on time in it):
    - **Screen time** = time an app is in front (`ACTIVITY_RESUMED` until its `PAUSED` / `STOPPED`,
      another app's `RESUMED`, `SCREEN_NON_INTERACTIVE` or `DEVICE_SHUTDOWN`), cut to the screen-on
      spans, split at each local hour and midnight. Launchers and System UI don't count (as Digital
      Wellbeing), every other app does, Shield too. Android 8 (no screen events): app time only.
      Pairing is per activity (`UEvent.cls`): an app moving between its own screens resumes the next
      before the last stops, so it leaves only when its last resumed activity pauses or stops. A
      change in counting bumps `UsageStore.VERSION`: an older file is dropped and read again.
    - **Awake span**: the end of the night (the longest screen-off stretch of 3 h or more ending
      between midnight and noon; none: the first screen-on) to the day's last screen-off (now for
      today). Screen balance = screen on inside it, and the rest of it as screen off.
    - Android keeps events about a week, so `report/Report.kt` keeps finished days in
      `files/usage-days.json` (70 days, `since` = the first day Android still had whole) and reads
      only missing days and today: when the Report page opens (`Shield.report()`), when the weekly
      alarm rings, once when the service connects. Off the main thread.
    - The web side (`lib/report.ts`) does the weeks (Monday first, ISO numbers), daily averages over
      the days with data, the weekday's usual (4 weeks), peak hours (buckets 0–15 / 15–30 / 30–45 /
      45–60 min), top apps, and every change against last week or the same weekday last week.
      Icons: 96 px PNGs of the apps shown, read when the page opens (`reportIcons`), never stored.
    - **Monday**: one inexact RTC alarm a week (`setAndAllowWhileIdle`, no exact-alarm permission)
      at the chosen time, armed only while the report is on, re-armed when Shield opens, when the
      service connects (after a boot: no boot receiver) and by its receiver; a week missed (phone
      off) is caught up once. `ReportReceiver` fills, posts "Your week: 2 h 47 min a day, −12 min"
      (channel `weekly_report`, low importance; a tap opens `/report?week=…` through `takeLaunch`'s
      `path`) and re-arms. Home's "Last week" card shows from Monday until that week's report is
      opened (`Status.report.unseen`, `reportSeen`). Turned on mid-week: last week counts as told.
    - **Share**: `lib/bento.ts` draws the week (theme roles, the kit's font and shapes; 1080 wide, as
      high as its tiles: daily average, week total and busiest day, every day, the peak hours grid,
      top 5 apps, screen on / off) on a canvas;
      `shareImage` writes it to `cache/report/` (FileProvider) and copies it (`ClipData.newUri`) or
      opens the share sheet. The backup carries the switch and the time, not the days.
    - With the report on, the nav has five sections: Report joins the bar, Settings goes in the hub.
- **Updates**: the kit's About card checks the latest GitHub release (`githubReleaseUpdater`); the APK
  is downloaded (redirects followed by hand, GitHub hosts only) and Android's installer opens
  (`Shield.installApk`, `REQUEST_INSTALL_PACKAGES`, FileProvider).

## Battery and size rules

Battery comes first: Shield runs all day on the owner's phone.

- **Listen to as little as possible.** `packageNames` is set at runtime to the apps switched on
  (plus apps with a wait screen; plus the apps of modes that are on or have a schedule, minus those
  never blocked; plus launchers only while a wait screen is on; plus Settings and the installers only
  while strict mode is on or has a timer or schedule). Nothing on: a dummy package, so no event arrives at all.
- **Only three event types** (window state, window content, view scrolled), `notificationTimeout`
  120 ms. No key events, no clicks, no windows-changed events.
- **Event-driven, never polling.** No loop, no timer while an app is open. One pending `Handler`
  callback for the throttled check and one for a delayed re-check, reused by later events.
- **Cheap first.** `note()` reads no tree. Scroll events are dropped unless an allowance is counting
  swipes. Checks are throttled (150 ms; 350 ms for apps that need a walk). Id-based apps use
  `findAccessibilityNodeInfosByViewId` (no walk, no fallback walk). TikTok, Facebook and the strict
  guard walk once per check with a node budget and a depth cap. Every node is released at the end of
  the check (`NodeScope`).
- **Minutes from event times**, a gap capped at 30 s. Schedules (modes' too) and the emergency timer
  are checked when something happens, never by an alarm. A mode decides on the package alone.
- **No foreground service, no wakelock, no WorkManager or JobScheduler, no boot receiver.** Android
  keeps an enabled accessibility service alive. Receivers: Beacon's control broadcast (its mode list
  too: no content provider), the device admin, and the report's weekly alarm.
- **One exception, the screen-time report** (the owner's choice, opt-in): usage access, and exactly
  **one inexact alarm a week** (RTC, not a wakeup, not exact, no `SCHEDULE_EXACT_ALARM`), only while
  the report is on, cancelled when off. Its receiver reads the missing days, posts one
  notification, re-arms and ends (`goAsync`, one thread). Nothing else of the report runs in the
  background: no polling, no job, no foreground service; day summaries are filled lazily (page
  open, the alarm, once at service connect), only days not kept yet, off the main thread. No other
  alarm, ever.
- **The WebView never runs in the background.** The block screen and the wait screen are native views;
  `FrictionActivity` and `KeyActivity` never load the WebView. NFC reader mode runs only while the app
  waits for a tag in front.
- **Stats** are written at most every 15 s and when the service stops.
- **Lean APK**: R8 and `shrinkResources`, vector icons only, two Capacitor plugins (`@capacitor/app`,
  core), no graphics library (the shapes are the kit's formula). The release APK is about 1 MB (the
  font adds 23 KB).

## Never

- Edit, copy or shadow a kit file: use an extension point, or change the kit and release it (the
  kit's CLAUDE.md).
- Put the keystore or its passwords in the repo. They live in `~/.android/beaconshield-release.jks`,
  `~/.gradle/gradle.properties` and the repo's Actions secrets.
- Sign Shield with another key than Beacon's: the control permission stops working, and Android
  refuses the update over an installed copy.
- Leave an activity with an NFC filter (`NDEF_DISCOVERED`, `TECH_DISCOVERED`, `TAG_DISCOVERED`)
  without `android:permission="android.permission.DISPATCH_NFC_MESSAGE"`: Android 17 refuses to
  dispatch the tag to it ("does not have DISPATCH_NFC_MESSAGE permission"), so `KeyActivity` would
  never open with Shield closed. Testing it with `am start` needs a debug-only path, never a release
  change that drops the guard.
- Store or log a key tag's secret, or compare key hashes with an early exit.
- Let strict mode be loosened by another path (backup import, Beacon, a web call): every write goes
  through the same native checks.
- Add a polling loop, a foreground service, a wakelock, an alarm or a "keep alive" worker (the
  report's one weekly alarm is the only one; never a second, never an exact one).
- Hard-code a color, use a browser control where a kit component exists, let something pop in, or
  write UI text that explains how the app works inside (the kit's design.md, §7, §9, §14).

## Commands

Every heavy command under the cap, in `background.slice`:
`systemd-run --user --scope -q --slice=background.slice -p MemoryMax=3G -p MemorySwapMax=0 <cmd>`.

```sh
npm install && npm run format && npm run lint                  # root: Prettier and ESLint (web, tools)
cd web && npm install && npm run build && npm test             # vue-tsc + vite, then node:test
cd web && npm run dev                                          # the UI in a browser with the fake bridge
cd web && npx cap sync android                                 # copy web/dist and the plugins into android/
cd android && ./gradlew --no-daemon testDebugUnitTest          # JVM tests (detectors, engine, strict, keys)
cd android && ./gradlew --no-daemon lintDebug assembleRelease
node tools/build-app-icons.mjs                                 # favicon + adaptive icon from the glyph
node tools/build-native-font.mjs                               # the kit's font for the block screen (fontTools)
cd web && npm run icons                                        # icon font subset after adding an icon
PW_MODULES=<node_modules with playwright-core> node tools/screenshots.mjs http://localhost:4173 screenshots/<version>/<feature>
```

Gradle: JDK 21 (`gradle/gradle-daemon-jvm.properties`), `-Xmx2g`, Kotlin in process, `--no-daemon`.
The SDK path is in `android/local.properties` (not committed). Don't run the emulator on the owner's
PC (it doesn't fit in memory): detection is tested on JVM fixtures, then on a real phone.

When an app changes its screens: reproduce with a fixture in `android/app/src/test/.../Fixtures.kt`
(an `F` tree with the new ids or labels), fix `rules.json`, bump its `version`.

## Lists

Rows that belong together are one `.linked` list (20 px outer corners, 6 px between, 2 px apart):
the per-app switches, the daily times (the kit's `SectionList`), the wait-screen apps, the stats per
app, the key tags, the videos you open, the modes, a mode's apps. Rows that aren't a `SwitchRow` use `.list-row` (`styles.css`,
the same anatomy). Never separate rounded cards stacked with gaps. `tools/screenshots.mjs` logs every
visible linked list's corners and gaps, and `tools/spacing.mjs` measures every shot (paddings, gaps,
rows, heads, stretched cards) against design.md: keep it at 0 off. `docs/audit-0.1.0.md` and
`docs/audit-0.1.1.md` (spacing tables per page) are the page-by-page checks.

## Screenshots

`screenshots/<web version>/<feature>/` (ignored by git), from the built app in Chromium with the fake
bridge (`tools/screenshots.mjs`): 360 px, 1200 px, light and dark. Every page and dialog, strict mode
on and off.
