// Building blocks for reading money sentences: spoken numbers, amounts, names, dates, categories.
// Pure module (no page needed), tested with node --test. The grammar itself is in commands.js.


const ONES = { zero: 0, one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19 };
const TENS = { twenty: 20, thirty: 30, forty: 40, fourty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90 };
const MULT = { hundred: 100, thousand: 1000, k: 1000, grand: 1000, lakh: 1e5, lakhs: 1e5, lac: 1e5, lacs: 1e5, lack: 1e5, crore: 1e7, crores: 1e7 };

export const CATEGORY_WORDS = {
  food: "food bhavan bhawan bakery udupi lunch dinner breakfast brunch snack snacks chai tea coffee juice swiggy zomato restaurant hotel dhaba canteen mess tiffin pizza burger biryani samosa maggi momos momo dosa idli paratha thali sandwich icecream ice-cream cake sweets mithai pani puri golgappa vada pav rolls roll shawarma kfc mcdonalds dominos starbucks cafe eating ate meal meals beverages cold drink coke pepsi water bottle lassi chips biscuit biscuits chocolate chocolates popcorn noodles poha upma vada idly pasta fries egg-puff puff bhel pav-bhaji kachori jalebi halwa omelette chicken mutton fish dal-rice curry naan roti cutlet kebab tikka chaat milkshake shake smoothie buttermilk nimbu soda redbull mess-bill",
  groceries: "grocery groceries vegetables veggies sabzi sabji milk curd paneer eggs egg bread fruits fruit ration atta rice dal oil sugar blinkit zepto bigbasket instamart dmart kirana provision provisions supermarket onion onions tomato tomatoes potato potatoes aloo pyaz tamatar ginger garlic lemon banana bananas apple apples butter ghee cheese soap shampoo toothpaste detergent surf",
  transport: "auto rickshaw uber ola rapido metro bus petrol diesel fuel cab taxi train ticket tickets flight parking toll travel bike service fastag cng scooter tempo yatri redbus irctc",
  bills: "rent electricity light wifi internet broadband recharge mobile phone water gas cylinder maid bai cook bill bills emi maintenance society dth subscription insurance jio airtel bsnl postpaid prepaid",
  shopping: "amazon flipkart myntra meesho ajio clothes shirt tshirt t-shirt jeans shoes shopping bag watch gadget headphones earphones charger cable slippers sandals chappal sneakers kurta saree dress jacket belt wallet bedsheet pillow bucket nykaa croma",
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

export const STOP = new Set("i me my mine we us our you he she they it a an the of to for from on in at by via with using and or but so then also just only some today yesterday tonight morning evening night afternoon spent spend spending paid pay paying bought buy buying purchased purchase got get gave give given took take rupees rupee rs inr bucks money amount worth cost costs costed around about approx approximately was were is are am be been had have has did do done for my mode cash online upi gpay paytm phonepe card bank account via through using total of on worth  that this those these".split(" "));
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

export function buildNote(seg, personNames) {
  let s = " " + seg + " ";
  s = s.replace(/\b\d+(\.\d+)?\b/g, " ");
  for (const n of personNames) s = s.replace(new RegExp("\\b" + esc(n.toLowerCase()) + "('s)?\\b", "g"), " ");
  s = s.replace(/\b(lent|lend|loaned|borrowed|borrow|returned|return|repaid|owes|owe|loan|udhaar|udhar|settled|cleared|gave|sent|transferred)\b/g, " ");
  s = s.replace(/\bback\b(?=\s*(?:$|[.,]|(?:to|from|me|my|the|in|by|on|via|through|cash|online|upi|gpay|rupees|rs|for|today|yesterday|and)\b))/g, " "); // but keep "back cover"
  s = s.replace(/\b(split|splitting|shared|divided|equally|between|among|amongst|roommates|roommate|flatmates|everyone|all of us|with all|each|ways|me|us|it|them)\b/g, " ");
  s = s.replace(/\b(yesterday|today|day before|last night|this morning|on (sunday|monday|tuesday|wednesday|thursday|friday|saturday))\b/g, " ");
  s = s.replace(/\b(google pay|phone pe|net banking|debit card|credit card|in hand)\b/g, " ");
  s = s.replace(/\b(litres?|liters?|kgs?|grams?|plates?|pieces?|pcs|packets?)\b/g, " ");
  const words = s.split(/[\s,]+/).map((w) => w.replace(/^[.\-'"]+|[.\-'"]+$/g, "")).filter((w) => w && (w === "and" || !STOP.has(w)));
  let note = words.join(" ").replace(/\band( and)+\b/g, "and").replace(/^(and )+|( and)+$/g, "").replace(/^and$/, "").trim();
  if (note.length > 48) note = note.slice(0, 48).replace(/\s\S*$/, "");
  return note ? note.charAt(0).toUpperCase() + note.slice(1) : "";
}
