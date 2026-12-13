/* render-coarse.mjs — a PROTOTYPE renderer beside the round that rendered with it (PROCESS.md:
   "a round's render.mjs is a prototype that lives beside the round it rendered; the permanent
   script is the engineer's"). It exists for one reason:

   scripts/render-design.sh HAS NO TOUCH FLAG. Its context is `{ viewport, deviceScaleFactor }`,
   so every frame it renders answers `(pointer: fine)`. FR-3a is a `@media (pointer: fine)` rule,
   and the picture this promotion has to come home with is the one where that query does NOT match
   — the phone keeping its ⋯. Faking it from a class in the round's CSS would be drawing the
   conclusion instead of rendering it.

   So this opens the SAME Docker image and the SAME cached browser as render-design.sh, with the
   two context options it does not expose:

       hasTouch: true, isMobile: true     →  Chromium answers (pointer: coarse), (hover: none)

   Everything else is copied from scripts/render-design.mjs deliberately: the same
   file:/data:/blob:/about: route guard (nothing off-host may load, and a missing local file is
   recorded as a failure), the same `document.fonts.ready` + 200 ms settle, and the same
   "one PNG per matching element, named after its id" mode.

   ── THE TRAP, AND WHY THIS FILE DOES NOT USE `locator.screenshot()` ──────────────────────────
   AN ELEMENT SCREENSHOT RESETS THE POINTER EMULATION. Measured in this image, in one run:

       before locator('#…').screenshot()   (pointer: fine) = false   .rc-actions display = none
       after                               (pointer: fine) = TRUE    .rc-actions display = flex

   `locator.screenshot()` and `page.screenshot({ fullPage: true })` both re-issue device metrics for
   the capture WITHOUT the mobile flag, so Chromium paints the frame as a fine pointer while
   `getComputedStyle`, read a moment earlier, still says coarse. The first run of this round drew a
   375 px phone with the drag grip and ▲ ▼ ✕ on it and no ⋯ — the exact opposite of what FR-3a does
   — and the readout rendered beside it in the same PNG said `coarse`. ONLY LOOKING AT THE PICTURE
   CAUGHT IT; a rig that trusted `getComputedStyle` would have reported the promotion backwards.

   A plain VIEWPORT screenshot does not reset it — and neither does `setViewportSize`. So this file
   captures the VIEWPORT, one element at a time: it hides every other `.rnd-hold`, drops the body
   padding so the target sits at 0,0, sizes the viewport to the element, and shoots. `clip` was
   tried first and is wrong here too — under `isMobile: true` Chromium applies a page scale factor
   and the clip rectangle is not in the element's coordinate space, so the first attempt wrote the
   whole document into a frame-sized PNG. The pointer is asserted again AFTER every capture.

   RUN IT THE WAY render-design.sh runs the real one — the image comes from docker-compose.test.yml
   and the browser cache from ~/.cache/ms-playwright:

     docker run --rm -v "$PWD":/work -w /work \
       -v "$HOME/.cache/ms-playwright":/ms-playwright-host \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp \
       --user "$(id -u):$(id -g)" --network none \
       mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-12-13-settings-pointer-promotion/render-coarse.mjs \
         --query '?w=375' --viewport 420x1800

   The PNGs land in png/ beside this file, like every other round's. */

import { chromium } from '../../../tests/node_modules/playwright/index.mjs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { mkdirSync } from 'node:fs';

const HERE = dirname(fileURLToPath(import.meta.url));
const argv = process.argv.slice(2);
const opt = {};
for (let i = 0; i < argv.length; i += 2) opt[argv[i].replace(/^--/, '')] = argv[i + 1];

const [, vw, vh] = /^(\d+)x(\d+)$/.exec(opt.viewport || '420x1800');
const query = opt.query || '?w=375';
const sel = opt.all || '.rnd-frame,.rnd-read';
const out = resolve(HERE, 'png');
mkdirSync(out, { recursive: true });

const problems = [];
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
    await assertCoarse(`before capturing ${id}`);
    await page.screenshot({ path: resolve(out, `${id}.png`) });
    await assertCoarse(`after capturing ${id}`);
    console.log(`  ok ${id}.png  ${size.width}x${size.height}`);
  }
  console.log(`done · ${targets.length} png → ${out}`);
} finally {
  await browser.close();
}
