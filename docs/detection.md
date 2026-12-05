# Detection

How Shield tells a short-video feed from the rest of an app, and what it does about it. The rules
themselves (view ids, words, thresholds) live in one versioned file,
`android/app/src/main/assets/rules.json`, read by the Kotlin engine at start. When an app renames a
view or a label, fix it there, bump `version`, and add a fixture to the JVM tests.

The code: `detect/` (one detector per app, over an abstract `Node`), `core/Engine.kt` (events,
throttling, allowances, stats), `service/ShieldService.kt` (the Android side: events in, actions out).
The engine never touches Android types, so `android/app/src/test` drives it with fixture trees.

## Principles

1. **Full screen, not a thumbnail.** A player only counts when its node is visible and covers more
   than half of the window's width and height. A Reels card in a feed, a Shorts shelf or a profile
   grid never matches.
2. **Ids first, words second.** Instagram, YouTube and Snapchat have stable view ids: Shield asks the
   app for those nodes by id (one targeted query each, no walk). TikTok and Facebook expose no stable
   ids: Shield walks the tree once per check, with a node budget and a depth cap, and reads content
   descriptions, texts and geometry.
3. **Leave the way a person would.** Back by default. Where Back on a root tab would close the app,
   switch tabs instead (Instagram's Reels tab opens Messages; Facebook's Reels tab taps Home; TikTok's
   feeds open an allowed tab, the Inbox, or go Home).
4. **One video you opened yourself plays.** On Instagram, a reel opened from a search, a profile, a
   post, a chat or a link plays (TikTok: a video from a chat, a profile or a search; Facebook: one
   from a chat); the first swipe to the next one blocks (the "single allowance", below). The feeds
   themselves (Instagram's Reels tab, TikTok's For You) never play, and neither do YouTube Shorts.
5. **No polling.** Checks run because an event came in, at most once per throttle window, with one
   delayed re-check at most. Nothing runs while no watched app is in front.

## Events and checks

The accessibility service listens to three event types: window state changes, window content
changes and view scrolls, from the watched packages only (`packageNames`, set at runtime from the
choices: an app that is switched off is not listened to at all). `notificationTimeout` is 120 ms, so
Android itself merges bursts of content events.

Every event goes through `Engine.note()`, which reads no tree:

- counts an **open** (stats, and the wait screen): a window-state event whose package differs from
  the last listened package, or the same package after more than 10 minutes;
- feeds scroll deltas to the single allowance, but only when one is active (otherwise scroll events
  don't even ask for a check);
- says whether a check is worth it (the app is switched on, the event isn't a stray scroll).

A check (`Engine.evaluate()`) reads the window and asks the app's detector. The service runs at most
one check per 150 ms per app (350 ms for TikTok and Facebook, whose checks walk the tree), using a
single pending `Handler` callback that later events reuse. After an action, checks wait 800 ms
(Back is still animating), tab switches wait 1200 ms between each other, and one re-check runs
900 ms later to catch a screen that didn't change.

## Per app

### Instagram

| What                  | Rule                                                                                                                                                                                                                                  |
| --------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Reels viewer          | Any of `clips_viewer_view_pager`, `clips_viewer_container`, `clips_viewer_video_layout`, covering (principle 1).                                                                                                                      |
| Reels tab selected    | `clips_tab` visible and selected: click `direct_tab` (or its clickable parent). Back if there is none. Always blocked.                                                                                                                |
| A reel opened by you  | The viewer without the Reels tab selected (from Search or Explore, a profile grid, a post in the feed, a chat, a link: the viewer then has a back bar, `clips_viewer_action_bar_title` such as "Explorar", and no tab bar): it plays. |
| The swipe to the next | The single allowance: the reels pager (a scroll event whose class contains `pagerClass`, `ViewPager`) moves 12 % of its height or changes item, or `clips_author_username` changes: Back.                                             |

Scrolls of other views (the comments sheet, a caption) don't count. Once blocked, leaving the
viewer clears the allowance, so the next reel tapped plays at once. Checked on Instagram 457
(Spanish UI): a reel from the Search grid plays, the Reels tab is blocked.

### YouTube

Any of `reel_recycler`, `reel_player_page_container`, `shorts_player_container` covering: Back. The
normal watch page uses other ids, so long videos are untouched. On the Shorts tab, YouTube itself
turns Back into "go Home".

### Snapchat

Every window of the app is checked (Spotlight can sit in one that isn't the active window):

- `spotlight_container` covering: Back;
- the Spotlight tab icon `ngs_spotlight_icon_container` selected: Back;
- fallback when ids move: `opera_viewer` covering, holding a right-side rail (left edge past 2/3 of
  the width, narrower than 1/3, taller than 1/3) with at least 3 clickable children, one of them
  `favorite`.

Chats, the camera and Stories don't have these ids.

### TikTok

No ids: one walk of the visible tree (at most 1200 nodes, depth 40) collects:

- **Tabs**: a node whose description (or text) is a known tab name, in the top or bottom 24 % of the
  screen and no taller than 15 % of it. The label is normalised (lowercase, the ", tab 2 of 5",
  ", selected" suffix removed, cut at the first comma). Names are listed per language in
  `rules.json` (`tabs`: for you, following, friends, local, community, stem, home, inbox, profile,
  shop, live). Selected means selected or checked, on the node or a clickable parent about its size.
- **The action rail**: on the right (centre past 65 % of the width, between 20 % and 88 % of the
  height), small nodes whose label starts with like, comment, share, save, favorite or bookmark. Two
  different actions make a video player.
- **Chat markers**: a description containing "back to chat" or "reply privately".
- **The author**: the first `@handle` text (2 to 32 characters, no space).

Decisions, when a player is showing:

1. Opened from a chat (marker present): allowed until the author changes, then leave.
2. A feed is selected (top tab For You, Following, Friends, Local, Community, STEM; bottom Home, Shop
   or Live): leave.
3. A top tab listed in `allowedTopTabs` is selected: allowed. The list is empty in version 1, so
   every feed is blocked; adding `"following"` there would let the Following feed play.
4. Otherwise (a video opened from a profile, a search or a hashtag): it plays; the first swipe goes
   Back.

"Leave" on TikTok: click the first allowed top tab if any, else the bottom Inbox tab, else go Home.
TikTok's feeds have no Back (Back would close the app or do nothing), so Home is the last resort.

### Facebook

No ids either: one walk (at most 900 nodes, depth 40), noting whether each node is inside the feed's
`android:id/list` (a reel card there is part of the feed, not the player). Full screen here means at
least 75 % of the width and 65 % of the height.

A reel player is any of:

1. a full-screen `Button` whose description starts with "Reel by ", holding a full-screen
   `SurfaceView`, outside the list;
2. a full-screen node outside the list whose description contains a reel phrase ("swipe up to see
   more", "reel details" and their translations);
3. no list visible, a full-screen `SurfaceView`, and an "original audio" style label somewhere.

The tab bar: descriptions with the "tab N of M" suffix, a known tab name before the comma, in the top
35 % or bottom 30 %, small, and at least 3 on one row. When the selected tab is Reels or Video, Shield
taps Home (a 60 ms gesture on its centre). Otherwise a reel player gets Back.

An editable field with a message hint ("type a message"…) is a chat: the next reel opened from it
plays once, and a swipe blocks.

## The single allowance

The person chooses per app (Instagram, TikTok, Facebook; Shield → Videos you open): **Play**, the
default, lets one video opened on purpose play as below; **Block** (`all` in the app's rule) makes
the engine leave it like the feed, with the act the detector gave (`Verdict.allowed(why, orElse)`).
YouTube and Snapchat always block every short video. In strict mode Play → Block is allowed, Block →
Play refused.

One state machine per case (Instagram's opened reel, TikTok chat and opened video, Facebook chat):

- **Armed** for 5 s by an explicit open (a chat marker). Instagram's reel and TikTok's "opened
  video" arm themselves when the player shows up outside a feed.
- **Active** once the player shows within that time; the author is remembered.
- **Spent** (block) when the pager scrolls 12 % of its height in total, its item index changes, or
  the author changes (one change tolerated during the first 1.5 s, while the player loads).
- **Reset** when the player has been gone for 1.5 s (Instagram: at once after a block).

Allowed videos count neither as blocks nor as short-video minutes.

## Daily allowance, schedule, pause

`Policy.blocking()` decides, once a short is showing: off (Shield off, app off, paused, outside the
schedule), allowance (minutes left today: the short plays and its time counts), or on (block).

- **Minutes** are counted from event times only: between two checks that saw a short, the gap
  counts, capped at 30 s (a phone left on a paused video doesn't eat the allowance). When the short
  disappears or another app comes in front, the time since the last sighting counts, capped the same
  way. While an allowance counts, one re-check is scheduled for the moment it runs out, so a reel
  watched without touching the screen still gets blocked on time.
- **Schedule**: always, or hours on chosen days. Hours that run past midnight belong to the day they
  start. Checked when a short shows, never by an alarm.
- **Pause**: 5 minutes, refused in strict mode.

## Wait screen

For the apps chosen, an open (see Events) starts the native breathing screen instead of the app
(`FrictionActivity`, no WebView). "Open" there grants a 15 s pass and opens the app; "Later" or Back goes
Home, and leaving it any other way closes it (the next open waits again). While a wait screen is on, the launchers are listened to as well, so going Home and coming
back counts as a new open. The breathing animation runs only while the screen is in front.

## Strict mode guard

While strict mode is on (and only then), Settings and the package installers are added to the
listened packages. A page is left with Back when it shows Shield's name and:

- the accessibility page's switch label ("Use Shield", "Shield shortcut", translations);
- Shield's device admin page (title is Shield's name, and an admin word: "device admin",
  "deactivate"…);
- Shield's App info (title is Shield's name, and "force stop" or "uninstall");
- in an installer, "uninstall" with Shield's name.

Every other Settings page stays usable: a page must name Shield to be touched.

## What happens on a block

1. The action: Back, a click on a tab node, a 60 ms tap gesture, or Home.
2. The block screen in Shield's colors, in the phone's light or dark mode ("Reels blocked", "Shorts
   blocked", "TikTok blocked", "Spotlight blocked"), drawn as a full-screen accessibility overlay (no
   overlay permission, no WebView): about 2.6 s (held 1.5 s once everything is in), a tap fades it
   out early. With animations removed it's a still picture for 2.4 s.
3. The block counts in today's stats.

## What was left out, and why

- **No polling loop.** A timer every 200 ms while an app is in front would keep the CPU awake for
  the whole session; Shield checks only when the app changes its screen.
- **No walk fallback when an id query finds nothing.** For the id-based apps, a full tree walk on
  every check "in case the query missed" would cost more than all the rest; when an app renames its
  ids, the fix is in `rules.json`.
- **No usage access, no foreground service, no health worker, no battery-optimisation prompt.**
  Android keeps an enabled accessibility service alive by itself.
- **No feed curtains, search-only modes or full-app blocking.** Shield blocks the short-video
  surfaces only; the rest of each app stays open.
- **No Messenger, X or Discover rules** in version 1.
