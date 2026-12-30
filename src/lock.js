// App lock: fingerprint on open, and again after 5 minutes in the background.
import { Capacitor, registerPlugin } from "@capacitor/core";
import { App } from "@capacitor/app";
import { getState } from "./store.js";
import { icon } from "./ui/kit.js";

const AppLock = registerPlugin("AppLock");
const AWAY_MS = 5 * 60 * 1000;
let hiddenAt = 0;
let overlay = null;
let busy = false;

export const lockSupported = () => Capacitor.isNativePlatform();

export async function lockStatus() {
  if (!lockSupported()) return { deviceSecure: false, biometric: false };
  return AppLock.status().catch(() => ({ deviceSecure: false, biometric: false }));
}

/** Ask for fingerprint/PIN. Resolves true when unlocked. */
export async function verify(subtitle = "Use your fingerprint") {
  if (!lockSupported()) return true;
  const r = await AppLock.authenticate({ title: "Unlock Kharcha", subtitle }).catch(() => ({ ok: false }));
  return !!r.ok;
}

function showOverlay() {
  if (overlay) return;
  overlay = document.createElement("div");
  overlay.className = "lock-screen";
  overlay.innerHTML = `<div class="lock-inner"><div class="lock-ic">${icon("key", 34)}</div><h2>Kharcha is locked</h2><p class="muted">Your money stays private.</p><button class="btn primary big" id="unlockBtn">${icon("check", 20)} Unlock</button></div>`;
  document.body.appendChild(overlay);
  overlay.querySelector("#unlockBtn").addEventListener("click", tryUnlock);
}

async function tryUnlock() {
  if (busy) return;
  busy = true;
  const ok = await verify();
  busy = false;
  if (ok && overlay) {
    overlay.classList.add("out");
    const o = overlay;
    overlay = null;
    setTimeout(() => o.remove(), 280);
    waiting.splice(0).forEach((fn) => fn());
  }
}

const waiting = [];
/** Resolves straight away when the app is open, or as soon as it's unlocked. */
export const whenUnlocked = () => (overlay ? new Promise((r) => waiting.push(r)) : Promise.resolve());

export function lockNow() {
  if (!lockSupported() || !getState().settings.lock?.on) return;
  showOverlay();
  tryUnlock();
}

export function initLock() {
  if (!lockSupported()) return;
  if (getState().settings.lock?.on) lockNow();
  App.addListener("appStateChange", ({ isActive }) => {
    if (!getState().settings.lock?.on) return;
    if (!isActive) {
      hiddenAt = Date.now();
    } else if (hiddenAt && Date.now() - hiddenAt >= AWAY_MS) {
      hiddenAt = 0;
      lockNow();
    } else {
      hiddenAt = 0;
    }
  });
}
