# LiquidFiles

A file manager for Android phones and tablets with an Apple-style glass look. It is a fork of
[Material Files](https://github.com/zhanghai/MaterialFiles) by Hai Zhang.

## Install

1. Download the `.apk` from the [latest release](../../releases/latest).
2. Open it and allow your browser or file manager to install apps.
3. Give the app "All files access" when it asks.

It needs Android 7 or newer on an ARM device. Sync also needs Syncthing running on the same device.

## Build

`./gradlew assembleDebug` with JDK 21. See [RELEASING.md](RELEASING.md) for signed releases.

## Licence

GPL-3.0, see [LICENSE](LICENSE). Added components are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The app has no analytics or telemetry.
