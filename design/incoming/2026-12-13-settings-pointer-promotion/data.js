/* =============================================================================================
   laptop-data.js — the one array this round derives every number and every picture from.

   THE TEN CATALOG REGIONS, transcribed from
   src/commonMain/kotlin/dev/jellystructure/resolver/CertificationResolver.kt
   (CertificationCatalog.REGIONS), in catalog order: DK US GB DE SE NO FR NL IE IS.
   Identical to design/incoming/2026-12-12-settings-phone-promotion/promotion-data.js, so the two
   rounds' figures are comparable line for line.

   Real catalog values only. No title, no filename, no household hostname — the `config.toml`
   preview column below is invented and uses Docker service names and `localhost` alone.

   The stand-in cascade the brief names is GB, US, SE, NL, DK.
   ============================================================================================= */
(function (global) {
  'use strict';

  var REGIONS = [
    { code: 'DK', name: 'Denmark',        system: 'Medierådet',       scale: ['A', '7', '11', '15'] },
    { code: 'US', name: 'United States',  system: 'MPA',              scale: ['G', 'PG', 'PG-13', 'R', 'NC-17'] },
    { code: 'GB', name: 'United Kingdom', system: 'BBFC',             scale: ['U', 'PG', '12', '15', '18'] },
    { code: 'DE', name: 'Germany',        system: 'FSK',              scale: ['0', '6', '12', '16', '18'] },
    { code: 'SE', name: 'Sweden',         system: 'Statens medieråd', scale: ['Btl', '7', '11', '15'] },
    { code: 'NO', name: 'Norway',         system: 'Medietilsynet',    scale: ['A', '6', '9', '12', '15', '18'] },
    { code: 'FR', name: 'France',         system: 'CNC',              scale: ['U', '10', '12', '16', '18'] },
    { code: 'NL', name: 'Netherlands',    system: 'Kijkwijzer',       scale: ['AL', '6', '9', '12', '14', '16'] },
    { code: 'IE', name: 'Ireland',        system: 'IFCO',             scale: ['G', 'PG', '12', '15', '16', '18'] },
    { code: 'IS', name: 'Iceland',        system: 'SMÁÍS',            scale: ['L', '7', '9', '12', '16'] }
  ];

  var CASCADE = ['GB', 'US', 'SE', 'NL', 'DK'].map(function (c) {
    return REGIONS.filter(function (r) { return r.code === c; })[0];
  });

  /* Shipped strings, verbatim from Settings.kt and SettingsAi.kt. */
  var STRINGS = {
    topTag: 'shown by default',
    up: 'Move up',
    down: 'Move down',
    remove: 'Remove',
    more: 'More actions',
    menu: [
      { key: 'top',    glyph: '⤒', label: 'Move to top' },
      { key: 'up',     glyph: '▲', label: 'Move up' },
      { key: 'down',   glyph: '▼', label: 'Move down' },
      { key: 'remove', glyph: '✕', label: 'Remove' }
    ]
  };

  /* The shell's sidebar, from Shell.kt's NAV (labels and grouping only — the rail is a fixed
     248 px grid column, so nothing here moves a single measured number). */
  var NAV = {
    pre: ['Dashboard', 'Library', 'Activity'],
    groups: [
      { label: 'Setup',  items: ['Metadata', 'Settings'] },
      { label: 'Ravilo', items: ['Layout', 'Live TV', 'Requests', 'Users &amp; devices', 'Preferences'] }
    ],
    active: 'Settings'
  };

  /* Settings.kt's SETTINGS_TAB_LABELS, in order. */
  var TABS = [
    ['connections', 'Connections'], ['libraries', 'Libraries'], ['processing', 'Processing'],
    ['metadata', 'Metadata'], ['downloads', 'Download tools'], ['notifications', 'Notifications'],
    ['ai', 'AI'], ['advanced', 'Advanced']
  ];

  /* The preview column. Invented values; `jellyfin`/`radarr` are Docker service names and the one
     address is `localhost`. The cascade is the brief's, so the preview and the rows agree. */
  var TOML = [
    ['c', '# written by jellystructure'],
    ['c', '[api_keys]'],
    ['', 'jellyfin_url = "http://jellyfin:8096"'],
    ['', 'jellyfin_token = "•••"'],
    ['', 'tmdb_v3_key = "•••"'],
    ['b', ''],
    ['c', '[metadata]'],
    ['', 'fallback_language = "en"'],
    ['', 'overwrite_nfo = false'],
    ['', 'fetch_images = true'],
    ['', 'tell_jellyfin = true'],
    ['', 'age_rating_regions = ['],
    ['', '  "GB", "US", "SE",'],
    ['', '  "NL", "DK",'],
    ['', ']'],
    ['b', ''],
    ['c', '[scanning]'],
    ['', 'threads = 4'],
    ['', 'episode_cap = 0'],
    ['b', ''],
    ['c', '[radarr]'],
    ['', 'enabled = true'],
    ['', 'url = "http://radarr:7878"'],
    ['b', ''],
    ['c', '[ai]'],
    ['', 'base_url = "http://localhost:4000"'],
    ['', 'rerank_enabled = true'],
    ['', 'rerank_limit_usd = 10.0']
  ];

  /* SettingsAi.kt's AI_JOBS — the brief asks only for *Recommendations re-rank*, and its `what`
     paragraph is verbatim because its LENGTH is part of what the picture has to prove. */
  var AI_JOB = {
    title: 'Recommendations re-rank',
    model: 'Claude Opus 5 · $5 / $25 per M tokens',
    effort: 'High',
    limit: '10',
    what: "After the weekly recommendations build, the model reads each viewer's top 100 and keeps " +
          'the 50 it would pick, in order, with a reason you can see on Users &amp; devices. It never ' +
          'adds a title of its own. If anything goes wrong, the viewer keeps the standard list.'
  };

  global.LAP = { REGIONS: REGIONS, CASCADE: CASCADE, STRINGS: STRINGS, NAV: NAV, TABS: TABS,
                 TOML: TOML, AI_JOB: AI_JOB };
}(window));
