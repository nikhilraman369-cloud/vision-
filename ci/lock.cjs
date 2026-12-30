// The lock: on open, not on a quick switch, again after 5 minutes away, and the mic waits behind it.
const { PKG, wait, run, sh, shot, page, start, stop, getDevice, ok, main, seed, ago, ui } = require("./lib.cjs");
const locked = async () => (await page()).evaluate(() => !!document.querySelector(".lock-screen:not(.out)"));
const pin = async () => { await wait(1500); sh("input text 1234"); sh("input keyevent 66"); await wait(2500); };
main(async () => {
  sh("locksettings set-pin 1234");
  run("adb install new/app-debug.apk");
  sh(`pm grant ${PKG} android.permission.RECORD_AUDIO`);
  await start();
  await seed({ schema: 2, onboarded: true, settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800, lock: { on: true } }, people: [], txns: [{ id: "a", created: 1, type: "expense", amount: 20, mode: "cash", category: "food", note: "Chai", date: ago(0), paidBy: "me" }] });
  ok("asks when the app opens", await locked());
  await shot("l1-locked");
  console.log("prompt shows:", ui().map((x) => x.text).filter(Boolean).slice(0, 15).join(" | "));
  await pin();
  ok("the phone PIN opens it", !(await locked()));
  await shot("l2-open");

  sh("input keyevent HOME"); await wait(4000); await start();
  ok("a quick switch doesn't ask again", !(await locked()));

  // six minutes later (move the phone's clock instead of waiting)
  sh("input keyevent HOME"); await wait(1500);
  const p = await page();
  await p.evaluate(() => { const real = Date.now; const at = real(); Date.now = () => real() + 6 * 60 * 1000 * (real() - at > 800 ? 1 : 0); });
  await wait(1500);
  sh(`am start -W -n ${PKG}/.MainActivity -a app.kharcha.tracker.VOICE`); await wait(2500);
  ok("asks again after 5 minutes away", await locked());
  ok("the mic waits until it's unlocked", !(await (await page()).evaluate(() => !!document.querySelector(".voice-sheet"))));
  await pin();
  await wait(1200);
  ok("then the mic opens by itself", !(await locked()) && (await (await page()).evaluate(() => !!document.querySelector(".voice-sheet"))));
  await shot("l3-voice-after-unlock");
  ok("no crashes", !sh("logcat -d -b crash").includes(PKG));
  await (await getDevice()).close();
});
