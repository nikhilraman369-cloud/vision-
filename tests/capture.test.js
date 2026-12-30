import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { parseMessage, parseShared, parsePicture } from "../src/capture.js";

const ctx = { today: "2026-12-30", defaultMode: "online", items: { "sharma store": "groceries" }, people: [{ name: "Rahul", roommate: true, balance: 300 }, { name: "Karan", roommate: true, balance: -200 }] };
const brief = (d) => d && [d.type, d.amount, d.person || d.note, d.date];

test("bank messages", () => {
  assert.deepEqual(brief(parseMessage("Rs.250.00 debited from A/c XX1234 on 28-12-26 to VPA swiggy.stores@axisbank (SWIGGY). UPI Ref 634512345678. Not you? Call 18002586161 -HDFC Bank", ctx)), ["expense", 250, "Swiggy", "2026-12-28"]);
  assert.deepEqual(brief(parseMessage("Dear UPI user A/C X1234 debited by 60.0 on date 29Dec26 trf to RAPIDO Refno 634598761234. If not u? call 1800111109. -SBI", ctx)), ["expense", 60, "Rapido", "2026-12-29"]);
  assert.deepEqual(brief(parseMessage("ICICI Bank Acct XX123 debited for Rs 1,480.00 on 27-Dec-26; SHARMA STORE credited. UPI:634512340000. Call 18002662 for dispute.", ctx)), ["expense", 1480, "Sharma Store", "2026-12-27"]);
  assert.equal(parseMessage("ICICI Bank Acct XX123 debited for Rs 1,480.00 on 27-Dec-26; SHARMA STORE credited. UPI:634512340000.", ctx).category, "groceries");
  assert.deepEqual(brief(parseMessage("Your A/c XX1234 is credited with INR 15,000.00 on 26-12-2026 by NEFT from ROHAN MEDIA. Avl Bal INR 28,410.55", ctx)), ["income", 15000, "Rohan Media", "2026-12-26"]);
  assert.deepEqual(brief(parseMessage("Rs 2000 withdrawn at ATM on 25-12-26 from A/c XX1234. Avl Bal Rs 6,410.", ctx)).slice(0, 2), ["transfer", 2000]);
});

test("people I know", () => {
  assert.deepEqual(brief(parseMessage("Received Rs.300 in your A/c XX1234 from RAHUL VERMA on 29-12-26. UPI Ref 1.", ctx)).slice(0, 3), ["got_back", 300, "Rahul"]);
  assert.deepEqual(brief(parseMessage("Sent Rs.200.00 from Kotak Bank AC X1234 to karan@okaxis on 29-12-26. UPI Ref 63451", ctx)).slice(0, 3), ["paid_back", 200, "Karan"]);
});

test("messages that aren't transactions", () => {
  assert.equal(parseMessage("123456 is your OTP for a transaction of Rs 500 at Amazon. Do not share.", ctx), null);
  assert.equal(parseMessage("Zomato has requested Rs 450 from you on Google Pay.", ctx), null);
  assert.equal(parseMessage("Rs 499 will be debited on 02-01-27 for Netflix mandate.", ctx), null);
  assert.equal(parseMessage("Your balance is Rs 5,000.", ctx), null);
  assert.equal(parseMessage("Hey are we meeting at 5?", ctx), null);
});

test("several messages at once", () => {
  const d = parseShared("Rs.250.00 debited from A/c XX1234 on 28-12-26 to VPA swiggy@axisbank.\nRs.60.00 debited from A/c XX1234 on 28-12-26 to VPA rapido@ybl.\n\nRs.99 spent on Card XX12 at BLINKIT on 27-12-26. Avl Lmt Rs 45,000", ctx);
  assert.deepEqual(d.map((x) => [x.amount, x.note]), [[250, "Swiggy"], [60, "Rapido"], [99, "Blinkit"]]);
});

const L = (text, top, height = 30, left = 0) => ({ text, top, height, left });
test("payment screenshots", () => {
  const gpay = parsePicture([L("To SWIGGY", 200, 40), L("₹250", 280, 110), L("Completed", 420), L("28 Dec 2026, 8:14 pm", 470), L("HDFC Bank 1234", 600), L("UPI transaction ID", 660), L("634512345678", 700), L("To: SWIGGY", 760), L("Google Pay", 900)], ctx);
  assert.deepEqual([...brief(gpay.draft), gpay.sure], ["expense", 250, "Swiggy", "2026-12-28", true]);
  // the ₹ sign read as a 7, with the clean number further down
  const phonepe = parsePicture([L("Transaction Successful", 100, 40), L("08:14 pm on 28 Dec 2026", 150), L("Paid to", 220), L("Sharma Store", 260, 40), L("7480", 262, 42, 700), L("Debited from", 420), L("XXXX1234", 460), L("480", 462, 30, 700), L("UTR: 634512345678", 500)], ctx);
  assert.deepEqual([phonepe.draft.amount, phonepe.draft.note, phonepe.sure], [480, "Sharma Store", true]);
  // Paytm writes it out in words
  const paytm = parsePicture([L("Paid Successfully", 80), L("2250", 140, 100), L("Rupees Two Hundred Fifty Only", 260), L("To: Blinkit", 320), L("UPI Ref No: 634512345678", 400), L("29 Dec, 09:40 AM", 440)], ctx);
  assert.deepEqual([paytm.draft.amount, paytm.draft.note, paytm.sure], [250, "Blinkit", true]);
  // no rupee sign anywhere: keep the number but ask for a look
  const unsure = parsePicture([L("Payment to RAPIDO", 80), L("60", 140, 100), L("Completed", 260), L("UPI", 300)], ctx);
  assert.deepEqual([unsure.draft.amount, unsure.sure], [60, false]);
});

test("shop bills", () => {
  const b = parsePicture([L("ANNAPURNA BHAVAN", 20, 40), L("GST Invoice 1182", 70), L("Masala dosa", 140), L("90.00", 141, 30, 600), L("Coffee", 180), L("40.00", 181, 30, 600), L("Sub Total", 260), L("130.00", 261, 30, 600), L("CGST", 300), L("3.25", 301, 30, 600), L("Grand Total", 380, 36), L("137.00", 381, 36, 600)], ctx);
  assert.deepEqual([b.draft.type, b.draft.amount, b.draft.note, b.draft.category, b.sure], ["expense", 137, "Annapurna Bhavan", "food", true]);
  assert.equal(parsePicture([L("a photo of a cat", 10)], ctx), null);
});

test("pictures as Android's own reader sees them", () => {
  // read by the real app on an Android 15 emulator from ci/fixtures/*.png
  const ocr = JSON.parse(readFileSync(new URL("./fixtures/ocr.json", import.meta.url), "utf8"));
  const see = (k) => { const r = parsePicture(ocr[k], { ...ctx, today: "2026-12-30" }); return [r.draft.amount, r.draft.note, r.draft.date, r.draft.mode, r.sure, r.alt || 0]; };
  assert.deepEqual(see("pay1"), [250, "Swiggy", "2026-12-28", "online", false, 7250]); // ₹ came out as a 7
  assert.deepEqual(see("pay2"), [480, "Sharma General Store", "2026-12-28", "online", true, 0]);
  assert.deepEqual(see("pay3"), [1250, "Blinkit", "2026-12-29", "online", true, 0]); // 09:40 is not the year 2009
  assert.deepEqual(see("bill"), [231, "Annapurna Bhavan", "2026-12-27", "cash", true, 0]);
});
