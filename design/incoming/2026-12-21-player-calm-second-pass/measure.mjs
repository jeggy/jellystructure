// The film and episode player, Calm, second pass — the measurements REPORT.md states.
//
// scripts/render-design.sh made every still; it does not measure. This prototype sits beside the round
// as design/PROCESS.md allows. Run from the repo root with the repo's own Playwright, in Docker:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-21-player-calm-second-pass/measure.mjs [tv|ph|dk]
// It writes no files.
//
// HOW A CONTRAST IS READ. Chrome over video has no one background, so nothing here is computed from a
// stylesheet value alone. Each frame is photographed with its text and icons not painted, and every
// pixel under each run of text is read back: the figure is the WORST pixel under that text. It is read
// twice — over the round's stand-in picture, and with the picture replaced by plain white, which is the
// hardest video there is. A text-shadow is never counted. Focus is read the same way: the control is
// photographed in focus and again with `.focused` taken off, and the white face is compared with the
// same control at rest and with the page just above it.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';

const BASE = 'file:///work/design/incoming/2026-12-21-player-calm-second-pass/frames.html';
const SURFACES = [
  { sf: 'tv', name: 'TV 1920×1080', vp: { width: 1920, height: 1080 }, skins: ['aurora', 'midnight', 'noir'], set: 'tv' },
  { sf: 'ph', name: 'phone 915×412 dp', vp: { width: 1000, height: 600 }, skins: ['aurora'], set: 'ph' },
  { sf: 'dk', name: 'desktop 1440×900', vp: { width: 1440, height: 900 }, skins: ['aurora'] }
];
const ONLY = process.argv[2] || '';

const HIDE = `
  * { transition: none !important; animation: none !important; }
  .pd-shot * { -webkit-text-fill-color: transparent !important; text-shadow: none !important; }
  .pd-shot svg { visibility: hidden !important; }
  html.m-white .pd-frame > .pd-pic { background: #fff !important; }
  html.m-white .pd-frame > .pd-pic::before, html.m-white .pd-frame > .pd-pic::after { display: none !important; }
`;

/* the Google Fonts @import of design/ravilo/ravilo.css, answered from design/app/fonts/ exactly as
   scripts/render-design.mjs answers it; everything else off this machine is refused. Without it the
   sizes below would be a fallback font's. */
const SELF_HOSTED = { 'Space Grotesk': 'space-grotesk.woff2', 'Sora': 'sora.woff2', 'JetBrains Mono': 'jetbrains-mono.woff2' };
async function localFonts(page) {
  await page.route(url => !/^(file|data|blob|about):/.test(url.href), route => {
    const url = new URL(route.request().url());
    if (url.origin !== 'https://fonts.googleapis.com' || url.pathname !== '/css2') return route.abort();
    const css = [];
    for (const spec of url.searchParams.getAll('family')) {
      const [family, axes = ''] = spec.split(':'), file = SELF_HOSTED[family], m = /^wght@(.+)$/.exec(axes);
      if (!file) return route.abort();
      for (const w of m ? m[1].split(';') : ['400']) css.push(`@font-face { font-family: '${family}'; font-style: normal; font-weight: ${w.replace('..', ' ')}; font-display: swap; src: url('file:///work/design/app/fonts/${file}') format('woff2'); }`);
    }
    return route.fulfill({ status: 200, contentType: 'text/css', body: css.join('\n') });
  });
}

const browser = await chromium.launch();
const dec = await browser.newPage();

/* a screenshot, decoded in a second page: Playwright hands back a PNG, and a canvas reads it */
async function load(buf) {
  await dec.evaluate(async b64 => {
    const img = new Image(); img.src = 'data:image/png;base64,' + b64; await img.decode();
    const c = document.createElement('canvas'); c.width = img.width; c.height = img.height;
    const x = c.getContext('2d', { willReadFrequently: true }); x.drawImage(img, 0, 0);
    window.__d = x.getImageData(0, 0, c.width, c.height);
  }, buf.toString('base64'));
}
const read = job => dec.evaluate(job => {
  const d = window.__d, W = d.width, H = d.height;
  const at = (x, y) => { x = Math.max(0, Math.min(W - 1, Math.round(x))); y = Math.max(0, Math.min(H - 1, Math.round(y))); const i = (y * W + x) * 4; return [d.data[i], d.data[i + 1], d.data[i + 2]]; };
  const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
  const lum = p => 0.2126 * lin(p[0] / 255) + 0.7152 * lin(p[1] / 255) + 0.0722 * lin(p[2] / 255);
  const ratio = (f, b) => { const x = lum(f) + 0.05, y = lum(b) + 0.05; return x > y ? x / y : y / x; };
  if (job.points) return job.points.map(p => at(p[0], p[1]));
  /* the worst pixel under each run of text */
  return job.items.map(it => {
    let worst = 99, ground = null;
    for (const r of it.rects) for (let y = r.y; y < r.y + r.h; y += 2) for (let x = r.x; x < r.x + r.w; x += 2) {
      const g = at(x, y), ink = it.ink.map((c, i) => c * it.a + g[i] * (1 - it.a)), k = ratio(ink, g);
      if (k < worst) { worst = k; ground = g; }
    }
    return { worst, ground };
  });
}, job);

/* a frame is brought into view and given two frames to paint before it is photographed: a control in
   focus is scaled, so it sits on a layer of its own, and a photograph taken in the same tick as the
   scroll has come back without that layer (the face in focus read as the page behind it) */
async function shoot(page, h) {
  await h.scrollIntoViewIfNeeded();
  await page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
  return h.screenshot();
}

const lin = c => (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
const lum = p => 0.2126 * lin(p[0] / 255) + 0.7152 * lin(p[1] / 255) + 0.0722 * lin(p[2] / 255);
const ratio = (f, b) => { const x = lum(f) + 0.05, y = lum(b) + 0.05; return x > y ? x / y : y / x; };
const hex = p => '#' + p.map(c => Math.round(c).toString(16).padStart(2, '0')).join('');
const f2 = n => n.toFixed(2);

/* ---- what a frame holds: its text, its targets, what is in focus, where the panels sit ---------- */
const gather = f => {
  const fr = f.getBoundingClientRect(), cs = e => getComputedStyle(e);
  const rel = r => ({ x: r.left - fr.left, y: r.top - fr.top, w: r.width, h: r.height });
  const nm = e => { const c = e => (e.className && e.className.baseVal === undefined ? '.' + String(e.className).trim().split(/\s+/).filter(k => k !== 'fx' && k !== 'focused').join('.') : e.tagName.toLowerCase()); return c(e) + ' in ' + c(e.parentElement); };
  const paint = e => { const p = e.closest('.dir-A, .dir-B'); return p ? p.className.match(/dir-(\w)/)[1] : 'A'; };
  const text = [], seen = new Map();
  const w = document.createTreeWalker(f, NodeFilter.SHOW_TEXT);
  for (let n; (n = w.nextNode());) {
    if (!n.textContent.trim()) continue;
    const e = n.parentElement; if (!e.getClientRects().length || cs(e).visibility === 'hidden') continue;
    const box = e.getBoundingClientRect(), rg = document.createRange(); rg.selectNodeContents(n);
    const rects = [...rg.getClientRects()].map(r => {
      const l = Math.max(r.left, box.left, fr.left), t = Math.max(r.top, box.top, fr.top), rt = Math.min(r.right, box.right, fr.right), b = Math.min(r.bottom, box.bottom, fr.bottom);
      return { x: l - fr.left, y: t - fr.top, w: rt - l, h: b - t };
    }).filter(r => r.w > 1 && r.h > 1);
    if (!rects.length) continue;
    if (seen.has(e)) { seen.get(e).rects.push(...rects); continue; }
    let a = 1; for (let p = e; p && p !== f.parentElement; p = p.parentElement) a *= parseFloat(cs(p).opacity);
    if (a < .05) continue;   /* a part that is in the frame and not shown in this state */
    const m = cs(e).color.match(/[\d.]+/g).map(Number);
    /* a transform scales what is seen: the size read here is the painted one */
    let k = 1; for (let p = e; p && p !== f.parentElement; p = p.parentElement) { const tf = cs(p).transform; if (tf && tf !== 'none') k *= new DOMMatrixReadOnly(tf).a; }
    const it = { rects, ink: m.slice(0, 3), a: a * (m.length > 3 ? m[3] : 1), size: +(parseFloat(cs(e).fontSize) * k).toFixed(1), weight: +cs(e).fontWeight,
      glyph: !!e.closest('[aria-hidden="true"]') && e.textContent.trim().length < 2, name: nm(e), said: e.textContent.trim().slice(0, 28) };
    seen.set(e, it); text.push(it);
  }
  const targets = [...f.querySelectorAll('.fx, [role=button], [role=tab], [role=option], [role=slider], [role=switch]')].filter(e => e.getClientRects().length).map(e => {
    let a = 1; for (let p = e; p && p !== f.parentElement; p = p.parentElement) a *= parseFloat(cs(p).opacity);
    const r = e.getBoundingClientRect(); let h = r.height, wd = r.width;
    const bf = getComputedStyle(e, '::before'), bh = parseFloat(bf.height), bw = parseFloat(bf.width);
    if (bf.content !== 'none' && bf.position === 'absolute') { if (bh > h) h = bh; if (bw > wd) wd = bw; }   /* a touch band wider than what is painted */
    return { name: nm(e), w: wd, h, a };
  }).filter(t => t.a >= .05);
  const focused = [...f.querySelectorAll('.fx.focused')].map((e, i) => { e.setAttribute('data-m', i); return { i, name: nm(e), row: e.classList.contains('row'), paint: paint(e), r: rel(e.getBoundingClientRect()) }; });
  const boxes = [...f.querySelectorAll('.pd-panel, .pd-slot .pd-arr > *, .pd-group, .pd-clock .ck')].filter(e => e.getClientRects().length).map(e => {
    let a = 1; for (let p = e; p && p !== f.parentElement; p = p.parentElement) a *= parseFloat(cs(p).opacity);
    return { name: nm(e), r: rel(e.getBoundingClientRect()), a };
  }).filter(b => b.a >= .05);
  return { id: f.id, frame: f.classList.contains('pd-frame'), W: fr.width, H: fr.height, gut: parseFloat(cs(f).getPropertyValue('--gut')) || 0, text, targets, focused, boxes };
};

for (const S of SURFACES) {
  if (ONLY && ONLY !== S.sf) continue;
  for (const skin of S.skins) {
    const all = [], focus = [];
    for (const q of ['?sf=' + S.sf].concat(S.set && skin === 'aurora' ? ['?set=' + S.set] : [])) {
      const page = await browser.newPage({ viewport: S.vp });
      await localFonts(page);
      await page.goto(BASE + q);
      await page.evaluate(() => document.fonts.ready);
      await page.waitForTimeout(300);
      await page.addStyleTag({ content: HIDE });
      /* a skin that is not the frame's own is put on every frame: measured, not drawn */
      if (skin !== 'aurora') await page.evaluate(s => document.querySelectorAll('.pd-frame').forEach(f => f.setAttribute('data-skin', s)), skin);
      const ids = await page.evaluate(() => [...document.querySelectorAll('.pd-shot')].map(f => f.id));
      for (const id of ids) {
        const h = await page.$('#' + id), g = await h.evaluate(gather);
        for (const pass of g.frame ? ['drawn', 'white'] : ['drawn']) {
          await page.evaluate(p => document.documentElement.classList.toggle('m-white', p === 'white'), pass);
          await load(await shoot(page, h));
          const res = await read({ items: g.text });
          g.text.forEach((t, i) => { t[pass] = res[i].worst; t[pass + 'Ground'] = res[i].ground; });
          /* focus: the face in focus (or the ring), then the same control and the page with focus taken off */
          if (S.sf === 'tv' && g.frame && g.focused.length) {
            const on = await read({ points: g.focused.flatMap(x => [[x.r.x + 8, x.r.y + x.r.h / 2], [x.r.x + 2, x.r.y + x.r.h / 2]]) });
            await h.evaluate(f => f.querySelectorAll('[data-m]').forEach(e => e.classList.remove('focused')));
            const rest = await h.evaluate(f => { const fr = f.getBoundingClientRect(); return [...f.querySelectorAll('[data-m]')].map(e => { const r = e.getBoundingClientRect(); return { x: r.left - fr.left, y: r.top - fr.top, w: r.width, h: r.height }; }); });
            await load(await shoot(page, h));
            const off = await read({ points: rest.flatMap(r => [[r.x + 8, r.y + r.h / 2], [r.x + r.w / 2, r.y - 8]]) });
            await h.evaluate(f => f.querySelectorAll('[data-m]').forEach(e => e.classList.add('focused')));
            g.focused.forEach((x, i) => {
              const ind = on[i * 2], face = off[i * 2], pg = x.row ? face : off[i * 2 + 1];
              focus.push({ id, paint: x.paint, pass, name: x.name, ind, face, page: pg, vsFace: ratio(ind, face), vsPage: x.row ? null : ratio(ind, pg) });
            });
          }
        }
        await page.evaluate(() => document.documentElement.classList.remove('m-white'));
        all.push(g);
      }
      await page.close();
    }

    console.log(`\n================ ${S.name} · ${skin}${skin === 'aurora' ? '' : ' (put on every frame; drawn only where the round draws it)'} ================`);
    const T = all.flatMap(g => g.text.map(t => ({ ...t, id: g.id, frame: g.frame })));
    /* the TV's large-text exemption starts at 48 px (house rule); a pointer surface uses WCAG's 24 px / 18.66 px bold */
    const need = t => (S.sf === 'tv' ? t.size >= 48 : t.size >= 24 || (t.size >= 18.66 && t.weight >= 700)) ? 3 : 4.5;
    console.log(`${all.length} frames, ${T.length} runs of text`);
    for (const pass of ['drawn', 'white']) {
      const P = T.filter(t => !t.glyph && t[pass] != null);
      const bad = P.filter(t => t[pass] < need(t)).sort((a, b) => a[pass] - b[pass]);
      const low = [...P].sort((a, b) => a[pass] - b[pass])[0];
      console.log(`text, ${pass === 'drawn' ? 'over the stand-in picture' : 'over plain white video'}: lowest ${f2(low[pass])}:1 — "${low.said}" ${low.name} (${low.size}px, ${hex(low.ink)}${low.a < 1 ? ' @' + f2(low.a) : ''} on ${hex(low[pass + 'Ground'])}) in ${low.id}; ${bad.length} under their minimum`);
      const said = new Set();
      for (const t of bad) { const k = t.name + '|' + t.said; if (said.has(k) || said.size >= 16) continue; said.add(k); console.log(`     ${f2(t[pass])}:1 (needs ${need(t)}) "${t.said}" ${t.name} ${t.size}px ${hex(t.ink)}${t.a < 1 ? ' @' + f2(t.a) : ''} on ${hex(t[pass + 'Ground'])} · ${t.id}`); }
      /* the Settings frames draw the shipped toggle row; the player's own lowest is said apart from it */
      const own = P.filter(t => !/-setting/.test(t.id)).sort((a, b) => a[pass] - b[pass])[0];
      if (own && own !== low) console.log(`     the player's own frames: lowest ${f2(own[pass])}:1 — "${own.said}" ${own.name} (${own.size}px ${hex(own.ink)}${own.a < 1 ? ' @' + f2(own.a) : ''} on ${hex(own[pass + 'Ground'])}) · ${own.id}`);
      /* the parts the owner asked about, by name */
      const part = (label, pick) => {
        const L = P.filter(pick).sort((a, b) => a[pass] - b[pass])[0];
        if (L) console.log(`     ${label}: lowest ${f2(L[pass])}:1 — "${L.said}" (${L.size}px ${hex(L.ink)}${L.a < 1 ? ' @' + f2(L.a) : ''} on ${hex(L[pass + 'Ground'])}) · ${L.id}`);
      };
      part('the clock, top right', t => /\.pd-clock|\.ck/.test(t.name));
      part('"−33:28 · Ends at"', t => /\.rt |\.ends /.test(t.name));
      part('"Back · Hide controls"', t => /\.pd-keys\.hint/.test(t.name));
      part('a chosen row, any paint', t => /\.on2/.test(t.name));
      part('anything at 70 % ink (a quiet list, a resting tab)', t => Math.abs(t.a - .7) < .005);
    }
    if (skin === 'aurora') {
      const sizes = new Map(); T.forEach(t => { const k = t.size; if (!sizes.has(k)) sizes.set(k, new Set()); sizes.get(k).add((t.glyph ? '[glyph] ' : '') + t.name); });
      const order = [...sizes.keys()].sort((a, b) => a - b);
      console.log(`text sizes: ${order.map(k => k + 'px').join(', ')}`);
      for (const k of order.slice(0, 3)) console.log(`     ${k}px: ${[...sizes.get(k)].slice(0, 10).join(' · ')}`);
      const tg = all.flatMap(g => g.targets.map(t => ({ ...t, id: g.id }))).sort((a, b) => Math.min(a.w, a.h) - Math.min(b.w, b.h));
      const seenT = new Set(); let n = 0;
      console.log('smallest targets:');
      for (const t of tg) { if (seenT.has(t.name)) continue; seenT.add(t.name); console.log(`     ${t.w.toFixed(1)} × ${t.h.toFixed(1)}  ${t.name} · ${t.id}`); if (++n >= 8) break; }
      if (S.sf === 'tv') {
        let out = 0;
        for (const g of all.filter(g => g.frame)) {
          for (const x of g.focused) { if (x.r.x < g.gut - 0.5 || x.r.x + x.r.w > g.W - g.gut + 0.5) { out++; console.log(`     OUTSIDE THE GUTTER in focus: ${x.name} ${x.r.x.toFixed(1)}–${(x.r.x + x.r.w).toFixed(1)} · ${g.id}`); } }
          for (const b of g.boxes) if (b.r.x < g.gut - 0.5 || b.r.x + b.r.w > g.W - g.gut + 0.5) { out++; console.log(`     OUTSIDE THE GUTTER: ${b.name} ${b.r.x.toFixed(1)}–${(b.r.x + b.r.w).toFixed(1)} · ${g.id}`); }
        }
        const g0 = all.find(g => g.frame);
        console.log(`gutter ${g0.gut}px: ${out ? out + ' outside' : 'every panel, the group, the clock, the action slot and every focused control is inside it'}`);
      }
      /* how much of the picture the open panel takes */
      for (const g of all) {
        const p = g.boxes.find(b => b.name.startsWith('.pd-panel') && !/pd-nu/.test(b.name));
        if (!p || !/07-tracks-open|13-tracks-picture|14-tabs-subs|04-tracks/.test(g.id)) continue;
        console.log(`panel in ${g.id}: ${p.r.w.toFixed(0)} × ${p.r.h.toFixed(0)} at ${p.r.x.toFixed(0)},${p.r.y.toFixed(0)} — ${(p.r.w * p.r.h / (g.W * g.H) * 100).toFixed(0)} % of the screen's area`);
      }
    }
    if (S.sf === 'tv') {
      console.log(`-- focus on video · ${skin} — the mark (the white face in focus, on Calm and on the title's colour) against the same face at rest and against the page just above it --`);
      for (const pass of ['drawn', 'white']) for (const paint of ['A', 'B']) {
        const F = focus.filter(x => x.paint === paint && x.pass === pass);
        if (!F.length) continue;
        const loF = [...F].sort((a, b) => a.vsFace - b.vsFace)[0], P = F.filter(x => x.vsPage != null), loP = [...P].sort((a, b) => a.vsPage - b.vsPage)[0];
        console.log(`${{ A: 'Calm  ', B: 'colour' }[paint]} ${pass === 'drawn' ? 'stand-in' : 'white   '}: ${F.length} focused controls · lowest against its own resting face ${f2(loF.vsFace)}:1 (${hex(loF.ind)} on ${hex(loF.face)}, ${loF.name} · ${loF.id})${loP ? ` · lowest against the page ${f2(loP.vsPage)}:1 (${hex(loP.ind)} on ${hex(loP.page)}, ${loP.name} · ${loP.id})` : ''}`);
        for (const x of F.filter(x => x.vsFace < 3 || (x.vsPage != null && x.vsPage < 3))) console.log(`     UNDER 3:1 — ${x.name} · ${x.id}: face ${f2(x.vsFace)}${x.vsPage != null ? ', page ' + f2(x.vsPage) : ''}`);
      }
    }
  }
}
await browser.close();
