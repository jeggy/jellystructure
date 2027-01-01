/* ================================================================================================
   hn-data.js — every number and string of the round, in one place. Home and the navigation on the TV.

   THE CORPUS IS READ, NOT COPIED. frames.html loads ../../ravilo/ravilo-data.js (window.RAVILO: its
   hero, continueItems via rows[0], rows, the channels rail `studios`, config.livetv) and
   ../../ravilo/ravilo-livetv-data.js (window.LiveTV: the On now row) unchanged, with Date.now pinned
   to 2027-01-01 20:00 UTC. Coming Soon takes only the upcoming entries whose titles are already in
   the hero, Continue Watching or the rows, so no title outside the brief's sets is drawn.

   SIZES ARE STAGE PX on the 1920×1080 stage: 1 dp = 2 px, 1 sp = 2 px. Tiles are today's shapes at
   Content size 1.0, in every direction — no direction makes a row denser.
   ================================================================================================ */
(function () {
  'use strict';
  var R = window.RAVILO, L = window.LiveTV;

  var S = {
    GUT: 96,                 // 48 dp gutter
    BAR: 120, SLIM: 96,      // 60 dp and 48 dp (DEB-4270)
    RAIL: 144, RAIL_OPEN: 520, // B: 72 dp collapsed, 260 dp open
    HERO: 605,               // 56 % of 1080 (heroHeightPct)
    POSTER: [310, 464], LAND: [512, 288], CHAN: [448, 188],  // 155×232, 256×144, 224×94 dp
    TILE_GAP: 32, ROW_GAP: 72, // 16 dp, 36 dp
    SETTLE_MS: 170,          // focusDetailDelayMs
    CLOCK: '20:00',
    VIEWER: R.profiles[0],   // Eyð
    LIVE_POS: R.config.livetv.position   // 'after-continue': On now sits after Continue Watching
  };

  /* ---- the Home the server sends: its rows, in its order (the round redraws them, never picks them) */
  var byId = {}; R.rows.forEach(function (r) { byId[r.id] = r; });
  S.hero = R.hero.slice(0, 5);              // up to five rotating hero picks
  S.continueItems = byId['continue'].items;
  S.channels = R.studios;
  S.onNow = L.onNow().slice(0, 8);
  S.posterRows = ['new-movies', 'new-series', 'g-nordic', 'g-drama', 'g-action'].map(function (id) { return byId[id]; });
  S.synFor = R.synFor; S.genresFor = R.genresFor; S.grad = R.grad; S.initials = R.initials;

  /* the Movies grid: the films of the rows, once each */
  var seen = {}; S.films = [];
  ['new-movies', 'g-drama', 'g-action', 'g-scifi', 'g-docs'].forEach(function (id) {
    byId[id].items.forEach(function (t) { if (!seen[t.title]) { seen[t.title] = 1; S.films.push(t); } });
  });

  /* Coming Soon: only titles the brief's sets already hold */
  var known = {};
  S.hero.concat(S.continueItems).forEach(function (t) { known[t.title] = 1; });
  R.rows.forEach(function (r) { r.items.forEach(function (t) { known[t.title] = 1; }); });
  S.coming = R.upcomingByDay().map(function (d) {
    return { offset: d.offset, items: d.items.filter(function (it) { return known[it.title]; }) };
  }).filter(function (d) { return d.items.length; });

  /* ---- words: the shipped i18n wins; a key beside each. New strings are marked NEW. -------------- */
  var W = {
    en: {
      nav_home: 'Home', nav_movies: 'Movies', nav_series: 'Series', nav_discover: 'Discover', nav_my_list: 'My List',
      nav_search: 'Search', nav_profile: 'Profile', pm_switch: 'Switch profile', pm_my_list: 'My List', pm_settings: 'Settings',
      pm_sign_out: 'Sign out', play: 'Play', resume: 'Resume', more_info: 'More Info', row_continue: 'Continue Watching',
      on_now: 'On Now', see_all: 'See all', now_playing: 'Now playing', next_up: 'Next up',
      seg_coming: 'Coming Soon', seg_networks: 'Networks', seg_studios: 'Studios', seg_genres: 'Genres', seg_request: 'Request',
      min_left: '{n} min left', surprise: 'Surprise me',
      featured: 'Featured',                                   // NEW (C): the hero picks' row
      today: 'Today', tomorrow: 'Tomorrow',
      f_genre: 'Genre', f_year: 'Year', f_sort: 'Recently added'
    },
    da: { nav_home: 'Hjem', nav_movies: 'Film', nav_series: 'Serier', nav_discover: 'Opdag', nav_my_list: 'Min liste', nav_search: 'Søg',
      pm_switch: 'Skift profil', pm_settings: 'Indstillinger', pm_sign_out: 'Log ud', play: 'Afspil', resume: 'Fortsæt', more_info: 'Mere info',
      featured: 'Udvalgt' },
    fo: { nav_home: 'Heim', nav_movies: 'Filmar', nav_series: 'Seriur', nav_discover: 'Uppdaga', nav_my_list: 'Mín listi', nav_search: 'Leita',
      pm_switch: 'Skift vanga', pm_settings: 'Stillingar', pm_sign_out: 'Rita út', play: 'Spæl', resume: 'Halt fram', more_info: 'Meira kunning',
      featured: 'Úrval' }
  };
  S.W = W;
  S.t = function (k, a) {
    var s = W.en[k]; if (s == null) throw new Error('no string ' + k);
    if (a) Object.keys(a).forEach(function (x) { s = s.replace('{' + x + '}', a[x]); });
    return s;
  };

  /* weekday and month names, tabled (Chromium has no Faroese locale) */
  S.WD = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
  S.MO = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  S.dayLabel = function (offset) {
    if (offset === 0) return S.t('today');
    if (offset === 1) return S.t('tomorrow');
    var d = new Date(Date.now() + offset * 864e5);
    return S.WD[d.getUTCDay()].slice(0, 3) + ' ' + d.getUTCDate() + ' ' + S.MO[d.getUTCMonth()].slice(0, 3);
  };

  /* "S01E04 · 22 min left" → "S1 E4 · 22 min left" (the title page's code form) */
  S.epLine = function (s) { return String(s || '').replace(/S0?(\d+)E0?(\d+)/, 'S$1 E$2').replace('Next up', S.t('next_up')); };

  /* the skins this round draws: accent, focus colour (focusRing), dim accent (the #stage block) */
  S.SKIN = {
    aurora: { ac: '#7b6ef0', ring: '#8e82ff', dim: '#3c2c8a', onDim: '#ffffff', bg: '10,12,19' },
    noir:   { ac: '#f5b542', ring: '#ffcf6b', dim: '#7a5b1f', onDim: '#ffffff', bg: '8,8,7' }
  };

  window.HN = S;
})();
