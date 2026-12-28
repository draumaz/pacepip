# Workout

Pixel phone companion for workouts recorded with Fitbit on Wear OS. This is an initial device investigation build. The local preview and watch demo use synthetic data. On a Pixel Watch 2, the listener detected an active aerobics session and sent its elapsed time to a promoted notification on a Pixel 9.

## Emulator preview

Android 17 shows elapsed time in the status bar. Tap the chip to expand heart rate and distance, then tap the card to open the workout dashboard. These screenshots use sample data.

<img src="docs/chip.png" alt="Status bar timer" width="23%"> <img src="docs/expanded.png" alt="Expanded live metrics" width="23%"> <img src="docs/live-update.png" alt="Notification shade" width="23%"> <img src="docs/dashboard.png" alt="Workout modal" width="23%">

[Watch the floating dashboard open from a notification](docs/dashboard.mp4) on an Android 17 emulator.

## Notification animation

The dashboard uses Hearth’s Quick Settings motion. The card expands over 320 ms and closes over 210 ms. If Android supplies no tap bounds, it grows from the center at 76% scale.

By default Android also animates the notification into an activity, which can briefly fill the screen. To skip that launch, open **Workout → Setup → Floating dashboard**, select **Workout** in Settings and enable **Display over other apps**. This optional permission allows drawing over other apps. Workout uses it to show the dashboard directly after a notification tap on an unlocked phone. Android still controls how quickly the notification shade closes.

Return to Workout after changing access, then tap a fresh workout notification to test. The in-app preview always uses an activity. To restore the default behavior, turn off the same permission.

## Build and install

Use JDK 17 and Android SDK 37.2. The phone supports Android 14 and later, with promoted notifications on Android 16 and later. The watch targets Wear OS API 36 and supports API 30 and later.

```sh
./gradlew assembleDebug lintDebug testDebugUnitTest
adb devices -l
adb -s "$PHONE" install -r phone/build/outputs/apk/debug/phone-debug.apk
adb -s "$WATCH" install -r wear/build/outputs/apk/debug/wear-debug.apk
```

Set PHONE and WATCH to the serials of the intended Pixel devices first. Both apps must share an application ID and signing key. Debug builds use xyz.draumaz.workout.debug.

1. On the phone, open Workout and enable notifications and Live Updates. Preview workout is a self-contained demo that never sends watch commands.
2. Open Workout on the watch. Notification access is broad. Only enable it if you're comfortable with the app receiving system notification events. The listener filters by package before reading content. On Wear builds without a settings screen, use the targeted command below.
3. Start demo on the watch. Verify the phone timer, notification tap, pause, resume and end confirmation. End the demo before starting a Fitbit workout.

```sh
adb -s "$WATCH" shell cmd notification allow_listener xyz.draumaz.workout.debug/xyz.draumaz.workout.FitbitListener
# Revoke after testing
adb -s "$WATCH" shell cmd notification disallow_listener xyz.draumaz.workout.debug/xyz.draumaz.workout.FitbitListener
```

For a phone-only notification test, this debug-only receiver accepts a shell broadcast and posts a short-lived sample notification.

```sh
adb -s "$PHONE" shell am broadcast -n xyz.draumaz.workout.debug/xyz.draumaz.workout.PreviewReceiver
```

## Fitbit test matrix

Start with a manual walk or run, then try strength training. Compare watch and phone at start, while moving, paused, resumed and finished. Repeat with ambient mode, screen off and another watch app in front. Check the system chip, redacted lock-screen version, modal dismissal, later reconnection and a second session. Android controls notification promotion and how much private content is visible on the lock screen.

```sh
adb -s "$WATCH" shell pm list packages | grep -Ei 'fitbit|fitness|health'
adb -s "$WATCH" logcat -s WorkoutProbe:D
```

The debug probe prints the source package, field names, workout category and recognized controls. Avoid collecting unrelated notification contents. Compare recognized controls with the watch UI before trying them on a disposable workout. An acknowledgement means the watch dispatched a Fitbit action. Watch state changes only after Fitbit updates its notification. An end action may require further confirmation on the watch.

## Data and constraints

The watch observes ongoing notifications from Fitbit packages. It recognizes the workout category and Fitbit’s WhsService channel regardless of language. Common English and Russian titles map to workout types. Other workout titles are preserved when available. The tested notification used a Wear OS Ongoing Activity stopwatch named `elapsedTime` and provided no other readings or controls. No duplicate exercise recording, independent sensor sampling, Accessibility or Shizuku access is used. The app keeps workout state in memory and sends snapshots and immediate commands over the Wear OS Data Layer, which can use Google infrastructure when Bluetooth is unavailable. No application backend or workout history is used.

A watch heartbeat refreshes session connectivity independently of metric timestamps. After 25 seconds without an update the phone stops the timer, disables commands and removes the notification. The dashboard clears after 90 seconds. Reopening the phone app requests the current watch state. No end command is persisted or retried. The watch rejects commands for the wrong session, stale requests and actions its current notification does not offer.

The companion depends on Fitbit exposing data in an accessible ongoing notification. A hidden field or missing action needs further device investigation. A silent watch, a disconnected listener or a killed process may delay updates.
