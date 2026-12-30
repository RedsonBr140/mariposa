#!/bin/bash
# Makes lib/tls.jar: TLS 1.2 for Android before 5.0, from app/src/tls and Bouncy Castle (downloaded once, checked by hash).
# Called by build.sh when needed. Unused parts are removed and the rest renamed, because Android 2.3 has an old Bouncy Castle.
set -e
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"; SDK="${SDK//\\//}"; R8="$SDK/build-tools/35.0.1/lib/d8.jar"; NEW="$SDK/platforms/android-35/android.jar"
PATH="$(cygpath "${JAVA_HOME//\\//}")/bin:$PATH"; V=1.87; P=github.redsonbr140.msnmessenger.tls
mkdir -p lib; rm -rf lib/classes; mkdir lib/classes
fetch() {
  [ -f "lib/$1-$V.jar" ] || { curl -fsSL -m 120 -o "lib/$1.part" "https://repo1.maven.org/maven2/org/bouncycastle/$1-jdk15to18/$V/$1-jdk15to18-$V.jar"; mv "lib/$1.part" "lib/$1-$V.jar"; }
  echo "$2  lib/$1-$V.jar" | sha256sum -c --quiet
}
fetch bctls 2366fc66e2a6ee121cb903e6bb63fdd0546aa57c95a4b20066f05ac35c3c6cfb
fetch bcprov 0f1ae1e90adbdf1804f53c5bd3b5e43085ae367c0bd82f1035911a810d9e796d
fetch bcutil 103a4bd0665d328ead3e52488f52e21a3ab01f0c0937c3c4ffdf8eefb8c93df3
javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath "$NEW" -cp "lib/bctls-$V.jar;lib/bcprov-$V.jar;lib/bcutil-$V.jar" -d lib/classes $(find app/src/tls -name '*.java')
jar cf lib/own.jar -C lib/classes .
printf '%s\n' "-keep public class $P.TlsSocketFactory { public *; }" "-repackageclasses $P" "-allowaccessmodification" "-dontwarn **" > lib/rules.txt
java -cp "$R8" com.android.tools.r8.R8 --release --classfile --lib "$NEW" --pg-conf lib/rules.txt --output lib/tls.new.jar lib/own.jar lib/bctls-$V.jar lib/bcprov-$V.jar lib/bcutil-$V.jar 2>&1 | grep -iv 'warning\|info\|missing' | head -20 || true
rm -rf lib/classes lib/own.jar; mv lib/tls.new.jar lib/tls.jar; ls -la lib/tls.jar
