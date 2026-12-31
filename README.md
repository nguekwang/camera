# fons

A camera app for Android (Kotlin + CameraX) with Promus, the media library for a Backblaze B2 bucket, built into the same app. Requires Android 8.0 or later.

## One app, two icons

- fons: the camera (`app/`). The camera button and the lock screen camera open it too
- Promus: the media library (`promus/`, formerly the nguekwang/promus repository, brought in with its full history). See `promus/README.md`
- Both icons open the same app (package `dev.nguekwang.camera`), each in its own task. The app updates itself from this repository's GitHub releases
- The camera's folders (save folder and screenshot folder) are changed on Promus's settings screen, in the camera section

## Features

- Four modes: Photo, Snap (photos that disappear when the app is closed), Video and Audio (recording). Switch by swiping the strip of icons above the shutter sideways or by tapping an icon (no switching while recording video or audio)
- Shutter flash: when a photo or snap is taken, the whole screen turns #F3F3F3 for a moment and fades back (about 0.25 seconds), with no sound and no vibration. Video and audio do not flash
- Photo shape: the button at the top left of the preview switches photos and snaps between 3:4, 9:16 and 1:1. The preview takes the same shape, so what is seen is what is saved. Video keeps the camera's own shape
- Zoom: pinch the preview with two fingers. Tap the zoom level shown below to go back to 1.0x
- Focus: tap the preview to set focus and exposure at that point (returns to auto after 5 seconds)
- Events: the event button at the bottom left of the screen. Start event with a name creates a folder `yyyymmdd_{name}`, and photos, videos and recordings go into it. Press it again to complete the event
- Screenshots: add the Screenshot button to Quick Settings, and pressing it saves the screen at that moment as a PNG. During an event it goes into the event folder; otherwise into the folder chosen with Shots (the save folder if none is set). On Android 14 and later, the system asks for permission to record the screen every time
- Screenshot folder: choose it with the Shots button, which appears to the right of the toggle only while none is set. After that, change it on the settings screen (Promus > settings, the camera section). System screenshots (power + volume down) taken during an event are also moved into the event folder, and the rest are deleted after 7 days
- Snap list: opened with the button to the left of the toggle. It appears only when there is at least one snap
- Save folder: chosen when the first event starts. There is no folder button on the screen; change it on the settings screen (Promus > settings, the camera section)
- Double press of the power button: the app receives STILL_IMAGE_CAMERA and STILL_IMAGE_CAMERA_SECURE, which the device uses to launch the camera, so it can be set as the default camera
- QR code and barcode scanning (in Photo and Snap). URLs open in the default browser
- When launched from the lock screen, the app asks you to unlock before actions such as choosing a folder
- Audio screen: instead of the camera preview, the date and time and a waveform frame are shown from the start (the same while on standby). Recording starts and stops with the same shutter as video. The elapsed time (in 0.1-second steps) is shown in the same place and format for video and audio. The trash can at the top right deletes the file being recorded. There is no pause and no transcription
- Colors: only black, #666666 and #F3F3F3. #F3F3F3 is used only for text, symbols and the shutter flash; fills such as buttons, circles and the waveform are black and #666666
- Audio records only while the app is on screen. Going to Home or turning the screen off saves what has been recorded so far and stops
- File naming is decided in one place, app/src/main/java/dev/nguekwang/camera/FileNaming.kt

## Build

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

Tests: `./gradlew testDebugUnitTest` (Robolectric).

If Maven Central returns 429, run again with `--max-workers=1`.
Signing keys are not kept in the repository.

## Release

When `main` has a `versionName` in `app/build.gradle.kts` that has no release yet, GitHub Actions (`.github/workflows/release.yml`) publishes a signed APK `camera-{versionName}.apk` as release `v{versionName}` and makes the tag. Merging a pull request that raises `versionName` is enough; the workflow can also be run by hand from the Actions tab. Pull requests only build.

The keystore lives in the repository's Actions secret `RELEASE_KEYSTORE_BASE64` (the keystore in base64). `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` are optional and fall back to the values of the key shared by the owner's apps. It is the same key as earlier APKs, so an installed app updates in place.

The app updates itself (`SelfUpdate.kt`): when it comes to the front (at most once an hour) it reads the latest release of this repository and downloads the APK if it is newer; it installs it when the app goes to the background, so an update never cuts a recording short. The first update asks for "Install unknown apps" and one confirmation; on Android 12 and later the following ones install without asking.
