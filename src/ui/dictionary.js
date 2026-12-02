// The shared dictionary: commands you say, words the app learned, and fixes for mis-heard words.
import { getState, update, CATEGORIES, INCOME_CATEGORIES, catInfo } from "../store.js";
import { DICTIONARY, MODIFIERS, parseCommands } from "../commands.js";
import { esc, icon, openSheet, toast, haptic } from "./kit.js";

const ALL_CATS = [...CATEGORIES, ...INCOME_CATEGORIES.filter((c) => c.id !== "other_income")];

export function openDictionary({ tab = "commands", onClose } = {}) {
  let cur = tab;
  let tryText = "";
  const sheet = openSheet({ html: "", full: true, cls: "dict-sheet", onClose });

  function commandsTab() {
    return `
      <div class="card dict-hero">
        <b>Say your whole day in one go</b>
        <p class="small muted mt-s">Start each entry with a command word. No pauses needed — the app cuts at every command.</p>
        <p class="dict-say">“<b>purchased</b> dosa 80 cash <b>bought</b> chocolates 300 <b>given</b> 500 to Rahul <b>split</b> 1200 electricity between us <b>earned</b> 15000 freelance”</p>
      </div>
      ${DICTIONARY.map((d) => `
        <div class="dict-card">
          <div class="row between"><b>${esc(d.title)}</b></div>
          <div class="chips wrap mt-s">${d.words.map((w) => `<span class="kw">${esc(w)}</span>`).join("")}</div>
          ${d.examples.map((x) => `<p class="ex">“${esc(x)}”</p>`).join("")}
          ${d.hint ? `<p class="tiny muted">${esc(d.hint)}</p>` : ""}
        </div>`).join("")}
      <div class="dict-card"><b>Add anywhere in an entry</b>
        ${MODIFIERS.map((m) => `<div class="mt-s"><span class="small muted">${esc(m.title)}:</span> ${m.words.map((w) => `<span class="kw sm">${esc(w)}</span>`).join(" ")}<p class="tiny muted">${esc(m.hint)}</p></div>`).join("")}
      </div>
      <div class="dict-card">
        <b>${icon("keyboard", 16)} Try a sentence</b>
        <textarea id="tryIt" class="field area sm mt-s" placeholder="given 300 to Rahul purchased dosa 80">${esc(tryText)}</textarea>
        <div id="tryOut" class="try-out"></div>
      </div>`;
  }

  function wordsTab() {
    const items = Object.entries(getState().dictionary.items).sort((a, b) => a[0].localeCompare(b[0]));
    return `
      <p class="small muted">Items you say and their category. The app learns these automatically every time you save — fix a category once and it's remembered.</p>
      <div class="dict-add mt">
        <input class="field" id="newWord" placeholder="Item, e.g. dosa" autocomplete="off"/>
        <select class="field" id="newCat">${ALL_CATS.map((c) => `<option value="${c.id}">${c.icon} ${esc(c.label)}</option>`).join("")}</select>
        <button class="btn primary" data-a="addWord">${icon("plus", 18)}</button>
      </div>
      ${items.length ? `<div class="list mt">${items.map(([w, c]) => {
        const ci = catInfo(c);
        return `<div class="txn"><span class="emo" style="--c:${ci.color}">${ci.icon}</span><div class="grow min0"><div class="t1">${esc(w)}</div><div class="t2">${esc(ci.label)}</div></div><button class="icon-btn sm" data-delword="${esc(w)}" aria-label="Remove">${icon("x", 16)}</button></div>`;
      }).join("")}</div>` : `<div class="empty"><div class="big-emo">📖</div><p class="muted">Nothing learned yet. Log a few days and this fills itself.</p></div>`}`;
  }

  function fixesTab() {
    const fixes = getState().dictionary.fixes;
    return `
      <p class="small muted">If the phone keeps mis-hearing a word, add it here once. Kharcha swaps it before reading your sentence.</p>
      <div class="dict-add mt">
        <input class="field" id="heard" placeholder="Phone hears… (rahool)" autocomplete="off"/>
        <input class="field" id="meant" placeholder="You meant… (Rahul)" autocomplete="off"/>
        <button class="btn primary" data-a="addFix">${icon("plus", 18)}</button>
      </div>
      ${fixes.length ? `<div class="list mt">${fixes.map((f, i) => `<div class="txn"><span class="emo t-transfer">${icon("swap", 18)}</span><div class="grow min0"><div class="t1">${esc(f.heard)} → ${esc(f.meant)}</div></div><button class="icon-btn sm" data-delfix="${i}" aria-label="Remove">${icon("x", 16)}</button></div>`).join("")}</div>` : `<div class="empty"><div class="big-emo">🎯</div><p class="muted">No fixes yet. Common ones: a friend's name, "sweety" → Swiggy.</p></div>`}`;
  }

  function render() {
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close">${icon("back")}</button><h3 class="sheet-title m0">Dictionary</h3><span style="width:42px"></span></div>
      <div class="seg three mt">
        <button class="${cur === "commands" ? "on" : ""}" data-tab="commands">Commands</button>
        <button class="${cur === "words" ? "on" : ""}" data-tab="words">My words</button>
        <button class="${cur === "fixes" ? "on" : ""}" data-tab="fixes">Word fixes</button>
      </div>
      <div class="mt">${cur === "commands" ? commandsTab() : cur === "words" ? wordsTab() : fixesTab()}</div>`);
    const t = sheet.el.querySelector("#tryIt");
    if (t) {
      t.addEventListener("input", () => { tryText = t.value; showTry(); });
      showTry();
    }
  }

  function showTry() {
    const out = sheet.el.querySelector("#tryOut");
    if (!out) return;
    const s = getState();
    const people = s.people.map((p) => ({ name: p.name, roommate: p.roommate, balance: 0 }));
    const res = parseCommands(tryText, { people, defaultMode: s.settings.defaultMode, items: s.dictionary.items, fixes: s.dictionary.fixes }).entries;
    const label = { expense: "Spent", income: "Earned", lent: "Gave", borrowed: "Took", got_back: "Got back", paid_back: "Paid back", transfer: "Moved", set_balance: "Balance" };
    out.innerHTML = res.length
      ? res.map((d) => `<div class="try-row"><span class="badge t-${d.type}">${label[d.type]}</span><span class="grow">${esc(d.person || d.note || catInfo(d.category).label)}${d.split ? " · split" : ""}${d.paidBy ? " · paid by " + esc(d.paidBy) : ""} · ${d.mode}</span><b>₹${d.amount}</b></div>`).join("")
      : tryText.trim() ? `<p class="tiny muted">No amount found yet…</p>` : "";
  }

  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    if (b.dataset.tab) { cur = b.dataset.tab; return render(); }
    if (b.dataset.delword) { update((s) => { delete s.dictionary.items[b.dataset.delword]; }); haptic(); return render(); }
    if (b.dataset.delfix) { update((s) => { s.dictionary.fixes.splice(Number(b.dataset.delfix), 1); }); haptic(); return render(); }
    switch (b.dataset.a) {
      case "close": return sheet.close();
      case "addWord": {
        const w = sheet.el.querySelector("#newWord").value.trim().toLowerCase();
        if (!w) return toast("Type the item", "err");
        const c = sheet.el.querySelector("#newCat").value;
        update((s) => { s.dictionary.items[w] = c; });
        toast(`“${w}” → ${catInfo(c).label}`, "ok");
        return render();
      }
      case "addFix": {
        const heard = sheet.el.querySelector("#heard").value.trim();
        const meant = sheet.el.querySelector("#meant").value.trim();
        if (!heard || !meant) return toast("Fill both boxes", "err");
        update((s) => { s.dictionary.fixes = [...s.dictionary.fixes.filter((f) => f.heard.toLowerCase() !== heard.toLowerCase()), { heard, meant }]; });
        toast(`“${heard}” will become “${meant}”`, "ok");
        return render();
      }
    }
  });
  render();
  return sheet;
}
