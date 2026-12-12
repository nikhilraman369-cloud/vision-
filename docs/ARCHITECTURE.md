# Jarvis architecture

Jarvis is a deterministic command bot: the same words always do the same thing. There is no language model, no
cloud service of its own and no voice output.

```
 tap / keys / earbuds / tile ──▶ Session ──▶ Ears (Android SpeechRecognizer) ──▶ words
                                    │
                                    ▼
                core: Brain.understand(words) ──▶ Plan [Command, Command…]
                                    │
                                    ▼
                core: Executor.run(plan, Phone) ──▶ Outcome (title, detail, ok, undo)
                                    │
                                    ▼
                 Overlay card + Haptics (no speech) + history
```

## core (pure Kotlin, no Android)

| Package | What it does |
|---|---|
| `command/` | **Phrasebook**: every command (`Act`), its templates such as `(open / launch) [the] {app} [app]`, a tip and real examples. **Template** parses those patterns. **Vocab** holds closed word lists (settings, pages, apps to search in, languages…). **Matcher** fills a template's slots from what was heard, with fuzzy matching for recognition slips. **Brain** splits an utterance on "and" where a new command starts, scores every template and returns a `Plan`. **World** is what the phone has: apps, contacts, defaults. |
| `exec/` | **Executor** runs each command through a `Phone` interface: intents, accessibility actions on the screen, system settings, media sessions, notifications. **Find** locates things on screen the way a person would (by label, position, look). **Intents** builds intents as plain data. Safety lives here too: OTP, bank and card messages are never shown, read or forwarded; payment and password screens are refused. |
| `text/` | Words and their cleaning, spoken numbers, times and dates ("tomorrow at 6", "in 20 minutes"), spoken arithmetic, fuzzy similarity. |
| `screen/` | A platform-free snapshot of the screen (`UiNode` tree). |

Because `core` never touches Android, all of it is tested on the JVM with a fake phone (`FakePhone`, `FakeWorld`):

- `PhrasebookTest`: every example reads as its own command.
- `CoverageTest`: everyday phrasings from outside the phrasebook, and the values they come out with.
- `ExecutorTest`: complete flows on simulated screens.
- `PhrasebookExport`: the extra phrasings in the PDF, each read back as its own command.

## app (Android)

| Package | What it does |
|---|---|
| `listen/` | **Session** is the state machine (idle, listening, working, confirm, choose, result) shared by the bubble, the card and the app. **Ears** keeps Android's recogniser going from the first tap to the second, and uses the earbuds' microphone when the phone is locked or in a pocket. **ListenActivity** is the entry point for the assistant button, earbuds, tile, shortcut and notification. |
| `overlay/` | The bubble, the glass card and the tap numbers, drawn as an accessibility overlay above every app. |
| `service/` | **JarvisAccessibility** reads the screen and taps, types, scrolls; it also catches the volume-key shortcuts. **Notices** reads notifications, so Jarvis can reply from the lock screen. **JarvisService** keeps Jarvis ready with a quiet notification. **TalkTile** is the Quick Settings tile. |
| `phone/` | **AndroidPhone** implements core's `Phone`. **AndroidWorld** loads apps and contacts. **Reminders** schedules exact alarms. **UnlockActivity** asks Android to dismiss the lock screen (instant with Smart Lock; Jarvis never sees the PIN). |
| `ui/` | The Jarvis screen (home with setup and history, the searchable command guide, settings) and its widgets and line icons. |
| root | **Haptics**: one tap when listening, two light taps when understood, a tick for countdowns and choices, two pulses when done, three buzzes on failure. **PocketGuard** knows when the phone is in a pocket. **Prefs** holds settings and the last 40 commands. |

## The phrasebook

`Phrasebook.kt` is the single source for what Jarvis understands, the in-app command guide, `COMMANDS.md` and the
PDF. `PhrasebookExport` (a test, run with `PHRASEBOOK_EXPORT=1`) expands every template, keeps the extra phrasings
that the engine reads back as the same command, and writes `core/build/phrasebook.json`.
`tools/phrasebook/make.py` turns that into `docs/Jarvis-Phrasebook.pdf` and `COMMANDS.md`.
