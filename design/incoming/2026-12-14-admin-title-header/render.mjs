// A title page's header — renders this round's frames and prints every measurement the report
// states.
//
// scripts/render-design.sh (DEB-2125) is the permanent renderer and is what a round should use, but
// it cannot do four things this round needs, so this prototype sits beside the round as
// design/PROCESS.md allows:
//   · pin a theme (the admin's picker defaults to System and headless Chromium reports light);
//   · take a VIEWPORT-CLIPPED shot — every frame here is "the first screen", which is the whole
//     question, and `--all .frame` is always full-page;
//   · emulate a COARSE POINTER on the phone frames, so DEB-8244's touch tier (`@media (pointer:
//     coarse)` in app.css) applies — a phone gets 44 px buttons and the frames have to show them;
//   · measure the header's height, the document's scroll width, and the y of the two buttons the
//     brief asks about.
//
// Run from the repo root with the repo's own Playwright, in Docker (design/PROCESS.md § Rendering):
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-14-admin-title-header/render.mjs
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { mkdirSync } from 'node:fs';

const ROUND = '/work/design/incoming/2026-12-14-admin-title-header';
const OUT = ROUND + '/png';
mkdirSync(OUT, { recursive: true });

const frames = [];
const push = f => frames.push(f);

/* ── the recommended option: every state the brief names, at 1280 and 412, LIGHT AND DARK ──────── */
for (const state of ['normal', 'locked', 'nomatch', 'pulling', 'nfooff', 'menu'])
  for (const [w, h] of [[1280, 800], [412, 915]])
    for (const theme of ['dark', 'light'])
      push({ opt: 'opt1', page: 'film', w, h, state, theme });

/* the series stand-in, both widths, both themes */
for (const [w, h] of [[1280, 800], [412, 915]])
  for (const theme of ['dark', 'light'])
    push({ opt: 'opt1', page: 'series', w, h, state: 'normal', theme });

/* the open owner question, drawn the other way too: no match, button DISABLED with a reason */
for (const theme of ['dark', 'light'])
  push({ opt: 'opt1', page: 'film', w: 412, h: 915, state: 'nomatch-disabled', theme });

/* ── every option, dark: the four widths and the deepest menu ──────────────────────────────────── */
for (const opt of ['today', 'opt1', 'opt2', 'opt3']) {
  for (const [w, h] of [[1280, 800], [1024, 768], [412, 915], [375, 667]])
    push({ opt, page: 'film', w, h, state: 'normal', theme: 'dark' });
  for (const [w, h] of [[1280, 800], [412, 915]])
    push({ opt, page: 'film', w, h, state: 'menu', theme: 'dark' });
}

/* de-duplicate: option 1's 1280/412 normal + menu dark frames are already in the state sweep above */
const seen = new Set();
const FRAMES = frames.filter(f => {
  const k = `${f.opt}-${f.page}-${f.w}-${f.state}-${f.theme}`;
  if (seen.has(k)) return false;
  seen.add(k); return true;
});

const url = f => {
  const opt = f.opt === 'today' ? 'today' : f.opt.slice(3);
  return `file://${ROUND}/real-markup.html?page=${f.page}&opt=${opt}&state=${f.state}`;
};

const browser = await chromium.launch();

async function open(f) {
  const phone = f.w <= 640;
  const ctx = await browser.newContext({
    viewport: { width: f.w, height: f.h },
    deviceScaleFactor: phone ? 2 : 1,
    /* `hasTouch` is what makes `(pointer: coarse)` match in Chromium, which is what turns on
       DEB-8244's 44 px touch tier. A phone frame drawn without it is drawing mouse density on a
       phone — the DEB-8246 round's frames predate the tier and did not set it. */
    hasTouch: phone,
    isMobile: phone,
  });
  const page = await ctx.newPage();
  const offHost = [];
  page.on('request', r => { if (!r.url().startsWith('file://') && !r.url().startsWith('data:')) offHost.push(r.url()); });
  await page.addInitScript(t => { try { localStorage.setItem('js-theme', t); } catch (e) {} }, f.theme);
  await page.goto(url(f), { waitUntil: 'load' });
  await page.evaluate(t => document.documentElement.setAttribute('data-theme', t), f.theme);
  await page.waitForTimeout(400);
  return { ctx, page, offHost };
}

const rows = [];
for (const f of FRAMES) {
  const { ctx, page, offHost } = await open(f);
  const m = await page.evaluate(() => {
    const q = s => document.querySelector(s);
    const box = el => (el ? el.getBoundingClientRect() : null);
    const y = el => (el ? Math.round(el.getBoundingClientRect().top + window.scrollY) : null);
    const bar = q('.pagebar');
    const tmdb = q('.pb-tmdb') || q('#repull-menu');          /* `today` has no button; the menu is the entry point */
    const save = q('#write-nfo-refresh-btn');
    const more = q(".pb-more");
    const tabs = q('.tabs2');
    const vis = el => !!(el && el.getClientRects().length);
    return {
      sw: document.documentElement.scrollWidth,
      barH: bar ? Math.round(bar.getBoundingClientRect().height) : null,
      barBottom: bar ? Math.round(bar.getBoundingClientRect().bottom + window.scrollY) : null,
      tmdbY: y(tmdb), tmdbVis: vis(tmdb), tmdbW: tmdb ? Math.round(box(tmdb).width) : null,
      tmdbH: tmdb ? Math.round(box(tmdb).height) : null,
      saveY: y(save), saveVis: vis(save), saveW: save ? Math.round(box(save).width) : null,
      saveH: save ? Math.round(box(save).height) : null,
      moreVis: vis(more),
      tabsY: y(tabs),
      tabsAboveFold: tabs ? Math.round(tabs.getBoundingClientRect().bottom) <= window.innerHeight : null,
      /* VISUAL rows, not distinct `top` values: `align-items: center` gives every child of a
         different height a different top, so counting tops reported seven lines for a line that
         draws as three. A child starts a new row when its top is at or past the previous row's
         bottom. */
      factsLines: (() => {
        const fx = q('.pb-facts');
        if (!fx) return null;
        const kids = [...fx.children].filter(c => c.getClientRects().length)
          .map(c => c.getBoundingClientRect()).sort((a, b) => a.top - b.top);
        let rows = 0, bottom = -1;
        for (const r of kids) { if (r.top >= bottom - 1) { rows++; bottom = r.bottom; } else { bottom = Math.max(bottom, r.bottom); } }
        return rows;
      })(),
      factsH: (() => { const fx = q('.pb-facts'); return fx ? Math.round(fx.getBoundingClientRect().height) : null; })(),
      factsKids: (() => {
        const fx = q('.pb-facts');
        if (!fx) return null;
        return [...fx.children].filter(c => c.getClientRects().length).map(c =>
          `${c.id || c.className || c.tagName.toLowerCase()}:${Math.round(c.getBoundingClientRect().width)}×${Math.round(c.getBoundingClientRect().height)}`).join(' ');
      })(),
      menuBox: (() => {
        const mn = q('.menu-wrap.open > .menu');
        if (!mn || !mn.getClientRects().length) return null;
        const r = mn.getBoundingClientRect();
        return { x: Math.round(r.left), y: Math.round(r.top), w: Math.round(r.width), h: Math.round(r.height),
                 offBottom: Math.round(r.bottom) > window.innerHeight, offRight: Math.round(r.right) > window.innerWidth,
                 scrolls: mn.scrollHeight > mn.clientHeight + 1 };
      })(),
      toolsScrolls: (() => {
        const t = q('.pb-tools');
        return t ? t.scrollWidth > t.clientWidth + 1 : null;
      })(),
    };
  });
  const name = `titlehead-${f.opt}-${f.page}-${f.w}-${f.state}-${f.theme}.png`;
  await page.screenshot({ path: `${OUT}/${name}` });     /* viewport-clipped: the first screen */
  rows.push({ f, m, name, offHost });
  console.log(
    `${name.padEnd(48)} doc ${String(m.sw).padStart(4)}${m.sw > f.w ? ' ←SCROLLS' : '        '}` +
    ` header h=${String(m.barH).padStart(3)} →y${String(m.barBottom).padStart(4)}` +
    ` tmdb ${m.tmdbVis ? 'y=' + String(m.tmdbY).padStart(3) + ' ' + String(m.tmdbW).padStart(3) + '×' + String(m.tmdbH).padStart(2) : 'hidden      '}` +
    ` save ${m.saveVis ? 'y=' + String(m.saveY).padStart(3) + ' ' + String(m.saveW).padStart(3) + '×' + String(m.saveH).padStart(2) : 'hidden      '}` +
    ` ⋯ ${m.moreVis ? 'yes' : 'no '} facts=${m.factsLines ?? '-'}×${m.factsH ?? '-'} tabs y=${String(m.tabsY).padStart(4)} fold=${m.tabsAboveFold ? 'YES' : 'no '}` +
    (m.menuBox ? `  menu ${m.menuBox.w}×${m.menuBox.h} @${m.menuBox.x},${m.menuBox.y}${m.menuBox.offBottom ? ' OFF-BOTTOM' : ''}${m.menuBox.offRight ? ' OFF-RIGHT' : ''}${m.menuBox.scrolls ? ' scrolls' : ''}` : '') +
    (m.toolsScrolls ? '  tools SCROLL' : '') +
    (offHost.length ? '  OFF-HOST: ' + offHost.join(' ') : '')
  );
  await ctx.close();
}

/* ── the table the report needs: the two buttons' y on the first screen, per option and width ──── */
console.log('\n── the two actions on the first screen ──');
for (const r of rows) {
  if (r.f.state !== 'normal' || r.f.theme !== 'dark') continue;
  console.log(`${r.f.opt.padEnd(6)} ${r.f.page.padEnd(6)} ${String(r.f.w).padStart(4)}  ` +
    `Pull from TMDB ${r.m.tmdbVis ? 'y=' + r.m.tmdbY : 'NOT IN THE HEADER'}`.padEnd(38) +
    `Save & sync ${r.m.saveVis ? 'y=' + r.m.saveY : 'hidden'}`.padEnd(22) +
    `header ${r.m.barH} px   doc ${r.m.sw}`);
}

/* ── what the facts line is actually made of, at the two phone widths ───────────────────────────── */
console.log('\n── the facts line, child by child ──');
for (const r of rows) {
  if (r.f.state !== 'normal' || r.f.theme !== 'dark' || !r.m.factsKids) continue;
  console.log(`${r.f.opt} ${r.f.page} ${r.f.w}: ${r.m.factsLines} rows, ${r.m.factsH} px\n   ${r.m.factsKids}`);
}

/* ── the sideways-scroll sweep: EVERY option × EVERY state × 412 and 375 ────────────────────────
   The brief asks for `document.documentElement.scrollWidth` at 412 and 375 for every option, and a
   frame set cannot answer it — the states that overflow are not always the ones worth a picture.
   `nomatch` at 412 is exactly that: it came to 413 px and clipped the ⋯, in a state this sweep
   catches and no screenshot in the set would have. */
console.log('\n── scrollWidth at phone widths, every option × every state ──');
let bad = 0;
for (const opt of ['today', 'opt1', 'opt2', 'opt3']) {
  const line = [];
  for (const page of ['film', 'series'])
    for (const state of ['normal', 'locked', 'nomatch', 'nomatch-disabled', 'pulling', 'nfooff', 'menu'])
      for (const w of [412, 375]) {
        const { ctx, page: p } = await open({ opt, page, w, h: w === 412 ? 915 : 667, state, theme: 'dark' });
        const sw = await p.evaluate(() => document.documentElement.scrollWidth);
        await ctx.close();
        if (sw !== w) { line.push(`${page}/${state}@${w}=${sw}`); bad++; }
      }
  console.log(`${opt.padEnd(6)} ${line.length ? '⚠ ' + line.join(' ') : 'every state equals its viewport at 412 and 375 (28 combinations)'}`);
}
console.log(bad ? `⚠ ${bad} combinations scroll sideways` : '✓ nothing scrolls sideways');

console.log(`\n${FRAMES.length} frames`);
await browser.close();
