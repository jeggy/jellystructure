// Home and the navigation on the TV, three directions — the measurements REPORT.md states.
//
// scripts/render-design.sh made every PNG; it does not measure. This prototype sits beside the round as
// design/PROCESS.md allows. Run from the repo root with the repo's own Playwright, in Docker:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2027-01-01-home-and-navigation-directions/measure.mjs
// It writes no files. The Google Fonts @import is answered from design/app/fonts/, as render-design.sh does.
//
// SIZES come from the DOM (getBoundingClientRect, computed font-size), at 100 % and at Screen scale 85 %.
// CONTRAST: each frame is photographed with every text run unpainted, and the pixels under each run are read
// back; the figure is the WORST pixel under it (text-shadow never counted). The design notes (.note) are not UI
// and are skipped. The focus face is read the same way: its fill against the worst pixel in a 6 px band outside.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { readFileSync } from 'node:fs';

const DIR = 'file:///work/design/incoming/2027-01-01-home-and-navigation-directions/frames.html';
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

async function open(q) {
  const page = await ctx.newPage();
  await page.goto(DIR + q);
  await page.evaluate(() => document.fonts.ready);
  return page;
}

/* ---- sizes: the smallest text and the smallest focusable face, per frame ------------------------- */
async function sizes(page) {
  return page.evaluate(() => {
    const out = [];
    document.querySelectorAll('.fr').forEach(fr => {
      let minText = 1e9, minTextWhat = '', minTarget = 1e9, minTargetWhat = '';
      const z = fr.classList.contains('s85') ? 0.85 : 1;
      const B = fr.getBoundingClientRect();
      const off = r => !r.width || r.right < B.left || r.left > B.right || r.bottom < B.top || r.top > B.bottom;
      fr.querySelectorAll('*').forEach(el => {
        if (el.closest('.note')) return;
        const own = [...el.childNodes].some(n => n.nodeType === 3 && n.textContent.trim());
        if (own) {
          const r = el.getBoundingClientRect(); if (off(r)) return;
          const fs = parseFloat(getComputedStyle(el).fontSize) * z;
          if (fs < minText) { minText = fs; minTextWhat = el.className + ' "' + el.textContent.trim().slice(0, 24) + '"'; }
        }
        if (el.matches('.fx, .ht')) {
          const r = el.getBoundingClientRect(); if (off(r)) return;
          const s = Math.min(r.width, r.height);
          if (s < minTarget) { minTarget = s; minTargetWhat = el.className.replace(' focused', ''); }
        }
      });
      out.push({ id: fr.id, minText: +minText.toFixed(1), minTextWhat, minTarget: +minTarget.toFixed(0), minTargetWhat });
    });
    return out;
  });
}

/* ---- contrast: worst pixel under each run of text ------------------------------------------------ */
async function contrast(page, id) {
  const fr = page.locator('#' + id);
  await fr.scrollIntoViewIfNeeded();
  const runs = await page.evaluate(id => {
    const fr = document.getElementById(id), box = fr.getBoundingClientRect(), out = [];
    fr.querySelectorAll('*').forEach((el, i) => {
      if (el.closest('.note')) return;
      const tn = [...el.childNodes].find(n => n.nodeType === 3 && n.textContent.trim());
      if (!tn) return;
      const rg = document.createRange(); rg.selectNodeContents(tn);
      const r = rg.getBoundingClientRect();
      if (!r.width || r.right < box.left || r.left > box.right || r.bottom < box.top || r.top > box.bottom) return;
      const cs = getComputedStyle(el);
      if (cs.visibility === 'hidden' || +cs.opacity === 0) return;
      // only text that is on top where it is drawn (not a caption the bar covers)
      const hit = document.elementFromPoint(Math.min(box.right - 1, (r.left + r.right) / 2), Math.min(box.bottom - 1, (r.top + r.bottom) / 2));
      if (!hit || !(hit === el || el.contains(hit) || hit.contains(el))) return;
      out.push({ i, text: el.textContent.trim().slice(0, 28), cls: el.className, color: cs.color, fs: parseFloat(cs.fontSize),
        x: Math.max(0, r.left - box.left), y: Math.max(0, r.top - box.top), w: Math.min(r.width, box.right - r.left), h: Math.min(r.height, box.bottom - r.top) });
    });
    return out;
  }, id);
  // photograph the frame with its text unpainted
  await page.addStyleTag({ content: `#${id} *, #${id} *::before, #${id} *::after { color: transparent !important; text-shadow: none !important; transition: none !important; } #${id} svg { visibility: hidden; }` });
  const png = await fr.screenshot();
  const res = await page.evaluate(async ({ b64, runs }) => {
    const img = new Image(); img.src = 'data:image/png;base64,' + b64; await img.decode();
    const c = document.createElement('canvas'); c.width = img.width; c.height = img.height;
    const g = c.getContext('2d'); g.drawImage(img, 0, 0);
    const lin = v => { v /= 255; return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); };
    const L = (r, gg, b) => .2126 * lin(r) + .7152 * lin(gg) + .0722 * lin(b);
    return runs.map(r => {
      const m = r.color.match(/[\d.]+/g).map(Number), tl = L(m[0], m[1], m[2]);
      const d = g.getImageData(Math.round(r.x), Math.round(r.y), Math.max(1, Math.round(r.w)), Math.max(1, Math.round(r.h))).data;
      let worst = 1e9;
      for (let k = 0; k < d.length; k += 16) { const bl = L(d[k], d[k + 1], d[k + 2]); const cr = (Math.max(tl, bl) + .05) / (Math.min(tl, bl) + .05); if (cr < worst) worst = cr; }
      return { text: r.text, cls: r.cls, fs: r.fs, ratio: +worst.toFixed(2) };
    });
  }, { b64: png.toString('base64'), runs });
  return res.sort((a, b) => a.ratio - b.ratio);
}

const page = await open('?skip=scale-85');
const s100 = await sizes(page);
const p85 = await open('?has=scale-85&ts=1.088');
const s85 = await sizes(p85);
console.log('SIZES (stage px; 85 % frames scaled to the screen)');
[...s100, ...s85].forEach(r => console.log(`  ${r.id.padEnd(34)} text ${String(r.minText).padStart(5)}  ${r.minTextWhat.slice(0, 44).padEnd(44)} target ${String(r.minTarget).padStart(4)}  ${r.minTargetWhat}`));

const CONTRAST = ['today-T1-home-opened', 'A-01-home-opened', 'A-03-deep-fourth-row', 'A-11-noir', 'B-01-home-opened', 'B-04-nav-on-movies', 'B-11-noir',
  'C-01-home-opened', 'C-02-continue-second-tile', 'C-11-noir', 'C-14-backdrop-loading'];
console.log('\nCONTRAST (the five worst runs per frame, worst pixel under each)');
for (const id of CONTRAST) {
  const p = await open('?has=' + id);
  const r = await contrast(p, id);
  console.log('  ' + id);
  r.slice(0, 5).forEach(x => console.log(`      ${String(x.ratio).padStart(6)} : 1   ${String(x.fs).padStart(4)} px  ${x.cls.slice(0, 18).padEnd(18)} "${x.text}"`));
  await p.close();
}

/* ---- the focus face against its page, and the picture edge against the picture ------------------- */
const F = await open('?skip=scale-85');
const faces = await F.evaluate(() => {
  const lin = v => { v /= 255; return v <= .04045 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); };
  const hex = h => [1, 3, 5].map(i => parseInt(h.substr(i, 2), 16));
  const L = c => .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2]);
  const R = (a, b) => { const x = L(hex(a)) + .05, y = L(hex(b)) + .05; return +(Math.max(x, y) / Math.min(x, y)).toFixed(2); };
  const S = window.HN.SKIN, out = {};
  Object.keys(S).forEach(k => {
    const s = S[k], bg = k === 'aurora' ? '#0a0c13' : '#080807';
    out[k] = { 'label #0a0c13 on the face': R('#0a0c13', s.ring), 'face vs page': R(s.ring, bg), 'face vs dim accent (selected)': R(s.ring, s.dim),
      'white on dim accent': R('#ffffff', s.dim), 'rest-soft on page ≈ #2a2c33': R('#2a2c33', bg) };
  });
  return out;
});
console.log('\nFOCUS AND RESTING FILLS (token maths)');
console.log(JSON.stringify(faces, null, 2));
await browser.close();
