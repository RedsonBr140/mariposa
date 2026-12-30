#!/bin/bash
# For GitHub Actions: installs the parts of the Android SDK that build.sh uses.
set -e
yes 2>/dev/null | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "build-tools;35.0.1" "platforms;android-35" "platforms;android-10" > /dev/null || true
for f in build-tools/35.0.1/aapt2 platforms/android-35/android.jar platforms/android-10/android.jar; do
  [ -f "$ANDROID_HOME/$f" ] || { echo "Missing: $f"; exit 1; }
done
