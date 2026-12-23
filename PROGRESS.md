# Jarvis — Progress

## 2.10.0 (versionCode 22): Hearing Test (step 1 of the v3 plan)
- Panel → 🎧 Hearing Test: 30 real phrases from the task list (English + Hinglish). Each is recorded once (16 kHz, noise suppression, earbud mic optional, stops ~1.2 s after you finish) and the same recording is sent to Sarvam (saarika), Deepgram (nova-3 multi), Whisper large-v3-turbo on Groq, and the phone's own recogniser (en-IN, hi-IN; Android 13+).
- Each result is scored on words heard (Hinglish spelling and Devanagari normalised) and on whether NEXUS would run the same command; plus speed. Copy/Share report.
- Keys are entered in the app and stored only on the phone.
- v3 plan: lean app with only categories A–C, built on the winning engine; intents/deep links first, screen taps only where unavoidable; full-screen persistent reminders; memory; British butler-style voice; online conversation.

## 2.9.0 (versionCode 21): playback that doesn't depend on the screen + app screen recorder
- **YouTube and YouTube Music play directly:** NEXUS looks the video/song up (YouTube's own search API, JSON; the search page as fallback) and opens it in the app with a watch link, which starts playing from any screen, even while something else is playing. YouTube Music looks up songs (not music videos). "Play X" with no app uses YouTube Music when it's installed.
- **Teach NEXUS an app (Panel → 🗺):** records the structure of every different screen you open (ids, buttons, lists, positions; typed text is never saved), with a "Learning screens · N saved" bar. Share file saves it to Downloads/NEXUS and opens the share sheet. These recordings are how each daily app gets taught from its real layout.
- Untested on a real phone; the lookup couldn't be tested from the build machine (YouTube blocked there). It falls back to the old ways on any problem.

## 2.8.0 (versionCode 20): understands what you mean on screen
- **Screen grammar:** generic rules for how people point at things and repeat actions, in English, Hindi and Hinglish:
  positions ("second video", "sixth contact", "group at the top", "sabse upar wala chat", "second last", "number 4", "5th wala", "teesri chat"),
  counts ("scroll 3 times", "teen baar scroll karo", "go back twice", "2 baar back jao", "next 5 reels", "3 reels aage"),
  Hindi word order ("whatsapp kholo", "settings pe click karo", "rahul ko bolo …", "spotify pe X chalao", "google pe X dhundo", "neeche jao", "thoda upar"),
  casual speech ("plz open 2nd vid", "torch on kr", "like kr do", "type kar hello", "insta kholke reels dikha").
- **Checked with 372 phrasings** in three sets (the second and third written separately to test generalisation; first-try scores 90% and 59%, all fixed by general rules) plus simulated-screen tests: the top chat is opened (WhatsApp's search bar is skipped), "sixth contact"/"second last"/"5th wala" pick the right row, counts repeat the right number of times.
- **Never "I don't understand":** anything that isn't a question is treated as something to do. NEXUS matches it against what's on screen (even inside a long sentence); if nothing matches, it lists what it can see and asks which one to tap.
- Tapping an app name that isn't on screen opens the app. Lists: "second last" works, and ordinals beyond the visible rows scroll and keep counting.

## 2.7.1 (versionCode 19): YouTube Music actually plays the song
- YT Music's "play from search" shortcut only opens its results page. NEXUS now looks the song up and opens it directly in YouTube Music (a watch link, which starts playing), and checks that music is really playing. If that fails it falls back to the old shortcut and then to tapping the result, which now also matches the result by its text when the list can't be read as rows.
- Needs internet for the lookup. Untested against the live YouTube page (could not reach it from the build machine), so it fails safe: any problem falls back to the old ways.

## 2.7.0 (versionCode 18): patience, same-name contacts, Instagram songs, animated orb
- **Patience:** a screen step that can't find its target (app still loading) now waits for the screen to settle and retries twice before giving up or asking for help. Per-app patience raised to 5–15 s.
- **Same-name contacts:** if the name you said matches a contact exactly (even two with the same name), NEXUS just uses the first one instead of asking.
- **Songs on Instagram:** "play Kesariya on insta" → search → Audio tab → the song → its first reel.
- **Animated orb:** new bubble drawn live: breathing (idle), green ripples (listening), fast pulse (hearing you), amber spinning arcs (thinking), turning dashed ring (working), blue sound-wave ring (speaking), orange pulse (waiting for you), red shake (stuck), red dashed ring (teaching). It slides fully onto the screen while active and tucks back when idle.

## 2.6.0 (versionCode 17): power-button assistant
- NEXUS can be picked as the phone's **Digital assistant app** (Settings → Listening → "Use NEXUS as my phone's assistant"). The phone's assistant gesture (usually long-press power / home gesture, depends on the phone) then starts NEXUS listening, even from the lock screen. Short power presses are not affected.
- When NEXUS is the default assistant Android points the default speech recogniser at NEXUS's own stub, so NEXUS now explicitly listens through the phone's real recogniser (Google's if present) in that case.
- Untested on a real device. Known caveat: Vivo/iQOO may route the power long-press to its own assistant setting; apps that use the system default recogniser will not work while NEXUS is the default assistant.

## 2.5.0 (versionCode 16): volume buttons are never touched
- The volume-button shortcut is **removed completely** (it kept interfering with normal volume on this phone, in three different designs). NEXUS no longer asks Android for key events at all.
- New ways to start listening: the floating N, the mic button, the notification's Talk button, and a **quick-settings tile** ("NEXUS": swipe down, pencil, drag it up).

## 2.4.1 (versionCode 14): the neural voice finally plays
- **Root cause found:** the audio buffer was sized equal to the voice's sample rate; Android requires a multiple of 4 bytes. Piper voices (22,050 Hz: Lessac, Alan, Ryan, Joe, Amy…) failed to create the audio player, and the error was swallowed, so it looked like "the voice produced no sound". Kokoro (24,000 Hz) was unaffected. Verified the voice packs and sherpa-onnx 1.13.8 themselves work (generated audio from the same Lessac pack and config on a PC; the app's libraries are byte-identical to the official ones).
- Player errors are now reported instead of swallowed; empty results are no longer cached; speed is clamped to a valid range.

## 2.4.0 (versionCode 13): Teach ecosystem
- **Teach screen** (home → 🎓 Teach, also Panel and the bubble's 🎓 chip): name the task in your own words, tap Start, do it once, tap Done. The name is the trigger phrase, so Done saves with no extra questions.
- **Recording bar** (red, on screen): task name, live step count, Done ✓ and ✕. Also an ongoing notification with Done / Cancel if the bubble isn't shown. If a recording has no name (e.g. "watch me"), Done asks for one.
- **Library:** every learned task with the phrases that trigger it, a plain-words step list, success rate and last use. Run, Rename, Phrases, Steps, Re-teach, Turn off, Undo last teach, Delete.
- **Screen recordings (video files) are not supported:** a video can't be turned into reliable taps offline. Live recording is the supported way; the Teach screen says so.

## 2.3.0 (versionCode 10): voice sequence + volume-key fix
- **Volume bar:** the volume-up + down shortcut no longer touches the volume at all (the first key is held back ~0.2 s; if the second joins, it's the shortcut; otherwise the press is replayed as a normal volume change). Left alone during calls and in camera apps.
- **Speaking can no longer fail silently:** if the downloaded voice makes no sound, NEXUS uses the phone's voice for that sentence; the phone voice picks a language it really has, has a stuck-flag fix and a 5 s watchdog; any problem is shown in the chat and in Panel → Voice → "Test voice" (which also warns when a Bluetooth device is taking the sound).
- **Spoken sequence:** "On it, Boss." → task → result ("Opened YouTube.", "Done, Boss.", or for chains "All done, Boss."). Quiet-confirmations mode removed; speech forced on once for this update.
- **Stuck:** "Boss, I'm stuck at … Tell me what to do": whatever you say next is taken as the instruction (or "teach me" / "skip" / "cancel").
- **Listening:** the follow-up window now opens only after NEXUS has finished both talking and working (10 s when it's waiting for your answer).

## 2.2.0 (versionCode 9): speed + open-ended commands
- **Brain streams:** answers are spoken sentence by sentence as the on-device model writes them (MediaPipe async API, found at runtime with a fallback). Generation stops after 3 sentences. The prompt is shorter (faster to read), and a soft "thinking" tone plays instantly.
- **Keep going:** "keep scrolling up/down", "scroll down slowly" (gentle reading-speed swipes), "faster", "slower", "pause", "continue", "stop". It stops by itself at the end of a page. On Reels/Shorts it moves to the next video every few seconds instead.
- **Repeat:** "scroll the reel after 15 seconds", "next reel every 10 seconds", "every 30 seconds …".
- **Later:** "after 10 minutes turn off wifi", "call mom in 5 minutes", "10 minute baad …". Delays of 10 minutes or more use an alarm, so they survive the app closing.
- **Schedule:** "at 9 pm message Rahul saying …", "schedule a message to Rahul tomorrow at 9 saying …", "kal subah 9 baje Rahul ko message karo ki …"; "what have I scheduled", "cancel the scheduled message to Rahul". Runs at the time without asking again. Behind a PIN lock, a notification asks you to unlock, then it sends.
- A "⟳ Scrolling down · tap to stop" pill shows on screen while anything keeps running.

## 2.1.0 (versionCode 8): fixes from the first phone test
- **Brain answers questions offline:** the phone brain (Qwen 2.5, Smart 1.5B recommended) now chats and answers, using memory and recent conversation. No more "connect API". Without the brain, NEXUS says how to download it (with live progress).
- **Listening:** the always-on "Hey Nexus", continuous listening and wake-word settings are removed. Tap the N (or press volume up + down together) to listen. After each reply NEXUS listens 6 s for a follow-up, then sleeps. The recogniser restarts silently inside a window, so the bubble no longer flickers. Longer silence allowance, so you aren't cut off mid-sentence.
- **Voice no longer cuts off:** the audio track drains fully before release; NEXUS doesn't hear itself (the old barge-in listener is gone).
- **Volume up + down = listen**, via the accessibility service (screen on or lock screen). A "Listening…" pill shows on any screen; tap it to cancel.
- **22 voices:** Kokoro studio pack (George, Lewis, Emma, Isabella, Adam, Michael, Bella, Sarah, Nicole, Sky) plus Piper packs (Alan, Northern male, Semaine ×4, Alba, Jenny, Ryan, Joe, Lessac, Amy). One download per pack; switching between voices in a pack is instant.
- **Cleaner UI:** new home header (title no longer squeezed), three equal buttons, a settings gear, and a much shorter Settings (You, Brain, Voice, Listening, Safety).

Version 2.0.0 (versionCode 7). Built on 0.6 (upgraded, not rebuilt).

## Done
- **Phase 0 – Reliability:** crash log (`crash.txt`, Panel → Diagnostics); diagnostics log of every step (last 600); predictive screen cache; observe→act→verify with waits; stuck detection that asks "Teach me / Type instruction / Skip / Cancel" instead of failing silently.
- **Phase 1 – Voice & understanding:** spoken acknowledgements ("On it, Boss."); conversation mode (8 s follow-up window, double-tap the bubble, "that's all" ends it); barge-in ("stop", "wait", "ruko" while speaking); vocabulary post-correction using your contacts and app names, plus a log of mishearings it has learned; "Did you mean…?" with a closest-command catalogue.
- **Phase 2 – Butler voice:** offline neural TTS (sherpa-onnx), packs Piper *Alan* (GB), Piper *Northern English male*, Kokoro *George* and *Lewis*; sentence streaming, ducking, pitch, speed, optional cinematic effects, earcons. Falls back to the system British male voice.
- **Phase 3 – Memory:** encrypted on the phone (AES-256-GCM, Android Keystore); importance, pin, confidence, source, last used; relevance retrieval with a budget; "Shall I remember this, Boss?" auto-capture; "what do you know about…"; Memory screen with search, filters, pin, merge duplicates, export/import, "used in the last answer".
- **Phase 4 – Notification intelligence:** whitelisted apps and keywords; OTP, bank and payment notifications are never read or stored; task and deadline extraction; reminders 1 day / 3 h / 1 h / 15 min, respecting quiet hours and modes; draft outline; RemoteInput replies with approval and a per-sender trust ladder (observe/suggest/ask/auto); dedupe; raw text wiped after 7 days.
- **Phase 5 – Self-learning:** teach mode records robust selectors (id → text/description → fuzzy → class + position); parameterized skills ("send {message} to {name}"); success scoring, versions, rollback, re-teach; corrections ("No, I meant Rahul Sharma", "always use WhatsApp for him"); weekly self-review in Panel → Skills.
- **Phase 6 – Life:** modes (Study, Gym, Writing, College, Sleep, plus custom) with a distraction guard and schedules; morning, evening and weekly briefs; capture inbox; tasks; expenses; CA Inter subjects with spaced-repetition flashcards and "quiz me"; habit streaks; "what should I do now".
- **Phase 7 – Control panel:** Home, Tasks, Memory, Skills, Modes, Notification rules, Voice, Bubble, Study & habits, Diagnostics, Permissions (11 checks with Fix), Data & privacy (export, import, erase). Edge-docked bubble with an expand card, long-press menu and the stuck card.

## Partial
- The neural voice depends on CI fetching sherpa-onnx. If that fails, the release notes say "system voice only" and NEXUS uses the system British voice.
- The LLM layer is optional (`local` phone brain, `claude` with your key, or `off`). Notification refinement through an LLM runs only with `claude`.
- App code is type-checked locally against stubs; device behaviour (Vivo/iQOO quirks) is verified only on a real phone.

## Known gaps
- The microphone cannot start by itself at boot (Android 14 rule). A "NEXUS is ready" notification starts it with one tap.
- Location-based triggers are not implemented.
- The earbud button is not hijacked (it would break music controls).

## First step next session
Install the build, run the acceptance tests in the report, then send Panel → Diagnostics → "Copy report" for anything that misbehaved.

## 2.11.0 — Sarvam is NEXUS's ears
- Hearing Test winner: Sarvam (saarika:v2.5). Tap the bubble → records via earbud mic until you stop talking (0.8 s) → Sarvam → command.
- Settings → Listening: Hearing engine (Sarvam / phone), Sarvam key field, earbud-mic switch.
- If Sarvam fails (no net / bad key) NEXUS says so and falls back to the phone recogniser for 60 s.

## 2.12.0 — Category A complete (fixed app-control tasks)
Spec: `core/src/test/resources/category_a_corpus.txt` (217 phrases, English + Hinglish + Devanagari as Sarvam writes it). End-to-end: `CategoryATest` (16 scenarios on a simulated phone).
- WhatsApp calls: "whatsapp call rahul", "video call mom", "rahul ko whatsapp pe call karo", "video call family group".
  Saved contact → WhatsApp's own call entry in Contacts (no tapping). Group / no entry → open chat → call button → accept "Start call?" (never Cancel). Success only when the call screen shows.
- WhatsApp messages: name/text split using real contact names ("message rahul hi kaise ho"), groups ("college group mein bhejo …"), drafts ("… but don't send").
- Ask ChatGPT / Claude / Gemini: open app → new chat (unless already talking to it) → type → send. Whole prompt kept, even with "and".
- Google search → Chrome. Timers, alarms ("7 baje" = next 7 o'clock; subah/shaam/raat; saade/sava/paune), reminders (Hindi "yaad dilana"), torch, volume, camera/selfie.
- Devanagari English words fixed (कॉल→call, टाइमर→timer, चैट जीपीटी→chatgpt…).
- Self-check screen (Panel → ✅ Self-check): checks every dependency, Try button per task, Copy results.

## 2.12.1 — Category A in everyday English
`category_a_english.txt`: 152 natural English phrasings, all pass. New: relayed messages ("Ask Rahul if he's coming" → "Are you coming tomorrow?", "Let Mom know…", "Tell Rahul he should bring his laptop" → "you should bring your laptop"), "WhatsApp Priya and tell her …" kept as one message, "Give Mom a video call", "Put on some lo-fi", "Watch the latest video from MKBHD", "Use/Get/Have ChatGPT to …", "Hey ChatGPT, …", "Start a 5 minute timer", "an hour and a half", "alarm in 30 minutes", "Set a reminder for 5 pm to …", "Make it louder", "Flashlight" (toggle), "Start recording a video".

## 2.13.0 — Category C: voice and conversation (online, Sarvam)
- Voice: Sarvam Bulbul v4-flash, streamed (/text-to-speech/stream, raw 24 kHz PCM, plays as bytes arrive, next sentence prefetched). Two styles: **Strong** (Simran, Sanchita, Amelia, Sophia, Zarina) and **Cute** (Ritu, Ishita, Neha, Aparna, Shalini). If a v4 voice is refused → the style's v3 voice. If Sarvam fails → downloaded voice → phone voice; retry online after 60 s.
- Conversation: Sarvam `sarvam-105b-conversations` (voice-agent model, no reasoning delay), streamed; each sentence is spoken the moment it's complete. Personality follows the style. Spoken-style rules (short, no markdown). Last 12 turns as history. Failure → other brains, never silence.
- Settings → Voice & conversation: Strong/Cute, voice picker, ▶ Hear it, online voice / online conversation switches.
- API shapes taken from the official `sarvamai` SDK 1.1.22 (docs site unreachable from the build sandbox); not yet tried against the live API.
- Tests: `TalkTest` (streaming order, history, commands never go to chat, failure fallback, speakable text).

## 3.0.0 — NEXUS 3: superpowers + new look (all free, on-device)
- Rewind (screen memory, 7 days, private screens never stored), Feel who it is (per-person vibration), Doomscroll Breaker (nudge, then pull out), Next Move (habit prediction chips), How was my day (recap), SOS shake (countdown → SMS + location).
- Includes 2.14's 10 everyday helpers (numbers, contacts, missed calls, caller announce + answer, calendar, screen time, location, earbuds briefing, summarize, read aloud).
- New main screen: living animated core (idle / listening ripples / thinking spin / speaking waveform), glass chips, animated chat bubbles.
- COMMANDS.md: everything you can say. Tests: SuperpowersTest, EverydayTest, everyday_helpers.txt.

## 4.0.0 — JARVIS
- "Hey Jarvis" (also OK/Hi Jarvis): offline keyword spotting (sherpa-onnx zipformer KWS, 5 MB int8, bundled in assets/kws). Command recorded by Jarvis itself (no media pause), cut by Silero VAD (assets/vad), transcribed by Sarvam (if key) or the phone recogniser via EXTRA_AUDIO_SOURCE. Sleeps after play/watch commands (Nexus.quietAfter), keeps listening otherwise.
- Name alert (keyword = your first name, tokenized on the phone by a unigram SentencePiece port that matches the model's tokenizer exactly, tested on 25 names), earbuds only.
- Auto-duck: VAD + speaker verification (3D-Speaker ERes2Net, 26 MB, downloaded on "Teach Jarvis my voice") → other voices / loud sounds dip music, the owner's voice doesn't.
- Knock to talk (accelerometer double-knock detector), wave to skip / hold to pause (proximity), only with music playing and phone flat.
- Cortex: self-learning pattern brain (learns "said → meant" with slots, exact + loose matching), stored as MemoryKind.REWRITE. Phone brain (MediaPipe LLM) and Vosk removed: smaller, faster app.
- Jarvis personality (Wit), free knowledge with no key (Wikipedia, Open-Meteo, dictionaryapi.dev, Google News RSS), phonetic contact matching, slang, protocols, wrong-app fix.
- New UI: boot sequence, HUD background, holographic core with dial/text ring, telemetry, system switches, glass cards with typed replies, glass dock; system-wide edge glow while listening/thinking/speaking.
- Tests: JarvisTest (BPE, knock, wave, ducking, Cortex, phonetics, Wit, Knowledge, slang/protocols). 143 tests pass.

## 4.0.1 — crash fix (the app closed on messages)
- Root cause: regexes with an unescaped `}` compile on desktop Java (where the tests ran) but throw on Android's ICU engine. The Cortex tokenizer ran on every non-command message → exception → nothing caught it → Android closed the app, taking "Hey Jarvis" with it. Same bug in the skill matcher (since 2.0), Panel and Teach screens. Found by recording all 841 regexes the app compiles during the test suite (Java agent) and checking each with ICU 74 (Android's engine): 2 invalid; a source scan found 3 more in app code. All fixed.
- AndroidRegexTest: fails the build if any regex literal would crash on Android.
- Safety net: app-wide CoroutineExceptionHandler + try/catch around every request → errors show in chat and crash.txt, the app never closes.
- "Hey Jarvis" verified on the real engine (sherpa-onnx 1.13.8, app's own model + keyword strings, TTS voices): 22-23/24 wakes, 0/36 false wakes on look-alike sentences; thresholds retuned (Balanced 0.20). Plain "Jarvis" also wakes. Name alert ~75% (score 2.5, #0.25).
- Diagnostics: Settings → Jarvis live line (engine status, wake words heard, mic level, tap strength); Self-check "Copy results" now includes them and the crash log. "Calibrate knock" sets the trigger from your phone's own sensor.
- Fixed a service-construction crash (prefs read before onCreate) caught in review before shipping.

## 4.1.0 — Jarvis hears you, one command per wake, a clean app
- **Root cause of "it can't listen at all":** 4.0 recorded the command itself and handed the recording to the phone's recogniser with `EXTRA_AUDIO_SOURCE`. Google's recogniser ignores that extra and opened the mic only after the user had finished speaking, so nothing was heard. When NEXUS was the default assistant, the "default" recogniser was NEXUS's own stub (always ERROR_CLIENT). Fix: after the wake word or double-tap, a live one-shot `SpeechRecognizer` that explicitly binds Google's recogniser (never NEXUS's own package); the wake-word service hands the mic over during the command and takes it back after. The recogniser in use is shown in Self-check.
- **One command per wake:** wake ("Hey Jarvis" or double-tap) → one command (it may have several parts) → done → sleep. Exception: when Jarvis asks a question ("Which Rahul?") he listens once more for the answer (at most twice). "Nothing", "never mind", "false alarm", "go back to sleep", "kuch nahi" end it.
- **Removed:** Sarvam (online voice, hearing and conversation), the power-button / digital-assistant mode and its services, the Hearing Test, hearing-language and earbud-mic options, voice pitch and "AI presence" switches, the superpowers switches (Rewind, Feel who it is and Doomscroll Breaker are now off), the home-screen switches and the Next Move suggestion chips.
- **Settings is now six cards:** You · Jarvis (live status, Hey Jarvis on/off, sensitivity, "Train Jarvis to my voice", double-tap + strength, wave) · Earbuds · Voice · Safety · What Jarvis learned.
- **Train Jarvis to my voice:** say "Hey Jarvis" 3 times → the wake threshold is tuned to your voice on the real engine; then 3 sentences for speaker verification (ducking).
- **Understanding:** new `Paraphrase` layer (complaints → actions: "it's too dark" = torch on, "I can't hear anything" = volume up; "get Rahul on the phone", "did Mom message me?", "wake me up in 20 minutes", "write this down", "how do I get to …", "book an Uber", …), gerunds ("would you mind turning…"), interjections ("okay so…", "alright, …"), more fillers, ASR fixes (torch light, hot spot, a.m.), "Hey ChatGPT" still goes to ChatGPT. Knowledge: "how tall/old/far is X", "who wrote/founded X", rain/hot/cold phrasings; maths: percent of, square/cube roots, powers. Weather/news questions with "today" no longer answer with the date.
- Measured on 351 everyday phrasings: 79% → 99%; on 144 phrasings written before the fixes (held out): 72% → 100%. About 4 ms per phrase. Both sets are now tests (`EverydayPhrasingTest`). 146 tests pass; all 1,012 regexes compiled during the tests are valid on Android's ICU engine.
- Not verified on a phone: the recogniser hand-over on vivo/Funtouch, and wake-word accuracy on the owner's voice (use "Train Jarvis to my voice").

## 4.1.1 — wave you can check
- Settings → Jarvis shows a live wave-sensor line: whether the proximity sensor feels your hand, whether the phone counts as flat, and what happened to the last gesture (done, or why it was ignored: not flat, no music, in a call).
- Proximity read at the fastest rate; quick wave accepted from 40 to 950 ms (was 60–700); "flat" loosened slightly.

## 4.1.2 — wave without a proximity sensor
- On the owner's iQOO the proximity sensor gives apps no readings at all (Settings showed "no reading yet"). Wave now listens to every proximity sensor the phone lists and, when none reports, uses the light sensor next to it: a hand over the top of the screen makes it suddenly dark (needs some room light). Settings shows which sensor is in use and the live light level.

## 4.1.3 — just does it, remembers, steadier wave
- **Silent actions:** a finished action (open, play, call, send, torch, volume, alarm…) is a short vibration and a line in the chat; nothing is spoken and no "On it". Answers you asked for (weather, facts, messages read out, maths), Jarvis's questions and failures are still spoken. Settings → Voice → "Say "done" after a task" turns spoken confirmations back on.
- **Conversation memory:** the last 50 conversations (what you said, Jarvis's reply, what he did, the person / song / app / topic) are saved in NEXUS's storage on the phone, survive restarts, and skip anything that looks like an OTP, password or bank message. Used for: "call him" / "message her" after a restart; "how old is he?" after "who is Ratan Tata?"; "and tomorrow?" / "what about Delhi?" after a weather question; "play that song again"; "what did I ask you earlier?", "what song did I play last?", "who did I message last?", "what did you do?". A follow-up is only rewritten when it means nothing on its own. "Forget all" in Settings clears it.
- **Wave:** stopped after 2–3 waves because a couple of stray readings from the phone's dead proximity sensor switched the light-sensor fallback off for good. Now both sensors are always watched; the normal light level is re-learned over ~2 s (and after 4 s of darkness), and light-sensor gestures are decided when the hand comes away, so lights going off never pauses music. Settings shows the live and normal light level and warns if the phone stops sending light readings (e.g. with the screen off).
- Tests: ConversationMemoryTest (follow-ups, restart, last 50, no OTPs, Nexus restart remembers "him", silent actions vs spoken answers). 151 tests pass; 1,021 runtime regexes valid on ICU.

## 4.1.4 — brain speed test
- Settings → Phone brain (test) → Brain speed test. The build server checks free, no-login on-device models on Hugging Face each build (MediaPipe `.task` files; gated ones such as Gemma are skipped) and publishes `brain_models.json` next to the APK. The phone downloads the ones you tick (resumable), loads each on CPU and GPU, and asks the same 10 questions (chat, facts, planning, Hinglish, command understanding, writing, summarising). It reports load time, RAM, time to first word (median/worst), words per second (median/slowest/fastest), battery temperature and thermal state, and every answer, with Copy/Share. "Delete downloaded models" frees the space.
- MediaPipe LLM Inference 0.10.27 is back as a dependency (models are not bundled).

## 4.2.0 — Jarvis's own brain
- **Qwen 2.5 1.5B on the phone's GPU** (CPU if the GPU can't load it), chosen from the brain speed test: first word in ~1.6 s every time, ~5 words/s, ~1.5 GB RAM, no heat. Free, offline, no key. Settings → 🧠 Jarvis's brain: download once (1.6 GB, resumes), then it loads in the background at start and stays warm. Switch off / delete there. If the speed test already downloaded it, it is reused.
- **What goes to it:** conversation, explaining, advice, plans and drafts, in English or Hinglish (English letters only; any Hindi-script sentence is dropped). Answers are 1–3 sentences; plans and lists up to 6 short lines, spoken line by line as they're written.
- **What never waits for it:** phone commands, time/date/battery, weather/news/Wikipedia, sums and Jarvis's banter stay instant. The brain is asked only after those.
- Whole requests: "plan my evening, gym at 6, study 2 hours, dinner" goes to the brain as one request instead of being split into clauses. "How should I…" advice is answered instead of opening a web search ("search how to…" still searches). "Write a polite message to my professor…" is drafted instead of messaging a contact called "polite".
- Phrases the rules don't understand can be turned into actions by the brain, but a guess never sends a message or places a call.
- Fixed: "study time" in a sentence no longer answers with the clock.
- Tests: 158 core tests (7 new for the brain), all pass; 1,032 regexes checked against Android's ICU.

## 4.2.1 — brain answers in English
- Jarvis's brain always answers in simple English, even when you mix in Hindi words. Hinglish messages are unchanged.

## 5.0.0 — Jarvis 5
- **Jarvis's own voice, built in.** Piper "Alan" (British male, en_GB-alan-medium) now ships inside the app with a trimmed 0.9 MB espeak set (checked bit-identical to the full 19 MB set). It speaks from the first second, offline, with nothing to download. Every sentence goes through JarvisFx: trim, gentle EQ and compression, a little room, loudness levelling, a limiter, and natural pauses (90 ms after commas, 170 ms between sentences). Optional downloads (132 MB, one file for both): **Jarvis Natural** (Kokoro "George", deeper and more human) and **Emma** (Kokoro, British female). If his voice ever fails, the phone's voice covers only that sentence and his voice is retried after 1, 2 and 5 minutes. Media volume at zero is reported instead of "speaking" silently; Bluetooth earbuds get a short lead-in so the first syllable isn't cut.
- **New name and look.** The app is called Jarvis, with a new original logo (adaptive and themed icon, plus a matching status-bar icon). The home screen animations were rebuilt for battery and smoothness: shaders built once, 30 fps idle and 60 when active, nothing drawn while hidden. Brand colours throughout.
- **Home screen.** Quick buttons above the dock: Brief me, Weather, My tasks, Remind me…, Music, News. The chat only adds new lines instead of rebuilding (last 80 shown). The setup list now covers alerts, battery exemption and the phone maker's own background manager (vivo/iQOO, Xiaomi, OPPO/realme/OnePlus screens), plus "Restore your memory" on a fresh install.
- **Backup that survives uninstalling.** Panel → Data & privacy → Save a backup file (Downloads/Jarvis) and Restore from a backup file. Memory, tasks, skills, modes and settings; logs and message summaries are left out. Text exported from 4.x restores too.
- **Summaries work offline.** "Summarize this" and "catch me up on this chat" use Jarvis's brain on the phone when there's no online brain, cut to fit the model (the latest part of a chat, the start of a page). Private screens are still refused.
- **Reliability review of every part (docs/RELIABILITY.md)**, with fixes:
  - Memory can no longer be wiped by one damaged entry: each part is read on its own, and the original file is kept aside first.
  - A first-run race that could create two encryption keys and lock one file forever is closed.
  - Saves are flushed to disk and swapped in whole, with a rolling backup.
  - A full phone storage no longer crashes Jarvis.
  - The brain rests when the phone is short of memory or hot, and comes back on the next wake.
  - The brain download checks the free space first and spots Wi-Fi sign-in pages.
  - Double-tap ignores taps on the screen, a phone in a pocket, and calls.
  - Low memory never unloads his voice.
  - Reminders are re-set when the clock or time zone changes.
  - Clearer "tap to wake Jarvis" after a restart or update.
  - "Can't see the screen" says how to turn Phone control back on.
- **Smoother, lighter on battery:** the installed app is no longer a debuggable build, so Android runs it with its precompiled code and without checking every native call.
- **Build server:** downloads are cached and retried, and a download problem can no longer produce an APK without Jarvis's voice.
- Tests: 171 core tests (13 new: salvage, the voice effects chain, offline summaries), all pass. 1,032 regexes compile on Android's ICU, and the 22 regexes in the app code are valid on ICU too.

## 6.0.0 — Jarvis 6
A new direction: Jarvis is now a deterministic phone-control bot. Tap, talk, tap; it does it and you feel it.
- **Removed:** the voice (all speech output), both brains (online and on-phone), the wake word, double-tap, knock and wave
  gestures, continuous listening, teach-me, and "I don't understand" chat. No API keys anywhere.
- **New command engine (core):** 140 commands in 13 groups, written as templates with slots and closed word lists,
  matched with tolerance for recognition slips. Two commands chain with "and". Every example in the phrasebook is a test.
- **Phone control in every situation:** the bubble, volume up + down, the earbuds button (hands-free, ends when you
  pause), a pocket shortcut (screen off, music on: volume up, down, up), a Quick Settings tile, a home-screen shortcut
  and the notification's Talk button. Replies to a waiting message work with the phone locked; other actions unlock
  through Smart Lock or Android's own prompt.
- **Silent by design:** haptics for listening, understood, countdown, done and failed. Calls and sends wait 3 seconds
  (Off / 2 / 3 / 5) and the bubble cancels them.
- **New look:** line icons throughout; home shows only what setup still needs, recent commands, optional extras and every
  way to start; a searchable command guide grouped in 13 collapsible sections; settings with icon rows.
- **Phrasebook PDF:** 73 phone-shaped pages, 1,148 tested phrases (112 Hinglish), the everyday 40, five habits, names
  for things and the limits. Published next to the APK; built by `tools/phrasebook/make.py`, which also writes
  COMMANDS.md.
- **Never:** payments, banking, passwords or OTPs; OTP and bank messages are never read or replied to; the Play Store
  only gets Install on free apps.
- Removed obsolete docs (old user manual, roadmap, reliability review, decisions).

## 6.1.0 — works in the background
- **No more watching Jarvis tap through apps:** messages, songs and playback, switches (Bluetooth, Wi-Fi, torch and
  the rest), alarms, timers, reminders, notes and closing apps now run behind a still picture of your screen. When
  they finish, Jarvis puts you back where you were and the picture fades away. Settings → "Work in the background"
  turns it off. It never covers the lock screen or a dark screen, so Android's own unlock prompt always shows.
- **New look:** true OLED black with a violet accent; the floating result card has an iridescent rim.
- **Living orb:** on Android 13 and later the orb is drawn on the GPU: a flowing aurora that follows your voice,
  swirls while working, turns amber when it needs you, then green with a check or red with a cross.
- **Haptics:** crisp ticks, rises, clicks and thuds from the phone's vibration motor (Android 11+), with the old
  patterns as a fallback.
- Untested on a real phone: the background picture, the GPU orb and the new haptics.

## 6.2.0 — Jarvis comes alive
- **Screen glow:** while Jarvis listens and works, the edges of the screen light up with flowing aurora light that
  follows the phone's rounded corners and swells with your voice, then flashes green when done or red when not.
  Settings → Look and feel → "Screen glow" turns it off.
- **Live preview:** while you're still talking, Jarvis shows what it will do ("Message Rahul · “I'm on my way”",
  "25 × 4 = 100"), on the card and on the home screen.
- **Follow-ups:** after a result, one tap for the natural next step: "Next song" and "Pause" after music, "Speaker
  on" and "Hang up" after a call, "Call Priya" after messaging her.
- **Background work:** the still picture now softly blurs and dims while Jarvis works behind it, and the card says
  "In the background".
- **New card:** a floating island with a slowly turning light rim, a voice ribbon, a shimmer while working and a springy
  entrance. The "Do it now" button turns amber with the countdown.
- **The bubble** grows into the same living aurora orb as the home screen (Android 13 and later).
- **New home:** a greeting; a hint that types real commands; the orb on a glowing floor; one-tap suggestions for right
  now (things you often say around this hour first, worked out on the phone from your own history); today's count
  next to the last seven days (touch a bar to read the day); your day streak and how often commands went through;
  recent commands as a timeline. A light slides to the chosen tab.
- The floating card keeps out of the way while Jarvis's own screen is in front.
- Counts per day (numbers only, no words) are kept on the phone for the home screen. "Clear history" still forgets
  every command.
- Core tests: all 58 pass (3 new for the live preview); every phrasebook example is still checked.
- Untested on a real phone: the screen glow, the blur, and the GPU orb in the bubble.

## 7.0.0 — Say it, and it's happening
A rebuild around three wishes: three ways to talk and no more, no waiting, and a language model instead of a list of
commands.
- **Three ways to talk:** tap the bubble; hold the power button (pocket, locked phone); hold Volume Up and let go when
  you're done. Nothing else to learn, one screen, a short settings page. The earbuds' button stays as an extra.
- **It stops by itself:** after 3 quiet seconds (2 to 5 in Settings), or the moment you let go of Volume Up. Android
  doesn't tell apps when the power button is let go, so there a pause ends it too.
- **It does it while you talk:** every step runs the moment its words are certain. "Open WhatsApp, open YouTube, open
  Play Store, open YouTube Music" opens each app at its own word. No fixed waits are left between steps: each one goes on
  the instant the thing it needs is there. Texts are typed as you say them.
- **A language model inside the app** (23 MB, works without internet, no account, no key) reads the whole sentence and
  marks its steps, so "open YouTube", "I want to use YouTube" and "let me check what's going on on YouTube" are the same
  thing. The old list of phrases is gone from the app, and the phrasebook PDF with it.
- **Long commands:** "open Claude and type how to make cake and then send it and then open YouTube and play Kesariya".
- **Second thoughts:** "call Mom, no, call Dad" calls Dad. "No, cancel" forgets what is still waiting and takes back
  the step before it if that was done already (an alarm, a switch, the volume); "in 10 minutes, no, 20" takes the second.
  A "no" or "actually" right after "call Mom" or "text Rahul" stops it at once, however late the recogniser brings the rest.
- **The volume can't run away.** Android waits half a second for Jarvis to claim a pressed Volume Up, then takes it and turns
  the volume up until the key is let go, which it never heard. Now it always does, and keys are answered on a thread of
  their own that nothing Jarvis draws can hold up.
- **Letting go is always noticed.** When "open YouTube" wakes the phone while Volume Up is still held, Android tells the app
  in front about the release instead of Jarvis. Now Jarvis keeps its ear on the key until then, the same when the screen
  goes off, and a pause ends listening too in case the release gets lost.
- **Hold Volume Up works in the pocket while music plays.** With the screen off Android gives the volume keys to the player
  that began last, which was your music from its first song on. Jarvis now steps in front again whenever one begins.
- **A dark screen lights up when an app opens.** "Open YouTube" with the phone asleep used to open it in the dark. A lock
  screen that only wants a swipe, or that trusts your earbuds, leaves by itself. A song still starts without any light.
- **"No" inside a message** belongs to it ("I'm coming, no problem"), or puts it right: "I'm coming at 5, no, 6" sends 6, and
  "I'm coming, no wait, I'm not coming" sends only the last part. "Ok thanks bro" and "thank you" are sent whole.
- **It remembers what you're talking about**, for two minutes: "send it", "call her", "turn it off again", "open it".
  With nobody mentioned, "call her" calls nobody, and "send him …" goes to the open chat or to nobody.
- **Talk that is no order does nothing:** "I already called Mom", "he said he will call me later". Jarvis never deletes
  "all" of something, never resets the phone, and never passes on an OTP or a card PIN, not even when asked to.
- **Several at once:** alarms ("6 and 7 am"), repeating ones ("every weekday at 7"), reminders that come back ("every 2
  hours"), one message to several people.
- **Later:** "stop the music in 30 minutes", "at 11 turn on do not disturb", "silent for two hours", "stop after this song"
  and a sleep timer are done by themselves when it's time. A silent notification counts down and can call it off. Calls and
  messages never go out by themselves: "call Mom at 5" becomes a reminder with a button.
- **New:** your liked songs, "reject the call and text them I'll call back", "take a screenshot and send it to Priya"
  (always the new picture, never an older one).
- **Honest card:** your words light up as they are done, one line per step. What it didn't understand it says, and leaves.
- Usage reporting that came with the language model's engine (ONNX Runtime) was taken out of the app.
- **The last app you asked for stays in front.** Some apps (Chrome on its first start) push another screen up seconds after
  they were opened. Jarvis puts the right one back, unless you touched the screen yourself in the meantime.
- **A message goes to whoever you named and to nobody else.** "Send Mom I'm coming" is for Mom; "send hello" without a name
  only goes into the chat that is open. Only "reply …" and "say …" may answer the last message.
- Tests: all 115 core tests pass, the ones about language also with the model in three other number formats. Exam used
  while building: 211, 211 and 209 of 216 sentences right for three simulated speakers (steady, fast, slow); half of the
  steps run at the very last word they need.
- **Sealed exam:** 130 sentences nobody had looked at, sat once with the finished model: 114, 116 and 111 of 130 right,
  about 88%. It was then opened and most of the misses fixed, so only that first result counts.
- On an Android 16 emulator with a scripted voice every check passes. Four apps, then five, each start at their own word,
  all within about 2.5 seconds of speech; the order to open came 0.1 to 0.2 s after the word (median of a run, on a slow
  shared machine). How long an app then takes to appear is up to the phone.
- Untested on a real phone: how fast the phone's own speech recognition delivers words, the power button on vivo/iQOO
  (its own assistant may sit on it), the reading time of the model, liked songs in YouTube Music and Spotify.
