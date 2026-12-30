# On-device checklist

The build environment has no real device or emulator, so every item below is "Unchecked". Write what you find in the Result column. Check with earphones from more than one maker (at least one A2DP device, and one LE Audio device if possible).

| # | Item | Steps | Expected | Result |
| --- | --- | --- | --- | --- |
| B1 | Connect to a private bucket | In Settings, enter the keyID, applicationKey and bucket and tap Save and test connection | The bucket name and permission appear | Unchecked |
| L1 | Lock on open | Open the app | The fingerprint or face prompt appears; nothing of the app is visible before it passes | Unchecked |
| L2 | Lock again | After unlocking, go to the home screen and come back | The prompt appears again | Unchecked |
| L3 | Cancel | Cancel the prompt | The black screen with the fingerprint button stays; tapping it asks again | Unchecked |
| L4 | Refused keys | Enter a key for all buckets, or the master key | Refused with a message; nothing is synced | Unchecked |
| L5 | Delete the key | Tap the key-off button in Settings | The key fields empty; sync says the key is not set | Unchecked |
| B2 | Fetch the list | Tap Sync now | Home shows the counts | Unchecked |
| B3 | A list of tens of thousands | Sync a bucket with tens of thousands of files | Does not crash midway; counts match; scrolling stays smooth | Unchecked |
| B4 | Video streaming | Open a video | Playback starts within a few seconds | Unchecked |
| B5 | Seek | During playback, drag the seek bar forward | Playback continues without reloading from the start | Unchecked |
| B6 | Music streaming | Tap a song (with Bluetooth connected) | It plays | Unchecked |
| B7 | Photo display | Open a photo, zoom and swipe | Display, zoom and moving between photos work | Unchecked |
| B8 | Recovery from token expiry | Play a long video, then seek after more than 1 hour | Continues without stopping (the token is refetched automatically) | Unchecked |
| M1 | Play, pause, next, previous | Use the controls on the playing screen | They work as pressed | Unchecked |
| M2 | Shuffle and repeat | Toggle the buttons | Order and repetition change | Unchecked |
| M3 | Background and screen lock | Go to Home, turn the screen off | Playback continues | Unchecked |
| M4 | Notification and lock screen controls | Buttons on the notification and lock screen | Play, pause, previous and next work | Unchecked |
| M5 | Saving the playback position | Stop midway through a song, close the app, open the same song | Starts where it stopped | Unchecked |
| BT1 | Play while on Bluetooth | Connect earphones and tap a song | It plays | Unchecked |
| BT2 | Play from earphones | While paused, press play on the earphones | It plays | Unchecked |
| BT3 | Pause from earphones | While playing, pause on the earphones | It stops | Unchecked |
| BT4 | Next from earphones | Next track on the earphones | Goes to the next song | Unchecked |
| BT5 | Previous from earphones | Previous track on the earphones | Goes to the previous song (past 3 seconds in, it goes to the start of the song, the Media3 default) | Unchecked |
| BT6 | Remove the earphones | While playing, put them back in the case or take them out to disconnect | Pauses at once. No sound from the speaker | Unchecked |
| BT7 | Bluetooth disconnect | While playing, turn off Bluetooth on the device | Pauses at once | Unchecked |
| BT8 | Switch to the speaker | While playing, switch the output to the speaker (media output in Quick Settings) | Pauses | Unchecked |
| BT9 | Switch to wired earphones | While playing, plug in wired earphones | Pauses | Unchecked |
| BT10 | No resume on reconnect | After BT6, reconnect the earphones | Does not play | Unchecked |
| BT11 | Earphone controls with the screen locked | Turn the screen off and use the earphones | They work | Unchecked |
| BT12 | Earphone controls in the background | Open another app and use the earphones | They work | Unchecked |
| BT13 | No playback without Bluetooth | With the earphones removed, tap a song or press play in the notification | Does not play, and shows "Cannot play: no Bluetooth earphones connected" | Unchecked |
| BT14 | No playback on app restart | While playing, remove the app from recents and open it again | The last song appears, paused | Unchecked |
| BT15 | Incoming call | While playing, answer a call and hang up | Stops during the call and resumes after. Does not resume if Bluetooth disconnected during the call | Unchecked |
| F1 | Upload | Pick a photo from the bottom right of the folder view | It goes up to B2 and appears in the list (Read and Write key) | Unchecked |
| F2 | Rename, move, delete | Long-press actions | Reflected on B2 (Read and Write key) | Unchecked |
| F3 | Download and offline playback | Download, then play in airplane mode | It plays | Unchecked |

Android versions to check: behavior differs between 8.0 to 12 (output is estimated) and 13 and later (actual output is read), so checking both is best.

## Files on the device (0.4.0)

- [ ] Open from the row with the phone symbol in the Files tab; the key button opens the "All files access" setting. After turning it on and coming back, the list appears
- [ ] Used/total space of internal storage matches the Settings app. With a memory card inserted, its row appears too
- [ ] Images have thumbnails. Tapping a file lets you choose an app to open it
- [ ] New folder, rename, copy and paste, move and paste, and delete are each reflected. Copying to a place with the same name adds "(1)"
- [ ] After moving or deleting photos, the gallery app reflects it too
- [ ] When moving a large video to the memory card, the line at the top shows progress
- [ ] Share hands the file to another app
- [ ] Upload to B2, and it appears in the B2 folder view (with a Read and Write key)
- [ ] No sound, vibration or tap ripple (same as the rule for the whole app)
