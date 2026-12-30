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
  { title: "Bills and income that repeat", kind: "repeat", words: ["every month", "every week"], examples: ["every month rent 9000 split between us on 5th", "every month salary 32000 on 1st", "every monday gym 200"], hint: "Kharcha reminds you on the day, and one tap logs it" },
  { title: "Money that's coming, bills to remember", kind: "expect", words: ["expecting", "remind me"], examples: ["expecting 15000 from Rohan on 10 January", "remind me to pay wifi 600 on 10th"], hint: "Counts in your ₹5 lakh forecast until it arrives" },
  { title: "Set your balance", kind: "balance", words: ["cash balance", "bank balance"], examples: ["cash balance 1500", "bank balance 18000"], hint: "Fixes the number to exactly what you say" },
];

/** Things you can say while listening that aren't entries. */
export const HANDSFREE = [
  { title: "Finish without touching", words: ["that's all", "save it"], hint: "“That's all” shows the list. “Save it” saves straight away" },
  { title: "Fix a slip", words: ["sorry"], hint: "“chai 20 sorry 30” counts as 30" },
  { title: "Change the list", words: ["change … to", "remove …", "undo"], hint: "“change dosa to 90”, “remove auto”, or “undo” after saving" },
  { title: "Ask your money", words: ["how much", "who owes me"], hint: "“how much did I spend on food this week”, “how much does Rahul owe me”, “am I on track”" },
];

export const MODIFIERS = [
  { title: "Payment mode", words: ["cash", "online · upi · gpay · card"], hint: "Not said = your default (Settings)" },
  { title: "Day", words: ["yesterday", "day before yesterday", "on monday"], hint: "Applies to everything after it" },
];

// phrase -> internal kind. Order matters: longer phrases first.
const PHRASES = [
  ["day before yesterday", null],
  ["every month", "repeat"], ["each month", "repeat"], ["monthly", "repeat"], ["every week", "repeat"], ["weekly", "repeat"],
  ["every monday", "repeat"], ["every tuesday", "repeat"], ["every wednesday", "repeat"], ["every thursday", "repeat"], ["every friday", "repeat"], ["every saturday", "repeat"], ["every sunday", "repeat"],
  ["i am expecting", "expect"], ["i'm expecting", "expect"], ["expecting", "expect"], ["expect", "expect"], ["will receive", "expect"], ["will get", "expect"], ["going to get", "expect"],
  ["remind me to pay", "remind"], ["remind me", "remind"], ["have to pay", "remind"], ["need to pay", "remind"],
  ["got back", "got_back"], ["received back", "got_back"], ["gave back", "handed_back"], ["given back", "handed_back"], ["give back", "handed_back"], ["paid me back", "gave_back"], ["paid me", "gave_back"], ["sent me", "gave_back"],
  ["paid back", "paid_back"], ["returned to", "paid_back"], ["return to", "paid_back"],
  ["cash balance", "bal_cash"], ["wallet balance", "bal_cash"], ["bank balance", "bal_online"], ["online balance", "bal_online"], ["upi balance", "bal_online"], ["account balance", "bal_online"],
  ["i owe", "owe"], ["owes me", "owes"], ["paid for", "paid"],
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
const SUBJECT_FIRST = new Set(["returned", "gave_back", "handed_back", "gave", "took", "owes", "paid"]);
const COMMAND_WORDS = new Set(PHRASES.flatMap(([w]) => w));
const LINK_WORDS = new Set(["to", "from", "with", "by", "and", "between", "among", "for", "of"]);
const SPLIT_ALL = /\b(us|all|everyone|roommates|flatmates|all of us|everybody)\b/;
const DATE_BITS = /\b(?:on\s+)?(?:the\s+)?\d{1,2}(?:st|nd|rd|th)\b(?:\s+(?:of\s+)?(?:january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept?|oct|nov|dec)\b)?|\b\d{1,2}\s+(?:january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept?|oct|nov|dec)\b|\b(?:january|february|march|april|may|june|july|august|september|october|november|december)\s+\d{1,2}(?:st|nd|rd|th)?\b|\b(?:day after tomorrow|tomorrow|next (?:week|month|sunday|monday|tuesday|wednesday|thursday|friday|saturday)|every (?:month|week|sunday|monday|tuesday|wednesday|thursday|friday|saturday)|each month|monthly|weekly)\b/g;
const NOTE_STRIP = /\b(both|everything|expecting|expect|will|receive|remind|going|need|add|added|increase|increased|reduce|reduced|decrease|decreased|deduct|minus|subtract|receivable|receivables|due|dues|account|received|receive|earned|earn|purchased|purchase|split|splitted|divide|divided|withdrew|withdraw|withdrawn|deposited|deposit|balance|expense|kharcha|got|credited|taken|loaned|owes|owe|between|among|amongst|us|all|everyone|roommates|by)\b/g;

/** "office day" -> everything the user said it stands for. */
function applyMacros(text, macros = []) {
  let s = " " + text + " ";
  for (const m of macros) {
    if (!m?.say || !m?.means) continue;
    const rx = new RegExp("(^|[^a-z0-9])" + m.say.trim().replace(/[.*+?^${}()|[\]\\]/g, "\\$&").replace(/\s+/g, "\\s+") + "(?=[^a-z0-9]|$)", "gi");
    s = s.replace(rx, (_, pre) => pre + " . " + m.means.trim() + " . ");
  }
  return s.trim();
}

const NUM = "\\d+(?:\\.\\d+)?";
const SLIP = new RegExp("\\b" + NUM + "(?:\\s+(?:rupees|rs))?\\s*,?\\s*(?:oh\\s+)?(?:no\\s+sorry|sorry|no\\s+wait|no\\s+no|i\\s+mean|i\\s+meant|actually|correction|no)\\s*,?\\s*(?:it's\\s+|its\\s+|it\\s+was\\s+)?(?=" + NUM + "\\b)", "g");

const COMMAND_START = "(?:purchased|bought|spent|paid|given|gave|lent|taken|took|borrowed|split|earned|received|got|yesterday|today|then|also)\\b";
const ORD = { first: 1, second: 2, third: 3, fourth: 4, fifth: 5, sixth: 6, seventh: 7, eighth: 8, ninth: 9, tenth: 10, eleventh: 11, twelfth: 12, fifteenth: 15, twentieth: 20 };

/** Clean-ups that need digits already in place. */
function tidy(text) {
  let s = text.replace(SLIP, "");
  // "between us 3", "between 4 of us", "between the 4 of us": a head count, not money
  const next = COMMAND_START + "|$|[.,]|and\\b|people\\b|friends\\b|roommates\\b|flatmates\\b";
  s = s.replace(new RegExp(`\\b(between|among|amongst|with) (?:all )?(us|all|everyone) ([2-9])(?: (?:people|friends|roommates|flatmates))?(?=\\s*(?:${next}))`, "gi"), "$1 $2 heads$3")
    .replace(/\b(between|among|amongst|with) (?:the |all )?([2-9]) of us\b/gi, "$1 us heads$2");
  s = s.replace(/\b(on|on the)\s+(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|eleventh|twelfth|fifteenth|twentieth)\b/gi, (_, on, w) => `${on} ${ORD[w.toLowerCase()]}th`);
  if (/\b(every|each) month\b|\bmonthly\b/i.test(s)) s = s.replace(/\b(on|on the)\s+(\d{1,2})\b(?!\s*(?:st|nd|rd|th|rupees|rs)\b)/gi, "$1 $2th");
  return s;
}

const MONTH_RX = /\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\s+(\d{1,2})(?:st|nd|rd|th)?\b/;
const MON3 = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"];
const DAYS = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"];
const fmtDay = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

/** Dates that lie ahead: "tomorrow", "on friday", "10th january", "on 5th". */
export function futureDate(text, today) {
  const base = new Date(today + "T12:00:00");
  const plus = (n) => { const d = new Date(base); d.setDate(d.getDate() + n); return fmtDay(d); };
  if (/\bday after tomorrow\b/.test(text)) return plus(2);
  if (/\btomorrow\b/.test(text)) return plus(1);
  if (/\btoday\b|\btonight\b/.test(text)) return today;
  const m = MONTH_RX.exec(text);
  if (m) {
    const day = +(m[1] || m[4]), mon = MON3.indexOf(m[2] || m[3]);
    let d = new Date(base.getFullYear(), mon, day, 12);
    if (d < base) d = new Date(base.getFullYear() + 1, mon, day, 12);
    return fmtDay(d);
  }
  const wd = /\b(sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b/.exec(text);
  if (wd) return plus((DAYS.indexOf(wd[1]) - base.getDay() + 7) % 7 || 7);
  const od = /\b(\d{1,2})(?:st|nd|rd|th)\b/.exec(text);
  if (od) {
    let d = new Date(base.getFullYear(), base.getMonth(), +od[1], 12);
    if (d < base) d = new Date(base.getFullYear(), base.getMonth() + 1, +od[1], 12);
    return fmtDay(d);
  }
  if (/\bnext week\b/.test(text)) return plus(7);
  if (/\bnext month\b/.test(text)) return fmtDay(new Date(base.getFullYear(), base.getMonth() + 1, 1, 12));
  return null;
}

function repeatFrom(text, kind, today) {
  const wd = /\bevery (sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b/.exec(text) || (/\bevery week\b|\bweekly\b/.test(text) && /\b(sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b/.exec(text));
  if (wd) return { every: "week", day: DAYS.indexOf(wd[1]) };
  if (/\bevery week\b|\bweekly\b/.test(text)) return { every: "week", day: new Date(today + "T12:00:00").getDay() };
  if (/\b(every|each) month\b|\bmonthly\b/.test(text)) {
    const od = /\b(\d{1,2})(?:st|nd|rd|th)\b/.exec(text);
    const day = od && +od[1] >= 1 && +od[1] <= 31 ? +od[1] : Number(today.slice(8));
    return { every: "month", day };
  }
  if (kind === "expect" || kind === "remind") {
    const b = new Date(today + "T12:00:00");
    b.setDate(b.getDate() + 7);
    return { every: "once", date: futureDate(text, today) || fmtDay(b) };
  }
  return null;
}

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

const HEADS = /^heads([2-9])$/;
const GROUP = new Set(["us", "all", "everyone", "everybody", "roommates", "flatmates", "my", "the", "of", "me", "and", ","]);
/** "between us", "with Rahul and Aman": how many words after "split" say who shares it. 0 when nothing does. */
function shareWords(toks, i, ctx) {
  let j = i;
  while (["equally", "it", "this", "that", "bill"].includes(toks[j]?.w)) j++;
  if (!["between", "among", "amongst", "with"].includes(toks[j]?.w)) return 0;
  const first = ++j;
  while (toks[j] && (GROUP.has(toks[j].w) || HEADS.test(toks[j].w) || isNameToken(toks[j], ctx))) j++;
  while (j > first && ["and", ",", "my", "the", "of"].includes(toks[j - 1].w)) j--;
  return j > first ? j - i : 0;
}

/** Cut the token stream into command segments. */
function segments(toks, ctx) {
  const segs = [];
  let cur = { kind: null, toks: [] };
  for (let i = 0; i < toks.length; ) {
    const m = matchPhrase(toks, i);
    // "paid by X" is a modifier, not a new command
    const isPaidBy = m && m.phrase === "paid" && toks[i + 1]?.w === "by";
    // "sabji 400 split between us milk 60": here the split belongs to the sabji just said, and milk is new
    if (m?.kind === "split" && findAmounts(cur.toks.map((t) => t.w).join(" ")).length) {
      const n = shareWords(toks, i + m.len, ctx);
      const after = toks[i + m.len + n];
      const total = findAmounts(cur.toks.map((t) => t.w).join(" ")).pop()?.value;
      const shared = toks.slice(i + m.len, i + m.len + n);
      const roomies = ctx.people.filter((x) => x.roommate).length;
      const heads = 1 + (shared.some((t) => ["us", "all", "everyone", "everybody", "roommates", "flatmates"].includes(t.w)) ? roomies : shared.filter((t) => isNameToken(t, ctx)).length);
      const isShare = after && /^\d/.test(after.w) && Math.abs(parseFloat(after.w) - total / heads) <= 1;
      if (n && (isShare || !(after && /^\d/.test(after.w)))) {
        if (isShare) {
          let k = i + m.len + n;
          toks.splice(k, 1);
          while (["each", "rupees", "rs", "per", "person", "only"].includes(toks[k]?.w)) toks.splice(k, 1);
        }
        cur.toks.push(...toks.slice(i, i + m.len + n));
        cur.split = true;
        const kind = ["expense", "paid"].includes(cur.kind) ? "expense" : null;
        segs.push(cur);
        cur = { kind, toks: [] };
        i += m.len + n;
        continue;
      }
    }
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
  if (cur.toks.some((t) => !["and", ",", ".", "then", "also"].includes(t.w))) segs.push(cur);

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
        prev.kind = prev.kind && prev.kind !== "repeat" ? prev.kind : s.kind || prev.kind;
        if (s.subject) prev.subject = prev.subject || s.subject;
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

const FAMILY = new Set("mom mummy mum maa dad papa bhaiya didi uncle aunty brother sister".split(" "));
function personsIn(text, ctx, { loose = false, links = "to|from|by" } = {}) {
  const known = findPeople(text, ctx.people).map((p) => ({ ...p }));
  const found = [...known];
  const knownSet = new Set(known.map((p) => p.name.toLowerCase()));
  const add = (w) => {
    if (!w || /^\d/.test(w) || (NOT_NAMES.has(w) && !FAMILY.has(w)) || COMMAND_WORDS.has(w) || w.length < 3) return;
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

/** "back" as in money returning: "gave 200 back to", "got it back", not "back cover". */
const MONEY_BACK = /\bback\b(?=\s*(?:$|[.,]|\d|(?:to|from|me|my|the|in|by|on|via|through|cash|online|upi|gpay|rupees|rs|for|today|yesterday|and)\b))/;
const esc = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

function noteFor(text, names) {
  return buildNote(text.replace(DATE_BITS, " ").replace(NOTE_STRIP, " ").replace(/\bheads\d\b/g, " "), names);
}

function draftFrom(seg, toks, ctx, carry, split) {
  const text = toks.map((t) => t.w).join(" ").replace(/\s+([.,])/g, "$1");
  const amts = findAmounts(text);
  if (!amts.length) return null;
  const amount = amts[0].value;
  const kind = seg.kind;
  const mode = detectMode(text, ctx.defaultMode);
  const date = detectDate(text, ctx.today);
  const repeat = repeatFrom(text, kind, ctx.today);
  const base = { amount, mode, date: repeat ? ctx.today : date || carry.date || ctx.today, note: "", category: "other", person: null, paidBy: null, split: null };
  if (date && !repeat) carry.date = date;

  const subject = seg.subject ? findPeople(seg.subject.toLowerCase(), ctx.people)[0]?.name || seg.subject.charAt(0).toUpperCase() + seg.subject.slice(1) : null;
  const subjBal = subject ? findPeople(subject.toLowerCase(), ctx.people)[0]?.balance || 0 : 0;
  const personKinds = ["lent", "gave", "borrowed", "took", "got_back", "gave_back", "handed_back", "paid_back", "returned", "owes", "received", "paid", "owe", "due_add", "due_less", "expect"];
  const isSplit = split;
  const people = personsIn(text, ctx, {
    loose: personKinds.includes(kind) && kind !== "received" && kind !== "paid" && kind !== "expect",
    links: kind === "income" && MONEY_BACK.test(text) ? "from" : isSplit ? "with|and|between|among|to" : personKinds.includes(kind) ? "to|from|of|in" : "__none__",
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

  // "got 300 back from Aman", "gave 200 back to Karan"
  const back = person && names.reduce((t, n) => t.replace(new RegExp(`\\b${esc(n.toLowerCase())}\\b`, "g"), " "), text).match(MONEY_BACK);
  let d;
  const expense = () => ({ ...base, type: "expense", note, category: categoryFor(text, note, ctx), paidBy });
  switch (kind) {
    case "lent": d = { ...base, type: back ? "paid_back" : "lent", person, note }; break;
    case "borrowed": d = { ...base, type: "borrowed", person, note }; break;
    case "got_back": d = { ...base, type: "got_back", person, note }; break;
    case "paid_back": d = { ...base, type: "paid_back", person, note }; break;
    case "owes": d = { ...base, type: "due", dir: "add", person, note }; break;
    case "due_add": d = { ...base, type: "due", dir: "add", person, note }; break;
    case "due_less": d = { ...base, type: "due", dir: "less", person, note }; break;
    case "handed_back": d = { ...base, type: subject ? "got_back" : "paid_back", person, note }; break;
    case "gave_back": d = { ...base, type: "got_back", person, note }; break;
    case "gave": d = subject ? { ...base, type: subjBal > 0 || back ? "got_back" : "borrowed", person, note } : { ...base, type: back ? "paid_back" : "lent", person, note }; break;
    case "took": d = subject ? { ...base, type: "lent", person, note } : { ...base, type: "borrowed", person, note }; break;
    case "returned": d = /\bto\b/.test(text) && !subject ? { ...base, type: "paid_back", person, note } : { ...base, type: "got_back", person, note }; break;
    case "owe": d = { ...expense(), paidBy: person, note: noteFor(text, names) }; break;
    case "received":
      d = knownPerson ? { ...base, type: "got_back", person: knownPerson, note } : { ...base, type: "income", note: noteFor(text, []), category: categoryFor(text, note, ctx, true) };
      break;
    case "expect":
      d = knownPerson && personBal > 0 ? { ...base, type: "got_back", person: knownPerson, note } : { ...base, type: "income", note: noteFor(text, []), category: categoryFor(text, note, ctx, true) };
      break;
    case "income": d = back ? { ...base, type: "got_back", person, note } : { ...base, type: "income", note: noteFor(text, []), category: categoryFor(text, note, ctx, true) }; break;
    case "paid":
      if (subject) d = { ...expense(), paidBy: subject, note: noteFor(text, names) };
      else if (back) d = { ...base, type: "paid_back", person, note };
      else if (/\bto\s+[a-z]+/.test(text) && knownPerson) d = { ...base, type: personBal < 0 ? "paid_back" : "lent", person: knownPerson, note };
      else d = expense();
      break;
    case "withdraw": d = { ...base, type: "transfer", mode: "online", toMode: "cash", note: "Cash withdrawal" }; break;
    case "deposit": d = { ...base, type: "transfer", mode: "cash", toMode: "online", note: "Cash deposit" }; break;
    case "bal_cash": d = { ...base, type: "set_balance", mode: "cash" }; break;
    case "bal_online": d = { ...base, type: "set_balance", mode: "online" }; break;
    default: d = expense();
  }

  if (isSplit) {
    d = { ...expense(), ...(d.type === "expense" ? d : {}) };
    const participants = people.map((p) => p.name).filter((n) => !paidBy || n.toLowerCase() !== paidBy.toLowerCase());
    const all = SPLIT_ALL.test(text) || !participants.length;
    d.split = { with: all ? "roommates" : participants, includeMe: !/\b(for them|not me|except me|without me)\b/.test(text) };
    // "between us 3" when four of us live here: worth a second look
    const said = +(/\bheads([2-9])\b/.exec(text)?.[1] || 0);
    const roomies = ctx.people.filter((x) => x.roommate).length;
    if (all && said && roomies && said !== roomies + 1) d.unsure = true;
    d.paidBy = paidBy || (subject && kind === "paid" ? subject : null);
    d.note = noteFor(text, [...names, ...(paidBy ? [paidBy] : [])]);
    d.category = categoryFor(text, d.note, ctx);
  }
  if (repeat) d.repeat = repeat;
  if (["lent", "borrowed", "got_back", "paid_back"].includes(d.type)) {
    carry.person = d.person;
    carry.kind = d.type;
    carry.seg = seg;
  }
  return d;
}

export function parseCommands(input, ctx = {}) {
  const c = { today: ctx.today || fmtDay(new Date()), people: ctx.people || [], defaultMode: ctx.defaultMode || "online", items: ctx.items || {}, fixes: ctx.fixes || [], macros: ctx.macros || [] };
  const fixed = applyMacros(applyFixes(stripEnding(input || "").text, c.fixes), c.macros);
  // keep original casing for name detection, digits for amounts
  const digits = tidy(wordsToDigits(fixed));
  const cased = mapCasing(fixed, digits);
  const toks = tokenize(cased);
  const entries = [];
  const carry = { date: null };
  for (const seg of segments(toks, c)) {
    const parts = subEntries(seg);
    const words = seg.toks.map((t) => t.w).join(" ");
    // a split said at the end is for the last thing, unless I say "all split"
    const splitAll = seg.kind === "split" || /\b(?:all|both|everything)\b[\s,.]*(?:of (?:it|them|this) )?split\b|\bsplit (?:all|both|everything)\b/.test(words);
    const allMode = /\b(?:all|both|everything)(?: of (?:it|them|this))?(?: (?:in|by|on|through|via))? (cash|online|upi|gpay|phonepe|paytm|card)\b/.exec(words)?.[1];
    parts.forEach((part, i) => {
      const d = draftFrom(seg, part, c, carry, splitAll ? seg.kind === "split" || !!seg.split : !!seg.split && i === parts.length - 1);
      if (!d || !(d.amount > 0)) return;
      if (allMode && d.type !== "transfer" && d.type !== "set_balance") d.mode = allMode === "cash" ? "cash" : "online";
      entries.push(d);
    });
  }
  return { entries, transcript: input };
}

/**
 * "... that's all" / "... save it" at the end of a sentence finishes hands-free.
 * A bare "done" or "save" only counts when the entry before it is complete ("chai 20 done"),
 * so "painting done 500" isn't cut short.
 */
export function stripEnding(text) {
  const lead = "[\\s,.]*\\b(?:(?:and|now|please|ok|okay)\\s+)*";
  const tail = "[\\s.!]*$";
  const after = "(?<=(?:\\d|\\b(?:rupees|cash|online|upi|gpay|us|all|everyone|roommates))[\\s,.]*(?:(?:and|ok|okay)\\s+)*)";
  const save = new RegExp(`${lead}(?:save it|save all|save them|save everything|save this|save now)${tail}|${after}\\bsave${tail}`, "i");
  const done = new RegExp(`${lead}(?:that's all|thats all|that is all|that's it|thats it|that is it|i'm done|i am done|all done)${tail}|${after}\\b(?:done|finished|finish)${tail}`, "i");
  const clean = (t) => t.replace(/[\s,.]*(?:\b(?:and|ok|okay)\s*)*$/i, "");
  if (save.test(text)) return { text: clean(text.replace(save, "").replace(done, "")), end: "save" };
  if (done.test(text)) return { text: clean(text.replace(done, "")), end: "done" };
  return { text, end: null };
}

const PERSON_TYPES = ["lent", "borrowed", "got_back", "paid_back", "due"];

/** How much sense a sentence makes as money entries. Used to pick between things the phone may have heard. */
export function sense(text, ctx = {}) {
  const { entries } = parseCommands(text, ctx);
  let score = 0;
  for (const e of entries) {
    score += 2;
    if (e.note && ((ctx.items || {})[e.note.toLowerCase()] || (e.category && !/^other/.test(e.category)))) score += 1;
    if (PERSON_TYPES.includes(e.type)) score += e.person ? ((ctx.people || []).some((p) => p.name.toLowerCase() === e.person.toLowerCase()) ? 1.5 : 0.25) : -1;
  }
  return score;
}

/** The recogniser offers several guesses, best first. Prefer a later one only if it clearly makes more sense. */
export function bestGuess(guesses, ctx = {}) {
  const list = (guesses || []).filter((g) => g && g.trim());
  if (list.length <= 1) return list[0] || "";
  let best = list[0], top = sense(list[0], ctx) + 0.9;
  for (const g of list.slice(1)) {
    const v = sense(g, ctx);
    if (v > top) { top = v; best = g; }
  }
  return best;
}

/** Spoken edits to a list that hasn't been saved yet. Returns null when the sentence isn't an edit. */
export function applyEdit(text, drafts) {
  const flat = (x) => " " + x.toLowerCase().replace(/[,!?]+|\.(?!\d)/g, " ").replace(/\s+/g, " ").trim() + " ";
  const t = flat(wordsToDigits(text || ""));
  const find = (what) => {
    const w = what.replace(/\b(the|entry|one|item|amount|of|for)\b/g, " ").replace(/\s+/g, " ").trim();
    if (!w || w === "last") return drafts.length - 1;
    for (let i = drafts.length - 1; i >= 0; i--) {
      const hay = [drafts[i].note, drafts[i].person, drafts[i].category].filter(Boolean).join(" ").toLowerCase();
      if (hay && w.split(" ").every((x) => hay.includes(x))) return i;
    }
    return -1;
  };
  let m = /^ (?:please )?(?:change|make|set|correct|update) (.+?) (?:to|as|is) (\d+(?:\.\d+)?)(?: rupees)? $/.exec(t);
  if (m) {
    const i = find(m[1]);
    if (i < 0) return { drafts, message: `Couldn't find “${m[1]}” in the list`, failed: true };
    const next = drafts.map((d, k) => (k === i ? { ...d, amount: Number(m[2]) } : d));
    return { drafts: next, index: i, message: `${next[i].note || next[i].person || "Last one"} is now ₹${m[2]}` };
  }
  m = /^ (?:please )?(?:remove|delete|cancel) (.+?) $/.exec(flat(text || ""));
  if (m && !/\d/.test(m[1])) {
    const i = find(m[1]);
    if (i < 0) return { drafts, message: `Couldn't find “${m[1]}” in the list`, failed: true };
    return { drafts: drafts.filter((_, k) => k !== i), message: `Removed ${drafts[i].note || drafts[i].person || "the last one"}` };
  }
  return null;
}

export const isUndo = (text) => /^\s*(?:please\s+)?(?:undo|undo that|undo last|undo it|undo the last (?:one|entry))\W*$/i.test(text || "");

/** wordsToDigits lowercases; restore capitals on words that were capitalised in the original. */
function mapCasing(original, digits) {
  const caps = new Set((original.match(/\b[A-Z][a-z]+\b/g) || []).map((w) => w.toLowerCase()));
  return digits.replace(/\b[a-z]+\b/g, (w) => (caps.has(w) ? w.charAt(0).toUpperCase() + w.slice(1) : w));
}
