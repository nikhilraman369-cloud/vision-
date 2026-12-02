// Automatic daily backup to the phone's Documents/Kharcha folder.
// That folder survives uninstalling the app, so a reinstall can restore everything.
import { Capacitor } from "@capacitor/core";
import { Filesystem, Directory, Encoding } from "@capacitor/filesystem";
import { getState, subscribe, todayStr } from "./store.js";

const DIR = "Kharcha";
const KEEP_DAYS = 10;
const META = "kharcha.backup";
let timer = null;

function meta() {
  try { return JSON.parse(localStorage.getItem(META) || "{}"); } catch { return {}; }
}
function setMeta(m) {
  try { localStorage.setItem(META, JSON.stringify(m)); } catch {}
}

export function lastBackup() {
  return meta();
}

/** Write today's backup file (overwrites today's file, keeps one per day). */
export async function backupNow() {
  if (!Capacitor.isNativePlatform()) return null;
  const s = getState();
  if (!s.txns.length && !s.people.length) return null;
  const m = meta();
  const day = todayStr();
  const data = JSON.stringify({ app: "kharcha", savedAt: new Date().toISOString(), ...s });
  // A file left by a previous install can't be overwritten, so each install uses its own name.
  let name = m.day === day && m.name ? m.name : `kharcha-backup-${day}${m.suffix || ""}.json`;
  try {
    await Filesystem.writeFile({ path: `${DIR}/${name}`, data, directory: Directory.Documents, encoding: Encoding.UTF8, recursive: true });
  } catch {
    const suffix = "-" + Math.random().toString(36).slice(2, 6);
    name = `kharcha-backup-${day}${suffix}.json`;
    await Filesystem.writeFile({ path: `${DIR}/${name}`, data, directory: Directory.Documents, encoding: Encoding.UTF8, recursive: true });
    m.suffix = suffix;
  }
  setMeta({ ...m, day, name, at: Date.now() });
  prune().catch(() => {});
  return name;
}

async function prune() {
  const res = await Filesystem.readdir({ path: DIR, directory: Directory.Documents });
  const cutoff = new Date(Date.now() - KEEP_DAYS * 86400000).toISOString().slice(0, 10);
  for (const f of res.files || []) {
    const name = typeof f === "string" ? f : f.name;
    const m = /^kharcha-backup-(\d{4}-\d{2}-\d{2})/.exec(name);
    if (m && m[1] < cutoff) await Filesystem.deleteFile({ path: `${DIR}/${name}`, directory: Directory.Documents }).catch(() => {});
  }
}

/** Back up once a day automatically, and keep today's file fresh after changes (debounced, off the UI path). */
export function initBackup() {
  if (!Capacitor.isNativePlatform()) return;
  const run = () => {
    if (getState().settings.backup?.on === false) return;
    const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 1));
    idle(() => backupNow().catch(() => {}));
  };
  if (meta().day !== todayStr()) setTimeout(run, 3000);
  subscribe(() => {
    clearTimeout(timer);
    timer = setTimeout(run, 8000);
  });
}

export const BACKUP_FOLDER = "Documents/Kharcha";
