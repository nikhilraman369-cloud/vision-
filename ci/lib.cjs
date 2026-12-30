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
