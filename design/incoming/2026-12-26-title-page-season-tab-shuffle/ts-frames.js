/* ================================================================================================
   ts-frames.js — round 6's TV frames and press paths, as data. frames.html draws FRAMES at full
   size; strips.html draws PATHS as press strips, each step a frame from the same builder, scaled.
   The id is the PNG's name (render-design.sh --prefix title-page-shuffle-).

   Every option is round 5's B: on a series with 2+ seasons the first tab reads Season 2 ▾.
   The no-skip rule (owner, DEB-10836): Down and Up go to the nearest thing you can select directly
   beneath or above; nothing passes over a visible row.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TP, NV = S.SERIES, LV = S.ONE, N = {};
  var e3 = NV.resume.ep, e6 = LV.resume.ep;

  /* the row opens scrolled where R350 FR-3 opens it (the UP NEXT card in the second slot) */
  var SH_NV = e3 - 2, SH_LV = e6 - 2;
  function ext(o, x) { for (var k in x) o[k] = x[k]; return o; }
  function st(opt, focus, x) { return ext({ t: NV, view: 'fold', tab: 'eps', focus: focus, shift: SH_NV, opt: opt }, x || {}); }
  function H(opt, focus, x) { return ext({ t: NV, focus: focus || 'primary', shift: SH_NV, opt: opt }, x || {}); }
  function lv(opt, focus, x) { return ext({ t: LV, view: 'fold', tab: 'eps', focus: focus, shift: SH_LV, opt: opt }, x || {}); }
  function HL(opt, focus) { return { t: LV, focus: focus || 'primary', shift: SH_LV, opt: opt }; }
  var CARD = 'UP NEXT · S02E03';

  N.PATHS = {
    today: {
      name: 'Today · the page as shipped, with round 5’s tab order',
      sub: 'Episodes tab, then the season line (Season 2 ▾ · 2 of 6 watched · Shuffle), then the row. At the row’s opening scroll the UP NEXT card is the last card fully on screen, so it is the card Shuffle sits above (FR-7 as amended by DEB-10666).',
      paths: [
        { k: 'card', title: 'Resume → the UP NEXT card', steps: [[H(null), 'Resume'], ['Down', st(null, 'tab-eps'), 'Episodes tab'], ['Down', st(null, 'drop'), 'Season 2 ▾'], ['Down', st(null, 'e' + e3), CARD]] },
        { k: 'shuf', title: 'Resume → Shuffle', steps: [[H(null), 'Resume'], ['Down', st(null, 'tab-eps'), 'Episodes tab'], ['Down', st(null, 'drop'), 'Season 2 ▾'], ['Right', st(null, 'shuffle'), 'Shuffle']] },
        { k: 'list', title: 'Resume → the season list open', steps: [[H(null), 'Resume'], ['Down', st(null, 'tab-eps'), 'Episodes tab'], ['Down', st(null, 'drop'), 'Season 2 ▾'], ['OK', st(null, 'drop-2', { panel: 'drop' }), 'the season list']] },
        { k: 'det', title: 'Resume → Details', steps: [[H(null), 'Resume'], ['Down', st(null, 'tab-eps'), 'Episodes tab'], ['Right', st(null, 'tab-details', { tab: 'details' }), 'Details']] },
        { k: 'up', title: 'The UP NEXT card → Resume', steps: [[st(null, 'e' + e3), CARD], ['Up', st(null, 'shuffle'), 'Shuffle (the card under it)'], ['Up', st(null, 'tab-eps'), 'Episodes tab'], ['Up', H(null), 'Resume, unfolded']] }
      ]
    },
    s0: {
      name: 'S0 · B exactly as round 5 drew it',
      sub: 'The first tab reads Season 2 ▾; the season line keeps 2 of 6 watched and Shuffle at its far right. Shuffle is reached only from the card under it. On Nordvest at the row’s opening scroll that card is the UP NEXT card itself (the last card fully on screen), so no walk is needed here.',
      paths: [
        { k: 'card', title: 'Resume → the UP NEXT card', steps: [[H('s0'), 'Resume'], ['Down', st('s0', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Down', st('s0', 'e' + e3), CARD]] },
        { k: 'shuf', title: 'Resume → Shuffle (down into the row, then Up from the card under it)', steps: [[H('s0'), 'Resume'], ['Down', st('s0', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Down', st('s0', 'e' + e3), CARD + ', the last card fully on screen'], ['Up', st('s0', 'shuffle'), 'Shuffle']] },
        { k: 'list', title: 'Resume → the season list open', steps: [[H('s0'), 'Resume'], ['Down', st('s0', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['OK', st('s0', 'drop-2', { panel: 'drop' }), 'the season list']] },
        { k: 'det', title: 'Resume → Details', steps: [[H('s0'), 'Resume'], ['Down', st('s0', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Right', st('s0', 'tab-details', { tab: 'details' }), 'Details']] },
        { k: 'up', title: 'The UP NEXT card → Resume', steps: [[st('s0', 'e' + e3), CARD], ['Up', st('s0', 'shuffle'), 'Shuffle (the card under it)'], ['Up', st('s0', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Up', H('s0'), 'Resume, unfolded']] }
      ]
    },
    s1: {
      name: 'S1 · Shuffle is a hero button, second in the row', rec: true,
      sub: 'Resume · Shuffle · My List · Trailer · More. The TV draws no season line: the count is on each row of the season list and the series total is in Details. So under the hero there are two levels, the tabs and the episodes.',
      paths: [
        { k: 'shuf', title: 'Resume → Shuffle', steps: [[H('s1'), 'Resume'], ['Right', H('s1', 'shuffle'), 'Shuffle']] },
        { k: 'card', title: 'Resume → the UP NEXT card', steps: [[H('s1'), 'Resume'], ['Down', st('s1', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Down', st('s1', 'e' + e3), CARD]] },
        { k: 'down', title: 'Down from Shuffle: the open tab (FR-6), as from My List, Trailer or More today', steps: [[H('s1', 'shuffle'), 'Shuffle'], ['Down', st('s1', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Up', H('s1', 'shuffle'), 'back to Shuffle (the button last left)']] },
        { k: 'list', title: 'Resume → the season list open', steps: [[H('s1'), 'Resume'], ['Down', st('s1', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['OK', st('s1', 'drop-2', { panel: 'drop' }), 'the season list']] },
        { k: 'det', title: 'Resume → Details', steps: [[H('s1'), 'Resume'], ['Down', st('s1', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Right', st('s1', 'tab-details', { tab: 'details' }), 'Details']] },
        { k: 'up', title: 'The UP NEXT card → Resume', steps: [[st('s1', 'e' + e3), CARD], ['Up', st('s1', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Up', H('s1'), 'Resume, unfolded']] },
        { k: 'lv', title: 'Lundin og vinir (one season of 13): Shuffle in the row, the first tab reads Episodes', steps: [[HL('s1'), 'Resume'], ['Right', HL('s1', 'shuffle'), 'Shuffle'], ['Down', lv('s1', 'tab-eps'), 'Episodes tab'], ['Down', lv('s1', 'e' + e6), 'UP NEXT · S01E06']] }
      ]
    },
    s2: {
      name: 'S2 · Shuffle at the right end of the tab row',
      sub: 'Season 2 ▾ · Details · Cast & Crew · More Like This | Shuffle. Each tab opens as focus passes it (FR-6), so the walk to Shuffle opens three tabs on the way and lands with More Like This open. No season line.',
      paths: [
        { k: 'shuf', title: 'Resume → Shuffle (the walk along the tabs)', steps: [[H('s2'), 'Resume'], ['Down', st('s2', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Right', st('s2', 'tab-details', { tab: 'details' }), 'Details opens'], ['Right', st('s2', 'tab-cast', { tab: 'cast' }), 'Cast & Crew opens'], ['Right', st('s2', 'tab-related', { tab: 'related' }), 'More Like This opens'], ['Right', st('s2', 'shuffle', { tab: 'related' }), 'Shuffle, More Like This still open']] },
        { k: 'card', title: 'Resume → the UP NEXT card', steps: [[H('s2'), 'Resume'], ['Down', st('s2', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Down', st('s2', 'e' + e3), CARD]] },
        { k: 'list', title: 'Resume → the season list open', steps: [[H('s2'), 'Resume'], ['Down', st('s2', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['OK', st('s2', 'drop-2', { panel: 'drop' }), 'the season list']] },
        { k: 'det', title: 'Resume → Details', steps: [[H('s2'), 'Resume'], ['Down', st('s2', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Right', st('s2', 'tab-details', { tab: 'details' }), 'Details']] },
        { k: 'up', title: 'The UP NEXT card → Resume', steps: [[st('s2', 'e' + e3), CARD], ['Up', st('s2', 'tab-eps'), 'Season 2 ▾ (the tab)'], ['Up', H('s2'), 'Resume, unfolded']] }
      ]
    }
  };
  /* the comparison: the brief's five rows; counted from PATHS, and checked against them after layout */
  N.TABLE = [
    ['Resume → the UP NEXT card', 'card', { today: 3, s0: 2, s1: 2, s2: 2 }],
    ['Resume → Shuffle', 'shuf', { today: 3, s0: 3, s1: 1, s2: 5 }, 'S0: Down into the row, then Up from the card Shuffle sits above, which at the row’s opening scroll is the UP NEXT card (DEB-10666)'],
    ['Resume → the season list open', 'list', { today: 3, s0: 2, s1: 2, s2: 2 }],
    ['Resume → Details', 'det', { today: 2, s0: 2, s1: 2, s2: 2 }],
    ['The UP NEXT card → Resume', 'up', { today: 3, s0: 3, s1: 2, s2: 2 }, 'today and S0 go up through Shuffle, because the UP NEXT card is the card under it']
  ];

  /* ---- the full-size TV frames ----------------------------------------------------------------- */
  var F = [];
  function add(id, x) { var o = ext({}, x); o.id = id; F.push(o); }
  /* S1 on Nordvest */
  add('tv-s1-01-opened', H('s1'));
  add('tv-s1-02-right-to-shuffle', H('s1', 'shuffle'));
  add('tv-s1-03-down-to-the-season-tab', st('s1', 'tab-eps'));
  add('tv-s1-04-down-to-up-next', st('s1', 'e' + e3));
  add('tv-s1-05-season-list-open', st('s1', 'drop-2', { panel: 'drop' }));
  add('tv-s1-06-details', st('s1', 'tab-details', { tab: 'details' }));
  /* S1, the cases */
  add('tv-s1-07-one-season-lundin', HL('s1', 'shuffle'));
  add('tv-s1-08-one-season-lundin-episodes-tab', lv('s1', 'tab-eps'));
  add('tv-s1-09-six-episodes-no-shuffle', { t: S.SHORT, focus: 'primary', opt: 's1' });
  add('tv-s1-10-surprise-trailer-in-more', H('s1', 'primary', { surprise: true }));
  add('tv-s1-11-surprise-more-open', H('s1', 'more-0', { surprise: true, panel: 'more' }));
  add('tv-s1-12-surprise-six-buttons-not-this', H('s1', 'primary', { surprise: true, six: true }));
  add('tv-s1-13-faroese', H('s1', 'shuffle', { lang: 'fo' }));
  add('tv-s1-14-danish', H('s1', 'shuffle', { lang: 'da' }));
  add('tv-s1-15-surprise-faroese', H('s1', 'primary', { surprise: true, lang: 'fo' }));
  add('tv-s1-16-surprise-danish', H('s1', 'primary', { surprise: true, lang: 'da' }));
  add('tv-s1-17-noir', H('s1', 'shuffle', { skin: 'noir' }));
  /* S2 */
  add('tv-s2-01-opened', H('s2'));
  add('tv-s2-02-season-tab', st('s2', 'tab-eps'));
  add('tv-s2-03-shuffle-more-like-this-open', st('s2', 'shuffle', { tab: 'related' }));
  /* S0 */
  add('tv-s0-01-opened', H('s0'));
  add('tv-s0-02-up-from-up-next-to-shuffle', st('s0', 'shuffle'));
  N.FRAMES = F;

  /* the TV's More panel as amended 2026-12-26 (DEB-10680): its left edge on More's left edge, moved
     left only as far as keeps its right edge inside the gutter (1824 px). Round 5's kit still anchors
     it to More's right edge, so it is placed here after layout */
  N.panels = function (root) {
    (root || document).querySelectorAll('.tp-morep').forEach(function (p) {
      var fr = p.closest('.tp-frame'), sc = fr.getBoundingClientRect().width / fr.offsetWidth;
      p.style.right = 'auto'; p.style.left = '0px';
      var over = (p.getBoundingClientRect().right - fr.getBoundingClientRect().left) / sc - 1824;
      if (over > 0) p.style.left = (-Math.ceil(over)) + 'px';
    });
  };

  window.TN = N;
})();
