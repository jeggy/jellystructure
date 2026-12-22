// TV focus, one look — photographs motion.html one frame at a time.
//
// scripts/render-design.sh makes stills; it has no clock. This prototype sits beside the round as
// design/PROCESS.md allows. It does not record the screen: motion.html pauses every CSS transition
// the moment it starts and this script sets the clock itself (FOMotion.seek), 25 times a second of
// clip time, and photographs each frame. So a clip is exact to the millisecond whatever the machine
// is doing, and running it twice gives the same pictures.
//
// Run from the repo root with the repo's own Playwright, in Docker, with a scratch directory for the
// frames (nothing is written into the repository):
//   mkdir -p /tmp/fo-motion && docker run --rm -v "$PWD":/work -w /work -v /tmp/fo-motion:/out \
//     -v ~/.cache/ms-playwright:/ms-playwright-host -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host \
//     -e HOME=/tmp --user "$(id -u):$(id -g)" --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-22-tv-focus-one-look/motion.mjs [clip …]
// It writes /out/<clip>/f-0000.png … and /out/<clip>/keys.txt (the frames the report's strips show).
// The clips are then put together on the host, at half size:
//   ffmpeg -framerate 25 -i /tmp/fo-motion/<clip>/f-%04d.png -vf scale=960:-1:flags=lanczos \
//     -loop 0 -c:v libwebp -q:v 80 tv-focus-motion-<clip>.webp
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { mkdirSync, writeFileSync } from 'node:fs';

const BASE = 'file:///work/design/incoming/2026-12-22-tv-focus-one-look/motion.html';
const OUT = process.env.FO_OUT || '/out';
const FPS = 25;
const want = process.argv.slice(2);
const CLIPS = (want.length ? want : ['posters', 'posters-a', 'settings']);
const REDUCED = process.env.FO_REDUCED === '1';

/* the Google Fonts @import of design/ravilo/ravilo.css, answered from design/app/fonts/ exactly as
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
for (const clip of CLIPS) {
  const page = await browser.newPage({ viewport: { width: 1920, height: 1200 } });
  await localFonts(page);
  const [cid, pic] = clip.split('-');
  await page.goto(`${BASE}?clip=${cid}${pic ? '&pic=' + pic : ''}&capture=1${REDUCED ? '&reduced=1' : ''}`);
  await page.evaluate(() => document.fonts.ready);
  await page.evaluate(() => window.FOMotion.ready);
  await page.waitForTimeout(200);
  await page.evaluate(() => window.FOMotion.restart());
  const { dur, keys } = await page.evaluate(() => ({ dur: window.FOMotion.dur, keys: window.FOMotion.keys }));
  const dir = `${OUT}/${clip}${REDUCED ? '-reduced' : ''}`;
  mkdirSync(dir, { recursive: true });
  const n = Math.round(dur / 1000 * FPS);
  let most = 0;
  for (let i = 0; i <= n; i++) {
    const running = await page.evaluate(T => window.FOMotion.seek(T), i * 1000 / FPS);
    most = Math.max(most, running);
    /* two frames, or a scaled focused face can be missing from the capture */
    await page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
    await page.screenshot({ path: `${dir}/f-${String(i).padStart(4, '0')}.png` });
  }
  writeFileSync(`${dir}/keys.txt`, keys.map(ms => `f-${String(Math.round(ms / 1000 * FPS)).padStart(4, '0')}.png`).join('\n') + '\n');
  console.log(`${clip}${REDUCED ? ' (reduced)' : ''}: ${n + 1} frames, ${(dur / 1000).toFixed(1)} s, at most ${most} transitions running at once → ${dir}`);
  await page.close();
}
await browser.close();
