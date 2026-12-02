// Header quote: "Kharcha" for a second after opening, then a money/life quote that
// changes every 30 s with a soft crossfade. Quotes come from a shuffled deck that is
// walked in order, so nothing repeats until the whole library has been shown.
import { esc, haptic, toast, icon } from "./kit.js";

const SHOW_MS = 30000;
const DECK_KEY = "kharcha.quotes";
let quotes = null;
let loading = null;
let node = null;
let timer = null;
let started = false;

function deck() {
  try { return JSON.parse(localStorage.getItem(DECK_KEY) || "{}"); } catch { return {}; }
}
function saveDeck(d) {
  try { localStorage.setItem(DECK_KEY, JSON.stringify(d)); } catch {}
}

function load() {
  if (quotes) return Promise.resolve(quotes);
  if (!loading) {
    loading = fetch("./quotes.json")
      .then((r) => r.json())
      .then((list) => (quotes = list))
      .catch(() => (quotes = [["Beware of little expenses; a small leak will sink a great ship.", "Benjamin Franklin", "m"]]));
  }
  return loading;
}

// Seeded shuffle so the order is stable across launches, and a pointer that moves forward.
function order(n, seed) {
  const a = Array.from({ length: n }, (_, i) => i);
  let s = seed >>> 0 || 1;
  for (let i = n - 1; i > 0; i--) {
    s = (s * 1664525 + 1013904223) >>> 0;
    const j = s % (i + 1);
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

let ord = null;
function nextQuote() {
  const d = deck();
  if (!d.seed || d.n !== quotes.length) Object.assign(d, { seed: (Math.random() * 2 ** 31) | 0, i: 0, n: quotes.length });
  if (!ord || ord.length !== quotes.length || ord.seed !== d.seed) { ord = order(quotes.length, d.seed); ord.seed = d.seed; }
  const hidden = new Set(d.hidden || []);
  for (let tries = 0; tries < quotes.length; tries++) {
    if (d.i >= ord.length) { d.seed = (Math.random() * 2 ** 31) | 0; d.i = 0; ord = order(quotes.length, d.seed); ord.seed = d.seed; }
    const idx = ord[d.i++];
    if (!hidden.has(idx)) { saveDeck(d); return { idx, q: quotes[idx] }; }
  }
  saveDeck(d);
  return { idx: 0, q: quotes[0] };
}

function size(text) {
  const n = text.length;
  return n <= 60 ? "q-lg" : n <= 110 ? "q-md" : n <= 150 ? "q-sm" : "q-xs";
}

let current = null;
function showQuote() {
  if (!node || !quotes) return;
  current = nextQuote();
  const [text, author] = current.q;
  const stage = node.querySelector(".head-stage");
  const olds = [...stage.querySelectorAll(".head-item:not(.out)")];
  const el = document.createElement("div");
  el.className = "head-item quote " + size(text);
  el.innerHTML = `<p class="q-text">“${esc(text.replace(/^["']|["']$/g, ""))}”</p><p class="q-by">— ${esc(author)}</p>`;
  stage.appendChild(el);
  requestAnimationFrame(() => requestAnimationFrame(() => {
    el.classList.add("in");
    for (const o of olds) {
      o.classList.remove("in");
      o.classList.add("out");
      setTimeout(() => o.remove(), 650);
    }
  }));
}

function schedule() {
  clearInterval(timer);
  timer = setInterval(() => {
    if (document.visibilityState === "visible" && node?.isConnected) showQuote();
  }, SHOW_MS);
}

/** Persistent header node: survives Home re-renders so the quote doesn't restart. */
export function headerNode(greeting) {
  if (!node) {
    node = document.createElement("div");
    node.className = "head-quote";
    node.innerHTML = `<div class="head-row"><p class="muted small greet"></p><div class="row gap"><button class="icon-btn" data-act="dictionary" aria-label="Dictionary">${icon("book")}</button><button class="icon-btn" data-nav="settings" aria-label="Settings">${icon("gear")}</button></div></div>
      <div class="head-stage" role="button" aria-label="Next quote"><div class="head-item brand-item in"><h1 class="brand">Kharcha</h1></div></div>`;
    let pressT = null;
    const stage = node.querySelector(".head-stage");
    stage.addEventListener("click", () => {
      if (pressT === "done") { pressT = null; return; }
      if (!quotes) return;
      haptic();
      showQuote();
      schedule();
    });
    stage.addEventListener("touchstart", () => {
      pressT = setTimeout(() => {
        pressT = "done";
        if (!current) return;
        const d = deck();
        d.hidden = [...new Set([...(d.hidden || []), current.idx])];
        saveDeck(d);
        haptic("medium");
        toast("Got it — you won't see that quote again");
        showQuote();
        schedule();
      }, 650);
    }, { passive: true });
    stage.addEventListener("touchend", () => { if (pressT && pressT !== "done") { clearTimeout(pressT); pressT = null; } }, { passive: true });
  }
  node.querySelector(".greet").textContent = greeting;
  if (!started) {
    started = true;
    // brand first, then the first quote after 1 s (quotes load in the background meanwhile)
    const t0 = performance.now();
    load().then(() => {
      setTimeout(() => { showQuote(); schedule(); }, Math.max(0, 1000 - (performance.now() - t0)));
    });
  }
  return node;
}
