/* ================================================================================================
   pd-data.js — EVERY number and EVERY string this round draws, in one place.

   ROW-LEFT (2026-12-26): copied from ../2026-12-21-player-calm-second-pass/ and extended, not changed.
   What this round adds is marked ROW-LEFT: the previous episode, season 3 for the episode row, and the
   strings for Speakers, the episode row and option B's Previous. Everything else is the calm round's.

   PROCESS.md: "Derive every number in every picture from one array." pd-kit.js carries no literal
   time, title, track, duration or sentence; it reads them from here, so no two frames can disagree
   about where the episode is, when it ends, what a button is called or how long a motion takes.

   THE STAND-IN CORPUS IS THE FIRST ROUND'S BRIEF, EXACTLY: Nordvest S3 E1 Heimferð at 18:42 of
   52:10, the wall clock at 21:14, next up S3 E2 Toka; Cannery Lights (2019) at 0:41:12 of 1:52:00;
   the two audio tracks and four subtitle tracks. Both titles carry a typographic clearlogo stand-in.

   THE CORPUS IS SHOWN THE WAY THE APP GROUPS IT TODAY: the two English subtitle tracks are one row,
   "English · 2 versions", with the two behind it (TrackVariants.kt groupVersions). The first pass drew
   them as two rows of one flat list, which is not what ships.

   Three kinds of value are marked:
     SHIPPED  the app does this today, and the number is the code's (the file is named beside it).
              This round changes how the player LOOKS; it changes none of these.
     CANVAS   exists so a frame can be drawn and carries no requirement.
     DRAFT    this round proposes it: a motion's duration, the pause before the paused page.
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
  /* `later` is seconds gone by on the wall while the film stood still: the paused page, ten minutes on */
  S.clock = function (later) { var c = S.CLOCK + (later || 0), h = Math.floor(c / 3600) % 24, m = Math.floor(c % 3600 / 60); return h + ':' + (m < 10 ? '0' : '') + m; };
  /* "Ends at" rounds UP to the minute: the brief's 21:14 + 33:28 = 21:47:28 reads 21:48. It is the wall
     clock plus what is left, so while the film is paused it moves on with the clock. */
  S.endsAt = function (t, later) {
    var end = S.CLOCK + (later || 0) + (t.dur - t.at);
    end = Math.ceil(end / 60) * 60;
    var h = Math.floor(end / 3600) % 24, m = Math.floor(end % 3600 / 60);
    return h + ':' + (m < 10 ? '0' : '') + m;
  };

  /* ---- what the shipped player does, and this round keeps -------------------------------------- */
  S.SHIPPED = {
    skipSecs: 6,            /* PlayerScreen.kt DEFAULT_SKIP_SECS; the viewer's own setting is 4, 6 or 8 (Models.kt skipSecs) */
    skipSecsChoices: [4, 6, 8],
    noMarkerLeadS: 1,       /* NextUpTrigger.kt NEXT_UP_NO_MARKER_MS: with no credits marker the card comes 1 s before the end */
    chromeHideTvMs: 3600,   /* PlayerScreen.kt PLAYER_CHROME_HIDE_MS */
    chromeHidePhoneMs: 3000 /* PlayerHandsetChrome.kt HANDSET_CHROME_HIDE_MS */
  };

  /* ---- the two titles ------------------------------------------------------------------------- */
  S.SERIES = {
    id: 'series', kind: 'series',
    show: 'Nordvest', season: 3, ep: 1, epTitle: 'Heimferð',
    dur: 52 * 60 + 10, at: 18 * 60 + 42,
    logo: { kind: 'word', parts: ['NORD', 'VEST'] },
    colour: '#5b8def',                            /* the title-colour theme: one colour per title (brief) */
    synopsis: 'In a fog-bound Faroese fishing town, a detective returns home to a death that reopens a buried family secret.', /* CORPUS — ravilo-data.js */
    next: { season: 3, ep: 2, title: 'Toka' },      /* the brief also gives it a length and a synopsis; the app is not sent either for the NEXT episode today, so no frame draws them */
    prev: { season: 2, ep: 8, title: 'Brimið' },    /* ROW-LEFT, CANVAS: the episode before S3 E1 is the last of season 2 — option B's Previous needs one */
    /* ROW-LEFT, CANVAS: season 3 as the episode row shows it (PlayerScreen.kt EpisodeRailCard: number. title, then
       durationLabel "42m"). E1 is the one playing, at the brief's 18:42 of 52:10; nothing later is started. */
    season3: [
      { ep: 1, title: 'Heimferð', min: 52, pct: 36 }, { ep: 2, title: 'Toka', min: 49 }, { ep: 3, title: 'Myrkrið', min: 51 },
      { ep: 4, title: 'Fjøran', min: 47 }, { ep: 5, title: 'Vetrarnátt', min: 53 }, { ep: 6, title: 'Ljós á vatni', min: 50 }
    ],
    scrubTo: 31 * 60 + 5,                         /* CANVAS */
    introAt: 105, creditsAt: 50 * 60 + 44,        /* CANVAS: where the intro and the credits are; the wall clock moves with them. Chosen so the clock, what is left and "Ends at" add up at a glance in those frames too (20:57 + 50:25, 21:46 + 1:26) */
    countdown: 4,                                 /* CANVAS: the moment drawn — two seconds into the countdown */
    countdownFrom: S.SHIPPED.skipSecs,            /* SHIPPED: the countdown starts from the viewer's setting, 6 by default */
    buffered: 44                                  /* CANVAS: % buffered */
  };
  S.FILM = {
    id: 'film', kind: 'film',
    title: 'Cannery Lights', year: 2019,
    dur: 112 * 60, at: 41 * 60 + 12,
    logo: { kind: 'stack', parts: ['CANNERY', 'LIGHTS'] },
    synopsis: null,                               /* the brief gives the film no synopsis; none is written */
    colour: '#2fb89a',
    scrubTo: 58 * 60,                             /* CANVAS */
    creditsAt: 106 * 60 + 30,                     /* CANVAS */
    buffered: 41,                                 /* CANVAS */
    versions: 2                                   /* CANVAS: a film with two versions, so the Picture list can be drawn */
  };

  S.pct = function (t, at) { return +((at == null ? t.at : at) / t.dur * 100).toFixed(2); };
  S.remaining = function (t, at) { return '−' + mmss(t.dur - (at == null ? t.at : at)); };

  /* ---- tracks (brief) ------------------------------------------------------------------------- */
  S.AUDIO = [
    { label: 'Føroyskt', cc: 'fo', fmt: 'surround51', sel: true },
    { label: 'English', cc: 'gb', fmt: 'stereo' }
  ];
  S.SUBS = [
    { label: null, off: true },                   /* "Off" — the shipped word, and always the first row (PlayerScreenState.kt) */
    { label: 'Dansk', cc: 'dk', sel: true },
    /* the brief's English and English SDH: one language, two versions — one row that opens (R195) */
    { label: 'English', cc: 'gb', versions: [{ kind: 'plain' }, { kind: 'sdh' }] }
  ];
  /* CANVAS — a title with twenty subtitle rows, so a long list can be drawn and its presses counted.
     The first three rows are the brief's; the other seventeen exist only for this. Endonyms, in the
     order a file might carry them (the app keeps the file's order). One row has no flag in
     design/flags.css: the app draws its captions glyph there, and so does this. */
  S.SUBS_LONG = S.SUBS.concat([
    { label: 'Føroyskt', cc: 'fo' }, { label: 'Íslenska', cc: 'is' }, { label: 'Norsk', cc: 'no' }, { label: 'Svenska', cc: 'se' },
    { label: 'Suomi', cc: 'fi' }, { label: 'Deutsch', cc: 'de' }, { label: 'Français', cc: 'fr' }, { label: 'Español', cc: 'es' },
    { label: 'Italiano', cc: 'it' }, { label: 'Nederlands', cc: 'nl' }, { label: 'Polski', cc: 'pl' }, { label: 'Português', cc: 'pt' },
    { label: 'Čeština', cc: 'cz' }, { label: 'Magyar', cc: 'hu' }, { label: 'Română', cc: 'ro' }, { label: 'Türkçe', cc: 'tr' },
    { label: 'Kalaallisut', cc: null }
  ]);
  S.LIST_ROWS = { tv: 7, ph: 5, dk: 7 };          /* DRAFT: how many rows of a long list show at once */
  S.LONG_AT = 9;                                  /* CANVAS: the row the long-list frames stand on (the tenth of twenty) */
  S.PAUSED_LATER_S = 10 * 60;                     /* CANVAS: the paused page, ten minutes on */
  /* What Left and Right do on a focused bar, and what the phone writes under its arrows. */
  S.SKIP = { back: 10, fwd: 30 };

  /* ================================================================================================
     MOTION — every duration, delay and curve the round draws. pd-kit.js writes these onto the page
     as custom properties (--m-<id>, --m-<id>-d) and pd-round.css reads them; the motion table in the
     directions page and in REPORT.md is this array. `was` is what the shipped player does today.
     `reduced` is one of the house's three: cut, end (jumps to its end value), none (does not run).
     ================================================================================================ */
  S.CURVE = {
    arrive: 'cubic-bezier(.22,.61,.36,1)',        /* ravilo.css --ease: fast in, long settle, no overshoot */
    travel: 'cubic-bezier(.45,0,.2,1)'            /* for the few things that cross the screen: slow, fast, slow */
  };
  S.PAUSE_SETTLE_S = 5;                           /* DRAFT: seconds of nothing pressed, paused, before the page */
  S.CHOICE_HOLD_MS = 240;                         /* DRAFT: how long a new tick is seen before its panel closes */
  S.MOTION = [
    { id: 'chrome-in',   ms: 300, curve: 'arrive', what: 'Controls appear', how: 'Fade in, rising 12 px. The bar first, the row of buttons 40 ms later, the logo 80 ms later.', was: 'Fade, 300 ms', reduced: 'cut' },
    { id: 'chrome-out',  ms: 200, curve: 'arrive', what: 'Controls leave', how: 'Fade out, together. Nothing travels.', was: 'Fade, 200 ms', reduced: 'cut' },
    { id: 'glyph',       ms: 120, curve: 'arrive', what: 'Pause and play swap on the button', how: 'The old glyph fades as the new one grows from 80 %.', was: 'A cut, with a flash in the middle of the picture', reduced: 'cut' },
    { id: 'pause',       ms: 240, curve: 'arrive', what: 'Paused: the picture dims, the synopsis arrives', how: 'The dim deepens; the logo and episode line rise to make room; the synopsis fades in under them 80 ms later.', was: 'The dim changes as a cut; there is no synopsis', reduced: 'cut' },
    { id: 'settle',      ms: 700, curve: 'travel', what: 'Paused for ' + S.PAUSE_SETTLE_S + ' s: the page', how: 'The logo travels to the top left and grows by half; the episode line and synopsis go with it. The clock grows where it stands. A dark wash comes in behind the words. The picture itself does not move.', was: 'Nothing happens', reduced: 'cut' },
    { id: 'settle-next', ms: 320, delay: 420, curve: 'arrive', what: 'The page: next episode', how: 'Fades in, rising 12 px, once the logo has nearly arrived.', was: '—', reduced: 'cut' },
    { id: 'unsettle',    ms: 360, curve: 'travel', what: 'Play from the page', how: 'The same journey back, in half the time, while the glyph swaps.', was: '—', reduced: 'cut' },
    { id: 'clear',       ms: 200, curve: 'arrive', what: 'Back while paused: the picture, clean', how: 'Everything fades out together, the dim and the wash with it.', was: 'A fade, 200 ms (Back already hides the controls)', reduced: 'cut' },
    { id: 'focus',       ms: 150, curve: 'arrive', what: 'Focus moves', how: 'The face that loses focus fades to its resting colour as the one that takes it fills, and grows 5 %.', was: 'Spring', reduced: 'end' },
    { id: 'panel-in',    ms: 200, curve: 'arrive', what: 'A panel opens', how: 'Fades in, rising 12 px from the button that opened it. The picture dims a little further.', was: 'Fade, 200 ms', reduced: 'cut' },
    { id: 'panel-out',   ms: 160, curve: 'arrive', what: 'A panel closes', how: 'Fades out. Nothing travels.', was: 'Fade, 200 ms', reduced: 'cut' },
    { id: 'column',      ms: 150, curve: 'arrive', what: 'Left or Right between the lists', how: 'The list that is left goes quiet as the other lights up; the line under its heading goes with the focus.', was: 'The tab changes as a cut', reduced: 'end' },
    { id: 'tick',        ms: 160, curve: 'arrive', what: 'A track is chosen', how: 'The old tick fades; the new one grows from 60 %. The panel waits ' + S.CHOICE_HOLD_MS + ' ms, so the tick is seen, then closes.', was: 'The panel closes at once', reduced: 'end' },
    { id: 'skip-in',     ms: 240, curve: 'arrive', what: 'Skip Intro arrives', how: 'Fades in, rising 12 px.', was: 'Fade, 200 ms', reduced: 'cut' },
    { id: 'skip-out',    ms: 200, curve: 'arrive', what: 'Skip Intro leaves', how: 'Fades out.', was: 'Fade, 200 ms', reduced: 'cut' },
    { id: 'nextup-in',   ms: 340, curve: 'arrive', what: 'Next up arrives', how: 'Fades in, rising 24 px. It never moves again: the controls come and go under it.', was: 'Slides up its whole height with a spring, fading over 340 ms', reduced: 'cut' },
    { id: 'nextup-out',  ms: 200, curve: 'arrive', what: 'Next up leaves', how: 'Fades out. Nothing travels.', was: 'Slides back down, 340 ms', reduced: 'cut' },
    { id: 'ring',        ms: 1000, curve: 'linear', what: 'The countdown ring', how: 'On the next episode\'s picture, as today. Runs down smoothly; the number on the button changes once a second.', was: 'The ring jumps once a second', reduced: 'end' },
    { id: 'scrub',       ms: 150, curve: 'arrive', what: 'The bar takes focus', how: 'The bar thickens and the knob grows; the preview fades in 120 ms.', was: 'Spring', reduced: 'end' }
  ];
  S.motion = function (id) { for (var i = 0; i < S.MOTION.length; i++) if (S.MOTION[i].id === id) return S.MOTION[i]; return null; };

  /* ================================================================================================
     STRINGS — `shipped`: the key is in i18n/*.json today and da/fo here ARE the shipped values.
                `new`: this round drafts all three; a native speaker checks da and fo.
                `round1`: drafted in the first round and unchanged.
     ================================================================================================ */
  S.STR = {
    audio_subs:   { src: 'shipped', key: 'player.audio_subs', en: 'Audio & Subs', da: 'Lyd & undertekster', fo: 'Ljóð & undirtekstir' },
    tab_audio:    { src: 'shipped', key: 'player.tab_audio', en: 'Audio', da: 'Lyd', fo: 'Ljóð' },
    tab_subs:     { src: 'shipped', key: 'player.tab_subtitles', en: 'Subtitles', da: 'Undertekster', fo: 'Undirtekstir' },
    tab_picture:  { src: 'shipped', key: 'player.tab_picture', en: 'Picture', da: 'Billede', fo: 'Mynd' },
    version_n:    { src: 'shipped', key: 'player.version_n', en: 'Version {n}', da: 'Version {n}', fo: 'Útgáva {n}' },
    off:          { src: 'shipped', key: 'off', en: 'Off', da: 'Fra', fo: 'Av' },
    versions_count:{ src: 'shipped', key: 'player.versions_count', en: '{n} versions', da: '{n} versioner', fo: '{n} útgávur' },
    sound_described:{ src: 'shipped', key: 'player.badge_sound_described', en: 'Sound described', da: 'Lydbeskrevet', fo: 'Ljóðlýsing' },
    variant_plain:{ src: 'shipped', key: 'player.variant_plain', en: 'The full version of everything spoken.', da: 'Den fulde version af alt det talte.', fo: 'Tann fulla útgávan av øllum, sum verður sagt.' },
    variant_sdh:  { src: 'shipped', key: 'player.variant_sdh', en: 'Adds speaker names and sound-effect notes.', da: 'Tilføjer talernavne og lydeffektnoter.', fo: 'Vísir, hvør tosar, og hvat hoyrist.' },
    surround51:   { src: 'shipped', key: 'player.badge_surround51', en: 'Surround 5.1', da: 'Surround 5.1', fo: 'Surround 5.1' },
    stereo:       { src: 'shipped', key: 'player.badge_stereo', en: 'Stereo', da: 'Stereo', fo: 'Stereo' },
    episodes:     { src: 'shipped', key: 'pl.episodes', en: 'Episodes', da: 'Afsnit', fo: 'Partar' },
    plays_on:     { src: 'shipped', key: 'sound.plays_on', en: 'Sound plays on', da: 'Lyden spiller på', fo: 'Ljóðið spælir á' },
    this_tv:      { src: 'shipped', key: 'sound.this_tv', en: 'This TV', da: 'Dette TV', fo: 'Hetta sjónvarpið' },
    next:         { src: 'shipped', key: 'player.next', en: 'Next', da: 'Næste', fo: 'Næsti' },
    play_in:      { src: 'shipped', key: 'player.play_in', en: 'Play in {secs}s', da: 'Afspil om {secs}s', fo: 'Spæl um {secs}s' },
    watch_credits:{ src: 'shipped', key: 'player.watch_credits', en: 'Watch credits', da: 'Se rulletekster', fo: 'Síggj eftirtekstir' },
    skip_intro:   { src: 'shipped', key: 'player.skip_intro', en: 'Skip Intro', da: 'Spring intro over', fo: 'Skip intro' },
    /* the card at the credits, its four modes (PlayerScreen.kt CreditsCardMode) */
    up_next:      { src: 'shipped', key: 'player.up_next', en: 'UP NEXT', da: 'NÆSTE', fo: 'NÆSTI' },
    credits_kicker:{ src: 'shipped', key: 'player.credits_kicker', en: 'Credits', da: 'Rulletekster', fo: 'Eftirtekstir' },
    stinger_title:{ src: 'shipped', key: 'player.stinger_title', en: 'There\'s a scene after this', da: 'Der er en scene efter dette', fo: 'Ein sena kemur eftir hetta' },
    stinger_badge:{ src: 'shipped', key: 'player.stinger_badge', en: 'Post-credits scene', da: 'Scene efter rulleteksterne', fo: 'Eftir eftirtekstirnar' },
    skip_to_scene:{ src: 'shipped', key: 'player.skip_to_scene', en: 'Skip to scene', da: 'Spring til scenen', fo: 'Far til senuna' },
    end_of_movie: { src: 'shipped', key: 'player.end_of_movie', en: 'End of film', da: 'Slut på filmen', fo: 'Endi á filminum' },
    skip_credits: { src: 'shipped', key: 'player.skip_credits', en: 'Skip credits', da: 'Spring rulletekster over', fo: 'Skip eftirtekstirnar' },
    still_watching:{ src: 'shipped', key: 'player.still_watching', en: 'Are you still watching?', da: 'Ser du stadig med?', fo: 'Hyggur tú enn?', note: 'da and fo are marked draft in i18n today' },
    continue_watching:{ src: 'shipped', key: 'player.continue_watching', en: 'Continue watching', da: 'Fortsæt med at se', fo: 'Halt fram at síggja', note: 'da and fo are marked draft in i18n today' },
    pause:        { src: 'shipped', key: 'player.pause', en: 'Pause', da: 'Pause', fo: 'Steðga' },
    back10:       { src: 'shipped', key: 'player.skip_back_10', en: 'Back 10 seconds', da: 'Tilbage 10 sekunder', fo: 'Aftur 10 sekund' },
    fwd30:        { src: 'shipped', key: 'player.skip_forward_30', en: 'Forward 30 seconds', da: 'Frem 30 sekunder', fo: 'Fram 30 sekund' },
    seek_state:   { src: 'shipped', key: 'player.seek_state', en: '{position} of {duration}', da: '{position} af {duration}', fo: '{position} av {duration}' },
    back:         { src: 'shipped', key: 'player.back', en: 'Back', da: 'Tilbage', fo: 'Aftur' },
    fullscreen:   { src: 'shipped', key: 'desk.fullscreen', en: 'Enter full screen', da: 'Fuld skærm', fo: 'Fullur skermur' },
    play:         { src: 'shipped', key: 'action.play', en: 'Play', da: 'Afspil', fo: 'Spæl' },
    volume:       { src: 'shipped', key: 'cast.volume', en: 'Volume', da: 'Lydstyrke', fo: 'Ljóðstyrki' },
    cast:         { src: 'shipped', key: 'screens.title', en: 'Play on a TV', da: 'Spil på et tv', fo: 'Spæl á einum sjónvarpi' },
    pip:          { src: 'shipped', key: 'player.pip', en: 'Picture in picture', da: 'Billede i billede', fo: 'Mynd í mynd' },
    lock:         { src: 'shipped', key: 'pl.lock', en: 'Lock', da: 'Lås', fo: 'Læs' },
    set_playback: { src: 'shipped', key: 'settings.playback', en: 'Playback', da: 'Afspilning', fo: 'Spæling' },
    set_autoplay: { src: 'shipped', key: 'settings.autoplay_next', en: 'Autoplay next episode', da: 'Afspil næste episode automatisk', fo: 'Spæl næsta part sjálvvirkandi' },
    set_still:    { src: 'shipped', key: 'settings.still_watching', en: 'Ask if I\'m still watching', da: 'Spørg om jeg stadig ser med', fo: 'Spyr um eg enn hyggi' },
    on:           { src: 'shipped', key: 'on', en: 'On', da: 'Til', fo: 'Á' },
    set_off:      { src: 'shipped', key: 'off', en: 'Off', da: 'Fra', fo: 'Av' },
    experimental: { src: 'shipped', key: 'samsungtv.experimental', en: 'Experimental', da: 'Eksperimentel', fo: 'Royndarútgáva', note: 'the word the Samsung TV row already carries; the new row wants its own key with the same words' },

    /* ---- the first round's drafts, unchanged --------------------------------------------------- */
    ends_at:      { src: 'round1', key: 'player.ends_at', en: 'Ends at {time}', da: 'Slutter {time}', fo: 'Endar kl. {time}' },
    more:         { src: 'round1', key: 'player.more', en: 'More', da: 'Mere', fo: 'Meira', note: 'the phone only, now' },
    next_ep:      { src: 'round1', key: 'player.next_episode', en: 'Next episode', da: 'Næste afsnit', fo: 'Næsti partur' },
    se:           { src: 'round1', key: 'player.season_episode', en: 'S{s} · E{e}', da: 'S{s} · E{e}', fo: 'S{s} · P{e}' },
    time_now:     { src: 'round1', key: 'player.clock', en: 'Time {clock}', da: 'Klokken {clock}', fo: 'Klokkan {clock}', note: 'the wall clock\'s screen-reader name' },

    /* ---- the row-left round (2026-12-26): shipped strings it draws, and its one new one ---------- */
    speakers:     { src: 'shipped', key: 'tv.speakers', en: 'Speakers', da: 'Højttalere', fo: 'Hátalarar' },
    season:       { src: 'shipped', key: 'detail.season', en: 'Season', da: 'Sæson', fo: 'Sesong', note: 'the episode row header is playerRailSeasonLabel: "{Season} {n}"' },
    now_playing:  { src: 'shipped', key: 'player.now_playing', en: 'NOW PLAYING', da: 'SPILLER NU', fo: 'SPÆLIR NÚ' },
    rail_hint:    { src: 'shipped', key: 'player.rail_hint', en: '← → switch  ·  ↵ play  ·  ↑ back', da: '← → skift  ·  ↵ afspil  ·  ↑ tilbage', fo: '← → skift  ·  ↵ spæl  ·  ↑ aftur', note: 'FR-13: NOT drawn with the new player on; listed so the report can name what goes' },
    previous:     { src: 'new', key: 'player.previous', en: 'Previous', da: 'Forrige', fo: 'Undanfarni', note: 'option B only; da and fo are the shipped mac.dock.previous values' },

    /* ---- this round's own ---------------------------------------------------------------------- */
    hide_controls:{ src: 'new', key: 'player.hide_controls', en: 'Hide controls', da: 'Skjul knapper', fo: 'Fjal knøttar', note: 'the hint beside the Back key while paused' },
    new_player:   { src: 'new', key: 'settings.new_player', en: 'New video player', da: 'Ny videoafspiller', fo: 'Nýggjur filmsspælari' },
    new_player_sub:{ src: 'new', key: 'settings.new_player_sub', en: 'A new look for films and episodes, on this device only. It is still being tried out: switch back here at any time.', da: 'Et nyt udseende til film og afsnit, kun på denne enhed. Det er stadig på prøve: du kan altid skifte tilbage her.', fo: 'Ein nýggj útsjónd til filmar og partar, bert á hesi eindini. Hon er enn á royndarstigi: tú kanst altíð skifta aftur her.' }
  };

  S.LANG = 'en';
  S.t = function (name, vars) {
    var r = S.STR[name];
    if (!r) return '«' + name + '»';
    var s = r[S.LANG] || r.en;
    if (vars) for (var k in vars) s = s.split('{' + k + '}').join(vars[k]);
    return s;
  };

  /* The Compose theme's colours the Settings rows need and ravilo.css does not carry (Colors.kt). */
  S.TODAY = {
    aurora: { accent: '#7b6ef0', onAccent: '#ffffff', ring: '#8e82ff', surfaceVariant: '#1b2031', text: '#f3f4fb', text2: '#aeb4cb' }
  };

  window.PD = S;
})();
