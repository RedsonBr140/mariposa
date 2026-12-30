#!/bin/bash
# Run by the Release workflow after build.sh: makes the GitHub release for the tag and announces it to the application.
set -e
cd "$(dirname "$0")"; . ./env.sh
REPO="${GITHUB_REPOSITORY:?}"; TAG="${GITHUB_REF_NAME:?}"; M=app/src/main/AndroidManifest.xml
CODE=$(grep -oP 'versionCode="\K[0-9]+' $M); NAME=$(grep -oP 'versionName="\K[^"]+' $M)
[ "$TAG" = "v$NAME" ] || { echo "The tag $TAG is not the version in the manifest, $NAME"; exit 1; }
# Updates only install over packages with the same key.
KEY=4198d74c1638d5459cbb22476b876eb6e40a1fb598202e0e3d8a91ac8f603bd5
OLD_APK="mariposa-$NAME-android-2.3-to-4.4.apk"; NEW_APK="mariposa-$NAME-android-5-and-newer.apk"
cp build/messenger-old.apk "build/$OLD_APK"; cp build/messenger-new.apk "build/$NEW_APK"
for f in "$OLD_APK" "$NEW_APK"; do
  java -jar "$BT/lib/apksigner.jar" verify --print-certs --min-sdk-version 21 "build/$f" | grep -q "SHA-256 digest: $KEY" || { echo "$f has the wrong signature"; exit 1; }
done
# What release.sh wrote in the tag.
git fetch -q --force origin "refs/tags/$TAG:refs/tags/$TAG"
NOTES="$(git tag -l --format='%(contents:subject)%0a%(contents:body)' "$TAG")"; NOTES="${NOTES%"${NOTES##*[![:space:]]}"}"
PRE=; [[ $NAME != *-* ]] || PRE=--prerelease
gh release create "$TAG" "build/$NEW_APK" "build/$OLD_APK" --repo "$REPO" --title "Mariposa $NAME" --verify-tag $PRE --notes "$NOTES

- **Android 5 and newer:** \`$NEW_APK\`
- **Android 2.3 to 4.4:** \`$OLD_APK\`"

# Announced last, when the files are there. The first package is for the old ones, which know nothing of the second.
git fetch -q origin main; git checkout -q -B main origin/main
node -e '
const [code, versionName, notes, oldApk, newApk, repo] = process.argv.slice(1), fs = require("fs");
const file = f => ({ apk: `https://github.com/${repo}/releases/download/v${versionName}/${f}`,
  sha256: require("crypto").createHash("sha256").update(fs.readFileSync("build/" + f)).digest("hex") });
fs.writeFileSync("docs/update.json", JSON.stringify({ versionCode: +code, versionName, notes, ...file(oldApk), modern: { minSdk: 21, ...file(newApk) } }, null, 2) + "\n");
' "$CODE" "$NAME" "$NOTES" "$OLD_APK" "$NEW_APK" "$REPO"
git config user.name "github-actions[bot]"; git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git add docs/update.json; git commit -qm "Announce $NAME"; git push -q origin main
gh api -X POST "repos/$REPO/pages/builds" --silent || echo "The page was not rebuilt; the application reads the file in the repository instead"
