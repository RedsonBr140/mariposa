#!/bin/bash
# Usage: ./test.sh       protocol self-check, no network
#        ./test.sh cli   interactive client on this PC; set MSN_USER and MSN_PASS first
#        ./test.sh device [https addresses]   the parts that depend on the phone, on the connected phone
set -e
cd "$(dirname "$0")"
PATH="$(cygpath "${JAVA_HOME//\\//}")/bin:$PATH"; O=build-test; rm -rf "$O"; mkdir -p "$O"
S=app/src/main/java/github/redsonbr140/msnmessenger
javac -nowarn -encoding UTF-8 -d "$O" $S/core/*.java $S/msnp/*.java app/src/test/java/github/redsonbr140/msnmessenger/msnp/*.java
P=github.redsonbr140.msnmessenger.msnp
[ "$1" = cli ] && exec java -cp "$O" $P.MsnpCli app/src/main/res/raw/ca_roots.pem

if [ "$1" = device ]; then
  shift; SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"; SDK="${SDK//\\//}"; export MSYS_NO_PATHCONV=1
  rm -rf "$O"; mkdir -p "$O"
  javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -d "$O" $S/core/*.java $S/msnp/*.java app/src/test/java/github/redsonbr140/msnmessenger/msnp/*.java
  java -cp "$SDK/build-tools/35.0.1/lib/d8.jar" com.android.tools.r8.D8 --min-api 9 --lib "$SDK/platforms/android-35/android.jar" --output "$O/check.jar" $(find "$O" -name '*.class') 2>/dev/null
  ADB="$SDK/platform-tools/adb.exe"
  "$ADB" push "$O/check.jar" /data/local/tmp/check.jar >/dev/null 2>&1; "$ADB" push app/src/main/res/raw/ca_roots.pem /data/local/tmp/ca.pem >/dev/null 2>&1
  "$ADB" shell "mkdir /data/local/tmp/dalvik-cache 2>/dev/null; ANDROID_DATA=/data/local/tmp CLASSPATH=/data/local/tmp/check.jar app_process /system/bin $P.DeviceCheck /data/local/tmp/ca.pem $*"
  exit
fi
timeout 60 java -cp "$O" $P.SelfCheck
