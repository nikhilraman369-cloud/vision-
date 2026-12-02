// Future simulator: drag your real habits and watch the ₹1 lakh finish date move.
import { getState, goalProgress, totals, todayStr, addDays, money, compact, myShare, catInfo } from "../store.js";
import { esc, icon, openSheet, haptic } from "./kit.js";

const DAY = 86400000;
const fmtDate = (d) => new Date(d + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" });
const daysBetween = (a, b) => Math.round((new Date(b + "T12:00:00") - new Date(a + "T12:00:00")) / DAY);

function analyse() {
  const s = getState();
  const today = todayStr();
  const g = goalProgress();
  const since = addDays(today, -29);
  const firstTxn = s.txns.reduce((m, t) => (t.date < m ? t.date : m), today);
  const windowStart = firstTxn > since ? firstTxn : since;
  const windowDays = Math.max(7, daysBetween(windowStart, today) + 1);
  const recent = s.txns.filter((t) => t.date >= windowStart);
  const income = recent.filter((t) => t.type === "income").reduce((a, t) => a + t.amount, 0);
  const spend = recent.filter((t) => t.type === "expense").reduce((a, t) => a + myShare(t), 0);
  const incomePerDay = income / windowDays;
  const spendPerDay = spend / windowDays;

  // habits: group by what you call it, fall back to category
  const groups = {};
  for (const t of recent) {
    if (t.type !== "expense") continue;
    const key = (t.note || "").trim().toLowerCase() || "cat:" + t.category;
    const g2 = (groups[key] ||= { key, label: t.note || catInfo(t.category).label, icon: catInfo(t.category).icon, total: 0, count: 0 });
    g2.total += myShare(t);
    g2.count += 1;
  }
  const habits = Object.values(groups)
    .map((h) => ({ ...h, perMonth: (h.total / windowDays) * 30 }))
    .filter((h) => h.count >= 2 || h.perMonth >= 1000)
    .sort((a, b) => b.perMonth - a.perMonth)
    .slice(0, 5);
  return { g, today, windowDays, incomePerDay, spendPerDay, habits, net: totals().net };
}

function project(a, extraPerWeek, cuts) {
  const { g, today } = a;
  const daysLeft = Math.max(0, daysBetween(today, g.end));
  const earnRate = a.incomePerDay + extraPerWeek / 7;
  const saved = a.habits.reduce((sum, h, i) => sum + (h.perMonth / 30) * (cuts[i] || 0), 0);
  const spendRate = Math.max(0, a.spendPerDay - saved);
  const earnedByEnd = g.earned + earnRate * daysLeft;
  const remaining = Math.max(0, g.target - g.earned);
  const finishIn = remaining === 0 ? 0 : earnRate > 0 ? Math.ceil(remaining / earnRate) : Infinity;
  const finishDate = Number.isFinite(finishIn) ? addDays(today, finishIn) : null;
  const vsDeadline = finishDate ? daysBetween(finishDate, g.end) : null;
  return { daysLeft, earnRate, earnedByEnd, finishDate, vsDeadline, savedPerDay: saved, netByEnd: a.net + (earnRate - spendRate) * daysLeft, cutTotalByEnd: saved * daysLeft };
}

export function openSimulator() {
  const a = analyse();
  const cuts = a.habits.map(() => 0);
  let extra = 0;
  const sheet = openSheet({ html: "", full: true, cls: "sim-sheet" });

  const hoursOf = (amt) => (a.incomePerDay > 0 ? amt / a.incomePerDay : 0);

  function headline(p) {
    if (a.g.pct >= 1) return { big: "Target done 🎉", small: `You've earned ${money(a.g.earned)}` };
    if (!p.finishDate) return { big: "No income logged yet", small: "Log what you earn and your finish date appears here" };
    const early = p.vsDeadline >= 0;
    return {
      big: fmtDate(p.finishDate),
      small: early ? `${p.vsDeadline} day${p.vsDeadline === 1 ? "" : "s"} before ${fmtDate(a.g.end)} ✓` : `${-p.vsDeadline} days after your ${fmtDate(a.g.end)} deadline`,
      ok: early,
    };
  }

  function insights(p) {
    const out = [];
    const need = Math.max(0, a.g.target - a.g.earned);
    if (need && p.daysLeft) {
      const perWeekNeeded = (need / p.daysLeft) * 7;
      const gap = perWeekNeeded - a.incomePerDay * 7;
      out.push(gap > 0 ? `You need <b>${money(Math.ceil(perWeekNeeded))}/week</b>. You're earning ${money(Math.round(a.incomePerDay * 7))} — that's <b>${money(Math.ceil(gap))} short</b> each week.` : `At this pace you'll cross ₹1L with <b>${money(Math.round(p.earnedByEnd - a.g.target))}</b> to spare. Keep going.`);
    }
    const top = a.habits[0];
    if (top && a.incomePerDay > 0) out.push(`<b>${esc(top.label)}</b> costs ${money(Math.round(top.perMonth))}/month — that's <b>${hoursOf(top.perMonth).toFixed(1)} days</b> of what you earn.`);
    if (a.spendPerDay && a.incomePerDay) {
      const rate = 1 - a.spendPerDay / a.incomePerDay;
      out.push(rate > 0 ? `You keep <b>${Math.round(rate * 100)}%</b> of what you earn. Every 10% more = ${money(Math.round(a.incomePerDay * 0.1 * p.daysLeft))} saved by ${fmtDate(a.g.end)}.` : `You're spending <b>more than you earn</b> right now — ${money(Math.round((a.spendPerDay - a.incomePerDay) * 30))}/month more.`);
    }
    return out;
  }

  function render() {
    const p = project(a, extra, cuts);
    const h = headline(p);
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close">${icon("back")}</button><h3 class="sheet-title m0">Future you</h3><span style="width:42px"></span></div>
      <section class="sim-hero ${h.ok ? "ok" : "late"}">
        <span class="label">${icon("target", 14)} You hit ${compact(a.g.target)} on</span>
        <div class="sim-date" id="simDate">${esc(h.big)}</div>
        <p class="small" id="simSub">${esc(h.small)}</p>
        <div class="sim-track"><i id="simBar" style="transform:scaleX(${Math.min(1, p.earnedByEnd / a.g.target).toFixed(3)})"></i><span style="left:${(a.g.pct * 100).toFixed(1)}%"></span></div>
        <div class="row between tiny muted"><span>Now ${compact(a.g.earned)}</span><span id="simBy">By ${fmtDate(a.g.end)}: ${compact(p.earnedByEnd)}</span></div>
      </section>

      <div class="sec-h"><h2>Earn more</h2></div>
      <div class="sim-row">
        <div class="row between"><span>Extra income per week</span><b id="exVal">${money(extra)}</b></div>
        <input type="range" min="0" max="10000" step="250" value="${extra}" data-extra />
      </div>

      ${a.habits.length ? `<div class="sec-h"><h2>Spend less</h2><p class="tiny muted">Your real habits from the last ${a.windowDays} days</p></div>
      ${a.habits.map((hb, i) => `
        <div class="sim-row">
          <div class="row between"><span>${hb.icon} ${esc(hb.label)} <small class="muted">${money(Math.round(hb.perMonth))}/mo${a.incomePerDay ? ` · ${hoursOf(hb.perMonth).toFixed(1)} days of earning` : ""}</small></span><b data-cutval="${i}">${cuts[i] ? "−" + Math.round(cuts[i] * 100) + "%" : "as is"}</b></div>
          <input type="range" min="0" max="100" step="25" value="${cuts[i] * 100}" data-cut="${i}" />
        </div>`).join("")}` : ""}

      <section class="card mt">
        <span class="label">${icon("spark", 14)} What it means</span>
        <div class="sim-stats">
          <div><small>Net worth on ${fmtDate(a.g.end)}</small><b id="simNet">${compact(p.netByEnd)}</b></div>
          <div><small>Saved by cutting</small><b id="simCut" class="pos">${compact(p.cutTotalByEnd)}</b></div>
        </div>
        <div class="sim-insights">${insights(p).map((x) => `<p>${x}</p>`).join("")}</div>
      </section>
    `);
  }

  // Slider moves only touch a few text nodes and one transform → stays at 60fps.
  function update() {
    const p = project(a, extra, cuts);
    const h = headline(p);
    const q = (sel) => sheet.el.querySelector(sel);
    q("#simDate").textContent = h.big;
    q("#simSub").textContent = h.small;
    q(".sim-hero").classList.toggle("ok", !!h.ok);
    q(".sim-hero").classList.toggle("late", !h.ok);
    q("#simBar").style.transform = `scaleX(${Math.min(1, p.earnedByEnd / a.g.target).toFixed(3)})`;
    q("#simBy").textContent = `By ${fmtDate(a.g.end)}: ${compact(p.earnedByEnd)}`;
    q("#exVal").textContent = money(extra);
    q("#simNet").textContent = compact(p.netByEnd);
    q("#simCut").textContent = compact(p.cutTotalByEnd);
    cuts.forEach((c, i) => { const el = q(`[data-cutval="${i}"]`); if (el) el.textContent = c ? "−" + Math.round(c * 100) + "%" : "as is"; });
    q(".sim-insights").innerHTML = insights(p).map((x) => `<p>${x}</p>`).join("");
  }

  sheet.el.addEventListener("input", (e) => {
    const t = e.target;
    if (t.dataset.extra !== undefined) extra = Number(t.value);
    else if (t.dataset.cut !== undefined) cuts[Number(t.dataset.cut)] = Number(t.value) / 100;
    else return;
    requestAnimationFrame(update);
  });
  sheet.el.addEventListener("change", () => haptic());
  sheet.el.addEventListener("click", (e) => { if (e.target.closest("[data-a=close]")) sheet.close(); });
  render();
  return sheet;
}
