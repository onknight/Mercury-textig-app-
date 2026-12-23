# Mercury
<img src="https://github.com/onknight/Mercury-textig-app-/blob/main/Messager%20App%20Wallpaper.jpg?raw=true" alt="Mercury App Wallpaper" width="400" />

AI Artist, Hobbyist Coder & Disability Advocate 🎨💻 | Offline-first apps, home servers & digital art 🏠 | ☕ buymeacoffee.com/onknightstudios

**Big-button texting for Android, by Onknight Studios.**

Mercury replaces your phone's texting app with twelve big photo tiles. To text someone, you tap
their face. It's built for people who find phones confusing, like a parent who isn't tech-savvy
or a friend in a retirement home. It can read messages aloud and take replies by voice.

> Screenshot coming soon: `docs/screenshots/home.png`

<!-- When you add screenshots, replace the line above with:
<p align="center">
  <img src="docs/screenshots/home.png" width="260" alt="Mercury home screen">
  <img src="docs/screenshots/chat.png" width="260" alt="A conversation in Mercury">
</p>
-->

## Features

- **12 speed-dial tiles** with contact photos on a Hermes-style wallpaper. Tap a tile to text that
  person, or press and hold it to edit. In Edit mode, drag tiles to rearrange them.
- **Texts and picture messages.** Attach a photo, or share one to Mercury from the Gallery.
  Incoming pictures show right in the chat.
- **Read aloud.** Tap the speaker on any message. With **Auto-Read** on, new texts are read out as
  they arrive, and any music turns down while Mercury speaks.
- **Voice replies.** Tap the mic and say your message.
- **Your own look.** Choose any wallpaper and any accent colour: 12 presets, sliders, or a hex
  code.
- **Other apps per tile.** A tile can open WhatsApp, Signal, Telegram or Facebook Messenger instead
  of a text.
- **Conversations.** Every thread in one list, with unread ones highlighted. Press and hold one to
  delete it or save it as a `.txt` file. **Delete all** clears everything.
- **No ads, no tracking, no internet permission.** Messages stay in Android's own message
  database on your phone.

## Install

Mercury isn't on the Play Store yet. Download the APK from
[**Releases**](../../releases), then follow **[the install guide](docs/INSTALL.md)**. Android
shows a few warnings for any texting app that isn't from the Play Store, and the guide walks
through each one.

Requirements: Android 8.0 or newer, with a SIM card that can text. Picture messages also need
mobile data turned on.

## Build it yourself

1. Install [Android Studio](https://developer.android.com/studio) with Android SDK 35.
2. Clone this repo and open the folder with **File > Open**. Let Gradle sync.
3. Choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
   The APK lands in `app/build/outputs/apk/debug/`.

You can also build from the command line with `./gradlew assembleDebug` (or `gradlew.bat
assembleDebug` on Windows).

The tech: plain Java 17, minSdk 26, target SDK 35, and **no third-party libraries**. Mercury
includes its own small MMS encoder and decoder (`MmsPdu.java`).

## How it's put together

| File | What it does |
|---|---|
| `MainActivity` | Home screen: tile grid, edit mode, wallpaper, colours, and the default-app request |
| `ChatActivity` | A conversation: bubbles, pictures, read-aloud, dictation, sending |
| `ConversationsActivity` | List of all conversations; delete and save as text |
| `SmsSender` / `SmsReceiver` | Sending and receiving texts |
| `MmsSender` / `MmsReceiver` / `MmsStore` / `MmsPdu` | Picture messages: build, send, download, read and store |
| `MmsFileProvider` | Hands MMS data to Android's MMS service |
| `ConversationExporter` | Saves a conversation as a text file |
| `MercuryTheme` / `ColorPickerDialog` | Accent colour and the shapes drawn in it |
| `TtsHelper` | Text-to-speech, lowering music while it talks |
| `HeadlessSmsSendService` | "Reply with a message" from the incoming-call screen |

## Permissions, and why

| Permission | Used for |
|---|---|
| SMS (read, send, receive), MMS, WAP push | Being your texting app |
| Contacts | Names and photos on tiles and in conversations |
| Microphone | Voice replies (only while you hold the mic) |
| Notifications | New-message alerts |

## Known limits

- Picture messages are one-to-one. Group messages, videos and voice clips aren't supported yet.
- WhatsApp, Signal and Telegram tiles need the number saved with its country code (`+1…`).
- Messenger can only open the app, because it has no way to open a chat by phone number.
- Auto-Read speaks up to about 300 characters of each message.

See [CHANGELOG.md](CHANGELOG.md) for version history.

---

Mercury is an Onknight Studios project. Mercury is the Roman name for Hermes, the messenger of
the gods.
