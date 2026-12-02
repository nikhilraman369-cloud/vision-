// AI understanding layer. Optional: works with a Claude or Gemini API key.
// Claude reads the transcript; Gemini can also listen to the raw audio (best for accents).
import { getState, update, roommates, totals, CATEGORIES, INCOME_CATEGORIES, todayStr, personById } from "./store.js";

const EXPENSE_IDS = CATEGORIES.map((c) => c.id);
const INCOME_IDS = INCOME_CATEGORIES.map((c) => c.id);

function contextBlock() {
  const s = getState();
  const t = totals();
  const people = s.people.map((p) => {
    const bal = t.people[p.id] || 0;
    const rel = bal > 0 ? `owes me ₹${Math.round(bal)}` : bal < 0 ? `I owe ₹${Math.round(-bal)}` : "settled";
    return `- ${p.name}${p.roommate ? " (roommate)" : ""}: ${rel}`;
  });
  const today = todayStr();
  const weekday = new Date(today + "T12:00:00").toLocaleDateString("en-IN", { weekday: "long" });
  return [
    `Today is ${weekday}, ${today}. Currency: Indian Rupees.`,
    `Default payment mode when not said: ${s.settings.defaultMode}.`,
    `Roommates (${roommates().length}): ${roommates().map((p) => p.name).join(", ") || "none set"}.`,
    `Known people:\n${people.join("\n") || "- none yet"}`,
  ].join("\n");
}

const RULES = `You turn an Indian user's quick spoken money log into structured entries for their expense tracker.
The text often comes from speech-to-text on Indian-accented English, so expect mis-hearings. Recover the intended meaning:
- Fix sound-alike errors: "to fifty"/"two fifty" = 250, "for hundred" = 400, "sweety"/"sweaty" = Swiggy, "Zometo" = Zomato, "G pay"/"cheap ay" = GPay, "petrol" heard as "patrol", "auto" as "otto", names spelled oddly should map to the closest known person.
- Indian number words: "one fifty" = 150, "fifteen hundred" = 1500, "2.5k" = 2500, "1 lakh" = 100000, "1.2 lakh" = 120000.
- One recording can hold many entries. Create one entry per distinct money event. Ignore filler, repeats and self-corrections (if the user says "no wait, 300 not 200", keep 300 only).
Entry types:
- expense: money I spent. Someone else paid for me -> expense with paid_by = their name.
- income: money I earned (salary, freelance, client payment, business, gift, refund, cashback).
- lent: I gave/lent money to a person (they now owe me). "X owes me N" is also lent.
- borrowed: I took money from a person (I now owe them).
- got_back: a person returned money they owed me. If a person who owes me "gave/sent" me money, it's got_back.
- paid_back: I returned money I owed to a person. If I "paid/sent" money to a person I owe, it's paid_back.
- transfer: moving between cash and online (ATM withdrawal: mode=online, to_mode=cash; depositing cash: mode=cash, to_mode=online).
- set_balance: the user states what their current balance is ("I have 2000 cash", "bank balance is 15k"). amount = the stated balance.
Splitting: "split/shared/divided with roommates/everyone/all" -> split_with = ["ROOMMATES"]. Named people -> split_with = their names. split_include_me = false only if the user says the expense wasn't for them. If "each", amount = per-person amount x number of people (including the user).
mode: "cash" for cash/in hand; "online" for UPI, GPay, PhonePe, Paytm, card, bank, net banking. Use the default if not said.
category: expenses use one of ${EXPENSE_IDS.join(", ")} (bills = rent, electricity, wifi, recharge, maid, gas; transport = auto, cab, metro, petrol, train). Incomes use one of ${INCOME_IDS.join(", ")}. Other types use "other".
date: YYYY-MM-DD. Resolve "yesterday", weekdays (most recent past one) and dates relative to today. A date mentioned once applies to the following entries until another date is said. Never return a future date.
note: 1-5 words describing what it was for, Title-case first letter, no amounts, no payment mode (e.g. "Chai and samosa", "Electricity bill", "Movie tickets"). Empty if nothing meaningful.
person: the person's name for lent/borrowed/got_back/paid_back, else "". Use a known person's exact name when it plausibly matches.
If the text contains no money events, return an empty list.`;

const ENTRY_SCHEMA = {
  type: "object",
  properties: {
    type: { type: "string", enum: ["expense", "income", "lent", "borrowed", "got_back", "paid_back", "transfer", "set_balance"] },
    amount: { type: "number" },
    mode: { type: "string", enum: ["cash", "online"] },
    to_mode: { type: "string", enum: ["cash", "online", ""] },
    category: { type: "string", enum: [...EXPENSE_IDS, ...INCOME_IDS] },
    note: { type: "string" },
    person: { type: "string" },
    paid_by: { type: "string" },
    split_with: { type: "array", items: { type: "string" } },
    split_include_me: { type: "boolean" },
    date: { type: "string" },
  },
  required: ["type", "amount", "mode", "to_mode", "category", "note", "person", "paid_by", "split_with", "split_include_me", "date"],
  additionalProperties: false,
};

const OUTPUT_SCHEMA = {
  type: "object",
  properties: {
    transcript: { type: "string" },
    entries: { type: "array", items: ENTRY_SCHEMA },
  },
  required: ["transcript", "entries"],
  additionalProperties: false,
};

function toDraft(e) {
  const sw = Array.isArray(e.split_with) ? e.split_with.filter(Boolean) : [];
  return {
    type: e.type,
    amount: Number(e.amount) || 0,
    mode: e.mode,
    toMode: e.to_mode || undefined,
    category: e.category,
    note: e.note || "",
    person: e.person || null,
    paidBy: e.paid_by && !/^(me|i|myself|user)$/i.test(e.paid_by) ? e.paid_by : null,
    split: sw.length ? { with: sw.some((x) => /^roommates$/i.test(x)) ? "roommates" : sw, includeMe: e.split_include_me !== false } : null,
    date: e.date,
  };
}

export function aiReady() {
  const ai = getState().settings.ai;
  if (ai.provider === "claude") return !!ai.claudeKey;
  if (ai.provider === "gemini") return !!ai.geminiKey;
  return false;
}

export function canAiListen() {
  const ai = getState().settings.ai;
  return ai.provider === "gemini" && !!ai.geminiKey && ai.audioMode !== false;
}

// ---------------- Claude ----------------
async function claudeParse(transcript) {
  const ai = getState().settings.ai;
  const { default: Anthropic } = await import("@anthropic-ai/sdk");
  const client = new Anthropic({ apiKey: ai.claudeKey, dangerouslyAllowBrowser: true, maxRetries: 1, timeout: 60_000 });
  const params = {
    model: ai.claudeModel || "claude-opus-5-5",
    max_tokens: 8000,
    system: RULES,
    output_config: { effort: "low", format: { type: "json_schema", schema: OUTPUT_SCHEMA } },
    messages: [{ role: "user", content: `${contextBlock()}\n\nSpeech-to-text transcript:\n"""${transcript}"""\n\nReturn the cleaned transcript and the entries.` }],
  };
  let res;
  if (/^claude-(opus-5-5|sonnet-5-5|fable)/.test(params.model)) {
    // server-side fallback keeps parsing working if the main model declines
    res = await client.beta.messages.create({ ...params, betas: ["server-side-fallback-2026-07-01"], fallbacks: "default" });
  } else {
    res = await client.messages.create(params);
  }
  if (res.stop_reason === "refusal") throw new Error("Claude declined this request");
  const text = res.content.filter((b) => b.type === "text").map((b) => b.text).join("");
  const json = JSON.parse(text);
  return { transcript: json.transcript || transcript, entries: (json.entries || []).map(toDraft) };
}

// ---------------- Gemini ----------------
const GEMINI_FALLBACKS = ["gemini-flash-latest", "gemini-3.6-flash", "gemini-3.5-flash", "gemini-3-flash", "gemini-flash-lite-latest", "gemini-3-flash-preview", "gemini-2.5-flash"];

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function geminiRequest(model, parts, withSchema) {
  const ai = getState().settings.ai;
  const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": ai.geminiKey },
    body: JSON.stringify({
      systemInstruction: { parts: [{ text: withSchema ? RULES : RULES + "\nReply with JSON only, matching: " + JSON.stringify(OUTPUT_SCHEMA) }] },
      contents: [{ role: "user", parts }],
      generationConfig: withSchema
        ? { responseMimeType: "application/json", responseJsonSchema: OUTPUT_SCHEMA, temperature: 0.1 }
        : { responseMimeType: "application/json", temperature: 0.1 },
    }),
  });
  const body = await res.json().catch(() => ({}));
  return { ok: res.ok, status: res.status, body, msg: body?.error?.message || `Gemini error ${res.status}` };
}

const isBusy = (r) => r.status === 503 || r.status === 500 || r.status === 504 || /high demand|overloaded|UNAVAILABLE|try again later|temporar/i.test(r.msg);
const isQuota = (r) => r.status === 429 || /RESOURCE_EXHAUSTED|quota/i.test(r.msg);
const isAuth = (r) => r.status === 401 || r.status === 403 || /API key not valid|PERMISSION_DENIED|API_KEY_INVALID/i.test(r.msg);

/**
 * Calls Gemini, riding out the usual hiccups: a busy model is retried once,
 * then the next model in the list is tried (each model has its own capacity
 * and free-tier quota). Only a bad key stops the chain immediately.
 */
async function geminiCall(parts, onStatus) {
  const ai = getState().settings.ai;
  const seen = new Set();
  const order = [ai.geminiModel, ...GEMINI_FALLBACKS].filter((m) => m && !seen.has(m) && seen.add(m));
  let lastErr = null;
  let chosenMissing = false;
  for (const model of order) {
    for (let attempt = 0; attempt < 2; attempt++) {
      let r = await geminiRequest(model, parts, true);
      if (!r.ok && r.status === 400 && !isAuth(r) && /schema|Unknown name|Invalid JSON payload/i.test(r.msg)) r = await geminiRequest(model, parts, false);
      if (r.ok) {
        // the saved model doesn't exist (renamed/retired): remember the one that works
        if (chosenMissing) update((st) => { st.settings.ai.geminiModel = model; });
        return parseGemini(r.body);
      }
      if (isAuth(r)) throw new Error("API key not valid");
      lastErr = new Error(r.msg);
      lastErr.busy = isBusy(r);
      lastErr.quota = isQuota(r);
      if (r.status === 404) { if (model === ai.geminiModel) chosenMissing = true; break; }
      if (isBusy(r) && attempt === 0) { onStatus?.(`${model} is busy, retrying…`); await sleep(1500); continue; }
      if (isBusy(r) || isQuota(r)) { onStatus?.("Trying another Gemini model…"); break; }
      throw lastErr;
    }
  }
  throw lastErr || new Error("No Gemini model available");
}

function parseGemini(body) {
  const text = body?.candidates?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "{}";
  const json = JSON.parse(text.replace(/^```json\s*|```$/g, ""));
  return { transcript: json.transcript || "", entries: (json.entries || []).map(toDraft) };
}

async function geminiParseText(transcript) {
  const r = await geminiCall([{ text: `${contextBlock()}\n\nSpeech-to-text transcript:\n"""${transcript}"""\n\nReturn the cleaned transcript and the entries.` }]);
  return { ...r, transcript: r.transcript || transcript };
}

export async function geminiParseAudio(base64, mimeType, onStatus) {
  return geminiCall([
    { text: `${contextBlock()}\n\nThe audio is the user speaking their money log in English (Indian accent, may mix a few Hindi words). Transcribe it accurately, then return the entries.` },
    { inline_data: { mime_type: mimeType, data: base64 } },
  ], onStatus);
}

export async function aiParseText(transcript) {
  const ai = getState().settings.ai;
  if (ai.provider === "claude") return claudeParse(transcript);
  if (ai.provider === "gemini") return geminiParseText(transcript);
  throw new Error("No AI provider set");
}

export async function testAi() {
  const r = await aiParseText("spent two fifty on lunch via gpay and 40 rupees chai cash");
  return r.entries.length;
}

export function friendlyAiError(e) {
  const m = String(e?.message || e);
  if (/401|invalid.*key|authentication|API key not valid|PERMISSION_DENIED/i.test(m)) return "API key looks invalid";
  if (e?.busy || /high demand|overloaded|UNAVAILABLE/i.test(m)) return "Gemini is overloaded right now";
  if (e?.quota || /429|rate|quota|RESOURCE_EXHAUSTED/i.test(m)) return "Gemini free quota used up for now";
  if (/fetch|network|Failed to fetch|Connection/i.test(m)) return "No internet — used offline parser";
  return m.slice(0, 90);
}

export { personById };
