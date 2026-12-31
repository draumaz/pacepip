<img src="docs/pacepip.svg" alt="Pip, a small bird with a heart-shaped wing" width="104">

# Pacepip · Live Workouts

Start a Fitbit workout on your Pixel Watch and follow it on your Android phone. Tap the workout notification to see your timer, heart rate, calories and Active Zone Minutes. Swipe between the overview and individual readings.

<img src="docs/chip.png" alt="Status bar timer" width="23%"> <img src="docs/expanded.png" alt="Expanded live metrics" width="23%"> <img src="docs/live-update.png" alt="Notification shade" width="23%"> <img src="docs/dashboard.png" alt="Full-screen workout dashboard" width="23%">

[Watch the demo](docs/dashboard.mp4) · Screenshots and video use sample data.

## Getting started

You’ll need a paired Pixel Watch with Fitbit and a phone running Android 14 or later. The status bar timer requires Android 16 or later. We’ve tested Pacepip on a Pixel Watch 2 and Pixel 9.

Pacepip needs an app on each device. There’s no packaged GitHub release yet. To install it today, follow the [build and install guide](docs/development.md#build-and-install). Some watches also need a computer for a one-time permission step.

### On your phone

1. Open **Pacepip** and tap **Notifications** → **Allow**.
2. Turn on **Live Updates** if available.
3. Tap **Preview workout** to try the dashboard with sample data.

### On your watch

1. Open **Pacepip** and tap **Set up** to allow notification access. This permission covers all watch notifications. Pacepip filters for Fitbit to detect workouts and read the timer.
2. To see Fitbit’s live readings, tap **Accessibility**, select **Pacepip** and turn it on. This optional permission lets Pacepip read the numbers on Fitbit’s workout screen.
3. For backup readings, you can also allow **Motion & energy**, **Heart rate** and **Allow background**.

<details>
<summary>I see ADB command instead of Set up</summary>

Your watch doesn’t offer a notification access switch. Connect the watch to a computer using Android Debug Bridge (ADB). With only the watch connected to ADB, tap **ADB command** in Pacepip, enter the displayed command as one line in your computer’s terminal, then tap **Done** on the watch.

[See the setup commands for multiple devices](docs/development.md#build-and-install)

</details>

## During and after a workout

Start and end your workout in **Fitbit Exercise** on your watch. Pacepip starts automatically. You can close the dashboard without stopping the workout.

When you finish, tap **You completed a workout** to see your total time and final readings. **Back** keeps the notification for later. **Done** closes the results and dismisses it. Fitbit keeps your workout history.

## Quick fixes

- **No notification?** Check that the devices are connected, phone notifications are on and Pacepip has notification access on the watch.
- **Only a timer?** Check Accessibility on the watch, then bring Fitbit’s workout screen to the front. Swipe through its pages to refresh different readings. Available metrics vary by workout. Pacepip recognizes English and Russian labels.
- **What does ≈ mean?** It marks a watch estimate. A dash means there’s no current reading.
- **No pause or end button?** Use Fitbit on the watch. Phone controls appear only when Fitbit makes them available.

## Privacy

Pacepip doesn’t need a separate sign-in, take screenshots or record a second workout. It sends readings through Wear OS, which may use Google’s servers when Bluetooth is unavailable. Pacepip has no server or workout history of its own.

[Developer guide and testing notes](docs/development.md)
