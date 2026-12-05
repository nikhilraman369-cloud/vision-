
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
const sessionsOn = k => D.sessions.filter(s => s.date === k);
const doneOn = (k, tplId) => sessionsOn(k).some(s => s.tpl === tplId);
const exHistory = exId => D.sessions.flatMap(s => s.ex.filter(e => e.ex === exId && e.sets.length).map(e => ({date:s.date, sets:e.sets})));
function spr(exId) { return SPR[exId] ?? 4; }
function workSecs(exId, reps) { const ex = EX[exId]; if (ex.t === 's') return Math.max(5, reps); return Math.max(10, Math.round(reps * spr(exId) * (SIDES[exId] || 1) + 5)); }
function minutes(tpl) {
  let s = 0; tpl.items.forEach((it, i) => { s += it.sets * workSecs(it.ex, it.hi) + it.sets * it.rest + (tpl.part === 'A' ? 5 : 15); });
  return Math.max(5, Math.round(s / 60));
}
const sideTxt = id => SIDES[id] ? ' each side' : '';
function targetTxt(exId, w, r) { const ex = EX[exId]; if (ex.t === 's') return `${r} s${sideTxt(exId)}`; return `${ex.t === 'w' || ex.t === 'a' ? `${fmtKg(w)} kg${ex.t === 'a' ? ' help' : ''} × ` : ''}${r} reps${sideTxt(exId)}`; }
const fmtKg = v => Math.abs(v - Math.round(v)) < 0.05 ? String(Math.round(v)) : (Math.round(v * 10) / 10).toFixed(1);
const roundTo = (v, step) => Math.max(0, Math.round(v / step) * step);
/* Double progression: add reps until every set reaches the top of the range, then add weight. */
function plan(exId, it) {
  const ex = EX[exId], h = exHistory(exId), last = h[h.length - 1], inc = ex.inc || 2.5;
  if (!last) return {per:[...Array(it.sets)].map(() => ({w:ex.t === 'w' || ex.t === 'a' ? ex.start || 0 : 0, r:it.lo})), note:ex.t === 'w' || ex.t === 'a' ? 'First time: start light. The last 2 reps should be hard but perfect.' : 'First time: smooth, perfect reps.'};
  const sets = last.sets, allTop = sets.length >= it.sets && sets.every(s => s.r >= it.hi);
  const topW = Math.max(...sets.map(s => s.w || 0)), minW = Math.min(...sets.map(s => s.w || 0));
  const per = [...Array(it.sets)].map((_, i) => {
    const pr = (sets[i] || sets[sets.length - 1]).r;
    if (ex.t === 's') return {w:0, r:allTop ? it.hi : Math.min(it.hi, pr + 5)};
    if (ex.t === 'b') return {w:0, r:allTop ? it.hi : Math.min(it.hi, pr + 1)};
    if (ex.t === 'a') return allTop ? {w:roundTo(minW - 5, 5), r:it.lo} : {w:minW, r:Math.min(it.hi, pr + 1)};
    if (allTop) return {w:roundTo(topW + inc, inc), r:it.lo};
    if (sets[0].r < it.lo - 2) return {w:roundTo(topW * 0.9, inc), r:it.lo};
    return {w:topW, r:Math.min(it.hi, pr + 1)};
  });
  const note = allTop && (ex.t === 'w' || ex.t === 'a') ? 'Every set hit the top last time — weight goes up today.' : allTop ? 'Top of the range last time — slow the lowering to make it harder.' : 'One more rep than last time on each set.';
  return {per, note};
}

/* ---------- Icon for the bar ---------- */
VIEWS.today = v => {
  const k = todayKey(), gym = gymFor(k), done = D.sessions.length;
  const card = (tpl, tag, extra) => { const d = doneOn(k, tpl.id); return `<div class="lr-card ${d ? 'done' : ''} ${tpl.part === 'A' ? 'a' : 'b'}">
      <div class="lr-tag">${tag}</div><div class="lr-name">${esc(tpl.name)}</div>
      <div class="lr-meta">${tpl.items.length} exercises · ~${minutes(tpl)} min</div>
      ${d ? `<div class="lr-done">${ic('check')}Done</div>` : `<button class="btn block lg mt16" data-a="start" data-t="${tpl.id}">${ic('play')}Start</button>`}${extra || ''}</div>`; };
  v.innerHTML = `<div class="lr-head"><div class="lr-brand">THE LAST RIDE</div><div class="lr-date">${fmtDate(k, true)}</div>${done ? `<div class="lr-count">${plural(done, 'session')} done. Keep riding.</div>` : `<div class="lr-count">Day one. Just start.</div>`}</div>
    ${D.active ? `<button class="lr-resume press-s" data-a="resume">${ic('play')}<span>Continue ${esc(D.active.name)}</span></button>` : ''}
    ${card(T.A, 'Part A · Home')}
    ${gym ? card(gym, 'Part B · Gym') : `<div class="lr-card rest"><div class="lr-tag">Part B</div><div class="lr-name">${k < D.start ? 'Starts ' + fmtDate(D.start) : 'Rest day'}</div><div class="lr-meta">${k < D.start ? 'Do Part A until then.' : 'Muscles grow on rest days. Sleep well.'}</div></div>`}`;
};
VIEWS.week = v => {
  const k = todayKey(), names = [1, 2, 3, 4, 5, 6, 0];
  v.innerHTML = `<div class="lr-head row between"><div><div class="lr-brand">YOUR WEEK</div><div class="lr-date">Part A every day, then the gym.</div></div><button class="btn ghost sm" data-a="editWeek">Edit week</button></div>
    <div class="lr-list">${names.map(d => { const id = D.week[d], t = id ? T[id] : null, today = dow(k) === d;
      return `<button class="lr-row press-s ${today ? 'today' : ''}" data-a="day" data-d="${d}"><div class="lr-day">${DAYN[d]}</div><div class="grow"><div class="lr-rname">${t ? esc(t.name) : 'Rest'}</div><div class="lr-rmeta">${t ? `Part A + ${t.items.length} gym exercises · ~${minutes(T.A) + minutes(t)} min` : 'Part A only'}</div></div>${today ? '<span class="lr-pill">Today</span>' : ''}${ic('right', 'chev')}</button>`; }).join('')}</div>`;
};
VIEWS.history = v => {
  const byDate = {}; D.sessions.forEach(s => (byDate[s.date] = byDate[s.date] || []).push(s));
  const dates = Object.keys(byDate).sort().reverse();
  v.innerHTML = `<div class="lr-head"><div class="lr-brand">HISTORY</div><div class="lr-date">${D.sessions.length ? plural(D.sessions.length, 'session') + ' done' : 'Nothing yet'}</div></div>
    ${dates.length ? `<div class="lr-list">${dates.map(dt => `<div class="lr-hday"><div class="lr-hdate">${fmtDate(dt, true)}</div>${byDate[dt].map(s => `<button class="lr-row press-s" data-a="session" data-id="${s.id}"><div class="grow"><div class="lr-rname">${esc(s.name)}</div><div class="lr-rmeta">${Math.max(1, Math.round((s.end - s.start) / 60000))} min · ${s.ex.length} exercises</div></div>${ic('right', 'chev')}</button>`).join('')}</div>`).join('')}</div>`
      : `<div class="lr-empty">Your first workout will show up here.</div>`}
    <button class="lr-link" data-a="restore">Restore from a backup file</button>`;
};

/* ---------- Week: a day, edit, exercise detail ---------- */
ACT.day = el => {
  const d = +el.dataset.d, t = D.week[d] ? T[D.week[d]] : null;
  pushPage({title:DAYL[d], render(b) {
    const list = tpl => `<div class="lr-sec">${tpl.part === 'A' ? 'Part A · Home' : 'Part B · Gym'} · ${esc(tpl.name)}</div><div class="lr-why">${esc(tpl.why)}</div><div class="lr-list">${tpl.items.map((it, i) => {
      const ex = EX[it.ex], p = plan(it.ex, it);
      return `<button class="lr-row press-s" data-a="ex" data-ex="${it.ex}"><div class="lr-num">${i + 1}</div><div class="grow"><div class="lr-rname">${esc(ex.n)}</div><div class="lr-rmeta">${it.sets} × ${targetTxt(it.ex, p.per[0].w, p.per[0].r)} · rest ${it.rest} s</div></div>${ic('right', 'chev')}</button>`; }).join('')}</div>`;
    b.innerHTML = list(T.A) + (t ? list(t) : `<div class="lr-sec">Part B</div><div class="lr-why">Rest day.</div>`);
  }});
};
ACT.editWeek = () => {
  const order = [1, 2, 3, 4, 5, 6, 0];
  const sh = openSheet({title:'Edit week', html:`<div class="stack s8">${order.map(d => `<div class="row"><div style="width:52px;font-weight:700">${DAYN[d]}</div><select data-d="${d}" class="grow"><option value="">Rest</option>${GYM_IDS.map(id => `<option value="${id}" ${D.week[d] === id ? 'selected' : ''}>${T[id].name}</option>`).join('')}</select></div>`).join('')}</div>
    <button class="btn block mt16" data-save>Save</button>`});
  $('[data-save]', sh.el).onclick = () => { $$('select[data-d]', sh.el).forEach(s => D.week[s.dataset.d] = s.value || null); save(); sh.close(); toast('Week saved'); render(); };
};
ACT.ex = el => showExercise(el.dataset.ex);
function videoId(exId) { return D.videos?.[exId] || EX[exId].v?.[0]; }
function showExercise(exId) {
  const ex = EX[exId];
  pushPage({title:ex.n, render(b) {
    const h = exHistory(exId).slice(-3).reverse(), vid = videoId(exId);
    b.innerHTML = `<div class="stack">
      ${vid ? `<button class="vthumb press-s" style="background-image:url(https://i.ytimg.com/vi/${vid}/hqdefault.jpg)" data-a="video" data-v="${vid}"><span class="play">${ic('play')}</span><span class="vt">Watch the form video</span></button>` : ''}
      ${WHY[exId] ? `<div class="lr-why" style="margin:0">${esc(WHY[exId])}</div>` : ''}
      <div class="lr-box accent"><div class="lr-sec" style="margin:0 0 10px">Focus on these 3</div>${ex.cues.map((c, i) => `<div class="cue"><span class="n">${i + 1}</span>${esc(c)}</div>`).join('<div style="height:8px"></div>')}</div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">How to do it</div><ol class="steps">${[...ex.setup, ...ex.steps].map(s => `<li>${esc(s)}</li>`).join('')}</ol></div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 10px">Common mistakes</div>${ex.mis.map(([m, f]) => `<div class="mistake" style="margin-top:8px"><div class="m">${ic('x')}<span>${esc(m)}</span></div><div class="f">${ic('check')}<span>${esc(f)}</span></div></div>`).join('')}</div>
      ${ex.eq.map(q => EQUIP[q]).filter(Boolean).map(q => `<div class="lr-box"><div class="lr-sec" style="margin:0 0 6px">${esc(q.n)}</div><div class="small muted">${esc(q.look)}</div><div class="small mt8">${esc(q.use)}</div></div>`).join('')}
      ${h.length ? `<div class="lr-box"><div class="lr-sec" style="margin:0 0 6px">Last time</div>${h.map(x => `<div class="small muted mt4">${fmtDate(x.date)} · ${x.sets.map(s => ex.t === 'w' || ex.t === 'a' ? fmtKg(s.w) + '×' + s.r : s.r + (ex.t === 's' ? 's' : '')).join('  ')}</div>`).join('')}</div>` : ''}</div>`;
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
      return `<div class="lr-row"><div class="grow"><div class="lr-rname">${esc(ex.n)}</div><div class="lr-rmeta">${e.sets.map(z => ex.t === 'w' || ex.t === 'a' ? fmtKg(z.w) + ' × ' + z.r : z.r + (ex.t === 's' ? ' s' : ' reps')).join('  ·  ')}</div></div></div>`; }).join('')}</div>
      <button class="lr-link" style="color:#FF8A8B" data-del>Delete this session</button>`;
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
   get ready → GO (work countdown) → ring + vibrate → rest → ring + vibrate → next
   ===================================================================== */
let LIVE = null;
ACT.start = el => startWorkout(el.dataset.t);
ACT.resume = () => openLive();
async function startWorkout(id) {
  if (D.active) {
    if (D.active.tpl === id) return openLive();
    if (!(await confirmSheet({title:'Another workout is open', text:`End ${esc(D.active.name)} without saving and start this one?`, ok:'Start this one', danger:true}))) return openLive();
  }
  const tpl = T[id];
  D.active = {tpl:id, name:tpl.name, part:tpl.part, date:todayKey(), start:Date.now(), i:0,
    ex:tpl.items.map(it => { const p = plan(it.ex, it); return {ex:it.ex, rest:it.rest, lo:it.lo, hi:it.hi, note:p.note, sets:p.per.map(x => ({w:x.w, r:x.r, done:false}))}; })};
  getReady(true);
  save(true); openLive();
}
const A = () => D.active;
const curE = () => A().ex[A().i];
const nextSet = e => e.sets.findIndex(s => !s.done);
function setPhase(ph, sec) { const a = A(); a.ph = ph; a.total = sec * 1000; a.end = Date.now() + sec * 1000; a.paused = false; a.left = 0; if (LIVE) LIVE.beep = null; save(); }
function getReady(newEx) { setPhase('ready', newEx ? (A().part === 'A' ? 5 : 15) : (A().part === 'A' ? 3 : 5)); A().newEx = newEx; }
function startWork() { const e = curE(), s = e.sets[nextSet(e)]; setPhase('work', workSecs(e.ex, s.r)); A().workStart = Date.now(); alarm('go'); drawLive(); }
function finishSet(early) {
  const a = A(), e = curE(), si = nextSet(e); if (si < 0) return;
  const s = e.sets[si];
  if (EX[e.ex].t === 's' && early) s.r = Math.max(1, Math.round((Date.now() - a.workStart) / 1000));
  s.done = true; a.last = {i:a.i, si};
  alarm('stop');
  if (nextSet(e) < 0) { const n = nextOpen(); if (n < 0) { a.ph = 'end'; save(); drawLive(); return; } a.i = n; a.restNewEx = true; } else a.restNewEx = false;
  setPhase('rest', e.rest); drawLive();
}
function endRest() { alarm('rest'); getReady(!!A().restNewEx); drawLive(); }
function nextOpen() { const a = A(), n = a.ex.length; for (let j = 1; j <= n; j++) { const i = (a.i + j) % n; if (!a.ex[i].skip && nextSet(a.ex[i]) >= 0) return i; } return -1; }
const left = () => A().paused ? A().left : A().end - Date.now();
function alarm(kind) {
  if (window.ForgeAndroid?.alarm) { try { window.ForgeAndroid.alarm(kind, true, true); return; } catch (e) {} }
  if (kind === 'go') { beep(990, .25); vib(300); } else if (kind === 'stop') { beep(880, .16); beep(880, .16, .25); beep(880, .3, .5); vib([250, 150, 250, 150, 250]); } else { chime(); vib([450, 200, 450]); }
}
function keepOn(on) { try { window.ForgeAndroid?.keepOn?.(on); } catch (e) {} }
function media(cmd) { try { window.ForgeAndroid?.media?.(cmd); } catch (e) {} }
function openLive() {
  if (!D.active) return;
  if (LIVE) LIVE.ov.close();
  const ov = openOverlay({html:`<div class="lw-top"><button class="icon-btn press" data-l="hide" aria-label="Leave">${ic('down')}</button><div class="lt"><div class="n">${esc(D.active.name)}</div><div class="tm" data-tot>0:00</div></div>${window.ForgeAndroid?.media ? `<button class="icon-btn sm press" data-l="mprev" aria-label="Previous song">${ic('left')}</button><button class="icon-btn sm press" data-l="mplay" aria-label="Play or pause music">${ic('pause')}</button><button class="icon-btn sm press" data-l="mnext" aria-label="Next song">${ic('skip')}</button>` : ''}<button class="icon-btn press" data-l="menu" aria-label="More">${ic('more')}</button></div><div class="lw-dots"></div><div class="lw-body"></div><div class="lw-foot"></div>`,
    guard:() => { LIVE?.ov.close(); }, onClose:() => { clearInterval(LIVE?.t); keepOn(false); LIVE = null; render(); }});
  LIVE = {ov, t:null, beep:null};
  keepOn(true);
  ov.el.addEventListener('click', onLive);
  LIVE.t = setInterval(tick, 200);
  drawLive();
}
function tick() {
  if (!LIVE || !A()) return;
  const a = A(), el = LIVE.ov.el;
  const tot = $('[data-tot]', el); if (tot) tot.textContent = fmtDur((Date.now() - a.start) / 1000);
  if (!['ready', 'work', 'rest'].includes(a.ph)) return;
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
  return `<div class="rest-ring"><svg width="250" height="250" viewBox="0 0 250 250" style="transform:rotate(-90deg)"><circle cx="125" cy="125" r="112" fill="none" stroke="rgba(255,255,255,.07)" stroke-width="12"/><circle data-pc data-c="${C}" cx="125" cy="125" r="112" fill="none" stroke="${color}" stroke-width="12" stroke-linecap="round" stroke-dasharray="${C}" style="stroke-dashoffset:${C * (1 - l / a.total)};transition:stroke-dashoffset .2s linear"/></svg>
    <div class="rc"><div class="l" style="margin:0 0 6px;color:${color}">${a.paused ? 'PAUSED' : label}</div><div class="t" data-pt>${fmtDur(Math.ceil(l / 1000))}</div><div class="l">${sub}</div></div></div>`;
}
function stepper(label, val, minus, plus) { return `<div class="lr-step"><button class="sb" data-l="${minus}">${ic('minus')}</button><div class="grow center"><div class="v tnum">${val}</div><div class="u">${label}</div></div><button class="sb" data-l="${plus}">${ic('plus')}</button></div>`; }
function drawLive() {
  if (!LIVE || !A()) return;
  const a = A(), el = LIVE.ov.el, body = $('.lw-body', el), foot = $('.lw-foot', el);
  $('.lw-dots', el).innerHTML = a.ex.map((e, i) => `<i class="${nextSet(e) < 0 || e.skip ? 'done' : i === a.i ? 'cur' : ''}"></i>`).join('');
  if (a.ph === 'end') return drawEnd(body, foot);
  const e = curE(), ex = EX[e.ex], si = nextSet(e), s = e.sets[Math.max(0, si)], isW = ex.t === 'w' || ex.t === 'a';
  const pause = `<button class="btn ghost" data-l="pause" style="width:110px">${a.paused ? 'Resume' : 'Pause'}</button>`;
  const cues = `<div class="lr-cues">${ex.cues.map((c, i) => `<div class="cue"><span class="n">${i + 1}</span>${esc(c)}</div>`).join('')}</div>`;
  const links = `<div class="row" style="gap:8px">${videoId(e.ex) ? `<button class="btn ghost sm grow" data-l="video">${ic('play')}Form video</button>` : ''}<button class="btn ghost sm grow" data-l="how">How to do it</button></div>`;
  if (a.ph === 'rest') {
    const le = a.ex[a.last.i], lz = le.sets[a.last.si], lex = EX[le.ex];
    body.innerHTML = `<div class="lr-live fade-up">
      <div class="center">${ringHtml('var(--good)', 'REST', 'breathe')}</div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 8px">Logged · ${esc(lex.n)} · set ${a.last.si + 1}</div>
        <div class="row" style="gap:8px">${lex.t === 'w' || lex.t === 'a' ? stepper('kg', fmtKg(lz.w), 'lw-', 'lw+') : ''}${stepper(lex.t === 's' ? 'seconds' : 'reps', lz.r, 'lr-', 'lr+')}</div></div>
      <div class="lr-box"><div class="lr-sec" style="margin:0 0 4px">Next</div><div class="lr-rname">${esc(ex.n)} · set ${si + 1} of ${e.sets.length}</div><div class="lr-rmeta">${targetTxt(e.ex, s.w, s.r)}</div></div></div>`;
    foot.innerHTML = `<button class="btn grow lg" data-l="skiprest">Skip rest</button>${pause}`;
    return;
  }
  if (a.ph === 'ready') {
    body.innerHTML = `<div class="lr-live fade-up">
      <div class="lr-exname">${esc(ex.n)}</div><div class="lr-target">Set ${si + 1} of ${e.sets.length} · ${targetTxt(e.ex, s.w, s.r)}</div>
      <div class="center">${ringHtml('var(--c-water)', 'GET READY', 'then go')}</div>
      ${a.newEx && isW ? stepper(ex.t === 'a' ? 'kg of help (more = easier)' : 'kg' + (ex.per ? ' · ' + ex.per : ''), fmtKg(s.w), 'w-', 'w+') : ''}
      ${cues}${a.newEx ? links : ''}</div>`;
    foot.innerHTML = `<button class="btn grow lg" data-l="go">${ic('play')}Go now</button>${pause}`;
    return;
  }
  // work
  body.innerHTML = `<div class="lr-live fade-up">
    <div class="lr-exname">${esc(ex.n)}</div><div class="lr-target accent">${ex.t === 's' ? 'Hold ' + targetTxt(e.ex, s.w, s.r) : 'Do ' + targetTxt(e.ex, s.w, s.r)}</div>
    <div class="center">${ringHtml('var(--accent)', 'GO', 'set ' + (si + 1) + ' of ' + e.sets.length)}</div>
    ${cues}${links}</div>`;
  foot.innerHTML = `<button class="btn grow lg" data-l="done" style="background:var(--good)">${ic('check')}Done</button>${pause}`;
}
function drawEnd(body, foot) {
  const a = A(), sets = sum(a.ex.map(e => e.sets.filter(s => s.done).length));
  body.innerHTML = `<div class="lr-live fade-up center" style="padding-top:40px"><div class="lr-exname" style="font-size:34px">Done.</div><div class="lr-target">${esc(a.name)}</div>
    <div class="grid2 mt24"><div class="mini-stat"><div class="v">${fmtDur((Date.now() - a.start) / 1000)}</div><div class="l">Time</div></div><div class="mini-stat"><div class="v">${sets}</div><div class="l">Sets</div></div></div>
    <p class="small muted mt24">${D.sessions.length ? 'Another one in the bag. That is how it gets built.' : 'Your first one. This is the ride that counts.'}</p></div>`;
  foot.innerHTML = `<button class="btn grow lg" data-l="save">${ic('check')}Save</button>`;
  if (!a.cheered) { a.cheered = true; confetti(90); }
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
    case 'w-': case 'w+': { const si = nextSet(e); for (let i = si; i < e.sets.length; i++) e.sets[i].w = Math.max(0, roundTo(e.sets[i].w + (k === 'w+' ? step : -step), 0.5)); break; }
    case 'lw-': case 'lw+': case 'lr-': case 'lr+': { const le = a.ex[a.last.i], lz = le.sets[a.last.si], lex = EX[le.ex];
      if (k[1] === 'w') { const st = lex.t === 'a' ? 5 : (lex.inc || 2.5); lz.w = Math.max(0, roundTo(lz.w + (k[2] === '+' ? st : -st), 0.5)); le.sets.forEach(z => { if (!z.done) z.w = lz.w; }); }
      else lz.r = Math.max(0, lz.r + (k[2] === '+' ? 1 : -1) * (lex.t === 's' ? 5 : 1)); break; }
    case 'video': return playVideo(videoId(e.ex));
    case 'how': return showExercise(e.ex);
    case 'mprev': return media('prev');
    case 'mplay': return media('playpause');
    case 'mnext': return media('next');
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
  const ex = a.ex.map(e => ({ex:e.ex, sets:e.sets.filter(s => s.done).map(s => ({w:s.w || 0, r:s.r || 0}))})).filter(e => e.sets.length);
  if (ex.length) D.sessions.push({id:'s' + a.start, date:a.date, tpl:a.tpl, name:a.name, start:a.start, end:Date.now(), ex});
  D.active = null; save(true); backupFile();
  LIVE?.ov.close(); toast(ex.length ? 'Saved' : 'Nothing logged', 'check', 'good');
}

/* ---------- Boot ---------- */
loadData();
APP.day = todayKey();
switchTab('today');
if (D.active) setTimeout(openLive, 200);
setInterval(() => { if (APP.day !== todayKey()) { APP.day = todayKey(); render(); } }, 60000);
