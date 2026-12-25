// A focus mark on the TV hero — photographs motion.html one frame at a time.
//
// scripts/render-design.sh makes stills; it has no clock. This prototype sits beside the round as
// design/PROCESS.md allows (shape taken from the 2026-12-22 TV focus round). motion.html draws every
// frame from a clock this script sets (HFMotion.seek), 12.5 times a second of clip time, so a clip
// is exact whatever the machine is doing.
//
// Run from the repo root with the repo's own Playwright, in Docker, writing into the task's scratch:
//   mkdir -p /var/tmp/deb10732/motion && docker run --rm -v "$PWD":/work -w /work \
//     -v /var/tmp/deb10732/motion:/out -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-25-tv-hero-focus-mark/motion.mjs
// Then on the host (whole screen at half size, and the dots at 1:1):
//   ffmpeg -framerate 12.5 -i /var/tmp/deb10732/motion/a/f-%04d.png -vf "crop=1920:1080:0:60,scale=960:-1:flags=lanczos" \
//     -loop 0 -c:v libwebp -q:v 80 tv-hero-focus-mark-motion-a.webp
//   ffmpeg -framerate 12.5 -i /var/tmp/deb10732/motion/a/f-%04d.png -vf "crop=480:200:1440:470" \
//     -loop 0 -c:v libwebp -q:v 85 tv-hero-focus-mark-motion-a-dots.webp
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { mkdirSync } from 'node:fs';

const BASE = 'file:///work/design/incoming/2026-12-25-tv-hero-focus-mark/motion.html';
const OUT = '/out';
const FPS = 12.5;
const OPT = process.argv[2] || 'a';

/* the Google Fonts @import of design/ravilo/ravilo.css, answered from design/app/fonts/ as
   scripts/render-design.mjs answers it; everything else off this machine is refused */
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
const page = await browser.newPage({ viewport: { width: 1920, height: 1140 } });
await localFonts(page);
await page.goto(`${BASE}?capture=1&o=${OPT}`);
await page.evaluate(() => document.fonts.ready);
const dur = await page.evaluate(() => window.HFMotion.dur);
const dir = `${OUT}/${OPT}`;
mkdirSync(dir, { recursive: true });
const n = Math.round(dur / 1000 * FPS);
for (let i = 0; i <= n; i++) {
  await page.evaluate(T => window.HFMotion.seek(T), i * 1000 / FPS);
  await page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
  await page.screenshot({ path: `${dir}/f-${String(i).padStart(4, '0')}.png` });
}
console.log(`${OPT}: ${n + 1} frames, ${(dur / 1000).toFixed(1)} s → ${dir}`);
await browser.close();
