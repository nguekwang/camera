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

## Backend tests (all 10 passed)

`go test ./...`. A fake server that answers in the same shape stands in for the B2 API.

| Test | What it checks |
| --- | --- |
| TestAuthRequired | No token or a wrong token is 401; deleting with a read token is 403 |
| TestBruteForceIsSlowedDown | A client that failed 5 times gets 429 for a while, even with the right token |
| TestListPagingAndPrefix | 25 files come in 3 pages of 10; nothing outside `B2_PREFIX` is visible; names are relative to the folder |
| TestListFoldersWithDelimiter | `delimiter=/` splits folders and files |
| TestPathTraversalRejected | Rejects `..`, a leading `/`, and empty folder names |
| TestDownloadTokenScopedToPrefix | The download token is limited to `B2_PREFIX` and expires in the future |
| TestExpiredAccountTokenIsRenewed | When the B2 token expires, a new one is fetched and the call succeeds |
| TestUploadRenameDelete | Upload (the SHA-1-at-the-end method passes B2's check), same name is 409, rename removes the original, 404 after delete |
| TestMakeFolder | Creates a folder with `.bzEmpty` |
| TestShortTokensRejected | Does not start with a token shorter than 32 characters or an unknown permission name |

## Not checked on a real device or real B2

Not connected to real B2 (Backblaze's servers), because no key is used from this environment. The API shape follows Backblaze's B2 Native API v3 specification. Check on a real device and real B2 with the steps in [device-checklist.md](device-checklist.md).
