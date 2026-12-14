/* Play counts on Ravilo music — THE ONE ARRAY.
   design/PROCESS.md: "Derive every number in every picture from one array", so that "do these
   pictures agree with each other?" is something a reviewer can check rather than trust.

   Every title, person, length and count below is INVENTED and comes from the brief's STAND-IN
   section verbatim, except where marked (* ) — see REPORT.md § "What the brief's numbers do not add up to".
   Nothing here names anything the household owns.

   Viewer: Eyð. A count is HOW MANY TIMES THIS VIEWER HAS PLAYED IT. A song shows its own plays;
   an album or an artist shows the sum of its songs' plays. Zero is shown as NOTHING, never "0". */
(function () {
  const L = s => { const [m, x] = s.split(':'); return +m * 60 + +x; };

  /* ---- songs, in Browse ▸ Songs order sorted "Most played" ----------------------------------
     Ties (new, this work): equal counts fall in A–Z order, so rows 5 and 6 are Glass Orchard
     before Ninety Fathoms. The tail carries the 0-play rows, as the brief asks. */
  const songs = [
    { id: 'harbour-static', title: 'Harbour Static', artist: 'Lena Vík', album: 'Low Tide Radio', albumId: 'low-tide-radio', len: L('3:41'), plays: 214, playing: true, lyrics: true, chips: [], bonus: false },
    { id: 'paper-lanterns', title: 'Paper Lanterns', artist: 'The Northbound', album: 'Ferry Lights', albumId: 'ferry-lights', len: L('4:05'), plays: 87, lyrics: true, chips: [['Live', 212]], bonus: false },
    { id: 'slow-weather', title: 'Slow Weather', artist: 'Lena Vík', album: 'Low Tide Radio', albumId: 'low-tide-radio', len: L('5:12'), plays: 12, lyrics: true, chips: [['Remix', 282]], bonus: true },
    { id: 'kettle-song', title: 'Kettle Song', artist: 'Ása & the Gulls', album: 'Kettle Song', albumId: 'kettle-song', len: L('2:58'), plays: 1, chips: [], bonus: false },
    { id: 'glass-orchard', title: 'Glass Orchard', artist: 'The Northbound', album: 'Ferry Lights', albumId: 'ferry-lights', len: L('3:33'), plays: 0, chips: [], bonus: false },
    { id: 'ninety-fathoms', title: 'Ninety Fathoms', artist: 'Ása & the Gulls', feat: 'Lena Vík', album: 'Saltwork', albumId: 'saltwork', len: L('4:47'), plays: 0, chips: [], bonus: false }
  ];

  /* The same six in "Recently added" order — state 4's job is to show a sort in which the counts
     do NOT descend, which is the only way to see what option A costs and option B saves. */
  const addedOrder = ['ninety-fathoms', 'kettle-song', 'harbour-static', 'slow-weather', 'paper-lanterns', 'glass-orchard'];

  /* ---- albums (Browse ▸ Albums, "Most played"; singles fold into their home album) ---------- */
  const albums = [
    { id: 'low-tide-radio', title: 'Low Tide Radio', artist: 'Lena Vík', year: 2021, plays: 226 },
    { id: 'ferry-lights', title: 'Ferry Lights', artist: 'The Northbound', year: 2018, plays: 87 },
    { id: 'saltwork', title: 'Saltwork', artist: 'Ása & the Gulls', year: 2023, plays: 1 },
    { id: 'winter-ledger', title: 'Winter Ledger', artist: 'The Northbound', year: 2015, plays: 0 }
  ];
  const albumsAdded = ['saltwork', 'low-tide-radio', 'ferry-lights', 'winter-ledger'];

  /* ---- artists (Browse ▸ Artists, "Most played") -------------------------------------------- */
  const artists = [
    { id: 'lena-vik', name: 'Lena Vík', albums: 2, plays: 226, hue: 206 },
    { id: 'the-northbound', name: 'The Northbound', albums: 3, plays: 87, hue: 268 },
    { id: 'asa-and-the-gulls', name: 'Ása & the Gulls', albums: 2, plays: 1, hue: 32 },
    { id: 'old-pier-choir', name: 'Old Pier Choir', albums: 1, plays: 0, hue: 150 }
  ];

  /* ---- the album page of Low Tide Radio, six tracks in track order ---------------------------
     (*) The brief says "say 214, 12, 0, 0, 3, 0 plays; track 3 is Slow Weather, the rest your call".
     Three facts cannot all hold: Slow Weather is 12 in the song list, it is track 3, and the album
     is 226. 214 + 12 = 226 exactly, so a third played track breaks the album card, the artist card
     and the desktop Albums page — four pictures — to gain one. The multiset is kept, re-ordered so
     track 3 is Slow Weather at 12, and the 3-play track is dropped. REPORT.md § 7 puts it to Bárður.
     Bonus is NOT drawn here: shipped behaviour is that a song carries Bonus on every row EXCEPT the
     one on its own album page (ravilo-music.js trRow → RaviloVersions.chips, not chipsB). */
  const tracklist = [
    { n: 1, id: 'harbour-static', title: 'Harbour Static', len: L('3:41'), plays: 214, playing: true, lyrics: true, chips: [] },
    { n: 2, id: 'rope-and-tide', title: 'Rope and Tide', len: L('4:18'), plays: 0, chips: [] },
    { n: 3, id: 'slow-weather', title: 'Slow Weather', len: L('5:12'), plays: 12, lyrics: true, chips: [['Remix', 282]] },
    { n: 4, id: 'quay-lights', title: 'Quay Lights', len: L('2:49'), plays: 0, chips: [] },
    { n: 5, id: 'nine-winters', title: 'Nine Winters', len: L('6:02'), plays: 0, chips: [] },
    { n: 6, id: 'low-tide-radio-t', title: 'Low Tide Radio', len: L('3:58'), plays: 0, chips: [] }
  ];

  /* ---- the artist page of Lena Vík: Songs, five, by the viewer's play count, ties A–Z -------- */
  const artistSongs = ['harbour-static', 'slow-weather', 'low-tide-radio-t', 'nine-winters', 'quay-lights'];

  /* ---- the big-number case (state 8 only) ---------------------------------------------------- */
  const BIG = 1204;

  /* ---- strings ------------------------------------------------------------------------------
     Shipped strings are quoted from design/ravilo/ravilo-i18n.js and WIN wherever they exist.
     plays_n / plays_one / plays_col are NEW and are this round's proposal; the Danish pair is the
     brief's own stand-in. Faroese is a draft — see REPORT.md § 8. */
  const S = {
    en: {
      sort: 'Most played', sortAdded: 'Recently added', browse: 'Browse', listen: 'Listen', playing: 'Playing', queue: 'Queue',
      songs: 'Songs', albums: 'Albums', artists: 'Artists', genres: 'Genres', seeAll: 'See all', playAll: 'Play all',
      play: 'Play', shuffle: 'Shuffle', songsN: n => n + ' songs', albumsN: n => (n === 1 ? '1 album' : n + ' albums'),
      playsN: n => (n === 1 ? '1 play' : fmtN(n, 'en') + ' plays'), playsCol: 'Plays', lyricsTitle: 'Lyrics', album: 'Album'
    },
    da: {
      sort: 'Mest afspillet', sortAdded: 'Senest tilføjet', browse: 'Gennemse', listen: 'Lyt', playing: 'Afspiller', queue: 'Kø',
      songs: 'Sange', albums: 'Album', artists: 'Kunstnere', genres: 'Genrer', seeAll: 'Se alle', playAll: 'Afspil alle',
      play: 'Afspil', shuffle: 'Bland', songsN: n => n + ' sange', albumsN: n => (n === 1 ? '1 album' : n + ' album'),
      playsN: n => (n === 1 ? '1 afspilning' : fmtN(n, 'da') + ' afspilninger'), playsCol: 'Afspilninger', lyricsTitle: 'Sangtekst', album: 'Album'
    },
    fo: {
      sort: 'Mest spælt', sortAdded: 'Nýliga lagt afturat', browse: 'Kaga', listen: 'Lurta', playing: 'Spælir', queue: 'Bíðirøð',
      songs: 'Løg', albums: 'Fløgur', artists: 'Tónleikarar', genres: 'Sjangrur', seeAll: 'Sí øll', playAll: 'Spæl øll',
      play: 'Spæl', shuffle: 'Blanda', songsN: n => n + ' løg', albumsN: n => (n === 1 ? '1 fløga' : n + ' fløgur'),
      playsN: n => (n === 1 ? '1 spæl' : fmtN(n, 'fo') + ' spæl'), playsCol: 'Spæl', lyricsTitle: 'Sangtekstur', album: 'Fløga'
    }
  };

  /* Grouping is TABLED, not toLocaleString: design/PROCESS.md — Chromium has no Faroese locale and
     falls back to English silently, so a round that leaned on it would report a format it never drew.
     English groups with a comma, Danish and Faroese with a full stop (brief, lean 4). Never 1.2k. */
  function fmtN(n, lang) {
    const sep = lang === 'en' ? ',' : '.';
    return String(n).replace(/\B(?=(\d{3})+(?!\d))/g, sep);
  }

  /* ---- shipped helpers, copied so the stand-ins look like the product -----------------------
     design/app/music-data.js:8 hash · :151 fmtLen · :158 wordmarkStyle · :159 artistStyle */
  const hash = s => { let h = 0; for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0; return h; };
  const fmtLen = s => { s = Math.max(0, Math.round(s)); const m = Math.floor(s / 60), x = s % 60; return m + ':' + String(x).padStart(2, '0'); };
  const fmtTotal = s => { const m = Math.round(s / 60); return m >= 60 ? Math.floor(m / 60) + ' h ' + (m % 60) + ' min' : m + ' min'; };
  const wordmarkStyle = name => { const h = hash(name) % 360; return 'background:linear-gradient(150deg, hsl(' + h + ' 46% 36%), hsl(' + ((h + 40) % 360) + ' 52% 14%))'; };
  const artistStyle = hue => 'background:radial-gradient(circle at 50% 38%, hsl(' + hue + ' 30% 70%) 0 17%, transparent 18%),radial-gradient(ellipse at 50% 100%, hsl(' + hue + ' 28% 58%) 0 38%, transparent 39%),linear-gradient(160deg, hsl(' + ((hue + 200) % 360) + ' 35% 30%), hsl(' + ((hue + 220) % 360) + ' 40% 14%))';

  const bySong = {}; songs.forEach(x => { bySong[x.id] = x; });
  const byTrack = {}; tracklist.forEach(x => { byTrack[x.id] = x; });
  const byAlbum = {}; albums.forEach(x => { byAlbum[x.id] = x; });

  window.PC = {
    songs, albums, artists, tracklist, artistSongs, addedOrder, albumsAdded, BIG, S,
    bySong, byTrack, byAlbum, fmtN, fmtLen, fmtTotal, wordmarkStyle, artistStyle, hash,
    /* the album's own total, computed and not typed, so a picture cannot disagree with its tracklist */
    albumTotal: () => tracklist.reduce((s, x) => s + x.plays, 0),
    albumLen: () => tracklist.reduce((s, x) => s + x.len, 0),
    song: id => bySong[id] || byTrack[id],
    songsOrdered: order => order.map(id => bySong[id]),
    /* the artist page's five, by plays then A–Z — the same comparison the sort pill uses */
    artistFive: () => artistSongs.map(id => bySong[id] || byTrack[id])
  };
})();
