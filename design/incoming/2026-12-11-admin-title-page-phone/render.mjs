// The admin title page on a phone — renders this round's frames and prints every measurement the
// report states.
//
// scripts/render-design.sh (DEB-2125) is the permanent renderer and is what a round should use, but
// it cannot do four things this round needs, so this prototype sits beside the round as
// design/PROCESS.md allows:
//   · pin a theme (the admin's picker defaults to System and headless Chromium reports light);
//   · take a VIEWPORT-CLIPPED shot as well as a full-page one — the `first` frames are the whole
//     point of the round and `--all .frame` is always full-page;
//   · measure `document.documentElement.scrollWidth`, the y-position of the title and of the primary
//     button, and whether the tab strip is above the fold;
//   · diff every element's width at 1280 px with the round's CSS on and off, which is how the report
//     claims desktop did not move.
//
// Run from the repo root with the repo's own Playwright, in Docker (design/PROCESS.md § Rendering):
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-11-admin-title-page-phone/render.mjs
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { mkdirSync } from 'node:fs';

const ROUND = '/work/design/incoming/2026-12-11-admin-title-page-phone';
const OUT = ROUND + '/png';
mkdirSync(OUT, { recursive: true });

const PHONES = [[412, 915], [375, 667]];
const PAGES = ['film', 'series', 'album'];

const frames = [];
const push = f => frames.push(f);

// `today` — the page exactly as it ships. Dark only: it is the problem, not a direction.
for (const page of PAGES) for (const [w, h] of PHONES) for (const state of ['first', 'full'])
  push({ opt: 'today', page, w, h, state, theme: 'dark' });

// Option 1, the recommendation — light and dark for every frame.
for (const page of PAGES) for (const [w, h] of PHONES) for (const state of ['first', 'full'])
  for (const theme of ['dark', 'light'])
    push({ opt: 'opt1', page, w, h, state, theme });

// Option 2 — dark only.
for (const page of PAGES) for (const [w, h] of PHONES) for (const state of ['first', 'full'])
  push({ opt: 'opt2', page, w, h, state, theme: 'dark' });

// The series' Seasons & episodes tab at 412, full page: the recommendation in both themes, plus
// today's for the comparison (it is where THREE inline 220 px widths sit, not one).
push({ opt: 'today', page: 'series-episodes', w: 412, h: 915, state: 'full', theme: 'dark' });
for (const theme of ['dark', 'light'])
  push({ opt: 'opt1', page: 'series-episodes', w: 412, h: 915, state: 'full', theme });

// The ⋯ menu open at 412, for each option.
push({ opt: 'opt1', page: 'film',  w: 412, h: 915, state: 'menu', theme: 'dark' });
push({ opt: 'opt1', page: 'film',  w: 412, h: 915, state: 'menu', theme: 'light' });
push({ opt: 'opt1', page: 'album', w: 412, h: 915, state: 'menu', theme: 'dark' });
push({ opt: 'opt2', page: 'film',  w: 412, h: 915, state: 'menu', theme: 'dark' });

// Option 2's bar and the scan dock on the screen at the same time — the collision, drawn.
push({ opt: 'opt2', page: 'film', w: 412, h: 915, state: 'dock', theme: 'dark' });

// Desktop, the recommendation only: the frame that proves 1280 px did not move.
for (const page of ['film', 'series']) for (const theme of ['dark', 'light'])
  push({ opt: 'opt1', page, w: 1280, h: 800, state: 'full', theme });

const url = f => {
  const page = f.page === 'series-episodes' ? 'series' : f.page;
  const tab = f.page === 'series-episodes' ? '&tab=episodes' : '';
  const opt = f.opt === 'today' ? 'today' : f.opt.slice(3);
  const menu = f.state === 'menu' ? '&menu=1' : '';
  const dock = f.state === 'dock' ? '&dock=1' : '';
  return `file://${ROUND}/real-markup.html?page=${page}&opt=${opt}${tab}${menu}${dock}`;
};

const browser = await chromium.launch();

async function open(f) {
  const ctx = await browser.newContext({
    viewport: { width: f.w, height: f.h },
    deviceScaleFactor: f.w >= 1280 ? 1 : 2,
  });
  const page = await ctx.newPage();
  const offHost = [];
  page.on('request', r => { if (!r.url().startsWith('file://') && !r.url().startsWith('data:')) offHost.push(r.url()); });
  await page.addInitScript(t => { try { localStorage.setItem('js-theme', t); } catch (e) {} }, f.theme);
  await page.goto(url(f), { waitUntil: 'load' });
  await page.evaluate(t => document.documentElement.setAttribute('data-theme', t), f.theme);
  await page.waitForTimeout(450);
  return { ctx, page, offHost };
}

/* ── the frames, and the measurements the report states ────────────────────────────────────────── */
const rows = [];
for (const f of frames) {
  const { ctx, page, offHost } = await open(f);
  const m = await page.evaluate(() => {
    const vh = window.innerHeight;
    const q = s => document.querySelector(s);
    const y = el => (el ? Math.round(el.getBoundingClientRect().top + window.scrollY) : null);
    const title = q('#page-content h2, #page-content h1');
    // The page's one primary: the save split's button, wherever it ended up.
    const prim = q('.pb-bar .btn.primary') || q('.pagebar .split .btn.primary') || q('.pagebar > button.btn.primary');
    const tabs = q('.tabs2');
    return {
      sw: document.documentElement.scrollWidth,
      titleY: y(title),
      primY: y(prim),
      primInBar: !!q('.pb-bar .btn.primary'),
      tabsY: y(tabs),
      tabsBottom: tabs ? Math.round(tabs.getBoundingClientRect().bottom + window.scrollY) : null,
      tabsAboveFold: tabs ? Math.round(tabs.getBoundingClientRect().bottom) <= vh : null,
      tabsLines: tabs ? new Set([...tabs.children].map(c => Math.round(c.getBoundingClientRect().top))).size : null,
      tabsScrolls: tabs ? tabs.scrollWidth > tabs.clientWidth + 1 : null,
      railW: Math.round((q('#page-content .col[style*="220px"], #page-content .det-rail') || {}).offsetWidth || 0),
      posterW: Math.round((q('#page-content .det-poster-img') || q('#page-content .card > div[style*="aspect-ratio"]') || {}).offsetWidth || 0),
      pageH: document.documentElement.scrollHeight,
      vh,
    };
  });
  const name = `titlephone-${f.opt}-${f.page}-${f.w}-${f.state}-${f.theme}.png`;
  await page.screenshot({ path: `${OUT}/${name}`, fullPage: f.state === 'full' });
  rows.push({ f, m, name, offHost });
  console.log(
    `${name.padEnd(54)} doc ${String(m.sw).padStart(4)}${m.sw > f.w ? ' ←SCROLLS' : '        '}` +
    ` title y=${String(m.titleY).padStart(4)} primary y=${String(m.primY).padStart(4)}${m.primInBar ? ' (bar)' : '     '}` +
    ` tabs y=${String(m.tabsY).padStart(4)} lines=${m.tabsLines} sideways=${m.tabsScrolls ? 'yes' : 'no '}` +
    ` aboveFold=${m.tabsAboveFold ? 'YES' : 'no '} rail=${String(m.railW).padStart(3)} poster=${String(m.posterW).padStart(3)}` +
    ` pageH=${m.pageH}${offHost.length ? '  OFF-HOST: ' + offHost.join(' ') : ''}`
  );
  await ctx.close();
}

/* ── desktop, element by element ──────────────────────────────────────────────────────────────────
   The claim the report has to support is "the shipped desktop page does not move", so the two things
   compared are `opt=today` — the page exactly as it ships — and `opt=1` — the round's markup with
   the round's CSS. Both are measured at 1280 px.
   Only RENDERED elements are counted (`getClientRects().length`), which is what makes the two lists
   line up: every dropdown is `display:none` until it is opened, so the extra sections the round puts
   inside `⋯` contribute no element to either list — and the phone-only `⋯` itself is `display:none`
   above 640 px, so it contributes none either. The walk asserts the two lists are the same shape
   before it compares a single width; a mismatch is printed instead of a false zero. */
console.log('\n── 1280 px, today vs option 1, element by element ──');
const readAll = async (page, opt) => {
  const { ctx, page: p } = await open({ page, opt, w: 1280, h: 800, state: 'full', theme: 'dark' });
  const v = await p.evaluate(() => ({
    els: [...document.querySelectorAll('#page-content *')]
      .filter(e => e.getClientRects().length)
      .map(e => ({
        tag: e.tagName.toLowerCase(),
        cls: (typeof e.className === 'string' ? e.className : '').trim(),
        w: Math.round(e.getBoundingClientRect().width * 100) / 100,
      })),
    sw: document.documentElement.scrollWidth,
    h: document.documentElement.scrollHeight,
  }));
  await ctx.close();
  return v;
};
for (const page of ['film', 'series', 'album']) {
  const a = await readAll(page, 'today'), b = await readAll(page, 'opt1');
  if (a.els.length !== b.els.length) {
    console.log(`${page.padEnd(8)} ⚠ element lists differ in length: today ${a.els.length}, option 1 ${b.els.length} — not comparable, listing both tails`);
    for (let i = 0; i < Math.max(a.els.length, b.els.length); i++) {
      const x = a.els[i], y = b.els[i];
      if (!x || !y || x.tag !== y.tag) { console.log(`           first divergence at ${i}: ${x ? x.tag + '.' + x.cls : '—'}  vs  ${y ? y.tag + '.' + y.cls : '—'}`); break; }
    }
    continue;
  }
  const changed = [];
  for (let i = 0; i < a.els.length; i++) if (a.els[i].w !== b.els[i].w)
    changed.push(`${a.els[i].tag}.${a.els[i].cls || '(none)'}  ${a.els[i].w} → ${b.els[i].w}`);
  console.log(`${page.padEnd(8)} ${changed.length} of ${a.els.length} elements change width   (document ${a.sw} → ${b.sw}; page height ${a.h} → ${b.h})`);
  for (const c of changed) console.log(`           ${c}`);
}

console.log(`\n${frames.length} frames`);
await browser.close();
