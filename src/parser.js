// Offline natural-language parser for spoken/typed money entries.
// Pure module (no DOM) so it can be unit-tested with node --test.
//
// parse(text, ctx) -> { entries: Draft[] }
// Draft = { type, amount, mode, toMode?, category, note, person, paidBy, split, date }
//   type: expense | income | lent | borrowed | got_back | paid_back | transfer | set_balance
//   split: null | { with: string[] | "roommates", includeMe: boolean }
// ctx = { today: "YYYY-MM-DD", people: [{ name, roommate, balance }], defaultMode: "cash" | "online" }

const ONES = { zero: 0, one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19 };
const TENS = { twenty: 20, thirty: 30, forty: 40, fourty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90 };
const MULT = { hundred: 100, thousand: 1000, k: 1000, grand: 1000, lakh: 1e5, lakhs: 1e5, lac: 1e5, lacs: 1e5, lack: 1e5, crore: 1e7, crores: 1e7 };

export const CATEGORY_WORDS = {
  food: "food lunch dinner breakfast brunch snack snacks chai tea coffee juice swiggy zomato restaurant hotel dhaba canteen mess tiffin pizza burger biryani samosa maggi momos momo dosa idli paratha thali sandwich icecream ice-cream cake sweets mithai pani puri golgappa vada pav rolls roll shawarma kfc mcdonalds dominos starbucks cafe eating ate meal meals beverages cold drink coke pepsi water bottle lassi chips biscuit",
  groceries: "grocery groceries vegetables veggies sabzi sabji milk curd paneer eggs egg bread fruits fruit ration atta rice dal oil sugar blinkit zepto bigbasket instamart dmart kirana supermarket",
  transport: "auto rickshaw uber ola rapido metro bus petrol diesel fuel cab taxi train ticket tickets flight parking toll travel bike service fastag",
  bills: "rent electricity light wifi internet broadband recharge mobile phone water gas cylinder maid bai cook bill bills emi maintenance society dth subscription insurance",
  shopping: "amazon flipkart myntra meesho ajio clothes shirt tshirt t-shirt jeans shoes shopping bag watch gadget headphones earphones charger cable",
  health: "medicine medicines doctor pharmacy hospital clinic tablets test gym protein health checkup dentist",
  fun: "movie movies netflix spotify prime hotstar game games party drinks beer alcohol outing trip concert club bowling",
  education: "course books book fees fee exam college tuition class udemy stationery pen notebook printout xerox",
  personal: "haircut salon barber grooming shaving cosmetics skincare perfume laundry ironing dhobi",
};
const INCOME_WORDS = {
  salary: "salary stipend paycheck wages",
  freelance: "freelance freelancing client project gig commission editing video design",
  business: "business sale sales sold profit revenue order orders",
  gift: "gift birthday shagun gifted",
};

const CASH_RX = /\b(cash|in hand|nakad|wallet|hand cash)\b/;
const ONLINE_RX = /\b(online|upi|gpay|g pay|google pay|phonepe|phone pe|paytm|card|debit card|credit card|net ?banking|bank|account|transferred|transfer|neft|imps|bhim|qr|scan(ned)?)\b/;

export const STOP = new Set("i me my mine we us our you he she they it a an the of to for from on in at by via with using and or but so then also just only some today yesterday tonight morning evening night afternoon spent spend spending paid pay paying bought buy buying purchased purchase got get gave give given took take rupees rupee rs inr bucks money amount worth cost costs costed around about approx approximately was were is are am be been had have has did do done for my mode cash online upi gpay paytm phonepe card bank account via through using total of on worth back that this those these".split(" "));
export const NOT_NAMES = new Set([...STOP, ..."roommates roommate flatmates flatmate everyone all friends friend room flat home house mom dad mummy papa client boss office shop shopkeeper store market vendor guy uncle aunty bhaiya didi each split splitting share shared between among amongst ways people loan borrow borrowed lent lend return returned received receive salary income receivable receivables due dues add increase reduce decrease".split(" ")]);
for (const k of Object.values(CATEGORY_WORDS)) for (const w of k.split(" ")) NOT_NAMES.add(w);
for (const k of Object.values(INCOME_WORDS)) for (const w of k.split(" ")) NOT_NAMES.add(w);

const WEEKDAYS = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"];
const MONTHS = ["january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"];
const MONTH_SHORT = MONTHS.map((m) => m.slice(0, 3));

// ---------- number words → digits ----------
export function wordsToDigits(input) {
  let s = " " + input.toLowerCase() + " ";
  s = s.replace(/₹\s*/g, " ").replace(/(\d),(?=\d)/g, "$1");
  s = s.replace(/\brs\.?(?=\s|\d)/g, " ").replace(/\binr\b/g, " ");
  s = s.replace(/(\d)\s*(k|l|lakh|lakhs|lac|cr)\b/g, "$1 $2");
  s = s.replace(/(\d)(rs|rupees|bucks)\b/g, "$1 $2");
  s = s.replace(/[!?]/g, " . ").replace(/([,;])/g, " $1 ");
  s = s.replace(/(\d)\.(?!\d)/g, "$1 . ").replace(/\.(\s)/g, " .$1");
  const toks = s.split(/\s+/).filter(Boolean);
  const out = [];
  let i = 0;
  const isNumTok = (t) => t != null && (/^\d+(\.\d+)?$/.test(t) || t in ONES || t in TENS);
  while (i < toks.length) {
    const r = readNumber(toks, i, isNumTok);
    if (r) {
      out.push(String(r.value));
      i = r.next;
    } else {
      out.push(toks[i]);
      i++;
    }
  }
  return out.join(" ").replace(/\s+\./g, ".").replace(/\s+,/g, ",").trim();
}

function readNumber(toks, start, isNumTok) {
  let total = 0, current = 0, any = false, last = null, j = start;
  // "a hundred", "a thousand", "a lakh"
  if (toks[j] === "a" && toks[j + 1] in MULT && toks[j + 1] !== "k") {
    current = 1; any = true; last = "val"; j++;
  }
  const valueLike = (l) => l === "val" || l === "val1" || l === "tens";
  for (; j < toks.length; j++) {
    const t = toks[j];
    if (/^\d+(\.\d+)?$/.test(t)) {
      if (valueLike(last)) break;
      if (last === "mult" && Number(t) >= 1000) break;
      current += Number(t); any = true; last = "val";
    } else if (t in ONES) {
      const v = ONES[t];
      if (last === "tens" && v < 10) { current += v; last = "val"; continue; }
      if (valueLike(last)) break;
      current += v; any = true; last = v < 10 ? "val1" : "val";
    } else if (t in TENS) {
      const v = TENS[t];
      // "two fifty" -> 250, "one twenty five" -> 125 (Indian price-speak)
      if (last === "val1" && current < 10 && total === 0) { current = current * 100 + v; last = "tens"; continue; }
      if (valueLike(last)) break;
      current += v; any = true; last = "tens";
    } else if (any && t in MULT) {
      const m = MULT[t];
      if (m === 100) { current = (current || 1) * 100; last = "hund"; }
      else { total += (current || 1) * m; current = 0; last = "mult"; }
    } else if (any && t === "and" && (last === "hund" || last === "mult") && isNumTok(toks[j + 1])) {
      continue;
    } else break;
  }
  if (!any) return null;
  return { value: Math.round((total + current) * 100) / 100, next: j };
}

// ---------- helpers ----------
const esc = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

function lev(a, b) {
  if (a === b) return 0;
  const m = a.length, n = b.length;
  if (!m || !n) return m || n;
  let prev = Array.from({ length: n + 1 }, (_, i) => i);
  for (let i = 1; i <= m; i++) {
    const cur = [i];
    for (let j = 1; j <= n; j++) cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    prev = cur;
  }
  return prev[n];
}

// simple phonetic squash so "rahool" ~ "rahul", "aman" ~ "amaan", "sweety" stays distinct
function squash(w) {
  return w.toLowerCase().replace(/oo|ou/g, "u").replace(/(.)\1+/g, "$1").replace(/ee|ea|ie/g, "i").replace(/ph/g, "f").replace(/w/g, "v").replace(/z/g, "j").replace(/h(?![aeiou])/g, "").replace(/y$/g, "i");
}

/** Find known people mentioned in text. Returns [{name, idx}] in order. */
export function findPeople(text, people) {
  const found = [];
  const words = [];
  const rx = /[a-z]+/g;
  let m;
  while ((m = rx.exec(text))) words.push({ w: m[0], idx: m.index });
  for (const p of people) {
    const parts = p.name.toLowerCase().split(/\s+/);
    const first = parts[0];
    let hit = null;
    // exact full-name or first-name match
    const full = new RegExp("\\b" + esc(p.name.toLowerCase()) + "\\b").exec(text);
    if (full) hit = full.index;
    if (hit == null) {
      for (const { w, idx } of words) {
        if (NOT_NAMES.has(w) && w !== first) continue;
        if (w === first) { hit = idx; break; }
        if (first.length >= 4 && w.length >= 3 && (lev(w, first) <= 1 || squash(w) === squash(first))) { hit = idx; break; }
        if (w.replace(/s$/, "") === first || w.replace(/'s$/, "") === first) { hit = idx; break; }
      }
    }
    if (hit != null) found.push({ name: p.name, idx: hit, roommate: !!p.roommate, balance: p.balance || 0 });
  }
  return found.sort((a, b) => a.idx - b.idx);
}

export function guessUnknownName(text) {
  const pats = [
    /\b(?:lent|gave|give|given|sent|transferred|paid back|returned|repaid|owe|loaned)\s+(?:to\s+)?([a-z]{3,})\b/,
    /\b(?:borrowed|took|taken|got|received|collected|loan)\s+(?:\d+\s+)?(?:rupees\s+)?(?:back\s+)?from\s+([a-z]{3,})\b/,
    /\bfrom\s+([a-z]{3,})\b/,
    /\bto\s+([a-z]{3,})\b/,
    /\b([a-z]{3,})\s+(?:owes|returned|paid me|gave me|sent me|repaid|transferred me)\b/,
  ];
  for (const rx of pats) {
    const m = rx.exec(text);
    if (m && !NOT_NAMES.has(m[1]) && !/^\d/.test(m[1])) return { name: m[1].charAt(0).toUpperCase() + m[1].slice(1), idx: m.index + m[0].lastIndexOf(m[1]), roommate: false, balance: 0, isNew: true };
  }
  return null;
}

function hasWord(text, list) {
  for (const w of list.split(" ")) if (new RegExp("\\b" + esc(w) + "\\b").test(text)) return true;
  return false;
}

export function detectCategory(text, income = false) {
  const map = income ? INCOME_WORDS : CATEGORY_WORDS;
  for (const [id, words] of Object.entries(map)) if (hasWord(text, words)) return id;
  return income ? "other_income" : "other";
}

export function detectMode(text, fallback) {
  const c = CASH_RX.test(text), o = ONLINE_RX.test(text);
  if (c && !o) return "cash";
  if (o && !c) return "online";
  if (c && o) return text.search(CASH_RX) < text.search(ONLINE_RX) ? "cash" : "online";
  return fallback;
}

export function detectDate(text, today) {
  const base = new Date(today + "T12:00:00");
  const fmt = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
  const shift = (n) => { const d = new Date(base); d.setDate(d.getDate() + n); return fmt(d); };
  if (/\bday before yesterday\b/.test(text)) return shift(-2);
  if (/\byesterday\b|\blast night\b/.test(text)) return shift(-1);
  if (/\btoday\b|\bthis morning\b|\btonight\b/.test(text)) return today;
  const wd = /\b(?:on |last |this )?(sunday|monday|tuesday|wednesday|thursday|friday|saturday)\b/.exec(text);
  if (wd) {
    const target = WEEKDAYS.indexOf(wd[1]);
    let diff = base.getDay() - target;
    if (diff <= 0) diff += 7;
    return shift(-diff);
  }
  const dm = /\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?([a-z]{3,9})\b/.exec(text) || /\b([a-z]{3,9})\s+(\d{1,2})(?:st|nd|rd|th)\b/.exec(text);
  if (dm) {
    let day, mon;
    if (/^\d/.test(dm[1])) { day = +dm[1]; mon = dm[2]; } else { day = +dm[2]; mon = dm[1]; }
    let mi = MONTHS.indexOf(mon);
    if (mi < 0) mi = MONTH_SHORT.indexOf(mon.slice(0, 3));
    if (mi >= 0 && day >= 1 && day <= 31) {
      let d = new Date(base.getFullYear(), mi, day, 12);
      if (d > base) d = new Date(base.getFullYear() - 1, mi, day, 12);
      return fmt(d);
    }
  }
  const od = /\bon (?:the )?(\d{1,2})(?:st|nd|rd|th)\b/.exec(text);
  if (od) {
    let d = new Date(base.getFullYear(), base.getMonth(), +od[1], 12);
    if (d > base) d = new Date(base.getFullYear(), base.getMonth() - 1, +od[1], 12);
    return fmt(d);
  }
  return null;
}

// Find amounts (numeric tokens that are money, not counts/dates).
export function findAmounts(text) {
  const res = [];
  const rx = /\b\d+(?:\.\d+)?\b/g;
  let m;
  while ((m = rx.exec(text))) {
    const after = text.slice(m.index + m[0].length, m.index + m[0].length + 22);
    const before = text.slice(Math.max(0, m.index - 12), m.index);
    if (/^(st|nd|rd|th)\b/.test(after)) continue;
    if (/^\s*(ways|way|people|persons|person|roommates|roommate|flatmates|of us|friends|members|parts|guys|days|day|hours|hrs|minutes|mins|kg|kgs|litre|litres|liters|plates|plate|pieces|pcs|items|times|am|pm|o'clock|month|months|year|years)\b/.test(after)) continue;
    if (/^\s*(st|nd|rd|th)?\s*(of\s+)?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b/.test(after) && +m[0] <= 31) continue;
    if (/(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\s+$/.test(before) && +m[0] <= 31) continue;
    if (/\b(?:in|into|among|between)\s+$/.test(before) && +m[0] <= 10) continue;
    if (/\bat\s+$/.test(before) && +m[0] <= 12 && /^\s*(am|pm|o'clock)?/.test(after) && /\b(am|pm)\b/.test(after)) continue;
    res.push({ value: +m[0], idx: m.index, end: m.index + m[0].length, after });
  }
  // small numbers followed by a noun are quantities ("1 pizza 300", "2 plates momos 120")
  if (res.some((r) => r.value >= 10)) {
    return res.filter((r) => !(r.value < 10 && /^\s+[a-z]/.test(r.after) && !/^\s+(rupees|rupee|rs|bucks|cash|online|upi|gpay|paytm|by|via|and|for|on|in|only|to|from)\b/.test(r.after)));
  }
  return res;
}

const SEG_SPLIT = /\s*(?:[.;\n]+|\b(?:and then|after that|then|also|next|plus also)\b)\s*/;

function segment(text) {
  const rough = text.split(SEG_SPLIT).map((s) => s.trim()).filter(Boolean);
  const out = [];
  for (const piece of rough) {
    const amts = findAmounts(piece);
    if (amts.length <= 1) { out.push(piece); continue; }
    let cursor = 0;
    for (let k = 0; k < amts.length - 1; k++) {
      const a = amts[k], b = amts[k + 1];
      const between = piece.slice(a.end, b.idx);
      let cut = -1;
      const sep = /(,|\band\b|\bwhile\b)/g;
      let mm, lastSep = -1, lastLen = 0;
      while ((mm = sep.exec(between))) { lastSep = mm.index; lastLen = mm[0].length; }
      if (lastSep >= 0) {
        // keep trailing mode words with the earlier amount ("20 cash and 30 upi")
        cut = a.end + lastSep;
        out.push(piece.slice(cursor, cut).trim());
        cursor = cut + lastLen;
      } else {
        // no separator: cut right after amount + trailing currency/mode words
        const tail = /^\s*(?:rupees|rupee|rs|bucks|only)?\s*(?:(?:by|via|in|through|using|on)\s+)?(?:cash|online|upi|gpay|paytm|phonepe|card)?/.exec(between);
        cut = a.end + (tail ? tail[0].length : 0);
        out.push(piece.slice(cursor, cut).trim());
        cursor = cut;
      }
    }
    out.push(piece.slice(cursor).trim());
  }
  // merge amount-less fragments into neighbours ("split it with roommates", "by cash")
  const merged = [];
  for (const s of out.filter(Boolean)) {
    const clean = s.replace(/^(and|,)\s*/, "");
    if (!clean) continue;
    if (findAmounts(clean).length === 0 && merged.length) merged[merged.length - 1] += " " + clean;
    else if (findAmounts(clean).length === 0) merged.push(clean);
    else if (merged.length && findAmounts(merged[merged.length - 1]).length === 0) merged[merged.length - 1] += " " + clean;
    else merged.push(clean);
  }
  return merged;
}

export function buildNote(seg, personNames) {
  let s = " " + seg + " ";
  s = s.replace(/\b\d+(\.\d+)?\b/g, " ");
  for (const n of personNames) s = s.replace(new RegExp("\\b" + esc(n.toLowerCase()) + "('s)?\\b", "g"), " ");
  s = s.replace(/\b(lent|lend|loaned|borrowed|borrow|returned|return|repaid|owes|owe|loan|udhaar|udhar|settled|cleared|gave|sent|transferred|back)\b/g, " ");
  s = s.replace(/\b(split|splitting|shared|divided|equally|between|among|amongst|roommates|roommate|flatmates|everyone|all of us|with all|each|ways|me|us|it|them)\b/g, " ");
  s = s.replace(/\b(yesterday|today|day before|last night|this morning|on (sunday|monday|tuesday|wednesday|thursday|friday|saturday))\b/g, " ");
  s = s.replace(/\b(google pay|phone pe|net banking|debit card|credit card|in hand)\b/g, " ");
  s = s.replace(/\b(litres?|liters?|kgs?|grams?|plates?|pieces?|pcs|packets?)\b/g, " ");
  const words = s.split(/[\s,]+/).map((w) => w.replace(/^[.\-'"]+|[.\-'"]+$/g, "")).filter((w) => w && (w === "and" || !STOP.has(w)));
  let note = words.join(" ").replace(/\band( and)+\b/g, "and").replace(/^(and )+|( and)+$/g, "").replace(/^and$/, "").trim();
  if (note.length > 48) note = note.slice(0, 48).replace(/\s\S*$/, "");
  return note ? note.charAt(0).toUpperCase() + note.slice(1) : "";
}

const INCOME_RX = /\b(salary|stipend|earned|earning|earnings|income|got paid|credited|freelanc\w*|client|commission|bonus|cashback|refund|refunded|profit|won|sold|revenue|payout|payment received|received payment|paycheck|wages)\b/;
const SPLIT_RX = /\b(split|splitting|shared|share|divided|divide|between|among|amongst|each)\b|\bwith (?:my )?(?:roommates|flatmates|everyone|all)\b|\bfor (?:all of us|everyone)\b/;

function parseSegment(raw, ctx) {
  const text = raw.toLowerCase();
  const amts = findAmounts(text);
  if (!amts.length) return null;
  let amount = amts[0].value;
  const defMode = ctx.defaultMode || "online";
  let mode = detectMode(text, defMode);
  const date = detectDate(text, ctx.today) || ctx.today;
  let people = findPeople(text, ctx.people || []);
  if (!people.length) {
    const g = guessUnknownName(text);
    if (g) people = [g];
  }
  const person = people[0] || null;
  const d = { type: "expense", amount, mode, category: "other", note: "", person: null, paidBy: null, split: null, date };

  // 1. explicit balance statements
  const expenseVerb = /\b(spent|spend|paid|pay|bought|buy|gave|lent|borrowed|took|purchased|received|got|earned|withdrew|deposited)\b/.test(text);
  if (!expenseVerb && /\b(balance|i have|i've got|i got left|left with|remaining|available|have left|in hand|in my wallet|in (?:my )?bank|in (?:my )?account)\b/.test(text) && !person) {
    d.type = "set_balance";
    d.mode = /\b(cash|in hand|wallet|hand)\b/.test(text) ? "cash" : "online";
    d.note = "";
    return d;
  }

  // 2. transfers between cash and online
  if (/\b(withdrew|withdraw|withdrawn|withdrawal|atm|took out cash|took cash out)\b/.test(text)) {
    return { ...d, type: "transfer", mode: "online", toMode: "cash", category: "other", note: "Cash withdrawal" };
  }
  if (/\b(deposit|deposited|put cash in(?:to)? (?:the )?bank)\b/.test(text)) {
    return { ...d, type: "transfer", mode: "cash", toMode: "online", category: "other", note: "Cash deposit" };
  }

  const isSplit = SPLIT_RX.test(text);

  if (person && !isSplit) {
    const pi = person.idx;
    const before = text.slice(0, pi);
    const after = text.slice(pi + person.name.length);
    const name = person.name;
    const backWord = /\b(back|returned|return|repaid|repay|settled|settle|cleared)\b/.test(text);

    // "<person> paid for dinner 300"
    if (/^\W*(?:'s)?\s*(paid|bought|covered|spent)\b/.test(after) && !/\b(me|back)\b/.test(after.slice(0, 20)) && /\bfor\b/.test(after)) {
      return { ...d, type: "expense", paidBy: name, category: detectCategory(text), note: buildNote(text, [name]) };
    }
    // <person> did something to me (they're the subject)
    const subj = /^\W*(?:'s)?\s*(returned|paid|gave|sent|transferred|repaid|settled|cleared|gpayed|upi'?d)\b/.exec(after);
    if (subj && !/\bi\s*$/.test(before.trim().slice(-2))) {
      if (backWord || person.balance > 0 || /\bpaid me\b/.test(after)) return { ...d, type: "got_back", person: name, note: buildNote(text, [name]) };
      return { ...d, type: "borrowed", person: name, note: buildNote(text, [name]) };
    }
    if (/\b(got|received|collected|recovered)\b.*\b(back )?from\b/.test(before + " from") && /\bfrom\s*$/.test(before)) {
      if (backWord || person.balance > 0 || !/\b(borrow|loan)\b/.test(text)) {
        if (/\b(borrow|loan)\b/.test(text)) return { ...d, type: "borrowed", person: name, note: buildNote(text, [name]) };
        return { ...d, type: "got_back", person: name, note: buildNote(text, [name]) };
      }
    }
    if (/\b(borrowed|borrow|took|taken|loan from|i owe|owe)\b/.test(before) || /\b(borrowed|loan)\b/.test(text)) {
      if (/\bi owe\b|\bowe\b/.test(before) && /\bfor\b/.test(after)) {
        // "I owe Rahul 200 for pizza" → Rahul paid for me
        return { ...d, type: "expense", paidBy: name, category: detectCategory(text), note: buildNote(text, [name]) };
      }
      return { ...d, type: "borrowed", person: name, note: buildNote(text, [name]) };
    }
    if (/^\W*(?:'s)?\s*owes?\b/.test(after)) return { ...d, type: "lent", person: name, note: buildNote(text, [name]) };
    if (/\b(paid back|returned|repaid|gave back|settled|cleared)\b/.test(before) || (/\b(paid|gave|sent|transferred)\b/.test(before) && /\bback\b/.test(text))) {
      return { ...d, type: "paid_back", person: name, note: buildNote(text, [name]) };
    }
    if (/\b(lent|lend|loaned|gave|give|given|sent|transferred|paid|advanced)\b/.test(before) || /\b(lent|loan|udhaar|udhar)\b/.test(text)) {
      const cat = detectCategory(text);
      if (/\bpaid\b/.test(before) && /\bfor\b/.test(after) && cat !== "other") {
        return { ...d, type: "expense", category: cat, note: buildNote(text, []) };
      }
      if (person.balance < 0 && !/\b(lent|loan|udhaar|udhar)\b/.test(text)) return { ...d, type: "paid_back", person: name, note: buildNote(text, [name]) };
      return { ...d, type: "lent", person: name, note: buildNote(text, [name]) };
    }
  }

  // income
  if (!isSplit && (INCOME_RX.test(text) || (/\b(received|got|earned)\b/.test(text) && !/\b(bought|spent|paid)\b/.test(text)))) {
    return { ...d, type: "income", category: detectCategory(text, true), note: buildNote(text, people.map((p) => p.name)) };
  }

  // expense (optionally split)
  d.category = detectCategory(text);
  if (isSplit) {
    const named = people.filter((p) => !p.isNew).map((p) => p.name);
    const mentionsAll = /\b(roommates|flatmates|everyone|all of us|all)\b/.test(text) || !named.length;
    const payer = people.find((p) => new RegExp("\\b" + esc(p.name.toLowerCase()) + "\\s+(paid|bought|covered)\\b").test(text));
    let withList = mentionsAll ? "roommates" : named;
    const includeMe = !/\b(not me|except me|without me|for them|only them)\b/.test(text);
    d.split = { with: withList, includeMe };
    if (payer) d.paidBy = payer.name;
    if (/\beach\b/.test(text)) {
      const n = (withList === "roommates" ? (ctx.people || []).filter((p) => p.roommate).length : withList.length) + (includeMe ? 1 : 0);
      if (n > 1) d.amount = amount * n;
    }
    d.note = buildNote(text, people.map((p) => p.name));
    return d;
  }
  d.note = buildNote(text, people.map((p) => p.name));
  return d;
}

export function parse(input, ctx = {}) {
  const c = { today: ctx.today || new Date().toISOString().slice(0, 10), people: ctx.people || [], defaultMode: ctx.defaultMode || "online" };
  const text = wordsToDigits(input || "");
  const segs = segment(text);
  const entries = [];
  let lastDate = null;
  for (const s of segs) {
    const e = parseSegment(s, c);
    if (!e) continue;
    // a date said once applies to following items ("yesterday I spent 20 on chai, 40 on auto")
    if (detectDate(s.toLowerCase(), c.today)) lastDate = e.date;
    else if (lastDate) e.date = lastDate;
    entries.push(e);
  }
  return { entries, transcript: input };
}
