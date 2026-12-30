// Tiny UI kit: escaping, icons, sheets, toasts, haptics.
import { Capacitor } from "@capacitor/core";
import { Haptics, ImpactStyle } from "@capacitor/haptics";
import { ICONS } from "./icons.js";
import { catInfo } from "../store.js";

export const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);

export const icon = (name, size = 22, extra = "") =>
  `<svg class="ic ${extra}" width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONS[name] || ""}</svg>`;

export function haptic(kind = "light") {
  if (!Capacitor.isNativePlatform()) return;
  const style = kind === "heavy" ? ImpactStyle.Heavy : kind === "medium" ? ImpactStyle.Medium : ImpactStyle.Light;
  Haptics.impact({ style }).catch(() => {});
}

const TYPE_ICON = { lent: "arrowOut", paid_back: "arrowOut", borrowed: "arrowIn", got_back: "arrowIn", transfer: "swap", adjust: "scale", set_balance: "scale", due: "edit" };
/** The round-cornered icon that stands for an entry, everywhere in the app. */
export function glyph(t, size = 20) {
  if (TYPE_ICON[t.type]) return `<span class="emo t-${t.type}">${icon(TYPE_ICON[t.type], size)}</span>`;
  const c = catInfo(t.category);
  return `<span class="emo" style="--c:${c.color}">${icon(c.icon, size)}</span>`;
}

// ---------- toast ----------
let toastTimer;
/** Take away an "Undo" that no longer applies. */
export function dropUndo() {
  const el = document.getElementById("toast");
  if (el?.classList.contains("has-action")) el.classList.remove("show");
}

/** Clear the way for something new on screen. */
export const hideToast = () => document.getElementById("toast")?.classList.remove("show");

/** toast("Saved", "ok", { label: "Undo", run: fn }) */
export function toast(msg, kind = "", action = null) {
  let el = document.getElementById("toast");
  if (!el) {
    el = document.createElement("div");
    el.id = "toast";
    el.setAttribute("role", "status");
    document.body.appendChild(el);
  }
  const base = "toast " + kind + (action ? " has-action" : "");
  el.className = base + " show";
  el.innerHTML = `<span>${esc(msg)}</span>${action ? `<button>${icon("undo", 16)} ${esc(action.label)}</button>` : ""}`;
  const hide = () => (el.className = base);
  if (action) el.querySelector("button").onclick = () => { hide(); action.run(); };
  clearTimeout(toastTimer);
  toastTimer = setTimeout(hide, action ? 6000 : 2600);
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

export function closeAllSheets() {
  [...stack].reverse().forEach((x) => x.close());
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

/** One-line question. Resolves with the text, or null when dismissed. */
export function askSheet({ title, text = "", value = "", placeholder = "", mode = "text", ok = "Save" }) {
  return new Promise((resolve) => {
    let result = null;
    const s = openSheet({
      html: `<h3 class="sheet-title">${esc(title)}</h3>${text ? `<p class="muted small">${esc(text)}</p>` : ""}
        <input class="field mt-s" id="askIn" value="${esc(value)}" placeholder="${esc(placeholder)}" inputmode="${mode}" autocomplete="off" autocapitalize="${mode === "text" ? "sentences" : "none"}"/>
        <button class="btn primary big mt" data-a="ok">${icon("check", 18)} ${esc(ok)}</button>`,
      onClose: () => resolve(result),
    });
    const input = s.el.querySelector("#askIn");
    const go = () => { result = input.value.trim(); s.close(); };
    setTimeout(() => { input.focus(); input.select(); }, 260);
    input.addEventListener("keydown", (e) => e.key === "Enter" && go());
    s.el.querySelector("[data-a=ok]").addEventListener("click", go);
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
