// Sharing a payment screenshot the way a person does it: Files app, hold the picture, Share, Kharcha.
const { PKG, wait, run, sh, shot, page, start, getDevice, ok, main, tapText, seed, state, ui, calm, front, until } = require("./lib.cjs");
const text = async (sel) => (await page()).evaluate((s) => document.querySelector(s)?.innerText || "", sel);
const labels = (n = 40) => ui().map((x) => x.text).filter(Boolean).slice(0, n).join(" | ");
main(async () => {
  await calm();
  run("adb install new/app-debug.apk");
  await start();
  await seed({ schema: 2, onboarded: true, settings: { name: "Nikhil", openingCash: 4500, openingOnline: 8800 }, people: [], txns: [{ id: "a", created: 1, type: "expense", amount: 20, mode: "cash", category: "food", note: "Chai", date: new Date().toISOString().slice(0, 10), paidBy: "me" }] });
  for (const [file, amount, name] of [["pay2.png", "480", /Sharma General Store/], ["bill.png", "231", /Annapurna Bhavan/]]) {
    sh("rm -f /sdcard/Download/*.png");
    run(`adb push ci/fixtures/${file} /sdcard/Download/${file}`);
    sh("am force-stop com.google.android.documentsui"); sh("am force-stop com.android.documentsui");
    sh(`am start -W -a android.intent.action.VIEW -t vnd.android.document/directory -d content://com.android.externalstorage.documents/document/primary%3ADownload`);
    await until(() => ui().some((x) => x.text === file), 20000);
    const f = ui().find((x) => x.text === file);
    if (!ok(`Files shows ${file}`, !!f, labels())) { await shot("s-files-" + amount); continue; }
    sh(`input swipe ${f.x} ${f.y} ${f.x} ${f.y} 1200`);
    await wait(1500);
    const shared = await tapText(/^share$/i, 8000);
    await until(() => ui().some((x) => /kharcha/i.test(x.text)), 8000);
    if (!ui().some((x) => /kharcha/i.test(x.text))) { sh("input swipe 540 1900 540 700 300"); await wait(1500); }
    await shot("s-menu-" + amount);
    const app = await tapText(/kharcha/i, 8000);
    if (!ok(`Kharcha is in the share menu for ${file}`, !!app, [shared, labels()])) continue;
    await until(async () => front().includes(PKG) && (await text(".drafts")), 15000);
    const got = await text(".drafts");
    ok(`${file} becomes an entry`, got.includes(amount) && name.test(got), [got, await text("#toast"), front(), sh("logcat -d -s Kharcha | tail -3")]);
    await shot("s-entry-" + amount);
    await (await page()).evaluate(() => document.querySelector(".voice-sheet [data-act=save]")?.click());
    await wait(1500);
    ok(`${file} is saved`, (await state()).txns.some((t) => String(t.amount) === amount));
  }
  ok("no crashes", !sh("logcat -d -b crash").includes(PKG));
  await (await getDevice()).close();
});
