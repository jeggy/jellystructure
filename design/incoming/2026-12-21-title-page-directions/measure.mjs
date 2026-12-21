// The film and series page on the TV, three directions — the measurements REPORT.md states.
//
// scripts/render-design.sh made every PNG; it does not measure. This prototype sits beside the round as
// design/PROCESS.md allows. Run from the repo root with the repo's own Playwright, in Docker:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-21-title-page-directions/measure.mjs
// It writes no files. Off-host requests (the Google Fonts @import) are answered from design/app/fonts/,
// as render-design.sh does, so the text is measured in the families it is drawn in.
//
// HOW A CONTRAST IS READ. Text over a backdrop has no one background. Each frame is photographed with
// its text not painted, and every pixel under each run of text is read back: the figure is the WORST
// pixel under it. A text-shadow is never counted. The focus face is read the same way: the focused
// control's fill against the worst pixel in a 6 px band just outside it.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { readFileSync } from 'node:fs';

const BASE = 'file:///work/design/incoming/2026-12-21-title-page-directions/frames.html';
const FONTS = { 'Space Grotesk': 'SpaceGrotesk', 'Sora': 'Sora', 'JetBrains Mono': 'JetBrainsMono' };

const browser = await chromium.launch();
const ctx = await browser.newContext({ viewport: { width: 1920, height: 1080 } });
await ctx.route('**/*', route => {
  const u = route.request().url();
  if (u.startsWith('file://')) return route.continue();
  if (u.includes('fonts.googleapis.com')) {
    const css = Object.entries(FONTS).map(([fam, file]) => {
      const p = `/work/design/app/fonts/${file}.woff2`;
      try { readFileSync(p); return `@font-face{font-family:'${fam}';src:url(file://${p}) format('woff2');font-weight:100 900;}`; } catch { return ''; }
    }).join('');
    return route.fulfill({ status: 200, contentType: 'text/css', body: css });
  }
  return route.abort();
});
const page = await ctx.newPage();
await page.goto(BASE);
await page.evaluate(() => document.fonts.ready);

/* every frame, plus state 1 of each direction in midnight — drawn here only to be measured */
await page.evaluate(() => {
  const K = window.TPKit, S = window.TP, extra = [];
  ['A', 'B', 'C'].forEach(d => extra.push({ id: d + '-01m-midnight', dir: d, t: S.SERIES, focus: 'primary', skin: 'midnight' }));
  document.getElementById('frames').insertAdjacentHTML('beforeend', extra.map(f => K.frame(f)).join(''));
});
const ids = await page.$$eval('.tp-frame', fs => fs.map(f => f.id));

const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
const lum = p => 0.2126 * lin(p[0] / 255) + 0.7152 * lin(p[1] / 255) + 0.0722 * lin(p[2] / 255);
const ratio = (f, b) => { const x = lum(f) + 0.05, y = lum(b) + 0.05; return x > y ? x / y : y / x; };

const rows = [];
for (const id of ids) {
  const el = await page.$('#' + id);
  await el.scrollIntoViewIfNeeded();
  /* what the frame holds */
  const info = await el.evaluate(f => {
    const fr = f.getBoundingClientRect(), out = { text: [], targets: [], focus: [], gutter: [] };
    const vis = e => { const s = getComputedStyle(e); return s.visibility !== 'hidden' && s.display !== 'none' && +s.opacity > 0.05; };
    const w = document.createTreeWalker(f, NodeFilter.SHOW_TEXT);
    for (let n; (n = w.nextNode());) {
      if (!n.textContent.trim()) continue;
      const e = n.parentElement; if (!vis(e)) continue;
      let o = e, hidden = false; while (o && o !== f) { if (!vis(o)) { hidden = true; break; } o = o.parentElement; }
      if (hidden) continue;
      const r = document.createRange(); r.selectNodeContents(n);
      const rs = [...r.getClientRects()].filter(q => q.width > 1 && q.bottom > fr.top && q.top < fr.bottom && q.left < fr.right && q.right > fr.left);
      if (!rs.length) continue;
      const s = getComputedStyle(e);
      /* the size as drawn: a focused control's scale is counted out, the font is what is set */
      out.text.push({ t: n.textContent.trim().slice(0, 40), px: parseFloat(s.fontSize), top: !!e.closest('.tp-top'), cls: (e.className || e.tagName) + '',
        color: s.color, rects: rs.map(q => ({ x: q.left - fr.left, y: q.top - fr.top, w: q.width, h: q.height })) });
    }
    f.querySelectorAll('.fx').forEach(e => {
      if (!vis(e)) return;
      let o = e, hidden = false; while (o && o !== f) { if (!vis(o)) { hidden = true; break; } o = o.parentElement; }
      if (hidden) return;
      const q = e.getBoundingClientRect(); if (q.right < fr.left || q.left > fr.right || q.bottom < fr.top || q.top > fr.bottom) return;
      const onScreen = q.right <= fr.right && q.bottom <= fr.bottom;
      const sc = e.classList.contains('focused') ? (new DOMMatrix(getComputedStyle(e).transform)).a || 1 : 1;
      out.targets.push({ cls: e.className, w: q.width / sc, h: q.height / sc, onScreen });
      if (e.classList.contains('focused')) {
        out.focus.push({ cls: e.className, x: q.left - fr.left, y: q.top - fr.top, w: q.width, h: q.height, bg: getComputedStyle(e).backgroundColor });
        if (q.left - fr.left < 96 - 0.5 - q.width * 0.03 || q.right - fr.left > 1824 + 0.5 + q.width * 0.03) out.gutter.push(e.className + ' ' + Math.round(q.left - fr.left) + '–' + Math.round(q.right - fr.left));
      }
    });
    f.querySelectorAll('.tp-panel').forEach(p => { const q = p.getBoundingClientRect(); if (q.left - fr.left < 96 || q.right - fr.left > 1824) out.gutter.push('panel ' + Math.round(q.left - fr.left) + '–' + Math.round(q.right - fr.left)); });
    return out;
  });
  /* the frame with no text painted, for the worst pixel under each run */
  await page.addStyleTag({ content: '#' + id + ' * { -webkit-text-fill-color: transparent !important; text-shadow: none !important; } #' + id + ' svg { visibility: hidden !important; }' });
  const shot = await el.screenshot();
  await page.evaluate(id => { const s = [...document.querySelectorAll('style')].pop(); s.remove(); }, id);
  const px = await page.evaluate(async ({ b64, items, focus }) => {
    const img = new Image(); img.src = 'data:image/png;base64,' + b64; await img.decode();
    const c = document.createElement('canvas'); c.width = img.width; c.height = img.height;
    const x = c.getContext('2d', { willReadFrequently: true }); x.drawImage(img, 0, 0);
    const d = x.getImageData(0, 0, c.width, c.height), W = d.width, H = d.height;
    const at = (a, b) => { a = Math.max(0, Math.min(W - 1, Math.round(a))); b = Math.max(0, Math.min(H - 1, Math.round(b))); const i = (b * W + a) * 4; return [d.data[i], d.data[i + 1], d.data[i + 2]]; };
    const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
    const lum = p => 0.2126 * lin(p[0] / 255) + 0.7152 * lin(p[1] / 255) + 0.0722 * lin(p[2] / 255);
    const ratio = (f, g) => { const a = lum(f) + 0.05, b = lum(g) + 0.05; return a > b ? a / b : b / a; };
    const text = items.map(it => {
      const m = it.color.match(/[\d.]+/g).map(Number), ink = m.slice(0, 3), al = m.length > 3 ? m[3] : 1;
      let worst = 99;
      for (const r of it.rects) for (let y = r.y + r.h * 0.2; y < r.y + r.h * 0.8; y += 2) for (let xx = r.x; xx < r.x + r.w; xx += 2) {
        const g = at(xx, y), f = ink.map((v, i) => v * al + g[i] * (1 - al)), k = ratio(f, g); if (k < worst) worst = k;
      }
      return worst;
    });
    const foc = focus.map(fc => {
      const m = fc.bg.match(/[\d.]+/g).map(Number).slice(0, 3); let worst = 99;
      for (let t = 0; t < 1; t += 0.02) for (const [a, b] of [[fc.x + fc.w * t, fc.y - 6], [fc.x + fc.w * t, fc.y + fc.h + 6], [fc.x - 6, fc.y + fc.h * t], [fc.x + fc.w + 6, fc.y + fc.h * t]]) { const k = ratio(m, at(a, b)); if (k < worst) worst = k; }
      return worst;
    });
    return { text, foc };
  }, { b64: shot.toString('base64'), items: info.text, focus: info.focus });
  info.text.forEach((t, i) => { t.cr = px.text[i]; });
  info.focus.forEach((f, i) => { f.cr = px.foc[i]; });
  rows.push({ id, ...info });
}

/* ---- report ---------------------------------------------------------------------------------- */
const dirOf = id => id.split('-')[0];
const f2 = n => n.toFixed(2);
for (const d of ['today', 'A', 'B', 'C']) {
  const R = rows.filter(r => dirOf(r.id) === d);
  const txt = R.flatMap(r => r.text.filter(t => !t.top).map(t => ({ ...t, id: r.id })));
  const minT = txt.reduce((a, b) => (b.px < a.px ? b : a));
  const small = [...new Set(txt.filter(t => t.px < 26).map(t => t.px + ' px · ' + t.cls.split(' ')[0] + ' "' + t.t + '"'))].sort();
  const tg = R.flatMap(r => r.targets.filter(t => t.onScreen).map(t => ({ ...t, id: r.id })));
  const minG = tg.length ? tg.reduce((a, b) => (Math.min(b.w, b.h) < Math.min(a.w, a.h) ? b : a)) : null;
  console.log(`\n## ${d}`);
  console.log(`smallest text (top bar excluded): ${minT.px} px — "${minT.t}" (${minT.cls}) in ${minT.id}`);
  console.log('text under 26 px, every distinct use:\n  ' + small.join('\n  '));
  if (minG) console.log(`smallest target: ${Math.round(minG.w)}×${Math.round(minG.h)} — ${minG.cls} in ${minG.id}`);
  const g = R.filter(r => r.gutter.length); console.log('outside the gutter: ' + (g.length ? g.map(r => r.id + ': ' + r.gutter.join(', ')).join('; ') : 'nothing'));
}
console.log('\n## contrast — the dimmest run of hero text per frame (worst pixel under it), and the focus face against what is around it');
for (const r of rows) {
  const t = r.text.filter(x => !x.top);
  if (!t.length) continue;
  const w = t.reduce((a, b) => (b.cr < a.cr ? b : a));
  const logo = t.filter(x => /tp-logo|tp-name/.test(x.cls) || (x.cls === 'I' || x.cls === 'B')).reduce((a, b) => (b.cr < a.cr ? b : a), { cr: 99 });
  const meta = t.filter(x => /pc|tp-meta/.test(x.cls)).reduce((a, b) => (b.cr < a.cr ? b : a), { cr: 99 });
  const fo = r.focus.map(f => f2(f.cr)).join(', ');
  console.log(`${r.id.padEnd(34)} dimmest ${f2(w.cr)} "${w.t}" (${w.px}px) · logo ${logo.cr < 99 ? f2(logo.cr) : '—'} · meta ${meta.cr < 99 ? f2(meta.cr) : '—'} · focus face vs surround ${fo || '—'}`);
}
await browser.close();
