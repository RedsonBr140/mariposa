# Read by the other scripts: where the Android SDK and Java are, on Windows (Git Bash) and on Linux.
SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"; SDK="${SDK//\\//}"
BT="$SDK/build-tools/35.0.1"; NEW="$SDK/platforms/android-35/android.jar"; OLD="$SDK/platforms/android-10/android.jar"
if command -v cygpath >/dev/null; then SEP=';'; PATH="$(cygpath "${JAVA_HOME//\\//}")/bin:$PATH"; else SEP=:; [ -z "$JAVA_HOME" ] || PATH="$JAVA_HOME/bin:$PATH"; fi
