/* ============================================================
   FORGE — personal 88-day transformation app
   Everything is stored on-device (localStorage). No account needed.
   ============================================================ */
'use strict';

const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const LS_KEY = 'forge.v1';
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const r1 = (v) => Math.round(v * 10) / 10;

/* ---------------- dates (local time) ---------------- */
const pad = (n) => String(n).padStart(2, '0');
const keyOf = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const dateOf = (k) => { const [y, m, d] = k.split('-').map(Number); return new Date(y, m - 1, d); };
const todayKey = () => keyOf(new Date());
const addDays = (k, n) => { const d = dateOf(k); d.setDate(d.getDate() + n); return keyOf(d); };
const diffDays = (a, b) => Math.round((dateOf(b) - dateOf(a)) / 86400000);
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const DOW = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const fmtDate = (k) => { const d = dateOf(k); return `${DOW[d.getDay()]}, ${d.getDate()} ${MONTHS[d.getMonth()]}`; };
const fmtShort = (k) => { const d = dateOf(k); return `${d.getDate()} ${MONTHS[d.getMonth()]}`; };

/* ---------------- state ---------------- */
function defaults() {
  return {
    onboarded: false,
    profile: { name: '', sex: 'm', age: 21, height: 170, weight: 60, goal: 65, start: todayKey(), end: '2027-02-28' },
    adj: 0, adjAt: null, days: {}, weights: [], meas: [], last: {}, sound: true
  };
}
function load() {
  try { const raw = localStorage.getItem(LS_KEY); if (raw) return Object.assign(defaults(), JSON.parse(raw)); } catch (e) { /* ignore */ }
  return defaults();
}
let S = load();
function save() { try { localStorage.setItem(LS_KEY, JSON.stringify(S)); } catch (e) { toast('⚠️ Could not save — storage full or blocked'); } }

function day(k, create = true) {
  if (!S.days[k] && create) S.days[k] = { sets: {}, w: {}, food: [], water: 0, sleep: false, done: false, swap: null, warm: false };
  return S.days[k] || null;
}

/* ---------------- plan math ---------------- */
const P = () => S.profile;
const totalDays = () => Math.max(1, diffDays(P().start, P().end) + 1);
const dayIndex = (k = todayKey()) => diffDays(P().start, k); // 0-based
function phaseOf(k = todayKey()) {
  const i = clamp(dayIndex(k), 0, totalDays() - 1), N = totalDays();
  const fEnd = Math.min(21, Math.round(N * 0.24));
  const pStart = N - Math.round(N * 0.3);
  return i < fEnd ? 'f' : i >= pStart ? 'p' : 'b';
}
function phaseRanges() {
  const N = totalDays(), fEnd = Math.min(21, Math.round(N * 0.24)), pStart = N - Math.round(N * 0.3);
  return [
    { id: 'f', from: P().start, to: addDays(P().start, fEnd - 1) },
    { id: 'b', from: addDays(P().start, fEnd), to: addDays(P().start, pStart - 1) },
    { id: 'p', from: addDays(P().start, pStart), to: P().end }
  ];
}
const sessionFor = (k) => { const sw = S.days[k] && S.days[k].swap; return sw && SESSIONS[sw] ? sw : WEEK[dateOf(k).getDay()]; };
const homeOf = (sid) => (SESSIONS[sid].home ? HOME[SESSIONS[sid].home] : null);
const exList = (sid) => [...(homeOf(sid) ? homeOf(sid).ex : []), ...SESSIONS[sid].ex];
const whereTxt = (s) => (s.home ? `🏠 ${HOME[s.home].dur} + 🏋️ ${s.dur}` : s.dur);
const latestWeight = () => (S.weights.length ? S.weights[S.weights.length - 1].kg : P().weight);
const startWeight = () => (S.weights.length ? S.weights[0].kg : P().weight);

function targets() {
  const p = P(), w = latestWeight();
  const bmr = 10 * w + 6.25 * p.height - 5 * p.age + (p.sex === 'm' ? 5 : -161);
  const tdee = bmr * 1.55;
  const daysLeft = Math.max(14, diffDays(todayKey(), p.end));
  const toGain = Math.max(0, p.goal - w);
  const rate = toGain / (daysLeft / 7); // kg / week needed
  const surplus = toGain > 0 ? clamp((rate * 7700) / 7, 250, 550) : 150;
  const kcal = Math.round((tdee + surplus + S.adj) / 50) * 50;
  const protein = Math.round((2.0 * Math.max(p.goal, w)) / 5) * 5;
  const fat = Math.round((kcal * 0.25) / 9);
  const carbs = Math.round((kcal - protein * 4 - fat * 9) / 4);
  const water = Math.max(2.5, Math.round(w * 0.05 * 2) / 2);
  return { kcal, protein, fat, carbs, water, glasses: Math.round(water / 0.25), tdee: Math.round(tdee), surplus: Math.round(surplus), rate };
}

function setsFor(exId, k) { return EX[exId].sets[phaseOf(k)]; }
function totalSets(sid, k) { return exList(sid).reduce((a, id) => a + setsFor(id, k)[0], 0); }
function doneSets(d, sid, k) { const s = (d && d.sets) || {}; return exList(sid).reduce((a, id) => a + Math.min(s[id] || 0, setsFor(id, k)[0]), 0); }
function foodTotals(d) {
  const t = { k: 0, p: 0, c: 0, f: 0 };
  (d && d.food || []).forEach((x) => { t.k += x.k; t.p += x.p; t.c += x.c || 0; t.f += x.f || 0; });
  return t;
}
function scoreParts(k) {
  const d = S.days[k], sid = sessionFor(k), t = targets();
  let w;
  if (sid === 'rest') w = 1;
  else if (d && d.done) w = 1;
  else { const tot = totalSets(sid, k); w = tot ? doneSets(d, sid, k) / tot : 0; }
  const ft = foodTotals(d);
  const kc = Math.min(1, ft.k / (t.kcal * 0.9));
  const pr = Math.min(1, ft.p / (t.protein * 0.9));
  const sl = d && d.sleep ? 1 : 0;
  return { w, kc, pr, sl, total: Math.round(w * 40 + kc * 25 + pr * 25 + sl * 10) };
}
function status(k) {
  const tk = todayKey();
  if (k > tk) return 'fut';
  if (k < P().start) return 'pre';
  const s = scoreParts(k).total;
  if (s >= 90) return 'perfect';
  if (s >= 60) return 'good';
  if (k === tk) return 'today';
  return s > 0 ? 'lag' : 'miss';
}
function streak() {
  let k = todayKey(), n = 0;
  if (scoreParts(k).total < 60) k = addDays(k, -1);
  while (k >= P().start && scoreParts(k).total >= 60) { n++; k = addDays(k, -1); }
  return n;
}

/* ---------------- UI helpers ---------------- */
function toast(msg, undo) {
  const el = $('#toast');
  el.innerHTML = `<span>${msg}</span>${undo ? '<button class="toast-undo">UNDO</button>' : ''}`;
  el.classList.remove('show'); void el.offsetWidth; el.classList.add('show');
  clearTimeout(toast._t);
  toast._t = setTimeout(() => el.classList.remove('show'), 3200);
  if (undo) el.querySelector('.toast-undo').onclick = () => { undo(); el.classList.remove('show'); };
}
const buzz = (p = 12) => { try { navigator.vibrate && navigator.vibrate(p); } catch (e) { /* */ } };
let actx;
function beep(times = 3) {
  if (!S.sound) return;
  try {
    actx = actx || new (window.AudioContext || window.webkitAudioContext)();
    for (let i = 0; i < times; i++) {
      const o = actx.createOscillator(), g = actx.createGain();
      o.type = 'square'; o.frequency.value = i === times - 1 ? 1320 : 880;
      const t0 = actx.currentTime + i * 0.22;
      g.gain.setValueAtTime(0.0001, t0); g.gain.exponentialRampToValueAtTime(0.25, t0 + 0.01); g.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.16);
      o.connect(g).connect(actx.destination); o.start(t0); o.stop(t0 + 0.18);
    }
  } catch (e) { /* */ }
}
function ring(pct, size, stroke, color, inner = '') {
  const r = (size - stroke) / 2, c = 2 * Math.PI * r, off = c * (1 - clamp(pct, 0, 1));
  return `<div class="ring" style="width:${size}px;height:${size}px">
    <svg viewBox="0 0 ${size} ${size}"><circle cx="${size / 2}" cy="${size / 2}" r="${r}" stroke-width="${stroke}" class="ring-bg"/>
    <circle cx="${size / 2}" cy="${size / 2}" r="${r}" stroke-width="${stroke}" class="ring-fg" stroke="${color}"
      stroke-dasharray="${c}" stroke-dashoffset="${c}" style="--off:${off}"/></svg><div class="ring-in">${inner}</div></div>`;
}
const ytBtn = (q, label = 'Watch form video') => `<a class="yt" href="${YT(q)}" target="_blank" rel="noopener"><span class="yt-ico">▶</span>${label}</a>`;

/* ---------------- confetti ---------------- */
function confetti(n = 160) {
  const c = $('#fx'), ctx = c.getContext('2d');
  c.width = innerWidth * devicePixelRatio; c.height = innerHeight * devicePixelRatio; ctx.scale(devicePixelRatio, devicePixelRatio);
  const cols = ['#c6ff3d', '#ff6b2c', '#38e1ff', '#ff3d7f', '#ffd23d', '#ffffff'];
  const ps = Array.from({ length: n }, () => ({
    x: innerWidth / 2, y: innerHeight * 0.45, vx: (Math.random() - 0.5) * 16, vy: -Math.random() * 18 - 4,
    s: Math.random() * 7 + 4, r: Math.random() * 6, vr: (Math.random() - 0.5) * 0.4, col: cols[(Math.random() * cols.length) | 0]
  }));
  const t0 = performance.now();
  (function frame(t) {
    ctx.clearRect(0, 0, innerWidth, innerHeight);
    ps.forEach((p) => { p.vy += 0.45; p.vx *= 0.99; p.x += p.vx; p.y += p.vy; p.r += p.vr;
      ctx.save(); ctx.translate(p.x, p.y); ctx.rotate(p.r); ctx.fillStyle = p.col; ctx.fillRect(-p.s / 2, -p.s / 4, p.s, p.s / 2); ctx.restore(); });
    if (t - t0 < 3000) requestAnimationFrame(frame); else ctx.clearRect(0, 0, innerWidth, innerHeight);
  })(t0);
  buzz([30, 40, 30, 40, 80]);
}
function celebrate(title, sub) {
  confetti();
  const el = document.createElement('div');
  el.className = 'celebrate';
  el.innerHTML = `<div class="cel-box"><div class="cel-title">${title}</div><div class="cel-sub">${sub}</div></div>`;
  document.body.appendChild(el);
  setTimeout(() => el.classList.add('out'), 2200);
  setTimeout(() => el.remove(), 2700);
  el.onclick = () => el.remove();
}

/* ---------------- sheets (overlays) ---------------- */
const sheets = [];
function openSheet(render, cls = '') {
  const el = document.createElement('div');
  el.className = 'sheet ' + cls;
  el.innerHTML = `<div class="sheet-bg" data-act="close"></div><div class="sheet-panel"><button class="sheet-x" data-act="close" aria-label="Close">✕</button><div class="sheet-body"></div></div>`;
  document.body.appendChild(el);
  const entry = { el, render };
  sheets.push(entry);
  document.body.classList.add('has-sheet');
  entry.el.querySelector('.sheet-body').innerHTML = render();
  requestAnimationFrame(() => el.classList.add('open'));
  history.pushState({ sheet: sheets.length }, '');
  return entry;
}
function refreshSheets() {
  sheets.forEach((s) => { const b = s.el.querySelector('.sheet-body'); const st = b.parentElement.scrollTop; b.innerHTML = s.render(); b.parentElement.scrollTop = st; });
}
function closeTop() {
  const s = sheets.pop(); if (!s) return;
  s.el.classList.remove('open');
  setTimeout(() => s.el.remove(), 320);
  if (!sheets.length) { document.body.classList.remove('has-sheet'); releaseWake(); render(); }
}
window.addEventListener('popstate', () => { if (sheets.length) closeTop(); });
const closeSheetUI = () => history.back();

/* wake lock during workouts */
let wake = null;
async function holdWake() { try { if ('wakeLock' in navigator && !wake) wake = await navigator.wakeLock.request('screen'); } catch (e) { /* */ } }
function releaseWake() { try { wake && wake.release(); } catch (e) { /* */ } wake = null; }

/* ---------------- timer ---------------- */
const T = { end: 0, total: 0, mode: null, label: '', next: null, iv: null };
function startTimer(secs, mode, label, next = null) {
  T.end = Date.now() + secs * 1000; T.total = secs; T.mode = mode; T.label = label; T.next = next;
  $('#timer').classList.add('show');
  $('#timer').dataset.mode = mode;
  clearInterval(T.iv); T.iv = setInterval(tickTimer, 200); tickTimer();
}
function tickTimer() {
  const left = Math.max(0, (T.end - Date.now()) / 1000);
  const el = $('#timer');
  const c = 2 * Math.PI * 34;
  el.innerHTML = `
    <div class="tm-ring"><svg viewBox="0 0 80 80"><circle cx="40" cy="40" r="34" class="ring-bg" stroke-width="7"/>
      <circle cx="40" cy="40" r="34" class="tm-fg" stroke-width="7" stroke-dasharray="${c}" stroke-dashoffset="${c * (1 - left / T.total)}"/></svg>
      <div class="tm-num">${Math.ceil(left)}</div></div>
    <div class="tm-info"><div class="tm-mode">${T.mode === 'work' ? 'HOLD IT 🔥' : 'REST'}</div><div class="tm-label">${esc(T.label)}</div></div>
    <div class="tm-btns"><button data-act="tm-add" data-s="-15">−15</button><button data-act="tm-add" data-s="15">+15</button><button data-act="tm-skip" class="tm-skip">${T.mode === 'work' ? 'Done' : 'Skip'}</button></div>`;
  if (left <= 0) finishTimer(true);
}
function finishTimer(natural) {
  clearInterval(T.iv); T.iv = null;
  if (natural) { beep(T.mode === 'work' ? 2 : 3); buzz([200, 100, 200]); }
  const next = T.next; T.next = null;
  if (next) { next(); return; }
  $('#timer').classList.remove('show');
  if (natural) toast(T.mode === 'work' ? 'Time! Nice hold 💪' : 'Rest over — next set! 💥');
}

/* ---------------- navigation ---------------- */
let tab = 'today';
let tickIv = null;
function render() {
  if (!S.onboarded) return renderOnboard();
  const v = $('#view');
  const map = { today: vToday, plan: vPlan, fuel: vFuel, progress: vProgress, me: vMe };
  v.innerHTML = map[tab]();
  v.classList.remove('enter'); void v.offsetWidth; v.classList.add('enter');
  $$('.nav button').forEach((b) => b.classList.toggle('on', b.dataset.tab === tab));
  $('#nav').style.display = '';
  clearInterval(tickIv);
  if (tab === 'today') { tickCountdown(); tickIv = setInterval(tickCountdown, 1000); }
}
function go(t) { tab = t; window.scrollTo({ top: 0 }); render(); buzz(6); }

/* ---------------- countdown ---------------- */
function tickCountdown() {
  const el = $('#cd'); if (!el) return;
  const end = dateOf(P().end); end.setHours(23, 59, 59, 999);
  let ms = Math.max(0, end - Date.now());
  const d = Math.floor(ms / 86400000); ms -= d * 86400000;
  const h = Math.floor(ms / 3600000); ms -= h * 3600000;
  const m = Math.floor(ms / 60000); ms -= m * 60000;
  const s = Math.floor(ms / 1000);
  el.querySelector('.cd-d').textContent = d;
  el.querySelector('.cd-h').textContent = pad(h);
  el.querySelector('.cd-m').textContent = pad(m);
  el.querySelector('.cd-s').textContent = pad(s);
}

/* ============================================================
   VIEWS
   ============================================================ */
function vToday() {
  const k = todayKey(), p = P(), t = targets(), d = day(k, false) || {};
  const sid = sessionFor(k), ses = SESSIONS[sid], ph = phaseOf(k), PH = PHASES[ph];
  const idx = dayIndex(k), N = totalDays();
  const before = idx < 0, after = idx >= N;
  const timePct = clamp((idx + 1) / N, 0, 1);
  const wPct = clamp((latestWeight() - startWeight()) / Math.max(0.1, p.goal - startWeight()), 0, 1);
  const ft = foodTotals(d), sc = scoreParts(k);
  const tot = sid === 'rest' ? 0 : totalSets(sid, k), dn = sid === 'rest' ? 0 : doneSets(d, sid, k);
  const hr = new Date().getHours();
  const greet = hr < 12 ? 'Good morning' : hr < 17 ? 'Good afternoon' : 'Good evening';
  const name = p.name ? ', ' + esc(p.name) : '';
  const quick = [0, 1, 6, 9, 10, 21].map((i) => `<button class="chip food" data-act="food" data-i="${i}"><span>${FOODS[i].e}</span>${esc(FOODS[i].n)}</button>`).join('');

  let workoutCard;
  if (sid === 'rest') {
    workoutCard = `<div class="mission rest" style="--c:${ses.color}">
      <div class="m-top"><span class="m-ico">${ses.icon}</span><div><div class="m-kick">TODAY · RECOVERY</div><div class="m-name">${ses.name}</div></div></div>
      <ul class="rec">${ses.recovery.map((r) => `<li>${r}</li>`).join('')}</ul>
      <button class="link" data-act="swap">⇄ Swap — do a workout today instead</button></div>`;
  } else {
    const isDone = d.done;
    workoutCard = `<div class="mission ${isDone ? 'done' : ''}" style="--c:${ses.color}">
      <div class="m-top"><span class="m-ico">${ses.icon}</span><div><div class="m-kick">TODAY · ${whereTxt(ses)}</div><div class="m-name">${ses.name}</div><div class="m-home">🏠 Home first: <b>${homeOf(sid).name}</b> · then 🏋️ gym</div><div class="m-focus">${ses.focus}</div></div></div>
      <div class="m-prog"><div class="bar"><i style="--w:${tot ? dn / tot : 0}"></i></div><span>${dn}/${tot} sets</span></div>
      <button class="cta" data-act="workout" data-k="${k}">${isDone ? '✓ WORKOUT DONE — VIEW' : dn ? '▶ CONTINUE WORKOUT' : '▶ START WORKOUT'}</button>
      <button class="link" data-act="swap">⇄ Swap session</button></div>`;
  }

  return `
  <header class="top">
    <div><div class="kicker">${greet}${name}</div>
    <h1 class="title">${before ? 'Mission starts soon' : after ? 'Mission complete' : `Day <span class="grad">${idx + 1}</span> <small>/ ${N}</small>`}</h1></div>
    <div class="phase-chip" style="--c:${PH.color}">${PH.name}</div>
  </header>

  <section class="card hero" style="--i:0">
    <div class="hero-glow"></div>
    <div class="hero-label">COUNTDOWN TO <b>${p.goal} KG</b> · ${fmtShort(p.end).toUpperCase()}</div>
    <div class="cd" id="cd">
      <div><b class="cd-d">–</b><span>days</span></div><i>:</i>
      <div><b class="cd-h">–</b><span>hrs</span></div><i>:</i>
      <div><b class="cd-m">–</b><span>min</span></div><i>:</i>
      <div><b class="cd-s">–</b><span>sec</span></div>
    </div>
    <div class="hero-bars">
      <div class="hb"><div class="hb-l"><span>Time used</span><b>${Math.round(timePct * 100)}%</b></div><div class="bar"><i style="--w:${timePct}"></i></div></div>
      <div class="hb"><div class="hb-l"><span>Weight ${r1(latestWeight())} → ${p.goal} kg</span><b>${Math.round(wPct * 100)}%</b></div><div class="bar lime"><i style="--w:${wPct}"></i></div></div>
    </div>
  </section>

  <section class="card score" style="--i:1">
    ${ring(sc.total / 100, 74, 8, sc.total >= 90 ? '#c6ff3d' : sc.total >= 60 ? '#ffd23d' : '#ff6b2c', `<b>${sc.total}</b>`)}
    <div class="score-txt"><div class="kicker">TODAY'S SCORE</div>
    <div class="score-msg">${sc.total >= 90 ? 'PERFECT DAY. Beast. 🔥' : sc.total >= 60 ? 'Solid — finish strong 💪' : 'Let\'s get to work ⚡'}</div>
    <div class="score-pills"><span class="${sc.w >= 1 ? 'ok' : ''}">Train</span><span class="${sc.kc >= 1 ? 'ok' : ''}">Calories</span><span class="${sc.pr >= 1 ? 'ok' : ''}">Protein</span><span class="${sc.sl ? 'ok' : ''}">Sleep</span></div></div>
  </section>

  <section style="--i:2" class="stag">${workoutCard}</section>

  <section class="card fuel-mini" style="--i:3">
    <div class="fm-rings">
      <div class="fm" data-act="tab" data-t="fuel">${ring(ft.k / t.kcal, 96, 10, '#ff6b2c', `<b>${ft.k}</b><span>/ ${t.kcal}</span>`)}<label>kcal</label></div>
      <div class="fm" data-act="tab" data-t="fuel">${ring(ft.p / t.protein, 96, 10, '#c6ff3d', `<b>${ft.p}g</b><span>/ ${t.protein}g</span>`)}<label>protein</label></div>
    </div>
    <div class="kicker" style="margin:14px 0 8px">QUICK ADD — tap what you ate</div>
    <div class="chips">${quick}<button class="chip more" data-act="tab" data-t="fuel">＋ More</button></div>
  </section>

  <section class="card habits" style="--i:4">
    <button class="habit ${d.sleep ? 'on' : ''}" data-act="sleep" data-k="${k}"><span>😴</span><div><b>Slept 7.5h+</b><small>${d.sleep ? 'Logged ✓' : 'Tap when true'}</small></div></button>
    <button class="habit" data-act="water"><span>💧</span><div><b>Water ${d.water || 0}/${t.glasses}</b><small>tap = +1 glass (250 ml)</small></div></button>
  </section>

  <section class="card weigh" style="--i:5">
    <div><div class="kicker">WEIGH-IN</div><small class="muted">Morning, after toilet, before food. 2–3× / week is enough.</small></div>
    <div class="stepper"><button data-act="wstep" data-s="-0.1">−</button><b id="wval">${r1(latestWeight()).toFixed(1)}</b><button data-act="wstep" data-s="0.1">+</button><button class="save" data-act="wsave">Save</button></div>
  </section>
  <div class="spacer"></div>`;
}

/* ---------------- workout sheet ---------------- */
function openWorkout(k) {
  holdWake();
  openSheet(() => wkRender(k), 'full');
}
function wkRender(k) {
  const sid = sessionFor(k), ses = SESSIONS[sid], ph = phaseOf(k), d = day(k, false) || { sets: {}, w: {} };
  const tot = totalSets(sid, k), dn = doneSets(d, sid, k);
  const card = (id, i) => {
    const e = EX[id], [n, reps] = setsFor(id, k), done = Math.min((d.sets || {})[id] || 0, n);
    const last = S.last[id];
    const wv = (d.w || {})[id];
    const bubbles = Array.from({ length: n }, (_, j) => `<button class="set ${j < done ? 'on' : ''}" data-act="set" data-k="${k}" data-ex="${id}" data-j="${j}">${j < done ? '✓' : j + 1}</button>`).join('');
    return `<div class="ex ${done >= n ? 'complete' : ''}" style="--i:${i}">
      <div class="ex-head" data-act="exinfo" data-ex="${id}">
        <span class="ex-ico">${e.icon}</span>
        <div class="ex-t"><b>${e.name}</b><small>${e.muscles}</small></div>
        <span class="ex-info">How ›</span>
      </div>
      <div class="ex-meta"><span><b>${n}×</b> ${reps}</span><span>⏱ ${e.rest}s rest</span><span>🐢 ${e.tempo}</span></div>
      <div class="sets">${bubbles}</div>
      ${e.kind === 'reps' && !['pushup', 'pike_pushup', 'negative_pullup', 'pullup_attempt', 'scap_pull', 'tib_raise', 'hanging_knee_raise', 'slow_calf'].includes(id) ? `
      <div class="ex-w"><label>Weight used</label><input type="number" inputmode="decimal" step="0.5" placeholder="${last ? last.kg : 'kg'}" value="${wv ?? ''}" data-act="wt" data-k="${k}" data-ex="${id}"><span class="muted">kg${last ? ` · last: <b>${last.kg} kg</b> (${fmtShort(last.d)})` : ''}</span></div>` : ''}
      <div class="ex-links">${ytBtn(e.yt)}${ytBtn(e.yt.replace(/proper form|form|how to/gi, '') + ' common mistakes', 'Mistakes')}</div>
    </div>`;
  };
  const hm = homeOf(sid), hd = hm ? hm.ex.reduce((a, id) => a + Math.min((d.sets || {})[id] || 0, setsFor(id, k)[0]), 0) : 0;
  const ht = hm ? hm.ex.reduce((a, id) => a + setsFor(id, k)[0], 0) : 0;
  const homeDone = hm && hd >= ht;
  const cards = `
    <div class="part" style="--c:${hm.color}"><div class="part-h"><span>🏠</span><div><b>PART 1 · HOME — ${hm.name}</b><small>${hm.dur} · warm-up + tendons · before you leave for the gym</small></div><em>${hd}/${ht}</em></div></div>
    <details class="warm" ${hd ? '' : 'open'}><summary>🔥 Home warm-up (3 min)</summary><ol>${hm.warmup.map((w) => `<li>${w}</li>`).join('')}</ol></details>
    ${hm.ex.map((id, i) => card(id, i)).join('')}
    <div class="part" style="--c:${ses.color}"><div class="part-h"><span>🏋️</span><div><b>PART 2 · GYM — ${ses.name}</b><small>${ses.dur} · ${ses.focus}</small></div><em>${dn - hd}/${tot - ht}</em></div></div>
    ${homeDone ? '' : '<p class="hint">Home part not finished? No stress — do the gym part anyway. Gym > nothing.</p>'}
    <details class="warm" ${dn - hd ? '' : 'open'}><summary>🔥 Gym ramp-up (5 min)</summary><ol>${ses.warmup.map((w) => `<li>${w}</li>`).join('')}</ol></details>
    ${ses.ex.map((id, i) => card(id, i + 4)).join('')}`;
  return `
    <div class="wk-head" style="--c:${ses.color}">
      <div class="kicker">${fmtDate(k).toUpperCase()} · ${PHASES[ph].name.toUpperCase()} PHASE</div>
      <h2>${ses.icon} ${ses.name}</h2>
      <div class="m-prog"><div class="bar"><i style="--w:${tot ? dn / tot : 0}"></i></div><span>${dn}/${tot} sets</span></div>
      <p class="muted small">${PHASES[ph].about}</p>
    </div>
    <p class="hint">Tap a set bubble when you finish it → rest timer starts automatically. Tap the exercise name for a full beginner guide.</p>
    ${cards}
    <button class="cta big" data-act="finish" data-k="${k}">${d.done ? '✓ Completed' : '🏁 FINISH WORKOUT'}</button>
    <div class="spacer"></div>`;
}
function tapSet(k, id, j) {
  const d = day(k), [n] = setsFor(id, k), cur = d.sets[id] || 0, e = EX[id];
  let next = j < cur ? j : j + 1;
  if (j === cur - 1) next = cur - 1; // tap last done = undo
  d.sets[id] = clamp(next, 0, n);
  save(); buzz(15);
  const sid = sessionFor(k);
  const advanced = d.sets[id] > cur;
  if (advanced) {
    const restLabel = d.sets[id] >= n ? 'Next exercise up' : `${e.name} — set ${d.sets[id] + 1} next`;
    if (e.kind === 'time' && k === todayKey()) {
      // the set they tapped = start the hold timer, then rest
      startTimer(e.secs[phaseOf(k)], 'work', e.name + ' — hold', () => startTimer(e.rest, 'rest', restLabel));
    } else startTimer(e.rest, 'rest', restLabel);
    if (doneSets(d, sid, k) >= totalSets(sid, k) && !d.done) { d.done = true; save(); finishTimer(false); $('#timer').classList.remove('show'); celebrate('WORKOUT COMPLETE', 'Every set done. You showed up. 🔥'); }
  }
  refreshSheets();
}

/* ---------------- exercise detail ---------------- */
function exDetail(id) {
  const e = EX[id];
  const ph = phaseOf();
  return `
  <div class="exd">
    <div class="exd-ico">${e.icon}</div>
    <h2>${e.name}</h2>
    <div class="muted">${e.muscles}</div>
    <div class="exd-yt">${ytBtn(e.yt, 'Watch form tutorial')}${ytBtn(e.yt.replace(/proper form|form|how to/gi, '') + ' common mistakes', 'Common mistakes')}</div>
    <div class="box"><h4>📍 Equipment — what to look for</h4><p>${e.equip}</p></div>
    <div class="box"><h4>🛠️ Set up</h4><ol>${e.setup.map((s) => `<li>${s}</li>`).join('')}</ol></div>
    <div class="box"><h4>🎬 Do the rep</h4><ol>${e.steps.map((s) => `<li>${s}</li>`).join('')}</ol></div>
    <div class="box"><h4>🧠 Say this in your head</h4><div class="cues">${e.cues.map((c) => `<span>${c}</span>`).join('')}</div></div>
    <div class="box bad"><h4>🚫 Don't do this</h4><ul>${e.mistakes.map((s) => `<li>${s}</li>`).join('')}</ul></div>
    <div class="box"><h4>⚖️ Starting point</h4><p>${e.start}</p><p class="muted small">Tempo: ${e.tempo} · Rest: ${e.rest}s</p></div>
    <div class="box"><h4>📈 Sets × reps by phase</h4><div class="ph-tbl">${['f', 'b', 'p'].map((x) => `<div class="${x === ph ? 'cur' : ''}" style="--c:${PHASES[x].color}"><small>${PHASES[x].name}</small><b>${e.sets[x][0]} × ${e.sets[x][1]}</b></div>`).join('')}</div></div>
    <div class="box"><h4>🪜 Easier alternative / machine taken?</h4><p>${e.alt}</p>${ytBtn(e.alt.split(/[—,(.]/)[0] + ' form', 'Watch alternative')}</div>
  </div>`;
}

/* ---------------- swap ---------------- */
function swapSheet(k) {
  openSheet(() => `<h2>Swap today's session</h2><p class="muted">Missed a day or gym's packed? Pick any session. No guilt — just do something.</p>
    <div class="swap-list">${Object.entries(SESSIONS).map(([id, s]) => `<button class="swap-it ${sessionFor(k) === id ? 'cur' : ''}" style="--c:${s.color}" data-act="doswap" data-k="${k}" data-s="${id}">
      <span>${s.icon}</span><div><b>${s.name}</b><small>${s.home ? '🏠 ' + HOME[s.home].name + ' + 🏋️ gym' : 'Rest'} · ${whereTxt(s)}${WEEK[dateOf(k).getDay()] === id ? ' · scheduled today' : ''}</small></div></button>`).join('')}</div>`);
}

/* ---------------- PLAN ---------------- */
function vPlan() {
  const t = targets(), p = P(), ph = phaseOf(), N = totalDays();
  const order = [1, 2, 3, 4, 5, 6, 0];
  const todayDow = new Date().getDay();
  return `
  <header class="top"><div><div class="kicker">YOUR BLUEPRINT</div><h1 class="title">The Plan</h1></div></header>

  <section class="card genie" style="--i:0">
    <div class="genie-lamp">🧞</div>
    <div class="kicker">THE GENIE'S CONTRACT</div>
    <p class="genie-intro">"Do <b>exactly this</b>, every day, for <b>${N} days</b>, and on <b>${fmtShort(p.end)}</b> you will weigh <b>~${p.goal} kg</b> — visibly bigger, stronger, with tougher tendons."</p>
    <div class="contract">
      <div><b>${t.kcal}</b><span>kcal / day</span></div>
      <div><b>${t.protein} g</b><span>protein / day</span></div>
      <div><b>${t.carbs} g</b><span>carbs / day</span></div>
      <div><b>${t.fat} g</b><span>fat / day</span></div>
      <div><b>6 days</b><span>🏠 home + 🏋️ gym</span></div>
      <div><b>8 h</b><span>sleep / night</span></div>
    </div>
    <p class="muted small">Honest expectation: in ~3 months a beginner typically builds 2–3 kg of real muscle; the rest of the 5 kg is water, glycogen and a little fat — totally normal. Keep your waist from growing more than ~3 cm and you're gaining the right way.</p>
  </section>

  <section class="card" style="--i:1">
    <div class="kicker">3 PHASES</div>
    <div class="phases">${phaseRanges().map((r) => `<div class="phase ${r.id === ph ? 'cur' : ''}" style="--c:${PHASES[r.id].color}">
      <div class="ph-dot"></div><div><b>${PHASES[r.id].name}</b> <small>${fmtShort(r.from)} – ${fmtShort(r.to)}</small><div class="muted small">${PHASES[r.id].tag}. ${PHASES[r.id].about}</div></div></div>`).join('')}</div>
  </section>

  <section class="card" style="--i:2">
    <div class="kicker">WEEKLY SCHEDULE — tap any day to preview</div>
    <div class="week">${order.map((dw) => { const s = SESSIONS[WEEK[dw]]; return `<button class="wd ${dw === todayDow ? 'cur' : ''}" style="--c:${s.color}" data-act="preview" data-s="${WEEK[dw]}">
      <span class="wd-d">${DOW[dw]}</span><span class="wd-i">${s.icon}</span><div><b>${s.name}</b><small>${s.home ? `🏠 ${HOME[s.home].name} ${HOME[s.home].dur} + 🏋️ gym ${s.dur}` : 'Full rest · walk + stretch'}</small></div><span class="chev">›</span></button>`; }).join('')}</div>
  </section>

  <section class="card" style="--i:3">
    <div class="kicker">MILESTONES BY ${fmtShort(p.end).toUpperCase()}</div>
    <div class="miles">
      <div>🧗 <b>First clean pull-up</b> by mid-Jan → <b>5+ reps</b> by the end</div>
      <div>🏋️ DB bench <b>7.5 → 17.5–20 kg</b> each hand</div>
      <div>🏆 Goblet squat <b>10 → 24–28 kg</b></div>
      <div>🐒 Dead hang <b>20s → 60s+</b> (grip & tendons)</div>
      <div>💪 Arms <b>+1.5–2.5 cm</b>, chest <b>+3–5 cm</b></div>
      <div>⚖️ Weight <b>${startWeight()} → ${p.goal} kg</b> (~${r1(t.rate)} kg/week)</div>
    </div>
  </section>

  <section class="card" style="--i:4">
    <div class="kicker">THE RULES — read once, follow forever</div>
    ${RULES.map((r) => `<details class="rule"><summary>${r.t}</summary><p>${r.d}</p></details>`).join('')}
  </section>
  <div class="spacer"></div>`;
}
function previewSheet(sid) {
  openSheet(() => {
    const s = SESSIONS[sid], k = todayKey();
    if (sid === 'rest') return `<h2>${s.icon} ${s.name}</h2><p class="muted">${s.focus}</p><ul class="rec">${s.recovery.map((r) => `<li>${r}</li>`).join('')}</ul>`;
    return `<h2>${s.icon} ${s.name}</h2><p class="muted">${whereTxt(s)} · ${s.focus}</p>
      <div class="kicker" style="margin-top:14px">🏠 PART 1 · HOME — ${HOME[s.home].name} (${HOME[s.home].dur})</div>
      ${HOME[s.home].ex.map((id) => { const e = EX[id], [n, r] = setsFor(id, k); return `<button class="pv" data-act="exinfo" data-ex="${id}"><span>${e.icon}</span><div><b>${e.name}</b><small>${n} × ${r} · rest ${e.rest}s</small></div><span class="chev">›</span></button>`; }).join('')}
      <div class="kicker" style="margin-top:14px">🏋️ PART 2 · GYM (${PHASES[phaseOf()].name} phase)</div>
      ${s.ex.map((id) => { const e = EX[id], [n, r] = setsFor(id, k); return `<button class="pv" data-act="exinfo" data-ex="${id}"><span>${e.icon}</span><div><b>${e.name}</b><small>${n} × ${r} · rest ${e.rest}s</small></div><span class="chev">›</span></button>`; }).join('')}
      <button class="cta" data-act="doswap-start" data-s="${sid}">▶ Do this session today</button>`;
  });
}

/* ---------------- FUEL ---------------- */
function vFuel() {
  const k = todayKey(), t = targets(), d = day(k, false) || { food: [] }, ft = foodTotals(d);
  const sug = adaptSuggestion();
  const bar = (lbl, v, tg, col, u) => `<div class="mac"><div class="mac-l"><span>${lbl}</span><b>${Math.round(v)}<small> / ${tg}${u}</small></b></div><div class="bar" style="--bc:${col}"><i style="--w:${clamp(v / tg, 0, 1)}"></i></div></div>`;
  return `
  <header class="top"><div><div class="kicker">NO RIGID DIET — JUST HIT THE NUMBERS</div><h1 class="title">Fuel</h1></div></header>

  <section class="card" style="--i:0">
    <div class="fuel-top">${ring(ft.k / t.kcal, 120, 12, '#ff6b2c', `<b>${t.kcal - ft.k > 0 ? t.kcal - ft.k : 0}</b><span>kcal left</span>`)}
    <div class="macs">${bar('Protein', ft.p, t.protein, '#c6ff3d', 'g')}${bar('Carbs', ft.c, t.carbs, '#38e1ff', 'g')}${bar('Fat', ft.f, t.fat, '#ffd23d', 'g')}${bar('Calories', ft.k, t.kcal, '#ff6b2c', '')}</div></div>
  </section>

  ${sug ? `<section class="card adapt" style="--i:1"><div class="kicker">⚙️ AUTO-ADJUST</div><p>${sug.msg}</p><button class="cta" data-act="adapt" data-v="${sug.v}">Apply ${sug.v > 0 ? '+' : ''}${sug.v} kcal</button></section>` : ''}

  <section class="card" style="--i:2">
    <div class="kicker">QUICK ADD — tap again to add another</div>
    <div class="foods">${FOODS.map((f, i) => `<button class="food-btn" data-act="food" data-i="${i}"><span class="fe">${f.e}</span><b>${esc(f.n)}</b><small>${f.k} kcal · ${f.p}g P</small></button>`).join('')}</div>
    <p class="muted small">🚀 Mass shake = ${FOODS[21].note}. One of these daily makes the calorie target easy.</p>
  </section>

  <section class="card" style="--i:3">
    <div class="kicker">CUSTOM — read it off a label, or guess</div>
    <div class="custom">
      <input id="cf-n" placeholder="Name (optional)">
      <input id="cf-k" type="number" inputmode="numeric" placeholder="kcal">
      <input id="cf-p" type="number" inputmode="numeric" placeholder="protein g">
      <button class="cta" data-act="customfood" data-k="${k}">Add</button>
    </div>
  </section>

  <section class="card" style="--i:4">
    <div class="kicker">TODAY'S LOG</div>
    ${d.food.length ? d.food.map((f, i) => `<div class="log-row"><span>${f.e || '🍴'} ${esc(f.n)}</span><small>${f.k} kcal · ${f.p}g</small><button data-act="delfood" data-k="${k}" data-i="${i}">✕</button></div>`).reverse().join('') : '<p class="muted">Nothing yet. Tap a food above.</p>'}
  </section>

  <section class="card" style="--i:5">
    <div class="kicker">HOW TO HIT ${t.protein}g PROTEIN (example, swap freely)</div>
    <div class="ex-day">
      <div><b>Breakfast</b> 3 eggs + 2 roti/bread + milk → ~30g</div>
      <div><b>Lunch</b> chicken / fish curry + rice + curd → ~35g</div>
      <div><b>Post-workout</b> mass shake (with whey) → ~50g</div>
      <div><b>Dinner</b> chicken / paneer + roti + dal → ~35g</div>
    </div>
    <p class="muted small">Spread protein over 4 meals (~30–40g each). Can't eat enough? Drink calories — shakes, milk, peanut butter, ghee on roti.</p>
  </section>
  <div class="spacer"></div>`;
}
function adaptSuggestion() {
  if (S.adjAt && diffDays(S.adjAt, todayKey()) < 7) return null;
  const tk = todayKey();
  const ws = S.weights.filter((w) => diffDays(w.d, tk) <= 21);
  if (ws.length < 4 || diffDays(ws[0].d, ws[ws.length - 1].d) < 10) return null;
  const xs = ws.map((w) => diffDays(ws[0].d, w.d)), ys = ws.map((w) => w.kg);
  const mx = xs.reduce((a, b) => a + b) / xs.length, my = ys.reduce((a, b) => a + b) / ys.length;
  const slope = xs.reduce((a, x, i) => a + (x - mx) * (ys[i] - my), 0) / xs.reduce((a, x) => a + (x - mx) ** 2, 0);
  const weekly = slope * 7, need = targets().rate;
  if (need <= 0) return null;
  if (weekly < need * 0.6) return { v: 150, msg: `You're gaining ~${r1(weekly)} kg/week but need ~${r1(need)} kg/week to hit ${P().goal} kg on time. Add 150 kcal per day (≈ one glass of milk + a banana).` };
  if (weekly > Math.max(0.6, need * 1.7)) return { v: -100, msg: `You're gaining ~${r1(weekly)} kg/week — faster than needed (${r1(need)}). Trim 100 kcal so more of it is muscle, less fat.` };
  return null;
}

/* ---------------- PROGRESS ---------------- */
function vProgress() {
  const p = P(), N = totalDays();
  let perfect = 0, workouts = 0, lag = 0;
  for (let i = 0; i < N; i++) {
    const k = addDays(p.start, i); if (k > todayKey()) break;
    const st = status(k); if (st === 'perfect') perfect++; if (st === 'lag' || st === 'miss') lag++;
    if (S.days[k] && S.days[k].done) workouts++;
  }
  const change = r1(latestWeight() - startWeight());
  return `
  <header class="top"><div><div class="kicker">THE RECEIPTS</div><h1 class="title">Progress</h1></div></header>
  <section class="stats" style="--i:0">
    <div class="stat"><b>${streak()}🔥</b><span>day streak</span></div>
    <div class="stat"><b>${perfect}</b><span>perfect days</span></div>
    <div class="stat"><b>${workouts}</b><span>workouts</span></div>
    <div class="stat"><b>${change >= 0 ? '+' : ''}${change}</b><span>kg change</span></div>
  </section>

  <section class="card" style="--i:1">
    <div class="kicker">WEIGHT vs TARGET LINE</div>
    ${weightChart()}
    <div class="legend"><span class="lg-a">● Your weight</span><span class="lg-b">┅ Path to ${p.goal} kg</span></div>
  </section>

  <section class="card" style="--i:2">
    <div class="kicker">HISTORY — tap any day</div>
    ${calendar()}
    <div class="legend cal-l"><span><i class="c-perfect"></i>Perfect</span><span><i class="c-good"></i>Good</span><span><i class="c-lag"></i>Lagged</span><span><i class="c-miss"></i>Missed</span></div>
    <p class="muted small">${lag ? `${lag} day(s) lagged so far. Don't chase them — just win today.` : 'No lagging days. Keep the chain alive.'}</p>
  </section>

  <section class="card" style="--i:3">
    <div class="kicker">BODY MEASUREMENTS (cm) — every Sunday</div>
    ${measBlock()}
  </section>

  <section class="card" style="--i:4">
    <div class="kicker">STRENGTH LOG — last weight used</div>
    ${Object.keys(S.last).length ? Object.entries(S.last).map(([id, l]) => `<div class="log-row"><span>${EX[id] ? EX[id].icon + ' ' + EX[id].name : id}</span><small>${fmtShort(l.d)}</small><b>${l.kg} kg</b></div>`).join('') : '<p class="muted">Log weights during workouts and your strength history shows here.</p>'}
  </section>
  <div class="spacer"></div>`;
}
function weightChart() {
  const p = P(), W = 340, H = 170, pl = 30, pr = 10, pt = 10, pb = 22;
  const N = totalDays();
  const ws = S.weights.filter((w) => w.d >= p.start);
  const vals = ws.map((w) => w.kg).concat([startWeight(), p.goal]);
  const lo = Math.floor(Math.min(...vals) - 0.5), hi = Math.ceil(Math.max(...vals) + 0.5);
  const X = (k) => pl + (clamp(diffDays(p.start, k), 0, N - 1) / Math.max(1, N - 1)) * (W - pl - pr);
  const Y = (v) => pt + (1 - (v - lo) / Math.max(0.1, hi - lo)) * (H - pt - pb);
  let grid = '';
  for (let v = lo; v <= hi; v++) grid += `<line x1="${pl}" x2="${W - pr}" y1="${Y(v)}" y2="${Y(v)}" class="g"/><text x="${pl - 6}" y="${Y(v) + 3}" class="ax" text-anchor="end">${v}</text>`;
  const path = ws.map((w, i) => `${i ? 'L' : 'M'}${X(w.d).toFixed(1)},${Y(w.kg).toFixed(1)}`).join('');
  const dots = ws.map((w) => `<circle cx="${X(w.d)}" cy="${Y(w.kg)}" r="3.2" class="dot"/>`).join('');
  const tx = X(todayKey());
  return `<svg class="chart" viewBox="0 0 ${W} ${H}">
    ${grid}
    <line x1="${X(p.start)}" y1="${Y(startWeight())}" x2="${X(p.end)}" y2="${Y(p.goal)}" class="target"/>
    <line x1="${tx}" x2="${tx}" y1="${pt}" y2="${H - pb}" class="now"/>
    ${path ? `<path d="${path}" class="wl"/>` : ''}${dots}
    <text x="${pl}" y="${H - 6}" class="ax">${fmtShort(p.start)}</text><text x="${W - pr}" y="${H - 6}" class="ax" text-anchor="end">${fmtShort(p.end)}</text>
  </svg>`;
}
function calendar() {
  const p = P();
  let k = p.start; while (dateOf(k).getDay() !== 1) k = addDays(k, -1);
  let end = p.end; while (dateOf(end).getDay() !== 0) end = addDays(end, 1);
  let cells = ['M', 'T', 'W', 'T', 'F', 'S', 'S'].map((x) => `<div class="cal-h">${x}</div>`).join('');
  let i = 0;
  for (; k <= end; k = addDays(k, 1), i++) {
    const inR = k >= p.start && k <= p.end, st = inR ? status(k) : 'out';
    const dd = dateOf(k);
    cells += `<button class="cal c-${st} ${k === todayKey() ? 'is-today' : ''}" ${inR ? `data-act="dayinfo" data-k="${k}"` : 'disabled'} style="--i:${i}">${dd.getDate() === 1 ? `<small>${MONTHS[dd.getMonth()]}</small>` : ''}${dd.getDate()}</button>`;
  }
  return `<div class="cal-grid">${cells}</div>`;
}
function measBlock() {
  const f = ['arm', 'chest', 'waist', 'thigh'], last = S.meas[S.meas.length - 1], first = S.meas[0];
  return `<div class="meas">${f.map((x) => `<label><span>${x}</span><input id="m-${x}" type="number" inputmode="decimal" step="0.1" placeholder="${last ? last[x] || '' : ''}"></label>`).join('')}</div>
  <button class="cta" data-act="meas">Save measurements</button>
  ${first && last && first !== last ? `<div class="meas-diff">${f.map((x) => first[x] && last[x] ? `<span>${x}: <b class="${last[x] - first[x] >= 0 ? 'up' : 'down'}">${last[x] - first[x] >= 0 ? '+' : ''}${r1(last[x] - first[x])}</b></span>` : '').join('')}</div>` : ''}
  ${S.meas.length ? `<p class="muted small">${S.meas.length} entries · latest ${fmtShort(last.d)}</p>` : '<p class="muted small">Measure relaxed, same time of day. Arm = flexed, at the biggest point.</p>'}`;
}
function daySheet(k) {
  openSheet(() => {
    const d = day(k, false) || { food: [] }, sc = scoreParts(k), sid = sessionFor(k), s = SESSIONS[sid], ft = foodTotals(d), t = targets();
    const tot = sid === 'rest' ? 0 : totalSets(sid, k), dn = sid === 'rest' ? 0 : doneSets(d, sid, k);
    const row = (l, v, ok) => `<div class="dr ${ok ? 'ok' : ''}"><span>${ok ? '✓' : '✕'}</span><b>${l}</b><small>${v}</small></div>`;
    return `<div class="kicker">${fmtDate(k).toUpperCase()} · DAY ${dayIndex(k) + 1}</div><h2>Score ${sc.total}/100</h2>
      ${row(s.icon + ' ' + s.name, sid === 'rest' ? 'Rest day' : d.done ? 'Completed' : `${dn}/${tot} sets`, sc.w >= 1)}
      ${row('Calories', `${ft.k} / ${t.kcal}`, sc.kc >= 1)}
      ${row('Protein', `${ft.p} / ${t.protein} g`, sc.pr >= 1)}
      ${row('Sleep 7.5h+', d.sleep ? 'Yes' : 'No', sc.sl)}
      <div class="kicker" style="margin-top:16px">FIX / BACKFILL THIS DAY</div>
      <div class="row-btns">
        ${sid !== 'rest' ? `<button class="chip" data-act="workout" data-k="${k}">Open workout</button><button class="chip" data-act="markdone" data-k="${k}">${d.done ? 'Unmark workout' : 'Mark workout done'}</button>` : ''}
        <button class="chip" data-act="sleep" data-k="${k}">${d.sleep ? 'Unmark sleep' : 'Mark slept well'}</button>
      </div>
      <div class="custom" style="margin-top:10px"><input id="cf-n" placeholder="Food (optional)"><input id="cf-k" type="number" inputmode="numeric" placeholder="kcal"><input id="cf-p" type="number" inputmode="numeric" placeholder="protein g"><button class="cta" data-act="customfood" data-k="${k}">Add</button></div>`;
  });
}

/* ---------------- ME ---------------- */
function vMe() {
  const p = P(), t = targets();
  const f = (id, l, v, type = 'number', extra = '') => `<label class="fld"><span>${l}</span><input id="p-${id}" type="${type}" value="${esc(v)}" ${type === 'number' ? 'inputmode="decimal" step="0.1"' : ''} ${extra}></label>`;
  return `
  <header class="top"><div><div class="kicker">SETTINGS</div><h1 class="title">You</h1></div></header>
  <section class="card" style="--i:0">
    <div class="kicker">PROFILE</div>
    <div class="form">
      ${f('name', 'Name', p.name, 'text')}
      <label class="fld"><span>Sex (for calorie math)</span><select id="p-sex"><option value="m" ${p.sex === 'm' ? 'selected' : ''}>Male</option><option value="f" ${p.sex === 'f' ? 'selected' : ''}>Female</option></select></label>
      ${f('age', 'Age', p.age)}${f('height', 'Height (cm)', p.height)}${f('weight', 'Starting weight (kg)', p.weight)}${f('goal', 'Goal weight (kg)', p.goal)}
      ${f('start', 'Mission start', p.start, 'date')}${f('end', 'Goal date', p.end, 'date')}
    </div>
    <button class="cta" data-act="saveprofile">Save profile</button>
  </section>
  <section class="card" style="--i:1">
    <div class="kicker">HOW YOUR NUMBERS ARE CALCULATED</div>
    <p class="small">Maintenance ≈ <b>${t.tdee} kcal</b> (Mifflin-St Jeor × 1.55 activity) + <b>${t.surplus} kcal</b> surplus to gain ~${r1(t.rate)} kg/week${S.adj ? ` ${S.adj > 0 ? '+' : ''}${S.adj} manual adjust` : ''} = <b>${t.kcal} kcal</b>. Protein = 2 g per kg of goal weight. Fat = 25% of calories. Carbs = the rest. Targets update automatically as your weight changes.</p>
    <div class="row-btns"><button class="chip" data-act="adj" data-v="-100">−100 kcal</button><button class="chip" data-act="adj" data-v="100">+100 kcal</button>${S.adj ? `<button class="chip" data-act="adj" data-v="0">Reset adjust</button>` : ''}</div>
  </section>
  <section class="card" style="--i:2">
    <div class="kicker">APP</div>
    <button class="habit ${S.sound ? 'on' : ''}" data-act="sound"><span>🔔</span><div><b>Timer sound ${S.sound ? 'ON' : 'OFF'}</b><small>Beeps when rest is over (vibration always on)</small></div></button>
    <div class="row-btns" style="margin-top:12px"><button class="chip" data-act="export">⬇ Backup data</button><label class="chip">⬆ Restore backup<input type="file" accept="application/json" id="imp" hidden></label></div>
    <p class="muted small">Your data lives only on this phone. Make a backup once a week (save it to Drive/WhatsApp-to-self).</p>
  </section>
  <section class="card" style="--i:3">
    <div class="kicker">INSTALL ON YOUR PHONE</div>
    <p class="small"><b>Android (Chrome):</b> menu ⋮ → <b>Add to Home screen / Install app</b>.<br><b>iPhone (Safari):</b> Share ⬆ → <b>Add to Home Screen</b>.<br>It then opens full-screen like a normal app and works offline.</p>
  </section>
  <button class="danger" data-act="reset">Reset everything</button>
  <div class="spacer"></div>`;
}

/* ---------------- ONBOARD ---------------- */
function renderOnboard() {
  $('#nav').style.display = 'none';
  const p = P();
  $('#view').innerHTML = `
  <div class="onb">
    <div class="onb-logo">FORGE</div>
    <p class="onb-sub">Your ${totalDays()}-day transformation. Confirm your numbers — the workouts, diet targets and countdown are already built.</p>
    <div class="form">
      <label class="fld"><span>Your name</span><input id="o-name" type="text" placeholder="e.g. Nikhil" value="${esc(p.name)}"></label>
      <label class="fld"><span>Sex (for calorie math)</span><select id="o-sex"><option value="m">Male</option><option value="f">Female</option></select></label>
      <label class="fld"><span>Age</span><input id="o-age" type="number" inputmode="numeric" value="${p.age}"></label>
      <label class="fld"><span>Height (cm)</span><input id="o-height" type="number" inputmode="decimal" value="${p.height}"><small class="muted">5'7" ≈ 170 cm</small></label>
      <label class="fld"><span>Weight now (kg)</span><input id="o-weight" type="number" inputmode="decimal" step="0.1" value="${p.weight}"></label>
      <label class="fld"><span>Goal weight (kg)</span><input id="o-goal" type="number" inputmode="decimal" step="0.1" value="${p.goal}"></label>
      <label class="fld"><span>Goal date</span><input id="o-end" type="date" value="${p.end}"></label>
    </div>
    <button class="cta big pulse" data-act="onboard">⚡ START MY MISSION</button>
  </div>`;
}

/* ============================================================
   ACTIONS
   ============================================================ */
function addFood(k, f) {
  const d = day(k);
  d.food.push({ n: f.n, e: f.e, k: f.k, p: f.p, c: f.c || 0, f: f.f || 0 });
  save(); buzz(10);
  const before = scoreParts(k).total;
  toast(`Added ${esc(f.n)} · +${f.k} kcal`, () => { d.food.pop(); save(); render(); refreshSheets(); });
  if (sheets.length) refreshSheets(); else render();
  checkPerfect(k, before);
}
function checkPerfect(k, beforeScore) {
  const now = scoreParts(k).total;
  if (k === todayKey() && beforeScore < 90 && now >= 90) setTimeout(() => celebrate('PERFECT DAY', 'Training · fuel · sleep — all done. 🔥'), 250);
}
function logWeight(kg) {
  const k = todayKey();
  S.weights = S.weights.filter((w) => w.d !== k);
  S.weights.push({ d: k, kg: r1(kg) });
  S.weights.sort((a, b) => (a.d < b.d ? -1 : 1));
  save();
}

document.addEventListener('click', (ev) => {
  const el = ev.target.closest('[data-act]'); if (!el) return;
  const a = el.dataset.act, k = el.dataset.k || todayKey();
  switch (a) {
    case 'close': closeSheetUI(); break;
    case 'tab': go(el.dataset.t); break;
    case 'workout': openWorkout(k); break;
    case 'swap': swapSheet(todayKey()); break;
    case 'doswap': {
      const d = day(k); d.swap = el.dataset.s === WEEK[dateOf(k).getDay()] ? null : el.dataset.s; save();
      closeSheetUI(); toast(`Today: ${SESSIONS[sessionFor(k)].name}`); break;
    }
    case 'doswap-start': {
      const tk = todayKey(), d = day(tk); d.swap = el.dataset.s === WEEK[dateOf(tk).getDay()] ? null : el.dataset.s; save();
      closeSheetUI(); setTimeout(() => { tab = 'today'; render(); openWorkout(tk); }, 350); break;
    }
    case 'set': tapSet(k, el.dataset.ex, +el.dataset.j); break;
    case 'exinfo': openSheet(() => exDetail(el.dataset.ex)); break;
    case 'finish': {
      const d = day(k), before = scoreParts(k).total;
      if (!d.done) { d.done = true; save(); celebrate('WORKOUT COMPLETE', 'Logged. Now eat & recover. 🍗'); checkPerfect(k, before); }
      refreshSheets(); break;
    }
    case 'markdone': { const d = day(k), b = scoreParts(k).total; d.done = !d.done; save(); refreshSheets(); checkPerfect(k, b); break; }
    case 'tm-add': T.end += +el.dataset.s * 1000; T.total = Math.max(T.total, (T.end - Date.now()) / 1000); tickTimer(); break;
    case 'tm-skip': finishTimer(false); break;
    case 'food': addFood(todayKey(), FOODS[+el.dataset.i]); break;
    case 'delfood': { const d = day(k); const [rm] = d.food.splice(+el.dataset.i, 1); save(); render(); toast(`Removed ${esc(rm.n)}`, () => { d.food.splice(+el.dataset.i, 0, rm); save(); render(); }); break; }
    case 'customfood': {
      const root = el.closest('.sheet-body') || document;
      const kc = +$('#cf-k', root).value || 0, pr = +$('#cf-p', root).value || 0;
      if (!kc && !pr) { toast('Enter kcal or protein'); break; }
      addFood(k, { n: $('#cf-n', root).value.trim() || 'Custom', e: '🍴', k: Math.round(kc), p: Math.round(pr) }); break;
    }
    case 'sleep': { const d = day(k), b = scoreParts(k).total; d.sleep = !d.sleep; save(); buzz(); if (sheets.length) refreshSheets(); render(); checkPerfect(k, b); break; }
    case 'water': { const d = day(todayKey()); d.water = (d.water || 0) + 1; save(); buzz(); render(); if (d.water === targets().glasses) toast('💧 Water target hit!'); break; }
    case 'wstep': { const v = $('#wval'); v.textContent = (r1(+v.textContent + +el.dataset.s)).toFixed(1); buzz(5); break; }
    case 'wsave': { logWeight(+$('#wval').textContent); toast(`⚖️ ${$('#wval').textContent} kg logged`); render(); break; }
    case 'preview': previewSheet(el.dataset.s); break;
    case 'dayinfo': daySheet(el.dataset.k); break;
    case 'adapt': S.adj += +el.dataset.v; S.adjAt = todayKey(); save(); toast(`Targets updated: ${targets().kcal} kcal`); render(); break;
    case 'adj': S.adj = +el.dataset.v === 0 ? 0 : S.adj + +el.dataset.v; save(); render(); toast(`Daily target: ${targets().kcal} kcal`); break;
    case 'meas': {
      const m = { d: todayKey() }; let any = false;
      ['arm', 'chest', 'waist', 'thigh'].forEach((x) => { const v = +$('#m-' + x).value; if (v) { m[x] = v; any = true; } });
      if (!any) { toast('Enter at least one measurement'); break; }
      S.meas = S.meas.filter((x) => x.d !== m.d); S.meas.push(m); save(); toast('📏 Measurements saved'); render(); break;
    }
    case 'saveprofile': {
      const p = P();
      ['age', 'height', 'weight', 'goal'].forEach((x) => { const v = +$('#p-' + x).value; if (v) p[x] = v; });
      p.name = $('#p-name').value.trim(); p.sex = $('#p-sex').value;
      const st = $('#p-start').value, en = $('#p-end').value;
      if (st && en && en > st) { p.start = st; p.end = en; }
      save(); toast('Profile saved — targets recalculated'); render(); break;
    }
    case 'sound': S.sound = !S.sound; save(); render(); break;
    case 'export': {
      const blob = new Blob([JSON.stringify(S, null, 1)], { type: 'application/json' });
      const a2 = document.createElement('a'); a2.href = URL.createObjectURL(blob); a2.download = `forge-backup-${todayKey()}.json`; a2.click();
      setTimeout(() => URL.revokeObjectURL(a2.href), 2000); break;
    }
    case 'reset':
      if (confirm('Delete ALL your data and start over? (Make a backup first!)')) { S = defaults(); save(); render(); }
      break;
    case 'onboard': {
      const p = P();
      p.name = $('#o-name').value.trim(); p.sex = $('#o-sex').value;
      ['age', 'height', 'weight', 'goal'].forEach((x) => { const v = +$('#o-' + x).value; if (v) p[x] = v; });
      const en = $('#o-end').value; if (en && en > todayKey()) p.end = en;
      p.start = todayKey();
      S.weights = [{ d: p.start, kg: p.weight }];
      S.onboarded = true; save(); tab = 'today'; render();
      setTimeout(() => celebrate('MISSION ACCEPTED', `${totalDays()} days. ${p.goal} kg. Let's go.`), 300);
      break;
    }
  }
});
document.addEventListener('change', (ev) => {
  const el = ev.target;
  if (el.dataset.act === 'wt') {
    const v = parseFloat(el.value), d = day(el.dataset.k);
    if (v > 0) { d.w[el.dataset.ex] = v; S.last[el.dataset.ex] = { kg: v, d: el.dataset.k }; }
    else delete d.w[el.dataset.ex];
    save();
  }
  if (el.id === 'imp' && el.files[0]) {
    const r = new FileReader();
    r.onload = () => { try { const o = JSON.parse(r.result); if (!o.profile) throw 0; S = Object.assign(defaults(), o); save(); render(); toast('✅ Backup restored'); } catch (e) { toast('That file is not a FORGE backup'); } };
    r.readAsText(el.files[0]);
  }
});
$$('.nav button').forEach((b) => b.addEventListener('click', () => go(b.dataset.tab)));

/* ---------------- splash + boot ---------------- */
function boot() {
  const sp = $('#splash');
  const N = S.onboarded ? Math.max(0, diffDays(todayKey(), P().end)) : 88;
  const num = $('#sp-num');
  const t0 = performance.now(), dur = 1100;
  (function count(t) { const x = Math.min(1, (t - t0) / dur); num.textContent = Math.round(N * (1 - Math.pow(1 - x, 3))); if (x < 1) requestAnimationFrame(count); })(t0);
  $('#sp-sub').textContent = S.onboarded ? `days until ${P().goal} kg` : 'days to transform';
  const done = () => { sp.classList.add('out'); setTimeout(() => sp.remove(), 600); };
  setTimeout(done, 1900); sp.onclick = done;
  render();
}
document.addEventListener('visibilitychange', () => { if (!document.hidden && !sheets.length) render(); if (!document.hidden && T.iv) tickTimer(); });
boot();

if ('serviceWorker' in navigator && location.protocol !== 'file:') {
  window.addEventListener('load', () => navigator.serviceWorker.register('sw.js').catch(() => {}));
}
