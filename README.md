# TV Home

A simple home screen and daily time limit for Android TV / Google TV (Android 8 or newer).

- A children's home page: time left is a rocket flying to the moon, and only the apps you choose are there
- Every other app is behind the PIN, under Parents > All apps; hold OK there to add or remove an app
- A separate limit for each weekday, 2 hours by default; a new day starts at 6 in the morning
- A bedtime, 22:00 by default: the TV stays locked from then until 6 in the morning, whatever time is left
- Warnings at 10 and 5 minutes, then a countdown through the last minute
- When time is up the TV leaves the app and shows a PIN screen; the PIN adds more time
- TV settings ask for the PIN too, so the limit cannot simply be switched off

The app has no internet permission. All settings stay on the TV.

## Install from a computer

1. On the TV: Settings > System > About, press OK on **Android TV OS build** seven times.
2. In Settings > System > Developer options, turn on **USB debugging** (or **Wireless debugging**).
3. On a computer on the same network, install Google's
   [platform-tools](https://developer.android.com/tools/releases/platform-tools), then run the
   following with the TV's IP address, and accept the prompt on the TV:

       adb connect TV_IP_ADDRESS
       adb install TvHome.apk

TVs that only offer Wireless debugging need `adb pair` first, with the code shown on the TV.

## Set up on the TV

1. Open **TV Home**, choose **Parents**, and create a PIN.
2. Choose **Turn on**, then switch on **TV Home time limit** in Accessibility.
3. Switch on **Use as home screen**. The Home button then opens TV Home, also on Google TV models
   that do not let you choose a home app. This needs the time limit to be on. Switch it off to get
   the TV's own home screen back.

If the TV has no such Accessibility entry, or refuses to switch it on, use the computer. This
replaces any other accessibility service that is switched on:

    adb shell settings put secure enabled_accessibility_services tv.hometimer/tv.hometimer.TimerService
    adb shell settings put secure accessibility_enabled 1

## Forgot the PIN

From the computer, `adb uninstall tv.hometimer` removes the app and the limit. For the same
reason, turn USB debugging off again if someone in the house could use it.

## Build

Needs JDK 17+ and the Android SDK (platform 34).

    ./gradlew assembleDebug testDebugUnitTest

The app is written to `app/build/outputs/apk/debug`, and pictures of each screen to
`app/build/screens`. Each computer signs debug builds with its own key, so installing a build
from another computer means uninstalling the old one first.
