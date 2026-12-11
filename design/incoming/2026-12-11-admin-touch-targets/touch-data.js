/* ==============================================================================================
   touch-data.js — every string and number this round draws, in one place.

   PROCESS.md: "derive every number in every picture from one array", so that "do these pictures
   agree with each other?" is something a reviewer can check rather than trust. The specimen, the
   four page frames and the diagnostics all read from here.

   Every value is a stand-in named by the brief. No library title, no real host, no real person.
   ============================================================================================== */
(function (global) {
  'use strict';

  global.TTD = {

    /* ------------------------------------------------------------------ the shell's own nav.
       The labels and the grouping are the shipped ones (Shell.kt's NAV), because the drawer frame
       is a picture of the shipped drawer with one rule added. */
    NAV: [
      { label: 'Dashboard' },
      { label: 'Library' },
      { label: 'Activity' },
      { group: 'Setup' },
      { label: 'Metadata' },
      { label: 'Settings' },
      { group: 'Ravilo' },
      { label: 'Layout' },
      { label: 'Live TV' },
      { label: 'Requests' },
      { label: 'Users &amp; devices' },
      { label: 'Preferences' }
    ],

    /* ------------------------------------------------------------------ Dashboard · the top.
       The four domain chips the brief names, `All` active, and one attention group. */
    DASH: {
      chips: [
        { label: 'All · 9', on: true },
        { label: 'Films · 4' },
        { label: 'Series · 3' },
        { label: 'Music · 2' }
      ],
      headline: '1 critical · 2 warnings',
      things: '9 things could be fixed',
      band: {
        title: 'To fix',
        size: '3 rows',
        domain: 'Artwork',
        /* The group the brief names, and its three rows. The titles are invented. */
        heading: '3 titles missing a poster',
        rows: [
          { title: 'Film one', sentence: 'No poster — Ravilo shows a placeholder for it.' },
          { title: 'Film two', sentence: 'No poster — Ravilo shows a placeholder for it.' },
          { title: 'Series one', sentence: 'No poster — Ravilo shows a placeholder for it.' }
        ],
        fix: 'One click here',
        action: 'Fetch poster'
      }
    },

    /* ------------------------------------------------------------------ Metadata · Tags.
       24 invented tags; the two the brief asks for carry the accent fill the shipped markup gives
       a user-coloured tag (an inline `background: var(--hi)`, which trips wf.css's white-ink rule). */
    TAGS: [
      { name: 'Comfort watch', accent: true }, { name: 'Sunday film' }, { name: 'Rewatch' },
      { name: 'Watch together' }, { name: 'Award season', accent: true }, { name: 'Short' },
      { name: 'Long' }, { name: 'Subtitled' }, { name: 'Dubbed' }, { name: 'Documentary night' },
      { name: 'Holiday' }, { name: 'Summer' }, { name: 'Black &amp; white' }, { name: 'Silent' },
      { name: 'Animated' }, { name: 'Stop-motion' }, { name: 'Cult' }, { name: 'Classic' },
      { name: 'New this month' }, { name: 'Leaving soon' }, { name: 'Family' }, { name: 'Late night' },
      { name: 'Live recording' }, { name: 'Remastered' }
    ],
    TAGS_HEAD: 'Jellystructure Tags',
    TAGS_NEW: '+ New tag',
    TAGS_FILTER: 'Filter tags',

    /* ------------------------------------------------------------------ Ravilo · Users & devices. */
    USERS: [
      {
        name: 'alex', admin: true, grad: 'usr-g0', initials: 'a',
        summary: '<b>1</b> device<span class="usr-sep">·</span><b>1</b> connected',
        access: 'All libraries · max rating 15',
        device: {
          name: 'Living-room TV', platform: 'Android TV', version: 'Ravilo 1.78',
          connected: true, seen: '2 h ago'
        },
        sessions: [
          { what: 'Firefox on Linux', seen: '2 h ago', current: true },
          { what: 'Safari on iPhone', seen: 'yesterday' }
        ]
      },
      {
        name: 'sam', admin: false, grad: 'usr-g2', initials: 's',
        summary: '<b>1</b> device<span class="usr-sep">·</span><b>0</b> connected',
        access: 'All libraries',
        device: {
          name: 'Phone', platform: 'Android', version: 'Ravilo 1.78',
          connected: false, seen: 'yesterday'
        },
        sessions: []
      }
    ],
    USERS_TITLE: 'Ravilo · Users &amp; devices',
    USERS_BADGE: 'from Jellyfin',
    USERS_INTRO: 'Every Jellyfin user with their <b>Ravilo devices</b> and <b>admin web sessions</b> — ' +
      'created, last used, and whether it&rsquo;s connected now.',
    USERS_FOLD: 'How this page works &#9662;',
    USERS_SES_FOLD: 'Admin web sessions · 2 &#9662;',

    /* ------------------------------------------------------------------ Settings · Connections.
       The five fields the brief names, in its order, with its values. */
    CONN: {
      title: 'Connections',
      fields: [
        { label: 'Jellyfin URL', value: 'http://jellyfin:8096' },
        { label: 'Jellyfin API key', value: '••••••••••••' },
        { label: 'Public URL', value: 'https://media.example.org', focus: true },
        { label: 'Radarr URL', value: 'http://radarr:7878' },
        { label: 'Sonarr URL', value: 'http://sonarr:8989' }
      ],
      test: 'Test connections'
    },

    /* ------------------------------------------------------------------ the specimen sheet.
       One row per control the brief lists. `hit` is the selector the instrument measures — the
       control's own hit area, which for a label row is the label and not the box inside it. */
    SPECIMEN: [
      { cls: '.btn',             hit: '.btn' },
      { cls: '.btn.primary',     hit: '.btn' },
      { cls: '.btn.sm',          hit: '.btn' },
      { cls: '.btn.sm.ghost',    hit: '.btn' },
      { cls: '.btn.sm + ✎',      hit: '.btn', wide: true },
      { cls: '.btn.sm + ✕',      hit: '.btn', wide: true },
      { cls: '.chip',            hit: '.chip' },
      { cls: '.chip.act',        hit: '.chip' },
      { cls: '.chip.ghost',      hit: '.chip' },
      { cls: '.seg',             hit: '.seg span' },
      { cls: '.seg-pill',        hit: '.seg-pill button' },
      { cls: '.tabs2',           hit: '.tabs2 .on' },
      { cls: '.input (empty)',   hit: '.input' },
      { cls: '.input (filled)',  hit: '.input' },
      { cls: '.input (focused)', hit: '.input' },
      { cls: 'select.input',     hit: '.input' },
      { cls: '.toggle',          hit: '.toggle', pseudo: true },
      { cls: 'checkbox + label', hit: '.usr-ctl-lbl' },
      { cls: '.usr-fold-btn',    hit: '.usr-fold-btn' }
    ],

    /* The long option text the brief asks the 16 px select to cut short rather than widen the card. */
    SELECT_LONG: 'Every library, including the ones added later',

    SIGN_OUT: 'Sign out'
  };
}(window));
