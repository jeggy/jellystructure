// Round 5 of the film and series page — the measurements REPORT.md states (round 2's measure.mjs, re-pointed). A round prototype beside the
// round (design/PROCESS.md); render-design.sh made the PNGs, this only measures. From the repo root:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms -e PLAYWRIGHT_BROWSERS_PATH=/ms \
//     -e HOME=/tmp --user "$(id -u):$(id -g)" --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-26-title-page-tabs-next/measure.mjs
// It writes no files. The Google Fonts @import is answered from design/app/fonts/, as the render does.
//
// TEXT: the smallest font-size set in each frame (the TV top bar, drawn as shipped, is left out).
// TARGETS: every focusable (TV: .fx) or tappable (phone: the .ph-* controls), unscaled.
// GUTTER: every focused element and every panel must sit inside 96 … 1824 (TV).
// CONTRAST: each frame is photographed with its text not painted; the figure is the WORST pixel under
// each run of text. The focus face is its fill against the worst pixel in a 6 px band outside it.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { readFileSync } from 'node:fs';

const DIR = 'file:///work/design/incoming/2026-12-26-title-page-tabs-next/';
const FONTS = { 'Space Grotesk': 'space-grotesk', 'Sora': 'sora', 'JetBrains Mono': 'jetbrains-mono' };
const browser = await chromium.launch();

async function open(file, viewport, scale) {
  const ctx = await browser.newContext({ viewport, deviceScaleFactor: scale || 1 });
  await ctx.route('**/*', route => {
    const u = route.request().url();
    if (u.startsWith('file://')) return route.continue();
    if (u.includes('fonts.googleapis.com')) {
      const css = Object.entries(FONTS).map(([fam, f]) => `@font-face{font-family:'${fam}';src:url(file:///work/design/app/fonts/${f}.woff2) format('woff2');font-weight:100 900;}`).join('');
      return route.fulfill({ status: 200, contentType: 'text/css', body: css });
    }
    return route.abort();
  });
  const page = await ctx.newPage();
  await page.goto(DIR + file);
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(400);
  return page;
}

async function measure(page, frameSel, targetSel, tv) {
  const ids = await page.$$eval(frameSel, fs => fs.map(f => f.id));
  const rows = [];
  for (const id of ids) {
    const el = await page.$('#' + id);
    await el.scrollIntoViewIfNeeded();
    const info = await el.evaluate((f, a) => {
      const [targetSel, tv] = a, fr = f.getBoundingClientRect(), out = { text: [], targets: [], focus: [], gutter: [] };
      const shown = e => { for (let o = e; o && o !== f.parentElement; o = o.parentElement) { const s = getComputedStyle(o); if (s.display === 'none' || s.visibility === 'hidden' || +s.opacity < .05) return false; } return true; };
      const inFrame = q => q.right > fr.left && q.left < fr.right && q.bottom > fr.top && q.top < fr.bottom;
      const w = document.createTreeWalker(f, NodeFilter.SHOW_TEXT);
      for (let n; (n = w.nextNode());) {
        if (!n.textContent.trim()) continue;
        const e = n.parentElement; if (!shown(e) || e.closest('.tp-top, .ph-sb')) continue;
        const r = document.createRange(); r.selectNodeContents(n);
        const rs = [...r.getClientRects()].filter(q => q.width > 1 && inFrame(q));
        if (!rs.length) continue;
        const s = getComputedStyle(e);
        out.text.push({ t: n.textContent.trim().slice(0, 36), px: parseFloat(s.fontSize), cls: String(e.className || e.tagName).split(' ')[0], color: s.color,
          rects: rs.map(q => ({ x: q.left - fr.left, y: q.top - fr.top, w: q.width, h: q.height })) });
      }
      f.querySelectorAll(targetSel).forEach(e => {
        if (!shown(e)) return;
        const q = e.getBoundingClientRect(); if (!inFrame(q) || q.right > fr.right || q.bottom > fr.bottom || q.left < fr.left) return;
        const sc = e.classList.contains('focused') ? (new DOMMatrix(getComputedStyle(e).transform)).a || 1 : 1;
        out.targets.push({ cls: String(e.className).split(' ').slice(0, 2).join('.'), w: q.width / sc, h: q.height / sc });
        if (e.classList.contains('focused')) {
          out.focus.push({ x: q.left - fr.left, y: q.top - fr.top, w: q.width, h: q.height, bg: getComputedStyle(e).backgroundColor });
          if (tv && (q.left - fr.left < 95.5 || q.right - fr.left > fr.width - 95.5)) out.gutter.push(String(e.className).split(' ')[0] + ' ' + Math.round(q.left - fr.left) + '–' + Math.round(q.right - fr.left));
        }
      });
      if (tv) f.querySelectorAll('.tp-panel').forEach(p => { const q = p.getBoundingClientRect(); if (q.left - fr.left < 96 || q.right - fr.left > fr.width - 96) out.gutter.push('panel ' + Math.round(q.left - fr.left) + '–' + Math.round(q.right - fr.left)); });
      return out;
    }, [targetSel, tv]);
    await page.addStyleTag({ content: `#${id} * { -webkit-text-fill-color: transparent !important; text-shadow: none !important; } #${id} svg { visibility: hidden !important; }` });
    const shot = await el.screenshot();
    await page.evaluate(() => [...document.querySelectorAll('style')].pop().remove());
    const scale = await page.evaluate(() => devicePixelRatio);
    const px = await page.evaluate(async ({ b64, items, focus, scale }) => {
      const img = new Image(); img.src = 'data:image/png;base64,' + b64; await img.decode();
      const c = document.createElement('canvas'); c.width = img.width; c.height = img.height;
      const x = c.getContext('2d', { willReadFrequently: true }); x.drawImage(img, 0, 0);
      const d = x.getImageData(0, 0, c.width, c.height), W = d.width, H = d.height;
      const at = (a, b) => { a = Math.max(0, Math.min(W - 1, Math.round(a * scale))); b = Math.max(0, Math.min(H - 1, Math.round(b * scale))); const i = (b * W + a) * 4; return [d.data[i], d.data[i + 1], d.data[i + 2]]; };
      const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
      const lum = p => 0.2126 * lin(p[0] / 255) + 0.7152 * lin(p[1] / 255) + 0.0722 * lin(p[2] / 255);
      const ratio = (f, g) => { const a = lum(f) + 0.05, b = lum(g) + 0.05; return a > b ? a / b : b / a; };
      const text = items.map(it => {
        const m = it.color.match(/[\d.]+/g).map(Number), ink = m.slice(0, 3), al = m.length > 3 ? m[3] : 1;
        let worst = 99;
        for (const r of it.rects) for (let y = r.y + r.h * .2; y < r.y + r.h * .8; y += 2) for (let xx = r.x; xx < r.x + r.w; xx += 2) {
          const g = at(xx, y), f = ink.map((v, i) => v * al + g[i] * (1 - al)), k = ratio(f, g); if (k < worst) worst = k;
        }
        return worst;
      });
      const foc = focus.map(fc => {
        const m = fc.bg.match(/[\d.]+/g).map(Number).slice(0, 3); let worst = 99;
        for (let t = 0; t < 1; t += .02) for (const [a, b] of [[fc.x + fc.w * t, fc.y - 6], [fc.x + fc.w * t, fc.y + fc.h + 6], [fc.x - 6, fc.y + fc.h * t], [fc.x + fc.w + 6, fc.y + fc.h * t]]) { const k = ratio(m, at(a, b)); if (k < worst) worst = k; }
        return worst;
      });
      return { text, foc };
    }, { b64: shot.toString('base64'), items: info.text, focus: info.focus, scale });
    info.text.forEach((t, i) => { t.cr = px.text[i]; });
    info.focus.forEach((f, i) => { f.cr = px.foc[i]; });
    rows.push({ id, ...info });
  }
  return rows;
}

function report(title, rows, actFloor) {
  const f2 = n => n.toFixed(2);
  console.log(`\n## ${title}`);
  const txt = rows.flatMap(r => r.text.map(t => ({ ...t, id: r.id })));
  const minT = txt.reduce((a, b) => (b.px < a.px ? b : a));
  console.log(`smallest text: ${minT.px} px — "${minT.t}" (.${minT.cls}) in ${minT.id}`);
  console.log('under ' + actFloor + ' px, every distinct use:\n  ' + [...new Set(txt.filter(t => t.px < actFloor).map(t => t.px + ' px · .' + t.cls + ' "' + t.t + '"'))].sort().join('\n  '));
  const tg = rows.flatMap(r => r.targets.map(t => ({ ...t, id: r.id })));
  const minG = tg.reduce((a, b) => (Math.min(b.w, b.h) < Math.min(a.w, a.h) ? b : a));
  console.log(`smallest target: ${Math.round(minG.w)}×${Math.round(minG.h)} — .${minG.cls} in ${minG.id}`);
  const g = rows.filter(r => r.gutter.length); console.log('outside the gutter: ' + (g.length ? g.map(r => r.id + ': ' + r.gutter.join(', ')).join('; ') : 'nothing'));
  console.log('contrast — the dimmest run of text per frame (worst pixel under it); focus face vs its surround');
  for (const r of rows) {
    const w = r.text.reduce((a, b) => (b.cr < a.cr ? b : a));
    /* the small-text figure: under the large-text line (TV 48 px, phone 24 px), and not text a panel
       or a sheet covers (a covered run reads ~1.0 because its own pixels are the panel's) */
    const big = actFloor > 13 ? 48 : 24, sm = r.text.filter(x => x.px < big && x.cr > 1.3);
    const ws = sm.length ? sm.reduce((a, b) => (b.cr < a.cr ? b : a)) : null;
    console.log(`  ${r.id.padEnd(38)} dimmest ${f2(w.cr)} "${w.t}" (.${w.cls}, ${w.px}px) · small text ${ws ? f2(ws.cr) + ' "' + ws.t + '" (.' + ws.cls + ', ' + ws.px + 'px)' : '—'} · focus ${r.focus.map(f => f2(f.cr)).join(', ') || '—'}`);
  }
}

let p = await open('frames.html', { width: 1920, height: 1080 });
report('TV (aurora, one noir) and the computer (2 px per dp)', await measure(p, '#frames > .tp-frame', '.fx', true), 26);
p = await open('frames-floor.html', { width: 1920, height: 1080 });
report('The Samsung floor', await measure(p, '#frames > .tp-frame', '.fx', true), 26);
p = await open('frames-phone.html', { width: 412, height: 915 }, 2);
await p.waitForSelector('body[data-fit]');
report('The phone (dp)', await measure(p, '.ph-frame[id^="phone-"]', '.ph-pri, .pr-ib, .ph-tab, .ph-pill, .ph-icb, .ph-tog, .ph-edl, .ph-det .chip, .tn-pp, .tn-cr, .tn-er .top', false), 13);
/* §2: where the tab row lands on the phone's first screen (915 dp), and what of the tab is above the fold */
const fold = await p.$$eval('.ph-frame[id^="phone-flags"], .ph-frame[id^="phone-p1-01"]', fs => fs.map(f => {
  const b = f.getBoundingClientRect(), t = f.querySelector('.ph-tabs').getBoundingClientRect(), fl = f.querySelector('.tn-pfline, .tn-flags');
  const first = f.querySelector('.ph-sline, .ph-det .dl, .tn-er, .ph-col');
  const fr = first ? first.getBoundingClientRect() : null;
  return `${f.id}: tab row ${Math.round(t.top - b.top)}–${Math.round(t.bottom - b.top)} dp; flags line ${fl ? Math.round(fl.getBoundingClientRect().height) + ' dp tall' : 'none'}; first item of the tab at ${fr ? Math.round(fr.top - b.top) : '—'} dp`;
}));
console.log('\n## The phone: the tab row on the first screen (915 dp)\n  ' + fold.join('\n  '));
await browser.close();
