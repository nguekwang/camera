#!/usr/bin/env bash
# Installs what android-emulator-runner needs, and tries again when a download breaks off: the
# action itself tries once, and then the check fails without having tested anything.
sdk="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
yes 2>/dev/null | "$sdk" --licenses > /dev/null
for try in 1 2 3 4; do
  if "$sdk" --install platform-tools emulator 'build-tools;37.0.0' 'platforms;android-34' \
    'system-images;android-34;google_apis;x86_64' > /dev/null && "$ANDROID_HOME/emulator/emulator" -version; then
    exit 0
  fi
  echo "Download $try failed." >&2
  sleep $((try * 10))
done
exit 1
