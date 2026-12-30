// The shared dictionary: what I can say, my own shortcuts, words it learned, and fixes for mis-heard words.
import { getState, update, CATEGORIES, INCOME_CATEGORIES, catInfo, money } from "../store.js";
import { DICTIONARY, MODIFIERS, HANDSFREE, parseCommands } from "../commands.js";
import { esc, icon, glyph, openSheet, toast, haptic } from "./kit.js";
import { context, titleOf, signOf } from "./voice.js";

const ALL_CATS = [...CATEGORIES, ...INCOME_CATEGORIES.filter((c) => c.id !== "other_income")];
const TABS = [["commands", "Commands"], ["macros", "Shortcuts"], ["words", "My words"], ["fixes", "Fixes"]];

export function openDictionary({ tab = "commands", onClose } = {}) {
  let cur = tab;
  let draft = { say: "", means: "" };
  const sheet = openSheet({ html: "", full: true, cls: "dict-sheet", onClose });
  const $ = (q) => sheet.el.querySelector(q);

  const preview = (text) => parseCommands(text, context()).entries.map((d) => `<div class="live-row">${glyph(d, 16)}<span class="grow ellipsis">${esc(titleOf(d))}${d.split ? " · split" : ""}${d.repeat ? " · repeats" : ""}</span><b class="t-${d.type}">${signOf(d)}${money(d.amount)}</b></div>`).join("");

  const views = {
    commands: () => `
      <div class="field-box"><label class="lbl" for="tryIt">Try a sentence</label><textarea id="tryIt" class="field area sm" placeholder="given 300 to Rahul purchased dosa 80"></textarea><div id="tryOut" class="live-list"></div></div>
      <p class="muted small mt">Start each entry with a command word. Say your whole day in one go.</p>
      ${DICTIONARY.map((d) => `<div class="dict-card"><b>${esc(d.title)}</b><div class="chips wrap mt-s">${d.words.map((w) => `<span class="kw">${esc(w)}</span>`).join("")}</div>${d.examples.map((x) => `<p class="ex">“${esc(x)}”</p>`).join("")}${d.hint ? `<p class="tiny muted">${esc(d.hint)}</p>` : ""}</div>`).join("")}
      <div class="sec-h"><h2>Add to any entry</h2></div>
      <div class="dict-card">${MODIFIERS.map((m) => `<div class="mod"><b>${esc(m.title)}</b> ${m.words.map((w) => `<span class="kw sm">${esc(w)}</span>`).join(" ")}<p class="tiny muted">${esc(m.hint)}</p></div>`).join("")}</div>
      <div class="sec-h"><h2>While it's listening</h2></div>
      <div class="dict-card">${HANDSFREE.map((m) => `<div class="mod"><b>${esc(m.title)}</b> ${m.words.map((w) => `<span class="kw sm">${esc(w)}</span>`).join(" ")}<p class="tiny muted">${esc(m.hint)}</p></div>`).join("")}</div>`,

    macros: () => {
      const list = getState().dictionary.macros;
      return `<p class="muted small">One short phrase that stands for a whole set of entries. Say “office day” and get auto, lunch and chai.</p>
        <div class="field-box mt"><label class="lbl" for="mSay">When I say</label><input class="field" id="mSay" placeholder="office day" value="${esc(draft.say)}" autocomplete="off" autocapitalize="none"/>
          <label class="lbl mt" for="mMeans">It means</label><textarea class="field area sm" id="mMeans" placeholder="purchased auto 60 cash lunch 150 chai 20" autocapitalize="none">${esc(draft.means)}</textarea>
          <div id="mOut" class="live-list">${preview(draft.means)}</div>
          <button class="btn primary mt-s" data-a="addMacro">${icon("plus", 18)} Save shortcut</button></div>
        ${list.length ? `<div class="list mt">${list.map((m, i) => `<div class="txn"><span class="grow min0"><span class="t1">“${esc(m.say)}”</span><span class="t2">${esc(m.means)}</span></span><button class="icon-btn sm" data-editmacro="${i}" aria-label="Edit">${icon("edit", 15)}</button><button class="icon-btn sm" data-delmacro="${i}" aria-label="Remove">${icon("x", 16)}</button></div>`).join("")}</div>` : ""}`;
    },

    words: () => {
      const items = Object.entries(getState().dictionary.items).sort((a, b) => a[0].localeCompare(b[0]));
      return `<p class="muted small">Which category each thing belongs to. Kharcha learns these every time you save.</p>
        <div class="dict-add mt"><input class="field" id="newWord" placeholder="dosa" autocomplete="off" autocapitalize="none"/><select class="field" id="newCat" aria-label="Category">${ALL_CATS.map((c) => `<option value="${c.id}">${esc(c.label)}</option>`).join("")}</select><button class="btn primary" data-a="addWord" aria-label="Add">${icon("plus", 18)}</button></div>
        ${items.length ? `<div class="list mt">${items.map(([w, c]) => `<div class="txn">${glyph({ type: "expense", category: c })}<span class="grow min0"><span class="t1">${esc(w)}</span><span class="t2">${esc(catInfo(c).label)}</span></span><button class="icon-btn sm" data-delword="${esc(w)}" aria-label="Remove">${icon("x", 16)}</button></div>`).join("")}</div>`
          : `<div class="empty">${icon("book", 40)}<p>Nothing learned yet. Log a few days and this fills itself.</p></div>`}`;
    },

    fixes: () => {
      const fixes = getState().dictionary.fixes;
      return `<p class="muted small">If the phone keeps hearing a word wrong, fix it once here.</p>
        <div class="dict-add mt"><input class="field" id="heard" placeholder="Phone hears" autocomplete="off" autocapitalize="none"/><input class="field" id="meant" placeholder="I mean" autocomplete="off"/><button class="btn primary" data-a="addFix" aria-label="Add">${icon("plus", 18)}</button></div>
        ${fixes.length ? `<div class="list mt">${fixes.map((f, i) => `<div class="txn"><span class="grow min0 t1">${esc(f.heard)} <span class="muted">becomes</span> ${esc(f.meant)}</span><button class="icon-btn sm" data-delfix="${i}" aria-label="Remove">${icon("x", 16)}</button></div>`).join("")}</div>`
          : `<div class="empty">${icon("swap", 40)}<p>No fixes yet. A friend's name is the usual one.</p></div>`}`;
    },
  };

  function render() {
    sheet.set(`<div class="row between"><button class="icon-btn" data-a="close" aria-label="Back">${icon("back")}</button><h3 class="sheet-title m0">Dictionary</h3><span class="ghost-btn"></span></div>
      <div class="seg four mt">${TABS.map(([id, label]) => `<button class="${cur === id ? "on" : ""}" data-tab="${id}">${label}</button>`).join("")}</div>
      <div class="mt">${views[cur]()}</div>`);
    $("#tryIt")?.addEventListener("input", (e) => ($("#tryOut").innerHTML = preview(e.target.value)));
    $("#mSay")?.addEventListener("input", (e) => (draft.say = e.target.value));
    $("#mMeans")?.addEventListener("input", (e) => { draft.means = e.target.value; $("#mOut").innerHTML = preview(draft.means); });
  }

  const change = (fn) => { update(fn); haptic(); render(); };
  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const d = b.dataset;
    if (d.tab) { cur = d.tab; render(); sheet.el.scrollTop = 0; return; }
    if (d.delword) return change((s) => { delete s.dictionary.items[d.delword]; });
    if (d.delfix) return change((s) => { s.dictionary.fixes.splice(Number(d.delfix), 1); });
    if (d.delmacro) return change((s) => { s.dictionary.macros.splice(Number(d.delmacro), 1); });
    if (d.editmacro) { draft = { ...getState().dictionary.macros[Number(d.editmacro)] }; render(); sheet.el.scrollTop = 0; return; }
    switch (d.a) {
      case "close": return sheet.close();
      case "addMacro": {
        const say = draft.say.trim().toLowerCase(), means = draft.means.trim();
        if (say.length < 3) return toast("Give it a short phrase", "err");
        const { entries } = parseCommands(means, context());
        if (!entries.length) return toast("Add at least one amount, like “chai 20”", "err");
        draft = { say: "", means: "" };
        change((s) => { s.dictionary.macros = [...s.dictionary.macros.filter((m) => m.say !== say), { say, means }]; });
        return toast(`“${say}” is ${entries.length} entr${entries.length === 1 ? "y" : "ies"} now`, "ok");
      }
      case "addWord": {
        const w = $("#newWord").value.trim().toLowerCase(), c = $("#newCat").value;
        if (!w) return toast("Type the word first", "err");
        change((s) => { s.dictionary.items[w] = c; });
        return toast(`${w} is ${catInfo(c).label}`, "ok");
      }
      case "addFix": {
        const heard = $("#heard").value.trim(), meant = $("#meant").value.trim();
        if (!heard || !meant) return toast("Fill in both", "err");
        change((s) => { s.dictionary.fixes = [...s.dictionary.fixes.filter((f) => f.heard.toLowerCase() !== heard.toLowerCase()), { heard, meant }]; });
        return toast(`${heard} becomes ${meant}`, "ok");
      }
    }
  });
  render();
  return sheet;
}
