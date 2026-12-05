# Audit 0.1.2: the block screen in light and dark, its timing, Settings tabs, Beacon's pause

Checked on the owner's Pixel (screen recordings at 30 fps, light and dark through `cmd uimode night`)
and in Chromium with the fake bridge (`tools/screenshots.mjs`, every shot measured by `tools/spacing.mjs`).

## Block screen

| Item              | Result | Notes                                                                                                                                                                                                                                                                                                                                      |
| ----------------- | ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Light and dark    | Fix    | Was always light: the service's context keeps the configuration it started with. The web side now sends the seed's roles for both modes (`setTheme({ mode, light, dark })`); `Theme.of` picks them at each show from the phone's night mode now (`UiModeManager`, else the system resources).                                              |
| Timing            | Fix    | About 1 s was too fast to read. Now: in by about 0.9 s, held to 2.25 s, 350 ms fade (standard) with a 0.96 shrink; 2.6 s in all. Measured on the phone: 2.27 s from the first frame to the fade, 0.3 s fade.                                                                                                                               |
| Tap               | New    | A tap anywhere fades it out at once (the touch never reaches the app underneath). The hard stop stays (timeline × animator scale + 400 ms).                                                                                                                                                                                                |
| Animations off    | Fix    | The still picture is held 2.4 s (200 ms fades by frame callback); a tap fades it out.                                                                                                                                                                                                                                                      |
| Background shapes | New    | Cookie, sunny, flower and burst in the primary, secondary and tertiary containers, large and near the edges, staggered in (decelerate, 110 ms apart), drifting a few dp and turning 4 to 7°/s on the same animator. Dark containers drawn at 40 % of the light opacity: at the light values a dark cookie stood out like a second subject. |
| Motion            | Pass   | 30 fps frames: surface fades in over 8 frames; the cookie enters from the right edge on slowSpatial (most of the way in 4 frames, then settles), morphs into the clover while turning 40° to 0; the words rise in after it lands. Nothing overshoots or jumps.                                                                             |

## Settings tabs

General (the kit's: Appearance with the Block screen row, About last) · Strict (PIN, key tags, strict
mode, emergency unlock) · Access (accessibility, uninstall protection, NFC) · Backup (export, import).
Each tab's card sits in the template's two columns (one card: half the width on a wide screen).
Every tab measured at 360 px light and dark and 1200 px light and dark: 0 misses
(`screenshots/0.1.2/all/32` to `47`, `spacing.json`).

## Beacon's pause

`casa.mignon.shield.action.PAUSE` with `casa.mignon.shield.extra.MINUTES` (1 to 240), same signature
permission. `core/RemotePause` decides: paused until now + minutes (the Home countdown shows it),
refused in strict mode with a toast, ignored when Shield is off or the minutes are out of range.
JVM tests: `RemotePauseTest` (4).

## 0.1.3: a key tag toggles strict mode

With Shield closed, a paired key tag turns strict mode on (PIN, uninstall protection and
accessibility needed; blocking turns on and a pause ends) or off. A missing piece opens the Strict
tab with one note and its button (`32`/`33-settings-strict-tag-missing-*.png`, 0 misses). The answer
shows on a native screen in the block screen's look, about 1.65 s, light and dark, tap to dismiss
(`screenshots/0.1.3/phone/*-strip.png`, recorded from a local build where Settings → Block screen
played these screens). JVM tests: `KeyToggleTest` (6).

## 0.1.4: one tap, one toggle

Live test of 0.1.3: one physical tap reached `KeyActivity` twice, 137 ms apart (Android reads a tag
again while it's still near), so strict mode turned on and straight back off. After a toggle, every
key tag dispatch is now dropped for 3 s without a screen (`KeyToggle.Result.Repeat`), and a
confirmation already showing is never restarted. JVM tests: 150 ms apart is one toggle, 3.5 s apart
is two, an unknown tag in the window is silent, a stored time from before a reboot no longer counts.
