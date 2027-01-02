# VNITAS

VNITAS is an Android app (Kotlin) for taking things in (camera, recorder, screen capture), making things (officina) and keeping them (horrea: a Backblaze B2 bucket for media, GitHub for documents). Requires Android 8.0 or later.

## One app

- One screen (`MainActivity`) with five bottom tabs that switch in place: fons (the camera), indago (saving from the web), officina (the studio), horrea (the B2 library) and temperatio (the settings). The camera button and the lock screen camera open it on fons
- One package, `dev.nguekwang.vnitas`: the camera at its top, the rest in `core/`, `data/`, `image/`, `playback/`, `studio/` and `ui/`. One `App`, one theme (`Theme.VNITAS`, `VNITASTheme` in Compose), one `Fixed` (English, dark, YYYY-MM-DD HH:MM:SS)
- One Gradle module, `app`: code, resources and one manifest in `app/src/main/`, tests in `app/src/test/`, the Room schemas in `app/schemas/`. More on the library in `docs/library/README.md`
- No fingerprint or face lock (dropped by the owner on 2026-12-31). The camera opened from the phone's lock screen asks for the phone's unlock before leaving fons
- The library came from the nguekwang/promus repository (as Promus, with its full history); its parts no longer stand apart. Old names stay where a new one would break the app already on phones: the application ID `dev.nguekwang.camera` (a new one would not update in place; the code package is `dev.nguekwang.vnitas`, lower case as Java packages are; it was `dev.nguekwang.unitas` from 0.41.0), the Keystore aliases of the B2 key (`promus_b2_key`) and the GitHub token (`fons_github_token`), and old queued work under `dev.nguekwang.media`, `dev.nguekwang.camera` and `dev.nguekwang.unitas` names, which `MovedWorkers` starts with the new classes
- The folder local:// starts at (its root) is chosen on the temperatio tab. Everything the app puts on the phone goes inside it: events, finished works, captures (`screenshots/`) and downloads (`remote/`)

## Features

- fons: photo, video, audio and document (OCR) capture, snaps kept 7 days, events uploaded to B2, QR codes, screen and audio capture from Quick Settings
- indago: saving videos or their sound from the web
- officina: images, songs, movies and documents made in the app; documents go to GitHub by pull request
- horrea: the B2 library, with the app's own players and viewer
- temperatio: settings, keys and history

Every feature in full: `docs/features.md` (the library: `docs/library/features.md`).

## Size

The APK is kept small by these rules. Keep them when adding anything.

- arm64 only: `ndk.abiFilters` in `app/build.gradle.kts` packs native code for `arm64-v8a` alone. The app runs on the owner's phone only; 32-bit and x86 phones cannot install it
- Fonts: one font, heavy Noto Sans, for both the camera views and Compose (`Noto` in `ui/theme/Theme.kt`). Only the weights the screens use are in `app/src/main/res/font/`: the regular slot (400) holds the 700 instance and the bold slot (700) the 900 instance. A screen that needs another weight adds its file and its line in `noto_sans.xml` together
- Images: no image in `app/src/main/res/` that nothing uses. Delete an image in the same change that stops using it
- R8: the release build runs R8 (`isMinifyEnabled`, `isShrinkResources`), which removes the code and resources nothing uses, most of them inside libraries. Code found by name at run time needs a rule in `app/proguard-rules.pro`, with its reason; no blanket `-keep`. The `r8-check` workflow installs the R8 build on an emulator and opens every tab (`app/src/androidTest`) once a month and when run by hand

## Build

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

Tests: `./gradlew testDebugUnitTest` (Robolectric).
Emulator check of the R8 build: `./gradlew assembleR8check assembleR8checkAndroidTest`, then `.github/phone-tests.sh r8check dev.nguekwang.vnitas.R8TabsTest,dev.nguekwang.vnitas.R8DocumentTest` with an emulator or phone connected (the `r8check` build type is the release build signed with the debug key).

If Maven Central returns 429, run again with `--max-workers=1`.
Signing keys are not kept in the repository.

## Release

When a merge into `main` changes the app, GitHub Actions (`.github/workflows/release.yml`) publishes a signed APK `VNITAS-{version}.apk` as release `v{version}` and makes the tag. The version is the last release's with the third number raised; do not write one in a pull request. To start a new series (0.84 to 0.85), raise `appVersion` in `gradle.properties`. The workflow can also be run by hand on `main` from the Actions tab. Pull requests only build.

The keystore lives in the repository's Actions secret `RELEASE_KEYSTORE_BASE64` (the keystore in base64). `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` are optional and fall back to the values of the key shared by the owner's apps. It is the same key as earlier APKs, so an installed app updates in place.

The app updates itself (`SelfUpdate.kt`): every time it comes to the front it reads the latest release of this repository and downloads the APK if it is newer; it installs it when the app goes to the background, so an update never cuts a recording short. Tapping the version in the temperatio tab checks and installs at once (after playback or a screen recording, if one is under way); the line shows the progress, and the app closes when the update is installed. The first update asks for "Install unknown apps" and one confirmation; on Android 12 and later the following ones install without asking.
