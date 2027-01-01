# HomeSnap development build evaluation

Apply these six criteria in priority order to every new development build, including diagnostic, experimental and comparison variants. Keep the same criteria across architectures. Use a separate [scorecard](SCORECARD.md) for each build and configuration.

| Priority | Criterion | What to test and record |
|---|---|---|
| 1 | Nova touch responsiveness | Return Home from an app and from settled Recents. At controlled offsets after gesture release, attempt one harmless launcher action per trial. Verify the action actually runs. Report successful taps / attempts at each offset, time to response where measurable, and change from baseline. Window focus alone cannot establish touch readiness. |
| 2 | Correct gesture interpretation | Exercise Home, swipe-and-hold, quick switch in both directions, and rapid Recents reopening after Home from both an app and settled Recents. Report correct outcomes / attempts by sequence, unwanted interventions and transient focus changes, even when final focus is correct. |
| 3 | Blank-screen prevention | Exercise delayed Recents returns after cancellation and last-activity exits that expose Recents without a front callback. Include landscape exits and intentional Recents controls. Report visible failures, duration, manual or automatic recovery and false recoveries separately. A recovery still counts as an occurrence. |
| 4 | Visual quality | Inspect transitions for black flashes, flicker, stale transparency and animation artefacts. Report affected trials / observed trials, duration or frames when available, and how the screen was observed. |
| 5 | Reliability | Exercise helper restart, cold start, delayed, duplicate and missing callbacks, superseded gestures, transaction failure and cleanup. Record missed acceleration, stale actions, errors, stuck transparency and recovery after interruption. |
| 6 | Resource consumption | Compare idle and active CPU, memory, wakeups, stack queries, system transactions and diagnostic I/O over matched durations or gesture counts. Record measurement overhead and compare logging levels where possible. |

## Comparison and decision

1. Before testing, name the reference build and configuration, expected outcomes, trial counts and acceptance limits. Keep a stable reference across a series. Record any change of reference and why. When limits are unknown, report the measurement and uncertainty.
2. Match device, OS, launcher, navigation settings, starting task, orientation, timings, logging and test method. Repeat the same profiles. Identify deliberate changes and distinguish physical gestures from injected input.
3. Label evidence as device observation, device telemetry, replay or synthetic test. Report counts and denominators per scenario. Keep raw private logs local. Replays can verify decisions but cannot prove visual quality, responsiveness or real-device reliability.
4. Mark each row **Pass**, **Fail**, **Inconclusive** or **Untested**. Pass requires evidence meeting the stated checks. Fail means a check failed. Inconclusive means evidence is incomplete or ambiguous. Untested means no relevant test ran. Identify missing scenarios even when other checks passed.
5. Report regressions in priority order. Keep the six results separate. A lower-priority gain cannot erase a higher-priority regression. Identify unresolved items and their next tests before recommending adoption. A partial evaluation may support further experiments but cannot establish a full pass.
