import { getState, todayStr, money, compact, myShare, catInfo, CATEGORIES, sortedTxns, describe, prettyDate } from "../store.js";
import { esc, icon } from "./kit.js";

const short = (v) => (Math.abs(v) < 1e5 ? money(Math.round(v)) : compact(v));

export const statsState = { month: todayStr().slice(0, 7) };

function shiftMonth(m, n) {
  const d = new Date(m + "-15T12:00:00");
  d.setMonth(d.getMonth() + n);
  return d.toISOString().slice(0, 7);
}

export function renderStats(root) {
  const s = getState();
  const M = statsState.month;
  const today = todayStr();
  const prevM = shiftMonth(M, -1);
  const exp = s.txns.filter((t) => t.type === "expense" && t.date.startsWith(M));
  const inc = s.txns.filter((t) => t.type === "income" && t.date.startsWith(M));
  const spent = exp.reduce((a, t) => a + myShare(t), 0);
  const earned = inc.reduce((a, t) => a + t.amount, 0);
  const prevSpent = s.txns.filter((t) => t.type === "expense" && t.date.startsWith(prevM)).reduce((a, t) => a + myShare(t), 0);
  const saved = earned - spent;
  const daysIn = new Date(Number(M.slice(0, 4)), Number(M.slice(5)), 0).getDate();
  const daysSoFar = M === today.slice(0, 7) ? Number(today.slice(8)) : daysIn;
  const avg = spent / Math.max(1, daysSoFar);
  const projected = M === today.slice(0, 7) ? avg * daysIn : spent;

  const byCat = {};
  for (const t of exp) byCat[t.category] = (byCat[t.category] || 0) + myShare(t);
  const cats = Object.entries(byCat).filter(([, v]) => v > 0).sort((a, b) => b[1] - a[1]);

  // donut
  const R = 62, C = 2 * Math.PI * R;
  let acc = 0;
  const segs = cats.map(([id, v]) => {
    const frac = v / Math.max(1, spent);
    const seg = `<circle cx="80" cy="80" r="${R}" fill="none" stroke="${catInfo(id).color}" stroke-width="18" stroke-dasharray="${Math.max(0, frac * C - 2.5)} ${C}" stroke-dashoffset="${-acc * C}" transform="rotate(-90 80 80)"/>`;
    acc += frac;
    return seg;
  }).join("");

  // daily bars
  const daily = Array.from({ length: daysIn }, (_, i) => {
    const ds = `${M}-${String(i + 1).padStart(2, "0")}`;
    return exp.filter((t) => t.date === ds).reduce((a, t) => a + myShare(t), 0);
  });
  const maxD = Math.max(1, ...daily);
  const top = [...exp].sort((a, b) => myShare(b) - myShare(a)).slice(0, 5);
  const delta = prevSpent ? ((spent - prevSpent) / prevSpent) * 100 : null;

  root.innerHTML = `
    <header class="top"><h1 class="title">Insights</h1></header>
    <button class="card future-cta" data-act="simulate"><span class="tile-ic lime">${icon("spark", 20)}</span><div class="grow"><b>Future you</b><p class="small muted">See when you'll hit your target — and what moves the date</p></div>${icon("chevron", 18)}</button>
    <div class="row between month-nav"><button class="icon-btn sm" data-smonth="-1">${icon("back", 18)}</button><b>${new Date(M + "-15T12:00:00").toLocaleDateString("en-IN", { month: "long", year: "numeric" })}</b><button class="icon-btn sm" data-smonth="1" ${M >= today.slice(0, 7) ? "disabled" : ""}>${icon("chevron", 18)}</button></div>

    <section class="tiles three">
      <div class="tile"><span class="label">Spent</span><b class="neg">${short(spent)}</b>${delta != null ? `<small class="${delta > 0 ? "neg" : "pos"}">${delta > 0 ? "▲" : "▼"} ${Math.abs(delta).toFixed(0)}% vs last</small>` : `<small>&nbsp;</small>`}</div>
      <div class="tile"><span class="label">Earned</span><b class="pos">${short(earned)}</b><small>&nbsp;</small></div>
      <div class="tile"><span class="label">Saved</span><b class="${saved >= 0 ? "pos" : "neg"}">${short(saved)}</b><small>${earned ? Math.round((saved / earned) * 100) + "% rate" : "&nbsp;"}</small></div>
    </section>

    <section class="card">
      <div class="row between"><span class="label">Daily spending</span><span class="small muted">avg ${money(Math.round(avg))}/day${M === today.slice(0, 7) ? ` · ~${compact(projected)} by month end` : ""}</span></div>
      <div class="bars">${daily.map((v, i) => `<i class="${M === today.slice(0, 7) && i + 1 === Number(today.slice(8)) ? "now" : ""}" style="height:${v ? Math.max(6, (v / maxD) * 100) : 3}%" title="${i + 1}: ${money(v)}"></i>`).join("")}</div>
    </section>

    <section class="card">
      <span class="label">Where it went</span>
      ${cats.length ? `<div class="donut-wrap"><svg viewBox="0 0 160 160" width="150" height="150"><circle cx="80" cy="80" r="${R}" fill="none" stroke="rgba(255,255,255,.05)" stroke-width="18"/>${segs}<text x="80" y="78" text-anchor="middle" class="donut-num">${compact(spent)}</text><text x="80" y="96" text-anchor="middle" class="donut-sub">spent</text></svg>
        <div class="cat-list">${cats.map(([id, v]) => { const c = catInfo(id); return `<div class="cat-row"><span>${c.icon}</span><div class="grow"><div class="row between"><span>${c.label}</span><b>${money(v)}</b></div><div class="meter"><i style="width:${(v / cats[0][1]) * 100}%;background:${c.color}"></i></div></div></div>`; }).join("")}</div></div>` : `<p class="muted small empty-line">No spending logged this month.</p>`}
    </section>

    ${top.length ? `<section class="card"><span class="label">Biggest expenses</span><div class="mini-list">${top.map((t) => `<div class="row between"><span class="ellipsis">${catInfo(t.category).icon} ${esc(describe(t))} <small class="muted">${prettyDate(t.date)}</small></span><b>${money(myShare(t))}</b></div>`).join("")}</div></section>` : ""}
  `;
}

export function statsClick(e, root) {
  const b = e.target.closest("[data-smonth]");
  if (!b) return false;
  statsState.month = shiftMonth(statsState.month, Number(b.dataset.smonth));
  renderStats(root);
  return true;
}

export { CATEGORIES, sortedTxns };
