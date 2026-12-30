# Mariposa: how it is built

A new client for CrossTalk (crosstalk.im), speaking MSNP15, with the interface of MSN China 7.1 for Android.
Package `github.redsonbr140.msnmessenger`, minSdk 9 (2.3), targetSdk 18 (4.3); the package for newer Android has minSdk 21 (5.0) and targetSdk 28 (9).

## Layers
- `core/`   shared models and the `MsnClient` / `MsnListener` interfaces. Plain Java.
- `msnp/`   protocol implementation. Plain Java, no `android.*` imports, so it also runs on a PC.
- `app/`    `App.get()`: client, `Events` (main-thread event fan-out), `Prefs`, `Store` (history), open conversations.
- `ui/`     activities, one per original screen. Shared widgets in `ui/view/`.
- `online/` Weibo, ads, news, registration, updater: anything using a web service other than MSNP.
- `tls/`    in `app/src/tls`: TLS 1.2 for old Android, built separately by `tls.sh`.
- `compat/` the only place allowed to use APIs newer than Android 2.3.3, guarded by SDK level.

## Rules
1. New code, written to be read. The decompiled originals are reference for behaviour and appearance; do not paste
   their code or carry over their structure (static state, integer event codes, one-letter names).
2. The UI matches the original 1:1: same layouts, drawables, strings, dimensions, menus, dialogs, transitions, night mode.
   Use the existing files in `res/`. User-visible text goes in `res/values/strings.xml` (English) and `values-zh-rCN`.
3. Java 8 syntax is fine (lambdas), but only APIs in Android 2.3.3: no try-with-resources, `StandardCharsets`,
   `Objects`, `java.time`, streams, or `String.join`. The build enforces this.
4. No network or disk work on the main thread, except small `Prefs` reads and writes.
5. TLS certificates and host names are always verified. Never log passwords, tickets, tokens or message text.
6. No placeholder features: if a service cannot work, the screen says so plainly instead of faking success.
7. No third-party libraries, except the shrunk part of Bouncy Castle in `lib/tls.jar` (see below).

## Building
`OUT=build ./build.sh` makes `build/messenger-old.apk` and `build/messenger-new.apk`; `./build.sh check` only compiles. When several people build at once,
each uses their own `OUT=build-<name>`.

## Shared entry points
- Every activity extends `BaseActivity` (except `MainActivity`, an `ActivityGroup` hosting the three tabs).
- `ConversationActivity.start(Context, String peer)` and `HistoryActivity.start(Context, String peer)`;
  `ContactInfoActivity.start(Context, String email)`; `UpdateChecker.check(Activity, boolean userAsked)`,
  `AdBanner.attach(Activity, View adView, ImageView adImage)`, `Weibo.share(Activity, String text, String imagePathOrNull)`
  and `RegisterActivity`, `WebInfoActivity` (online, in `online/` and `ui/`).
- `Emoticons.format(Context, CharSequence) -> CharSequence`, in `ui/`, turns text codes into images.
- `Avatars.load(ImageView, String email)`, in `app/`, shows and caches display pictures, with the original default image.

### Helpers
- `ui/view/MsnDialog`: the original's alert dialog (title bar with icon, black at night), as a builder with `Runnable` buttons;
  `MsnDialog.info(context, text)` is the plain "Notification / OK" box. Use it instead of `AlertDialog.Builder`.
- `BaseActivity.notice(text)`: the dark error strip over the bottom of the screen (`toEraseNotify*` views), a toast where there is none.
- `BaseActivity.main(callback)`: wraps an `MsnClient.Callback` so it runs on the main thread, and not after the screen closed.
- `BaseActivity.needsSession()`: override to return true in a screen that is useless while signed out. After process death such a
  screen is sent to Splash and closed: after `super.onCreate`, return at once if `isFinishing()`. `msn.self()` may be null while reconnecting.
- `app.session`: who is signed in and whether we are connecting or reconnecting; change status through `app.session.setPresence`.
- `Status.*`, in `ui/`: text and icons for a `Presence`. `ContactNames.name/message(contact)`, in `app/`: the name and personal
  message to show; honours the "do not update nicknames" setting.
- `MenuButton.attach(activity)`, in `compat/`: a three-dot button at the top right of a screen with an options menu, only on phones
  without a menu key (which could not open the menu otherwise). The tabs of MainActivity have one already.
- `MessengerService` posts message notifications and plays the message, nudge and contact-online sounds and vibration; screens do not.
- `MainActivity.showTab(context, tab)`: 0 contacts (or sign-in), 1 chats, 2 browser. `MainActivity.showChats(context)`: the chats tab.
- System messages (type SYSTEM) are kept in the conversation `Conversation.SYSTEM`; SessionList opens `NotificationActivity` for it.

## Checking

- `./test.sh`: protocol self-check on this PC, no network.
- `./test.sh cli`: sign in from this PC. Set `MSN_USER` and `MSN_PASS` first; they are read from nowhere else.
- `./test.sh device https://...`: the phone's own cryptography, XML and TLS, on the connected phone.
- `DEMO=1 OUT=build-demo ./build.sh`: made-up contacts instead of the protocol, to look at the screens.

## The two packages

Both come from the same code and have the same name, key and version, so one can replace the other; only going from the new one back to the old one
means uninstalling first. Android 14 and later refuse what targets Android 4.3, hence the new one. It targets Android 9: that is accepted everywhere,
while files stay where they were and notifications need no extra question. What follows from it, without effect in the old one:

- Camera, microphone and storage are asked for when needed: `BaseActivity.ask(permission, then)`, which carries on whatever the answer was. It
  does not work for screens inside MainActivity. Without storage, chat files go to the application's own folder (`ChatFiles`).
- Files are handed to other applications through `ChatFileProvider` and `UpdateProvider`, never as paths.
- It has no Bouncy Castle: `Tls` uses it below Android 5.0 only.

Do not probe CrossTalk's servers in bursts: their HTTPS stopped answering this network for up to an hour after that on 2026-12-30.

## TLS on old Android

GitHub accepts nothing older than TLS 1.2. Android 2.3 has only TLS 1.0, and Android 4 lacks the ciphers GitHub wants, so there certificates alone
do not help. Below Android 5.0 `online/Tls` therefore uses `tls/TlsSocketFactory`, made with Bouncy Castle: TLS 1.2 only, and certificates checked
against the phone's authorities or `res/raw/ca_roots.pem`. The sign-in goes through it too. `tls.sh` downloads Bouncy Castle, checks its hash,
removes what is not used and renames the rest, because Android 2.3 has an old copy under the original names. Android 2.3 cannot check ECDSA
certificates, so sites that have nothing else (crosstalk.im itself, thus news and registration) do not open there.

## Saved passwords

`compat/Secrets` encrypts them with a key in Android's key store from Android 4.3 on; `app/Accounts` converts those saved earlier. Older versions
have no key store: there the password is readable by whoever has root access to the phone.

## Advertisements

CrossTalk's configuration for Windows Live Messenger (MsgrConfig.asmx) names a banner page, `AdBanner20URL`, to be loaded again every 300 seconds:
one 234x60 image in a link. `online/AdBanner` reads that page and shows the image in the original's strip. `ads.url` empty turns it off.

## Weibo

Everything is still there, but shown only when `weibo.app_key` is set.

## Releases and updates

`update.url` is `docs/update.json`, served by GitHub Pages or, if that does not answer, straight from the repository; the packages are files of the GitHub release. Its first package is for old
phones, "modern" the one for Android 5.0 and newer. To publish: raise `versionCode` and `versionName` in the manifest, commit, and run
`./release.sh "What is new"`. That only makes a tag; the workflow `release.yml` tests, builds, signs and publishes (`publish.sh`). It has the key as
secrets, set once by `./ci-secrets.sh`. Android itself refuses a package signed with another key, so
`keystore/` must never be lost, and never be published.

## Messenger Plus! formatting

`core/PlusText` reads the codes, `ui/PlusFormat` draws them, `ui/PlusEditor` is the button bar in the profile dialog.
Show a name with `Emoticons.formatSmall(ContactNames.name(c))`; use `ContactNames.plain(c)` in sentences, notifications, sorting and searching.
The colour numbers and codes follow what emesene supported; no code was taken from it (it is GPL).

## Pictures, nicknames, commands, automatic replies

- Pictures: `msnp/Soap.picture` gets the server's copy (also for offline people and the user), P2P gets the one a contact offers while online. `app/Avatars` decides which to keep and when to ask again. A picture chosen in the app is also stored on the server (`storePicture`); that upload has not been tried live.
- `app/Nicknames`: names the user gives to contacts, on the phone only. `ContactNames.own` is the contact's own name.
- `core/ChatCommand`: what counts as a "/" command. `ConversationActivity.run` carries it out.
- `app/AutoReply`: one reply per contact while away or busy, never to something that looks automatic.

## Contact alerts, event history, contact clean-up

- `core/ContactWatch` decides what counts as news. The reports after signing in or reconnecting are compared once, when they have settled, and
  what differs is recorded as "noticed later", never announced. `app/ContactEvents` feeds it and writes to `app/EventStore` (`events.db`,
  the newest 1000 events per account, plus who was last seen when). `app/ContactAlerts` holds the choices per contact and announces.
- The general "contact online" sound stays in `MessengerService`; an alert for signing in is silent while that option is on, as it has sounded already.
- `Contact.hasUser` comes from the Reverse role of FindMembership (`msnp/ReverseList`), and from ADL/RML with list 8 while signed in. It is null
  ("unknown") if that list is missing, empty or partly unreadable. That CrossTalk sends it completely has not been confirmed live.
- `MsnClient.removeContacts` and `setBlocked` with a list read the contact list again only once, to spare the server.

## Characters the phone lacks

`ui/SpareFont` draws them with the bundled DejaVu Sans (`assets/`, licence beside it). Names go through it in `Emoticons`; wrap other
texts that contain a name in `SpareFont.plain`. Keep assets out of subfolders: aapt2 on Windows writes their paths with a backslash.
`app/EmulatorRepaint` works around windows that stay black on the Android 2.x emulator.

## Quick texts, tags and messages without emoticons or formatting

- What is typed goes through `core/QuickText.resolve` (automatic replacement, once) and `ChatCommand`, then `ConversationActivity.run`. Quick texts
  chosen from the menu (`ui/QuickTextDialogs`, kept by `app/QuickTexts`) enter at `run`, so a command among them behaves like a typed one.
- `app/QuickTexts.compose` makes the text for one contact; `core/Outgoing` replaces the tags in one pass, only in what the user wrote. (!N) is the
  contact's own name, never the user's private nickname. Plus!'s tags for the IP address, the music playing and the system are left out on purpose.
- MSN cannot say "no emoticons" or "no formatting", so /noicon and /text put a zero-width space into each code. `Emoticons` and
  `PlusText.plainMessage` take it out for display; the history keeps the text as sent. Use `plainMessage` when searching or exporting messages.
- `/all` sends to `App.conversations` without the system messages, one `App.send` each, after asking. It only takes messages, not other commands.
- `PlusText`: [N] ends all formatting. In a message it is text unless something is formatted at that point, so that "a[n]" can be written.
## Personalized statuses

- `core/ActiveStatus` decides what name and message to show, and what to restore; `app/Statuses` stores it per account and carries it out;
  `ui/StatusPresets` has the dialogs, opened from the status chooser. The state is written before anything is sent, and kept after the status
  ends until a sign-in shows that the server has the user's own name and message again.
- Change the user's name, message or presence only through `app.session` (`setDisplayName`, `setPersonalMessage`, `setPresence`), never
  `app.msn`: that is how an edit is told from the tag, and how picking another status ends the personalized one.
- A tagged name stays within 129 characters and 387 percent-encoded ones, MSN's own limits; CrossTalk's have not been measured.
## App lock, search, export, automatic files, typing notices

- `app/AppLock` knows whether the app is locked, `core/LockCode` holds the hash, the grace time and the waits after wrong attempts.
  `BaseActivity.onResume` is the one gate: while locked it hides the screen and brings up `ui/LockActivity` on top. So every activity must
  extend `BaseActivity`. One that shows nothing private overrides `behindLock()`. In your own `onResume`, return if `AppLock.isLocked()`
  before marking anything as read or showing a dialog; `onResume` comes again after unlocking. Use `app.prompt` for dialogs that arrive by themselves.
- A notification with a name or text must first ask `AppLock.concealing()`. `MessengerService.showMessage` does this for messages, `ContactAlerts.announce` for alerts; alerts already showing are removed when the app is left.
- With a password set, all screens but the lock screen are `FLAG_SECURE`: blank in recent apps and in screenshots, also those made with adb.
- `ui/ChatSearch` and `ui/ChatExport` read the history in parts with `Store.page`. Matching is done in `core/TextSearch`, because
  SQLite ignores case for a to z only. `core/ChatLog` writes the exported file and escapes HTML.
- `app/AutoAccept` remembers the contacts whose files are received without asking, `core/FileRules` decides about each file.
- The rows in Settings are `ui/PrivacySettings`, with the layout `settings_privacy`.
