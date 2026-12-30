# Kharcha

A voice-first money tracker for Android, built for one person and one goal: **₹5,00,000 by 3 August**.

> "**purchased** dosa 80 cash **given** 500 to Rahul **split** 400 sabji between us **earned** 15000 freelance"

Four entries, understood on the phone, with no internet and no API key.

## Install

Download **Kharcha.apk** from the newest `kharcha-v2…` release and open it. Coming from an older version: uninstall it first, then tap **I had Kharcha before** on the first screen and pick the newest file in `Documents/Kharcha`.

## What it does

| | |
|---|---|
| **Say it** | Entries appear while you talk. Say "that's all" to see the list, or "save it" to save without touching the phone. Slips are fine: "chai 20 sorry 30" is 30. |
| **Ask it** | "How much did I spend on food this week?", "How much does Rahul owe me?", "Am I on track?" It answers on screen and out loud. |
| **One tap** | Things you buy often sit on Home. One tap logs them. |
| **Close the day** | One minute at night: what's missing, does your cash match, where that leaves you. |
| **The goal** | What you have against ₹5 lakh, what this week needs, and what moves the date. |
| **Ways in** | Home-screen widget with a mic, a mic in the pull-down menu, "Say it" on the app icon. |
| **Share in** | Share a bank message, a payment screenshot or a photo of a bill, and it becomes an entry. Pictures are read on the phone. |
| **People** | Every due keeps its reason. WhatsApp statements, and a QR with the exact amount for a roommate to scan. |
| **Repeats** | "every month rent 9000 split between us on 5th", "expecting 15000 from Rohan on 10 January". One tap on the day logs it. |
| **Safe** | Fingerprint lock, undo on every save, a daily backup in `Documents/Kharcha` that stays even if you uninstall. |

## The dictionary

| To log | Say | Example |
|---|---|---|
| Spent | `purchased` `bought` `spent` `paid`, or just item + amount | "purchased dosa 80", "chocolates 300" |
| Earned | `earned` `received` `got` `salary` | "earned 15000 freelance" |
| Gave to someone | `given` `gave` `lent` | "given 300 to Rahul" |
| Took from someone | `taken` `took` `borrowed` | "taken 500 from Aman" |
| They paid you back | `got back` `returned` | "got back 200 from Karan" |
| You paid them back | `paid back` | "paid back 200 to Karan" |
| Split | `split` | "split 400 sabji between us", "split 900 dinner with Rahul and Aman" |
| Change a due | `add` `reduce` `owes` | "add 200 to Divyansu for movie tickets" |
| Someone paid for you | `i owe` `paid by` | "lunch 250 paid by Rahul" |
| Repeats | `every month` `every week` | "every month wifi 600 on 10th" |
| Coming | `expecting` `remind me` | "remind me to pay wifi 600 on 10th" |
| Cash and bank | `withdrew` `deposited` | "withdrew 2000" |
| Set a balance | `cash balance` `bank balance` | "cash balance 1500" |

Add `cash` or `online`, and `yesterday` or `on monday`, to any entry. **My shortcuts** turn one phrase into several entries ("office day" = auto 60, lunch 150, chai 20).

## For developers

```bash
npm install
npm run dev                                    # in the browser (voice works in Chrome)
npm test                                       # parser, goal, questions, message reading
npm run android:sync && npx cap open android   # Android Studio
```

- `src/commands.js` the spoken grammar · `src/ask.js` questions · `src/capture.js` messages and pictures · `src/plan.js` goal, forecast, routines · `src/store.js` data, migration, undo
- `android/…/VoiceInputPlugin.java` continuous listening · `PhonePlugin.java` widget, tile, sharing, picture reading, spoken answers · `AppLockPlugin.java` fingerprint
- A push with `[device]` in the message runs the real app on an Android 15 emulator (`ci/`). A push with `[release]` publishes an APK.
- Releases are signed with a one-off key unless the repository has the Actions secrets `KHARCHA_KEYSTORE_B64` and `KHARCHA_KEYSTORE_PASSWORD`. With them, updates install over the old version.

Icons are from [Lucide](https://lucide.dev) (ISC License).
