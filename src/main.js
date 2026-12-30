import "@fontsource-variable/inter";
import "@fontsource-variable/space-grotesk";
import "./styles.css";
import { getState, subscribe, todayStr } from "./store.js";
import { icon, closeTopSheet, closeAllSheets, haptic, toast, sheetsOpen, celebrate, dropUndo } from "./ui/kit.js";
import { renderHome, homeClick, markFresh } from "./ui/home.js";
import { renderHistory, historyClick, showDay, toCsv } from "./ui/history.js";
import { renderPeople, openPerson, editPerson, editRoommates, peopleClick, peopleState } from "./ui/people.js";
import { renderStats, statsClick } from "./ui/stats.js";
import { openPlan } from "./ui/plan.js";
import { openCloseDay } from "./ui/close-day.js";
import { openSettings, openBalances, openGoal, openOnboarding } from "./ui/settings.js";
import { openEntry } from "./ui/entry.js";
import { openVoice, openSharedText, openSharedPicture } from "./ui/voice.js";
import { openDictionary } from "./ui/dictionary.js";
import { initLock, lockNow, whenUnlocked } from "./lock.js";
import { initBackup, recover } from "./backup.js";
import { initNative, isNative, shareFile } from "./native.js";

const SCREENS = { home: renderHome, history: renderHistory, people: renderPeople, stats: renderStats };
const ORDER = ["home", "history", "people", "stats"];
let current = "home";

const app = document.getElementById("app");
app.innerHTML = `
  <div class="bg-glow"></div>
  <main id="screen" class="screen"></main>
  <nav class="tabbar">
    <button data-tab="home" class="on">${icon("home")}<span>Home</span></button>
    <button data-tab="history">${icon("history")}<span>History</span></button>
    <button class="mic-fab" data-act="voice" aria-label="Say it">${icon("mic", 28)}</button>
    <button data-tab="people">${icon("people")}<span>People</span></button>
    <button data-tab="stats">${icon("chart")}<span>Insights</span></button>
  </nav>`;
const screen = document.getElementById("screen");
const tabs = [...document.querySelectorAll(".tabbar [data-tab]")];
const fab = document.querySelector(".mic-fab");

// ---------- screens ----------
// drop the slide-in once it's done, so fixed buttons and taps behave normally afterwards
screen.addEventListener("animationend", (e) => { if (e.target === screen) screen.classList.remove("enter", "fwd", "back"); });

function show(name) {
  if (name === current && screen.childElementCount) { window.scrollTo({ top: 0, behavior: "smooth" }); return; }
  const dir = ORDER.indexOf(name) >= ORDER.indexOf(current) ? "fwd" : "back";
  if (current === "people" && name !== "people") { peopleState.selecting = false; peopleState.picked.clear(); }
  current = name;
  tabs.forEach((b) => b.classList.toggle("on", b.dataset.tab === name));
  SCREENS[name](screen);
  screen.classList.remove("enter", "fwd", "back");
  void screen.offsetWidth;
  screen.classList.add("enter", dir);
  window.scrollTo({ top: 0 });
  dirty = false;
}
const goToDay = (d) => { showDay(d); show("history"); };

// Redraw at most once per frame, and never under an open sheet.
let dirty = false, queued = false;
function refresh() {
  if (sheetsOpen()) { dirty = true; return; }
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => {
    queued = false;
    dirty = false;
    const y = window.scrollY;
    SCREENS[current](screen);
    window.scrollTo({ top: y });
  });
}
subscribe(dropUndo);
subscribe(refresh);
window.addEventListener("kh:sheets-closed", () => dirty && refresh());
window.addEventListener("kh:refresh", () => { dirty = true; refresh(); });
window.addEventListener("kh:save-failed", () => toast("Your phone's storage is full. Free some space so Kharcha can save.", "err"));

// "Just added": fresh rows glow in and a small burst pops from the mic.
window.addEventListener("kh:saved", (e) => {
  const ids = e.detail.ids || [];
  markFresh(ids);
  const types = ids.map((id) => getState().txns.find((t) => t.id === id)?.type);
  const kind = types.includes("income") || types.includes("got_back") ? "income" : "expense";
  const fire = () => celebrate(fab, kind, 10 + Math.min(10, ids.length * 2));
  if (sheetsOpen()) window.addEventListener("kh:sheets-closed", () => setTimeout(fire, 60), { once: true });
  else requestAnimationFrame(fire);
});

// A new day started while the app was in the background: show today, not yesterday.
let shownDay = todayStr();
document.addEventListener("visibilitychange", () => {
  if (document.visibilityState === "visible" && shownDay !== todayStr()) { shownDay = todayStr(); dirty = true; refresh(); }
});

// ---------- taps ----------
// Swipe left/right between tabs
let sx = 0, sy = 0, st = 0;
screen.addEventListener("touchstart", (e) => { sx = e.touches[0].clientX; sy = e.touches[0].clientY; st = e.timeStamp; }, { passive: true });
screen.addEventListener("touchend", (e) => {
  const dx = e.changedTouches[0].clientX - sx, dy = e.changedTouches[0].clientY - sy;
  if (Math.abs(dx) < 70 || Math.abs(dy) > Math.abs(dx) * 0.6 || e.timeStamp - st > 600) return;
  if (e.target.closest(".chips.scroll, input, textarea, .cal")) return;
  const i = ORDER.indexOf(current) + (dx < 0 ? 1 : -1);
  if (i >= 0 && i < ORDER.length) { haptic(); show(ORDER[i]); }
}, { passive: true });

// The mic: tap to speak, hold to type
let hold = null, held = false;
fab.addEventListener("pointerdown", () => { held = false; hold = setTimeout(() => { held = true; haptic("medium"); openVoice({ typing: true }); }, 480); });
for (const ev of ["pointerup", "pointerleave", "pointercancel"]) fab.addEventListener(ev, () => clearTimeout(hold));
fab.addEventListener("contextmenu", (e) => e.preventDefault());
document.querySelector(".tabbar").addEventListener("click", (e) => {
  const b = e.target.closest("button");
  if (!b) return;
  if (b.dataset.tab) { haptic(); return show(b.dataset.tab); }
  if (!held) openVoice();
});

/** Choose a picture of a bill or a payment screenshot from the phone. */
function pickPicture() {
  if (!isNative()) return toast("Reading pictures works in the Android app");
  const i = document.createElement("input");
  i.type = "file";
  i.accept = "image/*";
  i.onchange = () => {
    const f = i.files[0];
    if (!f) return;
    const r = new FileReader();
    r.onload = () => openSharedPicture({ base64: String(r.result).split(",")[1] });
    r.readAsDataURL(f);
  };
  i.click();
}

screen.addEventListener("click", (e) => {
  if (current === "home" && homeClick(e, screen, goToDay)) return;
  if (current === "history" && historyClick(e, screen)) return;
  if (current === "stats" && statsClick(e, screen)) return;
  if (current === "people" && peopleClick(e, screen)) return;
  const el = e.target.closest("[data-nav],[data-act],[data-add],[data-txn],[data-person]");
  if (!el) return;
  const d = el.dataset;
  if (d.nav === "settings") return openSettings();
  if (d.nav) return show(d.nav);
  if (d.txn) return openEntry({ txn: getState().txns.find((t) => t.id === d.txn) });
  if (d.person) return openPerson(d.person);
  if (d.add) return openEntry({ type: d.add });
  switch (d.act) {
    case "voice": case "ask": return openVoice();
    case "typeit": return openVoice({ typing: true });
    case "picture": return pickPicture();
    case "dictionary": return openDictionary();
    case "balances": return openBalances();
    case "goal": return openGoal();
    case "plan": return openPlan();
    case "close": return openCloseDay();
    case "addPerson": return editPerson(null);
    case "roommates": return editRoommates();
    case "splitNew": return openEntry({ type: "expense", split: true });
    case "exportCsv": return shareFile(`kharcha-${todayStr()}.csv`, toCsv(), "text/csv").catch(() => {});
  }
});

// ---------- start ----------
/** How the app was opened: widget, tile, icon shortcut, share, or a notification. */
async function open(action, data) {
  await whenUnlocked();
  if (!getState().onboarded) return;
  closeAllSheets();
  switch (action) {
    case "voice": return openVoice();
    case "type": return openVoice({ typing: true });
    case "close": return openCloseDay();
    case "text": return openSharedText(data.text || "");
    case "picture": return openSharedPicture({ uri: data.uri });
    default: return show("home");
  }
}

let begun = false;
function begin() {
  if (begun) return;
  begun = true;
  show("home");
  performance.mark("home");
  initNative({
    onBack: () => {
      if (closeTopSheet()) return true;
      if (current !== "home") { show("home"); return true; }
      return false;
    },
    open,
  });
}

initLock();                            // first, so nothing shows before the fingerprint
if (getState().onboarded) begin();     // draw straight away; the safety check below runs alongside
recover(getState().onboarded ? 10000 : 1500).then((found) => {
  if (found && !begun) lockNow();      // the page had lost everything, and the copy says to lock
  begin();
  if (!getState().onboarded) openOnboarding(refresh);
  initBackup();                        // only now: it writes over the copy that recover() reads
});

window.addEventListener("error", (e) => toast("Something went wrong: " + (e.message || "error"), "err"));
window.addEventListener("unhandledrejection", (e) => console.error(e.reason));
