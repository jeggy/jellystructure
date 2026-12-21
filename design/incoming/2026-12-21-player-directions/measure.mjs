// The film and episode player, three directions — the measurements REPORT.md states.
//
// scripts/render-design.sh made every PNG; it does not measure. This prototype sits beside the round as
// design/PROCESS.md allows. Run from the repo root with the repo's own Playwright, in Docker:
//   docker run --rm -v "$PWD":/work -w /work -v ~/.cache/ms-playwright:/ms-playwright-host \
//     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp --user "$(id -u):$(id -g)" \
//     --network none mcr.microsoft.com/playwright:v1.45.0-noble \
//     node design/incoming/2026-12-21-player-directions/measure.mjs
// It writes no files.
//
// HOW A CONTRAST IS READ. Chrome over video has no one background, so nothing here is computed from a
// stylesheet value alone. Each frame is photographed with its text and icons not painted, and every
// pixel under each run of text is read back: the figure is the WORST pixel under that text. It is read
// twice — over the round's stand-in picture, and with the picture replaced by plain white, which is the
// hardest video there is. A text-shadow is never counted. A focus treatment is read the same way: the
// control is photographed in focus and again with `.focused` taken off, and the two faces and the page
// just above the control are compared.
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';

const BASE = 'file:///work/design/incoming/2026-12-21-player-directions/frames.html';
const SURFACES = [
  { sf: 'tv', name: 'TV 1920×1080', vp: { width: 1920, height: 1080 }, skins: ['aurora', 'midnight', 'noir'] },
  { sf: 'ph', name: 'phone 915×412 dp', vp: { width: 1000, height: 600 }, skins: ['aurora'] },
  { sf: 'dk', name: 'desktop 1440×900', vp: { width: 1440, height: 900 }, skins: ['aurora'] }
];
const ONLY = process.argv[2] || '';   // e.g. `tv`, `ph`, `dk`, `sheet` — one part of the run

const HIDE = `
  * { transition: none !important; animation: none !important; }
  .pd-frame *, .fs-sheet * { -webkit-text-fill-color: transparent !important; text-shadow: none !important; }
  .pd-frame svg, .fs-sheet svg { visibility: hidden !important; }
  html.m-white .pd-frame > .pd-pic { background: #fff !important; }
  html.m-white .pd-frame > .pd-pic::before, html.m-white .pd-frame > .pd-pic::after { display: none !important; }
`;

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
  const text = [], seen = new Map();
  const w = document.createTreeWalker(f, NodeFilter.SHOW_TEXT);
  for (let n; (n = w.nextNode());) {
    if (!n.textContent.trim()) continue;
    const e = n.parentElement; if (!e.getClientRects().length) continue;
    const box = e.getBoundingClientRect(), rg = document.createRange(); rg.selectNodeContents(n);
    const rects = [...rg.getClientRects()].map(r => {
      const l = Math.max(r.left, box.left, fr.left), t = Math.max(r.top, box.top, fr.top), rt = Math.min(r.right, box.right, fr.right), b = Math.min(r.bottom, box.bottom, fr.bottom);
      return { x: l - fr.left, y: t - fr.top, w: rt - l, h: b - t };
    }).filter(r => r.w > 1 && r.h > 1);
    if (!rects.length) continue;
    if (seen.has(e)) { seen.get(e).rects.push(...rects); continue; }
    let a = 1; for (let p = e; p && p !== f.parentElement; p = p.parentElement) a *= parseFloat(cs(p).opacity);
    const m = cs(e).color.match(/[\d.]+/g).map(Number);
    const it = { rects, ink: m.slice(0, 3), a: a * (m.length > 3 ? m[3] : 1), size: parseFloat(cs(e).fontSize), weight: +cs(e).fontWeight,
      glyph: !!e.closest('[aria-hidden="true"]') && e.textContent.trim().length < 2, name: nm(e), said: e.textContent.trim().slice(0, 28) };
    seen.set(e, it); text.push(it);
  }
  const targets = [...f.querySelectorAll('.fx, [role=button], [role=tab], [role=option], [role=slider]')].filter(e => e.getClientRects().length).map(e => {
    const r = e.getBoundingClientRect(); let h = r.height;
    const bf = getComputedStyle(e, '::before'), band = parseFloat(bf.height); if (bf.content !== 'none' && band > h) h = band;   /* a touch band wider than what is painted */
    return { name: nm(e), w: r.width, h };
  });
  const focused = [...f.querySelectorAll('.fx.focused')].map((e, i) => { e.setAttribute('data-m', i); const t = e.classList.contains('pd-epc') ? e.querySelector('.th') : e; return { i, name: nm(e), row: e.classList.contains('row'), tile: t !== e, r: rel(t.getBoundingClientRect()) }; });
  const boxes = [...f.querySelectorAll('.pd-panel, .pd-slot > *, .pd-group')].filter(e => e.getClientRects().length).map(e => ({ name: nm(e), r: rel(e.getBoundingClientRect()) }));
  const tick = f.querySelector('.pd-tick'), bar = f.querySelector('.pd-bar');
  return { id: f.id, dir: (f.className.match(/dir-(\w)/) || [])[1], W: fr.width, H: fr.height, gut: parseFloat(cs(f).getPropertyValue('--gut')), text, targets, focused, boxes,
    tick: tick ? { w: tick.getBoundingClientRect().width, h: tick.getBoundingClientRect().height, bar: bar.getBoundingClientRect().height, n: f.querySelectorAll('.pd-tick').length } : null };
};

for (const S of SURFACES) {
  if (ONLY && ONLY !== S.sf) continue;
  for (const skin of S.skins) {
    const page = await browser.newPage({ viewport: S.vp });
    await page.goto(BASE + '?sf=' + S.sf);
    await page.evaluate(() => document.fonts.ready);
    await page.addStyleTag({ content: HIDE });
    /* a skin that is not the frame's own is put on every frame: measured, not drawn */
    if (skin !== 'aurora') await page.evaluate(s => document.querySelectorAll('.pd-frame').forEach(f => f.setAttribute('data-skin', s)), skin);
    const ids = await page.evaluate(() => [...document.querySelectorAll('.pd-frame')].map(f => f.id));
    const all = [], focus = [];
    for (const id of ids) {
      const h = await page.$('#' + id), g = await h.evaluate(gather);
      for (const pass of ['drawn', 'white']) {
        await page.evaluate(p => document.documentElement.classList.toggle('m-white', p === 'white'), pass);
        await load(await h.screenshot());
        const res = await read({ items: g.text });
        g.text.forEach((t, i) => { t[pass] = res[i].worst; t[pass + 'Ground'] = res[i].ground; });
        /* focus: the face in focus (or the ring), then the same control and the page with focus taken off */
        if (S.sf === 'tv' && g.focused.length) {
          const C = g.dir === 'C';
          const on = await read({ points: g.focused.flatMap(x => [[x.r.x + 8, x.r.y + x.r.h / 2], [x.r.x + (x.row ? 2 : -2), x.r.y + x.r.h / 2]]) });
          await h.evaluate(f => f.querySelectorAll('[data-m]').forEach(e => e.classList.remove('focused')));
          const rest = await h.evaluate(f => { const fr = f.getBoundingClientRect(); return [...f.querySelectorAll('[data-m]')].map(e => { const t = e.classList.contains('pd-epc') ? e.querySelector('.th') : e, r = t.getBoundingClientRect(); return { x: r.left - fr.left, y: r.top - fr.top, w: r.width, h: r.height }; }); });
          await load(await h.screenshot());
          const off = await read({ points: rest.flatMap(r => [[r.x + 8, r.y + r.h / 2], [r.x + r.w / 2, r.y - 8]]) });
          await h.evaluate(f => f.querySelectorAll('[data-m]').forEach(e => e.classList.add('focused')));
          g.focused.forEach((x, i) => {
            const ind = C ? on[i * 2 + 1] : on[i * 2], face = off[i * 2], pg = x.row ? face : off[i * 2 + 1];
            focus.push({ id, dir: g.dir, pass, name: x.name, ind, face, page: pg, vsFace: ratio(ind, face), vsPage: x.row ? null : ratio(ind, pg) });
          });
        }
      }
      all.push(g);
    }
    await page.evaluate(() => document.documentElement.classList.remove('m-white'));

    console.log(`\n================ ${S.name} · ${skin}${skin === 'aurora' ? '' : ' (put on every frame; drawn only where the round draws it)'} ================`);
    for (const dir of ['A', 'B', 'C']) {
      const fr = all.filter(g => g.dir === dir), T = fr.flatMap(g => g.text.map(t => ({ ...t, id: g.id })));
      /* the TV's large-text exemption starts at 48 px (house rule); a pointer surface uses WCAG's 24 px / 18.66 px bold */
      const need = t => (S.sf === 'tv' ? t.size >= 48 : t.size >= 24 || (t.size >= 18.66 && t.weight >= 700)) ? 3 : 4.5;
      console.log(`\n-- ${dir} · ${fr.length} frames, ${T.length} runs of text --`);
      for (const pass of ['drawn', 'white']) {
        const bad = T.filter(t => !t.glyph && t[pass] < need(t)).sort((a, b) => a[pass] - b[pass]);
        const low = [...T].filter(t => !t.glyph).sort((a, b) => a[pass] - b[pass])[0];
        console.log(`text, ${pass === 'drawn' ? 'over the stand-in picture' : 'over plain white video'}: lowest ${f2(low[pass])}:1 — "${low.said}" ${low.name} (${low.size}px, ${hex(low.ink)}${low.a < 1 ? ' @' + f2(low.a) : ''} on ${hex(low[pass + 'Ground'])}) in ${low.id}; ${bad.length} under their minimum`);
        const said = new Set();
        for (const t of bad) { const k = t.name + '|' + t.said; if (said.has(k) || said.size >= 14) continue; said.add(k); console.log(`     ${f2(t[pass])}:1 (needs ${need(t)}) "${t.said}" ${t.name} ${t.size}px ${hex(t.ink)}${t.a < 1 ? ' @' + f2(t.a) : ''} on ${hex(t[pass + 'Ground'])} · ${t.id}`); }
      }
      if (skin !== 'aurora') continue;
      const sizes = new Map(); T.forEach(t => { const k = t.size; if (!sizes.has(k)) sizes.set(k, new Set()); sizes.get(k).add((t.glyph ? '[glyph] ' : '') + t.name); });
      const order = [...sizes.keys()].sort((a, b) => a - b);
      console.log(`text sizes: ${order.map(k => k + 'px').join(', ')}`);
      for (const k of order.slice(0, 3)) console.log(`     ${k}px: ${[...sizes.get(k)].slice(0, 10).join(' · ')}`);
      const tg = fr.flatMap(g => g.targets.map(t => ({ ...t, id: g.id }))).sort((a, b) => Math.min(a.w, a.h) - Math.min(b.w, b.h));
      const seenT = new Set(); let n = 0;
      console.log('smallest targets:');
      for (const t of tg) { if (seenT.has(t.name)) continue; seenT.add(t.name); console.log(`     ${t.w.toFixed(1)} × ${t.h.toFixed(1)}  ${t.name} · ${t.id}`); if (++n >= 6) break; }
      if (S.sf === 'tv') {
        let out = 0;
        for (const g of fr) {
          const pad = dir === 'C' ? 4 : 0;
          for (const x of g.focused) if (x.r.x - (x.row ? 0 : pad) < g.gut - 0.5 || x.r.x + x.r.w + (x.row ? 0 : pad) > g.W - g.gut + 0.5) { out++; console.log(`     OUTSIDE THE GUTTER in focus: ${x.name} ${x.r.x.toFixed(1)}–${(x.r.x + x.r.w).toFixed(1)} · ${g.id}`); }
          for (const b of g.boxes) if (b.r.x < g.gut - 0.5 || b.r.x + b.r.w > g.W - g.gut + 0.5) { out++; console.log(`     OUTSIDE THE GUTTER: ${b.name} ${b.r.x.toFixed(1)}–${(b.r.x + b.r.w).toFixed(1)} · ${g.id}`); }
        }
        console.log(`gutter ${fr[0].gut}px: ${out ? out + ' outside' : 'every panel, the group, the action slot and every focused control (ring included) is inside it'}`);
      }
      /* how much of the picture an open panel takes */
      for (const g of fr) {
        const p = g.boxes.find(b => / in \.pd-chrome| in \.pd-group/.test(b.name) && b.name.startsWith('.pd-panel')), grp = g.boxes.find(b => b.name.startsWith('.pd-group'));
        if (!p || !/04-audio-subs/.test(g.id)) continue;
        const top = Math.min(p.r.y, grp ? grp.r.y : 1e9);
        console.log(`panel in ${g.id}: ${p.r.w.toFixed(0)} × ${p.r.h.toFixed(0)} at ${p.r.x.toFixed(0)},${p.r.y.toFixed(0)} — ${(p.r.w * p.r.h / (g.W * g.H) * 100).toFixed(0)} % of the screen's area; chrome and panel together start ${(100 - top / g.H * 100).toFixed(0)} % up from the bottom`);
      }
      const tk = fr.find(g => g.tick); if (tk) console.log(`chapter ticks in ${tk.id}: ${tk.tick.n} ticks, ${tk.tick.w}px wide on a ${tk.tick.bar}px bar`);
    }
    if (S.sf === 'tv') {
      console.log(`\n-- focus on video · ${skin} — the mark (A, B: the face in focus; C: the ring) against the same face at rest and against the page just above it --`);
      for (const pass of ['drawn', 'white']) for (const dir of ['A', 'B', 'C']) {
        const F = focus.filter(x => x.dir === dir && x.pass === pass && !/13-tizen/.test(x.id) && (skin === 'noir' ? true : !/12-noir/.test(x.id)));
        const loF = [...F].sort((a, b) => a.vsFace - b.vsFace)[0], P = F.filter(x => x.vsPage != null), loP = [...P].sort((a, b) => a.vsPage - b.vsPage)[0];
        console.log(`${dir} ${pass === 'drawn' ? 'stand-in' : 'white   '}: ${F.length} focused controls · lowest against its own resting face ${f2(loF.vsFace)}:1 (${hex(loF.ind)} on ${hex(loF.face)}, ${loF.name} · ${loF.id}) · lowest against the page ${f2(loP.vsPage)}:1 (${hex(loP.ind)} on ${hex(loP.page)}, ${loP.name} · ${loP.id})`);
        for (const x of F.filter(x => x.vsFace < 3 || (x.vsPage != null && x.vsPage < 3))) console.log(`     UNDER 3:1 — ${x.name} · ${x.id}: face ${f2(x.vsFace)}${x.vsPage != null ? ', page ' + f2(x.vsPage) : ''}`);
      }
    }
    await page.close();
  }
}

/* ---- the focus sheet: every control row, every direction, on the page's own ground --------------- */
if (!ONLY || ONLY === 'sheet') {
  for (const skin of ['aurora', 'midnight', 'noir']) {
    const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
    await page.goto(BASE + '?sheet=1');
    await page.evaluate(() => document.fonts.ready);
    await page.addStyleTag({ content: HIDE });
    /* midnight is not drawn: the aurora sheet takes its tokens, and B's fallback takes its accent */
    if (skin === 'midnight') await page.evaluate(() => {
      const s = document.querySelector('.fs-sheet'); s.setAttribute('data-skin', 'midnight');
      const acc = getComputedStyle(s).getPropertyValue('--accent').trim();
      s.querySelectorAll('.fs-cell.dir-B').forEach(c => { if (!c.querySelector('.fs-onpic')) c.setAttribute('style', window.PDKit.pcVars(acc)); });
    });
    const h = (await page.$$('.fs-sheet'))[skin === 'noir' ? 1 : 0];
    const g = await h.evaluate(s => {
      const sr = s.getBoundingClientRect(), rows = [];
      s.querySelectorAll('.fs-row:not(.head)').forEach(row => {
        const label = row.querySelector('.fs-lab').textContent.trim();
        row.querySelectorAll('.fs-cell:not(.today)').forEach(cell => {
          const b = cell.querySelectorAll('.fs-spec .box > *'), q = e => { const r = e.getBoundingClientRect(); return { x: r.left - sr.left, y: r.top - sr.top, w: r.width, h: r.height }; };
          rows.push({ label, dir: cell.className.match(/dir-(\w)/)[1], tile: b[0].classList.contains('tile'), rest: q(b[0]), foc: q(b[1]) });
        });
      });
      return rows;
    });
    await load(await h.screenshot());
    const px = await read({ points: g.flatMap(r => { const ry = r.rest.y + r.rest.h / 2, fy = r.foc.y + r.foc.h / 2; return [[r.rest.x + 8, ry], [r.rest.x - 12, ry], [r.foc.x + 8, fy], [r.foc.x - 2, fy]]; }) });
    console.log(`\n================ focus sheet · ${skin}${skin === 'midnight' ? ' (measured, not drawn)' : ''} ================`);
    console.log('row · direction · the mark · against the control at rest · against the page');
    g.forEach((r, i) => {
      const [face, pg, fface, edge] = px.slice(i * 4, i * 4 + 4);
      const ind = r.dir === 'C' || r.tile ? edge : fface;
      console.log(`${r.label.padEnd(18)} ${r.dir}  ${hex(ind)}  ${r.tile ? 'a poster has no face of its own' : f2(ratio(ind, face)) + ':1 on ' + hex(face)}  ·  ${f2(ratio(ind, pg))}:1 on ${hex(pg)}${!r.tile && (ratio(ind, face) < 3 || ratio(ind, pg) < 3) || r.tile && ratio(ind, pg) < 3 ? '   UNDER 3:1' : ''}`);
    });
    await page.close();
  }
}
await browser.close();
