# VNITAS

VNITAS is an Android app (Kotlin) for taking things in (camera, recorder, screen capture), making things (officina) and keeping them (horrea: a Backblaze B2 bucket for media, GitHub for documents). Requires Android 8.0 or later.

## One app

- One screen (`MainActivity`) with four bottom tabs that switch in place: fons (the camera), officina (the studio), horrea (the B2 library) and temperatio (the settings). The camera button and the lock screen camera open it on fons
- One package, `dev.nguekwang.vnitas`: the camera at its top, the rest in `core/`, `data/`, `image/`, `playback/`, `studio/` and `ui/`. One `App`, one theme (`Theme.VNITAS`, `VNITASTheme` in Compose), one `Fixed` (English, dark, YYYY-MM-DD HH:MM:SS)
- One Gradle module, `app`: code, resources and one manifest in `app/src/main/`, tests in `app/src/test/`, the Room schemas in `app/schemas/`. More on the library in `docs/library/README.md`
- No fingerprint or face lock (dropped by the owner on 2026-12-31). The camera opened from the phone's lock screen asks for the phone's unlock before leaving fons
- The library came from the nguekwang/promus repository (as Promus, with its full history); its parts no longer stand apart. Old names stay where a new one would break the app already on phones: the application ID `dev.nguekwang.camera` (a new one would not update in place; the code package is `dev.nguekwang.vnitas`, lower case as Java packages are; it was `dev.nguekwang.unitas` from 0.41.0), the Keystore aliases of the B2 key (`promus_b2_key`) and the GitHub token (`fons_github_token`), and old queued work under `dev.nguekwang.media`, `dev.nguekwang.camera` and `dev.nguekwang.unitas` names, which `MovedWorkers` starts with the new classes
- The folder local:// starts at (its root) is chosen on the temperatio tab. Everything the app puts on the phone goes inside it: events, finished works, captures (`screenshots/`) and downloads (`remote/`)

## Features

- Five modes: Photo, Snap (photos, videos and recordings kept in the app for 7 days), Video, Audio (recording) and Document (OCR). Switch by swiping the strip of icons above the shutter sideways or by tapping an icon (no switching while recording video or audio)
- Shutter flash: when a photo or snap is taken, the whole screen turns #F3F3F3 for a moment and fades back (about 0.25 seconds), with no sound and no vibration. Video and audio do not flash
- Photo shape: the button at the top left of the preview switches photos and snaps between 3:4, 9:16 and 1:1. The preview takes the same shape, so what is seen is what is saved. Video keeps the camera's own shape
- Zoom: pinch the preview with two fingers. Tap the zoom level shown below to go back to 1.0x
- Focus: tap the preview to set focus and exposure at that point (returns to auto after 5 seconds)
- Events: the event button at the bottom left of the screen. Start event with a name creates a folder `YYYYMMDD_{name}`, and photos, videos and recordings go into it. With no event running, the name is asked as soon as fons opens (and when turning to photo, video or audio with saving on, not snap), before anything is taken; pressing the shutter without an event only asks for the name and takes nothing. Press it again to complete the event: every file in the folder is then uploaded to the B2 bucket under `transaction/YYYYMMDD_{name}/` (in the background, retried; needs the B2 key in temperatio)
- Screenshots: add the Screenshot button to Quick Settings, and pressing it saves the screen at that moment as a PNG. During an event it goes into the event folder; otherwise into `screenshots` inside the local:// root. On Android 14 and later, the system asks for permission to record the screen every time
- Screen recording and audio capture: add the Screen record and Audio capture buttons to Quick Settings. Screen record saves the screen as MP4 with the sound the phone plays (when the microphone permission is given; without it, no sound). Audio capture saves only the sound the phone plays as M4A (Android 10 and later). Tap the button again, or Stop in the notification, to finish. Files go where screenshots go, are moved into the event folder the same way and are deleted after 7 days like screenshots. Apps that forbid capture (some video apps, calls) are left silent by Android
- Screenshots folder: `screenshots` inside the local:// root, made by the app; there is nothing to choose. Captures there older than 7 days are deleted, only files named by the app (YYYYMMDD_HHMMSS). System screenshots (power + volume down) are not moved into the event folder
- Snap list: opened with the button to the left of the toggle. It appears only when there is at least one snap
- local:// root: chosen right before the first event name is asked. There is no folder button on the screen; change it on the temperatio tab. Until one is chosen, local:// shows the whole storage. Android's folder picker does not allow the very top of the storage to be chosen
- History: every connect (B2, GitHub), every sync of the B2 list, manual or hourly, and every update of the app is shown by the clock symbols in temperatio (B2 beside manual sync, GitHub beside its buttons, the app beside its version), newest first, and is added to `connections.json` in the local:// root with its time, result and the reason of failure, never the key or token. Without "All files access" it stays in the app's own storage until access is on. Nothing is deleted from it
- Double press of the power button: the app receives STILL_IMAGE_CAMERA and STILL_IMAGE_CAMERA_SECURE, which the device uses to launch the camera, so it can be set as the default camera
- QR code and barcode scanning (in Photo and Snap). URLs open in the default browser
- Document (OCR): the page icon at the right end of the mode strip. Point at a page or a screen and press the shutter: the picture is taken at full quality and its text is read on the phone with Google ML Kit (Japanese model, which also reads Latin letters; packed in the app, works offline, the picture is never sent). Nothing is kept: the picture is deleted once read, and the text is shown, selectable, with a copy button. The same picture is also searched for QR codes and barcodes (ZXing, on the phone) and the text for web addresses; they are listed above the text, each with its symbol: a touch opens a web address in the default browser and copies anything else. The copy button copies the text and then the codes' contents, one per line, after an empty line. When nothing is found, the screen shows ∅
- When launched from the lock screen, the app asks you to unlock before actions such as choosing a folder
- Audio screen: instead of the camera preview, the date and time and a waveform frame are shown from the start (the same while on standby). Recording starts and stops with the same shutter as video. The elapsed time (in 0.1-second steps) is shown in the same place and format for video and audio. The trash can at the top right deletes the file being recorded. There is no pause and no transcription
- Colors: only #333333 (ground), #666666 (fills and lines) and #F3F3F3 (text and symbols), nothing else and nothing see-through (owner, 2026-12-31). #666666 is never text; an off or unavailable state shows by the symbol's shape, a #666666 pill behind it, or by not being there. Exceptions: what the user makes (photos, drawings, the drawing color picker) and the shutter flash. Pure black (#000000) is not used anywhere: the background, the space around the preview and the app icon background are #333333. #F3F3F3 is used only for text, symbols and the shutter flash; fills such as buttons, circles and the waveform are #333333 and #666666
- No top bar on any screen: content starts right under the status bar. A screen's own symbols (search, sort, view, new folder, hidden files, selection actions) sit in a thin row at the top, at the right end of the horrea row of symbols where there is one. Back is the phone's back gesture (it also clears a selection and leaves an opened folder first)
- Audio records only while the app is on screen. Going to Home or turning the screen off saves what has been recorded so far and stops
- Background playback: everything with sound (music, videos, snaps, and the studio's songs and movies) plays on with another app in front, the screen off or the phone asleep; of a video only the sound. All of them are controlled from the notification, the lock screen and Bluetooth buttons. Going back out of its screen stops it (music plays on). An app update waits until playback is paused or over, also while it waits for the network
- Studio (officina, the brush tab): works made from scratch, one sub tab each for images, songs and movies. Each work is kept in the app (studio/{image,music,video}/{id}/ in the app's storage: project.json, its own files and a thumbnail) and can be renamed, copied and deleted with a long press. Save writes a finished file (ART_ PNG, MUS_ WAV, MV_ MP4) into the event folder while an event runs, otherwise into the local:// root
  - Image: + opens a blank 9:16 canvas at once (turn and crop change it); the photo button above + starts from a photo. Layers (add, photo as a layer, up, down, merge down, delete, show or hide, opacity), brush, eraser, line, rectangle, oval (outlined or filled), text, fill, pick color, move layer, crop, turn right, mirror, brightness, contrast and saturation, undo and redo (20 steps). Two fingers zoom and move the view
  - Music (DTM): a piano roll per track (C2 to C6) and a drum track (kick, snare, clap, closed and open hat, tom). Instruments: piano, square, saw, sine, bass, pad, pluck, drums. Tempo 40-240, 1-64 bars, repeat (double the song), note length 1, 2, 4 or 8 sixteenths, volume and mute per track, play in a loop, undo and redo. The sound is made in the app (Synth in Song.kt)
  - Movie (MV): videos and pictures from the phone or pictures made in the studio, in order. Cut videos, set how long pictures show, caption, clip sound on or off, copy, move earlier or later. Music from a file or a song made in the studio under the whole movie (repeats when shorter), with its volume. Preview and save with Media3 Transformer
- Where things are kept: pictures, movies and sound go to B2 (the B2 key in temperatio); documents (Markdown and program sources) go to GitHub (the GitHub token in temperatio). The screens do not split them: the app chooses by what the file is
  - GitHub token: a fine-grained personal access token with Contents and Pull requests set to read and write, for the repositories documents go to. Paste it in temperatio under the B2 key and press the check button, which saves it and shows the GitHub user. It is kept encrypted with a key in the Android Keystore, like the B2 key, and never shown again; a new token pasted over it replaces it. The Guide button under it shows, step by step, how to get the token on a device's terminal
  - Videos, music and photos in local:// open in the app's own players and viewer, the same ones as remote://, with the position kept, its line in the list and the entry to continue at the top of the folder. Other files (PDF, ZIP...) open in the app the user picks
  - New document (+ in the officina's documents sub tab), in two steps: first where it goes (the phone symbol for this phone only, or one of the repositories the token can write to), then for a repository the folder (browse it; the arrow goes up), and for both the file name and its kind (extension). A file that already exists in the folder opens from GitHub when touched
  - Sending: a document that goes to GitHub has the cloud symbol in the list and in the editor. Writing is saved on the phone only; the cloud symbol sends it. It never goes to the default branch directly: every send is a commit on one branch, `edits`, which first takes in the latest default branch; there is one pull request from `edits` into the default branch, opened when there is none, and the next sends add commits to it. The repository's checks and preview run on the pull request, and the owner merges it on GitHub. The message shows ✓ and the pull request's number
  - If the file on GitHub was changed elsewhere since the phone last saw it, nothing is sent and the app asks: send the phone's text over it (cloud up) or take GitHub's text into the phone (cloud down)
  - Opening a document whose phone copy is unchanged takes GitHub's newer text from the default branch first (not while this phone's pull request for it is open). Renaming or deleting a document changes only the phone's copy
- File naming is decided in one place, app/src/main/java/dev/nguekwang/vnitas/FileNaming.kt

## Size

The APK is kept small by these rules. Keep them when adding anything.

- arm64 only: `ndk.abiFilters` in `app/build.gradle.kts` packs native code for `arm64-v8a` alone. The app runs on the owner's phone only; 32-bit and x86 phones cannot install it
- Fonts: one font, heavy Noto Sans, for both the camera views and Compose (`Noto` in `ui/theme/Theme.kt`). Only the weights the screens use are in `app/src/main/res/font/`: the regular slot (400) holds the 700 instance and the bold slot (700) the 900 instance. A screen that needs another weight adds its file and its line in `noto_sans.xml` together
- Images: no image in `app/src/main/res/` that nothing uses. Delete an image in the same change that stops using it
- R8: the release build runs R8 (`isMinifyEnabled`, `isShrinkResources`), which removes the code and resources nothing uses, most of them inside libraries. Code found by name at run time needs a rule in `app/proguard-rules.pro`, with its reason; no blanket `-keep`. The `r8-check` workflow installs the R8 build on an emulator and opens every tab (`app/src/androidTest`) on every pull request

## Build

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

Tests: `./gradlew testDebugUnitTest` (Robolectric).
Emulator check of the R8 build: `./gradlew connectedR8checkAndroidTest` with an emulator or phone connected (the `r8check` build type is the release build signed with the debug key).

If Maven Central returns 429, run again with `--max-workers=1`.
Signing keys are not kept in the repository.

## Release

When `main` has a `versionName` in `app/build.gradle.kts` that has no release yet, GitHub Actions (`.github/workflows/release.yml`) publishes a signed APK `VNITAS-{versionName}.apk` as release `v{versionName}` and makes the tag. Merging a pull request that raises `versionName` is enough; the workflow can also be run by hand from the Actions tab. Pull requests only build.

The keystore lives in the repository's Actions secret `RELEASE_KEYSTORE_BASE64` (the keystore in base64). `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` are optional and fall back to the values of the key shared by the owner's apps. It is the same key as earlier APKs, so an installed app updates in place.

The app updates itself (`SelfUpdate.kt`): every time it comes to the front it reads the latest release of this repository and downloads the APK if it is newer; it installs it when the app goes to the background, so an update never cuts a recording short. Tapping the version in the temperatio tab checks and installs at once (after playback or a screen recording, if one is under way); the line shows the progress, and the app closes when the update is installed. The first update asks for "Install unknown apps" and one confirmation; on Android 12 and later the following ones install without asking.
