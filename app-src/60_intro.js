
/* ---------- Intro: a 10 s royal opener synced to intro.mp3 ----------
   Beat map of the track (seconds): bang 0.06 · hits 1.37, 3.67, 5.97, 8.23 · fades out 9–10. */
const INTRO_HITS = [[0.06, 1], [1.37, .85], [3.67, .5], [5.97, .8], [8.23, .5]];

/* Quotes with live numbers: they read differently every day. Keep the list length fixed (the order is stored by index). */
function timeQuotes() {
  const DAY = 864e5, now = new Date(), y = now.getFullYear();
  const yStart = new Date(y, 0, 1), yEnd = new Date(y + 1, 0, 1);
  const age = 20 + (now - new Date(2026, 11, 5)) / (365.25 * DAY);   // Nikhil was 20 on 5 Dec 2026
  const fmt = n => Math.max(0, Math.round(n)).toLocaleString('en-US');
  const daysLeftYear = Math.ceil((yEnd - now) / DAY), dayOfYear = Math.floor((now - yStart) / DAY) + 1;
  const pctGone = Math.floor((now - yStart) / (yEnd - yStart) * 100);
  const wd = now.toLocaleDateString('en-US', {weekday:'long'}), mon = now.toLocaleDateString('en-US', {month:'long'});
  const daysLeftMonth = Math.ceil((new Date(y, now.getMonth() + 1, 1) - now) / DAY);
  const minsLeft = Math.floor((new Date(y, now.getMonth(), now.getDate() + 1) - now) / 6e4);
  const gym = (D?.sessions || []).filter(s => s.tpl && s.tpl !== 'A' && s.tpl !== 'AU' && s.tpl !== 'AL').length;
  return [
    () => `${daysLeftYear} days left in ${y}. Every one of them is already counting down.`,
    () => `Day ${dayOfYear} of ${y}. It will never come again.`,
    () => `${pctGone}% of ${y} is already gone. What did you build with it?`,
    () => `If you live to 80, you have about ${fmt((80 - age) * 52.18)} weeks left. This is one of them.`,
    () => `You have lived about ${fmt(age * 365.25)} days. How many of them do you actually remember?`,
    () => `Maybe ${fmt((80 - age) * 52.18)} ${wd}s left in your whole life. Don't waste this one.`,
    () => `${daysLeftMonth} day${daysLeftMonth === 1 ? '' : 's'} left in ${mon}. Be stronger before it ends.`,
    () => `${fmt(minsLeft)} minutes left in today. Spend them like money.`,
    () => `About ${fmt(80 - age)} summers left, if you're lucky. Make this one count.`,
    () => `You'll be ${Math.floor(age) + 1} before you know it. Who shows up that day is decided now.`,
    () => gym ? `${gym} gym session${gym === 1 ? '' : 's'} done. The clock never stopped for one of them. Neither do you.`
              : `Zero gym sessions so far. The clock is already running. Start.`,
  ];
}

/* Two launches out of three get a time quote. Each pool is shuffled once and walked through, so nothing repeats until all are used. */
function pickQuote() {
  const tq = timeQuotes();
  const rnd = () => (Math.random() * 2 ** 31) >>> 0;
  let st = D?.quotes;
  if (!st || st.v !== 1) { try { st = JSON.parse(localStorage.getItem('lr.quotes') || 'null'); } catch (e) {} }
  if (!st || st.v !== 1) st = {v:1, n:0, t:{s:rnd(), i:0}, g:{s:rnd(), i:0}};
  const useTime = st.n % 3 !== 2;
  const c = st[useTime ? 't' : 'g'];
  const len = useTime ? QUOTES_TIME.length + tq.length : QUOTES_GEN.length;
  if (c.i >= len) { c.s = rnd(); c.i = 0; }
  const order = shuffledOrder(len, c.s), k = order[c.i++];
  st.n++;
  try { localStorage.setItem('lr.quotes', JSON.stringify(st)); } catch (e) {}
  if (D) { D.quotes = st; save(); }
  if (!useTime) return QUOTES_GEN[k];
  return k < QUOTES_TIME.length ? QUOTES_TIME[k] : tq[k - QUOTES_TIME.length]();
}
function shuffledOrder(n, seed) {
  let a = seed >>> 0;
  const r = () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
  const o = Array.from({length:n}, (_, i) => i);
  for (let i = n - 1; i > 0; i--) { const j = Math.floor(r() * (i + 1)); [o[i], o[j]] = [o[j], o[i]]; }
  return o;
}

const Intro = (() => {
  const NATIVE = !!window.ForgeAndroid?.introPlay;
  const el = document.getElementById('intro');
  let run = null;           // state of the running intro, null when idle
  let sprites = null;

  function sprite(rgb) {
    const c = document.createElement('canvas'); c.width = c.height = 64;
    const x = c.getContext('2d'), g = x.createRadialGradient(32, 32, 0, 32, 32, 32);
    g.addColorStop(0, 'rgba(255,255,255,.85)'); g.addColorStop(.14, `rgba(${rgb},.95)`); g.addColorStop(.45, `rgba(${rgb},.28)`); g.addColorStop(1, `rgba(${rgb},0)`);
    x.fillStyle = g; x.fillRect(0, 0, 64, 64); return c;
  }

  function build(q) {
    el.innerHTML = `<canvas></canvas><div class="fl"></div><div class="rg"></div>
      <div class="stg"><div class="brand"><div class="bt">Last Ride</div><div class="orn"><i></i><b></b><i></i></div></div>
      <div class="q"></div><div class="au"><i></i><span>Last Ride</span><i></i></div></div>
      <div class="hint">Tap to skip</div>`;
    const qe = el.querySelector('.q'), chars = [];
    q.split(' ').forEach((word, wi) => {
      if (wi) qe.appendChild(document.createTextNode(' '));
      const w = document.createElement('span'); w.className = 'w';
      Array.from(word).forEach(ch => { const c = document.createElement('span'); c.className = 'c'; c.textContent = ch; w.appendChild(c); chars.push(c); });
      qe.appendChild(w);
    });
    if (q.length > 72) qe.classList.add('long');
    // Letters arrive two or three at a time.
    const chunks = []; let i = 0, t = 3.67;
    while (i < chars.length) { const n = Math.random() < .5 ? 2 : 3; chunks.push({t, cs:chars.slice(i, i + n)}); i += n; t += 0.045; }
    return {chunks, qe};
  }

  function fx(cls, a) {
    const e = el.querySelector('.' + cls); if (!e) return;
    if (a != null) e.style.setProperty('--a', a);
    e.classList.remove('go'); void e.offsetWidth; e.classList.add('go');
  }
  function shake() { el.classList.remove('shake'); void el.offsetWidth; el.classList.add('shake'); }
  function burst(n, power, cy) {
    const r = run; if (!r) return;
    for (let i = 0; i < n; i++) {
      const a = Math.random() * Math.PI * 2, sp = power * (.25 + Math.random() * .75), life = .7 + Math.random() * 1.1;
      const d = 8 + Math.random() * 34;
      r.parts.push({x:r.W / 2 + Math.cos(a) * d, y:r.H * (cy ?? .5) + Math.sin(a) * d * .8, vx:Math.cos(a) * sp, vy:Math.sin(a) * sp * .8, life, max:life, s:5 + Math.random() * 10, gold:Math.random() < .4});
    }
  }

  function start(q, why) {
    if (!sprites) sprites = {l:sprite('184,164,255'), g:sprite('240,212,154')};
    const {chunks, qe} = build(q);
    const cv = el.querySelector('canvas'), ctx = cv.getContext('2d');
    const dpr = Math.min(1.75, window.devicePixelRatio || 1);
    const W = innerWidth, H = innerHeight;
    cv.width = Math.round(W * dpr); cv.height = Math.round(H * dpr); ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    const embers = Array.from({length:46}, () => ({x:Math.random() * W, y:Math.random() * H, vy:8 + Math.random() * 26, r:3 + Math.random() * 7,
      a:.15 + Math.random() * .45, f:.6 + Math.random() * 1.6, ph:Math.random() * 6.3, gold:Math.random() < .35}));
    run = {q, why, ctx, W, H, chunks, qe, embers, parts:[], ci:0, started:false, t0:0, reqAt:performance.now(), lastPoll:0, last:0,
      blocked:false, audio:null, done:false, at:performance.now(),
      events:[
        [0.06, () => { fx('fl', 1); fx('rg'); shake(); burst(90, 620); }],
        [1.37, () => { el.querySelector('.brand').classList.add('on'); fx('fl', .55); fx('rg'); burst(55, 480); }],
        [1.9, () => el.querySelector('.hint').classList.add('on')],
        [3.05, () => el.querySelector('.brand').classList.add('up')],
        [3.67, () => { fx('fl', .22); burst(26, 300, .52); }],
        [5.97, () => { qe.classList.add('glow'); fx('fl', .32); fx('rg'); burst(46, 420, .52); }],
        [8.23, () => { el.querySelector('.au').classList.add('on'); fx('fl', .2); burst(24, 260, .62); }],
        [9.1, () => finish(false)],
      ]};
    playAudio(run);
    cancelAnimationFrame(start.raf);
    const loop = () => { if (!run || run.done) return; frame(); start.raf = requestAnimationFrame(loop); };
    start.raf = requestAnimationFrame(loop);
  }

  function playAudio(r) {
    if (NATIVE) { try { window.ForgeAndroid.introPlay(); } catch (e) {} return; }
    try {
      const a = new Audio('intro.mp3'); a.preload = 'auto'; r.audio = a;
      const p = a.play();
      if (p && p.then) p.then(() => { if (run !== r) { a.pause(); return; } r.started = true; r.t0 = performance.now() - a.currentTime * 1000; })
        .catch(err => { if (run !== r) return; r.started = true; r.t0 = performance.now(); if (err?.name !== 'NotAllowedError') return; r.blocked = true; const h = el.querySelector('.hint'); if (h) h.textContent = 'Tap for sound'; });
    } catch (e) { r.started = true; r.t0 = performance.now(); }
  }

  /* Timeline clock in seconds, locked to the music's real position. */
  function clock(r) {
    const n = performance.now();
    if (NATIVE && n - r.lastPoll > 180) {
      r.lastPoll = n;
      let p = -1; try { p = +window.ForgeAndroid.introPos(); } catch (e) {}
      if (p > 0) { const est = n - p; r.t0 = r.started ? r.t0 * .6 + est * .4 : est; r.started = true; }
      else if (!r.started && n - r.reqAt > 900) { r.started = true; r.t0 = n; }   // no sound: run on its own
    } else if (!NATIVE && !r.started && n - r.reqAt > 1500) { r.started = true; r.t0 = n; }
    else if (!NATIVE && r.audio && !r.audio.paused && n - r.lastPoll > 250) { r.lastPoll = n; r.t0 = r.t0 * .6 + (n - r.audio.currentTime * 1000) * .4; }
    return r.started ? Math.max(0, (n - r.t0) / 1000) : 0;
  }

  function energy(t) {
    let e = t > 5.7 ? .22 : .1;
    for (const [h, a] of INTRO_HITS) if (t >= h) e += a * Math.exp(-(t - h) / .45);
    return Math.min(1.25, e);
  }

  function frame() {
    const r = run, t = clock(r), dt = Math.min(.05, Math.max(0, t - r.last)); r.last = t;
    while (r.events.length && t >= r.events[0][0]) { const [, fn] = r.events.shift(); fn(); if (!run || run !== r) return; }
    while (r.ci < r.chunks.length && t >= r.chunks[r.ci].t) { r.chunks[r.ci].cs.forEach(c => c.classList.add('on')); r.ci++; }
    const {ctx, W, H} = r, E = energy(t);
    ctx.globalCompositeOperation = 'source-over'; ctx.globalAlpha = 1;
    const g = ctx.createRadialGradient(W / 2, H * .46, 0, W / 2, H * .46, Math.max(W, H) * .8);
    g.addColorStop(0, `rgb(${24 + E * 26 | 0},${20 + E * 18 | 0},${36 + E * 40 | 0})`); g.addColorStop(.5, '#0E0C13'); g.addColorStop(1, '#050407');
    ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
    ctx.globalCompositeOperation = 'lighter';
    // Light beams from above, swinging slowly and flaring on every hit.
    if (t > 0.05) for (let i = 0; i < 3; i++) {
      const ang = Math.PI / 2 + (i - 1) * .34 + Math.sin(t * .4 + i * 2.1) * .2, wd = .06 + .025 * i, len = H * 1.25, ox = W / 2, oy = -H * .1;
      const al = (.035 + .11 * E) * (i === 1 ? 1 : .7) * Math.min(1, t * 2);
      const lg = ctx.createLinearGradient(ox, oy, ox + Math.cos(ang) * len, oy + Math.sin(ang) * len);
      lg.addColorStop(0, `rgba(212,200,255,${al})`); lg.addColorStop(.7, `rgba(184,164,255,${al * .3})`); lg.addColorStop(1, 'rgba(184,164,255,0)');
      ctx.fillStyle = lg; ctx.beginPath(); ctx.moveTo(ox, oy);
      ctx.lineTo(ox + Math.cos(ang - wd) * len, oy + Math.sin(ang - wd) * len); ctx.lineTo(ox + Math.cos(ang + wd) * len, oy + Math.sin(ang + wd) * len); ctx.fill();
    }
    // The horizon line drawn by the first bang, handing over to the brand.
    if (t > 0.06 && t < 2.2) {
      const k = Math.min(1, (t - .06) / .9), w = W * (1 - Math.pow(1 - k, 3)) * .9, al = t < 1.37 ? .9 : Math.max(0, .9 - (t - 1.37) * 1.1);
      const hg = ctx.createLinearGradient(W / 2 - w / 2, 0, W / 2 + w / 2, 0);
      hg.addColorStop(0, 'rgba(240,212,154,0)'); hg.addColorStop(.5, `rgba(255,240,210,${al})`); hg.addColorStop(1, 'rgba(240,212,154,0)');
      ctx.fillStyle = hg; ctx.fillRect(W / 2 - w / 2, H / 2 - .75, w, 1.5);
      ctx.globalAlpha = al * .25; ctx.fillRect(W / 2 - w / 2, H / 2 - 14, w, 28); ctx.globalAlpha = 1;
    }
    // Embers rising.
    for (const p of r.embers) {
      p.y -= p.vy * dt * (1 + E * 1.8); p.x += Math.sin(t * p.f + p.ph) * .25;
      if (p.y < -12) { p.y = H + 12; p.x = Math.random() * W; }
      ctx.globalAlpha = Math.min(1, p.a * (.55 + .45 * Math.sin(t * p.f * 2 + p.ph)) * (.5 + .7 * E) * Math.min(1, t * 1.5));
      const s = p.r * (1 + E * .35); ctx.drawImage(p.gold ? sprites.g : sprites.l, p.x - s, p.y - s, s * 2, s * 2);
    }
    // Sparks from the hits.
    for (let i = r.parts.length - 1; i >= 0; i--) {
      const p = r.parts[i]; p.life -= dt; if (p.life <= 0) { r.parts.splice(i, 1); continue; }
      const drag = Math.pow(.08, dt); p.vx *= drag; p.vy = p.vy * drag + 30 * dt; p.x += p.vx * dt; p.y += p.vy * dt;
      ctx.globalAlpha = Math.min(1, p.life / p.max * 1.5); const s = p.s * (.5 + p.life / p.max * .5);
      ctx.drawImage(p.gold ? sprites.g : sprites.l, p.x - s, p.y - s, s * 2, s * 2);
    }
    ctx.globalAlpha = 1;
  }

  function finish(fast) {
    const r = run; if (!r || r.done) return;
    r.done = true; run = null;
    cancelAnimationFrame(start.raf);
    if (fast) {
      el.style.transition = 'opacity .38s ease';
      if (NATIVE) { try { window.ForgeAndroid.introStop(420); } catch (e) {} }
      else if (r.audio) fadeAudio(r.audio, 420);
    }
    el.classList.add('out');
    document.body.classList.remove('intro-on'); document.body.classList.add('intro-in');
    setTimeout(() => { if (run) return; el.style.display = 'none'; el.innerHTML = ''; el.style.transition = ''; el.classList.remove('out', 'shake'); document.body.classList.remove('intro-in'); }, fast ? 450 : 950);
  }
  function fadeAudio(a, ms) {
    const v0 = a.volume, t0 = performance.now();
    const step = () => { const k = (performance.now() - t0) / ms; if (k >= 1) { a.pause(); return; } a.volume = Math.max(0, v0 * (1 - k)); requestAnimationFrame(step); };
    step();
  }

  el.addEventListener('click', () => {
    const r = run; if (!r || performance.now() - r.at < 250) return;
    if (r.blocked) { r.done = true; run = null; start(r.q, r.why); return; }   // browser blocked autoplay: this tap starts it with sound
    finish(true);
  });

  function show(why) {
    if (run) return;
    try {
      el.style.display = ''; el.classList.remove('out');
      document.body.classList.add('intro-on'); document.body.classList.remove('intro-in');
      start(pickQuote(), why);
      clearTimeout(show.safety);
      show.safety = setTimeout(() => { if (run) finish(true); }, 13000);
    } catch (err) {
      run = null; el.style.display = 'none'; el.innerHTML = ''; document.body.classList.remove('intro-on');
    }
  }
  return {show, finish:() => finish(true), get running() { return !!run; }};
})();

/* Fresh open: always. Coming back after more than 10 minutes away: again (not in the middle of a workout). */
window.lrIntro = why => { if (why === 'resume' && LIVE) return; Intro.show(why); };
(() => {
  let hiddenAt = 0;
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { hiddenAt = Date.now(); if (Intro.running) Intro.finish(); return; }
    if (!window.ForgeAndroid && hiddenAt && Date.now() - hiddenAt > 10 * 60 * 1000) lrIntro('resume');
  });
})();
lrIntro('open');
