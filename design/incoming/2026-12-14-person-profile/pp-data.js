/* The person page as a profile — the round's ONE data file.
 *
 * PROCESS.md: "Derive every number in every picture from one array." Every string, every date,
 * every px in every frame of this round comes from here, so "do these pictures agree with each
 * other?" is something a reviewer can check rather than trust.
 *
 * Nothing here is a real person, a real photograph or a library title. The people are the ones the
 * brief names, the titles are `design/ravilo/ravilo-data.js`'s invented corpus, and the three
 * portraits are drawn as SVG silhouettes by pp-kit.js — there is no image file in this round.
 */
(function () {
  'use strict';

  /* ---- the corpus's own colour hash, copied so a tile and a cast face agree with the mockup ----
     ravilo-data.js lines 6-12. Reimplemented rather than imported because the TV app file is not
     loaded in these frames; the output is identical for the same string. */
  function hash(s) { let h = 2166136261; for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); } return Math.abs(h); }
  function grad(s) {
    const h = hash(s); const a = h % 360; const b = (a + 36 + (h >> 3) % 50) % 360;
    const l1 = 30 + (h >> 5) % 12, l2 = 12 + (h >> 7) % 8;
    return `linear-gradient(145deg, hsl(${a} 48% ${l1}%), hsl(${b} 52% ${l2}%))`;
  }
  /* The cast face's own fallback colour (ravilo-app.js:628 — `R.grad(c.n)` on the person's NAME). */
  function faceColour(name) { return grad(name); }

  /* ================= geometry =================
     TV stage pixels. The TV stage pixel IS the Tizen pixel and both are the Android TV dp doubled,
     so every number below halves to dp and carries to screen.css unchanged (round of 2026-12-04).

     The baseline is the SHIPPED header, as DEB-7398 measured it on the 1080p frame: the app bar is
     60 dp (120 px), the header block runs y 120 → 223 (51.5 dp including its 16 dp foot), the facet
     bar sits at y 223 and the grid's first row at y 301. Note that `design/ravilo/ravilo.css` draws
     a 92 px app bar — the mockup has drifted from the shipped 60 dp, as the 2026-11-08 slim-header
     round found — so these frames draw the PRODUCT's 120 px and say so in the report. */
  const TV = {
    W: 1920, H: 1080,
    hpad: 64,              // raviloHPad — no text node may exceed W - hpad
    appbar: 120,           // 60 dp, the shipped bar
    headFoot: 32,          // 16 dp, header foot to the facet bar (DEB-7398 FR-2)
    headLine: 71,          // the one-line header's own box
    facetH: 48,            // .facet: 11px padding x2 + a 26px line
    facetFoot: 30,         // .fbar margin-bottom
    posterGap: 24,
    cols: 6,               // today's column count at 1920
    titleSize: 52,         // PageTitle, Space Grotesk 700 (ravilo.css .gridhead h1)
    clusterSize: 26,       // Sora 500, --ink-soft (DEB-7398 FR-2: 13 sp)
    ring: 4,               // the focus ring, 2 dp
    // the profile band, direction A
    aPhotoW: 248, aPhotoH: 372, aGapX: 36, aPadTop: 8, aPadBottom: 32,
    aNameSize: 56, aFactSize: 24, aBioSize: 25, aBioLine: 37.5, aBioLines: 3,
    aMoreH: 52,
    aCollapsedPhoto: 64,   // the round photo in the collapsed line, inside the existing 71 px box
    aMotionMs: 220, aMotionEase: 'cubic-bezier(.22,.61,.36,1)',   // ravilo.css --ease
    // direction B
    bColW: 536, bColGap: 56, bPhotoW: 300, bPhotoH: 420, bCols: 4,
    // direction C
    cPhoto: 104,           // ~2x the title's line box
  };
  /* derived, so no frame can disagree with another */
  TV.content = TV.W - 2 * TV.hpad;                                  // 1792
  TV.poster = Math.round((TV.content - (TV.cols - 1) * TV.posterGap) / TV.cols);   // 278
  TV.posterH = Math.round(TV.poster * 1.5);                         // 417
  TV.baseFacetY = TV.appbar + TV.headLine + TV.headFoot;            // 223
  TV.baseGridY = TV.baseFacetY + TV.facetH + TV.facetFoot;          // 301
  TV.aBandH = TV.aPadTop + TV.aPhotoH + TV.aPadBottom;              // 404
  TV.aFacetY = TV.appbar + TV.aBandH;                               // 524
  TV.aGridY = TV.aFacetY + TV.facetH + TV.facetFoot;                // 602
  TV.aCost = TV.aFacetY - TV.baseFacetY;                            // 301 px / 150.5 dp on arrival
  TV.bGridW = TV.content - TV.bColW - TV.bColGap;                   // 1200
  TV.bPoster = Math.round((TV.bGridW - (TV.bCols - 1) * TV.posterGap) / TV.bCols); // 282
  TV.cHeadH = TV.cPhoto + 32;                                       // 136
  TV.cFacetY = TV.appbar + TV.cHeadH + TV.headFoot;                 // 288
  TV.cGridY = TV.cFacetY + TV.facetH + TV.facetFoot;                // 366

  /* phone — Pixel 9 412 x 915, and the 360-wide frame for the longest strings */
  const PH = {
    W: 412, Wnarrow: 360, H: 915,
    pad: 18, statusbar: 34, appbar: 56,
    p1BandH: 500,          // the dark full-width band, photo cropped FROM THE TOP
    p1NameSize: 25,
    p2Photo: 96,           // 96 dp beside the name
    clusterSize: 12.5, factSize: 12.5, bioSize: 13, bioLine: 20.2, bioLines: 3,
    gridCols: 3, gridGap: 11,
  };

  /* ================= the strings =================
     New in this round (FR-7): born, died-with-age, and More. `More` is the EXISTING `music.more`
     with `music.less` — the music artist page already draws a biography behind them
     (MusicDetailScreens.kt:540), so this round adds no new word for it in any language.
     The count and the facet bar are lifted key-by-key out of i18n/*.json, so the Danish and
     Faroese pictures are real rather than an English frame with a translated name over it.
     Chromium has no Faroese locale and falls back to English SILENTLY, so the months are tabled
     here and no frame calls toLocaleDateString (PROCESS.md, the two invisible traps). */
  const MONTHS = {
    en: ['January','February','March','April','May','June','July','August','September','October','November','December'],
    da: ['januar','februar','marts','april','maj','juni','juli','august','september','oktober','november','december'],
    fo: ['januar','februar','mars','apríl','mai','juni','juli','august','september','oktober','november','desember'],
  };
  const L = {
    en: {
      born: d => `Born ${d}`,
      died: (d, age) => `Died ${d} (aged ${age})`,
      date: (y, m, d) => `${d} ${MONTHS.en[m - 1]} ${y}`,
      more: 'More', less: 'Less',
      titles: n => (n === 1 ? '1 title' : `${n} titles`),
      facets: ['Genre', 'Type', 'Maturity', 'Year', 'Watched', 'Audio', 'Collection'],
      sort: 'Sort', sortVal: 'Recently added', sortWay: 'Newest first',
      seerr: n => `More with ${n} you can request`,
    },
    da: {
      born: d => `Født ${d}`,
      died: (d, age) => `Død ${d} (${age} år)`,
      date: (y, m, d) => `${d}. ${MONTHS.da[m - 1]} ${y}`,
      more: 'Mere', less: 'Mindre',
      titles: n => (n === 1 ? '1 titel' : `${n} titler`),
      facets: ['Genre', 'Type', 'Aldersgrænse', 'Årti', 'Set', 'Lyd', 'Samling'],
      sort: 'Sortér', sortVal: 'Senest tilføjet', sortWay: 'Nyeste først',
      seerr: n => `Mere med ${n}, du kan anmode om`,
    },
    fo: {
      /* f. and d. because `føddur / fødd` and `deyður / deyð` take the person's gender, which the
         page does not know (spec FR-2.3). */
      born: d => `f. ${d}`,
      died: (d, age) => `d. ${d} (${age} ár)`,
      date: (y, m, d) => `${d}. ${MONTHS.fo[m - 1]} ${y}`,
      more: 'Meira', less: 'Minni',
      titles: n => (n === 1 ? '1 heiti' : `${n} heitir`),
      facets: ['Sjangra', 'Slag', 'Aldursmark', 'Áratíggju', 'Sætt', 'Ljóð', 'Savn'],
      sort: 'Raða', sortVal: 'Komið nýliga', sortWay: 'Nýggjast fyrst',
      seerr: n => `Meira við ${n}, sum tú kanst biðja um`,
    },
  };

  /* ================= the stand-in people =================
     Exactly the brief's five. Sigrun Restorff and Marin Klett are already in the mockup's own
     PEOPLE list (ravilo-browse.js:38), so the corpus does not drift. */
  const BIO_1 = 'Sigrun Restorff is a Faroese actor known for her stage work at Tjóðpallur Føroya and for crime drama on Nordic television. After training in Copenhagen she returned to the islands in 2008, and her first lead role, a harbour detective in a coastal series, made her a familiar face across Scandinavia. She divides her time between Tórshavn and Copenhagen.';
  const BIO_LONG = [
    BIO_1,
    'Her stage work has stayed closer to home. Tjóðpallur Føroya has cast her in Ibsen and in new Faroese writing almost every season since, and she has twice directed in its studio space — a pair of chamber pieces she has described as the part of the work that nobody ever sees from a screen.',
    'On television she is most often the one asking the questions. Reviewers have noted a stillness in her detectives that the genre rarely allows, and she has said in interviews that she plays them as people who are tired rather than haunted, which is close to the opposite of how they are usually written on the page.',
    'She reads for radio in both Faroese and Danish, teaches a week of voice work at the drama school in Tórshavn each spring, and has turned down more than one international series because the shoot would have kept her away from the islands for an entire winter.',
  ].join('\n\n');

  /* the grid, in the brief's order, then the rest of the pools in pool order.
     NOTE, reported to Bárður: the brief says "the rest of the 24 from pool.nordic/pool.drama", and
     those two pools hold 20 titles between them. The last four come from pool.scifi in its own
     order (the same corpus file, and the pool the brief itself draws `Drift 7` from). */
  const POOL = {
    nordic: ['Nordvest','Havets Hjarta','Frostbarn','Tórshavn 1918','Den Sidste Vinter','Mýrin','Kalkverket','Brúgvin','Saltvatn','Nátt yvir Fjørðin'],
    drama: ['Arvur','Stilla Vatn','Det Tavse Hus','Glasberget','Mod Strømmen','Fars Hænder','Vesterhavet','Lyset i Nord','Hjemkomst','Bølgebryder'],
    scifi: ['Cosmos Laundromat','Hraðar Ljós','Tears of Steel','Sintel','Banens Ende','Drift 7','Polstjernen','Aurora Station','Det Niende Lag','Ekko'],
  };
  const LEAD = ['Nordvest','Mýrin','Stilla Vatn','Kalkverket','Arvur','Det Tavse Hus','Glasberget','Frostbarn'];
  function gridFor(n) {
    const rest = POOL.nordic.concat(POOL.drama).filter(t => LEAD.indexOf(t) < 0);
    const out = LEAD.concat(rest, ['Drift 7', 'Banens Ende', 'Polstjernen', 'Ekko']);
    return out.slice(0, n);
  }

  const PEOPLE = {
    /* 1 — the main state */
    sigrun: {
      key: 'sigrun', name: 'Sigrun Restorff', role: 'Detective', from: 'Nordvest', count: 24,
      born: [1981, 3, 14], place: 'Klaksvík, Faroe Islands', bio: BIO_1,
      portrait: 'a', grid: gridFor(24),
    },
    /* 2 — the long biography, same person */
    sigrunLong: {
      key: 'sigrun', name: 'Sigrun Restorff', role: 'Detective', from: 'Nordvest', count: 24,
      born: [1981, 3, 14], place: 'Klaksvík, Faroe Islands', bio: BIO_LONG,
      portrait: 'a', grid: gridFor(24),
    },
    /* 3 — died, no biography */
    marin: {
      key: 'marin', name: 'Marin Klett', role: 'Prosecutor', from: 'Nordvest', count: 1,
      born: [1938, 6, 2], died: [2019, 1, 11], age: 80, place: 'Aarhus, Denmark', bio: null,
      portrait: 'b', grid: ['Nordvest'],
    },
    /* 4 — crew, NO photo: the cast face's own fallback, their initial on the face's colour */
    jonas: {
      key: 'jonas', name: 'Jónas Hjalmarsson', role: 'Director', from: 'Drift 7', count: 6,
      bio: 'Jónas Hjalmarsson is an Icelandic director and screenwriter.',
      portrait: null, grid: ['Drift 7','Banens Ende','Polstjernen','Aurora Station','Det Niende Lag','Ekko'],
    },
    /* 5 — the longest name and the longest role line */
    ragnhildur: {
      key: 'ragnhildur', name: 'Ragnhildur Sigurbjörg Jóhannsdóttir-Vestergaard',
      role: 'Guest Star (Episode: "Nátt yvir Fjørðin")', from: 'Nátt yvir Fjørðin', count: 3,
      /* The brief gives data set 5 a name, a role, a count and a breadcrumb and NOTHING else — no
         dates, no place, no biography. Those are left empty rather than invented: a stand-in the
         brief does not name is a defective brief, not a gap to fill. It makes this frame a second
         "a fact TMDB does not have leaves no gap" state as well as the longest-string one. */
      bio: null,
      portrait: 'c', grid: ['Nátt yvir Fjørðin','Saltvatn','Brúgvin'],
    },
  };

  /* The three illustrated portrait palettes. 2:3, a tonal gradient and a head-and-shoulders
     silhouette with the head in the TOP THIRD, so a band that crops from the top keeps the face.
     They read as a photo's BOX and its proportions, deliberately not as a finished avatar style. */
  const PORTRAIT = {
    a: { back: ['#2d3550', '#141a2b'], light: '#6d7fae', form: ['#6e7ea8', '#aebcdd'] },
    b: { back: ['#3a3326', '#171410'], light: '#9a8560', form: ['#8a7757', '#cdb58a'] },
    c: { back: ['#1f3a38', '#0e1c1d'], light: '#4f8d85', form: ['#55887f', '#93c6bd'] },
  };

  /* The Seerr overflow row under the grid (FR-RV-PPL1-4): unchanged by this round; the frames
     show only that it still sits under the grid. */
  const SEERR = ['Hjemkomst', 'Bølgebryder', 'Vargtid', 'Stormkast', 'Isbjørn'];

  window.PP = { TV, PH, L, MONTHS, PEOPLE, PORTRAIT, SEERR, POOL, grad, faceColour, hash,
    fmtDate: (lang, ymd) => L[lang].date(ymd[0], ymd[1], ymd[2]) };
})();
