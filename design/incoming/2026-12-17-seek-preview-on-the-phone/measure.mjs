// The seek tile on the phone — the measurements REPORT.md states.
//
// scripts/render-design.sh made every PNG; it does not measure. This prototype sits beside the round as
// design/PROCESS.md allows. Run from the repo root with the repo's own Playwright, in Docker:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-17-seek-preview-on-the-phone/measure.mjs
// It writes no files.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';

const URL = 'file:///work/design/incoming/2026-12-17-seek-preview-on-the-phone/frames.html';

const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
const lum = ([r, g, b]) => 0.2126 * lin(r / 255) + 0.7152 * lin(g / 255) + 0.0722 * lin(b / 255);
const ratio = (f, b) => { const x = lum(f) + 0.05, y = lum(b) + 0.05; return (x > y ? x / y : y / x).toFixed(2); };
const parse = s => { const m = String(s).match(/[\d.]+/g).map(Number); return { rgb: m.slice(0, 3), a: m.length > 3 ? m[3] : 1 }; };
const over = (f, b) => f.rgb.map((c, i) => c * f.a + b[i] * (1 - f.a));
const WHITE = [255, 255, 255], BLACK = [0, 0, 0];

const browser = await chromium.launch();
for (const skin of [null, 'daylight', 'noir']) {
  const page = await browser.newPage();
  await page.goto(URL + (skin ? '?skin=' + skin : ''));
  await page.evaluate(() => document.fonts.ready);
  const m = await page.evaluate(() => {
    const cs = e => getComputedStyle(e);
    const bub = document.querySelector('.mp-trick .mp-bub');
    const shot = document.querySelector('.mp-trick .shot');
    const spn = document.querySelector('.spn');
    const rem = document.querySelector('.rc-rem');
    let smallest = 99, who = '';
    document.querySelectorAll('.mp-trick *, .skw *').forEach(e => {
      if (!e.childNodes.length || ![...e.childNodes].some(n => n.nodeType === 3 && n.textContent.trim())) return;
      const f = parseFloat(cs(e).fontSize); if (f < smallest) { smallest = f; who = e.className; }
    });
    const tiles = [...document.querySelectorAll('.mp-trick .shot')].map(s => { const r = s.getBoundingClientRect(); return Math.round(r.width) + 'x' + Math.round(r.height); });
    return {
      bubColor: cs(bub).color, bubBg: cs(bub).backgroundColor, bubSize: cs(bub).fontSize,
      edge: cs(shot).borderTopColor, spin: spn ? cs(spn).borderTopColor : null,
      remoteBg: rem ? cs(rem).backgroundColor : null, smallest, who, tiles: [...new Set(tiles)]
    };
  });
  const bubBgOnWhite = over(parse(m.bubBg), WHITE), bubBgOnBlack = over(parse(m.bubBg), BLACK);
  const fg = parse(m.bubColor).rgb;
  const remBg = m.remoteBg ? parse(m.remoteBg).rgb : null;
  console.log(`\n== ${skin || 'aurora'} ==`);
  console.log(`tile sizes drawn: ${m.tiles.join(', ')}`);
  console.log(`bubble time ${m.bubSize} ${m.bubColor} on ${m.bubBg}: ${ratio(fg, bubBgOnBlack)}:1 over black video, ${ratio(fg, bubBgOnWhite)}:1 over white video`);
  console.log(`tile edge ${m.edge}: ${ratio(over(parse(m.edge), [10, 12, 19]), [10, 12, 19])}:1 on the player's dark ground` +
    (remBg ? `, ${ratio(over(parse(m.edge), remBg), remBg)}:1 on the remote's ${m.remoteBg}` : ''));
  if (m.spin) console.log(`spinner ${m.spin} on #0a0c13: ${ratio(parse(m.spin).rgb, [10, 12, 19])}:1`);
  console.log(`smallest text in the tile and bar: ${m.smallest}px (${m.who})`);
  await page.close();
}
await browser.close();
