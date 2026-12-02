// Data layer: one JSON blob in localStorage, all balances derived from transactions.

const KEY = "kharcha.v1";

export const CATEGORIES = [
  { id: "food", label: "Food", icon: "🍜", color: "#ff8a3d" },
  { id: "groceries", label: "Groceries", icon: "🛒", color: "#3dffa8" },
  { id: "transport", label: "Travel", icon: "🛺", color: "#3df5ff" },
  { id: "bills", label: "Rent & Bills", icon: "🧾", color: "#8b5cff" },
  { id: "shopping", label: "Shopping", icon: "🛍️", color: "#ff5cc8" },
  { id: "health", label: "Health", icon: "💊", color: "#ff5c7a" },
  { id: "fun", label: "Fun", icon: "🎬", color: "#ffd23d" },
  { id: "education", label: "Study", icon: "📚", color: "#5c8bff" },
  { id: "personal", label: "Personal", icon: "💇", color: "#c6ff3d" },
  { id: "other", label: "Other", icon: "✨", color: "#9a9ab0" },
];

export const INCOME_CATEGORIES = [
  { id: "salary", label: "Salary", icon: "💼", color: "#3dffa8" },
  { id: "freelance", label: "Freelance", icon: "💻", color: "#c6ff3d" },
  { id: "business", label: "Business", icon: "📈", color: "#3df5ff" },
  { id: "gift", label: "Gift", icon: "🎁", color: "#ff5cc8" },
  { id: "other_income", label: "Other", icon: "✨", color: "#9a9ab0" },
];

export const TYPES = {
  expense: { label: "Expense", short: "Spent", sign: -1 },
  income: { label: "Income", short: "Earned", sign: 1 },
  lent: { label: "Lent", short: "Lent", sign: -1 },
  borrowed: { label: "Borrowed", short: "Borrowed", sign: 1 },
  got_back: { label: "Got back", short: "Got back", sign: 1 },
  paid_back: { label: "Paid back", short: "Paid back", sign: -1 },
  transfer: { label: "Transfer", short: "Moved", sign: 0 },
  adjust: { label: "Balance fix", short: "Adjusted", sign: 0 },
  due: { label: "Due", short: "Due", sign: 0 },
};

const PERSON_COLORS = ["#c6ff3d", "#3df5ff", "#ff5cc8", "#ffd23d", "#8b5cff", "#ff8a3d", "#3dffa8", "#5c8bff"];

export const uid = () => Math.random().toString(36).slice(2, 10) + Date.now().toString(36).slice(-4);

export function todayStr(d = new Date()) {
  const z = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${z(d.getMonth() + 1)}-${z(d.getDate())}`;
}

export function addDays(dateStr, n) {
  const d = new Date(dateStr + "T12:00:00");
  d.setDate(d.getDate() + n);
  return todayStr(d);
}

function defaults() {
  const today = todayStr();
  return {
    version: 1,
    onboarded: false,
    settings: {
      name: "",
      openingCash: 0,
      openingOnline: 0,
      defaultMode: "online",
      voiceLang: "en-IN",
      ai: { provider: "none", claudeKey: "", claudeModel: "claude-opus-5-5", geminiKey: "", geminiModel: "gemini-3.5-flash", audioMode: true },
      reminder: { on: false, time: "21:30" },
      lock: { on: false },
      upiId: "",
      backup: { on: true },
      goal: { label: "Earn ₹1 Lakh", target: 100000, start: today, end: "2027-08-03" },
    },
    people: [],
    txns: [],
    dictionary: { items: {}, fixes: [] },
    dictMode: true,
  };
}

let state = load();
const listeners = new Set();

function load() {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return defaults();
    const s = JSON.parse(raw);
    const d = defaults();
    if (!s.dictMode) {
      // v1.0.4: the offline command dictionary is now the default brain (instant, no key)
      s.dictMode = true;
      if (s.settings?.ai) s.settings.ai.provider = "none";
    }
    return {
      ...d,
      ...s,
      dictionary: { items: {}, fixes: [], ...(s.dictionary || {}) },
      settings: { ...d.settings, ...s.settings, ai: { ...d.settings.ai, ...(s.settings?.ai || {}) }, reminder: { ...d.settings.reminder, ...(s.settings?.reminder || {}) }, lock: { ...d.settings.lock, ...(s.settings?.lock || {}) }, backup: { ...d.settings.backup, ...(s.settings?.backup || {}) }, goal: { ...d.settings.goal, ...(s.settings?.goal || {}) } },
    };
  } catch {
    return defaults();
  }
}

function persist() {
  try {
    localStorage.setItem(KEY, JSON.stringify(state));
  } catch (e) {
    console.error("save failed", e);
  }
  listeners.forEach((fn) => fn(state));
}

export const getState = () => state;
export const subscribe = (fn) => (listeners.add(fn), () => listeners.delete(fn));

export function update(mutator) {
  mutator(state);
  persist();
}

export function replaceState(next) {
  const d = defaults();
  state = { ...d, ...next, settings: { ...d.settings, ...(next.settings || {}) } };
  persist();
}

export function resetAll() {
  state = defaults();
  persist();
}

// ---------- dictionary ----------
/** Remember "dosa" -> food etc. from entries the user saved (teach once, works forever). */
export function learnItems(drafts) {
  update((s) => {
    for (const d of drafts) {
      if (d.type !== "expense" && d.type !== "income") continue;
      const note = (d.note || "").trim().toLowerCase();
      if (!note || note.split(/\s+/).length > 3 || /\d/.test(note)) continue;
      if (d.category === "other" || d.category === "other_income") continue;
      s.dictionary.items[note] = d.category;
    }
  });
}

// ---------- people ----------
export function findPersonByName(name) {
  if (!name) return null;
  const n = name.trim().toLowerCase();
  return state.people.find((p) => p.name.toLowerCase() === n) || null;
}

export function ensurePerson(name, extra = {}) {
  const clean = name.trim().replace(/\s+/g, " ");
  const pretty = clean.charAt(0).toUpperCase() + clean.slice(1);
  let p = findPersonByName(clean);
  if (!p) {
    p = { id: uid(), name: pretty, roommate: false, color: PERSON_COLORS[state.people.length % PERSON_COLORS.length], ...extra };
    state.people.push(p);
  }
  return p;
}

export const personById = (id) => state.people.find((p) => p.id === id);
export const roommates = () => state.people.filter((p) => p.roommate);

// ---------- transactions ----------
export function addTxns(list) {
  update((s) => {
    for (const t of list) s.txns.push({ id: uid(), created: Date.now(), ...t });
  });
}

export function saveTxn(t) {
  update((s) => {
    const i = s.txns.findIndex((x) => x.id === t.id);
    if (i >= 0) s.txns[i] = { ...s.txns[i], ...t };
    else s.txns.push({ id: uid(), created: Date.now(), ...t });
  });
}

export function deleteTxn(id) {
  update((s) => {
    s.txns = s.txns.filter((t) => t.id !== id);
  });
}

/** My own share of an expense (what actually counts as my spending). */
export function myShare(t) {
  if (t.type !== "expense") return 0;
  if (!t.shares || !t.shares.length) return t.amount;
  const mine = t.shares.find((s) => s.personId === "me");
  return mine ? mine.amount : 0;
}

/** Effects of a txn on accounts and on person balances (+ = they owe me). */
export function effects(t) {
  const acc = { cash: 0, online: 0 };
  const ppl = {};
  const a = Number(t.amount) || 0;
  const bump = (id, v) => (ppl[id] = (ppl[id] || 0) + v);
  switch (t.type) {
    case "expense": {
      const payer = t.paidBy || "me";
      if (payer === "me") {
        acc[t.mode] -= a;
        for (const s of t.shares || []) if (s.personId !== "me") bump(s.personId, s.amount);
      } else {
        bump(payer, -myShare(t));
      }
      break;
    }
    case "income": acc[t.mode] += a; break;
    case "lent": acc[t.mode] -= a; bump(t.personId, a); break;
    case "borrowed": acc[t.mode] += a; bump(t.personId, -a); break;
    case "got_back": acc[t.mode] += a; bump(t.personId, -a); break;
    case "paid_back": acc[t.mode] -= a; bump(t.personId, a); break;
    case "transfer": acc[t.mode] -= a; acc[t.toMode || (t.mode === "cash" ? "online" : "cash")] += a; break;
    case "adjust": acc[t.mode] += a; break;
    // a due changes what someone owes without any money moving now
    case "due": bump(t.personId, t.dir === "less" ? -a : a); break;
  }
  return { acc, ppl };
}

export function totals(s = state) {
  let cash = Number(s.settings.openingCash) || 0;
  let online = Number(s.settings.openingOnline) || 0;
  const people = {};
  for (const t of s.txns) {
    const { acc, ppl } = effects(t);
    cash += acc.cash;
    online += acc.online;
    for (const k in ppl) people[k] = (people[k] || 0) + ppl[k];
  }
  let receivable = 0, payable = 0;
  for (const k in people) {
    if (people[k] > 0.005) receivable += people[k];
    else if (people[k] < -0.005) payable += -people[k];
  }
  return { cash, online, receivable, payable, people, net: cash + online + receivable - payable };
}

export function sortedTxns(list = state.txns) {
  return [...list].sort((a, b) => (a.date === b.date ? (b.created || 0) - (a.created || 0) : a.date < b.date ? 1 : -1));
}

export function spentOn(date) {
  return state.txns.filter((t) => t.date === date && t.type === "expense").reduce((s, t) => s + myShare(t), 0);
}

export function goalProgress() {
  const g = state.settings.goal;
  const earned = state.txns.filter((t) => t.type === "income" && t.date >= g.start && t.date <= g.end).reduce((s, t) => s + t.amount, 0);
  const today = todayStr();
  const msDay = 86400000;
  const daysLeft = Math.max(0, Math.round((new Date(g.end + "T12:00:00") - new Date(today + "T12:00:00")) / msDay) + 1);
  const totalDays = Math.max(1, Math.round((new Date(g.end + "T12:00:00") - new Date(g.start + "T12:00:00")) / msDay) + 1);
  const elapsed = Math.min(totalDays, totalDays - daysLeft + 1);
  const remaining = Math.max(0, g.target - earned);
  const perDay = daysLeft ? remaining / daysLeft : remaining;
  const expected = (g.target * elapsed) / totalDays;
  return { ...g, earned, remaining, daysLeft, totalDays, perDay, pct: Math.min(1, earned / g.target), onTrack: earned >= expected, expected };
}

export function catInfo(id) {
  return CATEGORIES.find((c) => c.id === id) || INCOME_CATEGORIES.find((c) => c.id === id) || CATEGORIES[CATEGORIES.length - 1];
}

// ---------- formatting ----------
const inr = new Intl.NumberFormat("en-IN", { maximumFractionDigits: 2 });
export function money(n, { sign = false } = {}) {
  const v = Math.round((Number(n) || 0) * 100) / 100;
  const s = "₹" + inr.format(Math.abs(v));
  if (v < 0) return "−" + s;
  return sign && v > 0 ? "+" + s : s;
}
export function compact(n) {
  const v = Math.abs(n);
  const neg = n < 0 ? "−" : "";
  if (v >= 1e7) return neg + "₹" + (v / 1e7).toFixed(v >= 1e8 ? 0 : 1).replace(/\.0$/, "") + "Cr";
  if (v >= 1e5) return neg + "₹" + (v / 1e5).toFixed(2).replace(/\.?0+$/, "") + "L";
  if (v >= 1e3) return neg + "₹" + (v / 1e3).toFixed(1).replace(/\.0$/, "") + "k";
  return neg + "₹" + Math.round(v);
}

export function prettyDate(d) {
  const t = todayStr();
  if (d === t) return "Today";
  if (d === addDays(t, -1)) return "Yesterday";
  const dt = new Date(d + "T12:00:00");
  const sameYear = dt.getFullYear() === new Date().getFullYear();
  return dt.toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short", ...(sameYear ? {} : { year: "numeric" }) });
}

/** Short human description of a txn for lists. */
export function describe(t) {
  const p = t.personId && personById(t.personId);
  const pn = p ? p.name : "someone";
  const payer = t.paidBy && t.paidBy !== "me" ? personById(t.paidBy) : null;
  switch (t.type) {
    case "expense": {
      let s = t.note || catInfo(t.category).label;
      return s;
    }
    case "income": return t.note || catInfo(t.category).label;
    case "lent": return `Lent to ${pn}`;
    case "borrowed": return `Borrowed from ${pn}`;
    case "got_back": return `${pn} paid you back`;
    case "paid_back": return `You paid back ${pn}`;
    case "transfer": return t.mode === "online" ? "Cash withdrawal" : "Cash deposit";
    case "adjust": return `${t.mode === "cash" ? "Cash" : "Online"} balance updated`;
    case "due": return t.note ? `${pn} · ${t.note}` : `${pn}'s due ${t.dir === "less" ? "reduced" : "added"}`;
  }
  return t.note || "";
}

/** Why a txn changed this person's balance, in words, for statements. */
export function reasonFor(t, personId) {
  const label = t.note || (t.type === "expense" || t.type === "income" ? catInfo(t.category).label : "");
  switch (t.type) {
    case "expense": {
      if (t.paidBy === personId) return `${label || "Bill"} (paid for you)`;
      const n = (t.shares || []).length;
      return n > 1 ? `${label || "Shared bill"} (split ${n})` : label || "Expense";
    }
    case "lent": return label ? `Given · ${label}` : "Given";
    case "borrowed": return label ? `Taken · ${label}` : "Taken";
    case "got_back": return label && label !== "Settled up" ? `Paid back · ${label}` : "Paid back";
    case "paid_back": return label && label !== "Settled up" ? `I paid back · ${label}` : "I paid back";
    case "due": return label || (t.dir === "less" ? "Reduced" : "Added");
  }
  return label || TYPES[t.type]?.label || "";
}

/**
 * Line-by-line statement for one person: every change with its reason and a running balance.
 * openOnly=true returns just the lines since the balance was last zero (what's still pending).
 */
export function statement(personId, { openOnly = false } = {}) {
  const lines = [];
  let bal = 0;
  const list = [...state.txns].sort((a, b) => (a.date === b.date ? (a.created || 0) - (b.created || 0) : a.date < b.date ? -1 : 1));
  for (const t of list) {
    const d = effects(t).ppl[personId];
    if (!d) continue;
    bal = Math.round((bal + d) * 100) / 100;
    lines.push({ t, date: t.date, delta: d, balance: bal, reason: reasonFor(t, personId) });
  }
  if (!openOnly) return lines;
  let cut = 0;
  lines.forEach((l, i) => { if (Math.abs(l.balance) < 0.01) cut = i + 1; });
  return lines.slice(cut);
}

export function subline(t) {
  const bits = [];
  if (t.type === "expense") {
    bits.push(catInfo(t.category).label);
    if (t.paidBy && t.paidBy !== "me") bits.push(`paid by ${personById(t.paidBy)?.name || "?"}`);
    if (t.shares && t.shares.length) bits.push(`split ${t.shares.length} ways · your share ${money(myShare(t))}`);
  } else if (t.note && ["lent", "borrowed", "got_back", "paid_back"].includes(t.type)) bits.push(t.note);
  if (t.type === "due") return `${t.dir === "less" ? "Owes you less" : "Owes you more"} · no money moved`;
  if (t.type !== "adjust" && !(t.type === "expense" && t.paidBy && t.paidBy !== "me")) bits.push(t.type === "transfer" ? (t.mode === "online" ? "Online → Cash" : "Cash → Online") : t.mode === "cash" ? "Cash" : "Online");
  return bits.join(" · ");
}

/** Signed amount for list display (effect on my money). */
export function displayAmount(t) {
  if (t.type === "expense") return -(t.paidBy && t.paidBy !== "me" ? myShare(t) : t.amount);
  if (t.type === "transfer") return 0;
  if (t.type === "adjust") return t.amount;
  if (t.type === "due") return 0;
  return TYPES[t.type].sign * t.amount;
}
