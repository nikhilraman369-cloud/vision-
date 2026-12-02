import "@fontsource-variable/inter";
import "@fontsource-variable/space-grotesk";
import "./styles.css";
import { getState, subscribe } from "./store.js";
import { icon, closeTopSheet, haptic, toast } from "./ui/kit.js";
import { renderHome } from "./ui/home.js";
import { renderHistory, historyClick, toCsv } from "./ui/history.js";
import { renderPeople, openPerson, editPerson, editRoommates } from "./ui/people.js";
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

function show(name, { scroll = true } = {}) {
  current = name;
  document.querySelectorAll(".tabbar [data-tab]").forEach((b) => b.classList.toggle("on", b.dataset.tab === name));
  SCREENS[name](screen);
  screen.classList.remove("enter");
  void screen.offsetWidth;
  screen.classList.add("enter");
  if (scroll) window.scrollTo({ top: 0 });
}

subscribe(() => {
  const y = window.scrollY;
  SCREENS[current](screen);
  window.scrollTo({ top: y });
});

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
if (!getState().onboarded) openOnboarding(() => show("home"));

// long-press mic = type instead
let pressT;
const fab = document.querySelector(".mic-fab");
fab.addEventListener("touchstart", () => { pressT = setTimeout(() => { pressT = null; haptic("medium"); openVoice({ startTyping: true }); }, 550); }, { passive: true });
fab.addEventListener("touchend", (e) => { if (pressT) clearTimeout(pressT); else e.preventDefault(); });

window.addEventListener("error", (e) => toast("Oops: " + (e.message || "error"), "err"));
