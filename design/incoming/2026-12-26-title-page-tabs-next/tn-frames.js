/* ================================================================================================
   tn-frames.js — round 5's TV frames and press paths, as data. frames.html draws FRAMES at full
   size; strips.html draws PATHS as press strips, each step a frame from the same builder, scaled.
   The id is the PNG's name (render-design.sh --prefix title-page-next-).
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, NV = S.SERIES, LV = S.ONE, N = {};
  var e3 = NV.resume.ep, e6 = LV.resume.ep;

  /* ---- §1 the steps every path is made of ------------------------------------------------------ */
  /* the row opens scrolled where R350 FR-3 opens it (the UP NEXT card in the second slot), and keeps
     that scroll while focus is above it: shift is the cards scrolled past */
  var SH_NV = e3 - 2, SH_LV = e6 - 2;
  function st(focus, x) { var o = { t: NV, view: 'fold', tab: 'eps', focus: focus, shift: SH_NV }; for (var k in x) o[k] = x[k]; return o; }
  function lv(focus, x) { var o = { t: LV, view: 'fold', tab: 'eps', focus: focus, shift: SH_LV }; for (var k in x) o[k] = x[k]; return o; }
  var HERO = { t: NV, focus: 'primary', shift: SH_NV }, HERO_LV = { t: LV, focus: 'primary', shift: SH_LV };
  function H(opt) { return { t: NV, focus: 'primary', shift: SH_NV, opt: opt }; }
  function HL(opt) { return { t: LV, focus: 'primary', shift: SH_LV, opt: opt }; }
  N.PATHS = {
    today: {
      name: 'Today', sub: 'The page as shipped in v1.85, with the owner’s new tab order. Down from a button reaches the open tab; the season control is the next stop; the row is the third.',
      paths: [
        { k: 'nv', title: 'Nordvest (two seasons in the library) — Resume to the UP NEXT card', steps: [[HERO, 'Resume'], ['Down', st('tab-eps'), 'Episodes tab'], ['Down', st('drop'), 'Season 2 ▾'], ['Down', st('e' + e3), 'UP NEXT · S02E03']] },
        { k: 'lv', title: 'Lundin og vinir (one season of 13) — Resume to the UP NEXT card', steps: [[HERO_LV, 'Resume'], ['Down', lv('tab-eps'), 'Episodes tab'], ['Down', lv('e' + e6), 'UP NEXT · S01E06']] },
        { k: 'up', title: 'The way back up — the UP NEXT card to Resume', steps: [[st('e' + e3), 'UP NEXT · S02E03'], ['Up', st('drop'), 'Season 2 ▾'], ['Up', st('tab-eps'), 'Episodes tab'], ['Up', HERO, 'Resume — unfolded']] },
        { k: 'mlt', title: 'The way to More Like This — Resume to the last tab', steps: [[HERO, 'Resume'], ['Down', st('tab-eps'), 'Episodes tab'], ['Right', st('tab-details', { tab: 'details' }), 'Details'], ['Right', st('tab-cast', { tab: 'cast' }), 'Cast & Crew'], ['Right', st('tab-related', { tab: 'related' }), 'More Like This']] }
      ]
    },
    a: {
      name: 'A · Down from a button goes straight into the episodes', rec: true,
      sub: 'On a series whose open tab is Episodes, Down from any hero button lands on the UP NEXT card. Up from the row reaches the season line, Up again the tab row. The cost: going down skips the tabs.',
      paths: [
        { k: 'nv', title: 'Nordvest — Resume to the UP NEXT card', steps: [[HERO, 'Resume'], ['Down', st('e' + e3), 'UP NEXT · S02E03']] },
        { k: 'lv', title: 'Lundin og vinir — Resume to the UP NEXT card', steps: [[HERO_LV, 'Resume'], ['Down', lv('e' + e6), 'UP NEXT · S01E06']] },
        { k: 'up', title: 'The way back up', steps: [[st('e' + e3), 'UP NEXT · S02E03'], ['Up', st('drop'), 'Season 2 ▾'], ['Up', st('tab-eps'), 'Episodes tab'], ['Up', HERO, 'Resume — unfolded']] },
        { k: 'mlt', title: 'The way to More Like This', steps: [[HERO, 'Resume'], ['Down', st('e' + e3), 'UP NEXT · S02E03'], ['Up', st('drop'), 'Season 2 ▾'], ['Up', st('tab-eps'), 'Episodes tab'], ['Right', st('tab-details', { tab: 'details' }), 'Details'], ['Right', st('tab-cast', { tab: 'cast' }), 'Cast & Crew'], ['Right', st('tab-related', { tab: 'related' }), 'More Like This']] }
      ]
    },
    b: {
      name: 'B · The season control becomes the Episodes tab',
      sub: 'On a series with two or more seasons the first tab reads Season 2 ▾. OK on it opens the season list; Left and Right still move along the tabs. The season line keeps the count and Shuffle. The cost: one tab also opens a list.',
      paths: [
        { k: 'nv', title: 'Nordvest — Resume to the UP NEXT card', steps: [[H('b'), 'Resume'], ['Down', st('tab-eps', { opt: 'b' }), 'Season 2 ▾ (the tab)'], ['Down', st('e' + e3, { opt: 'b' }), 'UP NEXT · S02E03']] },
        { k: 'lv', title: 'Lundin og vinir — one season, so the tab still reads Episodes', steps: [[HL('b'), 'Resume'], ['Down', lv('tab-eps', { opt: 'b' }), 'Episodes tab'], ['Down', lv('e' + e6, { opt: 'b' }), 'UP NEXT · S01E06']] },
        { k: 'up', title: 'The way back up', steps: [[st('e' + e3, { opt: 'b' }), 'UP NEXT · S02E03'], ['Up', st('tab-eps', { opt: 'b' }), 'Season 2 ▾ (the tab)'], ['Up', H('b'), 'Resume — unfolded']] },
        { k: 'list', title: 'Changing season — OK on the tab opens the list', steps: [[H('b'), 'Resume'], ['Down', st('tab-eps', { opt: 'b' }), 'Season 2 ▾ (the tab)'], ['OK', st('drop-2', { opt: 'b', panel: 'drop' }), 'the season list'], ['Up', st('drop-1', { opt: 'b', panel: 'drop' }), 'Season 1']] },
        { k: 'mlt', title: 'The way to More Like This', steps: [[H('b'), 'Resume'], ['Down', st('tab-eps', { opt: 'b' }), 'Season 2 ▾ (the tab)'], ['Right', st('tab-details', { tab: 'details', opt: 'b' }), 'Details'], ['Right', st('tab-cast', { tab: 'cast', opt: 'b' }), 'Cast & Crew'], ['Right', st('tab-related', { tab: 'related', opt: 'b' }), 'More Like This']] }
      ]
    },
    ab: {
      name: 'A + B · Down to the card, Up to Season 2 ▾ in the tab row',
      sub: 'Down from a button reaches the card; Up from the row reaches the season tab. The page has two levels under the hero instead of three.',
      paths: [
        { k: 'nv', title: 'Nordvest — Resume to the UP NEXT card', steps: [[H('ab'), 'Resume'], ['Down', st('e' + e3, { opt: 'ab' }), 'UP NEXT · S02E03']] },
        { k: 'lv', title: 'Lundin og vinir — Resume to the UP NEXT card', steps: [[HL('ab'), 'Resume'], ['Down', lv('e' + e6, { opt: 'ab' }), 'UP NEXT · S01E06']] },
        { k: 'up', title: 'The way back up', steps: [[st('e' + e3, { opt: 'ab' }), 'UP NEXT · S02E03'], ['Up', st('tab-eps', { opt: 'ab' }), 'Season 2 ▾ (the tab)'], ['Up', H('ab'), 'Resume — unfolded']] },
        { k: 'mlt', title: 'The way to More Like This', steps: [[H('ab'), 'Resume'], ['Down', st('e' + e3, { opt: 'ab' }), 'UP NEXT · S02E03'], ['Up', st('tab-eps', { opt: 'ab' }), 'Season 2 ▾ (the tab)'], ['Right', st('tab-details', { tab: 'details', opt: 'ab' }), 'Details'], ['Right', st('tab-cast', { tab: 'cast', opt: 'ab' }), 'Cast & Crew'], ['Right', st('tab-related', { tab: 'related', opt: 'ab' }), 'More Like This']] }
      ]
    }
  };
  /* the comparison: presses per path, per option (counted from PATHS where drawn) */
  N.TABLE = [
    ['Resume → UP NEXT card, Nordvest (2+ seasons)', { today: 3, a: 1, b: 2, ab: 1 }],
    ['Resume → UP NEXT card, Lundin og vinir (1 season)', { today: 2, a: 1, b: 2, ab: 1 }],
    ['UP NEXT card → Resume (the way back up)', { today: 3, a: 3, b: 2, ab: 2 }],
    ['Resume → the season list open', { today: 3, a: 3, b: 2, ab: 3 }, 'today: Down, Down, OK · A: Down, Up, OK · B: Down, OK · A + B: Down, Up, OK'],
    ['Resume → Details', { today: 2, a: 4, b: 2, ab: 3 }],
    ['Resume → Cast & Crew', { today: 3, a: 5, b: 3, ab: 4 }],
    ['Resume → More Like This', { today: 4, a: 6, b: 4, ab: 5 }],
    ['A film: Play → Details’ first genre chip', { today: 2, a: 1, b: 2, ab: 1 }, 'a film opens on Details now; in A and A + B, Down from a button enters the open tab’s content']
  ];

  /* ---- the full-size TV frames ----------------------------------------------------------------- */
  var F = [];
  function add(id, x) { var o = {}; for (var k in x) o[k] = x[k]; o.id = id; F.push(o); }
  /* §1 */
  add('tv-01-opened', HERO);
  add('tv-a-02-down-lands-on-up-next', st('e' + e3));
  add('tv-a-03-up-to-the-season-line', st('drop'));
  add('tv-a-04-up-to-the-tab-row', st('tab-eps'));
  add('tv-a-05-one-season-down-lands-on-up-next', lv('e' + e6));
  add('tv-b-01-opened', H('b'));
  add('tv-b-02-season-tab', st('tab-eps', { opt: 'b' }));
  add('tv-b-03-season-tab-list-open', st('drop-2', { opt: 'b', panel: 'drop' }));
  add('tv-b-04-card-up-next', st('e' + e3, { opt: 'b' }));
  add('tv-b-05-tab-moved-to-details', st('tab-details', { tab: 'details', opt: 'b' }));
  add('tv-ab-02-up-from-the-row-to-season-tab', st('tab-eps', { opt: 'ab' }));
  add('tv-a-06-noir', st('e' + e3, { skin: 'noir' }));
  /* §2 */
  add('tv-flags-01-nordvest', HERO);
  add('tv-flags-02-cannery-lights-plus-n', { t: S.FILM, focus: 'primary' });
  add('tv-flags-03-one-audio-no-subtitles', HERO_LV);
  add('tv-flags-04-cannery-lights-at-meta-end', { t: S.FILM, focus: 'primary', flags: 'end' });
  add('tv-flags-05-subtitles-with-no-flag', { t: S.NOFLAG, focus: 'primary' });
  add('tv-flags-06-details-keeps-the-names', { t: S.FILM, view: 'fold', tab: 'details', focus: 'tab-details' });
  /* §4 */
  add('tv-grid-01-more-like-this-second', st('rel-1', { tab: 'related' }));
  add('tv-grid-02-more-like-this-third-row', st('rel-12', { tab: 'related' }));
  add('tv-grid-03-up-from-the-grid-to-the-tab', st('tab-related', { tab: 'related' }));
  add('tv-grid-04-cast-second', st('cast-1', { tab: 'cast' }));
  add('tv-grid-05-cast-third-row', st('cast-12', { tab: 'cast' }));
  add('tv-grid-06-cast-row-end', st('cast-5', { tab: 'cast' }));
  /* §5 */
  add('tv-anim-01-before', st('tab-details', { tab: 'details' }));
  add('tv-anim-02-midway', st('tab-cast', { tab: 'cast', anim: { from: 'details', to: 'cast', p: 0.5 } }));
  add('tv-anim-03-after', st('tab-cast', { tab: 'cast' }));
  add('tv-anim-04-left-midway', st('tab-details', { tab: 'details', anim: { from: 'cast', to: 'details', p: 0.5 } }));
  /* the computer, 1440 × 900 at 2 px per dp, scrolled so the grid is in view */
  add('desktop-grid-more-like-this', { t: NV, desk: true, tab: 'related', scroll: 1000 });
  add('desktop-grid-cast', { t: NV, desk: true, tab: 'cast', scroll: 1000 });
  N.FRAMES = F;

  /* the Samsung floor frames */
  N.FLOOR = [
    { id: 'samsung-flags-01-nordvest', t: NV, focus: 'primary', floor: true },
    { id: 'samsung-flags-02-cannery-lights-plus-n', t: S.FILM, focus: 'primary', floor: true },
    { id: 'samsung-flags-03-one-audio-no-subtitles', t: LV, focus: 'primary', floor: true },
    { id: 'samsung-grid-more-like-this-third-row', t: NV, view: 'fold', tab: 'related', focus: 'rel-12', floor: true },
    { id: 'samsung-grid-cast-second', t: NV, view: 'fold', tab: 'cast', focus: 'cast-1', floor: true },
    { id: 'samsung-anim-midway', t: NV, view: 'fold', tab: 'cast', focus: 'tab-cast', anim: { from: 'details', to: 'cast', p: 0.5 }, floor: true }
  ];

  /* the bar under the tabs, mid-move: placed between the two tabs' word boxes */
  N.bars = function (root) {
    (root || document).querySelectorAll('.tp-frame[data-bar]').forEach(function (fr) {
      var a = fr.getAttribute('data-bar').split(','), p = +a[2], tabs = fr.querySelector('.tp-tabs');
      if (!tabs) return;
      var A = tabs.querySelector('[data-tab="' + a[0] + '"]'), B = tabs.querySelector('[data-tab="' + a[1] + '"]');
      var sc = fr.getBoundingClientRect().width / fr.offsetWidth, fb = fr.getBoundingClientRect();
      function box(el) { var r = el.getBoundingClientRect(); return { l: (r.left - fb.left) / sc + 26, w: r.width / sc - 52, b: (r.bottom - fb.top) / sc }; }
      var x = box(A), y = box(B), bar = document.createElement('i');
      bar.className = 'tn-bar';
      bar.style.left = (x.l + (y.l - x.l) * p) + 'px'; bar.style.width = (x.w + (y.w - x.w) * p) + 'px'; bar.style.top = (y.b + 5) + 'px';
      fr.appendChild(bar);
    });
  };
  window.TN = N;
})();
