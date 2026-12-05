
/* =====================================================================
   THE LAST RIDE — app
   ===================================================================== */
const APP = {tab:'today'};
const ACT = {};
document.addEventListener('click', e => {
  const el = e.target.closest('[data-a]'); if (!el) return;
  const fn = ACT[el.dataset.a]; if (!fn) return;
  if (el.tagName === 'A') e.preventDefault();
  vib(8); fn(el, e);
});
$$('[data-ic]').forEach(s => s.outerHTML = ic(s.dataset.ic));
$$('.tab').forEach(t => t.addEventListener('click', () => { vib(6); switchTab(t.dataset.tab); }));
function switchTab(tab) {
  if (L.stack.length) closeAllLayers();
  APP.tab = tab;
  $$('.tab').forEach(t => t.classList.toggle('active', t.dataset.tab === tab));
  $$('.view').forEach(v => v.classList.toggle('active', v.dataset.view === tab));
  render();
  $('#view-' + tab).scrollTop = 0;
  if (tab !== 'today') arm();
}
function render() { const v = $('#view-' + APP.tab); VIEWS[APP.tab](v); }
const VIEWS = {};

/* ---------- Data: one JSON object, saved by the Android app to its own file ---------- */
let D = null, SAVE_T = null;
function loadData() {
  let raw = null;
  try { raw = window.ForgeAndroid?.loadData ? window.ForgeAndroid.loadData() : localStorage.getItem('lastride'); } catch (e) {}
  let o = null; try { o = raw ? JSON.parse(raw) : null; } catch (e) {}
  if (o && !o.lastRide && Array.isArray(o.workouts)) o = migrateOld(o); // data from the earlier FORGE versions
  D = Object.assign({lastRide:1, start:START_DATE, week:{...DEFAULT_WEEK}, sessions:[], active:null, videos:{}}, o || {});
  if (!o) save(true);
}
function migrateOld(o) {
  const sessions = (o.workouts || []).map(w => ({id:w.id, date:w.date, tpl:w.tplId === 'DH' ? 'A' : w.tplId, name:w.tplId === 'DH' ? T.A.name : w.name, start:w.startedAt, end:w.endedAt,
    ex:(w.exercises || []).map(e => ({ex:e.ex, sets:(e.sets || []).map(s => ({w:s.w || 0, r:s.r || 0}))}))}));
  return {lastRide:1, sessions};
}
function save(now) {
  clearTimeout(SAVE_T);
  const go = () => { const json = JSON.stringify(D); try { if (window.ForgeAndroid?.saveData) window.ForgeAndroid.saveData(json); else localStorage.setItem('lastride', json); } catch (e) {} };
  if (now) go(); else SAVE_T = setTimeout(go, 250);
}
function backupFile() { try { window.ForgeAndroid?.saveBackupFile?.(JSON.stringify(D)); } catch (e) {} }
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') save(true); else { if (APP.day !== todayKey()) { APP.day = todayKey(); render(); } if (LIVE) { keepOn(true); drawLive(); } } });
window.addEventListener('pagehide', () => save(true));

/* ---------- Plan helpers ---------- */
const gymFor = k => k < D.start ? null : (D.week[dow(k)] ? T[D.week[dow(k)]] : null);
const partAForId = gymId => T[(gymId && HOME_TENDON[gymId]) || 'A'];
const partAFor = k => partAForId(gymFor(k)?.id);
const sessionsOn = k => D.sessions.filter(s => s.date === k);
const doneOn = (k, tplId) => sessionsOn(k).some(s => s.tpl === tplId);
const exHistory = exId => D.sessions.flatMap(s => s.ex.filter(e => e.ex === exId && e.sets.length).map(e => ({date:s.date, sets:e.sets})));
const isW = ex => ex.t === 'w' || ex.t === 'a';
function spr(exId) { return SPR[exId] ?? 4; }
function workSecs(exId, reps) { const ex = EX[exId]; if (ex.t === 's') return Math.max(5, reps); return Math.max(10, Math.round(reps * spr(exId) * (SIDES[exId] || 1) + 5)); }
function minutes(tpl) {
  let s = 0; tpl.items.forEach((it, i) => { s += it.sets * workSecs(it.ex, it.hi) + (it.sets - 1) * it.rest + (tpl.part === 'A' ? 15 : 75); if (tpl.part === 'B' && (i === 0 || it.rest >= 120)) s += i === 0 ? 170 : 90; });
  return Math.max(5, Math.round(s / 60));
}
const sideTxt = id => SIDES[id] ? ' each side' : '';
const fmtKg = v => Math.abs(v - Math.round(v)) < 0.05 ? String(Math.round(v)) : (Math.round(v * 10) / 10).toFixed(1);
const roundTo = (v, step) => Math.max(0, Math.round(v / step) * step);
function targetTxt(exId, w, r) {
  const ex = EX[exId];
  if (ex.t === 's') return `${r} s${sideTxt(exId)}`;
  const wt = isW(ex) ? `${fmtKg(w)} kg${ex.t === 'a' ? ' help' : ex.per === 'each hand' ? ' each' : ''} × ` : '';
  return `${wt}${r} ${ex.unit || 'reps'}${sideTxt(exId)}`;
}
/* Double progression (Plotkin 2022): add a rep each session until every set reaches the top, then add weight.
   Your "how did it feel" taps (reps-in-reserve, Helms 2016) move the weight sooner when it was too easy. */
function plan(exId, it) {
  const ex = EX[exId], h = exHistory(exId), last = h[h.length - 1], inc = ex.t === 'a' ? 5 : (ex.inc || 2.5);
  if (!last) {
    const w = isW(ex) ? ex.start || 0 : 0;
    return {first:true, per:[...Array(it.sets)].map(() => ({w, r:it.lo})),
      note:isW(ex) ? `First time: start with ${fmtKg(w)} kg${ex.t === 'a' ? ' of help' : ''}. Machines differ — after each set, tap how it felt and the app fixes the weight for the next set.` : 'First time: slow, perfect reps. Quality over everything.'};
  }
  const sets = last.sets, lastF = sets[sets.length - 1].f;
  const allTop = sets.length >= it.sets && sets.every(s => s.r >= it.hi);
  const topW = Math.max(...sets.map(s => s.w || 0)), minW = Math.min(...sets.map(s => s.w || 0));
  if (ex.unit === 'holds') { // tendon holds: same 5 × 3 s every time, the weight follows how it felt
    const w = lastF === 'easy' ? roundTo(topW + inc, inc) : lastF === 'hard' ? roundTo(Math.max(inc, topW - inc), inc) : topW;
    return {per:[...Array(it.sets)].map(() => ({w, r:it.hi})), note:lastF === 'easy' ? 'Felt easy last time — heavier today.' : 'Same weight as last time. It should feel about 8/10.'};
  }
  const up = allTop || (lastF === 'easy' && sets.every(s => s.r >= it.lo));
  const per = [...Array(it.sets)].map((_, i) => {
    const pr = (sets[i] || sets[sets.length - 1]).r;
    if (ex.t === 's') return {w:0, r:allTop ? it.hi : Math.min(it.hi, pr + 5)};
    if (ex.t === 'b') return {w:0, r:allTop ? it.hi : Math.min(it.hi, pr + 1)};
    if (ex.t === 'a') return up ? {w:roundTo(Math.max(0, minW - 5), 5), r:it.lo} : {w:minW, r:Math.min(it.hi, pr + 1)};
    if (up) return {w:roundTo(topW + inc, inc), r:it.lo};
    if (sets[0].r < it.lo - 2) return {w:roundTo(topW * 0.9, inc), r:it.lo};
    return {w:topW, r:Math.min(it.hi, Math.max(it.lo, pr + 1))};
  });
  const note = up && isW(ex) ? (ex.t === 'a' ? 'Less help today — you earned it.' : 'You beat the target last time — weight goes up today.') : up ? 'Top of the range last time — slow the lowering to make it harder.' : 'One more rep than last time on each set.';
  return {per, note};
}
/* Specific warm-up sets before the first exercise and the other big lifts (Abad 2011) */
function warmups(exId, w, first, rest) {
  const ex = EX[exId], inc = ex.inc || 2.5, min = MIN_W[exId] || 0;
  if (!(first || rest >= 120)) return [];
  if (ex.t === 'w') return (first ? [[.5, 8], [.75, 4]] : [[.6, 5]]).map(([p, r]) => ({w:Math.max(min, roundTo(w * p, inc)), r, wu:true, done:false})).filter(s => s.w < w);
  if (ex.t === 'a') return (first ? [[20, 8], [10, 4]] : [[15, 5]]).map(([p, r]) => ({w:w + p, r, wu:true, done:false}));
  return [];
}
/* Prescription when you swap to an exercise of a different kind */
const ALT_RX = {wall_sit:[30, 45], sl_calf_raise:[8, 12], negative_pullup:[3, 6], flexed_arm_hang:[10, 20], dead_hang:[20, 40], pushup:[6, 15], bw_squat:[12, 20], glute_bridge:[12, 20], plank:[30, 45], ext_rotation:[12, 15]};

VIEWS.today = v => {
  const k = todayKey(), gym = gymFor(k), done = D.sessions.length, pa = partAFor(k);
  const card = (tpl, tag) => { const d = doneOn(k, tpl.id); return `<div class="lr-card ${d ? 'done' : ''} ${tpl.part === 'A' ? 'a' : 'b'}">
      <div class="lr-tag">${tag}</div><div class="lr-name">${esc(tpl.name)}</div>
      <div class="lr-meta">${tpl.items.length} exercises · ~${minutes(tpl)} min</div>
      ${d ? `<div class="lr-done">${ic('check')}Done</div>` : `<button class="btn block lg mt16" data-a="start" data-t="${tpl.id}">${ic('play')}Start</button>`}</div>`; };
  v.innerHTML = `<div class="lr-head"><div class="lr-brand">THE LAST RIDE</div><div class="lr-date">${fmtDate(k, true)}</div>${done ? `<div class="lr-count">${plural(done, 'session')} done. Keep riding.</div>` : `<div class="lr-count">Day one. Just start.</div>`}</div>
    ${D.active ? `<button class="lr-resume press-s" data-a="resume">${ic('play')}<span>Continue ${esc(D.active.name)}</span></button>` : ''}
    ${card(pa, 'Part A · Home')}
    ${gym ? card(gym, 'Part B · Gym') : `<div class="lr-card rest"><div class="lr-tag">Part B</div><div class="lr-name">${k < D.start ? 'Starts ' + fmtDate(D.start) : 'Rest day'}</div><div class="lr-meta">${k < D.start ? 'Do Part A until then.' : 'Muscles and tendons rebuild on rest days. Sleep well.'}</div></div>`}
    <div class="lr-list mt8"><button class="lr-row press-s" data-a="basics"><div class="lr-ico">${ic('book')}</div><div class="grow"><div class="lr-rname">Know before you go</div><div class="lr-rmeta">The gym, explained in 2 minutes</div></div>${ic('right', 'chev')}</button></div>`;
};
VIEWS.week = v => {
  const k = todayKey(), names = [1, 2, 3, 4, 5, 6, 0];
  v.innerHTML = `<div class="lr-head row between"><div><div class="lr-brand">YOUR WEEK</div><div class="lr-date">Part A every day, then the gym.</div></div><button class="btn ghost sm" data-a="editWeek">Edit week</button></div>
    <div class="lr-list">${names.map(d => { const id = D.week[d], t = id ? T[id] : null, pa = partAForId(id), today = dow(k) === d;
      return `<button class="lr-row press-s ${today ? 'today' : ''}" data-a="day" data-d="${d}"><div class="lr-day">${DAYN[d]}</div><div class="grow"><div class="lr-rname">${t ? esc(t.name) : 'Rest'}</div><div class="lr-rmeta">${pa.id !== 'A' ? esc(pa.name.replace('Warm-up + ', '')) + ' at home · ' : ''}${t ? `~${minutes(pa) + minutes(t)} min total` : 'Warm-up only'}</div></div>${today ? '<span class="lr-pill">Today</span>' : ''}${ic('right', 'chev')}</button>`; }).join('')}</div>
    <div class="lr-why mt16">Each muscle is trained twice a week. Each tendon gets heavy work 3 times a week: knees and Achilles on both leg days plus once at home, wrists and elbows on both pull days plus once at home.</div>`;
};
VIEWS.history = v => {
  const byDate = {}; D.sessions.forEach(s => (byDate[s.date] = byDate[s.date] || []).push(s));
  const dates = Object.keys(byDate).sort().reverse();
  v.innerHTML = `<div class="lr-head"><div class="lr-brand">HISTORY</div><div class="lr-date">${D.sessions.length ? plural(D.sessions.length, 'session') + ' done' : 'Nothing yet'}</div></div>
    ${dates.length ? `<div class="lr-list">${dates.map(dt => `<div class="lr-hday"><div class="lr-hdate">${fmtDate(dt, true)}</div>${byDate[dt].map(s => `<button class="lr-row press-s" data-a="session" data-id="${s.id}"><div class="grow"><div class="lr-rname">${esc(s.name)}</div><div class="lr-rmeta">${Math.max(1, Math.round((s.end - s.start) / 60000))} min · ${s.ex.length} exercises</div></div>${ic('right', 'chev')}</button>`).join('')}</div>`).join('')}</div>`
      : `<div class="lr-empty">Your first workout will show up here.</div>`}
    <button class="lr-link" data-a="restore">Restore from a backup file</button>`;
};

/* ---------- Week: a day, edit, exercise detail, gym basics ---------- */
ACT.basics = () => pushPage({title:'Know before you go', render(b) {
  b.innerHTML = `<div class="lr-why" style="margin:0 4px 14px">Read this once. After that, the app tells you every number — you only follow the screen.</div><div class="stack s8">${GYM_BASICS.map(([t, d], i) => `<div class="lr-box"><div class="row" style="gap:12px;align-items:flex-start"><div class="lr-num">${i + 1}</div><div><div class="lr-rname">${esc(t)}</div><div class="small muted mt4" style="line-height:1.5">${esc(d)}</div></div></div></div>`).join('')}</div>`;
}});
ACT.day = el => {
  const d = +el.dataset.d, t = D.week[d] ? T[D.week[d]] : null, pa = partAForId(D.week[d]);
  pushPage({title:DAYL[d], render(b) {
    const list = tpl => `<div class="lr-sec">${tpl.part === 'A' ? 'Part A · Home' : 'Part B · Gym'} · ${esc(tpl.name)}</div><div class="lr-why">${esc(tpl.why)}</div><div class="lr-list">${tpl.items.map((it, i) => {
      const ex = EX[it.ex], p = plan(it.ex, it);
      return `<button class="lr-row press-s" data-a="ex" data-ex="${it.ex}"><div class="lr-num">${i + 1}</div><div class="grow"><div class="lr-rname">${esc(ex.n)}</div><div class="lr-rmeta">${it.sets} × ${targetTxt(it.ex, p.per[0].w, p.per[0].r)} · rest ${it.rest} s${it.tempo ? ' · slow' : ''}</div></div>${ic('right', 'chev')}</button>`; }).join('')}</div>`;
    b.innerHTML = list(pa) + (t ? list(t) : `<div class="lr-sec">Part B</div><div class="lr-why">Rest day.</div>`);
  }});
};
ACT.editWeek = () => {
  const order = [1, 2, 3, 4, 5, 6, 0];
  const sh = openSheet({title:'Edit week', html:`<div class="stack s8">${order.map(d => `<div class="row"><div style="width:52px;font-weight:700">${DAYN[d]}</div><select data-d="${d}" class="grow"><option value="">Rest</option>${GYM_IDS.map(id => `<option value="${id}" ${D.week[d] === id ? 'selected' : ''}>${T[id].name}</option>`).join('')}</select></div>`).join('')}</div>
    <div class="small muted mt12">Home tendon work moves with its gym day: arm tendons with Legs A, leg tendons with Push B.</div>
    <button class="btn block mt16" data-save>Save</button>`});
  $('[data-save]', sh.el).onclick = () => { $$('select[data-d]', sh.el).forEach(s => D.week[s.dataset.d] = s.value || null); save(); sh.close(); toast('Week saved'); render(); };
};
ACT.ex = el => showExercise(el.dataset.ex);
function videoId(exId) { return D.videos?.[exId] || EX[exId].v?.[0]; }
const vthumb = vid => `<button class="vthumb press-s" style="background-image:url(https://i.ytimg.com/vi/${vid}/hqdefault.jpg)" data-a="video" data-v="${vid}"><span class="play">${ic('play')}</span><span class="vt">Watch the form video</span></button>`;
function showExercise(exId) {
  const ex = EX[exId];
  pushPage({title:ex.n, render(b) {
    const h = exHistory(exId).slice(-3).reverse(), vid = videoId(exId);
    b.innerHTML = `<div class="stack">
      ${vid ? vthumb(vid) : ''}
      ${WHY[exId] ? `<div class="lr-why" style="margin:0">${esc(WHY[exId])}</div>` : ''}
      <div class="lr-box accent"><div class="lr-sec" style="margin:0 0 10px">Focus on these 3</div>${ex.cues.map((c, i) => `<div class="cue"><span class="n">${i + 1}</span>${esc(c)}</div>`).join('<div style="height:8px"></div>')}</div>
      ${ex.tempo ? `<div class="lr-box"><div class="lr-sec" style="margin:0 0 6px">Speed</div><div class="lr-rname">${esc(ex.tempo)}</div></div>` : ''}
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">You should feel it in</div><div class="lr-chips">${ex.m.map(m => `<span>${esc(m)}</span>`).join('')}</div></div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">How to do it</div><ol class="steps">${[...ex.setup, ...ex.steps].map(s => `<li>${esc(s)}</li>`).join('')}</ol></div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">Common mistakes</div>${ex.mis.map(([m, f]) => `<div class="mistake" style="margin-top:8px"><div class="m">${ic('x')}<span>${esc(m)}</span></div><div class="f">${ic('check')}<span>${esc(f)}</span></div></div>`).join('')}</div>
      ${ex.eq.map(q => EQUIP[q]).filter(Boolean).map(q => `<div class="lr-box"><div class="lr-sec" style="margin:0 0 6px">${esc(q.n)}</div><div class="small muted">${esc(q.look)}</div><div class="small mt8">${esc(q.use)}</div></div>`).join('')}
      ${h.length ? `<div class="lr-box"><div class="lr-sec" style="margin:0 0 6px">Last time</div>${h.map(x => `<div class="small muted mt4">${fmtDate(x.date)} · ${x.sets.map(s => isW(ex) ? fmtKg(s.w) + '×' + s.r : s.r + (ex.t === 's' ? 's' : '')).join('  ')}</div>`).join('')}</div>` : ''}</div>`;
  }});
}
ACT.video = el => playVideo(el.dataset.v);
function playVideo(id) {
  const sh = openSheet({title:'Form video', html:`<div class="video"><iframe src="https://www.youtube-nocookie.com/embed/${id}?rel=0&modestbranding=1&playsinline=1&autoplay=1" title="Form video" allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture" referrerpolicy="strict-origin-when-cross-origin" allowfullscreen></iframe></div>${navigator.onLine ? '' : `<div class="notice mt12">${ic('alert')}<span>Videos need internet.</span></div>`}`,
    onClose:() => { const f = $('iframe', sh.el); if (f) f.src = 'about:blank'; }});
}
ACT.session = el => {
  const s = D.sessions.find(x => x.id === el.dataset.id); if (!s) return;
  pushPage({title:s.name, render(b) {
    b.innerHTML = `<div class="lr-date" style="margin:4px 4px 14px">${fmtDate(s.date, true)} · ${Math.max(1, Math.round((s.end - s.start) / 60000))} min</div><div class="lr-list">${s.ex.map(e => { const ex = EX[e.ex] || {n:e.ex, t:'w'};
      return `<div class="lr-row"><div class="grow"><div class="lr-rname">${esc(ex.n)}</div><div class="lr-rmeta">${e.sets.map(z => isW(ex) ? fmtKg(z.w) + ' × ' + z.r : z.r + (ex.t === 's' ? ' s' : ' reps')).join('  ·  ')}</div></div></div>`; }).join('')}</div>
      <button class="lr-link" style="color:var(--bad)" data-del>Delete this session</button>`;
    $('[data-del]', b).onclick = async () => { if (await confirmSheet({title:'Delete session?', text:'It will be removed from your history.', ok:'Delete', danger:true})) { D.sessions = D.sessions.filter(x => x.id !== s.id); save(); topLayer()?.close(); render(); } };
  }});
};
ACT.restore = async () => {
  const f = await pickFile('application/json,.json,*/*'); if (!f) return;
  let o; try { o = JSON.parse(await f.text()); } catch (e) { toast('Not a backup file', 'alert'); return; }
  if (!(o.lastRide || Array.isArray(o.workouts))) { toast('Not a backup file', 'alert'); return; }
  if (!(await confirmSheet({title:'Restore backup?', text:'This replaces what is in the app now.', ok:'Restore', danger:true}))) return;
  D = Object.assign({lastRide:1, start:START_DATE, week:{...DEFAULT_WEEK}, sessions:[], active:null, videos:{}}, o.lastRide ? o : migrateOld(o));
  save(true); toast('Restored'); render();
};

/* =====================================================================
   WORKOUT PLAYER
   brief (gym: you press start when set up) → GO (work countdown) → ring + vibrate
   → rest (tap how it felt) → ring + vibrate → next set
   ===================================================================== */
let LIVE = null;
ACT.start = el => startWorkout(el.dataset.t);
ACT.resume = () => openLive();
function buildEx(exId, it, first, part) {
  const p = plan(exId, it), sets = p.per.map(x => ({w:x.w, r:x.r, done:false}));
  const wu = part === 'B' ? warmups(exId, sets[0].w, first, it.rest) : [];
  return {ex:exId, rest:it.rest, lo:it.lo, hi:it.hi, n:it.sets, tempo:it.tempo || '', note:p.note, firstEx:first, sets:[...wu, ...sets]};
}
async function startWorkout(id) {
  if (D.active) {
    if (D.active.tpl === id) return openLive();
    if (!(await confirmSheet({title:'Another workout is open', text:`End ${esc(D.active.name)} without saving and start this one?`, ok:'Start this one', danger:true}))) return openLive();
  }
  const tpl = T[id];
  D.active = {tpl:id, name:tpl.name, part:tpl.part, date:todayKey(), start:Date.now(), i:0, ex:tpl.items.map((it, i) => buildEx(it.ex, it, i === 0, tpl.part))};
  getReady(true);
  save(true); openLive();
}
const A = () => D.active;
const curE = () => A().ex[A().i];
const nextSet = e => e.sets.findIndex(s => !s.done);
const workSets = e => e.sets.filter(s => !s.wu);
function setLabel(e, si) {
  const s = e.sets[si]; if (!s) return '';
  if (s.wu) { const w = e.sets.filter(z => z.wu); return `Warm-up ${w.indexOf(s) + 1} of ${w.length}`; }
  const w = workSets(e); return `Set ${w.indexOf(s) + 1} of ${w.length}`;
}
const tempoOf = e => e.tempo || EX[e.ex].tempo || '';
function setPhase(ph, sec) { const a = A(); a.ph = ph; a.hold = false; a.total = sec * 1000; a.end = Date.now() + sec * 1000; a.paused = false; a.left = 0; if (LIVE) LIVE.beep = null; save(); }
function getReady(newEx) {
  const a = A();
  if (newEx && a.part === 'B') { setPhase('ready', 1); a.hold = true; a.newEx = true; return; } // gym: no rush — start when you are set up
  setPhase('ready', newEx ? 5 : (a.part === 'A' ? 3 : 5)); a.newEx = newEx;
}
function startWork() { const e = curE(), s = e.sets[nextSet(e)]; setPhase('work', workSecs(e.ex, s.r)); A().workStart = Date.now(); alarm('go'); drawLive(); }
function finishSet(early) {
  const a = A(), e = curE(), si = nextSet(e); if (si < 0) return;
  const s = e.sets[si];
  if (EX[e.ex].t === 's' && early) s.r = Math.max(1, Math.round((Date.now() - a.workStart) / 1000));
  s.done = true; a.last = {i:a.i, si};
  alarm('stop');
  if (nextSet(e) < 0) { const n = nextOpen(); if (n < 0) { a.ph = 'end'; save(); drawLive(); return; } a.i = n; a.restNewEx = true; } else a.restNewEx = false;
  setPhase('rest', s.wu ? 60 : e.rest); drawLive();
}
function endRest() { alarm('rest'); getReady(!!A().restNewEx); drawLive(); }
function nextOpen() { const a = A(), n = a.ex.length; for (let j = 1; j <= n; j++) { const i = (a.i + j) % n; if (!a.ex[i].skip && nextSet(a.ex[i]) >= 0) return i; } return -1; }
const left = () => A().paused ? A().left : A().end - Date.now();
function alarm(kind) {
  if (window.ForgeAndroid?.alarm) { try { window.ForgeAndroid.alarm(kind, true, true); return; } catch (e) {} }
  if (kind === 'go') { beep(990, .25); vib(300); } else if (kind === 'stop') { beep(880, .16); beep(880, .16, .25); beep(880, .3, .5); vib([250, 150, 250, 150, 250]); } else { chime(); vib([450, 200, 450]); }
}
function keepOn(on) { try { window.ForgeAndroid?.keepOn?.(on); } catch (e) {} }
function openLive() {
  if (!D.active) return;
  if (LIVE) LIVE.ov.close();
  const ov = openOverlay({html:`<div class="lw-top"><button class="icon-btn press" data-l="hide" aria-label="Leave">${ic('down')}</button><div class="lt"><div class="n">${esc(D.active.name)}</div><div class="tm" data-tot>0:00</div></div><button class="icon-btn press" data-l="menu" aria-label="More">${ic('more')}</button></div><div class="lw-dots"></div><div class="lw-body"></div>${HAS_MUSIC() ? '<div class="lw-music"></div>' : ''}<div class="lw-foot"></div>`,
    guard:() => { LIVE?.ov.close(); }, onClose:() => { clearInterval(LIVE?.t); keepOn(false); LIVE = null; render(); }});
  LIVE = {ov, t:null, beep:null};
  keepOn(true);
  ov.el.addEventListener('click', onLive);
  LIVE.t = setInterval(tick, 200);
  drawLive(); musicPoll();
}
function tick() {
  if (!LIVE || !A()) return;
  const a = A(), el = LIVE.ov.el;
  const tot = $('[data-tot]', el); if (tot) tot.textContent = fmtDur((Date.now() - a.start) / 1000);
  if (Date.now() - MUS.at > 1000) musicPoll();
  if (!['ready', 'work', 'rest'].includes(a.ph) || a.hold) return;
  const l = left(), sec = Math.ceil(l / 1000);
  const t = $('[data-pt]', el), c = $('[data-pc]', el);
  if (t) t.textContent = fmtDur(Math.max(0, sec));
  if (c) c.style.strokeDashoffset = +c.dataset.c * (1 - clamp(l / a.total, 0, 1));
  if (a.paused) return;
  if (sec <= 3 && sec >= 1 && LIVE.beep !== sec) { LIVE.beep = sec; beep(a.ph === 'work' ? 520 : 660, .08); }
  if (l <= 0) { if (a.ph === 'ready') startWork(); else if (a.ph === 'work') finishSet(false); else endRest(); }
}
function ringHtml(color, label, sub) {
  const a = A(), C = 2 * Math.PI * 112, l = Math.max(0, left());
  return `<div class="rest-ring"><svg width="250" height="250" viewBox="0 0 250 250" style="transform:rotate(-90deg)"><circle cx="125" cy="125" r="112" fill="none" stroke="rgba(225,215,255,.07)" stroke-width="10"/><circle data-pc data-c="${C}" cx="125" cy="125" r="112" fill="none" stroke="${color}" stroke-width="10" stroke-linecap="round" stroke-dasharray="${C}" style="stroke-dashoffset:${C * (1 - l / a.total)};transition:stroke-dashoffset .2s linear;filter:drop-shadow(0 0 10px ${color})"/></svg>
    <div class="rc"><div class="l" style="margin:0 0 6px;color:${color}">${a.paused ? 'PAUSED' : label}</div><div class="t" data-pt>${fmtDur(Math.ceil(l / 1000))}</div><div class="l">${sub}</div></div></div>`;
}
function stepper(label, val, minus, plus) { return `<div class="lr-step"><button class="sb" data-l="${minus}">${ic('minus')}</button><div class="grow center"><div class="v tnum">${val}</div><div class="u">${label}</div></div><button class="sb" data-l="${plus}">${ic('plus')}</button></div>`; }
const altsOf = exId => (EX[exId].alts || []).filter(x => EX[x]);
function drawLive() {
  if (!LIVE || !A()) return;
  const a = A(), el = LIVE.ov.el, body = $('.lw-body', el), foot = $('.lw-foot', el);
  $('.lw-dots', el).innerHTML = a.ex.map((e, i) => `<i class="${nextSet(e) < 0 || e.skip ? 'done' : i === a.i ? 'cur' : ''}"></i>`).join('');
  drawMusic(true);
  if (a.ph === 'end') return drawEnd(body, foot);
  const e = curE(), ex = EX[e.ex], si = nextSet(e), s = e.sets[Math.max(0, si)], tempo = tempoOf(e);
  const pause = `<button class="btn ghost" data-l="pause" style="width:110px">${a.paused ? 'Resume' : 'Pause'}</button>`;
  const cues = `<div class="lr-cues">${ex.cues.map((c, i) => `<div class="cue"><span class="n">${i + 1}</span>${esc(c)}</div>`).join('')}</div>`;
  const links = `<div class="row" style="gap:8px">${videoId(e.ex) ? `<button class="btn ghost sm grow" data-l="video">${ic('play')}Form video</button>` : ''}<button class="btn ghost sm grow" data-l="how">Full guide</button></div>`;
  const wuNote = s.wu ? '<div class="lr-tempo">Light — just practise the movement. Not counted.</div>' : (tempo ? `<div class="lr-tempo">${esc(tempo)}</div>` : '');
  if (a.ph === 'rest') {
    const le = a.ex[a.last.i], lz = le.sets[a.last.si], lex = EX[le.ex], feel = !lz.wu && isW(lex);
    body.innerHTML = `<div class="lr-live fade-up">
      <div class="center">${ringHtml('var(--good)', 'REST', 'breathe slowly')}</div>
      ${feel ? `<div class="lr-box accent"><div class="lr-sec" style="margin:0 0 10px">How did that set feel?</div>
        <div class="lr-feel">${[['easy', 'Too easy', '3+ reps left'], ['ok', 'Just right', '1–2 reps left'], ['hard', 'Too hard', 'failed or form broke']].map(([f, t, d]) => `<button class="${lz.f === f ? 'on' : ''}" data-l="feel" data-f="${f}"><b>${t}</b><span>${d}</span></button>`).join('')}</div></div>` : ''}
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 8px">Logged · ${esc(lex.n)} · ${setLabel(le, a.last.si).toLowerCase()}</div>
        <div class="row" style="gap:8px">${isW(lex) ? stepper('kg', fmtKg(lz.w), 'lw-', 'lw+') : ''}${stepper(lex.t === 's' ? 'seconds' : (lex.unit || 'reps'), lz.r, 'lr-', 'lr+')}</div></div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 4px">Next</div><div class="lr-rname">${esc(ex.n)} · ${setLabel(e, si).toLowerCase()}</div><div class="lr-rmeta">${targetTxt(e.ex, s.w, s.r)}</div></div></div>`;
    foot.innerHTML = `<button class="btn grow lg" data-l="skiprest">Skip rest</button>${pause}`;
    return;
  }
  if (a.ph === 'ready' && a.hold) { // the full brief: everything you need before you touch the machine
    const ws = workSets(e), w0 = ws.find(z => !z.done) || ws[0], wus = e.sets.filter(z => z.wu && !z.done), vid = videoId(e.ex), alts = altsOf(e.ex);
    body.innerHTML = `<div class="lr-live fade-up">
      <div><div class="lr-kicker">Exercise ${a.i + 1} of ${a.ex.length}</div><div class="lr-exname">${esc(ex.n)}</div></div>
      <div class="lr-plan"><div class="lp-big">${ws.length} × ${targetTxt(e.ex, w0.w, w0.r)}</div>
        <div class="lp-row">${tempo ? `<span>${esc(tempo)}</span>` : ''}<span>Rest ${e.rest} s</span></div></div>
      ${wus.length ? `<div class="lr-box"><div class="lr-sec" style="margin:0 0 6px">First, ${wus.length === 1 ? '1 warm-up set' : wus.length + ' warm-up sets'}</div><div class="lr-rname">${wus.map(z => targetTxt(e.ex, z.w, z.r)).join('  →  ')}</div><div class="lr-rmeta">Light. Just practise the movement. The app counts you through them.</div></div>` : ''}
      ${isW(ex) ? stepper(ex.t === 'a' ? 'kg of help · more = easier' : 'kg · change only if this machine has different numbers', fmtKg(w0.w), 'w-', 'w+') : ''}
      ${vid ? vthumb(vid) : ''}
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">Set up</div><ol class="steps">${ex.setup.map(x => `<li>${esc(x)}</li>`).join('')}</ol></div>
      <div class="lr-box accent"><div class="lr-sec" style="margin:0 0 10px">Focus on these 3</div>${cues}</div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">You should feel it in</div><div class="lr-chips">${ex.m.map(m => `<span>${esc(m)}</span>`).join('')}</div><div class="small muted mt8">Sharp pain in a joint is not normal — stop and skip it from the ⋯ menu.</div></div>
      ${e.note ? `<div class="lr-note">${ic('info')}<span>${esc(e.note)}</span></div>` : ''}
      <div class="row" style="gap:8px"><button class="btn ghost sm grow" data-l="how">Full guide</button>${alts.length && !e.sets.some(z => z.done) ? `<button class="btn ghost sm grow" data-l="swap">${ic('swap')}Machine taken?</button>` : ''}</div></div>`;
    foot.innerHTML = `<button class="btn grow lg" data-l="go">${ic('play')}I'm set up — start</button>`;
    return;
  }
  if (a.ph === 'ready') {
    body.innerHTML = `<div class="lr-live fade-up">
      <div class="lr-exname">${esc(ex.n)}</div><div class="lr-target">${setLabel(e, si)} · ${targetTxt(e.ex, s.w, s.r)}</div>${wuNote}
      <div class="center">${ringHtml('var(--c-water)', 'GET READY', 'then go')}</div>
      ${cues}${a.newEx ? links : ''}</div>`;
    foot.innerHTML = `<button class="btn grow lg" data-l="go">${ic('play')}Go now</button>${pause}`;
    return;
  }
  // work
  body.innerHTML = `<div class="lr-live fade-up">
    <div class="lr-exname">${esc(ex.n)}</div><div class="lr-target accent">${ex.t === 's' ? 'Hold ' + targetTxt(e.ex, s.w, s.r) : 'Do ' + targetTxt(e.ex, s.w, s.r)}</div>${wuNote}
    <div class="center">${ringHtml('var(--accent)', s.wu ? 'WARM-UP' : 'GO', setLabel(e, si).toLowerCase())}</div>
    ${cues}${links}</div>`;
  foot.innerHTML = `<button class="btn grow lg" data-l="done" style="background:var(--good)">${ic('check')}Done</button>${pause}`;
}
function drawEnd(body, foot) {
  const a = A(), sets = sum(a.ex.map(e => workSets(e).filter(s => s.done).length));
  body.innerHTML = `<div class="lr-live fade-up center" style="padding-top:40px"><div class="lr-exname" style="font-size:38px">Done.</div><div class="lr-target">${esc(a.name)}</div>
    <div class="grid2 mt24"><div class="mini-stat"><div class="v">${fmtDur((Date.now() - a.start) / 1000)}</div><div class="l">Time</div></div><div class="mini-stat"><div class="v">${sets}</div><div class="l">Sets</div></div></div>
    <p class="small muted mt24">${D.sessions.length ? 'Another one in the bag. That is how it gets built.' : 'Your first one. This is the ride that counts.'}</p></div>`;
  foot.innerHTML = `<button class="btn grow lg" data-l="save">${ic('check')}Save</button>`;
  if (!a.cheered) { a.cheered = true; confetti(90); }
}
function rebuildWarmups(e) {
  if (!e.sets.some(z => z.wu) || e.sets.some(z => z.done)) return;
  const ws = workSets(e); e.sets = [...warmups(e.ex, ws[0].w, e.firstEx, e.rest), ...ws];
}
async function swapExercise() {
  const a = A(), e = curE(), alts = altsOf(e.ex);
  const pick = await new Promise(res => { const sh = openSheet({title:'Machine taken?', html:`<div class="small muted" style="margin-bottom:12px">Ask "How many sets do you have left?" — usually it frees up in a minute or two. Or do this instead today (same muscles):</div><div class="lr-list">${alts.map(x => `<button class="lr-row press-s" data-x="${x}"><div class="grow"><div class="lr-rname">${esc(EX[x].n)}</div><div class="lr-rmeta">${esc(EX[x].m.slice(0, 3).join(', '))}</div></div>${ic('right', 'chev')}</button>`).join('')}</div>`, onClose:() => res(null)});
    sh.el.onclick = ev => { const x = ev.target.closest('[data-x]'); if (x) { res(x.dataset.x); sh.close(); } }; });
  if (!pick || !A()) return;
  const src = EX[e.ex], dst = EX[pick], rx = (src.t !== dst.t || src.unit !== dst.unit) && (ALT_RX[pick] || [8, 12]);
  const it = {sets:e.n || workSets(e).length, lo:rx ? rx[0] : e.lo, hi:rx ? rx[1] : e.hi, rest:e.rest, tempo:''};
  a.ex[a.i] = buildEx(pick, it, e.firstEx, a.part);
  save(); drawLive(); toast('Swapped to ' + dst.n, 'swap');
}
async function onLive(ev) {
  const b = ev.target.closest('[data-l]'); if (!b || !A()) return; vib(8);
  const a = A(), e = a.ph !== 'end' ? curE() : null, ex = e && EX[e.ex], k = b.dataset.l;
  const step = ex?.t === 'a' ? 5 : (ex?.inc || 2.5);
  switch (k) {
    case 'hide': LIVE.ov.close(); return;
    case 'go': return startWork();
    case 'done': return finishSet(true);
    case 'skiprest': return endRest();
    case 'pause': if (a.paused) { a.end = Date.now() + a.left; a.paused = false; } else { a.left = left(); a.paused = true; } break;
    case 'w-': case 'w+': { e.sets.forEach(z => { if (!z.done && !z.wu) z.w = Math.max(0, roundTo(z.w + (k === 'w+' ? step : -step), 0.5)); }); rebuildWarmups(e); break; }
    case 'feel': { const le = a.ex[a.last.i], lz = le.sets[a.last.si], lex = EX[le.ex], st = lex.t === 'a' ? 5 : (lex.inc || 2.5), f = b.dataset.f;
      const want = f === 'easy' ? (lex.t === 'a' ? -st : st) : f === 'hard' ? (lex.t === 'a' ? st : -st) : 0, delta = want - (lz.fd || 0);
      lz.f = f; lz.fd = want;
      le.sets.forEach(z => { if (!z.done && !z.wu) z.w = Math.max(0, roundTo(z.w + delta, 0.5)); });
      const nz = le.sets.find(z => !z.done && !z.wu);
      if (nz) toast(delta ? `Next set: ${fmtKg(nz.w)} kg${lex.t === 'a' ? ' of help' : ''}` : 'Same weight next set', 'check');
      else toast(f === 'easy' ? 'Noted — heavier next time' : f === 'hard' ? 'Noted — easier next time' : 'Noted', 'check');
      break; }
    case 'lw-': case 'lw+': case 'lr-': case 'lr+': { const le = a.ex[a.last.i], lz = le.sets[a.last.si], lex = EX[le.ex];
      if (k[1] === 'w') { const st = lex.t === 'a' ? 5 : (lex.inc || 2.5); lz.w = Math.max(0, roundTo(lz.w + (k[2] === '+' ? st : -st), 0.5)); if (!lz.wu) le.sets.forEach(z => { if (!z.done && !z.wu) z.w = lz.w; }); }
      else lz.r = Math.max(0, lz.r + (k[2] === '+' ? 1 : -1) * (lex.t === 's' ? 5 : 1)); break; }
    case 'video': return playVideo(videoId(e.ex));
    case 'how': return showExercise(e.ex);
    case 'swap': return swapExercise();
    case 'mprev': return musicCmd('prev');
    case 'mplay': return musicCmd('playpause');
    case 'mnext': return musicCmd('next');
    case 'mseek': { const st = MUS.st; if (!st?.dur) return; const r = b.getBoundingClientRect(); return musicCmd('seek', clamp((ev.clientX - r.left) / r.width, 0, 1) * st.dur); }
    case 'mconnect': return musicConnect();
    case 'mlist': return playList(+b.dataset.i);
    case 'medit': return editLists();
    case 'menu': return liveMenu();
    case 'save': return saveSession();
  }
  save(); drawLive();
}
async function liveMenu() {
  let c = null;
  await new Promise(res => { const sh = openSheet({title:'Workout', html:`<div class="stack s8">${A().ph !== 'end' ? `<button class="btn ghost block" data-c="skip">Skip this exercise</button>` : ''}<button class="btn ghost block" data-c="finish">Finish now and save</button><button class="btn danger block" data-c="discard">Discard workout</button></div>`, onClose:res}); sh.el.onclick = e => { const x = e.target.closest('[data-c]'); if (x) { c = x.dataset.c; sh.close(); } }; });
  const a = A(); if (!a) return;
  if (c === 'skip') { curE().skip = true; const n = nextOpen(); if (n < 0) a.ph = 'end'; else { a.i = n; getReady(true); } save(); drawLive(); }
  if (c === 'finish') { a.ph = 'end'; save(); drawLive(); }
  if (c === 'discard' && await confirmSheet({title:'Discard workout?', text:'Nothing from this workout will be saved.', ok:'Discard', danger:true})) { D.active = null; save(true); LIVE?.ov.close(); }
}
function saveSession() {
  const a = A();
  const ex = a.ex.map(e => ({ex:e.ex, sets:e.sets.filter(s => s.done && !s.wu).map(s => ({w:s.w || 0, r:s.r || 0, ...(s.f ? {f:s.f} : {})}))})).filter(e => e.sets.length);
  if (ex.length) D.sessions.push({id:'s' + a.start, date:a.date, tpl:a.tpl, name:a.name, start:a.start, end:Date.now(), ex});
  D.active = null; save(true); backupFile();
  LIVE?.ov.close(); toast(ex.length ? 'Saved' : 'Nothing logged', 'check', 'good');
}

/* =====================================================================
   MUSIC — shows and controls what YouTube Music (or Spotify) is playing,
   plus up to 3 of your playlists, one tap each.
   ===================================================================== */
const HAS_MUSIC = () => !!window.ForgeAndroid?.musicState;
const MUS = {st:null, at:0};
function musicPoll() {
  MUS.at = Date.now(); if (!HAS_MUSIC()) return;
  try { MUS.st = JSON.parse(window.ForgeAndroid.musicState()); } catch (e) { MUS.st = null; }
  drawMusic();
}
function musicCmd(cmd, arg) {
  try { if (window.ForgeAndroid?.musicCmd) window.ForgeAndroid.musicCmd(cmd, arg || 0); else window.ForgeAndroid?.media?.(cmd); } catch (e) {}
  setTimeout(musicPoll, 350);
}
const lists = () => (D.music && D.music.lists) || [];
function drawMusic(force) {
  const box = LIVE && $('.lw-music', LIVE.ov.el); if (!box) return;
  const st = MUS.st || {}, L = lists();
  const key = [st.access, st.has, st.playing, st.title, st.artist, (st.art || '').length, L.map(x => x.name).join('|')].join('~');
  if (force || box.dataset.k !== key) {
    box.dataset.k = key;
    const chips = `<div class="mu-lists">${L.map((x, i) => `<button class="mu-chip press" data-l="mlist" data-i="${i}">${ic('music')}<span>${esc(x.name)}</span></button>`).join('')}<button class="mu-chip ghost press" data-l="medit">${L.length ? ic('edit') : ic('plus')}<span>${L.length ? 'Edit' : 'Add your playlists'}</span></button></div>`;
    box.innerHTML = !st.access ? `<button class="mu-connect press-s" data-l="mconnect"><span class="mu-art">${ic('music')}</span><span class="grow"><b>Control your music here</b><small>One-time setup · 20 seconds</small></span>${ic('right', 'chev')}</button>`
      : `<div class="mu-row"><div class="mu-art" ${st.art ? `style="background-image:url(${st.art})"` : ''}>${st.art ? '' : ic('music')}</div><div class="mu-t"><div class="mu-n">${esc(st.has && st.title ? st.title : 'Nothing playing')}</div><div class="mu-a">${esc(st.has ? (st.artist || '') : 'Tap a playlist to start')}</div></div>
        <button class="mu-b press" data-l="mprev" aria-label="Previous song">${ic('prev')}</button><button class="mu-b main press" data-l="mplay" aria-label="Play or pause">${ic(st.playing ? 'pause' : 'play')}</button><button class="mu-b press" data-l="mnext" aria-label="Next song">${ic('next')}</button></div>
        ${st.has && st.dur ? '<div class="mu-bar" data-l="mseek"><i></i></div>' : ''}${chips}`;
  }
  const bar = $('.mu-bar i', box); if (bar && st.dur) bar.style.width = clamp(st.pos / st.dur * 100, 0, 100) + '%';
}
function musicConnect() {
  const sh = openSheet({title:'Control your music here', html:`<div class="stack s8"><div class="lr-why" style="margin:0">Android only lets an app show and control your music (YouTube Music, Spotify) after you allow it once:</div>
    <div class="lr-box"><ol class="steps"><li><span>Tap <b>Open settings</b> below.</span></li><li><span>Tap <b>The Last Ride</b> and turn it <b>on</b>. Confirm with Allow.</span></li><li><span>Press back to return here.</span></li></ol></div>
    <div class="small muted">It is used only to show the song and control play, pause, skip and seek. Nothing is read or sent anywhere.</div>
    <button class="btn block lg mt8" data-go>Open settings</button></div>`});
  $('[data-go]', sh.el).onclick = () => { sh.close(); try { window.ForgeAndroid.musicAccess(); } catch (e) {} };
}
function normLink(u) {
  u = (u || '').trim(); if (!/^https?:\/\//i.test(u)) return '';
  const m = u.match(/[?&]list=([A-Za-z0-9_-]+)/);
  if (m && /youtube\.com|youtu\.be/.test(u)) return 'https://music.youtube.com/watch?list=' + m[1];
  return u;
}
function playList(i) {
  const x = lists()[i]; if (!x) return;
  let r = 'fail'; try { r = window.ForgeAndroid.playPlaylist(x.url); } catch (e) {}
  if (r === 'inapp') toast('Playing ' + x.name, 'music');
  else if (r === 'opened') toast('Opening your playlist — press back to return', 'music');
  else toast('Could not open that link', 'alert');
  setTimeout(musicPoll, 1500);
}
function editLists() {
  const L = lists();
  const sh = openSheet({title:'Your playlists', html:`<div class="lr-why" style="margin:0 0 12px">In YouTube Music: open a playlist → <b>Share</b> → <b>Copy link</b>, then paste it here. Up to 3.</div>
    <div class="stack s8">${[0, 1, 2].map(i => `<div class="lr-box"><input class="input" data-n="${i}" placeholder="Name (e.g. Heavy)" value="${esc(L[i]?.name || '')}" maxlength="18"><input class="input mt8" data-u="${i}" placeholder="Paste the playlist link" value="${esc(L[i]?.url || '')}" inputmode="url"></div>`).join('')}</div>
    <button class="btn block lg mt16" data-save>Save</button>`});
  $('[data-save]', sh.el).onclick = () => {
    const out = []; let bad = 0;
    [0, 1, 2].forEach(i => { const u = $(`[data-u="${i}"]`, sh.el).value, n = $(`[data-n="${i}"]`, sh.el).value.trim(); if (!u.trim()) return; const url = normLink(u); if (!url) { bad++; return; } out.push({name:n || 'Playlist ' + (out.length + 1), url}); });
    D.music = {lists:out}; save(); sh.close(); drawMusic(true);
    toast(bad ? 'One link was not a web link — skipped' : 'Playlists saved', bad ? 'alert' : 'check');
  };
}

/* ---------- Boot ---------- */
loadData();
APP.day = todayKey();
switchTab('today');
if (D.active) setTimeout(openLive, 200);
setInterval(() => { if (APP.day !== todayKey()) { APP.day = todayKey(); render(); } }, 60000);
