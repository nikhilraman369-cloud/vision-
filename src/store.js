// Data layer: one JSON blob in localStorage, all balances derived from transactions.

const KEY = "kharcha.v1";

// `icon` names point at the drawn icon set in ui/icons.js
export const CATEGORIES = [
  { id: "food", label: "Food", icon: "food", color: "#ff9a52" },
  { id: "groceries", label: "Groceries", icon: "groceries", color: "#3dffa8" },
  { id: "transport", label: "Travel", icon: "transport", color: "#3df5ff" },
  { id: "bills", label: "Rent & Bills", icon: "bills", color: "#a98bff" },
  { id: "shopping", label: "Shopping", icon: "shopping", color: "#ff7ad1" },
  { id: "health", label: "Health", icon: "health", color: "#ff6f8a" },
  { id: "fun", label: "Fun", icon: "fun", color: "#ffd23d" },
  { id: "education", label: "Study", icon: "education", color: "#7aa2ff" },
  { id: "personal", label: "Personal", icon: "personal", color: "#c6ff3d" },
  { id: "other", label: "Other", icon: "other", color: "#a6a6bd" },
];

export const INCOME_CATEGORIES = [
  { id: "salary", label: "Salary", icon: "salary", color: "#3dffa8" },
  { id: "freelance", label: "Freelance", icon: "freelance", color: "#c6ff3d" },
  { id: "business", label: "Business", icon: "business", color: "#3df5ff" },
  { id: "gift", label: "Gift", icon: "gift", color: "#ff7ad1" },
  { id: "other_income", label: "Other", icon: "coins", color: "#a6a6bd" },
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

export const daysBetween = (a, b) => Math.round((new Date(b + "T12:00:00") - new Date(a + "T12:00:00")) / 86400000);

export const SCHEMA = 2;
export const BIRTHDAY_GOAL = { label: "₹5 lakh by my birthday", target: 500000, end: "2027-08-03", kind: "have" };

function defaults() {
  return {
    schema: SCHEMA,
    onboarded: false,
    settings: {
      name: "",
      openingCash: 0,
      openingOnline: 0,
      defaultMode: "online",
      voiceLang: "en-IN",
      speak: true,
      reminder: { on: false, time: "21:30" },
      lock: { on: false },
      upiId: "",
      backup: { on: true },
      goal: { ...BIRTHDAY_GOAL, start: todayStr() },
    },
    people: [],
    txns: [],
    recurring: [],
    closedDays: [],
    dictionary: { items: {}, fixes: [], macros: [] },
  };
}

/** Bring data saved by any older version (or an old backup file) up to date. */
export function migrate(raw) {
  const s = JSON.parse(JSON.stringify(raw || {}));
  if ((s.schema || 1) < 2) {
    // v2: the target is now ₹5,00,000 in hand by 3 August, and there is no AI key any more
    s.settings = { ...(s.settings || {}), goal: { ...BIRTHDAY_GOAL, start: todayStr() } };
    delete s.settings.ai;
    delete s.dictMode;
    delete s.version;
    // pauses while speaking could leave a stray dot in the note (". auto")
    const tidy = (n) => (typeof n === "string" ? n.replace(/^[\s.,]+|[\s.,]+$/g, "").replace(/\s+\.\s+/g, " ").replace(/^\p{L}/u, (c) => c.toUpperCase()) : n);
    for (const t of Array.isArray(s.txns) ? s.txns : []) if (t && t.note) t.note = tidy(t.note);
    if (s.dictionary?.items) s.dictionary.items = Object.fromEntries(Object.entries(s.dictionary.items).map(([k, v]) => [k.replace(/^[\s.,]+|[\s.,]+$/g, ""), v]).filter(([k]) => k));
    s.schema = 2;
  }
  const d = defaults();
  const st = s.settings || {};
  const settings = { ...d.settings, ...st };
  for (const k of ["reminder", "lock", "backup", "goal"]) settings[k] = { ...d.settings[k], ...(st[k] || {}) };
  return {
    ...d,
    ...s,
    settings,
    people: Array.isArray(s.people) ? s.people : [],
    txns: Array.isArray(s.txns) ? s.txns.filter((t) => t && t.id && t.type && t.date) : [],
    recurring: Array.isArray(s.recurring) ? s.recurring : [],
    closedDays: Array.isArray(s.closedDays) ? s.closedDays : [],
    dictionary: { ...d.dictionary, ...(s.dictionary || {}) },
  };
}

const hasStorage = typeof localStorage !== "undefined";
let state = load();
let lastJson = JSON.stringify(state);
const listeners = new Set();

function load() {
  if (!hasStorage) return defaults();
  try {
    localStorage.removeItem("kharcha.quotes");
    const raw = localStorage.getItem(KEY);
    return raw ? migrate(JSON.parse(raw)) : defaults();
  } catch (e) {
    // never silently throw away data we could not read: keep a copy aside
    try { localStorage.setItem(KEY + ".unreadable", localStorage.getItem(KEY) || ""); } catch {}
    console.error("load failed", e);
    return defaults();
  }
}

function persist() {
  lastJson = JSON.stringify(state);
  if (hasStorage) {
    try {
      localStorage.setItem(KEY, lastJson);
    } catch (e) {
      console.error("save failed", e);
      window.dispatchEvent(new CustomEvent("kh:save-failed"));
    }
  }
  listeners.forEach((fn) => fn(state));
}

export const getState = () => state;
export const subscribe = (fn) => (listeners.add(fn), () => listeners.delete(fn));

// Everything derived from the entries is computed once per change and then reused.
let version = 0;
let mutating = 0;
const memo = new Map();
export function cached(key, fn) {
  if (mutating) return fn();
  const hit = memo.get(key);
  if (hit && hit.version === version) return hit.value;
  const value = fn();
  if (memo.size > 200) memo.clear();
  memo.set(key, { version, value });
  return value;
}

export function update(mutator) {
  mutating++;
  try {
    mutator(state);
  } finally {
    mutating--;
    version++;
  }
  persist();
}

// ---------- undo ----------
let undoPoint = null;
/** Like update(), but the whole change can be taken back with undo(). */
export function updateWithUndo(mutator) {
  const before = lastJson;
  update(mutator);
  undoPoint = { before, version };
}
export const canUndo = () => !!undoPoint && undoPoint.version === version;
export function undo() {
  if (!canUndo()) return false;
  state = migrate(JSON.parse(undoPoint.before));
  undoPoint = null;
  version++;
  persist();
  return true;
}

export function replaceState(next) {
  state = migrate(next);
  undoPoint = null;
  version++;
  persist();
}

export function resetAll() {
  state = defaults();
  undoPoint = null;
  version++;
  persist();
}

// ---------- dictionary ----------
/** Remember "dosa" -> food etc. from entries the user saved (teach once, works forever). */
export function learnInto(s, drafts) {
  {
    for (const d of drafts) {
      if (d.type !== "expense" && d.type !== "income") continue;
      const note = (d.note || "").trim().toLowerCase();
      if (!note || note.split(/\s+/).length > 3 || /\d/.test(note)) continue;
      if (d.category === "other" || d.category === "other_income") continue;
      s.dictionary.items[note] = d.category;
    }
  }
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

/** How much one entry changes my net worth. */
export function netEffect(t) {
  const { acc, ppl } = effects(t);
  let v = acc.cash + acc.online;
  for (const k in ppl) v += ppl[k];
  return v;
}

export function totals() {
  return cached("totals", () => {
    let cash = Number(state.settings.openingCash) || 0;
    let online = Number(state.settings.openingOnline) || 0;
    const people = {};
    for (const t of state.txns) {
      const { acc, ppl } = effects(t);
      cash += acc.cash;
      online += acc.online;
      for (const k in ppl) people[k] = (people[k] || 0) + ppl[k];
    }
    let receivable = 0, payable = 0;
    for (const k in people) {
      people[k] = Math.round(people[k] * 100) / 100;
      if (people[k] > 0) receivable += people[k];
      else payable -= people[k];
    }
    const r = (v) => Math.round(v * 100) / 100;
    return { cash: r(cash), online: r(online), receivable: r(receivable), payable: r(payable), people, net: r(cash + online + receivable - payable) };
  });
}

/** All entries, oldest first. */
export function ascTxns() {
  return cached("asc", () => [...state.txns].sort((a, b) => (a.date === b.date ? (a.created || 0) - (b.created || 0) : a.date < b.date ? -1 : 1)));
}

export function sortedTxns(list) {
  if (!list) return cached("desc", () => [...ascTxns()].reverse());
  return [...list].sort((a, b) => (a.date === b.date ? (b.created || 0) - (a.created || 0) : a.date < b.date ? 1 : -1));
}

/** Per-day roll-up: { date: { spent, earned, net, items } } */
export function byDay() {
  return cached("byDay", () => {
    const out = {};
    for (const t of ascTxns()) {
      const d = (out[t.date] ||= { spent: 0, earned: 0, net: 0, items: [] });
      if (t.type === "expense") d.spent += myShare(t);
      if (t.type === "income") d.earned += t.amount;
      d.net += netEffect(t);
      d.items.push(t);
    }
    return out;
  });
}

export const spentOn = (date) => byDay()[date]?.spent || 0;
export const txnsOn = (date) => [...(byDay()[date]?.items || [])].reverse();

/** Net worth at the end of a day. */
export function netOn(date) {
  const table = cached("netTable", () => {
    let run = (Number(state.settings.openingCash) || 0) + (Number(state.settings.openingOnline) || 0);
    const days = byDay();
    const dates = Object.keys(days).sort();
    return { opening: run, dates, values: dates.map((d) => (run = Math.round((run + days[d].net) * 100) / 100)) };
  });
  let lo = 0, hi = table.dates.length - 1, ans = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (table.dates[mid] <= date) { ans = mid; lo = mid + 1; } else hi = mid - 1;
  }
  return ans < 0 ? table.opening : table.values[ans];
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
  if (d === addDays(t, 1)) return "Tomorrow";
  const dt = new Date(d + "T12:00:00");
  const sameYear = dt.getFullYear() === new Date().getFullYear();
  return dt.toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short", ...(sameYear ? {} : { year: "numeric" }) });
}

/** Short human description of a txn for lists. */
export function describe(t) {
  const p = t.personId && personById(t.personId);
  const pn = p ? p.name : "someone";
  switch (t.type) {
    case "expense":
    case "income": return t.note || catInfo(t.category).label;
    case "lent": return `Given to ${pn}`;
    case "borrowed": return `Taken from ${pn}`;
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
  const all = cached("statements", () => {
    const map = {};
    for (const t of ascTxns()) {
      const { ppl } = effects(t);
      for (const id in ppl) {
        if (!ppl[id]) continue;
        const lines = (map[id] ||= []);
        const balance = Math.round(((lines.length ? lines[lines.length - 1].balance : 0) + ppl[id]) * 100) / 100;
        lines.push({ t, date: t.date, delta: ppl[id], balance, reason: reasonFor(t, id) });
      }
    }
    return map;
  });
  const lines = all[personId] || [];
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
