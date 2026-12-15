# Countdown

An Android app for countdowns, tasks, focus sessions and progress tracking, with a customizable home-screen widget.

## Download

**[Download Countdown.apk](https://github.com/Vishwanath793/countdown/releases/latest/download/Countdown.apk)**

Open it on your phone and allow installing from that source if asked. Needs Android 6.0 or newer.

## Home-screen widget

Long-press the home screen → Widgets → **Countdown**. When you add it you can choose:

- **Countdown**: a specific one, or "Next upcoming" to follow whichever is next
- **Style**: Days · D·H·M · Live (ticking seconds) · Percent
- **Background**: Dark, Black, Light or the countdown's color, with adjustable opacity
- **Color**, **corners**, **text size**
- **Show**: name, date, progress bar
- **When tapped**: open the countdown, or reopen the widget settings

On Android 12+ you can also long-press the widget to customize it again.

## Building

No Gradle: the APK is built directly with `aapt`, `javac`, `d8`, `zipalign` and `apksigner`.

- Windows: `powershell -ExecutionPolicy Bypass -File build.ps1` (expects a JDK 17 and Android SDK in `C:\Users\DELL\android-build`, or set `ANDROID_BUILD`)
- Linux: `./build.sh`

The output is `build/Countdown.apk`. A signing key (`keystore.jks`) is created on first build if none exists; it is not part of this repo.
