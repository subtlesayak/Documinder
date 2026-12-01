# Documinder

**Everything in date. Everything in order.**

Documinder is an offline Android document validity and renewal assistant. Android 8.0 (API 26) or newer is required.

## Editions

- **Documinder** bundles Google ML Kit's Latin-script text recognizer.
- **Documinder FOSS** bundles Tesseract4Android and the Apache-licensed English model. It uses its own app ID and encrypted vault, so it can be installed alongside Standard.

Add a manual entry or scan with the camera or Android file picker. Review the date type, printed label and page before saving. Document and application issue dates can be kept as separate fields. You can retain the file as an encrypted attachment, add it to a profile, or schedule local reminders against its expiry. Calendar, Profiles and Settings are in the bottom navigation. Manage app lock, encrypted backup and template settings from Settings.

From Overview or Documents, choose **Add document** to take a photo, import a file, add an entry manually, or start from a template. Scan review displays any dates found. If the expiry is unclear, enter it in the editor after checking the original. A template starts an editable draft with its category and reminder presets. Use the **Calendar** month view to select a day, or browse the full month as a list on compact screens.

Under Settings → Date order, choose Day first or Month first. Day first is the initial setting. Your preference controls date display, typed expiry dates, and which interpretation of an ambiguous scan appears first. Both scan interpretations remain available for confirmation.

Documinder's green theme follows Android's light or dark mode. On Android 12 or newer, Settings → Appearance can use your device's wallpaper colors. The camera keeps capture and import controls below the live preview and offers a torch when the camera supports it.

PDF imports support up to 30 pages. Android 15 and newer and Android 12–14 with SDK Extension 13 or higher can attempt text-layer extraction before OCR. Other Android versions render pages for recognition. A non-seekable PDF provider is supported for files up to 16 MiB. Retained attachments are limited to 8 MiB each, and the combined portable backup payload is limited to 24 MiB.

## Downloads

Find Standard and FOSS APKs on [GitHub Releases](https://github.com/subtlesayak/Documinder/releases). See the [changelog](CHANGELOG.md) for release changes.

## Build

Install JDK 21 and Android SDK Platform 36 with Android SDK Build Tools 36.0.0. Set `ANDROID_HOME` to the Android SDK directory or open the project in Android Studio.

```sh
./gradlew :app:assembleStandardDebug :app:assembleFossDebug \
  :app:testStandardDebugUnitTest :app:testFossDebugUnitTest \
  :app:lintStandardDebug :app:lintFossDebug
adb install -r app/build/outputs/apk/foss/debug/app-foss-debug.apk
```

On Windows, run `gradlew.bat` in place of `./gradlew`. The first build resolves public build dependencies. The installed app operates locally. Follow the [roadmap](ROADMAP.md) for release scope.

Run the device suite with `./gradlew :app:connectedFossDebugAndroidTest` or `./gradlew :app:connectedStandardDebugAndroidTest`. Grant the test edition notification permission to exercise live delivery and snooze. The suite uses synthetic fixture data.
