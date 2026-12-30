// Ask your money a question. Works offline, from the saved entries only.
import { getState, totals, byDay, ascTxns, myShare, catInfo, CATEGORIES, statement, money, todayStr, addDays, prettyDate, describe } from "./store.js";
import { CATEGORY_WORDS, findPeople } from "./parser.js";
import { goal, project, usuals } from "./plan.js";

const QUESTION = /^\W*(?:hey |ok |okay |so |and |tell me |show me |please )*(?:how much|how many|how far|how am i|what|what's|whats|who|which|when|am i|do i|does|did i|where|(?:my )?(?:biggest|highest|largest|top|total)(?!.*\d))\b/i;
export const isQuestion = (text) => QUESTION.test(text || "");

const MONTHS = ["january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"];

function period(t, today) {
  const monday = addDays(today, -((new Date(today + "T12:00:00").getDay() + 6) % 7));
  if (/day before yesterday/.test(t)) return { from: addDays(today, -2), to: addDays(today, -2), label: "the day before yesterday" };
  if (/yesterday/.test(t)) return { from: addDays(today, -1), to: addDays(today, -1), label: "yesterday" };
  if (/\btoday\b|tonight/.test(t)) return { from: today, to: today, label: "today" };
  if (/last week|previous week/.test(t)) return { from: addDays(monday, -7), to: addDays(monday, -1), label: "last week" };
  if (/this week|\bweek\b/.test(t)) return { from: monday, to: today, label: "this week" };
  const y = Number(today.slice(0, 4)), m = Number(today.slice(5, 7)) - 1;
  const month = (yy, mm, label) => ({ from: todayStr(new Date(yy, mm, 1, 12)), to: todayStr(new Date(yy, mm + 1, 0, 12)), label });
  if (/last month|previous month/.test(t)) return month(y, m - 1, "last month");
  for (let i = 0; i < 12; i++) if (new RegExp(`\\b(?:in|for|of|during) ${MONTHS[i]}\\b`).test(t)) return month(i > m ? y - 1 : y, i, "in " + MONTHS[i][0].toUpperCase() + MONTHS[i].slice(1));
  if (/this year|\byear\b/.test(t)) return { from: `${y}-01-01`, to: today, label: "this year" };
  if (/all time|so far|\bever\b|till now|until now|in total|overall/.test(t)) return { from: "0000", to: today, label: "in total" };
  if (/this month|\bmonth\b/.test(t)) return month(y, m, "this month");
  return null;
}

const speak = (s) => s.replace(/₹/g, "").replace(/−/g, "minus ");

/** Returns { title, big, lines, say, person? } or null when it isn't something the entries can answer. */
export function answer(text, today = todayStr()) {
  const t = " " + (text || "").toLowerCase().replace(/[?!.,]/g, " ").replace(/\s+/g, " ").trim() + " ";
  const s = getState();
  const T = totals();
  const who = findPeople(t, s.people)[0];
  const done = (title, big, lines = [], say, extra = {}) => ({ title, big, lines, say: speak(say || `${big}. ${title}`), ...extra });

  // people and dues
  if (who && /\bowe|\bdue|\bpending|\bbalance|\breceive|\bpay\b|\bgive|\bget\b/.test(t) && !/spen[dt]/.test(t)) {
    const p = s.people.find((x) => x.name === who.name);
    const bal = T.people[p.id] || 0;
    const lines = statement(p.id, { openOnly: true }).slice(-6).reverse().map((l) => [l.reason, (l.delta > 0 ? "+" : "−") + money(Math.abs(l.delta))]);
    if (!bal) return done(`You and ${p.name} are settled`, money(0), [], `You and ${p.name} are settled up`, { person: p.id });
    return bal > 0
      ? done(`${p.name} owes you`, money(bal), lines, `${p.name} owes you ${money(bal)} rupees${lines[0] ? ", latest for " + lines[0][0].replace(/\(.*\)/, "").replace(/^\s*(?:given|gave|taken|took)\s*·\s*/i, "").trim() : ""}`, { person: p.id })
      : done(`You owe ${p.name}`, money(-bal), lines, `You owe ${p.name} ${money(-bal)} rupees`, { person: p.id });
  }
  if (/\bwho owes\b|\bowes me\b|\bto receive\b|\breceivable|people owe|\bget back\b|\bgiven to people/.test(t)) {
    const list = s.people.map((p) => [p.name, T.people[p.id] || 0]).filter(([, v]) => v > 0).sort((a, b) => b[1] - a[1]);
    return done("Money to receive", money(T.receivable), list.map(([n, v]) => [n, money(v)]), list.length ? `People owe you ${money(T.receivable)} rupees. ${list.slice(0, 3).map(([n, v]) => `${n}, ${money(v)}`).join(". ")}` : "Nobody owes you anything right now");
  }
  if (/\bdo i owe\b|\bi owe\b|\bto pay\b|\bpayable/.test(t)) {
    const list = s.people.map((p) => [p.name, -(T.people[p.id] || 0)]).filter(([, v]) => v > 0).sort((a, b) => b[1] - a[1]);
    return done("Money you owe", money(T.payable), list.map(([n, v]) => [n, money(v)]), list.length ? `You owe ${money(T.payable)} rupees. ${list.slice(0, 3).map(([n, v]) => `${n}, ${money(v)}`).join(". ")}` : "You don't owe anyone");
  }

  // the goal
  if (/\bgoal\b|\btarget\b|\blakhs?\b|\bbirthday\b|\bon track\b|\bper day\b|\ba day\b|\beach day\b|how far|days? (?:are )?left|days to go|birthday/.test(t) && !/spen[dt]/.test(t)) {
    const g = goal(today), p = project({}, today);
    if (g.remaining <= 0) return done("Target reached", money(g.have), [], `You did it. You have ${money(g.have)} rupees`);
    const lines = [["You have", money(g.have)], ["Days left", String(g.daysLeft)], ["Needed every day", money(Math.ceil(g.perDay))], ["This week so far", `${money(Math.round(g.weekDone), { sign: true })} of ${money(Math.round(g.weekNeed))}`], ["At today's pace you'll have", money(Math.round(p.byEnd))]];
    return done(`To go for ${money(g.target)}`, money(g.remaining), lines, `You have ${money(Math.round(g.have))} rupees. ${money(Math.round(g.remaining))} to go in ${g.daysLeft} days. That is ${money(Math.ceil(g.perDay))} a day`);
  }

  // earned
  if (/\bearn|\bincome\b|\bmade\b|\bmake\b|\bsalary\b|\breceived\b/.test(t)) {
    const r = period(t, today) || period("this month", today);
    const src = {};
    let sum = 0;
    for (const x of ascTxns()) if (x.type === "income" && x.date >= r.from && x.date <= r.to) { sum += x.amount; const k = x.note || catInfo(x.category).label; src[k] = (src[k] || 0) + x.amount; }
    return done(`Earned ${r.label}`, money(sum), Object.entries(src).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([k, v]) => [k, money(v)]), sum ? `You earned ${money(sum)} rupees ${r.label}` : `No income logged ${r.label}`);
  }

  // biggest expense
  if (/\bbiggest\b|\blargest\b|\bmost\b|\bhighest\b/.test(t)) {
    const r = period(t, today) || period("this month", today);
    if (/\bcategory\b|\bwhere\b|\bon what\b/.test(t)) return byCategory(r, done);
    const list = ascTxns().filter((x) => x.type === "expense" && x.date >= r.from && x.date <= r.to).sort((a, b) => myShare(b) - myShare(a)).slice(0, 5);
    if (!list.length) return done(`Nothing spent ${r.label}`, money(0));
    return done(`Biggest ${r.label}: ${describe(list[0])}`, money(myShare(list[0])), list.map((x) => [`${describe(x)} · ${prettyDate(x.date)}`, money(myShare(x))]), `Your biggest expense ${r.label} was ${describe(list[0])}, ${money(myShare(list[0]))} rupees`);
  }

  // spent
  if (/\bspen[dt]|\bspending\b|\bexpense|\bcost\b|\bpaid\b|\bbought\b|\bkharch|\bgo(?:ne|es|ing)?\b.*\bmoney\b|\bmoney\b.*\bgo\b/.test(t) || (/\bon\b|\bfor\b/.test(t) && /how much/.test(t))) {
    const r = period(t, today) || period("this month", today);
    if (/\bwhere\b/.test(t)) return byCategory(r, done);
    // "on food" / "on swiggy" / "on chai"
    const rest = (/\b(?:on|for|in)\s+(?!january|february|march|april|may|june|july|august|september|october|november|december|total)([a-z][a-z ]*?)\s+(?=(?:this|last|today|yesterday|in|so|till|until|overall|ever|$)|$)/.exec(t) || /\b(?:on|for)\s+([a-z][a-z ]*?)\s*$/.exec(t.trim()))?.[1]?.trim();
    const items = ascTxns().filter((x) => x.type === "expense" && x.date >= r.from && x.date <= r.to);
    let list = items, label = "";
    if (rest && !/^(?:the |my )?(?:day|week|month|year|everything|all)$/.test(rest)) {
      const cat = CATEGORIES.find((c) => c.id === rest || c.label.toLowerCase() === rest || c.label.toLowerCase().split(/\W+/).includes(rest));
      if (cat) { list = items.filter((x) => x.category === cat.id); label = cat.label; }
      else {
        const word = rest.replace(/s$/, "");
        list = items.filter((x) => (x.note || "").toLowerCase().includes(word));
        label = rest;
        // "on petrol" when nothing is noted that way but the word belongs to a category
        if (!list.length) {
          const id = Object.entries(CATEGORY_WORDS).find(([, words]) => words.split(" ").includes(rest))?.[0];
          if (id && !items.some((x) => (x.note || "").toLowerCase().includes(word))) label = rest;
        }
      }
    } else if (who) {
      const p = s.people.find((x) => x.name === who.name);
      list = items.filter((x) => (x.shares || []).some((h) => h.personId === p.id));
      label = "with " + p.name;
    }
    const sum = Math.round(list.reduce((a, x) => a + myShare(x), 0) * 100) / 100;
    const top = {};
    for (const x of list) { const k = describe(x); top[k] = (top[k] || 0) + myShare(x); }
    const lines = Object.entries(top).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([k, v]) => [k, money(v)]);
    const on = label ? (label.startsWith("with ") ? " " + label : " on " + label.toLowerCase()) : "";
    return done(`Spent${on} ${r.label}`, money(sum), lines, sum ? `You spent ${money(sum)} rupees${on} ${r.label}` : `Nothing spent${on} ${r.label}`);
  }

  // balances
  if (/\bcash\b/.test(t)) return done("Cash in hand", money(T.cash), [], `You have ${money(T.cash)} rupees in cash`);
  if (/\bonline\b|\bbank\b|\bupi\b|\baccount\b/.test(t)) return done("Online / bank", money(T.online), [], `You have ${money(T.online)} rupees online`);
  if (/\bmoney\b|\bhave\b|\bbalance\b|\bnet worth\b|\bleft\b|\bworth\b|\btotal\b/.test(t)) {
    return done("What you have", money(T.net), [["Cash", money(T.cash)], ["Online", money(T.online)], ["To receive", money(T.receivable)], ["To pay", money(T.payable)]], `You have ${money(T.cash)} in cash and ${money(T.online)} online. Net worth ${money(T.net)} rupees`);
  }
  return null;
}

function byCategory(r, done) {
  const cats = {};
  let sum = 0;
  for (const x of ascTxns()) if (x.type === "expense" && x.date >= r.from && x.date <= r.to) { cats[x.category] = (cats[x.category] || 0) + myShare(x); sum += myShare(x); }
  const list = Object.entries(cats).sort((a, b) => b[1] - a[1]);
  if (!list.length) return done(`Nothing spent ${r.label}`, money(0));
  return done(`Where it went ${r.label}`, money(sum), list.slice(0, 6).map(([id, v]) => [catInfo(id).label, money(v)]), `Most of it went to ${catInfo(list[0][0]).label}, ${money(list[0][1])} rupees out of ${money(sum)}`);
}

export const EXAMPLES = ["How much did I spend this week?", "Who owes me money?", "Am I on track?", "How much on food this month?"];
export { byDay, usuals };
