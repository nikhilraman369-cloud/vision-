import { getState, totals, goalProgress, sortedTxns, todayStr, addDays, spentOn, money, compact, describe, subline, displayAmount, catInfo, TYPES, myShare } from "../store.js";
import { esc, icon, countUp } from "./kit.js";

/** ids saved moments ago: their rows play a one-time "just added" animation */
export const fresh = new Set();
export function markFresh(ids) {
  ids.forEach((id) => fresh.add(id));
  setTimeout(() => ids.forEach((id) => fresh.delete(id)), 1500);
}

export function txnRow(t) {
  const amt = displayAmount(t);
  const cat = catInfo(t.category);
  const isCat = t.type === "expense" || t.type === "income";
  const ic = isCat
    ? `<span class="emo" style="--c:${cat.color}">${cat.icon}</span>`
    : `<span class="emo t-${t.type}">${icon(t.type === "transfer" ? "swap" : t.type === "adjust" ? "wand" : t.type === "due" ? "edit" : ["lent", "paid_back"].includes(t.type) ? "arrowOut" : "arrowIn", 18)}</span>`;
  const cls = t.type === "transfer" || t.type === "due" ? "neutral" : amt >= 0 ? "pos" : "neg";
  const shown = t.type === "transfer" ? money(t.amount) : t.type === "due" ? (t.dir === "less" ? "−" : "+") + money(t.amount) : money(amt, { sign: true });
  return `<button class="txn${fresh.has(t.id) ? " fresh" : ""}" data-txn="${t.id}">${ic}<div class="grow min0"><div class="t1">${esc(describe(t))}</div><div class="t2">${esc(subline(t))}</div></div><div class="amt ${cls}">${shown}</div></button>`;
}

function greet() {
  const h = new Date().getHours();
  return h < 5 ? "Late night" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
}

export function renderHome(root) {
  const s = getState();
  const T = totals();
  const g = goalProgress();
  const today = todayStr();
  const todays = sortedTxns(s.txns.filter((t) => t.date === today));
  const spentToday = spentOn(today);
  const week = Array.from({ length: 7 }, (_, i) => addDays(today, i - 6));
  const weekVals = week.map(spentOn);
  const maxW = Math.max(1, ...weekVals);
  const month = today.slice(0, 7);
  const monthSpent = s.txns.filter((t) => t.type === "expense" && t.date.startsWith(month)).reduce((a, t) => a + myShare(t), 0);
  const cashPct = T.cash + T.online > 0 ? Math.max(0, T.cash) / (Math.max(0, T.cash) + Math.max(0, T.online)) : 0.5;
  const R = 46, C = 2 * Math.PI * R;
  const loggedToday = todays.length > 0;

  root.innerHTML = `
    <header class="top">
      <div><p class="muted small">${greet()}${s.settings.name ? ", " + esc(s.settings.name) : ""}</p><h1 class="brand">Kharcha<span>.</span></h1></div>
      <div class="row gap"><button class="icon-btn" data-act="dictionary" aria-label="Dictionary">${icon("book")}</button><button class="icon-btn" data-nav="settings" aria-label="Settings">${icon("gear")}</button></div>
    </header>

    <section class="hero card glow" data-act="balances">
      <div class="row between"><span class="label">Net worth</span><span class="pill subtle">${icon("edit", 13)} Update</span></div>
      <div class="hero-num" id="heroNum">${money(T.net)}</div>
      <div class="split-bar"><i style="width:${(cashPct * 100).toFixed(1)}%"></i></div>
      <div class="row between small muted"><span>${icon("cash", 14)} Cash ${compact(T.cash)}</span><span>Online ${compact(T.online)} ${icon("bank", 14)}</span></div>
    </section>

    <section class="tiles">
      <button class="tile" data-act="balances"><span class="tile-ic lime">${icon("cash", 18)}</span><span class="label">Cash in hand</span><b>${money(T.cash)}</b></button>
      <button class="tile" data-act="balances"><span class="tile-ic cyan">${icon("bank", 18)}</span><span class="label">Online / Bank</span><b>${money(T.online)}</b></button>
      <button class="tile" data-nav="people"><span class="tile-ic mint">${icon("arrowIn", 18)}</span><span class="label">To receive</span><b class="pos">${money(T.receivable)}</b></button>
      <button class="tile" data-nav="people"><span class="tile-ic rose">${icon("arrowOut", 18)}</span><span class="label">To pay</span><b class="neg">${money(T.payable)}</b></button>
    </section>

    <section class="card goal" data-act="simulate">
      <svg class="ring" viewBox="0 0 110 110" width="104" height="104">
        <defs><linearGradient id="gg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#c6ff3d"/><stop offset="1" stop-color="#3df5ff"/></linearGradient></defs>
        <circle cx="55" cy="55" r="${R}" class="ring-bg"/>
        <circle cx="55" cy="55" r="${R}" class="ring-fg" stroke="url(#gg)" stroke-dasharray="${C}" stroke-dashoffset="${C * (1 - g.pct)}"/>
        <text x="55" y="60" text-anchor="middle" class="ring-txt">${Math.floor(g.pct * 100)}%</text>
      </svg>
      <div class="grow">
        <div class="row between"><span class="label">${icon("target", 14)} ${esc(g.label)}</span><span class="pill ${g.onTrack ? "ok" : "warn"}">${g.pct >= 1 ? "Done 🎉" : g.onTrack ? "On track" : "Behind"}</span></div>
        <div class="goal-num">${compact(g.earned)} <small>/ ${compact(g.target)}</small></div>
        <p class="small muted">${g.pct >= 1 ? "Target smashed. Set a bigger one?" : `${money(Math.ceil(g.perDay))}/day needed · ${g.daysLeft} days left`}</p>
        <div class="goal-actions"><span class="link">${icon("spark", 13)} Future you</span><button class="link muted-link" data-act="goal">${icon("edit", 12)} Edit</button></div>
      </div>
    </section>

    <section class="card">
      <div class="row between"><div><span class="label">Spent today</span><div class="today-num">${money(spentToday)}</div></div>
        <div class="week">${week.map((d, i) => `<div class="wk ${d === today ? "now" : ""}" title="${d}"><i style="height:${Math.max(4, (weekVals[i] / maxW) * 46)}px"></i><span>${"SMTWTFS"[new Date(d + "T12:00:00").getDay()]}</span></div>`).join("")}</div>
      </div>
      <p class="small muted mt-s">This month ${money(monthSpent)}</p>
    </section>

    ${!loggedToday ? `<button class="card nudge" data-act="voice"><span class="pulse-dot"></span><div class="grow"><b>Log today in 1 minute</b><p class="small muted">Tap and just say everything you spent.</p></div>${icon("mic", 22)}</button>` : ""}

    <section>
      <div class="row between sec-h"><h2>Today</h2>${todays.length ? `<button class="link" data-nav="history">All history ${icon("chevron", 14)}</button>` : ""}</div>
      ${todays.length ? `<div class="list">${todays.map(txnRow).join("")}</div>` : `<p class="muted small empty-line">Nothing logged yet today.</p>`}
      <div class="quick-add">
        <button class="qa" data-add="expense"><span>${icon("arrowOut", 18)}</span>Expense</button>
        <button class="qa" data-add="income"><span>${icon("arrowIn", 18)}</span>Income</button>
        <button class="qa" data-act="typeit"><span>${icon("keyboard", 18)}</span>Type it</button>
        <button class="qa" data-add="lent"><span>${icon("people", 18)}</span>Lend/Owe</button>
      </div>
    </section>
  `;
  const hn = root.querySelector("#heroNum");
  hn.dataset.v = root._lastNet ?? 0;
  countUp(hn, T.net, (v) => money(Math.round(v)));
  root._lastNet = T.net;
}
