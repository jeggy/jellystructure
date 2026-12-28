/* ==============================================================================================
   marks-data.js — every string and number this round draws, in one place.

   PROCESS.md: derive every number in every picture from one array, so "do these pictures agree?"
   is something a reviewer checks rather than trusts. Every value is a stand-in the brief names;
   where the brief names none (the empty field's placeholder, the textarea), the round draws the
   field empty rather than invent a string. No library title, no real host, no real person.
   ============================================================================================== */
(function (global) {
  'use strict';

  /* The lineup's 40 rows: the nine stand-ins exactly, then Channel 10 … Channel 40. Of those,
     every third is hidden (12, 15, … 39), and 21 and 33 are gone — gone wins over hidden. */
  var CH = [
    { num: 1, name: 'Northwind One', kind: 'tv', cat: 'News', guide: true, state: 'shown' },
    { num: 2, name: 'Northwind Two', kind: 'tv', cat: 'Entertainment', guide: true, state: 'shown' },
    { num: 3, name: 'Harbour News 24', kind: 'tv', cat: 'News', guide: true, state: 'shown' },
    { num: 4, name: 'Fjordline Sport', kind: 'tv', cat: 'Sport', guide: false, state: 'shown' },
    { num: 5, name: 'Harbour Lights Documentary Channel HD', kind: 'tv', cat: 'Documentary', guide: true, state: 'hidden' },
    { num: 6, name: 'Cinema Nord', kind: 'tv', cat: '', guide: false, state: 'new' },
    { num: 7, name: 'Radio Tidewater', kind: 'radio', cat: 'Music', guide: true, state: 'shown' },
    { num: 8, name: 'Lighthouse FM', kind: 'radio', cat: '', guide: true, state: 'hidden' },
    { num: 9, name: 'Old Pier Classics', kind: 'tv', cat: 'Film', guide: true, state: 'gone' }
  ];
  for (var n = 10; n <= 40; n++) {
    var gone = n === 21 || n === 33;
    var hidden = (n - 9) % 3 === 0;
    CH.push({ num: n, name: 'Channel ' + n, kind: 'tv', cat: 'General', guide: true,
      state: gone ? 'gone' : (hidden ? 'hidden' : 'shown') });
  }
  /* LiveTv.kt: `c.name.take(3).uppercase()`. */
  CH.forEach(function (c) { c.initials = c.name.slice(0, 3).toUpperCase(); });

  global.M3D = {
    NAV: [
      { label: 'Dashboard' }, { label: 'Library' }, { label: 'Activity' },
      { group: 'Setup' }, { label: 'Metadata' }, { label: 'Settings' },
      { group: 'Ravilo' }, { label: 'Layout' }, { label: 'Live TV' }, { label: 'Requests' },
      { label: 'Users &amp; devices' }, { label: 'Preferences' }
    ],
    NAV_CURRENT: 'Settings',
    NAV_TAPPED: 'Metadata',

    CONN: {
      title: 'Connections',
      fields: [
        { label: 'Jellyfin URL', value: 'http://jellyfin:8096' },
        { label: 'Jellyfin API key', value: '••••••••••••', mono: true },
        { label: 'Public URL', value: 'https://media.example.org', focus: true },
        { label: 'Radarr URL', value: 'http://radarr:7878' },
        { label: 'Sonarr URL', value: 'http://sonarr:8989' }
      ],
      test: 'Test connections'
    },
    SELECT: { label: 'Scan interval', value: 'Every 6 hours' },
    ERR: { label: 'Rows on the home screen', value: '80', hint: 'Enter a whole number from 1 to 50' },
    SCH: { lead: 'Every', n: '6', unit: 'hours' },
    PATH: '/media/films/Film one (2001)/Film one (2001).mkv',
    FILTER_PH: 'Filter titles…',
    TITLES: ['Film one', 'Film two', 'Series one'],

    DOCK: {
      title: 'Scanning', count: '1 204 / 3 870', pct: 31,
      file: '/media/films/Film one (2001)/Film one (2001).mkv', chip: '1 204', link: 'open console ↗'
    },
    DASH: {
      chips: ['All · 9', 'Films · 4', 'Series · 3', 'Music · 2'],
      heading: '3 titles missing a poster',
      rows: ['Film one', 'Film two', 'Series one'],
      domain: 'Artwork',
      sentence: 'No poster — Ravilo shows a placeholder for it.',
      action: 'Fetch poster'
    },
    BAR: { text: 'Unsaved changes', discard: 'Discard', save: 'Save' },

    LINEUP: {
      title: 'Channel lineup',
      headings: ['Order', 'In Ravilo', '#', 'Channel', 'Type', 'Category', 'Guide', 'Status'],
      tv: 'TV', radio: 'Radio', epg: 'EPG', noGuide: 'no guide',
      shown: 'Shown', hidden: 'Hidden', newBadge: '✦ New since sync',
      goneBadge: 'No longer in Jellyfin', remove: 'Remove from layout',
      catPh: 'Uncategorized', namePh: 'Channel name', searchPh: 'Search channels…',
      filterLead: 'show:',
      filters: ['All', 'In Ravilo', 'Hidden', 'New', 'Unavailable', 'Radio'],
      hint: "Drag order with ▲▼ · toggle to show a channel in Ravilo · category is a free-text label (Jellyfin doesn't provide one). Hidden channels stay in Jellyfin — they just don't appear on the TV.",
      channels: CH
    }
  };
}(window));
