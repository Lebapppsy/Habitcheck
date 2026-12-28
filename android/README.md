# Habitcheck for Android

The web app as an installed app, with a one-row Home screen widget: one button per habit, green for yes and red for no. A tap changes today's answer.

## Install

1. On the phone, download [habitcheck.apk](https://lebapppsy.github.io/Habitcheck/android/habitcheck.apk) and open it. Android asks once to allow installing from the browser.
2. In the browser that already has your habits, tap "Saved to GitHub", then "Connect another device or browser", then "Share link", and pick Habitcheck. Type the code the browser shows.
3. Press and hold an empty place on the Home screen, choose Widgets, then Habitcheck, and drag "Today's habits" to a free row. Stretch it to the full width if needed.

## How it works

- The page is the same `index.html` as the website, bundled when the app is built. It has no network access inside the app. Storage and sync are done by the app itself (`Store.kt`, `Sync.kt`), because the widget has to work while the page is closed.
- Every change is saved on the phone first, as a full copy of all habits, and sent to `habits.json` on GitHub as soon as there is a connection. Changes made elsewhere arrive when the app is opened, after a tap on the widget, and otherwise about every 15 minutes, or later when Android is saving battery.
- `Habits.kt` is a port of `serialize`, `parse`, `merge` and the pictures in `index.html`. After changing one of those there, run `node android/tools/merge-cases.mjs` (and `pictures.mjs` for new pictures), and the tests show whether the port still does the same.
- The GitHub token is encrypted with a key from the phone's key store and is left out of Android's backups.

## Build

Needs JDK 17 or newer and the Android SDK (`ANDROID_HOME`).

    cd android
    ./gradlew testDebugUnitTest lintDebug assembleDebug

For a release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, then run `./gradlew assembleRelease` with `HABITCHECK_KEYSTORE` (the path of the key file) and `HABITCHECK_KEYSTORE_PASSWORD` set. Every version must be signed with the same key, or phones refuse to update the installed app. Copy the result from `app/build/outputs/apk/release/` to `android/habitcheck.apk`. The key is not in this repository.
