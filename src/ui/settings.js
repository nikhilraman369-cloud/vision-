import { getState, update, updateWithUndo, undo, totals, money, compact, todayStr, resetAll, replaceState, ensurePerson, uid, daysBetween, BIRTHDAY_GOAL } from "../store.js";
import { esc, icon, glyph, openSheet, toast, confirmSheet, askSheet, haptic } from "./kit.js";
import { shareFile, askNotifications, syncNotifications, pickBackupText, addTile, addWidget, isNative, speak } from "../native.js";
import { toCsv } from "./history.js";
import { editRoommates } from "./people.js";
import { openDictionary } from "./dictionary.js";
import { openEntry } from "./entry.js";
import { titleOf } from "./voice.js";
import { ruleLabel } from "../plan.js";
import { addRule } from "./plan.js";
import { lockSupported, lockStatus, verify } from "../lock.js";
import { backupNow, lastBackup, BACKUP_FOLDER } from "../backup.js";

const num = (v) => Number(String(v).replace(/[,₹\s]/g, ""));
const shortDate = (d) => new Date(d + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" });

/** Lets me choose a backup and replaces what's in the app. Returns the number of entries, or null if cancelled. */
export async function restoreBackup() {
  const text = await pickBackupText();
  if (!text) return null;
  let data;
  try { data = JSON.parse(text); } catch { throw new Error("That file isn't a Kharcha backup"); }
  if (!data || !Array.isArray(data.txns) || !data.settings) throw new Error("That file isn't a Kharcha backup");
  const { app, savedAt, ...clean } = data;
  replaceState({ ...clean, onboarded: true });
  return data.txns.length;
}

export function openBalances() {
  const T = totals();
  const s = openSheet({
    html: `<h3 class="sheet-title">What do you have now?</h3>
      <p class="muted small">Type the real amounts. Kharcha records the difference.</p>
      <label class="lbl mt" for="bc">${icon("cash", 16)} Cash in hand</label>
      <div class="money-field"><span>₹</span><input id="bc" inputmode="decimal" value="${T.cash}"/></div>
      <label class="lbl mt" for="bo">${icon("bank", 16)} Online / bank</label>
      <div class="money-field"><span>₹</span><input id="bo" inputmode="decimal" value="${T.online}"/></div>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save</button>`,
  });
  s.el.querySelectorAll("input").forEach((i) => i.addEventListener("focus", () => i.select()));
  s.el.addEventListener("click", (e) => {
    if (e.target.closest("[data-a]")?.dataset.a !== "save") return;
    const c = num(s.el.querySelector("#bc").value), o = num(s.el.querySelector("#bo").value);
    if (Number.isNaN(c) || Number.isNaN(o)) return toast("Use numbers only", "err");
    const now = totals();
    updateWithUndo((st) => {
      if (!st.txns.length && !st.settings.openingCash && !st.settings.openingOnline) { st.settings.openingCash = c; st.settings.openingOnline = o; return; }
      for (const [mode, d] of [["cash", c - now.cash], ["online", o - now.online]]) {
        if (Math.abs(d) >= 0.01) st.txns.push({ id: uid() + mode, created: Date.now(), type: "adjust", mode, amount: Math.round(d * 100) / 100, date: todayStr(), note: "Balance update" });
      }
    });
    haptic("medium");
    s.close();
    toast("Balances updated", "ok", { label: "Undo", run: () => undo() && toast("Undone", "ok") });
  });
}

export function openGoal() {
  const g = getState().settings.goal;
  let kind = g.kind || "have";
  const s = openSheet({ html: "" });
  const val = (id, d) => s.el.querySelector(id)?.value ?? d;
  let label = g.label, target = g.target, end = g.end;
  const render = () => {
    s.set(`<h3 class="sheet-title">Your goal</h3>
      <label class="lbl" for="gt">Amount</label><div class="money-field"><span>₹</span><input id="gt" inputmode="decimal" value="${esc(target)}"/></div>
      <label class="lbl mt" for="ge">By</label><input class="field" type="date" id="ge" min="${todayStr()}" value="${end}"/>
      <label class="lbl mt">What counts?</label>
      <div class="seg"><button class="${kind === "have" ? "on" : ""}" data-kind="have">Money I have</button><button class="${kind === "earn" ? "on" : ""}" data-kind="earn">Money I earn</button></div>
      <p class="hint">${kind === "have" ? "Cash + online + what people owe you − what you owe. Spending moves you back, so it's the honest one." : "Every income from today counts. Spending doesn't matter."}</p>
      <label class="lbl mt" for="gl">Call it</label><input class="field" id="gl" value="${esc(label)}"/>
      <button class="btn primary big mt" data-a="save">${icon("check", 18)} Save goal</button>`);
  };
  s.el.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    label = val("#gl", label); target = val("#gt", target); end = val("#ge", end);
    if (b.dataset.kind) { kind = b.dataset.kind; return render(); }
    if (b.dataset.a !== "save") return;
    const t = num(target);
    if (!t || !end || end <= todayStr()) return toast("Check the amount and the date", "err");
    // same goal, new wording: keep the history. A different goal starts fresh today.
    const fresh = t !== g.target || end !== g.end || kind !== g.kind;
    update((st) => { st.settings.goal = { label: label.trim() || `${compact(t)} by ${shortDate(end)}`, target: t, end, kind, start: fresh ? todayStr() : g.start }; });
    s.close();
    toast("Goal saved", "ok");
  });
  render();
}

/** Every repeating or expected item in one place. */
function openRepeats() {
  const list = [...getState().recurring].sort((a, b) => (a.next < b.next ? -1 : 1));
  const sheet = openSheet({ html: `<h3 class="sheet-title">Repeating and expected</h3>
      ${list.length ? `<div class="list">${list.map((r) => `<button class="txn" data-r="${r.id}">${glyph(r.draft)}<span class="grow min0"><span class="t1">${esc(titleOf(r.draft))}</span><span class="t2">${esc(ruleLabel(r))} · next ${shortDate(r.next)}</span></span><b class="amt">${money(r.draft.amount)}</b></button>`).join("")}</div>`
        : `<p class="muted">Say “every month rent 9000 split between us on 5th”, or add one here.</p>`}
      <button class="btn primary big mt" data-a="add">${icon("plus", 18)} Add one</button>` });
  sheet.el.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    sheet.close();
    if (b.dataset.r) openEntry({ rule: getState().recurring.find((r) => r.id === b.dataset.r) });
    if (b.dataset.a === "add") addRule();
  });
}

export function openSettings() {
  const sheet = openSheet({ html: "", full: true });
  const sw = (on, a, label, off = false) => `<button class="switch ${on ? "on" : ""}" data-a="${a}" role="switch" aria-checked="${!!on}" aria-label="${label}" ${off ? "disabled" : ""}><i></i></button>`;
  const row = (a, label, value, ic) => `<button class="set-row" data-a="${a}">${icon(ic, 18)}<span>${label}</span><b>${value}</b>${icon("chevron", 16)}</button>`;
  const render = () => {
    const s = getState(), st = s.settings, b = lastBackup(), D = s.dictionary;
    const top = sheet.el.scrollTop;
    sheet.set(`
      <div class="row between"><button class="icon-btn" data-a="close" aria-label="Back">${icon("back")}</button><h3 class="sheet-title m0">Settings</h3><span class="ghost-btn"></span></div>

      <div class="set-group">
        ${row("goal", "Goal", `${compact(st.goal.target)} by ${shortDate(st.goal.end)}`, "target")}
        ${row("balances", "Cash and online", `${compact(totals().cash)} · ${compact(totals().online)}`, "cash")}
        ${row("repeats", "Repeating and expected", String(s.recurring.length || "Add"), "repeat")}
        ${row("roommates", "Roommates", s.people.filter((p) => p.roommate).map((p) => esc(p.name)).join(", ") || "Add", "people")}
        ${row("name", "Your name", esc(st.name || "Add"), "contact")}
        ${row("upi", "Your UPI ID", esc(st.upiId || "Add"), "qr")}
      </div>

      <h4 class="set-h">Faster ways in</h4>
      <div class="set-group">
        ${row("widget", "Mic and goal on your home screen", "Add", "widget")}
        ${row("tile", "Mic in the pull-down menu", "Add", "mic")}
        <p class="tiny muted set-note">You can also hold the Kharcha icon for “Say it”, or share a payment screenshot or bank message to Kharcha.</p>
      </div>

      <h4 class="set-h">Voice</h4>
      <div class="set-group">
        ${row("d-commands", "Commands", "", "book")}
        ${row("d-macros", "My shortcuts", String(D.macros.length || "Add"), "mic")}
        ${row("d-words", "My words", String(Object.keys(D.items).length), "other")}
        ${row("d-fixes", "Word fixes", String(D.fixes.length || "Add"), "swap")}
        <div class="set-line"><span>If I don't say cash or online</span></div>
        <div class="seg"><button class="${st.defaultMode === "online" ? "on" : ""}" data-dm="online">${icon("bank", 16)} Online</button><button class="${st.defaultMode === "cash" ? "on" : ""}" data-dm="cash">${icon("cash", 16)} Cash</button></div>
        <div class="set-line"><span>Accent</span></div>
        <div class="seg three"><button class="${st.voiceLang === "en-IN" ? "on" : ""}" data-lang="en-IN">India</button><button class="${st.voiceLang === "en-US" ? "on" : ""}" data-lang="en-US">US</button><button class="${st.voiceLang === "en-GB" ? "on" : ""}" data-lang="en-GB">UK</button></div>
        <div class="set-line"><span>Say answers out loud</span>${sw(st.speak !== false, "speak", "Say answers out loud")}</div>
      </div>

      <h4 class="set-h">Every day</h4>
      <div class="set-group">
        <div class="set-line"><span>Remind me to close the day</span>${sw(st.reminder.on, "rem", "Daily reminder")}</div>
        ${st.reminder.on ? `<input class="field" type="time" id="rt" value="${st.reminder.time}" aria-label="Reminder time"/>` : ""}
      </div>

      <h4 class="set-h">Safety</h4>
      <div class="set-group">
        <div class="set-line"><span>Fingerprint lock<small>Asks again after 5 minutes away. Your phone PIN works too.</small></span>${sw(st.lock?.on, "lock", "Fingerprint lock", !lockSupported())}</div>
        <div class="set-line"><span>Backup every day<small>${b.at ? `Last one ${new Date(b.at).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" })}` : "Not run yet"}, in ${BACKUP_FOLDER}. It stays even if you uninstall.</small></span>${sw(st.backup?.on !== false, "autobackup", "Daily backup")}</div>
        ${row("backupNow", "Back up now", "", "refresh")}
        ${row("restore", "Restore a backup", "", "file")}
        ${row("share", "Send a backup somewhere", "", "share")}
        ${row("csv", "Export for Excel", "", "copy")}
        ${row("reset", "<span class='danger-text'>Erase everything</span>", "", "trash")}
      </div>
      <p class="center tiny muted">Everything stays on this phone.</p>`);
    sheet.el.scrollTop = top;
    sheet.el.querySelector("#rt")?.addEventListener("change", (e) => {
      if (!e.target.value) return;
      update((x) => { x.settings.reminder.time = e.target.value; });
      syncNotifications();
      toast("I'll remind you at " + e.target.value, "ok");
    });
  };

  const fail = (err) => toast(err.message || "That didn't work", "err");
  sheet.el.addEventListener("click", async (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    const d = b.dataset;
    if (d.lang) { update((s) => { s.settings.voiceLang = d.lang; }); return render(); }
    if (d.dm) { update((s) => { s.settings.defaultMode = d.dm; }); return render(); }
    if (d.a?.startsWith("d-")) return openDictionary({ tab: d.a.slice(2), onClose: render });
    switch (d.a) {
      case "close": return sheet.close();
      case "goal": sheet.close(); return openGoal();
      case "balances": sheet.close(); return openBalances();
      case "repeats": return openRepeats();
      case "roommates": return editRoommates(render);
      case "name": {
        const v = await askSheet({ title: "What should I call you?", value: getState().settings.name, placeholder: "Your name" });
        if (v !== null) update((s) => { s.settings.name = v; });
        return render();
      }
      case "upi": {
        const v = await askSheet({ title: "Your UPI ID", text: "Goes into WhatsApp messages, and makes a QR your roommates can scan to pay the exact amount.", value: getState().settings.upiId, placeholder: "name@okaxis", mode: "email" });
        if (v === null) return;
        if (v && !/^[\w.\-]{2,}@[\w.\-]{2,}$/.test(v)) return toast("That doesn't look like a UPI ID", "err");
        update((s) => { s.settings.upiId = v; });
        return render();
      }
      case "widget": {
        if (!isNative()) return toast("Works in the Android app");
        const r = await addWidget().catch(() => ({}));
        return r.asked ? undefined : toast("Hold an empty spot on your home screen, tap Widgets, then Kharcha");
      }
      case "tile": {
        if (!isNative()) return toast("Works in the Android app");
        const r = await addTile().catch(() => ({}));
        return r.added ? toast("Pull down from the top to find it", "ok") : r.asked ? undefined : toast("Pull down twice from the top, tap the pencil, and drag Kharcha in");
      }
      case "speak": {
        const on = getState().settings.speak === false;
        update((s) => { s.settings.speak = on; });
        if (on) speak("Okay, I'll say answers out loud", getState().settings.voiceLang);
        return render();
      }
      case "rem": {
        const on = !getState().settings.reminder.on;
        if (on && isNative() && !(await askNotifications())) return toast("Allow notifications for Kharcha in your phone's settings first", "err");
        update((s) => { s.settings.reminder.on = on; });
        await syncNotifications();
        return render();
      }
      case "lock": {
        const on = !getState().settings.lock?.on;
        if (on) {
          const x = await lockStatus();
          if (!x.deviceSecure) return toast("Set a screen lock on your phone first", "err");
          if (!(await verify("Confirm to turn on the lock"))) return;
        }
        update((s) => { s.settings.lock = { on }; });
        toast(on ? "Fingerprint lock is on" : "Lock is off", "ok");
        return render();
      }
      case "autobackup": update((s) => { s.settings.backup = { on: s.settings.backup?.on === false }; }); return render();
      case "backupNow":
        try {
          const name = await backupNow();
          toast(name ? "Backed up" : isNative() ? "Nothing to back up yet" : "Works in the Android app", name ? "ok" : "");
        } catch (err) { fail(err); }
        return render();
      case "restore":
        if (getState().txns.length && !(await confirmSheet({ title: "Replace everything?", text: "What's in the app now is replaced by the backup you pick.", ok: "Choose backup", danger: false }))) return;
        try {
          const n = await restoreBackup();
          if (n !== null) { toast(`Restored ${n} entries`, "ok"); render(); }
        } catch (err) { fail(err); }
        return;
      case "share": return shareFile(`kharcha-backup-${todayStr()}.json`, JSON.stringify({ app: "kharcha", savedAt: new Date().toISOString(), ...getState() }), "application/json").catch(fail);
      case "csv": return shareFile(`kharcha-${todayStr()}.csv`, toCsv(), "text/csv").catch(fail);
      case "reset":
        if (await confirmSheet({ title: "Erase everything?", text: "All entries, people and settings go from this phone. Backups in Documents/Kharcha stay.", ok: "Erase" })) { resetAll(); location.reload(); }
    }
  });
  render();
}

export function openOnboarding(done) {
  let step = 0, finished = false;
  const data = { name: "", cash: "", online: "", rm: ["", "", ""] };
  const sheet = openSheet({ html: "", full: true, cls: "onboard", onClose: () => finish() });
  const $ = (q) => sheet.el.querySelector(q);
  function finish() {
    if (finished) return;
    finished = true;
    update((s) => {
      s.onboarded = true;
      s.settings.name = data.name.trim();
      s.settings.openingCash = num(data.cash) || 0;
      s.settings.openingOnline = num(data.online) || 0;
      s.settings.goal.start = todayStr();
      for (const n of data.rm.map((x) => x.trim()).filter(Boolean)) ensurePerson(n).roommate = true;
    });
    done?.();
  }
  const left = daysBetween(todayStr(), BIRTHDAY_GOAL.end);
  const steps = [
    () => `<h1 class="ob-title">Say your day.<br/><span class="lime">Kharcha does the rest.</span></h1>
      <p class="muted">“<b class="lime">purchased</b> dosa 80 <b class="lime">given</b> 300 to Rahul <b class="lime">split</b> 400 sabji between us”. Three entries, saved. No internet needed.</p>
      <button class="card nudge mt" data-a="restore">${icon("file", 22)}<span class="grow"><b>I had Kharcha before</b><small>Bring everything back. Pick the newest file in ${BACKUP_FOLDER}.</small></span>${icon("chevron", 18)}</button>
      <label class="lbl mt" for="on">New here? What should I call you?</label><input class="field" id="on" placeholder="Your name" value="${esc(data.name)}" autocomplete="off" autocapitalize="words"/>`,
    () => `<h1 class="ob-title">What do you have right now?</h1>
      <p class="muted">Rough is fine. You can fix it any time.</p>
      <label class="lbl mt" for="oc">${icon("cash", 16)} Cash in hand</label><div class="money-field"><span>₹</span><input id="oc" inputmode="decimal" placeholder="0" value="${esc(data.cash)}"/></div>
      <label class="lbl mt" for="oo">${icon("bank", 16)} Online / bank</label><div class="money-field"><span>₹</span><input id="oo" inputmode="decimal" placeholder="0" value="${esc(data.online)}"/></div>
      ${left > 0 ? `<p class="hint mt">The goal is ${money(BIRTHDAY_GOAL.target)} by 3 August. That's ${left} days away.</p>` : ""}`,
    () => `<h1 class="ob-title">Who do you live with?</h1>
      <p class="muted">Then “rent 9000 split between us” just works.</p>
      ${data.rm.map((n, i) => `<input class="field mt-s" data-rm="${i}" placeholder="Roommate ${i + 1}" value="${esc(n)}" autocomplete="off" autocapitalize="words"/>`).join("")}`,
  ];
  const collect = () => {
    if (step === 0) data.name = $("#on")?.value ?? data.name;
    if (step === 1) { data.cash = $("#oc")?.value ?? data.cash; data.online = $("#oo")?.value ?? data.online; }
    if (step === 2) sheet.el.querySelectorAll("[data-rm]").forEach((el) => (data.rm[Number(el.dataset.rm)] = el.value));
  };
  const render = () => sheet.set(`<div class="ob-dots">${steps.map((_, i) => `<i class="${i === step ? "on" : ""}"></i>`).join("")}</div><div class="ob-body">${steps[step]()}</div>
    <div class="ob-actions">${step ? `<button class="btn ghost" data-a="prev">Back</button>` : ""}<button class="btn primary big grow" data-a="next">${step === steps.length - 1 ? `Start ${icon("check", 18)}` : `Next ${icon("chevron", 18)}`}</button></div>`);
  sheet.el.addEventListener("click", async (e) => {
    const a = e.target.closest("[data-a]")?.dataset.a;
    if (!a) return;
    if (a === "restore") {
      try {
        const n = await restoreBackup();
        if (n === null) return;
        finished = true; // keep the restored data exactly as it is
        sheet.close();
        done?.();
        toast(`Welcome back. ${n} entries restored.`, "ok");
      } catch (err) { toast(err.message || "Couldn't read that file", "err"); }
      return;
    }
    collect();
    if (a === "prev") { step--; return render(); }
    if (step === steps.length - 1) { finish(); return sheet.close(); }
    step++;
    render();
  });
  render();
}
