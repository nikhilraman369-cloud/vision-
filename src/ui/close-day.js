// Close the day: one minute, three steps. What's missing, does the money match, where that leaves me.
import { totals, byDay, txnsOn, todayStr, addDays, spentOn, money, updateWithUndo, uid, prettyDate } from "../store.js";
import { goal, forgotten, dueItems, upcoming, streak, isClosed } from "../plan.js";
import { draftToTxn } from "../resolve.js";
import { esc, icon, glyph, openSheet, toast, hideToast, haptic, celebrate, countUp } from "./kit.js";
import { openVoice, titleOf } from "./voice.js";
import { logUsual, settleRule, txnRow } from "./home.js";

export function openCloseDay() {
  hideToast();
  // just after midnight you're still closing yesterday
  const day = new Date().getHours() < 4 && !isClosed(addDays(todayStr(), -1)) ? addDays(todayStr(), -1) : todayStr();
  let step = 0;
  let cash = "", online = "";
  let why = { cash: "", online: "" };
  const skipped = new Set();
  const sheet = openSheet({ html: "", full: true, cls: "close-sheet" });
  const $ = (q) => sheet.el.querySelector(q);

  const dots = () => `<div class="row between"><button class="icon-btn" data-a="x" aria-label="Close">${icon("x")}</button><div class="ob-dots m0">${[0, 1, 2].map((i) => `<i class="${i === step ? "on" : ""}"></i>`).join("")}</div><span class="ghost-btn"></span></div>`;

  function render() {
    if (step === 0) {
      const list = txnsOn(day);
      const miss = forgotten(day).filter((f) => !skipped.has(f.note));
      const due = dueItems(day);
      sheet.set(`${dots()}
        <h2 class="step-title">Anything missing?</h2>
        <p class="muted">${list.length ? `${list.length} logged ${day === todayStr() ? "today" : "yesterday"}, ${money(spentOn(day))} spent.` : "Nothing logged yet."}</p>
        ${due.length ? `<div class="mt">${due.map((r) => `<div class="ask-card">${glyph(r.draft)}<div class="grow min0"><div class="t1">${esc(titleOf(r.draft))} · ${money(r.draft.amount)}</div><div class="t2">Due</div></div><button class="btn ghost sm-btn" data-skip="${r.id}">Skip</button><button class="btn primary sm-btn" data-done="${r.id}">${["income", "got_back"].includes(r.draft.type) ? "Received" : "Paid"}</button></div>`).join("")}</div>` : ""}
        ${miss.length ? `<label class="lbl mt">You usually have these by now</label>${miss.map((f, i) => `<div class="ask-card">${glyph({ type: "expense", category: f.category })}<div class="grow min0"><div class="t1">${esc(f.note)} · ${money(f.amount)}</div><div class="t2">Most days, not today</div></div><button class="btn ghost sm-btn" data-no="${esc(f.note)}">No</button><button class="btn primary sm-btn" data-add="${i}">Add</button></div>`).join("")}` : ""}
        ${list.length ? `<div class="list mt">${list.slice(0, 5).map(txnRow).join("")}</div>${list.length > 5 ? `<p class="hint center">and ${list.length - 5} more</p>` : ""}` : ""}
        <div class="voice-actions two"><button class="btn ghost big" data-a="say">${icon("mic", 20)} Say more</button><button class="btn primary big" data-a="next">That's all ${icon("chevron", 18)}</button></div>`);
      sheet._miss = miss;
    } else if (step === 1) {
      const T = totals();
      const row = (mode, label, ic) => {
        const typed = mode === "cash" ? cash : online;
        return `<div class="check-row"><label class="lbl" for="c-${mode}">${icon(ic, 16)} ${label}</label>
          <div class="money-field"><span>₹</span><input id="c-${mode}" data-mode="${mode}" inputmode="decimal" value="${esc(typed !== "" ? typed : String(T[mode]))}"/></div>
          <div class="diff" id="d-${mode}"></div></div>`;
      };
      sheet.set(`${dots()}
        <h2 class="step-title">Does this match?</h2>
        <p class="muted">Look in your wallet and your bank app. Change a number only if it's wrong.</p>
        <div class="mt">${row("cash", "Cash in hand", "cash")}${row("online", "Online / bank", "bank")}</div>
        <div class="voice-actions two"><button class="btn ghost big" data-a="back">Back</button><button class="btn primary big" data-a="match">${icon("check", 20)} <span id="matchTxt">Matches</span></button></div>`);
      sheet.el.querySelectorAll("[data-mode]").forEach((i) => {
        i.addEventListener("focus", () => i.select());
        i.addEventListener("input", () => { if (i.dataset.mode === "cash") cash = i.value; else online = i.value; diffs(); });
      });
      diffs();
    } else {
      const g = goal();
      const net = byDay()[day]?.net || 0;
      const n = streak();
      const next = upcoming(7).slice(0, 3);
      sheet.set(`${dots()}
        <div class="closed-hero"><span class="closed-ic">${icon("moon", 34)}</span><h2 class="step-title m0">Day closed</h2><p class="muted">${n > 1 ? `${n} days in a row` : "Come back tomorrow to start a streak"}</p></div>
        <div class="sum3"><div><small>Spent</small><b>${money(spentOn(day))}</b></div><div><small>Earned</small><b>${money(byDay()[day]?.earned || 0)}</b></div><div><small>Net</small><b class="${net >= 0 ? "pos" : "neg"}">${money(Math.round(net), { sign: true })}</b></div></div>
        <section class="card mt"><span class="label">${esc(g.label)}</span>
          <div class="hero-num" id="closedNum">${money(g.have)}</div>
          <div class="goal-track"><i style="transform:scaleX(${Math.max(0.012, g.pct).toFixed(4)})"></i></div>
          <p class="small muted mt-s">${g.remaining <= 0 ? "Target reached." : `${money(Math.round(g.remaining))} to go in ${g.daysLeft} days. Tomorrow needs ${money(Math.ceil(g.perDay))}.`}</p></section>
        ${next.length ? `<label class="lbl mt">Coming up</label><div class="list">${next.map((u) => `<div class="line"><span class="ellipsis">${esc(titleOf(u.rule.draft))} · ${esc(prettyDate(u.date))}</span><b>${money(u.rule.draft.amount)}</b></div>`).join("")}</div>` : ""}
        <div class="voice-actions"><button class="btn primary big" data-a="x">Good night</button></div>`);
      celebrate($(".closed-ic"), net >= 0 ? "income" : "expense", 16);
      const el = $("#closedNum");
      el.dataset.v = Math.round(g.have - net);
      countUp(el, g.have, (v) => money(Math.round(v)), 900);
    }
  }

  const val = (mode) => Number(String(mode === "cash" ? cash : online).replace(/[,₹\s]/g, ""));
  const differs = (mode) => {
    const typed = mode === "cash" ? cash : online;
    if (typed === "" || Number.isNaN(val(mode))) return 0;
    return Math.round((val(mode) - totals()[mode]) * 100) / 100;
  };

  function diffs() {
    let any = false;
    for (const mode of ["cash", "online"]) {
      const d = differs(mode), el = $("#d-" + mode);
      if (d) any = true;
      if (!d) { el.innerHTML = ""; continue; }
      if (!el.firstChild) {
        el.innerHTML = `<p></p><input class="field" placeholder="" autocomplete="off" autocapitalize="sentences"/>`;
        el.querySelector("input").addEventListener("input", (e) => (why[mode] = e.target.value));
      }
      el.querySelector("p").textContent = d < 0 ? `${money(-d)} less than Kharcha thought. What was it?` : `${money(d)} more than Kharcha thought. Where from?`;
      el.querySelector("input").placeholder = d < 0 ? "Chips, auto… (or leave empty)" : "Refund, found it… (or leave empty)";
    }
    $("#matchTxt").textContent = any ? "Fix and close" : "Matches";
  }

  function closeIt() {
    const changes = ["cash", "online"].map((mode) => ({ mode, d: differs(mode), why: why[mode].trim() })).filter((c) => c.d);
    updateWithUndo((s) => {
      changes.forEach((c, i) => {
        const base = { id: uid() + i, created: Date.now() + i, date: day, mode: c.mode };
        // a named gap becomes a real entry; an unnamed one is recorded as a balance fix
        if (c.why) s.txns.push({ ...base, ...draftToTxn({ type: c.d < 0 ? "expense" : "income", amount: Math.abs(c.d), mode: c.mode, category: c.d < 0 ? s.dictionary.items[c.why.toLowerCase()] || "other" : "other_income", note: c.why.charAt(0).toUpperCase() + c.why.slice(1), date: day }) });
        else s.txns.push({ ...base, type: "adjust", amount: c.d, note: "Day close" });
      });
      if (!s.closedDays.includes(day)) s.closedDays = [...s.closedDays, day].slice(-800);
    });
    haptic("heavy");
    step = 2;
    render();
  }

  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const d = b.dataset;
    if (d.add !== undefined) { logUsual(sheet._miss[Number(d.add)], day); return render(); }
    if (d.no) { skipped.add(d.no); return render(); }
    if (d.done) { settleRule(d.done, true); return render(); }
    if (d.skip) { settleRule(d.skip, false); return render(); }
    switch (d.a) {
      case "x": return sheet.close();
      case "say": {
        window.addEventListener("kh:saved", () => step === 0 && render(), { once: true });
        openVoice();
        return;
      }
      case "next": step = 1; return render();
      case "back": step = 0; return render();
      case "match": {
        for (const m of ["cash", "online"]) if ((m === "cash" ? cash : online) !== "" && Number.isNaN(val(m))) return toast("Use numbers only", "err");
        return closeIt();
      }
    }
  });
  render();
  return sheet;
}
