/* ================================================================================================
   hf-data.js — the one array every picture of this round is drawn from: the themes, the hero's
   shipped numbers, the options, the seven states, and the frame list. hf-kit.js decides nothing.

   Sources for every shipped number (read 2026-12-25):
     Android TV  ravilo-ui/…/components/HeroCarousel.kt, HeroScrims.kt, theme/Dimens.kt,
                 screens/HomeScreen.kt (homeHeroHeight: 56 % of the screen). 1 dp = 2 px on the stage.
     Samsung     ravilo-screen/wgt/screen.css (.home-hero, .hero-dots, .hero-dot, .hero-copy, .shell-bar)
                 and ScreenHero.kt (the copy's order: kicker, logo or title, badge, synopsis).
     Themes      the Kotlin theme values as carried by the 2026-12-22 TV focus round (fo-data.js).
   ================================================================================================ */
(function () {
  'use strict';
  var R = window.RAVILO, H = {};

  H.THEMES = {
    aurora:   { bg: '#0a0c13', surface: '#161a28', accent: '#7b6ef0', acc2: '#3fb6f5', text: '#f3f4fb', soft: '#aeb4cb', dim: '#6b7290', ring: '#8e82ff' },
    midnight: { bg: '#04101a', surface: '#0a1c28', accent: '#19d6c6', acc2: '#2a8cf0', text: '#eafcff', soft: '#9fc2cf', dim: '#5a7d8a', ring: '#28e6d6' },
    noir:     { bg: '#080807', surface: '#16140f', accent: '#f5b542', acc2: '#e0792f', text: '#f7f3ea', soft: '#c7bfae', dim: '#807868', ring: '#ffcf6b' },
    graphite: { bg: '#1c1c1f', surface: '#2a2a2e', accent: '#4f8ef0', acc2: '#6fb0f5', text: '#f2f2f4', soft: '#b4b4bb', dim: '#85858d', ring: '#4f8ef0' }
  };

  /* ---- the hero as it ships ------------------------------------------------------------------- */
  H.HERO = {
    intervalMs: 7000, fadeInMs: 600, fadeOutMs: 400, driftMs: 9000, driftTo: 1.05, dotTweenMs: 300,
    graceMs: 1500,
    atv: { h: 605, gut: 96, dotsRight: 96, dotsBottom: 88, pillW: 56, dotW: 16, dotH: 16, gap: 16, dotAlpha: 0.35 },
    tz:  { top: 138, left: 96, w: 1728, h: 605, radius: 14, dotsRight: 96, dotsBottom: 88, pillW: 56, dotW: 16, dotH: 16, gap: 16, dotAlpha: 0.35 }
  };

  /* the two slides — exactly the standard demo's, out of ravilo-data.js */
  function pick(t) { for (var i = 0; i < R.hero.length; i++) if (R.hero[i].title === t) return R.hero[i]; }
  var bbb = pick('Big Buck Bunny'), cos = pick('Cosmos Laundromat');
  H.SLIDES = [
    { title: bbb.title, year: bbb.year, rating: bbb.rating, tagline: bbb.tagline, badge: bbb.badge, syn: bbb.syn,
      backdrop: '../../ravilo/' + bbb.backdrop, logo: '../../ravilo/' + bbb.logo },
    /* no backdrop asset exists for this one in the repo: a painted dusk island, deliberately dark —
       the brief's "dark one" */
    { title: cos.title, year: cos.year, rating: cos.rating, tagline: cos.tagline, badge: cos.badge, syn: cos.syn,
      paint: 'cosmos', logo: null }
  ];

  /* Continue Watching, the corpus row as it stands */
  H.CONTINUE = R.rows[0].items.slice(0, 5).map(function (c) {
    return { title: c.title, sub: c.ep, pct: c.pct, next: !!c.next, grad: c.grad,
      img: c.title === 'Big Buck Bunny' ? '../../ravilo/assets/bbb-backdrop-bunny.png' : null };
  });
  H.ROW_TITLE = 'Continue Watching';

  /* words: shipped strings only (i18n/*.json); [key, en, da, fo] */
  H.STR = {
    home: ['nav.home', 'Home', 'Hjem', 'Heim'], movies: ['nav.movies', 'Movies', 'Film', 'Filmar'], series: ['nav.series', 'Series', 'Serier', 'Seriur'],
    discover: ['nav.discover', 'Discover', 'Opdag', 'Uppdaga'], live: ['livetv.guide_kicker', 'Live TV', 'Live TV', 'Beinleiðis'],
    moreInfo: ['action.more_info', 'More Info', 'Mere info', 'Meira kunning']
  };
  H.t = function (k) { return H.STR[k][1]; };
  H.TABS = ['home', 'movies', 'series', 'discover', 'live'];

  /* ---- the options ------------------------------------------------------------------------------
     fails: null, or the rule it breaks (drawn and shown as failed, never hidden) */
  H.OPTIONS = [
    { id: 'today', name: 'Today (control)', fails: null,
      line: 'As shipped: the dots look the same whether or not the remote is on the hero.' },
    { id: 'a', name: 'A — the pill counts down (lean)', fails: null,
      line: 'Focused, the accent pill becomes a track that fills over the interval; elsewhere it is today\'s solid pill.' },
    { id: 'b', name: 'B — the dots wake up', fails: null,
      line: 'Focused, every dot goes to full ink and the group grows 1.25× from its right edge (transform only).' },
    { id: 'c', name: 'C — the words lift', fails: null,
      line: 'Focused, the hero\'s text column is at full ink; elsewhere it sits at 55 % (opacity only). The picture never changes.' },
    { id: 'e', name: 'E — the dots get arrows (new)', fails: null,
      line: 'Focused, a ‹ and a › appear either side of the dots: Left and Right do something here. Nothing else changes.' },
    { id: 'd', name: 'D — the hero recedes (weak, not recommended)', fails: null,
      line: 'Unfocused, a 35 % veil of the page colour over the whole hero; focused, nothing. It breaks no rule, but on arrival it looks exactly like today, and it darkens the picture the viewer is not looking at.' },
    { id: 'f', name: 'F — a line under the hero (failed)', fails: 'A 4 px accent line on the hero\'s bottom edge is a frame-shaped edge: it reads as "this picture is selected", which the owner ruled out.',
      line: 'Focused, an accent line runs the width of the hero\'s bottom edge.' }
  ];

  /* ---- the seven states ------------------------------------------------------------------------
     t      ms since the showing slide's interval started (the countdown and the drift read it)
     slide  the slide whose words show; from: the slide fading out; mix: [incoming α, outgoing α]
     focus  'hero' | 'row' | 'bar';  n: number of slides;  still: no advance (0 s, or reduced motion) */
  H.STATES = [
    { n: '01', id: 'arrival',  name: 'Arrival — remote on the hero, slide 1, 3 s in', focus: 'hero', slide: 0, t: 3000 },
    { n: '02', id: 'row',      name: 'Remote Down on the first row', focus: 'row', slide: 0, t: 3000 },
    { n: '03', id: 'grace',    name: '0.5 s after an auto-advance (OK still opens slide 1)', focus: 'hero', slide: 1, from: 0, t: 500, mix: [500 / 600, 0] },
    { n: '04', id: 'right',    name: 'Right just pressed (0.3 s ago; interval restarted)', focus: 'hero', slide: 1, from: 0, fromT: 3300, t: 300, mix: [300 / 600, 1 - 300 / 400] },
    { n: '05', id: 'one',      name: 'One slide only (no dots exist)', focus: 'hero', slide: 0, t: 3000, n1: true },
    { n: '06', id: 'still',    name: 'Auto-advance off (0) / reduced motion', focus: 'hero', slide: 0, t: 0, still: true },
    { n: '07', id: 'bar',      name: 'Remote Up on the app bar', focus: 'bar', slide: 0, t: 3000 }
  ];

  /* ---- the frames -------------------------------------------------------------------------------
     id = the PNG name after the prefix tv-hero-focus-mark-: <option>-<surface>-<nn>-<state>[-<theme>] */
  var F = [];
  function add(o, sf, st, theme) {
    F.push({ id: o + '-' + sf + '-' + st.n + '-' + st.id + (theme ? '-' + theme : ''), opt: o, sf: sf, st: st, theme: theme || 'aurora' });
  }
  var S = H.STATES;
  [S[0], S[1]].forEach(function (s) { add('today', 'atv', s); });
  add('today', 'tz', S[0]);
  ['a', 'b', 'c', 'e'].forEach(function (o) { S.forEach(function (s) { add(o, 'atv', s); }); });
  ['midnight', 'noir', 'graphite'].forEach(function (th) { add('a', 'atv', S[0], th); add('a', 'atv', S[1], th); });
  S.forEach(function (s) { add('a', 'tz', s); });
  ['b', 'c', 'e'].forEach(function (o) { add(o, 'tz', S[0]); add(o, 'tz', S[1]); });
  add('d', 'atv', S[0]); add('d', 'atv', S[1]);
  add('f', 'atv', S[0]);
  H.FRAMES = F;

  /* the motion clip of the lean: focused through a full interval and an auto-advance, then Down,
     unfocused through the next advance. ms on the clip's clock. */
  H.MOTION = { focusUntil: 9000, end: 16000, fps: 12.5 };

  window.HF = H;
})();
