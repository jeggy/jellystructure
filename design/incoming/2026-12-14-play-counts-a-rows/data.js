/* Play counts, option A — THE ONE ARRAY for the D4/D5 re-render.

   design/PROCESS.md: "Derive every number in every picture from one array", so that "do these
   pictures agree with each other?" is something a reviewer can check rather than trust.

   This is the previous round's array (design/incoming/2026-12-14-music-play-counts/data.js) with
   exactly two changes, both asked for in this brief:
     · track 1 Harbour Static gains the credit `feat. Ása & the Gulls`, so the joined meta line
       `feat. Ása & the Gulls · 214 plays` can be drawn (brief, frame 1);
     · the Faroese plays strings are the SPEC's, `spælt {n} ferðir` / `spælt 1 ferð`, not the
       previous round's draft `{n} spæl`. The spec wins: a shipped string beats a design file.
   The album still totals 226 (214 + 12), so none of the previous round's card frames is contradicted.

   Every title, person, length and count below is INVENTED. Nothing here names anything the
   household owns.

   Viewer: Eyð. A count is HOW MANY TIMES THIS VIEWER HAS PLAYED IT. Zero is shown as NOTHING. */
(function () {
  const L = s => { const [m, x] = s.split(':'); return +m * 60 + +x; };

  /* ---- the album page of Low Tide Radio, six tracks in track order -------------------------
     Bonus is NOT drawn here: shipped behaviour is that a song carries Bonus on every row EXCEPT
     the one on its own album page (ravilo-music.js trRow → RaviloVersions.chips, not chipsB). */
  const tracklist = [
    { n: 1, id: 'harbour-static', title: 'Harbour Static', feat: 'Ása & the Gulls', len: L('3:41'), plays: 214, playing: true, lyrics: true, chips: [] },
    { n: 2, id: 'rope-and-tide', title: 'Rope and Tide', len: L('4:18'), plays: 0, chips: [] },
    { n: 3, id: 'slow-weather', title: 'Slow Weather', len: L('5:12'), plays: 12, lyrics: true, chips: [['Remix', 282]] },
    { n: 4, id: 'quay-lights', title: 'Quay Lights', len: L('2:49'), plays: 0, chips: [] },
    { n: 5, id: 'nine-winters', title: 'Nine Winters', feat: 'Old Pier Choir', len: L('6:02'), plays: 0, chips: [] },
    { n: 6, id: 'low-tide-radio-t', title: 'Low Tide Radio', len: L('3:58'), plays: 0, chips: [] }
  ];

  /* Track 5 carries a credit and NO plays on purpose: D4 says a 0-play row stays one line, so the
     same credit sits in two different places down one tracklist. REPORT.md § 4 puts that to Bárður
     and the comparison frame draws it. */

  /* ---- Browse ▸ Songs, sorted Most played (the desktop frame) --------------------------------
     Ties fall A–Z (FR-3), so rows 5 and 6 are Glass Orchard before Ninety Fathoms. */
  const songs = [
    { id: 'harbour-static', title: 'Harbour Static', artist: 'Lena Vík', feat: 'Ása & the Gulls', album: 'Low Tide Radio', albumId: 'low-tide-radio', n: 1, len: L('3:41'), plays: 214, playing: true, lyrics: true, chips: [], bonus: false },
    { id: 'paper-lanterns', title: 'Paper Lanterns', artist: 'The Northbound', album: 'Ferry Lights', albumId: 'ferry-lights', len: L('4:05'), plays: 87, lyrics: true, chips: [['Live', 212]], bonus: false },
    { id: 'slow-weather', title: 'Slow Weather', artist: 'Lena Vík', album: 'Low Tide Radio', albumId: 'low-tide-radio', n: 3, len: L('5:12'), plays: 12, lyrics: true, chips: [['Remix', 282]], bonus: true },
    { id: 'kettle-song', title: 'Kettle Song', artist: 'Ása & the Gulls', album: 'Kettle Song', albumId: 'kettle-song', len: L('2:58'), plays: 1, chips: [], bonus: false },
    { id: 'glass-orchard', title: 'Glass Orchard', artist: 'The Northbound', album: 'Ferry Lights', albumId: 'ferry-lights', len: L('3:33'), plays: 0, chips: [], bonus: false },
    { id: 'ninety-fathoms', title: 'Ninety Fathoms', artist: 'Ása & the Gulls', feat: 'Lena Vík', album: 'Saltwork', albumId: 'saltwork', len: L('4:47'), plays: 0, chips: [], bonus: false }
  ];

  const albums = [
    { id: 'low-tide-radio', title: 'Low Tide Radio', artist: 'Lena Vík', year: 2021, plays: 226 }
  ];

  /* ---- strings ------------------------------------------------------------------------------
     Shipped strings are quoted from design/ravilo/ravilo-i18n.js and WIN wherever they exist.
     plays_n / plays_one are the SPEC's (a-song-shows-how-often-you-played-it.md § Strings). */
  const S = {
    en: {
      sort: 'Most played', songs: 'Songs', album: 'Album', play: 'Play', shuffle: 'Shuffle', playAll: 'Play all',
      listen: 'Listen', browse: 'Browse', playing: 'Playing', queue: 'Queue', artists: 'Artists', albums: 'Albums', genres: 'Genres',
      songsN: n => n + ' songs', title: 'Title', artist: 'Artist', length: 'Length',
      playsN: n => (n === 1 ? '1 play' : fmtN(n, 'en') + ' plays'), lyricsTitle: 'Lyrics', feat: 'feat. '
    },
    da: {
      sort: 'Mest afspillet', songs: 'Sange', album: 'Album', play: 'Afspil', shuffle: 'Bland', playAll: 'Afspil alle',
      listen: 'Lyt', browse: 'Gennemse', playing: 'Afspiller', queue: 'Kø', artists: 'Kunstnere', albums: 'Album', genres: 'Genrer',
      songsN: n => n + ' sange', title: 'Titel', artist: 'Kunstner', length: 'Længde',
      playsN: n => (n === 1 ? '1 afspilning' : fmtN(n, 'da') + ' afspilninger'), lyricsTitle: 'Sangtekst', feat: 'feat. '
    },
    fo: {
      sort: 'Mest spælt', songs: 'Løg', album: 'Fløga', play: 'Spæl', shuffle: 'Blanda', playAll: 'Spæl øll',
      listen: 'Lurta', browse: 'Kaga', playing: 'Spælir', queue: 'Bíðirøð', artists: 'Tónleikarar', albums: 'Fløgur', genres: 'Sjangrur',
      songsN: n => n + ' løg', title: 'Heiti', artist: 'Tónleikari', length: 'Longd',
      playsN: n => (n === 1 ? 'spælt 1 ferð' : 'spælt ' + fmtN(n, 'fo') + ' ferðir'), lyricsTitle: 'Sangtekstur', feat: 'feat. '
    }
  };

  /* Grouping is TABLED, not toLocaleString: Chromium has no Faroese locale and falls back to
     English silently. English groups with a comma, Danish and Faroese with a full stop. */
  function fmtN(n, lang) {
    const sep = lang === 'en' ? ',' : '.';
    return String(n).replace(/\B(?=(\d{3})+(?!\d))/g, sep);
  }

  /* ---- shipped helpers, copied so the stand-ins look like the product -----------------------
     design/app/music-data.js:8 hash · :151 fmtLen · :158 wordmarkStyle */
  const hash = s => { let h = 0; for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0; return h; };
  const fmtLen = s => { s = Math.max(0, Math.round(s)); const m = Math.floor(s / 60), x = s % 60; return m + ':' + String(x).padStart(2, '0'); };
  const fmtTotal = s => { const m = Math.round(s / 60); return m >= 60 ? Math.floor(m / 60) + ' h ' + (m % 60) + ' min' : m + ' min'; };
  const wordmarkStyle = name => { const h = hash(name) % 360; return 'background:linear-gradient(150deg, hsl(' + h + ' 46% 36%), hsl(' + ((h + 40) % 360) + ' 52% 14%))'; };
  const artistStyle = hue => 'background:radial-gradient(circle at 50% 38%, hsl(' + hue + ' 30% 70%) 0 17%, transparent 18%),radial-gradient(ellipse at 50% 100%, hsl(' + hue + ' 28% 58%) 0 38%, transparent 39%),linear-gradient(160deg, hsl(' + ((hue + 200) % 360) + ' 35% 30%), hsl(' + ((hue + 220) % 360) + ' 40% 14%))';

  const byAlbum = {}; albums.forEach(x => { byAlbum[x.id] = x; });

  window.PC = {
    tracklist, songs, albums, byAlbum, S, fmtN, fmtLen, fmtTotal, wordmarkStyle, artistStyle, hash,
    /* the album's own total, computed and not typed, so a picture cannot disagree with its tracklist */
    albumTotal: () => tracklist.reduce((s, x) => s + x.plays, 0),
    albumLen: () => tracklist.reduce((s, x) => s + x.len, 0),
    /* FR-5: the desktop column is as wide as "9,999 plays" in the CURRENT language, measured. */
    colSample: lang => S[lang].playsN(9999)
  };
})();
