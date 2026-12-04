/* ===========================================================================
   Builds ONE frame: one option, one state, one surface.

   One frame per document on purpose. design/ravilo/ravilo.css declares
   `html, body { overflow: hidden }` and puts the TV stage at
   `position: absolute; top: 50%; left: 50%` inside a `position: fixed`
   #viewport, and ravilo-phone.css does the same with `#fit`. Exactly one of
   those can exist per document, so stacking frames would mean re-declaring the
   production boxes and drawing something the product does not. Instead the
   state comes in on the query string and the render loop calls the script once
   per picture. It also means no frame is ever inside a `display: none`
   subtree, which is the trap that silently kills SVG paint servers
   (PROCESS.md).

   Every string and number comes from bh-data.js. Nothing is decided here.
   =========================================================================== */
(function () {
  const D = window.BH;
  const q = new URLSearchParams(location.search);
  const opt = q.get('opt') || 'a';          /* today | a | b | c */
  const surf = q.get('s') || 'tv';          /* tv | desk | phone */
  const stateId = q.get('st') || 'seeded';
  const wrap = q.get('wrap') === '1';       /* decision 2's phone alternative */
  const st = D.STATES[stateId];
  if (!st) throw new Error('unknown state ' + stateId);

  const L = st.lang;
  const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
  const tr = k => D.t(k, L);

  /* Every SVG id in the document is minted from a counter — the brand mark's
     gradient is referenced by url(#…) and a collision across frames is the
     defect PROCESS.md names. One frame per document makes a collision
     impossible here; the counter is kept so that stays true if that changes. */
  let _uid = 0;
  const uid = p => p + '-' + (++_uid);

  const title = st.titleKey ? tr(st.title) : st.title;
  const crumbParts = st.crumb
    ? st.crumb.map(p => st.crumbRaw ? p : tr(p))
    : null;
  const countStr = st.count === null ? null : D.countText(st.count, L);

  /* ---- the header, per direction -------------------------------------------
     The DOM order differs between directions because the reading order
     differs — in B the breadcrumb genuinely sits after the title. A direction
     is a layout, not a stylesheet switch over one markup. */

  /* The shipped back glyph is kept. `.crumb` draws `◂ {from}` today and it
     says that Back leaves the page for that place (R187). Dropping it would be
     a behaviour change nobody asked for, so every direction carries it. */
  const BACK = '◂ ';

  /* FR-5 — the skeleton is sized in em of the count's own font so it tracks
     the type rather than a pixel guess, and it sits inside a box that keeps a
     non-breaking space, so the line box is the font's in both states. */
  const countNode = (cls) => countStr === null
    ? `<span class="bh-count is-loading ${cls}" style="width:6.2em">&nbsp;<i class="bh-skel"></i></span>`
    : `<span class="bh-count ${cls}">${esc(countStr)}</span>`;

  function crumbHTML() {
    return `<span class="bh-crumb">${BACK}${crumbParts.map(esc).join(' · ')}</span>`;
  }

  function headerHTML() {
    /* Every class this round invents is namespaced, including the tier and the
       state ones. `phone` and `wrap` were not, and `.phone` is a PRODUCTION
       class in ravilo-phone.css — the 412x915 device bezel, height and all. The
       header picked up `height: 915px`, its grid rows stretched to fill the
       screen and the facet bar and the whole poster grid were pushed below the
       fold. That is the class-collision cost PROCESS.md warns is the price of
       linking production CSS instead of copying it, and it is still the right
       trade: it was a real collision, found in a real render. */
    let give = st.give;
    /* On a phone an ellipsised breadcrumb is not worth its width: 376 px of
       content leaves it about 110 px, which is two syllables and a full stop.
       So the phone skips FR-4's first stage and goes straight to the second —
       the breadcrumb drops and the title gets the room. In the wrapping
       alternative the title has a line of its own, so nothing has to give way
       and the breadcrumb stays whole; that contrast IS decision 2. */
    if (surf === 'phone') give = wrap ? null : (give ? 'drop' : null);

    const giveCls = give ? ' bh-give-' + give : '';
    const tier = surf === 'tv' ? '' : (surf === 'desk' ? ' is-desk' : ' is-phone' + (wrap ? ' is-wrap' : ''));
    const cls = `bh bh-${opt}${tier}${giveCls}`;

    if (opt === 'a') {
      /* A — `◂ Home › Nordic Noir   24 titles` */
      return `<div class="${cls}">`
        + (crumbParts ? crumbHTML() + `<span class="bh-lead">›</span>` : '')
        + `<h1 class="bh-title">${esc(title)}</h1>`
        + `<span class="bh-meta">`
        +   (st.role ? `<span class="bh-role">${esc(st.role)}</span><span class="bh-dot">·</span>` : '')
        +   countNode('')
        + `</span></div>`;
    }

    if (opt === 'b') {
      /* B — title left; `◂ Home · 24 titles` as one cluster at the right
         gutter. The breadcrumb follows the title in reading order, so the
         back glyph is doing more work here than in A. */
      return `<div class="${cls}">`
        + `<h1 class="bh-title">${esc(title)}</h1>`
        + `<span class="bh-gap"></span>`
        + `<span class="bh-meta">`
        +   (crumbParts ? crumbHTML() + `<span class="bh-dot">·</span>` : '')
        +   (st.role ? `<span class="bh-role">${esc(st.role)}</span><span class="bh-dot">·</span>` : '')
        +   countNode('')
        + `</span></div>`;
    }

    if (opt === 'c') {
      /* C — `◂ Home │ Nordic Noir │ 24 titles`, the count's numeral in the
         display face. The numeral and the word are separate nodes because they
         take different faces and sizes; the string they are built from is
         still browse.titles, split on the number the string itself carries. */
      let meta;
      if (countStr === null) {
        meta = countNode('');
      } else {
        /* the space that separated the number from the word in the string is
           dropped here and re-made as a margin on `.bh-word`: the two parts are
           at different sizes, so the gap the 24 px word's own space would make
           is not the gap the 34 px numeral needs beside it. Found in the
           render — at 1× it read as `24titles`. */
        const m = countStr.match(/^(\D*)(\d[\d.,]*)\s*(.*)$/);
        meta = m
          ? `<span class="bh-count">${esc(m[1])}<span class="bh-num">${esc(m[2])}</span><span class="bh-word">${esc(m[3])}</span></span>`
          /* the singular strings carry no digit at all — "1 title",
             "1 titel", "1 heiti" are literals, so there is nothing to split
             and the whole string stays in the quiet face. */
          : `<span class="bh-count">${esc(countStr)}</span>`;
      }
      return `<div class="${cls}">`
        + (crumbParts ? crumbHTML() + `<i class="bh-rule"></i>` : '')
        + `<h1 class="bh-title">${esc(title)}</h1>`
        + `<i class="bh-rule"></i>`
        + `<span class="bh-meta">`
        +   (st.role ? `<span class="bh-role">${esc(st.role)}</span><span class="bh-dot">·</span>` : '')
        +   meta
        + `</span></div>`;
    }

    /* today — three or four stacked lines, as the build draws them */
    const tcls = `bh-today${surf === 'desk' ? ' is-desk' : surf === 'phone' ? ' is-phone' : ''}`;
    return `<div class="${tcls}">`
      + (crumbParts ? `<div class="t-crumb">${BACK}${crumbParts.map(esc).join(' · ')}</div>` : '')
      + `<div class="t-title">${esc(title)}</div>`
      + (st.role ? `<div class="t-role">${esc(st.role)}</div>` : '')
      + (countStr === null
          ? `<div class="t-count is-loading" style="width:6.2em">&nbsp;<i class="bh-skel"></i></div>`
          : `<div class="t-count">${esc(countStr)}</div>`)
      + `</div>`;
  }

  /* ---- the facet bar -------------------------------------------------------
     NOT this round's subject. It is in frame because FR-3's whole claim is that
     it moves up, and a claim about movement needs the thing that moves to be
     visible. Shipped classes, shipped order, shipped strings. */
  function fbarHTML() {
    if (surf === 'phone') {
      return `<div class="lbfbar">`
        + D.FACETS.slice(0, 5).map(k => `<button class="lbf">${esc(tr(k))} <svg viewBox="0 0 24 24"><path d="M6 9l6 6 6-6"/></svg></button>`).join('')
        + `<button class="lbf sort"><span class="lb">${esc(tr('browse.sort'))}</span>${esc(tr('browse.sort.recent'))}</button>`
        + `</div>`;
    }
    return `<div class="fbar">`
      + D.FACETS.map(k => `<div class="facet">${esc(tr(k))}<span class="caret">▾</span></div>`).join('')
      + `<div class="fsort"><span class="lb">${esc(tr('browse.sort'))}</span>${esc(tr('browse.sort.recent'))}</div>`
      + `</div>`;
  }

  /* ---- the grid ------------------------------------------------------------
     Invented names on flat CSS colour blocks. No image file anywhere in this
     round, so there is nothing that could be mistaken for a capture of the
     real library. */
  function gridHTML(rows, per) {
    let h = '';
    for (let r = 0; r < rows; r++) {
      h += '<div class="grid-row">';
      for (let i = 0; i < per; i++) {
        const [nm, grad] = D.ART[(r * per + i) % D.ART.length];
        h += `<div class="tile poster"><div class="art"><div class="grad" style="background:${grad}"></div>`
          + `<div class="tt">${esc(nm)}</div></div></div>`;
      }
      h += '</div>';
    }
    return `<div class="pgrid">${h}</div>`;
  }

  function phoneGridHTML(n) {
    let h = '';
    for (let i = 0; i < n; i++) {
      const [nm, grad] = D.ART[i % D.ART.length];
      h += `<div class="tile"><div class="poster" style="background:${grad}"><span class="ini">${esc(nm.slice(0, 2))}</span></div>`
        + `<div class="tlabel">${esc(nm)}</div></div>`;
    }
    return `<div class="txgrid">${h}</div>`;
  }

  /* ---- the app bar — chrome, so the header is seen where it really sits ---- */
  function appbarHTML() {
    const g = uid('bhJelly');
    const nav = [['home', 'nav.home'], ['movies', 'nav.movies'], ['discover', 'nav.discover']];
    return `<div class="appbar">`
      + `<div class="brand"><svg class="mark" viewBox="12 20 76 76" aria-hidden="true">`
      +   `<defs><linearGradient id="${g}" x1="0" y1="0" x2="1" y2="1">`
      +     `<stop offset="0" stop-color="var(--accent)"/><stop offset="1" stop-color="var(--accent-2)"/></linearGradient></defs>`
      +   `<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#${g})"/>`
      +   `<g stroke="url(#${g})" stroke-width="4.5" stroke-linecap="round" fill="none">`
      +     `<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>`
      +     `<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>`
      +   `</g></svg><span class="wm">Ravilo</span></div>`
      + nav.map(([id, k]) => `<div class="navitem${st.nav === id ? ' cur' : ''}">${esc(tr(k))}</div>`).join('')
      + `<div class="right"><span class="clock">21:04</span></div>`
      + `</div>`;
  }

  /* ---- assemble ----------------------------------------------------------- */
  const root = document.getElementById('bh-root');

  if (surf === 'phone') {
    root.innerHTML = `<div id="fit"><div class="phone"><div class="punch"></div>`
      + `<div class="screen"><div class="statusbar"><span>9:41</span></div>`
      + `<div class="scroll">`
      +   `<div class="appbar"><div class="brand"><span class="wm">Ravilo</span></div></div>`
      +   `<div id="app">${headerHTML()}${fbarHTML()}${phoneGridHTML(9)}</div>`
      + `</div></div></div></div>`;
    document.documentElement.setAttribute('lang', L);
    return;
  }

  /* TV and the desktop tier share the stage structure; the desktop one is a
     window, not a 1920 stage, so it is sized by the viewport instead. */
  root.innerHTML = `<div id="viewport"><div id="stage"${surf === 'desk' ? ' class="desk-stage"' : ''}>`
    + appbarHTML()
    + `<div class="screen-scroll"><div class="gridscreen browse">`
    +   headerHTML()
    +   fbarHTML()
    +   gridHTML(surf === 'desk' ? 2 : 2, 6)
    + `</div></div></div></div>`;
  document.documentElement.setAttribute('lang', L);
})();
