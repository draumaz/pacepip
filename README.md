<img src="docs/pacepip.svg" alt="Pip, a small bird with a heart-shaped wing" width="104">

# Pacepip · Live Workouts

Start a Fitbit workout on your Pixel Watch and follow it on your Android phone. Tap the workout notification to see your timer, heart rate, calories and Active Zone Minutes. Swipe between the overview and individual readings.

<img src="docs/chip.png" alt="Status bar timer" width="23%"> <img src="docs/expanded.png" alt="Expanded live metrics" width="23%"> <img src="docs/live-update.png" alt="Notification shade" width="23%"> <img src="docs/dashboard.png" alt="Full-screen workout dashboard" width="23%">

[Watch the demo](docs/dashboard.mp4) · Screenshots and video use sample data.

## Getting started

You’ll need a paired Pixel Watch with Fitbit and a phone running Android 14 or later. The status bar timer requires Android 16 or later. We’ve tested Pacepip on a Pixel Watch 2 and Pixel 9.

Install the **phone** APK on your phone and the **wear** APK on your watch from the same [GitHub release](https://github.com/draumaz/pacepip/releases). Both apps must have the same signing certificate. See the [install guide](docs/development.md#build-and-install) for watch sideloading or building from source. Once installed, you can set up workout mirroring right on your watch without ADB.

### On your phone

1. Open **Pacepip** and tap **Notifications** → **Allow**.
2. Turn on **Live Updates** if available.

Pacepip follows your phone’s language by default. To choose English or Russian, long-press the **Pacepip** icon and open **App info** → **Language**. This leaves the language on your watch unchanged.

### On your watch

1. Open **Pacepip** and tap **Accessibility**.
2. Select **Pacepip** and turn it on. This lets Pacepip detect workouts and read the metrics visible in Fitbit.
3. Open **Fitbit Exercise**, start a workout and leave the timer visible for a few seconds. Look for the live notification on your phone.

On the phone, tap **Setup complete** to review your settings or **View workout** to open a live session. The watch can show a Pacepip Tile and a watch face complication. Both open the watch app and show setup or workout status. They never show your heart rate or workout name on a watch face.

That’s all you need. You can skip **More options**.

<details>
<summary>What’s in More options?</summary>

**Notification access** helps Pacepip identify the workout, time pauses precisely and follow a workout when Fitbit is off screen. This permission covers all watch notifications. Pacepip filters for Fitbit. If the watch has no settings switch, this optional feature requires the [ADB command](docs/development.md#build-and-install).

**Motion & energy**, **Heart rate** and **Allow background** enable backup readings when Fitbit’s numbers aren’t visible.

</details>

## During and after a workout

Pause, resume and finish in Fitbit on your watch. The timer keeps going in ambient mode. If the display dims right after Start, Pip can start timing from Fitbit’s first visible reading and resync when the stopwatch moves again. If readings stop updating, return to Fitbit’s workout screen. The title may say **Workout** when Fitbit doesn’t show the activity name.

Use the sliders button to open **Customize dashboard**. Move your most important readings to the top, choose the first page and switch between metric and imperial units. These preferences apply to the dashboard and the order and units of Live Update readings. If a favorite page is unavailable, the overview opens instead. **Keep screen on** is off by default and applies only while viewing a live, unpaused workout.

Swipe to **Heart rate** to see the chart when Pacepip has at least two readings. The chart uses samples already received during mirroring. It can have gaps. A zone label appears only if Fitbit reports it. Active Zone Minutes always come from Fitbit.

When you finish, tap **You completed a workout** to see your total time and final readings. **Done** dismisses the notification and keeps the saved result. If Pacepip missed the finish, choose **Stop mirroring** on the dashboard or watch to save the latest readings. This leaves Fitbit alone.

## Workout history

The home screen shows this week’s activity and a shortcut to your latest workout. Open **Workout history** to filter by exercise or calendar date. Monthly totals follow the filters. Tap a workout to revisit its results. Personal bests compare duration and measured distance with your earlier completed workouts of the same type. Manually stopped sessions are excluded from record comparisons.

Use the trash button to delete a local workout. Tap **Undo** to get it back. This never changes your Fitbit history.

A workout finished while disconnected can arrive after your watch reconnects. Look in the watch app for results waiting to sync. Open Pacepip on the phone to check again. Previews and earlier workouts from Fitbit aren’t imported.

### Transfer your history

1. On the old phone, open **Workout history** and use the top-right menu → **Export history**. Save the `.pacepip` file in a private location. It contains unencrypted health data.
2. On the destination phone, open the same menu → **Import history** and select the file. Existing workouts are kept. A deleted workout can be restored from an older file.
3. Check the imported results before removing any old copy. Clearing app data or uninstalling Pacepip removes the history on that device.

For ordinary updates with the same signing key, your history stays on the phone without an export.

## Quick fixes

- **No notification?** Check that the devices are connected, phone notifications are on and Pacepip is enabled in watch Accessibility. Wake the Fitbit timer page for a few seconds.
- **Only a timer?** Check Accessibility on the watch, then bring Fitbit’s workout screen to the front. Swipe through its pages to refresh different readings. Available metrics vary by workout. Pacepip recognizes English and Russian labels.
- **What does ≈ mean?** It marks a watch estimate. A dash means there’s no current reading.
- **No pause or end button?** Use Fitbit on the watch. Phone controls appear only when Fitbit makes them available.

## Privacy

Pacepip doesn’t need a separate sign-in, take screenshots or record a second workout. It sends readings through Wear OS, which may use Google’s servers when Bluetooth is unavailable. The watch queues finished workouts until the phone saves them. Pacepip stores completed summaries and the sampled heart-rate chart privately on the phone, excluded from Android backup. After deletion it keeps just the workout ID to prevent a delayed delivery from undoing your deletion. Exported files are under your control. Pacepip has no server of its own.

[Developer guide and testing notes](docs/development.md)
