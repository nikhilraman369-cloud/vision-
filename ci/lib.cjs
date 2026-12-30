// Small helpers to drive the installed app on an emulator.
const { _android: android } = require("playwright");
const { execSync } = require("child_process");
const fs = require("fs");
const PKG = "app.kharcha.tracker";
const OUT = "ci/out";
fs.mkdirSync(OUT, { recursive: true });
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const run = (c) => execSync(c, { encoding: "utf8", shell: "/bin/bash", maxBuffer: 64e6 }).trim();
const sh = (c) => { try { return run(`adb shell '${c.replace(/'/g, "'\\''")}'`); } catch (e) { return "ERR " + String(e.stderr || e.message).trim(); } };

async function shot(name, width = 420) {
  try {
    run(`adb exec-out screencap -p > ${OUT}/${name}.png`);
    const buf = await require("sharp")(`${OUT}/${name}.png`).resize({ width }).webp({ quality: 60 }).toBuffer();
    console.log(`@@SHOT ${name} ${buf.toString("base64")}`);
  } catch (e) { console.log("shot failed", name, e.message); }
}
let device;
async function getDevice() { return (device ||= (await android.devices())[0]); }
/** The app's own web page, freshly attached. */
async function page() {
  const d = await getDevice();
  const pid = sh(`pidof ${PKG}`);
  for (let i = 0; i < 20; i++) {
    const v = d.webViews().find((w) => w.pkg() === PKG && String(w.pid()) === pid) || (await d.webView({ pkg: PKG }, { timeout: 20000 }));
    try { const p = await v.page(); await p.evaluate(() => 1); return p; } catch { await wait(500); }
  }
  throw new Error("could not attach to the app");
}
const start = async (extra = "") => { sh(`am start -W -n ${PKG}/.MainActivity ${extra}`); await wait(5000); };
const stop = () => sh(`am force-stop ${PKG}`);
module.exports = { PKG, OUT, wait, run, sh, shot, page, start, stop, getDevice };

// ---------- checks and taps ----------
let fails = 0;
const ok = (name, cond, extra = "") => { if (!cond) fails++; console.log(`@@ ${cond ? "ok  " : "FAIL"} ${name}${cond ? "" : " -> " + JSON.stringify(extra)}`); return !!cond; };
const finish = () => { console.log(fails ? `@@ ${fails} FAILED` : "@@ all passed"); process.exit(fails ? 1 : 0); };
const main = (fn) => fn().then(finish).catch(async (e) => { console.log("@@ FAIL stopped: " + String(e.stack || e).split("\n").slice(0, 5).join(" | ")); await shot("stopped"); process.exit(1); });

/** Everything on screen right now, including other apps' windows. */
function ui() {
  sh("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1");
  const xml = sh("cat /sdcard/ui.xml");
  return [...xml.matchAll(/<node [^>]*>/g)].map(([n]) => {
    const g = (k) => new RegExp(` ${k}="([^"]*)"`).exec(n)?.[1] || "";
    const b = /\[(\d+),(\d+)\]\[(\d+),(\d+)\]/.exec(g("bounds")) || [0, 0, 0, 0, 0];
    return { text: g("text") || g("content-desc"), id: g("resource-id"), cls: g("class"), x: (+b[1] + +b[3]) >> 1, y: (+b[2] + +b[4]) >> 1 };
  });
}
async function tapText(rx, ms = 12000) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) {
    const n = ui().find((x) => rx.test(x.text));
    if (n) { sh(`input tap ${n.x} ${n.y}`); return n.text; }
    await wait(600);
  }
  return null;
}
const onScreen = (rx) => ui().some((x) => rx.test(x.text));
/** Put entries in the app the way the app itself stores them. */
async function seed(state) {
  const p = await page();
  await p.evaluate((s) => localStorage.setItem("kharcha.v1", JSON.stringify(s)), state);
  await wait(9000);
  stop();
  await start();
}
const state = async () => (await page()).evaluate(() => JSON.parse(localStorage.getItem("kharcha.v1") || "{}"));
const ago = (n) => { const d = new Date(Date.now() - n * 864e5); return d.toISOString().slice(0, 10); };
/** The emulator is slow: hide its own "isn't responding" boxes, and let it settle before we start. */
async function calm() {
  sh("settings put global hide_error_dialogs 1");
  sh("svc power stayon true");
  for (let i = 0; i < 15 && !/launcher/i.test(front()); i++) await wait(1000);
  await wait(3000);
}
const front = () => sh("dumpsys activity activities | grep -m1 -iE 'topResumedActivity|mResumedActivity'");
/** Wait until something is true in the app. */
async function until(fn, ms = 15000) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) { try { if (await fn()) return true; } catch {} await wait(500); }
  return false;
}
Object.assign(module.exports, { calm, front, until, ok, main, ui, tapText, onScreen, seed, state, ago });
