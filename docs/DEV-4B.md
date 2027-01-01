# HomeSnap Dev 4B

[Back to the fork](../README.md) · [Original project](https://github.com/mostrowski123/homesnap) · [MIT License](../LICENSE)

Dev 4B investigates a specific symptom on ColorOS. After the last activity in an app closes, the wallpaper can remain visible and the launcher may ignore taps. If this happens, **swipe Home again**, note the time and follow [Capture an incident](#capture-an-incident).

## Which build am I using?

| Build | What changed |
|---|---|
| Dev 3B | Adds an adjustable Home animation cancellation delay and timing logs. |
| Dev 4A | Adds persistent task stack history, suspected incident archives and optional recovery. |
| Dev 4B | Adds an in-app dashboard, detailed history and ZIP export. Keeps the Dev 4A detection and recovery logic. |

Dev 4B is an experimental build, version code 7, package `moe.matthew.homesnap.dev`. This development branch contains the Dev 4B source. See the [build instructions](../README.md#build-and-test). Building this repository's `main` branch produces the original app, package `moe.matthew.homesnap`. The [cold-start PR](https://github.com/mostrowski123/homesnap/pull/5) concerns reconnecting the helper after Shizuku restarts. It does not include this recorder.

## Set up and verify recording

1. Use a third-party default launcher and gesture navigation. Start [Shizuku](https://shizuku.rikka.app/guide/setup/). The helper has shell-level access. Only install a build you trust.
2. If you already have a trusted Dev 4B APK, install it over Dev 4A with the same signing key. Keep only one HomeSnap helper enabled. Avoid uninstalling first if you want to retain app preferences.
3. Open HomeSnap, enable the main switch and grant Shizuku access if requested. Check for **On** and the **Active delay** value. A saved delay is applied once the helper connects.
4. Under **Recents diagnostics**, leave **Automatically return Home** off while collecting evidence. This is the default for new installations. Upgrades retain saved choices.
5. Swipe Home, open another app, then return to HomeSnap and tap **Refresh**. Check that **Last change** advanced. Tap **View history** and select a row to see the full snapshot.

| Dashboard field | How to read it |
|---|---|
| Recording | The helper successfully observed a stack this session and the saved history is readable. |
| Stacks | Up to 100 distinct consecutive orders. At capacity each new order replaces the oldest one. |
| Last change | Local time of the latest saved order. Hours of uninterrupted playback can leave this unchanged. |
| Suspected incidents | Saved candidate count. A candidate alone cannot confirm what appeared on screen. |
| Stack errors this session | Failed stack observations since the helper started. A restart resets this counter. |
| Latest recorded stack | First five recorded roots, front to back. Tap a history row for up to twelve roots, IDs and package names. |

If recording is unavailable, confirm Shizuku is running, HomeSnap has permission and the main switch is on. Swipe Home once and refresh. A working gesture helper can still encounter a stack query error after a ColorOS update.

## Capture an incident

1. Record the approximate time, orientation, navigation gesture, what was visible and how you recovered. Note whether you meant to open Recents.
2. Open **View history** promptly. Find the entries just before the failure. Opening HomeSnap and the file picker also creates navigation events.
3. Tap **Export diagnostic ZIP**, confirm the privacy warning and choose a private location. No PC, ADB or Termux is needed for this step.
4. Check that the ZIP contains `stacks.log`. Look for `events.log` and any available incident files. A missing incident file can mean the detector never observed the complete sequence.
5. Share only a redacted excerpt with the build maintainer. Replace private package names and task IDs consistently so the sequence can still be followed. Omit unrelated activity, exact dates and other personal details.

## Why Recents can remain visible

The diagrams show relevant root tasks in front-to-back order. Home is the selected launcher, such as Nova. Recents belongs to the system launcher.

```text
Ordinary return                     Possible exposure
App → Home → Recents                App → Recents → Home
        ↓ app finishes                      ↓ app finishes
Home → Recents                      Recents → Home
```

In a controlled reproduction an external launch over an already open overview created the second order. When the app finished, Android resumed Recents without the usual task-front callback. The existing Home animation handler had no trigger. Selecting a card in the tested control returned to Home normally. The everyday sequence that creates this order remains uncertain.

The recorder samples task-front, focus, removal and stack changes. It marks the first three nonempty roots **Risk** when they are an app, Recents and Home in that order. If the same Recents and Home roots become the first two without an intervening task-front callback or configuration update, the helper saves a candidate before checking again.

With recovery enabled, the helper can request a Home reorder only if Recents still has focus, the matching roots remain in place, the previous app root has left the sampled list and no intervening front callback or settings change invalidated the check. It checks Home focus again about 700 ms after requesting recovery.

**Leave recovery off unless testing it deliberately.** A valid Recents session can resemble a failure. The helper cannot see the pixels, and a successful focus check does not prove the launcher was drawn. Rapid changes can be merged, focus and order are sampled separately, and Android can group multiple tasks under one root.

## Timing controls

| Setting | Purpose |
|---|---|
| Cancellation delay, 0–60 ms | Wait before cancelling the Home animation. The initial default is 60 ms. Shorter settings can interrupt quick switching. |
| Restore window, 250 ms | Existing interval for recognising a Recents callback after cancellation. |
| Recovery wait, 250–2,000 ms | Separate experimental delay, initially 600 ms. With recovery off, the helper only checks the candidate after 600 ms. |
| Focus check, about 700 ms | Diagnostic sample after animation cancellation or an experimental recovery attempt. |

## Privacy and retention

While enabled, the helper records task IDs, package names, task order, orientation when available, focus, timestamps and gesture timing metadata. This can reveal app usage. The recorder does not capture screenshots, window titles or typed text.

| Location on the phone | Contents |
|---|---|
| `/data/local/tmp/homesnap-dev4a/` | `stacks.log`, the latest saved risk-entry history in `origin.log`, a running count and up to eight rotating incident files. |
| `/data/local/tmp/homesnap-dev3/` | Timing events in `events.log` and, after rotation, `previous.log`, up to 2 MiB each. |

Dev 4B reuses those directories across upgrades. History is event-based and survives helper restarts. A stopped helper leaves gaps. Export reads available files sequentially while recording continues. The ZIP can contain older sessions.

Turn off the main switch before uninstalling. Disabling automatic recovery alone leaves recording active. Uninstalling can leave shell-owned logs and exported ZIPs behind. Delete private exports when finished. To remove the shell logs, stop the helper first, then remove only the two directories above using an authorised shell.

## Validation

Dev 4B passed 32 local unit tests. On one OPPO Find X10 Pro Max running ColorOS 17, an in-place upgrade retained the saved cancellation delay and 100 snapshots. The history detail view, ZIP export and a normal Home swipe worked. Automatic recovery was off during this check. Its reliability and false-positive rate remain unverified.

The development changes were generated with AI and have not undergone human code review. They use internal Android interfaces that can change with system updates.

## Attribution

Based on [HomeSnap](https://github.com/mostrowski123/homesnap), copyright (c) 2026 mostrowski123. Preserve the complete [MIT License](../LICENSE) when redistributing the software.
