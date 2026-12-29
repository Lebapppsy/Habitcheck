# Habitcheck for Android

The web app as an installed app, with two Home screen widgets. Green is yes, red is no, and a tap changes today's answer.

- **All habits (one row):** one button per habit, side by side.
- **One habit (1x1):** a single button for the habit you choose. Place it several times for several habits. To choose another habit later, press and hold the widget and tap its settings button (Android 12 or newer), or remove it and place it again.

## Install

1. On the phone, download [habitcheck.apk](https://lebapppsy.github.io/Habitcheck/android/habitcheck.apk) and open it. Android asks once to allow installing from the browser.
2. In the browser that already has your habits, tap "Saved to GitHub", then "Connect another device or browser", then "Share link", and pick Habitcheck. Type the code the browser shows.
3. Press and hold an empty place on the Home screen, choose Widgets, then Habitcheck, and drag one of the two to a free spot. The one-row widget can be stretched to the full width.

## How it works

- The page is the same `index.html` as the website, bundled when the app is built. It has no network access inside the app. Storage and sync are done by the app itself (`Store.kt`, `Sync.kt`), because the widget has to work while the page is closed.
- Every change is saved on the phone first, as a full copy of all habits, and sent to `habits.json` on GitHub as soon as there is a connection. Changes made elsewhere arrive when the app is opened, and otherwise about every 3 hours.
- To save battery, the app only runs for a moment: after a tap (taps within a few seconds are sent together), every 3 hours, and once at midnight to start the new day on the widgets.
- `Habits.kt` is a port of `serialize`, `parse`, `merge` and the pictures in `index.html`. After changing one of those there, run `node android/tools/merge-cases.mjs` (and `pictures.mjs` for new pictures), and the tests show whether the port still does the same.
- The GitHub token is encrypted with a key from the phone's key store and is left out of Android's backups.

## Build

Needs JDK 17 or newer and the Android SDK (`ANDROID_HOME`).

    cd android
    ./gradlew testDebugUnitTest lintDebug assembleDebug

For a release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, then run `./gradlew assembleRelease` with `HABITCHECK_KEYSTORE` (the path of the key file) and `HABITCHECK_KEYSTORE_PASSWORD` set. Every version must be signed with the same key, or phones refuse to update the installed app. Copy the result from `app/build/outputs/apk/release/` to `android/habitcheck.apk`. The key is not in this repository.
