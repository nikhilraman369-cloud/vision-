// Speech to text with two engines:
//  - native: Android's recogniser through our VoiceInput plugin (keeps listening through pauses)
//  - web:    the browser's Web Speech API, for running Kharcha in Chrome
import { Capacitor, registerPlugin } from "@capacitor/core";

const VoiceInput = registerPlugin("VoiceInput");
const isNative = () => Capacitor.isNativePlatform();

export function sttAvailable() {
  if (isNative()) return true;
  return !!(window.SpeechRecognition || window.webkitSpeechRecognition);
}

/**
 * Start listening.
 *  onText(all)   everything heard so far
 *  pick(guesses) chooses the best of several guesses for a finished phrase
 * Returns { stop(): Promise<string>, cancel() }
 */
export async function startSTT(opts) {
  return isNative() ? startNative(opts) : startWeb(opts);
}

async function startNative({ lang = "en-IN", hints = [], onText, onLevel, onError, pick }) {
  const perm = await VoiceInput.requestPermission().catch(() => ({ granted: false }));
  if (!perm.granted) throw new Error("Kharcha needs the microphone. Allow it in your phone's app settings.");
  const avail = await VoiceInput.available().catch(() => ({ available: false }));
  if (!avail.available) throw new Error("No speech service on this phone. Turn on Google voice typing, or type instead.");
  let committed = "", live = "";
  const handles = await Promise.all([
    VoiceInput.addListener("partial", (e) => { live = e.text || ""; onText?.(join(committed, live)); }),
    VoiceInput.addListener("final", (e) => {
      const heard = (pick && e.guesses?.length > 1 && pick(e.guesses)) || e.text || "";
      committed = join(committed, heard);
      live = "";
      onText?.(committed);
    }),
    VoiceInput.addListener("level", (e) => onLevel?.(e.level)),
    VoiceInput.addListener("error", (e) => onError?.(e.message)),
  ]);
  const cleanup = () => handles.forEach((h) => h.remove());
  try {
    await VoiceInput.start({ lang, hints });
  } catch (e) {
    cleanup();
    throw e;
  }
  return {
    async stop() {
      const r = await VoiceInput.stop().catch(() => ({}));
      cleanup();
      return (r.delivered ? committed : join(committed, r.text || live)).trim();
    },
    cancel() {
      VoiceInput.cancel().catch(() => {});
      cleanup();
    },
  };
}

function startWeb({ lang = "en-IN", onText, onLevel, onError, pick }) {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) throw new Error("Voice isn't supported in this browser. Use Chrome, or type instead.");
  let committed = "", live = "", active = true, rec;
  const boot = () => {
    rec = new SR();
    rec.lang = lang;
    rec.continuous = true;
    rec.interimResults = true;
    rec.maxAlternatives = 5;
    rec.onresult = (ev) => {
      live = "";
      for (let i = ev.resultIndex; i < ev.results.length; i++) {
        const r = ev.results[i];
        if (r.isFinal) {
          const guesses = Array.from(r).map((a) => a.transcript);
          committed = join(committed, (pick && guesses.length > 1 && pick(guesses)) || guesses[0]);
        } else live = join(live, r[0].transcript);
      }
      onText?.(join(committed, live));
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
  const idle = setInterval(() => onLevel?.(0.15 + Math.random() * 0.2), 180);
  return {
    async stop() {
      active = false;
      clearInterval(idle);
      await new Promise((res) => { rec.onend = res; try { rec.stop(); } catch { res(); } setTimeout(res, 900); });
      return join(committed, live).trim();
    },
    cancel() {
      active = false;
      clearInterval(idle);
      try { rec.abort(); } catch {}
    },
  };
}

function join(a, b) {
  a = (a || "").trim();
  b = (b || "").trim();
  if (!a) return b;
  if (!b) return a;
  return a + (/[.,!?]$/.test(a) ? " " : ". ") + b;
}
