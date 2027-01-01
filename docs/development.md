# Developing Pacepip

[Back to Pacepip](../README.md)

## Build and install

### Install a release

Download both APKs from the same [release](https://github.com/draumaz/pacepip/releases). Install the phone APK on Android and sideload the wear APK onto the paired watch. On a computer with Android platform tools, run these commands from the download directory. Check the device models and set `PHONE` and `WATCH` to their respective ADB serials first.

```sh
adb devices -l
adb -s "$PHONE" install -r pacepip-v1.0.0.apk
adb -s "$WATCH" install -r pacepip-wear-v1.0.0.apk
```

Updating in place keeps your history. If Android reports a signature mismatch, stop and check which build you installed previously. Uninstalling removes your local history. After installation, follow [Getting started](../README.md#getting-started). Wireless debugging can be turned off.

### Build release APKs

Use JDK 17, Android SDK 37.2 and Build Tools 37.0.0. Set `ANDROID_HOME` to the SDK directory. Copy [keystore.properties.template](../keystore.properties.template) to the ignored `keystore.properties` in the project root and fill in the four signing fields. Keep the keystore outside the checkout. Alternatively, set `PACEPIP_STORE_FILE`, `PACEPIP_STORE_PASSWORD`, `PACEPIP_KEY_ALIAS` and `PACEPIP_KEY_PASSWORD`. Without credentials Gradle builds unsigned APKs, which the packaging script will reject.

```sh
./gradlew clean lintDebug lintRelease testDebugUnitTest :phone:assembleRelease :wear:assembleRelease
./scripts/package-release.sh
```

Keep both version names and codes in sync. Add a changelog under `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and tag the release with its version number, such as `1.0.0`. Both modules use R8 and resource shrinking. The script checks the package, versions, R8 mapping headers, signatures and APK alignment, then writes the signed pair and checksums under `dist/`. Pass a directory under the ignored `dist/` tree to keep test pairs separate, for example `./scripts/package-release.sh dist/candidates/1.0.1`. The checks include the capability arrays that Wear OS discovers by name. Keep each module’s `build/outputs/mapping/release/mapping.txt` privately with the corresponding build for crash reports.

### Build for development

Use JDK 17 and Android SDK 37.2. The phone supports Android 14 and later, with promoted notifications on Android 16 and later. The watch targets Wear OS API 36 and supports API 30 and later.

```sh
./gradlew assembleDebug lintDebug testDebugUnitTest
adb devices -l
adb -s "$PHONE" install -r phone/build/outputs/apk/debug/phone-debug.apk
adb -s "$WATCH" install -r wear/build/outputs/apk/debug/wear-debug.apk
```

Set PHONE and WATCH to the serials of the intended Pixel devices first. Both apps must share an application ID and signing key. Debug builds use xyz.draumaz.workout.debug.

1. On the phone, open Pacepip and enable notifications and Live Updates.
2. On the watch, choose **Accessibility** in Pacepip and enable Pacepip in Settings. Start an exercise in Fitbit and keep the timer visible through several ticks. Verify the phone receives readings, then finish in Fitbit and check **Workout history**.
3. In debug builds, tap **Start demo** on the watch. Verify the phone timer, notification tap, pause, resume and end confirmation. End the demo before starting a Fitbit workout. Demos do not enter workout history.

Optional notification access is under **More options** on the watch. Only enable it if you're comfortable with the app receiving system notification events. The listener filters by package before reading content. Tap **Set up** if available. If your watch lacks a notification access settings screen, tap **ADB command**. With only the watch connected to ADB, enter the displayed command on your computer as one line. If multiple devices are connected, insert `-s "$WATCH"` after `adb`. The watch displays the command for the installed build. The examples below use the debug build.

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

## Fitbit screen readings

Open Pacepip → Accessibility and enable **Pacepip** in the watch accessibility settings. Return to the Fitbit exercise screen. To opt out, turn off Pacepip in the same settings.

During an active Fitbit exercise the service reads visible labels from `com.fitbit.FitbitMobile`. It uses English and Russian descriptions, nearby labels and units. Metrics depend on the workout and page. Heart rate, calories, Active Zone Minutes, distance, steps, pace, speed, cadence, elevation gain, laps and floors have parsers. Metric units are the default. The phone can display miles, mph, pace per mile and feet. The stored units are unchanged. Active Zone Minutes come directly from Fitbit. With notification access, the Wear OS stopwatch takes priority. Otherwise Pacepip normally confirms two successive timer advances alongside workout fields and anchors the result to elapsed realtime.

While the watch is interactive, events from Fitbit’s MainActivity can bring the next read forward for two seconds after it opens or the timer returns to that known window. This covers both the Start screen and brief summaries. Entry into a new `NoSwipeActivity` can bring forward one read to catch the initial timer. These reads stay at least 200 ms apart and require events. The window ID alone cannot start or end a workout.

A visible **Start** or **Начать** control with a single recognized exercise name supplies a candidate in any Fitbit activity. Multiple recognized names, even within one description, are ambiguous. The workout window must open within 15 seconds. If the display dims immediately, that window can retain the selection for up to five minutes while awaiting a timer consistent with the launch. Confirmation consumes the selection. A different workout window, a conflicting exercise, a menu, a summary or manual dismissal clears it.

For a named launch, a real `NoSwipeActivity` event in a new window can confirm an early start. Within five seconds of entry the screen must show energy, Active Zone Minutes and one near-zero stopwatch reading (0–3 seconds) separate from the local clock. A Start control, a paused screen or an ambiguous reading blocks this shortcut. This covers a display dimming before the first timer tick. The first reading anchors a provisional timer that can be off by a second or two. Fitbit’s first confirmed advancing duration replaces that estimate in either direction.

If the activity event is missing and the display dims, two readings at least two elapsed seconds apart in the first 30 seconds can still confirm a named launch. Both must expose energy and Active Zone Minutes. The first timer must be near zero, and its advance must agree with elapsed realtime. This tolerates a delay between ambient updates. A frozen timer alone or a minute rollover cannot confirm a start. Wake the timer for a few seconds if Fitbit stops exposing its duration.

The service checks on connection, workout start or resume and promptly on return to the Fitbit summary. It groups ordinary Fitbit events into at most one read per second while interactive or every three seconds while noninteractive. There is no screen polling, wake lock, screenshot capture, gesture injection or sign-in. Workout messages include recognized metrics, sample times, the workout type when known and session state. The service does not send screen text. A visible control by itself cannot trigger a command.

Visit other Fitbit metric pages to populate additional readings. The mirror keeps totals for this session in memory through page switches and pauses. If another app covers Fitbit or ambient mode stops delivering updates, live fields expire after 25 seconds and available fallback readings take over. No hidden page is opened automatically.

### Pixel Watch 2 observations

In a Russian-language aerobics workout, the Pixel 9 received heart rate, calories and Active Zone Minutes from the watch. On the main metrics page, about 17–18 accessibility callbacks per second while awake produced one read per second. During a swipe the service grouped up to 65 callbacks into one read. In ambient mode all three metrics remained readable and wall-clock gaps between reads were about 3–13 seconds. Handler delays use uptime, so sleeping can extend these gaps. These are observations from one session with wireless debugging enabled. Battery impact has not been measured.

A second page exposed a recognizable pulse without calories or zone minutes. Visit the main metrics page again to refresh those totals. Distance, speed, pace and steps still need a walking or running session for device validation. The aerobics notification had no actions.

### Can accessibility replace notification access?

We tested a separate Fitbit-only accessibility service during two Aerobics sessions on a Pixel Watch 2. It had no notification listener or sensor permissions. These observations informed the default setup without notification access.

- Fitbit showed `NoSwipeActivity` before the workout too. Confirm a start with workout metrics and an advancing duration. The same screen includes a wall clock. Neither session exposed a reliable workout name on the active screen.
- The pause control changed from `приостановить` to `возобновить`. Ambient mode also exposed `приостановлено`. While running, the displayed duration froze for over two minutes in ambient mode as metrics kept updating. Advance elapsed time locally with a monotonic clock and resync from the interactive display. To correct a missed pause, the clock requires two consecutive confirmed interactive durations that agree on the discrepancy. A single stray or frozen reading cannot shorten it.
- A 25-second visit to the watch face produced no Fitbit events. Returning restored the same workout window with the correct duration. Silence alone cannot distinguish a background workout from one that ended.
- Both finishes returned to Fitbit’s `MainActivity` with a summary and exercise menu. Test this combination across workout types before trusting it as an end signal. The service received no `TYPE_NOTIFICATION_STATE_CHANGED` events for workout start or finish.

A recognized report or exercise menu in Fitbit’s main activity ends a screen-based session. **Stop mirroring** saves a manually marked result without commanding Fitbit. After five minutes with no workout screen evidence, regular broadcasts and passive updates suspend to conserve power. Returning to the metrics screen can restart updates.

In a follow-up test of the release builds with watch notification access disabled, the Pixel 9 displayed the Aerobics session as **Workout**. The timer continued in ambient mode, stopped on pause, resumed and switched to results on finish. We confirmed the summary appeared in phone history.

## Optional passive readings

Open Pacepip on the watch and open **More options**. **Motion & energy** requests activity recognition for estimated steps, distance and calories. **Heart rate** and the separate **Allow background** step let Wear Health Services deliver heart rate while Fitbit is in front. Grant only the sources you want. Use **App settings** to review or revoke access. Without either source the original Fitbit notification mirror still works.

The watch checks passive capabilities at runtime and subscribes only during a detected, unpaused Fitbit workout. Demos never subscribe. The watch does not start another exercise, turn on GPS, request a wake lock or force sensor flushes. Fitbit readings have priority while fresh. Health Services may batch samples for longer than the 25-second display window, particularly in ambient mode. A heartbeat never refreshes the age of a measurement. Supported metrics have reserved slots. A dash indicates no current reading. After 25 seconds heart rate clears, while cumulative estimates retain their original timestamp and show their age until the next batch or the end of the session.

- Heart rate comes from the most recent valid sample. Values flagged as unreliable or off-wrist are ignored.
- For walks and runs, the watch adds steps and distance intervals received since monitoring began. Intervals crossing a start or resume are excluded. Average pace uses elapsed time and distance.
- Energy uses differences between daily calorie readings, including resting expenditure. The first sample, a resume or a counter reset establishes a new baseline.
- The ≈ symbol marks estimates. Late starts, missing intervals and process restarts can cause undercounting. These figures may differ from Fitbit's session totals.

The watch anchors elapsed time to Fitbit’s stopwatch using Android’s monotonic clock, which includes deep sleep. It sends session changes immediately and schedules a heartbeat every ten seconds during a real workout. Sleep may delay delivery. An existing sensor or accessibility callback can send an overdue heartbeat without waking the watch. The next snapshot includes the entire active interval, even if the phone has already reached its 25-second offline limit. With the dashboard open, the viewing phone can receive additional samples at two-second intervals. This request expires after 30 seconds unless renewed. The listener schedules no heartbeats while idle.

## Local regression checks

Run `./gradlew testDebugUnitTest` with JDK 17. The phone and watch JVM suites use Robolectric with Android 15, including native Compose rendering. The shared tests use plain JUnit. Test data is synthetic. The watch Tile and complication display coarse state and request updates only when that state changes. They do not request periodic refreshes.

For a signing-key migration, first build the new code using the **existing** certificate and update in place. Export and check the archive before moving to a build signed with another key. Android will reject an in-place update between those certificates. Do not uninstall as part of the update procedure. The phone and watch always need matching signatures for Data Layer communication.

### 1.0.1 device checks

- On the phone, scroll Home, **Workout history** and **Customize dashboard** with gesture and three-button navigation. Content should pass behind the navigation bar and the last control should scroll fully above it. Check **Done** on a compact results screen and **Undo** after deleting a test entry.
- With touch feedback enabled, check for one light tap on phone and watch buttons, including **More options** and dialog actions. In **Customize dashboard**, compare switching on and off. Scrolling, disabled reorder arrows and incoming workout updates should stay quiet. Check that turning off system touch feedback silences Pacepip, then restore the original setting.
- On the phone, open **App info** → **Language** for Pacepip. Switch between English and Russian, check the home screen and a saved workout, then return to the system default. Keep the watch language unchanged.
- Keep watch notification access off. Check launch via the Fitbit Exercise tile, pause and resume, a visit to the watch face, ambient mode and a normal finish. Check live and saved readings, the chart and localized labels.
- On a short disposable test, let the phone and watch disconnect, finish in Fitbit and reconnect. Check the results queue clears and a single entry arrives. A second workout must retain its own Live Update.
- Choose a preferred metric, rearrange the list, rotate the screen, check large text, and verify screen-on behavior during pause and after minimizing.
- Check the Pacepip Tile, the short and long complication, opening the watch app, and manual stop confirmation. Verify that backing out of the dialog leaves mirroring running.
- Use a test archive for transfer. Verify duplicate imports add zero rows, a damaged archive changes nothing, and deleting a workout followed by Undo restores the graph.

## Emulator checks

Run the phone history test on a dedicated phone emulator. It verifies duplicate handling, ordering, deletion, and the exclusion of active sessions and demos.

```sh
./gradlew :phone:assembleDebug :phone:assembleDebugAndroidTest
adb -s "$PHONE_AVD" install -r phone/build/outputs/apk/debug/phone-debug.apk
adb -s "$PHONE_AVD" install -r phone/build/outputs/apk/androidTest/debug/phone-debug-androidTest.apk
adb -s "$PHONE_AVD" shell am instrument -w xyz.draumaz.workout.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The shared unit tests cover sample age, source priority, interval overlap, pauses and counter resets. The Wear instrumentation suite feeds synthetic Android Health Services data through the parser and shared decoder. Its registration test requires a dedicated Wear OS emulator with activity recognition granted. Set `WEAR_AVD` to the emulator serial and run the following on that emulator only.

```sh
./gradlew :wear:assembleDebug :wear:assembleDebugAndroidTest
adb -s "$WEAR_AVD" install -r wear/build/outputs/apk/debug/wear-debug.apk
adb -s "$WEAR_AVD" install -r wear/build/outputs/apk/androidTest/debug/wear-debug-androidTest.apk
adb -s "$WEAR_AVD" shell pm grant xyz.draumaz.workout.debug android.permission.ACTIVITY_RECOGNITION
adb -s "$WEAR_AVD" shell am instrument -w xyz.draumaz.workout.debug.test/androidx.test.runner.AndroidJUnitRunner
```

## Fitbit test matrix

With watch notification access off, launch Aerobics from the Exercise tile at normal speed and leave the timer visible for at least 15 seconds. Check the activity name and icon on the phone, then the dashboard, results notification and history. Repeat after backing out of the Aerobics Start page and choosing Walking. A missing or ambiguous Start page should leave the title as **Workout**.

Repeat with the display dimming immediately after Start. Leave it dim for 20 seconds and observe the phone. If no Live Update appears, wake the timer. Check that the same exercise name survives the delay, that the running time includes the ambient interval and that there is a single saved result.

On the Pixel Watch 2 with Fitbit in Russian, the tile launch showed both Aerobics and Walking in the menu, then a nearly empty `MainActivity`. Content changes in that same window exposed Aerobics and a Start control naming Aerobics before `NoSwipeActivity`. No click or selection event was observed. The phone showed Aerobics live and on completion with notification access off. One quick exit missed the summary and needed Stop mirroring. After retaining the menu window ID across the timer transition, a 19-second workout finished automatically and appeared as Aerobics in history. A separate test lasting under four seconds did not trigger mirroring.

Start with a manual walk or run, then try strength training. Compare watch and phone at start, while moving, paused, resumed and finished. Repeat with ambient mode, screen off and another watch app in front. Check the system chip, redacted lock-screen version, dashboard dismissal, later reconnection and a second session. Android controls notification promotion and how much private content is visible on the lock screen.

```sh
adb -s "$WATCH" shell pm list packages | grep -Ei 'fitbit|fitness|health'
adb -s "$WATCH" logcat -s WorkoutProbe:D WorkoutAccess:D
```

WorkoutAccess reports grouped event counts, time between scans in milliseconds of uptime, interactive state, node count and matched field names. The phone logs changes to the set of received Fitbit fields. The debug probe prints the source package, field names, workout category and recognized controls. Passive diagnostics include supported types, batch size, callback gap and newest sample age in milliseconds. They omit raw values. Compare the same walking route with optional permissions off and on. Measure battery over repeated equal-length runs with consistent display settings and wireless debugging disconnected. Collect logs after reconnecting. Avoid collecting unrelated notification contents. Compare recognized controls with the watch UI before trying them on a disposable workout. For notification controls, an acknowledgement means the watch dispatched a Fitbit action. Watch state changes only after Fitbit updates its notification. An end action may require further confirmation on the watch.

## Data and constraints

With optional notification access the watch observes ongoing notifications from Fitbit packages. It recognizes the workout category and Fitbit’s WhsService channel regardless of language. Common English and Russian titles map to workout types. Other workout titles are preserved when available. The tested notification used a Wear OS Ongoing Activity stopwatch named `elapsedTime` and provided no other readings or controls. No duplicate exercise recording, independent sensor sampling or Shizuku access is used. The app keeps live workout state in memory and sends snapshots and immediate commands over the Wear OS Data Layer, which can use Google infrastructure when Bluetooth is unavailable. The watch sends a final message for compatibility with 1.0.0 and submits an urgent DataItem at `/workout/v1/results/<UUID>`. While Play services is unavailable, a private file in the watch’s no-backup directory stages the result for replay on app or service start, query or phone reconnection. Once the Data Layer accepts the item the staging file is deleted. Live snapshots and commands are never queued.

The phone handles changed items and also reconciles pending items on query. Acknowledgement means removing the exact origin URI after a successful SQLite commit. Repeated deliveries are harmless. A delayed result has its own notification and never replaces a newer Live Update. The version 2 database keeps the version 1 workouts table, adding a table of deleted IDs to prevent resurrection on retry. Undo and deliberate imports may restore those IDs. Neither device backs up health data. The watch keeps no permanent history.

Pacepip stores at most 360 elapsed-time heart-rate points per result, progressively thinning long runs. The phone plots live samples already received. The watch adds its trace to the completed packet, including when the phone was disconnected. Zone labels require an unambiguous English or Russian description on a matching pulse reading. No age formula, extra sampling, or estimate of Active Zone Minutes is involved.

History export uses the system document picker, a versioned binary archive and a CRC32 integrity check. The file is unencrypted. Import validates record size, version, counts, identity, workout state, sample ordering and checksum. The merge commits only after the entire file validates. A bad file leaves the existing database unchanged. The archive stores no settings, permissions, secrets or signing material.

A watch heartbeat refreshes session connectivity independently of metric timestamps. After 25 seconds without an update the phone stops the timer, disables commands and removes the notification. The dashboard clears after 90 seconds. Reopening the phone app requests the current watch state. No end command is persisted or retried. The watch rejects commands for the wrong session, stale requests and actions the current session does not offer.

A hidden field or missing action needs further device investigation. A silent watch, a disconnected listener or a killed process may delay updates.
