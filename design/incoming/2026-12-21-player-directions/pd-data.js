/* ================================================================================================
   pd-data.js — EVERY number and EVERY string this round draws, in one place.

   PROCESS.md: "Derive every number in every picture from one array." pd-kit.js carries no literal
   time, title, track or sentence; it reads them from here, so the three directions cannot disagree
   about where the episode is, when it ends, or what a button is called.

   THE STAND-IN CORPUS IS THE BRIEF'S, EXACTLY: Nordvest S3 E1 Heimferð at 18:42 of 52:10, the wall
   clock at 21:14, next up S3 E2 Toka; Cannery Lights (2019) at 0:41:12 of 1:52:00; Eyð; the two
   audio tracks and four subtitle tracks; the speaker list from the speaker round's sound-data.js.
   Both titles carry a clearlogo (the brief's second amendment): a typographic stand-in, no artwork.
   NOLOGO is Nordvest again with the logo withheld, for the one fallback frame per direction — the
   series-name plate (R303) — so no third title is invented.

   Where the brief named nothing, a value is marked CANVAS: it exists so a frame can be drawn
   (where the scrub preview points, how many seconds the countdown shows) and carries no
   requirement. One more is marked CORPUS: the episode synopsis the paused card needs, which the
   brief asks for and does not give — the series' own synopsis from design/ravilo/ravilo-data.js is
   used rather than a sentence written for this round.
   ================================================================================================ */
(function () {
  'use strict';
  var S = {};

  function mmss(sec) {
    var h = Math.floor(sec / 3600), m = Math.floor(sec % 3600 / 60), s = sec % 60;
    var p = function (n) { return (n < 10 ? '0' : '') + n; };
    return h ? h + ':' + p(m) + ':' + p(s) : m + ':' + p(s);
  }
  S.mmss = mmss;

  /* The wall clock, from the brief. One evening for both stand-ins. */
  S.CLOCK = 21 * 3600 + 14 * 60;
  S.clock = function () { var h = Math.floor(S.CLOCK / 3600), m = Math.floor(S.CLOCK % 3600 / 60); return h + ':' + (m < 10 ? '0' : '') + m; };
  /* "Ends at" rounds UP to the minute: the brief's 21:14 + 33:28 = 21:47:28 reads 21:48. */
  S.endsAt = function (t) {
    var end = S.CLOCK + (t.dur - t.at);
    end = Math.ceil(end / 60) * 60;
    var h = Math.floor(end / 3600) % 24, m = Math.floor(end % 3600 / 60);
    return h + ':' + (m < 10 ? '0' : '') + m;
  };

  /* ---- the two titles ------------------------------------------------------------------------- */
  S.SERIES = {
    id: 'series', kind: 'series',
    show: 'Nordvest', season: 3, ep: 1, epTitle: 'Heimferð',
    dur: 52 * 60 + 10, at: 18 * 60 + 42,
    logo: { kind: 'word', parts: ['NORD', 'VEST'] }, /* a light wordmark stand-in (brief, amendment 2) */
    colour: '#5b8def',                            /* Direction B: sampled from the artwork (brief) */
    synopsis: 'In a fog-bound Faroese fishing town, a detective returns home to a death that reopens a buried family secret.', /* CORPUS — ravilo-data.js, the series' synopsis */
    next: { season: 3, ep: 2, title: 'Toka', mins: 52, synopsis: 'Fog swallows the road north; a routine call goes silent.' },
    scrubTo: 31 * 60 + 5,                         /* CANVAS */
    nearEnd: 50 * 60 + 58,                        /* CANVAS: where state 5 sits (credits) */
    countdown: 12,                                /* CANVAS: seconds left on "Play in {secs}s" */
    countdownFrom: 15,                            /* CANVAS: where that countdown started */
    introAt: 45,                                  /* CANVAS: where 05b sits */
    buffered: 44                                  /* CANVAS: % buffered */
  };
  S.FILM = {
    id: 'film', kind: 'film',
    title: 'Cannery Lights', year: 2019,
    dur: 112 * 60, at: 41 * 60 + 12,
    logo: { kind: 'stack', parts: ['CANNERY', 'LIGHTS'] }, /* a typographic stand-in clearlogo, no artwork */
    synopsis: null,                               /* the brief gives the film no synopsis; none is written */
    colour: '#2fb89a',
    scrubTo: 58 * 60,                             /* CANVAS */
    buffered: 41,                                 /* CANVAS */
    chapters: [0, 9.5, 21, 33, 44, 57, 71, 86, 99] /* CANVAS: chapter starts in minutes — not on the wire */
  };

  /* The fallback: the same series, as if it had no clearlogo. */
  S.NOLOGO = {}; Object.keys(S.SERIES).forEach(function (k) { S.NOLOGO[k] = S.SERIES[k]; }); S.NOLOGO.logo = null; S.NOLOGO.id = 'nologo';

  /* CANVAS: the season's episodes for C's Episodes tab — numbers only where the corpus names none.
     E1 and E2 are the brief's; the rest carry no title because none exists to quote. */
  S.EPISODES = [
    { ep: 1, title: 'Heimferð', cur: true, pct: null },
    { ep: 2, title: 'Toka', mins: 52 },
    { ep: 3 }, { ep: 4 }, { ep: 5 }, { ep: 6 }
  ];

  S.pct = function (t, at) { return +((at == null ? t.at : at) / t.dur * 100).toFixed(2); };
  S.remaining = function (t, at) { return '−' + mmss(t.dur - (at == null ? t.at : at)); };

  /* ---- tracks (brief) ------------------------------------------------------------------------- */
  S.AUDIO = [
    { label: 'Føroyskt', cc: 'fo', fmt: 'surround51', sel: true },
    { label: 'English', cc: 'gb', fmt: 'stereo' }
  ];
  S.SUBS = [
    { label: null, off: true },                   /* "Off" — the shipped word */
    { label: 'Dansk', cc: 'dk', sel: true },
    { label: 'English', cc: 'gb' },
    { label: 'English', cc: 'gb', sdh: true }
  ];
  /* What Left and Right do on a focused bar, and what the phone writes under its arrows (R244). */
  S.SKIP = { back: 10, fwd: 30 };
  S.SPEEDS = [0.5, 0.75, 1, 1.25, 1.5, 2];
  S.SPEED_SEL = 1;

  /* ---- speakers: the speaker round's sound-data.js list, unchanged ------------------------------ */
  S.SPEAKERS = [
    { id: 'tv', tv: true },
    { id: 'stue',   name: 'Stue',         model: 'Nest Wifi point' },
    { id: 'gaeste', name: 'Gæsteværelse', model: 'Nest Wifi point' },
    { id: 'sove',   name: 'Soveværelse',  model: 'Nest Mini', busyApp: 'Spotify' }
  ];

  S.VIEWER = 'Eyð';

  /* ================================================================================================
     STRINGS — `shipped`: the key is in i18n/*.json today and da/fo here ARE the shipped values.
                `new`: this round drafts all three; a native speaker checks da and fo.
     ================================================================================================ */
  S.STR = {
    audio_subs:   { src: 'shipped', key: 'player.audio_subs', en: 'Audio & Subs', da: 'Lyd & undertekster', fo: 'Ljóð & undirtekstir' },
    tab_audio:    { src: 'shipped', key: 'player.tab_audio', en: 'Audio', da: 'Lyd', fo: 'Ljóð' },
    tab_subs:     { src: 'shipped', key: 'player.tab_subtitles', en: 'Subtitles', da: 'Undertekster', fo: 'Undirtekstir' },
    off:          { src: 'shipped', key: 'session.subtitles_off', en: 'Off', da: 'Fra', fo: 'Av' },
    surround51:   { src: 'shipped', key: 'player.badge_surround51', en: 'Surround 5.1', da: 'Surround 5.1', fo: 'Surround 5.1' },
    stereo:       { src: 'shipped', key: 'player.badge_stereo', en: 'Stereo', da: 'Stereo', fo: 'Stereo' },
    sdh:          { src: 'shipped', key: 'player.variant_sdh', en: 'Adds speaker names and sound-effect notes.', da: 'Tilføjer talernavne og lydeffektnoter.', fo: 'Vísir, hvør tosar, og hvat hoyrist.' },
    speed:        { src: 'shipped', key: 'ab.speed', en: 'Speed', da: 'Hastighed', fo: 'Ferð' },
    episodes:     { src: 'shipped', key: 'pl.episodes', en: 'Episodes', da: 'Afsnit', fo: 'Partar' },
    speakers:     { src: 'shipped', key: 'tv.speakers', en: 'Speakers', da: 'Højttalere', fo: 'Hátalarar' },
    this_tv:      { src: 'shipped', key: 'sound.this_tv', en: 'This TV', da: 'Dette TV', fo: 'Hetta sjónvarpið' },
    busy_with:    { src: 'shipped', key: 'cast.busy_with', en: 'Busy · {app}', da: 'Optaget · {app}', fo: 'Upptikið · {app}' },
    next:         { src: 'shipped', key: 'player.next', en: 'Next', da: 'Næste', fo: 'Næsti' },
    play_in:      { src: 'shipped', key: 'player.play_in', en: 'Play in {secs}s', da: 'Afspil om {secs}s', fo: 'Spæl um {secs}s' },
    watch_credits:{ src: 'shipped', key: 'player.watch_credits', en: 'Watch credits', da: 'Se rulletekster', fo: 'Síggj eftirtekstir' },
    skip_intro:   { src: 'shipped', key: 'player.skip_intro', en: 'Skip Intro', da: 'Spring intro over', fo: 'Skip intro' },
    pause:        { src: 'shipped', key: 'player.pause', en: 'Pause', da: 'Pause', fo: 'Steðga' },
    back10:       { src: 'shipped', key: 'player.skip_back_10', en: 'Back 10 seconds', da: 'Tilbage 10 sekunder', fo: 'Aftur 10 sekund' },
    fwd30:        { src: 'shipped', key: 'player.skip_forward_30', en: 'Forward 30 seconds', da: 'Frem 30 sekunder', fo: 'Fram 30 sekund' },
    seek_state:   { src: 'shipped', key: 'player.seek_state', en: '{position} of {duration}', da: '{position} af {duration}', fo: '{position} av {duration}' },
    back:         { src: 'shipped', key: 'player.back', en: 'Back', da: 'Tilbage', fo: 'Aftur' },
    pip:          { src: 'shipped', key: 'player.pip', en: 'Picture in picture', da: 'Billede i billede', fo: 'Mynd í mynd' },
    lock:         { src: 'shipped', key: 'pl.lock', en: 'Lock', da: 'Lås', fo: 'Læs' },
    fullscreen:   { src: 'shipped', key: 'desk.fullscreen', en: 'Enter full screen', da: 'Fuld skærm', fo: 'Fullur skermur' },
    min:          { src: 'shipped', key: 'up.runtime_min', en: '{n} min', da: '{n} min', fo: '{n} min' },
    chapter_n:    { src: 'shipped', key: 'ab.chapter_n', en: 'Chapter {n}', da: 'Kapitel {n}', fo: 'Kapittul {n}' },
    season:       { src: 'shipped', key: 'detail.season', en: 'Season', da: 'Sæson', fo: 'Sesong' },
    play:         { src: 'shipped', key: 'action.play', en: 'Play', da: 'Afspil', fo: 'Spæl' },
    trailer:      { src: 'shipped', key: 'action.trailer', en: 'Trailer', da: 'Trailer', fo: 'Trailer' },
    volume:       { src: 'shipped', key: 'cast.volume', en: 'Volume', da: 'Lydstyrke', fo: 'Ljóðstyrki' },
    cast:         { src: 'shipped', key: 'screens.title', en: 'Play on a TV', da: 'Spil på et tv', fo: 'Spæl á einum sjónvarpi' },

    /* ---- this round's own --------------------------------------------------------------------- */
    ends_at:      { src: 'new', key: 'player.ends_at', en: 'Ends at {time}', da: 'Slutter {time}', fo: 'Endar kl. {time}' },
    more:         { src: 'new', key: 'player.more', en: 'More', da: 'Mere', fo: 'Meira', note: 'da/fo as music.more' },
    info:         { src: 'new', key: 'player.tab_info', en: 'Info', da: 'Info', fo: 'Kunning' },
    speed_normal: { src: 'new', key: 'player.speed_normal', en: 'Normal', da: 'Normal', fo: 'Vanlig' },
    sdh_short:    { src: 'new', key: 'player.badge_sdh', en: 'SDH', da: 'SDH', fo: 'SDH', note: 'the row\'s short badge; the long explanation is the shipped player.variant_sdh' },
    next_ep:      { src: 'new', key: 'player.next_episode', en: 'Next episode', da: 'Næste afsnit', fo: 'Næsti partur' },
    se:           { src: 'new', key: 'player.season_episode', en: 'S{s} · E{e}', da: 'S{s} · E{e}', fo: 'S{s} · P{e}', note: 'fo: Sesong/Partur, as detail.season and pl.episodes — check' },
    up_next:      { src: 'new', key: 'player.up_next_short', en: 'Up next', da: 'Næste', fo: 'Næsti', note: 'mixed case; the shipped player.up_next is "UP NEXT" with no da/fo' },
    more_hint:    { src: 'new', key: 'player.panel_hint', en: 'More below', da: 'Mere nedenfor', fo: 'Meira niðanfyri' },
    playing_at:   { src: 'new', key: 'player.speed_now', en: 'Playing at {x}', da: 'Afspilles ved {x}', fo: 'Spælir við {x}' },
    time_now:     { src: 'new', key: 'player.clock', en: 'Time {clock}', da: 'Klokken {clock}', fo: 'Klokkan {clock}', note: 'the wall clock\'s screen-reader name; the clock itself is drawn as digits only' },
    episode_n:    { src: 'new', key: 'player.episode_n', en: 'Episode {n}', da: 'Afsnit {n}', fo: 'Partur {n}', note: 'an episode with no title of its own' },
    now_playing:  { src: 'new', key: 'player.now_playing', en: 'Playing now', da: 'Afspilles nu', fo: 'Spælir nú' }
  };

  S.LANG = 'en';
  S.t = function (name, vars) {
    var r = S.STR[name];
    if (!r) return '«' + name + '»';
    var s = r[S.LANG] || r.en;
    if (vars) for (var k in vars) s = s.split('{' + k + '}').join(vars[k]);
    return s;
  };
  S.speedLabel = function (x) { return (x === 1 ? '1' : String(x)) + '×'; };

  /* ================================================================================================
     THE FOCUS SHEET (the brief's first amendment) — what each column draws, as data, so the sheet
     and REPORT.md's table read the same rows. `today` is what the shipped Compose TV client draws;
     every number in it is from the code named beside it, in TV stage px (1 dp = 2 px).
     ================================================================================================ */
  S.FOCUS_COLS = [
    { id: 'today', name: 'Today', sub: 'As the TV app draws it now.' },
    { id: 'A', name: 'A · Calm', sub: 'The face turns white, the label dark. No ring.' },
    { id: 'B', name: 'B · Colour', sub: 'The face fills with the colour, lifts and glows. No stroke.' },
    { id: 'C', name: 'C · Tabs', sub: 'One ring, on the edge. The resting hairline becomes it.' }
  ];
  S.FOCUS_WORDS = { title: 'Focus, one treatment at a time', rest: 'Resting', focused: 'In focus',
    lede: 'Every control that takes focus on the TV, as it is drawn today and as each direction would draw it. Today a button in focus carries two edges; in A, B and C nothing does.' };
  S.FOCUS_ROWS = [
    { id: 'primary', label: 'Primary button', word: 'play', double: true,
      today: 'Accent fill, a 6 px gap, then a 4 px ring: two edges.', src: 'RaviloButton — focusRing(outset = 5.dp) over the lit fill' },
    { id: 'ghost', label: 'Ghost button', word: 'trailer', double: true,
      today: 'A 4 px accent border, a 6 px gap, then a 4 px ring: two strokes.', src: 'RaviloButton — the 2 dp accent border and the 2 dp ring 3 dp outside it' },
    { id: 'chip-sel', label: 'Chip, selected', word: null,
      today: 'Fills with the accent; its ring is the fill\'s own colour. One edge.', src: 'GenreChipRow — fillFocused = accent, 1 dp accent ring' },
    { id: 'chip', label: 'Chip, unselected', word: null,
      today: 'Fills with the accent. One edge.', src: 'GenreChipRow' },
    { id: 'tile', label: 'Poster tile', word: null,
      notes: { A: 'A poster has no face to turn white: it takes the same white as one edge.', B: 'No face to fill either: the poster lifts onto a dense glow.' },
      today: 'Grows 10 %, a 6 px ring on its edge, a glow. One stroke.', src: 'Tile — TILE_FOCUS_SCALE 1.10, 3 dp ring' },
    { id: 'round', label: 'Round icon button', word: 'back',
      today: 'A 4 px accent ring over the 2 px resting border. One stroke.', src: 'PlayerScreen — back circle' },
    { id: 'transport', label: 'Player transport', word: 'pause',
      today: 'Gradient fill and a 2 px ring at 60 %. One edge, barely.', src: 'PlayerScreen — PlayPauseButton' }
  ];
  S.FOCUS_CHIPS = ['Crime', 'Drama'];           /* CORPUS: Nordvest's genres in ravilo-data.js */
  /* The Compose theme's colours the TODAY column needs and ravilo.css does not carry (Colors.kt). */
  S.TODAY = {
    aurora: { accent: '#7b6ef0', accentDim: '#3c2c8a', onAccent: '#ffffff', onAccentDim: '#ffffff', ring: '#8e82ff', glow: 'rgba(123,110,240,.55)', accent2: '#3fb6f5', text: '#f3f4fb', text2: '#aeb4cb', tileR: 24 },
    noir:   { accent: '#f5b542', accentDim: '#7a5b1f', onAccent: '#08070a', onAccentDim: '#08070a', ring: '#ffcf6b', glow: 'rgba(255,207,107,.5)', accent2: '#e0792f', text: '#f7f3ea', text2: '#c7bfae', tileR: 12 }
  };

  window.PD = S;
})();
