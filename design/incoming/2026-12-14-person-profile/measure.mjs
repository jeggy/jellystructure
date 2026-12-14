/* The round's geometry, measured in the renderer rather than asserted in prose.
 *
 * A number from a canvas is only as good as what it actually measured: the 2026-12-04 round's
 * first two measurements lied (a Range reports a text node's UNCLIPPED extent, so an ellipsised
 * title read as the rightmost thing on the line). Everything here is read from
 * getBoundingClientRect on a laid-out element, and every x is checked against the 64 px gutter.
 *
 * Run (the same image and cache render-design.sh uses):
 *   docker run --rm -v "$PWD":/work -w /work \
 *     -v "$HOME/.cache/ms-playwright":/ms-playwright-host \
 *     -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp \
 *     --user "$(id -u):$(id -g)" --network none \
 *     mcr.microsoft.com/playwright:v1.45.0-noble \
 *     node design/incoming/2026-12-14-person-profile/measure.mjs
 */
import { chromium } from '/work/tests/node_modules/playwright/index.mjs';
import { pathToFileURL } from 'node:url';

const ROOT = '/work/design/incoming/2026-12-14-person-profile/';
const out = [];
const say = s => { out.push(s); console.log(s); };

const browser = await chromium.launch();

/* ---------------- the TV ---------------- */
{
  const page = await browser.newPage({ viewport: { width: 1980, height: 1200 } });
  const errs = [];
  page.on('pageerror', e => errs.push(String(e)));
  await page.goto(pathToFileURL(ROOT + 'frames-tv.html').href, { waitUntil: 'networkidle' });
  if (errs.length) { console.error('PAGE ERRORS:', errs); process.exit(1); }

  const m = await page.evaluate(() => {
    const r = {};
    const box = (frame, sel) => {
      const f = document.getElementById(frame); if (!f) return null;
      const e = f.querySelector(sel); if (!e) return null;
      const a = f.getBoundingClientRect(), b = e.getBoundingClientRect();
      return { x: +(b.left - a.left).toFixed(1), y: +(b.top - a.top).toFixed(1),
               w: +b.width.toFixed(1), h: +b.height.toFixed(1),
               right: +(b.right - a.left).toFixed(1), bottom: +(b.bottom - a.top).toFixed(1) };
    };
    const frames = ['a-arrival', 'a-loading', 'a-failed', 'a-collapsed', 'a-died', 'a-nophoto',
                    'a-longest', 'a-da', 'a-fo', 'b-arrival', 'c-arrival', 'tizen-arrival'];
    r.frames = {};
    for (const f of frames) {
      r.frames[f] = {
        stage: (() => { const e = document.getElementById(f); const b = e.getBoundingClientRect();
          return { w: +b.width.toFixed(1), h: +b.height.toFixed(1) }; })(),
        band: box(f, '.pp-band') || box(f, '.pp-head'),
        fbar: box(f, '.pp-fbar'),
        /* an UNFOCUSED tile: `.tile.focused` carries scale(1.07), and a rect of a transformed
           box is the painted box, not the laid-out one */
        poster1: box(f, '.grid-row .tile.poster:not(.focused)'),
        poster1f: box(f, '.grid-row .tile.poster.focused'),
        photo: box(f, '.pp-photo'),
        cluster: box(f, '.bhmeta'),
        more: box(f, '.pp-more'),
        bio: box(f, '.pp-bio'),
        sort: box(f, '.fsort'),
      };
    }
    /* the widest text node in every TV frame, against the 64 px gutter */
    r.overflow = [];
    document.querySelectorAll('.pp-tv.pp-shot').forEach(f => {
      const a = f.getBoundingClientRect();
      f.querySelectorAll('*').forEach(e => {
        if (e.children.length) return;
        if (!(e.textContent || '').trim()) return;                 // layout boxes, not text nodes
        if (e.closest('.tile.focused')) return;                    // the shipped scale(1.07) on a
        // focused tile at the gutter is DEB-7398-era behaviour, not this round's: a focused poster
        // in column one paints 7.4 px outside raviloHPad on every browse page today.
        const b = e.getBoundingClientRect();
        if (!b.width) return;
        const left = b.left - a.left, right = b.right - a.left;
        if (right > 1920 - 64 + 0.5 || left < 64 - 0.5) {
          r.overflow.push({ frame: f.id, cls: e.className || e.tagName,
            text: (e.textContent || '').slice(0, 34), left: +left.toFixed(1), right: +right.toFixed(1) });
        }
      });
    });
    /* The SHIPPED focus treatments at the gutter. `.fsort` is pinned to raviloHPad by
       `margin-left: auto` and takes scale(1.05) plus a 4 px ring when focused, so its PAINTED box
       reaches past the gutter on every browse page today — not this round's doing, but this round
       is where it was measured. */
    r.gutter = {};
    const paint = (name, sel) => {
      const e = document.querySelector(sel); if (!e) return;
      const f = e.closest('.pp-tv'); if (!f) return;
      const a = f.getBoundingClientRect(), b = e.getBoundingClientRect();
      const ring = parseFloat(getComputedStyle(e).boxShadow.match(/(\d+(?:\.\d+)?)px/g)?.slice(-1)[0] || 0);
      r.gutter[name] = { right: +(b.right - a.left).toFixed(1),
        painted: +(b.right - a.left + 4).toFixed(1), limit: 1856 };
    };
    paint('fsort_focused', '#a-focus-sort .fsort.focused');
    paint('facet_focused', '#a-focus-facet .facet.focused');
    paint('more_focused_B', '#b-focus-more .pp-more.focused');

    /* contrast of the quiet parts against the page colour */
    const lum = c => { const s = c.map(v => { v /= 255; return v <= .03928 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); });
      return .2126 * s[0] + .7152 * s[1] + .0722 * s[2]; };
    const px = s => s.match(/\d+/g).slice(0, 3).map(Number);
    const ratio = (a, b) => { const l1 = lum(px(a)), l2 = lum(px(b));
      return +(((Math.max(l1, l2) + .05) / (Math.min(l1, l2) + .05))).toFixed(2); };
    const stage = document.querySelector('.pp-tv');
    const bg = getComputedStyle(stage).backgroundColor;
    r.contrast = {};
    const probe = (name, sel) => { const e = document.querySelector(sel); if (e) r.contrast[name] = ratio(getComputedStyle(e).color, bg); };
    probe('name', '.pp-band .pp-name');
    probe('facts', '.pp-band .pp-fact');
    probe('bio', '.pp-band .pp-bio');
    probe('cluster', '.pp-band .bhmeta');
    probe('more', '.pp-more');
    probe('skeleton_vs_page', '.pp-sk');
    const sk = document.querySelector('.pp-sk');
    if (sk) r.contrast.skeleton_fill = ratio(getComputedStyle(sk).backgroundColor, bg);
    return r;
  });

  const f = m.frames;
  say('==== TV, 1920 x 1080 (stage px; halve for dp; the Tizen px is the stage px) ====');
  for (const k of Object.keys(f)) {
    const v = f[k];
    say(`${k.padEnd(14)} stage ${v.stage.w}x${v.stage.h}  profile y ${v.band && v.band.y}..${v.band && v.band.bottom}` +
        `  facet y ${v.fbar && v.fbar.y}  grid row1 y ${v.poster1 && v.poster1.y}` +
        `  poster ${v.poster1 && v.poster1.w}x${v.poster1 && v.poster1.h}` +
        `  row1 bottom ${v.poster1 && v.poster1.bottom}`);
  }
  say('');
  say('A arrival: photo ' + JSON.stringify(f['a-arrival'].photo));
  say('A arrival: cluster ' + JSON.stringify(f['a-arrival'].cluster));
  say('A arrival: More ' + JSON.stringify(f['a-arrival'].more));
  say('A arrival: bio ' + JSON.stringify(f['a-arrival'].bio));
  say('B arrival: poster ' + JSON.stringify(f['b-arrival'].poster1));
  say('');
  say('FR-4 — the facet bar\'s y in every A state (loading, arrival, failed, died, no photo):');
  say('  ' + ['a-loading', 'a-arrival', 'a-failed', 'a-died', 'a-nophoto'].map(k => `${k}=${f[k].fbar.y}`).join('  '));
  say('FR-3 — collapsed is the shipped header: facet y ' + f['a-collapsed'].fbar.y +
      ', grid row1 y ' + f['a-collapsed'].poster1.y + ' (DEB-7398 measured 223 and 301)');
  say('');
  say('Safe area — text nodes outside the 64 px gutter: ' + m.overflow.length);
  m.overflow.slice(0, 20).forEach(o => say(`  ! ${o.frame} ${o.cls} "${o.text}" ${o.left} .. ${o.right}`));
  say('');
  say('Contrast on the page colour: ' + JSON.stringify(m.contrast));
  say('Painted right edge of a focused pill against the 1856 px gutter: ' + JSON.stringify(m.gutter));
  await page.close();
}

/* ---------------- the phone ---------------- */
{
  const page = await browser.newPage({ viewport: { width: 1400, height: 1200 } });
  const errs = [];
  page.on('pageerror', e => errs.push(String(e)));
  await page.goto(pathToFileURL(ROOT + 'frames-phone.html').href, { waitUntil: 'networkidle' }).catch(() => {});
  if (errs.length) { console.error('PHONE PAGE ERRORS:', errs); process.exit(1); }
  const m = await page.evaluate(() => {
    const r = { frames: {}, overflow: [] };
    document.querySelectorAll('.pp-shot').forEach(f => {
      const a = f.getBoundingClientRect();
      const g = sel => { const e = f.querySelector(sel); if (!e) return null; const b = e.getBoundingClientRect();
        return { y: +(b.top - a.top).toFixed(1), h: +b.height.toFixed(1), w: +b.width.toFixed(1),
                 bottom: +(b.bottom - a.top).toFixed(1) }; };
      r.frames[f.id] = { screen: { w: +a.width.toFixed(1), h: +a.height.toFixed(1) },
        band: g('.pp-p1band') || g('.pp-p2'), fbar: g('.pp-phfbar'), grid: g('.pp-phgrid'),
        seerr: g('.pp-phseerr') };
      f.querySelectorAll('*').forEach(e => {
        if (e.children.length) return;
        if (!(e.textContent || '').trim()) return;        // the band's cover-cropped SVG is wider
        // than the screen BY DESIGN and is clipped by the band; only text can break the screen.
        // The facet bar and the Seerr row SCROLL sideways (`.lbfbar` / `.track` ship with
        // overflow-x: auto), so a chip or a poster past the right edge is the bar saying there
        // is more, not a break.
        if (e.closest('.pp-phfbar') || e.closest('.pp-phseerr')) return;
        const b = e.getBoundingClientRect();
        if (b.width && (b.right - a.left > a.width + 0.5 || b.left - a.left < -0.5)) {
          r.overflow.push({ frame: f.id, text: (e.textContent || '').slice(0, 30),
            left: +(b.left - a.left).toFixed(1), right: +(b.right - a.left).toFixed(1) });
        }
      });
    });
    return r;
  });
  say('');
  say('==== the phone (412 x 915, and 360 for the longest strings) ====');
  for (const k of Object.keys(m.frames)) {
    const v = m.frames[k];
    say(`${k.padEnd(18)} screen ${v.screen.w}x${v.screen.h}  profile ${v.band && v.band.y}..${v.band && v.band.bottom}` +
        `  facet y ${v.fbar && v.fbar.y}  grid y ${v.grid && v.grid.y}  seerr y ${v.seerr && v.seerr.y}`);
  }
  say('Phone overflow (a node outside the screen): ' + m.overflow.length);
  m.overflow.slice(0, 20).forEach(o => say(`  ! ${o.frame} "${o.text}" ${o.left} .. ${o.right}`));
  await page.close();
}

await browser.close();
