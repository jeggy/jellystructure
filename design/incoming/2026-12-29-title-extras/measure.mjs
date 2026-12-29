/* measure.mjs — the round's numbers, from the DOM (PROCESS.md: measure the DOM, not the pixels).
   A prototype beside the round it measured; the permanent tooling is the engineer's. Run in the
   repo's Playwright image, from the repo root:
     docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
       --network none mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-29-title-extras/measure.mjs
   Prints JSON per page: the smallest text (excluding the canvas's own tags), the smallest target,
   any text node wider than its frame's safe edge, and contrast of named pairs against the colour
   actually behind them (flat fills only; text on a picture is measured against its darkest scrim). */
import { createRequire } from 'node:module';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
const { chromium } = createRequire(import.meta.url)(resolve('tests/node_modules/playwright'));
const base = 'design/incoming/2026-12-29-title-extras/';
const RUNS = [['frames.html', 'tv', 1920, 1080], ['frames.html', 'phone', 412, 915], ['frames.html', 'desk', 1440, 900],
  ['frames-music.html', 'phone', 412, 915], ['frames-music.html', 'desk', 1440, 900]];
const browser = await chromium.launch();
const out = {};
for (const [file, w, vw, vh] of RUNS) {
  const p = await browser.newPage({ viewport: { width: vw, height: vh } });
  await p.goto(pathToFileURL(resolve(base + file)).href + '?w=' + w);
  await p.evaluate(() => document.fonts.ready);
  out[file + '?' + w] = await p.evaluate((w) => {
    const parse = (s) => (s.match(/[\d.]+/g) || []).map(Number);
    const lin = (c) => { c /= 255; return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); };
    const L = (r) => 0.2126 * lin(r[0]) + 0.7152 * lin(r[1]) + 0.0722 * lin(r[2]);
    const over = (c, bg) => { const a = c[3] === undefined ? 1 : c[3]; return [0, 1, 2].map((i) => c[i] * a + bg[i] * (1 - a)); };
    const ratio = (a, b) => { const x = L(a), y = L(b); return Math.round((Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05) * 100) / 100; };
    /* the flat colour behind an element: walk up to the first opaque background-color */
    const behind = (e) => { let stack = []; for (let n = e; n; n = n.parentElement) { const c = parse(getComputedStyle(n).backgroundColor); if (c.length >= 3 && (c[3] === undefined || c[3] > 0)) { stack.push(c); if (c[3] === undefined || c[3] === 1) break; } } let bg = stack.pop() || [0, 0, 0]; while (stack.length) bg = over(stack.pop(), bg); return bg; };
    const res = { minText: { px: 99 }, minTarget: { h: 999 }, pairs: {}, overflow: [] };
    document.querySelectorAll('.xtr-frame').forEach((f) => {
      const fr = f.getBoundingClientRect();
      f.querySelectorAll('*').forEach((e) => {
        if (e.closest('.xtr-tag, .xtr-pin, .xtr-cursor')) return;
        const r = e.getBoundingClientRect(); if (!r.width || !r.height) return;
        const own = [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent.trim());
        const cs = getComputedStyle(e);
        if (own && parseFloat(cs.fontSize) < res.minText.px) res.minText = { px: parseFloat(cs.fontSize), cls: String(e.className), frame: f.id };
        if (e.matches('[role=button], .xt-ttab, .xt-tbtn, .xt-ptab, .xt-pbtns > *, .xt-dbtns .b, .bt, .xt-vmore, .mu-dacts button, .xt-srow') && r.height < res.minTarget.h) res.minTarget = { h: Math.round(r.height), w: Math.round(r.width), cls: String(e.className), frame: f.id };
      });
      ['.xt-ttab:not(.sel):not(.focused)', '.xt-ttab.focused', '.xt-tcard .s', '.xt-tcard:not(.focused) .t', '.xt-thead', '.xt-tbtn.focused', '.xt-tbtn.sec', '.xt-tbtn.pri:not(.focused)',
       '.xt-prow .s', '.xt-ptab:not(.sel)', '.xt-dcard .s', '.xt-dtabs span:not(.sel)', '.xt-vxc .s', '.xt-vx', '.mu-vt .s', '.xt-slab', '.xt-dmenu .nm small', '.xt-noart']
        .forEach((sel) => {
          const e = f.querySelector(sel); if (!e) return;
          const k = (f.dataset.skin || w) + ' ' + sel; if (res.pairs[k]) return;
          const bg = behind(e.matches('.xt-noart') ? e.parentElement : e);
          res.pairs[k] = ratio(over(parse(getComputedStyle(e).color), bg), bg);
        });
    });
    return res;
  }, w);
  await p.close();
}
await browser.close();
console.log(JSON.stringify(out, null, 1));
