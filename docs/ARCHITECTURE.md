# How Jarvis works

```
 tap / hold power / hold volume / earbuds
        │
        ▼
 Ears: Android's speech recogniser, kept going through every pause ──▶ the words so far, several times a second
        │
        ▼
 Mind: the language model reads the whole sentence ──▶ parts: what to do, with which words, how sure, finished or not
        │
        ▼
 Meaning: looks the names up on this phone ──▶ steps: this app, this contact, this time
        │
        ▼
 Live: decides for every step whether it may run yet ──▶ orders: Run, Draft (get it ready), Drop (taken back)
        │
        ▼
 Runner: a thread of its own ──▶ Executor ──▶ the phone
```

All of this repeats with every new word, so the first step is on its way while the last one is still being said.

## The language model (`core/mind`, `tools/brain`)

A small transformer (six layers, 23 MB with 8-bit weights) that reads a sentence once and marks every word three times:

| Mark | Example: "open youtube and play kesariya" |
|---|---|
| **seg**: does a step begin here, go on, or is it glue? | B I O B I |
| **slot**: what does this word name? | – APP – – QUERY |
| **intent**: what is being asked? One of 186 actions, or *more*: this step isn't finished yet | open, open, –, play, play |

It isn't a chatbot and makes nothing up: it can only point at words that were said. That is why one reading takes about a
millisecond or two on a PC core and why the answer is always one of the things Jarvis can do.

- `Pieces` cuts words into the model's pieces, `OrtNet` runs it with ONNX Runtime, `Mind` turns the marks into parts and
  takes a second look where a doubt is left ("go home and open Settings": one step or two?).
- `Meaning` turns a part into a `Command`: finds the app, the contact, the time, also when a name was heard slightly wrong.
- It starts from all-MiniLM-L6-v2, which already knows English, and learned the job from sentences that
  `tools/brain/grammar.py` and `texts.py` produce, and from the English part of MASSIVE.

Making it again (needs PyTorch, the base model and MASSIVE):

```
cd tools/brain
python train.py  BASE.onnx vocab.txt en-US.jsonl run/       # learns; writes run/brain.pt
python export.py run/brain.pt vocab.txt out/                # brain.onnx, vocab.txt, labels.txt for app/src/main/assets
python check.py  out/ eval.txt --misses                     # scores it the way the app runs it
```

`eval.txt` was used while building. `eval2.txt` was written before the last round, sealed, and scored once with the
finished model; that result is in [PROGRESS.md](../PROGRESS.md). Afterwards it was opened to learn from what went wrong,
so a score on it means nothing any more. The next model needs a new sealed exam.

## Acting while you talk (`Live`)

Every step has a `Haste`:

| | Runs | For example |
|---|---|---|
| NOW | the moment its last word is heard | open an app, home, volume up |
| WORD | after a breath | "volume 20 … 5" |
| PAUSE | after a short pause, or when the next step begins | songs, searches, typing, calls |
| LONG | after a longer pause | reminders, sending a photo |
| END | when listening ends, or the next step has clearly begun | messages, uninstalling |

- What was done is never done twice when the recogniser rewrites an earlier word. If a step turns out to mean something
  else ("open YouTube … Music"), the new meaning runs, provided that does no harm.
- While a step waits, its `Draft` gets it ready: the app opens and the words appear in the box as you say them.
- "No, call Dad" replaces the step before it; "no, cancel" at the end drops everything that hasn't gone out.
- What you say not to do is not done: "don't call Mom", "call Mom … no, don't". That is a rule in `Meaning.refused` and not
  left to the model, because the opposite of what was asked is the worst thing Jarvis can do.
- `Scene` is what the talk is about: the app in front, the person, the switch, the new picture. It gives "send it", "call
  her" and "turn it off again" their meaning, also in the next sentence. With nobody mentioned, "call her" calls nobody.
- What the model isn't sure of is left alone, and the card says which part wasn't understood.
- `Loudness` tells the voice from the room, and `Lag` learns how far the recogniser's words trail behind the voice on this
  phone. Together they tell a finished sentence from a word that is still on its way.

## Carrying it out (`core/exec`)

`Executor` does each command through the `Phone` interface: Android's own intents and settings where there are any,
otherwise the screen, through accessibility. `Find` locates things the way a person would: by label, place and look.
Nothing waits a fixed time. A step waits for the thing it needs ("the box is there") and goes on in that instant.

Safety lives here as well: OTP, bank and card messages are never shown, read or answered; payment, banking and password
screens are refused; in the Play Store only "Install" is ever pressed.

## The app (`app`)

| Package | What's in it |
|---|---|
| `listen/` | **Session**: one conversation from the first tap to the last step. The microphone lives on the main thread, understanding on "jarvis-mind", doing on the runner's thread, so none of them waits for another. **Ears** joins the recogniser's pieces. **ListenActivity** is the door for the earbuds' button and the lock screen. |
| `service/` | **JarvisAccessibility** sees and touches the screen and catches Volume Up while the screen is on. **JarvisService** keeps Jarvis in memory and catches Volume Up with the screen off. **Assistant** makes Jarvis choosable as the phone's digital assistant (the power button). **Notices** reads notifications, for replies from your pocket. |
| `overlay/` | The bubble, the card, the glow around the screen and the still picture that hides work in the background. |
| `phone/` | **AndroidPhone** implements `Phone`. **AndroidWorld** knows the apps and contacts. **Reminders** rings on time. |
| `ui/` | Jarvis's own screen: talk or type, the three ways, what is still to set up, your last commands, settings. |

## Tests

- `:core:test` needs no Android. `MindTest` puts the shipped model through the exam, whole and word by word with three
  simulated speakers, and through every example the old phrasebook understood. `SpeedTest` runs commands against a clock
  that only moves while Jarvis waits: anything above zero is Jarvis's fault. `ExecutorTest` walks through whole screens,
  `ClockTest` follows a sentence all the way to what the clock app is told, and `StoryTest` whole conversations.
- The rules in `Meaning` and `Live` must hold on every processor, and rounding differs a little between them: run the mind
  tests with the model in other number formats too (`-Dbrain.dir=…`, a folder with another `brain.onnx`).
- `app/src/androidTest` with `ci/device.sh` runs the real app on an Android 16 emulator: a scripted voice speaks through
  Android's own speech interface, keys are pressed for real, and the log shows what opened and how long after its word.
