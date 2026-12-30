#!/bin/bash
# Usage: ./release.sh "What is new"   Builds, makes a GitHub release for the version in the manifest, and announces it to the application.
# Commit everything first. Needs keystore/ and a signed-in gh.
set -e
cd "$(dirname "$0")"
REPO=RedsonBr140/mariposa; NOTES="${1:?Say what is new}"; M=app/src/main/AndroidManifest.xml
[ -z "$(git status --porcelain)" ] || { echo "Commit first"; exit 1; }
CODE=$(grep -oP 'versionCode="\K[0-9]+' $M); NAME=$(grep -oP 'versionName="\K[^"]+' $M); APK=mariposa-$NAME.apk
./test.sh; ./build.sh; cp build/messenger.apk "build/$APK"
git push
PRE=; [[ $NAME == *-* ]] && PRE=--prerelease
gh release create "v$NAME" "build/$APK" --repo $REPO --title "Mariposa $NAME" --notes "$NOTES" --target "$(git rev-parse HEAD)" $PRE
# Announced last, when the file is there.
node -e 'const [code,name,notes,file,repo]=process.argv.slice(1),fs=require("fs");fs.writeFileSync("docs/update.json",JSON.stringify({versionCode:+code,versionName:name,notes,
apk:`https://github.com/${repo}/releases/download/v${name}/${file.split("/").pop()}`,sha256:require("crypto").createHash("sha256").update(fs.readFileSync(file)).digest("hex")},null,2)+"\n")' \
  "$CODE" "$NAME" "$NOTES" "build/$APK" "$REPO"
git add docs/update.json; git commit -m "Announce $NAME"; git push
