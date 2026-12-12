# Wi-Fi Data Guard (native Android, Kotlin + Jetpack Compose)

Counts your daily Wi-Fi traffic in the background and alerts you at a warning limit and at a maximum limit,
on top of any app (Facebook, YouTube, ...), with sound, pop-up, and a one-tap shortcut to the Wi-Fi panel.

## Build the APK with GitHub (no Android Studio needed)
1. Delete the old Capacitor files from your repo (or create a new repo) and copy ALL files of this project into it.
2. `git add . && git commit -m "native app" && git push`
3. GitHub > Actions > "Build APK" > open the latest run > Artifacts > download `WifiDataGuard-APK`.
4. Unzip, copy `app-debug.apk` to the phone, install (allow "install unknown apps").
5. Open the app once, allow notifications, then use the Action tab > Permissions to fix anything amber.
