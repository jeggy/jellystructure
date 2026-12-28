/* probe.mjs — the round's measurements, from the DOM (PROCESS.md: measure the DOM, not the pixels).
   A prototype beside the round it measured; the permanent tooling is the engineer's.
   Run in the repo's Playwright image, like scripts/render-design.sh:
     docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
       --network none mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-28-feature-page/probe.mjs
   Prints JSON: per width, the smallest text and the smallest control inside the page (`.pfx`), and
   for the dimmest text classes their colour composited over the flat card surface, with the ratio. */
import { createRequire } from 'node:module';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
const { chromium } = createRequire(import.meta.url)(resolve('tests/node_modules/playwright'));
const url = pathToFileURL(resolve('design/incoming/2026-12-28-feature-page/frames.html')).href;
const browser = await chromium.launch();
const out = {};
for (const [w, h] of [[1440, 1000], [412, 915]]) {
  const p = await browser.newPage({ viewport: { width: w, height: h } });
  await p.goto(url + '?w=' + w);
  await p.evaluate(() => document.fonts.ready);
  out[w] = await p.evaluate(() => {
    const CARD = { dark: [40, 44, 57], light: [251, 251, 253] };
    const lin = (c) => { c /= 255; return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); };
    const L = (r) => 0.2126 * lin(r[0]) + 0.7152 * lin(r[1]) + 0.0722 * lin(r[2]);
    const parse = (s) => s.match(/[\d.]+/g).map(Number);
    const over = (c, bg) => { const a = c[3] === undefined ? 1 : c[3]; return [0, 1, 2].map((i) => c[i] * a + bg[i] * (1 - a)); };
    const ratio = (a, b) => { const x = L(a), y = L(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
    let minText = { px: 99 }, minCtl = { h: 999 };
    const res = { contrast: {} };
    document.querySelectorAll('.fpr-frame').forEach((f) => {
      const theme = f.dataset.theme;
      f.querySelectorAll('.pfx *').forEach((e) => {
        const r = e.getBoundingClientRect();
        if (!r.width || !r.height) return;
        const own = [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent.trim());
        const cs = getComputedStyle(e);
        if (own && parseFloat(cs.fontSize) < minText.px) minText = { px: parseFloat(cs.fontSize), cls: e.className, frame: f.id };
        if (e.matches('.btn, .fpg-open, .fpg-set, .fpg-back, .fpg-all, .fpg-eo') && r.height < minCtl.h) minCtl = { h: Math.round(r.height), w: Math.round(r.width), cls: e.className, frame: f.id };
      });
      ['.fpg-by', '.fpg-k', '.fpg-rn', '.fpg-pn .s', '.fpg-open', '.fpg-err', '.fpg-when', '.logbox .run', '.logbox .fpg-lw', '.st-blocked .fpg-pn .s', '.fpg-hn'].forEach((sel) => {
        const e = f.querySelector(sel); if (!e || e.closest('.pf-stale')) return;
        const k = theme + ' ' + sel;
        if (res.contrast[k]) return;
        const c = over(parse(getComputedStyle(e).color), CARD[theme]);
        res.contrast[k] = Math.round(ratio(c, CARD[theme]) * 100) / 100;
      });
    });
    res.minText = minText; res.minControl = minCtl;
    res.scrollW = [...document.querySelectorAll('.fpr-frame')].filter((f) => f.scrollWidth > f.clientWidth).map((f) => f.id);
    return res;
  });
  await p.close();
}
await browser.close();
console.log(JSON.stringify(out, null, 1));
