/* The person page as a profile — the TV frames (1920 x 1080) and the Tizen frames.
   Every number is read from pp-data.js. Each shot element carries the state's id, because
   `render-design.sh --all .pp-shot` names every PNG after the element's id. */
(function () {
  'use strict';
  const P = window.PP, K = window.PPK, TV = P.TV;
  const esc = K.esc;
  const sheet = document.getElementById('sheet');

  /* ---------- the page, direction by direction ---------- */

  /* A · Collapsing band — the profile is a band above the facet bar; once focus moves below the
     grid's first row it collapses into DEB-7398's one-line header, with a small round photo
     before the name, and it comes back when focus returns to the first row. */
  function bandA(p, lang, o) {
    o = o || {};
    const circle = o.circle;
    const photo = circle
      ? `<div class="pp-photo round" style="width:${TV.aPhotoH}px;height:${TV.aPhotoH}px">${p.portrait ? K.portrait(p.portrait, '', '', 'square') : K.initialBox(p.name, 150)}</div>`
      : K.photoBox(p, '', TV.aPhotoW, TV.aPhotoH, 150);
    let body;
    if (o.loading) {
      /* FR-4/FR-6 — what holds the facts and the biography space while the answer is in flight.
         The name, the role, the breadcrumb and the count's skeleton are CARRIED IN. */
      body = K.skeleton(['420px', '1180px', '1180px', '860px']);
    } else if (o.failed) {
      /* FR-6 — photo, name, role line and count. No error text, and nothing moves: the band's
         height is set by the PHOTO, so the empty space costs the grid nothing. */
      body = '';
    } else {
      body = K.facts(p, lang) + K.bio(p, lang, TV.aBioLines) +
        (K.needsMore(p, 280) ? K.moreBtn(lang, o.focus === 'more') : '');
    }
    return `<div class="pp-band${o.mid ? ' pp-mid' : ''}">${photo}
      <div class="pp-col">
        <div class="pp-name" style="font-size:${TV.aNameSize}px">${esc(p.name)}</div>
        ${K.cluster(p, lang, { loadingCount: !!o.loading })}
        ${body}
      </div></div>`;
  }

  /* A collapsed — DEB-7398's one line, plus a 64 px round photo inside the existing 71 px box. */
  function headA(p, lang) {
    return `<div class="pp-head browsehead" style="height:${TV.headLine}px">
      <div class="bhline" style="width:100%">
        <div class="pp-photo round" style="width:${TV.aCollapsedPhoto}px;height:${TV.aCollapsedPhoto}px">${p.portrait ? K.portrait(p.portrait, '', '', 'head') : K.initialBox(p.name, 30)}</div>
        <h1>${esc(p.name)}</h1><span class="bhgap"></span>${K.cluster(p, lang)}
      </div></div>`;
  }

  /* B · Side column — photo, name, facts and biography in a fixed left column; the grid fills the
     right in FEWER columns. The page title moves into the column with the photo, so the name is in
     ONE place; the header line keeps the quiet cluster alone. */
  function pageB(p, lang, o) {
    o = o || {};
    return `${K.appbar(lang)}
      <div class="pp-head browsehead" style="height:${TV.headLine}px">
        <div class="bhline" style="width:100%"><span class="bhgap"></span>${K.cluster(p, lang)}</div>
      </div>
      ${K.facetBar(lang, o.focus === 'facet' ? 0 : (o.focus === 'sort' ? 'sort' : -1))}
      <div style="height:${TV.facetFoot}px"></div>
      <div class="pp-split">
        <div class="pp-sidecol" style="width:${TV.bColW}px">
          <!-- the name leads the column. The first draft put the photo first, which pushed the
               name 750 px down the screen and left More — the profile's only focus stop —
               below the fold entirely. Only the picture showed it. -->
          <div class="pp-name">${esc(p.name)}</div>
          ${K.photoBox(p, '', TV.bPhotoW, TV.bPhotoH, 180)}
          ${K.facts(p, lang)}
          ${K.bio(p, lang, 3)}
          ${K.needsMore(p, 280) ? K.moreBtn(lang, o.focus === 'more') : ''}
        </div>
        <div class="pp-gridside">${K.grid(p, TV.bCols, TV.bPoster, o.focus === 'more' || o.focus === 'facet' || o.focus === 'sort' ? -1 : 0)}</div>
      </div>`;
  }

  /* C · Header photo — DEB-7398's one line stays, with a round photo about 2x the line height
     before the name. The facts and the biography live behind `More` only. */
  function pageC(p, lang, o) {
    o = o || {};
    return `${K.appbar(lang)}
      <div class="pp-head pp-c browsehead" style="height:${TV.cHeadH}px">
        <div class="bhline" style="width:100%">
          <div class="pp-photo round" style="width:${TV.cPhoto}px;height:${TV.cPhoto}px">${p.portrait ? K.portrait(p.portrait, '', '', 'head') : K.initialBox(p.name, 46)}</div>
          <h1>${esc(p.name)}</h1>
          ${p.bio || p.born ? K.moreBtn(lang, o.focus === 'more') : ''}
          <span class="bhgap"></span>${K.cluster(p, lang)}
        </div></div>
      ${K.facetBar(lang, o.focus === 'facet' ? 0 : (o.focus === 'sort' ? 'sort' : -1))}
      <div style="height:${TV.facetFoot}px"></div>
      ${K.grid(p, TV.cols, TV.poster, o.focus ? -1 : 0)}`;
  }

  /* A, frozen HALFWAY through the collapse. Every value is the midpoint of the two end states, so
     the frame is a real interpolation rather than the open state with its text faded: the band's
     height, the photo's box and corner, the name's size and the grid's y all move together.
     (The first render of this frame WAS the open state at 45 % opacity, and read as a rendering
     accident rather than a motion. Found by looking at it beside the other two.) */
  function pageAMid(p, lang) {
    const bandH = Math.round((TV.aBandH + TV.headLine) / 2);          // 412 → 71
    const pw = Math.round((TV.aPhotoW + TV.aCollapsedPhoto) / 2);
    const ph = Math.round((TV.aPhotoH + TV.aCollapsedPhoto) / 2);
    const nameSize = Math.round((TV.aNameSize + TV.titleSize) / 2);
    return `${K.appbar(lang)}
      <div class="pp-band pp-mid" style="height:${bandH}px;padding-bottom:0">
        <div class="pp-photo" style="width:${pw}px;height:${ph}px;border-radius:30px">${K.portrait(p.portrait, '', '', 'square')}</div>
        <div class="pp-col">
          <div class="pp-name" style="font-size:${nameSize}px">${esc(p.name)}</div>
          ${K.cluster(p, lang)}
          ${K.facts(p, lang)}${K.bio(p, lang, TV.aBioLines)}${K.moreBtn(lang)}
        </div></div>
      ${K.facetBar(lang, -1)}
      <div style="height:${TV.facetFoot}px"></div>
      ${K.grid(p, TV.cols, TV.poster, TV.cols + 1)}`;
  }

  /* A's whole page, in whichever of its states */
  function pageA(p, lang, o) {
    o = o || {};
    const collapsed = !!o.collapsed;
    const head = collapsed ? headA(p, lang) : bandA(p, lang, o);
    const focusFacet = o.focus === 'facet' ? 0 : (o.focus === 'sort' ? 'sort' : -1);
    const gridFocus = o.focus ? (o.focus === 'grid2' ? TV.cols + 1 : -1) : 0;
    return `${K.appbar(lang)}${head}
      ${K.facetBar(lang, focusFacet)}
      <div style="height:${TV.facetFoot}px"></div>
      ${K.grid(p, TV.cols, TV.poster, gridFocus)}`;
  }

  /* the full biography, opened whole — the TV's `More` view. Back closes it and returns focus to
     where it was, so the page UNDER it is drawn in the state it was left in. */
  function bioView(p, lang, under) {
    const paras = p.bio.split('\n\n');
    return `${under}<div class="pp-sheetwrap"><div class="pp-bioview">
      ${K.photoBox(p, '', 220, 330, 132)}
      <div class="pp-bv-body">
        <div class="pp-name">${esc(p.name)}</div>
        ${K.facts(p, lang)}
        <div class="pp-full">${paras.map(s => `<p>${esc(s)}</p>`).join('')}</div>
        <span class="pp-close focused">${esc(lang === 'da' ? 'Luk' : lang === 'fo' ? 'Lat aftur' : 'Close')}</span>
      </div></div></div>`;
  }

  /* ---------- frame plumbing ---------- */
  function frame(id, title, sub, inner, cls) {
    const d = document.createElement('div');
    d.className = 'pp-frame';
    d.innerHTML = `<h3 class="pp-h">${title}</h3><p class="pp-sub">${sub}</p>
      <div class="pp-tv pp-shot ${cls || ""}" id="${id}" style="display:flex;flex-direction:column">${inner}</div>`;
    sheet.appendChild(d);
  }
  /* The FR-4 proof: the top 540 px of two states, one above the other, with a guide at the facet
     bar's y. Two pictures of the same y is what "nothing moved" looks like. */
  function proofFrame(id, title, sub, a, b, y) {
    const d = document.createElement('div');
    d.className = 'pp-frame';
    const crop = h => `<div style="position:relative;width:1920px;height:596px;overflow:hidden">
        <div class="pp-tv" style="position:absolute;top:0;left:0;display:flex;flex-direction:column">${h}</div>
        <div style="position:absolute;left:0;right:0;top:${y}px;height:2px;background:#ff5f57;opacity:.85"></div></div>`;
    d.innerHTML = `<h3 class="pp-h">${title}</h3><p class="pp-sub">${sub}</p>
      <div class="pp-shot" id="${id}" style="width:1920px;background:#e9eaee">${crop(a)}<div style="height:8px"></div>${crop(b)}</div>`;
    sheet.appendChild(d);
  }

  const S = P.PEOPLE;
  const shot = (id, t, s, html, cls) => frame(id, t, s, html, cls);

  /* ======================= A · Collapsing band (the lean) ======================= */
  shot('a-arrival', 'A · Collapsing band — arrival <span class="pp-tag lean">the lean</span>',
    `Data set 1. The photo (2:3, ${TV.aPhotoW} x ${TV.aPhotoH}), the name, the role/count cluster with the breadcrumb, the born line and three lines of biography with <b>More</b>, and <b>the top of the grid's first row on screen</b> — the whole row, in fact: the band's foot is at y ${TV.aFacetY}, the facet bar runs to y ${TV.aFacetY + TV.facetH}, the grid's first row starts at y ${TV.aGridY} and its posters end at y ${TV.aGridY + TV.posterH}. Focus is on the first poster, where it lands today.`,
    pageA(S.sigrun, 'en', {}));

  shot('a-arrival-circle', 'A · arrival, the photo as a circle (decision 3\'s alternative)',
    'The same frame with the photo drawn as a circle at the band\'s full height. Drawn so the owner can see the difference; my lean is the portrait, because the circle is already the cast face and the portrait is what makes the page read as a profile.',
    pageA(S.sigrun, 'en', { circle: true }));

  shot('a-collapsed', 'A · collapsed — focus below the grid\'s first row',
    `DEB-7398's one line to the pixel, with a ${TV.aCollapsedPhoto} px round photo inside the existing ${TV.headLine} px box, so the facet bar is back at y ${TV.baseFacetY} and the first grid row at y ${TV.baseGridY} — the exact numbers that round measured. Focus is on a poster in the second row.`,
    pageA(S.sigrun, 'en', { collapsed: true, focus: 'grid2' }));

  shot('a-transition', 'A · mid-transition, t = 110 ms of 220 ms',
    `One static frame at the halfway point. The band collapses over <b>${TV.aMotionMs} ms</b> on <b>${TV.aMotionEase}</b> (ravilo.css's own <code>--ease</code>): the band's height runs ${TV.aBandH} px → ${TV.headLine + TV.headFoot} px, the photo travels and scales from ${TV.aPhotoW} x ${TV.aPhotoH} to the ${TV.aCollapsedPhoto} px circle on the same curve, and the facts and biography fade to 0 over the first 120 ms. Every value in this frame is the midpoint of the two end states. The grid translates up by ${TV.aCost} px on the same curve and duration, so the whole page moves as one object. A canvas may carry no animation (it breaks the screenshot tool), so the motion is stated here and drawn as this one frame.`,
    pageAMid(S.sigrun, 'en'));

  shot('a-loading', 'A · loading — the profile has not arrived',
    'The page draws what it carried in: the w185 photo, the name, the role, the breadcrumb, and the count\'s skeleton on the cluster. The facts and the biography keep their space as four flat bars. Compare with the arrival frame above: the band, the facet bar and the grid are at the same y in both.',
    pageA(S.sigrun, 'en', { loading: true }));

  proofFrame('a-fr4-proof', 'A · FR-4 — nothing moves when the profile lands',
    `The top 540 px of the loading state (above) and the arrival state (below), with a guide at y ${TV.aFacetY}, the facet bar's top. The band's height is set by the <b>photo</b>, not by the text, so neither the facts arriving nor a missing biography can move the facet bar or the grid.`,
    pageA(S.sigrun, 'en', { loading: true }), pageA(S.sigrun, 'en', {}), TV.aFacetY);

  shot('a-failed', 'A · failed, older server, or TMDB knows nothing',
    'FR-6: the photo, the name, the role line and the count. <b>No error text</b> — nothing the viewer could do would fix it. The band keeps its height because the photo sets it, so the grid is exactly where it was while loading.',
    pageA(S.sigrun, 'en', { failed: true }));

  shot('a-died', 'A · data set 3 — Marin Klett, died, no biography',
    'Both life lines with the age, and <b>no gap, no label and no placeholder</b> where the biography would be: the band\'s height comes from the photo. One title, so the count is the singular string and the grid is one poster — which is also the shortest grid this page can have.',
    pageA(S.marin, 'en', {}));

  shot('a-nophoto', 'A · data set 4 — Jónas Hjalmarsson, crew, no photo',
    'FR-1\'s fallback: his initial on the cast face\'s own colour (<code>grad(name)</code>, the same hash the cast circle uses), scaled to the photo\'s box. No dates and no place, so the facts leave no gap; a one-sentence biography, so <b>More</b> is not drawn.',
    pageA(S.jonas, 'en', {}));

  shot('a-longest', 'A · data set 5 — the longest name and role line',
    `<i>Ragnhildur Sigurbjörg Jóhannsdóttir-Vestergaard</i> holds on one line at ${TV.aNameSize} px and ends 246 px short of the gutter; the role line <i>Guest Star (Episode: "Nátt yvir Fjørðin")</i> sits in the cluster beside a three-title count, and the whole cluster ends 603 px short of it. Nothing is cut and nothing reaches the ${TV.hpad} px gutter. The brief gives this person no dates, no place and no biography, so this frame is also the emptiest a profile gets: a photo, a name and the cluster, with no gap where the rest would be.`,
    pageA(S.ragnhildur, 'en', {}));

  shot('a-bio-open', 'A · the full biography, opened whole — and its close focused',
    'FR-5\'s one focus stop: <b>More</b> opens the biography whole. Back closes it and returns focus to where it was, so the page under it is drawn in the state it was left in. The close is focused here; it is the only focusable thing in the view.',
    bioView(S.sigrunLong, 'en', pageA(S.sigrunLong, 'en', { focus: 'more' })));

  shot('a-focus-more', 'A · 10-foot focus — More',
    'The established pill treatment: the inverted fill (<code>background: var(--ink); color: var(--bg)</code>) plus the 4 px ring, not a third focus treatment. Focus has left the grid, so no poster is focused.',
    pageA(S.sigrun, 'en', { focus: 'more' }));

  shot('a-focus-facet', 'A · 10-foot focus — a facet pill',
    'The shipped <code>.facet.focused</code>: inverted fill, <code>scale(1.05)</code> and the ring. The facet bar is above the grid\'s first row, so the band stays open.',
    pageA(S.sigrun, 'en', { focus: 'facet' }));

  shot('a-focus-sort', 'A · 10-foot focus — the Sort pill',
    'The shipped <code>.fsort.focused</code>. Its right edge sits at the page\'s right padding, under the cluster\'s — the alignment DEB-7398 FR-2 exists to keep.',
    pageA(S.sigrun, 'en', { focus: 'sort' }));

  shot('a-da', 'A · Danish — data set 2',
    'The long biography, in a Danish UI. <b>Født 14. marts 1981</b>; the facet bar, the sort and the count are the shipped Danish strings, key by key out of <code>i18n/da.json</code>. The biography itself stays in English: TMDB has no Faroese or Danish text for this person and FR-2 falls back to English.',
    pageA(S.sigrunLong, 'da', {}));

  shot('a-fo', 'A · Faroese — data set 2',
    'The same, in Faroese: <b>f. 14. mars 1981</b>. The abbreviation is FR-2\'s, because <i>føddur / fødd</i> takes the person\'s gender and the page does not know it. Months are tabled in the round\'s data file — Chromium has no Faroese locale and falls back to English in silence.',
    pageA(S.sigrunLong, 'fo', {}));

  /* ======================= B · Side column ======================= */
  shot('b-arrival', 'B · Side column — arrival',
    `The profile is a fixed ${TV.bColW} px column at the left gutter; the grid fills the right in <b>${TV.bCols} columns at ${TV.bPoster} px</b>, against today's ${TV.cols} at ${TV.poster} px. The facet bar and the header line are unchanged and full width, so the grid's first row still starts at y ${TV.baseGridY} — B is the only direction that costs the first row nothing. The page title has moved into the column with the photo, so the name is in one place and the header line carries the quiet cluster alone.`,
    pageB(S.sigrun, 'en', {}));

  shot('b-died', 'B · data set 3 — Marin Klett',
    'Both life lines, no biography, one title. The column is as tall as its photo plus its text, and the grid beside it is one poster wide — the state where B\'s column is most obviously a column rather than a profile.',
    pageB(S.marin, 'en', {}));

  shot('b-nophoto', 'B · data set 4 — no photo',
    'The initial on the face\'s colour at the column\'s own photo size, and a one-sentence biography with no More.',
    pageB(S.jonas, 'en', {}));

  shot('b-focus-more', 'B · 10-foot focus — More',
    'Reaching More from the grid means travelling left across up to four posters; B\'s profile is beside the grid rather than above it, which is a longer D-pad path than A\'s.',
    pageB(S.sigrun, 'en', { focus: 'more' }));

  shot('b-focus-facet', 'B · 10-foot focus — a facet pill',
    'Unchanged from today: the facet bar is full width above both the column and the grid.',
    pageB(S.sigrun, 'en', { focus: 'facet' }));

  shot('b-bio-open', 'B · the full biography, opened whole',
    'The same view as A\'s, because the opened biography does not depend on the collapsed layout. Close is focused.',
    bioView(S.sigrunLong, 'en', pageB(S.sigrunLong, 'en', { focus: 'more' })));

  /* ======================= C · Header photo ======================= */
  shot('c-arrival', 'C · Header photo — arrival',
    `DEB-7398's one line, with a ${TV.cPhoto} px round photo before the name and <b>More</b> after it. The facts and the biography are behind More only. The header block grows from ${TV.headLine + TV.headFoot} px to ${TV.cHeadH + TV.headFoot} px, so the facet bar sits at y ${TV.cFacetY} and the grid's first row at y ${TV.cGridY} — ${TV.cFacetY - TV.baseFacetY} px of the 12-04 saving given back, and nothing else.`,
    pageC(S.sigrun, 'en', {}));

  shot('c-died', 'C · data set 3 — Marin Klett',
    'The line is the same line; everything that distinguishes this person from the last one is behind More. This is the state that shows what C costs: the page says who they are only if the viewer asks.',
    pageC(S.marin, 'en', {}));

  shot('c-nophoto', 'C · data set 4 — no photo',
    'The initial on the face\'s colour in the round box. With a one-sentence biography and no dates, More still has something to show — the biography — so it is drawn.',
    pageC(S.jonas, 'en', {}));

  shot('c-focus-more', 'C · 10-foot focus — More',
    'C\'s More is the page\'s only way to the facts, so it carries more weight than A\'s; it is still a pill and still takes the inverted fill.',
    pageC(S.sigrun, 'en', { focus: 'more' }));

  shot('c-focus-facet', 'C · 10-foot focus — a facet pill',
    'Unchanged from today.',
    pageC(S.sigrun, 'en', { focus: 'facet' }));

  shot('c-bio-open', 'C · the profile, opened whole',
    'In C this view carries the facts as well as the biography, because the page itself carries neither. Close is focused.',
    bioView(S.sigrunLong, 'en', pageC(S.sigrunLong, 'en', { focus: 'more' })));

  /* ======================= Tizen (the lean only) ======================= */
  shot('tizen-arrival', 'Tizen · A — arrival',
    'The same layout at the same numbers, drawn as simply as Chromium 47–56 needs: <b>no blur, no backdrop-filter, no mask</b>. The app bar\'s gradient becomes a flat <code>#0b0d15</code>, the photo\'s drop shadow becomes a 1 px hairline, and the poster tiles lose their shadow. The TV stage pixel is the Tizen pixel, so every y in this frame is the y in <code>screen.css</code>.',
    pageA(S.sigrun, 'en', {}), 'pp-tizen');

  shot('tizen-collapsed', 'Tizen · A — collapsed',
    'The one-line header with the round photo. A circle is a border-radius, which Tizen 2016 renders; nothing here needs a mask.',
    pageA(S.sigrun, 'en', { collapsed: true, focus: 'grid2' }), 'pp-tizen');

  shot('tizen-bio-open', 'Tizen · A — the full biography',
    'The scrim is a <b>flat tint</b> (<code>#05060a</code>), not a translucent plate over a blur, and the panel has no shadow. Close is focused.',
    bioView(S.sigrunLong, 'en', pageA(S.sigrunLong, 'en', { focus: 'more' })), 'pp-tizen');
})();
