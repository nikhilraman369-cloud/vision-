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
  assert.deepEqual(stripEnding("chai 20 done"), { text: "chai 20", end: "done" });
  assert.deepEqual(stripEnding("split 400 sabji between us. Save"), { text: "split 400 sabji between us", end: "save" });
  assert.equal(stripEnding("painting done").end, null);
  assert.equal(stripEnding("I want to save").end, null);
  assert.equal(p("painting done 500")[0].amount, 500);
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

test("a split belongs to the thing it was said about", () => {
  const e = p("recharge 299 electricity 1200 split between us wifi 600 split between us milk 60");
  assert.deepEqual(e.map((d) => [d.note, d.amount, !!d.split]), [["Recharge", 299, false], ["Electricity", 1200, true], ["Wifi", 600, true], ["Milk", 60, false]]);
  const f = p("purchased sabji 400 split with Rahul and Aman and chai 20 given 100 to Karan");
  assert.deepEqual(f.map((d) => [d.type, d.amount, d.split?.with]), [["expense", 400, ["Rahul", "Aman"]], ["expense", 20, undefined], ["lent", 100, undefined]]);
  assert.deepEqual(p("milk 60 bread 40 all split between us").map((d) => !!d.split), [true, true]);
  assert.deepEqual(p("split between us 400 sabji").map((d) => [d.amount, d.note, !!d.split]), [[400, "Sabji", true]]);
  const g = p("electricity 1200 split between us paid by Karan")[0];
  assert.deepEqual([g.paidBy, g.split.with, g.amount], ["Karan", "roommates", 1200]);
});

test("all cash, and family", () => {
  assert.deepEqual(p("purchased milk 60 bread 40 eggs 90 all cash").map((d) => [d.note, d.mode]), [["Milk", "cash"], ["Bread", "cash"], ["Eggs", "cash"]]);
  assert.deepEqual(p("took 1000 from mom").map((d) => [d.type, d.person]), [["borrowed", "Mom"]]);
  assert.equal(p("bought gift for mom 500")[0].type, "expense");
  assert.equal(p("popcorn 250")[0].category, "food");
});

test("money coming back goes the right way", () => {
  const t = (s) => { const d = p(s)[0]; return [d.type, d.amount, d.person, d.note]; };
  assert.deepEqual(t("gave back 200 to Karan"), ["paid_back", 200, "Karan", ""]);
  assert.deepEqual(t("gave 200 back to Karan"), ["paid_back", 200, "Karan", ""]);
  assert.deepEqual(t("Rahul gave back 200"), ["got_back", 200, "Rahul", ""]);
  assert.deepEqual(t("Rahul paid me back 400"), ["got_back", 400, "Rahul", ""]);
  // a thing called "back ..." is not money coming back
  assert.deepEqual(t("given 300 to Rahul for back cover"), ["lent", 300, "Rahul", "Back cover"]);
  assert.deepEqual(t("bought back cover 250"), ["expense", 250, null, "Back cover"]);
});

test("head counts, shares and 'no' are not extra entries", () => {
  assert.deepEqual(p("chai 20 no 30").map((d) => d.amount), [30]);
  assert.deepEqual(p("dinner 900 split with Rahul 450").map((d) => [d.amount, d.split?.with]), [[900, ["Rahul"]]]);
  assert.deepEqual(p("sabji 400 split between us 100 each milk 60").map((d) => [d.note, d.amount, !!d.split]), [["Sabji", 400, true], ["Milk", 60, false]]);
  const three = p("split 600 cab between us three");
  assert.deepEqual([three.length, three[0].amount, three[0].note, three[0].unsure], [1, 600, "Cab", true]); // four live here
  assert.equal(p("split 900 dinner between 4 of us")[0].unsure, undefined);
  // here 3 is a quantity, not a head count
  assert.deepEqual(p("sabji 400 split between us 3 samosa 45").map((d) => [d.note, d.amount]), [["Sabji", 400], ["Samosa", 45]]);
});

test("what counts as a question", async () => {
  const { isQuestion } = await import("../src/ask.js");
  for (const q of ["biggest expense this month", "total on food this month", "how many days left", "am I on track"]) assert.ok(isQuestion(q), q);
  for (const q of ["total bill 500 dinner", "purchased top 500", "dosa 80", "given 300 to Rahul"]) assert.ok(!isQuestion(q), q);
});
