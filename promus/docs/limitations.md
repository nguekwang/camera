# Missing features and known limitations

## Not checked

- The app has never been run on a real device or an emulator (the build environment has neither). Display, playback and Bluetooth behavior are all unchecked. What was confirmed: the build passes, lint has no errors, and the unit tests pass (including ones that start the Activity and the service with Robolectric)
- For Android Auto, only the browse tree and the voice search entry point were built; unchecked

## Bluetooth detection (Android limits)

- Android 8 to 12 has no public API that says which device media sound is coming out of right now. The app estimates it from the list of connected outputs, `isBluetoothA2dpOn` and forced speaker, and when it cannot tell (for example Bluetooth and wired connected at the same time), it does not play (the safe side). Android 13 and later reads the actual output
- Some earphones and cars send a "play" command automatically on reconnect. It arrives as the same standard command as a person pressing the button, so the app cannot tell them apart. In that case the output is Bluetooth, so it plays. The app never starts playback on its own
- Tap counts and long-press assignments on earphones are decided by the device. The app only handles the standard commands that arrive
- The BLUETOOTH_CONNECT permission is not requested. The AudioManager APIs used to judge the output do not need it, and the app does not pair or read device names (in line with "only the permissions needed" in the specification)
- The Bluetooth-only rule applies to music only (specification 5-4 is in the music player chapter). Video also plays on wired and speaker, and only pauses when the earphones are unplugged

## Playback and display

- Which formats play depends on the device's decoders. AC3/DTS audio in MKV, old AVI codecs and so on may not play on some devices, and show "This device cannot play this format (codec)". The Media3 FFmpeg extension (needs an NDK build) is not included
- HEIC needs Android 9 or later, and AVIF Android 12 or later, to be shown
- Video thumbnails are made the first time by reading part of the video from B2. MP4 files with moov at the end and similar need more reading and take longer. Song information (tags and art) is also read from B2 the first time
- The date taken is read from the EXIF in the first 256 KB of the photo. Photos with EXIF further in (some HEIC) show "Unknown"
- The music queue holds at most 1,000 songs around the chosen one (to stay light with hundreds of thousands of songs)
- Changes to the image cache limit apply from the next launch (the playback cache limit applies at once)

## B2 and file management

- Uploads are up to 5 GB per file (the B2 large file upload API is not implemented). Rename and move work over 5 GB with copying in parts
- B2 has no rename, so the file is copied and then the original deleted. If the bucket keeps old versions, old versions may be visible after a delete or move (B2 behavior)
- Deletes cannot be undone (there is a confirmation dialog)
- There is no delete or move of whole folders (select the files instead)
- The device files screen (0.4.0) can view, open, rename, copy, move, delete, create folders, share and upload to B2. It has no automatic removal of other apps' junk files, no duplicate search on the device, no trash (undo of deletes) and no search on the device. Deleting device files cannot be undone either
- The device files screen cannot open Android/data and Android/obb (an OS limit on Android 11 and later; not visible even with "All files access")
- On Google Play, "All files access" is a permission approved in review only for file manager apps and similar (not relevant now, since the app is not on Play)
- Device files are opened in other apps (a chooser appears), not in this app's video or music player
- Search uses SQL LIKE without a full-text index. With hundreds of thousands of files, one search can take a moment

## Build

- The release build is not shrunk or obfuscated with R8 (to avoid breaking libraries that use reflection while nothing can be checked on a real device). So the APK is about 19 MB
- The release build is signed with the owner's shared app key (`android-camera-key/camera-debug.keystore` in the project files). To publish on Google Play, create a separate key for Play
