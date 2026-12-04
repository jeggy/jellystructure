/* ===========================================================================
   Geometry for the round's report, measured rather than estimated.

   Answers four questions the pictures can only suggest:

     1. FR-3 — how many pixels of height does each direction give back to the
        grid, against today, on each page shape? (And the same number in dp,
        which is the stage pixel halved.)
     2. FR-4 — when the line is at its longest, how close does the last thing on
        it come to the TV's horizontal gutter? Overscan makes an edge-aligned
        string specifically bad (R205/R250), so "it fits" is not the test;
        "it fits with room" is.
     3. FR-5 — is the line's height the same while the count is loading as it is
        once the count has landed?
     4. Contrast — the computed colour of every quiet part against the page
        colour, so the report's ratios are the render's and not a token table's.

   Run it exactly as scripts/render-design.sh runs its own renderer; the command
   is in REPORT.md. Playwright is resolved BY PATH because ESM resolves from the
   importing file's directory upwards and ignores NODE_PATH (PROCESS.md).
   =========================================================================== */
import { resolve } from 'node:path';
import { createRequire } from 'node:module';
import { pathToFileURL } from 'node:url';

const PW = process.env.PLAYWRIGHT_PKG || resolve('tests/node_modules/playwright');
const { chromium } = createRequire(import.meta.url)(PW);

const FONT_DIR = resolve('design/app/fonts');
const SELF_HOSTED = { 'Space Grotesk': 'space-grotesk.woff2', 'Sora': 'sora.woff2', 'JetBrains Mono': 'jetbrains-mono.woff2' };
const googleFontsSheet = (url) => {
  const css = [];
  for (const spec of url.searchParams.getAll('family')) {
    const [family, axes = ''] = spec.split(':');
    const file = SELF_HOSTED[family];
    if (!file) return { missing: [family] };
    const m = /^wght@(.+)$/.exec(axes);
    for (const w of m ? m[1].split(';') : ['400']) {
      css.push(`@font-face { font-family: '${family}'; font-style: normal; font-weight: ${w.replace('..', ' ')}; font-display: swap; src: url('${pathToFileURL(resolve(FONT_DIR, file)).href}') format('woff2'); }`);
    }
  }
  return { css: css.join('\n') };
};

const HTML = resolve('design/incoming/2026-12-04-browse-header/frames.html');

/* sRGB relative luminance and the WCAG contrast ratio, from the rgb() string
   getComputedStyle hands back. */
const lin = (c) => { c /= 255; return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); };
const lum = (rgb) => { const [r, g, b] = rgb.match(/\d+/g).map(Number); return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b); };
const ratio = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };

const TV = { w: 1920, h: 1080, hpad: 64 };

const browser = await chromium.launch();
const ctx = await browser.newContext({ viewport: { width: TV.w, height: TV.h } });
const page = await ctx.newPage();
await page.route((u) => !/^(file|data|blob|about):/.test(u.href), (route) => {
  const url = new URL(route.request().url());
  if (url.origin === 'https://fonts.googleapis.com' && url.pathname === '/css2') {
    const s = googleFontsSheet(url);
    if (s.css) return route.fulfill({ status: 200, contentType: 'text/css', body: s.css });
  }
  return route.abort();
});

async function probe(opt, st) {
  await page.goto(`${pathToFileURL(HTML).href}?opt=${opt}&s=tv&st=${st}`);
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(120);
  return page.evaluate(() => {
    const head = document.querySelector('.bh, .bh-today');
    const cs = getComputedStyle(head);
    const hr = head.getBoundingClientRect();
    const block = hr.height + parseFloat(cs.marginBottom);
    const fbar = document.querySelector('.fbar').getBoundingClientRect();
    const grid = document.querySelector('.pgrid').getBoundingClientRect();
    const page_bg = getComputedStyle(document.querySelector('#stage')).backgroundColor;

    /* The leftmost and rightmost INK on the header, not the leftmost and
       rightmost BOX. A block title and a flex meta cluster both stretch to the
       content width whatever their text does, so measuring boxes answers "how
       wide is the content area" — which is a constant — rather than "how close
       does the last glyph come to the gutter", which is the FR-4 question.
       So: a Range per text node, union of their rects, empty ones skipped. */
    let left = Infinity, right = -Infinity;
    const walk = document.createTreeWalker(head, NodeFilter.SHOW_TEXT);
    for (let n = walk.nextNode(); n; n = walk.nextNode()) {
      if (!n.nodeValue.trim()) continue;
      const r = document.createRange();
      r.selectNodeContents(n);
      /* A Range reports a text node's UNCLIPPED layout extent. The title
         ellipsises inside `overflow: hidden`, so its range runs hundreds of
         pixels past the box that is actually painted — taking it at face value
         reported the title's hidden tail as the rightmost thing on the line and
         made every long-title frame look like it overflowed the TV's gutter.
         So each rect is intersected with every clipping ancestor up to the
         header. */
      let clipL = -Infinity, clipR = Infinity;
      for (let el = n.parentElement; el && el !== head.parentElement; el = el.parentElement) {
        if (getComputedStyle(el).overflowX === 'visible') continue;
        const b = el.getBoundingClientRect();
        clipL = Math.max(clipL, b.left);
        clipR = Math.min(clipR, b.right);
      }
      for (const rect of r.getClientRects()) {
        if (rect.width < 0.5 || rect.height < 0.5) continue;  /* display:none, or a stripped space */
        const l = Math.max(rect.left, clipL), rr = Math.min(rect.right, clipR);
        if (rr - l < 0.5) continue;                           /* entirely clipped away */
        left = Math.min(left, l);
        right = Math.max(right, rr);
      }
    }
    /* the loading skeleton is painted, not typed, so it counts as ink too */
    const skel = head.querySelector('.bh-skel');
    if (skel) { const r = skel.getBoundingClientRect(); left = Math.min(left, r.left); right = Math.max(right, r.right); }

    const quiet = {};
    for (const sel of ['.bh-crumb', '.bh-count', '.bh-role', '.bh-num', '.t-crumb', '.t-count', '.t-role']) {
      const e = head.querySelector(sel);
      if (e) quiet[sel] = getComputedStyle(e).color;
    }
    return { block, headH: hr.height, fbarTop: fbar.top, gridTop: grid.top, right, left, quiet, page_bg };
  });
}

const STATES = ['seeded', 'person', 'movies', 'long', 'long-dropped', 'loading', 'faroese', 'singular'];
const OPTS = ['today', 'a', 'b', 'c'];
const data = {};
for (const o of OPTS) { data[o] = {}; for (const s of STATES) data[o][s] = await probe(o, s); }

const f = (n) => n.toFixed(1).replace(/\.0$/, '');
const dp = (n) => f(n / 2);

console.log('=== FR-3 · header block height, and what each direction gives back ===');
console.log('(TV stage px; dp is the stage px halved — a 1920x1080 stage at density 2 is 960 dp wide)\n');
console.log('state           today      A          B          C         | saved A    saved B    saved C');
for (const s of STATES) {
  const t = data.today[s].block;
  const row = ['a', 'b', 'c'].map(o => data[o][s].block);
  console.log(
    s.padEnd(15) +
    row.map((v, i) => (i === 0 ? `${f(t)}px`.padEnd(11) : '') + `${f(v)}px`.padEnd(11)).join('') +
    '| ' + row.map(v => `${f(t - v)}px / ${dp(t - v)}dp`.padEnd(11)).join('')
  );
}

console.log('\n=== FR-3 · where the facet bar and the first grid row start ===\n');
console.log('state           today-fbar  A-fbar   B-fbar   C-fbar  | today-grid  A-grid   B-grid   C-grid');
for (const s of STATES) {
  console.log(s.padEnd(15)
    + OPTS.map(o => `${f(data[o][s].fbarTop)}`.padEnd(9)).join('')
    + '| ' + OPTS.map(o => `${f(data[o][s].gridTop)}`.padEnd(9)).join(''));
}

console.log('\n=== FR-4 · the longest line against the TV gutter ===');
console.log(`the content box is ${TV.hpad}..${TV.w - TV.hpad}; anything at or past ${TV.w - TV.hpad} is flush to the gutter\n`);
for (const s of ['long', 'long-dropped', 'movies', 'person']) {
  for (const o of OPTS) {
    const d = data[o][s];
    const slack = (TV.w - TV.hpad) - d.right;
    console.log(`${(o + ' / ' + s).padEnd(22)} left ${f(d.left).padStart(6)}  right ${f(d.right).padStart(7)}  slack to gutter ${f(slack).padStart(7)}px${slack < 1 ? '   <-- FLUSH' : ''}`);
  }
}

console.log('\n=== FR-5 · does the line move when the count lands? ===\n');
for (const o of OPTS) {
  const load = data[o].loading, done = data[o].seeded;
  const same = Math.abs(load.block - done.block) < 0.5 && Math.abs(load.fbarTop - done.fbarTop) < 0.5;
  console.log(`${o.padEnd(6)} loading block ${f(load.block)}px, fbar at ${f(load.fbarTop)}  |  loaded ${f(done.block)}px, fbar at ${f(done.fbarTop)}  ->  ${same ? 'HOLDS' : 'MOVES'}`);
}

console.log('\n=== contrast of the quiet parts, as rendered ===\n');
for (const o of OPTS) {
  const d = data[o].person;
  console.log(o + '  (page ' + d.page_bg + ')');
  for (const [k, v] of Object.entries(d.quiet)) console.log(`   ${k.padEnd(12)} ${v.padEnd(22)} ${ratio(v, d.page_bg).toFixed(2)}:1`);
}

await browser.close();
