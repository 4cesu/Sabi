# Sabi: plan

The single source of truth for this app. If code and this file disagree, this file wins.
To change a decision, edit this file first, then the code.

Status: **version 1.0.0.** Written 2026-12-26, finished 2026-12-27. Build order: 7 of 8 (Ipon's utang feature is 3).

## 1. What it is

An Android notes app that turns what you say into a tidy checklist, in English, Filipino or both.

**Main loop:** tap the microphone → talk → check the suggested list → save → tick things off.

**Why it is worth making:** Most voice notes give a wall of text. Sabi gives separate items that are easy to fix.

## 2. Decisions

"Chosen" = the user picked it. "Proposed" = a default the user can still change.

| Topic | Decision | State |
|---|---|---|
| Name | Sabi | Chosen |
| Icon | Speech bubble with a checklist, yellow and dark navy (`design/icon.svg`) | Chosen |
| Themes | Light and true black dark, with one accent colour. Follows the phone, can be fixed in Settings | Chosen |
| Account | None. Data stays on the device | Chosen |
| Backup | Export and restore from a file | Chosen |
| Screens | All Android sizes: phones, foldables, tablets, portrait, landscape, split screen | Chosen |
| Updates | From inside the app | Chosen |
| Repo and release | Public `4cesu/Sabi`, APK on GitHub Releases | Chosen |
| Speech | The phone's own speech service | Chosen |
| AI | Optional helper with the user's own API keys from several services, like Pomocard. Added 2026-12-27 | Chosen |
| Audio | Never saved by Sabi | Proposed |
| Look | A, Your words, sorted (`design/DESIGN.md`) | Chosen |
| Always free | No ads, no tracking | Proposed |
| App ID | `io.github.x4cesu.sabi`. Cannot change after the first release | Proposed |
| Android version | 8.0 (API 26) and up | Proposed |
| Language | English | Proposed |
| Licence | None, same as Ipon | Proposed |

## 3. Rules

Each rule that can be tested gets a test.

1. "At" and "and" never split on their own. "At" means "and" in Filipino but not in English, so Sabi offers a split instead.
2. Nothing said is ever dropped silently. The original text can always be shown.
3. Before first use, the app explains that the phone's speech service may send audio over the internet.
4. On-device speech is used when the phone offers it for that language.
5. The microphone is on only while the screen shows it is listening.
6. Accuracy depends on the phone. Mixed Taglish may need fixing by hand.
7. What is said or typed is stored at once. A full, archived or deleted note never swallows words: they start a new note.
8. AI is off until the user adds a key. Only the open lines of one note are sent, and only after **Ask**.
9. An AI answer is a suggestion. The note changes only when the user saves it, and ticked lines are left alone.
10. An AI key goes only to the service it was saved for, over https, without following redirects. It is encrypted and never in a backup or log.

## 4. Features in version 1

### 4.1 Speak
- Large microphone button and live text. Keeps listening through short pauses until **Stop**.
- Language choice: Filipino or English, as offered by the phone.
- Typing always works, also when speech is unavailable.

### 4.2 Tidy
- Splits on pauses, commas and words such as "tapos", "saka", "then" and "next".
- Removes fillers such as "um" and "ano" only at the start of an item.
- Split, merge, reorder and edit in one tap. The original words are kept with the note.

### 4.3 Notes
- Checklists and plain notes, pin, colour, search, archive, share as text.
- Optional reminder per note. Home screen shortcut that opens the microphone.

- **To do** page with all open lines. Plain or checklist, untick all, remove ticked.

### 4.4 AI helper
- Sort into a list, fix mistakes, make shorter, into English, into Filipino, or an own wish.
- Google Gemini, OpenRouter, NVIDIA NIM, OpenAI, Anthropic Claude, or another service with OpenAI's format.
- Adding a key finds a quick and cheap model and tests it. The model can be changed.
- The first ready key is asked. Limit: the key rests as long as the service says, or 1 minute doubling up to 1 hour.
  Expired, no credit or missing model: skipped until the user fixes it. No internet: nothing is held against a key.
- A request that two services refuse is not sent to more keys.

### 4.5 Backup and restore
- One file, `Sabi-2026-12-26.sabi`, with all data and settings. Saved with Android's file picker or shared.
- A password is optional. The app says that a forgotten password cannot be recovered.
- Restore checks the whole file first, shows its date and contents, then replaces everything or nothing.
  A safety copy of the current data is made first.
- A backup from a newer app version is refused with a message to update.
- The app suggests a backup when the last one is over 30 days old. Can be turned off.

### 4.6 In-app updates
- Checks GitHub at most once every 12 hours, and from **Check for updates** in Settings.
- Shows what changed, with **Update** and **Later**. Downloads inside the app with a progress bar.
- Before installing, checks SHA-256, app ID, higher version and same signing key. A mismatch is deleted and explained.
- Android asks the user to confirm. Data is kept. The app works normally without internet.
- Must be in the very first release, or that version can never update itself.

### 4.7 Settings and screen sizes
- Theme, reminders where used, backup, updates, about, and **Delete all data** with confirmation.
- Phone: bottom bar. From 700 dp wide: side bar and two columns.
- Rotating, folding or resizing never loses what is being typed.

## 5. Not in version 1

Audio recordings, meeting transcripts, speaker names. Also accounts, cloud sync, ads, iOS and Play Store release.

## 6. How it is built

| Part | Choice |
|---|---|
| Language and screens | Kotlin, Jetpack Compose, Material 3 |
| Storage | Room for records, DataStore for settings |
| Reminders | AlarmManager with a restart receiver, where the app has reminders |
| Backup | Versioned JSON. Password: PBKDF2-HMAC-SHA256 and AES-256-GCM, adapted from Ipon |
| AI | OkHttp, adapted from Pomocard. Keys in their own DataStore file, encrypted with the Android Keystore |
| Updates | GitHub Releases and PackageInstaller, adapted from Ipon |
| Tests | JUnit, Robolectric, Compose UI tests |
| Versions | Same as MedChime: Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.10, Compose BOM 2025.10.01, SDK 36 |

**Data**

| Table | Holds |
|---|---|
| `note` | title, checklist, tint, said (the original words), pinned, archived, remindAt, created, changed |
| `item` | noteId, text, place, done |

- Database upgrades use tested migrations. Never wipe data on update.
- Android's own cloud backup is off, so data does not leave the phone unnoticed.
- Backup files and anything from another app are size-limited and fully checked before use.

**Permissions:** microphone, notifications, run after restart, internet (updates and the AI helper) and install updates.

## 7. Releases and signing

- Tags like `v1.0.0`, file `Sabi-1.0.0.apk`. The version code goes up every release.
- Own signing key in a private folder outside the project, never in the repo. **If it is lost, installed
  copies can never update.** The user keeps two backups.
- The user approved publishing the repo and `v1.0.0` when the app is complete (2026-12-26).
- Commits use GitHub's private no-reply email.

## 8. Phases

Work in order. A phase is finished only when its "Done when" is true.

- [x] **Phase 0: Plan.** Name, icon and plan.
- [x] **Phase 1: Look.** Phone and tablet mock-ups, light and dark, three looks for the main screen.
      *Done when:* the user picks a look, and colours, fonts and spacing are in `design/DESIGN.md`.
- [x] **Phase 2: Setup.** Project, themes, navigation, tests, public repo with README, About text and topics.
      *Done when:* it opens on phone and tablet emulators in both themes.
- [x] **Phase 3: Tidy rules and data.**
      *Done when:* at least 40 English, Filipino and mixed sample sentences split as expected.
- [x] **Phase 4: Speak and notes.**
      *Done when:* speech errors, no permission and no service each show a clear way forward.
- [x] **Phase 5: Reminders and shortcut.**
      *Done when:* both work after a restart.
- [x] **Phase 6: Backup and updates.**
      *Done when:* a phone backup restores the same on a tablet, damaged files change nothing, an older
      version updates with data kept, and a wrong key or tampered file is refused.
- [x] **Phase 7: Polish and release.** Accessibility, large text, all sizes, code and security review.
      *Done when:* `v1.0.0` is on GitHub Releases with its APK, and the README has real screenshots.

**Checked on the emulator:** a spoken English sentence became the right lines, all sizes, dark theme, 200% text, Talk
shortcut, restore, a wrong AI key refused by the real service.

**Not tested yet:** spoken Filipino and Taglish, real phones, a real AI answer (no key was available, so tests use a pretend
service), and an in-app update from an older release.

## 9. Quality bar

- Tests before code for rules, backup and updates. At least 80% of that code covered.
- Checked on small phone, normal phone and tablet sizes, in light and dark.
- Tap targets at least 48 dp. Works at 200% text size and with TalkBack. Status never by colour alone.
- Errors in plain words. Nothing fails silently.
- No secrets or real personal data in the repo, tests or screenshots.
- One app at a time: one Gradle build and one emulator running, both stopped before the next app.

## 10. Needs the user

| When | What |
|---|---|
| Before release | Object to any "Proposed" row in section 2 |
| After release | Copy the signing key folder to two safe places, and try the app on a real phone |
