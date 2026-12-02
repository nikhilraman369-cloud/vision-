// Manual add / edit sheet with a custom keypad.
import { getState, update, CATEGORIES, INCOME_CATEGORIES, TYPES, personById, roommates, todayStr, addDays, money, uid , learnItems } from "../store.js";
import { draftToTxn, sanitizeDraft, announceSaved } from "../resolve.js";
import { esc, icon, openSheet, toast, haptic, confirmSheet } from "./kit.js";

const TYPE_ORDER = ["expense", "income", "lent", "borrowed", "got_back", "paid_back", "due", "transfer"];
const PERSON_TYPES = ["lent", "borrowed", "got_back", "paid_back", "due"];

export function txnToDraft(t) {
  const name = (id) => (id && id !== "me" ? personById(id)?.name || null : null);
  const d = {
    type: t.type === "adjust" ? "set_balance" : t.type,
    amount: t.amount,
    mode: t.mode,
    toMode: t.toMode,
    dir: t.dir,
    category: t.category || "other",
    note: t.note || "",
    person: name(t.personId),
    paidBy: name(t.paidBy),
    split: null,
    date: t.date,
  };
  if (t.shares && t.shares.length > 1) {
    const others = t.shares.filter((s) => s.personId !== "me" && s.personId !== t.paidBy).map((s) => name(s.personId)).filter(Boolean);
    const payerIn = t.paidBy && t.paidBy !== "me" && t.shares.some((s) => s.personId === t.paidBy);
    d.split = { with: payerIn ? [...others, name(t.paidBy)] : others, includeMe: t.shares.some((s) => s.personId === "me") };
  }
  return d;
}

/**
 * openEntry({ txn })          – edit a saved transaction
 * openEntry({ draft, onDone }) – edit a voice draft, returns via onDone(draft|null)
 * openEntry({ type })          – new manual entry
 */
export function openEntry(opts = {}) {
  const s = getState();
  const editingTxn = opts.txn || null;
  let d = editingTxn
    ? txnToDraft(editingTxn)
    : opts.draft
      ? JSON.parse(JSON.stringify(opts.draft))
      : { type: opts.type || "expense", amount: 0, mode: s.settings.defaultMode, category: opts.type === "income" ? "freelance" : "food", note: "", person: opts.person || null, paidBy: null, split: null, date: todayStr() };
  if (d.type === "set_balance") d.type = "expense";
  let amountStr = d.amount ? String(d.amount) : "";
  let newPersonFor = null;

  const sheet = openSheet({ html: "", cls: "entry-sheet", onClose: () => opts.onDone?.(null) });
  let finished = false;

  function peopleChips(field, allowMe = false) {
    const cur = d[field];
    const list = [...getState().people].sort((a, b) => (b.roommate ? 1 : 0) - (a.roommate ? 1 : 0));
    let h = `<div class="chips wrap">`;
    if (allowMe) h += `<button class="chip ${!cur ? "on" : ""}" data-pick="${field}" data-name="">Me</button>`;
    for (const p of list) h += `<button class="chip ${cur && cur.toLowerCase() === p.name.toLowerCase() ? "on" : ""}" data-pick="${field}" data-name="${esc(p.name)}"><i class="dot" style="background:${p.color}"></i>${esc(p.name)}</button>`;
    if (cur && !list.some((p) => p.name.toLowerCase() === cur.toLowerCase())) h += `<button class="chip on" data-pick="${field}" data-name="${esc(cur)}">${esc(cur)} <small>new</small></button>`;
    h += newPersonFor === field
      ? `<span class="chip input"><input id="newPerson" placeholder="Name" autocomplete="off" /><button data-act="addPerson">${icon("check", 16)}</button></span>`
      : `<button class="chip ghost" data-act="newPerson" data-field="${field}">${icon("plus", 14)} New</button>`;
    return h + `</div>`;
  }

  function splitBlock() {
    const on = !!d.split;
    let h = `<div class="row between mt"><label class="lbl">${icon("split", 16)} Split this</label><button class="switch ${on ? "on" : ""}" data-act="toggleSplit" aria-label="Split"><i></i></button></div>`;
    if (!on) return h;
    const names = d.split.with === "roommates" ? roommates().map((p) => p.name) : d.split.with;
    const everyone = [...getState().people].sort((a, b) => (b.roommate ? 1 : 0) - (a.roommate ? 1 : 0));
    h += `<div class="chips wrap mt-s"><button class="chip ${d.split.includeMe ? "on" : ""}" data-act="splitMe">Me</button>`;
    for (const p of everyone) {
      const sel = names.some((n) => n.toLowerCase() === p.name.toLowerCase());
      h += `<button class="chip ${sel ? "on" : ""}" data-split="${esc(p.name)}"><i class="dot" style="background:${p.color}"></i>${esc(p.name)}</button>`;
    }
    h += `</div>`;
    const n = names.length + (d.split.includeMe ? 1 : 0) + (d.paidBy && !names.some((x) => x.toLowerCase() === d.paidBy.toLowerCase()) ? 1 : 0);
    const amt = Number(amountStr) || 0;
    if (n > 1 && amt) h += `<p class="hint">${money(amt / n)} each · ${n} people</p>`;
    return h;
  }

  function render() {
    const cats = d.type === "income" ? INCOME_CATEGORIES : CATEGORIES;
    const isPersonType = PERSON_TYPES.includes(d.type);
    const amt = amountStr || "0";
    sheet.set(`
      <div class="row between">
        <h3 class="sheet-title">${editingTxn ? "Edit entry" : opts.draft ? "Fix entry" : "New entry"}</h3>
        ${editingTxn ? `<button class="icon-btn danger" data-act="delete" aria-label="Delete">${icon("trash", 20)}</button>` : ""}
      </div>
      <div class="chips scroll types">${TYPE_ORDER.map((t) => `<button class="chip type-${t} ${d.type === t ? "on" : ""}" data-type="${t}">${TYPES[t].label}</button>`).join("")}</div>
      <div class="amount-display type-${d.type}"><span class="cur">₹</span><span class="num">${esc(formatTyping(amt))}</span><span class="caret"></span></div>
      <div class="chips quick">${[10, 50, 100, 500].map((v) => `<button class="chip ghost" data-plus="${v}">+${v}</button>`).join("")}</div>
      <div class="keypad">${["1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫"].map((k) => `<button class="key" data-key="${k}">${k === "⌫" ? icon("backspace", 22) : k}</button>`).join("")}</div>

      ${d.type === "due"
        ? `<div class="seg mt"><button class="${d.dir !== "less" ? "on" : ""}" data-dir="add">${icon("arrowIn", 18)} Owes me more</button><button class="${d.dir === "less" ? "on" : ""}" data-dir="less">${icon("arrowOut", 18)} Owes me less</button></div><p class="hint">Only updates their due — your cash and bank don't change.</p>`
        : d.type === "transfer"
        ? `<div class="seg mt"><button class="${d.mode === "online" ? "on" : ""}" data-transfer="online">${icon("bank", 18)} Bank → Cash</button><button class="${d.mode === "cash" ? "on" : ""}" data-transfer="cash">${icon("cash", 18)} Cash → Bank</button></div>`
        : d.type === "expense" && d.paidBy
          ? ""
          : `<div class="seg mt"><button class="${d.mode === "cash" ? "on" : ""}" data-mode="cash">${icon("cash", 18)} Cash</button><button class="${d.mode === "online" ? "on" : ""}" data-mode="online">${icon("bank", 18)} Online</button></div>`}

      ${d.type === "expense" || d.type === "income" ? `<label class="lbl mt">Category</label><div class="cat-grid">${cats.map((c) => `<button class="cat ${d.category === c.id ? "on" : ""}" data-cat="${c.id}" style="--c:${c.color}"><span>${c.icon}</span>${c.label}</button>`).join("")}</div>` : ""}

      ${isPersonType ? `<label class="lbl mt">${d.type === "lent" ? "Lent to" : d.type === "borrowed" ? "Borrowed from" : d.type === "got_back" ? "Who paid you back?" : d.type === "due" ? "Whose due?" : "Paid back to"}</label>${peopleChips("person")}` : ""}

      ${d.type === "expense" ? `<label class="lbl mt">Paid by</label>${peopleChips("paidBy", true)}${splitBlock()}` : ""}

      <label class="lbl mt">Note</label>
      <input class="field" id="note" value="${esc(d.note)}" placeholder="${d.type === "expense" || PERSON_TYPES.includes(d.type) ? "What was it for? (shows in their statement)" : "Optional note"}" autocomplete="off" />

      <div class="chips mt">
        <button class="chip ${d.date === todayStr() ? "on" : ""}" data-date="${todayStr()}">Today</button>
        <button class="chip ${d.date === addDays(todayStr(), -1) ? "on" : ""}" data-date="${addDays(todayStr(), -1)}">Yesterday</button>
        <label class="chip ${d.date < addDays(todayStr(), -1) ? "on" : ""}">${icon("calendar", 14)} ${d.date < addDays(todayStr(), -1) ? esc(d.date) : "Pick"}<input type="date" id="datePick" max="${todayStr()}" value="${d.date}" /></label>
      </div>
      <button class="btn primary big mt sticky-save" data-act="save">${icon("check", 20)} ${opts.draft ? "Done" : "Save"}</button>
    `);
    const np = sheet.el.querySelector("#newPerson");
    if (np) {
      np.focus();
      np.addEventListener("keydown", (e) => e.key === "Enter" && addPerson());
    }
    sheet.el.querySelector("#note").addEventListener("input", (e) => (d.note = e.target.value));
    sheet.el.querySelector("#datePick").addEventListener("change", (e) => { if (e.target.value) { d.date = e.target.value; render(); } });
  }

  function addPerson() {
    const v = sheet.el.querySelector("#newPerson")?.value.trim();
    if (v) d[newPersonFor] = v.charAt(0).toUpperCase() + v.slice(1);
    newPersonFor = null;
    render();
  }

  function updateAmountOnly() {
    const el = sheet.el.querySelector(".amount-display .num");
    if (el) el.textContent = formatTyping(amountStr || "0");
    if (d.split) render();
  }

  sheet.el.addEventListener("click", async (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const ds = b.dataset;
    if (ds.key) {
      haptic();
      if (ds.key === "⌫") amountStr = amountStr.slice(0, -1);
      else if (ds.key === ".") { if (!amountStr.includes(".")) amountStr = (amountStr || "0") + "."; }
      else if (!(amountStr.includes(".") && amountStr.split(".")[1].length >= 2) && amountStr.replace(".", "").length < 9) amountStr = amountStr === "0" ? ds.key : amountStr + ds.key;
      return updateAmountOnly();
    }
    if (ds.plus) { haptic(); amountStr = String(Math.round(((Number(amountStr) || 0) + Number(ds.plus)) * 100) / 100); return updateAmountOnly(); }
    if (ds.type) {
      d.type = ds.type;
      if (ds.type === "income" && !INCOME_CATEGORIES.some((c) => c.id === d.category)) d.category = "freelance";
      if (ds.type === "expense" && !CATEGORIES.some((c) => c.id === d.category)) d.category = "food";
      if (ds.type === "transfer") { d.mode = "online"; d.toMode = "cash"; }
      if (ds.type === "due") d.dir = d.dir || "add";
      return render();
    }
    if (ds.mode) { d.mode = ds.mode; return render(); }
    if (ds.dir) { d.dir = ds.dir; return render(); }
    if (ds.transfer) { d.mode = ds.transfer; d.toMode = ds.transfer === "online" ? "cash" : "online"; return render(); }
    if (ds.cat) { d.category = ds.cat; return render(); }
    if (ds.date) { d.date = ds.date; return render(); }
    if (ds.pick) { d[ds.pick] = ds.name || null; return render(); }
    if (ds.split) {
      let list = d.split.with === "roommates" ? roommates().map((p) => p.name) : [...d.split.with];
      const i = list.findIndex((n) => n.toLowerCase() === ds.split.toLowerCase());
      if (i >= 0) list.splice(i, 1); else list.push(ds.split);
      d.split.with = list;
      return render();
    }
    switch (ds.act) {
      case "toggleSplit":
        d.split = d.split ? null : { with: "roommates", includeMe: true };
        if (d.split && !roommates().length) toast("Tip: mark roommates in People to split in one tap");
        return render();
      case "splitMe": d.split.includeMe = !d.split.includeMe; return render();
      case "newPerson": newPersonFor = ds.field; return render();
      case "addPerson": return addPerson();
      case "delete":
        if (await confirmSheet({ title: "Delete this entry?", text: "This can't be undone." })) {
          update((st) => { st.txns = st.txns.filter((t) => t.id !== editingTxn.id); });
          finished = true;
          sheet.close();
          toast("Deleted");
        }
        return;
      case "save": return save();
    }
  });

  function save() {
    d.amount = Number(amountStr) || 0;
    if (!d.amount) { toast("Enter an amount", "err"); haptic("medium"); return; }
    if (PERSON_TYPES.includes(d.type) && !d.person) { toast("Pick a person", "err"); return; }
    const clean = sanitizeDraft(d);
    if (d.type === "expense" && !d.paidBy) clean.paidBy = null;
    if (clean.split && clean.split.with !== "roommates" && !clean.split.with.length && !(clean.paidBy && clean.split.includeMe)) clean.split = null;
    haptic("medium");
    if (opts.draft) {
      finished = true;
      opts.onDone?.(clean);
      opts.onDone = null;
      sheet.close();
      return;
    }
    const t = draftToTxn(clean);
    const newId = editingTxn ? editingTxn.id : uid();
    update((st) => {
      if (editingTxn) {
        const i = st.txns.findIndex((x) => x.id === editingTxn.id);
        st.txns[i] = { id: editingTxn.id, created: editingTxn.created, ...t };
      } else st.txns.push({ id: newId, created: Date.now(), ...t });
    });
    if (!editingTxn) { learnItems([clean]); announceSaved([newId]); }
    finished = true;
    sheet.close();
    toast(editingTxn ? "Updated" : `Saved ${money(t.amount)}`, "ok");
  }

  render();
  return sheet;
}

function formatTyping(s) {
  const [i, f] = s.split(".");
  const int = Number(i || 0).toLocaleString("en-IN");
  return f !== undefined ? `${int}.${f}` : int;
}
