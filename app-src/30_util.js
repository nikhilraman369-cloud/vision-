
/* =====================================================================
   CORE — utilities, storage (IndexedDB), state, calculations
   ===================================================================== */
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const round = (v, d = 0) => { const p = 10 ** d; return Math.round(v * p) / p; };
const uid = (p = 'x') => p + Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const sum = a => a.reduce((x, y) => x + (+y || 0), 0);
const avg = a => a.length ? sum(a) / a.length : null;
const fmt = (n, d = 0) => n == null || isNaN(n) ? '–' : Number(round(n, d)).toLocaleString('en-IN', {maximumFractionDigits: d, minimumFractionDigits: 0});
const plural = (n, w) => `${n} ${w}${n === 1 ? '' : 's'}`;
const deepClone = o => JSON.parse(JSON.stringify(o));

/* ---------- Dates (local time, keys = YYYY-MM-DD) ---------- */
const pad2 = n => String(n).padStart(2, '0');
const ymd = d => `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
const parseKey = k => { const [y, m, d] = k.split('-').map(Number); return new Date(y, m - 1, d, 12); };
const todayKey = () => ymd(new Date());
const addDays = (k, n) => { const d = parseKey(k); d.setDate(d.getDate() + n); return ymd(d); };
const dow = k => parseKey(k).getDay();
const weekStart = k => addDays(k, -((dow(k) + 6) % 7)); // Monday
const daysBetween = (a, b) => Math.round((parseKey(b) - parseKey(a)) / 864e5);
const DAYN = ['Sun','Mon','Tue','Wed','Thu','Fri','Sat'];
const DAYL = ['Sunday','Monday','Tuesday','Wednesday','Thursday','Friday','Saturday'];
const MON = ['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
const fmtDate = (k, long) => { const d = parseKey(k); return long ? `${DAYL[d.getDay()]}, ${d.getDate()} ${MON[d.getMonth()]}` : `${d.getDate()} ${MON[d.getMonth()]}`; };
const fmtDur = s => { s = Math.max(0, Math.round(s)); const h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), x = s % 60; return h ? `${h}:${pad2(m)}:${pad2(x)}` : `${m}:${pad2(x)}`; };
const hhmm = () => { const d = new Date(); return pad2(d.getHours()) + ':' + pad2(d.getMinutes()); };
const hourNow = () => new Date().getHours() + new Date().getMinutes() / 60;

