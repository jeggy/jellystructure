// DEB-8439 — the PROMOTION render. The same harness the DEB-8292 round drew, now carrying the spec's
// scope classes and linked to the promoted design/app/music.css and design/app/detail.css. There is
// no round.css in this directory; `?promoted=0` withholds the scope classes and is "today".
//
// It writes four things the gate asks for:
//   · the promoted album header, Tracks table and episode row at 375, 412 and 1280 in both themes,
//     under the round's own frame names (`headc` / `tblb` / `epa`) so they diff against its pictures;
//   · the same frames at `promoted=0`, which is the page before the Kotlin lands;
//   · the TWO CONTROLS — the artist header and the library's Songs list, today vs promoted. They are
//     byte-identical markup in both states, so a difference there would mean a rule escaped its
//     scope. This is the proof the scoping held;
//   · the 1280 px element-by-element width diff, today vs promoted, for both pages.
//
// Run from the repo root with the repo's own Playwright, in Docker (design/PROCESS.md § Rendering):
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-13-album-and-episode-promotion/render.mjs
//
// SHOTS=0 measures without writing a PNG.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { mkdirSync } from 'node:fs';

const ROUND = '/work/design/incoming/2026-12-13-album-and-episode-promotion';
const OUT = ROUND + '/png';
const SHOTS = process.env.SHOTS !== '0';
mkdirSync(OUT, { recursive: true });

const PHONES = [375, 412];
const VH = { 375: 667, 412: 915 };
const THEMES = ['dark', 'light'];
const STATES = [false, true];            // promoted = false (today) / true

const frames = [];
const push = f => frames.push({ state: 'first', theme: 'dark', ...f });

/* ── 1 · the album header (FR-7, FR-12) ───────────────────────────────────────────────────────── */
for (const p of STATES) for (const w of PHONES) for (const theme of THEMES)
  push({ kind: 'album', p, w, theme, state: 'first' });
for (const p of STATES) for (const w of PHONES) for (const theme of THEMES)
  push({ kind: 'album', p, w, theme, state: 'full' });
for (const p of STATES) for (const theme of THEMES)
  push({ kind: 'album', p, w: 375, theme, state: 'nobanner' });
/* The fold open — the state the *Details* button reveals. Only the promoted page has one. */
for (const theme of THEMES) push({ kind: 'album', p: true, w: 375, theme, state: 'fold' });

/* ── 2 · the Tracks table (FR-8, FR-9, FR-10) ─────────────────────────────────────────────────── */
for (const p of STATES) for (const w of PHONES) for (const theme of THEMES)
  push({ kind: 'tracks', p, w, theme, state: 'panel' });
for (const p of STATES) for (const theme of THEMES) {
  push({ kind: 'tracks', p, w: 375, theme, state: 'sel' });     // a song ticked: tr.vr-on
  push({ kind: 'tracks', p, w: 375, theme, state: 'discs' });   // the disc header rows
}

/* ── 3 · the episode row (FR-11) ──────────────────────────────────────────────────────────────── */
for (const p of STATES) for (const w of PHONES) for (const theme of THEMES)
  for (const state of ['closed', 'open']) push({ kind: 'episode', p, w, theme, state });
for (const p of STATES) for (const theme of THEMES)
  push({ kind: 'episode', p, w: 375, theme, state: 'row' });    // one card, magnified

/* ── 4 · the two controls — the pages that must not have moved ─────────────────────────────────── */
for (const p of STATES) for (const w of PHONES) for (const theme of THEMES) {
  push({ kind: 'artist', p, w, theme, state: 'head' });
  push({ kind: 'songs', p, w, theme, state: 'list' });
}

/* ── 5 · 1280 px (FR-13) ──────────────────────────────────────────────────────────────────────── */
for (const p of STATES) for (const theme of THEMES) {
  push({ kind: 'album', p, w: 1280, theme, state: 'full' });
  push({ kind: 'episode', p, w: 1280, theme, state: 'closed' });
  push({ kind: 'artist', p, w: 1280, theme, state: 'head' });
  push({ kind: 'songs', p, w: 1280, theme, state: 'list' });
}

const page_of = k => (k === 'episode' ? 'episodes' : k === 'tracks' ? 'album' : k);

const url = f => {
  const q = new URLSearchParams({ page: page_of(f.kind), promoted: f.p ? '1' : '0' });
  if (f.state === 'open') q.set('open', '1');
  if (f.state === 'fold') q.set('fold', '1');
  if (f.state === 'nobanner') q.set('banner', '0');
  if (f.state === 'sel') q.set('sel', '1');
  if (f.state === 'discs') q.set('discs', '1');
  return `file://${ROUND}/promoted-markup.html?${q}`;
};

/* The round's own frame names, so these diff one-to-one against its pictures: the promoted album is
   `headc`, the promoted table `tblb`, the promoted episode row `epa`. */
const name = f => {
  const dir = { album: f.p ? 'headc' : 'headtoday', tracks: f.p ? 'tblb' : 'tbltoday',
                episode: f.p ? 'epa' : 'eptoday', artist: f.p ? 'promoted' : 'today',
                songs: f.p ? 'promoted' : 'today' }[f.kind];
  const page = f.kind === 'tracks' ? 'tracks' : f.kind;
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

/* Everything the report states, read in the page — one function, so a number in one table and the
   same number in another cannot come from two different readings. */
const MEASURE = () => {
  const vh = window.innerHeight;
  const q = s => document.querySelector(s);
  const r = el => (el ? el.getBoundingClientRect() : null);
  const y = el => (el ? Math.round(r(el).top + window.scrollY) : null);
  const blk = s => { const e = q(s); return e ? Math.round(r(e).height) : null; };
  const out = { sw: document.documentElement.scrollWidth, pageH: document.documentElement.scrollHeight, vh };

  /* ── the album / artist header ── */
  const head = q('.mu-pb');
  if (head) {
    out.coverW = Math.round(r(q('.mu-pb .mu-cov, .mu-pb .mu-circ')).width);
    out.headH = Math.round(r(head).height);
    out.textColW = Math.round(r(q('.mu-pb > div:nth-child(2)')).width);
    out.foldBtn = (() => { const b = q('.mu-foldb'); return b ? (getComputedStyle(b).display === 'none' ? 'hidden' : `shown ${Math.round(r(b).height)}px`) : '—'; })();
    out.foldOpen = (() => { const d = q('.mu-fold'); return d ? getComputedStyle(d).display : '—'; })();
    out.l2 = (() => { const l = q('.mu-match .l2'); return l ? getComputedStyle(l).display : '—'; })();
    out.pbmH = blk('.mu-pbm');
  }
  out.bannerH = blk('.pnote');
  const tabs = q('.tabs2');
  if (tabs) {
    out.tabsY = y(tabs);
    out.tabsBottom = Math.round(r(tabs).bottom + window.scrollY);
    out.tabsAboveFold = Math.round(r(tabs).bottom) <= vh;
  }

  /* ── a table in a `.mu-scroll` box: what is past its right edge, and by how much ── */
  const box = q('.mu-scroll');
  if (box) {
    const bb = r(box);
    out.scrollW = box.scrollWidth;
    out.clientW = box.clientWidth;
    out.hiddenPx = Math.max(0, box.scrollWidth - box.clientWidth);
    const heads = [...document.querySelectorAll('.mu-tbl thead th')];
    out.thCount = heads.length;
    out.theadShown = heads.length ? getComputedStyle(heads[0].parentElement.parentElement).display : '—';
    const row = q('.mu-tbl tbody tr:not(.gap):not(.disc)');
    out.cells = row ? [...row.children].map((c, i) => {
      const cr = r(c);
      return { i: i + 1, w: Math.round(cr.width), top: Math.round(cr.top - r(row).top),
               right: Math.round(cr.right - bb.left), clipped: cr.right > bb.right + 1 };
    }) : [];
    out.rowH = row ? Math.round(r(row).height) : null;
    out.cellsClipped = out.cells.filter(c => c.clipped).length;
    out.rowLines = row ? new Set(out.cells.filter(c => c.w > 0).map(c => c.top)).size : null;
    /* FR-15's two row-state reads: the gap row keeps a gradient, the disc header has none. */
    const g = q('.mu-tbl tr.gap'), dsc = q('.mu-tbl tr.disc, .mu-tbl tr.gap td[colspan="9"]');
    out.gapBg = g ? (getComputedStyle(g).backgroundImage === 'none' ? 'none' : 'gradient') : '—';
    out.discBg = dsc ? (getComputedStyle(dsc.tagName === 'TR' ? dsc : dsc.parentElement).backgroundImage === 'none' ? 'none' : 'gradient') : '—';
    const dtd = q('.mu-tbl tr.disc td, .mu-tbl tr.gap td[colspan="9"]');
    out.discCellW = dtd ? Math.round(r(dtd).width) : null;
  }

  /* ── the episode row: every part against the card that holds it ── */
  const card = q('.ep-card'), trow = q('.ep-toggle-row');
  if (card && trow) {
    const cb = r(card), tb = r(trow);
    out.cardW = Math.round(cb.width);
    out.rowH = Math.round(tb.height);
    out.cards = [...document.querySelectorAll('.ep-card')].map(c => {
      const row = c.querySelector('.ep-toggle-row'), rb = r(row), ccb = r(c);
      const fl = [];
      for (const k of row.children) { if (getComputedStyle(k).display === 'contents') fl.push(...k.children); else fl.push(k); }
      const kk = fl.filter(k => r(k).width > 0);
      const gp = parseFloat(getComputedStyle(row).columnGap) || 0;
      return {
        code: (c.querySelector('.num') || {}).textContent || '?',
        rowH: Math.round(rb.height),
        sum: Math.round(kk.reduce((a, k) => a + r(k).width, 0) + gp * (kk.length - 1)),
        cut: kk.filter(k => r(k).right > ccb.right - 1).length,
        lines: new Set(kk.map(k => Math.round(r(k).top - rb.top))).size,
        chev: (() => { const v = row.querySelector('.ep-chev'); return v && r(v).width > 0 ? Math.round(r(v).height) : 0; })(),
      };
    });
    /* The filename in the open body, which is what a long release name overflows. */
    const fn = q('.ep-card .ep-fn, .ep-card [style*="monospace"]');
    const vis = [...document.querySelectorAll('.ep-card .ep-fn, .ep-card [style*="monospace"]')].find(e => r(e).width > 0);
    const t = vis || fn;
    if (t) { out.fnW = Math.round(r(t).width); out.fnScrollW = t.scrollWidth; out.fnClipped = t.scrollWidth > t.clientWidth + 1; out.fnText = t.textContent.trim(); }
  }
  return out;
};

const rows = [];
for (const f of frames) {
  const { ctx, page, offHost } = await open(f);
  const m = await page.evaluate(MEASURE);
  const n = name(f);
  if (SHOTS) {
    const el = { panel: '#al-panel', sel: '#al-panel', discs: '#al-panel',
                 row: '.ep-card', open: '.ep-season-block .ep-card:nth-child(4)',
                 closed: f.kind === 'episode' ? '.ep-season-block' : null,
                 head: f.kind === 'artist' ? '.mu-pb' : null,
                 list: f.kind === 'songs' ? '#mu-root' : null }[f.state];
    if (el) {
      /* The phone topbar is `position: fixed` and paints OVER whatever an element shot scrolls to.
         It is page chrome, not a subject here, and is hidden for element shots only. */
      await page.evaluate(() => { const t = document.querySelector('.app-topbar'); if (t) t.style.visibility = 'hidden'; });
      await (await page.$(el)).screenshot({ path: `${OUT}/${n}` });
    } else {
      await page.screenshot({ path: `${OUT}/${n}`, fullPage: f.state === 'full' || f.state === 'fold' });
    }
  }
  rows.push({ f, m, n, offHost });
  if (offHost.length) console.log(`  ⚠ OFF-HOST in ${n}: ${offHost.join(' ')}`);
  await ctx.close();
}

const num = (v, w = 4) => String(v ?? '—').padStart(w);

console.log('\n── 1 · the album header ───────────────────────────────────────────────────────────────');
console.log('frame                                          doc  cover  text  pbm  header  banner  tabs y  bottom  over  Details       .mu-fold   .l2');
for (const { m, n } of rows.filter(r => r.f.kind === 'album' && r.f.w < 1280))
  console.log(`${n.padEnd(44)}${num(m.sw)}${num(m.coverW, 7)}${num(m.textColW, 6)}${num(m.pbmH, 5)}${num(m.headH, 8)}${num(m.bannerH, 8)}${num(m.tabsY, 8)}${num(m.tabsBottom, 8)}${num(Math.max(0, m.tabsBottom - m.vh), 6)}  ${String(m.foldBtn).padEnd(12)}  ${String(m.foldOpen).padEnd(9)}  ${m.l2}`);

console.log('\n── 2 · the Tracks table ───────────────────────────────────────────────────────────────');
console.log('frame                                          doc  scrollW  clientW  hidden  rowH  lines  cut  th  thead     gap bg     disc bg    disc cell');
for (const { m, n } of rows.filter(r => r.f.kind === 'tracks'))
  console.log(`${n.padEnd(44)}${num(m.sw)}${num(m.scrollW, 9)}${num(m.clientW, 9)}${num(m.hiddenPx, 8)}${num(m.rowH, 6)}${num(m.rowLines, 7)}${num(m.cellsClipped, 5)}${num(m.thCount, 4)}  ${String(m.theadShown).padEnd(8)}  ${String(m.gapBg).padEnd(9)}  ${String(m.discBg).padEnd(9)}  ${num(m.discCellW)}`);
console.log('\nthe nine cells of the first ordinary row, at 375 px dark (top = y inside the row):');
for (const { m, n } of rows.filter(r => r.f.kind === 'tracks' && r.f.w === 375 && r.f.theme === 'dark' && r.f.state === 'panel')) {
  console.log(`  ${n}`);
  for (const c of m.cells || []) console.log(`    ${String(c.i).padStart(2)}  w=${num(c.w)}  top=${num(c.top, 4)}  right=${num(c.right, 5)}  ${c.clipped ? 'PAST THE EDGE' : ''}`);
}

console.log('\n── 3 · the episode row ────────────────────────────────────────────────────────────────');
console.log('frame                                          doc  card   filename w/scrollW');
for (const { m, n } of rows.filter(r => r.f.kind === 'episode'))
  console.log(`${n.padEnd(44)}${num(m.sw)}${num(m.cardW, 6)}   ${m.fnW ?? '—'}/${m.fnScrollW ?? '—'}${m.fnClipped ? ' CLIPPED' : ''}`);
console.log('\nall four cards, per state and width (dark; light measures the same):');
for (const { m, n } of rows.filter(r => r.f.kind === 'episode' && r.f.theme === 'dark' && r.f.state === 'closed'))
  for (const c of m.cards || [])
    console.log(`  ${n.padEnd(44)} ${c.code.padEnd(8)} rowH=${num(c.rowH)}  parts+gaps=${num(c.sum)}  lines=${c.lines}  chev=${num(c.chev, 3)}  cut=${c.cut}`);
console.log('\nthe open body\'s filename, in full, per state (375 px light is the frame that caught it):');
for (const { m, n } of rows.filter(r => r.f.kind === 'episode' && r.f.state === 'open'))
  console.log(`  ${n.padEnd(44)} ${m.fnText}`);

console.log('\n── 4 · THE CONTROLS — the artist header and the Songs list, today vs promoted ─────────');
console.log('frame                                          doc  cover  text  header  scrollW  clientW  hidden  rowH  th  thead');
for (const { m, n } of rows.filter(r => r.f.kind === 'artist' || r.f.kind === 'songs'))
  console.log(`${n.padEnd(44)}${num(m.sw)}${num(m.coverW, 7)}${num(m.textColW, 6)}${num(m.headH, 8)}${num(m.scrollW, 9)}${num(m.clientW, 9)}${num(m.hiddenPx, 8)}${num(m.rowH, 6)}${num(m.thCount, 4)}  ${m.theadShown ?? '—'}`);

/* ── element by element, today vs promoted ────────────────────────────────────────────────────
   Only RENDERED elements are counted (`getClientRects().length`), which is what makes the two lists
   line up: `.mu-fold` and `.ep-line2` are `display: contents`, so they have no box and appear in
   neither list. The walk asserts the two lists are the same shape before it compares a width. */
const readAll = async (f, w) => {
  const { ctx, page } = await open({ ...f, w, theme: 'dark' });
  const v = await page.evaluate(() => ({
    els: [...document.querySelectorAll('#page-content *')].filter(e => e.getClientRects().length)
      .map(e => ({ tag: e.tagName.toLowerCase(), cls: (typeof e.className === 'string' ? e.className : '').trim(),
                   w: Math.round(e.getBoundingClientRect().width * 100) / 100 })),
    sw: document.documentElement.scrollWidth, h: document.documentElement.scrollHeight,
  }));
  await ctx.close();
  return v;
};
for (const w of [1280, 375]) {
  console.log(`\n── 5 · ${w} px, today vs promoted, element by element ─────────────────────────────────`);
  for (const kind of ['album', 'episode', 'artist', 'songs']) {
    const a = await readAll({ kind, p: false, state: 'first' }, w);
    const b = await readAll({ kind, p: true, state: 'first' }, w);
    /* The promotion ADDS classes by design, so the comparison key drops the four scope classes;
       what it must not hide is an element appearing or vanishing, so the walk ALIGNS the two lists
       and names every element that is in one and not the other. At 1280 px exactly one is expected:
       FR-9's ninth, empty `<th>`. */
    /* Every class name the promotion introduces, scope classes and the classes that replace an
       inline `style=` alike — a class name is not a layout change, and the question here is whether
       an element appeared, vanished or changed WIDTH. */
    const SCOPE = /\b(al-pb|al-trk|al-trkbox|ep-one|ep-still|nostill|ep-code|ep-title|ep-lang|ep-chips|ep-chev|ep-body2|ep-acts|ep-trk|ep-quick|ep-fn|ep-file|ep-line2|mu-fold|mu-foldb|mu-foldx)\b/g;
    const key = e => `${e.tag}.${e.cls.replace(SCOPE, '').replace(/\s+/g, ' ').trim()}`;
    const changed = [], onlyToday = [], onlyPromoted = [];
    let i = 0, j = 0;
    while (i < a.els.length && j < b.els.length) {
      if (key(a.els[i]) === key(b.els[j])) {
        if (a.els[i].w !== b.els[j].w) changed.push(`${key(a.els[i]) || '(none)'}  ${a.els[i].w} → ${b.els[j].w}`);
        i++; j++;
      } else if (b.els[j + 1] && key(a.els[i]) === key(b.els[j + 1])) { onlyPromoted.push(key(b.els[j])); j++; }
      else if (a.els[i + 1] && key(a.els[i + 1]) === key(b.els[j])) { onlyToday.push(key(a.els[i])); i++; }
      else { onlyToday.push(key(a.els[i])); onlyPromoted.push(key(b.els[j])); i++; j++; }
    }
    for (; i < a.els.length; i++) onlyToday.push(key(a.els[i]));
    for (; j < b.els.length; j++) onlyPromoted.push(key(b.els[j]));
    console.log(`${kind.padEnd(8)} ${changed.length} of ${a.els.length} matched elements change width; ${onlyToday.length} only on today, ${onlyPromoted.length} only on promoted   (document ${a.sw} → ${b.sw}; page height ${a.h} → ${b.h})`);
    for (const c of changed.slice(0, 40)) console.log(`         w  ${c}`);
    if (changed.length > 40) console.log(`         … and ${changed.length - 40} more width changes`);
    for (const c of onlyToday.slice(0, 20)) console.log(`         -  only today:    ${c}`);
    for (const c of onlyPromoted.slice(0, 20)) console.log(`         +  only promoted: ${c}`);
  }
}

console.log(`\n${frames.length} frames${SHOTS ? '' : ' (SHOTS=0 — measured, nothing written)'}`);
await browser.close();
