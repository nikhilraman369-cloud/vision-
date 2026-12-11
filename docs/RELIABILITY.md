# Jarvis 5 — what can go wrong, and what happens

For every part of Jarvis: the things that realistically go wrong on a real phone (an iQOO Z9 on Android 16
was the reference), and what Jarvis does about each. **5.0** marks fixes added in this version; the rest were
already in place and were re-checked.

## 1. Waking up ("Hey Jarvis")

| What can go wrong | What happens |
|---|---|
| Another app or a call holds the microphone | Jarvis waits and takes it back when it's free; Settings shows "Microphone busy… waiting". |
| vivo/iQOO's background manager kills the listening service | **5.0** Setup asks for "Keep Jarvis awake" (battery exemption) and opens vivo's own background-running screen (four known screens tried, then the app's page). Also under Panel → Permissions. |
| Phone restarted, or Jarvis updated: Android won't let an app turn on the mic by itself | A notification asks for one tap. **5.0** It now says why ("tap to wake him: Android needs it after a restart/update") instead of "bring back the bubble". |
| Jarvis hears himself say "Jarvis" in a reply | Wake words are ignored while he's speaking a sentence that contains "Jarvis". |
| The service is swiped away | It restarts itself (sticky service) and holds a partial wake lock so it hears you with the screen off. |
| Your accent isn't caught | "Train Jarvis to my voice" measures how surely it catches you and sets its threshold a step looser than your least-sure catch. |

## 2. Double-tap and wave

| What can go wrong | What happens |
|---|---|
| Typing or tapping on the screen feels like a double-tap | **5.0** Ignored if a finger tapped, typed or scrolled in the last 0.9 s (seen through Phone control). |
| The phone bumps around in a pocket or bag | **5.0** Ignored while the proximity sensor has been covered for over 1.2 s. The detector also needs the phone to be still before the first tap, two taps 120–650 ms apart, and quiet afterwards (a third hit means shaking). |
| A call is on | **5.0** Double-tap is ignored during calls and ringing (wave already was). |
| Jarvis is already listening | A double-tap does nothing (it doesn't restart the listen). |
| A dead or "virtual" proximity sensor (common on vivo) | Wave also watches the light sensor, re-learning normal light over ~2 s, so lamps and darkness don't count. |
| Wave fires while you're holding the phone | Wave only acts with music playing and the phone lying flat, screen up. Settings shows the reason when one is ignored ("Last: …"); **5.0** double-tap shows its reason too (Diagnostics). |

## 3. Listening for your command

| What can go wrong | What happens |
|---|---|
| No internet | Retries once with the phone's offline English; if that isn't installed, the chat says exactly where to install it. |
| The phone's recogniser crashes or disconnects | Recreated; if it keeps failing, the next recogniser on the phone is used; then a clear message ("update the Google app"). |
| Recogniser busy | Paused and retried while the listening window lasts. |
| Language not supported | Falls back to en-US, then offline. |
| Mic permission removed | The chat says where to turn it back on. |
| You stay silent | The window closes and Jarvis goes back to sleep (one command per wake). |

## 4. Understanding what you said

| What can go wrong | What happens |
|---|---|
| A phrasing the rules don't know | Screen-first (a visible label is a tap), then what Jarvis learned from you, then the phone brain's translation. Hundreds of phrasings are covered by tests. |
| The brain guesses wrong | A guess never sends a message or places a call on its own. |
| A question is mistaken for a command | Conversational questions go to the brain or the free answers (weather, Wikipedia, sums) before any action. |
| Mishearing | Jarvis asks "Did you mean …?" when a near match is much more likely. |
| Hindi script in an answer | Dropped; answers are in English (Hinglish only for messages you send). |

## 5. Doing it on the phone

| What can go wrong | What happens |
|---|---|
| vivo switched Phone control (accessibility) off after an update | **5.0** Every "can't see the screen" case now says how to turn it back on; the home setup list shows it too. |
| The app is slow to load | Per-app patience (5–15 s), waits for the screen to settle and retries twice. |
| The app's layout changed | Finds buttons by text and position, not fixed ids; when stuck it asks you to show it once (Teach) and remembers. |
| Banking, payments, OTPs | Never automated, never read, never stored, never sent anywhere (summaries refuse those screens too). |
| Sending to the wrong person | Same-name contacts are resolved; "Ask before sending any message" is a setting; guesses never send. |

## 6. Jarvis's voice

| What can go wrong | What happens |
|---|---|
| The voice download fails or hasn't happened yet (the 4.x complaint) | **5.0** The Jarvis voice (Piper "Alan", British male) is **built into the app**: it works from the first second, offline. If the build server ever can't bundle it, it downloads on first run. |
| The voice engine fails mid-sentence | **5.0** The phone's voice covers that sentence only. Jarvis's voice is retried after 1, then 2, then 5 minutes and reloaded in the background, instead of being switched off for good. |
| Low memory | **5.0** Only cached sentences are dropped. The voice itself stays loaded, because unloading it would make the next reply come out in the phone's voice. |
| Bluetooth earbuds swallow the first syllable | **5.0** 160 ms of silence before the first sentence on Bluetooth (30 ms on the speaker). |
| Media volume is at zero | **5.0** Jarvis tells you once instead of "speaking" silently. |
| Swapping voices while one is talking crashed the engine | **5.0** One lock guards speaking, swapping and releasing. |
| Slow first sentence | Warm-up at load, a 32-sentence memory cache, and a disk cache of the 150 most recent short phrases. |

## 7. Jarvis's brain (Qwen 2.5 1.5B on the phone)

| What can go wrong | What happens |
|---|---|
| Not enough storage for the 1.6 GB download | **5.0** Checked before downloading (plus a 200 MB margin) with a clear "free about N MB" message. |
| Hotel/college Wi-Fi sign-in page instead of the file | **5.0** Detected (a web page instead of the model) and reported. |
| Phone short of memory: Android would close Jarvis, ears included | **5.0** Free memory is checked every 90 s and on Android's low-memory signal; the brain rests (unloads) below 450 MB free and comes back on the next wake once over 800 MB is free. |
| Phone gets hot | **5.0** The brain rests at "severe" heat and comes back on a later wake once it has cooled. |
| GPU can't load it | Falls back to the CPU. |
| It hangs or is slow | Answers stream sentence by sentence; Jarvis stops waiting after a timeout and the brain can never block later commands. |
| Text too long for the model (1,280 tokens) | **5.0** Summaries are cut to fit: the latest part of a chat, the start of a page. Conversation prompts were already short. |

## 8. Memory, tasks and settings

| What can go wrong | What happens |
|---|---|
| One damaged or outdated entry made the whole file load empty, and the next save erased everything | **5.0** Each field and each entry is read on its own: bad parts are dropped and counted, the rest is kept. A copy of the original file is set aside first, and the chat says what happened. |
| Two files created "the" encryption key at the same moment on first run, one key replaced the other, and one file could never be read again | **5.0** The key is created under a single lock and never replaced while Android's Keystore still lists it. |
| Keystore busy right after boot | **5.0** Reading and saving are retried. |
| Phone storage full | **5.0** The save is skipped (data stays in memory, retried on the next change) instead of crashing Jarvis. Diagnostics shows the reason and the free space. |
| Power cut while saving | **5.0** The new file is written beside the old one, flushed to disk, then swapped in. A backup copy (refreshed at most every 10 minutes) covers a damaged file. |
| Uninstalling Jarvis wipes his memory (the encryption key goes with the app) | **5.0** Panel → Data & privacy → **Save a backup file** (Downloads/Jarvis survives uninstalling) and **Restore from a backup file**. A fresh install offers "Restore your memory" in setup. Text exported from 4.x can be restored too. |

## 9. Downloads (optional voices, brain, voice training model)

| What can go wrong | What happens |
|---|---|
| The connection drops | **5.0** Up to 3 retries (2 s, 5 s, 10 s); the brain download resumes where it stopped. |
| A Wi-Fi sign-in page is downloaded instead | **5.0** Rejected. |
| Not enough space | **5.0** Checked first (2.5× the archive for voices, since they unpack). |
| A download stops early but looks finished | **5.0** The size is checked against what the server announced. |
| Unpacking fails halfway | **5.0** Unpacked into a temporary folder and moved into place only when complete; a broken archive is deleted. |
| Old downloads nobody uses any more | **5.0** Cleaned up at start (for example the old Alan download, now that he's built in). |

## 10. Reminders and briefs

| What can go wrong | What happens |
|---|---|
| Exact-alarm permission removed | Falls back to a normal alarm (may be a few minutes late) and re-arms when the permission comes back. |
| Phone restarted | All reminders, briefs and modes are set again. |
| Clock or time zone changed | **5.0** Everything is set again, so briefs and modes stay at the right local time. |
| Doze (deep sleep) | Alarms use the "allow while idle" kind. |
| Quiet hours, Sleep mode, a call | Routine reminders aren't spoken in quiet hours or Study/Writing modes, and nothing is spoken in Sleep mode or during a call; the notification still arrives. |

## 11. Updates and installing

| What can go wrong | What happens |
|---|---|
| Each build was signed with a new temporary key, so updates needed an uninstall (which wipes memory) | Builds use a permanent key once the `NEXUS_SIGNING_KEY` repository secret is added. The first install with the permanent key still needs one uninstall, so save a backup file first (section 8). |
| An update changes the data format | **5.0** Covered by the field-by-field recovery above. |
| Settings from an older version name a voice that no longer exists | **5.0** Moved to Jarvis's voice on first start (and after a restore). |

## 12. Build server (CI)

| What can go wrong | What happens |
|---|---|
| The newest sherpa-onnx release breaks the API | The build tries a known-good version (1.13.8) first. |
| The voice runtime can't be fetched | The build retries with a stub so an APK is always produced; the release notes say so. |
| Maven Central rate-limits the build ("429 Too Many Requests"), as it did when two builds ran at once | **5.0** Downloads are now cached on the build branch, and download failures are retried up to 4 times with growing pauses. If they still fail, the build stops and the last good download stays up. |
| A download hiccup is mistaken for a broken voice runtime, so the APK ships with the phone's voice | **5.0** Only a real compile error switches to the stub; a download problem never does. |
| The voice model can't be downloaded during the build | **5.0** Tried 3 times; if it still fails the APK is built without it and the voice downloads on first run. The release notes say which. |
| A regex that works on desktop Java crashes on Android | A test scans every regex in the code for what Android's ICU engine rejects; before a release, every regex the tests run is also compiled with ICU itself. |

## 13. Home screen and look

| What can go wrong | What happens |
|---|---|
| Animations drain the battery or stutter | **5.0** Shaders and blur are built once and reused; 30 fps when idle, 60 when active; nothing is drawn while the screen isn't visible. |
| The whole app feels slower than it should, and the always-on ears cost battery | **5.0** The installed build is no longer debuggable. Android now runs it with its own precompiled code and without checking every native call (the ears make one many times a second). |
| A long chat makes the home screen slow | **5.0** Only the last 80 lines are shown and new lines are added without rebuilding the list. |
| Setup steps forgotten | **5.0** The home screen lists what's missing (microphone, Phone control, overlays, contacts, notifications, alerts, battery, background running, restore). |
