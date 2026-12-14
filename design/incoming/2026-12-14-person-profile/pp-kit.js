/* The person page as a profile — the builders.
 *
 * Every number comes from pp-data.js; nothing here invents one. Every class this round introduces
 * is `pp-` prefixed: the 2026-12-04 round's own tier class `phone` collided with the production
 * 412 x 915 bezel and pushed the whole grid below the fold, so nothing here is allowed to share a
 * name with a shipped class.
 *
 * SVG ids are minted from a counter (uid). A document holding several frames hides the ones for
 * another width, and Chromium will not resolve a paint server defined inside a display:none
 * subtree — every later reference to that id then paints nothing, in a VISIBLE frame, and it does
 * not reproduce when you open that frame alone.
 */
(function () {
  'use strict';
  const P = window.PP, TV = P.TV, PH = P.PH;
  let n = 0;
  const uid = () => 'pp' + (++n);
  const esc = s => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

  /* ---------------- the illustrated stand-in portrait ----------------
     An SVG head-and-shoulders silhouette on a tonal gradient, 2:3, three palettes. NOT a
     photograph and not taken from the web: this repository is public. The head sits in the TOP
     THIRD of the box, so a band that crops from the top (P1) keeps the face in frame — TMDB's own
     profile crop has the same property, which is why the band crops from the top and not the
     middle. `slice` + `xMidYMin` is what does the cropping. */
  /* `crop` reframes the SAME drawing for a box that is not 2:3 — the collapsed line's and C's
     round photo ('head'), and the circle variant of A's band ('square'). A round box fed the 2:3
     composition with a top-anchored slice put the head high and small inside the circle; found by
     looking at the collapsed frame, not visible in the markup. */
  const CROP = {
    head:   { box: '36 30 168 168', par: 'xMidYMid slice' },
    square: { box: '0 0 240 250',  par: 'xMidYMin slice' },
  };
  function portrait(kind, cls, style, crop) {
    const pal = P.PORTRAIT[kind];
    const c = CROP[crop] || { box: '0 0 240 360', par: 'xMidYMin slice' };
    const g = uid(), k = uid(), f = uid(), v = uid();
    return `<svg class="pp-por ${cls || ''}" style="${style || ''}" viewBox="${c.box}"
      preserveAspectRatio="${c.par}" role="img" aria-label="illustrated stand-in portrait">
      <defs>
        <linearGradient id="${g}" x1="0" y1="0" x2="0.35" y2="1">
          <stop offset="0" stop-color="${pal.back[0]}"/><stop offset="1" stop-color="${pal.back[1]}"/>
        </linearGradient>
        <radialGradient id="${k}" cx="0.64" cy="0.22" r="0.72">
          <stop offset="0" stop-color="${pal.light}" stop-opacity=".55"/>
          <stop offset="0.55" stop-color="${pal.light}" stop-opacity=".12"/>
          <stop offset="1" stop-color="${pal.light}" stop-opacity="0"/>
        </radialGradient>
        <linearGradient id="${f}" x1="0.05" y1="0.1" x2="0.95" y2="0.5">
          <stop offset="0" stop-color="${pal.form[0]}"/><stop offset="1" stop-color="${pal.form[1]}"/>
        </linearGradient>
        <linearGradient id="${v}" x1="0" y1="0.55" x2="0" y2="1">
          <stop offset="0" stop-color="${pal.back[1]}" stop-opacity="0"/>
          <stop offset="1" stop-color="${pal.back[1]}" stop-opacity=".3"/>
        </linearGradient>
      </defs>
      <rect width="240" height="360" fill="url(#${g})"/>
      <rect width="240" height="360" fill="url(#${k})"/>
      <g fill="url(#${f})">
        <path d="M-12 360 C 4 268, 60 198, 120 198 C 180 198, 236 268, 252 360 Z"/>
        <rect x="97" y="146" width="46" height="62" rx="16"/>
        <ellipse cx="120" cy="104" rx="52" ry="62"/>
      </g>
      <!-- ONE silhouette, one tonal gradient, and the light behind it. Deliberately not a drawn
           face and not a modelled bust: a stand-in that reads as a photograph's BOX and its
           proportions, that nobody could mistake for a real person, and that does not compete
           with the type beside it. -->
      <rect width="240" height="360" fill="url(#${v})"/>
    </svg>`;
  }

  /* FR-1 — a person TMDB has no picture for gets the cast face's own fallback, scaled to the
     photo's box: their INITIAL on the face's colour. Never an empty box, never a broken-image
     glyph, never a generic silhouette. */
  function initialBox(name, size) {
    return `<span class="pp-ini" style="background:${P.faceColour(name)};font-size:${size}px">${esc(name.trim()[0])}</span>`;
  }

  /* the photo's box: the picture, or the fallback, at whatever size the direction gives it */
  function photoBox(p, cls, w, h, iniSize, crop) {
    const inner = p.portrait ? portrait(p.portrait, '', '', crop) : initialBox(p.name, iniSize || Math.round(h * 0.42));
    return `<div class="pp-photo ${cls || ''}" style="width:${w}px;height:${h}px">${inner}</div>`;
  }

  /* ---------------- the quiet cluster: DEB-7398 B · Split, unchanged ----------------
     The parts are JOINED by their separator rather than each carrying one, so a page whose
     breadcrumb FR-4 drops can never leave a middot leading the cluster (that round's finding 4). */
  function cluster(p, lang, o) {
    o = o || {};
    const t = P.L[lang];
    const parts = [];
    if (!o.noCrumb) parts.push(`<span class="crumb">◂ ${esc(p.from)}</span>`);
    if (p.role) parts.push(`<span class="pmeta">${esc(p.role)}</span>`);
    parts.push(o.loadingCount
      ? '<span class="gridcount"><i class="pp-sk pp-sk-count"></i></span>'
      : `<span class="gridcount">${esc(t.titles(p.count))}</span>`);
    /* Each `·` travels WITH the part that follows it, as one inline-flex unit. On the TV the
       cluster is one unwrapped line and this changes nothing; on a 360 px phone, where the
       cluster wraps, it is what stops a middot ending a line with nothing after it — the orphan
       separator the 2026-12-04 round found in three of its own frames, and that this round's
       360 px longest-name frame had too. */
    const head = parts[0];
    const rest = parts.slice(1).map(x => `<span class="pp-cpart"><span class="bhdot">·</span>${x}</span>`);
    return `<span class="bhmeta">${[head].concat(rest).join('')}</span>`;
  }

  /* FR-2.3 — the life facts, EACH ONLY WHEN TMDB HAS IT. A fact TMDB does not have leaves no gap,
     no label and no placeholder. The place follows the birth date after a `·`, in TMDB's own
     wording (TMDB does not translate places). A person who has died shows the born line too. */
  function factLines(p, lang) {
    const t = P.L[lang], out = [];
    if (p.born) {
      let s = t.born(P.fmtDate(lang, p.born));
      if (p.place) s += ` <span class="pp-mid">·</span> ${esc(p.place)}`;
      out.push(s);
    }
    if (p.died) out.push(t.died(P.fmtDate(lang, p.died), p.age));
    return out;
  }
  function facts(p, lang, cls) {
    const ls = factLines(p, lang);
    if (!ls.length) return '';
    return `<div class="pp-facts ${cls || ''}">${ls.map(s => `<div class="pp-fact">${s}</div>`).join('')}</div>`;
  }

  /* the biography, clamped to the direction's line count; `More` is the existing music.more */
  function bio(p, lang, lines, cls) {
    if (!p.bio) return '';
    const first = p.bio.split('\n\n')[0];
    return `<p class="pp-bio ${cls || ''}" style="-webkit-line-clamp:${lines}">${esc(first)}</p>`;
  }
  /* `More` is drawn only when there IS more: a biography the clamp actually cuts. Jónas's one
     sentence fits in three lines whole, so his page has no More — the first render drew one, and
     a More that opens the same sentence again is a dead control at three metres. `chars` is the
     direction's own clamp, measured from its line count and column width. */
  function needsMore(p, chars) { return !!(p.bio && p.bio.length > chars); }
  function moreBtn(lang, focused, cls) {
    return `<span class="pp-more ${cls || ''}${focused ? ' focused' : ''}">${esc(P.L[lang].more)}</span>`;
  }

  /* FR-4 / FR-6 — while the profile has not arrived the page draws what it CARRIED IN, and the
     space the facts and the biography take is the design's, not the answer's. The skeleton is
     flat (`--card-2`): there is no skeleton token anywhere in design/ravilo/, and a canvas may
     not carry an infinite animation. */
  function skeleton(rows) {
    return `<div class="pp-skblock">${rows.map(w => `<i class="pp-sk" style="width:${w}"></i>`).join('')}</div>`;
  }

  /* ---------------- shipped page chrome ---------------- */
  const MARK = () => {
    const g = uid();
    return `<svg class="mark" viewBox="12 20 76 76"><defs><linearGradient id="${g}" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs><path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#${g})"/><g stroke="url(#${g})" stroke-width="4.5" stroke-linecap="round" fill="none"><path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/><path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/></g></svg>`;
  };
  const NAVS = { en: ['Home', 'Movies', 'Series', 'Discover'], da: ['Hjem', 'Film', 'Serier', 'Opdag'], fo: ['Heim', 'Filmar', 'Seriur', 'Kanna'] };
  function appbar(lang) {
    return `<div class="pp-appbar"><div class="brand">${MARK()}<span class="wm">Ravilo</span></div>
      <div class="topnav">${NAVS[lang].map((s, i) => `<span class="navitem${i === 1 ? ' cur' : ''}">${esc(s)}</span>`).join('')}</div>
      <div class="right"><span class="clock">21:14</span><span class="search-ic">⌕</span><span class="avatar">E</span></div></div>`;
  }

  /* the facet bar: the shipped .fbar / .facet / .fsort, labels key-by-key from i18n/*.json */
  function facetBar(lang, focus) {
    const t = P.L[lang];
    const chips = t.facets.map((f, i) =>
      `<div class="facet${focus === i ? ' focused' : ''}">${esc(f)}<span class="caret">▾</span></div>`).join('');
    return `<div class="pp-fbar">${chips}<div class="fsort${focus === 'sort' ? ' focused' : ''}">
      <span class="lb">${esc(t.sort)}</span>${esc(t.sortVal)} <span class="lb">· ${esc(t.sortWay)}</span> ▾</div></div>`;
  }

  /* the poster grid — flat CSS gradients from the corpus's own colour hash; no image file.
     The tile is the SHIPPED `.grid-row > .tile.poster`, which sizes its columns with
     `flex: 1 1 0` and a max-width, NOT with a width. That is not a preference: ravilo.css:1098
     gives `.tile.poster` `flex: 0 0 210px`, and in a flex row the flex-basis beats an inline
     `width` outright — this round's first render drew every TV grid at 210 px columns, in a
     1792 px row, and the markup looked right. See the report. */
  function tile(title, w, focused) {
    return `<div class="tile poster${focused ? ' focused' : ''}">
      <div class="art" style="background:${P.grad(title)}"><div class="tt">${esc(title)}</div></div>
      <div class="label">${esc(title)}</div></div>`;
  }
  function grid(p, cols, w, focusIdx) {
    const rows = [];
    for (let i = 0; i < p.grid.length; i += cols) rows.push(p.grid.slice(i, i + cols));
    return `<div class="pp-grid pp-cols-${cols}">${rows.map((r, ri) =>
      `<div class="grid-row">${r.map((t, ci) => tile(t, w, focusIdx === ri * cols + ci)).join('')}</div>`).join('')}</div>`;
  }

  /* the Seerr overflow row — UNCHANGED by this round; the frames show only that it still sits
     under the grid (spec Scope, FR-RV-PPL1-4) */
  function seerrRow(p, lang, w) {
    return `<div class="pp-seerr"><div class="pp-seerr-head"><h2>${esc(P.L[lang].seerr(p.name))}</h2>
      <span class="seerrtag">⚡ Seerr</span></div>
      <div class="pp-seerr-track">${P.SEERR.map(t => tile(t, w)).join('')}</div></div>`;
  }

  window.PPK = { uid, esc, portrait, initialBox, photoBox, cluster, facts, factLines, bio, moreBtn, needsMore,
    skeleton, appbar, facetBar, grid, tile, seerrRow, MARK };
})();
