#!/usr/bin/env bash
# phone-tests.sh BUILD CLASS,CLASS: runs these tests (app/src/androidTest) on the emulator that is
# up, with the app built as BUILD (debug, r8check). Only "OK (n tests)" from the phone's side counts:
# Gradle calls it a success too when the app closes before any test has begun. After a failure the phone's log of the audio, the app and its activities is
# printed, because what stopped the playback is seen only there.
# With REPEAT above 1 it looks for failures that come and go: it runs that many times and
# reports them, but does not fail.
build="$1"
classes="$2"
repeat="${REPEAT:-1}"
adb install -r app/build/outputs/apk/$build/app-$build.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/$build/app-$build-androidTest.apk || exit 1
adb logcat -G 16M
failed=0
for ((i = 1; i <= repeat; i++)); do
  adb logcat -b all -c
  timeout 480 adb shell am instrument -w -e timeout_msec 130000 \
    -e class "$classes" \
    dev.nguekwang.camera.test/androidx.test.runner.AndroidJUnitRunner | tee test-result.txt
  if grep -qE '^OK \([1-9][0-9]* tests?\)' test-result.txt; then
    echo "Run $i of $repeat: passed"
    continue
  fi
  failed=$((failed + 1))
  echo "Run $i of $repeat: FAILED"
  pid=$(adb shell pidof dev.nguekwang.camera | tr -d '\r')
  echo "::group::The phone's log"
  adb logcat -b main,system,events,crash -d | grep -E "^[^ ]+ [^ ]+ +${pid:-none} |AndroidRuntime|SleepPlayback|PhoneTest|TestRunner|Audio|MediaFocus|MediaSession|ActivityManager|PowerManager|DeviceIdle|(am|wm)_[a-z_]+.*(camera|vnitas)" |
    grep -vE 'EGL_emulation|HWUI|gralloc|Choreographer' | tail -4000
  echo "::endgroup::"
done
echo "$failed of $repeat failed"
[ "$repeat" -gt 1 ] || [ "$failed" -eq 0 ]
