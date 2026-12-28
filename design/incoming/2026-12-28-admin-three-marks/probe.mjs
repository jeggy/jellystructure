/* probe.mjs — the round's measurements, from the DOM (PROCESS.md: measure the DOM, not the pixels).
   A prototype beside the round it measured; the permanent tooling is the engineer's.
   Run in the repo's Playwright image, like scripts/render-design.sh:
     docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
       --network none mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-28-admin-three-marks/probe.mjs
   It prints JSON: per frame its box, scrollWidth, and for dock frames the dock's box; and the
   :focus / :focus-visible answer for a select, an input and a textarea under mouse and keyboard. */
import { createRequire } from 'node:module';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
const { chromium } = createRequire(import.meta.url)(resolve('tests/node_modules/playwright'));
const page0 = pathToFileURL(resolve('design/incoming/2026-12-28-admin-three-marks/frames.html')).href;
const browser = await chromium.launch();
const out = { frames: [], focus: {} };
const H = { 375: 812, 412: 915, 1280: 1000 };
for (const theme of ['dark', 'light']) for (const w of [1280, 412, 375]) {
  const p = await browser.newPage({ viewport: { width: w, height: H[w] } });
  await p.goto(page0 + `?w=${w}&theme=${theme}`);
  await p.evaluate(() => document.fonts.ready);
  out.frames.push(...await p.evaluate(() => [...document.querySelectorAll('.rnd-frame')].map(f => {
    const r = f.getBoundingClientRect();
    const o = { id: f.id, x: r.x, y: r.y, w: r.width, h: r.height, scrollW: f.scrollWidth };
    const d = f.querySelector('.dock');
    if (d) {
      const dr = d.getBoundingClientRect();
      o.dock = { top: Math.round(dr.top - r.top), h: Math.round(dr.height), w: Math.round(dr.width),
        left: Math.round(dr.left - r.left), right: Math.round(r.right - dr.right), bottom: Math.round(r.bottom - dr.bottom) };
      const bar = f.querySelector('.set-bar'); if (bar) o.bar = Math.round(bar.getBoundingClientRect().height);
    }
    const sb = f.querySelector('.set-bar'); if (sb && !o.bar) o.bar = Math.round(sb.getBoundingClientRect().height);
    const nav = f.querySelector('.app-side a.nav'); if (nav) o.navH = Math.round(nav.getBoundingClientRect().height);
    return o;
  })));
  if (w === 1280 && theme === 'dark') {
    // :focus-visible under mouse and keyboard, in the real browser, on the shipped elements
    const probe = async (sel, how) => {
      await p.evaluate(() => document.activeElement && document.activeElement.blur());
      const el = p.locator(sel).first();
      if (how === 'mouse') await el.click({ timeout: 3000 }).catch(() => {});
      else { await el.evaluate(e => { const pr = e.closest('.rnd-sctl'); }); await el.focus(); await p.keyboard.press('Shift+Tab'); await p.keyboard.press('Tab'); }
      const r = await el.evaluate(e => ({ focus: e.matches(':focus'), focusVisible: e.matches(':focus-visible'),
        border: getComputedStyle(e).borderColor, shadow: getComputedStyle(e).boxShadow }));
      await p.keyboard.press('Escape');
      return r;
    };
    const spec = '#marks-focus-a-specimen-1280-dark ';
    out.focus.select_mouse = await probe(spec + 'select.rnd-clicked', 'mouse');
    out.focus.select_keyboard = await probe(spec + 'select.rnd-clicked', 'keyboard');
    out.focus.input_mouse = await probe(spec + '.rnd-srow:nth-child(2) input', 'mouse');
    out.focus.input_keyboard = await probe(spec + '.rnd-srow:nth-child(2) input', 'keyboard');
    out.focus.textarea_mouse = await probe(spec + 'textarea', 'mouse');
    out.placeholder = await p.evaluate(() => getComputedStyle(document.querySelector('.rnd-filter, input[placeholder=""]') || document.querySelector('input'), '::placeholder').color);
    out.focus.divinput_mouse = await probe(spec + 'div.input', 'mouse');
  }
  await p.close();
}
await browser.close();
console.log(JSON.stringify(out, null, 1));
