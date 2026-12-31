# Test results

Results of runs on 2026-12-27 in the build environment (Linux, no real device or emulator). Checks on a real device are in [device-checklist.md](device-checklist.md), all unchecked.

## Build and lint

| Item | Result |
| --- | --- |
| `./gradlew assembleDebug` | Passed (`app-debug.apk` about 27 MB, signed) |
| `./gradlew assembleRelease` | Passed (`app-release.apk` about 19 MB, V2 signature checked with apksigner) |
| `./gradlew lintDebug` | 0 errors (12 warnings: hints about deprecated API usage and similar) |
| `go vet ./...` | No findings |

## App unit tests (all 30 passed)

`./gradlew testDebugUnitTest`. Tests that use Android components run on Robolectric (equivalent to Android 15).

| Test | What it checks |
| --- | --- |
| OutputRulesTest (4) | Output detection on Android 13 and later; estimation on Android 8 to 12 (pairing alone is not Bluetooth, not Bluetooth if A2DP is not in use, forced speaker, wired and Bluetooth at the same time is treated as unknown, LE Audio, SCO alone is not); the rules for starting playback and pausing (the table in 5-4) |
| BluetoothGatePlayerTest (4) | Refuses play and setPlayWhenReady(true) when not on Bluetooth, lets them through on Bluetooth, pause always goes through, wired/unknown/other are refused, lets them through only when the mode is off |
| RangeCacheTest (2) | Against a server that answers Range, on the same read path as the player (OkHttp + Media3 cache): a position in the middle requests only the needed part, like `bytes=150000-153999`; reading the same part again does not hit the network; it does not refetch from the start. Lowering the cache limit removes the oldest entries first |
| DownloadAuthTest (3) | Reuses the download token until 5 minutes before expiry; on 401 fetches a new one once and retries (only one refetch even with many concurrent requests); gives up after two 401s in a row; the token is only in the header, never in the URL; URLs with non-ASCII (Japanese) file names |
| SyncEngineTest (5) | Page-by-page sync and folder creation; keeps titles and so on for unchanged files; removes files that are gone; re-reads information when a file is re-uploaded with the same name; processes 100,000 files at 5,000 per page and 500 at a time into the DB; a list that does not advance is an error |
| FileQueryTest (5) | Search words are passed as arguments, never embedded in SQL; `%` and `_` are escaped; several words are ANDed; SQL for filters and sorting; order of recently played |
| MediaTypesTest (4) | Every extension in the specification maps to the right type; path handling; URL encoding; display of durations and sizes |
| SmokeTest (3) | MainActivity renders up to Home without crashing; the playback service creates a MediaSession and can shut down; opening a missing video shows an error without crashing |

## B2 client tests (B2DirectTest, all 10 passed)

A fake B2 (MockWebServer) answers in the shape of the B2 native API v3.

| Test | What it checks |
| --- | --- |
| refusesKeysThatAreNotLimitedToTheBucket | Keys for all buckets, or for another bucket, are refused |
| refusesMasterKeyAndAdminCapabilities | The master key and keys with `writeKeys` are refused |
| infoShowsBucketAndRole | Connection test shows the bucket and read or write; a key without `shareFiles` is refused |
| staysInsideTheKeysFolder | With a key limited to `media/`, nothing outside is listed or found by ID, the download token is limited to the folder, and a folder setting outside it is refused |
| rejectsBadNames | `..` and a leading `/` are refused before any call |
| uploadSendsSha1AtTheEndAndRefusesOverwrite | The body is followed by its SHA-1 (`hex_digits_at_end`); the name header is percent-encoded with `/` kept; the same name again is 409 |
| renameCopiesThenDeletes | Rename to an existing name is 409; rename copies then deletes the original; delete; make folder with `.bzEmpty` |
| readOnlyKeyCannotWrite | A key without `writeFiles`/`deleteFiles` gets 403 and nothing is sent to B2 |
| signsInAgainWhenTheTokenExpired | On `expired_auth_token` the app signs in again once and the call succeeds |
| normalizesFolders | Folder setting is normalized to `a/b/`; `..` and empty parts are refused |

LockAndSettingsShotTest draws the lock screen and the B2 settings to `app/build/screens/`.

## Not checked on a real device or real B2

Not connected to real B2 (Backblaze's servers), because no key is used from this environment. The API shape follows Backblaze's B2 Native API v3 specification. Check on a real device and real B2 with the steps in [device-checklist.md](device-checklist.md).
