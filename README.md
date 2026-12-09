# Shield

An Android app that blocks short-video feeds and leaves the rest of each app alone.

| App       | Blocked     | Still works                                                      |
| --------- | ----------- | ---------------------------------------------------------------- |
| Instagram | Reels       | Feed, Stories, Messages, a reel you open (one, the swipe blocks) |
| YouTube   | Shorts      | Videos, search, subscriptions                                    |
| TikTok    | Video feeds | Inbox, profiles, a video sent to you                             |
| Facebook  | Reels       | Feed, Marketplace, a reel sent in a chat                         |
| Snapchat  | Spotlight   | Chats, camera, Stories                                           |

When a feed opens, Shield goes back (or to another tab) and shows a short "Reels blocked" screen (about two seconds; a tap sends it away).
On Instagram, TikTok and Facebook, a video you open yourself can play (only the feed and the swipe to
the next one are blocked) or be blocked too: **Shield → Videos you open**.

- **Per app**: switch each app on or off, and give each a few minutes a day before blocking starts.
- **When**: always, or set hours on chosen days.
- **Pause 5 minutes** when you need it.
- **Wait before opening**: an optional breathing screen before chosen apps open.
- **Stats**: blocks, minutes watched and app opens, today and over 7 days.
- **Screen time report** (off by default, Settings → General): the whole phone's screen time, week
  by week (the last 4 ISO weeks) or day by day, like Digital Wellbeing's weekly report: screen time
  with the usual for each weekday, screen balance (screen on and off while awake), peak hours and
  top apps, each against last week. On Monday a notification and a Home card bring last week's;
  **Share** makes a tall image of the week (every card, the peak hours grid, the top 5 apps) to copy or send. Needs **Usage access** (Android
  asks in its settings) and notifications.
- **Strict mode**: a PIN guards every change, settings can only get stricter, Shield can't be
  turned off or uninstalled, and an **NFC key tag** you paired turns strict mode on and off. Lost the
  tag? An emergency unlock turns it off after 24 hours (you can cancel it).
- **Beacon**: a Beacon tag automation can turn Shield on, and off or pause it for a few minutes (outside strict mode).

Everything stays on the phone: no account, no server. **Settings → Backup** exports the settings to
one file and imports them back.

Shield is a Capacitor app: the UI is Vue 3 on the shared kit (`@beedywool/kit`), the blocking is an
accessibility service in Kotlin. [CLAUDE.md](CLAUDE.md) explains the structure,
[docs/detection.md](docs/detection.md) how each app is recognised.

## Install

Every release on GitHub has a signed `shield-<version>.apk`
([Releases](https://github.com/beedywool-vibecoded/shield/releases)). Download it on the phone and
open it. The first time, Android asks you to allow installs from the browser. Later updates: the
About card in Settings downloads the new APK and opens Android's installer.

### Turn on the accessibility service

Shield blocks nothing until its accessibility service is on.

1. Open Shield and tap **Turn on** (or Settings → Phone access → Accessibility).
2. In the list, tap **Shield**, turn on **Use Shield**, confirm.
3. Android 13 and newer block this for apps installed from a file ("Restricted setting"). If the
   switch is greyed out: open Android's **Settings → Apps → Shield**, tap **⋮** (top right) →
   **Allow restricted settings**, confirm with your screen lock, then try step 2 again.

Shield listens only to the five apps (and, in strict mode, to Settings), reads their screen only
when they change it, and sends nothing anywhere.

### Screen time report (usage access)

Turn on **Settings → General → Screen time report**: Android asks for notifications, then opens its
**Usage access** list: turn on Shield. Android keeps its usage events about a week, so Shield keeps
a small summary of each day itself (10 weeks); the report starts with the days Android still had.

### Uninstall protection (device admin)

Strict mode asks for it: an app that is an active device admin can't be uninstalled. Tap **Turn on**
under Settings → Phone access → Uninstall protection and accept. Shield asks for no admin power (no
policies at all). While strict mode is on, Shield also leaves its own device admin, App info,
accessibility and uninstall screens, so the protection can't be removed from Settings.

### Strict mode and key tags

1. Settings → Strict mode → **PIN: Set**.
2. **Key tags: Add**, give it a name, and hold an NFC tag (NTAG213/215/216 sticker, card or key fob)
   to the back of the phone. Anything on the tag is replaced by Shield's key. Pair a spare too.
3. **Turn on strict mode**, or hold the tag to the phone with Shield closed (that needs the PIN,
   uninstall protection and accessibility access; if one is missing, Shield opens and says which).

To turn it off: **Turn off with a key tag** and hold a paired tag, or simply hold the tag to the
phone with Shield closed: with Shield closed, each tap turns strict mode on or off, and a short screen
says which. Uninstall protection stays on when strict mode turns off (Android's settings remove it).
Keep the tags away from the phone, somewhere that takes effort to reach.

## Prerequisites (to build)

- **Bun** 1.4
- **JDK 21** (Android Gradle Plugin 9 doesn't run on newer JDKs). Gradle finds it through
  `android/gradle/gradle-daemon-jvm.properties`.
- **Android SDK** with platform 37 and build tools, for example in `~/Android/Sdk`. Put
  `sdk.dir=/home/<you>/Android/Sdk` in `android/local.properties`. That file is not committed.

## Build

```sh
bun install                                   # root: lint and format tools, the kit
cd web && bun install && bun run build && bun run test
bunx --bun cap sync android                   # copies web/dist into the Android project
cd ../android
./gradlew --no-daemon testDebugUnitTest       # JVM tests: detectors, engine, strict mode, keys
./gradlew --no-daemon assembleDebug           # app/build/outputs/apk/debug/app-debug.apk
./gradlew --no-daemon assembleRelease         # signed if the keystore properties are set (below)
adb install -r app/build/outputs/apk/release/app-release.apk
```

To work on the UI without a phone, run `cd web && bun run dev` (or `bun run build && bunx --bun vite preview`).
The browser uses a fake bridge that keeps its state in `localStorage` and taps a tag 1.5 s after a
scan starts; control it from the console with `window.shieldFake`.

The detection rules (view ids, labels, thresholds) are in `android/app/src/main/assets/rules.json`.
When an app update breaks a rule, fix it there and add a fixture to the JVM tests.

## Releases

1. Bump `version` in `web/package.json`. The Android `versionName` and `versionCode` come from it.
2. Commit, then tag and push: `git tag v0.2.0 && git push origin main v0.2.0`.
3. The **Release** workflow (`.github/workflows/release.yml`) runs the checks, the web tests and the
   JVM tests, builds the signed release APK, and attaches it to the GitHub release as `shield-0.2.0.apk`.

The workflow needs these repository secrets (the same as Beacon's):

| Secret                           | Value                                            |
| -------------------------------- | ------------------------------------------------ |
| `BEACONSHIELD_KEYSTORE_BASE64`   | `base64 -w0 ~/.android/beaconshield-release.jks` |
| `BEACONSHIELD_KEYSTORE_PASSWORD` | the keystore password                            |
| `BEACONSHIELD_KEY_ALIAS`         | `beaconshield`                                   |
| `BEACONSHIELD_KEY_PASSWORD`      | the key password                                 |

Local release builds read the same names (without `_BASE64`, with `BEACONSHIELD_KEYSTORE` as the
file path) from `~/.gradle/gradle.properties`.

## The signing key: back it up

> [!WARNING]
> Shield and Beacon are signed with **one key**, `~/.android/beaconshield-release.jks`. Its passwords
> are in `~/.gradle/gradle.properties` as `BEACONSHIELD_*`. **Back up both somewhere safe, off this
> computer** (a password manager, for example).
>
> If you lose the key, no update can ever install over the apps on your phone. You would have to
> uninstall them, which deletes their data unless you exported a backup first (and in strict mode,
> Shield can't be uninstalled until a key tag turns strict mode off). Beacon would also stop being
> able to switch Shield until both apps are reinstalled with a new key. The copy in the GitHub
> secrets can't be read back.
