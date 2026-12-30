// Everything about "will I have ₹5 lakh by my birthday": pace, forecast, milestones, habits,
// repeating items, one-tap repeats and the end-of-day check. Pure maths over the saved entries.
import { getState, cached, totals, byDay, netOn, ascTxns, myShare, catInfo, todayStr, addDays, daysBetween, uid } from "./store.js";

// ---------- the goal ----------
/** The number the goal is measured in, at the end of a given day. */
function valueOn(date) {
  const g = getState().settings.goal;
  if (g.kind !== "earn") return netOn(date);
  const days = byDay();
  let sum = 0;
  for (const d in days) if (d >= g.start && d <= date) sum += days[d].earned;
  return sum;
}

const mondayOf = (d) => addDays(d, -((new Date(d + "T12:00:00").getDay() + 6) % 7));

export function goal(today = todayStr()) {
  return cached("goal:" + today, () => {
    const g = getState().settings.goal;
    const have = valueOn(today);
    const base = g.kind === "earn" ? 0 : netOn(addDays(g.start, -1));
    const daysLeft = Math.max(0, daysBetween(today, g.end));
    const totalDays = Math.max(1, daysBetween(g.start, g.end));
    const elapsed = Math.min(totalDays, Math.max(0, daysBetween(g.start, today)));
    const remaining = Math.max(0, g.target - have);
    const perDay = remaining / Math.max(1, daysLeft);
    const expected = base + ((g.target - base) * elapsed) / totalDays;

    // This week's mission is fixed on Monday, so it doesn't move while you're chasing it.
    const monday = mondayOf(today);
    const weekStart = monday < g.start ? g.start : monday;
    const sunday = addDays(monday, 6);
    const weekEnd = sunday > g.end ? g.end : sunday;
    const weekBase = valueOn(addDays(weekStart, -1));
    const weekDays = Math.max(1, daysBetween(weekStart, weekEnd) + 1);
    const weekNeed = Math.max(0, ((g.target - weekBase) / Math.max(1, daysBetween(weekStart, g.end))) * weekDays);
    const weekDone = have - weekBase;

    const status = remaining <= 0 ? "done" : daysLeft <= 0 ? "over" : elapsed < 3 ? "new" : have >= expected ? "ahead" : "behind";
    return {
      ...g, have, base, daysLeft, totalDays, elapsed, remaining, perDay, perWeek: perDay * 7, perMonth: perDay * 30, expected,
      pct: Math.max(0, Math.min(1, have / g.target)), status, gap: have - expected,
      weekNeed, weekDone, weekLeftDays: daysBetween(today, weekEnd) + 1, today: have - valueOn(addDays(today, -1)),
    };
  });
}

/** Ladder of round numbers up to the target, with the date each one is due on a straight path. */
export function milestones(today = todayStr()) {
  const g = goal(today);
  const steps = [10000, 25000, 50000, 100000, 150000, 200000, 300000, 400000, 500000, 750000, 1000000, 1500000, 2000000, 2500000, 5000000, 10000000]
    .filter((v) => v < g.target && v > g.base * 1.05);
  steps.push(g.target);
  // keep it short: the ones around where I am now, plus the finish
  const reached = steps.filter((v) => g.have >= v);
  const ahead = steps.filter((v) => g.have < v);
  const list = [...reached.slice(-1), ...ahead.slice(0, 4)];
  if (!list.includes(g.target)) list.push(g.target);
  return list.map((value) => {
    const frac = (value - g.have) / Math.max(1, g.target - g.have);
    return { value, done: g.have >= value, by: g.have >= value ? null : addDays(today, Math.max(0, Math.ceil(frac * g.daysLeft))) };
  });
}

// ---------- pace and habits ----------
export function analyse(today = todayStr()) {
  return cached("analyse:" + today, () => {
    const all = ascTxns();
    const since = addDays(today, -29);
    const first = all.length ? all[0].date : today;
    const from = first > since ? first : since;
    const windowDays = Math.max(7, daysBetween(from, today) + 1);
    const recent = all.filter((t) => t.date >= from && t.date <= today);
    let income = 0, spend = 0;
    const groups = {};
    const sources = {};
    for (const t of recent) {
      if (t.type === "income") {
        income += t.amount;
        const s = (sources[t.category] ||= { id: t.category, label: catInfo(t.category).label, total: 0, count: 0 });
        s.total += t.amount;
        s.count++;
      } else if (t.type === "expense") {
        const v = myShare(t);
        spend += v;
        const key = (t.note || "").trim().toLowerCase() || "cat:" + t.category;
        const g = (groups[key] ||= { key, label: t.note || catInfo(t.category).label, category: t.category, total: 0, count: 0 });
        g.total += v;
        g.count++;
      }
    }
    const habits = Object.values(groups)
      .map((h) => ({ ...h, perMonth: (h.total / windowDays) * 30 }))
      .filter((h) => (h.count >= 2 && h.perMonth >= 100) || h.perMonth >= 1000)
      .sort((a, b) => b.perMonth - a.perMonth)
      .slice(0, 5);
    return {
      today, windowDays, days: recent.length ? new Set(recent.map((t) => t.date)).size : 0,
      incomePerDay: income / windowDays, spendPerDay: spend / windowDays, habits,
      sources: Object.values(sources).sort((a, b) => b.total - a.total),
    };
  });
}

/** Where I land on the deadline if I earn `extraPerWeek` more and cut habits by the given fractions. */
export function project({ extraPerWeek = 0, cuts = [] } = {}, today = todayStr()) {
  const g = goal(today);
  const a = analyse(today);
  const coming = upcoming(g.daysLeft, today).filter((u) => u.once).reduce((s, u) => s + u.effect, 0);
  const savedPerDay = a.habits.reduce((sum, h, i) => sum + (h.perMonth / 30) * (cuts[i] || 0), 0);
  const earn = a.incomePerDay + extraPerWeek / 7;
  const spend = Math.max(0, a.spendPerDay - savedPerDay);
  const rate = g.kind === "earn" ? earn : earn - spend;
  const byEnd = g.have + coming + rate * g.daysLeft;
  const left = g.target - g.have - coming;
  const days = left <= 0 ? 0 : rate > 0 ? Math.ceil(left / rate) : Infinity;
  const finish = days < 3650 ? addDays(today, days) : null;
  return { rate, earn, spend, byEnd, finish, early: finish ? daysBetween(finish, g.end) : null, savedByEnd: savedPerDay * g.daysLeft, coming, short: Math.max(0, g.target - byEnd) };
}

/** Points for the "road to ₹5 lakh" chart: real net worth so far, one point per day. */
export function road(today = todayStr()) {
  const g = goal(today);
  const all = ascTxns();
  let from = all.length && all[0].date < g.start ? all[0].date : g.start;
  if (daysBetween(from, today) > 120) from = addDays(today, -120);
  const n = daysBetween(from, today);
  const points = Array.from({ length: n + 1 }, (_, i) => { const d = addDays(from, i); return { d, v: valueOn(d) }; });
  return { from, end: g.end, target: g.target, startDate: g.start, base: g.base, points };
}

// ---------- repeating and expected money ----------
const lastDay = (y, m) => new Date(y, m + 1, 0).getDate();
const iso = (y, m, d) => todayStr(new Date(y, m, d, 12));

/** First date on/after `from` that matches the rule. day = 1-31 for months, 0-6 (Sunday = 0) for weeks. */
export function nextDate(rule, from) {
  if (rule.every === "week") {
    const diff = (rule.day - new Date(from + "T12:00:00").getDay() + 7) % 7;
    return addDays(from, diff);
  }
  const [y, m] = from.split("-").map(Number);
  for (let k = 0; k < 3; k++) {
    const base = new Date(y, m - 1 + k, 1, 12);
    const d = iso(base.getFullYear(), base.getMonth(), Math.min(rule.day, lastDay(base.getFullYear(), base.getMonth())));
    if (d >= from) return d;
  }
  return from;
}

export function makeRule(repeat, draft, today = todayStr()) {
  const { repeat: _r, ...clean } = draft;
  const next = repeat.every === "once" ? repeat.date : nextDate(repeat, repeat.from || today);
  return { id: uid(), draft: clean, every: repeat.every, day: repeat.day ?? null, next, auto: false, created: Date.now() };
}

/** After an item is handled, move it on to its next date. Returns null when it was one-time. */
export function advance(rule) {
  if (rule.every === "once") return null;
  return { ...rule, next: nextDate(rule, addDays(rule.next, 1)) };
}

export const dueItems = (today = todayStr()) => getState().recurring.filter((r) => r.next <= today).sort((a, b) => (a.next < b.next ? -1 : 1));

function ruleEffect(d) {
  const share = d.split ? d.amount / Math.max(1, (d.split.with === "roommates" ? getState().people.filter((p) => p.roommate).length : d.split.with.length) + (d.split.includeMe ? 1 : 0)) * (d.split.includeMe ? 1 : 0) : d.amount;
  return d.type === "income" ? d.amount : d.type === "expense" ? -share : 0;
}

export function upcoming(days = 30, today = todayStr()) {
  const end = addDays(today, days);
  const out = [];
  for (const r of getState().recurring) {
    let cur = r;
    for (let i = 0; cur && cur.next <= end && i < 60; i++) {
      if (cur.next > today) out.push({ rule: r, date: cur.next, once: r.every === "once", effect: ruleEffect(r.draft) });
      cur = advance(cur);
    }
  }
  return out.sort((a, b) => (a.date < b.date ? -1 : 1));
}

export function ruleLabel(r) {
  if (r.every === "once") return "One time";
  if (r.every === "week") return "Every " + ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"][r.day];
  const n = r.day, suf = n % 10 === 1 && n !== 11 ? "st" : n % 10 === 2 && n !== 12 ? "nd" : n % 10 === 3 && n !== 13 ? "rd" : "th";
  return `Every month on the ${n}${suf}`;
}

// ---------- one-tap repeats and "you forgot something" ----------
function groupsOfUsual(today) {
  return cached("usual:" + today, () => {
    const from = addDays(today, -45);
    const map = {};
    for (const t of ascTxns()) {
      if (t.date < from || t.type !== "expense" || (t.paidBy && t.paidBy !== "me") || !t.note) continue;
      const g = (map[t.note.toLowerCase()] ||= { note: t.note, list: [], days: new Set(), amounts: {} });
      g.list.push(t);
      g.days.add(t.date);
      g.amounts[t.amount] = (g.amounts[t.amount] || 0) + 1;
    }
    return Object.values(map).filter((g) => g.days.size >= 3);
  });
}

/** The things I log again and again, best guess for right now first. */
export function usuals(now = new Date(), limit = 6) {
  const today = todayStr(now);
  const hour = now.getHours();
  const dow = now.getDay();
  return groupsOfUsual(today)
    .map((g) => {
      let score = 0;
      for (const t of g.list) {
        const age = daysBetween(t.date, today);
        const h = new Date(t.created || 0).getHours();
        const near = Math.min(Math.abs(h - hour), 24 - Math.abs(h - hour)) <= 2 ? 1.6 : 1;
        const sameDay = new Date(t.date + "T12:00:00").getDay() === dow ? 1.3 : 1;
        score += near * sameDay * Math.exp(-age / 18);
      }
      // the usual price: most common amount, newest wins a tie
      let amount = 0, best = 0;
      for (const t of g.list) if (g.amounts[t.amount] >= best) { best = g.amounts[t.amount]; amount = t.amount; }
      const last = g.list[g.list.length - 1];
      return { key: g.note.toLowerCase(), note: last.note, amount, mode: last.mode, category: last.category, shares: last.shares, doneToday: g.days.has(today), days: g.days.size, score };
    })
    .sort((a, b) => b.score - a.score)
    .slice(0, limit);
}

/** Things I log on most days that are missing today. */
export function forgotten(today = todayStr()) {
  const lookback = 14;
  const first = ascTxns()[0]?.date;
  if (!first) return [];
  const span = Math.min(lookback, daysBetween(first, today));
  if (span < 5) return [];
  const from = addDays(today, -span);
  return groupsOfUsual(today)
    .map((g) => {
      const hits = [...g.days].filter((d) => d >= from && d < today).length;
      const last = g.list[g.list.length - 1];
      let amount = 0, best = 0;
      for (const t of g.list) if (g.amounts[t.amount] >= best) { best = g.amounts[t.amount]; amount = t.amount; }
      return { note: last.note, amount, mode: last.mode, category: last.category, shares: last.shares, rate: hits / span, doneToday: g.days.has(today) };
    })
    .filter((g) => !g.doneToday && g.rate >= 0.5)
    .sort((a, b) => b.rate - a.rate)
    .slice(0, 5);
}

// ---------- closing the day ----------
export const isClosed = (d = todayStr()) => getState().closedDays.includes(d);

export function streak(today = todayStr()) {
  const set = new Set(getState().closedDays);
  let d = set.has(today) ? today : addDays(today, -1);
  let n = 0;
  while (set.has(d)) { n++; d = addDays(d, -1); }
  return n;
}

// ---------- what I'd want to be told ----------
/** Short, specific observations from my own entries. Only says things there's enough data for. */
export function observations(today = todayStr()) {
  return cached("obs:" + today, () => {
    const out = [];
    const all = ascTxns().filter((t) => t.type === "expense");
    if (!all.length) return out;
    const inr = (v) => "₹" + Math.round(v).toLocaleString("en-IN");
    const a = analyse(today);
    const g = goal(today);

    // small thing, big total
    const small = a.habits.filter((h) => h.count >= 6 && h.total / h.count <= 200).sort((x, y) => y.perMonth - x.perMonth)[0];
    if (small) out.push({ icon: "coins", title: `${small.label}: small, but ${inr(small.perMonth)} a month`, text: `${inr(small.total / small.count)} each time adds up to about ${inr(small.perMonth * 12)} a year.` });

    // the expensive weekday
    const span = Math.min(56, daysBetween(all[0].date, today));
    if (span >= 21) {
      const from = addDays(today, -span);
      const sums = Array(7).fill(0), counts = Array(7).fill(0);
      for (let i = 0; i < span; i++) {
        const d = addDays(from, i), w = new Date(d + "T12:00:00").getDay();
        counts[w]++;
        sums[w] += byDay()[d]?.spent || 0;
      }
      const avg = sums.map((v, i) => v / Math.max(1, counts[i]));
      const mean = avg.reduce((x, y) => x + y, 0) / 7;
      const top = avg.indexOf(Math.max(...avg));
      if (mean > 0 && avg[top] >= mean * 1.5) out.push({ icon: "calendar", title: `${["Sundays", "Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays"][top]} cost you the most`, text: `About ${inr(avg[top])} each, against ${inr(mean)} on a normal day.` });
    }

    // this month against the same days last month
    const day = Number(today.slice(8));
    if (day >= 5) {
      const thisM = today.slice(0, 7);
      const p = new Date(today + "T12:00:00");
      p.setDate(1);
      p.setMonth(p.getMonth() - 1);
      const prevM = todayStr(p).slice(0, 7);
      const upTo = (m) => all.filter((t) => t.date.startsWith(m) && Number(t.date.slice(8)) <= day);
      const cur = upTo(thisM), prev = upTo(prevM);
      if (prev.length >= 5 && cur.length >= 3) {
        const cats = {};
        for (const t of cur) (cats[t.category] ||= [0, 0])[0] += myShare(t);
        for (const t of prev) (cats[t.category] ||= [0, 0])[1] += myShare(t);
        const jump = Object.entries(cats).map(([id, [c, q]]) => ({ id, diff: c - q, c, q })).filter((x) => x.q > 0 && x.diff > 300 && x.c > x.q * 1.25).sort((x, y) => y.diff - x.diff)[0];
        if (jump) out.push({ icon: "trend", title: `${catInfo(jump.id).label} is up ${inr(jump.diff)}`, text: `${inr(jump.c)} so far this month. By this date last month it was ${inr(jump.q)}.` });
      }
    }

    // money stuck with other people
    const T = totals();
    if (T.receivable >= 200 && g.remaining > 0) {
      const top = Object.entries(T.people).sort((x, y) => y[1] - x[1])[0];
      const who = getState().people.find((p) => p.id === top?.[0]);
      if (who && top[1] >= 200) out.push({ icon: "people", title: `${inr(T.receivable)} of yours is with other people`, text: `${who.name} has the most: ${inr(top[1])}. One WhatsApp message could bring it home.`, person: who.id });
    }
    return out.slice(0, 4);
  });
}
