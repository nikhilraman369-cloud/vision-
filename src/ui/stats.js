import { byDay, ascTxns, todayStr, money, compact, myShare, catInfo, describe, prettyDate } from "../store.js";
import { observations } from "../plan.js";
import { esc, icon } from "./kit.js";

export const statsState = { month: todayStr().slice(0, 7), cat: null, day: null };
const short = (v) => (Math.abs(v) < 1e5 ? money(Math.round(v)) : compact(v));

function shiftMonth(m, n) {
  const d = new Date(m + "-15T12:00:00");
  d.setMonth(d.getMonth() + n);
  return todayStr(d).slice(0, 7);
}

export function renderStats(root) {
  const S = statsState, M = S.month;
  const today = todayStr(), isNow = M === today.slice(0, 7), prevM = shiftMonth(M, -1);
  const all = ascTxns();
  const exp = all.filter((t) => t.type === "expense" && t.date.startsWith(M));
  const prev = all.filter((t) => t.type === "expense" && t.date.startsWith(prevM));
  const sum = (l) => l.reduce((a, t) => a + myShare(t), 0);
  const spent = sum(exp);
  const earned = all.filter((t) => t.type === "income" && t.date.startsWith(M)).reduce((a, t) => a + t.amount, 0);
  const daysIn = new Date(Number(M.slice(0, 4)), Number(M.slice(5)), 0).getDate();
  const soFar = isNow ? Number(today.slice(8)) : daysIn;
  // compare like with like: the same number of days last month
  const prevSame = sum(prev.filter((t) => Number(t.date.slice(8)) <= soFar));
  const delta = prevSame > 0 ? ((spent - prevSame) / prevSame) * 100 : null;
  const saved = earned - spent;
  const avg = spent / Math.max(1, soFar);

  const group = (l) => l.reduce((o, t) => ((o[t.category] = (o[t.category] || 0) + myShare(t)), o), {});
  const cats = Object.entries(group(exp)).filter(([, v]) => v > 0).sort((a, b) => b[1] - a[1]);
  const before = group(prev.filter((t) => Number(t.date.slice(8)) <= soFar));
  const days = Array.from({ length: daysIn }, (_, i) => byDay()[`${M}-${String(i + 1).padStart(2, "0")}`]?.spent || 0);
  const max = Math.max(1, ...days);
  const notes = isNow ? observations(today) : [];
  const picked = S.day ? days[S.day - 1] : null;

  root.innerHTML = `
    <header class="top"><h1 class="title">Insights</h1><button class="icon-btn" data-act="ask" aria-label="Ask a question">${icon("ask")}</button></header>
    ${notes.length ? `<div class="notes">${notes.map((n) => `<${n.person ? "button" : "div"} class="note-card" ${n.person ? `data-person="${n.person}"` : ""}>${icon(n.icon, 20)}<div class="grow"><b>${esc(n.title)}</b><p>${esc(n.text)}</p></div>${n.person ? icon("chevron", 16) : ""}</${n.person ? "button" : "div"}>`).join("")}</div>` : ""}

    <div class="row between month-nav"><button class="icon-btn sm" data-smonth="-1" aria-label="Previous month">${icon("back", 18)}</button><b>${new Date(M + "-15T12:00:00").toLocaleDateString("en-IN", { month: "long", year: "numeric" })}</b><button class="icon-btn sm" data-smonth="1" ${isNow ? "disabled" : ""} aria-label="Next month">${icon("chevron", 18)}</button></div>
    <section class="tiles three">
      <div class="tile"><span class="tile-h">Spent</span><b>${short(spent)}</b><small>${delta == null ? "&nbsp;" : `${Math.abs(delta) < 1 ? "Same as" : `${Math.abs(delta).toFixed(0)}% ${delta > 0 ? "more than" : "less than"}`} last month`}</small></div>
      <div class="tile"><span class="tile-h">Earned</span><b>${short(earned)}</b><small>&nbsp;</small></div>
      <div class="tile"><span class="tile-h">Kept</span><b class="${saved >= 0 ? "pos" : "neg"}">${short(saved)}</b><small>${earned > 0 && saved > 0 ? Math.round((saved / earned) * 100) + "% of earnings" : "&nbsp;"}</small></div>
    </section>

    <section class="card">
      <div class="row between"><span class="label">Each day</span><span class="small muted" id="dayTip">${picked != null ? `${S.day} ${new Date(M + "-15T12:00:00").toLocaleDateString("en-IN", { month: "short" })}: <b class="ink">${money(picked)}</b>` : `${money(Math.round(avg))} a day on average`}</span></div>
      <div class="bars" role="img" aria-label="Spending on each day of the month">${days.map((v, i) => `<button data-sday="${i + 1}" tabindex="-1" class="${S.day === i + 1 ? "sel" : ""} ${isNow && i + 1 === soFar ? "now" : ""}"><i style="height:${v ? Math.max(4, (v / max) * 100) : 0}%"></i></button>`).join("")}</div>
      <div class="bar-x"><span>1</span><span>${Math.round(daysIn / 2)}</span><span>${daysIn}</span></div>
    </section>

    <section class="card">
      <span class="label">Where it went</span>
      ${cats.length ? `<div class="cat-list">${cats.map(([id, v]) => {
        const c = catInfo(id), d = before[id] ? v - before[id] : 0, open = S.cat === id;
        const items = open ? exp.filter((t) => t.category === id).sort((a, b) => myShare(b) - myShare(a)).slice(0, 8) : [];
        return `<button class="cat-row" data-scat="${id}" aria-expanded="${open}">${icon(c.icon, 18)}<span class="grow"><span class="row between"><span>${c.label} <small class="muted">${Math.round((v / spent) * 100)}%</small></span><b>${money(Math.round(v))}</b></span><span class="meter"><i style="transform:scaleX(${(v / cats[0][1]).toFixed(3)})"></i></span></span></button>
          ${open ? `<div class="cat-items">${items.map((t) => `<div class="line"><span class="ellipsis">${esc(describe(t))} <small class="muted">${prettyDate(t.date)}</small></span><b>${money(myShare(t))}</b></div>`).join("")}${Math.abs(d) >= 1 ? `<p class="hint">${money(Math.round(Math.abs(d)))} ${d > 0 ? "more" : "less"} than by this date last month.</p>` : ""}</div>` : ""}`;
      }).join("")}</div>` : `<p class="muted small empty-line">No spending logged this month.</p>`}
    </section>
    <button class="card nudge" data-act="plan">${icon("trend", 22)}<span class="grow"><b>What moves the date?</b><small>Try earning more or cutting a habit, and see when you get there.</small></span>${icon("chevron", 18)}</button>`;
}

export function statsClick(e, root) {
  const b = e.target.closest("[data-smonth],[data-scat],[data-sday]");
  if (!b) return false;
  const S = statsState;
  if (b.dataset.smonth) { S.month = shiftMonth(S.month, Number(b.dataset.smonth)); S.cat = null; S.day = null; }
  if (b.dataset.scat) S.cat = S.cat === b.dataset.scat ? null : b.dataset.scat;
  if (b.dataset.sday) S.day = S.day === Number(b.dataset.sday) ? null : Number(b.dataset.sday);
  renderStats(root);
  return true;
}
