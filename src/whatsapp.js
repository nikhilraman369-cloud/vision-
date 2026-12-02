// WhatsApp statements: an itemised, reasoned message per person, opened in one tap.
import { Capacitor } from "@capacitor/core";
import { AppLauncher } from "@capacitor/app-launcher";
import { getState, totals, statement, money } from "./store.js";

const shortDate = (d) => new Date(d + "T12:00:00").toLocaleDateString("en-IN", { day: "numeric", month: "short" });

export function buildMessage(person) {
  const s = getState();
  const bal = totals().people[person.id] || 0;
  const first = person.name.split(" ")[0];
  if (Math.abs(bal) < 0.5) return `Hi ${first} 👋 We're all settled up — nothing pending. 🙌`;
  const lines = statement(person.id, { openOnly: true }).slice(-15);
  const rows = lines.map((l) => `• ${shortDate(l.date)} — ${l.reason}: ${l.delta > 0 ? "" : "−"}${money(Math.abs(l.delta))}`).join("\n");
  if (bal > 0) {
    const out = [`Hi ${first} 👋 here's our hisaab:`, "", rows, "", `*Total: ${money(bal)} pending from you*`];
    if (s.settings.upiId) out.push(`UPI: ${s.settings.upiId}`);
    out.push("Send whenever you can 🙏");
    return out.join("\n");
  }
  return [`Hi ${first} 👋 here's our hisaab:`, "", rows, "", `*I owe you ${money(-bal)}* — sending soon 🙏`].join("\n");
}

function phoneDigits(raw) {
  let d = String(raw || "").replace(/\D/g, "");
  if (d.length === 10) d = "91" + d;
  if (d.length === 11 && d.startsWith("0")) d = "91" + d.slice(1);
  return d.length >= 11 ? d : "";
}

/** Opens WhatsApp: straight into the person's chat if we have their number, else WhatsApp's contact picker. */
export async function openWhatsApp(person, text) {
  const num = phoneDigits(person.phone);
  const url = `https://wa.me/${num}?text=${encodeURIComponent(text)}`;
  if (Capacitor.isNativePlatform()) {
    try {
      await AppLauncher.openUrl({ url: `whatsapp://send?${num ? `phone=${num}&` : ""}text=${encodeURIComponent(text)}` });
      return;
    } catch {
      await AppLauncher.openUrl({ url });
      return;
    }
  }
  window.open(url, "_blank");
}

export { phoneDigits };
