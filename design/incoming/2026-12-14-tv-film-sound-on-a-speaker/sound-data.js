/* ================================================================================================
   sound-data.js — EVERY number and EVERY string this round draws, in one place.

   PROCESS.md: "Derive every number in every picture from one array." Nothing in sound-kit.js
   carries a literal level, percentage, timecode, room name or sentence; it reads them from here.
   So "do these pictures agree with each other?" is something a reviewer can check rather than
   trust, and a stand-in the brief named exactly cannot drift between two frames.

   THE STAND-IN CORPUS IS THE BRIEF'S, EXACTLY. Film, TV, viewer, the other household member, the
   three speakers with their hardware and the busy reason, every level, both delay values. The one
   thing the brief did not name is the film's own audio and subtitle tracks, which Option B's
   picker cannot be drawn without: those are taken unchanged from the existing corpus in
   design/ravilo/ravilo-app.js (the Faroese film's track set), per SKILL-house.md's "reuse a name
   before inventing one".

   STRINGS CARRY THEIR PROVENANCE. Every row in STR is tagged `shipped` (the key already exists in
   i18n/*.json and its Danish and Faroese are the shipped ones, not a draft) or `new` (this round
   drafts all three). The REPORT lists them flat. SKILL-house.md: the shipped i18n wins wherever a
   string already exists, and a disagreement with the brief's draft is information, not a defect —
   there are two of those and they are called out below.
   ================================================================================================ */
(function () {
  'use strict';

  var S = {};

  /* ---- the film, from the brief ------------------------------------------------------------ */
  S.FILM = {
    title: 'Cannery Lights',
    year: 2019,
    runtimeMin: 112,              /* 1 h 52 min */
    atSec: 41 * 60 + 12,          /* 0:41:12 */
    atLabel: '0:41:12',
    durLabel: '1:52:00',
    bufferedPct: 46,              /* canvas: ahead of the playhead, no requirement attached */
  };
  S.FILM.playedPct = +(S.FILM.atSec / (S.FILM.runtimeMin * 60) * 100).toFixed(2);   /* 36.79 */

  /* ---- the people and the set -------------------------------------------------------------- */
  S.TV = 'Stue TV';
  S.VIEWER = 'Eyð';
  S.OTHER = 'Jógvan';

  /* ---- the speakers the TV found ----------------------------------------------------------- */
  /* `level` is the room's own volume. `busyApp` is the brief's busy reason, rendered through the
     SHIPPED cast.busy_with ("Busy · {app}") rather than a sentence of this round's own. */
  S.TV_ROW = { id: 'tv', key: 'this_tv', tv: true };
  S.SPEAKERS = [
    { id: 'stue',   name: 'Stue',         model: 'Nest Wifi point', level: 35 },
    { id: 'gaeste', name: 'Gæsteværelse', model: 'Nest Wifi point', level: 50 },
    { id: 'sove',   name: 'Soveværelse',  model: 'Nest Mini', busyApp: S.OTHER + '’s music' },
  ];
  S.byId = function (id) {
    if (id === 'tv') return S.TV_ROW;
    for (var i = 0; i < S.SPEAKERS.length; i++) if (S.SPEAKERS[i].id === id) return S.SPEAKERS[i];
    return null;
  };

  /* ---- the levels and the delay, from the brief -------------------------------------------- */
  S.MASTER = 40;          /* the group's master Volume */
  S.KEY_VOL = 40;         /* what the remote's volume keys have just set on Stue (state 7) */
  S.DELAY_DEFAULT = 0;    /* what the row reads at its default */
  S.DELAY_FOCUSED = 40;   /* the focused-delay state */
  S.DELAY_MIN = -300;
  S.DELAY_MAX = 300;
  S.DELAY_STEP = 10;
  S.TOAST_SECONDS = 5;    /* FR-2, FR-7, FR-10 all say 5 s */
  S.START_TIMEOUT = 8;    /* FR-2 */

  /* ---- the film's tracks (corpus, not invention) -------------------------------------------- */
  S.AUDIO = [
    { label: 'Føroyskt', lang: 'fo', fmt: 'Surround 5.1', def: true },
    { label: 'Dansk', lang: 'da', fmt: 'Surround 5.1', note: 'Dubbed' },
    { label: 'English', lang: 'en', fmt: 'Stereo', note: 'Dubbed' },
    { label: 'Director’s commentary', lang: null, fmt: 'Stereo' },
  ];
  S.AUDIO_SEL = 0;

  /* ================================================================================================
     STRINGS
     `src: 'shipped'` — the key exists in i18n/*.json today; da and fo below are the SHIPPED values.
     `src: 'new'`     — this round drafts all three; a native speaker checks da and fo before release.
     ================================================================================================ */
  S.STR = {
    /* ---- reused, unchanged --------------------------------------------------------------- */
    speakers:      { src: 'shipped', key: 'tv.speakers',       en: 'Speakers', da: 'Højttalere', fo: 'Hátalarar' },
    add_speaker:   { src: 'shipped', key: 'group.add_speaker', en: 'Add a speaker…', da: 'Tilføj en højttaler…', fo: 'Legg ein hátalara afturat…' },
    room_left:     { src: 'shipped', key: 'group.left',        en: '{room} left', da: '{room} forlod gruppen', fo: '{room} fór úr bólkinum' },
    volume:        { src: 'shipped', key: 'cast.volume',       en: 'Volume', da: 'Lydstyrke', fo: 'Ljóðstyrki' },
    connecting:    { src: 'shipped', key: 'cast.connecting',   en: 'Connecting to {speaker}…', da: 'Forbinder til {speaker}…', fo: 'Sambindur við {speaker}…' },
    busy_with:     { src: 'shipped', key: 'cast.busy_with',    en: 'Busy · {app}', da: 'Optaget · {app}', fo: 'Upptikið · {app}' },
    keys:          { src: 'shipped', key: 'tv.speakers_keys',  en: 'Up and down: rooms · Left and right: volume · OK: mute · Back: close',
                                                               da: 'Op og ned: rum · Venstre og højre: lydstyrke · OK: slå lyden fra · Tilbage: luk',
                                                               fo: 'Upp og niður: rúm · Vinstru og høgru: ljóðstyrki · OK: doyv · Aftur: lat aftur' },
    /* The brief drafts "Open Ravilo on an Android phone at home to add a speaker". A string that
       says this is ALREADY SHIPPED, in all three languages. Drawn both ways in the strings study;
       the REPORT recommends the shipped one and mints no key. */
    needs_phone:   { src: 'shipped', key: 'group.needs_phone', en: 'Adding a speaker needs Ravilo open on an Android phone nearby',
                                                               da: 'For at tilføje en højttaler skal Ravilo være åben på en Android-telefon i nærheden',
                                                               fo: 'Fyri at leggja ein hátalara afturat má Ravilo vera opið á einari Android-telefon í nándini' },
    /* The transport button's SHIPPED words are "Audio & Subs", not the mockup's "Audio &
       Subtitles" and not the brief's "audio & subtitles picker" — design/ravilo/ravilo-player.js
       disagrees with i18n/*.json here and the shipped string wins (SKILL-house.md). */
    tracks_btn:    { src: 'shipped', key: 'player.audio_subs', en: 'Audio & Subs', da: 'Lyd & undertekster', fo: 'Ljóð & undirtekstir' },
    tab_audio:     { src: 'shipped', key: 'player.tab_audio',  en: 'Audio', da: 'Lyd', fo: 'Ljóð' },
    tab_subs:      { src: 'shipped', key: 'pl.subtitles',      en: 'Subtitles', da: 'Undertekster', fo: 'Undirtekstir' },

    /* ---- the brief's drafts, drawn as written --------------------------------------------- */
    this_tv:       { src: 'new', key: 'tv.this_tv',        en: 'This TV', da: 'Dette tv', fo: 'Hetta sjónvarpið' },
    sound_on:      { src: 'new', key: 'tv.sound_on',       en: 'Sound on {speaker}', da: 'Lyd på {speaker}', fo: 'Ljóð á {speaker}' },
    unavailable:   { src: 'new', key: 'tv.speaker_absent', en: '{speaker} isn’t available — sound is on the TV',
                                                            da: '{speaker} er ikke tilgængelig — lyden er på tv’et',
                                                            fo: '{speaker} er ikki tøkur — ljóðið er á sjónvarpinum' },
    stopped:       { src: 'new', key: 'tv.speaker_stopped', en: '{speaker} stopped — sound is back on the TV',
                                                            da: '{speaker} stoppede — lyden er tilbage på tv’et',
                                                            fo: '{speaker} steðgaði — ljóðið er aftur á sjónvarpinum' },
    delay:         { src: 'new', key: 'tv.audio_delay',     en: 'Audio delay', da: 'Lydforsinkelse', fo: 'Ljóðseinking' },
    needs_phone_brief: { src: 'new', key: '(brief draft)',  en: 'Open Ravilo on an Android phone at home to add a speaker',
                                                            da: 'Åbn Ravilo på en Android-telefon derhjemme for at tilføje en højttaler',
                                                            fo: 'Lat Ravilo upp á eini Android-telefon heima fyri at leggja ein hátalara afturat' },

    /* ---- this round's own, because a state in the brief has no words for it ---------------- */
    /* The panel's one shipped hint line cannot answer for the CHOICE state: nothing is on a
       speaker yet, so Left/Right change nothing and OK must choose, not mute. */
    keys_pick:     { src: 'new', key: 'tv.speakers_keys_pick',  en: 'Up and down: speakers · OK: choose · Back: close',
                                                                da: 'Op og ned: højttalere · OK: vælg · Tilbage: luk',
                                                                fo: 'Upp og niður: hátalarar · OK: vel · Aftur: lat aftur' },
    /* FR-9 gives Left/Right to the delay, which is the panel's volume gesture. The row needs its
       own hint and the brief says so. OK is deliberately absent — see the REPORT's open question. */
    keys_delay:    { src: 'new', key: 'tv.speakers_keys_delay', en: 'Left and right: 10 ms at a time · Up and down: rows · Back: close',
                                                                da: 'Venstre og højre: 10 ms ad gangen · Op og ned: rækker · Tilbage: luk',
                                                                fo: 'Vinstru og høgru: 10 ms í senn · Upp og niður: rað · Aftur: lat aftur' },
    sound_plays_on:{ src: 'new', key: 'tv.sound_plays_on',      en: 'Sound plays on', da: 'Lyden spiller på', fo: 'Ljóðið spælir á' },
    /* Option B only: the crumb's secondary slot, which in R195 carries "{n} versions". */
    found_n:       { src: 'new', key: 'tv.speakers_found',      en: '{n} speakers found', da: '{n} højttalere fundet', fo: '{n} hátalarar funnir' },
  };

  /* A string, in the chosen language, with {placeholders} filled. */
  S.LANG = 'en';
  S.t = function (name, vars) {
    var r = S.STR[name];
    if (!r) return '«' + name + '»';
    var s = r[S.LANG] || r.en;
    if (vars) for (var k in vars) s = s.split('{' + k + '}').join(vars[k]);
    return s;
  };

  /* FR-10's place line: one room, then two, then "{first} + {n}". */
  S.placeLine = function (ids) {
    var names = ids.map(function (id) { return S.byId(id).name; });
    if (names.length <= 2) return names.join(' + ');
    return names[0] + ' + ' + (names.length - 1);
  };

  /* The signed, zero-padded delay the row shows. */
  S.delayLabel = function (ms) { return (ms >= 0 ? '+' : '−') + Math.abs(ms) + ' ms'; };

  window.SND = S;
})();
