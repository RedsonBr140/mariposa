# Mariposa

An unofficial Messenger for Android 2.3 and newer that signs in to [CrossTalk](https://crosstalk.im), with the look of MSN China 7.1.

![Contacts, chats and a conversation on Android 4.3, with made-up contacts](docs/screenshots/android-4.3.png)

**This is a beta.** The program is new code. It is not made, approved or supported by Microsoft, MSN China, CrossTalk or the makers of Messenger Plus!.

## Install

1. From [Releases](https://github.com/RedsonBr140/mariposa/releases), get the file for your phone: `android-5-and-newer.apk` or `android-2.3-to-4.4.apk`.
2. Open it on the phone and allow installing from unknown sources.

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

On Linux, or on Windows with Git Bash, with JDK 21 and the Android SDK (build-tools 35.0.1, platforms android-10 and android-35). To get
signed packages, put your own key in `keystore/messenger.keystore` and its password in `keystore/password.txt`:

    ./build.sh          # both packages, in build/
    ./test.sh           # protocol self-check, no network

[How it is built](docs/ARCHITECTURE.md) has the rest.

## Rights

The code is under the [MIT licence](LICENSE). **The licence does not cover the pictures, sounds and original texts of the interface:** they belong to
Microsoft, and Weibo's logo belongs to Sina. Included: [DejaVu Sans](app/src/main/assets/DejaVuSans-LICENSE.txt) and parts of
[Bouncy Castle](app/src/main/assets/BouncyCastle-LICENSE.txt).
