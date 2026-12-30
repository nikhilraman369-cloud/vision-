// Thin wrappers over what the phone can do, with quiet fallbacks when running in a browser.
import { Capacitor, registerPlugin } from "@capacitor/core";
import { Share } from "@capacitor/share";
import { Filesystem, Directory, Encoding } from "@capacitor/filesystem";
import { LocalNotifications } from "@capacitor/local-notifications";
import { StatusBar, Style } from "@capacitor/status-bar";
import { App } from "@capacitor/app";
import { getState, totals, money, compact, subscribe } from "./store.js";
import { goal, upcoming } from "./plan.js";

export const isNative = () => Capacitor.isNativePlatform();
const Phone = registerPlugin("Phone");

export async function shareFile(name, content, mime) {
  if (isNative()) {
    const res = await Filesystem.writeFile({ path: name, data: content, directory: Directory.Cache, encoding: Encoding.UTF8 });
    await Share.share({ title: name, files: [res.uri] }).catch(() => {}); // closing the share menu isn't an error
    return;
  }
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob([content], { type: mime }));
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}

// ---------- phone features ----------
export const readPicture = (src) => Phone.readPicture(src);
export const pickContact = () => Phone.pickContact();
export const addTile = () => Phone.addTile();
export const addWidget = () => Phone.addWidget();

export function speak(text, lang = "en-IN") {
  if (isNative()) return Phone.speak({ text, lang }).catch(() => {});
  try {
    speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    u.lang = lang;
    speechSynthesis.speak(u);
  } catch {}
}
export function hush() {
  if (isNative()) return Phone.hush().catch(() => {});
  try { speechSynthesis.cancel(); } catch {}
}

/** Lets the person choose a backup file. Resolves with its text, or null if they changed their mind. */
export async function pickBackupText() {
  if (isNative()) return (await Phone.pickBackup()).text || null;
  return new Promise((resolve) => {
    const i = document.createElement("input");
    i.type = "file";
    i.accept = ".json,application/json";
    i.onchange = async () => resolve(i.files[0] ? await i.files[0].text() : null);
    i.oncancel = () => resolve(null);
    i.click();
  });
}

// ---------- widget ----------
function pushWidget() {
  const s = getState();
  const g = goal();
  Phone.updateWidget({
    hide: !!s.settings.lock?.on || !s.onboarded,
    value: g.kind === "earn" ? money(Math.round(g.have)) : money(Math.round(totals().net)),
    target: compact(g.target),
    end: g.end,
    remaining: Math.round(g.remaining),
    percent: Math.max(g.have > 0 ? 1 : 0, Math.floor(g.pct * 100)),
  }).catch(() => {});
}

// ---------- reminders ----------
const DAILY_ID = 7001;
const DUE_ID = 8000;

export async function askNotifications() {
  if (!isNative()) return false;
  const p = await LocalNotifications.requestPermissions().catch(() => ({ display: "denied" }));
  return p.display === "granted";
}

// Asking for to-the-second timing makes Android open its "Alarms & reminders" settings page. A few minutes either way is fine.
const SOFT = { isExactNotification: false };

/** (Re)build every notification from what's saved now. Safe to call often. */
export async function syncNotifications() {
  if (!isNative()) return;
  const ok = (await LocalNotifications.checkPermissions().catch(() => ({}))).display === "granted";
  if (!ok) return;
  const pending = (await LocalNotifications.getPending().catch(() => ({ notifications: [] }))).notifications;
  const mine = pending.filter((n) => n.id === DAILY_ID || (n.id >= DUE_ID && n.id < DUE_ID + 100)).map((n) => ({ id: n.id }));
  if (mine.length) await LocalNotifications.cancel({ notifications: mine }).catch(() => {});
  const list = [];
  const r = getState().settings.reminder;
  if (r.on) {
    const [hour, minute] = r.time.split(":").map(Number);
    list.push({ ...SOFT, id: DAILY_ID, title: "Close the day", body: "One minute: say what's missing, check your cash, done.", schedule: { on: { hour, minute }, allowWhileIdle: true }, extra: { action: "close" } });
  }
  const now = new Date();
  const secret = !!getState().settings.lock?.on; // locked app: no amounts on the lock screen either
  upcoming(35).slice(0, 40).forEach((u, i) => {
    const at = new Date(u.date + "T09:30:00");
    if (at <= now) return;
    const d = u.rule.draft;
    list.push({ ...SOFT, id: DUE_ID + i, title: `${d.note || (d.type === "income" ? "Money coming" : "Bill")}${secret ? "" : " · " + money(d.amount)}`, body: d.type === "income" || d.type === "got_back" ? "Expected today. Tap to mark it received." : "Due today. Tap to log it.", schedule: { at, allowWhileIdle: true }, extra: { action: "home" } });
  });
  if (list.length) await LocalNotifications.schedule({ notifications: list }).catch(() => {});
}

// ---------- start-up ----------
/** open(action, data) is called with how the person got here: voice, type, close, text, picture. */
export function initNative({ onBack, open }) {
  if (!isNative()) return;
  StatusBar.setStyle({ style: Style.Dark }).catch(() => {});
  App.addListener("backButton", () => { if (!onBack()) App.minimizeApp(); });

  const take = async () => {
    const l = await Phone.takeLaunch().catch(() => ({}));
    if (l.action) open(l.action, l);
  };
  Phone.addListener("launch", take);
  take();
  LocalNotifications.addListener("localNotificationActionPerformed", (n) => {
    const a = n.notification?.extra?.action;
    if (a) open(a === "voice" ? "close" : a, {});
  }).catch?.(() => {});

  let t;
  const later = () => { clearTimeout(t); t = setTimeout(() => { pushWidget(); syncNotifications(); }, 1200); };
  subscribe(later);
  later();
}

