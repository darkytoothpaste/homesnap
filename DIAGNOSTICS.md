# HomeSnap Dev 4B

Local experiment, version code 7. Update Dev 4A in place to retain the saved cancellation delay, recovery settings and recorded files. Check the active value in the app after the helper connects. Cancellation still starts at 60 ms until preferences arrive. HomeGate is unchanged.

## Dashboard

Open Recents diagnostics in the main screen. Refresh reads the existing files on demand through the connected Shizuku helper. Recording means that the helper has successfully sampled at least once this session and the history is readable. The last change time only advances when the recorded order changes. Errors count failed stack observations in this helper session. The preview shows up to five roots. View history lists newest first. Tap a row for up to twelve roots and IDs.

Export diagnostic ZIP opens the system document picker. Choose a private location. The archive includes available event logs, stacks, origin, count and up to eight incidents. Files are read sequentially while the recorder continues running, so they can reflect slightly different moments. Opening the app or picker can itself add entries.

## Stack recording

With the helper on, task-front, focus gain, removal and stack callbacks request asynchronous snapshots. The worker merges pending requests and records up to twelve nonempty roots on display 0 in framework order. Each root has ID, type and top package. Type 1 denotes an app, 2 Home and 3 Recents. Focus is the focused root ID from a separate query. Orientation is optional, with 0 unknown, 1 portrait and 2 landscape. Rapid intermediate states can be missed. A root can group several tasks. Verify ordering on ColorOS using Exit Probe before drawing conclusions.

The private shell directory /data/local/tmp/homesnap-dev4a contains stacks.log with the last 100 consecutive distinct orders, origin.log with the history at entry into app → Recents → Home, incident-count.log and the last eight incident files. Time alone never evicts records. Each incident embeds the origin and current histories. Restart reloads the history but never acts on a previous session. Interrupted writes may lose pending updates. These files can survive uninstall. Keep exports private because package names can identify app usage. The recorder does not capture screen contents.

## Experimental recovery

Off by default. A transition from app → Recents → Home to the same Recents → Home with no intervening front callback or settings change saves a suspected exposure. This cannot prove the screen was blank. At 600 ms in observation mode, or the chosen 250–2000 ms wait when enabled, the helper checks whether Recents still has focus and the app root has disappeared from the sampled list. A new front callback or settings update vetoes the pending action. Only opt-in mode requests that the same Home root move forward and checks focus 700 ms later. Check events.log for stack_ready, stack_error, suspected_exposure, exposure_check, experimental_restore and restore_check. The incident count tracks candidates including transient ones.

Before enabling recovery, verify the active 10 ms cancellation setting, normal Home, intentional Recents, quick switch, and Exit Probe over settled Recents. Compare task order and focus with Android dumps. A false positive may interrupt intentional Recents use. The wait is independent of the gesture cancellation delay.

## Recording

The Shizuku helper starts logging when it starts. A new helper appends a new helper_start record. No PC connection, scheduled polling or separate shell recorder is required. Gaps remain possible while the helper is dead, before Shizuku starts, or during a reboot. Stopping the helper stops recording. The files are outside app storage and can remain after uninstall.

The shell-owned directory is `/data/local/tmp/homesnap-dev3`. Each of `events.log` and `previous.log` is limited to 2 MiB. Read previous first. Each line contains Unix time in milliseconds, Android uptime in milliseconds and an event. Uptime excludes deep sleep. Compare uptime within one helper session. Concurrent callbacks can enqueue out of timestamp order. The asynchronous queue holds at most 512 operations. A dropped count reports skipped operations or failed writes. Abrupt shutdown can lose queued records. File errors also appear under the HomeSnap logcat tag.

## Reading a gesture

Start at `helper_start dev=3b`. Older Dev 3 and Dev 3A records may be in the same file. Look for `delay_applied` and match each `cancel_scheduled` to any `cancel_begin` by id within that helper session. Each carries delay_ms and the absolute due time in Android uptime milliseconds. The schedule timestamp is taken immediately before calling postAtTime. With short delays either line can reach the file first. Use timestamps and ids for analysis. An app callback can remove a queued cancellation, so a schedule with no matching begin is expected during successful quick switches.

1. A front event records the Android activity type and the decision. Type 1 is a regular task, 2 is Home and 3 is Recents. The separate stack files include package names and root IDs.
2. A scheduled cancellation can be removed by a subsequent front event. Only cancel_begin indicates that the delayed callback ran. Measure the 250 ms window from cancel_begin, including the time spent in window manager calls.
3. A RESTORE_HOME decision means that the helper intends to reorder the Home root. A restore_applied line means the transaction call returned. An error instead shows the failing stage and exception class. Neither a return nor a decision proves the pixels changed.
4. A fallback_clear_applied line indicates that the delayed cleanup ran. This can be normal when leaving Recents.
5. About 700 ms after cancel_begin, the worker requests the focused root task type. The cancel field points to the original uptime. Use the actual sample time when interpreting it. Type -1 means no root was returned. A focus_error indicates that the query failed. A later gesture can also explain a change of focus. Type 3 alone cannot establish a blank screen.

## Collecting logs

From the HomeSnap workspace, run `./dev4a/Collect-Diagnostics.ps1 -Serial '<ADB serial>'` in PowerShell with the target device connected. This creates a timestamped local folder and leaves the phone files in place. Confirm helper_start and listening after installation, then check for front and focused_root after a Home swipe.
