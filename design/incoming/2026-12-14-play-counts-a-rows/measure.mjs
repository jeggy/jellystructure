/* Every number REPORT.md states, measured in the same browser that rendered the PNGs.
   A prototype that lives beside the round it measured — the designer does not write scripts/
   (design/PROCESS.md § Rendering).

   Run it the way render-design.sh runs Playwright: inside the repo's own test container, resolving
   playwright BY PATH from tests/ (ESM resolves from the importing file's directory upwards and
   ignores NODE_PATH entirely).

     docker run --rm --network none -u "$(id -u):$(id -g)" \
       -v "$PWD:/w" -v "$HOME/.cache/ms-playwright:/ms-playwright" \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright -w /w \
       mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-14-play-counts-a-rows/measure.mjs

   What it answers:
     1 · D4 costs the title NOTHING — every title's rendered width with and without the count.
     2 · the two-line row's HEIGHT, against the shipped 54 px row.
     3 · the credit gives way and the count never does, at 412 and 360, en / da / fo.
     4 · D5's column width per language, from "9,999 plays" (spec FR-5), and the title column it
         costs on Browse ▸ Songs at 1280. */

import { chromium } from '/w/tests/node_modules/playwright/index.mjs';
import { pathToFileURL } from 'node:url';
import path from 'node:path';

const ROUND = '/w/design/incoming/2026-12-14-play-counts-a-rows';
const PHONE = pathToFileURL(path.join(ROUND, 'frames-phone.html')).href + '?skin=aurora';
const DESK = pathToFileURL(path.join(ROUND, 'frames-desktop.html')).href + '?skin=aurora';

const br = await chromium.launch();
const pg = await br.newPage({ viewport: { width: 1500, height: 1200 } });
const log = [];
const say = s => { log.push(s); console.log(s); };

/* ---------------------------------------------------------------------------------------- */
await pg.goto(PHONE, { waitUntil: 'load' });
await pg.evaluate(() => document.fonts.ready);

const rows = await pg.evaluate(() => {
  const out = [];
  document.querySelectorAll('.frame').forEach(f => {
    f.querySelectorAll('.mu-tr').forEach(r => {
      const tt = r.querySelector('.rv-tt');
      const sub = r.querySelector('.pc-sub');
      const grow = r.querySelector('.pc-sub .pc-grow');
      const cnt = r.querySelector('.pc-sub .pc');
      const cut = e => !!e && e.scrollWidth > e.clientWidth + 1;
      out.push({
        frame: f.id,
        title: tt ? tt.textContent.trim() : '',
        rowH: Math.round(r.getBoundingClientRect().height),
        titleW: tt ? Math.round(tt.getBoundingClientRect().width) : 0,
        titleWant: tt ? Math.round(tt.scrollWidth) : 0,
        titleCut: cut(tt && tt.parentElement),
        sub: sub ? sub.textContent.trim() : '',
        creditCut: cut(grow),
        countCut: cut(cnt),
        countW: cnt ? Math.round(cnt.getBoundingClientRect().width) : 0
      });
    });
  });
  return out;
});

const byFrame = {};
rows.forEach(r => { (byFrame[r.frame] = byFrame[r.frame] || []).push(r); });

say('\n=== 1 · D4 costs the title nothing (px of title shown, D4 vs today) ===');
const pair = (a, b) => {
  const A = byFrame[a] || [], B = byFrame[b] || [];
  say(`\n  ${a}  vs  ${b}`);
  A.forEach((r, i) => {
    const t = B[i];
    const same = t && r.titleW === t.titleW ? 'same' : `CHANGED ${t ? t.titleW : '?'} -> ${r.titleW}`;
    say(`    ${String(i + 1)}. ${r.title.padEnd(16)} title ${String(r.titleW).padStart(4)} px  (${same})   row ${r.rowH} px`);
  });
};
pair('d4-album-412', 'today-album-412');
pair('d4-album-360', 'today-album-360');

say('\n  the mockup row, for contrast — the credit INLINE in the title:');
(byFrame['mockup-album-412'] || []).forEach((r, i) => {
  say(`    ${i + 1}. ${r.title.padEnd(16)} title ${String(r.titleW).padStart(4)} px of ${r.titleWant} wanted${r.titleCut ? '   CUT' : ''}`);
});

say('\n=== 2 · the two-line row\'s height, against the shipped 54 px ===');
['d4-album-412', 'd4-album-360', 'd4-album-da-412', 'd4-album-fo-412', 'today-album-412'].forEach(f => {
  const hs = (byFrame[f] || []).map(r => r.rowH);
  say(`  ${f.padEnd(20)} ${hs.join(' · ')}   max ${Math.max(...hs)} px`);
});

say('\n=== 3 · the credit gives way, the count never does ===');
['d4-album-412', 'd4-album-360', 'd4-album-da-412', 'd4-album-fo-412'].forEach(f => {
  (byFrame[f] || []).filter(r => r.sub).forEach(r => {
    say(`  ${f.padEnd(20)} ${r.title.padEnd(16)} "${r.sub}"`
      + `   credit ${r.creditCut ? 'ELLIPSIZED' : 'whole'} · count ${r.countCut ? 'CUT  <-- DEFECT' : 'whole'} (${r.countW} px)`);
  });
});

/* ---------------------------------------------------------------------------------------- */
await pg.goto(DESK, { waitUntil: 'load' });
await pg.evaluate(() => document.fonts.ready);

say('\n=== 4 · D5\'s column (spec FR-5: the width of "9,999 plays" in the list\'s own language) ===');
const desk = await pg.evaluate(() => {
  const out = { samples: {}, lists: [] };
  const r = document.getElementById('ruler');
  ['en', 'da', 'fo'].forEach(l => { r.textContent = window.PC.colSample(l); out.samples[l] = { s: r.textContent, w: Math.ceil(r.getBoundingClientRect().width) }; });
  document.querySelectorAll('.frame').forEach(f => {
    f.querySelectorAll('.trk').forEach(t => {
      const pl = t.querySelector('.tr .pl');
      const tt = t.querySelector('.tr .tt');
      const cells = [...t.querySelectorAll('.tr .pl')].map(c => Math.round(c.getBoundingClientRect().width));
      out.lists.push({
        frame: f.id,
        col: t.style.getPropertyValue('--pc-col') || '(none)',
        cellW: cells.length ? [...new Set(cells)] : [],
        cellRight: pl ? Math.round(pl.getBoundingClientRect().right) : 0,
        titleW: tt ? Math.round(tt.getBoundingClientRect().width) : 0,
        overflow: [...t.querySelectorAll('.tr .pl')].some(c => c.scrollWidth > c.clientWidth + 1)
      });
    });
  });
  return out;
});
Object.entries(desk.samples).forEach(([l, s]) => say(`  sample ${l}: "${s.s}" = ${s.w} px`));
desk.lists.forEach(l => say(`  ${l.frame.padEnd(26)} --pc-col ${String(l.col).padStart(7)}  cells ${l.cellW.join('/') || '-'} px`
  + `  title col ${l.titleW} px${l.overflow ? '   OVERFLOWS  <-- DEFECT' : ''}`));

await br.close();
say('\ndone');
