// Does v1.0.9 (the version on the phone) really write its backup, and does it survive an uninstall?
const { _android: android } = require("playwright");
const { execSync } = require("child_process");
const fs = require("fs");
fs.mkdirSync("ci/out", { recursive: true });
const PKG = "app.kharcha.tracker";
const sh = (c) => { try { return execSync(`adb shell "${c}"`, { encoding: "utf8" }).trim(); } catch (e) { return "ERR " + (e.stderr || e.message); } };
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const shot = (n) => execSync(`adb exec-out screencap -p > ci/out/${n}.png`, { shell: "/bin/bash" });

(async () => {
  console.log(execSync("adb install -r old/Kharcha.apk", { encoding: "utf8" }).trim());
  sh(`am start -n ${PKG}/.MainActivity`);
  await wait(9000);
  const [device] = await android.devices();
  const view = await device.webView({ pkg: PKG });
  const page = await view.page();
  await page.evaluate(() => {
    localStorage.setItem("kharcha.v1", JSON.stringify({ version: 1, onboarded: true, dictMode: true,
      settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800, goal: { label: "Earn ₹1 Lakh", target: 100000, start: "2026-12-02", end: "2027-08-03" } },
      people: [{ id: "r", name: "Rahul", roommate: true, color: "#c6ff3d" }],
      txns: [{ id: "a", created: 1, type: "expense", amount: 400, mode: "online", category: "groceries", note: "Sabji", date: "2026-12-10", paidBy: "me", shares: [{ personId: "me", amount: 200 }, { personId: "r", amount: 200 }] }],
      dictionary: { items: { sabji: "groceries" }, fixes: [] } }));
    location.reload();
  });
  await wait(9000);
  shot("old-home");
  console.log("backup meta:", await (await (await device.webView({ pkg: PKG })).page()).evaluate(() => localStorage.getItem("kharcha.backup")));
  console.log("FILES after auto backup:\n" + sh("ls -la /sdcard/Documents/Kharcha"));
  await device.close();
  console.log(execSync(`adb uninstall ${PKG}`, { encoding: "utf8" }).trim());
  console.log("FILES after uninstall:\n" + sh("ls -la /sdcard/Documents/Kharcha"));
  const f = sh("ls /sdcard/Documents/Kharcha").split("\n")[0];
  console.log("CONTENT:", sh(`cat /sdcard/Documents/Kharcha/${f}`).slice(0, 300));
})().catch((e) => { console.error("PROBE FAILED", e); try { shot("fail"); } catch {} process.exit(1); });
