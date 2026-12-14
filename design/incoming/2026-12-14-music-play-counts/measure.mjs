// Play counts on Ravilo music — the measurements REPORT.md states.
//
// scripts/render-design.sh (DEB-2125) is the permanent renderer and is what made every PNG in this
// round. It does not measure, and three of this round's findings are numbers rather than pictures,
// so this prototype sits beside the round as design/PROCESS.md allows:
//   · the contrast of --ink-dim and --ink-soft against each skin's --bg and against the desktop's
//     striped row, composited, because the brief asks for the figure's contrast to be MEASURED;
//   · how much of a song title survives, row by row, with the figure off / F1 / F2 / F3, at 412 and
//     360 dp and in English and Danish — "the title collapses" is a claim until it is a px count;
//   · the desktop Plays column against its own Danish header.
//
// Run from the repo root with the repo's own Playwright, in Docker (design/PROCESS.md § Rendering):
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-14-music-play-counts/measure.mjs
//
// It writes no files. Every number it prints is quoted in REPORT.md.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';

const ROUND = '/work/design/incoming/2026-12-14-music-play-counts';
const SKINS = ['aurora', 'midnight', 'noir', 'daylight'];

/* ---- WCAG 2.1 relative luminance and contrast, over an opaque backdrop ---- */
const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
const lum = ([r, g, b]) => 0.2126 * lin(r / 255) + 0.7152 * lin(g / 255) + 0.0722 * lin(b / 255);
const ratio = (fg, bg) => { const a = lum(fg) + 0.05, b = lum(bg) + 0.05; return a > b ? a / b : b / a; };
const parse = s => { const m = String(s).match(/[\d.]+/g).map(Number); return m.length > 3 && m[3] < 1 ? { rgb: m.slice(0, 3), a: m[3] } : { rgb: m.slice(0, 3), a: 1 }; };
const over = (f, b) => f.rgb.map((c, i) => c * f.a + b.rgb[i] * (1 - f.a));

const pad = (s, n) => String(s).padEnd(n);
const rpad = (s, n) => String(s).padStart(n);

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1500, height: 1200 } });
const errs = [];
page.on('pageerror', e => errs.push(String(e)));
page.on('requestfailed', r => errs.push('REQUEST FAILED ' + r.url()));

/* =====================================================================================
   1 · CONTRAST — the brief: "Measure the contrast of the count figure if it's in
   --ink-dim-class dim text; it must pass."
   ===================================================================================== */
console.log('\n=== 1 · CONTRAST, measured from the shipped tokens (AA normal text needs 4.5:1) ===');
console.log(pad('skin', 10) + pad('surface', 22) + pad('--ink-dim', 14) + pad('--ink-soft', 14) + 'verdict');
for (const skin of SKINS) {
  await page.goto('file://' + ROUND + '/frames-phone.html?skin=' + skin, { waitUntil: 'networkidle' });
  const t = await page.evaluate(() => {
    const cs = getComputedStyle(document.documentElement);
    const row = document.querySelector('.mu-song');
    return {
      bg: getComputedStyle(document.querySelector('.screen')).backgroundColor,
      dim: cs.getPropertyValue('--ink-dim').trim(), soft: cs.getPropertyValue('--ink-soft').trim(),
      rowBg: row ? getComputedStyle(row).backgroundColor : 'rgba(0,0,0,0)'
    };
  });
  const bg = parse(t.bg);
  const toRgb = hex => [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16));
  const dim = toRgb(t.dim), soft = toRgb(t.soft);
  const rd = ratio(dim, bg.rgb), rs = ratio(soft, bg.rgb);
  console.log(pad(skin, 10) + pad('phone row on --bg', 22)
    + pad(rd.toFixed(2) + ':1 ' + (rd >= 4.5 ? 'pass' : 'FAIL'), 14)
    + pad(rs.toFixed(2) + ':1 ' + (rs >= 4.5 ? 'pass' : 'FAIL'), 14)
    + (rd >= 4.5 ? '--ink-dim would do' : 'the figure must be --ink-soft'));
}
/* the desktop's striped row sits on a tint over --bg, so it is composited before it is measured */
for (const skin of SKINS) {
  await page.goto('file://' + ROUND + '/frames-desktop.html?skin=' + skin, { waitUntil: 'networkidle' });
  const t = await page.evaluate(() => {
    const cs = getComputedStyle(document.querySelector('.win'));
    const odd = document.querySelector('.trk .tr:nth-child(odd)');
    return { bg: cs.backgroundColor, dim: cs.getPropertyValue('--ink-dim').trim(), soft: cs.getPropertyValue('--ink-soft').trim(), stripe: odd ? getComputedStyle(odd).backgroundColor : 'rgba(0,0,0,0)' };
  });
  const toRgb = hex => [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16));
  const bg = parse(t.bg), stripe = parse(t.stripe);
  const surface = { rgb: over(stripe, bg), a: 1 };
  const rd = ratio(toRgb(t.dim), surface.rgb), rs = ratio(toRgb(t.soft), surface.rgb);
  console.log(pad(skin, 10) + pad('desktop striped row', 22)
    + pad(rd.toFixed(2) + ':1 ' + (rd >= 4.5 ? 'pass' : 'FAIL'), 14)
    + pad(rs.toFixed(2) + ':1 ' + (rs >= 4.5 ? 'pass' : 'FAIL'), 14)
    + (rd >= 4.5 ? '--ink-dim would do' : 'the figure must be --ink-soft'));
}

/* =====================================================================================
   2 · HOW MUCH TITLE SURVIVES — every .mu-song row in a named frame, with the figure off,
   F1, F2 and F3, at both widths and in both languages.
   ===================================================================================== */
console.log('\n=== 2 · THE SONG TITLE, px of visible text (.rv-tt or .t), and what is cut ===');
await page.goto('file://' + ROUND + '/frames-phone.html?skin=aurora', { waitUntil: 'networkidle' });
const titleScan = async id => page.evaluate(fid => {
  const f = document.getElementById(fid); if (!f) return null;
  return [...f.querySelectorAll('.mu-song')].map(r => {
    const t = r.querySelector('.rv-tt') || r.querySelector('.t');
    const pc = r.querySelector('.pc');
    return {
      shown: Math.round(t.getBoundingClientRect().width),
      wants: Math.round(t.scrollWidth),
      cut: t.scrollWidth - t.clientWidth > 1,
      text: (t.textContent || '').trim().slice(0, 18),
      fig: pc ? Math.round(pc.getBoundingClientRect().width) : 0
    };
  });
}, id);

const FRAMES = [
  ['today-songs-412', '412 · no count (today)'],
  ['fig-f1', '412 · F1 the word, right'],
  ['fig-glyph', '412 · F2 glyph + number'],
  ['fig-f3', '412 · F3 in the meta line'],
  ['fig-f1-da', '412 · F1, Danish'],
  ['a-songs-da', '412 · F3, Danish'],
  ['today-songs-360', '360 · no count (today)'],
  ['fig-f1-360', '360 · F1 the word, right'],
  ['fig-f3-360', '360 · F3 in the meta line']
];
for (const [id, label] of FRAMES) {
  const rows = await titleScan(id);
  if (!rows) { console.log(pad(label, 26) + 'FRAME MISSING: ' + id); continue; }
  const cut = rows.filter(r => r.cut).length;
  const worst = rows.reduce((m, r) => (r.shown < m.shown ? r : m), rows[0]);
  console.log(pad(label, 26) + 'figure ' + rpad(rows[0].fig, 3) + ' px · '
    + rpad(cut, 1) + '/' + rows.length + ' titles cut · narrowest ' + rpad(worst.shown, 3) + ' px ("' + worst.text + '")');
}

console.log('\n--- the chipped row (Slow Weather: Remix + Bonus) alone, row by row ---');
for (const [id, label] of FRAMES) {
  const rows = await titleScan(id);
  if (!rows) continue;
  const r = rows[2];
  console.log(pad(label, 26) + 'title ' + rpad(r.shown, 3) + ' of ' + rpad(r.wants, 3) + ' px wanted · shows "' + r.text + '"');
}

/* What F3 DOES cost: the meta line's own tail. The title is untouched, but "Lena Vík — Low Tide
   Radio" becomes "Lena Vík — Low Tide R…". This is the honest price of the recommendation. */
console.log('\n--- what F3 costs instead: the meta line (.s), px of visible artist—album text ---');
for (const [id, label] of [['today-songs-412', '412 · today'], ['fig-f3', '412 · F3'], ['today-songs-360', '360 · today'], ['fig-f3-360', '360 · F3'], ['a-songs-da', '412 · F3, Danish']]) {
  const rows = await page.evaluate(fid => {
    const f = document.getElementById(fid); if (!f) return null;
    return [...f.querySelectorAll('.mu-song .s')].map(s => {
      const g = s.querySelector('.pc-grow') || s;
      return { shown: Math.round(g.getBoundingClientRect().width), wants: Math.round(g.scrollWidth), cut: g.scrollWidth - g.clientWidth > 1 };
    });
  }, id);
  if (!rows) { console.log(pad(label, 20) + 'FRAME MISSING'); continue; }
  console.log(pad(label, 20) + rows.filter(r => r.cut).length + '/' + rows.length + ' meta lines cut · row 1 shows '
    + rows[0].shown + ' of ' + rows[0].wants + ' px');
}

/* The artist page's rows sit in a narrower list (.mu-dbody padding + .mu-list margin), so its
   titles truncate there whether or not a count is drawn. Measured with the figure removed from the
   DOM, because a reader of the picture will otherwise blame the count. */
console.log('\n--- the artist page: does the count move its titles at all? ---');
for (const id of ['a-artist-page']) {
  const r = await page.evaluate(fid => {
    const f = document.getElementById(fid);
    /* one entry per ROW: a chipped row holds .rv-tt inside .t, and a combined selector counts it twice */
    const w = () => [...f.querySelectorAll('.mu-song')].map(r => Math.round((r.querySelector('.rv-tt') || r.querySelector('.t')).getBoundingClientRect().width));
    const before = w();
    const pcs = [...f.querySelectorAll('.mu-song .s .pc')];
    const n = pcs.length;
    pcs.forEach(p => p.remove());   // not restored: this frame is not read again before the reload
    const after = w();
    return { before, after, same: JSON.stringify(before) === JSON.stringify(after), n };
  }, id);
  console.log(pad(id, 20) + r.n + ' figures removed · titles ' + (r.same ? 'DID NOT MOVE (' + r.before.join(', ') + ' px)' : 'moved: ' + r.before.join(',') + ' → ' + r.after.join(',')));
}

console.log('\n=== 2b · THE ALBUM TRACKLIST (.mu-tr), which has no meta line and so no F3 ===');
for (const [id, label] of [['a-album-page', '412 · option A'], ['b-album-page', '412 · option B (today)'], ['a-tight-tr-360', '360 · option A'], ['b-tight-tr-360', '360 · option B (today)']]) {
  const rows = await page.evaluate(fid => {
    const f = document.getElementById(fid); if (!f) return null;
    return [...f.querySelectorAll('.mu-tr')].map(r => {
      const t = r.querySelector('.rv-tt') || r.querySelector('.t');
      const pc = r.querySelector('.pc');
      return { shown: Math.round(t.getBoundingClientRect().width), wants: Math.round(t.scrollWidth), cut: t.scrollWidth - t.clientWidth > 1, text: (t.textContent || '').trim().slice(0, 18), fig: pc ? Math.round(pc.getBoundingClientRect().width) : 0, h: Math.round(r.getBoundingClientRect().height) };
    });
  }, id);
  if (!rows) { console.log(pad(label, 26) + 'FRAME MISSING'); continue; }
  const cut = rows.filter(r => r.cut).length;
  console.log(pad(label, 26) + 'row height ' + rows[0].h + ' px · ' + cut + '/' + rows.length + ' titles cut · '
    + rows.filter(r => r.cut).map(r => '"' + r.text + '" ' + r.shown + 'px').join(', '));
}

/* =====================================================================================
   3 · THE DESKTOP COLUMN against its own longest header
   ===================================================================================== */
console.log('\n=== 3 · THE DESKTOP PLAYS COLUMN (declared 84 px) ===');
await page.goto('file://' + ROUND + '/frames-desktop.html?skin=aurora', { waitUntil: 'networkidle' });
const col = await page.evaluate(() => {
  const read = fid => {
    const f = document.getElementById(fid); if (!f) return null;
    const hd = f.querySelector('.trk .hd span.pl');
    const cell = f.querySelector('.trk .tr .pl');
    const du = f.querySelector('.trk .tr .du');
    const r = f.querySelector('.trk .tr');
    return hd ? {
      header: hd.textContent, headerBox: Math.round(hd.getBoundingClientRect().width),
      headerInk: Math.round(hd.scrollWidth), overflow: hd.scrollWidth - hd.clientWidth,
      cell: Math.round(cell.getBoundingClientRect().width),
      gapToLength: Math.round(du.getBoundingClientRect().left - cell.getBoundingClientRect().right),
      rowH: Math.round(r.getBoundingClientRect().height)
    } : null;
  };
  return { en: read('a-songs-desk'), da: read('fig-songs-desk-da') };
});
for (const [k, v] of Object.entries(col)) {
  if (!v) { console.log(pad(k, 4) + 'FRAME MISSING'); continue; }
  console.log(pad(k, 4) + 'header "' + pad(v.header, 14) + '" ink ' + rpad(v.headerInk, 3) + ' px in a ' + v.headerBox
    + ' px cell · ' + (v.overflow > 0 ? 'OVERFLOWS by ' + v.overflow + ' px (into the empty chips column)' : 'fits')
    + ' · row ' + v.rowH + ' px · gap to Length ' + v.gapToLength + ' px');
}

/* =====================================================================================
   4 · WHERE THE TWO OPTIONS ACTUALLY DIFFER — the screens' markup compared, caption excluded.
   A state where A and B draw the same pixels is not a choice, and saying so is most of the
   answer to "which option".
   ===================================================================================== */
console.log('\n=== 4 · OPTION A vs OPTION B, screen markup compared (the caption is excluded) ===');
for (const [doc, sel, states] of [
  ['frames-phone.html', '.phone', ['songs-played', 'albums-played', 'artists-played', 'songs-added', 'album-page', 'artist-page', 'tight-tr-360', 'tight-song-360', 'big-360', 'songs-da']],
  ['frames-desktop.html', '.win', ['songs-desk', 'albums-desk', 'album-desk']]
]) {
  await page.goto('file://' + ROUND + '/' + doc + '?skin=aurora', { waitUntil: 'networkidle' });
  for (const st of states) {
    const same = await page.evaluate(([s, sl]) => {
      /* the brand mark's gradient id is minted from a counter per frame (PROCESS.md's hidden-frame
         trap), so it differs between any two frames and is normalised out before comparing. */
      const g = p => { const f = document.getElementById(p + '-' + s); const e = f && f.querySelector(sl); return e ? e.innerHTML.replace(/pcg\d+/g, 'ID') : null; };
      return g('a') === g('b');
    }, [st, sel]);
    console.log(pad(st, 18) + (same ? 'IDENTICAL — the two options draw the same screen' : 'differs'));
  }
}

/* =====================================================================================
   5 · DID ANYTHING FAIL TO LOAD
   ===================================================================================== */
console.log('\n=== 5 · PAGE ERRORS AND FAILED REQUESTS ===');
console.log(errs.length ? errs.join('\n') : 'none');

await browser.close();
