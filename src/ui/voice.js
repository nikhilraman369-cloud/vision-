// The voice logging flow: listen → understand → review → save all.
import { getState, totals, catInfo, TYPES, money, prettyDate, todayStr, roommates, learnItems } from "../store.js";
import { parseCommands } from "../commands.js";
import { openDictionary } from "./dictionary.js";
import { sanitizeDraft, commitDrafts, splitNames } from "../resolve.js";
import { aiReady, canAiListen, aiParseText, geminiParseAudio, friendlyAiError } from "../ai.js";
import { startSTT, startRecording, sttAvailable, recordAvailable } from "../voice.js";
import { esc, icon, openSheet, toast, haptic } from "./kit.js";
import { openEntry } from "./entry.js";

const CHEAT = [
  ["purchased", "dosa 80"],
  ["given", "300 to Rahul"],
  ["taken", "500 from Aman"],
  ["split", "400 between us"],
  ["got back", "200 from Karan"],
  ["earned", "15000 freelance"],
];

function localParse(text) {
  const s = getState();
  const t = totals();
  const people = s.people.map((p) => ({ name: p.name, roommate: p.roommate, balance: t.people[p.id] || 0 }));
  return parseCommands(text, { today: todayStr(), people, defaultMode: s.settings.defaultMode, items: s.dictionary.items, fixes: s.dictionary.fixes }).entries;
}

const needsPerson = (d) => ["lent", "borrowed", "got_back", "paid_back", "due"].includes(d.type) && !d.person;
const needsReason = (d) => (["lent", "borrowed", "due"].includes(d.type) || d.split) && !d.note;

export function openVoice({ startTyping = false } = {}) {
  let phase = "listening";
  let transcript = "";
  let pendingAudio = null;
  let aiError = "";
  let sessionText = "";
  let drafts = [];
  let ctrl = null;
  let engine = canAiListen() && recordAvailable() ? "audio" : "stt";
  let usedAi = false;
  let tipTimer;
  const lang = getState().settings.voiceLang || "en-IN";

  const sheet = openSheet({ html: "", full: true, cls: "voice-sheet", onClose: () => { ctrl?.cancel(); clearInterval(tipTimer); } });

  function setLevel(l) {
    const orb = sheet.el.querySelector(".orb");
    if (orb) orb.style.setProperty("--lvl", Math.max(0, Math.min(1, l)).toFixed(3));
  }

  async function listen() {
    phase = "listening";
    render();
    haptic("medium");
    try {
      if (engine === "audio") {
        ctrl = await startRecording({ onLevel: setLevel });
      } else {
        if (!sttAvailable()) throw new Error("Voice isn't available here — type instead");
        sessionText = "";
        ctrl = await startSTT({
          lang,
          hints: [...getState().people.map((p) => p.name), "Swiggy", "Zomato", "GPay", "PhonePe", "Paytm", "UPI", "Blinkit", "Zepto", "Rapido", "Uber", "Ola", "rupees", "lakh", "roommates", "split", "borrowed", "lent", "paid back"],
          onPartial: (txt) => {
            const el = sheet.el.querySelector(".live");
            if (el) { el.textContent = txt || "Listening…"; el.classList.toggle("dim", !txt); el.scrollTop = el.scrollHeight; }
            sessionText = txt;
          },
          onLevel: setLevel,
          onError: (m) => toast(m, "err"),
        });
      }
    } catch (e) {
      ctrl = null;
      toast(e.message || "Mic error", "err");
      phase = "typing";
      render();
    }
  }

  async function finish() {
    if (!ctrl) return;
    const c = ctrl;
    ctrl = null;
    phase = "thinking";
    render();
    haptic("light");
    try {
      if (engine === "audio") {
        const audio = await c.stop();
        if (audio.size < 2000) { toast("Didn't catch anything — try again", "err"); phase = drafts.length ? "review" : "listening"; return drafts.length ? render() : listen(); }
        pendingAudio = audio;
        await sendAudio();
        return;
      } else {
        const fresh = ((await c.stop()) || sessionText).trim();
        if (!fresh) { toast("Didn't catch anything — try again or type", "err"); phase = drafts.length ? "review" : "typing"; return render(); }
        transcript = [transcript, fresh].filter(Boolean).join(". ");
        await understand(fresh);
      }
    } catch (e) {
      toast(friendlyAiError(e), "err");
    }
    phase = "review";
    render();
  }

  // Send the kept recording to Gemini. On failure the recording is kept so nothing you said is lost.
  async function sendAudio() {
    phase = "thinking";
    render();
    try {
      const r = await geminiParseAudio(pendingAudio.base64, pendingAudio.mimeType, setStatus);
      usedAi = true;
      pendingAudio = null;
      transcript = [transcript, r.transcript].filter(Boolean).join(". ");
      addDrafts(r.entries);
      phase = "review";
    } catch (e) {
      aiError = friendlyAiError(e);
      phase = "aifail";
    }
    render();
  }

  function setStatus(msg) {
    const el = sheet.el.querySelector(".think-status");
    if (el) el.textContent = msg;
  }

  async function understand(text) {
    if (!text.trim()) return;
    if (aiReady()) {
      try {
        const r = await Promise.race([aiParseText(text), new Promise((_, rej) => setTimeout(() => rej(new Error("AI took too long")), 8000))]);
        usedAi = true;
        if (r.transcript && drafts.length === 0 && transcript === text) transcript = r.transcript;
        addDrafts(r.entries);
        return;
      } catch (e) {
        toast(friendlyAiError(e) + " · used dictionary", "err");
      }
    }
    addDrafts(localParse(text));
  }

  function addDrafts(list) {
    drafts.push(...list.map((d) => sanitizeDraft(d)).filter((d) => d.amount > 0));
  }

  function draftCard(d, i) {
    const cat = catInfo(d.category);
    const t = d.type === "set_balance" ? { label: "Set balance" } : TYPES[d.type];
    let title = d.note || (d.type === "expense" || d.type === "income" ? cat.label : "");
    const who = d.person || "❓ who?";
    if (d.type === "lent") title = `Gave to ${who}`;
    if (d.type === "borrowed") title = `Took from ${who}`;
    if (d.type === "got_back") title = `${who} paid you back`;
    if (d.type === "paid_back") title = `Paid back ${who}`;
    if (d.type === "due") title = `${who} ${d.dir === "less" ? "owes less" : "owes more"}${d.note ? " · " + d.note : ""}`;
    if (d.type === "transfer") title = d.mode === "online" ? "Bank → Cash" : "Cash → Bank";
    if (d.type === "set_balance") title = `${d.mode === "cash" ? "Cash" : "Online"} balance is ${money(d.amount)}`;
    const bits = [];
    if (d.type === "expense") bits.push(cat.label);
    if (d.paidBy) bits.push(`paid by ${d.paidBy}`);
    else if (!["transfer", "set_balance"].includes(d.type)) bits.push(d.mode === "cash" ? "Cash" : "Online");
    if (d.split) {
      const n = splitNames(d).length + (d.split.includeMe ? 1 : 0);
      bits.push(`split ${n} ways${d.split.with === "roommates" && !roommates().length ? " (set roommates!)" : ""}`);
    }
    if (d.date !== todayStr()) bits.push(prettyDate(d.date));
    if (d.type === "due") bits.splice(0, bits.length, "no money moves");
    const ask = needsReason(d) ? ` <span class="ask">＋ for what?</span>` : "";
    const sign = ["income", "borrowed", "got_back"].includes(d.type) || (d.type === "due" && d.dir !== "less") ? "+" : ["transfer", "set_balance"].includes(d.type) ? "" : "−";
    const icn = d.type === "expense" || d.type === "income" ? `<span class="emo" style="--c:${cat.color}">${cat.icon}</span>` : `<span class="emo t-${d.type}">${icon(d.type === "transfer" ? "swap" : d.type === "set_balance" ? "wand" : d.type === "due" ? "edit" : ["lent", "paid_back"].includes(d.type) ? "arrowOut" : "arrowIn", 18)}</span>`;
    return `<div class="draft pop ${needsPerson(d) ? "warn" : ""}" style="animation-delay:${i * 50}ms" data-i="${i}">
      ${icn}
      <div class="grow min0" data-edit="${i}"><div class="t1">${esc(title)}</div><div class="t2"><span class="badge t-${d.type}">${esc(t.label)}</span> ${esc(bits.join(" · "))}${ask}</div></div>
      <div class="amt t-${d.type}" data-edit="${i}">${sign}${money(d.amount)}</div>
      <button class="icon-btn sm" data-del="${i}" aria-label="Remove">${icon("x", 16)}</button>
    </div>`;
  }

  function render() {
    clearInterval(tipTimer);
    const aiLabel = engine === "audio" ? "AI ears · Gemini" : aiReady() ? `Phone voice + ${getState().settings.ai.provider === "claude" ? "Claude" : "Gemini"}` : "Dictionary mode · instant";
    if (phase === "listening") {
      sheet.set(`
        <div class="voice-top"><button class="icon-btn" data-act="close">${icon("x")}</button><span class="pill">${icon("spark", 14)} ${esc(aiLabel)}</span><button class="icon-btn" data-act="type" aria-label="Type instead">${icon("keyboard")}</button></div>
        <div class="orb-stage"><div class="orb" style="--lvl:0.1"><i></i><i></i><i></i></div></div>
        ${engine === "audio" ? `<p class="live dim">Recording… speak naturally, as long as you want.</p>` : `<p class="live dim">Listening…</p>`}
        ${drafts.length ? `<p class="hint center">${drafts.length} entr${drafts.length === 1 ? "y" : "ies"} so far — keep going</p>` : ""}
        ${engine === "audio" ? "" : `<button class="cheat" data-act="dict">${CHEAT.map(([c, rest]) => `<span><b>${c}</b> ${esc(rest)}</span>`).join("")}<em>${icon("book", 13)} Say them all in one go · tap for full dictionary</em></button>`}
        <div class="voice-actions"><button class="btn primary big round-xl" data-act="done">${icon("check", 22)} Done</button></div>
      `);
    } else if (phase === "thinking") {
      sheet.set(`
        <div class="voice-top"><span></span><span class="pill">${icon("spark", 14)} Understanding</span><span></span></div>
        <div class="orb-stage"><div class="orb thinking"><i></i><i></i><i></i></div></div>
        <p class="live">${esc(transcript || (engine === "audio" ? "AI is listening to your recording…" : "…"))}</p>
        <p class="hint center think-status"></p>
        <div class="shimmer-list"><div></div><div></div><div></div></div>
      `);
    } else if (phase === "aifail") {
      sheet.set(`
        <div class="voice-top"><button class="icon-btn" data-act="close">${icon("x")}</button><span class="pill warn">Recording saved</span><span></span></div>
        <div class="empty"><div class="big-emo">📡</div><p><b>${esc(aiError)}</b><br/><span class="muted">Your recording is kept. Try again in a few seconds, or switch to phone voice.</span></p></div>
        <div class="voice-actions">
          <button class="btn primary big" data-act="retryAudio">${icon("refresh", 20)} Try AI again</button>
          <button class="btn ghost big" data-act="phoneVoice">${icon("mic", 20)} Say it again with phone voice</button>
          <button class="btn ghost" data-act="type">${icon("keyboard", 18)} Type instead</button>
        </div>
      `);
    } else if (phase === "typing") {
      sheet.set(`
        <div class="voice-top"><button class="icon-btn" data-act="close">${icon("x")}</button><span class="pill">${icon("keyboard", 14)} Type it like you'd say it</span>${sttAvailable() || recordAvailable() ? `<button class="icon-btn" data-act="mic">${icon("mic")}</button>` : "<span></span>"}</div>
        <textarea id="typed" class="field area" placeholder="purchased dosa 80 cash bought chocolates 300 given 500 to Rahul split 1200 electricity between us earned 15000 freelance">${esc(transcript)}</textarea>
        <button class="btn primary big mt" data-act="understandTyped">${icon("spark", 20)} Understand</button>
        <button class="btn ghost mt-s" data-act="dict">${icon("book", 16)} Command dictionary</button>
      `);
      setTimeout(() => sheet.el.querySelector("#typed")?.focus(), 250);
    } else {
      const total = drafts.reduce((s, d) => s + (d.type === "expense" ? d.amount : 0), 0);
      sheet.set(`
        <div class="voice-top"><button class="icon-btn" data-act="close">${icon("x")}</button><span class="pill ok">${icon("check", 14)} ${drafts.length} found${usedAi ? " · AI" : ""}</span><span></span></div>
        <details class="heard"><summary>${icon("mic", 14)} <span class="ellipsis">${esc(transcript || "(typed)")}</span><b>Fix text</b></summary>
          <textarea id="tx" class="field area sm">${esc(transcript)}</textarea>
          <button class="btn ghost mt-s" data-act="reread">${icon("refresh", 16)} Re-read this text</button>
        </details>
        ${drafts.length ? `<div class="drafts">${drafts.map(draftCard).join("")}</div><p class="hint center">Tap an entry to fix it${total ? ` · spending ${money(total)}` : ""}</p>` : `<div class="empty"><div class="big-emo">🤔</div><p>Couldn't find any amounts.<br/>Say it again or fix the text above.</p></div>`}
        <div class="voice-actions two">
          <button class="btn ghost big" data-act="more">${icon("mic", 20)} ${drafts.length ? "Add more" : "Try again"}</button>
          <button class="btn primary big" data-act="saveAll" ${drafts.length ? "" : "disabled"}>${icon("check", 20)} Save ${drafts.length || ""}</button>
        </div>
      `);
    }
  }

  sheet.el.addEventListener("click", async (e) => {
    const b = e.target.closest("[data-act],[data-del],[data-edit]");
    if (!b) return;
    if (b.dataset.del) {
      drafts.splice(Number(b.dataset.del), 1);
      haptic();
      return render();
    }
    if (b.dataset.edit) {
      const i = Number(b.dataset.edit);
      openEntry({ draft: drafts[i], onDone: (nd) => { if (nd) { drafts[i] = nd; render(); } } });
      return;
    }
    switch (b.dataset.act) {
      case "close": return sheet.close();
      case "done": return finish();
      case "type":
        ctrl?.cancel();
        ctrl = null;
        phase = "typing";
        return render();
      case "mic": return listen();
      case "retryAudio": return sendAudio();
      case "phoneVoice":
        pendingAudio = null;
        engine = "stt";
        return listen();
      case "understandTyped": {
        const v = sheet.el.querySelector("#typed").value.trim();
        if (!v) return;
        transcript = v;
        phase = "thinking";
        render();
        await understand(v);
        phase = "review";
        return render();
      }
      case "reread": {
        const v = sheet.el.querySelector("#tx").value.trim();
        transcript = v;
        drafts = [];
        usedAi = false;
        phase = "thinking";
        render();
        await understand(v);
        phase = "review";
        return render();
      }
      case "more": return listen();
      case "dict":
        // keep listening underneath; the dictionary is just a peek
        openDictionary();
        return;
      case "saveAll": {
        const missing = drafts.filter(needsPerson).length;
        if (missing) { toast(`Tap the ❓ entr${missing === 1 ? "y" : "ies"} to pick who`, "err"); haptic("medium"); return; }
        learnItems(drafts);
        const n = commitDrafts(drafts);
        haptic("heavy");
        // cards sweep down into the mic, then the sheet slides away
        const cards = [...sheet.el.querySelectorAll(".draft")];
        cards.forEach((c, i) => c.animate(
          [{ transform: "none", opacity: 1 }, { transform: "translate3d(0,60px,0) scale(.9)", opacity: 0 }],
          { duration: 260, delay: i * 35, easing: "cubic-bezier(.4,0,.6,1)", fill: "forwards" },
        ));
        b.disabled = true;
        setTimeout(() => sheet.close(), Math.min(420, 200 + cards.length * 35));
        toast(`Saved ${n} entr${n === 1 ? "y" : "ies"} ✓`, "ok");
        return;
      }
    }
  });

  if (startTyping) { phase = "typing"; render(); } else listen();
  return sheet;
}
