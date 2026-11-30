/* measure.mjs — round `processing-name-interval`, 2026-11-30.

   A PROTOTYPE THAT LIVES BESIDE THE ROUND IT MEASURED. It is not a script for the repository:
   scripts/ is the engineer's and a round's own measuring tool belongs next to the round, like the
   render.mjs that scripts/render-design.sh replaced (design/PROCESS.md, "Rendering").

   It answers the round's two questions in numbers rather than in pixels I squinted at:

     1 · For every feature row in a frame: where the feature NAME's last glyph is, where its
         INTERVAL's first glyph is, and the gap between them. The name's own box tells you nothing
         here — `.pf-name` is `min-width: 0`, so the box can be narrower than the word inside it and
         the word is painted outside the box. So the measurement is a Range over the text node, not
         getBoundingClientRect on the element.

     2 · The contrast of `.pf-chev` and `.pick .go` against the surface each one sits on, composited
         through every translucent ancestor background down to the first opaque one. --ink-dim is
         `rgba(…, .25)` on light and `rgba(…, .32)` on dark, so the ratio cannot be read off the
         token: it has to be composited.

   Run it the way scripts/render-design.sh runs its own renderer — the image docker-compose.test.yml
   pins, the browser from tests/package-lock.json in the host cache, as you, with no network:

     docker run --rm -v "$PWD":/work -w /work \
       -v "$HOME/.cache/ms-playwright":/ms-playwright-host \
       -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp \
       --user "$(id -u):$(id -g)" --network none \
       mcr.microsoft.com/playwright:v1.45.0-noble \
       node design/incoming/2026-11-30-processing-name-interval/measure.mjs [--after]

   Playwright is resolved BY PATH: ESM resolves from the importing file's directory upwards and
   ignores NODE_PATH entirely, so a bare `import 'playwright'` from three levels down cannot find
   tests/node_modules (design/PROCESS.md, "Rendering").
*/
import { resolve } from 'node:path';
import { createRequire } from 'node:module';
import { pathToFileURL } from 'node:url';

const { chromium } = createRequire(import.meta.url)(resolve('tests/node_modules/playwright'));

const HTML = pathToFileURL(resolve('design/incoming/2026-11-30-processing-name-interval/frames.html')).href;
const v = process.argv.includes('--after') ? 'after' : 'before';
const WIDTHS = [1440, 1280, 1024, 990, 900, 808, 760, 641];

/* Every frame that holds feature rows, and the widths it is asked at. */
const DESK = ['set', 'set-light', 'set-off', 'set-off-light', 'longest'];

const inPage = () => {
  /* ---- geometry ---- */
  const textRects = (el, which) => {
    const r = document.createRange();
    const rects = [];
    for (const n of el.childNodes) {
      if (n.nodeType === 3 && n.textContent.trim()) {
        r.selectNodeContents(n);
        rects.push(...r.getClientRects());
        if (which === 'name') break;
      } else if (which === 'when' && n.nodeType === 1) {
        r.selectNodeContents(n);
        rects.push(...r.getClientRects());
      }
    }
    return [...rects].filter((x) => x.width > 0);
  };

  /* ---- colour ---- */
  const parse = (c) => {
    const m = /^rgba?\(([^)]+)\)$/.exec(c);
    if (!m) return null;
    const p = m[1].split(/[,\s/]+/).filter(Boolean).map(Number);
    return { r: p[0], g: p[1], b: p[2], a: p.length > 3 ? p[3] : 1 };
  };
  const over = (fg, bg) => ({
    r: fg.r * fg.a + bg.r * (1 - fg.a),
    g: fg.g * fg.a + bg.g * (1 - fg.a),
    b: fg.b * fg.a + bg.b * (1 - fg.a),
    a: 1,
  });
  /* The surface a glyph sits on: every ancestor background-color composited onto the next, from the
     first opaque one downwards. A gradient or an image is not a colour and is skipped — reported, so
     a number measured over one is never quietly trusted. */
  const surface = (el) => {
    const stack = [];
    let gradient = false;
    for (let n = el; n; n = n.parentElement) {
      const s = getComputedStyle(n);
      if (s.backgroundImage && s.backgroundImage !== 'none') gradient = true;
      const c = parse(s.backgroundColor);
      if (c && c.a > 0) { stack.push(c); if (c.a === 1) break; }
    }
    let out = stack.pop() || { r: 255, g: 255, b: 255, a: 1 };
    while (stack.length) out = over(stack.pop(), out);
    return { colour: out, gradient };
  };
  const lum = (c) => {
    const f = (x) => { const s = x / 255; return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4; };
    return 0.2126 * f(c.r) + 0.7152 * f(c.g) + 0.0722 * f(c.b);
  };
  const ratio = (a, b) => {
    const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p);
    return Math.round(((x + 0.05) / (y + 0.05)) * 100) / 100;
  };
  /* An `opacity` on an ancestor multiplies the glyph into its surface after the colour, which is
     what DEB-6348 was about; none is expected on these two, so it is reported if found. */
  const inkOf = (el) => {
    const s = getComputedStyle(el);
    const { colour: bg, gradient } = surface(el.parentElement || el);
    let op = 1;
    for (let n = el; n; n = n.parentElement) op *= Number(getComputedStyle(n).opacity);
    let ink = parse(s.color);
    ink = { ...ink, a: ink.a * op };
    return { ratio: ratio(over(ink, bg), bg), colour: s.color, opacity: Math.round(op * 100) / 100, gradient };
  };

  const out = { rows: [], ink: [] };
  for (const frame of document.querySelectorAll('.frame')) {
    const id = frame.id;
    for (const head of frame.querySelectorAll('.pf-head')) {
      const nameEl = head.querySelector('.pf-name');
      const whenEl = head.querySelector('.pf-when');
      if (!nameEl || !whenEl) continue;
      const nr = textRects(nameEl, 'name');
      const wr = textRects(whenEl, 'when');
      if (!nr.length || !wr.length) continue;
      const track = nameEl.getBoundingClientRect();
      const when = whenEl.getBoundingClientRect();
      const right = Math.max(...nr.map((x) => x.right));
      const text = nameEl.childNodes[0].textContent.trim();
      /* The width of the name's longest WORD — the narrowest the track can be without the word
         being painted outside it. `width: min-content` is exactly that question, asked of the same
         font at the same size, so it is measured rather than estimated. */
      const probe = document.createElement('span');
      probe.textContent = text;
      probe.style.cssText = 'position:absolute;visibility:hidden;display:inline-block;width:min-content';
      nameEl.appendChild(probe);
      const word = Math.round(probe.getBoundingClientRect().width * 10) / 10;
      probe.remove();
      /* The chip is the `auto` track: it takes its content's width first and the two fr tracks
         share what is left, so it is the one thing in the row that decides how narrow the name
         gets. Reported because it is the cause, not a detail. */
      const chipEl = head.children[3];
      out.rows.push({
        frame: id,
        name: text,
        track: Math.round(track.width * 10) / 10,
        word,
        chip: chipEl ? Math.round(chipEl.getBoundingClientRect().width * 10) / 10 : null,
        lines: nr.length,
        spill: Math.round((right - track.right) * 10) / 10,
        gap: Math.round((Math.min(...wr.map((x) => x.left)) - right) * 10) / 10,
        /* Side by side, or the interval on its own line? The grid centres items of unequal height,
           so comparing tops says nothing. What says it is whether the interval starts to the LEFT
           of where the name's own column ends — in the stacked layout it starts at the row's left
           edge, under the name, and the two can never meet. */
        stacked: when.left < track.right - 1,
        /* Does the row still fit its card? A floor under a flexible track can in principle make
           the five columns wider than the container, which would move the overflow from one column
           to the card's edge. Asked of every row at every width rather than reasoned about. */
        over: Math.round((head.scrollWidth - head.clientWidth) * 10) / 10,
      });
    }
    for (const sel of ['.pf-chev', '.pf-row.open .pf-chev', '.sd-two .pick .go', '.sd-two .pick.on .go']) {
      const el = frame.querySelector(sel);
      if (!el || !el.getClientRects().length) continue;
      out.ink.push({ frame: id, sel, ...inkOf(el) });
    }
  }
  return out;
};

const browser = await chromium.launch();
const rows = [];
const inks = [];
for (const w of [...WIDTHS, 'phone']) {
  const page = await browser.newPage({ viewport: { width: w === 'phone' ? 412 : w, height: 1000 } });
  const problems = [];
  page.on('requestfailed', (r) => problems.push(r.url()));
  await page.goto(`${HTML}?w=${w}&v=${v}`, { waitUntil: 'load' });
  await page.evaluate(() => document.fonts.ready);
  const r = await page.evaluate(inPage);
  if (problems.length) { console.error('off-host or failed request:', problems.join(', ')); process.exit(2); }
  rows.push(...r.rows.map((x) => ({ w, ...x })));
  inks.push(...r.ink.map((x) => ({ w, ...x })));
  await page.close();
}
await browser.close();

const pad = (s, n) => String(s).padEnd(n);
const lpad = (s, n) => String(s).padStart(n);

console.log(`\n=== ${v} · the name and its interval ===`);
console.log(`${pad('width', 6)}${pad('frame', 15)}${pad('feature name', 31)}${lpad('chip', 6)}${lpad('track', 7)}${lpad('word', 7)}${lpad('lines', 6)}${lpad('spill', 7)}${lpad('gap', 7)}  verdict`);
for (const r of rows) {
  if (r.stacked) continue; /* the interval is on its own line; a gap between them is not a thing */
  const bad = r.gap < 4;
  console.log(`${pad(r.w, 6)}${pad(r.frame.replace(/-(1440|1280|1024|412)$/, ''), 15)}${pad(r.name.slice(0, 29), 31)}${lpad(r.chip, 6)}${lpad(r.track, 7)}${lpad(r.word, 7)}${lpad(r.lines, 6)}${lpad(r.spill, 7)}${lpad(r.gap, 7)}  ${bad ? (r.gap < 0 ? 'OVERLAP' : 'TOUCHING') : 'ok'}`);
}
const spilling = rows.filter((r) => r.over > 1);
console.log(spilling.length
  ? `\nROW WIDER THAN ITS CARD: ${spilling.map((r) => `${r.w}/${r.frame} ${r.name} by ${r.over}px`).join('; ')}`
  : '\nNo row is wider than its card at any width measured.');

const stacked = rows.filter((r) => r.stacked);
if (stacked.length) console.log(`\n${stacked.length} rows stacked (interval on its own line): ${[...new Set(stacked.map((r) => r.w))].join(', ')}`);

console.log(`\n=== ${v} · the two affordances ===`);
console.log(`${pad('width', 6)}${pad('frame', 24)}${pad('selector', 26)}${pad('colour', 26)}${lpad('ratio', 7)}  verdict`);
for (const i of inks) {
  console.log(`${pad(i.w, 6)}${pad(i.frame, 24)}${pad(i.sel, 26)}${pad(i.colour, 26)}${lpad(i.ratio, 7)}  ${i.ratio >= 3 ? 'ok' : 'under 3:1'}${i.opacity !== 1 ? ` · opacity ${i.opacity}` : ''}${i.gradient ? ' · over a gradient' : ''}`);
}
console.log('');
