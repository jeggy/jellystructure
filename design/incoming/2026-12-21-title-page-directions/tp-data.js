/* ================================================================================================
   tp-data.js — EVERY number and EVERY string this round draws, in one place.

   PROCESS.md: "Derive every number in every picture from one array." tp-kit.js carries no literal
   title, count, time or sentence; it reads them from here, so the today frames and the three
   directions cannot disagree about where the series is, what is left, or what a button is called.

   THE CORPUS IS READ, NOT COPIED. frames.html loads ../../ravilo/ravilo-data.js first, unchanged, and
   Nordvest's seasons, episode titles, overviews, air dates and progress, its cast, its About facts,
   its IMDb rating and its next episode come out of window.RAVILO here. The corpus computes two dates
   from "now" (the next air date and "In your library since"), so frames.html pins Date.now to
   2026-12-21 12:00 UTC before it loads: every render draws the same day.

   Everything else is the brief's, exactly: the synopsis, the film (Cannery Lights, its age rating,
   genres, 4K HDR, IMDb 7.1, cast, the 0:41:12 resume), the sparse title, the viewer, the tracks.
   Where the brief named nothing a value is marked CANVAS: it exists so a frame can be drawn and
   carries no requirement.
   ================================================================================================ */
(function () {
  'use strict';
  var R = window.RAVILO, S = {};

  /* ---- the series: the corpus, unchanged ------------------------------------------------------- */
  var NV = { title: 'Nordvest', kind: 'series', year: 2023 };
  function mins(d) { return parseInt(d, 10); }
  var seasons = [];
  for (var s = 0; s < R.seasonsFor(NV); s++) {
    seasons.push(R.episodesFor(NV, s).map(function (e) {
      return { n: e.n, title: e.title, mins: mins(e.dur), desc: e.desc, pct: e.pct, air: e.air };
    }));
  }
  var total = 0, watched = 0;
  seasons.forEach(function (eps) { eps.forEach(function (e) { total++; if (e.pct >= 100) watched++; }); });
  var resume = null;
  seasons.forEach(function (eps, si) { eps.forEach(function (e) { if (!resume && e.pct > 0 && e.pct < 100) resume = { season: si + 1, ep: e.n, title: e.title, left: Math.round(e.mins * (1 - e.pct / 100)), pct: e.pct }; }); });
  var nx = R.nextAiringFor(NV), ab = R.aboutFor(NV), im = R.imdbFor(NV);

  S.SERIES = {
    id: 'series', kind: 'series', name: 'Nordvest', year: 2023, age: '16',
    genres: ['Crime', 'Drama', 'Mystery'],
    imdb: im.rating,
    synopsis: 'In a fog-bound Faroese fishing town, a detective returns home to a death that reopens a buried family secret.',
    logo: { kind: 'word', parts: ['NORD', 'VEST'] },     /* the player round's light wordmark stand-in */
    colour: '#5b8def',
    seasons: seasons, total: total, watched: watched,  /* 14 and 10, from the corpus */
    resume: resume,                                    /* S2 E3 Djúpið, 45 % of 58 min → 32 min left */
    next: { season: nx.season, ep: nx.ep, title: nx.title, date: nx.date },
    trailer: true, inCW: true, inList: false,
    audio: 'AUDIO', subs: 'SUBS'
  };
  S.SERIES.cast = (function () {
    /* CAST['Nordvest'] in the corpus, through its own castFor */
    return R.castFor(NV).map(function (p) { return { n: p.n, r: p.r }; });
  })();
  S.SERIES.about = [
    ['about.runtime', S_per(ab.runtime)],
    ['about.first_aired', ab.aired],
    ['about.director', ab.director],
    ['about.network', ab.network],
    ['about.country', ab.country],
    ['about.original_language', ab.lang],
    ['about.seasons', seasons.length + ' · ' + total + ' episodes'],
    ['about.in_library_since', ab.added]
  ];
  function S_per(m) { return { key: 'about_per_episode', n: m }; }

  /* The finished series (state 9): the same series, every episode watched (R343 FR-2). */
  S.FINISHED = clone(S.SERIES);
  S.FINISHED.id = 'finished';
  S.FINISHED.seasons = seasons.map(function (eps) { return eps.map(function (e) { var c = clone(e); c.pct = 100; return c; }); });
  S.FINISHED.watched = total; S.FINISHED.resume = null; S.FINISHED.finished = true;
  S.FINISHED.inCW = false;                           /* finished: nothing to resume, so not in Continue Watching */

  /* ---- the film: the brief's, every value ------------------------------------------------------ */
  S.FILM = {
    id: 'film', kind: 'film', name: 'Cannery Lights', year: 2019, age: '12',
    genres: ['Drama', 'Mystery'], quality: '4K HDR', imdb: 7.1,
    dur: 112, at: 41 * 60 + 12,                        /* 0:41:12 of 1:52:00 → 71 min left */
    synopsis: 'The night shift at a harbour cannery keeps the lights on for a boat that is three days late.',
    logo: { kind: 'stack', parts: ['CANNERY', 'LIGHTS'] },
    colour: '#2fb89a',
    cast: [{ n: 'Ragna Dam', r: 'Night foreman' }, { n: 'Jóan Lið', r: 'Skipper' }, { n: 'Marta Hólm', r: 'Inspector' }, { n: 'Símun Vág', r: 'Deckhand' }],
    about: [['about.runtime', { key: 'hm', h: 1, m: 52 }], ['about.released', '2019']],  /* nothing else is known: no row is invented */
    trailer: true, inCW: true, inList: false,
    audio: 'AUDIO', subs: 'SUBS'
  };
  S.FILM.left = Math.round(S.FILM.dur - S.FILM.at / 60);

  /* ---- the sparse title (state 10): a long name, a year, a runtime, nothing else ---------------- */
  S.SPARSE = {
    id: 'sparse', kind: 'film', name: 'Tað langa summarið á Norðurlandinum', year: 2021,
    dur: 94, at: 0, genres: [], logo: null, synopsis: null, trailer: false, inCW: false, inList: false,
    cast: [], about: [['about.runtime', { key: 'hm', h: 1, m: 34 }], ['about.released', '2021']],
    audio: null, subs: null, colour: null
  };

  /* ---- tracks and the viewer ------------------------------------------------------------------- */
  S.AUDIO = [{ label: 'Føroyskt', cc: 'fo' }, { label: 'English', cc: 'gb' }];
  S.SUBS = [{ label: 'Dansk', cc: 'dk' }, { label: 'English', cc: 'gb' }, { label: 'English', cc: 'gb', sdh: true }];
  S.VIEWER = 'Eyð';
  S.CLOCK = '21:14';                                   /* CANVAS: the player round's evening */

  /* More like this: the corpus' nordic list, Nordvest itself left out; gradient stand-ins */
  S.RELATED = ['Havets Hjarta', 'Frostbarn', 'Tórshavn 1918', 'Den Sidste Vinter', 'Mýrin', 'Kalkverket', 'Brúgvin'];
  S.grad = R.grad; S.initials = R.initials;

  function clone(o) { return JSON.parse(JSON.stringify(o)); }

  /* ---- dates: tabled month names (PROCESS.md: Chromium has no Faroese locale) -------------------- */
  S.MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  function ymd(iso) { var p = iso.split('-'); return { y: +p[0], m: +p[1], d: +p[2] }; }
  S.longDate = function (iso) { var x = ymd(iso); return S.MONTHS[x.m - 1] + ' ' + x.d + ', ' + x.y; };   /* date.month_day_year */
  S.dayMonth = function (iso) { var x = ymd(iso); return x.d + ' ' + S.MONTHS[x.m - 1]; };                /* date.day_month */
  S.aboutDate = function (iso) { var x = ymd(iso); return x.d + ' ' + S.MONTHS[x.m - 1] + ' ' + x.y; };   /* about.date */

  /* ================================================================================================
     STRINGS — `shipped`: the key is in i18n/*.json today and da/fo here ARE the shipped values
               (null where the shipped file has none yet).
               `new`: this round drafts all three; a native speaker checks da and fo.
     ================================================================================================ */
  S.STR = {
    play:          { src: 'shipped', key: 'action.play', en: 'Play', da: 'Afspil', fo: 'Spæl' },
    resume:        { src: 'shipped', key: 'action.resume', en: 'Resume', da: 'Fortsæt', fo: 'Halt fram' },
    resume_left:   { src: 'shipped', key: 'action.resume_mins_left', en: '{resume} · {n} min left', da: '{resume} · {n} min tilbage', fo: '{resume} · {n} min eftir' },
    start_over:    { src: 'shipped', key: 'detail.start_over', en: 'Start over', da: null, fo: null, note: 'ab.start_over carries the same words with da "Start forfra", fo "Byrja av nýggjum"' },
    another:       { src: 'shipped', key: 'detail.another', en: 'Another one', da: 'En mere', fo: 'Eitt annað' },
    my_list:       { src: 'shipped', key: 'nav.my_list', en: 'My List', da: 'Min liste', fo: 'Mín listi' },
    trailer:       { src: 'shipped', key: 'action.trailer', en: 'Trailer', da: 'Trailer', fo: 'Trailer' },
    more:          { src: 'shipped', key: 'action.more', en: 'More', da: null, fo: null },
    mark_watched:  { src: 'shipped', key: 'action.mark_watched', en: 'Mark Watched', da: 'Marker som set', fo: 'Merk sum sætt' },
    watched:       { src: 'shipped', key: 'action.watched', en: 'Watched', da: 'Set', fo: 'Sætt' },
    cw_remove:     { src: 'shipped', key: 'action.continue_remove', en: 'Remove from Continue Watching', da: null, fo: null },
    add_list:      { src: 'shipped', key: 'action.add_list', en: 'Add to My List', da: 'Tilføj til min liste', fo: 'Legg í mín lista' },
    surprise:      { src: 'shipped', key: 'detail.kicker_surprise', en: 'SURPRISE', da: 'OVERRASKELSE', fo: 'YVIRRASKAN' },
    genres:        { src: 'shipped', key: 'detail.genres', en: 'Genres', da: 'Genrer', fo: 'Sjangrur' },
    audio:         { src: 'shipped', key: 'session.audio', en: 'Audio', da: 'Lyd', fo: 'Ljóð' },
    subtitles:     { src: 'shipped', key: 'browse.facet.subtitles', en: 'Subtitles', da: 'Undertekster', fo: 'Undirtekstir' },
    ep_watched:    { src: 'shipped', key: 'detail.episodes_watched', en: '{watched} of {total} episodes watched', da: '{watched} af {total} afsnit set', fo: '{watched} av {total} pørtum sæddir' },
    all_watched:   { src: 'shipped', key: 'detail.all_watched', en: 'All {n} episodes watched', da: 'Alle {n} afsnit set', fo: 'Allir {n} partar sæddir' },
    more_syn:      { src: 'shipped', key: 'detail.synopsis_more', en: '▾ more', da: '▾ mere', fo: '▾ meira' },
    next_ep:       { src: 'shipped', key: 'sonarr.next_ep', en: 'Next episode', da: 'Næste afsnit', fo: 'Næsti partur' },
    episodes:      { src: 'shipped', key: 'detail.episodes', en: 'Episodes', da: 'Episoder', fo: 'Partar' },
    season:        { src: 'shipped', key: 'detail.season', en: 'Season', da: 'Sæson', fo: 'Sesong' },
    shuffle:       { src: 'shipped', key: 'detail.shuffle', en: 'Shuffle', da: null, fo: null, note: 'music.shuffle carries the same word: da "Bland", fo "Blanda"' },
    up_next:       { src: 'shipped', key: 'player.up_next', en: 'UP NEXT', da: null, fo: null },
    about:         { src: 'shipped', key: 'about.title', en: 'About', da: null, fo: null },
    cast:          { src: 'shipped', key: 'detail.cast', en: 'Cast & Crew', da: 'Medvirkende', fo: 'Leikarar og framleiðsla' },
    related:       { src: 'shipped', key: 'section.related', en: 'More Like This', da: 'Mere som dette', fo: 'Meira líkt hesum' },
    'about.runtime':           { src: 'shipped', key: 'about.runtime', en: 'Runtime', da: null, fo: null },
    'about.first_aired':       { src: 'shipped', key: 'about.first_aired', en: 'First aired', da: null, fo: null },
    'about.released':          { src: 'shipped', key: 'about.released', en: 'Released', da: null, fo: null },
    'about.director':          { src: 'shipped', key: 'about.director', en: 'Director', da: null, fo: null },
    'about.network':           { src: 'shipped', key: 'about.network', en: 'Network', da: null, fo: null },
    'about.country':           { src: 'shipped', key: 'about.country', en: 'Country', da: null, fo: null },
    'about.original_language': { src: 'shipped', key: 'about.original_language', en: 'Original language', da: null, fo: null },
    'about.seasons':           { src: 'shipped', key: 'about.seasons', en: 'Seasons', da: null, fo: null },
    'about.in_library_since':  { src: 'shipped', key: 'about.in_library_since', en: 'In your library since', da: null, fo: null },
    about_per_episode: { src: 'shipped', key: 'about.per_episode', en: '{min} min per episode', da: null, fo: null },
    hm:            { src: 'shipped', key: 'migrate.timeHourMin', en: '{h} h {m} min', da: '{h} t {m} min', fo: '{h} t {m} min' },
    min:           { src: 'shipped', key: 'up.runtime_min', en: '{n} min', da: '{n} min', fo: '{n} min' },
    nav_home:      { src: 'shipped', key: 'nav.home', en: 'Home', da: 'Hjem', fo: 'Heim' },
    nav_movies:    { src: 'shipped', key: 'nav.movies', en: 'Movies', da: 'Film', fo: 'Filmar' },
    nav_series:    { src: 'shipped', key: 'nav.series', en: 'Series', da: 'Serier', fo: 'Seriur' },
    nav_search:    { src: 'shipped', key: 'nav.search', en: 'Search', da: 'Søg', fo: 'Leita' },

    /* ---- this round's own --------------------------------------------------------------------- */
    resume_ep:     { src: 'new', key: 'detail.resume_episode', en: '{resume} · {code} · {n} min left', da: '{resume} · {code} · {n} min tilbage', fo: '{resume} · {code} · {n} min eftir',
                     note: 'A\'s primary button on a series in progress; {resume} is action.resume, {code} is detail.ep_code' },
    ep_code:       { src: 'new', key: 'detail.ep_code', en: 'S{s} E{e}', da: 'S{s} E{e}', fo: 'S{s} P{e}', note: 'fo: Sesong / Partur, as the player round\'s draft — check' },
    n_seasons:     { src: 'new', key: 'detail.n_seasons', en: '{n} seasons', da: '{n} sæsoner', fo: '{n} sesongir', note: 'the meta line\'s piece; fd.seasons "{n} Seasons" is capitalised for another place' },
    season_n:      { src: 'new', key: 'detail.season_n', en: 'Season {n}', da: 'Sæson {n}', fo: 'Sesong {n}', note: 'today composes detail.season + n in code; a key lets a language reorder it' },
    season_watched:{ src: 'new', key: 'detail.season_watched', en: '{w} of {n} watched', da: '{w} af {n} set', fo: '{w} av {n} sædd' },
    details:       { src: 'new', key: 'detail.details', en: 'Details', da: 'Detaljer', fo: 'Smálutir', note: 'A\'s block and B\'s tab: genres, languages, the count and About under one head' },
    hold_hint:     { src: 'new', key: 'detail.hold_ok_hint', en: 'Hold OK for Start over and Mark Watched', da: 'Hold OK nede for Start forfra og Marker som set', fo: 'Halt OK niðri fyri Byrja av nýggjum og Merk sum sætt',
                     note: 'A and B only: the one hint line by the episode row while a card has focus' },
    hold_ok:       { src: 'new', key: 'detail.hold_ok', en: 'Hold OK', da: 'Hold OK', fo: 'Halt OK', note: 'the key cap\'s word in that hint' },
    mark_unwatched:{ src: 'new', key: 'action.mark_unwatched', en: 'Mark Unwatched', da: 'Marker som ikke set', fo: 'Merk sum ikki sætt', note: 'the menu row and C\'s toggle on a watched episode' },
    next_line:     { src: 'new', key: 'detail.next_episode_line', en: '{label} · {code} · {title} · {date}', da: '{label} · {code} · {title} · {date}', fo: '{label} · {code} · {title} · {date}', note: '{label} is sonarr.next_ep' },
    coming:        { src: 'new', key: 'detail.coming_on', en: 'Coming {date}', da: 'Kommer {date}', fo: 'Kemur {date}', note: 'the upcoming card at the end of the last season\'s row' },
    in_list:       { src: 'new', key: 'detail.in_my_list', en: 'In My List', da: 'På min liste', fo: 'Í mínum lista', note: 'the My List button once the title is in it, after a ✓' },
    sdh:           { src: 'new', key: 'player.badge_sdh', en: 'SDH', da: 'SDH', fo: 'SDH', note: 'the player round\'s draft, same key' },
    imdb:          { src: 'new', key: 'detail.imdb_mark', en: 'IMDb', da: 'IMDb', fo: 'IMDb', note: 'a wordmark, the same in every language; listed so it has a key' }
  };

  S.LANG = 'en';
  S.t = function (name, vars) {
    var r = S.STR[name];
    if (!r) return '«' + name + '»';
    var s = r[S.LANG] || r.en;
    if (vars) for (var k in vars) s = s.split('{' + k + '}').join(vars[k]);
    return s;
  };
  /* a value that is itself a string with a key */
  S.val = function (v) {
    if (v && typeof v === 'object') {
      if (v.key === 'hm') return S.t('hm', { h: v.h, m: v.m });
      if (v.key === 'about_per_episode') return S.t('about_per_episode', { min: v.n });
    }
    if (typeof v === 'string' && /^\d{4}-\d\d-\d\d$/.test(v)) return S.aboutDate(v);
    return v;
  };
  S.code = function (s, e) { return S.t('ep_code', { s: s, e: e }); };
  /* today writes the code zero-padded, S02E03 */
  S.codeToday = function (s, e) { return 'S' + (s < 10 ? '0' : '') + s + 'E' + (e < 10 ? '0' : '') + e; };

  window.TP = S;
})();
