/* ================================================================================================
   fo-data.js — TV focus as a colour fill (direction B). The one-focus-look kit as the picture-edge
   round left it (white face + answer e), with B added: S.B below is everything B decides, and the
   frames at the foot are this round's. The white face stays in the kit as the "today" column.

   (The one-look header, unchanged:) Every value a picture in this round shows comes from here:
   the four TV themes, the rule (one line per kind of focus stop), the six looks of the today strip,
   the strings, the stand-ins, the frames and the motions. fo-kit.js builds; this file decides.

   Loads after ../../ravilo/ravilo-data.js (window.RAVILO — the stand-in corpus, reused as it is).

   UNITS. The TV stage is 1920 × 1080 and 1 dp is 2 stage px (an Android TV at 320 dpi is 960 × 540 dp).
   Sizes below are in dp, as the Kotlin writes them, and the kit multiplies by two.
   ================================================================================================ */
(function () {
  'use strict';
  var R = window.RAVILO, S = {};

  /* ---- the four themes a TV offers (SettingsScreen.kt:1697), from theme/Colors.kt ---------------
     face / faceInk are the decided focus: the theme's own `text` as the face, one dark ink on it
     (the player's second pass: var(--ink) face, #0a0c13 label). */
  S.THEMES = {
    aurora:   { bg: '#0a0c13', surface: '#161a28', sv: '#1b2031', card: '#0e111b', accent: '#7b6ef0', accentDim: '#3c2c8a', onAccent: '#ffffff', onAccentDim: '#ffffff',
                text: '#f3f4fb', soft: '#aeb4cb', dim: '#6b7290', ring: '#8e82ff', glow: 'rgba(123,110,240,.55)', acc2: '#3fb6f5', r: 12 },
    midnight: { bg: '#04101a', surface: '#0a1c28', sv: '#0e2533', card: '#07151f', accent: '#19d6c6', accentDim: '#0a3d38', onAccent: '#04101a', onAccentDim: '#ffffff',
                text: '#eafcff', soft: '#9fc2cf', dim: '#5a7d8a', ring: '#28e6d6', glow: 'rgba(40,230,214,.5)', acc2: '#2a8cf0', r: 14 },
    noir:     { bg: '#080807', surface: '#16140f', sv: '#1f1c15', card: '#0d0c0a', accent: '#f5b542', accentDim: '#7a5b1f', onAccent: '#08070a', onAccentDim: '#ffffff' /* shipped #08070a is 3.2 : 1 on #7a5b1f — see REPORT */,
                text: '#f7f3ea', soft: '#c7bfae', dim: '#807868', ring: '#ffcf6b', glow: 'rgba(255,207,107,.5)', acc2: '#e0792f', r: 6 },
    graphite: { bg: '#1c1c1f', surface: '#2a2a2e', sv: '#323237', card: '#242428', accent: '#4f8ef0', accentDim: '#1e3a66', onAccent: '#ffffff', onAccentDim: '#ffffff',
                text: '#f2f2f4', soft: '#b4b4bb', dim: '#85858d', ring: '#4f8ef0', glow: 'rgba(79,142,240,.5)', acc2: '#6fb0f5', r: 10 }
  };
  S.FACE_INK = '#0a0c13';                 /* the label on a white face, every theme */
  S.FACE_SOFT = 'rgba(10,12,19,.72)';     /* second line on a white face (a date, a role) */
  S.PLATE_REST = '#7e818c';               /* Studios / Networks logo plate at rest — see the rule, kind `studio` */
  S.PLATE_LOGO = '#1b1e2b';               /* TaxonomyScreen.kt:304 — the one dark ink on the plate, unchanged */
  S.DANGER = '#e0393a';                   /* SettingsScreen.kt ConfirmOverlay: the Sign out button */

  /* ---- growth: three amounts where there were nine --------------------------------------------- */
  S.GROW = { pic: 1.10, ctl: 1.05, row: 1.00 };

  /* ---- the rule: one line per kind of focus stop -------------------------------------------------
     group   the sheet it is drawn on
     grow    pic | ctl | row
     rest / focus / sel / selFocus   the words of the spec table (REPORT.md prints these verbatim)
     sel     null where the kind has no selected state (its two cells stay empty on the sheet)
     today   the look number(s) from the brief's count of 23
     tizen   the Samsung stylesheet family it maps to today (1 tiles · 2 flush ring + lightened face ·
             3 box-shadow ring · 4 white inversion · 5 border colour · 6 profile ring) → after: W (white face)
             or P (picture answer)
     A picture kind carries pic:true; its focus cell is drawn twice, a and b. */
  var W = 'White face (`text`), label `#0a0c13`; the resting edge, if any, is gone';
  S.RULE = [
    /* ---- buttons -------------------------------------------------------------------------------- */
    { id: 'primary', group: 'buttons', name: 'Primary button', grow: 'ctl', today: '6', tizen: '2 → W',
      rest: 'Fill `primaryRest` (the theme\'s dim accent), label `onAccentDim`', focus: W, sel: null },
    { id: 'secondary', group: 'buttons', name: 'Secondary button', grow: 'ctl', today: '7', tizen: '2 → W',
      rest: 'A soft fill, `text` at 14 %, no edge; label `text` (2026-12-28: was a 1 dp edge in `textSecondary` at 40 %)', focus: W + ' — one fill becomes another, nothing is drawn outside', sel: null },
    { id: 'danger', group: 'buttons', name: 'Destructive button (Sign out)', grow: 'ctl', today: '16', tizen: '2 → W',
      rest: 'Fill `#e0393a`, label white', focus: W, sel: null },
    { id: 'icon', group: 'buttons', name: 'Round icon button (top bar Search)', grow: 'ctl', today: '20', tizen: '4 → W',
      rest: 'No fill, glyph in `text`', focus: 'White disc, glyph `#0a0c13`; nothing outside the circle', sel: null },
    { id: 'link', group: 'buttons', name: 'Text link (Search › Clear)', grow: 'ctl', today: '23', tizen: '3 → W',
      rest: 'Word in `accent`, no fill', focus: 'A white face appears behind the word (8 dp × 4 dp padding, radius 8 dp), word `#0a0c13`; no underline', sel: null },
    { id: 'hero', group: 'buttons', name: 'Hero buttons (on the picture)', grow: 'ctl', today: '6, 7', tizen: '2 → W',
      rest: 'As primary / secondary, over the hero\'s scrim — Home\'s hero and the title page\'s', focus: W + ', plus a 12 dp shadow under the face — the one place a face stands on a picture. The hero itself draws nothing (R374)', sel: null },
    /* ---- chips, pills, tabs --------------------------------------------------------------------- */
    { id: 'chip', group: 'chips', name: 'Chip that filters (genre, facet, Coming Soon, TV guide category)', grow: 'ctl', today: '18', tizen: '— → W',
      rest: 'Fill `surfaceVariant`, label `textSecondary`', focus: W,
      sel: 'Fill `accentDim`, label `onAccentDim` SemiBold, a ✓ before the word', selFocus: 'White face, label and ✓ `#0a0c13`, SemiBold' },
    { id: 'gchip', group: 'chips', name: 'Chip that leads somewhere (genre on a title page)', grow: 'ctl', today: '19', tizen: '— → W',
      rest: 'Fill `text` at 6 %, label `textSecondary`; the lead chip `accent` at 22 % with its 1 dp edge', focus: W + '; the › arrow fades in', sel: null },
    { id: 'season', group: 'chips', name: 'Season pill', grow: 'ctl', today: '5', tizen: '— → W',
      rest: 'Fill `surfaceVariant`, label `textSecondary`', focus: W,
      sel: 'Fill `accentDim`, label `onAccentDim` SemiBold, a 3 dp bar under the word in `onAccentDim`', selFocus: 'White face, label and bar `#0a0c13`' },
    { id: 'tab', group: 'chips', name: 'Top-nav tab', grow: 'ctl', today: '22', tizen: '4 → W',
      rest: 'No fill, label `textSecondary`', focus: W,
      sel: 'Label `text` SemiBold and a 3 dp `accent` bar under the word', selFocus: 'White face, label and bar `#0a0c13`' },
    { id: 'seg', group: 'chips', name: 'Segment (Discover)', grow: 'ctl', today: '22', tizen: '4 → W',
      rest: 'No fill inside the strip, label `textSecondary`', focus: W,
      sel: 'Label `text` SemiBold and a 3 dp `accent` bar under the word', selFocus: 'White face, label and bar `#0a0c13`' },
    { id: 'date', group: 'chips', name: 'Date in the Coming Soon strip', grow: 'ctl', today: '22', tizen: '— → W',
      rest: 'Fill `surfaceVariant`; weekday and month `textSecondary`, day `text`, count `accent`', focus: W + '; every line `#0a0c13`, the count too', sel: null },
    /* ---- rows ----------------------------------------------------------------------------------- */
    { id: 'row', group: 'rows', name: 'List row (profile menu, popover, sign-out choice)', grow: 'row', today: '17', tizen: '4 → W',
      rest: 'No fill, label `textSecondary`', focus: W + '; the row does not grow',
      sel: 'A radio: 11 dp ring and dot in `accent`, label `text`', selFocus: 'White face, label and radio `#0a0c13`' },
    { id: 'switch', group: 'rows', name: 'Row with a switch', grow: 'row', today: '16', tizen: '2 → W',
      rest: 'Fill `surfaceVariant`; switch On = `accentDim` pill, word and knob on the right; Off = outlined pill, word and knob on the left', focus: W + '; the switch redrawn in `#0a0c13`: On filled, Off outlined. On and Off differ by fill, position and word', sel: null },
    { id: 'pills', group: 'rows', name: 'Row with a choice of pills (theme, quality)', grow: 'ctl', today: '18', tizen: '2 → W',
      rest: 'Pill fill `surfaceVariant`, label `textSecondary`', focus: W + ' on the pill; the row has no face of its own',
      sel: 'Fill `accentDim`, label `onAccentDim` SemiBold, a ✓ before the word', selFocus: 'White face, label and ✓ `#0a0c13`' },
    { id: 'opens', group: 'rows', name: 'Row that opens a dialog', grow: 'row', today: '16, 17', tizen: '2 → W',
      rest: 'Fill `surfaceVariant`, label `text`, › in `textSecondary`', focus: W + '; › `#0a0c13`', sel: null },
    /* ---- fields --------------------------------------------------------------------------------- */
    { id: 'field', group: 'fields', name: 'Text field (sign-in, server address)', grow: 'row', today: '16', tizen: '5 → W',
      rest: 'Fill `surfaceVariant`, text `text`, placeholder `textSecondary`', focus: 'White face, text `#0a0c13`, placeholder at 60 %, a 2 dp caret in `accentDim`', sel: null },
    { id: 'search', group: 'fields', name: 'Search field', grow: 'row', today: '16', tizen: '3 → W',
      rest: 'Fill `surfaceVariant`, glyph and text as the field', focus: 'As the text field; the glyph `#0a0c13`', sel: null },
    /* ---- pictures ------------------------------------------------------------------------------- */
    { id: 'poster', group: 'pics', pic: true, name: 'Poster tile', grow: 'pic', today: '1', tizen: '1 → P',
      rest: 'The picture; title under it in `textSecondary` Medium', focus: 'a · 3 dp white line flush inside the picture\'s own edge · b · the picture lifts on a shadow, the title under it becomes a white plate with dark text', sel: null },
    { id: 'land', group: 'pics', pic: true, name: 'Landscape tile with progress', grow: 'pic', today: '1', tizen: '1 → P',
      rest: 'The still, progress bar on its foot; title and the time left under it', focus: 'As the poster; the progress bar stays as it is', sel: null },
    { id: 'square', group: 'pics', pic: true, name: 'Square tile', grow: 'pic', today: '1', tizen: '1 → P', rest: 'As the poster', focus: 'As the poster', sel: null },
    { id: 'seeall', group: 'pics', name: 'See all tile', grow: 'pic', today: '1', tizen: '1 → W',
      rest: 'Fill `card`, → in `accent`, words in `text`', focus: 'White face, arrow and words `#0a0c13`. It sits in a row of pictures, so it grows as they do', sel: null },
    { id: 'episode', group: 'pics', pic: true, name: 'Episode card', grow: 'pic', today: '4', tizen: '1 → P',
      rest: 'The still; title and meta under it', focus: 'As the poster; in b the title and meta are one plate', sel: null },
    { id: 'cast', group: 'pics', pic: true, name: 'Cast face', grow: 'pic', today: '3', tizen: '1 → P',
      rest: 'The photo in a circle; name and role under it', focus: 'a · 3 dp white line inside the circle · b · name and role on a white plate, centred', sel: null },
    { id: 'avatar', group: 'pics', pic: true, name: 'Profile avatar (Who\'s watching)', grow: 'pic', today: '16', tizen: '6 → P',
      rest: 'The picture in a circle; name under it', focus: 'As the cast face', sel: null },
    { id: 'baravatar', group: 'pics', pic: true, name: 'Top-bar avatar', grow: 'ctl', today: '20', tizen: '4 → P',
      rest: 'The picture in a 40 dp circle; no label', focus: 'a · 3 dp white line inside the circle · b · it has no label to turn white, so the disc itself becomes a white face with the initial in `#0a0c13`', sel: null },
    { id: 'channel', group: 'pics', name: 'Channel card', grow: 'ctl', today: '2', tizen: '1 → W',
      rest: 'Fill `accent` at 28 % over `card`; logo and name in `text`', focus: 'White face; name, number and a re-inked logo `#0a0c13`', sel: null },
    { id: 'studio', group: 'pics', name: 'Studio / Network card (logo plate)', grow: 'ctl', today: '14', tizen: '— → W',
      rest: 'The logo plate at rest is `#7e818c` — no longer the near-white `#e8eaf0`, because white now means focus. The logo keeps its dark ink', focus: 'The plate turns white; the logo is already dark', sel: null },
    { id: 'genre', group: 'pics', name: 'Genre card', grow: 'ctl', today: '14', tizen: '— → W',
      rest: 'Fill `surfaceVariant`, name `text`', focus: W, sel: null },
    { id: 'app', group: 'pics', pic: true, name: 'Apps tile', grow: 'pic', today: '15', tizen: '— → P',
      rest: 'The app\'s banner; name under it', focus: 'As the poster', sel: null },
    { id: 'upcoming', group: 'pics', pic: true, name: 'Coming Soon card', grow: 'pic', today: '1', tizen: '1 → P',
      rest: 'The backdrop; title and time under it', focus: 'As the poster', sel: null },
    /* ---- the rest ------------------------------------------------------------------------------- */
    { id: 'guide', group: 'other', name: 'TV guide cell', grow: 'row', today: '16', tizen: '— → W',
      rest: 'Fill `surfaceVariant`; airing now `accentDim` with a 3 dp progress bar and the word *Nú*', focus: W + '; the bar and *Nú* `#0a0c13`. Cells abut, so none grows', sel: null },
    { id: 'synopsis', group: 'other', name: 'Synopsis block', grow: 'row', today: '21', tizen: '— → W',
      rest: 'Text `textSecondary`, no face (the face\'s padding is reserved so nothing moves)', focus: 'A white face behind the block, text `#0a0c13`, *More* `#0a0c13` SemiBold', sel: null },
    { id: 'dialog', group: 'other', name: 'Dialog buttons (Sign out)', grow: 'ctl', today: '16', tizen: '2 → W',
      rest: 'Cancel: fill `surfaceVariant`, label `text`. Confirm: fill `#e0393a`, label white', focus: W, sel: null }
  ];
  S.GROUPS = [
    { id: 'buttons', title: 'Buttons and links' },
    { id: 'chips',   title: 'Chips, pills, tabs and the date strip' },
    { id: 'rows',    title: 'Rows' },
    { id: 'fields',  title: 'Fields' },
    { id: 'pics',    title: 'Pictures and cards' },
    { id: 'other',   title: 'The TV guide, the synopsis, a dialog' }
  ];

  /* ---- the today strip: six kinds as the Kotlin draws them now ---------------------------------- */
  S.TODAY = [
    { id: 'secondary', name: 'Secondary button', today: 'Grows 1.06 and lifts 3 dp; its own edge goes 1 dp grey → 2 dp accent, and a second 2 dp ring is drawn 3 dp outside it, with a 16 dp glow. Two lines in two purples.', where: 'RaviloButton.kt:89, 153-158' },
    { id: 'primary', name: 'Primary button', today: 'Fill goes dim accent → accent; grows 1.06, lifts 3 dp, a 2 dp ring 3 dp outside, a 16 dp glow. White on #7b6ef0 is 3.94 : 1.', where: 'RaviloButton.kt:67-157' },
    { id: 'poster', name: 'Poster tile', today: 'Grows 1.10, a 3 dp ring inside, a 24 dp glow.', where: 'Tile.kt:185-245' },
    { id: 'chip', name: 'Filter chip, selected', today: 'Solid accent at rest; focus adds a 2 dp ring in onAccent. Nothing grows.', where: 'BrowseScreen.kt:438-461, FocusRing.kt:84' },
    { id: 'switch', name: 'Settings row', today: 'A 2 dp ring inside, the label brightens.', where: 'SettingsScreen.kt:1923-1975' },
    { id: 'baravatar', name: 'Top-bar avatar', today: 'A 2 dp ring 4 dp outside the circle. The face does not change.', where: 'AppBar.kt:611-688, 735' }
  ];

  /* ---- strings: shipped where the key exists (i18n/*.json wins); `new` where the round adds one --- */
  S.LANG = 'fo';
  S.STR = {
    home: ['nav.home', 'Home', 'Hjem', 'Heim'], movies: ['nav.movies', 'Movies', 'Film', 'Filmar'], series: ['nav.series', 'Series', 'Serier', 'Seriur'],
    discover: ['nav.discover', 'Discover', 'Opdag', 'Uppdaga'], live: ['livetv.guide_kicker', 'Live TV', 'Live TV', 'Beinleiðis'], apps: ['nav.apps', 'Apps', 'Apps', 'Appir'],
    play: ['action.play', 'Play', 'Afspil', 'Spæl'], resume: ['action.resume', 'Resume', 'Fortsæt', 'Halt fram'], moreInfo: ['action.more_info', 'More Info', 'Mere info', 'Meira kunning'],
    trailer: ['action.trailer', 'Trailer', 'Trailer', 'Trailer'], addList: ['action.add_list', 'Add to My List', 'Tilføj til min liste', 'Legg í mín lista'],
    seeAll: ['action.see_all', 'See all', 'Se alle', 'Sí alt'], all: ['browse.all', 'All', 'Alle', 'Alt'], sort: ['browse.sort', 'Sort', 'Sortér', 'Raða'],
    clear: ['search.clear', 'Clear', 'Ryd', 'Reinsa'], searchPh: ['search.placeholder', 'Search by title...', 'Søg efter titel…', 'Leita eftir heiti…'],
    seeAllTitles: ['search.see_all_titles', 'See all titles', 'Se alle titler', 'Síggj allar heitir'],
    studios: ['seg.studios', 'Studios', 'Studier', 'Studio'], networks: ['seg.networks', 'Networks', 'Stationer', 'Sjónvarpsrásir'], genres: ['seg.genres', 'Genres', 'Genrer', 'Sjangrur'],
    coming: ['seg.coming', 'Coming Soon', 'Snart klar', 'Kemur skjótt'], request: ['seg.request', 'Request', 'Anmod', 'Umbøn'], doRequest: ['action.request', 'Request', 'Anmod', 'Bið um'],
    requestSub: ['request.sub', 'Browse and request what\'s missing', 'Gennemse og anmod om det, der mangler', 'Kanna og bið um tað, sum manglar'],
    upAll: ['up.all', 'All', 'Alle', 'Alt'], upSeries: ['up.series', 'Series', 'Serier', 'Seriur'], upMovies: ['up.movies', 'Movies', 'Film', 'Filmar'],
    upSub: ['up.subtitle', 'What\'s on the way to your library', 'Hvad der er på vej til dit bibliotek', 'Tað, sum er á veg í títt savn'],
    today: ['up.day_today', 'Today', 'I dag', 'Í dag'], tomorrow: ['up.day_tomorrow', 'Tomorrow', 'I morgen', 'Í morgin'],
    guide: ['livetv.guide', 'TV Guide', 'TV-guide', 'Sjónvarpsskrá'], now: ['livetv.now', 'Now', 'Nu', 'Nú'],
    settings: ['nav.settings', 'Settings', 'Indstillinger', 'Stillingar'], appearance: ['settings.appearance', 'Appearance', 'Udseende', 'Útsjónd'],
    language: ['settings.language', 'Language', 'Sprog', 'Mál'], playback: ['settings.playback', 'Playback', 'Afspilning', 'Spæling'], account: ['settings.account', 'Account', 'Konto', 'Konta'],
    autoplay: ['settings.autoplay_next', 'Autoplay next episode', 'Afspil næste episode automatisk', 'Spæl næsta part sjálvvirkandi'],
    stillWatching: ['settings.still_watching', 'Ask if I\'m still watching', 'Spørg om jeg stadig ser med', 'Spyr um eg enn hyggi'],
    on: ['on', 'On', 'Til', 'Á'], off: ['off', 'Off', 'Fra', 'Av'],
    signedIn: ['profile.signed_in', 'Signed in as {name}', 'Logget ind som {name}', 'Innritað/ur sum {name}'],
    pwChange: ['account.pw_change', 'Change password', 'Skift adgangskode', 'Skift loyniorð'],
    signOut: ['profile.sign_out', 'Sign out', 'Log ud', 'Rita út'],
    signOutTitle: ['profile.signout_title', 'Sign out of this phone?', 'Log ud af denne telefon?', 'Rita út av hesi telefonini?'],
    signOutBody: ['profile.signout_body', 'Your TVs and other devices stay signed in. You will need to sign in again to watch here.', 'Dine TV\'er og andre enheder forbliver logget ind. Du skal logge ind igen for at se her.', 'Sjónvørp og aðrar eindir tínar eru framvegis innritaðar. Tú mást rita inn aftur fyri at hyggja her.'],
    signOutStay: ['profile.signout_cancel', 'Stay signed in', 'Forbliv logget ind', 'Verð verandi innritað'],
    switchProfile: ['profile.switch', 'Switch profile', 'Skift profil', 'Skift vanga'],
    who: ['profile.who', 'Who\'s watching?', 'Hvem ser?', 'Hvør hyggur?'],
    signInTitle: ['login.title', 'Sign in', 'Log ind', 'Rita inn'], username: ['login.username', 'Username', 'Brugernavn', 'Brúkaranavn'], password: ['login.password', 'Password', 'Kodeord', 'Loyniorð'],
    signInSub: ['login.subtitle', 'Use your username and password to sign in on this device.', 'Brug dit brugernavn og kodeord for at logge ind på denne enhed.', 'Brúka títt brúkaranavn og loyniorð fyri at rita inn á hesa eindina.'],
    appsTitle: ['apps.all_title', 'All apps', 'Alle apps', 'Allar appir'], appsSub: ['apps.subtitle', 'Open another app, the TV\'s settings, or the TV\'s own home screen.', 'Åbn en anden app, tv\'ets indstillinger eller tv\'ets egen startskærm.', 'Lat upp eina aðra app, stillingarnar hjá sjónvarpinum ella heimaskíggjan hjá sjónvarpinum.'],
    tvSettings: ['apps.tv_settings', 'TV settings', 'Tv-indstillinger', 'Sjónvarpsstillingar'], pinned: ['apps.pinned_mark', 'Pinned', 'Fastgjort', 'Fest'],
    episodes: ['detail.episodes', 'Episodes', 'Episoder', 'Partar'], season: ['detail.season', 'Season', 'Sæson', 'Sesong'], cast: ['detail.cast', 'Cast & Crew', 'Medvirkende', 'Leikarar og framleiðsla'],
    more: ['action.more', 'More', 'Mere', 'Meira'], shuffle: ['detail.shuffle', 'Shuffle', 'Bland', 'Blanda'],
    myList: ['nav.my_list', 'My List', 'Min liste', 'Mín listi'],
    resumeEp: ['detail.resume_episode', '{resume} · {code} · {n} min left', '{resume} · {code} · {n} min tilbage', '{resume} · {code} · {n} min eftir'],
    minLeft: ['action.resume_mins_left', '{n} min left', '{n} min tilbage', '{n} min eftir'],
    keyboard: ['new', 'On-screen keyboard', 'Skærmtastatur', 'Skíggjaknappaborð'],
    audioSubs: ['player.audio_subs', 'Audio & Subs', 'Lyd & undertekster', 'Ljóð & undirtekstir'], next: ['player.next', 'Next', 'Næste', 'Næsti'],
    endsAt: ['player.ends_at', 'Ends at {time}', 'Slutter {time}', 'Liðugt kl. {time}'],
    tabAudio: ['player.tab_audio', 'Audio', 'Lyd', 'Ljóð'], tabSubs: ['player.tab_subtitles', 'Subtitles', 'Undertekster', 'Undirtekstir']
  };
  S.t = function (k, vars) {
    var r = S.STR[k]; if (!r) return k;
    var s = r[{ en: 1, da: 2, fo: 3 }[S.LANG]] || r[1];
    if (vars) Object.keys(vars).forEach(function (v) { s = s.replace('{' + v + '}', vars[v]); });
    return s;
  };

  /* ---- stand-ins: the corpus, and two posters that break a focus mark ------------------------- */
  S.NEAR_WHITE = 'linear-gradient(160deg, #f6f4ee 0%, #ebe7dd 60%, #ddd8cc 100%)';
  S.NEAR_BLACK = 'linear-gradient(160deg, #0c0d10 0%, #08090b 60%, #050607 100%)';
  function art(t) { return t === 'Glasberget' ? S.NEAR_WHITE : t === 'Phantom Circuit' ? S.NEAR_BLACK : R.grad(t); }
  S.art = art;
  S.VIEWER = R.profiles[0];               /* Eyð, fo */
  S.PROFILES = R.profiles.slice(0, 3);    /* Eyð, Olivar, Marjun */
  S.HOST = 'jf.example.net';

  /* Home: the hero, Continue Watching (landscape), then posters. Glasberget is the near-white poster,
     Phantom Circuit the near-black one; both in the second row, as the brief asks. */
  S.HERO = { title: 'Nordvest', year: 2023, genre: 'Crime · Drama · Mystery', age: '16', seasons: 3,
    syn: 'Detective Sigrun Restorff steps off the ferry into the town that raised her — and a body that won’t let her leave.' };
  S.CONTINUE = [
    { t: 'Nordvest', sub: 'S2 E3 · Djúpið', left: 32, pct: 45 }, { t: 'Havets Hjarta', sub: 'S2 E1', left: 47, pct: 12 },
    { t: 'Cosmos Laundromat', sub: '', left: 3, pct: 78 }, { t: 'Arvur', sub: 'S1 E2', left: 38, pct: 30 }
  ];
  S.POSTERS = ['Hraðar Ljós', 'Arvur', 'Glasberget', 'Frostbarn', 'Phantom Circuit', 'Tórshavn 1918', 'Jarnvegur'];
  S.POSTERS2 = ['Iron Veil', 'Midnight Sun Patrol', 'Havets Fólk', 'Mýrin', 'Fjollerne í Nord', 'Nordvest', 'Spring'];
  S.YEARS = { 'Hraðar Ljós': 2024, 'Arvur': 2023, 'Glasberget': 2024, 'Frostbarn': 2024, 'Phantom Circuit': 2023, 'Tórshavn 1918': 2020, 'Jarnvegur': 2022,
    'Iron Veil': 2021, 'Midnight Sun Patrol': 2022, 'Havets Fólk': 2021, 'Mýrin': 2006, 'Fjollerne í Nord': 2020, 'Nordvest': 2023, 'Spring': 2019 };
  /* the library grid: five columns, the last column holds the near-black poster */
  S.GRID = ['Arvur', 'Hraðar Ljós', 'Glasberget', 'Jarnvegur', 'Phantom Circuit', 'Iron Veil', 'Tórshavn 1918', 'Frostbarn', 'Mýrin', 'Cosmos Laundromat'];
  S.GENRE_CHIPS = [{ k: 'all' }, { n: 'Crime', sel: true }, { n: 'Drama', sel: true }, { n: 'Thriller' }, { n: 'Mystery' }, { n: 'Sci-Fi' }, { n: 'Documentary' }];

  S.EPISODES = [
    { n: 1, title: 'Nýtt Ár', mins: 60, pct: 100 }, { n: 2, title: 'Toka', mins: 52, pct: 100 },
    { n: 3, title: 'Djúpið', mins: 58, pct: 45 }, { n: 4, title: 'Skuld', mins: 55, pct: 0 }, { n: 5, title: 'Brot', mins: 57, pct: 0 }
  ];
  S.CAST = R.castFor({ title: 'Nordvest' }).slice(0, 7);

  S.UPCOMING = [
    { t: 'Arvur', line: 'S2 E1 · Nýggj Spor', when: '20:30' }, { t: 'Hraðar Ljós II', line: 'Digital útgáva', when: '' },
    { t: 'Nordvest', line: 'S3 E1 · Heimferð', when: '20:00' }, { t: 'Havets Hjarta', line: 'S3 E6 · Brotsjór', when: '21:00' }
  ];
  /* the date strip: weekday / day / month tabled per language (Chromium has no Faroese locale) */
  S.DAYS = { fo: ['mán', 'týs', 'mik', 'hós', 'frí', 'ley', 'sun'], da: ['man', 'tir', 'ons', 'tor', 'fre', 'lør', 'søn'], en: ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'] };
  S.MONTH = { fo: 'des', da: 'dec', en: 'Dec' };
  S.STRIP = [ { d: 22, w: 1, n: 2 }, { d: 23, w: 2, n: 1 }, { d: 24, w: 3, n: 2 }, { d: 25, w: 4, n: 2 }, { d: 26, w: 5, n: 1 }, { d: 27, w: 6, n: 3 }, { d: 28, w: 0, n: 1 }, { d: 29, w: 1, n: 2 } ];

  S.STUDIOS = [
    { n: 'Varpið', wm: 'Varpið' }, { n: 'Dansk TV', wm: 'Dansk TV' }, { n: 'Kringvarp', wm: 'KRINGVARP' }, { n: 'Universal', wm: 'Universal' },
    { n: 'HBO', wm: 'HBO' }, { n: 'Paramount+', wm: 'Paramount+' }, { n: 'Disney+', wm: 'Disney+' }, { n: 'Viaplay', wm: 'viaplay' }
  ];
  S.REQUESTS = [
    { t: 'Frostbarn', y: 2024, k: 'Seria', st: 'req' }, { t: 'Glasberget', y: 2024, k: 'Seria', st: 'req' },
    { t: 'Hraðar Ljós II', y: 2025, k: 'Filmur', st: 'req' }, { t: 'Tórshavn 1918', y: 2020, k: 'Filmur', st: 'have' }
  ];

  /* the TV guide: invented channels and programmes from ravilo-livetv-data.js, 20:14 */
  S.GUIDE_CATS = [{ n: 'Alt', sel: true }, { n: 'News' }, { n: 'Film' }, { n: 'Nordic' }, { n: 'Documentary' }];
  S.GUIDE_TIMES = ['20:00', '20:30', '21:00', '21:30', '22:00'];
  S.GUIDE = [
    { ch: 'Kringvarp 1', num: 101, p: [['Kvøldnýtíðindi', 0, 30, true], ['Weather & Seas', 30, 30], ['Regional Roundup', 60, 60], ['Late Edition', 120, 30]] },
    { ch: 'Kringvarp 2', num: 102, p: [['Nordvest', 0, 60, true], ['First Frost', 60, 90]] },
    { ch: 'Atlantic Film', num: 109, p: [['The Last Fjord', -30, 110, true], ['Snowbound', 80, 70]] },
    { ch: 'Nature HD', num: 115, p: [['Wild Scandinavia', 0, 30, true], ['Deep Ocean', 30, 60], ['Vanishing Glaciers', 90, 60]] },
    { ch: 'Saga Drama', num: 112, p: [['Hraðar Ljós', -15, 75, true], ['The Crown Road', 60, 90]] },
    { ch: 'Faroese Folk', num: 129, p: [['Live at the Harbour', 0, 90, true], ['Faroese Folk', 90, 60]] }
  ];
  S.GUIDE_NOW = 14;   /* minutes past 20:00 */

  S.APPS = [ { n: 'Sjónvarpsstillingar', g: 'linear-gradient(135deg,#3a3f52,#1b1e2b)', pin: true }, { n: 'Varpið', g: 'linear-gradient(135deg,#0e4f99,#06203f)', pin: true },
    { n: 'Dansk TV', g: 'linear-gradient(135deg,#c8102e,#1a1a1a)' }, { n: 'Kringvarp', g: 'linear-gradient(135deg,#1648d0,#091646)' },
    { n: 'Universal', g: 'linear-gradient(135deg,#0b3d91,#06203f)' }, { n: 'Paramount+', g: 'linear-gradient(135deg,#0064ff,#00204d)' } ];

  /* ---- kept from the narrow redraw (2026-12-28): the secondary button's soft resting fill --------- */
  S.REST_PICK = 14;
  S.TITLE_PAGES = {
    glasberget: { t: 'Glasberget', art: S.NEAR_WHITE, year: 2024, age: '12', q: '4K', n: 2,
      syn: 'A glassblower’s daughter comes home to the island workshop her father left to the sea, and finds it lit.',
      code: 'S01E04', left: 31, pct: 38 },
    phantom: { t: 'Phantom Circuit', art: S.NEAR_BLACK, year: 2023, age: '16', q: '4K', n: 1,
      syn: 'A hardware hacker traces a ghost signal through the city grid and finds someone is tracing her back.',
      code: 'S01E02', left: 44, pct: 22 }
  };

  /* ================================================================================================
     B · COLOUR FILL — everything this round decides, in one place.

     fill      which colour a control's face fills with in focus:
               'ring'   the theme's focusRing (Colors.kt) — the colour answer e already draws on a
                        picture's edge, so a control and a picture in focus are one colour (THE LEAN)
               'accent' the theme's accent, as the brief and the player round drew it
               'deep'   a deeper accent, darkened until a white label passes 4.5 : 1 (the alternative
                        the brief asks for; S.B.DEEP has the numbers)
               'title'  the player round's title colour (the series blue), player frames only
     glow      false = B-flat (fill and growth only); true = B-glow (rises 2 dp, a soft glow of the
               fill's own colour, sized under the gutter, no spread so it has no edge)
     sel       how a selected chip / pill / primary rests:
               'dim'     on accentDim, as shipped (the ✓ / bar stay)
               'neutral' on surfaceVariant like an unselected one, told apart by the ✓ / bar in the
                         accent and the label in `text` SemiBold
     danger    the destructive button: 'tint' rests on red at 24 % and fills solid #ff6b6b in focus
               (THE LEAN) · 'accent' fills with the focus colour · 'bright' rests #e0393a, fills #ff6b6b
     plate     the Studios / Networks logo plate at rest: 'white' #e8eaf0 (back, under B) · 'grey' #7e818c
     ================================================================================================ */
  S.B = {
    LABEL: '#0a0c13',
    DEEP: { aurora: '#7064da', midnight: '#0f8379', noir: '#956e28', graphite: '#4174c5' },   /* white ≥ 4.6 : 1 on each */
    TITLE: '#5b8def',                    /* the player round's series blue */
    DANGER_TINT_A: 0.24, DANGER_FOCUS: '#ff6b6b', DANGER_INK_TINT: '#ffa29c',
    PLATE: { white: '#e8eaf0', grey: '#7e818c' },
    GLOW: { lift: 4, blur: 28, alpha: 0.5, drop: '0 14px 24px -12px rgba(0,0,0,.6)' },   /* stage px: lift 2 dp, blur 14 dp, < the 48 dp gutter */
    LEAN: { fill: 'ring', glow: false, sel: 'dim', danger: 'tint', plate: 'white' }
  };
  S.fillOf = function (skin, fill) {
    var c = S.THEMES[skin];
    return fill === 'accent' ? c.accent : fill === 'deep' ? S.B.DEEP[skin] : fill === 'title' ? S.B.TITLE : fill === 'white' ? c.text : c.ring;
  };

  /* B per kind — the words of the round's rule table (REPORT.md prints these). `F` is "the face fills
     with the focus colour, label #0a0c13"; the white rule's growth and motion are unchanged. */
  var BF = 'Face fills with the focus colour, label `#0a0c13`';
  S.B.RULE = {
    primary: BF + '. Rests on `accentDim` (dim) — the fill is 3.49–7.70 : 1 brighter',
    secondary: BF + '. Rests on `text` at 14 %, no edge',
    danger: 'Rests on red at 24 % with a `#ffa29c` label; fills solid `#ff6b6b`, label `#0a0c13`. Never turns the theme colour',
    icon: 'A disc of the focus colour behind the glyph, glyph `#0a0c13`',
    link: 'A face of the focus colour behind the word (8 × 4 dp), word `#0a0c13`',
    hero: BF + ', and the hero\'s dark shadow under it (the one place a face stands on a picture)',
    chip: BF + '; a selected chip keeps its ✓ in `#0a0c13`',
    gchip: BF + '; the › fades in',
    season: BF + '; the selected one keeps its bar in `#0a0c13`',
    tab: BF + '; the selected one keeps its bar in `#0a0c13`',
    seg: BF + '; the selected one keeps its bar in `#0a0c13`',
    date: BF + '; every line `#0a0c13`',
    row: BF + '; the radio redrawn in `#0a0c13`; the row does not grow',
    switch: BF + '; the switch inverts: On a `#0a0c13` pill with the word in the focus colour, Off an outline',
    pills: BF + ' on the pill; a chosen pill keeps its ✓',
    opens: BF + '; › `#0a0c13`',
    field: BF + '; placeholder at 60 %; the caret `#0a0c13` (was `accentDim`, 3.54 : 1 on the fill in aurora)',
    search: 'As the text field; the glyph `#0a0c13`',
    seeall: BF + '; arrow, words and count `#0a0c13`; grows 1.10 with its row',
    channel: BF + '; logo, name and number `#0a0c13`',
    studio: 'The plate rests near-white `#e8eaf0` again and fills with the focus colour; the logo keeps its dark ink',
    genre: BF,
    guide: BF + '; *Nú* and the progress bar `#0a0c13`; cells abut, so none grows (and B-glow does not lift them)',
    synopsis: 'A face of the focus colour behind the block, text and *More* `#0a0c13`',
    dialog: 'Stay: ' + BF + '. Sign out: as the destructive button'
  };

  /* ---- the frames. id = the PNG's name after the round prefix `tv-focus-fill-` -------------------
     set     screen | theme | player | sheet | motion (frames.html ?set=)
     scr     which screen the kit draws;  f   the focus;  pic   e (the owner's picture answer);  skin
     look    'white' (today) | 'flat' | 'glow';  fill / sel / danger / plate as S.B above (default LEAN) */
  S.FRAMES = [];
  function F(set, id, scr, f, o) {
    var x = { set: set, id: id, scr: scr, f: f, pic: 'e', skin: 'aurora', look: 'flat', fill: S.B.LEAN.fill, sel: S.B.LEAN.sel, danger: S.B.LEAN.danger, plate: S.B.LEAN.plate };
    if (o) Object.keys(o).forEach(function (k) { x[k] = o[k]; });
    S.FRAMES.push(x);
  }
  /* the white-face round's frame numbers: aurora, each in B-flat and B-glow */
  var SCREENS = [
    ['01-home-poster', 'home-rows', 'p-row2-2'],
    ['02-home-hero-play', 'home-hero', 'hero-play'],
    ['02-home-hero-more', 'home-hero', 'hero-more'],
    ['03-home-tab', 'home-hero', 'tab-1'],
    ['05-film-chip', 'grid', 'chip-1'],
    ['05-film-chip-unselected', 'grid', 'chip-3'],
    ['07-search-field', 'search', 'search-field', { typed: 'Nordv', kb: true }],
    ['12-guide-cell', 'guide', 'gc-0-1'],
    ['12-guide-cell-airing', 'guide', 'gc-1-0'],
    ['12-guide-category', 'guide', 'cat-0'],
    ['13-settings-switch', 'settings', 'set-autoplay'],
    ['13-settings-theme', 'settings', 'theme-aurora'],
    ['14-settings-dialog-stay', 'settings', 'dlg-stay', { dialog: true }],
    ['14-settings-dialog-signout', 'settings', 'dlg-out', { dialog: true }],
    ['16-signin-field', 'signin', 'si-user', { typed: 'eyd' }],
    ['18-series-episode', 'series', 'ep-2'],
    ['18-series-season', 'series', 'season-1'],
    ['18-series-cast', 'series', 'cast-1']
  ];
  ['flat', 'glow'].forEach(function (lk) {
    SCREENS.forEach(function (s) { F('screen', lk + '-aurora-' + s[0], s[1], s[2], (function () { var o = { look: lk }; if (s[3]) Object.keys(s[3]).forEach(function (k) { o[k] = s[3][k]; }); return o; })()); });
  });
  /* today's white face beside them, the same aurora frames that change the most */
  [['02-home-hero-play', 'home-hero', 'hero-play'], ['05-film-chip', 'grid', 'chip-1'], ['13-settings-theme', 'settings', 'theme-aurora'], ['14-settings-dialog-stay', 'settings', 'dlg-stay', { dialog: true }]].forEach(function (s) {
    var o = { look: 'white', plate: 'grey' }; if (s[3]) Object.keys(s[3]).forEach(function (k) { o[k] = s[3][k]; });
    F('screen', 'white-aurora-' + s[0], s[1], s[2], o);
  });
  /* the other three themes on frames 2, 5 and 13 */
  ['midnight', 'noir', 'graphite'].forEach(function (sk) {
    ['flat', 'glow'].forEach(function (lk) {
      F('theme', lk + '-' + sk + '-02-home-hero-play', 'home-hero', 'hero-play', { skin: sk, look: lk });
      F('theme', lk + '-' + sk + '-05-film-chip', 'grid', 'chip-1', { skin: sk, look: lk });
      F('theme', lk + '-' + sk + '-13-settings-theme', 'settings', 'theme-' + sk, { skin: sk, look: lk, themeSel: sk });
      F('theme', lk + '-' + sk + '-13-settings-switch', 'settings', 'set-autoplay', { skin: sk, look: lk, themeSel: sk });
    });
  });
  /* the brief's numbers: the accent as the fill, aurora, the two frames where selected meets focus */
  F('theme', 'accent-aurora-05-film-chip', 'grid', 'chip-1', { fill: 'accent' });
  F('theme', 'accent-aurora-13-settings-theme', 'settings', 'theme-aurora', { fill: 'accent' });
  F('theme', 'neutral-aurora-05-film-chip', 'grid', 'chip-1', { sel: 'neutral' });
  F('theme', 'neutral-aurora-13-settings-theme', 'settings', 'theme-aurora', { sel: 'neutral' });

  /* the player (the Calm player's chrome, a-calmer-video-player… FR-2): the bar, a named button, the
     tracks panel; B-flat and B-glow in the theme's focus colour, and the named button in the title's */
  S.PLAYER = { series: 'NORDVEST', line: 'S2 · E3 · Djúpið', pos: '23:41', left: '34:19', ends: '21:49', pct: 41, clock: '21:14',
    audio: ['Føroyskt · 5.1', 'Dansk · Stereo', 'English · Stereo'], audioOn: 0,
    subs: ['Off', 'Føroyskt', 'Dansk', 'English', 'English · SDH'], subsOn: 1 };
  ['flat', 'glow'].forEach(function (lk) {
    F('player', lk + '-aurora-p1-player-bar', 'player', 'pl-bar', { look: lk });
    F('player', lk + '-aurora-p2-player-button', 'player', 'pl-audio', { look: lk });
    F('player', lk + '-aurora-p3-player-tracks', 'player', 'tr-s-3', { look: lk, panel: true });
  });
  F('player', 'white-aurora-p2-player-button', 'player', 'pl-audio', { look: 'white' });
  F('player', 'title-aurora-p2-player-button', 'player', 'pl-audio', { fill: 'title' });
  F('player', 'title-aurora-p3-player-tracks', 'player', 'tr-s-3', { fill: 'title', panel: true });
  F('player', 'flat-noir-p2-player-button', 'player', 'pl-audio', { skin: 'noir' });
  F('player', 'flat-midnight-p3-player-tracks', 'player', 'tr-s-3', { skin: 'midnight', panel: true });

  /* ---- motion: the second pass's numbers ------------------------------------------------------- */
  S.CURVE = { arrive: 'cubic-bezier(.22,.61,.36,1)' };   /* ravilo.css --ease, Motion.kt EASE */
  S.MOTION = [
    { id: 'focus', ms: 150, curve: 'arrive', what: 'Focus moves to a control or a row', how: 'The face that loses focus fades back to its resting fill as the next one fills white and grows to its amount (1.05, or none for a row). Colour, fill and scale on one curve.', was: 'Springs on the scale and the ring width in eight components; a 200 ms ring fade elsewhere; 120 ms on the tabs', reduced: 'end' },
    { id: 'focus-pic', ms: 150, curve: 'arrive', what: 'Focus moves to a picture', how: 'The picture grows to 1.10 and its line (a) or its plate (b) fills in on the same 150 ms; the shadow under b comes with the growth.', was: 'focusSpring (damping 0.8, stiffness 1500) on the scale, a 200 ms ring fade, a 24 dp glow', reduced: 'end' },
    { id: 'scroll', ms: 300, curve: 'arrive', what: 'A row scrolls to bring the focus into view', how: 'Unchanged — the row\'s own scroll. Focus does not wait for it.', was: 'The same', reduced: 'cut' },
    { id: 'dialog-in', ms: 200, curve: 'arrive', what: 'A dialog opens', how: 'The scrim and the card fade in; the card rises 12 px. The focus lands on the safe button already white.', was: 'Fade, 200 ms', reduced: 'cut' }
  ];
  S.motion = function (id) { for (var i = 0; i < S.MOTION.length; i++) if (S.MOTION[i].id === id) return S.MOTION[i]; return null; };

  window.FO = S;
})();
