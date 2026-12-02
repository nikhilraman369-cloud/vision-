// Thin wrappers over native features with web fallbacks.
import { Capacitor } from "@capacitor/core";
import { Share } from "@capacitor/share";
import { Filesystem, Directory, Encoding } from "@capacitor/filesystem";
import { LocalNotifications } from "@capacitor/local-notifications";
import { StatusBar, Style } from "@capacitor/status-bar";
import { App } from "@capacitor/app";

export const isNative = () => Capacitor.isNativePlatform();

export async function shareText(text) {
  try {
    if (isNative()) return await Share.share({ text });
    if (navigator.share) return await navigator.share({ text });
    await navigator.clipboard.writeText(text);
    return "copied";
  } catch {}
}

export async function shareFile(name, content, mime) {
  if (isNative()) {
    const res = await Filesystem.writeFile({ path: name, data: content, directory: Directory.Cache, encoding: Encoding.UTF8 });
    await Share.share({ title: name, files: [res.uri] });
    return;
  }
  const blob = new Blob([content], { type: mime });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}

const REMINDER_ID = 7001;
const LINES = [
  "60 seconds. Just say what you spent today 🎙️",
  "Your money check-in is waiting. Tap & talk.",
  "Log today before you forget — one voice note does it.",
  "Quick: what did today cost you? 💸",
];

export async function setReminder(on, time = "21:30") {
  if (!isNative()) return on ? "web" : "off";
  await LocalNotifications.cancel({ notifications: [{ id: REMINDER_ID }] }).catch(() => {});
  if (!on) return "off";
  const perm = await LocalNotifications.requestPermissions();
  if (perm.display !== "granted") throw new Error("Notification permission denied");
  const [hour, minute] = time.split(":").map(Number);
  await LocalNotifications.schedule({
    notifications: [{
      id: REMINDER_ID,
      title: "Kharcha",
      body: LINES[Math.floor(Math.random() * LINES.length)],
      schedule: { on: { hour, minute }, allowWhileIdle: true },
      extra: { action: "voice" },
    }],
  });
  return "on";
}

export function initNative({ onBack, onOpenVoice }) {
  if (!isNative()) return;
  StatusBar.setStyle({ style: Style.Dark }).catch(() => {});
  StatusBar.setBackgroundColor?.({ color: "#07070b" }).catch?.(() => {});
  App.addListener("backButton", () => {
    if (!onBack()) App.minimizeApp();
  });
  LocalNotifications.addListener("localNotificationActionPerformed", (n) => {
    if (n.notification?.extra?.action === "voice") setTimeout(onOpenVoice, 400);
  }).catch?.(() => {});
}
