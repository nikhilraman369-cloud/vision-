// Does v1.0.9 (the version on the phone) really write its backup, and does it survive an uninstall?
const { PKG, wait, run, sh, shot, page, start, stop, getDevice } = require("./lib.cjs");
(async () => {
  console.log(run("adb install -r old/Kharcha.apk"));
  await start();
  let p = await page();
  await p.evaluate(() => {
    localStorage.setItem("kharcha.v1", JSON.stringify({ version: 1, onboarded: true, dictMode: true,
      settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800, goal: { label: "Earn ₹1 Lakh", target: 100000, start: "2026-12-02", end: "2027-08-03" } },
      people: [{ id: "r", name: "Rahul", roommate: true, color: "#c6ff3d" }],
      txns: [{ id: "a", created: 1, type: "expense", amount: 400, mode: "online", category: "groceries", note: "Sabji", date: "2026-12-10", paidBy: "me", shares: [{ personId: "me", amount: 200 }, { personId: "r", amount: 200 }] }],
      dictionary: { items: { sabji: "groceries" }, fixes: [] } }));
  });
  await wait(12000); // let the app put it on disk
  console.log("stored before restart:", (await p.evaluate(() => localStorage.getItem("kharcha.v1"))).length);
  stop();
  await start();
  await wait(9000);
  await shot("old-home");
  p = await page();
  console.log("stored after restart:", await p.evaluate(() => (localStorage.getItem("kharcha.v1") || "").length));
  console.log("backup meta:", await p.evaluate(() => localStorage.getItem("kharcha.backup")));
  console.log("FILES after auto backup:\n" + sh("ls -la /sdcard/Documents/Kharcha"));
  await (await getDevice()).close();
  console.log(run(`adb uninstall ${PKG}`));
  console.log("FILES after uninstall:\n" + sh("ls -la /sdcard/Documents/Kharcha"));
  const f = sh("ls /sdcard/Documents/Kharcha").split("\n")[0];
  console.log("CONTENT:", sh(`cat /sdcard/Documents/Kharcha/${f}`).slice(0, 300));
})().catch(async (e) => { console.error("PROBE FAILED", e); await shot("fail"); process.exit(1); });
