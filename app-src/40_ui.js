
/* =====================================================================
   UI KIT — icons, feedback, layers (pages / sheets / overlays), charts
   ===================================================================== */
const IC_PATHS = {
  music:'<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
  prev:'<path d="M18 19 8 12l10-7z"/><path d="M6 5v14"/>',
  next:'<path d="m6 5 10 7-10 7z"/><path d="M18 5v14"/>',
  today:'<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
  train:'<path d="M6.5 6.5v11M17.5 6.5v11M3.5 9v6M20.5 9v6M6.5 12h11"/>',
  fuel:'<path d="M12 3c2.5 3 5 5.6 5 9.5a5 5 0 0 1-10 0c0-1.7.6-3.2 1.6-4.4.3 1.3 1.1 2.3 2.4 2.6C11 8.6 10.8 5.8 12 3z"/>',
  coach:'<path d="M21 12a8.5 8.5 0 0 1-12.6 7.4L3 21l1.6-5.4A8.5 8.5 0 1 1 21 12z"/><path d="M12 7.5l1 2.6 2.6 1-2.6 1-1 2.6-1-2.6-2.6-1 2.6-1z"/>',
  me:'<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 3.6-6.5 8-6.5s8 2.5 8 6.5"/>',
  plus:'<path d="M12 5v14M5 12h14"/>', minus:'<path d="M5 12h14"/>', check:'<path d="M4.5 12.5l5 5L20 7"/>', x:'<path d="M6 6l12 12M18 6L6 18"/>',
  right:'<path d="M9 5l7 7-7 7"/>', left:'<path d="M15 5l-7 7 7 7"/>', down:'<path d="M5 9l7 7 7-7"/>', up:'<path d="M5 15l7-7 7 7"/>',
  play:'<path d="M7 4.5v15l12.5-7.5z" fill="currentColor" stroke="none"/>', pause:'<path d="M8 5v14M16 5v14"/>',
  clock:'<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>', drop:'<path d="M12 3s6 6.4 6 11a6 6 0 0 1-12 0c0-4.6 6-11 6-11z"/>',
  bell:'<path d="M6 8a6 6 0 0 1 12 0c0 7 3 8 3 8H3s3-1 3-8"/><path d="M10 20a2 2 0 0 0 4 0"/>',
  gear:'<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 0 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 0 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 0 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 0 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
  camera:'<path d="M3 8.5A1.5 1.5 0 0 1 4.5 7h2.3l1.7-2.5h7L17.2 7h2.3A1.5 1.5 0 0 1 21 8.5v10a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18.5z"/><circle cx="12" cy="13" r="3.5"/>',
  trash:'<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/>', edit:'<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="M14 6l4 4"/>',
  info:'<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5v.5"/>', search:'<circle cx="11" cy="11" r="6.5"/><path d="M20 20l-4.2-4.2"/>',
  cal:'<rect x="3.5" y="5" width="17" height="15.5" rx="2"/><path d="M3.5 10h17M8 3v4M16 3v4"/>', chart:'<path d="M3 17l6-6 4 4 8-8"/><path d="M15 7h6v6"/>',
  trophy:'<path d="M7 4h10v5a5 5 0 0 1-10 0z"/><path d="M7 6H4v1a3 3 0 0 0 3 3M17 6h3v1a3 3 0 0 1-3 3M12 14v4M8 21h8"/>', fire:'<path d="M12 3c2.5 3 5 5.6 5 9.5a5 5 0 0 1-10 0c0-1.7.6-3.2 1.6-4.4.3 1.3 1.1 2.3 2.4 2.6C11 8.6 10.8 5.8 12 3z"/>',
  moon:'<path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"/>', steps:'<path d="M8 3c1.7 0 2.5 1.8 2.5 4.5S9.6 12 8 12 5.5 10.2 5.5 7.5 6.3 3 8 3zM6 14.5h4v2a2 2 0 0 1-4 0zM16 7c1.7 0 2.5 1.8 2.5 4.5S17.6 16 16 16s-2.5-1.8-2.5-4.5S14.3 7 16 7zM14 18.5h4v.5a2 2 0 0 1-4 0z"/>',
  smile:'<circle cx="12" cy="12" r="9"/><path d="M8.5 14.5a4.5 4.5 0 0 0 7 0M9 9.5v.5M15 9.5v.5"/>', bolt:'<path d="M13 2L4 14h7l-1 8 9-12h-7z"/>',
  download:'<path d="M12 4v11M7 10l5 5 5-5M5 20h14"/>', upload:'<path d="M12 20V9M7 14l5-5 5 5M5 4h14"/>', refresh:'<path d="M20 11a8 8 0 1 0-2.3 5.7M20 5v6h-6"/>',
  yt:'<rect x="2.5" y="5.5" width="19" height="13" rx="4"/><path d="M10 9.5v5l4.5-2.5z" fill="currentColor"/>', image:'<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="9" cy="10" r="2"/><path d="M21 16l-5-5-9 9"/>',
  ext:'<path d="M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/>', star:'<path d="M12 3l2.8 5.8 6.2.9-4.5 4.4 1 6.2L12 17.4 6.5 20.3l1-6.2L3 9.7l6.2-.9z"/>',
  shield:'<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/>', book:'<path d="M4 4.5A1.5 1.5 0 0 1 5.5 3H20v15H5.5A1.5 1.5 0 0 0 4 19.5z"/><path d="M4 19.5A1.5 1.5 0 0 0 5.5 21H20"/>',
  cup:'<path d="M6 8h12l-1.5 12h-9z"/><path d="M8 4h8M12 4v4"/>', list:'<path d="M9 6h11M9 12h11M9 18h11M4 6h.01M4 12h.01M4 18h.01"/>',
  scale:'<rect x="3.5" y="3.5" width="17" height="17" rx="4"/><path d="M8.5 9a5 5 0 0 1 7 0l-2 2.5h-3z"/>', ruler:'<path d="M3 17L17 3l4 4L7 21z"/><path d="M7 13l2 2M10 10l2 2M13 7l2 2"/>',
  skip:'<path d="M5 5l9 7-9 7zM18 5v14"/>', heart:'<path d="M12 20s-8-4.6-8-10.2A4.3 4.3 0 0 1 12 7a4.3 4.3 0 0 1 8 2.8C20 15.4 12 20 12 20z"/>',
  target:'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="5"/><circle cx="12" cy="12" r="1"/>', swap:'<path d="M7 4L3 8l4 4M3 8h14M17 20l4-4-4-4M21 16H7"/>',
  more:'<circle cx="5" cy="12" r="1.3"/><circle cx="12" cy="12" r="1.3"/><circle cx="19" cy="12" r="1.3"/>', lock:'<rect x="5" y="10.5" width="14" height="10" rx="2"/><path d="M8 10.5V7a4 4 0 0 1 8 0v3.5"/>',
  egg:'<path d="M12 3c3.6 0 6.5 5.2 6.5 10a6.5 6.5 0 0 1-13 0C5.5 8.2 8.4 3 12 3z"/>', alert:'<path d="M12 3l10 18H2z"/><path d="M12 10v5M12 18v.01"/>',
  spark:'<path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"/>', mic:'<rect x="9" y="3" width="6" height="11" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v3"/>',
  send:'<path d="M4 12l16-8-6 17-3-7z"/>', db:'<path d="M6.5 6.5v11M17.5 6.5v11M3.5 9v6M20.5 9v6M6.5 12h11"/>', bench:'<path d="M3 11h18M6 11v7M18 11v7M8 7h8v4H8z"/>',
  cable:'<path d="M5 3v18M19 3v18M5 5h14M12 5v9"/><circle cx="12" cy="16" r="2"/>', machine:'<rect x="4" y="3" width="6" height="18" rx="1"/><path d="M7 7h0M7 11h0M7 15h0M10 9h6l3 3v7"/>',
  bar:'<path d="M2 12h20M5 8v8M19 8v8M8 9v6M16 9v6"/>', mat:'<rect x="3" y="9" width="18" height="6" rx="3"/>', rope:'<path d="M12 3v6M12 9c-3 0-4 4-4 8M12 9c3 0 4 4 4 8"/><circle cx="8" cy="19" r="1.5"/><circle cx="16" cy="19" r="1.5"/>',
  pin:'<path d="M12 21s7-6 7-11.5A7 7 0 0 0 5 9.5C5 15 12 21 12 21z"/><circle cx="12" cy="9.5" r="2.5"/>'
};
const ic = (n, cls = '') => `<svg class="${cls}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${IC_PATHS[n] || ''}</svg>`;

/* ---------- Haptics & sound ---------- */
const vib = p => { if (SET.haptics && navigator.vibrate) try { navigator.vibrate(p); } catch (e) {} };
let AC = null;
function audio() { if (!AC) { try { AC = new (window.AudioContext || window.webkitAudioContext)(); } catch (e) {} } if (AC?.state === 'suspended') AC.resume(); return AC; }
function beep(freq = 880, dur = 0.12, when = 0, vol = 0.25) {
  if (!SET.sound) return; const a = audio(); if (!a) return;
  const o = a.createOscillator(), g = a.createGain(); o.type = 'sine'; o.frequency.value = freq;
  const t = a.currentTime + when; g.gain.setValueAtTime(0.0001, t); g.gain.exponentialRampToValueAtTime(vol, t + 0.01); g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
  o.connect(g).connect(a.destination); o.start(t); o.stop(t + dur + 0.02);
}
const chime = () => { beep(880, .14, 0); beep(880, .14, .22); beep(1320, .3, .44); };
document.addEventListener('pointerdown', () => { if (SET.sound) audio(); }, {once:true, capture:true});

/* ---------- Toast ---------- */
function toast(msg, icon = 'check', cls = '') {
  const el = document.createElement('div'); el.className = 'toast ' + cls; el.innerHTML = ic(icon) + `<span>${esc(msg)}</span>`;
  $('#toasts').appendChild(el); requestAnimationFrame(() => requestAnimationFrame(() => el.classList.add('in')));
  setTimeout(() => { el.classList.remove('in'); setTimeout(() => el.remove(), 450); }, 2600);
}

/* ---------- Count-up numbers ---------- */
function countUps(root) {
  $$('[data-count]', root).forEach(el => {
    const to = +el.dataset.count, d = +(el.dataset.dec || 0), from = 0, t0 = performance.now(), dur = 900;
    const step = now => { const p = Math.min(1, (now - t0) / dur), e = 1 - Math.pow(1 - p, 3); el.textContent = fmt(from + (to - from) * e, d); if (p < 1) requestAnimationFrame(step); };
    requestAnimationFrame(step);
  });
}
function animateIn(root) { countUps(root); requestAnimationFrame(() => requestAnimationFrame(() => $$('[data-off]', root).forEach(c => c.style.strokeDashoffset = c.dataset.off))); requestAnimationFrame(() => $$('[data-w]', root).forEach(b => b.style.width = b.dataset.w)); }

/* ---------- Rings ---------- */
function ring({size = 120, stroke = 12, rings = [], gap = 4, center = ''}) {
  let out = `<div class="ring-wrap" style="width:${size}px;height:${size}px"><svg width="${size}" height="${size}" viewBox="0 0 ${size} ${size}" style="transform:rotate(-90deg)">`;
  rings.forEach((r, i) => {
    const rad = size / 2 - stroke / 2 - i * (stroke + gap); if (rad <= 0) return;
    const C = 2 * Math.PI * rad, v = clamp(r.v || 0, 0, 1);
    out += `<circle class="ring-track" cx="${size / 2}" cy="${size / 2}" r="${rad}" stroke-width="${stroke}" style="stroke:${r.c}22"/>`;
    out += `<circle class="ring-prog" cx="${size / 2}" cy="${size / 2}" r="${rad}" stroke-width="${stroke}" stroke="${r.c}" stroke-dasharray="${C}" stroke-dashoffset="${C}" data-off="${C * (1 - v)}"/>`;
  });
  return out + `</svg><div class="ring-c">${center}</div></div>`;
}

/* ---------- Bars ---------- */
const bar = (v, color = 'var(--accent)', cls = '') => `<div class="bar ${cls}"><i style="background:${color}" data-w="${clamp(v * 100, 0, 100)}%"></i></div>`;

/* ---------- Layers: one history entry guards the Android back button ---------- */
const L = {stack:[], armed:false};
function arm() { if (!L.armed) { try { history.pushState({forge:1}, ''); } catch (e) {} L.armed = true; } }
window.addEventListener('popstate', () => {
  L.armed = false;
  const top = L.stack[L.stack.length - 1];
  if (top) {
    if (top.guard) { arm(); top.guard(); return; }
    top.close(true);
    if (L.stack.length) arm();
    else if (APP.tab !== 'today') { arm(); }
    return;
  }
  if (APP.tab !== 'today') { switchTab('today'); }
});
function addLayer(layer) { L.stack.push(layer); arm(); }
function removeLayer(layer) { const i = L.stack.indexOf(layer); if (i >= 0) L.stack.splice(i, 1); }

function openSheet({title = '', html = '', tall = false, onClose, cls = '', noHead = false} = {}) {
  const root = $('#layers');
  const bd = document.createElement('div'); bd.className = 'backdrop';
  const sh = document.createElement('div'); sh.className = 'sheet ' + (tall ? 'tall ' : '') + cls;
  sh.innerHTML = `<div class="grab"></div>${noHead ? '' : `<div class="sh-hd"><h3>${esc(title)}</h3><button class="icon-btn sm press" data-close>${ic('x')}</button></div>`}<div class="sh-body"></div>`;
  const body = $('.sh-body', sh); if (typeof html === 'string') body.innerHTML = html;
  root.append(bd, sh);
  const layer = {type:'sheet', el:sh, body, closed:false,
    close(fromPop) { if (layer.closed) return; layer.closed = true; removeLayer(layer); sh.classList.remove('in'); bd.classList.remove('in'); setTimeout(() => { bd.remove(); sh.remove(); }, 480); onClose && onClose(); },
    set title(t) { const h = $('.sh-hd h3', sh); if (h) h.textContent = t; }};
  bd.addEventListener('click', () => layer.close());
  $('[data-close]', sh)?.addEventListener('click', () => layer.close());
  // drag down to dismiss
  let y0 = null, dy = 0;
  const grabZone = e => e.target.closest('.grab,.sh-hd');
  sh.addEventListener('touchstart', e => { if (grabZone(e) || body.scrollTop <= 0 && e.target.closest('.sh-body') && false) { y0 = e.touches[0].clientY; dy = 0; sh.style.transition = 'none'; } }, {passive:true});
  sh.addEventListener('touchmove', e => { if (y0 == null) return; dy = Math.max(0, e.touches[0].clientY - y0); sh.style.transform = `translateY(${dy}px)`; }, {passive:true});
  sh.addEventListener('touchend', () => { if (y0 == null) return; sh.style.transition = ''; sh.style.transform = ''; if (dy > 90) layer.close(); y0 = null; });
  addLayer(layer);
  requestAnimationFrame(() => requestAnimationFrame(() => { bd.classList.add('in'); sh.classList.add('in'); animateIn(sh); }));
  return layer;
}
function pushPage({title = '', render, right = '', onClose}) {
  const root = $('#layers');
  const prev = [...L.stack].reverse().find(l => l.type === 'page');
  const pg = document.createElement('div'); pg.className = 'page';
  pg.innerHTML = `<div class="page-hd"><button class="icon-btn press" data-back>${ic('left')}</button><div class="pt">${esc(title)}</div><div class="pr" style="min-width:42px;display:flex;justify-content:flex-end">${right}</div></div><div class="page-body"></div>`;
  const body = $('.page-body', pg);
  root.appendChild(pg);
  const layer = {type:'page', el:pg, body, closed:false, render,
    close() { if (layer.closed) return; layer.closed = true; removeLayer(layer); pg.classList.remove('in'); prev?.el.classList.remove('behind'); setTimeout(() => pg.remove(), 500); onClose && onClose(); },
    refresh() { const st = body.scrollTop; render(body, layer); animateIn(body); body.scrollTop = st; },
    set title(t) { $('.pt', pg).textContent = t; }};
  $('[data-back]', pg).addEventListener('click', () => layer.close());
  body.addEventListener('scroll', () => $('.page-hd', pg).classList.toggle('scrolled', body.scrollTop > 4), {passive:true});
  render(body, layer);
  addLayer(layer);
  requestAnimationFrame(() => requestAnimationFrame(() => { pg.classList.add('in'); prev?.el.classList.add('behind'); animateIn(body); }));
  // swipe from the left edge to go back
  let x0 = null, dx = 0;
  pg.addEventListener('touchstart', e => { const x = e.touches[0].clientX - pg.getBoundingClientRect().left; if (x < 24) { x0 = e.touches[0].clientX; dx = 0; pg.style.transition = 'none'; } }, {passive:true});
  pg.addEventListener('touchmove', e => { if (x0 == null) return; dx = Math.max(0, e.touches[0].clientX - x0); pg.style.transform = `translateX(${dx}px)`; }, {passive:true});
  pg.addEventListener('touchend', () => { if (x0 == null) return; pg.style.transition = ''; pg.style.transform = ''; if (dx > 90) layer.close(); x0 = null; });
  return layer;
}
function openOverlay({html = '', guard = null, onClose, cls = ''}) {
  const el = document.createElement('div'); el.className = 'overlay ' + cls; el.innerHTML = html;
  $('#layers').appendChild(el);
  const layer = {type:'overlay', el, guard, closed:false,
    close() { if (layer.closed) return; layer.closed = true; removeLayer(layer); el.classList.remove('in'); setTimeout(() => el.remove(), 400); onClose && onClose(); }};
  addLayer(layer);
  requestAnimationFrame(() => requestAnimationFrame(() => el.classList.add('in')));
  return layer;
}
const topLayer = () => L.stack[L.stack.length - 1];
function closeAllLayers() { [...L.stack].reverse().forEach(l => l.close()); }

/* ---------- Dialogs ---------- */
function confirmSheet({title, text = '', ok = 'Confirm', cancel = 'Cancel', danger = false, extra = ''}) {
  return new Promise(res => {
    let done = false;
    const sh = openSheet({title, html:`<p class="muted" style="font-size:15px;margin-bottom:18px">${text}</p>${extra}<div class="stack s8"><button class="btn block ${danger ? 'danger' : ''}" data-ok>${esc(ok)}</button><button class="btn ghost block" data-cancel>${esc(cancel)}</button></div>`,
      onClose:() => { if (!done) res(false); }});
    $('[data-ok]', sh.el).onclick = () => { done = true; sh.close(); res(true); };
    $('[data-cancel]', sh.el).onclick = () => { done = true; sh.close(); res(false); };
  });
}
function promptSheet({title, label = '', value = '', type = 'text', ok = 'Save', placeholder = '', hint = '', inputmode = ''}) {
  return new Promise(res => {
    let done = false;
    const sh = openSheet({title, html:`<div class="field">${label ? `<label>${esc(label)}</label>` : ''}<input type="${type}" ${inputmode ? `inputmode="${inputmode}"` : ''} step="any" value="${esc(value)}" placeholder="${esc(placeholder)}" data-in>${hint ? `<div class="hint">${hint}</div>` : ''}</div><button class="btn block mt16" data-ok>${esc(ok)}</button>`,
      onClose:() => { if (!done) res(null); }});
    const inp = $('[data-in]', sh.el); setTimeout(() => inp.focus(), 350);
    const go = () => { done = true; const v = inp.value; sh.close(); res(v); };
    $('[data-ok]', sh.el).onclick = go; inp.addEventListener('keydown', e => { if (e.key === 'Enter') go(); });
  });
}

/* ---------- Confetti ---------- */
function confetti(n = 120) {
  const cv = $('#confetti'), ctx = cv.getContext('2d'); const dpr = devicePixelRatio || 1;
  cv.width = innerWidth * dpr; cv.height = innerHeight * dpr; ctx.scale(dpr, dpr);
  const cols = ['#B8A4FF', '#D4C8FF', '#8C7AE6', '#7FD8A6', '#E9E4FF', '#9DB4FF', '#fff'];
  const ps = [...Array(n)].map(() => ({x:innerWidth / 2 + (Math.random() - .5) * 80, y:innerHeight * .38, vx:(Math.random() - .5) * 13, vy:-Math.random() * 13 - 4, s:Math.random() * 7 + 4, r:Math.random() * 6, vr:(Math.random() - .5) * .3, c:cols[n % 7 ? Math.floor(Math.random() * 7) : 0], life:0}));
  const t0 = performance.now();
  const tick = now => {
    ctx.clearRect(0, 0, innerWidth, innerHeight);
    for (const p of ps) { p.vy += .35; p.vx *= .99; p.x += p.vx; p.y += p.vy; p.r += p.vr; ctx.save(); ctx.translate(p.x, p.y); ctx.rotate(p.r); ctx.fillStyle = p.c; ctx.fillRect(-p.s / 2, -p.s / 4, p.s, p.s / 2); ctx.restore(); }
    if (now - t0 < 2600) requestAnimationFrame(tick); else ctx.clearRect(0, 0, innerWidth, innerHeight);
  };
  requestAnimationFrame(tick);
}

/* ---------- Charts (inline SVG, 2px lines, hairline grid, hover/tap crosshair) ---------- */
function niceTicks(min, max, n = 4) {
  const span = max - min || 1; const raw = span / n; const mag = 10 ** Math.floor(Math.log10(raw));
  const step = [1, 2, 2.5, 5, 10].map(m => m * mag).find(s => s >= raw) || raw;
  const lo = Math.floor(min / step) * step, hi = Math.ceil(max / step) * step; const out = [];
  for (let v = lo; v <= hi + step / 2; v += step) out.push(round(v, 4));
  return out;
}
function smoothPath(pts) {
  if (pts.length < 2) return pts.length ? `M${pts[0][0]},${pts[0][1]}` : '';
  let d = `M${pts[0][0]},${pts[0][1]}`;
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[i - 1] || pts[i], p1 = pts[i], p2 = pts[i + 1], p3 = pts[i + 2] || p2;
    const c1 = [p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6], c2 = [p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6];
    d += ` C${c1[0].toFixed(1)},${c1[1].toFixed(1)} ${c2[0].toFixed(1)},${c2[1].toFixed(1)} ${p2[0].toFixed(1)},${p2[1].toFixed(1)}`;
  }
  return d;
}
/* cfg: {dots:[{x,y}], line:[{x,y}], color, band:[y0,y1], proj:[{x,y}], yFmt, tipFmt(pt), H, area} — x = epoch days */
function lineChart(el, cfg) {
  const W = 340, H = cfg.H || 190, ml = 34, mr = 12, mt = 12, mb = 24;
  const all = [...(cfg.dots || []), ...(cfg.line || []), ...(cfg.proj || [])];
  if (!all.length) { el.innerHTML = ''; return; }
  let xs = all.map(p => p.x), ys = all.map(p => p.y);
  if (cfg.band) ys.push(...cfg.band);
  let x0 = Math.min(...xs), x1 = Math.max(...xs); if (x1 - x0 < 6) { x1 = x0 + 6; }
  let y0 = Math.min(...ys), y1 = Math.max(...ys); const padY = (y1 - y0) * 0.12 || 1; y0 -= padY; y1 += padY;
  const ticks = niceTicks(y0, y1, 4); y0 = Math.min(y0, ticks[0]); y1 = Math.max(y1, ticks[ticks.length - 1]);
  const X = x => ml + (x - x0) / (x1 - x0) * (W - ml - mr), Y = y => mt + (1 - (y - y0) / (y1 - y0)) * (H - mt - mb);
  const col = cfg.color || 'var(--accent)';
  let s = `<svg viewBox="0 0 ${W} ${H}" role="img" aria-label="${esc(cfg.label || 'chart')}">`;
  for (const t of ticks) { if (t < y0 - 1e-9 || t > y1 + 1e-9) continue; s += `<line x1="${ml}" x2="${W - mr}" y1="${Y(t)}" y2="${Y(t)}" stroke="var(--grid)" stroke-width="1"/><text class="axis-t" x="${ml - 6}" y="${Y(t) + 3.5}" text-anchor="end">${cfg.yFmt ? cfg.yFmt(t) : fmt(t, 1)}</text>`; }
  if (cfg.band) { const [b0, b1] = cfg.band; s += `<rect x="${ml}" width="${W - ml - mr}" y="${Y(b1)}" height="${Math.max(2, Y(b0) - Y(b1))}" fill="rgba(127,216,166,.13)"/><text class="axis-t" x="${W - mr - 4}" y="${Y(b1) - 4}" text-anchor="end" style="fill:#9BE5BC">${esc(cfg.bandLabel || 'Goal')}</text>`; }
  const nX = Math.min(4, Math.max(2, Math.round((x1 - x0) / 7)));
  for (let i = 0; i <= nX; i++) { const xv = x0 + (x1 - x0) * i / nX; const dt = new Date(xv * 864e5); s += `<text class="axis-t" x="${X(xv)}" y="${H - 6}" text-anchor="${i === 0 ? 'start' : i === nX ? 'end' : 'middle'}">${dt.getDate()} ${MON[dt.getMonth()]}</text>`; }
  if (cfg.proj?.length) s += `<path d="M${cfg.proj.map(p => X(p.x).toFixed(1) + ',' + Y(p.y).toFixed(1)).join(' L')}" fill="none" stroke="${col}" stroke-width="2" stroke-linecap="round" opacity=".45" stroke-dasharray="2 5"/>`;
  if (cfg.line?.length) {
    const pts = cfg.line.map(p => [X(p.x), Y(p.y)]);
    if (cfg.area) s += `<path d="${smoothPath(pts)} L${pts[pts.length - 1][0]},${H - mb} L${pts[0][0]},${H - mb} Z" fill="${col}" opacity=".1"/>`;
    s += `<path d="${smoothPath(pts)}" fill="none" stroke="${col}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>`;
    const lp = pts[pts.length - 1]; s += `<circle cx="${lp[0]}" cy="${lp[1]}" r="5" fill="${col}" stroke="var(--card)" stroke-width="2"/>`;
  }
  for (const p of cfg.dots || []) s += `<circle cx="${X(p.x)}" cy="${Y(p.y)}" r="${cfg.line ? 3 : 4.5}" fill="${col}" opacity="${cfg.line ? .45 : 1}" stroke="var(--card)" stroke-width="${cfg.line ? 0 : 2}"/>`;
  s += `<line class="xh" x1="0" x2="0" y1="${mt}" y2="${H - mb}" stroke="var(--text-3)" stroke-width="1" opacity="0"/><circle class="xd" r="5" fill="${col}" stroke="var(--card)" stroke-width="2" opacity="0"/><rect class="hit" x="${ml}" y="0" width="${W - ml - mr}" height="${H}" fill="transparent"/></svg><div class="tip"></div>`;
  el.classList.add('chart'); el.innerHTML = s;
  const pts = (cfg.line?.length ? cfg.line : cfg.dots) || [];
  const svg = $('svg', el), tip = $('.tip', el), xh = $('.xh', el), xd = $('.xd', el);
  const show = ev => {
    const r = svg.getBoundingClientRect(); const cx = ((ev.touches ? ev.touches[0].clientX : ev.clientX) - r.left) / r.width * W;
    let best = null, bd = 1e9; for (const p of pts) { const d = Math.abs(X(p.x) - cx); if (d < bd) { bd = d; best = p; } }
    if (!best) return; const px = X(best.x), py = Y(best.y);
    xh.setAttribute('x1', px); xh.setAttribute('x2', px); xh.setAttribute('opacity', '.6'); xd.setAttribute('cx', px); xd.setAttribute('cy', py); xd.setAttribute('opacity', '1');
    tip.innerHTML = cfg.tipFmt ? cfg.tipFmt(best) : fmt(best.y, 1); tip.style.left = clamp(px / W * r.width, 50, r.width - 50) + 'px'; tip.classList.add('on');
  };
  const hide = () => { tip.classList.remove('on'); xh.setAttribute('opacity', '0'); xd.setAttribute('opacity', '0'); };
  const hit = $('.hit', el);
  hit.addEventListener('pointermove', show); hit.addEventListener('pointerdown', show); hit.addEventListener('pointerleave', hide);
  hit.addEventListener('touchmove', e => show(e), {passive:true}); hit.addEventListener('touchend', () => setTimeout(hide, 1600));
}
/* bars: [{label, v, sub}], target line, colour */
function barChart(el, {bars, target, color = 'var(--accent)', H = 160, fmtV = v => fmt(v), tipFmt}) {
  const W = 340, ml = 6, mr = 6, mt = 22, mb = 22; const n = bars.length || 1;
  const max = Math.max(target || 0, ...bars.map(b => b.v || 0)) * 1.12 || 1;
  const bw = Math.min(24, (W - ml - mr) / n - 10), slot = (W - ml - mr) / n;
  const Y = v => mt + (1 - v / max) * (H - mt - mb);
  let s = `<svg viewBox="0 0 ${W} ${H}"><line x1="${ml}" x2="${W - mr}" y1="${H - mb}" y2="${H - mb}" stroke="var(--axis)" stroke-width="1"/>`;
  bars.forEach((b, i) => {
    const x = ml + slot * i + slot / 2 - bw / 2, v = b.v || 0, y = Y(v), h = H - mb - y;
    if (h > 0.5) s += `<path d="M${x},${H - mb} V${y + Math.min(4, h)} Q${x},${y} ${x + Math.min(4, h)},${y} H${x + bw - Math.min(4, h)} Q${x + bw},${y} ${x + bw},${y + Math.min(4, h)} V${H - mb} Z" fill="${b.color || color}" opacity="${b.dim ? .35 : 1}"/>`;
    s += `<text class="axis-t" x="${x + bw / 2}" y="${H - 6}" text-anchor="middle" style="${b.bold ? 'fill:var(--text)' : ''}">${esc(b.label)}</text>`;
    if (b.showV && v) s += `<text class="axis-t" x="${x + bw / 2}" y="${y - 5}" text-anchor="middle" style="fill:var(--text-2)">${fmtV(v)}</text>`;
    s += `<rect class="bh" data-i="${i}" x="${ml + slot * i}" y="0" width="${slot}" height="${H}" fill="transparent"/>`;
  });
  if (target) s += `<line x1="${ml}" x2="${W - mr}" y1="${Y(target)}" y2="${Y(target)}" stroke="var(--text-2)" stroke-width="1"/><text class="axis-t" x="${W - mr}" y="${Y(target) - 5}" text-anchor="end">Target ${fmtV(target)}</text>`;
  el.classList.add('chart'); el.innerHTML = s + `</svg><div class="tip"></div>`;
  const tip = $('.tip', el), svg = $('svg', el);
  $$('.bh', el).forEach(r => { const fn = () => { const i = +r.dataset.i, b = bars[i]; const rr = svg.getBoundingClientRect(); tip.innerHTML = tipFmt ? tipFmt(b) : `${esc(b.label)} · <b>${fmtV(b.v || 0)}</b>`; tip.style.left = clamp((ml + slot * i + slot / 2) / W * rr.width, 50, rr.width - 50) + 'px'; tip.classList.add('on'); clearTimeout(el._t); el._t = setTimeout(() => tip.classList.remove('on'), 1800); }; r.addEventListener('pointerdown', fn); r.addEventListener('pointerenter', fn); });
}
const epochDay = k => Math.round(parseKey(k).getTime() / 864e5);

/* ---------- Image helpers ---------- */
function compressImage(file, max = 1080, q = 0.72) {
  return new Promise((res, rej) => {
    const url = URL.createObjectURL(file); const img = new Image();
    img.onload = () => { const s = Math.min(1, max / Math.max(img.width, img.height)); const c = document.createElement('canvas'); c.width = Math.round(img.width * s); c.height = Math.round(img.height * s); c.getContext('2d').drawImage(img, 0, 0, c.width, c.height); URL.revokeObjectURL(url); c.toBlob(b => b ? res(b) : rej(new Error('compress')), 'image/jpeg', q); };
    img.onerror = () => { URL.revokeObjectURL(url); rej(new Error('Could not read image')); };
    img.src = url;
  });
}
function pickFile(accept, capture) {
  return new Promise(res => {
    const inp = document.createElement('input'); inp.type = 'file'; inp.accept = accept; if (capture) inp.setAttribute('capture', capture);
    inp.style.display = 'none'; document.body.appendChild(inp);
    inp.onchange = () => { res(inp.files[0] || null); inp.remove(); };
    inp.click();
  });
}
/* Save a file: Android app → native Downloads; browser → normal download */
async function saveFile(name, blob, mime) {
  if (window.ForgeAndroid?.saveFile) {
    const b64 = (await blobToDataURL(blob)).split(',')[1];
    const ok = window.ForgeAndroid.saveFile(name, mime, b64);
    if (!ok) toast('Could not save the file', 'alert');
    return !!ok;
  }
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = name; document.body.appendChild(a); a.click(); setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 2000);
  return true;
}
const blobToDataURL = b => new Promise(r => { const fr = new FileReader(); fr.onload = () => r(fr.result); fr.readAsDataURL(b); });
const dataURLToBlob = async u => (await fetch(u)).blob();
