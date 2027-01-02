# Features

What was built for each chapter of the specification, and where it lives. For checks on a real device, see [device-checklist.md](device-checklist.md) (none of them done as of this document).

## 2. B2 integration

| Feature | Implementation | Location |
| --- | --- | --- |
| File list, folder hierarchy, name, size, modified time and Content-Type of files in the bucket | B2 `b2_list_file_names`, one page at a time. Folders are built from the `/` in file names | `app/.../data/api/B2Direct.kt`, `app/.../data/SyncEngine.kt` |
| Paging | Backend up to 10,000 per page, app sync 5,000 per page, 500 at a time into the DB. Screens load 60 at a time with Paging 3 | `SyncEngine.kt`, `LibraryRepository.kt` |
| Tens to hundreds of thousands of files | The whole list is never held in memory. Checked with 100,000 files (test) | `SyncEngineTest` |
| Room cache | Shows the previous list right away. Sync deletes only files no longer found, and keeps titles and other data for unchanged files | `data/db/` |
| Manual and periodic refresh | Sync button in temperatio; periodic WorkManager job (1 to 24 hours) | `data/work/Workers.kt` |
| Download and Range streaming | Directly from B2 with a time-limited token. Seeking fetches only the needed part with Range. Parts already read come from the on-device cache | `DownloadAuth.kt`, `AppContainer.kt`, `RangeCacheTest` |
| Search | File name, title, artist, album, folder name | `FileQuery.kt` |

## 2-3. Security

- No server: the app talks to the B2 native API (v3) directly (`data/api/B2Direct.kt`)
- Fingerprint or face lock every time the app comes to the front (`ui/lock/AppLock.kt`); the screen lock PIN or pattern only when no biometric is set up (Android 11+). The recent-apps preview is hidden (Android 13+)
- The B2 key (keyID and applicationKey) is stored encrypted with AES-256-GCM under an Android Keystore key, excluded from backups and device transfer, never shown again after saving, and can be deleted from the phone in temperatio. No key, token or URL is embedded in the APK
- Only a key limited to one bucket is accepted; the master key, all-bucket keys and keys that can manage keys or delete buckets are refused. A key limited to a folder keeps the app inside that folder. Write actions need `writeFiles` and `deleteFiles`, otherwise the app is read only
- Players, thumbnails and downloads use a time-limited (1 hour), folder-scoped download token, never the key
- Tokens are never put in URLs; they are sent only in the Authorization header (so they do not end up in cache keys or logs)
- Any traffic other than HTTPS is blocked by the OS setting (network_security_config), and every address B2 answers with must be https
- Names such as `..` are rejected before any call. Uploads and renames that would overwrite are rejected with 409
- Signed URLs from the S3-compatible API were considered, but they put the signature in the URL, where it ends up in cache keys and logs, so the B2 native download authorization token, which can be sent in a header, was chosen

## 3. Home screen

- Eight categories (videos, music, photos, folders)
- Bottom tabs on the one screen, switching in place (`Tabs.kt`, `MainActivity.kt`): fons (the camera screen), officina (the studio), horrea (storage) and temperatio (the settings). horrea has a row of symbols at the top for videos, music, photos and files (`ui/horrea/HorreaScreen.kt`). Sync is a button in the B2 frame of temperatio
- Thumbnail rows for recently played and recently added. Sync status and failures are shown
- Dark theme only. There is no light theme and no setting to switch
- The UI language is English only, whatever the device language
- All dates and times are shown as YYYY-MM-DD HH:MM:SS (24-hour) (`date` in `core/Format.kt`)

## 4. Video player (`ui/video/VideoPlayerActivity.kt`)

List (thumbnail grid, sorting), full screen, seek bar, playback speed, and no buttons to play, skip or change the video: one tap on the picture plays or pauses (the controls show while paused), a swipe to the left or right goes to the next or previous video (videos in the same folder), saving the playback position and resuming, keeps playing across rotation, full-screen button in landscape, subtitles (embedded in MKV and similar, and .srt/.vtt/.ass/.ssa/.ttml with the same name), display of network errors and unsupported codecs with retry, pinch zoom of the paused picture (1x to 5x, dragging while zoomed; playing again or another video returns to 1x; the same in the snaps' player), taps that follow each other on the left or right half skip 10 seconds back or forward each, with the sum so far (10s, 20s...) shown on that half.

## 5. Music player

| Feature | Location |
| --- | --- |
| Songs, albums, artists and playlists, switched with the symbol at the top right (no row of sub tabs); album art; title and artist (file name when missing) | `ui/music/MusicScreen.kt`; song information is read from B2 by `MetadataWorker` |
| Play/pause, previous/next, seek, shuffle, repeat, play history, saving the playback position | `ui/music/Player.kt`, `PlaybackService.kt` |
| Background, screen off, lock screen, notification shade | Media3 `MediaLibraryService` (foreground service, type mediaPlayback) and the default media notification (art, title, artist, play/pause, previous, next) |
| Bluetooth earphone controls | No vendor-specific SDKs. Earphone buttons arrive through AVRCP at the MediaSession as standard Android media commands (play, pause, play/pause, previous, next), and Media3 turns them into Player actions. A play button that starts the app puts the service in the foreground at once, before anything plays; Android ends the app otherwise. If nothing plays within 10 seconds, it leaves the foreground |
| Android Auto and similar | MediaLibraryService browse tree (recent, all songs), voice search (MEDIA_PLAY_FROM_SEARCH) |
| Mini player | Above the bottom navigation. Play/pause, previous, next |

### 5-4. Play only while connected to Bluetooth (`playback/AudioOutput.kt`, `playback/BluetoothGate.kt`)

- When the output leaves Bluetooth, playback pauses. Pressing play again plays through whatever output is there (speaker, wired). There is no Bluetooth-only mode and no setting for this (owner, 2026-12-31)
- The output is judged by where the sound actually goes. On Android 13 and later, `AudioManager.getAudioDevicesForAttributes` (the actual output for USAGE_MEDIA). Android 8 to 12 has no public API for the output, so the list of connected outputs, `isBluetoothA2dpOn` and forced speaker are combined, and when it cannot be told (for example Bluetooth and wired at the same time), it is not treated as Bluetooth
- Types treated as Bluetooth: A2DP, SCO, LE Audio (headset, speaker, broadcast), hearing aids. Whether a device is paired is not checked
- Output changes are watched with `AudioDeviceCallback`, `ACTION_AUDIO_BECOMING_NOISY` and a check every second during playback; when the output leaves Bluetooth, playback pauses at once and the position is saved
- Reconnecting, regaining audio focus or restarting the app does not start playback (pausing lowers playWhenReady, so ExoPlayer does not resume either. At startup the previous queue is only restored, paused)

### 5-5. Audio focus

Uses ExoPlayer's focus handling (pauses for other apps' playback and incoming calls, lowers the volume for short interruptions, resumes after a temporary loss). When the app itself stopped playback, for example on Bluetooth disconnect, playWhenReady is down, so playback does not resume when focus returns.

## 6. Photo viewer (`ui/photo/`)

Grid (lazy loading), all or by folder, full view, pinch zoom (1x to 5x), dragging while zoomed, double tap, left/right swipe, slideshow (4 seconds; it waits while a photo is zoomed), date taken (EXIF; only the first 256 KB is read with Range), file name, size and location. Once fetched, images are shown from the on-device disk cache and not fetched from B2 again.

## 7. Search and file management (in the style of Google Files)

- Search: words (several words are ANDed) + filters for type, format, modified time and size + sorting (name, newest, oldest, size)
- Documents sub tab (formerly the Files tab): B2 usage with a breakdown by type, on-device download size, cleanup (duplicate files, large files, downloaded files), categories, folders
- Duplicate files: files with the same SHA-1 recorded by B2 and the same size are grouped; "Keep the oldest one and select the rest" deletes them in bulk
- Folders start at three pseudo URL schemes, shown as three rows at the bottom of the temperatio tab's storage part: `git://` (GitHub, the branch mark from Octicons, MIT), `remote://` (B2, the cloud mark) and `local://` (the folder chosen as its root on the temperatio tab, or all of this device's storage until one is chosen, see 7-2; the storage mark, since local is not only a phone). Inside, the app handles them the same way; only the scheme splits them. The row of symbols shows where you are, such as `git://owner/repo/docs`, `remote://transaction/...` or `local://DCIM` (`ui/roots/RootScreens.kt`)
- Folder view: the B2 hierarchy as is, under `remote://`. Long press for multiple selection
- Downloads (for offline playback) are copies on the device, so they go to `local://remote/` (they move along when the root is changed), in the same folders as on B2: `remote://a/b.mp4` is downloaded to `local://remote/a/b.mp4` and other apps (gallery, music players) see it. This needs "All files access" (the switch `local://` asks for); until it is on, downloads stay in the app's own storage and move to `local://remote/` once it is. A downloaded file deleted or moved away in `local://` is no longer counted as a download (`data/local/DownloadPlace.kt`). Without a download, videos, music and photos stream from B2 and only the fixed caches (10 GB and 1 GB) stay on the device
- `git://`: the repositories the GitHub token can write to, then their folders on the default branch. A file opens in the officina document editor, linked to GitHub like a document made there; a file already on the phone opens its existing copy
- File actions: open, download (for offline playback, resumable, checks free space), delete from device, share (downloaded files), add to playlist, rename, move, details (SHA-1 and more), delete from B2 (with confirmation)
- Upload: pick files on the device (several allowed) from the bottom right of the folder view. Sent in the background
- New folder

### 7-1. indago: saving from the web (0.85.0)

Channels and pages on the web, for saving what they list (`ui/net/`, `net/`). The tab lists them; a tap opens one, a long press picks them (the selection shared by every list) to remove. The one field at the top narrows the list while typing. Its plus (or the keyboard's go key) adds a YouTube channel by handle (`@name`), channel ID (`UC...`) or address, or the address of any page yt-dlp can read, and opens its list at once. There is no search by name. YouTube Music's artists, albums, playlists and songs work by their address too; they are read from YouTube, where they have the same ID. The channels YouTube makes for artists by itself ("{name} - Topic") list nothing there, so they show up empty.

- Any other site: paste the address of a page, video or sound file. It opens at once, and when it holds one thing that is picked already, so only the save button is left. What works is what yt-dlp knows (about 1,750 sites, and pages with plain media on them). Not possible: sites with copy protection (DRM: Netflix, Spotify and the like), and what needs a login
- Channel ID: YouTube's own ID of the channel (`UC...`) is looked up from whatever was typed (also the owner's from a video or playlist address), shown under the name and kept. Channels are read by it, so one that changes its handle is still found, and one added by both handle and ID stays once. Without a network it is looked up the next time the tab opens
- A channel's videos, shorts and live streams are one list, newest first: it is the playlist of all uploads, whose address is made from the channel ID

- Filter: video, short or live, title has, title has not (regular expressions, or plain text with `.*` off), minutes, date, views. The box at the top picks all that the filter shows, without what was saved before. An entry whose value the site does not give does not pass a filter on that value. YouTube's list gives dates only as an estimate
- Save: the save button asks for the video (MP4, up to 1080p) or only its sound (M4A; an MP3, FLAC, WAV or Opus file stays what it is), to `local://net/YYYYMMDD_{channel}/` or to the same folders on B2. One after another in the background, also with the app closed: from Android 14 as a transfer the user started, which Android does not stop after a time, so a stream of some hours is saved too (older phones: ordinary background work). What waits is kept and goes on after the app or the network stopped. When all have ended a notice tells how many were saved, and which were not and why. A file for B2 is first downloaded to the app's cache, and deleted there once it is on B2. File names are the time of saving; the title and artist are written into the file
- All of it runs on the phone: yt-dlp, Python, QuickJS and FFmpeg are packed in the app ([youtubedl-android](https://github.com/yausername/youtubedl-android), GPL-3.0; about 53 MB of the APK). The yt-dlp script is replaced by its newest official release at most once a day, checked against the release's SHA-256, because sites change and an old one stops working

### 7-2. Files on the device (0.4.0, `ui/local/LocalScreen.kt`, `data/local/`)

Opened as `local://` (see above). Works with the files in its root (the folder chosen on the temperatio tab; the whole device until one is chosen), up to the space of the device, not on B2.

- The first time only, the button with the key symbol opens Android's "All files access" setting to turn it on (Android 11 and later). On Android 8 to 10, the storage permission is asked in place. The list reloads automatically when you come back from the setting
- Internal storage and the memory card (when inserted), each with used/total space. When there is only one, it opens directly
- Inside a folder: folders first; name, size, date and time (Format.date); folders show how many items they hold. Images have thumbnails, other files a type symbol
- Sorting (name, newest, oldest, largest, smallest), toggle for hidden files (names starting with .)
- Tap: a folder opens; a file opens in an app you choose. The back button or the arrow at the top left goes up a folder
- Long press to select (tap more to add). The thin row at the top: clear selection, select all, rename (one item), copy, move, share, upload to B2, delete (with confirmation, showing up to 5 names)
- Copy and move: select, open the destination folder, then paste from the bottom bar. If the name already exists, the file is not overwritten but named "name (1).ext". Moves within the same storage are an instant rename; between the device and the memory card, the file is copied and then the original deleted. Progress is the thin line at the top. A folder cannot be put inside itself
- New folder
- Upload to B2: choose the destination folder on B2, and the selected files (folders with their contents, under the folder name) are sent in the background
- Changed files are reported to Android's media index (MediaStore), so the gallery and other music apps see the change
- Nothing is shown on success; only a failure shows its reason

## 8. Cache and network

List (Room), thumbnails and photos (Coil disk cache; video thumbnails are saved as small JPEGs), music and video (Media3 SimpleCache, keyed by file ID and name). The limits are fixed: 10 GB for playback, 1 GB for images and 100 MB for video thumbnails, and anything over them is removed oldest first. The app neither shows the cache size nor clears it by hand; Android's own app settings do both.

## 9. temperatio (settings)

Four sub tabs (`TemperatioScreen.kt`), no headings, each group in a round-cornered frame, with no line. Connections: B2, GitHub, this phone (the local:// root). Space: the same three, each with its total, a bar and its parts (B2 as of the last sync; GitHub's own rough count for the repositories the token can write to; the files under the local:// root). History (`HistoryTab.kt`): one row for each connect, sync and app update (target, time, status), newest first; a tap on Target or Status filters by it, a tap on a row shows the rest. Version: the app's version (a tap updates). The B2 frame has the sync button between Connect and the key's web page, and the reason of a failed sync in two lines (what went wrong, what to do). Fields: B2 keyID, applicationKey and bucket, then Connect (save and test: shows bucket, permission and download host) and the key's web page side by side; GitHub token, then Connect (save and check) and the token's web page side by side. In both sections the two buttons are the same width and color and together as wide as the fields (`KeyButtons` in `ui/temperatio/KeyButtons.kt`). The web page opens in the browser: Backblaze's Application Keys, and GitHub's form for a new fine-grained token. The B2 key is made in the B2 web console (Application Keys, limited to the one bucket); the camera's folders; app version.

The list is always synced automatically every hour, and always from the whole bucket. Shuffle and repeat are changed in the music player, the video speed in the video player (it is kept for the next video). The applicationKey is shown as `********` after saving. There are no favorites (owner, 2026-12-31).

## 10. Permissions

INTERNET, ACCESS_NETWORK_STATE, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, FOREGROUND_SERVICE_DATA_SYNC (download and upload), RUN_USER_INITIATED_JOBS (saves from the net, which take hours), POST_NOTIFICATIONS (asked at launch on Android 13 and later), WAKE_LOCK. Location and Bluetooth permissions are not requested (see [limitations.md](limitations.md) for why).

From 0.4.0, MANAGE_EXTERNAL_STORAGE ("All files access" on Android 11 and later) and READ/WRITE_EXTERNAL_STORAGE for Android 8 to 10 (maxSdkVersion 29) were added, only for the device files screen. None of them is asked until you open that screen and press the key button. Using only the B2 screens needs no permission.

## 12. Error handling

Failure to connect to B2, authentication failure, missing permission, deleted file, fetch failure, streaming failure, unsupported codec or format, network drop, Bluetooth disconnect, output change and low device storage are each shown as an English message (`core/UserError.kt`). Playback errors have a retry button.

## 13. Colors (0.5.0, `ui/theme/Theme.kt`)

The whole app uses only three colors: ground #333333 (pure black #000000 is not used), dark gray #666666 for fills and lines, light gray #F3F3F3 for text and symbols, and nothing see-through. Dark gray is never text: shuffle and repeat show on or off by their symbol, the chosen tool sits on a #666666 pill, and a button that cannot be pressed is not shown. Light gray is used only for text and symbols; fills such as buttons, the selected row and bars are only #333333 and #666666. Errors are not red either; they are shown with symbols. The storage bar is divided per type with #666666 separators, in the same order as the list below it.
