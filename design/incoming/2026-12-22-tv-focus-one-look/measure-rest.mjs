// The narrow redraw (2026-12-28) — prints, per `rest` frame, where each hero button sits (frame px), so
// the contrast of the label on the secondary's resting fill can be read off the rendered PNG itself:
// the fill there is the button's translucent `text` over the backdrop AND the shipped scrims, which only
// the picture composites. Run as measure.mjs, from the repo root; stdout is JSON.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
/* the fonts the render uses: render-design.mjs answers the Google Fonts @import from design/app/fonts/, so
   this does too, or every width below would be a fallback font's */
const FONTS = { 'Space Grotesk': 'space-grotesk', 'Sora': 'sora', 'JetBrains Mono': 'jetbrains-mono' };
const sheet = Object.entries(FONTS).map(([f, n]) => `@font-face { font-family: '${f}'; font-weight: 100 900; src: url('file:///work/design/app/fonts/${n}.woff2') format('woff2'); }`).join('\n');
await page.route(u => !/^(file|data|blob|about):/.test(u.href), r => new URL(r.request().url()).origin === 'https://fonts.googleapis.com'
  ? r.fulfill({ status: 200, contentType: 'text/css', body: sheet }) : r.abort());
await page.goto('file:///work/design/incoming/2026-12-22-tv-focus-one-look/frames.html?set=rest');
await page.evaluate(() => document.fonts.ready);
const out = await page.evaluate(() => {
  const S = window.FO, r = {};
  document.querySelectorAll('.fo-frame').forEach(fr => {
    const fb = fr.getBoundingClientRect(), sp = S.FRAMES.find(f => f.id === fr.id);
    r[fr.id] = { skin: sp.skin, text: S.THEMES[sp.skin].text, bg: S.THEMES[sp.skin].bg, rest: sp.rest || S.REST_PICK, floor: !!sp.floor, btns: [] };
    fr.querySelectorAll('.fo-btn').forEach(b => {
      const x = b.getBoundingClientRect();
      r[fr.id].btns.push({ name: b.dataset.f, kind: b.classList.contains('sec') ? 'sec' : 'pri', focused: b.classList.contains('focused'),
        x: x.left - fb.left, y: x.top - fb.top, w: x.width, h: x.height, minText: parseFloat(getComputedStyle(b).fontSize) });
    });
  });
  return r;
});
console.log(JSON.stringify(out));
await browser.close();
