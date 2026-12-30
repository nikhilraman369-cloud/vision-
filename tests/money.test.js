import { test } from "node:test";
import assert from "node:assert/strict";
import * as S from "../src/store.js";
import * as P from "../src/plan.js";
import { answer, isQuestion } from "../src/ask.js";

const T = "2026-12-30";
const seed = (over = {}) =>
  S.replaceState({
    schema: 2, onboarded: true,
    settings: { name: "Nikhil", openingCash: 1000, openingOnline: 9000, goal: { label: "₹5 lakh", target: 500000, start: "2026-12-28", end: "2027-08-03", kind: "have" } },
    people: [{ id: "r", name: "Rahul", roommate: true }, { id: "a", name: "Aman", roommate: true }, { id: "d", name: "Divyansu", roommate: false }],
    txns: [
      { id: "1", created: 1, date: "2026-12-27", type: "income", amount: 6000, mode: "online", category: "freelance", note: "Video edit" },
      { id: "2", created: 2, date: "2026-12-28", type: "expense", amount: 300, mode: "online", category: "groceries", note: "Sabji", paidBy: "me", shares: [{ personId: "me", amount: 100 }, { personId: "r", amount: 100 }, { personId: "a", amount: 100 }] },
      { id: "3", created: 3, date: "2026-12-29", type: "expense", amount: 250, mode: "online", category: "food", note: "Swiggy", paidBy: "me" },
      { id: "4", created: 4, date: "2026-12-30", type: "expense", amount: 20, mode: "cash", category: "food", note: "Chai", paidBy: "me" },
      { id: "5", created: 5, date: "2026-12-30", type: "due", dir: "add", amount: 200, personId: "d", note: "Movie tickets" },
      { id: "6", created: 6, date: "2026-12-30", type: "borrowed", amount: 500, mode: "cash", personId: "a", note: "" },
    ],
    ...over,
  });

test("old data and old backups move to the new goal without losing anything", () => {
  S.replaceState({
    version: 1, dictMode: true, onboarded: true,
    settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800, ai: { provider: "gemini", geminiKey: "secret" }, lock: { on: true }, goal: { label: "Earn ₹1 Lakh", target: 100000, start: "2026-12-02", end: "2027-08-03" } },
    people: [{ id: "r", name: "Rahul", roommate: true, phone: "9876543210" }],
    txns: [{ id: "a", created: 1, type: "expense", amount: 400, mode: "online", category: "groceries", note: "Sabji", date: "2026-12-10", paidBy: "me", shares: [{ personId: "me", amount: 200 }, { personId: "r", amount: 200 }] }],
    dictionary: { items: { sabji: "groceries" }, fixes: [{ heard: "rahool", meant: "Rahul" }] },
  });
  const s = S.getState();
  assert.equal(s.settings.goal.target, 500000);
  assert.equal(s.settings.goal.end, "2027-08-03");
  assert.equal(s.settings.goal.kind, "have");
  assert.equal(s.settings.ai, undefined);
  assert.equal(s.settings.lock.on, true);
  assert.equal(s.settings.reminder.time, "21:30");
  assert.equal(s.people[0].phone, "9876543210");
  assert.equal(s.dictionary.items.sabji, "groceries");
  assert.deepEqual(s.dictionary.macros, []);
  assert.equal(s.txns.length, 1);
  assert.deepEqual([S.totals().cash, S.totals().online, S.totals().receivable, S.totals().net], [4500, 8400, 200, 13100]);
});

test("balances, net worth by day", () => {
  seed();
  const t = S.totals();
  assert.deepEqual([t.cash, t.online, t.receivable, t.payable, t.net], [1480, 14450, 300, 400, 15830]);
  assert.equal(S.netOn("2026-12-26"), 10000);
  assert.equal(S.netOn("2026-12-27"), 16000);
  assert.equal(S.netOn("2026-12-28"), 15900);
  assert.equal(S.netOn(T), t.net);
});

test("goal: weekly mission stays fixed and progress counts what I have", () => {
  seed();
  const g = P.goal(T);
  assert.equal(g.have, 15830);
  assert.equal(g.daysLeft, 216);
  assert.equal(Math.round(g.perDay), Math.round((500000 - 15830) / 216));
  assert.equal(g.weekDone, -170); // since Monday 28 Dec: -100 sabji share, -250, -20, +200 due
  assert.equal(Math.round(g.weekNeed), Math.round(((500000 - 16000) / 218) * 7));
  assert.equal(P.goal("2026-12-29").weekNeed, g.weekNeed);
});

test("undo puts everything back", () => {
  seed();
  const before = JSON.stringify(S.getState());
  S.updateWithUndo((s) => { S.ensurePerson("Sameer"); s.txns.push({ id: "9", created: 9, date: T, type: "lent", amount: 50, mode: "cash", personId: "x" }); s.recurring.push({ id: "q" }); });
  assert.notEqual(JSON.stringify(S.getState()), before);
  assert.equal(S.undo(), true);
  assert.equal(JSON.stringify(S.getState()), before);
  assert.equal(S.undo(), false);
  S.updateWithUndo((s) => s.txns.pop());
  S.update((s) => { s.settings.name = "N"; });
  assert.equal(S.canUndo(), false);
});

test("repeating dates", () => {
  assert.equal(P.nextDate({ every: "month", day: 5 }, "2026-12-30"), "2027-01-05");
  assert.equal(P.nextDate({ every: "month", day: 31 }, "2027-02-01"), "2027-02-28");
  assert.equal(P.nextDate({ every: "month", day: 30 }, "2026-12-30"), "2026-12-30");
  assert.equal(P.nextDate({ every: "week", day: 1 }, "2026-12-30"), "2027-01-04");
  const r = P.makeRule({ every: "month", day: 31 }, { type: "expense", amount: 1 }, "2026-12-30");
  assert.equal(r.next, "2026-12-31");
  assert.equal(P.advance(r).next, "2027-01-31");
  assert.equal(P.advance(P.advance(r)).next, "2027-02-28");
  assert.equal(P.advance({ every: "once", next: T }), null);
});

test("usual things and forgotten things", () => {
  const txns = [];
  for (let i = 1; i <= 12; i++) {
    const date = S.addDays(T, -i);
    txns.push({ id: "c" + i, created: Date.parse(date + "T09:00:00"), date, type: "expense", amount: i % 4 ? 20 : 25, mode: "cash", category: "food", note: "Chai", paidBy: "me" });
    if (i % 6 === 0) txns.push({ id: "p" + i, created: 1, date, type: "expense", amount: 200, mode: "online", category: "transport", note: "Petrol", paidBy: "me" });
  }
  seed({ txns });
  const u = P.usuals(new Date(T + "T09:10:00"));
  assert.deepEqual([u[0].note, u[0].amount, u[0].mode], ["Chai", 20, "cash"]);
  assert.equal(u.length, 1);
  assert.deepEqual(P.forgotten(T).map((f) => f.note), ["Chai"]);
  S.update((s) => s.txns.push({ id: "t", created: 1, date: T, type: "expense", amount: 20, mode: "cash", category: "food", note: "chai", paidBy: "me" }));
  assert.deepEqual(P.forgotten(T), []);
});

test("streak", () => {
  seed({ closedDays: ["2026-12-26", "2026-12-28", "2026-12-29"] });
  assert.equal(P.streak(T), 2);
  S.update((s) => s.closedDays.push(T));
  assert.equal(P.streak(T), 3);
});

test("questions", () => {
  seed();
  const ask = (q) => { const a = answer(q, T); return a && [a.title, a.big]; };
  assert.ok(isQuestion("how much did I spend on food this week") && isQuestion("Who owes me money?") && isQuestion("what's my balance"));
  assert.ok(!isQuestion("purchased dosa 80") && !isQuestion("given 300 to Rahul"));
  assert.deepEqual(ask("How much did I spend this week?"), ["Spent this week", "₹370"]);
  assert.deepEqual(ask("how much did I spend on food this week"), ["Spent on food this week", "₹270"]);
  assert.deepEqual(ask("how much did i spend on swiggy this month"), ["Spent on swiggy this month", "₹250"]);
  assert.deepEqual(ask("how much did I spend yesterday"), ["Spent yesterday", "₹250"]);
  assert.deepEqual(ask("how much did I spend today"), ["Spent today", "₹20"]);
  assert.deepEqual(ask("how much did I spend in december"), ["Spent in December", "₹370"]);
  assert.deepEqual(ask("How much does Divyansu owe me?"), ["Divyansu owes you", "₹200"]);
  assert.deepEqual(answer("how much does Divyansu owe and for what", T).lines[0], ["Movie tickets", "+₹200"]);
  assert.deepEqual(ask("how much do I owe Aman"), ["You owe Aman", "₹400"]);
  assert.deepEqual(ask("who owes me money"), ["Money to receive", "₹300"]);
  assert.deepEqual(ask("how much cash do I have"), ["Cash in hand", "₹1,480"]);
  assert.deepEqual(ask("what's my balance"), ["What you have", "₹15,830"]);
  assert.deepEqual(ask("how much did I earn this month"), ["Earned this month", "₹6,000"]);
  assert.deepEqual(ask("how far am I from 5 lakh"), ["To go for ₹5,00,000", "₹4,84,170"]);
  assert.deepEqual(ask("what was my biggest expense this month"), ["Biggest this month: Swiggy", "₹250"]);
  assert.deepEqual(ask("where did my money go this month"), ["Where it went this month", "₹370"]);
  assert.equal(ask("what is the capital of France"), null);
});
