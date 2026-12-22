// TV focus, one look — measures what the report states: the smallest text and the smallest focus
// target in the DOM of every screen frame, and every contrast pair of the rule, per theme, computed
// from the same fo-data.js the pictures are drawn from (composited where a fill is translucent).
// Run from the repo root with the repo's own Playwright, in Docker (as motion.mjs), and read stdout:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" --network none \
//     mcr.microsoft.com/playwright:v1.45.0-noble node design/incoming/2026-12-22-tv-focus-one-look/measure.mjs
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
const BASE = 'file:///work/design/incoming/2026-12-22-tv-focus-one-look/frames.html?set=screen';
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1920, height: 1200 } });
await page.route(u => !/^(file|data|blob|about):/.test(u.href), r => r.abort());
await page.goto(BASE);
await page.evaluate(() => document.fonts.ready);
const out = await page.evaluate(() => {
  const S = window.FO;
  /* ---- sizes from the DOM ---- */
  let minText = { px: 1e9 }, minTarget = { w: 1e9, h: 1e9 };
  document.querySelectorAll('.fo-frame').forEach(fr => {
    const fb = fr.getBoundingClientRect();
    const walker = document.createTreeWalker(fr, NodeFilter.SHOW_TEXT);
    let n;
    while ((n = walker.nextNode())) {
      if (!n.textContent.trim()) continue;
      const el = n.parentElement, cs = getComputedStyle(el), r = el.getBoundingClientRect();
      if (cs.display === 'none' || cs.visibility === 'hidden' || r.width === 0 || r.bottom < fb.top || r.top > fb.bottom) continue;
      const z = parseFloat(cs.zoom || 1), px = parseFloat(cs.fontSize) * z;
      if (px < minText.px) minText = { px, text: n.textContent.trim().slice(0, 40), frame: fr.id };
    }
    fr.querySelectorAll('.f').forEach(el => {
      const r = el.getBoundingClientRect();
      if (r.width && r.height && r.right > fb.left && r.left < fb.right && r.bottom > fb.top && r.top < fb.bottom && Math.min(r.width, r.height) < Math.min(minTarget.w, minTarget.h))
        minTarget = { w: Math.round(r.width), h: Math.round(r.height), what: el.className.split(' ').slice(0, 2).join(' '), frame: fr.id };
    });
  });
  /* ---- contrast ---- */
  const hex = h => [1, 3, 5].map(i => parseInt(h.substr(i, 2), 16));
  const lin = c => { c /= 255; return c <= .03928 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); };
  const L = rgb => .2126 * lin(rgb[0]) + .7152 * lin(rgb[1]) + .0722 * lin(rgb[2]);
  const over = (fg, a, bg) => fg.map((v, i) => Math.round(v * a + bg[i] * (1 - a)));
  const cr = (a, b) => { const x = L(a), y = L(b); return Math.round(((Math.max(x, y) + .05) / (Math.min(x, y) + .05)) * 100) / 100; };
  const ink = hex('#0a0c13');
  const nearWhite = hex('#ebe7dd'), nearBlack = hex('#08090b');
  const rows = {};
  Object.keys(S.THEMES).forEach(k => {
    const c = S.THEMES[k], bg = hex(c.bg), face = hex(c.text), sv = hex(c.sv), dim = hex(c.accentDim), soft = hex(c.soft);
    rows[k] = {
      'face vs page': cr(face, bg),
      'face vs chip at rest (surfaceVariant)': cr(face, sv),
      'face vs selected rest (accentDim)': cr(face, dim),
      'face vs secondary at rest (page)': cr(face, bg),
      'face vs danger at rest #e0393a': cr(face, hex('#e0393a')),
      'face vs logo plate at rest #7e818c': cr(face, hex('#7e818c')),
      'logo ink #1b1e2b on plate at rest': cr(hex('#1b1e2b'), hex('#7e818c')),
      'dark label on face': cr(ink, face),
      'label 72 % on face (second line)': cr(over(ink, .72, face), face),
      'caret accentDim on face': cr(dim, face),
      'caret accent on face (the lean)': cr(hex(c.accent), face),
      'onAccentDim on accentDim (selected label)': cr(hex(c.onAccentDim), dim),
      'shipped onAccentDim on accentDim': cr(hex(k === 'noir' ? '#08070a' : c.onAccentDim), dim),
      'shipped focused primary: onAccent on accent': cr(hex(c.onAccent), hex(c.accent)),
      'accent bar (selected tab) vs page': cr(hex(c.accent), bg),
      'secondary edge at rest (soft 40 %) vs page': cr(over(soft, .4, bg), bg),
      'a · white edge vs page': cr(face, bg),
      'a · white edge vs near-white poster': cr(face, nearWhite),
      'a · white edge vs near-black poster': cr(face, nearBlack),
      'b · plate vs page': cr(face, bg),
      'b · plate text': cr(ink, face),
      'b · near-white poster vs page (the grown silhouette)': cr(nearWhite, bg),
      'b · near-black poster vs page': cr(nearBlack, bg),
      'guide: face vs airing-now cell (accentDim)': cr(face, dim),
      'guide: face vs cell at rest': cr(face, sv)
    };
  });
  return { minText, minTarget, contrast: rows };
});
console.log(JSON.stringify(out, null, 1));
await browser.close();
