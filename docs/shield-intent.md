# The Shield contract

Beacon's automation step **Shield: turn on / turn off / pause** asks the sibling app Shield
(`casa.mignon.shield`, built later) to switch itself on or off. This page is the whole contract: Shield
implements its side from it, and neither app changes it without changing the other.

Four broadcasts: **SET_ENABLED** (on or off, since Beacon 0.1), **PAUSE** (off for a few minutes,
then back on by itself, since Beacon 0.2.0), **MODE** (one of Shield's modes on, off or flipped, since
Shield 0.2.0) and **LIST_MODES** (Shield's modes, for a picker, since Shield 0.2.0). Same package,
flags and permission for all.

## The broadcast

| What                | Value                                                                                       |
| ------------------- | ------------------------------------------------------------------------------------------- |
| Kind                | An explicit broadcast (`Context.sendBroadcast(intent, receiverPermission)`)                 |
| Package             | `casa.mignon.shield` (`Intent.setPackage`)                                                  |
| Action              | `casa.mignon.shield.action.SET_ENABLED`                                                     |
| Extra (required)    | `casa.mignon.shield.extra.ENABLED`: `boolean`, `true` = turn on, `false` = turn off         |
| Extra (optional)    | `casa.mignon.shield.extra.SOURCE`: `String`, the sender's package (`casa.mignon.beacon`)    |
| Flags               | `Intent.FLAG_INCLUDE_STOPPED_PACKAGES` (a Shield never opened since install still gets it)  |
| Receiver permission | `casa.mignon.shield.permission.CONTROL` (the sender only delivers to a receiver holding it) |

### Pause (Beacon 0.2.0)

| What             | Value                                                                                           |
| ---------------- | ----------------------------------------------------------------------------------------------- |
| Action           | `casa.mignon.shield.action.PAUSE`                                                               |
| Extra (required) | `casa.mignon.shield.extra.MINUTES`: `int`, 1 to 240 (Beacon clamps it; the step's default is 5) |
| Extra (optional) | `casa.mignon.shield.extra.SOURCE`: `String`, the sender's package                               |

Shield turns itself off now and back on after that many minutes, keeping the time itself (Beacon
sends one broadcast and forgets it). A new PAUSE replaces the running one; SET_ENABLED cancels it.
If Shield is already off, a PAUSE does nothing (it must not turn Shield on later). Strict mode refuses
it, like "turn off" (a toast says so). Shield implements it since 0.1.2: the pause is the same as the
app's own (the Home page counts it down), longer.

### Mode (Shield 0.2.0)

A mode blocks whole apps from opening (Work, Sleep…: the person names them and picks the apps in
Shield). It is on by its switch, during its schedule, or from this broadcast.

| What             | Value                                                                                  |
| ---------------- | -------------------------------------------------------------------------------------- |
| Action           | `casa.mignon.shield.action.MODE`                                                       |
| Extra (required) | `casa.mignon.shield.extra.MODE`: `String`, the mode's `id`, or its name (case ignored) |
| Extra (required) | `casa.mignon.shield.extra.STATE`: `String`, `"on"`, `"off"` or `"toggle"`              |
| Extra (optional) | `casa.mignon.shield.extra.SOURCE`: `String`, the sender's package                      |

The broadcast sets the mode's own switch (the one on Shield's Home page); `"toggle"` flips it. A mode
also on by its schedule stays on until the schedule ends. "On" always works; "off" (or a toggle that
would turn it off) is refused in strict mode, like SET_ENABLED off (a toast says so). An unknown mode
says "Shield has no mode called …"; a broadcast without both extras, or another STATE, is ignored.
Modes only block while Shield is on and not paused: MODE changes neither. Prefer the `id` (from
LIST_MODES): it stays when the mode is renamed.

### List the modes (Shield 0.2.0)

| What             | Value                                                              |
| ---------------- | ------------------------------------------------------------------ |
| Kind             | An **ordered** explicit broadcast (`Context.sendOrderedBroadcast`) |
| Action           | `casa.mignon.shield.action.LIST_MODES`                             |
| Extra (optional) | `casa.mignon.shield.extra.SOURCE`: `String`, the sender's package  |

```kotlin
val i = Intent("casa.mignon.shield.action.LIST_MODES").setPackage("casa.mignon.shield")
    .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
context.sendOrderedBroadcast(i, "casa.mignon.shield.permission.CONTROL", object : BroadcastReceiver() {
    override fun onReceive(c: Context, r: Intent) {
        if (resultCode == Activity.RESULT_OK) show(JSONArray(resultData ?: "[]"))
    }
}, null, Activity.RESULT_CANCELED, null, null)
```

Shield answers with result code `RESULT_OK` and the result data, a JSON array (a Shield older than
0.2.0 leaves `RESULT_CANCELED`):

```json
[{ "id": "3f9a1c0b2d4e", "name": "Work", "icon": "work", "on": true, "active": true }]
```

`on`: the mode's switch; `active`: blocking now (switch or schedule, Shield on and not paused); `icon`:
one of `focus`, `work`, `sleep`, `school`, `book`, `sport`, `family`, `drive` (Material Symbols
`center_focus_strong`, `work`, `bedtime`, `school`, `menu_book`, `fitness_center`, `family_restroom`,
`directions_car`). It is the same receiver, asked only when Beacon asks (a picker opening): no
provider, nothing running or kept between calls.

Beacon's code: `Shield` in `android/app/src/main/java/casa/mignon/beacon/automation/Shield.kt`.
Before sending, Beacon checks Shield is installed (`<queries><package android:name="casa.mignon.shield"/>`)
and otherwise says "Shield is not installed".

There is no answer: the broadcast is fire and forget. Shield shows its own feedback (a notification
update, a toast) if it wants one.

## The permission (signature)

```xml
<permission
    android:name="casa.mignon.shield.permission.CONTROL"
    android:label="@string/shield_permission_label"
    android:description="@string/shield_permission_description"
    android:protectionLevel="signature" />
<uses-permission android:name="casa.mignon.shield.permission.CONTROL" />
```

- **Both apps declare it** (the `<permission>` element) and both use it. Whichever is installed first
  defines it; Android allows the second to declare the same permission only because both APKs are
  signed with the **same key**. With a signature permission declared only by Shield, a Beacon
  installed before Shield would never be granted it.
- `protectionLevel="signature"`: Android grants it only to apps signed with the key that defined it.
  Beacon and Shield share one release key, `~/.android/beaconshield-release.jks` (alias `beaconshield`,
  passwords in `~/.gradle/gradle.properties` as `BEACONSHIELD_*`, and the repositories' Actions secrets).
  A debug build is signed with the debug key: it can't talk to a release build of the other app.

## Shield's side

```xml
<receiver
    android:name=".ControlReceiver"
    android:exported="true"
    android:permission="casa.mignon.shield.permission.CONTROL">
    <intent-filter>
        <action android:name="casa.mignon.shield.action.SET_ENABLED" />
        <action android:name="casa.mignon.shield.action.PAUSE" />
        <action android:name="casa.mignon.shield.action.MODE" />
        <action android:name="casa.mignon.shield.action.LIST_MODES" />
    </intent-filter>
</receiver>
```

`android:permission` on the receiver means only an app **holding** the signature permission (Beacon,
signed with the same key) can deliver to it: any other app's broadcast is dropped by Android before
Shield sees it. The receiver reads `getBooleanExtra(EXTRA_ENABLED, …)` (SET_ENABLED),
`getIntExtra(EXTRA_MINUTES, 0)` (PAUSE) or the two strings `EXTRA_MODE` and `EXTRA_STATE` (MODE); a
broadcast without its extra is ignored. LIST_MODES sets the ordered broadcast's result. The pause's end
is a time Shield keeps (`pausedUntil`) and compares when something happens: no alarm, nothing running
between. It does its work quickly (or hands it to `goAsync()`), with no service left running
(the battery rules in [../CLAUDE.md](../CLAUDE.md) apply to Shield too).

## What protects it

- Only same-key apps can send it (the receiver's permission) and only the real Shield can receive it
  (Beacon's `receiverPermission`): no other app can turn Shield or a mode off, read the modes, or
  pose as Shield.
- Beacon only sends it when an automation runs: from a tag carrying that automation's id **and its
  secret** (24 hex characters, written on the tag, checked in constant time), or from "Try it now" in
  Beacon. An app forging an NFC intent to Beacon's automation activity can't guess the secret.
- Anyone holding the physical tag can run it: keep a "Shield off" tag where only you can reach it, or
  give it a password against rewriting (Beacon's tag tools; reading stays open, by design).
