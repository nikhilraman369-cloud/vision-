import { getState, totals, todayStr, addDays, byDay, txnsOn, spentOn, money, compact, describe, subline, displayAmount, updateWithUndo, undo, uid } from "../store.js";
import { goal, dueItems, advance, usuals, isClosed, streak, ruleLabel } from "../plan.js";
import { draftToTxn, announceSaved } from "../resolve.js";
import { esc, icon, glyph, countUp, haptic, toast } from "./kit.js";
import { openEntry } from "./entry.js";
import { titleOf, signOf } from "./voice.js";

/** ids saved moments ago: their rows play a one-time "just added" animation */
export const fresh = new Set();
export function markFresh(ids) {
  ids.forEach((id) => fresh.add(id));
  setTimeout(() => ids.forEach((id) => fresh.delete(id)), 1500);
}

export function txnRow(t) {
  const amt = displayAmount(t);
  const cls = t.type === "transfer" || t.type === "due" ? "neutral" : amt >= 0 ? "pos" : "neg";
  const shown = t.type === "transfer" ? money(t.amount) : t.type === "due" ? (t.dir === "less" ? "−" : "+") + money(t.amount) : money(amt, { sign: true });
  return `<button class="txn${fresh.has(t.id) ? " fresh" : ""}" data-txn="${t.id}">${glyph(t)}<span class="grow min0"><span class="t1">${esc(describe(t))}</span><span class="t2">${esc(subline(t))}</span></span><b class="amt ${cls}">${shown}</b></button>`;
}

function greet() {
  const h = new Date().getHours();
  return h < 5 ? "Late night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
}

/** "₹2,400 behind" / "On pace" in plain words. */
export function paceWords(g) {
  if (g.status === "done") return { text: "Target reached", cls: "ok" };
  if (g.status === "over") return { text: "Deadline passed", cls: "warn" };
  if (g.status === "new") return { text: "Just started", cls: "" };
  return g.gap >= 0 ? { text: `${compact(g.gap)} ahead`, cls: "ok" } : { text: `${compact(-g.gap)} behind`, cls: "warn" };
}

export function renderHome(root) {
  const s = getState();
  const T = totals();
  const g = goal();
  const today = todayStr();
  const list = txnsOn(today);
  const week = Array.from({ length: 7 }, (_, i) => addDays(today, i - 6));
  const spent = week.map(spentOn);
  const max = Math.max(1, ...spent);
  const month = today.slice(0, 7);
  const days = byDay();
  const monthSpent = Object.keys(days).filter((d) => d.startsWith(month)).reduce((a, d) => a + days[d].spent, 0);
  const pace = paceWords(g);
  const birthday = g.end.slice(5) === "08-03";
  const due = dueItems();
  const again = usuals(new Date(), 8).filter((u) => !(u.doneToday && u.days < 6)).slice(0, 6);
  const evening = new Date().getHours() >= 18;
  const n = streak();
  const weekPct = g.weekNeed > 0 ? Math.max(0, Math.min(1, g.weekDone / g.weekNeed)) : 1;

  root.innerHTML = `
    <header class="top"><div><p class="greet">${esc(greet() + (s.settings.name ? ", " + s.settings.name : ""))}</p><h1 class="brand">Kharcha</h1></div>
      <div class="row gap"><button class="icon-btn" data-act="dictionary" aria-label="Command dictionary">${icon("book")}</button><button class="icon-btn" data-nav="settings" aria-label="Settings">${icon("gear")}</button></div></header>

    <button class="hero card" data-act="plan">
      <span class="row between"><span class="label">${g.kind === "earn" ? "Earned so far" : "You have"}</span><span class="pill ${pace.cls}">${esc(pace.text)}</span></span>
      <span class="hero-num" id="heroNum">${money(g.have)}</span>
      <span class="goal-track"><i style="transform:scaleX(${Math.max(g.pct, g.have > 0 ? 0.012 : 0).toFixed(4)})"></i>${g.status !== "done" && g.expected > 0 ? `<u style="left:${(Math.min(1, g.expected / g.target) * 100).toFixed(2)}%"></u>` : ""}</span>
      <span class="row between goal-ends"><span>${(g.pct * 100).toFixed(g.pct < 0.1 ? 1 : 0)}% of ${money(g.target)}</span><span>${g.daysLeft === 0 ? (birthday ? "Happy birthday" : "Today") : `${g.daysLeft} days to ${birthday ? "your birthday" : new Date(g.end + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" })}`}</span></span>
      ${g.status === "done" ? "" : `<span class="week-mission"><span class="grow"><b>${money(Math.round(g.weekDone), { sign: true })}</b> this week, of ${money(Math.round(g.weekNeed))}<span class="thin"><i style="transform:scaleX(${weekPct.toFixed(3)})"></i></span></span><span class="day-need"><b>${money(Math.ceil(g.perDay))}</b><small>a day</small></span></span>`}
    </button>

    <section class="tiles">
      <button class="tile" data-act="balances"><span class="tile-h c-lime">${icon("cash", 16)} Cash</span><b>${money(T.cash)}</b></button>
      <button class="tile" data-act="balances"><span class="tile-h c-cyan">${icon("bank", 16)} Online</span><b>${money(T.online)}</b></button>
      <button class="tile" data-nav="people"><span class="tile-h c-mint">${icon("arrowIn", 16)} To receive</span><b>${money(T.receivable)}</b></button>
      <button class="tile" data-nav="people"><span class="tile-h c-rose">${icon("arrowOut", 16)} To pay</span><b>${money(T.payable)}</b></button>
    </section>

    ${due.map((r) => `<section class="ask-card" data-rule="${r.id}">${glyph(r.draft)}<div class="grow min0"><div class="t1">${esc(titleOf(r.draft))} · ${money(r.draft.amount)}</div><div class="t2">${r.next < today ? "Was due " + new Date(r.next + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" }) : "Due today"}${r.every === "once" ? "" : " · " + ruleLabel(r).toLowerCase()}</div></div>
      <button class="btn ghost sm-btn" data-rule-skip="${r.id}">Skip</button><button class="btn primary sm-btn" data-rule-done="${r.id}">${["income", "got_back"].includes(r.draft.type) ? "Received" : "Paid"}</button></section>`).join("")}

    ${evening && !isClosed(today) && s.txns.length ? `<button class="card nudge" data-act="close">${icon("moon", 22)}<span class="grow"><b>Close the day</b><small>${n ? `${n} day${n === 1 ? "" : "s"} in a row. Keep it going.` : "One minute: what's missing, does your cash match."}</small></span>${icon("chevron", 18)}</button>` : ""}

    ${again.length ? `<div class="again"><span class="again-h">One tap</span><div class="chips scroll">${again.map((u, i) => `<button class="chip again-chip ${u.doneToday ? "done" : ""}" data-again="${i}">${icon(u.doneToday ? "check" : "plus", 14)} ${esc(u.note)} <b>${money(u.amount)}</b></button>`).join("")}</div></div>` : ""}

    <section class="card spent">
      <div class="row between"><div><span class="label">Spent today</span><div class="today-num">${money(spentOn(today))}</div><p class="small muted">${money(monthSpent)} this month</p></div>
        <div class="week" aria-hidden="true">${week.map((d, i) => `<button class="wk ${d === today ? "now" : ""}" data-goto="${d}" tabindex="-1"><i style="height:${spent[i] ? Math.max(6, (spent[i] / max) * 50) : 3}px"></i><span>${"SMTWTFS"[new Date(d + "T12:00:00").getDay()]}</span></button>`).join("")}</div></div>
    </section>

    <section>
      <div class="row between sec-h"><h2>Today</h2><button class="link" data-nav="history">All days ${icon("chevron", 14)}</button></div>
      ${list.length ? `<div class="list">${list.map(txnRow).join("")}</div>`
        : `<button class="card nudge" data-act="voice">${icon("mic", 22)}<span class="grow"><b>Nothing logged yet</b><small>Tap and say everything you spent, in one go.</small></span></button>`}
      <div class="quick-add">
        <button class="qa" data-act="typeit"><span>${icon("keyboard", 20)}</span>Type</button>
        <button class="qa" data-add="expense"><span>${icon("minus", 20)}</span>Spent</button>
        <button class="qa" data-add="income"><span>${icon("plus", 20)}</span>Earned</button>
        <button class="qa" data-add="lent"><span>${icon("people", 20)}</span>Gave</button>
        <button class="qa" data-act="picture"><span>${icon("scan", 20)}</span>Picture</button>
      </div>
    </section>`;

  root._again = again;
  const num = root.querySelector("#heroNum");
  num.dataset.v = root._last ?? g.have;
  countUp(num, g.have, (v) => money(Math.round(v)), 600);
  root._last = g.have;
}

const undoAction = () => ({ label: "Undo", run: () => undo() && toast("Undone", "ok") });

/** Log one of my usual things exactly like last time. */
export function logUsual(u, date = todayStr()) {
  const id = uid();
  updateWithUndo((s) => {
    const old = u.shares?.reduce((a, x) => a + x.amount, 0) || 0;
    const shares = old ? u.shares.map((x) => ({ ...x, amount: Math.round((x.amount / old) * u.amount * 100) / 100 })) : undefined;
    s.txns.push({ id, created: Date.now(), type: "expense", amount: u.amount, mode: u.mode, category: u.category, note: u.note, date, paidBy: "me", ...(shares ? { shares } : {}) });
  });
  haptic("medium");
  announceSaved([id]);
  toast(`${u.note} ${money(u.amount)}, ${u.mode === "cash" ? "cash" : "online"}`, "ok", undoAction());
  return id;
}

/** Mark a due item as done (logs it) or skip it, then move it to its next date. */
export function settleRule(id, done) {
  const r = getState().recurring.find((x) => x.id === id);
  if (!r) return;
  const tid = uid();
  let saved = false;
  updateWithUndo((s) => {
    if (done) {
      const t = draftToTxn({ ...r.draft, repeat: undefined, date: r.next <= todayStr() ? r.next : todayStr() });
      if (t) { s.txns.push({ id: tid, created: Date.now(), ...t }); saved = true; }
    }
    const next = advance(r);
    s.recurring = next ? s.recurring.map((x) => (x.id === id ? next : x)) : s.recurring.filter((x) => x.id !== id);
  });
  haptic("medium");
  if (saved) announceSaved([tid]);
  toast(done ? `${titleOf(r.draft)} ${signOf(r.draft)}${money(r.draft.amount)}` : "Skipped this time", done ? "ok" : "", undoAction());
}

export function homeClick(e, root, go) {
  const b = e.target.closest("[data-again],[data-rule-done],[data-rule-skip],[data-rule],[data-goto]");
  if (!b) return false;
  const d = b.dataset;
  if (d.again !== undefined) { logUsual(root._again[Number(d.again)]); return true; }
  if (d.ruleDone) { settleRule(d.ruleDone, true); return true; }
  if (d.ruleSkip) { settleRule(d.ruleSkip, false); return true; }
  if (d.rule) {
    // open it to change the amount before logging (this month's bill was different)
    const r = getState().recurring.find((x) => x.id === d.rule);
    if (r) openEntry({ draft: { ...r.draft, date: r.next <= todayStr() ? r.next : todayStr() }, onDone: (nd) => {
      if (!nd) return;
      const id = uid();
      updateWithUndo((s) => {
        const t = draftToTxn({ ...nd, repeat: undefined });
        if (t) s.txns.push({ id, created: Date.now(), ...t });
        const next = advance(r);
        s.recurring = next ? s.recurring.map((x) => (x.id === r.id ? next : x)) : s.recurring.filter((x) => x.id !== r.id);
      });
      announceSaved([id]);
      toast(`Saved ${money(nd.amount)}`, "ok", undoAction());
    } });
    return true;
  }
  if (d.goto) { go(d.goto); return true; }
  return false;
}
