<img src="docs/pacepip.svg" alt="Pip, a small bird with a heart-shaped wing" width="104">

# Pacepip · Live Workouts

Start a Fitbit workout on your Pixel Watch and Pacepip shows a Live Update on your Pixel phone. Tap it to open a full-screen Material 3 Expressive dashboard with a live timer, heart rate, calories, Active Zone Minutes and other metrics available for your workout. Swipe between the overview and individual readings, with animated page indicators inspired by Pixel Launcher.

On the watch, an optional Wear OS accessibility service reads visible workout metrics directly from Fitbit, even in ambient mode. A notification listener tracks workout state and elapsed time, while passive Health Services readings provide a fallback. To conserve battery, the app groups frequent screen updates and sends readings over the Wear OS Data Layer more often while the dashboard is open. It keeps cumulative totals when you switch pages. No Google OAuth, duplicate workout recording, screenshots, additional sensor sampling or root access are required.

## Emulator preview

Android 17 shows elapsed time in the status bar. Tap the chip to expand heart rate and distance, then tap the card to open the workout dashboard. These screenshots use sample data.

<img src="docs/chip.png" alt="Status bar timer" width="23%"> <img src="docs/expanded.png" alt="Expanded live metrics" width="23%"> <img src="docs/live-update.png" alt="Notification shade" width="23%"> <img src="docs/dashboard.png" alt="Full-screen workout dashboard" width="23%">

[Watch the Live Update open the dashboard and swipe between readings](docs/dashboard.mp4) on an Android 17 emulator. Android handles the launch animation. No overlay permission is required.

Swipe horizontally between the overview and individual readings. When Fitbit shares only elapsed time, the timer fills the main view. Controls appear only when the watch offers them. Use Back or the down arrow to leave the dashboard and keep recording on the watch.

When Fitbit ends the workout, the Live Update becomes a **You completed a workout** notification. Tap it to see total time and the last available readings. If the dashboard is already open, it switches straight to results. Back leaves the notification available. **Done** closes the results and dismisses that workout’s notification. Starting another workout leaves earlier results available through their notifications. The mirror has no workout history. Losing contact with the watch alone does not count as finishing.

## Build and install

Use JDK 17 and Android SDK 37.2. The phone supports Android 14 and later, with promoted notifications on Android 16 and later. The watch targets Wear OS API 36 and supports API 30 and later.

```sh
./gradlew assembleDebug lintDebug testDebugUnitTest
adb devices -l
adb -s "$PHONE" install -r phone/build/outputs/apk/debug/phone-debug.apk
adb -s "$WATCH" install -r wear/build/outputs/apk/debug/wear-debug.apk
```

Set PHONE and WATCH to the serials of the intended Pixel devices first. Both apps must share an application ID and signing key. Debug builds use xyz.draumaz.workout.debug.

1. On the phone, open Pacepip and enable notifications and Live Updates. Preview workout is a self-contained demo that never sends watch commands.
2. Open Pacepip on the watch. Notification access is broad. Only enable it if you're comfortable with the app receiving system notification events. The listener filters by package before reading content. Tap **Set up** if available. If your watch lacks a notification access settings screen, tap **ADB command**. With only the watch connected to ADB, enter the displayed command on your computer as one line. If multiple devices are connected, insert `-s "$WATCH"` after `adb`. The watch displays the command for the installed build. The examples below use the debug build.
3. In debug builds, tap **Start demo** on the watch. Verify the phone timer, notification tap, pause, resume and end confirmation. End the demo before starting a Fitbit workout.

```sh
adb -s "$WATCH" shell cmd notification allow_listener xyz.draumaz.workout.debug/xyz.draumaz.workout.FitbitListener
# Revoke after testing
adb -s "$WATCH" shell cmd notification disallow_listener xyz.draumaz.workout.debug/xyz.draumaz.workout.FitbitListener
```

For a phone-only notification test, this debug-only receiver accepts a shell broadcast and posts a short-lived sample notification. Append `--ez passive true` for a walking preview with one synthetic sensor batch to check pulse expiry and retained totals. Use `--ez timer true` for an elapsed-time-only workout or `--ez compact true` for a session without readings.

```sh
adb -s "$PHONE" shell am broadcast -n xyz.draumaz.workout.debug/xyz.draumaz.workout.PreviewReceiver
```

For a debug-only completion test, use the following two broadcasts within 25 seconds. Open the live dashboard before the second broadcast to check the in-place transition, or leave it closed to test opening results from the notification.

```sh
adb -s "$PHONE" shell am broadcast -n xyz.draumaz.workout.debug/xyz.draumaz.workout.PreviewReceiver --ez live true
adb -s "$PHONE" shell am broadcast -n xyz.draumaz.workout.debug/xyz.draumaz.workout.PreviewReceiver --ez complete true
```

## Optional Fitbit screen readings

On the watch, enable notification access first. Open Pacepip → Accessibility and enable **Pacepip** in the watch accessibility settings. Return to the Fitbit exercise screen. To opt out, turn off Pacepip in the same settings.

During an active Fitbit exercise the service reads visible labels from `com.fitbit.FitbitMobile`. It uses English and Russian descriptions, nearby labels and units. Metrics depend on the workout and page. Heart rate, calories, Active Zone Minutes, distance, steps, pace, speed, cadence, elevation gain, laps and floors have parsers. Distances and speeds display in metric units. Active Zone Minutes come directly from Fitbit. The notification stopwatch remains the time source.

The service checks once on connection, workout start or resume, then coalesces Fitbit events into at most one read per second while interactive or every three seconds while noninteractive. There is no screen polling, wake lock, screenshot capture, gesture injection or sign-in. Only recognized numeric fields and sample times accompany the existing workout messages. The service does not send screen text. A visible control by itself cannot trigger a command.

Visit other Fitbit metric pages to populate additional readings. The mirror keeps totals for this session in memory through page switches and pauses. If another app covers Fitbit or ambient mode stops delivering updates, live fields expire after 25 seconds and available fallback readings take over. No hidden page is opened automatically.

### Pixel Watch 2 observations

In a Russian-language aerobics workout, the Pixel 9 received heart rate, calories and Active Zone Minutes from the watch. On the main metrics page, about 17–18 accessibility callbacks per second while awake produced one read per second. During a swipe the service grouped up to 65 callbacks into one read. In ambient mode all three metrics remained readable and wall-clock gaps between reads were about 3–13 seconds. Handler delays use uptime, so sleeping can extend these gaps. These are observations from one session with wireless debugging enabled. Battery impact has not been measured.

A second page exposed a recognizable pulse without calories or zone minutes. Visit the main metrics page again to refresh those totals. Distance, speed, pace and steps still need a walking or running session for device validation. The aerobics notification had no actions.

## Optional passive readings

Open Pacepip on the watch and scroll down after enabling notification access. **Motion & energy** requests activity recognition for estimated steps, distance and calories. **Heart rate** and the separate **Allow background** step let Wear Health Services deliver heart rate while Fitbit is in front. Grant only the sources you want. Use **App settings** to review or revoke access. Without either source the original Fitbit notification mirror still works.

The watch checks passive capabilities at runtime and subscribes only during a detected, unpaused Fitbit workout. Demos never subscribe. The watch does not start another exercise, turn on GPS, request a wake lock or force sensor flushes. Fitbit readings have priority while fresh. Health Services may batch samples for longer than the 25-second display window, particularly in ambient mode. A heartbeat never refreshes the age of a measurement. Supported metrics have reserved slots. A dash indicates no current reading. After 25 seconds heart rate clears, while cumulative estimates retain their original timestamp and show their age until the next batch or the end of the session.

- Heart rate comes from the most recent valid sample. Values flagged as unreliable or off-wrist are ignored.
- For walks and runs, the watch adds steps and distance intervals received since monitoring began. Intervals crossing a start or resume are excluded. Average pace uses elapsed time and distance.
- Energy uses differences between daily calorie readings, including resting expenditure. The first sample, a resume or a counter reset establishes a new baseline.
- The ≈ symbol marks estimates. Late starts, missing intervals and process restarts can cause undercounting. These figures may differ from Fitbit's session totals.

The watch anchors elapsed time to Fitbit’s stopwatch using Android’s monotonic clock, which includes deep sleep. It sends session changes immediately and schedules a heartbeat every ten seconds during a real workout. Sleep may delay delivery. An existing sensor or accessibility callback can send an overdue heartbeat without waking the watch. The next snapshot includes the entire active interval, even if the phone has already reached its 25-second offline limit. With the dashboard open, the viewing phone can receive additional samples at two-second intervals. This request expires after 30 seconds unless renewed. The listener schedules no heartbeats while idle.

## Emulator checks

The shared unit tests cover sample age, source priority, interval overlap, pauses and counter resets. The Wear instrumentation suite feeds synthetic Android Health Services data through the parser and shared decoder. Its registration test requires a dedicated Wear OS emulator with activity recognition granted. Set `WEAR_AVD` to the emulator serial and run the following on that emulator only.

```sh
./gradlew :wear:assembleDebug :wear:assembleDebugAndroidTest
adb -s "$WEAR_AVD" install -r wear/build/outputs/apk/debug/wear-debug.apk
adb -s "$WEAR_AVD" install -r wear/build/outputs/apk/androidTest/debug/wear-debug-androidTest.apk
adb -s "$WEAR_AVD" shell pm grant xyz.draumaz.workout.debug android.permission.ACTIVITY_RECOGNITION
adb -s "$WEAR_AVD" shell am instrument -w xyz.draumaz.workout.debug.test/androidx.test.runner.AndroidJUnitRunner
```

## Fitbit test matrix

Start with a manual walk or run, then try strength training. Compare watch and phone at start, while moving, paused, resumed and finished. Repeat with ambient mode, screen off and another watch app in front. Check the system chip, redacted lock-screen version, dashboard dismissal, later reconnection and a second session. Android controls notification promotion and how much private content is visible on the lock screen.

```sh
adb -s "$WATCH" shell pm list packages | grep -Ei 'fitbit|fitness|health'
adb -s "$WATCH" logcat -s WorkoutProbe:D WorkoutAccess:D
```

WorkoutAccess reports grouped event counts, time between scans in milliseconds of uptime, interactive state, node count, matched field names and recognized controls. The phone logs changes to the set of received Fitbit fields. The debug probe prints the source package, field names, workout category and recognized controls. Passive diagnostics include supported types, batch size, callback gap and newest sample age in milliseconds. They omit raw values. Compare the same walking route with optional permissions off and on. Measure battery over repeated equal-length runs with consistent display settings and wireless debugging disconnected. Collect logs after reconnecting. Avoid collecting unrelated notification contents. Compare recognized controls with the watch UI before trying them on a disposable workout. An acknowledgement means the watch dispatched a Fitbit action. Watch state changes only after Fitbit updates its notification. An end action may require further confirmation on the watch.

## Data and constraints

The watch observes ongoing notifications from Fitbit packages. It recognizes the workout category and Fitbit’s WhsService channel regardless of language. Common English and Russian titles map to workout types. Other workout titles are preserved when available. The tested notification used a Wear OS Ongoing Activity stopwatch named `elapsedTime` and provided no other readings or controls. No duplicate exercise recording, independent sensor sampling or Shizuku access is used. The app keeps workout state in memory and sends snapshots and immediate commands over the Wear OS Data Layer, which can use Google infrastructure when Bluetooth is unavailable. No application backend or workout history is used.

A watch heartbeat refreshes session connectivity independently of metric timestamps. After 25 seconds without an update the phone stops the timer, disables commands and removes the notification. The dashboard clears after 90 seconds. Reopening the phone app requests the current watch state. No end command is persisted or retried. The watch rejects commands for the wrong session, stale requests and actions its current notification does not offer.

The companion depends on a recognizable ongoing Fitbit notification to identify the session. A hidden field or missing action needs further device investigation. A silent watch, a disconnected listener or a killed process may delay updates.
