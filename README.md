# Sabi

Say what is on your mind and get a checklist. *Sabi* is Filipino for "said".

**[Download the latest version](https://github.com/4cesu/Sabi/releases/latest)**

<p>
  <img src="design/screenshots/speak.png" width="250" alt="Spoken words sorted into three lines to tick off">
  <img src="design/screenshots/note.png" width="250" alt="A checklist with ticked lines, a color and a reminder">
  <img src="design/screenshots/notes-dark.png" width="250" alt="All notes in the dark theme">
</p>

## What it does

**Turns talking into a list**
- Say "bili ng gatas tapos bayad ng kuryente" and get two lines to tick off
- Understands pauses and words such as "tapos", "saka", "then" and "next", in Filipino, English or both
- Every word is saved the moment you say it, and "What I said" always shows your own words
- Split, join, move or correct a line in one tap. Typing works too

**Keeps your notes in order**
- Checklists and plain notes with colors, pins, search and an archive
- One To do page with everything that is still open
- A reminder for each note, and a Talk button for your home screen
- Share any note as text

**Optional AI helper**
- Sorts, corrects, shortens or translates a note, or does what you ask
- Uses your own API key from Google Gemini, OpenRouter, NVIDIA NIM, OpenAI, Anthropic Claude or a service like them
- Add several keys: when one has run out or expired, the next one takes over
- Only makes a suggestion. Your note changes when you save it

**Yours only**
- No account, ads or tracking
- Backup file for switching devices, with an optional password

Light and dark themes, for phones, foldables and tablets.

## Privacy

- **Speech:** Sabi uses the speech service of your phone, often Google's. That service may send the sound over the
  internet and has its own privacy rules. Sabi never saves sound, and the microphone is on only while the screen says so.
- **AI:** off until you add a key. The open lines of a note go to the AI service only when you tap **Ask**. Some services charge
  for use. Keys are encrypted on the device and are never part of a backup.
- Everything else stays on the device. Sabi also checks GitHub for new versions.

How well speech is understood depends on your phone, most of all when Filipino and English are mixed.

## Install and update

1. On your Android phone or tablet, open the [latest release](https://github.com/4cesu/Sabi/releases/latest)
   and download the `.apk` file.
2. Open it. Android asks you to allow installing from your browser, because Sabi is not on the Play Store.
   Google Play Protect may say it has not seen the app before. Tap **Scan app** and continue when it finds nothing.
3. Later versions install from inside the app: tap **Update** when Sabi says one is ready.

Requires Android 8.0 or newer.

## Switch to a new device

On the old device: **More**, **Back up now**. Move the file to the new device, install Sabi there and
choose **I have a backup**. A forgotten backup password cannot be recovered. Add your AI keys again by hand.

## Built with

Kotlin, Jetpack Compose, Material 3, Room and OkHttp. See [plan.md](plan.md) for the full design.

## Build it yourself

Needs JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest assembleDebug
```
