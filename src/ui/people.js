import QR from "qrcode-generator";
import { getState, update, updateWithUndo, undo, subscribe, totals, money, todayStr, ensurePerson, uid, statement } from "../store.js";
import { pickContact, isNative } from "../native.js";
import { openEntry } from "./entry.js";
import { esc, icon, openSheet, toast, haptic, confirmSheet, celebrate } from "./kit.js";
import { buildMessage, openWhatsApp } from "../whatsapp.js";
import { announceSaved } from "../resolve.js";

// Selection mode for bulk WhatsApp
export const peopleState = { selecting: false, picked: new Set() };

const shortDate = (d) => new Date(d + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" });

export function renderPeople(root) {
  const s = getState();
  const T = totals();
  const P = peopleState;
  const people = [...s.people].sort((a, b) => Math.abs(T.people[b.id] || 0) - Math.abs(T.people[a.id] || 0));
  const rm = people.filter((p) => p.roommate);
  const others = people.filter((p) => !p.roommate);
  const card = (p) => {
    const bal = T.people[p.id] || 0;
    const st = bal > 0 ? `<b class="pos">${money(bal)}</b><small>owes you</small>` : bal < 0 ? `<b class="neg">${money(-bal)}</b><small>you owe</small>` : `<b class="muted">Settled</b><small>&nbsp;</small>`;
    const open = statement(p.id, { openOnly: true });
    const last = open[open.length - 1];
    const sub = last && Math.abs(bal) > 0 ? `${esc(last.reason)}${open.length > 1 ? ` +${open.length - 1} more` : ""}` : p.roommate ? "Roommate" : "Friend";
    const check = P.selecting ? `<span class="pick ${P.picked.has(p.id) ? "on" : ""}">${icon("check", 14)}</span>` : "";
    return `<button class="person ${P.selecting && P.picked.has(p.id) ? "picked" : ""}" data-person="${p.id}">${check}<span class="avatar" style="--c:${p.color}">${esc(p.name.slice(0, 1).toUpperCase())}</span><div class="grow min0"><div class="t1">${esc(p.name)}</div><div class="t2">${sub}</div></div><div class="bal">${st}</div></button>`;
  };
  root.innerHTML = `
    <header class="top"><h1 class="title">People</h1>
      <div class="row gap">
        <button class="icon-btn ${P.selecting ? "on" : ""}" data-act="selectMode" aria-label="Message people">${icon(P.selecting ? "x" : "send")}</button>
        <button class="icon-btn" data-act="addPerson" aria-label="Add person">${icon("plus")}</button>
      </div>
    </header>
    ${P.selecting ? `<div class="select-bar"><span>${P.picked.size ? `${P.picked.size} selected` : "Tap people to message"}</span><button class="link" data-act="pickOwing">Everyone who owes me</button></div>` : `
    <section class="duo">
      <div class="card mini"><span class="label">${icon("arrowIn", 14)} To receive</span><b class="pos">${money(T.receivable)}</b></div>
      <div class="card mini"><span class="label">${icon("arrowOut", 14)} To pay</span><b class="neg">${money(T.payable)}</b></div>
    </section>
    <button class="card split-cta" data-act="splitNew">${icon("split", 22)}<div class="grow"><b>Split a bill</b><p class="small muted">${rm.length ? `With ${rm.map((p) => esc(p.name)).join(", ")}` : "Add your 3 roommates first"}</p></div>${icon("chevron", 18)}</button>`}
    <div class="row between sec-h"><h2>Roommates</h2>${P.selecting ? "" : `<button class="link" data-act="roommates">${rm.length ? "Edit" : "Add"}</button>`}</div>
    ${rm.length ? `<div class="list">${rm.map(card).join("")}</div>` : `<p class="muted small empty-line">Add them once, then split rent and sabji in one tap.</p>`}
    <div class="row between sec-h"><h2>Other people</h2></div>
    ${others.length ? `<div class="list">${others.map(card).join("")}</div>` : `<p class="muted small empty-line">People appear here when you give or take money — or tap + to add.</p>`}
    ${P.selecting && P.picked.size ? `<button class="btn primary big send-fab" data-act="sendPicked">${icon("send", 20)} Send on WhatsApp · ${P.picked.size}</button>` : ""}
  `;
}

/** Returns true if the click was handled by the People screen itself. */
export function peopleClick(e, root) {
  const P = peopleState;
  const b = e.target.closest("[data-act],[data-person]");
  if (!b) return false;
  if (b.dataset.act === "selectMode") { P.selecting = !P.selecting; P.picked.clear(); haptic(); renderPeople(root); return true; }
  if (b.dataset.act === "pickOwing") {
    const T = totals();
    getState().people.forEach((p) => (T.people[p.id] || 0) > 0 && P.picked.add(p.id));
    haptic();
    renderPeople(root);
    return true;
  }
  if (b.dataset.act === "sendPicked") { openSendQueue([...P.picked]); return true; }
  if (P.selecting && b.dataset.person) {
    const id = b.dataset.person;
    P.picked.has(id) ? P.picked.delete(id) : P.picked.add(id);
    haptic();
    renderPeople(root);
    return true;
  }
  return false;
}

/** Sends to several people one after another: WhatsApp can only open one chat at a time. */
function openSendQueue(ids) {
  const sent = new Set();
  const sheet = openSheet({ html: "" });
  const render = () => {
    const ppl = ids.map((id) => getState().people.find((p) => p.id === id)).filter(Boolean);
    const next = ppl.find((p) => !sent.has(p.id));
    sheet.set(`<h3 class="sheet-title">${icon("send", 20)} Send statements</h3>
      <p class="muted small">Each opens WhatsApp with their own itemised message. Come back here for the next one.</p>
      <div class="list mt">${ppl.map((p) => {
        const bal = totals().people[p.id] || 0;
        return `<div class="txn"><span class="avatar sm" style="--c:${p.color}">${esc(p.name[0].toUpperCase())}</span><div class="grow min0"><div class="t1">${esc(p.name)}</div><div class="t2">${bal > 0 ? "owes you " + money(bal) : bal < 0 ? "you owe " + money(-bal) : "settled"}${p.phone ? "" : " · pick contact in WhatsApp"}</div></div>
          ${sent.has(p.id) ? `<span class="sent">${icon("check", 16)} Sent</span>` : `<button class="btn ${next === p ? "primary" : "ghost"} sm-btn" data-send="${p.id}">Send</button>`}</div>`;
      }).join("")}</div>
      ${!next ? `<button class="btn primary big mt" data-a="done">${icon("check", 18)} All sent</button>` : ""}`);
  };
  sheet.el.addEventListener("click", async (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    if (b.dataset.a === "done") {
      sheet.close();
      peopleState.selecting = false;
      peopleState.picked.clear();
      window.dispatchEvent(new Event("kh:refresh"));
      return;
    }
    const id = b.dataset.send;
    if (!id) return;
    const p = getState().people.find((x) => x.id === id);
    haptic("medium");
    await openWhatsApp(p, buildMessage(p));
    sent.add(id);
    render();
  });
  render();
}

export function openPerson(id) {
  const p = getState().people.find((x) => x.id === id);
  if (!p) return;
  let unsub = null;
  let showAll = false;
  const sheet = openSheet({ html: "", full: true, onClose: () => unsub?.() });
  const render = () => {
    const T = totals();
    const bal = T.people[p.id] || 0;
    const lines = statement(p.id, { openOnly: !showAll }).reverse();
    const allCount = statement(p.id).length;
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close">${icon("back")}</button><button class="icon-btn" data-a="edit">${icon("edit", 20)}</button></div>
      <div class="person-hero"><span class="avatar xl" style="--c:${p.color}">${esc(p.name.slice(0, 1).toUpperCase())}</span><h2>${esc(p.name)}</h2>
        <div class="hero-num ${bal > 0 ? "pos" : bal < 0 ? "neg" : ""}">${money(Math.abs(bal))}</div>
        <p class="muted">${bal > 0 ? `${esc(p.name)} owes you` : bal < 0 ? `You owe ${esc(p.name)}` : "All settled up"}</p></div>
      ${Math.abs(bal) > 0 ? `<button class="btn primary big" data-a="settle">${icon("check", 18)} ${bal > 0 ? `${esc(p.name)} paid me` : "I paid"} ${money(Math.abs(bal))}</button>` : ""}
      <div class="row gap mt-s">
        <button class="btn ghost grow" data-a="whatsapp">${icon("send", 18)} WhatsApp</button>
        ${bal > 0 ? `<button class="btn ghost grow" data-a="qr">${icon("qr", 18)} Show QR</button>` : ""}
      </div>
      <div class="row gap mt-s">
        <button class="btn ghost grow" data-a="due">${icon("edit", 16)} Due</button>
        <button class="btn ghost grow" data-a="lent">${icon("arrowOut", 16)} I gave</button>
        <button class="btn ghost grow" data-a="borrowed">${icon("arrowIn", 16)} I took</button>
      </div>
      <div class="row between sec-h"><h2>Statement</h2>${allCount > lines.length || showAll ? `<button class="link" data-a="toggleAll">${showAll ? "Pending only" : `Show all ${allCount}`}</button>` : ""}</div>
      ${lines.length ? `<div class="list stmt">${lines.map((l) => `
        <button class="stmt-row" data-txn="${l.t.id}">
          <span class="stmt-date">${shortDate(l.date)}</span>
          <span class="grow min0"><span class="t1">${esc(l.reason)}</span><span class="t2">${l.balance > 0.005 ? `owes ${money(l.balance)}` : l.balance < -0.005 ? `you owe ${money(-l.balance)}` : "settled"}</span></span>
          <b class="${l.delta > 0 ? "pos" : "neg"}">${l.delta > 0 ? "+" : "−"}${money(Math.abs(l.delta))}</b>
        </button>`).join("")}</div>` : `<p class="muted small empty-line">${allCount ? "Nothing pending — tap “Show all” for history." : "No entries yet."}</p>`}
    `);
  };
  sheet.el.addEventListener("click", async (e) => {
    const t = e.target.closest("[data-txn]");
    if (t) return openEntry({ txn: getState().txns.find((x) => x.id === t.dataset.txn) });
    const btn = e.target.closest("[data-a]");
    const a = btn?.dataset.a;
    if (!a) return;
    const bal = totals().people[p.id] || 0;
    if (a === "close") sheet.close();
    if (a === "toggleAll") { showAll = !showAll; render(); }
    if (a === "settle") {
      const id = uid();
      const mode = getState().settings.defaultMode;
      updateWithUndo((s) => s.txns.push({ id, created: Date.now(), type: bal > 0 ? "got_back" : "paid_back", amount: Math.round(Math.abs(bal) * 100) / 100, mode, personId: p.id, date: todayStr(), note: "Settled up" }));
      announceSaved([id]);
      haptic("heavy");
      celebrate(btn, bal > 0 ? "income" : "expense");
      toast(`Settled with ${p.name}, ${mode === "cash" ? "cash" : "online"}`, "ok", { label: "Undo", run: () => undo() && toast("Undone", "ok") });
    }
    if (a === "qr") openQr(p, bal);
    if (a === "whatsapp") { haptic("medium"); openWhatsApp(p, buildMessage(p)); }
    if (a === "lent" || a === "borrowed" || a === "due") {
      openEntry({ type: a, person: p.name });
    }
    if (a === "edit") editPerson(p, render, () => sheet.close());
  });
  render();
  unsub = subscribe(render);
}

/** A QR my roommate scans with any UPI app: my ID, the exact amount and what it's for are filled in. */
export function openQr(p, amount) {
  const upi = getState().settings.upiId;
  if (!upi) return toast("Add your UPI ID in Settings first", "err");
  const reasons = statement(p.id, { openOnly: true }).filter((l) => l.delta > 0).map((l) => l.reason.replace(/\s*\(.*\)/, "").replace(/^Given · /, ""));
  const why = [...new Set(reasons)].slice(-3).join(", ").slice(0, 40) || "Kharcha";
  const link = `upi://pay?pa=${encodeURIComponent(upi)}&pn=${encodeURIComponent(getState().settings.name || "Me")}&am=${amount.toFixed(2)}&cu=INR&tn=${encodeURIComponent(why)}`;
  const q = QR(0, "M");
  q.addData(link);
  q.make();
  const n = q.getModuleCount();
  let path = "";
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (q.isDark(y, x)) path += `M${x} ${y}h1v1h-1z`;
  const s = openSheet({
    html: `<h3 class="sheet-title">${esc(p.name)} pays you ${money(amount)}</h3>
      <p class="muted small">Scan with any UPI app. For: ${esc(why)}.</p>
      <div class="qr"><svg viewBox="-3 -3 ${n + 6} ${n + 6}" shape-rendering="crispEdges" role="img" aria-label="UPI payment QR"><rect x="-3" y="-3" width="${n + 6}" height="${n + 6}" fill="#fff"/><path d="${path}" fill="#000"/></svg></div>
      <p class="hint center">${esc(upi)}</p>
      <button class="btn primary big mt" data-a="got">${icon("check", 18)} Got it</button>`,
  });
  s.el.querySelector("[data-a=got]").addEventListener("click", () => {
    const id = uid();
    updateWithUndo((st) => st.txns.push({ id, created: Date.now(), type: "got_back", amount, mode: "online", personId: p.id, date: todayStr(), note: "Settled up" }));
    announceSaved([id]);
    haptic("heavy");
    s.close();
    toast(`${p.name} paid ${money(amount)}`, "ok", { label: "Undo", run: () => undo() && toast("Undone", "ok") });
  });
}

export function editPerson(p, onSaved, onDeleted) {
  const s = openSheet({
    html: `<h3 class="sheet-title">${p ? "Edit person" : "Add person"}</h3>
      <input class="field" id="pn" placeholder="Name" value="${esc(p?.name || "")}" autocomplete="off"/>
      <label class="lbl mt">WhatsApp number <span class="tiny muted">(optional — opens their chat directly)</span></label>
      <div class="row gap"><input class="field grow" id="pp" inputmode="tel" placeholder="98765 43210" value="${esc(p?.phone || "")}" autocomplete="off"/>${isNative() ? `<button class="icon-btn tall" data-a="contact" aria-label="Pick from contacts">${icon("contact", 20)}</button>` : ""}</div>
      <div class="row between mt"><label class="lbl">Roommate (included in splits)</label><button class="switch ${p?.roommate ? "on" : ""}" id="prm"><i></i></button></div>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save</button>
      ${p ? `<button class="btn ghost danger-text mt-s" data-a="del">${icon("trash", 16)} Remove person</button>` : ""}`,
  });
  const sw = s.el.querySelector("#prm");
  sw.addEventListener("click", () => sw.classList.toggle("on"));
  if (!p) setTimeout(() => s.el.querySelector("#pn").focus(), 250);
  s.el.addEventListener("click", async (e) => {
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (a === "contact") {
      const c = await pickContact().catch(() => ({}));
      if (c.phone) s.el.querySelector("#pp").value = c.phone;
      const n = s.el.querySelector("#pn");
      if (c.name && !n.value.trim()) n.value = c.name.split(" ")[0];
      return;
    }
    if (a === "save") {
      const name = s.el.querySelector("#pn").value.trim();
      const phone = s.el.querySelector("#pp").value.trim();
      if (!name) return toast("Enter a name", "err");
      const roommate = sw.classList.contains("on");
      update((st) => {
        if (p) { const x = st.people.find((y) => y.id === p.id); x.name = name; x.roommate = roommate; x.phone = phone; p.name = name; p.phone = phone; p.roommate = roommate; }
        else Object.assign(ensurePerson(name, { roommate }), { phone });
      });
      s.close();
      onSaved?.();
    }
    if (a === "del") {
      const used = getState().txns.some((t) => t.personId === p.id || t.paidBy === p.id || (t.shares || []).some((x) => x.personId === p.id));
      if (used) return toast("They have entries — delete those first", "err");
      if (await confirmSheet({ title: `Remove ${p.name}?`, text: "They'll be removed from your people list." })) {
        update((st) => { st.people = st.people.filter((x) => x.id !== p.id); });
        s.close();
        onDeleted?.();
      }
    }
  });
}

export function editRoommates(onSaved) {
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
        for (const n of names) ensurePerson(n).roommate = true;
      });
      s.close();
      toast("Roommates saved", "ok");
      onSaved?.();
    }
  });
}
