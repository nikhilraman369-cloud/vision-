import { test } from "node:test";
import assert from "node:assert/strict";
import { wordsToDigits } from "../src/parser.js";
import { parseCommands as parse } from "../src/commands.js";

const ctx = {
  today: "2026-12-02",
  defaultMode: "online",
  people: [
    { name: "Rahul", roommate: true, balance: 0 },
    { name: "Aman", roommate: true, balance: 300 },
    { name: "Karan", roommate: true, balance: -200 },
    { name: "Priya", roommate: false, balance: 0 },
  ],
};
const p = (t) => parse(t, ctx).entries;

test("number words", () => {
  assert.equal(wordsToDigits("two hundred and fifty"), "250");
  assert.equal(wordsToDigits("fifteen hundred"), "1500");
  assert.equal(wordsToDigits("two fifty"), "250");
  assert.equal(wordsToDigits("one twenty five"), "125");
  assert.equal(wordsToDigits("2.5k"), "2500");
  assert.equal(wordsToDigits("1.2 lakh"), "120000");
  assert.equal(wordsToDigits("Rs. 1,200"), "1200");
  assert.equal(wordsToDigits("a thousand"), "1000");
  assert.equal(wordsToDigits("five thousand five hundred"), "5500");
  assert.equal(wordsToDigits("twenty three"), "23");
});

test("multiple expenses in one sentence", () => {
  const e = p("spent 120 on chai and samosa by cash, 450 on swiggy through gpay and 60 for auto");
  assert.equal(e.length, 3);
  assert.deepEqual(e.map((x) => x.amount), [120, 450, 60]);
  assert.deepEqual(e.map((x) => x.mode), ["cash", "online", "online"]);
  assert.deepEqual(e.map((x) => x.category), ["food", "food", "transport"]);
  assert.equal(e[0].note, "Chai and samosa");
});

test("no separators", () => {
  const e = p("chai 20 cash samosa 30 cash petrol 200");
  assert.deepEqual(e.map((x) => x.amount), [20, 30, 200]);
  assert.equal(e[2].category, "transport");
});

test("quantities are not amounts", () => {
  const e = p("bought 1 pizza for 300");
  assert.equal(e.length, 1);
  assert.equal(e[0].amount, 300);
});

test("income", () => {
  const e = p("got 5000 from freelance client today online");
  assert.equal(e[0].type, "income");
  assert.equal(e[0].amount, 5000);
  assert.equal(e[0].category, "freelance");
  assert.equal(p("salary credited 32000")[0].type, "income");
});

test("lent / borrowed / got back / paid back", () => {
  assert.deepEqual(pick(p("lent 500 to Priya cash")[0]), { type: "lent", person: "Priya", amount: 500, mode: "cash" });
  assert.deepEqual(pick(p("gave rahul 300")[0]), { type: "lent", person: "Rahul", amount: 300, mode: "online" });
  assert.deepEqual(pick(p("borrowed 1000 from Priya")[0]), { type: "borrowed", person: "Priya", amount: 1000, mode: "online" });
  assert.deepEqual(pick(p("Aman returned 300 in cash")[0]), { type: "got_back", person: "Aman", amount: 300, mode: "cash" });
  assert.deepEqual(pick(p("paid back 200 to Karan")[0]), { type: "paid_back", person: "Karan", amount: 200, mode: "online" });
  assert.equal(p("got 300 back from aman")[0].type, "got_back");
  assert.equal(p("Priya owes me 400")[0].type, "due");
  assert.equal(p("gave 200 back to Karan")[0].type, "paid_back");
  assert.equal(p("Rahul gave 300 back")[0].type, "got_back");
  assert.deepEqual([p("got 300 back from Sameer")[0].type, p("got 300 back from Sameer")[0].person], ["got_back", "Sameer"]);
  assert.equal(p("got 5000 from client")[0].type, "income");
});

test("unknown person gets captured", () => {
  const e = p("lent 700 to Sameer");
  assert.equal(e[0].type, "lent");
  assert.equal(e[0].person, "Sameer");
});

test("fuzzy name match", () => {
  assert.equal(p("lent 100 to rahool")[0].person, "Rahul");
});

test("split with roommates", () => {
  const e = p("paid electricity bill 1200 split with roommates");
  assert.equal(e.length, 1);
  assert.equal(e[0].type, "expense");
  assert.equal(e[0].category, "bills");
  assert.deepEqual(e[0].split, { with: "roommates", includeMe: true });
  const f = p("groceries 600 split between me rahul and aman");
  assert.deepEqual(f[0].split.with, ["Rahul", "Aman"]);
  const g = p("split 900 among 4 people for dinner");
  assert.equal(g[0].amount, 900);
});

test("someone else paid", () => {
  const e = p("Rahul paid for dinner 800 split with all");
  assert.equal(e[0].paidBy, "Rahul");
  assert.ok(e[0].split);
  const f = p("I owe Karan 200 for pizza");
  assert.equal(f[0].type, "expense");
  assert.equal(f[0].paidBy, "Karan");
});

test("dates", () => {
  const e = p("yesterday spent 50 on chai and 30 on auto");
  assert.deepEqual(e.map((x) => x.date), ["2026-12-01", "2026-12-01"]);
  assert.equal(p("on monday spent 200 on movie")[0].date, "2026-11-30");
  assert.equal(p("paid 300 for books on 28th november")[0].date, "2026-11-28");
});

test("transfers and balances", () => {
  const w = p("withdrew 2000 from atm")[0];
  assert.equal(w.type, "transfer");
  assert.equal(w.mode, "online");
  assert.equal(w.toMode, "cash");
  const b = p("my cash balance is 1500")[0];
  assert.equal(b.type, "set_balance");
  assert.equal(b.mode, "cash");
  assert.equal(b.amount, 1500);
  assert.equal(p("I have 8000 in bank")[0].mode, "online");
});

test("spoken style long dump", () => {
  const e = p("Okay so today I spent two fifty on lunch through UPI. Then 40 rupees chai cash. Rahul gave back 300. Also paid 499 for netflix");
  assert.equal(e.length, 4);
  assert.deepEqual(e.map((x) => x.type), ["expense", "expense", "got_back", "expense"]);
  assert.deepEqual(e.map((x) => x.amount), [250, 40, 300, 499]);
  assert.equal(e[3].category, "fun");
});

function pick(e) {
  return { type: e.type, person: e.person, amount: e.amount, mode: e.mode };
}
