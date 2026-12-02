// Voice capture with three engines:
//  1. "native"  – Android SpeechRecognizer via our VoiceInput plugin (continuous, en-IN, no beeps between pauses)
//  2. "web"     – browser Web Speech API (Chrome) when running as a web app
//  3. "audio"   – raw recording sent to Gemini, which hears the accent itself (best accuracy)
import { Capacitor, registerPlugin } from "@capacitor/core";

const VoiceInput = registerPlugin("VoiceInput");
const isNative = () => Capacitor.isNativePlatform();

export function sttAvailable() {
  if (isNative()) return true;
  return !!(window.SpeechRecognition || window.webkitSpeechRecognition);
}

export function recordAvailable() {
  return !!(navigator.mediaDevices?.getUserMedia && window.MediaRecorder);
}

/**
 * Start speech-to-text. Callbacks: onPartial(fullTextSoFar), onLevel(0..1), onError(msg), onEnd(finalText)
 * Returns { stop(): Promise<string>, cancel() }
 */
export async function startSTT({ lang = "en-IN", hints = [], onPartial, onLevel, onError }) {
  if (isNative()) return startNative({ lang, hints, onPartial, onLevel, onError });
  return startWeb({ lang, onPartial, onLevel, onError });
}

async function startNative({ lang, hints, onPartial, onLevel, onError }) {
  const perm = await VoiceInput.requestPermission().catch(() => ({ granted: false }));
  if (!perm.granted) throw new Error("Microphone permission is needed for voice entry");
  const avail = await VoiceInput.available().catch(() => ({ available: false }));
  if (!avail.available) throw new Error("Speech recognition isn't available. Install/enable the Google app's voice typing.");
  let committed = "";
  let live = "";
  const handles = [];
  handles.push(await VoiceInput.addListener("partial", (e) => { live = e.text || ""; onPartial?.(join(committed, live)); }));
  handles.push(await VoiceInput.addListener("final", (e) => { committed = join(committed, e.text || ""); live = ""; onPartial?.(committed); }));
  handles.push(await VoiceInput.addListener("level", (e) => onLevel?.(e.level)));
  handles.push(await VoiceInput.addListener("error", (e) => onError?.(e.message)));
  await VoiceInput.start({ lang, hints });
  const cleanup = () => handles.forEach((h) => h.remove());
  return {
    async stop() {
      const r = await VoiceInput.stop().catch(() => ({}));
      cleanup();
      return join(committed, r?.text && !committed.endsWith(r.text) ? r.text : live).trim();
    },
    cancel() {
      VoiceInput.cancel().catch(() => {});
      cleanup();
    },
  };
}

function startWeb({ lang, onPartial, onLevel, onError }) {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) throw new Error("Voice typing isn't supported in this browser. Use Chrome, or type instead.");
  let committed = "";
  let live = "";
  let active = true;
  let rec;
  let fakeLevel;
  const boot = () => {
    rec = new SR();
    rec.lang = lang;
    rec.continuous = true;
    rec.interimResults = true;
    rec.maxAlternatives = 1;
    rec.onresult = (ev) => {
      live = "";
      for (let i = ev.resultIndex; i < ev.results.length; i++) {
        const r = ev.results[i];
        if (r.isFinal) committed = join(committed, r[0].transcript);
        else live = join(live, r[0].transcript);
      }
      onPartial?.(join(committed, live));
      onLevel?.(0.6 + Math.random() * 0.4);
    };
    rec.onerror = (e) => {
      if (e.error === "no-speech" || e.error === "aborted") return;
      if (e.error === "not-allowed") { active = false; onError?.("Microphone permission denied"); return; }
      onError?.(e.error);
    };
    rec.onend = () => {
      if (active) { committed = join(committed, live); live = ""; try { boot(); } catch {} }
    };
    rec.start();
  };
  boot();
  fakeLevel = setInterval(() => onLevel?.(0.15 + Math.random() * 0.2), 180);
  return {
    async stop() {
      active = false;
      clearInterval(fakeLevel);
      await new Promise((res) => { rec.onend = res; try { rec.stop(); } catch { res(); } setTimeout(res, 900); });
      return join(committed, live).trim();
    },
    cancel() {
      active = false;
      clearInterval(fakeLevel);
      try { rec.abort(); } catch {}
    },
  };
}

/** Record raw audio for the AI to hear. Returns { stop(): Promise<{base64, mimeType}>, cancel() } */
export async function startRecording({ onLevel }) {
  const stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
  const types = ["audio/webm;codecs=opus", "audio/webm", "audio/mp4", "audio/ogg;codecs=opus"];
  const mimeType = types.find((t) => window.MediaRecorder.isTypeSupported?.(t)) || "";
  const rec = new MediaRecorder(stream, mimeType ? { mimeType, audioBitsPerSecond: 32000 } : undefined);
  const chunks = [];
  rec.ondataavailable = (e) => e.data.size && chunks.push(e.data);
  rec.start(1000);
  let raf;
  let ctx;
  try {
    ctx = new (window.AudioContext || window.webkitAudioContext)();
    const src = ctx.createMediaStreamSource(stream);
    const an = ctx.createAnalyser();
    an.fftSize = 512;
    src.connect(an);
    const buf = new Uint8Array(an.fftSize);
    const tick = () => {
      an.getByteTimeDomainData(buf);
      let sum = 0;
      for (const v of buf) sum += (v - 128) * (v - 128);
      onLevel?.(Math.min(1, Math.sqrt(sum / buf.length) / 40));
      raf = requestAnimationFrame(tick);
    };
    tick();
  } catch {}
  const end = () => {
    cancelAnimationFrame(raf);
    stream.getTracks().forEach((t) => t.stop());
    ctx?.close?.();
  };
  return {
    stop: () =>
      new Promise((resolve) => {
        rec.onstop = async () => {
          end();
          const blob = new Blob(chunks, { type: (rec.mimeType || mimeType || "audio/webm").split(";")[0] });
          const base64 = await blobToBase64(blob);
          resolve({ base64, mimeType: blob.type || "audio/webm", size: blob.size });
        };
        rec.stop();
      }),
    cancel() {
      try { rec.stop(); } catch {}
      end();
    },
  };
}

function blobToBase64(blob) {
  return new Promise((res, rej) => {
    const r = new FileReader();
    r.onload = () => res(String(r.result).split(",")[1] || "");
    r.onerror = rej;
    r.readAsDataURL(blob);
  });
}

function join(a, b) {
  a = (a || "").trim();
  b = (b || "").trim();
  if (!a) return b;
  if (!b) return a;
  return a + (/[.,!?]$/.test(a) ? " " : ". ") + b;
}
