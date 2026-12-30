// The move people have to make: v1.0.9 with real entries -> uninstall -> new version -> everything back.
const { PKG, wait, run, sh, shot, page, start, stop, getDevice, ok, main, tapText, seed, state, ago, ui, calm, front, until } = require("./lib.cjs");
main(async () => {
  await calm();
  run("adb install -r old/Kharcha.apk");
  await start();
  const txns = [
    { id: "a", created: 1, type: "expense", amount: 400, mode: "online", category: "groceries", note: ". sabji", date: ago(9), paidBy: "me", shares: [{ personId: "me", amount: 200 }, { personId: "r", amount: 200 }] },
    { id: "b", created: 2, type: "income", amount: 6000, mode: "online", category: "freelance", note: "Video edit", date: ago(5) },
    { id: "c", created: 3, type: "expense", amount: 20, mode: "cash", category: "food", note: "Chai", date: ago(1), paidBy: "me" },
  ];
  await seed({ version: 1, onboarded: true, dictMode: true, settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800, ai: { provider: "none" }, goal: { label: "Earn ₹1 Lakh", target: 100000, start: ago(25), end: "2027-08-03" } }, people: [{ id: "r", name: "Rahul", roommate: true, color: "#c6ff3d", phone: "9876543210" }], txns, dictionary: { items: { sabji: "groceries" }, fixes: [{ heard: "rahool", meant: "Rahul" }] } });
  await wait(6000);
  await until(() => /kharcha-backup-/.test(sh("ls /sdcard/Documents/Kharcha")), 40000); // it writes a little after opening
  const files = sh("ls /sdcard/Documents/Kharcha");
  ok("old version left a backup", /kharcha-backup-.*\.json/.test(files), files);
  await shot("m1-old");
  run(`adb uninstall ${PKG}`);
  ok("backup survives the uninstall", /kharcha-backup-/.test(sh("ls /sdcard/Documents/Kharcha")));

  // the same phone, new version
  run("adb install new/app-debug.apk");
  await start();
  let p = await page();
  for (let i = 0; i < 20 && !(await p.evaluate(() => !!document.querySelector("[data-a=restore]"))); i++) await wait(500);
  await shot("m2-first-run");
  await p.evaluate(() => document.querySelector("[data-a=restore]").click());
  await until(() => ui().some((x) => /kharcha-backup-/.test(x.text)), 15000);
  await shot("m3-picker");
  console.log("picker shows:", ui().map((x) => x.text).filter(Boolean).slice(0, 25).join(" | "));
  const picked = await tapText(/^kharcha-backup-[\w-]+\.json$/);
  ok("the picker opens where the backups are", !!picked, picked);
  await wait(4000);
  await shot("m4-restored");
  const s = await state();
  ok("every entry is back", s.txns?.length === 3 && s.people?.length === 1, [s.txns?.length, s.people?.length]);
  ok("phone number, words and fixes are back", s.people?.[0]?.phone === "9876543210" && s.dictionary?.items?.sabji === "groceries" && s.dictionary?.fixes?.length === 1, s.dictionary);
  ok("old notes are cleaned", s.txns?.[0]?.note === "Sabji", s.txns?.[0]?.note);
  ok("the goal is now 5 lakh by 3 August", s.settings?.goal?.target === 500000 && s.settings?.goal?.end === "2027-08-03", s.settings?.goal);
  p = await page();
  ok("home shows the money", (await p.textContent("#screen")).includes("₹19,080"), (await p.textContent(".hero")));

  // save something and pull the plug straight away, three times over
  for (const [n, ms] of [[1, 450], [2, 100], [3, 0]]) {
    p = await page();
    await p.evaluate(() => document.querySelector("[data-act=typeit]").click());
    await wait(900);
    await p.evaluate(() => { const t = document.querySelector("#typed"); t.value = "purchased dosa 80 cash given 500 to Rahul for petrol"; document.querySelector("[data-act=readTyped]").click(); });
    await wait(700);
    const took = await p.evaluate(() => { const t0 = performance.now(); document.querySelector("[data-act=save]").click(); return Math.round(performance.now() - t0); });
    if (ms) await wait(ms);
    stop();
    await wait(1200);
    await start();
    const after = await state();
    ok(`nothing is lost when the phone kills the app ${ms} ms after saving (saving took ${took} ms)`, after.txns?.length === 3 + n * 2, after.txns?.length);
  }
  console.log("prompt timing: home drawn", await (await page()).evaluate(() => Math.round(performance.getEntriesByName("home")[0]?.startTime || -1)), "ms after the page began");
  await wait(11000);
  const now = sh("ls /sdcard/Documents/Kharcha");
  ok("the new version writes its own backup next to the old one", now.split("\n").filter((x) => /json/.test(x)).length === 2, now);
  await shot("m5-after-restart");
  await (await getDevice()).close();
});
