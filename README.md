# Kharcha — voice-first expense tracker (Android)

Log a whole day of money in one breath:

> "Lunch two fifty UPI, chai 40 cash, electricity bill 1800 split with roommates, Rahul paid me back 300, got 12k from the freelance client"

Kharcha turns that into 5 entries, updates your **cash**, **online balance**, **to receive** and **to pay**, and tracks your **₹1,00,000 by 3 August** earning target.

## Install on your phone

1. Open the repo's **Releases** page on your Android phone (or the latest *Build Android APK* run under **Actions**).
2. Download **Kharcha.apk** and open it. Allow "Install unknown apps" for your browser when Android asks.

Every push builds a new APK automatically (`.github/workflows/android.yml`).

## What's inside

| | |
|---|---|
| 🎙️ Voice logging | Tap the mic, talk as long as you like (pauses are fine), tap Done, review, **Save all**. Long-press the mic to type instead. |
| 🧠 Understanding | Built-in offline parser handles Indian number-speak ("two fifty", "1.2 lakh", "15k"), many entries per sentence, cash/UPI, dates ("yesterday", "on Monday"), names, splits. Add a **Gemini** key (AI listens to the raw audio, best for accents) or a **Claude** key (fixes mis-heard text) in Settings → Voice brain. |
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
