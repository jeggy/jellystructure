/* The person page as a profile — the phone frames (Pixel 9, 412 x 915, plus one 360-wide frame
   for the longest strings). P1 · Photo band (the lean) and P2 · Compact.
   Every number is read from pp-data.js. */
(function () {
  'use strict';
  const P = window.PP, K = window.PPK, PH = P.PH;
  const esc = K.esc;
  const sheet = document.getElementById('sheet');

  /* The shipped phone themes are declared on `html[data-skin]` / `html[data-appearance]`
     (ravilo-phone.css, lines 10-16), so a wrapper <div> carrying those attributes gets NOTHING —
     the first render's "light theme" frames came out in the dark theme and nobody would have
     noticed from the file names. The light frames are their own render of this page, with the
     attributes set on the document, selected by `?theme=light`. */
  const LIGHT = /[?&]theme=light/.test(location.search);
  if (LIGHT) {
    document.documentElement.setAttribute('data-skin', 'daylight');
    document.documentElement.setAttribute('data-appearance', 'light');
  }

  function statusbar() {
    return `<div class="pp-statusbar"><span>21:14</span><span class="ic">▮▮ ▲ ▰</span></div>`;
  }
  function phbar() {
    return `<div class="pp-phbar">${K.MARK()}<span class="wm">Ravilo</span><span class="sp"></span>
      <span class="iconbtn">⌕</span><span class="avatar">E</span></div>`;
  }
  function facetBar(lang) {
    const t = P.L[lang];
    return `<div class="pp-phfbar">${t.facets.slice(0, 4).map(f =>
      `<span class="pp-lbf">${esc(f)} ▾</span>`).join('')}
      <span class="pp-lbf"><span class="lb">${esc(t.sort)}</span>${esc(t.sortVal)} ▾</span></div>`;
  }
  function phGrid(p) {
    return `<div class="pp-phgrid">${p.grid.slice(0, 9).map(t =>
      `<div class="pp-pt"><div class="pp-pa" style="background:${P.grad(t)}"><span>${esc(t)}</span></div>
       <div class="pp-pl">${esc(t)}</div></div>`).join('')}</div>`;
  }
  /* the Seerr overflow row — UNCHANGED by this round; shown only to prove it still sits under
     the grid (spec Scope, FR-RV-PPL1-4) */
  function phSeerr(p, lang) {
    return `<div class="pp-phseerr"><h3><span>${esc(P.L[lang].seerr(p.name))}</span>
      <span class="seerrtag">⚡ Seerr</span></h3>
      <div class="pp-track">${P.SEERR.map(t =>
        `<div><div class="pp-pa" style="background:${P.grad(t)}"><span>${esc(t)}</span></div></div>`).join('')}</div></div>`;
  }

  /* ---- P1 · Photo band (the lean) ----
     A dark full-width band, the photo cropped FROM THE TOP (the SVG's own xMidYMin slice, which is
     what TMDB's head-and-shoulders crop wants), the name over the band's foot, then the cluster,
     the facts and three lines of biography. A tap expands the biography in place. */
  function p1(p, lang, o) {
    o = o || {};
    const h = o.bandH || PH.p1BandH;
    const pic = p.portrait ? K.portrait(p.portrait)
      : `<span class="pp-ini" style="background:${P.faceColour(p.name)};font-size:96px">${esc(p.name.trim()[0])}</span>`;
    let body;
    if (o.loading) body = K.skeleton(['55%', '100%', '100%', '72%']);
    else if (o.failed) body = '';
    else body = K.facts(p, lang) +
      (o.expanded
        ? `<div class="pp-bio pp-open">${p.bio.split('\n\n').map(s => `<p>${esc(s)}</p>`).join('')}</div>
           <span class="pp-more">${esc(P.L[lang].less)}</span>`
        : K.bio(p, lang, PH.bioLines) + (K.needsMore(p, 150) ? K.moreBtn(lang) : ''));
    /* FR-4 on the phone has to be SAID, where the TV gets it free: A's band takes its height from
       the photo, but here the facts and the biography are under the band, so without a reserved
       box the facet bar and the grid would move when the profile landed. Measured: 694 px loading
       against 751.5 px arrived, 617 px failed — the grid jumped 57 px in a state nobody would
       screenshot. The reserve is the design's own space for one facts line, three biography lines
       and More; `pp-reserve` is it. */
    return `<div class="pp-p1band" style="height:${h}px">${pic}<div class="pp-scrim"></div>
        <div class="pp-p1name">${esc(p.name)}</div></div>
      <div class="pp-p1body">${K.cluster(p, lang, { loadingCount: !!o.loading })}
        <div class="${o.expanded ? '' : 'pp-reserve'}">${body}</div></div>`;
  }

  /* ---- P2 · Compact ---- the photo at 96 dp beside the name, the role/count and the facts;
     the biography under them, its full text in a sheet. */
  function p2(p, lang, o) {
    o = o || {};
    const s = PH.p2Photo;
    return `<div class="pp-p2">${K.photoBox(p, '', s, Math.round(s * 1.5), 44)}
        <div class="pp-col"><div class="pp-name">${esc(p.name)}</div>
          ${K.cluster(p, lang, { loadingCount: !!o.loading })}
          ${o.failed ? '' : K.facts(p, lang)}</div></div>
      <div class="pp-p2bio pp-reserve">${o.failed || !p.bio ? '' :
        K.bio(p, lang, PH.bioLines) + (K.needsMore(p, 150) ? K.moreBtn(lang) : '')}</div>`;
  }

  function screen(p, lang, inner, o) {
    o = o || {};
    const w = o.w || PH.W;
    return `<div class="pp-phone pp-shot" id="${o.id}" style="width:${w}px;height:${PH.H}px">
      <div class="pp-screen">${statusbar()}${phbar()}
        <div class="pp-scroll"><div style="transform:translateY(-${o.scrollY || 0}px)">${inner}${facetBar(lang)}${phGrid(p)}${o.seerr ? phSeerr(p, lang) : ''}</div></div>
        ${o.sheet || ''}
      </div><div class="pp-punch"></div></div>`;
  }

  function frame(id, title, sub, html) {
    const d = document.createElement('div');
    d.className = 'pp-frame';
    d.innerHTML = `<h3 class="pp-h">${title}</h3><p class="pp-sub">${sub}</p>
      <div class="pp-phwrap">${html}</div>`;
    sheet.appendChild(d);
  }

  const S = P.PEOPLE;
  const sheetFor = (p, lang) => `<div class="pp-phscrim"></div><div class="pp-phsheet">
      <!-- the sheet's heading is the PERSON'S NAME, not a new word. A "Biography" heading would
           be a fourth new string in three languages for no information the page does not already
           carry; FR-7 names three (born, died, More) and this round adds none beyond them. -->
      <div class="grab"></div><h4>${esc(p.name)}</h4>
      <div class="pp-full">${p.bio.split('\n\n').map(s => `<p>${esc(s)}</p>`).join('')}</div></div>`;

  if (LIGHT) {
    /* 6 · the light phone theme, for P1 and P2. The house rule, drawn: a surface that sits on
       artwork STAYS DARK. The band re-declares the dark tokens exactly as `.hcard` and `.mp` do
       in ravilo-phone.css; everything under it is the daylight theme. */
    frame('p1-light-f', 'P1 · the light phone theme (daylight)',
      'The band behind the photo stays dark, and the name over its foot stays light ink on it. The cluster, the facts, the biography, the facet bar and the grid are all the light theme.',
      screen(S.sigrun, 'en', p1(S.sigrun, 'en'), { id: 'p1-light' }));
    frame('p2-light-f', 'P2 · the light phone theme (daylight)',
      'P2\'s photo is small, so the dark surface is the photo\'s own plate rather than a full-width band — the same rule, at the size the direction uses.',
      screen(S.sigrun, 'en', p2(S.sigrun, 'en'), { id: 'p2-light' }));
    return;
  }

  /* ======================= P1 (the lean) ======================= */
  frame('p1-arrival-f', 'P1 · Photo band — arrival <span class="pp-tag lean">the lean</span>',
    `Data set 1. The band is ${PH.p1BandH} px of full-width photo, cropped from the top so the face stays in frame, with the name over its foot; then the same quiet cluster the TV draws, the born line, and three lines of biography with <b>More</b>. The profile is above the facet bar and scrolls away with the page.`,
    screen(S.sigrun, 'en', p1(S.sigrun, 'en'), { id: 'p1-arrival' }));

  frame('p1-loading-f', 'P1 · loading, and failed',
    'Left: the profile has not arrived — the carried-in photo, the name, the role, and the count\'s skeleton on the cluster, with four bars holding the facts and biography space. Right: the request failed, the server is older, or TMDB knows nothing — photo, name, role, count, <b>no error text</b>. In both the facet bar and the grid are where they are on arrival: the band\'s height is fixed, so nothing moves.',
    screen(S.sigrun, 'en', p1(S.sigrun, 'en', { loading: true }), { id: 'p1-loading' }) +
    screen(S.sigrun, 'en', p1(S.sigrun, 'en', { failed: true }), { id: 'p1-failed' }));

  frame('p1-expanded-f', 'P1 · the biography expanded in place',
    'A tap on <b>More</b> expands the biography where it is, and the control becomes <b>Less</b> — the pair the music artist page already ships (<code>music.more</code> / <code>music.less</code>). The facet bar and the grid move down with it, as any other content would; this is the one place the profile moves the grid, and it is a tap, not an answer arriving.',
    screen(S.sigrunLong, 'en', p1(S.sigrunLong, 'en', { expanded: true }), { id: 'p1-expanded' }));

  frame('p1-died-f', 'P1 · data sets 3 and 4',
    'Left: <b>Marin Klett</b> — both life lines with the age, no biography, and no gap where it would be. Right: <b>Jónas Hjalmarsson</b> — no photo, so the band carries his initial on the cast face\'s own colour at the band\'s full width, and no dates, so the facts leave nothing behind.',
    screen(S.marin, 'en', p1(S.marin, 'en'), { id: 'p1-died' }) +
    screen(S.jonas, 'en', p1(S.jonas, 'en'), { id: 'p1-nophoto' }));


  frame('p1-longest-f', 'P1 · data set 5 — the longest name and role, at 412 and at 360',
    'The longest name wraps to two lines over the band\'s foot; the cluster wraps under it. On the phone the cluster <b>may</b> take a second line, because on this page it is no longer DEB-7398\'s one-line header — FR-5 supersedes that header while the profile shows. Nothing is dropped and nothing is cut.',
    screen(S.ragnhildur, 'en', p1(S.ragnhildur, 'en'), { id: 'p1-longest-412' }) +
    screen(S.ragnhildur, 'en', p1(S.ragnhildur, 'en'), { id: 'p1-longest-360', w: PH.Wnarrow }));

  frame('p1-i18n-f', 'P1 · Danish and Faroese — data set 2',
    '<b>Født 14. marts 1981</b> and <b>f. 14. mars 1981</b>, with the shipped Danish and Faroese facet bar, sort and count. The biography stays in English: TMDB has no Danish or Faroese text for this person, and FR-2 falls back to English.',
    screen(S.sigrunLong, 'da', p1(S.sigrunLong, 'da'), { id: 'p1-da' }) +
    screen(S.sigrunLong, 'fo', p1(S.sigrunLong, 'fo'), { id: 'p1-fo' }));

  frame('p1-seerr-f', 'P1 · the Seerr overflow row, still under the grid',
    'The same page <b>scrolled to its foot</b> — the row sits 1 472 px down, so an unscrolled frame would have shown nothing of it. Unchanged by this round: the frame exists only to show that a profile above the facet bar has not moved it or changed it.',
    screen(S.sigrun, 'en', p1(S.sigrun, 'en'), { id: 'p1-seerr', seerr: true, scrollY: 1180 }));

  /* ======================= P2 ======================= */
  frame('p2-arrival-f', 'P2 · Compact — arrival',
    `The photo at ${PH.p2Photo} dp beside the name, the cluster and the facts; the biography under them, three lines with <b>More</b>. It costs about ${PH.p1BandH - 150} px less than P1 before the facet bar, and it is a card rather than a profile.`,
    screen(S.sigrun, 'en', p2(S.sigrun, 'en'), { id: 'p2-arrival' }));

  frame('p2-states-f', 'P2 · data sets 3 and 4',
    'Left: Marin Klett, both life lines, no biography. Right: Jónas Hjalmarsson, the initial on the face\'s colour in the 96 dp box, one sentence and no More.',
    screen(S.marin, 'en', p2(S.marin, 'en'), { id: 'p2-died' }) +
    screen(S.jonas, 'en', p2(S.jonas, 'en'), { id: 'p2-nophoto' }));

  frame('p2-sheet-f', 'P2 · the full biography in a sheet',
    '<b>More</b> opens the whole text in a bottom sheet — the page under it does not move, which is the difference from P1.',
    screen(S.sigrunLong, 'en', p2(S.sigrunLong, 'en'), { id: 'p2-sheet', sheet: sheetFor(S.sigrunLong, 'en') }));
})();
