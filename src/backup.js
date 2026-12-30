// Two safety nets, both automatic:
//  1. a copy in the app's own storage, written right after every change, so nothing is lost if the
//     phone closes the app a moment after saving
//  2. a daily file in Documents/Kharcha, which stays on the phone even if the app is uninstalled
import { Capacitor } from "@capacitor/core";
import { Filesystem, Directory, Encoding } from "@capacitor/filesystem";
import { App } from "@capacitor/app";
import { getState, subscribe, todayStr, addDays, replaceState } from "./store.js";

const DIR = "Kharcha";
const LIVE = "kharcha-live.json";
const KEEP_DAYS = 14;
const META = "kharcha.backup";
const STAMP = "kharcha.stamp";
export const BACKUP_FOLDER = "Documents/Kharcha";

function meta() {
  try { return JSON.parse(localStorage.getItem(META) || "{}"); } catch { return {}; }
}
const setMeta = (m) => { try { localStorage.setItem(META, JSON.stringify(m)); } catch {} };
export const lastBackup = meta;

// ---------- 1. the live copy ----------
let writing = Promise.resolve(), soon = null;
function writeLive() {
  const at = Date.now();
  try { localStorage.setItem(STAMP, String(at)); } catch {}
  clearTimeout(soon);
  soon = setTimeout(() => {
    const data = JSON.stringify({ at, state: getState() });
    // one write at a time, in order
    writing = writing.then(() => Filesystem.writeFile({ path: LIVE, data, directory: Directory.Data, encoding: Encoding.UTF8 })).catch(() => {});
  }, 40);
}

/**
 * Call before the first screen. If the live copy is newer than what the page kept, use it.
 * Gives up after `limit` ms, and then never touches the data, so it can't overwrite something newer.
 */
export function recover(limit = 1500) {
  let late = false;
  return Promise.race([readLive(() => late), new Promise((r) => setTimeout(() => { late = true; r(false); }, limit))]);
}

async function readLive(isLate) {
  if (!Capacitor.isNativePlatform()) return false;
  try {
    const { data } = await Filesystem.readFile({ path: LIVE, directory: Directory.Data, encoding: Encoding.UTF8 });
    const copy = JSON.parse(data);
    const mine = Number(localStorage.getItem(STAMP) || 0);
    if (copy?.state && copy.at > mine && !isLate()) {
      replaceState(copy.state);
      try { localStorage.setItem(STAMP, String(copy.at)); } catch {}
      return true;
    }
  } catch {} // no copy yet
  return false;
}

// ---------- 2. the daily file ----------
/** Write today's backup file (one per day, updated through the day). Returns its name, or null when there's nothing to save. */
export async function backupNow() {
  if (!Capacitor.isNativePlatform()) return null;
  const s = getState();
  if (!s.txns.length && !s.people.length) return null;
  await Filesystem.requestPermissions().catch(() => {}); // only asks on Android 9 and older
  const m = meta();
  const day = todayStr();
  const data = JSON.stringify({ app: "kharcha", savedAt: new Date().toISOString(), ...s });
  const write = (name) => Filesystem.writeFile({ path: `${DIR}/${name}`, data, directory: Directory.Documents, encoding: Encoding.UTF8, recursive: true });
  let name = `kharcha-backup-${day}${m.suffix || ""}.json`;
  try {
    await write(name);
  } catch {
    // a file left by an earlier install can't be overwritten, so this install uses its own name
    m.suffix = "-" + Math.random().toString(36).slice(2, 6);
    name = `kharcha-backup-${day}${m.suffix}.json`;
    await write(name);
  }
  setMeta({ ...m, day, name, at: Date.now() });
  prune().catch(() => {});
  return name;
}

async function prune() {
  const res = await Filesystem.readdir({ path: DIR, directory: Directory.Documents });
  const cutoff = addDays(todayStr(), -KEEP_DAYS);
  for (const f of res.files || []) {
    const m = /^kharcha-backup-(\d{4}-\d{2}-\d{2})/.exec(f.name || f);
    if (m && m[1] < cutoff) await Filesystem.deleteFile({ path: `${DIR}/${f.name || f}`, directory: Directory.Documents }).catch(() => {});
  }
}

export function initBackup() {
  if (!Capacitor.isNativePlatform()) return;
  let daily = null, dirty = false;
  const run = () => {
    clearTimeout(daily);
    dirty = false;
    if (getState().settings.backup?.on !== false) backupNow().catch(() => {});
  };
  if (meta().day !== todayStr()) daily = setTimeout(run, 3000);
  subscribe(() => {
    writeLive();
    dirty = true;
    clearTimeout(daily);
    daily = setTimeout(run, 8000);
  });
  // leaving the app: don't wait
  App.addListener("appStateChange", ({ isActive }) => { if (!isActive && dirty) run(); });
}
