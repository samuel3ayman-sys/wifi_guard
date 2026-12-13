# Wi-Fi Data Guard 1.1 (native Android, Kotlin + Jetpack Compose)

## Build the APK with GitHub
1. Copy ALL files of this project into your repo (replace the old ones) and push to `main`.
2. GitHub > Actions > "Build APK" > latest run > Artifacts > `WifiDataGuard-APK`.
3. FIRST install of this version: uninstall the current app once (the signing key changed).
   From now on every new build installs over the old one and keeps your settings.

## Tabs
- Dashboard: usage ring, 7-day chart, monitoring switch, unblock button when VPN block is active.
- Limits: type warning / maximum, press **Save limits**.
- Action: alerts, pop-up, sounds (your limit.mp3 / max_limit.mp3 built in, or any sound/file from the phone),
  stop method (Wi-Fi control / Accessibility / VPN block / open settings), wait time, repeat, preview buttons.
- Settings: light / dark / system, start on boot, permissions, Xiaomi tips, reset.
