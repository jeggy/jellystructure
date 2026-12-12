/* ================================================================================================
   measure.mjs — the round's own measuring prototype, and it renders nothing.

   PROCESS.md: a round's script is a prototype that lives beside the round it rendered; the permanent
   renderer is `scripts/render-design.sh` and the designer does not write `scripts/`. The pictures in
   `png/` are rendered by that script. This file exists only to read the numbers out of the same page
   while the column budget is being tuned, because a PNG of a readout is a slow way to find out that
   a field is 197 px and not 207.

   Run it the way render-design.sh runs its own renderer — the repo at /work, no network:

     docker run --rm -v "$PWD":/work -w /work \
       -v ~/.cache/ms-playwright:/ms-playwright-host -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host \
       -e HOME=/tmp --user "$(id -u):$(id -g)" --network none \
       mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-12-livetv-desktop-name-field/measure.mjs

   Playwright is resolved BY PATH: ESM resolves from the importing file's directory upwards and
   ignores NODE_PATH, and this file is four levels below `tests/node_modules`.
   ================================================================================================ */

import { createRequire } from 'node:module';
const require = createRequire('/work/tests/');
const { chromium } = require('playwright');

const HTML = 'file:///work/design/incoming/2026-12-12-livetv-desktop-name-field/frames.html';

/* viewport, query — the five frames the brief asks for, plus the before picture. */
const CASES = [
  [1280, 1400, '?w=1280&th=shipped'],
  [1280, 1400, '?w=1280'],
  [1024, 1400, '?w=1024'],
  [1440, 1400, '?w=1440'],
  [ 375, 2400, '?w=375'],
];

const browser = await chromium.launch();
let bad = 0;
for (const [w, h, q] of CASES) {
  const page = await browser.newPage({ viewport: { width: w, height: h } });
  const failed = [];
  page.on('requestfailed', r => failed.push(r.url()));
  page.on('pageerror', e => failed.push('pageerror: ' + e.message));
  await page.goto(HTML + q, { waitUntil: 'load' });
  /* The fonts first: every number here is a text measurement, and on the fallback face they are
     numbers about a page nobody sees. */
  await page.evaluate(() => document.fonts.ready.then(() =>
    new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)))));
  const text = await page.locator('.rnd-measure').innerText();
  console.log('════ ' + q + '  (viewport ' + w + '×' + h + ')');
  console.log(text);

  /* THE INTRINSIC BUDGET, which no picture can show. The first frame's table is cloned twice into
     an off-screen box at `table-layout: auto`: once at 1 px, where every column sits at its
     min-content width (what auto layout would never go below, and where the 86 px was going), and
     once at 4000 px, where every column sits at its max-content width (what it would take if it
     could). Between those two numbers is the room a declared width is choosing from.
     Plus every row's name field, because a radio row spends part of the Channel column on the
     broadcast mark and is therefore the narrowest field in the table. */
  const extra = await page.evaluate(() => {
    const f = document.querySelector('.rnd-frame');
    if (!f) return null;
    const tbl = f.querySelector('table.lineup');
    if (!tbl || getComputedStyle(tbl).display !== 'table') return { phone: true };
    const hold = document.createElement('div');
    hold.style.cssText = 'position:absolute;left:-9999px;top:0;width:4200px';
    f.appendChild(hold);
    const read = (w) => {
      const box = document.createElement('div');
      box.style.cssText = 'width:' + w + 'px';
      const c = tbl.cloneNode(true);
      c.style.cssText = 'table-layout:auto;min-width:0;width:' + (w > 3000 ? '4000px' : '1px');
      /* The clone must not be measured against this round's own declared widths: an inline
         `width: auto` on every `<th>` beats the stylesheet's `nth-child` rules, so what comes back
         is the column's intrinsic contribution under the current HEADING TREATMENT and control
         widths — which is the number a declared width has to clear. */
      [...c.querySelectorAll('thead th')].forEach(th => { th.style.width = 'auto'; });
      box.appendChild(c); hold.appendChild(box);
      const out = [...c.querySelectorAll('thead th')].map(th => Math.round(th.getBoundingClientRect().width));
      hold.removeChild(box);
      return out;
    };
    const min = read(1), max = read(4000);
    hold.remove();
    const names = [...f.querySelectorAll('.lineup tbody tr')].map(tr => {
      const n = tr.querySelector('.nameinput');
      const radio = !!tr.querySelector('.radiomark');
      return n ? Math.round(n.getBoundingClientRect().width) + (radio ? ' (radio)' : '') : '—';
    });
    const mark = f.querySelector('.lineup tbody .radiomark');
    return {
      heads: [...tbl.querySelectorAll('thead th')].map(th => th.textContent.trim().replace(/\s+/g, ' ')),
      min, max, names,
      mark: mark ? Math.round(mark.getBoundingClientRect().width) : null,
      markBox: mark ? Math.round(mark.parentElement.getBoundingClientRect().width) : null,
    };
  });
  if (extra && !extra.phone) {
    console.log('  intrinsic per column (min-content → max-content):');
    extra.heads.forEach((hd, i) =>
      console.log('    ' + hd.padEnd(11) + ' min ' + String(extra.min[i]).padStart(4) +
                  '   max ' + String(extra.max[i]).padStart(5)));
    console.log('  min-content total                   ' + extra.min.reduce((a, b) => a + b, 0) + ' px');
    console.log('  every row\'s name field             ' + extra.names.join(' · '));
    console.log('  radio mark / its flex pair          ' + extra.mark + ' / ' + extra.markBox + ' px');
    console.log('');
  }
  if (failed.length) { console.log('!! FAILED REQUESTS / ERRORS: ' + failed.join(', ')); bad++; }
  await page.close();
}
await browser.close();
process.exit(bad ? 1 : 0);
