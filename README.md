# Quest Dim

[English](README.md) | [한국어](README.ko.md)

<img src="assets/quest-dim-icon-1024.png" width="128" alt="Quest Dim icon">

A lightweight brightness utility for Meta Quest. Quest Dim lets you adjust the
Android system display brightness below the minimum exposed by the standard
Quest brightness slider.

> Quest Dim is an unofficial community utility. It is not affiliated with,
> endorsed by, or sponsored by Meta.

## Compatibility

Quest Dim v1.0 was tested on a **physical Meta Quest 3**. The v1.1 brightness
preview, recovery, and panel layout have been checked in the Android emulator.

Functionality is not guaranteed on other Meta Quest devices, including Quest 2,
Quest Pro, and Quest 3S, or on other VR headsets. Behavior may differ depending
on the device, Horizon OS/Android version, and the system brightness implementation.

## Screenshots

<img src="docs/screenshots/main-en.png" width="280" alt="Quest Dim 1.1 main screen with the minimum brightness control">
<img src="docs/screenshots/preview-en.png" width="280" alt="Quest Dim 1.1 brightness preview with a countdown and Keep and Revert buttons">
<img src="docs/screenshots/permission-en.png" width="280" alt="Quest Dim system access setup">

## Features

- Brightness up to level 45, with an adjustable minimum (default 5, configurable from 1 to 44)
- Night uses your minimum, Dim uses level 10 or your minimum if higher, and Meta uses level 45
- Lower brightness with a 10-second preview and automatic rollback
- Restore the previous brightness and brightness mode
- Quest-friendly custom slider with a 28dp thumb and 8dp track
- English and Korean UI
- No screen overlay, root, Shizuku, privileged ADB, network connection, account, or analytics

## Installation

1. Download the latest signed APK from GitHub Releases.
2. Sideload it to your Meta Quest.
3. Open **Quest Dim**.
4. Allow **Modify system settings** when prompted.
5. Choose a brightness level.

For a connected headset, a release APK can be installed with:

```bash
adb install -r QuestDim-v1.1.0.apk
```

## Brightness safety

Release the slider or tap a preset to try a lower level. Select **Keep brightness**
within 10 seconds to keep it. If the display goes dark, wait for the previous
brightness and mode to return. **Revert now**, Back, and leaving the app also
cancel the preview. If the app process is stopped, reopen Quest Dim to recover
the last unconfirmed change.

Select **Don’t ask again** and then **Keep brightness** to apply future changes
immediately without a countdown. To turn automatic rollback back on, open
**Minimum brightness**, enable **Show brightness confirmation**, and save.

Use **Minimum brightness** to choose a floor for the slider and presets.
Saving the floor leaves the current brightness unchanged. The lowest visible
level varies by headset, so increase the minimum if low levels make your
display go dark.

## Permission

Quest Dim requests Android's **Modify system settings** permission only to
change the local system display brightness. The permission is granted by the
user in the Android/Horizon OS settings page. The app does not use a background
workaround, root, Shizuku, or a privileged ADB connection.

## Privacy

Quest Dim does not collect, transmit, or store personal data. It has no network
permission, analytics, tracking, account, or cloud service. A previous
brightness value and your minimum brightness are stored on the device. See
[PRIVACY.md](PRIVACY.md) for details.

## Build from source

The project requires JDK 17+ and an Android SDK with Platform 36 installed.
Open the project in Android Studio or run:

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
Release artifacts must be signed with a locally held keystore; signing keys and
passwords are intentionally not part of this repository.

### Release signing

Create or select a release keystore locally, then copy
`signing.properties.example` to `signing.properties` and fill in the local
keystore path, alias, and passwords. `signing.properties` and keystore files
are ignored by Git. Run `./gradlew assembleRelease`; the signed output can then
be copied to `QuestDim-v1.1.0.apk` for a GitHub Release.

## License

[MIT](LICENSE)
