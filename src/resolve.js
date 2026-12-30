// Turns parsed drafts (from local parser or AI) into stored transactions.
import { getState, updateWithUndo, ensurePerson, roommates, totals, findPersonByName, todayStr, learnInto, uid } from "./store.js";
import { makeRule } from "./plan.js";

const VALID_TYPES = ["expense", "income", "lent", "borrowed", "got_back", "paid_back", "transfer", "set_balance", "due"];

export function sanitizeDraft(d, today = todayStr()) {
  const s = getState();
  const out = {
    type: VALID_TYPES.includes(d.type) ? d.type : "expense",
    amount: Math.abs(Number(d.amount) || 0),
    mode: d.mode === "cash" ? "cash" : d.mode === "online" ? "online" : s.settings.defaultMode,
    toMode: d.toMode === "cash" || d.toMode === "online" ? d.toMode : undefined,
    category: d.category || "other",
    note: String(d.note || "").slice(0, 80),
    person: d.person ? String(d.person).trim() : null,
    paidBy: d.paidBy && !/^(me|i|myself)$/i.test(d.paidBy) ? String(d.paidBy).trim() : null,
    split: null,
    date: /^\d{4}-\d{2}-\d{2}$/.test(d.date || "") && d.date <= today ? d.date : today,
  };
  if (d.split) {
    const w = d.split.with;
    const list = w === "roommates" || (Array.isArray(w) && w.some((x) => /^(roommates|all|everyone)$/i.test(x))) ? "roommates" : Array.isArray(w) ? w.filter(Boolean) : "roommates";
    if (list === "roommates" || list.length) out.split = { with: list, includeMe: d.split.includeMe !== false };
  }
  if (d.repeat && ["month", "week", "once"].includes(d.repeat.every)) out.repeat = { ...d.repeat };
  if (d.unsure) out.unsure = true;
  if (d.unsure && Number(d.alt) > 0) out.alt = Number(d.alt);
  if (out.type === "due") out.dir = d.dir === "less" ? "less" : "add";
  if (out.type === "transfer" && !out.toMode) out.toMode = out.mode === "cash" ? "online" : "cash";
  return out;
}

/** Who will share a split draft (names), for display before saving. */
export function splitNames(d) {
  if (!d.split) return [];
  const names = d.split.with === "roommates" ? roommates().map((p) => p.name) : [...d.split.with];
  if (d.paidBy && !names.some((n) => n.toLowerCase() === d.paidBy.toLowerCase())) names.push(d.paidBy);
  return names;
}

export function draftToTxn(d) {
  const t = {
    type: d.type,
    amount: Math.round(d.amount * 100) / 100,
    mode: d.mode,
    category: d.category,
    note: d.note,
    date: d.date,
  };
  if (d.type === "set_balance") {
    const cur = totals()[d.mode];
    const delta = Math.round((d.amount - cur) * 100) / 100;
    if (!delta) return null;
    return { type: "adjust", amount: delta, mode: d.mode, date: d.date, note: `Set to ₹${d.amount}` };
  }
  if (d.type === "transfer") t.toMode = d.toMode;
  if (d.type === "due") { t.dir = d.dir; delete t.mode; }
  if (d.person) t.personId = ensurePerson(d.person).id;
  if (d.type === "expense") {
    t.paidBy = d.paidBy ? ensurePerson(d.paidBy).id : "me";
    if (d.split) {
      let ids = d.split.with === "roommates" ? roommates().map((p) => p.id) : d.split.with.map((n) => ensurePerson(n).id);
      if (t.paidBy !== "me" && !ids.includes(t.paidBy)) ids.push(t.paidBy);
      ids = [...new Set(ids)];
      const parts = [...(d.split.includeMe ? ["me"] : []), ...ids];
      if (parts.length > 1) t.shares = equalShares(t.amount, parts);
    }
    if (t.paidBy !== "me" && !t.shares) t.shares = [{ personId: "me", amount: t.amount }];
  }
  return t;
}

export function equalShares(amount, ids) {
  const each = Math.floor((amount / ids.length) * 100) / 100;
  const shares = ids.map((personId) => ({ personId, amount: each }));
  const rest = Math.round((amount - each * ids.length) * 100) / 100;
  const meIdx = ids.indexOf("me");
  shares[meIdx >= 0 ? meIdx : 0].amount = Math.round((shares[meIdx >= 0 ? meIdx : 0].amount + rest) * 100) / 100;
  return shares;
}

const PERSON_TYPES = ["lent", "borrowed", "got_back", "paid_back", "due"];
export const needsPerson = (d) => PERSON_TYPES.includes(d.type) && !d.person;

/**
 * Save a list of drafts as one step that can be undone.
 * `keep` lets the caller add its own change to the same step.
 * Returns { ids, repeats }.
 */
export function commitDrafts(drafts, keep) {
  const ids = [];
  let repeats = 0;
  updateWithUndo((s) => {
    learnInto(s, drafts);
    let n = 0;
    for (const d of drafts) {
      if (!d.amount || needsPerson(d)) continue;
      if (d.repeat) {
        s.recurring.push(makeRule(d.repeat, d));
        repeats++;
        continue;
      }
      const t = draftToTxn(d);
      if (!t) continue;
      const id = uid() + n;
      ids.push(id);
      s.txns.push({ id, created: Date.now() + n, ...t });
      n++;
    }
    keep?.(s, ids);
  });
  announceSaved(ids);
  return { ids, repeats };
}

/** Same day, same amount, same thing: probably logged already. */
export function alreadyLogged(d) {
  if (d.repeat || d.type === "set_balance") return false;
  const who = d.person ? findPersonByName(d.person)?.id : undefined;
  return getState().txns.some((t) => t.date === d.date && t.type === d.type && t.amount === d.amount && (t.note || "").toLowerCase() === (d.note || "").toLowerCase() && (t.personId || undefined) === who);
}

/** Tell the UI something was just saved (drives the "just added" animations). */
export function announceSaved(ids) {
  if (typeof window !== "undefined" && ids.length) window.dispatchEvent(new CustomEvent("kh:saved", { detail: { ids } }));
}
