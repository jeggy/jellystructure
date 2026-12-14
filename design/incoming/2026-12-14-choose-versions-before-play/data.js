/* CHOOSE WHICH VERSIONS PLAY BEFORE PLAY ALL — the round's one data file.
   design/PROCESS.md: "Derive every number in every picture from one array." Every count, every
   count line and every tick state below is COMPUTED from SONGS by the same two functions the spec
   describes (FR-3's row list, FR-4's filter), so a picture cannot disagree with the report or with
   another picture.

   Stand-ins are the brief's, exactly: viewer Eyd (Eyð), artist Lena Vik (Lena Vík), and the four
   releases. Nothing here names anything the household owns. No cover art: the wordmark fallback
   and the artist circle only. */
(function () {

  /* ---- the ten version types, in 292's order, with MusicVersionDefaults.TYPES' colours ----
     shared/src/commonMain/kotlin/dev/jellystructure/shared/tv/Music.kt:104-113.
     Interlude's #b8c26a is DEB-8140's default. The names are the shipped ver.* strings. */
  const TYPES = [
    { k: 'live',         c: '#f0795b', en: 'Live',         da: 'Live',         fo: 'Live' },
    { k: 'demo',         c: '#a3aec6', en: 'Demo',         da: 'Demo',         fo: 'Demo' },
    { k: 'remix',        c: '#c67fe3', en: 'Remix',        da: 'Remix',        fo: 'Remix' },
    { k: 'instrumental', c: '#3fb6f5', en: 'Instrumental', da: 'Instrumental', fo: 'Instrumentalt' },
    { k: 'cover',        c: '#2dd49a', en: 'Cover',        da: 'Cover',        fo: 'Cover' },
    { k: 'acoustic',     c: '#d8ad62', en: 'Acoustic',     da: 'Akustisk',     fo: 'Akustiskt' },
    { k: 'edit',         c: '#9d95f7', en: 'Edit',         da: 'Edit',         fo: 'Edit' },
    { k: 'alternate',    c: '#e9709f', en: 'Alternate',    da: 'Alternativ',   fo: 'Annað tak' },
    { k: 'session',      c: '#f2a65a', en: 'Session',      da: 'Session',      fo: 'Session' },
    { k: 'interlude',    c: '#b8c26a', en: 'Interlude',    da: 'Mellemspil',   fo: 'Millumspæl' }
  ];
  const T = {}; TYPES.forEach(t => T[t.k] = t);
  const ORDER = TYPES.map(t => t.k);

  /* ---- No version (ver.none) — D8, 2026-12-14 -------------------------------------------------
     The songs with no type this app knows: "basically all normal songs". It is NOT one of TYPES —
     it has no colour, no 292 order position and no chip — and it is deliberately kept out of T and
     ORDER so that nothing can draw it as an eleventh badge by accident. It is prepended to the row
     list by rows() and stored as the key `none` by FR-5. */
  const NONE = { k: 'none', en: 'No version', da: 'Ingen version', fo: 'Eingin útgáva' };

  /* ---- the sets ------------------------------------------------------------------------------
     A set is an array of songs; a song is its `v` (its `versions` keys, in 292's order). Titles are
     only needed where a song is actually drawn, and no song row appears in this round — the popup
     draws TYPES, not songs — so a set is modelled as its version sets alone. `rep(n, v)` is n songs
     that each carry `v`.

     THE ARTIST SET (52). The brief's FR-3 counts are Live 9 (7 with a Live chip + 2 with Session
     only), Remix 5, Acoustic 2 (one of them also Live), Session 2, Interlude 4. That is 19 songs
     carrying a type and 33 carrying none — which is the No version row's own count (D8).
     See REPORT.md § 7: the brief's release list sums to 52
     with ten all-Live tracks and five all-Remix ones, which cannot also be Live 9 / Remix 5 — the
     FR-3 counts are what FR-3 governs, so they are what is drawn. */
  const rep = (n, v) => Array.from({ length: n }, () => ({ v: v.slice() }));
  const SETS = {
    'artist': [].concat(
      rep(6, ['live']),
      rep(1, ['live', 'acoustic']),   // "one of them also Live"
      rep(2, ['session']),            // Session only — a Live the owner removed (R344 FR-R344-1)
      rep(5, ['remix']),
      rep(1, ['acoustic']),
      rep(4, ['interlude']),
      rep(33, [])
    ),
    /* Low Tide Radio · Play album — 12 songs, Acoustic 1, Interlude 2 */
    'ltr-album': [].concat(rep(1, ['acoustic']), rep(2, ['interlude']), rep(9, [])),
    /* Low Tide Radio · Play album + extras — the same 12 plus 2, one of them a Demo */
    'ltr-extras': [].concat(rep(1, ['demo']), rep(1, ['acoustic']), rep(2, ['interlude']), rep(10, [])),
    /* Winter Ledger · Play album — 11 songs, not one with a version */
    'wl-album': rep(11, []),
    /* Harbour Sessions · Play album — 10 songs, every one of them Live */
    'hs-album': rep(10, ['live'])
  };

  /* ---- FR-3 step 2 and step 3: the row list ----------------------------------------------------
     FIRST a No version row, when at least one song in the set has no type this app knows (D8), with
     the same count and checkbox as a type row. THEN one row per type that at least one song has, in
     292's order. FR-4: Live's count includes every song whose versions holds `session`, so the Live
     row's number can be larger than the number of Live chips. A key the app does not know is not
     listed — ORDER is the only source of type rows, and a song whose keys are all unknown falls
     into No version, which is what `noKind` models. */
  const noKind = s => !s.v.filter(k => ORDER.indexOf(k) >= 0).length;
  function rows(set) {
    const none = set.filter(noKind).length;
    const typed = ORDER.map(k => {
      const n = set.filter(s => s.v.indexOf(k) >= 0 || (k === 'live' && s.v.indexOf('session') >= 0)).length;
      return n ? { k: k, n: n } : null;
    }).filter(Boolean);
    return (none ? [{ k: 'none', n: none }] : []).concat(typed);
  }

  /* ---- FR-4: a song plays unless one of its types is unticked ---------------------------------
     `off` is the UNTICKED set (what FR-5 stores; No version is stored as `none`). A song with no
     known type plays only while No version is ticked (D8). Live unticked also leaves out every song
     whose versions holds `session`; Session unticked leaves out only those. A song with two types
     is out when EITHER one is unticked — FR-4's last bullet. */
  function plays(song, off) {
    if (noKind(song)) return off.indexOf('none') < 0;
    for (const k of song.v) {
      if (off.indexOf(k) >= 0) return false;
      if (k === 'session' && off.indexOf('live') >= 0) return false;
    }
    return true;
  }
  const count = (set, off) => set.filter(s => plays(s, off)).length;

  /* ---- THE SECOND READING OF FR-4, drawn for comparison only (REPORT.md § 10) ------------------
     The brief's state 13 asks for "9 of 52" and the spec's own acceptance list says "only songs
     with a Live or Session chip play", which is an ANY-of-its-ticked-types rule: a song plays when
     at least one of its types is ticked, with Session matching Live (FR-292-4). That is not what
     FR-4's last bullet says, and the two differ only for songs carrying more than one type — which
     only state 13 puts on screen. Both are drawn, neither is picked here. */
  function playsAny(song, off) {
    if (noKind(song)) return off.indexOf('none') < 0;
    return song.v.some(k => off.indexOf(k) < 0 || (k === 'session' && off.indexOf('live') < 0));
  }
  const countAny = (set, off) => set.filter(s => playsAny(s, off)).length;

  /* ---- strings -------------------------------------------------------------------------------
     Every string below is either a shipped i18n value (quoted, with its key) or one of the spec's
     four new keys' drafts. Nothing is invented here. */
  const S = {
    en: {
      newest: 'Newest first',        // browse.sort.newest
      oldest: 'Oldest first',        // browse.sort.oldest
      played: 'Most played',         // music.sort_played
      shuffle: 'Shuffle',            // music.shuffle
      play: 'Play',                  // music.play
      playAll: 'Play all',           // music.play_all
      playAlbum: 'Play album',       // ed.play_album
      playExtras: 'Play album + extras', // ed.play_extras
      shufExtras: 'Shuffle + extras',    // ed.shuffle_extras
      morePlay: 'More ways to play',     // ed.more_play
      chooseSongs: 'Choose songs',       // music.filter.open      (new)
      verNone: NONE.en,                  // ver.none               (new, D8)
      empty: 'Nothing left to play',              // music.filter.empty (new)
      cnt: (n, m) => n + ' of ' + m + ' songs',   // music.filter.count (new)
      songsN: n => (n === 1 ? '1 song' : n + ' songs'), // music.songs_one / music.songs_n
      artists: 'Artists', albums: 'Albums', songs: 'Songs', genres: 'Genres',
      listen: 'Listen', browse: 'Browse', playing: 'Playing', queue: 'Queue',
      artist: 'Artist', library: 'Library', searchMusic: 'Search music', profile: 'Profile'
    },
    da: {
      newest: 'Nyeste først', oldest: 'Ældste først', played: 'Mest afspillet',
      shuffle: 'Bland', play: 'Afspil', playAll: 'Afspil alle',
      playAlbum: 'Afspil album', playExtras: 'Afspil album + ekstra', shufExtras: 'Bland + ekstra',
      morePlay: 'Flere måder at afspille',
      chooseSongs: 'Vælg sange',
      verNone: NONE.da,
      empty: 'Intet tilbage at afspille',
      cnt: (n, m) => n + ' af ' + m + ' sange',
      songsN: n => (n === 1 ? '1 sang' : n + ' sange'),
      artists: 'Kunstnere', albums: 'Album', songs: 'Sange', genres: 'Genrer',
      listen: 'Lyt', browse: 'Gennemse', playing: 'Afspiller', queue: 'Kø',
      artist: 'Kunstner', library: 'Bibliotek', searchMusic: 'Søg i musik', profile: 'Profil'
    }
  };

  /* ---- the people and the releases, exactly as the brief names them --------------------------- */
  const ARTIST = { name: 'Lena Vík', kind: 'Person', years: '2014–', hue: 206 };
  const VIEWER = 'Eyð';
  const RELEASES = [
    { id: 'winter-ledger',  title: 'Winter Ledger',  year: 2015, kind: 'album',      songs: 11 },
    { id: 'low-tide-radio', title: 'Low Tide Radio', year: 2021, kind: 'album',      songs: 12 },
    { id: 'harbour-sessions', title: 'Harbour Sessions', year: 2022, kind: 'live album', songs: 10 },
    { id: 'static-remixed', title: 'Static Remixed', year: 2023, kind: 'EP',         songs: 5 }
  ];
  const byRelease = {}; RELEASES.forEach(r => byRelease[r.id] = r);

  /* ---- paint helpers, copied in behaviour from ravilo-music.js (never a real cover) ----------- */
  const wordmarkStyle = title => {
    let h = 0; for (let i = 0; i < title.length; i++) h = (h * 31 + title.charCodeAt(i)) % 360;
    return 'background:linear-gradient(145deg,hsl(' + h + ' 44% 30%),hsl(' + ((h + 40) % 360) + ' 38% 16%))';
  };
  const artistStyle = hue => 'background:linear-gradient(145deg,hsl(' + hue + ' 46% 34%),hsl(' + ((hue + 46) % 360) + ' 40% 18%))';
  const initials = n => String(n).replace(/[^\p{L}\s]/gu, '').split(/\s+/).filter(Boolean).map(s => s[0]).slice(0, 2).join('').toUpperCase();

  window.CV = {
    TYPES: TYPES, T: T, ORDER: ORDER, NONE: NONE, SETS: SETS, S: S,
    ARTIST: ARTIST, VIEWER: VIEWER, RELEASES: RELEASES, byRelease: byRelease,
    rows: rows, plays: plays, count: count, playsAny: playsAny, countAny: countAny,
    name: (k, lang) => (k === 'none' ? NONE : T[k])[lang || 'en'],
    wordmarkStyle: wordmarkStyle, artistStyle: artistStyle, initials: initials
  };
})();
