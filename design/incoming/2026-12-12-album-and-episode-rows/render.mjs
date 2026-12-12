// The album header, the album's Tracks table and a series' episode row at phone width — renders
// this round's frames and prints every measurement the report states.
//
// scripts/render-design.sh (DEB-2125) is the permanent renderer and is what a round should use, but
// it cannot do four things this round needs, so this prototype sits beside the round as
// design/PROCESS.md allows:
//   · pin a theme (the admin's picker defaults to System and headless Chromium reports light);
//   · take a VIEWPORT-CLIPPED shot and an ELEMENT shot as well as a full-page one — the `first`
//     frames and the magnified `panel` / `row` frames are most of the round;
//   · measure: the tab strip's y, `.mu-scroll`'s hidden columns, and every part of the episode row
//     against the card that holds it — section 3 of the brief asks for the shipped row's numbers
//     before anything is drawn;
//   · diff every element's width at 1280 px with the round's CSS on and off, which is how the
//     report claims desktop did not move.
//
// Run from the repo root with the repo's own Playwright, in Docker (design/PROCESS.md § Rendering):
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-12-album-and-episode-rows/render.mjs
//
// SHOTS=0 measures without writing a PNG, which is how the shipped numbers in REPORT.md § 1 were
// taken before a single rule was written.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { mkdirSync } from 'node:fs';

const ROUND = '/work/design/incoming/2026-12-12-album-and-episode-rows';
const OUT = ROUND + '/png';
const SHOTS = process.env.SHOTS !== '0';
mkdirSync(OUT, { recursive: true });

const PHONES = [375, 412];
const VH = { 375: 667, 412: 915 };
const THEMES = ['dark', 'light'];

/* The recommendation, so one constant decides every "recommended" frame below. */
const REC_HEAD = 'c';
const REC_TBL = 'b';

const frames = [];
const push = f => frames.push({ state: 'first', theme: 'dark', ...f });

/* ── 1 · the album header ───────────────────────────────────────────────────────────────────────
   `first` is the question — is the tab strip on the first screen at 375 × 667 with the drift banner
   showing — so every direction gets it at both widths and in both themes. `full` goes to `today`
   and to the recommendation, which is what a reader needs to see the whole header. */
for (const head of ['today', 'a', 'b', 'c', 'c2'])
  for (const w of PHONES) for (const theme of THEMES)
    push({ kind: 'album', head, w, theme, state: 'first' });
for (const head of ['today', REC_HEAD])
  for (const w of PHONES) for (const theme of THEMES)
    push({ kind: 'album', head, w, theme, state: 'full' });
/* The same first screen with NO banner showing — what the header reaches on its own. */
for (const head of ['today', 'c', 'c2']) for (const theme of THEMES)
  push({ kind: 'album', head, w: 375, theme, state: 'nobanner' });

/* The fold open — B's and C's second state, and the only way to see what went into it. */
for (const head of ['b', 'c', 'c2']) for (const theme of THEMES)
  push({ kind: 'album', head, w: 375, theme, state: 'fold' });

/* ── 2 · the Tracks table ──────────────────────────────────────────────────────────────────────
   An element shot of `#al-panel`, at 2×: the table is the subject and a full-page frame of the
   album draws it 900 px down. The header stays at `today` so the table is seen against the page as
   it ships, not against another of this round's proposals. */
for (const tbl of ['today', 'a', 'b'])
  for (const w of PHONES) for (const theme of THEMES)
    push({ kind: 'tracks', tbl, w, theme, state: 'panel' });
/* The four rows a phone layout breaks first: a song selected (`.mu-selbar` + `.vr-selecting`), and
   the disc header rows, which cannot draw on the same page as the gap rows. */
for (const theme of THEMES) {
  push({ kind: 'tracks', tbl: REC_TBL, w: 375, theme, state: 'sel' });
  push({ kind: 'tracks', tbl: REC_TBL, w: 375, theme, state: 'discs' });
  push({ kind: 'tracks', tbl: 'today', w: 375, theme, state: 'sel' });
}

/* ── 3 · the episode row ───────────────────────────────────────────────────────────────────────── */
for (const ep of ['today', 'a'])
  for (const w of PHONES) for (const theme of THEMES)
    for (const state of ['closed', 'open']) push({ kind: 'episode', ep, w, theme, state });
/* One card, magnified: the row's own parts are 11 px and 72 px and nothing smaller reads at 1×. */
for (const ep of ['today', 'a']) for (const theme of THEMES)
  push({ kind: 'episode', ep, w: 375, theme, state: 'row' });

/* ── 4 · 1280 px — the frames that prove desktop did not move (FR-6) ───────────────────────────── */
for (const theme of THEMES) {
  push({ kind: 'album', head: 'today', tbl: 'today', w: 1280, theme, state: 'full' });
  push({ kind: 'album', head: REC_HEAD, tbl: REC_TBL, w: 1280, theme, state: 'full' });
  push({ kind: 'episode', ep: 'today', w: 1280, theme, state: 'closed' });
  push({ kind: 'episode', ep: 'a', w: 1280, theme, state: 'closed' });
}

const url = f => {
  const page = f.kind === 'episode' ? 'episodes' : 'album';
  const p = new URLSearchParams({ page });
  p.set('head', f.head ?? 'today');
  p.set('tbl', f.tbl ?? 'today');
  p.set('ep', f.ep ?? 'today');
  if (f.state === 'open') p.set('open', '1');
  if (f.state === 'fold') p.set('fold', '1');
  if (f.state === 'nobanner') p.set('banner', '0');
  if (f.state === 'sel') p.set('sel', '1');
  if (f.state === 'discs') p.set('discs', '1');
  return `file://${ROUND}/real-markup.html?${p}`;
};

const name = f => {
  const dir = f.kind === 'album' ? `head${f.head}` : f.kind === 'tracks' ? `tbl${f.tbl}` : `ep${f.ep}`;
  const page = f.kind === 'album' ? 'album' : f.kind === 'tracks' ? 'tracks' : 'episode';
  return `${page}-${dir}-${f.w}-${f.state}-${f.theme}.png`;
};

const browser = await chromium.launch();

async function open(f) {
  const ctx = await browser.newContext({
    viewport: { width: f.w, height: VH[f.w] ?? 800 },
    deviceScaleFactor: f.w >= 1280 ? 1 : 2,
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

/* Everything the report states, read in the page. One function, so a number in the album table and
   the same number in the episode table cannot come from two different readings. */
const MEASURE = () => {
  const vh = window.innerHeight;
  const q = s => document.querySelector(s);
  const r = el => (el ? el.getBoundingClientRect() : null);
  const y = el => (el ? Math.round(r(el).top + window.scrollY) : null);
  const out = {
    sw: document.documentElement.scrollWidth,
    pageH: document.documentElement.scrollHeight,
    vh,
  };

  /* ── the album header ── */
  const tabs = q('.tabs2');
  const head = q('.mu-pb');
  /* WHERE THE FIRST SCREEN GOES, block by block. The brief's question is about the header, and a
     header treatment can only pay for the part of the page the header is — so the report has to be
     able to say what the other blocks cost. */
  const blk = s => { const e = q(s); return e ? Math.round(r(e).height) : null; };
  out.backH = blk('.backrow');
  out.barH = blk('.pagebar');
  out.bannerH = blk('.pnote');
  out.tabsH = blk('.tabs2');
  out.foldBtnH = blk('.mu-foldb');
  if (head) {
    out.coverW = Math.round(r(q('.mu-pb .mu-cov')).width);
    out.headY = y(head);
    out.headH = Math.round(r(head).height);
    out.textColW = Math.round(r(q('.mu-pb > div:nth-child(2)')).width);
    out.byY = y(q('.mu-by'));
    out.actsY = y(q('.mu-acts'));
    out.bannerY = y(q('.pnote'));
  }
  if (tabs) {
    out.tabsY = y(tabs);
    out.tabsBottom = Math.round(r(tabs).bottom + window.scrollY);
    out.tabsAboveFold = Math.round(r(tabs).bottom) <= vh;
  }

  /* ── the Tracks table: what is past the right edge of `.mu-scroll`, and by how much ── */
  const box = q('.mu-scroll');
  if (box) {
    const bb = r(box);
    out.scrollW = box.scrollWidth;
    /* The edge classes the Kotlin would set, and whether the mask they switch on actually resolved
       — a fade that silently did not apply is exactly the kind of thing a 1× thumbnail hides. */
    out.edgeCls = [box.classList.contains('more-l') ? 'more-l' : '', box.classList.contains('more-r') ? 'more-r' : ''].filter(Boolean).join('+') || '—';
    out.edgeMask = getComputedStyle(box).maskImage === 'none' ? 'none' : 'set';
    out.clientW = box.clientWidth;
    out.hiddenPx = Math.max(0, box.scrollWidth - box.clientWidth);
    const heads = [...document.querySelectorAll('.mu-tbl thead th')];
    out.thCount = heads.length;
    out.tdCount = document.querySelectorAll('.mu-tbl tbody tr:not(.gap) td').length /
      Math.max(1, document.querySelectorAll('.mu-tbl tbody tr:not(.gap)').length);
    /* Which of the nine cells of the first ordinary row is wholly or partly past the box. */
    const row = q('.mu-tbl tbody tr:not(.gap)');
    out.cells = row ? [...row.children].map((c, i) => {
      const cr = r(c);
      return {
        i: i + 1,
        head: heads[i] ? heads[i].textContent.trim() || '(blank)' : '(no th)',
        w: Math.round(cr.width),
        right: Math.round(cr.right - bb.left),
        clipped: cr.right > bb.right + 1,
      };
    }) : [];
    out.rowH = row ? Math.round(r(row).height) : null;
    out.tblH = Math.round(r(q('.mu-tbl')).height);
    out.panelH = Math.round(r(q('#al-panel')).height);
  }

  /* ── the episode row: every part against the card that holds it ── */
  const card = q('.ep-card');
  const trow = q('.ep-toggle-row');
  if (card && trow) {
    const cb = r(card), tb = r(trow);
    out.cardW = Math.round(cb.width);
    out.rowH = Math.round(tb.height);
    out.parts = [...trow.querySelectorAll(':scope > *, :scope > .ep-line2 > *')].map(c => {
      const cr = r(c);
      const label = (c.className && String(c.className).trim()) || c.tagName.toLowerCase();
      return {
        label: label.slice(0, 22),
        w: Math.round(cr.width),
        top: Math.round(cr.top - tb.top),
        clipped: cr.right > cb.right - 1 || cr.width === 0,
      };
    });
    /* The sum of the parts' own widths plus the shipped 10 px gaps, against the row's inner width —
       which is the whole of the shipped defect: 471 px of parts in a 313 px box.
       A `display: contents` child (direction A's `.ep-line2`) contributes its OWN children, never
       itself: counting both double-counts the line, and counting the wrapper alone reports a row
       made of four parts. The first pass did the latter and made direction A look 406 px narrower
       than it is. */
    const flat = [];
    for (const c of trow.children) {
      if (getComputedStyle(c).display === 'contents') flat.push(...c.children);
      else flat.push(c);
    }
    const kids = flat.filter(c => r(c).width > 0);
    const gap = parseFloat(getComputedStyle(trow).columnGap) || 0;
    out.partsSum = Math.round(kids.reduce((a, c) => a + r(c).width, 0) + gap * (kids.length - 1));
    out.clippedParts = kids.filter(c => r(c).right > cb.right - 1).length;
    out.rowInnerW = Math.round(tb.width - 24);
    /* ALL FOUR CARDS, not just the first: the long title is on S03E08 and the two badges are on
       S03E07, and a row metric taken from S03E10 alone would miss both. */
    out.cards = [...document.querySelectorAll('.ep-card')].map(c => {
      const row = c.querySelector('.ep-toggle-row'), rb = r(row), ccb = r(c);
      const fl = [];
      for (const k of row.children) {
        if (getComputedStyle(k).display === 'contents') fl.push(...k.children); else fl.push(k);
      }
      const kk = fl.filter(k => r(k).width > 0);
      const g = parseFloat(getComputedStyle(row).columnGap) || 0;
      return {
        code: (c.querySelector('.num') || {}).textContent || '?',
        rowH: Math.round(rb.height),
        sum: Math.round(kk.reduce((a, k) => a + r(k).width, 0) + g * (kk.length - 1)),
        cut: kk.filter(k => r(k).right > ccb.right - 1).length,
      };
    });
    /* The widest thing in the OPEN body, which is what a long filename overflows. The first card's
       body is `display: none`, so this has to be read in the card the frame actually opened. */
    const fn = q('.ep-card [style*="display:block"] [style*="monospace"], .ep-card .ep-body2[style*="display:block"] [style*="monospace"]');
    if (fn) { out.fnW = Math.round(r(fn).width); out.fnScrollW = fn.scrollWidth; out.fnClipped = fn.scrollWidth > fn.clientWidth + 1; }
  }
  return out;
};

const rows = [];
for (const f of frames) {
  const { ctx, page, offHost } = await open(f);
  const m = await page.evaluate(MEASURE);
  const n = name(f);
  if (SHOTS) {
    /* An ELEMENT shot where the subject is one component — the table and one episode card are 78 px
       and 108 px tall inside a 2 600 px page, and a thumbnail strip of full-page frames is exactly
       the way design/PROCESS.md says a round ships a defect nobody saw. */
    const el = { panel: '#al-panel', sel: '#al-panel', discs: '#al-panel',
                 row: '.ep-card', open: '.ep-season-block .ep-card:nth-child(4)',
                 /* All four episode cards together. A viewport shot of this tab shows the rail and
                    never reaches an episode row, which is what the first render of these frames
                    did. */
                 closed: f.kind === 'episode' ? '.ep-season-block' : null }[f.state];
    if (el) {
      /* The phone topbar is `position: fixed` and paints OVER whatever an element shot scrolls to,
         so the first card's top line was under the word *Jellystructure* in the first pass. It is
         page chrome, not a subject of this round, and it is hidden for element shots only — said in
         REPORT.md § 8 rather than left for a reader to wonder about. */
      await page.evaluate(() => { const t = document.querySelector('.app-topbar'); if (t) t.style.visibility = 'hidden'; });
      await (await page.$(el)).screenshot({ path: `${OUT}/${n}` });
    }
    else await page.screenshot({ path: `${OUT}/${n}`, fullPage: f.state === 'full' || f.state === 'fold' });
  }
  rows.push({ f, m, n, offHost });
  if (offHost.length) console.log(`  ⚠ OFF-HOST in ${n}: ${offHost.join(' ')}`);
  await ctx.close();
}

const num = (v, w = 4) => String(v ?? '—').padStart(w);

console.log('\n── 1 · the album header ───────────────────────────────────────────────────────────────');
console.log('frame                                  doc  cover  text  back  bar  header  banner  tabs y  bottom  fold  over  pageH');
for (const { f, m, n } of rows.filter(r => r.f.kind === 'album' && r.f.w < 1280))
  console.log(`${n.padEnd(38)}${num(m.sw)}${num(m.coverW, 7)}${num(m.textColW, 6)}${num(m.backH, 6)}${num(m.barH, 5)}${num(m.headH, 8)}${num(m.bannerH, 8)}${num(m.tabsY, 8)}${num(m.tabsBottom, 8)}  ${m.tabsAboveFold ? 'YES ' : 'no  '}${num(Math.max(0, m.tabsBottom - m.vh), 6)}${num(m.pageH, 7)}`);

console.log('\n── 2 · the Tracks table ───────────────────────────────────────────────────────────────');
console.log('frame                                  doc  scrollW  clientW  hidden  rowH  tblH  panelH  th/td  edge');
for (const { f, m, n } of rows.filter(r => r.f.kind === 'tracks'))
  console.log(`${n.padEnd(38)}${num(m.sw)}${num(m.scrollW, 9)}${num(m.clientW, 9)}${num(m.hiddenPx, 8)}${num(m.rowH, 6)}${num(m.tblH, 6)}${num(m.panelH, 8)}   ${m.thCount}/${m.tdCount}   ${m.edgeCls} ${m.edgeMask}`);
console.log('\nthe nine cells of the first ordinary row, per direction at 375 px dark:');
for (const { f, m, n } of rows.filter(r => r.f.kind === 'tracks' && r.f.w === 375 && r.f.theme === 'dark' && r.f.state === 'panel')) {
  console.log(`  ${n}`);
  for (const c of m.cells || [])
    console.log(`    ${String(c.i).padStart(2)} ${c.head.padEnd(11)} w=${num(c.w)}  right=${num(c.right, 5)}  ${c.clipped ? 'PAST THE EDGE' : ''}`);
}

console.log('\n── 3 · the episode row ────────────────────────────────────────────────────────────────');
console.log('frame                                  doc  card  rowH  parts+gaps  inner  cut  filename w/scrollW');
for (const { f, m, n } of rows.filter(r => r.f.kind === 'episode'))
  console.log(`${n.padEnd(38)}${num(m.sw)}${num(m.cardW, 6)}${num(m.rowH, 6)}${num(m.partsSum, 12)}${num(m.rowInnerW, 7)}${num(m.clippedParts, 5)}   ${m.fnW ?? '—'}/${m.fnScrollW ?? '—'}${m.fnClipped ? ' CLIPPED' : ''}`);
console.log('\nall four cards, per direction and width (dark; light measures the same):');
for (const { f, m, n } of rows.filter(r => r.f.kind === 'episode' && r.f.theme === 'dark' && r.f.state === 'closed'))
  for (const c of m.cards || [])
    console.log(`  ${n.padEnd(38)} ${c.code.padEnd(8)} rowH=${num(c.rowH)}  parts+gaps=${num(c.sum)}  cut=${c.cut}`);

console.log('\nevery part of the row, per direction at 375 px dark (top = y inside the row):');
for (const { f, m, n } of rows.filter(r => r.f.kind === 'episode' && r.f.w === 375 && r.f.theme === 'dark' && r.f.state === 'closed')) {
  console.log(`  ${n}`);
  for (const p of m.parts || [])
    console.log(`    ${p.label.padEnd(24)} w=${num(p.w)}  top=${num(p.top, 4)}  ${p.clipped ? 'CUT OFF BY THE CARD' : ''}`);
}

/* ── 1280 px, element by element ───────────────────────────────────────────────────────────────
   The claim is "the shipped desktop page does not move", so the two pages compared are the page
   exactly as it ships and the page with this round's markup and CSS, both at 1280 px. Only
   RENDERED elements are counted (`getClientRects().length`), which is what makes the two lists line
   up: every dropdown is `display:none` until opened, and direction B's `.mu-fold` and direction A's
   `.ep-line2` are `display: contents`, so they have no box and appear in neither list. The walk
   asserts the two lists are the same shape before it compares a single width. */
console.log('\n── 4 · 1280 px, today vs the recommendation, element by element ───────────────────────');
const readAll = async f => {
  const { ctx, page } = await open({ ...f, w: 1280, theme: 'dark' });
  const v = await page.evaluate(() => ({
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
const diffs = [
  ['album  ', { kind: 'album' }, { head: 'today', tbl: 'today' }, { head: REC_HEAD, tbl: REC_TBL }],
  ['episode', { kind: 'episode' }, { ep: 'today' }, { ep: 'a' }],
];
for (const [label, base, before, after] of diffs) {
  const a = await readAll({ ...base, ...before }), b = await readAll({ ...base, ...after });
  if (a.els.length !== b.els.length) {
    console.log(`${label} ⚠ element lists differ in length: today ${a.els.length}, round ${b.els.length} — not comparable`);
    for (let i = 0; i < Math.max(a.els.length, b.els.length); i++) {
      const x = a.els[i], y = b.els[i];
      if (!x || !y || x.tag !== y.tag) { console.log(`        first divergence at ${i}: ${x ? x.tag + '.' + x.cls : '—'}  vs  ${y ? y.tag + '.' + y.cls : '—'}`); break; }
    }
    continue;
  }
  const changed = [];
  for (let i = 0; i < a.els.length; i++) if (a.els[i].w !== b.els[i].w)
    changed.push(`${a.els[i].tag}.${a.els[i].cls || '(none)'}  ${a.els[i].w} → ${b.els[i].w}`);
  console.log(`${label} ${changed.length} of ${a.els.length} elements change width   (document ${a.sw} → ${b.sw}; page height ${a.h} → ${b.h})`);
  for (const c of changed) console.log(`        ${c}`);
}

console.log(`\n${frames.length} frames${SHOTS ? '' : ' (SHOTS=0 — measured, nothing written)'}`);
await browser.close();
