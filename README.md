# Jarvis — run your Android phone by talking to it

Tap, say it in your own words, done. Steps run **while you are still talking**: "open Claude and type how to make cake
and then send it and then open YouTube and play Kesariya" has Claude open before you get to "type".

No wake word, no voice talking back, no account, no API keys. English, with Hinglish where it's natural.

**Download:** [nexus.apk](https://github.com/nikhilraman369-cloud/vision-/releases/download/latest-build/nexus.apk)

## Three ways to talk

| | How | When it stops listening |
|---|---|---|
| **Tap** | Tap the bubble on the edge of the screen. | When you pause for 3 seconds (2 to 5 in Settings), or on a second tap. |
| **Hold power** | Hold the power button; the phone may be locked or in your pocket. | When you pause. Android never tells an app that the power button was let go. |
| **Hold volume** | Hold Volume Up, talk, let go; works with the screen off too. A short press is still just volume. | The moment you let go. |

Whichever you use, a step doesn't wait for the end: it runs as soon as it is certain. Messages and calls are the
exception. A message goes out once you've clearly finished it, and "no, cancel" takes it back.

Optional: the button on your earbuds.

## It understands, it doesn't match

A small language model lives inside the app. It has no list of commands to match; it reads the whole sentence and marks
where each step starts, what it does and what it needs. So "open YouTube", "I want to use YouTube" and "let me check
what's going on on YouTube" end the same way, and five steps in one breath are five steps. You can change your mind
halfway: "call Mom, no, call Dad" calls Dad, and "don't call Mom" calls nobody. It remembers what you were talking about:
"send it", "call her" and "turn it off again" work, also a moment later.

It works without the internet, and one reading takes a few milliseconds. (Your voice becomes text through Android's own
speech recognition, which is Google's on most phones.)

## What it can do

Apps, tapping, typing and scrolling on any screen, calls, messages (WhatsApp, SMS, Telegram, Instagram), music and
video, camera, volume, brightness, Wi-Fi, Bluetooth and the other switches, alarms, timers, reminders, calendar, maps,
searches in any app, sums, translations, notes, screenshots, and quick questions like "how much battery is left".

Things can wait: "stop the music in 30 minutes", "silent for two hours", "at 11 turn on do not disturb", "stop after this
song". A silent notification counts down and can call it off. Calls and messages never go out by themselves: "call Mom at 5"
becomes a reminder with a button.

Alarms, timers and reminders can come in bunches and come back: "6 and 7 am", "every weekday at 7", "remind me to drink
water every 2 hours". Also: "play my liked songs", "take a screenshot and send it to Priya", "reject the call and text them
I'll call back". "Undo" takes back everything the last sentence did, as far as that is possible.

Messages, songs and switches happen behind a still picture of your screen, so you don't watch Jarvis tap through
WhatsApp. You feel what happens instead of hearing it: a tick when it listens, a tick per step, two pulses when all is
done, three strong buzzes when something couldn't be done (the card says why).

**Never:** payments, banking, passwords or OTPs. Jarvis won't read or reply to OTP and bank messages or pass a code on, and
in the Play Store it only presses Install on free apps.

## Setting it up

Install the APK, open Jarvis and work through the short list it shows:

- **Microphone.**
- **Phone control** (accessibility): lets it open, tap and type, and shows the bubble. Android hides this switch for apps
  installed from a file: App info → three-dot menu → *Allow restricted settings*, then switch it on.
- **Hold power**: choose Jarvis as the phone's *digital assistant app*, and set the power button to start the assistant.
- **Calls, contacts and SMS**, and **notification access**, for calling, messaging and replying.

On vivo/iQOO also allow "High background power consumption" for Jarvis, so the phone doesn't put it to sleep.

## Privacy

Everything runs on the phone. Jarvis listens only after you tap or hold a button. It reads the screen only while doing
what you asked and never stores or sends it; banking, payment and password screens are never read. The last 40 commands
are kept on the phone for the "Say it again" list (Settings → Privacy → Clear what you said).

## Layout

| Folder | What's there |
|---|---|
| [`core/`](core) | Pure Kotlin, tested on any JVM. `mind/`: the language model and the live engine that acts while you talk. `exec/`: carries each step out on a `Phone`. `command/`, `text/`, `screen/`: actions, numbers and times, what's on screen. |
| [`app/`](app) | The Android app: listening, the bubble and card, the accessibility service, the assistant, and the Jarvis screen. |
| [`tools/brain/`](tools/brain) | How the language model is made: the sentence generator, training, export and exams. |
| [`ci/`](ci) | Build helpers, and the test that runs Jarvis on an Android emulator with a scripted voice. |
| [`pc/`](pc) | An older, separate voice tool for Windows PCs. Not part of the Android app. |

More detail: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Change history: [PROGRESS.md](PROGRESS.md). Other people's
work inside: [NOTICE.md](NOTICE.md).

## Building

```
./gradlew :core:test                 # the engine's tests, language model included (no Android SDK needed)
./gradlew :app:assembleDebug         # the APK (needs the Android SDK)
```

Every push builds and tests on GitHub Actions. Pushes whose commit message doesn't contain `[wip]` publish the APK at the
`latest-build` release; `[device]` in the message also runs Jarvis on an Android 16 emulator. Builds are signed with the
`NEXUS_SIGNING_KEY` repository secret (a base64 PKCS#12 keystore) so each one installs over the last; without it a
temporary key is used.
