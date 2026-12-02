import "@fontsource-variable/inter";
import "@fontsource-variable/space-grotesk";
import "./styles.css";
import { getState, subscribe } from "./store.js";
import { icon, closeTopSheet, haptic, toast, sheetsOpen, celebrate } from "./ui/kit.js";
import { renderHome, markFresh } from "./ui/home.js";
import { renderHistory, historyClick, toCsv } from "./ui/history.js";
import { renderPeople, openPerson, editPerson, editRoommates, peopleClick, peopleState } from "./ui/people.js";
import { openSimulator } from "./ui/simulator.js";
import { initLock } from "./lock.js";
import { initBackup } from "./backup.js";
import { renderStats, statsClick } from "./ui/stats.js";
import { openSettings, openBalances, openGoal, openOnboarding } from "./ui/settings.js";
import { openEntry } from "./ui/entry.js";
import { openVoice } from "./ui/voice.js";
import { openDictionary } from "./ui/dictionary.js";
import { initNative, shareFile } from "./native.js";
import { todayStr } from "./store.js";

const SCREENS = { home: renderHome, history: renderHistory, people: renderPeople, stats: renderStats };
let current = "home";

const app = document.getElementById("app");
app.innerHTML = `
  <div class="bg-glow"></div>
  <main id="screen" class="screen"></main>
  <nav class="tabbar">
    <button data-tab="home" class="on">${icon("home")}<span>Home</span></button>
    <button data-tab="history">${icon("history")}<span>History</span></button>
    <button class="mic-fab" data-act="voice" aria-label="Log by voice"><span class="ring"></span>${icon("mic", 28)}</button>
    <button data-tab="people">${icon("people")}<span>People</span></button>
    <button data-tab="stats">${icon("chart")}<span>Insights</span></button>
  </nav>`;
const screen = document.getElementById("screen");

const ORDER = ["home", "history", "people", "stats"];
// drop the slide-in animation once done, so fixed buttons and taps behave normally afterwards
screen.addEventListener("animationend", (e) => { if (e.target === screen) screen.classList.remove("enter", "fwd", "back"); });

function show(name, { scroll = true } = {}) {
  if (name === current && screen.childElementCount) return;
  const dir = ORDER.indexOf(name) >= ORDER.indexOf(current) ? "fwd" : "back";
  if (current === "people" && name !== "people") { peopleState.selecting = false; peopleState.picked.clear(); }
  current = name;
  document.querySelectorAll(".tabbar [data-tab]").forEach((b) => b.classList.toggle("on", b.dataset.tab === name));
  SCREENS[name](screen);
  screen.classList.remove("enter", "fwd", "back");
  void screen.offsetWidth;
  screen.classList.add("enter", dir);
  if (scroll) window.scrollTo({ top: 0 });
  dirty = false;
}

// Redraw at most once per frame, and never under an open sheet (keeps sheet animations buttery).
let dirty = false;
let queued = false;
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
subscribe(refresh);
window.addEventListener("kh:sheets-closed", () => dirty && refresh());
window.addEventListener("kh:refresh", () => { dirty = true; refresh(); });

// "Just added" moment: fresh rows glow in, a burst pops from the mic, numbers roll.
window.addEventListener("kh:saved", (e) => {
  const ids = e.detail.ids || [];
  markFresh(ids);
  const types = ids.map((id) => getState().txns.find((t) => t.id === id)?.type);
  const kind = types.includes("income") || types.includes("got_back") ? "income" : "expense";
  const fire = () => { celebrate(document.querySelector(".mic-fab"), kind, 10 + Math.min(10, ids.length * 2)); };
  if (sheetsOpen()) window.addEventListener("kh:sheets-closed", () => setTimeout(fire, 60), { once: true });
  else requestAnimationFrame(fire);
});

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

document.querySelector(".tabbar").addEventListener("click", (e) => {
  const b = e.target.closest("button");
  if (!b) return;
  haptic();
  if (b.dataset.tab) show(b.dataset.tab);
  if (b.dataset.act === "voice") openVoice();
});

screen.addEventListener("click", async (e) => {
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
    case "voice": return openVoice();
    case "typeit": return openVoice({ startTyping: true });
    case "dictionary": return openDictionary();
    case "balances": return openBalances();
    case "goal": return openGoal();
    case "simulate": return openSimulator();
    case "addPerson": return editPerson(null);
    case "roommates": return editRoommates();
    case "splitNew": return openEntry({ type: "expense" }) && setTimeout(() => document.querySelector('.entry-sheet [data-act="toggleSplit"]')?.click(), 60);
    case "exportCsv": return shareFile(`kharcha-${todayStr()}.csv`, toCsv(), "text/csv");
  }
});

initNative({
  onBack: () => {
    if (closeTopSheet()) return true;
    if (current !== "home") { show("home"); return true; }
    return false;
  },
  onOpenVoice: () => openVoice(),
});

show("home");
if (!getState().onboarded) openOnboarding(() => { dirty = true; refresh(); });
initLock();
initBackup();

// long-press mic = type instead
let pressT;
const fab = document.querySelector(".mic-fab");
fab.addEventListener("touchstart", () => { pressT = setTimeout(() => { pressT = null; haptic("medium"); openVoice({ startTyping: true }); }, 550); }, { passive: true });
fab.addEventListener("touchend", (e) => { if (pressT) clearTimeout(pressT); else e.preventDefault(); });

window.addEventListener("error", (e) => toast("Oops: " + (e.message || "error"), "err"));
