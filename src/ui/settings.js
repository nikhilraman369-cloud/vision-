import { getState, update, totals, money, todayStr, resetAll, replaceState, addDays, ensurePerson } from "../store.js";
import { esc, icon, openSheet, toast, confirmSheet, haptic } from "./kit.js";
import { testAi, friendlyAiError } from "../ai.js";
import { shareFile, setReminder } from "../native.js";
import { toCsv } from "./history.js";
import { editRoommates } from "./people.js";
import { openDictionary } from "./dictionary.js";
import { lockSupported, lockStatus, verify } from "../lock.js";
import { backupNow, lastBackup, BACKUP_FOLDER } from "../backup.js";

/** Reads a Kharcha backup file the user picked and replaces current data. */
export async function restoreFromFile(file) {
  const data = JSON.parse(await file.text());
  if (!data || !Array.isArray(data.txns) || !data.settings) throw new Error("That's not a Kharcha backup");
  const { app, savedAt, ...clean } = data;
  replaceState({ ...clean, onboarded: true });
  return data.txns.length;
}

export function openBalances() {
  const T = totals();
  const s = openSheet({
    html: `<h3 class="sheet-title">Update balances</h3>
      <p class="muted small">Type what you actually have right now. Kharcha records the difference so everything matches.</p>
      <label class="lbl mt">${icon("cash", 16)} Cash in hand</label>
      <div class="money-field"><span>₹</span><input id="bc" inputmode="decimal" value="${Math.round(T.cash * 100) / 100}"/></div>
      <label class="lbl mt">${icon("bank", 16)} Online / bank (UPI)</label>
      <div class="money-field"><span>₹</span><input id="bo" inputmode="decimal" value="${Math.round(T.online * 100) / 100}"/></div>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save balances</button>`,
  });
  s.el.querySelectorAll("input").forEach((i) => i.addEventListener("focus", () => i.select()));
  s.el.addEventListener("click", (e) => {
    if (e.target.closest("[data-a]")?.dataset.a !== "save") return;
    const c = Number(s.el.querySelector("#bc").value.replace(/[,₹\s]/g, ""));
    const o = Number(s.el.querySelector("#bo").value.replace(/[,₹\s]/g, ""));
    if (Number.isNaN(c) || Number.isNaN(o)) return toast("Enter numbers only", "err");
    const now = totals();
    update((st) => {
      const add = (mode, delta) => { if (Math.abs(delta) >= 0.01) st.txns.push({ id: Math.random().toString(36).slice(2), created: Date.now(), type: "adjust", mode, amount: Math.round(delta * 100) / 100, date: todayStr(), note: "Balance update" }); };
      if (!st.txns.length && !st.settings.openingCash && !st.settings.openingOnline) { st.settings.openingCash = c; st.settings.openingOnline = o; }
      else { add("cash", c - now.cash); add("online", o - now.online); }
    });
    haptic("medium");
    s.close();
    toast("Balances updated", "ok");
  });
}

export function openGoal() {
  const g = getState().settings.goal;
  const s = openSheet({
    html: `<h3 class="sheet-title">${icon("target", 20)} Earning target</h3>
      <label class="lbl mt">Name</label><input class="field" id="gl" value="${esc(g.label)}"/>
      <label class="lbl mt">Target amount</label><div class="money-field"><span>₹</span><input id="gt" inputmode="decimal" value="${g.target}"/></div>
      <div class="row gap mt"><div class="grow"><label class="lbl">From</label><input class="field" type="date" id="gs" value="${g.start}"/></div><div class="grow"><label class="lbl">Deadline</label><input class="field" type="date" id="ge" value="${g.end}"/></div></div>
      <p class="muted small mt-s">All "Income" entries between these dates count toward the target.</p>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save target</button>`,
  });
  s.el.addEventListener("click", (e) => {
    if (e.target.closest("[data-a]")?.dataset.a !== "save") return;
    const target = Number(s.el.querySelector("#gt").value.replace(/[,₹\s]/g, ""));
    const start = s.el.querySelector("#gs").value, end = s.el.querySelector("#ge").value;
    if (!target || !start || !end || end < start) return toast("Check the amount and dates", "err");
    update((st) => { st.settings.goal = { label: s.el.querySelector("#gl").value.trim() || "Target", target, start, end }; });
    s.close();
    toast("Target saved", "ok");
  });
}

export function openSettings() {
  const sheet = openSheet({ html: "", full: true });
  const render = () => {
    const st = getState().settings;
    const ai = st.ai;
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close">${icon("back")}</button><h3 class="sheet-title m0">Settings</h3><span style="width:40px"></span></div>

      <div class="set-group"><div class="set-h">${icon("book", 16)} Voice dictionary</div>
        <p class="muted small">Instant and offline. Start each entry with a command word — “purchased dosa 80 given 300 to Rahul split 400 between us”.</p>
        <div class="row gap mt-s">
          <button class="btn ghost grow" data-a="dict" data-tab="commands">${icon("book", 16)} Commands</button>
          <button class="btn ghost grow" data-a="dict" data-tab="words">My words · ${Object.keys(getState().dictionary.items).length}</button>
        </div>
        <button class="btn ghost mt-s" data-a="dict" data-tab="fixes">${icon("swap", 16)} Word fixes · ${getState().dictionary.fixes.length}</button>
      </div>

      <div class="set-group"><div class="set-h">${icon("spark", 16)} AI (optional · needs internet)</div>
        <p class="muted small">Not needed — the dictionary handles everything. Only turn this on if you want free-form talking instead of commands.</p>
        <div class="seg mt-s three">
          <button class="${ai.provider === "none" ? "on" : ""}" data-prov="none">Offline</button>
          <button class="${ai.provider === "gemini" ? "on" : ""}" data-prov="gemini">Gemini</button>
          <button class="${ai.provider === "claude" ? "on" : ""}" data-prov="claude">Claude</button>
        </div>
        ${ai.provider === "gemini" ? `
          <p class="small mt-s"><b class="lime">Best for accents:</b> Gemini listens to your actual voice recording, not just the phone's text. Free key at <span class="mono">aistudio.google.com</span> → Get API key.</p>
          <label class="lbl mt-s">${icon("key", 14)} Gemini API key</label><input class="field mono" id="gk" type="password" value="${esc(ai.geminiKey)}" placeholder="AIza…" autocomplete="off"/>
          <label class="lbl mt-s">Model</label><input class="field mono" id="gm" value="${esc(ai.geminiModel)}"/>
          <div class="row between mt-s"><label class="lbl">AI listens to raw audio</label><button class="switch ${ai.audioMode !== false ? "on" : ""}" data-a="audio"><i></i></button></div>` : ""}
        ${ai.provider === "claude" ? `
          <p class="small mt-s">Phone transcribes, Claude understands and fixes what was misheard. Key from <span class="mono">console.anthropic.com</span>.</p>
          <label class="lbl mt-s">${icon("key", 14)} Claude API key</label><input class="field mono" id="ck" type="password" value="${esc(ai.claudeKey)}" placeholder="sk-ant-…" autocomplete="off"/>
          <label class="lbl mt-s">Model</label>
          <div class="seg mt-s"><button class="${ai.claudeModel === "claude-opus-5-5" ? "on" : ""}" data-cm="claude-opus-5-5">Opus 5.5 · smartest</button><button class="${ai.claudeModel === "claude-haiku-5-5" ? "on" : ""}" data-cm="claude-haiku-5-5">Haiku 5.5 · fastest</button></div>` : ""}
        ${ai.provider !== "none" ? `<button class="btn ghost mt-s" data-a="test">${icon("wand", 16)} Save & test key</button><p class="muted tiny mt-s">Your key stays on this phone and is sent only to ${ai.provider === "claude" ? "Anthropic" : "Google"}.</p>` : ""}
      </div>

      <div class="set-group"><div class="set-h">${icon("mic", 16)} Voice</div>
        <label class="lbl">Accent / language</label>
        <div class="seg mt-s three"><button class="${st.voiceLang === "en-IN" ? "on" : ""}" data-lang="en-IN">English (India)</button><button class="${st.voiceLang === "en-US" ? "on" : ""}" data-lang="en-US">US</button><button class="${st.voiceLang === "en-GB" ? "on" : ""}" data-lang="en-GB">UK</button></div>
        <label class="lbl mt">When I don't say cash or online, assume</label>
        <div class="seg mt-s"><button class="${st.defaultMode === "online" ? "on" : ""}" data-dm="online">${icon("bank", 16)} Online</button><button class="${st.defaultMode === "cash" ? "on" : ""}" data-dm="cash">${icon("cash", 16)} Cash</button></div>
      </div>

      <div class="set-group"><div class="set-h">${icon("bell", 16)} Daily reminder</div>
        <div class="row between"><label class="lbl">Remind me to log</label><button class="switch ${st.reminder.on ? "on" : ""}" data-a="rem"><i></i></button></div>
        ${st.reminder.on ? `<input class="field mt-s" type="time" id="rt" value="${st.reminder.time}"/>` : ""}
      </div>

      <div class="set-group"><div class="set-h">${icon("people", 16)} Money setup</div>
        <button class="set-row" data-a="name"><span>Your name</span><b>${esc(st.name || "Add")}</b></button>
        <button class="set-row" data-a="roommates"><span>Roommates</span><b>${getState().people.filter((p) => p.roommate).map((p) => esc(p.name)).join(", ") || "Add"}</b></button>
        <button class="set-row" data-a="upi"><span>Your UPI ID <small class="muted">(added to WhatsApp reminders)</small></span><b>${esc(st.upiId || "Add")}</b></button>
        <button class="set-row" data-a="balances"><span>Cash & online balance</span><b>${money(totals().cash)} · ${money(totals().online)}</b></button>
        <button class="set-row" data-a="goal"><span>Earning target</span><b>${money(st.goal.target)} by ${new Date(st.goal.end + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" })}</b></button>
      </div>

      <div class="set-group"><div class="set-h">${icon("key", 16)} Privacy & safety</div>
        <div class="row between"><div><label class="lbl m0">Fingerprint lock</label><p class="tiny muted">Asks again after 5 minutes away. Phone PIN works too.</p></div><button class="switch ${st.lock?.on ? "on" : ""}" data-a="lock" ${lockSupported() ? "" : "disabled"}><i></i></button></div>
        <div class="row between mt"><div><label class="lbl m0">Automatic daily backup</label><p class="tiny muted">${(() => { const b = lastBackup(); return b.at ? `Last: ${new Date(b.at).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" })} · ${BACKUP_FOLDER}` : `Saved to ${BACKUP_FOLDER} — survives uninstall`; })()}</p></div><button class="switch ${st.backup?.on !== false ? "on" : ""}" data-a="autobackup"><i></i></button></div>
        <button class="btn ghost mt-s" data-a="backupNow">${icon("refresh", 16)} Back up now</button>
      </div>

      <div class="set-group"><div class="set-h">${icon("share", 16)} Your data</div>
        <p class="muted small">Everything is stored only on this phone. To move to a new install: Restore → open ${BACKUP_FOLDER} → pick the newest file.</p>
        <div class="row gap mt-s"><button class="btn ghost grow" data-a="backup">${icon("share", 16)} Backup</button><label class="btn ghost grow">${icon("refresh", 16)} Restore<input type="file" id="restore" accept="application/json,.json" hidden/></label></div>
        <button class="btn ghost mt-s" data-a="csv">${icon("copy", 16)} Export CSV (Excel)</button>
        <button class="btn ghost danger-text mt-s" data-a="reset">${icon("trash", 16)} Erase everything</button>
      </div>
      <p class="center tiny muted">Kharcha 1.0 · made for 5-minute days</p>
    `);
    sheet.el.querySelector("#restore")?.addEventListener("change", restore);
    sheet.el.querySelector("#rt")?.addEventListener("change", async (e) => {
      update((s) => { s.settings.reminder.time = e.target.value; });
      await setReminder(true, e.target.value).catch((err) => toast(err.message, "err"));
      toast("Reminder set for " + e.target.value, "ok");
    });
    for (const [id, path] of [["gk", "geminiKey"], ["gm", "geminiModel"], ["ck", "claudeKey"]]) {
      sheet.el.querySelector("#" + id)?.addEventListener("change", (e) => update((s) => { s.settings.ai[path] = e.target.value.trim(); }));
    }
  };

  async function restore(e) {
    const f = e.target.files?.[0];
    if (!f) return;
    try {
      if (!(await confirmSheet({ title: "Restore backup?", text: "This replaces what's in the app now with the backup.", ok: "Restore", danger: false }))) return;
      const n = await restoreFromFile(f);
      toast(`Restored ${n} entries ✓`, "ok");
      render();
    } catch (err) {
      toast(err.message || "Couldn't read file", "err");
    }
  }

  sheet.el.addEventListener("click", async (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const d = b.dataset;
    if (d.a === "dict") return openDictionary({ tab: d.tab, onClose: render });
    if (d.prov) { update((s) => { s.settings.ai.provider = d.prov; }); return render(); }
    if (d.cm) { update((s) => { s.settings.ai.claudeModel = d.cm; }); return render(); }
    if (d.lang) { update((s) => { s.settings.voiceLang = d.lang; }); return render(); }
    if (d.dm) { update((s) => { s.settings.defaultMode = d.dm; }); return render(); }
    switch (d.a) {
      case "close": return sheet.close();
      case "audio": update((s) => { s.settings.ai.audioMode = s.settings.ai.audioMode === false; }); return render();
      case "test": {
        for (const [id, path] of [["gk", "geminiKey"], ["gm", "geminiModel"], ["ck", "claudeKey"]]) {
          const el = sheet.el.querySelector("#" + id);
          if (el) update((s) => { s.settings.ai[path] = el.value.trim(); });
        }
        b.disabled = true;
        b.innerHTML = `<span class="spinner"></span> Testing…`;
        try {
          const n = await testAi();
          toast(n >= 2 ? "AI connected ✓ understood a test sentence" : "Connected, but the test was odd — try again", n >= 2 ? "ok" : "err");
        } catch (err) {
          toast(friendlyAiError(err), "err");
        }
        return render();
      }
      case "rem": {
        const on = !getState().settings.reminder.on;
        try {
          await setReminder(on, getState().settings.reminder.time);
          update((s) => { s.settings.reminder.on = on; });
          if (on) toast("Daily reminder on at " + getState().settings.reminder.time, "ok");
        } catch (err) { toast(err.message, "err"); }
        return render();
      }
      case "lock": {
        const on = !getState().settings.lock?.on;
        if (on) {
          const st2 = await lockStatus();
          if (!st2.deviceSecure) return toast("Set a screen lock on your phone first (Settings → Security)", "err");
          if (!(await verify("Confirm to turn on the lock"))) return;
        }
        update((s) => { s.settings.lock = { on }; });
        toast(on ? "Fingerprint lock on 🔒" : "Lock off", "ok");
        return render();
      }
      case "autobackup":
        update((s) => { s.settings.backup = { on: s.settings.backup?.on === false }; });
        return render();
      case "backupNow": {
        try {
          const name = await backupNow();
          toast(name ? `Backed up to ${BACKUP_FOLDER}` : "Backups run in the Android app", name ? "ok" : "");
        } catch (err) { toast("Backup failed: " + (err.message || err), "err"); }
        return render();
      }
      case "upi": {
        const v = prompt("Your UPI ID (e.g. name@okaxis)", getState().settings.upiId || "");
        if (v != null) update((s) => { s.settings.upiId = v.trim(); });
        return render();
      }
      case "name": {
        const v = prompt("Your name", getState().settings.name || "");
        if (v != null) update((s) => { s.settings.name = v.trim(); });
        return render();
      }
      case "roommates": return editRoommates();
      case "balances": return openBalances();
      case "goal": return openGoal();
      case "backup":
        await shareFile(`kharcha-backup-${todayStr()}.json`, JSON.stringify(getState()), "application/json");
        return;
      case "csv":
        await shareFile(`kharcha-${todayStr()}.csv`, toCsv(), "text/csv");
        return;
      case "reset":
        if (await confirmSheet({ title: "Erase everything?", text: "All entries, people and settings will be deleted from this phone." })) {
          resetAll();
          sheet.close();
          location.reload();
        }
        return;
    }
  });
  render();
}

export function openOnboarding(done) {
  let step = 0;
  const data = { name: "", cash: "", online: "", rm: ["", "", ""] };
  const sheet = openSheet({ html: "", full: true, cls: "onboard", onClose: () => finish() });
  let finished = false;
  function finish() {
    if (finished) return;
    finished = true;
    update((s) => {
      s.onboarded = true;
      s.settings.name = data.name.trim();
      s.settings.openingCash = Number(String(data.cash).replace(/[,₹\s]/g, "")) || 0;
      s.settings.openingOnline = Number(String(data.online).replace(/[,₹\s]/g, "")) || 0;
      s.settings.goal.start = todayStr();
      for (const n of data.rm.map((x) => x.trim()).filter(Boolean)) ensurePerson(n).roommate = true;
    });
    done?.();
  }
  const steps = [
    () => `<div class="ob-art">💸</div><h1 class="ob-title">Track money<br/><span class="grad">by just talking.</span></h1>
      <p class="muted">Say “<b class="lime">purchased</b> dosa 80 <b class="lime">given</b> 300 to Rahul <b class="lime">split</b> 400 between us” — Kharcha logs all three instantly. No internet, no API key.</p>
      <label class="lbl mt">What should we call you?</label><input class="field" id="on" placeholder="Your name" value="${esc(data.name)}" autocomplete="off"/>
      <label class="btn ghost mt">${icon("refresh", 16)} Reinstalled? Restore from backup<input type="file" id="obRestore" accept="application/json,.json" hidden/></label>
      <p class="tiny muted mt-s">Pick the newest file in ${BACKUP_FOLDER}.</p>`,
    () => `<div class="ob-art">🏦</div><h1 class="ob-title">What do you have<br/><span class="grad">right now?</span></h1>
      <p class="muted">Rough numbers are fine — you can fix them anytime.</p>
      <label class="lbl mt">${icon("cash", 16)} Cash in hand</label><div class="money-field"><span>₹</span><input id="oc" inputmode="decimal" placeholder="0" value="${esc(data.cash)}"/></div>
      <label class="lbl mt">${icon("bank", 16)} Online / bank (UPI)</label><div class="money-field"><span>₹</span><input id="oo" inputmode="decimal" placeholder="0" value="${esc(data.online)}"/></div>`,
    () => `<div class="ob-art">🏠</div><h1 class="ob-title">Who are your<br/><span class="grad">roommates?</span></h1>
      <p class="muted">Then “rent 24000 split with roommates” just works. Skip if you want.</p>
      ${data.rm.map((n, i) => `<input class="field mt-s" data-rm="${i}" placeholder="Roommate ${i + 1}" value="${esc(n)}" autocomplete="off"/>`).join("")}`,
    () => `<div class="ob-art">🎯</div><h1 class="ob-title">Target:<br/><span class="grad">₹1,00,000 by 3 Aug.</span></h1>
      <p class="muted">Every income you log counts toward it. You'll see exactly how much you need per day to make it — ${money(Math.ceil(100000 / Math.max(1, Math.round((new Date("2027-08-03T12:00:00") - new Date(todayStr() + "T12:00:00")) / 86400000) + 1)))}/day from today.</p>
      <div class="card mt"><b>📖 Your command dictionary</b><p class="small muted">Tap the book icon on Home to see every command word. If the phone mis-hears a name, add a Word fix there once.</p></div>`,
  ];
  function collect() {
    const v = (id) => sheet.el.querySelector(id)?.value;
    if (step === 0) data.name = v("#on") ?? data.name;
    if (step === 1) { data.cash = v("#oc") ?? data.cash; data.online = v("#oo") ?? data.online; }
    if (step === 2) sheet.el.querySelectorAll("[data-rm]").forEach((el) => (data.rm[Number(el.dataset.rm)] = el.value));
  }
  function render() {
    sheet.set(`<div class="ob-dots">${steps.map((_, i) => `<i class="${i === step ? "on" : ""}"></i>`).join("")}</div>
      <div class="ob-body pop">${steps[step]()}</div>
      <div class="ob-actions">${step < steps.length - 1 ? `<button class="btn ghost" data-a="skip">Skip</button>` : "<span></span>"}<button class="btn primary big grow" data-a="next">${step === steps.length - 1 ? "Let's go " + icon("check", 18) : "Next " + icon("chevron", 18)}</button></div>`);
    sheet.el.querySelector("#obRestore")?.addEventListener("change", async (e) => {
      const f = e.target.files?.[0];
      if (!f) return;
      try {
        const n = await restoreFromFile(f);
        finished = true; // keep the restored data as is
        sheet.close();
        done?.();
        toast(`Welcome back — restored ${n} entries ✓`, "ok");
      } catch (err) {
        toast(err.message || "Couldn't read that file", "err");
      }
    });
  }
  sheet.el.addEventListener("click", (e) => {
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (!a) return;
    collect();
    if (step === steps.length - 1) { finish(); sheet.close(); return; }
    step++;
    render();
  });
  render();
  return { addDays };
}
