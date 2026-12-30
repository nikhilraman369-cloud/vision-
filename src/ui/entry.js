// Add or edit one entry, with a big keypad.
import { getState, updateWithUndo, undo, CATEGORIES, INCOME_CATEGORIES, TYPES, personById, roommates, todayStr, addDays, money, uid, learnInto } from "../store.js";
import { draftToTxn, sanitizeDraft, announceSaved } from "../resolve.js";
import { makeRule, ruleLabel } from "../plan.js";
import { esc, icon, openSheet, toast, haptic } from "./kit.js";

const TYPE_ORDER = ["expense", "income", "lent", "borrowed", "got_back", "paid_back", "due", "transfer"];
const TYPE_NAME = { lent: "Gave", borrowed: "Took", got_back: "Got back", paid_back: "Paid back" };
const PERSON_TYPES = ["lent", "borrowed", "got_back", "paid_back", "due"];
const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
const undoAction = () => ({ label: "Undo", run: () => undo() && toast("Undone", "ok") });

export function txnToDraft(t) {
  const name = (id) => (id && id !== "me" ? personById(id)?.name || null : null);
  const d = {
    type: t.type, amount: t.amount, mode: t.mode || getState().settings.defaultMode, toMode: t.toMode, dir: t.dir,
    category: t.category || "other", note: t.note || "", person: name(t.personId), paidBy: name(t.paidBy), split: null, date: t.date,
  };
  if (t.shares && t.shares.length > 1) {
    const others = t.shares.filter((s) => s.personId !== "me" && s.personId !== t.paidBy).map((s) => name(s.personId)).filter(Boolean);
    const payerIn = t.paidBy && t.paidBy !== "me" && t.shares.some((s) => s.personId === t.paidBy);
    d.split = { with: payerIn ? [...others, name(t.paidBy)] : others, includeMe: t.shares.some((s) => s.personId === "me") };
  }
  return d;
}

/**
 * openEntry({ txn })            edit something saved
 * openEntry({ draft, onDone })  edit something from the voice list; returns via onDone(draft|null)
 * openEntry({ rule })           edit a repeating item
 * openEntry({ type, person, split }) new entry
 */
export function openEntry(opts = {}) {
  const settings = getState().settings;
  const saved = opts.txn || null;
  if (saved?.type === "adjust") return openAdjust(saved);

  let d = saved ? txnToDraft(saved)
    : opts.rule ? { ...JSON.parse(JSON.stringify(opts.rule.draft)), repeat: { every: opts.rule.every, day: opts.rule.day, date: opts.rule.next } }
    : opts.draft ? JSON.parse(JSON.stringify(opts.draft))
    : { type: opts.type || "expense", amount: 0, mode: settings.defaultMode, category: opts.type === "income" ? "freelance" : "food", note: opts.note || "", person: opts.person || null, paidBy: null, split: opts.split ? { with: "roommates", includeMe: true } : null, date: todayStr() };
  const isBalance = d.type === "set_balance";
  let amount = d.amount ? String(d.amount) : "";
  let typed = false; // first key press replaces an amount that was already there
  let naming = null;

  const sheet = openSheet({ html: "", cls: "entry-sheet", onClose: () => opts.onDone?.(null) });
  const $ = (q) => sheet.el.querySelector(q);

  const sortedPeople = () => [...getState().people].sort((a, b) => (b.roommate ? 1 : 0) - (a.roommate ? 1 : 0));
  const same = (a, b) => (a || "").toLowerCase() === (b || "").toLowerCase();

  function peopleChips(field, allowMe = false) {
    const cur = d[field];
    const list = sortedPeople();
    return `<div class="chips wrap">
      ${allowMe ? `<button class="chip ${!cur ? "on" : ""}" data-pick="${field}" data-name="">Me</button>` : ""}
      ${list.map((p) => `<button class="chip ${same(cur, p.name) ? "on" : ""}" data-pick="${field}" data-name="${esc(p.name)}"><i class="dot" style="background:${p.color}"></i>${esc(p.name)}</button>`).join("")}
      ${cur && !list.some((p) => same(p.name, cur)) ? `<button class="chip on" data-pick="${field}" data-name="${esc(cur)}">${esc(cur)} <small>new</small></button>` : ""}
      ${naming === field ? `<span class="chip input"><input id="newPerson" placeholder="Name" autocomplete="off" autocapitalize="words"/><button data-act="addPerson" aria-label="Add">${icon("check", 16)}</button></span>`
        : `<button class="chip ghost" data-act="newPerson" data-field="${field}">${icon("plus", 14)} New</button>`}</div>`;
  }

  const splitWith = () => (d.split.with === "roommates" ? roommates().map((p) => p.name) : d.split.with);

  function splitBlock() {
    let h = `<div class="row between mt"><label class="lbl m0">${icon("split", 16)} Split this</label><button class="switch ${d.split ? "on" : ""}" data-act="toggleSplit" aria-label="Split this" aria-pressed="${!!d.split}"><i></i></button></div>`;
    if (!d.split) return h;
    const names = splitWith();
    h += `<div class="chips wrap mt-s"><button class="chip ${d.split.includeMe ? "on" : ""}" data-act="splitMe">Me</button>
      ${sortedPeople().map((p) => `<button class="chip ${names.some((n) => same(n, p.name)) ? "on" : ""}" data-split="${esc(p.name)}"><i class="dot" style="background:${p.color}"></i>${esc(p.name)}</button>`).join("")}</div>`;
    return h + `<p class="hint" id="each">${eachText()}</p>`;
  }
  function eachText() {
    if (!d.split) return "";
    const names = splitWith();
    const n = names.length + (d.split.includeMe ? 1 : 0) + (d.paidBy && !names.some((x) => same(x, d.paidBy)) ? 1 : 0);
    const amt = Number(amount) || 0;
    return n > 1 ? (amt ? `${money(amt / n)} each, ${n} people` : `${n} people`) : "Pick who to split with";
  }

  function repeatBlock() {
    if (saved || isBalance || d.type === "due" || d.type === "transfer") return "";
    const r = d.repeat;
    const is = (k) => (k === (r?.every || "no") ? "on" : "");
    let h = `<label class="lbl mt">${icon("repeat", 16)} Repeat</label><div class="chips wrap">
      ${opts.rule ? "" : `<button class="chip ${is("no")}" data-rep="no">No</button>`}
      <button class="chip ${is("month")}" data-rep="month">Every month</button>
      <button class="chip ${is("week")}" data-rep="week">Every week</button>
      <button class="chip ${is("once")}" data-rep="once">On a date</button></div>`;
    if (!r) return h;
    if (r.every === "month") h += `<div class="chips scroll mt-s days">${Array.from({ length: 31 }, (_, i) => `<button class="chip ${r.day === i + 1 ? "on" : ""}" data-day="${i + 1}">${i + 1}</button>`).join("")}</div>`;
    if (r.every === "week") h += `<div class="chips wrap mt-s">${DAYS.map((x, i) => `<button class="chip ${r.day === i ? "on" : ""}" data-day="${i}">${x}</button>`).join("")}</div>`;
    if (r.every === "once") h += `<input class="field mt-s" type="date" id="onDate" min="${todayStr()}" value="${r.date || ""}"/>`;
    return h + `<p class="hint">Kharcha asks you on the day, and one tap logs it.</p>`;
  }

  function render() {
    const cats = d.type === "income" ? INCOME_CATEGORIES : CATEGORIES;
    const yesterday = addDays(todayStr(), -1);
    const scroll = sheet.el.scrollTop;
    sheet.set(`
      <div class="row between"><h3 class="sheet-title">${opts.title ? opts.title : isBalance ? "Set balance" : saved ? "Edit entry" : opts.rule ? "Repeating item" : opts.draft ? "Fix entry" : "New entry"}</h3>
        ${saved || opts.rule ? `<button class="icon-btn danger" data-act="delete" aria-label="Delete">${icon("trash", 20)}</button>` : ""}</div>
      ${isBalance ? "" : `<div class="chips scroll types">${TYPE_ORDER.map((t) => `<button class="chip type-${t} ${d.type === t ? "on" : ""}" data-type="${t}">${TYPE_NAME[t] || TYPES[t].label}</button>`).join("")}</div>`}
      <div class="amount-display type-${d.type}"><span class="cur">₹</span><span class="num">${esc(typing(amount))}</span><span class="caret"></span></div>
      <div class="keypad">${["1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "del"].map((k) => `<button class="key" data-key="${k}" ${k === "del" ? 'aria-label="Delete digit"' : ""}>${k === "del" ? icon("backspace", 22) : k}</button>`).join("")}</div>
      ${d.type === "due" ? `<div class="seg mt"><button class="${d.dir !== "less" ? "on" : ""}" data-dir="add">${icon("plus", 18)} Owes me more</button><button class="${d.dir === "less" ? "on" : ""}" data-dir="less">${icon("minus", 18)} Owes me less</button></div><p class="hint">Only their due changes. Your cash and bank stay the same.</p>`
        : d.type === "transfer" ? `<div class="seg mt"><button class="${d.mode === "online" ? "on" : ""}" data-transfer="online">Bank to cash</button><button class="${d.mode === "cash" ? "on" : ""}" data-transfer="cash">Cash to bank</button></div>`
        : d.type === "expense" && d.paidBy ? ""
        : `<div class="seg mt"><button class="${d.mode === "cash" ? "on" : ""}" data-mode="cash">${icon("cash", 18)} Cash</button><button class="${d.mode === "online" ? "on" : ""}" data-mode="online">${icon("bank", 18)} Online</button></div>`}
      ${d.type === "expense" || d.type === "income" ? `<div class="cat-grid mt">${cats.map((c) => `<button class="cat ${d.category === c.id ? "on" : ""}" data-cat="${c.id}" style="--c:${c.color}">${icon(c.icon, 22)}${c.label}</button>`).join("")}</div>` : ""}
      ${PERSON_TYPES.includes(d.type) ? `<label class="lbl mt">${{ lent: "Gave to", borrowed: "Took from", got_back: "Who paid you back?", paid_back: "Paid back to", due: "Whose due?" }[d.type]}</label>${peopleChips("person")}` : ""}
      ${isBalance ? "" : `<label class="lbl mt" for="note">For what?</label><input class="field" id="note" value="${esc(d.note)}" placeholder="${PERSON_TYPES.includes(d.type) ? "Shows in their statement" : "Dosa, petrol, rent"}" autocomplete="off" autocapitalize="sentences"/>`}
      ${d.type === "expense" ? `${splitBlock()}<label class="lbl mt">Who paid?</label>${peopleChips("paidBy", true)}` : ""}
      ${isBalance || d.repeat ? "" : `<label class="lbl mt">When?</label><div class="chips wrap">
        <button class="chip ${d.date === todayStr() ? "on" : ""}" data-date="${todayStr()}">Today</button>
        <button class="chip ${d.date === yesterday ? "on" : ""}" data-date="${yesterday}">Yesterday</button>
        <label class="chip ${d.date < yesterday ? "on" : ""}">${icon("calendar", 14)} ${d.date < yesterday ? esc(new Date(d.date + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" })) : "Pick"}<input type="date" id="datePick" max="${todayStr()}" value="${d.date}"/></label></div>`}
      ${repeatBlock()}
      <div class="save-bar"><button class="btn primary big" data-act="save">${icon("check", 20)} ${opts.draft && !opts.title ? "Done" : "Save"}</button></div>`);
    sheet.el.scrollTop = scroll;
    const np = $("#newPerson");
    if (np) { np.focus(); np.addEventListener("keydown", (e) => e.key === "Enter" && addPerson()); }
    $("#note")?.addEventListener("input", (e) => (d.note = e.target.value));
    $("#datePick")?.addEventListener("change", (e) => { if (e.target.value) { d.date = e.target.value; render(); } });
    $("#onDate")?.addEventListener("change", (e) => { d.repeat.date = e.target.value; });
    $(".days .on")?.scrollIntoView({ inline: "center", block: "nearest" });
  }

  function addPerson() {
    const v = $("#newPerson")?.value.trim();
    if (v) d[naming] = v.charAt(0).toUpperCase() + v.slice(1);
    naming = null;
    render();
  }

  function showAmount() {
    $(".amount-display .num").textContent = typing(amount);
    const each = $("#each");
    if (each) each.textContent = eachText();
  }

  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const s = b.dataset;
    if (s.key) {
      haptic();
      if (s.key === "del") amount = amount.slice(0, -1);
      else {
        if (!typed) amount = "";
        if (s.key === ".") { if (!amount.includes(".")) amount = (amount || "0") + "."; }
        else if (!(amount.includes(".") && amount.split(".")[1].length >= 2) && amount.replace(".", "").length < 9) amount = amount === "0" ? s.key : amount + s.key;
      }
      typed = true;
      return showAmount();
    }
    if (s.type) {
      d.type = s.type;
      if (s.type === "income" && !INCOME_CATEGORIES.some((c) => c.id === d.category)) d.category = "freelance";
      if (s.type === "expense" && !CATEGORIES.some((c) => c.id === d.category)) d.category = "food";
      if (s.type === "transfer") { d.mode = "online"; d.toMode = "cash"; }
      if (s.type === "due") d.dir = d.dir || "add";
      if (s.type !== "expense") { d.split = null; d.paidBy = null; }
      if (["due", "transfer"].includes(s.type)) delete d.repeat;
      return render();
    }
    if (s.mode) { d.mode = s.mode; return render(); }
    if (s.dir) { d.dir = s.dir; return render(); }
    if (s.transfer) { d.mode = s.transfer; d.toMode = s.transfer === "online" ? "cash" : "online"; return render(); }
    if (s.cat) { d.category = s.cat; return render(); }
    if (s.date) { d.date = s.date; return render(); }
    if (s.pick) { d[s.pick] = s.name || null; return render(); }
    if (s.day !== undefined && d.repeat) { d.repeat.day = Number(s.day); return render(); }
    if (s.rep) {
      const now = new Date();
      if (s.rep === "no") delete d.repeat;
      else if (s.rep === "month") d.repeat = { every: "month", day: now.getDate() };
      else if (s.rep === "week") d.repeat = { every: "week", day: now.getDay() };
      else d.repeat = { every: "once", date: addDays(todayStr(), 1) };
      return render();
    }
    if (s.split) {
      const list = [...splitWith()];
      const i = list.findIndex((n) => same(n, s.split));
      if (i >= 0) list.splice(i, 1); else list.push(s.split);
      d.split.with = list;
      return render();
    }
    switch (s.act) {
      case "toggleSplit":
        d.split = d.split ? null : { with: "roommates", includeMe: true };
        if (d.split && !roommates().length) toast("Mark your roommates in People to split in one tap");
        return render();
      case "splitMe": d.split.includeMe = !d.split.includeMe; return render();
      case "newPerson": naming = s.field; return render();
      case "addPerson": return addPerson();
      case "delete":
        updateWithUndo((st) => {
          if (opts.rule) st.recurring = st.recurring.filter((r) => r.id !== opts.rule.id);
          else st.txns = st.txns.filter((t) => t.id !== saved.id);
        });
        haptic("medium");
        sheet.close();
        return toast("Deleted", "", undoAction());
      case "save": return save();
    }
  });

  function save() {
    d.amount = Number(amount) || 0;
    if (!d.amount) { toast("Enter an amount", "err"); return haptic("medium"); }
    if (PERSON_TYPES.includes(d.type) && !d.person) return toast("Pick a person", "err");
    if (d.repeat?.every === "once" && !d.repeat.date) return toast("Pick the date", "err");
    delete d.unsure; delete d.alt; // I've looked at it now
    const clean = sanitizeDraft(d);
    if (clean.split && clean.split.with !== "roommates" && !clean.split.with.length && !(clean.paidBy && clean.split.includeMe)) clean.split = null;
    haptic("medium");
    if (opts.draft) {
      opts.onDone?.(clean);
      opts.onDone = null;
      return sheet.close();
    }
    if (clean.repeat) {
      const rule = makeRule(clean.repeat, clean);
      updateWithUndo((st) => {
        learnInto(st, [clean]);
        if (opts.rule) st.recurring = st.recurring.map((r) => (r.id === opts.rule.id ? { ...rule, id: r.id } : r));
        else st.recurring.push(rule);
      });
      sheet.close();
      return toast(rule.every === "once" ? "I'll remind you" : ruleLabel(rule), "ok", undoAction());
    }
    const id = saved ? saved.id : uid();
    updateWithUndo((st) => {
      const t = draftToTxn(clean);
      learnInto(st, [clean]);
      if (saved) {
        const i = st.txns.findIndex((x) => x.id === saved.id);
        if (i >= 0) st.txns[i] = { id, created: saved.created, ...t };
      } else st.txns.push({ id, created: Date.now(), ...t });
    });
    sheet.close();
    if (!saved) announceSaved([id]);
    toast(saved ? "Updated" : `Saved ${money(clean.amount)}`, "ok", undoAction());
  }

  render();
  return sheet;
}

/** A balance correction isn't an expense: it can only be looked at or removed. */
function openAdjust(t) {
  const s = openSheet({
    html: `<h3 class="sheet-title">${t.mode === "cash" ? "Cash" : "Online"} balance fix</h3>
      <p class="muted">Kharcha was ${money(Math.abs(t.amount))} ${t.amount > 0 ? "below" : "above"} what you really had, so it was corrected on ${esc(new Date(t.date + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "long" }))}.</p>
      <div class="row gap mt"><button class="btn ghost grow" data-a="del">${icon("trash", 18)} Remove it</button><button class="btn primary grow" data-a="ok">Keep</button></div>`,
  });
  s.el.addEventListener("click", (e) => {
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (!a) return;
    if (a === "del") {
      updateWithUndo((st) => { st.txns = st.txns.filter((x) => x.id !== t.id); });
      toast("Removed", "", undoAction());
    }
    s.close();
  });
  return s;
}

function typing(s) {
  if (!s) return "0";
  const [i, f] = s.split(".");
  const int = Number(i || 0).toLocaleString("en-IN");
  return f !== undefined ? `${int}.${f}` : int;
}
