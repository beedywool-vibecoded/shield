# Audit 0.1.0: every page and dialog against the kit's rules

Checked against the kit's `docs/design.md` (§1 to §17), the app template's and the kit's CLAUDE.md,
and the owner's standing preferences (grandpa-simple, linked rows, no holes or stretched cards,
small dialogs floating, nothing pops, no em dash, no emoji, no kit file edited). Browser checks:
`tools/screenshots.mjs` at 360 and 1200 px, light and dark, with the fake bridge
(`screenshots/0.1.0/all`, 31 shots); it also logs every visible `.linked` list's computed corners and
gaps. No phone check yet (see the README's install steps and the release notes for what to try).

**Fix** = found during this audit and fixed before the release. **Pass** = already right.
**n/a** = the rule has nothing to apply to. **Note** = right, with a reason worth keeping.

## Across the app

| Rule                                                                | Result | What                                                                                                                                                                                                                                                                                                          |
| ------------------------------------------------------------------- | ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| §1 mobile first, everything at 360 px                               | Fix    | Stats' three tiles truncated their labels at 360 px ("Blo…"). Now four tiles, 2 × 2, with one-word labels (Blocks, Minutes, Opens, Apps): fit at 360 px, no hole.                                                                                                                                             |
| §2 colors from roles only                                           | Pass   | No hex or rgb in `web/src`. The native card and wait screen take the roles the web side sends (`setTheme`), else the kit's baseline values.                                                                                                                                                                   |
| §2 surfaces one step up                                             | Pass   | Cards `--sc`, rows `--sch` (kit `SwitchRow`, `SectionList`, key rows), fields in dialogs raised by `M3Dialog`.                                                                                                                                                                                                |
| §2 tertiary for notes that need the eye                             | Pass   | Accessibility notice (home) and the emergency countdown use `--tc` / `--on-tc` (`.note-card`).                                                                                                                                                                                                                |
| §3 type sizes                                                       | Pass   | Kit classes only (`h1`, `.card-head h2`, `.small`, `.muted`). Countdowns use `tabular-nums`.                                                                                                                                                                                                                  |
| §4 app icon: sunny `#4f378b`, glyph `#eaddff`, 55 % of the canvas   | Pass   | `tools/build-app-icons.mjs`: the filled outer contour of the `shield` symbol, shape at 0.55 of the 108 dp canvas (foreground and monochrome), like Beacon 0.1.1.                                                                                                                                              |
| §4 linked rows: 6 px, 20 px outer ends, 2 px apart                  | Pass   | Measured: what to block, daily times, wait-screen apps, stats by app: `20 20 6 6 / 6 / 6 6 20 20`, gap 2. One key tag: 20 all round. No scoped CSS overrides `--row-radius`.                                                                                                                                  |
| §5 spacing from `gap`, not sibling margins                          | Fix    | Card blocks were spaced with `margin-top`/`margin-bottom` (pause row, footnotes, intro lines, key list, emergency note). Now `.card.stack` (flex column, 12 px gap; the strict card 4 px between its rows); no sibling margin left.                                                                           |
| §5 settings rows                                                    | Fix    | Shield had its own copy of the kit's `.setting` rule in `styles.css`. Now the kit's `components/settingRows.css` is imported scoped, as Beacon does; the Backup buttons sit in the row's `.acts`.                                                                                                             |
| §5 two columns over 900 px, one under; no hole                      | Pass   | Home, Limits, Stats: `.page-cols` of two stacked columns. Settings: the kit's `SettingsPage` columns (Appearance alone on the left, Shield's cards then About on the right: stacked columns, never a grid with holes).                                                                                        |
| §6 rail, bottom bar, four sections, no hub                          | Pass   | Shield, Limits, Stats, Settings. Top bar under the status bar: kit 0.3.11 (safe-area padding and a surface band over the status bar).                                                                                                                                                                         |
| §6 page title with a short description on its line                  | Pass   | "Shield · Blocking in 4 apps" (Paused, Off, Not blocking yet), "Limits · Strict mode: only stricter", Stats with the period choice in `.acts`.                                                                                                                                                                |
| §7 state layer on every pressable (`.st`)                           | Fix    | Several buttons lacked `.st` (Turn on, Block again, Change, Add, strict actions, Cancel, Phone access buttons, Export/Import, remove key). Every `.btn` and `.icon-btn` now has it; segmented choices and chips had it.                                                                                       |
| §7 motion and reduced motion                                        | Pass   | Kit components only on the web side. Native card: 300 ms emphasized decelerate in (scale 0.94 → 1), 1.5 s, 180 ms out; with reduced motion (animator scale 0) it just appears and goes. Wait screen: breathing only while resumed.                                                                            |
| §8 dialogs: small floating, scroll inside                           | Pass   | PIN, new PIN, add a key tag, hold your key tag, confirms: `M3Dialog` (floating on a phone). No big dialog in Shield.                                                                                                                                                                                          |
| §9 nothing pops                                                     | Pass   | Accessibility notice in `Collapse`; set hours in `M3Reveal`; emergency note in `M3Reveal`; key tags in a `TransitionGroup`; daily times fold in `FormSection`s; stats skeletons keep the height.                                                                                                              |
| §10 kit components over browser controls                            | Note   | Kit: `SwitchRow`, `SectionList` + `FormSection` + `MinutesChoice`, `.segmented`, `StatTiles`, `ProgressBar`, `RollingText`, `confirmDelete`/`confirmAction`. The two hours fields are `<input type="time">` inside a kit `.tf`: the kit has no time picker, and the WebView opens Android's own clock dialog. |
| §10 PIN dialog                                                      | Note   | The kit's `SetPinDialog` belongs to its app lock (stored by the kit). Shield's PIN is kept and checked natively (PBKDF2, lockout), so `NewPinDialog`/`PinDialog` are Shield's own, built from `M3Dialog` and `.tf`.                                                                                           |
| §11 feedback                                                        | Pass   | Snackbar after each action ("Paused for 5 minutes.", "Key removed."); native errors shown as written; confirm before removing a key, turning strict mode on, starting the emergency unlock, replacing settings from a backup.                                                                                 |
| §12 a rule that can only get stricter: disabled at 38 %, not hidden | Pass   | Strict mode: master switch, app switches being on, larger minutes, Always → Set hours, removing days or wait apps, shorter waits, pause, Add / remove key tags: all shown disabled.                                                                                                                           |
| §13 icons: Rounded subset, 22/20/18/16                              | Fix    | The "By app" head used `apps`, which rendered as a stray glyph in the subset; now `grid_view`. Sizes: 22 heads, 20 rows, 18 buttons, 16 chips.                                                                                                                                                                |
| §13 icon-only buttons: `aria-label` + `v-tip`                       | Pass   | Remove key tag (the only one).                                                                                                                                                                                                                                                                                |
| §14 writing                                                         | Fix    | Kit's "Saved in this browser" under Theme is wrong in an APK: "System follows the phone" (kit `text` extension point, as Beacon). Emergency countdown read "1d00:00:00": now the kit's short form ("23h 59m"). No em dash, no emoji, no "please", no "!".                                                     |
| §15 PWA                                                             | n/a    | `pwa: false` in a Capacitor shell; About's updates come from GitHub releases (`githubReleaseUpdater`), the APK installs through Android's installer.                                                                                                                                                          |
| §16 Launcher                                                        | n/a    | Not a web app in the Launcher.                                                                                                                                                                                                                                                                                |
| §17 accessibility                                                   | Pass   | Segmented choices are `radiogroup`s of `radio`s; switch rows are labels around switches; day chips are buttons with `aria-pressed`; dialogs native; icons `aria-hidden` (kit `Icon`).                                                                                                                         |
| Updates: the APK goes straight to Android's installer               | Fix    | Like Beacon 0.1.3: no `canRequestPackageInstalls()` check first ("Ask every time" reports false and sent people to a settings page with nothing to do); the installer asks itself.                                                                                                                            |
| Never edit, copy or shadow a kit file                               | Fix    | The copied `.setting` CSS was removed (see §5). No other kit file copied; no file under `node_modules` touched.                                                                                                                                                                                               |

## Shield (home)

| Rule                            | Result | What                                                                                                                         |
| ------------------------------- | ------ | ---------------------------------------------------------------------------------------------------------------------------- |
| One clear path                  | Pass   | Service off: one notice with one filled "Turn on". Then: the master switch, a pause, the per-app switches.                   |
| Page description says the state | Fix    | With the accessibility service off it said "Blocking in 4 apps". Now "Not blocking yet".                                     |
| §4 linked rows                  | Pass   | The five app switches are one `.linked` list; the master switch is a single row (20 px all round).                           |
| Pause countdown                 | Pass   | `RollingText`, m:ss, "Block again" filled while paused; in strict mode the pause is disabled with "No pause in strict mode." |
| No holes at 1200 px             | Pass   | Two stacked columns: Blocking on the left, What to block on the right.                                                       |

## Limits

| Rule                                | Result | What                                                                                                                                     |
| ----------------------------------- | ------ | ---------------------------------------------------------------------------------------------------------------------------------------- |
| §9 `FormSection` in a `SectionList` | Pass   | One section per app with its summary ("15 min a day", "No time allowed", "Not blocked"); presets plus Custom (`MinutesChoice`, max 240). |
| §10 `.segmented` for 2 to 4 options | Pass   | Always / Set hours; wait 5 / 10 / 20 / 30 s.                                                                                             |
| Set hours folds in                  | Pass   | `M3Reveal`; the note "Hours past midnight belong to the day they start." in one line.                                                    |
| §4 linked rows                      | Pass   | Daily times and wait-screen apps measured.                                                                                               |
| Strict mode                         | Pass   | PIN asked before a change (`PinDialog`), loosening choices disabled; a forbidden change is refused natively too.                         |

## Stats

| Rule                         | Result | What                                                                                     |
| ---------------------------- | ------ | ---------------------------------------------------------------------------------------- |
| §10 `StatTiles`, one hero    | Fix    | See §1: 2 × 2 tiles, Blocks as the hero.                                                 |
| §11 loading keeps the height | Pass   | Skeleton rows while the native stats load.                                               |
| Week chart                   | Pass   | Kit `ProgressBar` per day, minutes on the right in tabular numbers; a one-line footnote. |
| §4 linked rows               | Pass   | "By app" measured.                                                                       |

## Settings

| Rule                             | Result | What                                                                                                                                                            |
| -------------------------------- | ------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Kit `SettingsPage`, no-auth form | Pass   | General only: Appearance, Strict mode, Phone access, Backup, About last. No App card (`appCard: false`).                                                        |
| Strict mode: one path            | Pass   | PIN, key tags, then one filled "Turn on strict mode" (disabled with the missing step under it). On: "Turn off with a key tag" filled, "Lost your key?" as text. |
| Key tags list                    | Pass   | `.linked`, remove with `confirmDelete` ("Remove Keyring?", "This tag stops being a key.", Remove); locked while strict mode is on.                              |
| Emergency unlock                 | Fix    | Countdown now in the kit's short form; note folds in with `M3Reveal`, Cancel tonal.                                                                             |
| Phone access                     | Pass   | Accessibility, uninstall protection, NFC: state in one line, the button filled only when it is the next step.                                                   |
| §5 rows                          | Fix    | Kit `settingRows.css` (see Across the app).                                                                                                                     |

## Dialogs

| Dialog               | Result | What                                                                                                                                                                                     |
| -------------------- | ------ | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Enter your PIN       | Pass   | `M3Dialog no-close`, one field (numeric keyboard), the error in the field's label, Continue disabled under 4 digits; after wrong tries "Too many tries. Wait a moment." (30 s, doubling) |
| Set / Change the PIN | Pass   | Two fields, "The PINs don't match" in the label, Save disabled until valid.                                                                                                              |
| Add a key tag        | Pass   | Name field and one line ("Anything on the tag is replaced."), then the hold dialog.                                                                                                      |
| Hold your key tag    | Pass   | Kit `ShapeLoader`, one sentence, Cancel; scan notes from native update its line.                                                                                                         |
| Confirms             | Pass   | Kit `confirmAction`: "Turn on strict mode?", "Unlock in 24 hours?", "Replace your settings?" with the verb repeated.                                                                     |

## Native screens (not in the browser shots)

| Screen              | Result | What                                                                                                                                     |
| ------------------- | ------ | ---------------------------------------------------------------------------------------------------------------------------------------- |
| Block card          | Pass   | `--sc` card, 28 dp corners, 22/20 dp padding, glyph in `--primary`, 20 sp title; theme roles from the web side; no WebView.              |
| Wait screen         | Pass   | Full screen on `--surface`, breathing shape in `--pc`, countdown, "Open <app>" (38 % until the wait ends) and "Not now"; Back goes Home. |
| Key tag, app closed | Pass   | A toast only ("Strict mode is off.", "This tag isn't one of your keys."), no window.                                                     |
