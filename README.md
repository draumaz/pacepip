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

### On your watch

1. Open **Pacepip** and tap **Accessibility**.
2. Select **Pacepip** and turn it on. This lets Pacepip detect workouts and read the metrics visible in Fitbit.
3. Open **Fitbit Exercise**, start a workout and leave the timer visible for a few seconds. Look for the live notification on your phone.

On the phone, tap **Setup complete** to review your settings or **View workout** to open a live session.

That’s all you need. You can skip **More options**.

<details>
<summary>What’s in More options?</summary>

**Notification access** helps Pacepip identify the workout, time pauses precisely and follow a workout when Fitbit is off screen. This permission covers all watch notifications. Pacepip filters for Fitbit. If the watch has no settings switch, this optional feature requires the [ADB command](docs/development.md#build-and-install).

**Motion & energy**, **Heart rate** and **Allow background** enable backup readings when Fitbit’s numbers aren’t visible.

</details>

## During and after a workout

Pause, resume and finish in Fitbit on your watch. The timer keeps going in ambient mode. If readings stop updating, return to Fitbit’s workout screen. The title may say **Workout** when Fitbit doesn’t show the activity name.

When you finish, tap **You completed a workout** to see your total time and final readings. **Done** dismisses the notification and keeps the saved result. If Pacepip missed the finish, choose **Stop mirroring** on the dashboard or watch to save the latest readings. This leaves Fitbit alone.

## Workout history

Open **Pacepip → Workout history** on your phone. Tap a workout to revisit its results, or use the trash button to delete your local copy. This never changes your Fitbit history.

Pacepip saves the final summary when your phone receives it. Keep the devices connected through the end of your workout. Previews and older workouts from Fitbit aren’t imported. Clearing app data or uninstalling Pacepip removes your saved summaries.

## Quick fixes

- **No notification?** Check that the devices are connected, phone notifications are on and Pacepip is enabled in watch Accessibility. Wake the Fitbit timer page for a few seconds.
- **Only a timer?** Check Accessibility on the watch, then bring Fitbit’s workout screen to the front. Swipe through its pages to refresh different readings. Available metrics vary by workout. Pacepip recognizes English and Russian labels.
- **What does ≈ mean?** It marks a watch estimate. A dash means there’s no current reading.
- **No pause or end button?** Use Fitbit on the watch. Phone controls appear only when Fitbit makes them available.

## Privacy

Pacepip doesn’t need a separate sign-in, take screenshots or record a second workout. It sends readings through Wear OS, which may use Google’s servers when Bluetooth is unavailable. Pacepip stores completed summaries privately on this phone and excludes them from Android backup. It has no server of its own.

[Developer guide and testing notes](docs/development.md)
