# Kharcha — voice-first expense tracker (Android)

Log a whole day of money in one breath, offline, no API key:

> "**purchased** dosa 80 cash **bought** chocolates 300 **given** 500 to Sameer **split** 1200 electricity between us **earned** 15000 freelance"

Every entry starts with a command word from the built-in **dictionary**, so the app cuts your sentence at each command and logs every entry instantly — no pauses, no punctuation, no internet needed.

## The dictionary

| You want to log | Say | Example |
|---|---|---|
| Spent money | `purchased` · `bought` · `spent` · `paid` (or just item + amount) | "purchased dosa 80", "chocolates 300" |
| Earned money | `earned` · `received` · `got` · `salary` | "earned 15000 freelance" |
| Gave money to someone | `given` · `gave` · `lent` | "given 300 to Rahul" |
| Took money from someone | `taken` · `took` · `borrowed` | "taken 500 from Aman" |
| Someone paid you back | `got back` · `returned` | "got back 200 from Karan", "Rahul returned 200" |
| You paid someone back | `paid back` · `returned to` | "paid back 200 to Karan" |
| Split a bill | `split` | "split 400 between us", "split 900 dinner with Rahul and Aman" |
| Someone paid for you | `i owe` · `paid by` | "lunch 250 paid by Rahul" |
| Cash ↔ bank | `withdrew` · `deposited` | "withdrew 2000" |
| Set a balance | `cash balance` · `bank balance` | "cash balance 1500" |

Add anywhere: `cash` / `online`, `yesterday`, `on monday`. The app also learns **My words** (dosa → Food) every time you save, and **Word fixes** (rahool → Rahul) correct words the phone keeps mis-hearing.

## Install on your phone

1. Open the repo's **Releases** page on your Android phone (or the latest *Build Android APK* run under **Actions**).
2. Download **Kharcha.apk** and open it. Allow "Install unknown apps" for your browser when Android asks.

Every push builds a new APK automatically (`.github/workflows/android.yml`).

## What's inside

| | |
|---|---|
| 🎙️ Voice logging | Tap the mic, talk as long as you like (pauses are fine), tap Done, review, **Save all**. Long-press the mic to type instead. |
| 🧠 Understanding | The command dictionary above, plus Indian number-speak ("two fifty", "1.2 lakh", "15k"). Optional Gemini/Claude AI in Settings if you ever want free-form talking. |
| 💰 Balances | Cash, Online, To receive, To pay, Net worth. "Update balances" sets your real numbers in one go. |
| 🏠 Roommates | "Split with roommates" divides equally between you and your roommates; their shares become money they owe you. Someone else paid? "Rahul paid for dinner 800 split with all". |
| 🤝 Debtors & creditors | Lent, borrowed, got back, paid back. Per-person history, one-tap **Settle**, and a **Remind** message to share on WhatsApp. |
| 📅 History | Calendar heat-map — tap any day — search, filters (spent, earned, lend & owe, splits, cash, online), CSV export. |
| 📊 Insights | Daily bars, category donut, month vs last month, savings rate, biggest expenses. |
| 🎯 Target | Progress ring, ₹/day needed, on-track indicator. Editable. |
| 🔔 Reminder | Optional daily nudge that opens straight into voice logging. |
| 💾 Backup | Data lives only on the phone. Backup/Restore JSON from Settings. |

## Develop

```bash
npm install
npm run dev        # web version in the browser (voice works in Chrome)
npm test           # parser tests
npm run android:sync && npx cap open android   # Android Studio
```

`android/app/src/main/java/app/kharcha/tracker/VoiceInputPlugin.java` is the continuous speech recogniser (en-IN, keeps listening through pauses, name biasing).

### Signing (so updates install over the old app)

Builds use a one-off signing key unless the repository has two Actions secrets:
`KHARCHA_KEYSTORE_B64` (base64 of a `.keystore` with alias `kharcha`) and `KHARCHA_KEYSTORE_PASSWORD`.
With them set, every new APK installs over the previous one and keeps your data.
