import { getState, sortedTxns, todayStr, prettyDate, money, myShare, describe, subline, catInfo, personById, displayAmount } from "../store.js";
import { esc, icon } from "./kit.js";
import { txnRow } from "./home.js";

const FILTERS = [
  { id: "all", label: "All" },
  { id: "expense", label: "Spent" },
  { id: "income", label: "Earned" },
  { id: "people", label: "Lend & owe" },
  { id: "split", label: "Splits" },
  { id: "cash", label: "Cash" },
  { id: "online", label: "Online" },
];

export const historyState = { filter: "all", q: "", month: todayStr().slice(0, 7), day: null };

function matches(t, f, q) {
  if (f === "expense" && t.type !== "expense") return false;
  if (f === "income" && t.type !== "income") return false;
  if (f === "people" && !["lent", "borrowed", "got_back", "paid_back"].includes(t.type) && !(t.paidBy && t.paidBy !== "me")) return false;
  if (f === "split" && !(t.shares && t.shares.length > 1)) return false;
  if ((f === "cash" || f === "online") && t.mode !== f) return false;
  if (q) {
    const hay = [describe(t), subline(t), t.note, catInfo(t.category).label, personById(t.personId)?.name, personById(t.paidBy)?.name, String(t.amount)].join(" ").toLowerCase();
    if (!q.toLowerCase().split(/\s+/).every((w) => hay.includes(w))) return false;
  }
  return true;
}

function monthLabel(m) {
  return new Date(m + "-15T12:00:00").toLocaleDateString("en-IN", { month: "long", year: "numeric" });
}
function shiftMonth(m, n) {
  const d = new Date(m + "-15T12:00:00");
  d.setMonth(d.getMonth() + n);
  return todayStr(d).slice(0, 7);
}

export function renderHistory(root) {
  const s = getState();
  const H = historyState;
  const today = todayStr();
  const monthTx = s.txns.filter((t) => t.date.startsWith(H.month));
  // calendar heat map
  const first = new Date(H.month + "-01T12:00:00");
  const daysIn = new Date(first.getFullYear(), first.getMonth() + 1, 0).getDate();
  const offset = (first.getDay() + 6) % 7; // Monday first
  const byDay = {};
  for (const t of monthTx) if (t.type === "expense") byDay[t.date] = (byDay[t.date] || 0) + myShare(t);
  const max = Math.max(1, ...Object.values(byDay));
  let cal = `<div class="cal-h">${["M", "T", "W", "T", "F", "S", "S"].map((d) => `<span>${d}</span>`).join("")}</div><div class="cal">`;
  for (let i = 0; i < offset; i++) cal += `<span></span>`;
  for (let d = 1; d <= daysIn; d++) {
    const ds = `${H.month}-${String(d).padStart(2, "0")}`;
    const v = byDay[ds] || 0;
    const has = monthTx.some((t) => t.date === ds);
    const future = ds > today;
    cal += `<button class="day ${H.day === ds ? "sel" : ""} ${ds === today ? "today" : ""} ${future ? "future" : ""}" data-day="${ds}" ${future ? "disabled" : ""} style="--h:${v ? 0.18 + 0.82 * (v / max) : 0}">${d}${has ? "<i></i>" : ""}</button>`;
  }
  cal += `</div>`;

  let list = sortedTxns().filter((t) => matches(t, H.filter, H.q));
  if (H.day) list = list.filter((t) => t.date === H.day);
  else if (!H.q) list = list.filter((t) => t.date.startsWith(H.month));

  const groups = [];
  for (const t of list) {
    const g = groups[groups.length - 1];
    if (g && g.date === t.date) g.items.push(t);
    else groups.push({ date: t.date, items: [t] });
  }
  const spent = list.filter((t) => t.type === "expense").reduce((a, t) => a + myShare(t), 0);
  const earned = list.filter((t) => t.type === "income").reduce((a, t) => a + t.amount, 0);

  root.innerHTML = `
    <header class="top"><h1 class="title">History</h1><button class="icon-btn" data-act="exportCsv" aria-label="Export CSV">${icon("share")}</button></header>
    <label class="search">${icon("search", 18)}<input id="hq" placeholder="Search notes, people, amounts…" value="${esc(H.q)}" autocomplete="off"/>${H.q ? `<button data-hact="clearq">${icon("x", 16)}</button>` : ""}</label>
    <div class="chips scroll">${FILTERS.map((f) => `<button class="chip ${H.filter === f.id ? "on" : ""}" data-filter="${f.id}">${f.label}</button>`).join("")}</div>

    <section class="card cal-card">
      <div class="row between"><button class="icon-btn sm" data-month="-1">${icon("back", 18)}</button><b>${monthLabel(H.month)}</b><button class="icon-btn sm" data-month="1" ${H.month >= today.slice(0, 7) ? "disabled" : ""}>${icon("chevron", 18)}</button></div>
      ${cal}
    </section>

    <div class="sum-row">
      <div><span class="label">${H.day ? prettyDate(H.day) : H.q ? "Results" : "This month"}</span><b class="neg">${money(spent)}</b><small>spent</small></div>
      <div><span class="label">&nbsp;</span><b class="pos">${money(earned)}</b><small>earned</small></div>
      ${H.day ? `<button class="chip on" data-hact="clearday">${esc(prettyDate(H.day))} ${icon("x", 14)}</button>` : ""}
    </div>

    ${groups.length ? groups.map((g) => {
      const daySpent = g.items.filter((t) => t.type === "expense").reduce((a, t) => a + myShare(t), 0);
      return `<div class="day-group"><div class="day-h"><span>${prettyDate(g.date)}</span><span>${daySpent ? "−" + money(daySpent) : ""}</span></div><div class="list">${g.items.map(txnRow).join("")}</div></div>`;
    }).join("") : `<div class="empty">${icon("history", 40)}<p class="muted">No entries here.</p></div>`}
  `;
  const q = root.querySelector("#hq");
  q.addEventListener("input", () => {
    H.q = q.value;
    clearTimeout(q._t);
    q._t = setTimeout(() => { const pos = q.selectionStart; renderHistory(root); const nq = root.querySelector("#hq"); nq.focus(); nq.setSelectionRange(pos, pos); }, 220);
  });
}

/** Open the calendar on one day. */
export function showDay(date) {
  Object.assign(historyState, { filter: "all", q: "", month: date.slice(0, 7), day: date });
}

export function historyClick(e, root) {
  const b = e.target.closest("button");
  if (!b) return false;
  const H = historyState;
  if (b.dataset.filter) { H.filter = b.dataset.filter; renderHistory(root); return true; }
  if (b.dataset.day) { H.day = H.day === b.dataset.day ? null : b.dataset.day; renderHistory(root); return true; }
  if (b.dataset.month) { H.month = shiftMonth(H.month, Number(b.dataset.month)); H.day = null; renderHistory(root); return true; }
  if (b.dataset.hact === "clearday") { H.day = null; renderHistory(root); return true; }
  if (b.dataset.hact === "clearq") { H.q = ""; renderHistory(root); return true; }
  return false;
}

export function toCsv() {
  const rows = [["Date", "Type", "Amount", "My share", "Mode", "Category", "Note", "Person", "Paid by", "Split"]];
  for (const t of sortedTxns()) {
    rows.push([t.date, t.type, t.amount, t.type === "expense" ? myShare(t) : "", t.mode, catInfo(t.category).label, t.note || "", personById(t.personId)?.name || "", t.paidBy && t.paidBy !== "me" ? personById(t.paidBy)?.name || "" : "me", (t.shares || []).map((x) => (x.personId === "me" ? "me" : personById(x.personId)?.name) + ":" + x.amount).join(" ")]);
  }
  return rows.map((r) => r.map((c) => `"${String(c).replace(/"/g, '""')}"`).join(",")).join("\n");
}

export { displayAmount };
