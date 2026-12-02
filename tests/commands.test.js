import { test } from "node:test";
import assert from "node:assert/strict";
import { parseCommands } from "../src/commands.js";

const ctx = {
  today: "2026-12-02",
  defaultMode: "online",
  people: [
    { name: "Rahul", roommate: true, balance: 300 },
    { name: "Aman", roommate: true, balance: 0 },
    { name: "Karan", roommate: true, balance: -200 },
    { name: "Priya", roommate: false, balance: 0 },
  ],
  items: { dosa: "food" },
  fixes: [{ heard: "rahool", meant: "Rahul" }],
};
const p = (t, extra = {}) => parseCommands(t, { ...ctx, ...extra }).entries;
const brief = (e) => e.map((d) => [d.type, d.amount, d.person || d.paidBy || d.note, d.mode]);

test("user's own examples", () => {
  assert.deepEqual(brief(p("chocolates 300")), [["expense", 300, "Chocolates", "online"]]);
  assert.deepEqual(brief(p("purchased chocolate 300")), [["expense", 300, "Chocolate", "online"]]);
  assert.deepEqual(brief(p("purchased dosa 300")), [["expense", 300, "Dosa", "online"]]);
  assert.deepEqual(brief(p("given 300 to Rahul")), [["lent", 300, "Rahul", "online"]]);
  assert.deepEqual(brief(p("given 100 to Sameer")), [["lent", 100, "Sameer", "online"]]);
  const s = p("split 400 between us")[0];
  assert.equal(s.type, "expense");
  assert.equal(s.amount, 400);
  assert.deepEqual(s.split, { with: "roommates", includeMe: true });
});

test("a whole day in one breath, no punctuation", () => {
  const e = p(
    "purchased dosa 80 cash bought chocolates 300 given 500 to Sameer received 300 from Rahul split 1200 electricity between us earned 15000 freelance taken 1000 from Priya paid back 200 to Karan withdrew 2000 cash balance 1500",
  );
  assert.deepEqual(
    e.map((d) => d.type),
    ["expense", "expense", "lent", "got_back", "expense", "income", "borrowed", "paid_back", "transfer", "set_balance"],
  );
  assert.deepEqual(e.map((d) => d.amount), [80, 300, 500, 300, 1200, 15000, 1000, 200, 2000, 1500]);
  assert.equal(e[0].mode, "cash");
  assert.equal(e[0].category, "food");
  assert.equal(e[2].person, "Sameer");
  assert.equal(e[3].person, "Rahul");
  assert.equal(e[4].note, "Electricity");
  assert.equal(e[4].category, "bills");
  assert.ok(e[4].split);
  assert.equal(e[5].category, "freelance");
  assert.equal(e[6].person, "Priya");
  assert.equal(e[7].person, "Karan");
  assert.equal(e[9].mode, "cash");
});

test("several items after one command", () => {
  assert.deepEqual(brief(p("purchased dosa 80 chocolates 300 milk 60 cash")).map((x) => [x[1], x[2]]), [[80, "Dosa"], [300, "Chocolates"], [60, "Milk"]]);
  assert.deepEqual(brief(p("given 300 to Rahul 200 to Aman")), [["lent", 300, "Rahul", "online"], ["lent", 200, "Aman", "online"]]);
  assert.deepEqual(p("bought 2 plates momos 120").map((d) => d.amount), [120]);
});

test("subject-first commands", () => {
  assert.deepEqual(brief(p("Rahul returned 200")), [["got_back", 200, "Rahul", "online"]]);
  assert.deepEqual(brief(p("given 300 to Priya Aman returned 100 cash")), [["lent", 300, "Priya", "online"], ["got_back", 100, "Aman", "cash"]]);
  assert.deepEqual(brief(p("Priya owes me 400")), [["due", 400, "Priya", "online"]]);
});

test("someone else paid", () => {
  const a = p("I owe Karan 200 for pizza")[0];
  assert.equal(a.type, "expense");
  assert.equal(a.paidBy, "Karan");
  const b = p("lunch 250 paid by Rahul")[0];
  assert.equal(b.paidBy, "Rahul");
  const c = p("split 1200 electricity paid by Karan")[0];
  assert.equal(c.paidBy, "Karan");
  assert.equal(c.split.with, "roommates");
});

test("split with named people", () => {
  const s = p("split 900 dinner with Rahul and Aman")[0];
  assert.deepEqual(s.split.with, ["Rahul", "Aman"]);
  assert.equal(s.note, "Dinner");
});

test("income vs got back", () => {
  assert.equal(p("received 5000 from client")[0].type, "income");
  assert.equal(p("salary 32000")[0].type, "income");
  assert.equal(p("got salary 30000")[0].type, "income");
  assert.equal(p("received 300 from Rahul")[0].type, "got_back");
  assert.equal(p("got back 200 from Aman")[0].type, "got_back");
});

test("word fixes and learned items", () => {
  assert.equal(p("given 100 to rahool")[0].person, "Rahul");
  assert.equal(p("purchased dosa 90")[0].category, "food");
  assert.equal(p("purchased kurkure 20", { items: { kurkure: "food" } })[0].category, "food");
});

test("dates stick to what follows", () => {
  const e = p("yesterday purchased dosa 80 bought petrol 200. today spent 50 on chai");
  assert.deepEqual(e.map((d) => d.date), ["2026-12-01", "2026-12-01", "2026-12-02"]);
});

test("spoken numbers", () => {
  assert.deepEqual(p("purchased dosa two fifty given fifteen hundred to Aman earned 1.5 lakh").map((d) => d.amount), [250, 1500, 150000]);
});

test("dues with reasons", () => {
  const ctx2 = { people: [...ctx.people, { name: "Divyansu", roommate: false, balance: 0 }] };
  const a = p("add 200 to Divyansu for movie tickets", ctx2)[0];
  assert.deepEqual([a.type, a.dir, a.amount, a.person, a.note], ["due", "add", 200, "Divyansu", "Movie tickets"]);
  const b = p("increase receivables of Divyansu by 200 for pizza", ctx2)[0];
  assert.deepEqual([b.type, b.dir, b.amount, b.person, b.note], ["due", "add", 200, "Divyansu", "Pizza"]);
  const c = p("reduce 100 from Divyansu for auto", ctx2)[0];
  assert.deepEqual([c.type, c.dir, c.person, c.note], ["due", "less", "Divyansu", "Auto"]);
  const d = p("Divyansu owes 300 for pizza purchased sabji 400 split between us", ctx2);
  assert.deepEqual(d.map((x) => [x.type, x.amount, x.note]), [["due", 300, "Pizza"], ["expense", 400, "Sabji"]]);
  assert.ok(d[1].split);
});
