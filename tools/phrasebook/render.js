// Prints an HTML file to PDF with Chromium: node render.js <in.html> <out.pdf>
// Page size, margins and footers come from the CSS @page rules.
const path = require('path');
const { chromium } = require('playwright');

(async () => {
  const [input, output] = process.argv.slice(2);
  if (!input || !output) { console.error('usage: node render.js <in.html> <out.pdf>'); process.exit(2); }
  const browser = await chromium.launch();
  try {
    const page = await browser.newPage();
    await page.goto('file://' + path.resolve(input), { waitUntil: 'load' });
    await page.evaluate(() => document.fonts.ready);
    const missing = await page.evaluate(() => [...document.fonts].filter(f => f.status === 'error').map(f => f.family + ' ' + f.weight));
    if (missing.length) throw new Error('fonts failed to load: ' + missing.join(', '));
    await page.pdf({ path: output, preferCSSPageSize: true, printBackground: true, outline: true, tagged: true, displayHeaderFooter: false });
  } finally {
    await browser.close();
  }
})().catch(e => { console.error(e); process.exit(1); });
