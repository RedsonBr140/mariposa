#!/bin/bash
# Run this once, on your own computer: gives GitHub Actions the signing key in keystore/, as encrypted secrets of the repository.
# Whoever controls the GitHub account can then sign updates. Keep your own copy: GitHub never shows secrets again.
set -e
cd "$(dirname "$0")"; REPO=RedsonBr140/mariposa
base64 -w0 keystore/messenger.keystore | gh secret set KEYSTORE_BASE64 --repo $REPO
tr -d '\r\n' < keystore/password.txt | gh secret set KEYSTORE_PASSWORD --repo $REPO
gh secret list --repo $REPO
