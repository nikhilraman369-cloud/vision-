// Whole days, made up at random from entries whose meaning is known. Every one has to come out exactly right.
import test from "node:test";
import assert from "node:assert/strict";
import { parseCommands } from "../src/commands.js";

let seed = 7; const rnd = () => ((seed = (seed * 1103515245 + 12345) & 0x7fffffff) / 0x7fffffff);
const pick = (a) => a[Math.floor(rnd() * a.length)];
const ctx = { today: "2026-12-30", defaultMode: "online", items: {}, macros: [], fixes: [], people: ["Rahul", "Aman", "Karan"].map((name) => ({ name, roommate: true, balance: 0 })).concat([{ name: "Divyansu", roommate: false, balance: 500 }]) };
const P = ["Rahul", "Aman", "Karan", "Divyansu"], I = ["dosa", "chai", "petrol", "sabji", "shoes", "medicine", "movie", "auto", "milk", "back cover", "phone charger", "2 samosa", "lunch"], A = [20, 45, 80, 150, 300, 450, 799, 1200, 99.5, 10, 2500];
const mode = () => pick([["", "online"], ["", "online"], [" cash", "cash"], [" online", "online"], [" by cash", "cash"]]);
const T = [
  () => { const i = pick(I), a = pick(A), [m, mm] = mode(); return [`${pick(["purchased", "bought"])} ${i} ${a}${m}`, ["expense", a, mm, null, false]]; },
  () => { const i = pick(I), a = pick(A), [m, mm] = mode(); return [`spent ${a} on ${i}${m}`, ["expense", a, mm, null, false]]; },
  () => { const i = pick(I), a = pick(A), [m, mm] = mode(); return [`paid ${a} for ${i}${m}`, ["expense", a, mm, null, false]]; },
  () => { const p = pick(P), a = pick(A), [m, mm] = mode(); return [`${pick(["given", "gave"])} ${a} to ${p}${m}`, ["lent", a, mm, p, false]]; },
  () => { const p = pick(P), a = pick(A); return [`given ${a} to ${p} for ${pick(["petrol", "movie", "medicine"])}`, ["lent", a, "online", p, false]]; },
  () => { const p = pick(P), a = pick(A), [m, mm] = mode(); return [`${pick(["taken", "took", "borrowed"])} ${a} from ${p}${m}`, ["borrowed", a, mm, p, false]]; },
  () => { const p = pick(P), a = pick(A), [m, mm] = mode(); return [`got back ${a} from ${p}${m}`, ["got_back", a, mm, p, false]]; },
  () => { const p = pick(P), a = pick(A); return [`paid back ${a} to ${p}`, ["paid_back", a, "online", p, false]]; },
  () => { const i = pick(["sabji", "dinner", "electricity", "cab"]), a = pick(A); return [`split ${a} ${i} between us`, ["expense", a, "online", null, true]]; },
  () => { const i = pick(["sabji", "dinner", "electricity", "cab"]), a = pick(A); return [`${i} ${a} split between us`, ["expense", a, "online", null, true]]; },
  () => { const p = pick(P), a = pick(A); return [`split ${a} dinner with ${p}`, ["expense", a, "online", null, true]]; },
  () => { const a = pick(A) * 10; return [`earned ${a} ${pick(["freelance", "from video editing"])}`, ["income", a, "online", null, false]]; },
  () => { const p = pick(P), a = pick(A); return [`add ${a} to ${p} for movie tickets`, ["due", a, "online", p, false]]; },
];
test("1,500 random days are understood exactly", () => {
  for (let k = 0; k < 1500; k++) {
    const parts = Array.from({ length: 1 + Math.floor(rnd() * 6) }, () => pick(T)());
    const s = parts.map((x, i) => (i ? pick([" ", " ", " and ", ", ", " then "]) : "") + x[0]).join("");
    const got = parseCommands(s, ctx).entries.map((e) => [e.type, e.amount, e.type === "due" ? "online" : e.mode, ["expense", "income"].includes(e.type) ? null : e.person, !!e.split]);
    assert.deepEqual(got, parts.map((x) => x[1]), s);
  }
});
