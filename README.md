# Mariposa

An unofficial Messenger for Android 2.3 and newer that signs in to [CrossTalk](https://crosstalk.im), with the look of MSN China 7.1.

![Contacts, chats and a conversation on Android 4.3, with made-up contacts](docs/screenshots/android-4.3.png)

**This is a beta (0.9).** The program is new code. It is not made, approved or supported by Microsoft, MSN China, CrossTalk or the makers of Messenger Plus!.

## Install

1. Get the `.apk` from [Releases](https://github.com/RedsonBr140/mariposa/releases).
2. Open it on the phone and allow installing from unknown sources.

Android 14 and newer refuse applications made for versions as old as 4.3. There it only installs from a computer:

    adb install --bypass-low-target-sdk-block mariposa-0.9-beta.apk

You need a CrossTalk account. The application looks for new versions on this project's page and asks before installing one.

## What it does

- Chats, nudges, emoticons, files, voice clips and photos, display pictures, groups, offline messages, history
- From Messenger Plus!: formatted names, quick texts, commands such as `/me` and `/all`, personalized statuses, automatic replies, contact alerts,
  event history, contact clean-up, app lock, search in chats and export
- News, registration and banners come from CrossTalk

## Good to know

- Saved passwords are encrypted on Android 4.3 and newer. Older versions have no key store, so there anyone with root access to the phone can read one.
- News and registration do not open on Android 2.3: it cannot verify crosstalk.im's kind of certificate. Signing in, chatting and updating are not affected.
- Weibo sharing is in the code but switched off.

## Build

On Windows with Git Bash, JDK 21 and the Android SDK (build-tools 35.0.1, platforms android-10 and android-35), and your own signing key as
`keystore/messenger.keystore` with its password in `keystore/password.txt`:

    ./build.sh          # build/messenger.apk
    ./test.sh           # protocol self-check, no network

[How it is built](docs/ARCHITECTURE.md) has the rest.

## Rights

No licence has been chosen for the code yet. The pictures, sounds and original texts of the interface belong to Microsoft and are not covered by any
licence given here; Weibo's logo belongs to Sina. Included: [DejaVu Sans](app/src/main/assets/DejaVuSans-LICENSE.txt) and parts of
[Bouncy Castle](app/src/main/assets/BouncyCastle-LICENSE.txt).
