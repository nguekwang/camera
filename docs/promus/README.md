# Promus (B2 media)

Part of fons since 0.24.0, and in the fons module `app` since 0.25.0: the code is in `app/src/main/java/dev/nguekwang/media/`, its resources and manifest entries in `app/src/main/`, its tests in `app/src/test/java/dev/nguekwang/media/` and its Room schemas in `app/schemas/`. It is built into the fons APK (package `dev.nguekwang.camera`) without a launcher icon of its own: it opens from inside the app, in the camera's task. Its version, signing, releases and self update are fons's (see the README at the top of the repository). The notes below are from when Promus was its own app; where they say `app/` or `docs/`, read `app/src/main/java/dev/nguekwang/media/` and `docs/promus/`.

A native Android app for watching and listening to the videos, music and photos in a private Backblaze B2 bucket. It also manages files: storage breakdown, cleanup of duplicate and large files, upload, move, rename, delete, and download for offline use.

There is no server. The app talks to the B2 native API (v3) directly.

```
Android app ──(B2 application key, HTTPS)──> B2 API          list, upload, rename, delete
      │
      └──(time-limited, folder-scoped download token, HTTP Range)──> B2 download host
```

## Security

- The app opens only after the owner's fingerprint or face (Android's BiometricPrompt, strong biometrics first). It locks again every time no screen of the app is visible. When the phone has no fingerprint or face set up, the screen lock PIN or pattern is used (Android 11 and later). The recent-apps preview is hidden (Android 13 and later)
- The B2 key (keyID and applicationKey) is entered in Settings and stored encrypted with AES-256-GCM under a key that never leaves the Android Keystore. It is in the app's private storage, excluded from backups and device transfer (`data_extraction_rules.xml`), never shown again after saving (the field shows `********`), and can be deleted from the phone with the key-off button. Nothing secret is in the APK
- The Keystore key does not itself ask for a fingerprint, so automatic sync keeps working in the background (the owner's choice). The biometric lock guards the screens
- Only a key limited to one bucket is accepted. The account's master key, keys for all buckets, and keys that can manage keys or buckets (`writeKeys`, `deleteKeys`, `listKeys`, `writeBuckets`, `deleteBuckets`, `bypassGovernance`) are refused. When the key is limited to a folder (name prefix), the app stays inside it
- Players, thumbnails and downloads never see the key: they use a download token from `b2_get_download_authorization`, limited to the folder and valid for 1 hour, sent only in the `Authorization` header (never in URLs, so not in cache keys or logs)
- HTTPS only (`network_security_config.xml`), and every address B2 answers with must be `https://`
- Names are checked before any call (no `..`, `.`, empty parts, leading `/`, backslash or NUL). Uploads and renames never overwrite an existing file (409). Uploads send the SHA-1 after the body, so B2 checks the content

## Layout

| Path | Contents |
| --- | --- |
| `app/` | Android app (Kotlin, Jetpack Compose, Material 3, Media3, Room, Paging 3, WorkManager, Coil 3, OkHttp, AndroidX Biometric). The B2 client is `data/api/B2Direct.kt`, the stored key `data/settings/SecretStore.kt`, the lock `ui/lock/AppLock.kt` |
| `docs/` | Feature list, test results, on-device checklist, missing features and limitations |

| Item | Value |
| --- | --- |
| Minimum Android | 8.0 (API 26) |
| targetSdk / compileSdk | 37 / 37.2 |
| Main versions | AGP 9.5.3, Gradle 9.9.4, Kotlin 2.5.0, Compose BOM 2026.12.00, Media3 1.11.2, Room 2.8.5, Coil 3.7.0, OkHttp 5.5.1, Biometric 1.4.0 (all pinned in `app/build.gradle.kts`) |

## 1. Prepare B2

1. In the Backblaze console, keep the bucket Private
2. Create a new key under Application Keys. Set "Allow access to Bucket(s)" to the one bucket (not "All"), and optionally a "File name prefix" ending in `/` to limit it to one folder
   - View only: Read Only (the app needs `listFiles`, `readFiles`, `shareFiles`)
   - Also upload, move, rename and delete from the app: Read and Write (adds `writeFiles`, `deleteFiles`)
3. Keep the keyID and applicationKey shown (the applicationKey is shown only once)

## 2. Set up the app

1. Install the APK and open it. Unlock with your fingerprint or face
2. Open Settings (the gear at the top right). Enter the keyID, the applicationKey and the bucket name. The folder is optional (empty = the whole bucket, or the key's folder)
3. Tap Save and test connection. When the bucket name and permission (read only, or read and write) appear, tap manual sync at the top of Settings. After that, the list is also refreshed automatically every hour
4. On Android 13 and later, the app asks for notification permission. Allowing it lets you control music from the notification shade and the lock screen
5. To remove the key from the phone, tap the key-off button in Settings. To stop the key everywhere, delete it in the Backblaze console

## 3. Build

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew testDebugUnitTest lintDebug      # tests and lint
./gradlew assembleDebug                     # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                   # app/build/outputs/apk/release/app-release.apk
```

The release signing key is not kept in the repository. Pass it with `keystore.properties` (not tracked by git) or environment variables. If neither is present, the build produces an unsigned `app-release-unsigned.apk`.

```
# keystore.properties
storeFile=/path/to/key.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

The environment variables are `B2MEDIA_STORE_FILE`, `B2MEDIA_STORE_PASSWORD`, `B2MEDIA_KEY_ALIAS` and `B2MEDIA_KEY_PASSWORD`. When a key is present, the debug build is signed with the same key. The debug build has the application ID `dev.nguekwang.media.debug`, so it can be installed next to the release build.

Where Maven Central returns 429, pointing Gradle at `https://maven-central.storage-download.googleapis.com/maven2/` with an init script works. For the Robolectric tests, set the same location with `ROBOLECTRIC_REPO_URL`.

## Release

When `main` has a `versionName` in `app/build.gradle.kts` that has no release yet, GitHub Actions (`.github/workflows/release.yml`) publishes a signed APK `promus-{versionName}.apk` as release `v{versionName}` and makes the tag. Merging a pull request that raises `versionName` is enough; the workflow can also be run by hand from the Actions tab. Pull requests only build.

The keystore lives in the repository's Actions secret `RELEASE_KEYSTORE_BASE64` (the keystore in base64). `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` are optional and fall back to the values of the key shared by the owner's apps.

The app updates itself (`app/src/main/java/dev/nguekwang/media/SelfUpdate.kt`, release builds only): when it comes to the front (at most once an hour) it reads the latest release of this repository and downloads the APK if it is newer; it installs it when the app is in the background and nothing is playing. The first update asks for "Install unknown apps" and one confirmation; on Android 12 and later the following ones install without asking.

## 4. Documents

- [Features](features.md)
- [Test results](test-results.md)
- [On-device checklist](device-checklist.md)
- [Missing features and known limitations](limitations.md)
