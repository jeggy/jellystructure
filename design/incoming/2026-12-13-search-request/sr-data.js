/* ================================================================================================
   sr-data.js — EVERY number, title, year, badge and string this round draws, in one place.

   PROCESS.md: "Derive every number in every picture from one array." Nothing below is read from
   the library and nothing is computed in a builder: a reviewer asking "do these pictures agree
   with each other?" reads this file and then the PNGs, and never has to read the markup.

   All of it is invented stand-in data, named exactly as the brief names it. No library title, no
   filename, no host, no address appears anywhere in this round. Posters are CSS gradients with the
   title set over them (the mockup's own `artGrad`), so the render makes no network request of any
   kind and there is no image that could be mistaken for a real poster.
   ================================================================================================ */
(function () {
  'use strict';

  /* ---- the surfaces, as the shipped app measures them --------------------------------------- */
  var SURFACE = {
    /* The TV stage is 1920 x 1080 and the mockup's own coordinate system (design/ravilo/ravilo.css
       is written in those px). 960 x 540 dp at density 2 is the same stage; the dp figure the
       brief quotes and the px figure below are two readings of one screen, and the REPORT gives
       both for every measurement that matters. */
    tv:    { w: 1920, h: 1080, cols: 6, hpad: 64 },
    /* Pixel 9, portrait, as design/ravilo/mobile/ravilo-phone.css draws it. */
    phone: { w: 412, h: 915, cols: 3, hpad: 18 },
    /* The desktop window at the brief's width; the sidebar is 236 px of it (`.win` in
       design/ravilo/desktop-directions.css). */
    /* `cols` here is what `GridCells.Adaptive(138.dp)` / `.grid`'s auto-fill actually resolves to
       in a 1280 window with the 236 px sidebar — measured in the render, not assumed. */
    desk:  { w: 1280, h: 800, cols: 5, hpad: 28 }
  };

  /* ---- the viewers ---------------------------------------------------------------------------
     FR-1: a viewer who may not request sees no Request group and the page sends no request-service
     query for them. `mayRequest` is the one field that decides it, exactly as `discoverAvailable`
     does in the app. */
  var VIEWERS = {
    anna: { id: 'anna', name: 'Anna', initials: 'AN', mayRequest: true },
    theo: { id: 'theo', name: 'Theo', initials: 'TH', mayRequest: false }
  };

  /* ---- poster stand-ins -----------------------------------------------------------------------
     A hue per title, deterministic from its position in the query's list, so two renders of the
     same frame are identical and no two neighbours collide. Never a picture. */
  function grad(h) {
    return 'linear-gradient(150deg, hsl(' + h + ' 44% 30%), hsl(' + ((h + 38) % 360) + ' 52% 17%))';
  }

  /* ---- the library's own results --------------------------------------------------------------
     `GET /api/tv/search`'s titles group. year + first genre is the subline the shipped Tile draws
     (`MediaCard` -> `.sub`), so the data carries exactly those two fields and nothing else. */
  var LIBRARY = {
    lantern: [
      { title: 'Lanternfall',             year: 2021, kind: 'film',   genre: 'Drama' },
      { title: 'The Lantern House',       year: 2019, kind: 'series', genre: 'Mystery' },
      { title: 'Lanterns on the Fjord',   year: 2016, kind: 'film',   genre: 'Drama' }
    ],
    /* The long case: 14 titles, which is three rows of six on the TV. */
    night: [
      { title: 'Night Ferry to Skelby',    year: 2022, kind: 'film',   genre: 'Thriller' },
      { title: 'Nightwatch Bay',           year: 2020, kind: 'series', genre: 'Crime' },
      { title: 'The Night Shift Diaries',  year: 2023, kind: 'series', genre: 'Drama' },
      { title: 'A Night at the Harbour Inn', year: 2018, kind: 'film', genre: 'Comedy' },
      { title: 'Nightfall Road',           year: 2015, kind: 'film',   genre: 'Thriller' },
      { title: 'Night Owls of Brennvík',   year: 2021, kind: 'series', genre: 'Comedy' },
      { title: 'Nights of Amber Glass',    year: 2017, kind: 'film',   genre: 'Drama' },
      { title: 'The Longest Night Bus',    year: 2019, kind: 'film',   genre: 'Drama' },
      { title: 'Midnight Orchard',         year: 2024, kind: 'series', genre: 'Mystery' },
      { title: 'Night Train to Varn',      year: 2016, kind: 'film',   genre: 'Thriller' },
      { title: 'After the Night Market',   year: 2022, kind: 'film',   genre: 'Drama' },
      { title: 'The Night Garden Club',    year: 2020, kind: 'series', genre: 'Drama' },
      { title: 'A Quiet Night in Ostby',   year: 2014, kind: 'film',   genre: 'Comedy' },
      { title: 'Night Market Kitchen',     year: 2023, kind: 'series', genre: 'Documentary' }
    ],
    harbour: []
  };

  /* ---- the request service's results ----------------------------------------------------------
     `GET /api/tv/search/seerr`'s entries. `status` is the shipped AcquisitionStatus, and the badge
     each one draws is BADGE below — the words are `RequestTile`'s, copied from i18n/en.json's
     `acq.*` keys and not re-written here.

     `available` is carried deliberately: FR-3 leaves it OUT of the group, and a round that simply
     omitted it from the data could not show that the rule is what omits it. `SR.requestRow()` is
     the one place the filter happens, so every frame drops it the same way.

     `rating` is a STRING, not a number: the shipped `requestSubline` interpolates a Kotlin Double,
     so 8.0 reaches the tile as "8.0". JavaScript prints the same literal as "8", and the first
     render of this round put "★8" in a picture the Compose port would draw "★8.0". A number in a
     picture that disagrees with the product is a number somebody will build to.

     DEB-8443 brief gap, recorded rather than invented away: the brief names *Lanternfall 2* as
     "downloading" but the shipped badge for DOWNLOADING is `acq.fetching` = "Fetching · {amount}",
     which needs an amount the brief does not name. 42 % is this round's assumption; the REPORT
     says so, and nothing else in the round depends on the figure. */
  var REQUESTS = {
    lantern: [
      { title: 'Lanternfall',             year: 2021, kind: 'film',   genre: 'Drama',    rating: '7.4', status: 'available' },
      { title: 'Lantern Season',          year: 2024, kind: 'film',   genre: 'Drama',    rating: '7.1', status: 'not_requested' },
      { title: 'The Last Lantern Keeper', year: 2023, kind: 'series', genre: 'Mystery',  rating: '8.0', status: 'requested' },
      { title: 'Lanternfall 2',           year: 2025, kind: 'film',   genre: 'Drama',    rating: '6.8', status: 'downloading', amount: '42%' },
      { title: 'Paper Lanterns of Vell',  year: 2018, kind: 'film',   genre: 'Fantasy',  rating: '7.6', status: 'failed' }
    ],
    night: [
      { title: 'Night Signal',            year: 2025, kind: 'film',   genre: 'Thriller', rating: '6.9', status: 'not_requested' },
      { title: 'Night Lanes',             year: 2024, kind: 'series', genre: 'Crime',    rating: '7.3', status: 'not_requested' },
      { title: 'Nightborne',              year: 2023, kind: 'film',   genre: 'Horror',   rating: '6.2', status: 'requested' }
    ],
    harbour: [
      { title: 'Harbour Lights of Skelby', year: 2022, kind: 'film',   genre: 'Drama',   rating: '7.2', status: 'not_requested' },
      { title: 'Harbour of Glass',         year: 2024, kind: 'series', genre: 'Mystery', rating: '7.8', status: 'not_requested' }
    ]
  };

  /* ---- the status badge -----------------------------------------------------------------------
     RequestScreen.kt `discoverStatusLabel` + `discoverStatusColor`, read out of the source and the
     three i18n files. NOT_REQUESTED draws NO badge at all — the 2026-07-05 bug fix in that file
     removed the "Request" badge every unrequested tile used to carry, and this round keeps it
     removed. `colour` is the shipped hex, not a mockup approximation.

     The mockup's own request tile (`.rtile` / `.rstat` in ravilo.css) puts this status in the
     SUBLINE instead, with a pulsing dot and a spinner. The shipped Compose tile puts it on the
     poster as `episodeBadge`. The brief says the tile is `RequestTile`, so these pictures draw the
     shipped form; the divergence is in the REPORT, not fixed in either file. */
  var BADGE = {
    available:     null,  /* never drawn: FR-3 leaves AVAILABLE out of the group entirely */
    not_requested: null,  /* no badge — the tile's neutral look */
    requested:     { en: 'Requested',    da: 'Anmodet',     fo: 'Umbiðið',        colour: '#7b6ef0' },
    queued:        { en: 'In queue',     da: 'I kø',        fo: 'Í rað',          colour: '#7b6ef0' },
    downloading:   { en: 'Fetching',     da: 'Henter',      fo: 'Heintar',        colour: '#7b6ef0' },
    importing:     { en: 'Importing…',   da: 'Importerer…', fo: 'Innflytur…',     colour: '#7b6ef0' },
    failed:        { en: 'Failed',       da: 'Mislykkedes', fo: 'Miseydnaðist',   colour: '#e3554e' }
  };

  /* ---- strings ---------------------------------------------------------------------------------
     Shipped keys keep the shipped words; the four NEW strings are marked `new: true` and are
     decision 3. Danish and Faroese are drafts and the REPORT lists them flat with a review note,
     as DEB-5836's did.

     Rule 12 holds for every one of them: no viewer string here names the request service, a
     plugin, a protocol or a status code. */
  var STR = {
    /* shipped */
    search:        { en: 'Search',                  da: 'Søg',                      fo: 'Leita' },
    placeholder:   { en: 'Titles, actors, directors…', da: 'Titler, skuespillere, instruktører…', fo: 'Heitir, leikarar, leikstjórar…' },
    clear:         { en: 'Clear',                   da: 'Ryd',                      fo: 'Rudda' },
    results:       { en: '{n} results',             da: '{n} resultater',           fo: '{n} úrslit' },
    result_one:    { en: '1 result',                da: '1 resultat',               fo: '1 úrslit' },
    empty:         { en: 'No results for “{q}”',    da: 'Ingen resultater for “{q}”', fo: 'Eingin úrslit fyri “{q}”' },
    see_all:       { en: 'See all',                 da: 'Se alle',                  fo: 'Síggj alt' },
    try_again:     { en: 'Try again',               da: 'Prøv igen',                fo: 'Royn aftur' },
    nav_home:      { en: 'Home',                    da: 'Hjem',                     fo: 'Heim' },
    nav_films:     { en: 'Films',                   da: 'Film',                     fo: 'Filmar' },
    nav_series:    { en: 'Series',                  da: 'Serier',                   fo: 'Seriur' },
    nav_discover:  { en: 'Discover',                da: 'Opdag',                    fo: 'Kanna' },
    nav_library:   { en: 'Library',                 da: 'Bibliotek',                fo: 'Savn' },
    nav_profile:   { en: 'Profile',                 da: 'Profil',                   fo: 'Vangi' },

    /* NEW — decision 3. The recommended wording. */
    group:         { en: 'Available to request',    da: 'Kan anmodes',              fo: 'Kann biðjast um', new: true },
    /* NEW — the alternative wording the strings study draws beside it. */
    group_alt:     { en: 'Not in your library yet', da: 'Ikke i dit bibliotek endnu', fo: 'Ikki í tínum savni enn', new: true },
    /* NEW — FR-4's one line, in the voice of "A failure says what happened and offers a way out". */
    failed_line:   { en: 'Couldn’t check what you can request.', da: 'Kunne ikke se efter, hvad du kan anmode om.', fo: 'Kundi ikki kanna, hvat tú kanst biðja um.', new: true },
    /* NEW — option A and C only: the title grid's own last cell once it is capped. */
    see_all_titles:{ en: 'See all titles',          da: 'Se alle titler',           fo: 'Síggj allar heitir', new: true }
  };

  /* ---- the three options for decision 1 ---------------------------------------------------------
     `titleRows` is how many rows of the title grid the Search page draws before its own See all
     tile; `requestAbove` is whether the Request group is drawn above the title grid or below it.
     Everything else about the three is identical, which is the point. */
  var OPTIONS = {
    a: { key: 'a', name: 'Titles stop at two rows', titleRows: 2, requestAbove: false },
    b: { key: 'b', name: 'Request above the titles', titleRows: 0, requestAbove: true },
    c: { key: 'c', name: 'Titles stop at one row',  titleRows: 1, requestAbove: false }
  };

  /* Decision 2 — how many request tiles before See all. One row's worth at the surface's own
     column count, with the See all tile taking the last cell of that row, so the group is exactly
     one row on every surface and never a second. */
  function requestTileCap(surface) { return (SURFACE[surface].cols || 6) - 1; }

  window.SR = {
    SURFACE: SURFACE, VIEWERS: VIEWERS, LIBRARY: LIBRARY, REQUESTS: REQUESTS,
    BADGE: BADGE, STR: STR, OPTIONS: OPTIONS, grad: grad, requestTileCap: requestTileCap,

    /* The library's titles for a query, as the page draws them under an option: the cap, and
       whether a See all titles cell is needed. One function, so no frame can disagree with
       another about how long the grid is. */
    titleGrid: function (query, surface, opt) {
      var all = LIBRARY[query] || [];
      var cols = SURFACE[surface].cols || 6;
      var o = OPTIONS[opt];
      if (!o.titleRows) return { items: all, truncated: false, hidden: 0, cols: cols };
      var cap = o.titleRows * cols;
      if (all.length <= cap) return { items: all, truncated: false, hidden: 0, cols: cols };
      /* The See all titles cell takes one of the capped row's cells, so the grid stays rectangular. */
      var shown = all.slice(0, cap - 1);
      return { items: shown, truncated: true, hidden: all.length - shown.length, cols: cols };
    },

    /* FR-3's filter and FR-3's cap, in the one place every frame reads. */
    requestRow: function (query, surface) {
      var all = (REQUESTS[query] || []).filter(function (e) { return e.status !== 'available'; });
      var cap = requestTileCap(surface);
      return { items: all.slice(0, cap), hidden: Math.max(0, all.length - cap), total: all.length };
    }
  };
})();
