#!/bin/bash
# Usage: ./release.sh "What is new"   Tags the version in the manifest; GitHub Actions then builds, signs, publishes and announces it.
# First raise versionCode and versionName in the manifest, and commit.
set -e
cd "$(dirname "$0")"
NOTES="${1:?Say what is new}"; NAME=$(grep -oP 'versionName="\K[^"]+' app/src/main/AndroidManifest.xml); CODE=$(grep -oP 'versionCode="\K[0-9]+' app/src/main/AndroidManifest.xml)
[ -z "$(git status --porcelain)" ] || { echo "Commit first"; exit 1; }
git pull -q --rebase
[ "$CODE" -gt "$(grep -oP '"versionCode": \K[0-9]+' docs/update.json)" ] || { echo "Raise versionCode first: $CODE is already published"; exit 1; }
./test.sh; git push
git tag -a "v$NAME" -m "$NOTES"; git push origin "v$NAME"
echo "Progress: https://github.com/RedsonBr140/mariposa/actions"
