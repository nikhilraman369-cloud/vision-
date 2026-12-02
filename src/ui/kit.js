// Tiny UI kit: escaping, icons, sheets, toasts, haptics.
import { Capacitor } from "@capacitor/core";
import { Haptics, ImpactStyle } from "@capacitor/haptics";

export const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);

const P = {
  home: '<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
  history: '<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l3 2"/>',
  people: '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 20c.8-3.6 3.4-5.5 6.5-5.5s5.7 1.9 6.5 5.5"/><circle cx="17" cy="9" r="2.6"/><path d="M16.5 14.6c2.6.2 4.4 1.9 5 5"/>',
  chart: '<path d="M4 20V10"/><path d="M10 20V4"/><path d="M16 20v-7"/><path d="M22 20H2"/>',
  mic: '<rect x="9" y="2.5" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0 0 14 0"/><path d="M12 18v3.5"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  gear: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
  x: '<path d="M18 6 6 18M6 6l12 12"/>',
  check: '<path d="M4 12.5 9 17.5 20 6.5"/>',
  trash: '<path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/>',
  edit: '<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
  cash: '<rect x="2.5" y="6" width="19" height="12" rx="2.5"/><circle cx="12" cy="12" r="2.8"/><path d="M6 9.5v.01M18 14.5v.01"/>',
  bank: '<path d="M3 9.5 12 4l9 5.5"/><path d="M5 10v7M9.5 10v7M14.5 10v7M19 10v7"/><path d="M3 20h18"/>',
  arrowIn: '<path d="M17 7 7 17"/><path d="M15 17H7V9"/>',
  arrowOut: '<path d="M7 17 17 7"/><path d="M9 7h8v8"/>',
  split: '<path d="M12 21V12"/><path d="M12 12 5 5M12 12l7-7"/><path d="M5 10V5h5M19 10V5h-5"/>',
  bell: '<path d="M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15z"/><path d="M10 21h4"/>',
  spark: '<path d="M12 3v4M12 17v4M3 12h4M17 12h4M6 6l2.5 2.5M15.5 15.5 18 18M6 18l2.5-2.5M15.5 8.5 18 6"/>',
  keyboard: '<rect x="2.5" y="6" width="19" height="12" rx="2"/><path d="M6 10h.01M10 10h.01M14 10h.01M18 10h.01M7 14h10"/>',
  target: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="5"/><circle cx="12" cy="12" r="1.5"/>',
  chevron: '<path d="m9 6 6 6-6 6"/>',
  back: '<path d="m15 6-6 6 6 6"/>',
  swap: '<path d="M7 4 3 8l4 4"/><path d="M3 8h14"/><path d="m17 20 4-4-4-4"/><path d="M21 16H7"/>',
  share: '<circle cx="18" cy="5" r="2.5"/><circle cx="6" cy="12" r="2.5"/><circle cx="18" cy="19" r="2.5"/><path d="m8.2 10.8 7.6-4.6M8.2 13.2l7.6 4.6"/>',
  calendar: '<rect x="3" y="5" width="18" height="16" rx="2.5"/><path d="M3 10h18M8 3v4M16 3v4"/>',
  copy: '<rect x="8" y="8" width="13" height="13" rx="2"/><path d="M16 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3"/>',
  key: '<circle cx="7.5" cy="15.5" r="4.5"/><path d="m10.7 12.3 9.8-9.8M17 6l3 3M14.5 8.5l2 2"/>',
  wand: '<path d="m15 4 5 5L9 20l-5-5z"/><path d="M12 7l5 5"/>',
  refresh: '<path d="M20 11a8 8 0 0 0-14.6-4.5L3 9"/><path d="M3 4v5h5"/><path d="M4 13a8 8 0 0 0 14.6 4.5L21 15"/><path d="M21 20v-5h-5"/>',
  backspace: '<path d="M21 5H9l-6 7 6 7h12a1 1 0 0 0 1-1V6a1 1 0 0 0-1-1z"/><path d="m17 9-6 6M11 9l6 6"/>',
  book: '<path d="M4 4.5A2.5 2.5 0 0 1 6.5 2H20v17H6.5A2.5 2.5 0 0 0 4 21.5z"/><path d="M4 21.5A2.5 2.5 0 0 1 6.5 19H20v3H6.5"/><path d="M9 7h7M9 11h5"/>',
  send: '<path d="M4 12 20 4l-6 16-3-7z"/>',
};

export const icon = (name, size = 22, extra = "") =>
  `<svg class="ic ${extra}" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${P[name] || ""}</svg>`;

export function haptic(kind = "light") {
  if (!Capacitor.isNativePlatform()) return;
  const style = kind === "heavy" ? ImpactStyle.Heavy : kind === "medium" ? ImpactStyle.Medium : ImpactStyle.Light;
  Haptics.impact({ style }).catch(() => {});
}

// ---------- toast ----------
let toastTimer;
export function toast(msg, kind = "") {
  let el = document.getElementById("toast");
  if (!el) {
    el = document.createElement("div");
    el.id = "toast";
    document.body.appendChild(el);
  }
  el.className = "toast show " + kind;
  el.innerHTML = esc(msg);
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (el.className = "toast " + kind), 2600);
}

// ---------- sheets ----------
const stack = [];
export const sheetsOpen = () => stack.length > 0;

export function openSheet({ html, onMount, onClose, full = false, cls = "" }) {
  const wrap = document.createElement("div");
  wrap.className = "sheet-wrap";
  wrap.innerHTML = `<div class="scrim"></div><section class="sheet ${full ? "full" : ""} ${cls}" role="dialog"><div class="grab"></div><div class="sheet-body">${html}</div></section>`;
  document.body.appendChild(wrap);
  const sheet = wrap.querySelector(".sheet");
  const body = wrap.querySelector(".sheet-body");
  const scrim = wrap.querySelector(".scrim");
  const api = {
    el: body,
    sheet,
    set(h) { body.innerHTML = h; },
    close() { close(); },
  };
  let closed = false;
  function close() {
    if (closed) return;
    closed = true;
    wrap.classList.remove("open");
    wrap.classList.add("closing");
    const i = stack.indexOf(api);
    if (i >= 0) stack.splice(i, 1);
    setTimeout(() => {
      wrap.remove();
      if (!stack.length) window.dispatchEvent(new Event("kh:sheets-closed"));
    }, 260);
    onClose?.();
  }
  scrim.addEventListener("click", close);

  // Drag to dismiss: follows the finger 1:1, closes on distance or a quick flick.
  let y0 = null, t0 = 0, dy = 0, lastY = 0, lastT = 0, v = 0, dragging = false;
  sheet.addEventListener("touchstart", (e) => {
    if (body.scrollTop > 2 && !e.target.closest(".grab")) return;
    y0 = lastY = e.touches[0].clientY;
    t0 = lastT = e.timeStamp;
    dy = 0; v = 0; dragging = false;
  }, { passive: true });
  sheet.addEventListener("touchmove", (e) => {
    if (y0 == null) return;
    const y = e.touches[0].clientY;
    dy = y - y0;
    if (!dragging) {
      if (dy < 6 || body.scrollTop > 2) { if (dy < -4) y0 = null; return; }
      dragging = true;
      sheet.style.transition = "none";
      scrim.style.transition = "none";
    }
    v = (y - lastY) / Math.max(1, e.timeStamp - lastT);
    lastY = y; lastT = e.timeStamp;
    const d = Math.max(0, dy);
    sheet.style.transform = `translate3d(0,${d}px,0)`;
    scrim.style.opacity = String(Math.max(0, 1 - d / 500));
  }, { passive: true });
  sheet.addEventListener("touchend", () => {
    if (y0 == null) return;
    y0 = null;
    if (!dragging) return;
    sheet.style.transition = "";
    scrim.style.transition = "";
    if (dy > 140 || v > 0.55) {
      sheet.style.transform = "";
      scrim.style.opacity = "";
      close();
    } else {
      sheet.style.transform = "";
      scrim.style.opacity = "";
    }
  });
  stack.push(api);
  requestAnimationFrame(() => wrap.classList.add("open"));
  onMount?.(api);
  return api;
}

// ---------- celebration burst (transform/opacity only: runs on the GPU, never blocks) ----------
const BURST = { income: ["#3dffa8", "#c6ff3d", "#3df5ff"], expense: ["#c6ff3d", "#3df5ff", "#8b5cff"], neutral: ["#3df5ff", "#8b5cff", "#ff5cc8"] };
export function celebrate(fromEl, kind = "expense", count = 14) {
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  const r = (fromEl && fromEl.getBoundingClientRect?.()) || { left: innerWidth / 2, top: innerHeight / 2, width: 0, height: 0 };
  const cx = r.left + r.width / 2, cy = r.top + r.height / 2;
  const colors = BURST[kind] || BURST.expense;
  const layer = document.createElement("div");
  layer.className = "burst";
  document.body.appendChild(layer);
  for (let i = 0; i < count; i++) {
    const d = document.createElement("i");
    const size = 5 + Math.random() * 6;
    d.style.cssText = `left:${cx}px;top:${cy}px;width:${size}px;height:${size}px;background:${colors[i % colors.length]};border-radius:${i % 3 ? "50%" : "2px"}`;
    layer.appendChild(d);
    const ang = (Math.PI * 2 * i) / count + Math.random() * 0.5;
    const dist = 50 + Math.random() * 70;
    d.animate(
      [
        { transform: "translate3d(-50%,-50%,0) scale(0.4)", opacity: 1 },
        { transform: `translate3d(calc(-50% + ${Math.cos(ang) * dist}px), calc(-50% + ${Math.sin(ang) * dist - 20}px),0) scale(1)`, opacity: 1, offset: 0.55 },
        { transform: `translate3d(calc(-50% + ${Math.cos(ang) * dist * 1.15}px), calc(-50% + ${Math.sin(ang) * dist + 30}px),0) scale(0.6) rotate(${Math.random() * 180}deg)`, opacity: 0 },
      ],
      { duration: 650 + Math.random() * 250, easing: "cubic-bezier(.2,.8,.3,1)", fill: "forwards" },
    );
  }
  setTimeout(() => layer.remove(), 1000);
}

export function closeTopSheet() {
  const top = stack[stack.length - 1];
  if (top) { top.close(); return true; }
  return false;
}

export function confirmSheet({ title, text, ok = "Delete", danger = true }) {
  return new Promise((resolve) => {
    let done = false;
    const s = openSheet({
      html: `<h3 class="sheet-title">${esc(title)}</h3><p class="muted">${esc(text)}</p>
        <div class="row gap mt"><button class="btn ghost grow" data-a="no">Cancel</button><button class="btn grow ${danger ? "danger" : "primary"}" data-a="yes">${esc(ok)}</button></div>`,
      onClose: () => !done && resolve(false),
    });
    s.el.addEventListener("click", (e) => {
      const a = e.target.closest("[data-a]")?.dataset.a;
      if (!a) return;
      done = true;
      resolve(a === "yes");
      s.close();
    });
  });
}

/** Animated number count-up */
export function countUp(el, to, fmt, ms = 700) {
  const from = Number(el.dataset.v || 0);
  el.dataset.v = to;
  if (from === to || matchMedia("(prefers-reduced-motion: reduce)").matches) { el.textContent = fmt(to); return; }
  const t0 = performance.now();
  const step = (t) => {
    const k = Math.min(1, (t - t0) / ms);
    const e = 1 - Math.pow(1 - k, 3);
    el.textContent = fmt(from + (to - from) * e);
    if (k < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}
