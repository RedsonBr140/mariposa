#!/bin/bash
# Usage: ./build.sh [check]   check = compile only. Set OUT=<dir> to build in a separate directory.
# Makes both packages from the same code: $OUT/messenger-old.apk for Android 2.3 to 4.4, $OUT/messenger-new.apk for 5.0 and newer.
# DEMO=1 replaces the protocol with made-up contacts, to look at the screens without a server.
# Everything except compat/ is compiled against Android 2.3.3, so newer API calls fail the build.
# Without keystore/ the packages are left unsigned, as *-unsigned.apk.
set -e
cd "$(dirname "$0")"; . ./env.sh
SRC=app/src/main; O="${OUT:-build}"; rm -rf "$O/gen" "$O/classes" "$O/compat"; rm -f "$O"/messenger*.apk; mkdir -p "$O/gen" "$O/classes" "$O/compat"
KS=keystore/messenger.keystore

# link <output> <oldest Android> <Android it is made for>
link() {
  "$BT/aapt2" link -o "$1" -I "$NEW" --manifest "$SRC/AndroidManifest.xml" --java "$O/gen" \
    --min-sdk-version "$2" --target-sdk-version "$3" --auto-add-overlay -A "$SRC/assets" "$O/res.zip"
}
"$BT/aapt2" compile --dir "$SRC/res" -o "$O/res.zip"
link "$O/old.apk" 9 18
link "$O/new.apk" 21 28

T=lib/tls.jar; [ -f $T ] && [ -z "$(find app/src/tls tls.sh -newer $T)" ] || bash tls.sh
JC="javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8"
find "$SRC/java" -path '*/compat/*' -name '*.java' > "$O/compat.txt"
find "$SRC/java" "$O/gen" -name '*.java' -not -path '*/compat/*' > "$O/main.txt"
[ -z "$DEMO" ] || { grep -v 'msnp/MsnpClient.java' "$O/main.txt" > "$O/demo.txt"; find app/src/demo/java -name '*.java' >> "$O/demo.txt"; mv "$O/demo.txt" "$O/main.txt"; }
$JC -bootclasspath "$NEW" -d "$O/compat" @"$O/compat.txt"
$JC -bootclasspath "$OLD$SEP$BT/core-lambda-stubs.jar" -cp "$O/compat$SEP$T" -d "$O/classes" @"$O/main.txt"
[ "$1" = check ] && { echo "compile OK"; exit 0; }
find "$O/classes" "$O/compat" -name '*.class' > "$O/cls.txt"

# finish <old|new> <oldest Android> [more code]
finish() {
  local N="$O/messenger-$1" D="$O/dex-$1"; rm -rf "$D"; mkdir -p "$D"
  java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api "$2" --lib "$NEW" --classpath "$T" --output "$D" $3 @"$O/cls.txt"
  (cd "$D" && jar uf "../$1.apk" classes*.dex)
  "$BT/zipalign" -f 4 "$O/$1.apk" "$N-unsigned.apk"; rm "$O/$1.apk"
  [ -f "$KS" ] || return 0
  java -jar "$BT/lib/apksigner.jar" sign --ks "$KS" --ks-pass file:keystore/password.txt --min-sdk-version "$2" \
    --v1-signing-enabled true --v2-signing-enabled true --out "$N.apk" "$N-unsigned.apk"
  java -jar "$BT/lib/apksigner.jar" verify --min-sdk-version "$2" "$N.apk"
}
# Android 5.0 and newer have TLS 1.2, so only the old package brings its own.
finish old 9 $T
finish new 21
[ -f "$KS" ] || echo "No keystore/: not signed"
ls -la "$O"/messenger*.apk
