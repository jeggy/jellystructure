/* render.mjs — a PROTOTYPE renderer beside the round (PROCESS.md: the permanent script is the
   engineer's). Copied from design/incoming/2026-12-13-settings-pointer-promotion/render-coarse.mjs,
   which explains every trap in it: scripts/render-design.sh has no touch flag, an element or
   fullPage screenshot resets the pointer emulation, so this captures the VIEWPORT one frame at a
   time with `hasTouch` + `isMobile` and asserts (pointer: coarse) before and after each capture.

   Added here: a SIZES pass (PROCESS.md, "measure the DOM, not the pixels"). For every frame it
   reports the smallest rendered text and the smallest drawn tappable box, and writes them to
   png/sizes-<query>.json. A hit area drawn with ::after is not in getBoundingClientRect; those are
   listed by rule in REPORT.md instead.

     docker run --rm -v "$PWD":/work -w /work \
       -v "$HOME/.cache/ms-playwright":/ms-playwright-host \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp \
       --user "$(id -u):$(id -g)" --network none \
       mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-26-artwork-studio/render.mjs --query '?w=phone' --viewport 412x915
*/
import { chromium } from '../../../tests/node_modules/playwright/index.mjs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { mkdirSync, writeFileSync } from 'node:fs';

const HERE = dirname(fileURLToPath(import.meta.url));
const argv = process.argv.slice(2);
const opt = {};
for (let i = 0; i < argv.length; i += 2) opt[argv[i].replace(/^--/, '')] = argv[i + 1];

const [, vw, vh] = /^(\d+)x(\d+)$/.exec(opt.viewport || '420x1800');
const query = opt.query || '?w=375';
const sel = opt.all || '.rnd-frame';
const out = resolve(HERE, 'png');
mkdirSync(out, { recursive: true });

const problems = [];
const allSizes = {};
const browser = await chromium.launch();
try {
  const ctx = await browser.newContext({
    viewport: { width: Number(vw), height: Number(vh) },
    deviceScaleFactor: 1,
    /* The whole point of this file. */
    hasTouch: true,
    isMobile: true,
  });
  const page = await ctx.newPage();

  await page.route((url) => !/^(file|data|blob|about):/.test(url.href), (route) => {
    problems.push(`off-host request: ${route.request().url()}`);
    return route.abort();
  });
  page.on('requestfailed', (req) => {
    if (req.url().startsWith('file:')) problems.push(`local file failed to load: ${req.url()}`);
  });

  await page.goto(pathToFileURL(resolve(HERE, 'frames.html')).href + query);
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(200);
  if (problems.length) throw new Error([...new Set(problems)].join('\n  '));

  /** Read the pointer the way a stylesheet sees it. Called before AND after every capture. */
  const pointer = () => page.evaluate(() => ({
    fine: matchMedia('(pointer: fine)').matches,
    coarse: matchMedia('(pointer: coarse)').matches,
    hover: matchMedia('(hover: hover)').matches,
  }));
  const assertCoarse = async (when) => {
    const s = await pointer();
    if (!s.coarse || s.fine) {
      throw new Error(`${when}: this is not a coarse pointer (fine=${s.fine} coarse=${s.coarse})`);
    }
    return s;
  };

  const seen = await assertCoarse('after load');
  console.log(`pointer: fine=${seen.fine} coarse=${seen.coarse} hover=${seen.hover}`);

  const targets = await page.evaluate(
    (s) => [...document.querySelectorAll(s)]
      .filter((el) => el.getClientRects().length)
      .map((el) => ({ id: el.id, read: el.classList.contains('rnd-read') })),
    sel,
  );
  if (targets.some((t) => !t.id)) throw new Error(`an element matching ${sel} has no id`);

  /** Show only `id`, at 0,0, and give back the size the viewport has to be. */
  const isolate = (id) => page.evaluate((target) => {
    document.body.style.padding = '0';
    document.body.style.background = 'transparent';
    const strip = document.getElementById('frames');
    strip.style.gap = '0';
    const el = document.getElementById(target);
    const hold = el.closest('.rnd-hold');
    [...strip.children].forEach((c) => { c.style.display = c === hold ? '' : 'none'; });
    /* The caption above the element is the rig's own furniture, not part of the picture. */
    [...hold.children].forEach((c) => { if (c !== el) c.style.display = 'none'; });
    const r = el.getBoundingClientRect();
    return { width: Math.ceil(r.width), height: Math.ceil(r.height) };
  }, id);

  const measure = (id) => page.evaluate((t) => {
    const r = document.getElementById(t).getBoundingClientRect();
    return { width: Math.ceil(r.width), height: Math.ceil(r.height) };
  }, id);

  for (const { id, read } of targets) {
    /* A readout is given ROOM FIRST. `.rnd-read` is `width: max-content` inside two nested flex
       boxes, so its width is clamped by the body — at a 375 px viewport the table overflowed a
       455 px box and the PNG lost the computed column off its right edge. Widening the viewport
       cannot change a readout's CONTENT (it was built at load, from values already read), only how
       much room it has to be measured in. A FRAME is never given this: its shell tier is a viewport
       media query and 375 px is the whole point of it. */
    if (read) {
      await page.setViewportSize({ width: 1600, height: 2400 });
      await page.waitForTimeout(80);
    }

    /* Measure, resize, MEASURE AGAIN. Resizing the viewport to an element can itself move the
       element. Loop until it stops moving. */
    let size = await isolate(id);
    for (let i = 0; i < 4; i += 1) {
      await page.setViewportSize(size);
      await page.evaluate(() => document.fonts.ready);
      await page.waitForTimeout(120);
      const again = await measure(id);
      if (again.width === size.width && again.height === size.height) break;
      size = again;
      if (i === 3) throw new Error(`${id}: size never settled`);
    }

    const sizes = await page.evaluate((t) => {
      const el = document.getElementById(t);
      let minText = { px: 99, text: '' }, minTap = { w: 999, h: 999, what: '' };
      const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
      while (walker.nextNode()) {
        const n = walker.currentNode; if (!n.textContent.trim()) continue;
        const p = n.parentElement; if (!p || !p.getClientRects().length) continue;
        if (p.closest('.as-cv, .as-pv-tile, .as-pv-tv, .as-pv-phone, .as-style .sp, [aria-hidden="true"]')) continue;
        const fs = parseFloat(getComputedStyle(p).fontSize);
        if (fs < minText.px) minText = { px: fs, text: n.textContent.trim().slice(0, 40) };
      }
      el.querySelectorAll('button, .btn, select, input, .chip, .as-tabs span, .seg span, .as-font, .as-li, .as-sw, .as-tool, .toggle').forEach((b) => {
        if (!b.getClientRects().length) return;
        const r = b.getBoundingClientRect();
        if (r.height < minTap.h) minTap = { w: Math.round(r.width), h: Math.round(r.height), what: (b.className || b.tagName) + ' ' + (b.textContent || b.getAttribute('aria-label') || '').trim().slice(0, 30) };
      });
      return { minText, minTap };
    }, id);
    allSizes[id] = sizes;
    await assertCoarse(`before capturing ${id}`);
    await page.screenshot({ path: resolve(out, `${id}.png`) });
    await assertCoarse(`after capturing ${id}`);
    console.log(`  ok ${id}.png  ${size.width}x${size.height}`);
  }
  writeFileSync(resolve(out, `sizes-${query.replace(/[^a-z=]/gi, '')}.json`), JSON.stringify(allSizes, null, 1));
  console.log(`done · ${targets.length} png → ${out}`);
} finally {
  await browser.close();
}
