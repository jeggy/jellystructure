/* =============================================================================================
   settings-phone-data.js — the one array every picture in this round is derived from.

   PROCESS.md: "Derive every number in every picture from one array." Nothing in frames.html or
   settings-phone-kit.js carries a region name, a board name, a certification code, a price or a
   status line of its own; they all come from here. That is what makes "do these pictures agree
   with each other?" something a reviewer can check rather than trust.

   Every value is named exactly by the brief. The cascade is the real certification catalog's own
   values (CertificationCatalog in src/wasmJsMain) and the model prices are the real list prices —
   none of it is household data and none of it names a title.
   ============================================================================================= */
(function (global) {
  'use strict';

  /* ---------------------------------------------------------------------------------------------
     The age-rating region cascade, in order. `top` is implied by position 0 and is never stored.
     --------------------------------------------------------------------------------------------- */
  var CASCADE = [
    { code: 'GB', name: 'United Kingdom', system: 'BBFC',             scale: ['U', 'PG', '12', '15', '18'] },
    { code: 'US', name: 'United States',  system: 'MPA',              scale: ['G', 'PG', 'PG-13', 'R', 'NC-17'] },
    { code: 'SE', name: 'Sweden',         system: 'Statens medieråd', scale: ['Btl', '7', '11', '15'] },
    { code: 'NL', name: 'Netherlands',    system: 'Kijkwijzer',       scale: ['AL', '6', '9', '12', '14', '16'] },
    { code: 'DK', name: 'Denmark',        system: 'Medierådet',       scale: ['A', '7', '11', '15'] }
  ];

  /* The card's own title, badge and hint — the shipped strings, verbatim from Settings.kt's
     #sect-ageratings. The hint already says "Reorder with ▲▼", which is why the phone layout
     leaving the grip out needs no new wording. */
  var RC_CARD = {
    title: 'Age ratings',
    badge: 'region cascade',
    hint: 'TMDB carries a separate certification per country. Jellystructure picks the one to store &amp; show by walking this ' +
          '<b>region cascade</b> top-to-bottom and using the <b>first region that has a rating</b> for a title — the same ' +
          'first-match idea as the language cascade. Reorder with &#9650;&#9660;; the top region wins whenever it has a certification. ' +
          'This is fetched from TMDB on scan and stored for Ravilo &amp; the filter workbench to use.',
    add: '&#65291; Add region',
    addHint: "If none of these have a rating, the title's own primary certification is shown as a last resort.",
    topTag: 'shown by default',
    titles: { up: 'Move up', down: 'Move down', remove: 'Remove', more: 'More actions' },
    /* Option C's popover. "Move to top" is the one label in this round that is not already shipped;
       REPORT.md lists it with its Danish and Faroese drafts. */
    menu: [
      { key: 'top',    glyph: '⤒', label: 'Move to top' },
      { key: 'up',     glyph: '▲', label: 'Move up' },
      { key: 'down',   glyph: '▼', label: 'Move down' },
      { key: 'remove', glyph: '✕', label: 'Remove' }
    ]
  };

  /* ---------------------------------------------------------------------------------------------
     The two AI job cards. `what` is the shipped paragraph from SettingsAi.kt's AI_JOBS, verbatim,
     because its length is part of what the picture has to prove.
     --------------------------------------------------------------------------------------------- */
  var AI_JOBS = [
    {
      key: 'rerank',
      title: 'Recommendations re-rank',
      what: "After the weekly recommendations build, the model reads each viewer's top 100 and keeps the 50 it would pick, " +
            'in order, with a reason you can see on Users &amp; devices. It never adds a title of its own. If anything goes ' +
            'wrong, the viewer keeps the standard list.',
      model: 'Claude Opus 5 · $5 / $25 per M tokens',
      effort: 'High',
      limit: '10',
      steps: null,
      status: ['Spent this month: $3.42 of $10.00', 'Last run: 04:00 · 6 viewers re-ranked']
    },
    {
      key: 'autofetch',
      title: 'Auto-fetch',
      what: 'When you set up a fetcher on AI ▸ Fetchers, or press Re-investigate page, the model works out how that page ' +
            'serves its videos and writes the fetcher&rsquo;s recipe. Once per fetcher: a scheduled run makes no model call. ' +
            'This server reads the page, under its own name and within a general crawler&rsquo;s robots.txt rules, unless a ' +
            'fetcher is set to ignore them, and what it read goes to the model; the model never fetches anything. Watched ' +
            'live, so it is not a batch and is billed at the full price. Each turn is checked against the monthly limit ' +
            'before it is sent.',
      model: 'Claude Sonnet 5 · $2 / $10 per M tokens',
      effort: 'Medium',
      limit: '5',
      steps: '12',
      status: ['Spent this month: $0.88 of $5.00', 'Last run: never']
    }
  ];

  /* The field labels and the shipped inline widths. The desktop frame USES these widths verbatim —
     that is how it proves nothing moved — and the phone frame is the one that drops them. */
  var AI_FIELDS = {
    model:  { label: 'Model',                   width: 340 },
    effort: { label: 'Effort',                  width: 120, options: ['Low', 'Medium', 'High'] },
    limit:  { label: 'Monthly limit (USD)',     width: 110 },
    steps:  { label: 'Steps per investigation', width: 110 }
  };

  global.SPD = { CASCADE: CASCADE, RC_CARD: RC_CARD, AI_JOBS: AI_JOBS, AI_FIELDS: AI_FIELDS };
}(window));
