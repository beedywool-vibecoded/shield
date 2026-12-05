# The Shield contract

Beacon's automation action **Shield: turn on / turn off** asks the sibling app Shield
(`casa.mignon.shield`, built later) to switch itself on or off. This page is the whole contract: Shield
implements its side from it, and neither app changes it without changing the other.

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

Beacon's code: `Shield` in `android/app/src/main/java/casa/mignon/beacon/automation/ActionRunner.kt`.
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
    </intent-filter>
</receiver>
```

`android:permission` on the receiver means only an app **holding** the signature permission (Beacon,
signed with the same key) can deliver to it: any other app's broadcast is dropped by Android before
Shield sees it. The receiver reads `getBooleanExtra(EXTRA_ENABLED, …)`; a broadcast without the
extra is ignored. It does its work quickly (or hands it to `goAsync()`), with no service left running
(the battery rules in [../CLAUDE.md](../CLAUDE.md) apply to Shield too).

## What protects it

- Only same-key apps can send it (the receiver's permission) and only the real Shield can receive it
  (Beacon's `receiverPermission`): no other app can turn Shield off, and no fake Shield can listen.
- Beacon only sends it when an automation runs: from a tag carrying that automation's id **and its
  secret** (24 hex characters, written on the tag, checked in constant time), or from "Try it now" in
  Beacon. An app forging an NFC intent to Beacon's automation activity can't guess the secret.
- Anyone holding the physical tag can run it: keep a "Shield off" tag where only you can reach it, or
  give it a password against rewriting (Beacon's tag tools; reading stays open, by design).
