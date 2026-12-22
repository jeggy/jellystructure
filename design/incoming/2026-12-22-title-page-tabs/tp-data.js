/* ================================================================================================
   tp-data.js — EVERY number and EVERY string this round draws, in one place.

   PROCESS.md: "Derive every number in every picture from one array." tp-kit.js (the TV and the
   computer) and tp-phone.js (the phone) carry no literal title, count, time or sentence; they read
   them from here, so the 25 frames on three surfaces cannot disagree about where a series is, what
   is left, or what a button is called.

   THE CORPUS IS READ, NOT COPIED. The frames load ../../ravilo/ravilo-data.js first, unchanged:
   Nordvest's seasons, episodes, overviews, air dates and progress, its cast, About, IMDb and next
   episode; Lundin og vinir's episode titles; Havets Hjarta's synopsis, IMDb, next episode and its
   generated episodes all come out of window.RAVILO. The corpus computes dates from "now", so every
   frames page pins Date.now to 2026-12-21 12:00 UTC before it loads (the same day round 1 drew).

   The brief's own values are exact: Cannery Lights, the sparse title, the viewer Eyð, the tracks,
   the one-season series (Lundin's Season 1 alone, 13 × 11 min, the first 5 watched, E6 at 30 %), the
   newest-first series (S03E05 unwatched, S03E04 watched), 14 seasons of 10 (1–13 watched, Season 14
   3 of 10 and shown), the cut synopsis, and the sparse film with nothing in any tab.
   Where the brief named nothing a value is marked CANVAS: it exists so a frame can be drawn and
   carries no requirement.
   ================================================================================================ */
(function () {
  'use strict';
  var R = window.RAVILO, S = {};
  function clone(o) { return JSON.parse(JSON.stringify(o)); }
  function mins(d) { return parseInt(d, 10); }
  function fromCorpus(item, n) {
    var out = [];
    for (var s = 0; s < n; s++) out.push(R.episodesFor(item, s).map(function (e) { return { n: e.n, title: e.title, mins: mins(e.dur), desc: e.desc, pct: e.pct, air: e.air }; }));
    return out;
  }
  function counts(t) {
    var total = 0, watched = 0;
    t.seasons.forEach(function (eps) { eps.forEach(function (e) { total++; if (e.pct >= 100) watched++; }); });
    t.total = total; t.watched = watched;
  }
  /* where the series resumes: the first episode in progress; else the first one not watched */
  function resumeOf(t) {
    var r = null;
    t.seasons.forEach(function (eps, si) { eps.forEach(function (e) { if (!r && e.pct > 0 && e.pct < 100) r = { season: si + 1, ep: e.n, title: e.title, left: Math.ceil(e.mins * (1 - e.pct / 100)), pct: e.pct }; }); });
    if (r) return r;
    t.seasons.forEach(function (eps, si) { eps.forEach(function (e) { if (!r && e.pct < 100) r = { season: si + 1, ep: e.n, title: e.title, left: null, pct: 0, fresh: true }; }); });
    return r;
  }

  /* ---- Nordvest: the corpus, unchanged ---------------------------------------------------------- */
  var NV = { title: 'Nordvest', kind: 'series', year: 2023 };
  var nx = R.nextAiringFor(NV), ab = R.aboutFor(NV), im = R.imdbFor(NV);
  S.SERIES = {
    id: 'series', pic: 'series', kind: 'series', name: 'Nordvest', year: 2023, age: '16',
    genres: ['Crime', 'Drama', 'Mystery'], imdb: im.rating,
    synopsis: 'In a fog-bound Faroese fishing town, a detective returns home to a death that reopens a buried family secret.',
    logo: { kind: 'word', parts: ['NORD', 'VEST'] },
    seasons: fromCorpus(NV, R.seasonsFor(NV)),
    next: { season: nx.season, ep: nx.ep, title: nx.title, date: nx.date },
    trailer: true, inCW: true, inList: false, audio: true, subs: true
  };
  counts(S.SERIES); S.SERIES.resume = resumeOf(S.SERIES);      /* 14 and 10; S02E03 Djúpið, 45 % of 58 min → 32 min left */
  S.SERIES.cast = R.castFor(NV).map(function (p) { return { n: p.n, r: p.r }; });
  S.SERIES.about = [
    ['about.runtime', { key: 'about_per_episode', n: ab.runtime }], ['about.first_aired', ab.aired], ['about.director', ab.director],
    ['about.network', ab.network], ['about.country', ab.country], ['about.original_language', ab.lang],
    ['about.seasons', S.SERIES.seasons.length + ' · ' + S.SERIES.total + ' episodes'], ['about.in_library_since', ab.added]
  ];
  S.SERIES.related = R.relatedFor ? null : null;   /* More Like This: S.RELATED below, as round 1 */

  /* state 12: Nordvest with the brief's long synopsis, which the hero cuts at two lines */
  S.CUT = clone(S.SERIES); S.CUT.id = 'cut';
  S.CUT.synopsis = 'In a fog-bound Faroese fishing town, a detective returns home to a death that reopens a buried family secret. As the harbour freezes over, the case pulls in the salmon farm the town lives on, a prosecutor from Copenhagen, and the father she thought the sea had taken.';
  S.CUT.synCut = true;

  /* state 15: the same series, every episode watched (R343 FR-1) */
  S.FINISHED = clone(S.SERIES); S.FINISHED.id = 'finished';
  S.FINISHED.seasons.forEach(function (eps) { eps.forEach(function (e) { e.pct = 100; }); });
  counts(S.FINISHED); S.FINISHED.resume = null; S.FINISHED.finished = true; S.FINISHED.inCW = false;

  /* ---- Lundin og vinir: Season 1 alone (state 8) ------------------------------------------------ */
  var LV = { title: 'Lundin og vinir', kind: 'series', year: 2021 }, lv = fromCorpus(LV, 1)[0];
  lv.forEach(function (e, i) { e.pct = i < 5 ? 100 : i === 5 ? 30 : 0; });
  var lvAir = function (s, i) { return new Date(Date.UTC(2020 + s, 8, 6 + i * 7)).toISOString().slice(0, 10); };  /* CANVAS: weekly air dates */
  lv.forEach(function (e, i) { e.air = lvAir(1, i); });
  S.ONE = {
    id: 'one', pic: 'kids', kind: 'series', name: 'Lundin og vinir', year: 2021, age: 'G',
    genres: ['Animation', 'Kids'], imdb: null, logo: null,
    synopsis: 'Lundin the puffin and her friends on the bird cliff learn something new with every tide — a gentle animated series for the smallest viewers.',
    seasons: [lv], next: null, trailer: false, inCW: true, inList: false, audio: true, subs: true,
    cast: R.castFor(LV).map(function (p) { return { n: p.n, r: p.r }; }), about: []
  };
  counts(S.ONE); S.ONE.resume = resumeOf(S.ONE);                  /* 5 of 13; S01E06 at 30 % of 11 → 8 min left */

  /* ---- Lundin og vinir drawn with 14 seasons of 10 (state 18) ----------------------------------- */
  S.FOURTEEN = clone(S.ONE); S.FOURTEEN.id = 'fourteen';
  S.FOURTEEN.seasons = [];
  var lv3 = fromCorpus(LV, 3);
  for (var s = 1; s <= 14; s++) {
    /* CANVAS: the corpus names 3 seasons; seasons 4–14 reuse its titles in turn */
    var src = lv3[(s - 1) % 3].slice(0, 10);
    S.FOURTEEN.seasons.push(src.map(function (e, i) { var c = clone(e); c.air = lvAir(s, i); c.pct = s < 14 ? 100 : (i < 3 ? 100 : 0); return c; }));
  }
  S.FOURTEEN.inCW = false;
  counts(S.FOURTEEN); S.FOURTEEN.resume = resumeOf(S.FOURTEEN);  /* 133 of 140; Play · S14E04 */

  /* ---- Havets Hjarta, newest first (state 16) --------------------------------------------------- */
  var HH = { title: 'Havets Hjarta', kind: 'series', year: 2022 };
  /* the corpus' Upcoming list has S03E06 Brotsjór two days out at 21:00; its nextAiringFor() draws a
     different, later day, which would put S03E05 in the future — the Upcoming entry wins */
  var hup = R.upcoming.filter(function (u) { return u.title === 'Havets Hjarta' && u.ep === 'S03E06'; })[0];
  /* its date is built from new Date(), which the pinned Date.now does not reach: take its offset only */
  var hnx = { season: 3, ep: 6, title: hup.epTitle, date: new Date(Date.now() + hup.offset * 864e5).toISOString().slice(0, 10) };
  var hh = fromCorpus(HH, 2);
  /* Season 3 runs to E5 (the brief's newest); the corpus' next airing is S03E06. Its episodes are the
     corpus' own generated ones; its air dates step back a week at a time from S03E06's, at the
     corpus' 21:00. Only S03E04 is watched (the brief names nothing else watched). */
  var s3 = R.episodesFor(HH, 1).slice(0, 5).map(function (e) { return { n: e.n, title: e.title, mins: mins(e.dur), desc: e.desc, pct: 0, air: '' }; });
  function back(iso, w) { var d = new Date(iso + 'T12:00:00Z'); d.setUTCDate(d.getUTCDate() - 7 * w); return d.toISOString().slice(0, 10); }
  s3.forEach(function (e) { e.air = back(hnx.date, 6 - e.n); e.time = hup.time; e.pct = e.n === 4 ? 100 : 0; });
  hh.forEach(function (eps) { eps.forEach(function (e) { e.pct = 0; }); });
  S.NEWEST = {
    id: 'newest', pic: 'sea', kind: 'series', name: 'Havets Hjarta', year: 2022, age: '12',
    genres: ['Drama', 'Family'], imdb: R.imdbFor(HH).rating, logo: null,
    synopsis: R.synFor(HH) || null,
    seasons: [hh[0], hh[1], s3], newestFirst: true,
    next: { season: hnx.season, ep: hnx.ep, title: hnx.title, date: hnx.date },
    trailer: !!R.trailerFor(HH), inCW: false, inList: true, audio: true, subs: true,
    cast: R.castFor(HH).map(function (p) { return { n: p.n, r: p.r }; }), about: []
  };
  counts(S.NEWEST);
  S.NEWEST.resume = { season: 3, ep: 5, title: s3[4].title, fresh: true, newest: true };

  /* ---- the film: the brief's, every value ------------------------------------------------------ */
  S.FILM = {
    id: 'film', pic: 'film', kind: 'film', name: 'Cannery Lights', year: 2019, age: '12',
    genres: ['Drama', 'Mystery'], quality: '4K HDR', imdb: 7.1,
    dur: 112, at: 41 * 60 + 12,
    synopsis: 'The night shift at a harbour cannery keeps the lights on for a boat that is three days late.',
    logo: { kind: 'stack', parts: ['CANNERY', 'LIGHTS'] },
    cast: [{ n: 'Ragna Dam', r: 'Night foreman' }, { n: 'Jóan Lið', r: 'Skipper' }, { n: 'Marta Hólm', r: 'Inspector' }, { n: 'Símun Vág', r: 'Deckhand' }],
    about: [['about.runtime', { key: 'hm', h: 1, m: 52 }], ['about.released', '2019']],
    trailer: true, inCW: true, inList: false, audio: true, subs: true, related: true
  };
  S.FILM.left = Math.ceil(S.FILM.dur - S.FILM.at / 60);            /* 71 */

  /* ---- the sparse film: a long name, a year, a runtime ------------------------------------------ */
  /* (17a) with related titles and nothing else: one tab */
  S.SPARSE = {
    id: 'sparse', pic: 'sparse', kind: 'film', name: 'Tað langa summarið á Norðurlandinum', year: 2021,
    dur: 94, at: 0, genres: [], logo: null, synopsis: null, trailer: false, inCW: false, inList: false,
    cast: [], about: [], audio: false, subs: false, related: true
  };
  /* (17b) the brief's: no related titles, no cast, no About values — no tab at all */
  S.BARE = clone(S.SPARSE); S.BARE.id = 'bare'; S.BARE.related = false;

  /* tracks, the viewer, related */
  S.AUDIO = [{ label: 'Føroyskt', cc: 'fo' }, { label: 'English', cc: 'gb' }];
  S.SUBS = [{ label: 'Dansk', cc: 'dk' }, { label: 'English', cc: 'gb' }, { label: 'English', cc: 'gb', sdh: true }];
  S.VIEWER = 'Eyð';
  S.CLOCK = '21:14';                                               /* CANVAS: the player round's evening */
  S.RELATED = ['Havets Hjarta', 'Frostbarn', 'Tórshavn 1918', 'Den Sidste Vinter', 'Mýrin', 'Kalkverket', 'Brúgvin'];
  S.grad = R.grad; S.initials = R.initials;
  S.HOST = 'example.net';

  /* ---- dates: tabled names (PROCESS.md: Chromium has no Faroese locale) -------------------------- */
  S.MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  S.MON = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];     /* month.* */
  S.WD = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];                                         /* wd.abbr.* */
  function ymd(iso) { var p = iso.split('-'); return { y: +p[0], m: +p[1], d: +p[2] }; }
  S.longDate = function (iso) { var x = ymd(iso); return S.MONTHS[x.m - 1] + ' ' + x.d + ', ' + x.y; };   /* date.month_day_year */
  S.dayMonth = function (iso) { var x = ymd(iso); return x.d + ' ' + S.MONTHS[x.m - 1]; };                /* date.day_month */
  S.aboutDate = function (iso) { var x = ymd(iso); return x.d + ' ' + S.MONTHS[x.m - 1] + ' ' + x.y; };   /* about.date */
  /* newest first (DEB-2916 FR-9): date.weekday_day_month, then time.hour_minute */
  S.when = function (e) {
    var x = ymd(e.air), wd = S.WD[new Date(Date.UTC(x.y, x.m - 1, x.d)).getUTCDay()];
    return wd + ' ' + x.d + ' ' + S.MON[x.m - 1] + (e.time ? ' · ' + e.time : '');
  };

  /* ================================================================================================
     STRINGS — `shipped`: the key is in i18n/*.json today and da/fo here ARE the shipped values.
               `new`: FR-16's draft (the spec's table); a native speaker checks da and fo.
     ================================================================================================ */
  S.STR = {
    play:          { src: 'shipped', key: 'action.play', en: 'Play', da: 'Afspil', fo: 'Spæl' },
    resume:        { src: 'shipped', key: 'action.resume', en: 'Resume', da: 'Fortsæt', fo: 'Halt fram' },
    resume_left:   { src: 'shipped', key: 'action.resume_mins_left', en: '{resume} · {n} min left', da: '{resume} · {n} min tilbage', fo: '{resume} · {n} min eftir' },
    start_over:    { src: 'shipped', key: 'detail.start_over', en: 'Start over', da: 'Start forfra', fo: 'Byrja av nýggjum' },
    play_newest:   { src: 'shipped', key: 'detail.play_newest', en: 'Play newest', da: 'Afspil nyeste', fo: 'Spæl nýggjasta' },
    another:       { src: 'shipped', key: 'detail.another', en: 'Another one', da: 'En mere', fo: 'Eitt annað' },
    my_list:       { src: 'shipped', key: 'nav.my_list', en: 'My List', da: 'Min liste', fo: 'Mín listi' },
    trailer:       { src: 'shipped', key: 'action.trailer', en: 'Trailer', da: 'Trailer', fo: 'Trailer' },
    more:          { src: 'shipped', key: 'action.more', en: 'More', da: 'Mere', fo: 'Meira' },
    mark_watched:  { src: 'shipped', key: 'action.mark_watched', en: 'Mark Watched', da: 'Marker som set', fo: 'Merk sum sætt' },
    watched:       { src: 'shipped', key: 'action.watched', en: 'Watched', da: 'Set', fo: 'Sætt' },
    cw_remove:     { src: 'shipped', key: 'action.continue_remove', en: 'Remove from Continue Watching', da: 'Fjern fra Fortsæt med at se', fo: 'Tak burtur úr Halt fram at síggja' },
    surprise:      { src: 'shipped', key: 'detail.kicker_surprise', en: 'SURPRISE', da: 'OVERRASKELSE', fo: 'YVIRRASKAN' },
    genres:        { src: 'shipped', key: 'detail.genres', en: 'Genres', da: 'Genrer', fo: 'Sjangrur' },
    audio:         { src: 'shipped', key: 'session.audio', en: 'Audio', da: 'Lyd', fo: 'Ljóð' },
    subtitles:     { src: 'shipped', key: 'browse.facet.subtitles', en: 'Subtitles', da: 'Undertekster', fo: 'Undirtekstir' },
    ep_watched:    { src: 'shipped', key: 'detail.episodes_watched', en: '{watched} of {total} episodes watched', da: '{watched} af {total} afsnit set', fo: '{watched} av {total} pørtum sæddir' },
    all_watched:   { src: 'shipped', key: 'detail.all_watched', en: 'All {n} episodes watched', da: 'Alle {n} afsnit set', fo: 'Allir {n} partar sæddir' },
    next_ep:       { src: 'shipped', key: 'sonarr.next_ep', en: 'Next episode', da: 'Næste afsnit', fo: 'Næsti partur' },
    episodes:      { src: 'shipped', key: 'detail.episodes', en: 'Episodes', da: 'Episoder', fo: 'Partar' },
    shuffle:       { src: 'shipped', key: 'detail.shuffle', en: 'Shuffle', da: 'Bland', fo: 'Blanda' },
    up_next:       { src: 'shipped', key: 'player.up_next', en: 'UP NEXT', da: 'NÆSTE', fo: 'NÆSTI' },
    about:         { src: 'shipped', key: 'about.title', en: 'About', da: 'Om', fo: 'Um' },
    cast:          { src: 'shipped', key: 'detail.cast', en: 'Cast & Crew', da: 'Medvirkende', fo: 'Leikarar og framleiðsla' },
    related:       { src: 'shipped', key: 'section.related', en: 'More Like This', da: 'Mere som dette', fo: 'Meira líkt hesum' },
    newest_first:  { src: 'shipped', key: 'browse.sort.newest', en: 'Newest first', da: 'Nyeste først', fo: 'Nýggjast fyrst' },
    newest_a11y:   { src: 'shipped', key: 'detail.newest_first_a11y', en: 'Newest first — this series lists its newest episode first', da: 'Nyeste først — denne serie viser det nyeste afsnit først', fo: 'Nýggjast fyrst — henda røðin vísir nýggjasta partin fyrst' },
    new_episode:   { src: 'shipped', key: 'up.new_episode', en: 'New Episode', da: 'Ny episode', fo: 'Nýggjur partur' },
    badge_new:     { src: 'shipped', key: 'tile.badge_new', en: 'NEW', da: 'NY', fo: 'NÝTT' },
    'about.runtime':           { src: 'shipped', key: 'about.runtime', en: 'Runtime', da: 'Spilletid', fo: 'Longd' },
    'about.first_aired':       { src: 'shipped', key: 'about.first_aired', en: 'First aired' },
    'about.released':          { src: 'shipped', key: 'about.released', en: 'Released' },
    'about.director':          { src: 'shipped', key: 'about.director', en: 'Director' },
    'about.network':           { src: 'shipped', key: 'about.network', en: 'Network' },
    'about.country':           { src: 'shipped', key: 'about.country', en: 'Country' },
    'about.original_language': { src: 'shipped', key: 'about.original_language', en: 'Original language' },
    'about.seasons':           { src: 'shipped', key: 'about.seasons', en: 'Seasons' },
    'about.in_library_since':  { src: 'shipped', key: 'about.in_library_since', en: 'In your library since' },
    about_per_episode: { src: 'shipped', key: 'about.per_episode', en: '{min} min per episode' },
    hm:            { src: 'shipped', key: 'migrate.timeHourMin', en: '{h} h {m} min', da: '{h} t {m} min', fo: '{h} t {m} min' },
    min:           { src: 'shipped', key: 'up.runtime_min', en: '{n} min', da: '{n} min', fo: '{n} min' },
    nav_home:      { src: 'shipped', key: 'nav.home', en: 'Home', da: 'Hjem', fo: 'Heim' },
    nav_movies:    { src: 'shipped', key: 'nav.movies', en: 'Movies', da: 'Film', fo: 'Filmar' },
    nav_series:    { src: 'shipped', key: 'nav.series', en: 'Series', da: 'Serier', fo: 'Seriur' },
    nav_search:    { src: 'shipped', key: 'nav.search', en: 'Search', da: 'Søg', fo: 'Leita' },

    /* ---- FR-16's table: new keys, drafts ------------------------------------------------------- */
    resume_ep:     { src: 'new', key: 'detail.resume_episode', en: '{resume} · {code} · {n} min left', da: '{resume} · {code} · {n} min tilbage', fo: '{resume} · {code} · {n} min eftir' },
    n_seasons:     { src: 'new', key: 'detail.n_seasons', en: '{n} seasons', da: '{n} sæsoner', fo: '{n} sesongir', one: { en: '1 season', da: '1 sæson', fo: '1 sesong' } },
    season_n:      { src: 'new', key: 'detail.season_n', en: 'Season {n}', da: 'Sæson {n}', fo: 'Sesong {n}' },
    season_watched:{ src: 'new', key: 'detail.season_watched', en: '{w} of {n} watched', da: '{w} af {n} set', fo: '{w} av {n} sædd' },
    details:       { src: 'new', key: 'detail.details', en: 'Details', da: 'Detaljer', fo: 'Smálutir' },
    coming:        { src: 'new', key: 'detail.coming_on', en: 'Coming {date}', da: 'Kommer {date}', fo: 'Kemur {date}' },
    in_list:       { src: 'new', key: 'detail.in_my_list', en: 'In My List', da: 'På min liste', fo: 'Í mínum lista' },
    mark_unwatched:{ src: 'new', key: 'action.mark_unwatched', en: 'Mark Unwatched', da: 'Marker som ikke set', fo: 'Merk sum ikki sætt' },
    sdh:           { src: 'new', key: 'player.badge_sdh', en: 'SDH', da: 'SDH', fo: 'SDH' }
  };

  S.LANG = 'en';
  S.t = function (name, vars) {
    var r = S.STR[name];
    if (!r) return '«' + name + '»';
    var s = r[S.LANG] || r.en;
    if (r.one && vars && vars.n === 1) s = r.one[S.LANG] || r.one.en;
    if (vars) for (var k in vars) s = s.split('{' + k + '}').join(vars[k]);
    return s;
  };
  S.val = function (v) {
    if (v && typeof v === 'object') {
      if (v.key === 'hm') return S.t('hm', { h: v.h, m: v.m });
      if (v.key === 'about_per_episode') return S.t('about_per_episode', { min: v.n });
    }
    if (typeof v === 'string' && /^\d{4}-\d\d-\d\d$/.test(v)) return S.aboutDate(v);
    return v;
  };
  /* the house's episode code, S02E03 (R346 FR-5) — episodeCode */
  S.code = function (s, e) { return 'S' + (s < 10 ? '0' : '') + s + 'E' + (e < 10 ? '0' : '') + e; };

  window.TP = S;
})();
