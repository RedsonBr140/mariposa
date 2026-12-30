#!/bin/bash
# Usage: ./build.sh [check]   check = compile only. Set OUT=<dir> to build in a separate directory.
# DEMO=1 replaces the protocol with made-up contacts, to look at the screens without a server.
# Everything except compat/ is compiled against Android 2.3.3, so newer API calls fail the build.
set -e
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"; SDK="${SDK//\\//}"
BT="$SDK/build-tools/35.0.1"; NEW="$SDK/platforms/android-35/android.jar"; OLD="$SDK/platforms/android-10/android.jar"
JH="${JAVA_HOME//\\//}"; PATH="$(cygpath "$JH")/bin:$PATH"
SRC=app/src/main; O="${OUT:-build}"; rm -rf "$O/gen" "$O/classes" "$O/compat" "$O/dex"; mkdir -p "$O/gen" "$O/classes" "$O/compat" "$O/dex"
"$BT/aapt2" compile --dir "$SRC/res" -o "$O/res.zip"
"$BT/aapt2" link -o "$O/base.apk" -I "$NEW" --manifest "$SRC/AndroidManifest.xml" --java "$O/gen" \
  --min-sdk-version 9 --target-sdk-version 18 --auto-add-overlay $([ -d "$SRC/assets" ] && echo "-A $SRC/assets") "$O/res.zip"
T=lib/tls.jar; [ -f $T ] && [ -z "$(find app/src/tls tls.sh -newer $T)" ] || ./tls.sh
JC="javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8"
find "$SRC/java" -path '*/compat/*' -name '*.java' > "$O/compat.txt"
find "$SRC/java" "$O/gen" -name '*.java' -not -path '*/compat/*' > "$O/main.txt"
[ -n "$DEMO" ] && { grep -v 'msnp/MsnpClient.java' "$O/main.txt" > "$O/demo.txt"; find app/src/demo/java -name '*.java' >> "$O/demo.txt"; mv "$O/demo.txt" "$O/main.txt"; }
[ -s "$O/compat.txt" ] && $JC -bootclasspath "$NEW" -d "$O/compat" @"$O/compat.txt"
$JC -bootclasspath "$OLD;$BT/core-lambda-stubs.jar" -cp "$O/compat;$T" -d "$O/classes" @"$O/main.txt"
[ "$1" = check ] && { echo "compile OK"; exit 0; }
find "$O/classes" "$O/compat" -name '*.class' > "$O/cls.txt"
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 9 --lib "$NEW" --output "$O/dex" $T @"$O/cls.txt"
cp "$O/base.apk" "$O/unsigned.apk"; (cd "$O/dex" && jar uf ../unsigned.apk classes*.dex)
"$BT/zipalign" -f 4 "$O/unsigned.apk" "$O/aligned.apk"
KS=keystore/messenger.keystore
java -jar "$BT/lib/apksigner.jar" sign --ks "$KS" --ks-pass "file:keystore/password.txt" --min-sdk-version 9 --v1-signing-enabled true --v2-signing-enabled true --out "$O/messenger.apk" "$O/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify --min-sdk-version 9 "$O/messenger.apk"; ls -la "$O/messenger.apk"
