import { test } from "node:test";
import assert from "node:assert/strict";
import { parseCommands, bestGuess, applyEdit, stripEnding, isUndo } from "../src/commands.js";

const ctx = {
  today: "2026-12-30", // a Wednesday
  defaultMode: "online",
  people: [
    { name: "Rahul", roommate: true, balance: 300 },
    { name: "Aman", roommate: true, balance: 0 },
    { name: "Karan", roommate: true, balance: -200 },
  ],
  items: { dosa: "food" },
  macros: [{ say: "office day", means: "purchased auto 60 cash lunch 150 chai 20" }],
};
const p = (t, x = {}) => parseCommands(t, { ...ctx, ...x }).entries;

test("own shortcuts expand into several entries", () => {
  const e = p("office day given 200 to Aman");
  assert.deepEqual(e.map((d) => [d.type, d.amount, d.note || d.person]), [["expense", 60, "Auto"], ["expense", 150, "Lunch"], ["expense", 20, "Chai"], ["lent", 200, "Aman"]]);
  assert.equal(e[0].mode, "cash");
});

test("slips of the tongue", () => {
  assert.deepEqual(p("purchased chai 20 sorry 30").map((d) => d.amount), [30]);
  assert.deepEqual(p("purchased dosa 80 no wait 90 bought milk 60").map((d) => d.amount), [90, 60]);
  assert.deepEqual(p("given two hundred i mean three hundred to Rahul").map((d) => [d.amount, d.person]), [[300, "Rahul"]]);
});

test("things that repeat", () => {
  const r = p("every month rent 9000 split between us on 5th")[0];
  assert.deepEqual(r.repeat, { every: "month", day: 5 });
  assert.deepEqual([r.type, r.amount, r.note, r.split.with], ["expense", 9000, "Rent", "roommates"]);
  const s = p("every month received salary 32000 on 1st")[0];
  assert.deepEqual([s.type, s.amount, s.category, s.repeat.day], ["income", 32000, "salary", 1]);
  const w = p("every monday gym 200")[0];
  assert.deepEqual([w.repeat, w.note], [{ every: "week", day: 1 }, "Gym"]);
  const mix = p("purchased dosa 80 cash every month wifi 600 on 10");
  assert.deepEqual(mix.map((d) => [d.note, d.amount, d.repeat?.day]), [["Dosa", 80, undefined], ["Wifi", 600, 10]]);
});

test("money that's coming and bills to remember", () => {
  const a = p("expecting 15000 from Rohan on 10 january")[0];
  assert.deepEqual([a.type, a.amount, a.repeat], ["income", 15000, { every: "once", date: "2027-01-10" }]);
  assert.match(a.note, /Rohan/i);
  const b = p("remind me to pay wifi 600 on 10th")[0];
  assert.deepEqual([b.type, b.amount, b.note, b.repeat.date], ["expense", 600, "Wifi", "2027-01-10"]);
  const c = p("expecting 300 from Rahul on friday")[0];
  assert.deepEqual([c.type, c.person, c.repeat.date], ["got_back", "Rahul", "2027-01-01"]);
});

test("dates don't leak into notes", () => {
  assert.equal(p("paid 300 for books on 28th december")[0].note, "Books");
  assert.equal(p("paid 300 for books on 28th december")[0].date, "2026-12-28");
});

test("best of several guesses", () => {
  assert.equal(bestGuess(["given 300 to raw hole", "given 300 to Rahul"], ctx), "given 300 to Rahul");
  assert.equal(bestGuess(["purchased those are 80", "purchased dosa 80"], ctx), "purchased dosa 80");
  // the first guess wins unless another is clearly better
  assert.equal(bestGuess(["purchased samosa 30", "purchased some also 30"], ctx), "purchased samosa 30");
  assert.equal(bestGuess(["", null], ctx), "");
});

test("hands-free endings", () => {
  assert.deepEqual(stripEnding("purchased dosa 80 that's all"), { text: "purchased dosa 80", end: "done" });
  assert.deepEqual(stripEnding("purchased dosa 80. Save it."), { text: "purchased dosa 80", end: "save" });
  assert.equal(stripEnding("purchased dosa 80").end, null);
  assert.equal(p("purchased dosa 80 and that's it")[0].note, "Dosa");
});

test("spoken edits to the list", () => {
  const d = p("purchased dosa 80 chai 20 given 500 to Aman");
  const a = applyEdit("change dosa to 90", d);
  assert.equal(a.drafts[0].amount, 90);
  const b = applyEdit("remove chai", d);
  assert.deepEqual(b.drafts.map((x) => x.amount), [80, 500]);
  assert.equal(applyEdit("delete last one", d).drafts.length, 2);
  assert.equal(applyEdit("make Aman 600", d), null);
  assert.equal(applyEdit("make Aman to 600", d).drafts[2].amount, 600);
  assert.equal(applyEdit("remove pizza", d).failed, true);
  assert.equal(applyEdit("purchased samosa 30", d), null);
  assert.ok(isUndo("undo") && isUndo("Undo last.") && !isUndo("undo dosa 80"));
});

test("pauses never leave dots in notes", () => {
  assert.deepEqual(p("purchased dosa 80. chocolates 300. milk 2 litre 60. auto 40").map((d) => [d.note, d.amount]), [["Dosa", 80], ["Chocolates", 300], ["Milk", 60], ["Auto", 40]]);
});
