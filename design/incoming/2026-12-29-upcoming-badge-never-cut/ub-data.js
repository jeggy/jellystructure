/* ================================================================================================
   ub-data.js — the upcoming-episode badge, never cut off. Every value a picture in this round shows
   comes from here: the surfaces (measured from Tile.kt and screen.css), the themes, the strings, the
   states, the options, the stand-ins and the frames. ub-kit.js builds; this file decides.

   Loads after ../../ravilo/ravilo-data.js (window.RAVILO — the stand-in corpus, reused as it is).

   UNITS. Everything is in dp, as the Kotlin writes it, and drawn as CSS px. A frame carries `zoom: 2`,
   so a TV frame (960 × 540 dp) renders as the 1920 × 1080 stage and 1 dp is 2 PNG px everywhere.
   Samsung's screen.css is written in stage px; its numbers are halved here and the source px is in the
   comment beside each one.
   ================================================================================================ */
(function () {
  'use strict';
  var R = window.RAVILO, S = {};

  /* ---- themes (theme/Colors.kt). onAccent is the ink the house rule picks for a label on `accent`
     (SKILL-house.md, Contrast: "a label on an accent fill picks its ink per fill"). The shipped badge
     writes Color.White on every theme — see the REPORT's contrast table. */
  S.THEMES = {
    aurora: { bg: '#0a0c13', surface: '#161a28', sv: '#1b2031', accent: '#7b6ef0', acc2: '#3fb6f5', onAccent: '#ffffff', text: '#f3f4fb', soft: '#aeb4cb', dim: '#6b7290', ring: '#8e82ff', glow: 'rgba(123,110,240,.55)', progBg: 'rgba(123,110,240,.2)', progFill: '#7b6ef0', r: 12 },
    noir:   { bg: '#080807', surface: '#16140f', sv: '#1f1c15', accent: '#f5b542', acc2: '#e0792f', onAccent: '#08070a', text: '#f7f3ea', soft: '#c7bfae', dim: '#807868', ring: '#ffcf6b', glow: 'rgba(255,207,107,.5)', progBg: 'rgba(245,181,66,.2)', progFill: '#f5b542', r: 6 }
  };
  S.WATCHED = '#2dd49a';          /* badgeWatched, every TV theme */
  S.MARK_FILL = '#f3f4fb';        /* DownloadedMark.kt MarkFill */
  S.MARK_INK = '#0a0c13';         /* DownloadedMark.kt MarkInk */

  /* ---- the four surfaces -------------------------------------------------------------------------
     w × h       the poster (Tile.kt POSTER_W/H, DESK_POSTER_W/H, PhoneTitleLists PHONE_POSTER_W; screen.css
                 .home-tile 310 × 464 px)
     lw × lh     the landscape tile Continue Watching draws (HomeScreen.kt:401 — Continue is always
                 LANDSCAPE): Tile.kt LANDSCAPE_W/H, DESK_LANDSCAPE_W/H; the phone's Home rows use the TV
                 sizes (tileSize() is the desktop's or the TV's); screen.css .tile-landscape 512 × 288 px
     sp          the badge text (CornerBadgeContent: 11 sp on the TV, 10 sp elsewhere; screen.css 20 px)
     r           tile radius (aurora tileRadius 12 dp; screen.css .tile-art 24 px)
     inset/gap   the corner row (Tile.kt: padding 8 dp, spacedBy 6 dp; screen.css 16 px, separate anchors)
     tick        the ✓ disc (24 dp; screen.css 48 px)
     maxPct      screen.css .tile-badge max-width: 70 % (Samsung only)
     dot         the 5 dp white dot (Tile.kt); screen.css draws none
     qEnd        screen.css puts the quality badge bottom-RIGHT (Tile.kt bottom-start)
     cap         the title under the poster: size, weight, colour role */
  S.SURF = {
    tv:      { name: 'Android TV', note: '1 dp = 2 stage px', w: 155, h: 232, lw: 256, lh: 144, sp: 11, r: 12, inset: 8, gap: 6, tick: 24, dot: true, capSp: 18, capW: 500, capRole: 'soft', subSp: 14 },
    desk:    { name: 'Mac · Linux · web', note: 'desktop layout', w: 138, h: 207, lw: 236, lh: 133, sp: 10, r: 12, inset: 8, gap: 6, tick: 24, dot: true, capSp: 13, capW: 600, capRole: 'text', subSp: 12 },
    phone:   { name: 'Phone grid', note: 'PhoneTitleLists, 3 across', w: 116, h: 174, lw: 256, lh: 144, sp: 10, r: 12, inset: 8, gap: 6, tick: 24, dot: true, capSp: 13, capW: 500, capRole: 'soft', subSp: 12, dl: true },
    samsung: { name: 'Samsung (Tizen)', note: 'screen.css, stage px ÷ 2', w: 155, h: 232, lw: 256, lh: 144, sp: 10, r: 12, inset: 8, gap: 6, tick: 24, dot: false, maxPct: 70, qEnd: true, capSp: 18, capW: 600, capRole: 'text', subSp: 14 }
  };
  S.SURF_ORDER = ['tv', 'desk', 'phone', 'samsung'];
  /* the TV's Compact content size (Models.kt UiDensity.COMPACT tileScale 0.82) scales the poster and not
     the badge, so the narrowest TV case is narrower than the brief's table: measured in the width frame */
  S.TILE_SCALES = { compact: 0.82, cozy: 0.91, comfortable: 1 };

  /* ---- the strings (i18n/*.json wins). tile.badge_upcoming = `{when} • {label}` in en, da and fo;
     date.day_month = `{day} {month}` (en) / `{day}. {month}` (da, fo); wd.abbr.* and month.* as shipped.
     `Skjótt` is fo tile.badge_soon's word (`Skjótt • {label}`). A daily show's season is the year. */
  S.STRINGS = [
    { id: 'fo-weekday', lang: 'fo', when: 'Ley', code: 'S01E01', what: 'fo weekday' },
    { id: 'fo-date', lang: 'fo', when: '22. Des', code: 'S38E14', what: 'fo date' },
    { id: 'fo-soon', lang: 'fo', when: 'Skjótt', code: 'S12E104', what: 'fo soon, three-digit episode' },
    { id: 'fo-daily', lang: 'fo', when: '22. Des', code: 'S2026E145', what: 'fo date, daily show' },
    { id: 'en-weekday', lang: 'en', when: 'Thu', code: 'S01E07', what: 'en weekday' }
  ];
  S.EXTRA_STRINGS = [
    { lang: 'da', when: 'Lør', code: 'S38E14' }, { lang: 'da', when: 'Snart', code: 'S12E104' }, { lang: 'en', when: '12 Nov', code: 'S03E01' },
    { lang: 'en', when: 'Soon', code: 'S01E21' }, { lang: 'da', when: '22. Feb', code: 'S38E14' }, { lang: 'en', when: '22 Dec', code: 'S2026E145' },
    { lang: 'fo', when: '28. Des', code: 'S2026E366' }, { lang: 'fo', when: '28. Des', code: 'S2028E388' }   /* a daily show's last day of a year; the widest digits */
  ];
  S.EPISODE_BADGE = 'S17:E8';     /* Continue's episode badge, as the brief writes it */
  S.QUALITY = '4K HDR';
  S.NEW = { en: 'NEW', da: 'NY', fo: 'NÝTT' };

  /* ---- the states: the sheet's columns ----------------------------------------------------------- */
  S.STATES = [
    { id: 'only', name: 'Upcoming only' },
    { id: 'tick', name: 'Upcoming + ✓', watched: true },
    { id: 'prog', name: 'Upcoming + progress', pct: 40 },
    { id: 'qual', name: 'Upcoming + 4K HDR', quality: true },
    { id: 'cont', name: 'Continue (S17:E8 + upcoming)', cont: true, pct: 62 },
    { id: 'dl', name: 'Upcoming + ✓ + downloaded', watched: true, dl: true, phoneOnly: true }
  ];

  /* ---- the options ----------------------------------------------------------------------------------
     place   where the upcoming badge sits;  wrap   'never' (today: one line, ellipsis) · 'fit' (one line
     when it fits, else the day over the code and the separator goes) · 'always' (the day over the code,
     every time);  tick   where the ✓ goes;  padX   the pill's padding across (Tile.kt today: 6 dp) */
  S.OPTIONS = [
    { id: 'today', name: 'Today', place: 'row', wrap: 'never', tick: 'top', line: 'What ships: one row, the top-end badge keeps its width, the upcoming badge ellipsizes.' },
    { id: 'a', name: 'A · Its own line', place: 'line', wrap: 'fit', tick: 'bottom', line: 'The badge takes the whole top width; the ✓ moves to bottom-end. Where even the whole width is too narrow, it has to break as B does.' },
    { id: 'b', name: 'B · Two lines when needed', place: 'row', wrap: 'fit', tick: 'top', line: 'The ✓ keeps its corner. One line where it fits; where it does not, the day goes over the code and the separator goes.' },
    { id: 'c', name: 'C · A ribbon across the foot', place: 'ribbon', wrap: 'fit', tick: 'top', line: 'A full-width accent strip just above the progress bar; the top corners keep ✓, NEW and Continue\'s badge. Breaks as B does where the width is too narrow.' },
    { id: 'd', name: 'D · The stacked tag', place: 'row', wrap: 'always', tick: 'top', padX: 4, line: 'Always the day over the code, at the size it is today; no separator, no measuring, one shape on every surface. The ✓ keeps its corner. The pill\'s padding across is 4 dp, not 6, so a daily show\'s widest code holds beside the ✓ on the phone.' }
  ];
  S.RECOMMENDED = 'd';

  /* ---- stand-ins: the corpus (fo-data.js of the newest kit), and two posters that test the badge ---- */
  S.NEAR_WHITE = 'linear-gradient(160deg, #f6f4ee 0%, #ebe7dd 60%, #ddd8cc 100%)';
  S.NEAR_BLACK = 'linear-gradient(160deg, #0c0d10 0%, #08090b 60%, #050607 100%)';
  S.art = function (t) { return t === 'Glasberget' ? S.NEAR_WHITE : t === 'Phantom Circuit' ? S.NEAR_BLACK : R.grad(t); };
  S.light = function (t) { return t === 'Glasberget'; };
  S.VIEWER = R.profiles[0];       /* Eyð, fo */
  S.HOST = 'jf.example.net';
  S.ROW_TITLE = { en: 'Newly Added Series', da: 'Nye serier', fo: 'Nýggjar seriur' };   /* row.new_series */
  S.CONT_TITLE = { en: 'Continue Watching', da: 'Fortsæt med at se', fo: 'Hald fram at hyggja' };
  S.YEARS = { 'Arvur': 2023, 'Glasberget': 2024, 'Frostbarn': 2024, 'Phantom Circuit': 2023, 'Nordvest': 2023, 'Havets Fólk': 2021, 'Jarnvegur': 2022, 'Fjollerne í Nord': 2020, 'Havets Hjarta': 2022 };
  S.SHEET_TITLE = 'Arvur';        /* the poster every sheet cell draws on, except the two edge rows below */
  /* the Home row: eight series, two with ✓ + upcoming, three with upcoming only, one in focus. Index 0 is
     the near-white poster, index 3 the near-black one; index 1 is in focus. */
  S.ROW = [
    { t: 'Glasberget', up: 0 },
    { t: 'Arvur', up: 1, watched: true },
    { t: 'Nordvest', up: 2, watched: true },
    { t: 'Phantom Circuit', up: 3 },
    { t: 'Havets Fólk', str: { lang: 'fo', when: 'Hós', code: 'S03E02' } },
    { t: 'Frostbarn', isNew: true },
    { t: 'Jarnvegur' },
    { t: 'Fjollerne í Nord' }
  ];
  S.ROW_FOCUS = 1;
  S.CONTINUE = [ { t: 'Havets Hjarta', ep: 'S2:E1', pct: 12 }, { t: 'Nordvest', ep: 'S2:E3', pct: 45 }, { t: 'Arvur', ep: 'S1:E2', pct: 30 }, { t: 'Frostbarn', ep: 'S1:E5', pct: 70 } ];

  /* ---- the frames. id = the PNG's name after the round prefix `ub-` ----------------------------- */
  S.FRAMES = [];
  function F(set, id, o) { var x = { set: set, id: id }; Object.keys(o).forEach(function (k) { x[k] = o[k]; }); S.FRAMES.push(x); }
  F('compare', 'compare-longest-string', { kind: 'compare' });
  F('widths', 'widths-measured', { kind: 'widths' });
  S.OPTIONS.forEach(function (op) {
    S.SURF_ORDER.forEach(function (sf) { F('sheet', op.id + '-sheet-' + sf, { kind: 'sheet', opt: op.id, surf: sf }); });
    F('tv', op.id + '-tv-row-aurora', { kind: 'tvrow', opt: op.id, skin: 'aurora' });
  });
  F('tv', S.RECOMMENDED + '-tv-row-noir', { kind: 'tvrow', opt: S.RECOMMENDED, skin: 'noir' });
  F('phone', S.RECOMMENDED + '-phone-grid', { kind: 'phone', opt: S.RECOMMENDED, skin: 'aurora' });
  F('mac', S.RECOMMENDED + '-mac-row', { kind: 'mac', opt: S.RECOMMENDED, skin: 'aurora' });
  F('phone', 'today-phone-grid', { kind: 'phone', opt: 'today', skin: 'aurora' });

  window.UB = S;
})();
