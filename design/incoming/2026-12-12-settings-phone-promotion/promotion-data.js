/* =============================================================================================
   promotion-data.js — the one array this rig derives every number and every picture from.

   THE TEN CATALOG REGIONS, transcribed from
   src/commonMain/kotlin/dev/jellystructure/resolver/CertificationResolver.kt
   (CertificationCatalog.REGIONS), in catalog order: DK US GB DE SE NO FR NL IE IS.

   Real catalog values only. No title, no filename, no hostname, nothing of the household's.

   The source round (2026-12-11) measured ONE of them first in the cascade — GB, 661.8 px — and said
   so. The spec's FR-2 makes the switch width the widest row that ANY of the ten makes when it is
   first, so all ten are measured here and the maximum is what the promoted container query carries.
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

  /* The shipped strings, verbatim. `Move to top` and `More actions` are the two the spec's FR-8
     names as new; everything else is already in the product. */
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

  /* The spec's stand-in cascade, for the menu frames: GB, US, SE, NL, DK. */
  var CASCADE = ['GB', 'US', 'SE', 'NL', 'DK'].map(function (c) {
    return REGIONS.filter(function (r) { return r.code === c; })[0];
  });

  global.PRD = { REGIONS: REGIONS, CASCADE: CASCADE, STRINGS: STRINGS };
}(window));
