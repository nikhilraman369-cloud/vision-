// The voice screen: speak → entries appear as you talk → glance → save.
// The same screen answers questions, takes typed text, and reviews things shared into the app.
import { getState, totals, catInfo, TYPES, money, prettyDate, todayStr, roommates, undo, canUndo } from "../store.js";
import { parseCommands, bestGuess, applyEdit, stripEnding, isUndo } from "../commands.js";
import { parseShared, parsePicture } from "../capture.js";
import { sanitizeDraft, commitDrafts, splitNames, needsPerson, alreadyLogged } from "../resolve.js";
import { ruleLabel, nextDate } from "../plan.js";
import { isQuestion, answer, EXAMPLES } from "../ask.js";
import { startSTT, sttAvailable } from "../voice.js";
import { readPicture, speak, hush } from "../native.js";
import { esc, icon, glyph, openSheet, toast, hideToast, haptic } from "./kit.js";
import { openEntry } from "./entry.js";
import { openDictionary } from "./dictionary.js";

const CHEAT = [
  ["purchased", "dosa 80"],
  ["given", "300 to Rahul"],
  ["taken", "500 from Aman"],
  ["split", "400 sabji between us"],
  ["got back", "200 from Karan"],
  ["earned", "15000 freelance"],
];
const HINTS = ["Swiggy", "Zomato", "GPay", "PhonePe", "Paytm", "UPI", "Blinkit", "Zepto", "Rapido", "Uber", "Ola", "rupees", "lakh", "roommates", "purchased", "split", "borrowed", "lent", "given", "taken", "earned", "paid back", "got back", "sabji", "chai", "dosa"];

/** What the parser needs to know about me. */
export function context() {
  const s = getState();
  const t = totals();
  return {
    today: todayStr(),
    people: s.people.map((p) => ({ name: p.name, roommate: p.roommate, balance: t.people[p.id] || 0 })),
    defaultMode: s.settings.defaultMode,
    ...s.dictionary,
  };
}

const plural = (n) => `${n} entr${n === 1 ? "y" : "ies"}`;
const needsReason = (d) => (["lent", "borrowed", "due"].includes(d.type) || d.split) && !d.note;

export function titleOf(d) {
  const who = d.person || "who?";
  switch (d.type) {
    case "lent": return `Given to ${who}`;
    case "borrowed": return `Taken from ${who}`;
    case "got_back": return `${who} paid you back`;
    case "paid_back": return `Paid back ${who}`;
    case "due": return `${who} ${d.dir === "less" ? "owes less" : "owes more"}`;
    case "transfer": return d.mode === "online" ? "Bank to cash" : "Cash to bank";
    case "set_balance": return `${d.mode === "cash" ? "Cash" : "Online"} balance`;
  }
  return d.note || catInfo(d.category).label;
}

export function signOf(d) {
  if (["income", "borrowed", "got_back"].includes(d.type) || (d.type === "due" && d.dir !== "less")) return "+";
  return ["transfer", "set_balance"].includes(d.type) ? "" : "−";
}

function detailsOf(d) {
  const bits = [];
  if (d.repeat) {
    const next = d.repeat.every === "once" ? d.repeat.date : nextDate(d.repeat, todayStr());
    bits.push(d.repeat.every === "once" ? (["income", "got_back"].includes(d.type) ? "Expected " : "Remind me ") + prettyDate(next).toLowerCase().replace(/^\w/, (c) => (/today|tomorrow/i.test(prettyDate(next)) ? c : c.toUpperCase())) : `${ruleLabel(d.repeat)}`);
  }
  if (["lent", "borrowed", "got_back", "paid_back", "due"].includes(d.type) && d.note) bits.push(d.note);
  if (d.type === "due") bits.push("no money moves");
  else if (d.paidBy) bits.push(`paid by ${d.paidBy}`);
  else if (!["transfer", "set_balance"].includes(d.type)) bits.push(d.mode === "cash" ? "Cash" : "Online");
  if (d.split) {
    const n = splitNames(d).length + (d.split.includeMe ? 1 : 0);
    bits.push(d.split.with === "roommates" && !roommates().length ? "add your roommates to split" : `split ${n}, ${money(d.amount / Math.max(1, n))} each`);
  }
  if (!d.repeat && d.date !== todayStr()) bits.push(prettyDate(d.date));
  return bits;
}

/**
 * openVoice()                       start listening
 * openVoice({ typing: true })       type instead
 * openVoice({ drafts, from })       review things that came from somewhere else
 */
export function openVoice({ typing = false, drafts: given = null, from = "", unsure = false } = {}) {
  hideToast();
  let phase = "listening";
  let heard = "";          // text of finished sessions
  let session = "";        // what this session has heard so far
  let base = [];           // entries from before this session
  let drafts = given ? given.map((d) => sanitizeDraft(d)) : [];
  let ctrl = null;
  let settling = null;     // resolves once the phone has given its final text
  let touched = false;
  let reply = null;
  let endTimer = null;
  let shown = 0;
  let closed = false;
  let round = 0;           // goes up every time listening starts, so late text can't land in a newer round
  const settings = getState().settings;

  const sheet = openSheet({
    html: "", full: true, cls: "voice-sheet",
    onClose: () => { closed = true; ctrl?.cancel(); ctrl = null; clearTimeout(endTimer); hush(); },
  });
  const $ = (q) => sheet.el.querySelector(q);

  const read = (text) => parseCommands(text, context()).entries.map((d) => sanitizeDraft(d)).filter((d) => d.amount > 0);

  // ---------- listening ----------
  async function listen() {
    hush();
    round++;
    phase = "listening";
    session = "";
    base = drafts;
    touched = false;
    shown = 0;
    render();
    haptic("medium");
    try {
      if (!sttAvailable()) throw new Error("Voice isn't available here, so type instead");
      const c = await startSTT({
        lang: settings.voiceLang || "en-IN",
        hints: [...getState().people.map((p) => p.name), ...getState().dictionary.macros.map((m) => m.say), ...HINTS],
        pick: (guesses) => bestGuess(guesses, context()),
        onText: hearing,
        onLevel: (l) => $(".orb")?.style.setProperty("--lvl", Math.max(0, Math.min(1, l)).toFixed(2)),
        onError: (m) => toast(m, "err"),
      });
      if (closed || phase !== "listening") return c.cancel();
      ctrl = c;
    } catch (e) {
      ctrl = null;
      if (closed) return;
      toast(e.message || "The microphone didn't start", "err");
      phase = "typing";
      render();
    }
  }

  let frame = 0;
  function hearing(text) {
    session = text;
    if (!frame) frame = requestAnimationFrame(() => { frame = 0; if (phase === "listening") live(); });
    // "that's all" / "save it" finishes without touching the phone
    clearTimeout(endTimer);
    const { end } = stripEnding(text);
    if (end) endTimer = setTimeout(() => ctrl && finish(end === "save"), 700);
  }

  /** Show what's been understood so far, while still listening. */
  function live() {
    const el = $(".live"), box = $(".live-list");
    if (!el) return;
    const text = stripEnding(session).text;
    el.textContent = text || "Listening";
    el.classList.toggle("dim", !text);
    el.scrollTop = el.scrollHeight;
    $(".cheat")?.classList.toggle("gone", !!text);
    if (isQuestion(text)) {
      const a = answer(text);
      box.innerHTML = a ? `<div class="live-answer"><span>${esc(a.title)}</span><b>${esc(a.big)}</b></div>` : "";
      return;
    }
    const list = applyEdit(text, base) ? [] : read(text);
    // only rows that are new get the entrance animation
    box.innerHTML = list.slice(-6).map((d, i) => {
      const n = Math.max(0, list.length - 6) + i;
      return `<div class="live-row ${n >= shown ? "pop" : ""}">${glyph(d, 16)}<span class="grow ellipsis">${esc(titleOf(d))}</span>${d.person || d.note ? "" : ""}<b class="t-${d.type}">${signOf(d)}${money(d.amount)}</b></div>`;
    }).join("");
    if (list.length > shown) haptic();
    shown = list.length;
    const btn = $("[data-act=done]");
    if (btn) btn.innerHTML = `${icon("check", 22)} ${list.length + base.length ? `Done · ${list.length + base.length}` : "Done"}`;
  }

  /** Go to the list straight away with what we have, then quietly correct it when the final text lands. */
  function finish(saveNow = false) {
    if (!ctrl) return;
    clearTimeout(endTimer);
    const c = ctrl;
    ctrl = null;
    haptic();
    const quick = session, mine = round;
    settling = c.stop().then((final) => {
      settling = null;
      if (closed || mine !== round) return;
      const text = final || quick;
      if (!text.trim()) {
        if (phase !== "review" || !drafts.length) { toast("I didn't hear anything. Try again, or type it.", "err"); phase = base.length ? "review" : "typing"; render(); }
        return;
      }
      if (text !== quick && !touched) understand(text);
      if (saveNow && phase === "review" && drafts.length && !drafts.some((d) => needsPerson(d) || d.unsure)) save();
      else if (saveNow && phase === "review" && drafts.length) toast("Check the marked entry, then save", "err");
    });
    if (quick.trim()) understand(quick);
    else { phase = "waiting"; render(); }
  }

  /** Turn text into: an undo, an answer, an edit to the list, or new entries. */
  function understand(raw) {
    const text = stripEnding(raw).text;
    if (isUndo(text)) {
      if (undo()) toast("Undone", "ok");
      else toast("Nothing to undo", "err");
      return sheet.close();
    }
    if (isQuestion(text)) {
      const a = answer(text);
      const fresh = !reply || reply.title !== a?.title || reply.big !== a?.big;
      reply = a || { title: text, none: true };
      heard = text;
      phase = "answer";
      render();
      if (a && fresh && settings.speak !== false) speak(a.say, settings.voiceLang);
      return;
    }
    const edit = base.length ? applyEdit(text, base) : null;
    if (edit) {
      drafts = edit.drafts;
      toast(edit.message, edit.failed ? "err" : "ok");
    } else {
      drafts = [...base, ...read(text)];
      heard = text;
    }
    phase = "review";
    render();
  }

  async function save() {
    if (settling) await settling;
    const missing = drafts.filter(needsPerson).length;
    if (missing) { toast(missing === 1 ? "Tap the marked entry and pick who" : "Tap the marked entries and pick who", "err"); haptic("medium"); return; }
    if (!drafts.length) return;
    const { ids, repeats } = commitDrafts(drafts);
    haptic("heavy");
    [...sheet.el.querySelectorAll(".draft")].slice(0, 12).forEach((c, i) => c.animate(
      [{ transform: "none", opacity: 1 }, { transform: "translate3d(0,60px,0) scale(.92)", opacity: 0 }],
      { duration: 220, delay: i * 28, easing: "cubic-bezier(.4,0,.8,.6)", fill: "forwards" },
    ));
    setTimeout(() => sheet.close(), Math.min(320, 130 + drafts.length * 28));
    const T = totals();
    const what = ids.length ? `Saved ${plural(ids.length)}` : repeats ? "I'll remind you" : "Already up to date";
    toast(`${what} · cash ${money(T.cash)} · online ${money(T.online)}`, "ok", canUndo() ? { label: "Undo", run: () => undo() && toast("Undone", "ok") } : null);
  }

  // ---------- drawing ----------
  function card(d, i) {
    const flags = [];
    if (needsPerson(d)) flags.push(`<span class="ask">Pick who</span>`);
    else if (d.unsure) flags.push(`<span class="ask">${d.split ? "Check the split" : "Check the amount"}</span>`);
    else if (alreadyLogged(d)) flags.push(`<span class="ask">Looks logged already</span>`);
    else if (needsReason(d)) flags.push(`<span class="ask">For what?</span>`);
    const label = d.repeat ? (d.repeat.every === "once" ? "Coming" : "Repeats") : d.type === "set_balance" ? "Set" : TYPES[d.type].label;
    return `<div class="draft ${needsPerson(d) || d.unsure ? "warn" : ""}" style="--i:${Math.min(i, 10)}">
      <button class="draft-main" data-edit="${i}">${glyph(d)}
        <span class="grow min0"><span class="t1">${esc(titleOf(d))}</span><span class="t2"><span class="badge t-${d.type}">${esc(label)}</span>${esc(detailsOf(d).join(" · "))} ${flags.join("")}</span></span>
        <b class="amt t-${d.type}">${signOf(d)}${money(d.amount)}</b></button>
      ${d.alt ? `<button class="chip alt" data-alt="${i}">${money(d.alt)}?</button>` : ""}
      <button class="icon-btn sm" data-del="${i}" aria-label="Remove ${esc(titleOf(d))}">${icon("x", 16)}</button>
    </div>`;
  }

  const top = (mid, right = "<span class='ghost-btn'></span>") => `<div class="voice-top"><button class="icon-btn" data-act="close" aria-label="Close">${icon("x")}</button>${mid}${right}</div>`;

  function render() {
    if (closed) return;
    if (phase === "listening") {
      sheet.set(`
        ${top(`<span class="pill live-pill"><i></i> Listening</span>`, `<button class="icon-btn" data-act="type" aria-label="Type instead">${icon("keyboard")}</button>`)}
        <div class="orb-stage"><div class="orb" style="--lvl:0.1"><i></i><i></i><i></i></div></div>
        <p class="live dim">Listening</p>
        <div class="live-list"></div>
        ${base.length ? `<p class="hint center">${plural(base.length)} in the list. Add more, or say “change dosa to 90” or “remove auto”.</p>`
          : `<button class="cheat" data-act="dict">${CHEAT.map(([c, rest]) => `<span><b>${c}</b> ${esc(rest)}</span>`).join("")}<em>Say your whole day in one go, or ask “${esc(EXAMPLES[new Date().getMinutes() % EXAMPLES.length])}”</em></button>`}
        <div class="voice-actions"><button class="btn primary big" data-act="done">${icon("check", 22)} Done</button><p class="hint center m0">or just say “that's all”</p></div>`);
    } else if (phase === "waiting") {
      sheet.set(`${top(`<span class="pill">One moment</span>`)}<div class="orb-stage"><div class="orb thinking"><i></i><i></i><i></i></div></div>`);
    } else if (phase === "typing") {
      sheet.set(`
        ${top(`<span class="pill">${icon("keyboard", 14)} Type it like you'd say it</span>`, sttAvailable() ? `<button class="icon-btn" data-act="mic" aria-label="Speak instead">${icon("mic")}</button>` : undefined)}
        <textarea id="typed" class="field area" placeholder="purchased dosa 80 cash given 500 to Rahul split 1200 electricity between us earned 15000 freelance">${esc(session || heard)}</textarea>
        <div class="live-list"></div>
        <button class="btn primary big mt" data-act="readTyped">${icon("check", 20)} Continue</button>
        <button class="btn ghost mt-s" data-act="dict">${icon("book", 16)} Command dictionary</button>`);
      const t = $("#typed");
      t.addEventListener("input", () => { $(".live-list").innerHTML = read(t.value).slice(-5).map((d) => `<div class="live-row">${glyph(d, 16)}<span class="grow ellipsis">${esc(titleOf(d))}</span><b class="t-${d.type}">${signOf(d)}${money(d.amount)}</b></div>`).join(""); });
      setTimeout(() => t.focus(), 260);
    } else if (phase === "answer") {
      const a = reply;
      sheet.set(`
        ${top(`<span class="pill">${icon("ask", 14)} You asked</span>`)}
        <p class="asked">${esc(heard)}</p>
        ${a.none ? `<div class="empty">${icon("ask", 40)}<p>I can only answer from your entries.<br/>Try one of these:</p><div class="chips wrap center-chips">${EXAMPLES.map((x) => `<button class="chip" data-q="${esc(x)}">${esc(x)}</button>`).join("")}</div></div>`
          : `<div class="answer"><span class="label">${esc(a.title)}</span><div class="answer-big">${esc(a.big)}</div>
            ${a.lines.length ? `<div class="list">${a.lines.map(([k, v]) => `<div class="line"><span class="ellipsis">${esc(k)}</span><b>${esc(v)}</b></div>`).join("")}</div>` : ""}</div>`}
        <div class="voice-actions two"><button class="btn ghost big" data-act="mic">${icon("mic", 20)} Ask another</button><button class="btn primary big" data-act="close">${icon("check", 20)} Done</button></div>`);
    } else {
      const spend = drafts.reduce((s, d) => s + (d.type === "expense" && !d.repeat ? d.amount : 0), 0);
      sheet.set(`
        ${top(`<span class="pill ${drafts.length ? "ok" : ""}">${drafts.length ? plural(drafts.length) : "Nothing yet"}</span>`)}
        ${from ? `<p class="from">${icon(unsure ? "scan" : "file", 16)} ${esc(from)}</p>` : `
        <details class="heard"><summary>${icon("mic", 14)} <span class="ellipsis">${esc(heard || "Typed")}</span><b>Fix text</b></summary>
          <textarea id="tx" class="field area sm">${esc(heard)}</textarea>
          <button class="btn ghost mt-s" data-act="reread">${icon("refresh", 16)} Read it again</button></details>`}
        ${drafts.length ? `<div class="drafts">${drafts.map(card).join("")}</div>${spend ? `<p class="hint center">Spending ${money(spend)}. Tap an entry to change it.</p>` : `<p class="hint center">Tap an entry to change it.</p>`}`
          : `<div class="empty">${icon("ask", 40)}<p>I couldn't find an amount in that.<br/>Say it again, or fix the text above.</p></div>`}
        <div class="voice-actions two">
          <button class="btn ghost big" data-act="mic">${icon("mic", 20)} ${drafts.length ? "Add more" : "Try again"}</button>
          <button class="btn primary big" data-act="save" ${drafts.length ? "" : "disabled"}>${icon("check", 20)} Save${drafts.length ? " " + drafts.length : ""}</button>
        </div>`);
    }
  }

  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("[data-act],[data-del],[data-alt],[data-edit],[data-q]");
    if (!b) return;
    if (b.dataset.q) { base = []; return understand(b.dataset.q); }
    if (b.dataset.alt) { // the other way that amount could be read
      const d = drafts[Number(b.dataset.alt)];
      touched = true;
      d.amount = d.alt;
      delete d.alt; delete d.unsure;
      haptic();
      return render();
    }
    if (b.dataset.del) { touched = true; drafts = drafts.filter((_, i) => i !== Number(b.dataset.del)); haptic(); return render(); }
    if (b.dataset.edit) {
      const i = Number(b.dataset.edit);
      touched = true;
      return openEntry({ draft: drafts[i], onDone: (nd) => { if (nd) { drafts = drafts.map((d, k) => (k === i ? nd : d)); render(); } } });
    }
    switch (b.dataset.act) {
      case "close": return sheet.close();
      case "done": return finish();
      case "type": ctrl?.cancel(); ctrl = null; phase = "typing"; return render();
      case "mic": return listen();
      case "dict": return openDictionary();
      case "save": return save();
      case "readTyped": {
        const v = $("#typed").value.trim();
        if (v) { base = drafts; understand(v); }
        return;
      }
      case "reread": {
        const v = $("#tx").value.trim();
        base = [];
        touched = true;
        return understand(v);
      }
    }
  });

  if (given) { phase = "review"; render(); }
  else if (typing) { phase = "typing"; render(); }
  else listen();
  return sheet;
}

/** Bank messages or any text sent to the app. */
export function openSharedText(text) {
  const found = parseShared(text, context());
  if (found.length) return openVoice({ drafts: found, from: found.length === 1 ? "From the message you shared" : `From the ${found.length} messages you shared` });
  // not a bank message: maybe it's written the way I'd say it
  const said = parseCommands(text, context()).entries;
  if (said.length && text.length < 600) return openVoice({ drafts: said, from: "From the text you shared" });
  toast("No payment found in that text", "err");
}

/** A payment screenshot or a photo of a bill, read on the phone. */
export async function openSharedPicture(src) {
  toast("Reading the picture");
  try {
    const { lines } = await readPicture(src);
    const r = parsePicture(lines, context());
    if (!r) return toast("Couldn't find an amount in that picture. Say it instead.", "err");
    openVoice({ drafts: [{ ...r.draft, unsure: !r.sure, alt: r.alt || undefined }], from: "Read from your picture", unsure: !r.sure });
  } catch (e) {
    toast(e.message || "Couldn't read that picture", "err");
  }
}
