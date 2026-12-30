// Turns text that wasn't spoken by me into entries: bank SMS, UPI messages, and the words read
// off a payment screenshot or shop bill. Pure functions, tested with node --test.
import { detectCategory, findPeople, wordsToDigits } from "./parser.js";

const AMOUNT = /(?:₹|rs\.?|inr|rupees)\s*([\d,]+(?:\.\d{1,2})?)/gi;
const MON = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"];
const num = (s) => Number(String(s).replace(/,/g, ""));
const z = (n) => String(n).padStart(2, "0");

function findDate(text, today) {
  const t = text.toLowerCase();
  let m = /\b(\d{1,2})[-\s/.]?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*(?:[-\s/.,]*(\d{4}|\d{2})\b(?!\s*(?::|\.\d\d|[ap]\.?m\b)))?/.exec(t);
  let y, mo, d;
  if (m) { d = +m[1]; mo = MON.indexOf(m[2]) + 1; y = m[3]; }
  else if ((m = /\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\s+(\d{1,2})(?:,?\s*(\d{4}))?\b/.exec(t))) { d = +m[2]; mo = MON.indexOf(m[1]) + 1; y = m[3]; }
  else if ((m = /\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{4}|\d{2})\b/.exec(t))) { d = +m[1]; mo = +m[2]; y = m[3]; }
  else return today;
  y = y ? (y.length === 2 ? 2000 + +y : +y) : +today.slice(0, 4);
  if (!(d >= 1 && d <= 31 && mo >= 1 && mo <= 12)) return today;
  let out = `${y}-${z(mo)}-${z(d)}`;
  if (out > today && !m[3]) out = `${y - 1}-${z(mo)}-${z(d)}`;
  return out <= today ? out : today;
}

const JUNK = /\b(?:upi|ref|refno|txn|transaction|id|no|a\/c|ac|acct|account|xx+\w*|vpa|on|at|via|bank|avl|bal|available|limit|not you|call|sms|dt|info|if|date|thru|using|from your|ltd|pvt|private|limited|india|payments?)\b.*$/i;
function tidyName(raw) {
  if (!raw) return "";
  let s = raw.replace(/[()*_|]+/g, " ").trim();
  // "swiggy.stores@axisbank" -> "swiggy stores"
  const vpa = /^([\w.-]+)@[\w.-]+/.exec(s);
  if (vpa) s = vpa[1].replace(/[._-]+/g, " ").replace(/\d{4,}/g, " ");
  s = s.replace(/^(?:mr|mrs|ms|shri|smt|m\/s)\.?\s+/i, "").replace(JUNK, "").replace(/[^\p{L}\p{N}&' ]+/gu, " ").replace(/\s+/g, " ").trim();
  if (!s || /^\d+$/.test(s)) return "";
  if (s.length > 32) s = s.slice(0, 32).replace(/\s\S*$/, "");
  return s.toLowerCase().replace(/(^|\s)\p{L}/gu, (c) => c.toUpperCase());
}

function matchPerson(name, people) {
  if (!name) return null;
  return findPeople(name.toLowerCase(), people || [])[0] || null;
}

function finish({ out, amount, name, date, ctx, transfer, raw }) {
  const items = ctx.items || {};
  if (transfer) return { type: "transfer", amount, mode: "online", toMode: "cash", category: "other", note: "Cash withdrawal", person: null, paidBy: null, split: null, date };
  const person = matchPerson(name, ctx.people);
  const base = { amount, mode: "online", note: "", category: "other", person: null, paidBy: null, split: null, date };
  if (person) {
    const bal = person.balance || 0;
    return { ...base, type: out ? (bal < 0 ? "paid_back" : "lent") : bal > 0 ? "got_back" : "borrowed", person: person.name };
  }
  const key = name.toLowerCase();
  const learned = items[key] || key.split(" ").map((w) => items[w]).find(Boolean);
  const cat = learned || detectCategory(key + " " + (raw || ""), !out);
  return { ...base, type: out ? "expense" : "income", note: name, category: cat };
}

/** One bank or UPI message. Returns a draft or null (OTPs, balance alerts, adverts). */
export function parseMessage(text, ctx = {}) {
  const today = ctx.today;
  const t = text.replace(/\s+/g, " ").trim();
  if (/\botp\b|one[- ]time password|verification code/i.test(t)) return null;
  if (/\b(?:has )?requested\b|\bwill be (?:debited|deducted)\b|\bdue (?:on|date)\b|\bfailed\b|\bdeclined\b|\bunsuccessful\b|\bloan offer\b|\bpre-?approved\b/i.test(t)) return null;
  const out = /\b(?:debited|spent|paid|sent|withdrawn|withdrawal|purchase|deducted|dr\b|debit)\b/i.exec(t);
  const inn = /\b(?:credited|received|deposited|refund(?:ed)?|cr\b|credit(?! card))\b/i.exec(t);
  if (!out && !inn) return null;
  // the first money amount that isn't a balance or a limit
  let amount = 0, m;
  AMOUNT.lastIndex = 0;
  while ((m = AMOUNT.exec(t))) {
    const before = t.slice(Math.max(0, m.index - 26), m.index).toLowerCase();
    if (/\b(?:bal|balance|limit|lmt|avl|available|outstanding|due)\b[^.]*$/.test(before)) continue;
    amount = num(m[1]);
    if (amount > 0) break;
  }
  if (!amount) {
    // SBI style: "debited by 250.0"
    const n = /\b(?:debited|credited)\s+(?:by|for|with)\s+([\d,]+(?:\.\d{1,2})?)/i.exec(t);
    if (n) amount = num(n[1]);
  }
  if (!amount) return null;
  const isOut = out && inn ? out.index < inn.index : !!out;
  const date = findDate(t, today);
  if (isOut && /\batm\b|cash withdrawal|withdrawn/i.test(t)) return finish({ out: true, amount, name: "", date, ctx, transfer: true });
  const tail = out && inn && isOut ? t : t;
  const pats = isOut
    ? [/;\s*([^;]{2,40}?)\s+credited\b/i, /\bto\s+vpa\s+(\S+)(?:\s*\(([^)]+)\))?/i, /\b(?:trf|transfer(?:red)?)\s+to\s+([^.;,]{2,40})/i, /\b(?:paid|sent)\b.*?\bto\s+([^.;,]{2,40})/i, /\bto\s+(?!your\b)([^.;,]{2,40})/i, /\bat\s+([^.;,]{2,40})/i, /\bfor\s+([^.;,]{2,40})/i]
    : [/\bfrom\s+vpa\s+(\S+)(?:\s*\(([^)]+)\))?/i, /\bfrom\s+(?!your\b|a\/c)([^.;,]{2,40})/i, /\bby\s+(?!your\b|a\/c|rs\b|inr\b)([^.;,]{2,40})/i];
  let name = "";
  for (const rx of pats) {
    const k = rx.exec(tail);
    if (k) { name = tidyName(k[2] || k[1]); if (name) break; }
  }
  return finish({ out: isOut, amount, name, date, ctx, raw: "" });
}

/** Text shared or pasted into the app: one or many messages. */
export function parseShared(text, ctx = {}) {
  const chunks = text.split(/\n\s*\n|\r\n\r\n/).map((s) => s.trim()).filter(Boolean);
  const drafts = [];
  for (const c of chunks) {
    const lines = c.split(/\n/).map((s) => s.trim()).filter(Boolean);
    const many = lines.length > 1 && lines.filter((l) => { AMOUNT.lastIndex = 0; return AMOUNT.test(l) && /debited|credited|paid|sent|received|spent/i.test(l); }).length > 1;
    for (const piece of many ? lines : [c]) {
      const d = parseMessage(piece, ctx);
      if (d) drafts.push(d);
    }
  }
  return drafts;
}

// ---------- screenshots and bills ----------
const looksUpi = (t) => /\bupi\b|google pay|g ?pay|phonepe|paytm|transaction (?:id|successful)|payment (?:successful|to)|\bpaid to\b|\bcompleted\b|debited from/i.test(t);

/** Numbers that could be a price in one line of read text, forgiving how readers mangle the ₹ sign. */
function pricesIn(line) {
  const out = [];
  const rx = /(₹|rs\.?|inr|[^\w\s]|\b[a-z])?\s?(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)(?!\d)/gi;
  let m;
  while ((m = rx.exec(line))) out.push({ value: num(m[2]), raw: m[2], signed: /₹|rs|inr/i.test(m[1] || ""), digits: m[2].replace(/\D/g, "").length });
  return out;
}

/** "Rupees Two Hundred Fifty Only" is the safest thing on a screenshot. */
function amountInWords(text) {
  const m = /rupees?\s+([a-z\s]+?)\s+only/i.exec(text.replace(/\n/g, " "));
  if (!m) return 0;
  const v = Number(wordsToDigits(m[1].toLowerCase().replace(/\s+and\s+paise.*/, "")));
  return Number.isFinite(v) ? v : 0;
}

/**
 * lines: [{ text, top, height }] from the text reader, in any order.
 * Returns { draft, sure } - `sure` is false when the amount deserves a second look.
 */
export function parsePicture(lines, ctx = {}) {
  const today = ctx.today;
  const rows = groupRows(lines);
  const text = rows.map((r) => r.text).join("\n");
  if (!text.trim()) return null;
  const words = amountInWords(text);
  const date = findDate(text, today);

  if (looksUpi(text)) {
    const cands = [];
    for (const l of lines) {
      if (/\d{8,}|\b(?:id|ref|utr|no)\b|[ap]m\b|\d:\d\d|xx|\*\*|%/i.test(l.text) || MON.some((x) => new RegExp(`\\b\\d{1,2}\\s*${x}|\\b${x}[a-z]*\\s+\\d`, "i").test(l.text))) continue;
      for (const p of pricesIn(l.text)) if (p.value > 0 && p.digits <= 8) cands.push({ ...p, height: l.height || 1, lone: /^\W*(?:₹|rs\.?|[a-z])?\W*[\d,.]+\W*$/i.test(l.text.trim()) });
    }
    if (!cands.length && !words) return null;
    const max = Math.max(1, ...cands.map((c) => c.height));
    cands.sort((a, b) => b.height / max + (b.signed ? 0.5 : 0) + (b.lone ? 0.3 : 0) - (a.height / max + (a.signed ? 0.5 : 0) + (a.lone ? 0.3 : 0)));
    let amount = words || cands[0].value;
    let sure = !!words || cands[0].signed;
    // "₹250" is often read as "7250" or "2250". Trust the version that appears elsewhere without the extra digit;
    // and payment apps write commas from 1,000 up, so four bare digits are three digits and a misread ₹.
    let alt = 0;
    if (!words && !cands[0].signed) {
      const s = String(cands[0].value);
      const cut = Number(s.slice(1));
      const misread = /^[27]/.test(s) && cut > 0;
      if (misread && cands.some((c, i) => i && c.value === cut)) { amount = cut; sure = true; }
      else if (misread && /^\d{4,}(?:\.\d+)?$/.test(cands[0].raw)) { amount = cut; alt = cands[0].value; }
      else if (misread && s.length > 1) alt = cut;
      else if (!misread && cands.some((c, i) => i && c.value === amount)) sure = true; // printed twice, read the same twice
    }
    const isIn = /\breceived from\b|\bcredited to\b|\breceived\b/i.test(text) && !/\bpaid to\b|\bdebited from\b/i.test(text);
    let name = "";
    const label = isIn ? /^(?:received from|from)\b[:\s]*(.*)$/i : /^(?:paid to|payment to|to|sent to|banking name)\b[:\s]*(.*)$/i;
    for (let i = 0; i < rows.length && !name; i++) {
      const k = label.exec(rows[i].text.trim());
      if (!k) continue;
      name = tidyName(stripPrice(k[1])) || tidyName(stripPrice(rows[i + 1]?.text || ""));
    }
    return { draft: finish({ out: !isIn, amount, name, date, ctx }), sure, alt: sure ? 0 : alt };
  }

  // a shop bill: the total is the number on the line that says so
  let best = null;
  rows.forEach((r, i) => {
    const m = /\b(grand total|net (?:payable|amount|total)|amount (?:payable|due|paid)|total (?:payable|amount|due|bill)|bill (?:amount|total)|to pay|total)\b/i.exec(r.text);
    if (!m || /\bsub ?-?total\b|\btotal (?:qty|items?|savings?|discount|tax|gst)\b/i.test(r.text)) return;
    const p = pricesIn(r.text.slice(m.index)).concat(pricesIn(rows[i + 1]?.text || "").slice(0, r.text.slice(m.index + m[0].length).match(/\d/) ? 0 : 1)).filter((x) => x.value > 0);
    if (!p.length) return;
    const rank = /grand|net|payable|to pay|paid/i.test(m[0]) ? 2 : 1;
    const v = p[p.length - 1].value;
    if (!best || rank > best.rank || (rank === best.rank && v >= best.v)) best = { rank, v };
  });
  if (!best) return null;
  const head = rows.find((r) => /[a-z]{3}/i.test(r.text) && !/invoice|receipt|bill|gst|tax|phone|tel|date|order|welcome/i.test(r.text));
  const d = finish({ out: true, amount: best.v, name: tidyName(head?.text || ""), date, ctx, raw: text.slice(0, 200) });
  if (d.type === "expense") d.mode = /\bcash\b/i.test(text) && !/\bupi\b|\bcard\b/i.test(text) ? "cash" : ctx.defaultMode || "online";
  return { draft: d, sure: best.rank === 2 };
}

const stripPrice = (s) => (s || "").replace(/(?:₹|rs\.?)?\s*[\d,]+(?:\.\d+)?\s*$/i, "").trim();

/** Put pieces that sit on the same line of the picture back together. */
function groupRows(lines) {
  const sorted = [...lines].sort((a, b) => a.top - b.top);
  const rows = [];
  for (const l of sorted) {
    const h = l.height || 10;
    const row = rows.find((r) => Math.abs(r.mid - (l.top + h / 2)) < Math.max(r.h, h) * 0.5);
    if (row) row.parts.push(l);
    else rows.push({ mid: l.top + h / 2, h, parts: [l] });
  }
  return rows.map((r) => ({ text: r.parts.sort((a, b) => (a.left || 0) - (b.left || 0)).map((p) => p.text).join("  ") }));
}
