import { getState, update, subscribe, totals, sortedTxns, money, prettyDate, todayStr, ensurePerson, uid, myShare, describe } from "../store.js";
import { esc, icon, openSheet, toast, haptic, confirmSheet } from "./kit.js";
import { txnRow } from "./home.js";
import { shareText } from "../native.js";

export function renderPeople(root) {
  const s = getState();
  const T = totals();
  const people = [...s.people].sort((a, b) => Math.abs(T.people[b.id] || 0) - Math.abs(T.people[a.id] || 0));
  const rm = people.filter((p) => p.roommate);
  const others = people.filter((p) => !p.roommate);
  const card = (p) => {
    const bal = T.people[p.id] || 0;
    const st = bal > 0.5 ? `<b class="pos">${money(bal)}</b><small>owes you</small>` : bal < -0.5 ? `<b class="neg">${money(-bal)}</b><small>you owe</small>` : `<b class="muted">Settled</b><small>&nbsp;</small>`;
    return `<button class="person" data-person="${p.id}"><span class="avatar" style="--c:${p.color}">${esc(p.name.slice(0, 1).toUpperCase())}</span><div class="grow min0"><div class="t1">${esc(p.name)}</div><div class="t2">${p.roommate ? "Roommate" : "Friend"}</div></div><div class="bal">${st}</div></button>`;
  };
  root.innerHTML = `
    <header class="top"><h1 class="title">People</h1><button class="icon-btn" data-act="addPerson" aria-label="Add person">${icon("plus")}</button></header>
    <section class="duo">
      <div class="card mini"><span class="label">${icon("arrowIn", 14)} To receive</span><b class="pos">${money(T.receivable)}</b></div>
      <div class="card mini"><span class="label">${icon("arrowOut", 14)} To pay</span><b class="neg">${money(T.payable)}</b></div>
    </section>
    <button class="card split-cta" data-act="splitNew"><span class="tile-ic violet">${icon("split", 20)}</span><div class="grow"><b>Split a bill</b><p class="small muted">${rm.length ? `With ${rm.map((p) => esc(p.name)).join(", ")}` : "Add your 3 roommates first"}</p></div>${icon("chevron", 18)}</button>
    <div class="row between sec-h"><h2>Roommates</h2><button class="link" data-act="roommates">${rm.length ? "Edit" : "Add"}</button></div>
    ${rm.length ? `<div class="list">${rm.map(card).join("")}</div>` : `<p class="muted small empty-line">Add roommates to split rent, bills and groceries in one tap.</p>`}
    <div class="row between sec-h"><h2>Debtors & creditors</h2></div>
    ${others.length ? `<div class="list">${others.map(card).join("")}</div>` : `<p class="muted small empty-line">People appear here when you lend or borrow — or tap + to add.</p>`}
  `;
}

export function openPerson(id, onChange) {
  const p = getState().people.find((x) => x.id === id);
  if (!p) return;
  const sheet = openSheet({ html: "", full: true });
  const render = () => {
    const T = totals();
    const bal = T.people[p.id] || 0;
    const items = sortedTxns(getState().txns.filter((t) => t.personId === p.id || t.paidBy === p.id || (t.shares || []).some((s) => s.personId === p.id)));
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close">${icon("back")}</button><button class="icon-btn" data-a="edit">${icon("edit", 20)}</button></div>
      <div class="person-hero"><span class="avatar xl" style="--c:${p.color}">${esc(p.name.slice(0, 1).toUpperCase())}</span><h2>${esc(p.name)}</h2>
        <div class="hero-num ${bal > 0 ? "pos" : bal < 0 ? "neg" : ""}">${money(Math.abs(bal))}</div>
        <p class="muted">${bal > 0.5 ? `${esc(p.name)} owes you` : bal < -0.5 ? `You owe ${esc(p.name)}` : "All settled up ✨"}</p></div>
      <div class="row gap">
        ${Math.abs(bal) > 0.5 ? `<button class="btn primary grow" data-a="settle">${icon("check", 18)} Settle ${money(Math.abs(bal))}</button>` : ""}
        ${bal > 0.5 ? `<button class="btn ghost" data-a="remind">${icon("send", 18)} Remind</button>` : ""}
      </div>
      <div class="row gap mt-s">
        <button class="btn ghost grow" data-a="lent">${icon("arrowOut", 16)} I gave</button>
        <button class="btn ghost grow" data-a="borrowed">${icon("arrowIn", 16)} I took</button>
      </div>
      <div class="sec-h"><h2>History</h2></div>
      ${items.length ? `<div class="list">${items.map(txnRow).join("")}</div>` : `<p class="muted small empty-line">No entries yet.</p>`}
    `);
  };
  sheet.el.addEventListener("click", async (e) => {
    const t = e.target.closest("[data-txn]");
    if (t) { const { openEntry } = await import("./entry.js"); openEntry({ txn: getState().txns.find((x) => x.id === t.dataset.txn) }); return; }
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (!a) return;
    const bal = totals().people[p.id] || 0;
    if (a === "close") sheet.close();
    if (a === "settle") {
      const mode = getState().settings.defaultMode;
      update((s) => s.txns.push({ id: uid(), created: Date.now(), type: bal > 0 ? "got_back" : "paid_back", amount: Math.round(Math.abs(bal) * 100) / 100, mode, personId: p.id, date: todayStr(), note: "Settled up" }));
      haptic("heavy");
      toast(`Settled with ${p.name} ✓`, "ok");
      render();
    }
    if (a === "remind") {
      const recent = sortedTxns(getState().txns.filter((t) => (t.personId === p.id && t.type === "lent") || (t.shares || []).some((s) => s.personId === p.id && t.paidBy === "me"))).slice(0, 4);
      const lines = recent.map((t) => `• ${describe(t)} (${prettyDate(t.date)})`).join("\n");
      shareText(`Hey ${p.name}! Quick reminder — you owe me ${money(bal)}.${lines ? "\n" + lines : ""}\nUPI whenever you can 🙏`);
    }
    if (a === "lent" || a === "borrowed") {
      const { openEntry } = await import("./entry.js");
      openEntry({ type: a, person: p.name });
    }
    if (a === "edit") editPerson(p, () => { render(); onChange?.(); }, () => sheet.close());
  });
  render();
  const unsub = subscribe(render);
  const origClose = sheet.close;
  sheet.close = () => { unsub?.(); origClose(); };
}

export function editPerson(p, onSaved, onDeleted) {
  const s = openSheet({
    html: `<h3 class="sheet-title">${p ? "Edit person" : "Add person"}</h3>
      <input class="field" id="pn" placeholder="Name" value="${esc(p?.name || "")}" autocomplete="off"/>
      <div class="row between mt"><label class="lbl">Roommate (included in splits)</label><button class="switch ${p?.roommate ? "on" : ""}" id="prm"><i></i></button></div>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save</button>
      ${p ? `<button class="btn ghost danger-text mt-s" data-a="del">${icon("trash", 16)} Remove person</button>` : ""}`,
  });
  const sw = s.el.querySelector("#prm");
  sw.addEventListener("click", () => sw.classList.toggle("on"));
  setTimeout(() => s.el.querySelector("#pn").focus(), 250);
  s.el.addEventListener("click", async (e) => {
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (a === "save") {
      const name = s.el.querySelector("#pn").value.trim();
      if (!name) return toast("Enter a name", "err");
      const roommate = sw.classList.contains("on");
      update((st) => {
        if (p) { const x = st.people.find((y) => y.id === p.id); x.name = name; x.roommate = roommate; }
        else ensurePerson(name, { roommate });
      });
      s.close();
      onSaved?.();
    }
    if (a === "del") {
      const used = getState().txns.some((t) => t.personId === p.id || t.paidBy === p.id || (t.shares || []).some((x) => x.personId === p.id));
      if (used) return toast("They have entries — settle & keep them, or delete their entries first", "err");
      if (await confirmSheet({ title: `Remove ${p.name}?`, text: "They'll be removed from your people list." })) {
        update((st) => { st.people = st.people.filter((x) => x.id !== p.id); });
        s.close();
        onDeleted?.();
      }
    }
  });
}

export function editRoommates() {
  const st = getState();
  const current = st.people.filter((p) => p.roommate).map((p) => p.name);
  while (current.length < 3) current.push("");
  const s = openSheet({
    html: `<h3 class="sheet-title">Your roommates</h3><p class="muted small">Splits divide equally between you and these people.</p>
      <div id="rmList">${current.map((n, i) => `<input class="field mt-s" data-rm="${i}" placeholder="Roommate ${i + 1}" value="${esc(n)}" autocomplete="off"/>`).join("")}</div>
      <button class="btn ghost mt-s" data-a="more">${icon("plus", 16)} Add another</button>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save roommates</button>`,
  });
  s.el.addEventListener("click", (e) => {
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (a === "more") {
      const list = s.el.querySelector("#rmList");
      list.insertAdjacentHTML("beforeend", `<input class="field mt-s" data-rm="${list.children.length}" placeholder="Roommate ${list.children.length + 1}" autocomplete="off"/>`);
    }
    if (a === "save") {
      const names = [...s.el.querySelectorAll("[data-rm]")].map((i) => i.value.trim()).filter(Boolean);
      update((state) => {
        for (const p of state.people) p.roommate = false;
        for (const n of names) {
          const p = ensurePerson(n);
          p.roommate = true;
        }
      });
      s.close();
      toast("Roommates saved", "ok");
    }
  });
}
