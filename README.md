# Promus (B2 media)

A native Android app for watching and listening to the videos, music and photos in a private Backblaze B2 bucket, and the backend that handles its authentication. It also manages files: storage breakdown, cleanup of duplicate and large files, upload, move, rename, delete, and download for offline use.

```
Android app ──(app token, HTTPS)──> backend (the only place with the B2 key) ──> B2 API
      │                                                │
      └──(time-limited download token, HTTP Range)────> B2 download host
```

- The B2 application key lives only on the backend server. The APK contains no key and no token
- The app gets a time-limited (1 hour by default), folder-scoped download token from the backend and reads directly from B2 with Range requests. When the token expires, the app fetches a new one automatically
- The app token is encrypted with an Android Keystore key on the device and excluded from backups. All traffic is HTTPS only

## Layout

| Path | Contents |
| --- | --- |
| `app/` | Android app (Kotlin, Jetpack Compose, Material 3, Media3, Room, Paging 3, WorkManager, Coil 3, Retrofit/OkHttp) |
| `backend/` | Backend (Go, standard library only). `deploy/` has examples for systemd, Caddy and the environment variables |
| `docs/` | Feature list, test results, on-device checklist, missing features and limitations |

| Item | Value |
| --- | --- |
| Minimum Android | 8.0 (API 26) |
| targetSdk / compileSdk | 37 / 37.2 |
| Main versions | AGP 9.5.3, Gradle 9.9.4, Kotlin 2.5.0, Compose BOM 2026.12.00, Media3 1.11.2, Room 2.8.5, Coil 3.7.0, OkHttp 5.5.1, Retrofit 3.0.0 (all pinned in `app/build.gradle.kts`) |

## 1. Prepare B2

1. In the Backblaze console, keep the bucket Private
2. Create a new key under Application Keys. Restrict it to the target bucket and give it these capabilities
   - View only: `listFiles`, `readFiles`, `shareFiles` (needed to issue time-limited download tokens)
   - Also upload, move, rename and delete from the app: the above plus `writeFiles`, `deleteFiles`
3. Put the keyID and applicationKey shown into the backend settings below (the applicationKey is shown only once)

## 2. Set up the backend

Build (Go 1.24 or later):

```
cd backend
go test ./...
CGO_ENABLED=0 go build -trimpath -o b2media-backend .
```

Settings are environment variables (`backend/deploy/backend.env.example`).

| Variable | Meaning |
| --- | --- |
| `B2_KEY_ID` / `B2_APP_KEY` | B2 key |
| `B2_BUCKET` | Bucket name |
| `B2_PREFIX` | Optional. The folder the app can see (e.g. `media/`). Nothing outside it appears in listings or downloads |
| `APP_TOKENS` | App tokens. `read:TOKEN` or `write:TOKEN`, comma-separated. At least 32 characters. Generate with `openssl rand -base64 33` or similar |
| `DOWNLOAD_TTL_SECONDS` | Lifetime of download tokens (60 to 86400, default 3600) |
| `LISTEN_ADDR` | Listen address (default `127.0.0.1:8787`) |
| `TLS_CERT` / `TLS_KEY` | Optional. For serving HTTPS directly |

Example of running it as a service with HTTPS (systemd, e.g. Arch Linux):

```
sudo install -m 755 b2media-backend /usr/local/bin/
sudo install -d -m 700 /etc/b2media
sudo install -m 600 deploy/backend.env.example /etc/b2media/backend.env   # edit its contents
sudo install -m 644 deploy/b2media-backend.service /etc/systemd/system/
sudo systemctl enable --now b2media-backend
```

The app connects over HTTPS only. Putting Caddy in front gets a certificate automatically (`deploy/Caddyfile.example`). If you do not want to expose a home server, Tailscale's `tailscale serve` or Cloudflare Tunnel also give you HTTPS.

API (all with `Authorization: Bearer <app token>`):

| Method | Path | Permission | Description |
| --- | --- | --- | --- |
| GET | `/healthz` | none | Health check |
| GET | `/api/v1/info` | read | Bucket name, folder, permission, download host (for the connection test) |
| GET | `/api/v1/files?prefix=&start=&limit=&delimiter=/` | read | File list, one page at a time (up to 10,000 per page). `delimiter=/` for the folder hierarchy |
| GET | `/api/v1/file?id=` | read | Information on one file |
| POST | `/api/v1/download-token` | read | Time-limited download token and base URL |
| PUT | `/api/v1/upload?name=` | write | Streams the body straight to B2 (SHA-1 computed while streaming). Up to 5 GB |
| POST | `/api/v1/rename` | write | Rename or move (copy, then delete the original. Files over 5 GB are copied in parts) |
| POST | `/api/v1/delete` | write | Delete |
| POST | `/api/v1/folder` | write | Create an empty folder (places `.bzEmpty`, the same as the B2 web console) |

A client that fails authentication 5 times in a row is made to wait for a while.

## 3. Set up the app

1. Install the APK, open it, and open Settings (the gear at the top right)
2. Enter `https://...` in the API server URL field and one of the values in `APP_TOKENS` in the app token field, then tap Save and test connection
3. When the bucket name and permission appear, tap Sync now. After that, the list is also refreshed at the auto-sync interval (6 hours by default)
4. On Android 13 and later, the app asks for notification permission. Allowing it lets you control music from the notification shade and the lock screen

## 4. Build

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

## 5. Documents

- [Features](docs/features.md)
- [Test results](docs/test-results.md)
- [On-device checklist](docs/device-checklist.md)
- [Missing features and known limitations](docs/limitations.md)
