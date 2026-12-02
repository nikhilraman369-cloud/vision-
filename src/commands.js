// Command-dictionary parser: fast, offline, predictable.
//
// Every entry starts with a command word ("purchased", "given", "split"...).
// A whole day can be said in one breath with no pauses or punctuation:
//   "purchased dosa 80 cash bought chocolates 300 given 500 to Sameer split 1200 rent between us"
// The text is cut wherever a command word appears, then each piece is read on its own.
//
// parseCommands(text, ctx) -> { entries: Draft[] }
// ctx = { today, people: [{name, roommate, balance}], defaultMode, items: {word: categoryId}, fixes: [{heard, meant}] }
import { wordsToDigits, findPeople, detectCategory, detectMode, detectDate, findAmounts, buildNote, NOT_NAMES, CATEGORY_WORDS } from "./parser.js";

/** The dictionary shown to the user. `kind` drives the parser. */
export const DICTIONARY = [
  { title: "Spent money", kind: "expense", words: ["purchased", "bought", "spent", "paid for", "paid"], examples: ["purchased dosa 80", "bought chocolates 300 cash", "spent 450 on petrol"], hint: "Or just say the item and amount: “chocolates 300”" },
  { title: "Earned money", kind: "income", words: ["earned", "received", "got", "salary", "credited"], examples: ["earned 15000 freelance", "received 5000 from client", "salary 32000"], hint: "“received … from” a person in your People list counts as them paying you back" },
  { title: "Gave money to someone", kind: "lent", words: ["given", "gave", "lent"], examples: ["given 300 to Rahul", "lent 1000 to Sameer cash"], hint: "They now owe you" },
  { title: "Took money from someone", kind: "borrowed", words: ["taken", "took", "borrowed"], examples: ["taken 500 from Aman", "borrowed 2000 from Priya"], hint: "You now owe them" },
  { title: "Someone paid you back", kind: "got_back", words: ["got back", "received back", "returned"], examples: ["got back 200 from Rahul", "Rahul returned 200"], hint: "" },
  { title: "You paid someone back", kind: "paid_back", words: ["paid back", "returned to"], examples: ["paid back 200 to Karan", "returned 500 to Priya"], hint: "" },
  { title: "Split a bill", kind: "split", words: ["split"], examples: ["split 400 between us", "split 900 dinner with Rahul and Aman", "split 1200 electricity paid by Karan"], hint: "“us”, “all” or no names = you + all roommates" },
  { title: "Change what someone owes", kind: "due", words: ["add", "increase", "reduce", "owes"], examples: ["add 200 to Divyansu for movie tickets", "reduce 100 from Divyansu for auto", "Divyansu owes 300 for pizza"], hint: "No money moves now — it just updates their due, with the reason" },
  { title: "Someone paid for you", kind: "owe", words: ["i owe", "paid by"], examples: ["I owe Karan 200 for pizza", "lunch 250 paid by Rahul"], hint: "" },
  { title: "Cash ↔ bank", kind: "transfer", words: ["withdrew", "deposited"], examples: ["withdrew 2000", "deposited 1000"], hint: "Withdrew = bank → cash" },
  { title: "Set your balance", kind: "balance", words: ["cash balance", "bank balance"], examples: ["cash balance 1500", "bank balance 18000"], hint: "Fixes the number to exactly what you say" },
];

export const MODIFIERS = [
  { title: "Payment mode", words: ["cash", "online · upi · gpay · card"], hint: "Not said = your default (Settings)" },
  { title: "Day", words: ["yesterday", "day before yesterday", "on monday"], hint: "Applies to everything after it" },
];

// phrase -> internal kind. Order matters: longer phrases first.
const PHRASES = [
  ["day before yesterday", null],
  ["got back", "got_back"], ["received back", "got_back"], ["gave back", "gave_back"], ["paid me back", "gave_back"], ["paid me", "gave_back"], ["sent me", "gave_back"],
  ["paid back", "paid_back"], ["returned to", "paid_back"], ["return to", "paid_back"],
  ["cash balance", "bal_cash"], ["wallet balance", "bal_cash"], ["bank balance", "bal_online"], ["online balance", "bal_online"], ["upi balance", "bal_online"], ["account balance", "bal_online"],
  ["i owe", "owe"], ["owes me", "owes"], ["paid for", "expense"],
  ["add", "due_add"], ["added", "due_add"], ["increase", "due_add"], ["increased", "due_add"],
  ["reduce", "due_less"], ["reduced", "due_less"], ["decrease", "due_less"], ["decreased", "due_less"], ["deduct", "due_less"], ["minus", "due_less"], ["subtract", "due_less"],
  ["purchased", "expense"], ["purchase", "expense"], ["bought", "expense"], ["buy", "expense"], ["spent", "expense"], ["spend", "expense"], ["expense", "expense"], ["kharcha", "expense"], ["paid", "paid"],
  ["received", "received"], ["receive", "received"], ["earned", "income"], ["earn", "income"], ["got", "income"], ["salary", "income"], ["income", "income"], ["credited", "income"],
  ["given", "lent"], ["gave", "gave"], ["give", "lent"], ["lent", "lent"], ["lend", "lent"], ["loaned", "lent"],
  ["taken", "borrowed"], ["took", "took"], ["take", "borrowed"], ["borrowed", "borrowed"], ["borrow", "borrowed"],
  ["returned", "returned"], ["owes", "owes"],
  ["split", "split"], ["splitted", "split"], ["divide", "split"], ["divided", "split"],
  ["withdrew", "withdraw"], ["withdraw", "withdraw"], ["withdrawn", "withdraw"], ["deposited", "deposit"], ["deposit", "deposit"],
].map(([p, k]) => [p.split(" "), k]);

// Kinds whose subject comes first: "Rahul returned 200", "Aman paid me 300"
const SUBJECT_FIRST = new Set(["returned", "gave_back", "gave", "took", "owes", "paid"]);
const COMMAND_WORDS = new Set(PHRASES.flatMap(([w]) => w));
const LINK_WORDS = new Set(["to", "from", "with", "by", "and", "between", "among", "for", "of"]);
const SPLIT_ALL = /\b(us|all|everyone|roommates|flatmates|all of us|everybody)\b/;
const NOTE_STRIP = /\b(add|added|increase|increased|reduce|reduced|decrease|decreased|deduct|minus|subtract|receivable|receivables|due|dues|account|received|receive|earned|earn|purchased|purchase|split|splitted|divide|divided|withdrew|withdraw|withdrawn|deposited|deposit|balance|expense|kharcha|got|credited|taken|loaned|owes|owe|between|among|amongst|us|all|everyone|roommates|by)\b/g;

function applyFixes(text, fixes = []) {
  let s = " " + text + " ";
  for (const f of fixes) {
    if (!f?.heard || !f?.meant) continue;
    const rx = new RegExp("(^|[^a-z0-9])" + f.heard.trim().replace(/[.*+?^${}()|[\]\\]/g, "\\$&").replace(/\s+/g, "\\s+") + "(?=[^a-z0-9]|$)", "gi");
    s = s.replace(rx, (_, pre) => pre + f.meant.trim());
  }
  return s.trim();
}

/** Tokenise keeping the original casing (helps spot names) and "." as a boundary. */
function tokenize(text) {
  return text
    .replace(/[,;!?]+/g, " , ")
    .replace(/\.(?!\d)/g, " . ")
    .split(/\s+/)
    .filter(Boolean)
    .map((raw) => ({ raw, w: raw.toLowerCase() }));
}

function matchPhrase(toks, i) {
  for (const [words, kind] of PHRASES) {
    let ok = true;
    for (let k = 0; k < words.length; k++) if (toks[i + k]?.w !== words[k]) { ok = false; break; }
    if (ok) return { len: words.length, kind, phrase: words.join(" ") };
  }
  return null;
}

function isNameToken(tok, ctx) {
  if (!tok) return false;
  const w = tok.w;
  if (/^\d/.test(w) || NOT_NAMES.has(w) || COMMAND_WORDS.has(w) || w.length < 3) return false;
  if (findPeople(w, ctx.people).length) return true;
  return /^[A-Z]/.test(tok.raw);
}

/** Cut the token stream into command segments. */
function segments(toks, ctx) {
  const segs = [];
  let cur = { kind: null, toks: [] };
  for (let i = 0; i < toks.length; ) {
    const m = matchPhrase(toks, i);
    // "paid by X" is a modifier, not a new command
    const isPaidBy = m && m.phrase === "paid" && toks[i + 1]?.w === "by";
    if (m && m.kind && !isPaidBy) {
      // pull a subject name that sits just before the command into the new segment
      let carry = [];
      if (SUBJECT_FIRST.has(m.kind) && cur.toks.length) {
        const prev = cur.toks[cur.toks.length - 1];
        const before = cur.toks[cur.toks.length - 2];
        if (isNameToken(prev, ctx) && !(before && LINK_WORDS.has(before.w))) carry = [cur.toks.pop()];
      }
      // words after a full stop belong to the next entry ("... petrol 200. today spent 50")
      let lead = [];
      const dot = cur.toks.map((t) => t.w).lastIndexOf(".");
      if (dot >= 0 && !cur.toks.slice(dot + 1).some((t) => /^\d/.test(t.w))) lead = cur.toks.splice(dot + 1);
      if (cur.toks.length || cur.kind) segs.push(cur);
      cur = { kind: m.kind, subject: carry[0]?.raw || null, toks: [...lead, ...carry, ...toks.slice(i, i + m.len)] };
      i += m.len;
    } else {
      const len = m ? m.len : 1;
      cur.toks.push(...toks.slice(i, i + len));
      i += len;
    }
  }
  if (cur.toks.length) segs.push(cur);

  // merge segments that carry no amount into a neighbour ("split between us", "salary", "atm")
  const text = (s) => s.toks.map((t) => t.w).join(" ");
  const out = [];
  for (const s of segs) {
    const has = findAmounts(text(s)).length > 0;
    if (has) {
      const prev = out[out.length - 1];
      if (prev && prev.pendingNoAmount) {
        // "got salary 30000" / "split dinner with rahul 900": earlier amount-less command leads
        prev.toks.push(...s.toks);
        prev.kind = prev.kind || s.kind;
        if (s.kind === "split") prev.split = true;
        prev.pendingNoAmount = false;
        continue;
      }
      out.push({ ...s });
    } else if (out.length && !out[out.length - 1].pendingNoAmount) {
      const prev = out[out.length - 1];
      prev.toks.push(...s.toks);
      if (s.kind === "split") prev.split = true;
      if (s.kind === "bal_cash" || s.kind === "bal_online") prev.kind = s.kind;
    } else if (out.length) {
      out[out.length - 1].toks.push(...s.toks);
    } else {
      out.push({ ...s, pendingNoAmount: true });
    }
  }
  return out.filter((s) => !s.pendingNoAmount || findAmounts(text(s)).length);
}

/** One segment may hold several amounts: "purchased dosa 80 chocolates 300". */
function subEntries(seg) {
  const toks = seg.toks;
  const words = toks.map((t) => t.w);
  let pos = 0;
  const starts = words.map((w) => { const st = pos; pos += w.length + 1; return st; });
  const amtIdx = findAmounts(words.join(" ")).map((a) => starts.indexOf(a.idx)).filter((i) => i >= 0);
  if (amtIdx.length <= 1) return [toks];
  // style: words between command and first amount => "item amount" style, else "amount item"
  const startContent = toks.findIndex((t) => !COMMAND_WORDS.has(t.w));
  const itemFirst = amtIdx[0] > Math.max(0, startContent) && !LINK_WORDS.has(words[amtIdx[0] - 1] || "");
  const TAIL = new Set(["rupees", "rupee", "rs", "only", "cash", "online", "upi", "gpay", "paytm", "phonepe", "card", "by", "via", "in", "through", "using"]);
  const parts = [];
  let start = 0;
  for (let k = 0; k < amtIdx.length - 1; k++) {
    const a = amtIdx[k], b = amtIdx[k + 1];
    let cut = -1;
    for (let j = a + 1; j < b; j++) if ([".", ",", "and", "then", "also", "next"].includes(words[j])) cut = j;
    if (cut < 0) {
      if (itemFirst) {
        cut = a + 1;
        while (cut < b && TAIL.has(words[cut])) cut++;
      } else {
        cut = b;
      }
    }
    parts.push(toks.slice(start, cut));
    start = cut;
  }
  parts.push(toks.slice(start));
  return parts.filter((p) => p.length);
}

function personsIn(text, ctx, { loose = false, links = "to|from|by" } = {}) {
  const known = findPeople(text, ctx.people).map((p) => ({ ...p }));
  const found = [...known];
  const knownSet = new Set(known.map((p) => p.name.toLowerCase()));
  const add = (w) => {
    if (!w || /^\d/.test(w) || NOT_NAMES.has(w) || COMMAND_WORDS.has(w) || w.length < 3) return;
    if (Object.values(CATEGORY_WORDS).some((list) => list.split(" ").includes(w))) return;
    if (findPeople(w, ctx.people).length) return;
    const name = w.charAt(0).toUpperCase() + w.slice(1);
    if (!knownSet.has(w)) { knownSet.add(w); found.push({ name, idx: text.indexOf(w), isNew: true, balance: 0 }); }
  };
  // names after linking words: "to sameer", "from priya", "with rahul and aman", "by karan"
  const rx = new RegExp("\\b(?:" + links + ")\\s+([a-z]+)", "g");
  let m;
  while ((m = rx.exec(text))) add(m[1]);
  if (loose && !found.length) {
    for (const w of text.split(/\s+/)) {
      if (!COMMAND_WORDS.has(w) && !/^\d/.test(w) && !NOT_NAMES.has(w)) { add(w); if (found.length) break; }
    }
  }
  return found.sort((a, b) => a.idx - b.idx);
}

function categoryFor(text, note, ctx, income = false) {
  const items = ctx.items || {};
  const n = (note || "").toLowerCase().trim();
  if (n && items[n]) return items[n];
  for (const w of n.split(/\s+/)) if (items[w]) return items[w];
  return detectCategory(text, income);
}

function noteFor(text, names) {
  return buildNote(text.replace(NOTE_STRIP, " "), names);
}

function draftFrom(seg, toks, ctx, carry) {
  const text = toks.map((t) => t.w).join(" ").replace(/\s+([.,])/g, "$1");
  const amts = findAmounts(text);
  if (!amts.length) return null;
  const amount = amts[0].value;
  const kind = seg.kind;
  const mode = detectMode(text, ctx.defaultMode);
  const date = detectDate(text, ctx.today);
  const base = { amount, mode, date: date || carry.date || ctx.today, note: "", category: "other", person: null, paidBy: null, split: null };
  if (date) carry.date = date;

  const subject = seg.subject ? findPeople(seg.subject.toLowerCase(), ctx.people)[0]?.name || seg.subject.charAt(0).toUpperCase() + seg.subject.slice(1) : null;
  const subjBal = subject ? findPeople(subject.toLowerCase(), ctx.people)[0]?.balance || 0 : 0;
  const personKinds = ["lent", "gave", "borrowed", "took", "got_back", "gave_back", "paid_back", "returned", "owes", "received", "paid", "owe", "due_add", "due_less"];
  const isSplit = kind === "split" || seg.split;
  const people = personsIn(text, ctx, {
    loose: personKinds.includes(kind) && kind !== "received" && kind !== "paid",
    links: isSplit ? "with|and|between|among|to" : personKinds.includes(kind) ? "to|from|of|in" : "__none__",
  });
  let person = subject || people[0]?.name || null;
  const personBal = subject ? subjBal : people[0]?.balance || 0;
  const knownPerson = subject || people.some((p) => !p.isNew) ? person : null;
  if (!person && carry.person && ["lent", "borrowed", "got_back", "paid_back"].includes(carry.kind) && carry.seg === seg) person = carry.person;
  const names = [subject, ...people.map((p) => p.name)].filter(Boolean);
  const note = noteFor(text, names);

  // "paid by Karan" anywhere makes it someone-else-paid
  const paidByM = /\bpaid by ([a-z]+)/.exec(text);
  const paidBy = paidByM ? findPeople(paidByM[1], ctx.people)[0]?.name || paidByM[1].charAt(0).toUpperCase() + paidByM[1].slice(1) : null;

  let d;
  const expense = () => ({ ...base, type: "expense", note, category: categoryFor(text, note, ctx), paidBy });
  switch (kind) {
    case "lent": d = { ...base, type: "lent", person, note }; break;
    case "borrowed": d = { ...base, type: "borrowed", person, note }; break;
    case "got_back": d = { ...base, type: "got_back", person, note }; break;
    case "paid_back": d = { ...base, type: "paid_back", person, note }; break;
    case "owes": d = { ...base, type: "due", dir: "add", person, note }; break;
    case "due_add": d = { ...base, type: "due", dir: "add", person, note }; break;
    case "due_less": d = { ...base, type: "due", dir: "less", person, note }; break;
    case "gave_back": d = { ...base, type: "got_back", person, note }; break;
    case "gave": d = subject ? { ...base, type: subjBal > 0 ? "got_back" : "borrowed", person, note } : { ...base, type: "lent", person, note }; break;
    case "took": d = subject ? { ...base, type: "lent", person, note } : { ...base, type: "borrowed", person, note }; break;
    case "returned": d = /\bto\b/.test(text) && !subject ? { ...base, type: "paid_back", person, note } : { ...base, type: "got_back", person, note }; break;
    case "owe": d = { ...expense(), paidBy: person, note: noteFor(text, names) }; break;
    case "received":
      d = knownPerson ? { ...base, type: "got_back", person: knownPerson, note } : { ...base, type: "income", note: noteFor(text, []), category: categoryFor(text, note, ctx, true) };
      break;
    case "income": d = { ...base, type: "income", note: noteFor(text, []), category: categoryFor(text, note, ctx, true) }; break;
    case "paid":
      if (subject) d = { ...expense(), paidBy: subject, note: noteFor(text, names) };
      else if (/\bto\s+[a-z]+/.test(text) && knownPerson) d = { ...base, type: personBal < 0 ? "paid_back" : "lent", person: knownPerson, note };
      else d = expense();
      break;
    case "withdraw": d = { ...base, type: "transfer", mode: "online", toMode: "cash", note: "Cash withdrawal" }; break;
    case "deposit": d = { ...base, type: "transfer", mode: "cash", toMode: "online", note: "Cash deposit" }; break;
    case "bal_cash": d = { ...base, type: "set_balance", mode: "cash" }; break;
    case "bal_online": d = { ...base, type: "set_balance", mode: "online" }; break;
    default: d = expense();
  }

  if (kind === "split" || seg.split) {
    d = { ...expense(), ...(d.type === "expense" ? d : {}) };
    const participants = people.map((p) => p.name).filter((n) => !paidBy || n.toLowerCase() !== paidBy.toLowerCase());
    const all = SPLIT_ALL.test(text) || !participants.length;
    d.split = { with: all ? "roommates" : participants, includeMe: !/\b(for them|not me|except me|without me)\b/.test(text) };
    d.paidBy = paidBy || (subject && kind === "paid" ? subject : null);
    d.note = noteFor(text, [...names, ...(paidBy ? [paidBy] : [])]);
    d.category = categoryFor(text, d.note, ctx);
  }
  if (["lent", "borrowed", "got_back", "paid_back"].includes(d.type)) {
    carry.person = d.person;
    carry.kind = d.type;
    carry.seg = seg;
  }
  return d;
}

export function parseCommands(input, ctx = {}) {
  const c = { today: ctx.today || new Date().toISOString().slice(0, 10), people: ctx.people || [], defaultMode: ctx.defaultMode || "online", items: ctx.items || {}, fixes: ctx.fixes || [] };
  const fixed = applyFixes(input || "", c.fixes);
  // keep original casing for name detection, digits for amounts
  const digits = wordsToDigits(fixed);
  const cased = mapCasing(fixed, digits);
  const toks = tokenize(cased);
  const entries = [];
  const carry = { date: null };
  for (const seg of segments(toks, c)) {
    for (const part of subEntries(seg)) {
      const d = draftFrom(seg, part, c, carry);
      if (d && d.amount > 0) entries.push(d);
    }
  }
  return { entries, transcript: input };
}

/** wordsToDigits lowercases; restore capitals on words that were capitalised in the original. */
function mapCasing(original, digits) {
  const caps = new Set((original.match(/\b[A-Z][a-z]+\b/g) || []).map((w) => w.toLowerCase()));
  return digits.replace(/\b[a-z]+\b/g, (w) => (caps.has(w) ? w.charAt(0).toUpperCase() + w.slice(1) : w));
}
