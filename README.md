# Jarvis — run your Android phone by talking to it

Tap the bubble, say what you want, tap again. Jarvis does it on your phone and buzzes when it's done.
No wake word, no voice, no account, no API keys. English, with Hinglish where it's natural ("Papa ko call karo").

**Download:** [nexus.apk](https://github.com/nikhilraman369-cloud/vision-/releases/download/latest-build/nexus.apk)
· **Phrasebook (PDF):** [Jarvis-Phrasebook.pdf](https://github.com/nikhilraman369-cloud/vision-/releases/download/latest-build/Jarvis-Phrasebook.pdf)

## What it does

140 commands in 13 groups, each with tested ways to say it (1,148 phrases in the phrasebook):

| Group | For example |
|---|---|
| Apps & navigation | open YouTube · go back · close all apps · take a screenshot |
| Touch & typing | scroll down · tap Settings · tap the first one · type hello · send it · like this video |
| Calls | call Mom · WhatsApp call Rahul · answer · hang up · speaker on |
| Messages | message Rahul I'm on my way · reply I'm busy · send the last photo to Mom |
| Music & video | play Kesariya · play lofi on Spotify · next song · volume up |
| Camera & photos | take a selfie · record my screen · scan a QR code |
| Settings & toggles | turn on Wi-Fi · put the phone on vibrate · brightness 40 · connect my earbuds |
| Alarms, timers & reminders | set an alarm for 7 am · timer 10 minutes · remind me to call Mom at 6 pm |
| Maps & travel | navigate to Connaught Place · restaurants near me · book a cab to the airport |
| Search & answers | search for headphones on Amazon · what is 25 times 4 · translate good morning to Hindi |
| Notes & sharing | take a note buy milk · open my downloads · share this with Rahul |
| Quick info | what time is it · how much battery is left · is Wi-Fi on |
| Jarvis itself | cancel · again · undo · help |

Two at once works too: "turn on Wi-Fi and open YouTube". Anything else on screen, Jarvis taps, opens or searches for.

Messages, songs, switches, alarms and notes run in the background: Jarvis works behind a softly blurred still
picture of your screen and puts you back where you were, so you never watch it tap through WhatsApp or Quick Settings.

While you talk, the edges of the screen glow and Jarvis shows what it's about to do ("Message Rahul · “I'm on my
way”"). After a result you get one-tap next steps, like "Next song" or "Hang up". The home screen suggests what you
usually say at this hour and shows today's count, the week and your streak.

**Never:** payments, banking, passwords or OTPs. Jarvis won't read or reply to OTP and bank messages, and in the
Play Store it only presses Install on free apps.

## Seven ways to start

1. **The bubble** on the screen edge: tap, talk, tap. At rest it's a slim handle, a dot or an orb.
2. **Volume up + down** together (screen on).
3. **Earbuds button**: hold it and talk, phone in your pocket. Jarvis stops when you pause.
4. **Pocket shortcut**: screen off, music playing: volume up, down, up.
5. **Quick Settings tile** "Jarvis".
6. **Home-screen shortcut**: long-press the icon → Talk to Jarvis.
7. **Notification**: Talk on Jarvis's quiet notification.

You feel what happens instead of hearing it: one tap = listening, two light taps = working, two pulses = done,
three strong buzzes = couldn't do it (the card says why). Calls and messages wait 3 seconds first; tap the bubble to
cancel.

## Setting it up

Install the APK, open Jarvis and follow the setup card. It needs:

- **Microphone.**
- **Phone control** (accessibility), so it can read the screen and tap. Android hides this switch for apps installed
  from a file: open App info, tap the three-dot menu → *Allow restricted settings*, then switch it on.
- **Calls, contacts and SMS**, for calling and messaging by name.
- **Notification access**, for replying to messages from your pocket.

Optional switches under *Do more*: notifications, keep Jarvis ready, system settings (brightness, rotate), Do Not
Disturb, calendar/location/photos/Bluetooth, and the earbuds button.

## Privacy

Everything runs on the phone. Jarvis reads the screen only while doing what you asked and never stores it; banking,
payment and password screens are never read. Speech goes through Android's own speech recognition. The last 40
commands are kept on the phone for the history list (Settings → Privacy → Clear history), plus a count per day (no
words) for the home screen.

## Layout

| Folder | What's there |
|---|---|
| [`core/`](core) | Pure Kotlin, tested on any JVM. `command/`: the phrasebook (every command, its phrasings and examples), the matcher and the brain that turns words into commands. `exec/`: the executor that carries each command out on a `Phone`. `text/`: numbers, times, sums, fuzzy matching. `screen/`: what's on screen. |
| [`app/`](app) | The Android app: listening, the bubble and card overlay, the accessibility service, notifications, and the Jarvis screen (home, commands, settings). |
| [`tools/phrasebook/`](tools/phrasebook) | Builds the phrasebook PDF from the tested phrase list. |
| [`pc/`](pc) | An older, separate voice tool for Windows PCs. Not part of the Android app. |

More detail: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Change history: [PROGRESS.md](PROGRESS.md).

## Building

```
./gradlew :core:test                 # the command engine's tests (no Android SDK needed)
./gradlew :app:assembleDebug         # the APK (needs the Android SDK)
```

Every push builds and tests on GitHub Actions. Pushes whose commit message doesn't contain `[wip]` publish the APK
and the phrasebook at the `latest-build` release. Builds are signed with the `NEXUS_SIGNING_KEY` repository secret
(a base64 PKCS#12 keystore) so each one installs over the last; without it a temporary key is used.

Rebuilding the phrasebook after changing commands:

```
PHRASEBOOK_EXPORT=1 ./gradlew :core:test --tests "ai.nexus.core.PhrasebookExport"
python3 tools/phrasebook/make.py     # needs Node with Playwright, and poppler-utils
```
