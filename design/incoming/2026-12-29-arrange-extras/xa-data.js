/* ================================================================================================
   xa-data.js — the one array every picture in the Arrange-extras round renders from.

   All titles, artists, folders and file names are invented stand-ins named in the brief.
   Nothing here is derived from a real library.

   DERIVED, NOT TYPED: each candidate's signals, default kind, default name and resulting path are
   computed by xa-kit.js from the file name, its folder and the runtimes below, by the rules in
   FR-11/FR-12. Sizes are not in the brief: they are runtime × one rate per library (MB per minute),
   so they cannot disagree with the runtimes.
   ================================================================================================ */
(function (global) {
  'use strict';

  /* FR-11 signal 1 — the extras words, one constant. → the kind each word defaults to (FR-12). */
  var WORDS = [
    ['behind the scenes', 'bts'], ['making of', 'bts'], ['bts', 'bts'],
    ['featurette', 'featurette'], ['deleted', 'deleted'], ['interview', 'interview'],
    ['trailer', 'trailer'], ['teaser', 'trailer'],
    ['gag reel', 'extra'], ['blooper', 'extra'], ['special feature', 'extra'], ['bonus', 'extra'], ['extra', 'extra']
  ];
  /* FR-11 signal 3 — folders Jellyfin does not read as extras */
  var ODD_FOLDERS = ['bonus', 'bonus material', 'special features', 'extra material'];

  /* FR-12 — the kinds, in the picker's order, with the folder Jellyfin reads for each */
  var KINDS = [
    { id: 'extra', en: 'Extra', da: 'Ekstra', fo: 'Eyka', dir: 'extras' },
    { id: 'bts', en: 'Behind the scenes', da: 'Bag kameraet', fo: 'Aftan fyri kameruna', dir: 'behind the scenes' },
    { id: 'featurette', en: 'Featurette', da: 'Featurette', fo: 'Featurette', dir: 'featurettes' },
    { id: 'deleted', en: 'Deleted scene', da: 'Slettet scene', fo: 'Strikað sena', dir: 'deleted scenes' },
    { id: 'interview', en: 'Interview', da: 'Interview', fo: 'Samrøða', dir: 'interviews' },
    { id: 'scene', en: 'Scene', da: 'Scene', fo: 'Sena', dir: 'scenes' },
    { id: 'short', en: 'Short', da: 'Kortfilm', fo: 'Stuttfilmur', dir: 'shorts' },
    { id: 'clip', en: 'Clip', da: 'Klip', fo: 'Brot', dir: 'clips' },
    { id: 'trailer', en: 'Trailer', da: 'Trailer', fo: 'Trailari', dir: 'trailers' }
  ];

  var RATE = { film: 45, music: 40, home: 30 };   /* MB per minute, for the size column only */

  /* The three findings. `files` is the folder's whole content (FR-11 needs every runtime to judge
     "much shorter"); `cand: true` marks a candidate row. `owns` names what the overview proposes. */
  var TITLES = [
    {
      key: 'glass', lib: 'film', libLabel: 'Films', name: 'The Glass Harbour', year: 2021,
      folder: 'The Glass Harbour (2021)',
      files: [
        { f: 'The Glass Harbour (2021).mkv', min: 128, role: 'title' },
        { f: 'Making of.mkv', min: 24, cand: true },
        { f: 'trailer final.mp4', min: 2, cand: true, rate: 25 },
        /* The brief's refusal row. Its reading — that it sits in this film's folder and Radarr has it
           as this film's file — is flagged in REPORT.md as an open question. */
        { f: 'Bonus/interview.mkv', min: 31, cand: true, refuse: 'radarr' }
      ]
    },
    {
      key: 'kestrel', lib: 'music', libLabel: 'Music videos', name: 'Live at Harbour Hall', artist: 'Kestrel Lane',
      folder: 'Kestrel Lane', sharedFolder: true,
      owners: ['Live at Harbour Hall', 'Unplugged at the Lighthouse'],
      files: [
        { f: 'Kestrel Lane - Live at Harbour Hall.mkv', min: 97, role: 'title' },
        { f: 'Kestrel Lane - Unplugged at the Lighthouse.mkv', min: 62, role: 'other' },
        { f: 'title_t01.mkv', min: 80, cand: true },
        { f: 'title_t02.mkv', min: 11, cand: true }
      ],
      ownFolder: 'Kestrel Lane/Live at Harbour Hall'
    },
    {
      key: 'cabin', lib: 'home', libLabel: 'Home videos', name: 'Cabin summer', year: 2018,
      folder: 'Cabin summer (2018)', proposed: true,
      files: [
        { f: 'A1_t00.mkv', min: 58, cand: true, main: true },
        { f: 'A2_t01.mkv', min: 46, cand: true }
      ]
    }
  ];

  /* What the operator has done to the rows, per frame. Keyed `<title>/<file>`. */
  var EDITS = {
    proposal: {},
    leave: { 'cabin/A2_t01.mkv': { becomes: 'leave' } },
    editing: {
      'kestrel/title_t01.mkv': { name: 'Rehearsal' },
      'kestrel/title_t02.mkv': { name: 'Backstage/Encore', kindOpen: true, kind: 'bts' }
    },
    applied: {
      'kestrel/title_t01.mkv': { name: 'Rehearsal' },
      'kestrel/title_t02.mkv': { name: 'Backstage', kind: 'bts' },
      'cabin/A2_t01.mkv': { name: 'Evening by the lake' }
    }
  };

  /* FR-13 result states for the after-Apply frame (server-pushed; the frontend derives none). */
  var RESULTS = {
    glass: { state: 'moved' },
    kestrel: { state: 'partial', missing: 'title_t02.mkv' },
    cabin: { state: 'stopped', at: 'A2_t01.mkv', why: 'someone started playing it at 21:04' }
  };

  var NAV = [
    { label: 'Dashboard' }, { label: 'Library' }, { label: 'Activity' },
    { group: 'Setup' }, { label: 'Metadata' }, { label: 'Settings' },
    { group: 'Ravilo' }, { label: 'Layout' }, { label: 'Live TV' }, { label: 'Requests' },
    { label: 'Users &amp; devices' }, { label: 'Preferences' }
  ];

  /* the Dashboard's other yellow rows: invented, as in earlier admin rounds */
  var DASH_ROWS = [
    { dom: 'Files', t: 'Films with no folder of their own', s: 'Their pictures can show up on other films until each has a folder.', n: 2, u: 'films', a: 'Look and move…' },
    { dom: 'Metadata', t: 'Northbound Ferry', s: 'Season 3 has two episodes with the same number.', a: 'Open', open: true }
  ];

  global.XAD = { WORDS: WORDS, ODD_FOLDERS: ODD_FOLDERS, KINDS: KINDS, RATE: RATE, TITLES: TITLES, EDITS: EDITS, RESULTS: RESULTS, NAV: NAV, DASH_ROWS: DASH_ROWS };
}(window));
