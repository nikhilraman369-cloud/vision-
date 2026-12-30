// Every way into the app: widget, tile, icon shortcut, sharing text and pictures. And reading pictures.
const { PKG, wait, run, sh, shot, page, start, stop, getDevice, ok, main, tapText, seed, state, ago, ui, calm, front, until } = require("./lib.cjs");
const fs = require("fs");
const has = async (sel) => (await page()).evaluate((s) => !!document.querySelector(s), sel);
const text = async (sel) => (await page()).evaluate((s) => document.querySelector(s)?.innerText || "", sel);
const close = async () => { await (await page()).evaluate(() => document.querySelectorAll(".sheet-wrap [data-act=close], .sheet-wrap [data-a=x]").forEach((b) => b.click())); await wait(700); };
const intent = (args) => sh(`am start -W -n ${PKG}/.MainActivity ${args}`);
main(async () => {
  await calm();
  run("adb install new/app-debug.apk");
  sh(`pm grant ${PKG} android.permission.RECORD_AUDIO`);
  sh(`pm grant ${PKG} android.permission.POST_NOTIFICATIONS`);
  await start();
  await seed({ schema: 2, onboarded: true, settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800, reminder: { on: true, time: "21:30" }, goal: { label: "₹5 lakh by my birthday", target: 500000, start: ago(3), end: "2027-08-03", kind: "have" } }, people: [{ id: "r", name: "Rahul", roommate: true, color: "#c6ff3d" }], txns: [{ id: "a", created: 1, type: "due", dir: "add", personId: "r", amount: 300, note: "Pizza", date: ago(1) }], recurring: [{ id: "w", every: "month", day: 10, next: ago(-5), draft: { type: "expense", amount: 600, mode: "online", category: "bills", note: "Wifi" } }], dictionary: { items: {}, fixes: [], macros: [] } });
  await wait(4000); // reminders are set up about a second after opening
  ok("opening the app stays in the app", front().includes(PKG), front());
  ok("home is drawn", await until(() => has(".hero")));
  console.log("prompt timing: home drawn", await (await page()).evaluate(() => Math.round(performance.getEntriesByName("home")[0]?.startTime || -1)), "ms after the page began");
  await shot("w1-home");

  // icon shortcut / widget mic / tile all send this
  intent("-a app.kharcha.tracker.VOICE"); await wait(2500);
  ok("shortcut opens the mic", await has(".voice-sheet"));
  await shot("w2-voice");
  console.log("voice screen says:", (await text(".voice-sheet")).replace(/\s+/g, " ").slice(0, 200));
  await close();
  intent("-a app.kharcha.tracker.CLOSE_DAY"); await wait(1500);
  ok("shortcut opens Close the day", await has(".close-sheet"));
  await close();
  console.log("shortcuts:", sh(`dumpsys shortcut ${PKG}`).match(/id=\w+/g)?.join(" "));

  // a bank message
  intent(`-a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Rs.250.00 debited from A/c XX1234 on 28-12-26 to VPA swiggy.stores@axisbank (SWIGGY). UPI Ref 634512345678.'`);
  await wait(2000);
  const msg = await text(".drafts");
  ok("a shared bank message becomes an entry", /Swiggy/.test(msg) && /250/.test(msg), msg);
  await shot("w3-shared-text");
  await close();

  // pictures, read on the phone
  const want = { pay1: [250, "expense", /swiggy/i], pay2: [480, "expense", /sharma/i], pay3: [1250, "expense", /blinkit/i], bill: [231, "expense", /annapurna/i] };
  for (const k of Object.keys(want)) {
    const b64 = fs.readFileSync(`ci/fixtures/${k}.png`).toString("base64");
    const r = await (await page()).evaluate((base64) => window.Capacitor.Plugins.Phone.readPicture({ base64 }).catch((e) => ({ error: String(e.message || e) })), b64);
    console.log(`@@OCR ${k} ${JSON.stringify(r)}`);
    ok(`reads the words in ${k}`, r.lines?.length > 4, r.error);
  }
  // and through the real share path
  run("adb push ci/fixtures/pay2.png /sdcard/Pictures/pay2.png");
  sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/pay2.png");
  await wait(2500);
  const id = /_id=(\d+)/.exec(sh("content query --uri content://media/external/images/media --projection _id"))?.[1];
  console.log("picture id", id, intent(`-a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/images/media/${id} --grant-read-uri-permission`).split("\n").pop());
  await until(() => has(".voice-sheet"), 12000);
  const pic = await text(".voice-sheet");
  if (!pic) {
    console.log("prompt picture: toast says", await text("#toast"), "| front", front());
    console.log("prompt picture: direct read", await (await page()).evaluate((uri) => window.Capacitor.Plugins.Phone.readPicture({ uri }).then((r) => r.lines.length + " lines", (e) => String(e.message || e)), `content://media/external/images/media/${id}`));
    console.log("prompt picture log:", sh("logcat -d | grep -iE 'SecurityException|UriGrants|Permission Denial' | tail -5"));
  }
  ok("a shared payment screenshot becomes an entry", /480/.test(pic), pic.slice(0, 200));
  await shot("w4-shared-picture");
  await close();

  // quick-settings tile
  sh(`cmd statusbar add-tile ${PKG}/.VoiceTile`); await wait(2500);
  sh("cmd statusbar expand-settings"); await wait(2000); await shot("w5-tile");
  sh("cmd statusbar collapse"); await wait(1000);
  sh("input keyevent HOME"); await wait(1200);
  sh(`cmd statusbar click-tile ${PKG}/.VoiceTile`);
  if (!ok("the pull-down tile opens the mic", await until(() => front().includes(PKG) && has(".voice-sheet")))) {
    console.log("prompt tile:", front(), "|", sh("logcat -d | grep -iE 'kharcha' | grep -iE 'tile|background|abort|exception' | tail -8"));
    await start();
  }
  await close();

  // widget
  await start();
  console.log("prompt widget:", await (await page()).evaluate(() => Promise.race([window.Capacitor.Plugins.Phone.addWidget().then((r) => JSON.stringify(r || "asked"), (e) => "refused: " + e.message), new Promise((r) => setTimeout(() => r("waiting"), 2500))])));
  await wait(3000); await shot("w6-widget-ask");
  const added = await tapText(/add to home screen|add automatically|^add$/i, 8000);
  console.log("widget dialog:", added);
  await wait(2500); sh("input keyevent HOME"); await wait(2500); await shot("w7-widget");
  const w = ui().map((x) => x.text).filter(Boolean);
  ok("the widget shows the goal", w.some((t) => /of ₹5L/.test(t)) && w.some((t) => /a day/.test(t)), w.slice(0, 30));
  const mic = ui().find((x) => /^Say it$/.test(x.text));
  if (ok("the widget has a mic", !!mic)) { sh(`input tap ${mic.x} ${mic.y}`); ok("the widget mic opens the mic", await until(() => front().includes(PKG) && has(".voice-sheet"))); await close(); }

  // reminders are really scheduled
  const alarms = sh("dumpsys alarm").split("\n").filter((l) => l.includes(PKG)).length;
  ok("reminders are scheduled", alarms > 0, alarms);
  // speaking an answer doesn't break anything
  await start();
  ok("speaks without errors", await (await page()).evaluate(() => window.Capacitor.Plugins.Phone.speak({ text: "You spent 270 rupees" }).then(() => true, () => false)));
  console.log("crashes:", sh("logcat -d -b crash").slice(0, 1500));
  ok("no crashes", !sh("logcat -d -b crash").includes(PKG));
  await (await getDevice()).close();
});
