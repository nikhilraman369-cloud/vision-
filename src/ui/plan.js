// "The road to ₹5 lakh": where I am, what it takes, and what moves the date.
import { getState, todayStr, daysBetween, money, compact, subscribe, prettyDate } from "../store.js";
import { goal, milestones, analyse, project, road, upcoming, ruleLabel } from "../plan.js";
import { esc, icon, glyph, openSheet, haptic } from "./kit.js";
import { titleOf, signOf } from "./voice.js";
import { openEntry } from "./entry.js";
import { openGoal } from "./settings.js";
import { paceWords } from "./home.js";
import { commitDrafts } from "../resolve.js";

const dm = (d) => new Date(d + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" });

/** Real money so far (line) against the straight path to the target (dashes). */
function chart() {
  const r = road();
  const W = 340, H = 190, L = 34, R = 8, T = 14, B = 22;
  const span = Math.max(1, daysBetween(r.from, r.end));
  const top = Math.max(r.target, ...r.points.map((p) => p.v));
  const low = Math.min(0, ...r.points.map((p) => p.v));
  const x = (d) => L + (daysBetween(r.from, d) / span) * (W - L - R);
  const y = (v) => T + (1 - (v - low) / (top - low)) * (H - T - B);
  const raw = r.target / 4, mag = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 2.5, 5, 10].map((k) => k * mag).find((s) => s >= raw * 0.8) || raw;
  const ticks = [];
  for (let v = 0; v <= r.target * 1.001; v += step) ticks.push(v);
  const months = [];
  const c = new Date(r.from + "T12:00:00");
  c.setDate(1);
  for (let i = 0; i < 30; i++) {
    c.setMonth(c.getMonth() + 1);
    const d = todayStr(c);
    if (d >= r.end) break;
    months.push(d);
  }
  const every = Math.ceil(months.length / 6);
  const pts = r.points.map((p) => [x(p.d), y(p.v)]);
  const line = pts.map(([a, b], i) => `${i ? "L" : "M"}${a.toFixed(1)} ${b.toFixed(1)}`).join("");
  const [lx, ly] = pts[pts.length - 1];
  return {
    r, x, y, W, H,
    svg: `<svg class="road" viewBox="0 0 ${W} ${H}" role="img" aria-label="Your money by day, against the path to ${compact(r.target)}">
      ${ticks.map((v) => `<line x1="${L}" x2="${W - R}" y1="${y(v).toFixed(1)}" y2="${y(v).toFixed(1)}" class="grid"/><text x="${L - 6}" y="${(y(v) + 3.5).toFixed(1)}" text-anchor="end">${v ? compact(v) : "0"}</text>`).join("")}
      ${months.filter((_, i) => i % every === 0).map((d) => `<text x="${x(d).toFixed(1)}" y="${H - 6}" text-anchor="middle">${new Date(d + "T12:00:00").toLocaleDateString("en-IN", { month: "short" })}</text>`).join("")}
      <line x1="${x(r.startDate).toFixed(1)}" y1="${y(r.base).toFixed(1)}" x2="${x(r.end).toFixed(1)}" y2="${y(r.target).toFixed(1)}" class="path"/>
      ${pts.length > 1 ? `<path d="${line}L${lx.toFixed(1)} ${y(low).toFixed(1)}L${pts[0][0].toFixed(1)} ${y(low).toFixed(1)}Z" class="wash"/><path d="${line}" class="mine"/>` : ""}
      <circle cx="${lx.toFixed(1)}" cy="${ly.toFixed(1)}" r="4.5" class="dot"/>
      <g class="cross" hidden><line y1="${T}" y2="${H - B}"/><circle r="4.5"/></g></svg>`,
  };
}

/** New repeating item, starting from "every month". */
export function addRule() {
  openEntry({
    title: "New repeating item",
    draft: { type: "expense", amount: 0, mode: getState().settings.defaultMode, category: "bills", note: "", person: null, paidBy: null, split: null, date: todayStr(), repeat: { every: "month", day: Number(todayStr().slice(8)) } },
    onDone: (d) => d && commitDrafts([d]),
  });
}

export function openPlan() {
  let extra = 0;
  let cuts = analyse().habits.map(() => 0);
  let c = null;
  let unsub = null;
  const sheet = openSheet({ html: "", full: true, cls: "plan-sheet", onClose: () => unsub?.() });
  const $ = (q) => sheet.el.querySelector(q);

  /** The one sentence that matters, for the current slider positions. */
  function verdict(g, p) {
    const moved = extra || cuts.some(Boolean);
    if (g.status === "done") return { big: "You did it", small: `${money(g.have)} by ${dm(todayStr())}`, ok: true };
    if (p.rate <= 0 && !p.coming) return { big: compact(Math.max(0, p.byEnd)), small: moved ? `by ${dm(g.end)}. You'd still spend as much as you earn.` : `by ${dm(g.end)} at today's pace. Log your income so this gets real.`, ok: false };
    if (p.early !== null && p.early >= 0) return { big: dm(p.finish), small: p.early ? `${p.early} days before your birthday goal` : "Right on the day", ok: true };
    return { big: compact(p.byEnd), small: `by ${dm(g.end)}${moved ? " with these changes" : " at today's pace"}. ${compact(p.short)} short.`, ok: false };
  }

  function render() {
    const g = goal(), a = analyse();
    if (cuts.length !== a.habits.length) cuts = a.habits.map(() => 0);
    const p = project({ extraPerWeek: extra, cuts });
    const v = verdict(g, p), pace = paceWords(g);
    c = chart();
    const coming = upcoming(45).slice(0, 6);
    const best = a.sources.find((s) => s.count >= 2);
    const avg = best ? best.total / best.count : 0;
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close" aria-label="Back">${icon("back")}</button><h3 class="sheet-title m0">${esc(g.label)}</h3><button class="icon-btn" data-a="edit" aria-label="Change the goal">${icon("edit", 20)}</button></div>

      <section class="card plan-top">
        <div class="row between"><span class="label">${g.kind === "earn" ? "Earned so far" : "You have"}</span><span class="pill ${pace.cls}">${esc(pace.text)}</span></div>
        <div class="hero-num">${money(g.have)}</div>
        <div class="tip" id="tip"><span>${g.daysLeft} days left</span><b>${money(Math.round(g.remaining))} to go</b></div>
        <div id="roadBox">${c.svg}</div>
        <p class="tiny muted road-key"><i class="k-line"></i> your money <i class="k-dash"></i> path to ${compact(g.target)}</p>
      </section>

      ${g.status === "done" ? "" : `<div class="need3"><div><b>${compact(Math.ceil(g.perDay))}</b><small>a day</small></div><div><b>${compact(Math.ceil(g.perWeek))}</b><small>a week</small></div><div><b>${compact(Math.ceil(g.perMonth))}</b><small>a month</small></div></div>
      ${avg >= 300 ? `<p class="plan-line">Your usual ${esc(best.label.toLowerCase())} payment is ${money(Math.round(avg))}. The goal is about <b>${Math.ceil(g.perMonth / avg)} of those a month</b>, on top of what you spend.</p>` : ""}`}

      <section class="card sim ${v.ok ? "ok" : "late"}">
        <span class="label">Where you're heading</span>
        <div class="sim-date" id="simBig">${esc(v.big)}</div>
        <p class="small muted" id="simSmall">${esc(v.small)}</p>
        <div class="sim-row"><div class="row between"><span>Earn more each week</span><b id="exVal">${money(extra)}</b></div><input type="range" min="0" max="25000" step="500" value="${extra}" data-extra aria-label="Extra income per week"/></div>
        ${a.habits.map((h, i) => `<div class="sim-row"><div class="row between"><span class="ellipsis">${esc(h.label)} <small class="muted">${money(Math.round(h.perMonth))} a month</small></span><b data-cv="${i}">${cuts[i] ? "−" + cuts[i] * 100 + "%" : "Same"}</b></div><input type="range" min="0" max="100" step="25" value="${cuts[i] * 100}" data-cut="${i}" aria-label="Cut ${esc(h.label)}"/></div>`).join("")}
        ${a.habits.length ? `<p class="hint">From your last ${a.windowDays} days.</p>` : `<p class="hint">Your biggest habits show up here once you've logged a few days.</p>`}
      </section>

      ${g.kind === "earn" || g.status === "done" ? "" : `<div class="sec-h"><h2>Steps on the way</h2></div><div class="list">${milestones().map((m) => `<div class="line step ${m.done ? "done" : ""}"><span>${icon(m.value === g.target ? "flag" : m.done ? "check" : "target", 18)} <b>${money(m.value)}</b></span><small class="muted">${m.done ? "Reached" : m.value === g.target ? dm(g.end) : "by " + dm(m.by)}</small></div>`).join("")}</div>`}

      <div class="row between sec-h"><h2>Coming up</h2><button class="link" data-a="addrule">${icon("plus", 14)} Add</button></div>
      ${coming.length ? `<div class="list">${coming.map((u) => `<button class="txn" data-rule="${u.rule.id}">${glyph(u.rule.draft)}<span class="grow min0"><span class="t1">${esc(titleOf(u.rule.draft))}</span><span class="t2">${esc(prettyDate(u.date))}${u.once ? "" : " · " + esc(ruleLabel(u.rule).toLowerCase())}</span></span><b class="amt">${signOf(u.rule.draft)}${money(u.rule.draft.amount)}</b></button>`).join("")}</div>`
        : `<p class="muted small empty-line">Rent, wifi, salary, a client who owes you. Say “every month rent 9000 on 5th” or “expecting 15000 from Rohan on 10 January”.</p>`}`);
    bindRoad();
  }

  // drag across the chart to read any day
  function bindRoad() {
    const svg = $(".road"), tip = $("#tip"), cross = svg.querySelector(".cross");
    const rest = tip.innerHTML;
    const move = (cx) => {
      const b = svg.getBoundingClientRect();
      const px = ((cx - b.left) / b.width) * c.W;
      let near = c.r.points[0];
      for (const p of c.r.points) if (Math.abs(c.x(p.d) - px) < Math.abs(c.x(near.d) - px)) near = p;
      cross.removeAttribute("hidden");
      cross.querySelector("line").setAttribute("transform", `translate(${c.x(near.d)} 0)`);
      cross.querySelector("circle").setAttribute("transform", `translate(${c.x(near.d)} ${c.y(near.v)})`);
      tip.innerHTML = `<span>${dm(near.d)}</span><b>${money(Math.round(near.v))}</b>`;
    };
    const end = () => { cross.setAttribute("hidden", ""); tip.innerHTML = rest; };
    svg.addEventListener("pointerdown", (e) => { svg.setPointerCapture?.(e.pointerId); move(e.clientX); });
    svg.addEventListener("pointermove", (e) => (e.pressure > 0 || e.pointerType === "mouse") && move(e.clientX));
    svg.addEventListener("pointerup", end);
    svg.addEventListener("pointercancel", end);
    svg.addEventListener("pointerleave", end);
  }

  let queued = false;
  sheet.el.addEventListener("input", (e) => {
    const t = e.target;
    if (t.dataset.extra !== undefined) extra = Number(t.value);
    else if (t.dataset.cut !== undefined) cuts[Number(t.dataset.cut)] = Number(t.value) / 100;
    else return;
    if (queued) return;
    queued = true;
    // only a few words change while dragging, so it stays smooth
    requestAnimationFrame(() => {
      queued = false;
      const g = goal(), v = verdict(g, project({ extraPerWeek: extra, cuts }));
      $("#simBig").textContent = v.big;
      $("#simSmall").textContent = v.small;
      $(".sim").className = "card sim " + (v.ok ? "ok" : "late");
      $("#exVal").textContent = money(extra);
      cuts.forEach((x, i) => { const el = $(`[data-cv="${i}"]`); if (el) el.textContent = x ? "−" + x * 100 + "%" : "Same"; });
    });
  });
  sheet.el.addEventListener("change", () => haptic());
  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("[data-a],[data-rule]");
    if (!b) return;
    if (b.dataset.rule) return openEntry({ rule: getState().recurring.find((r) => r.id === b.dataset.rule) });
    if (b.dataset.a === "close") return sheet.close();
    if (b.dataset.a === "edit") return openGoal();
    if (b.dataset.a === "addrule") return addRule();
  });
  render();
  unsub = subscribe(render);
  return sheet;
}
