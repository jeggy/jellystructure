// The row-left round — the measurements REPORT.md states: smallest text, smallest target, every focused
// control inside the 96 px gutter, where ▶ stands, and the presses from ▶ to Audio & Subs.
// A prototype beside the round, as design/PROCESS.md allows. Run from the repo root:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-26-player-row-left/measure.mjs
// It writes no files. Contrast is not re-measured: every new face and ink here is a token the calm second
// pass measured (its REPORT.md § Contrast); what is new is position, not paint.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';

const BASE = 'file:///work/design/incoming/2026-12-26-player-row-left/frames.html';
const SELF_HOSTED = { 'Space Grotesk': 'space-grotesk.woff2', 'Sora': 'sora.woff2', 'JetBrains Mono': 'jetbrains-mono.woff2' };
async function localFonts(page) {
  await page.route(url => !/^(file|data|blob|about):/.test(url.href), route => {
    const url = new URL(route.request().url());
    if (url.origin !== 'https://fonts.googleapis.com' || url.pathname !== '/css2') return route.abort();
    const css = [];
    for (const spec of url.searchParams.getAll('family')) {
      const [family, axes = ''] = spec.split(':'), file = SELF_HOSTED[family], m = /^wght@(.+)$/.exec(axes);
      if (!file) return route.abort();
      for (const w of m ? m[1].split(';') : ['400']) css.push(`@font-face { font-family: '${family}'; font-style: normal; font-weight: ${w.replace('..', ' ')}; font-display: swap; src: url('file:///work/design/app/fonts/${file}') format('woff2'); }`);
    }
    return route.fulfill({ status: 200, contentType: 'text/css', body: css.join('\n') });
  });
}

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
await localFonts(page);
await page.goto(BASE);
await page.evaluate(() => document.fonts.ready);
await page.addStyleTag({ content: '* { transition: none !important; }' });
const rows = await page.evaluate(() => {
  const out = [];
  document.querySelectorAll('.pd-frame').forEach(fr => {
    const F = fr.getBoundingClientRect();
    const r = { id: fr.id, minText: 999, minTextWhat: '', minTarget: null, outside: [], play: null, presses: null };
    fr.querySelectorAll('*').forEach(el => {
      const cs = getComputedStyle(el);
      if (cs.display === 'none' || cs.visibility === 'hidden' || +cs.opacity === 0) return;
      let shown = true; for (let p = el; p && p !== fr; p = p.parentElement) if (+getComputedStyle(p).opacity === 0) { shown = false; break; }
      if (!shown) return;
      const own = [...el.childNodes].some(n => n.nodeType === 3 && n.textContent.trim());
      if (own) { const fs = parseFloat(cs.fontSize); if (fs < r.minText) { r.minText = fs; r.minTextWhat = el.textContent.trim().slice(0, 24); } }
    });
    const fx = [...fr.querySelectorAll('.pd-trans .fx, .pr-rail .card')].filter(e => +getComputedStyle(e.closest('.cp') || e).opacity !== 0);
    fx.forEach(e => { const b = e.getBoundingClientRect(); const a = b.width * b.height;
      if (!r.minTarget || a < r.minTarget.a) r.minTarget = { a, w: Math.round(b.width), h: Math.round(b.height), what: e.dataset.f }; });
    fr.querySelectorAll('.focused').forEach(e => { const b = e.getBoundingClientRect();
      if (b.left - F.left < 96 - 0.5 || F.right - b.right < 96 - 0.5) r.outside.push(e.dataset.f + ' ' + Math.round(b.left - F.left) + '..' + Math.round(b.right - F.left)); });
    const pl = fr.querySelector('.pd-trans .pd-play');
    if (pl) { const b = pl.getBoundingClientRect(); r.play = Math.round((b.left + b.right) / 2 - F.left);
      const order = [...fr.querySelectorAll('.pd-trans .fx')].sort((a, b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left).map(e => e.dataset.f);
      r.order = order.join(' ');
      r.presses = order.indexOf('tracks') - order.indexOf('play') + 1; }
    out.push(r);
  });
  return out;
});
for (const r of rows) console.log([r.id, 'text ' + r.minText + 'px (' + r.minTextWhat + ')', r.minTarget ? 'target ' + r.minTarget.w + 'x' + r.minTarget.h + ' ' + r.minTarget.what : '', r.play != null ? '▶ x=' + r.play : '', r.order ? 'row: ' + r.order : '', r.presses != null ? 'presses ▶→A&S: ' + r.presses + ' (Right ×' + (r.presses - 1) + ', OK)' : '', r.outside.length ? 'OUTSIDE GUTTER: ' + r.outside.join(', ') : 'in gutter'].filter(Boolean).join(' | '));
await browser.close();
