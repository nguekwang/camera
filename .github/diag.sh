T=dev.nguekwang.camera.test/androidx.test.runner.AndroidJUnitRunner
P=dev.nguekwang.vnitas
adb logcat -G 16M
for c in $P.ReopenTest#clearTask $P.ReopenTest#home $P.DocPictureTest,$P.SleepPlaybackTest#studioSong $P.DocPictureTest,$P.SleepPlaybackTest#studioSong $P.DocPictureTest,$P.SleepPlaybackTest#studioSong; do
  adb logcat -c; adb logcat -b events -c
  echo "=== $c"
  timeout 200 adb shell am instrument -w -e class $c $T | grep -vE "glBind" | head -30
  adb logcat -b main,system,events,crash -d | grep -E 'am_(create|destroy|unbind|proc|kill|wtf)[a-z_]*.*(camera|PlaybackService)|MediaSessionImpl|ReopenTest|PhoneTest: press|TestRunner: (started|finished)|FATAL|Session ID|PlaybackService|wm_(on_(create|start|stop|destroy)_called).*vnitas' | tail -110
done
true
