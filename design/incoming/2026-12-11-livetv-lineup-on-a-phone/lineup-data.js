/* ================================================================================================
   lineup-data.js — every number, name and state in every picture of this round, in one array.

   PROCESS.md: "Derive every number in every picture from one array." Nothing in the kit invents a
   value, a count or a label; if two frames disagree about a channel, this file is where that
   disagreement would have to be, and it is one object per channel.

   THE DATA IS THE BRIEF'S STAND-IN SET, EXACTLY. Nine invented channels, nine invented initials
   chips, invented counts. Nothing here is read from prod, from the demo instance, or from any
   household's lineup, and no real broadcaster's name, number or logo appears. The initials are the
   first three letters of the invented name, which is what the shipped page does when a channel has
   no logo (`c.name.take(3).uppercase()`, LiveTv.kt).
   ================================================================================================ */

(function () {
  'use strict';

  window.LTV = {

    /* ── the bar ─────────────────────────────────────────────────────────────────────────────── */
    bar: {
      title: 'Ravilo · Live TV',
      badge: 'app config',
      reach: '● connected via Jellyfin',
      refresh: '⟲ Refresh from Jellyfin',
      masterLabel: 'Live TV in Ravilo',
      masterOn: true
    },

    /* ── the Source card (`.ltv-kv`) ─────────────────────────────────────────────────────────── */
    source: [
      { k: 'Channels discovered', v: '9',        big: true },
      { k: 'Shown in Ravilo',     v: '5',        big: true },
      { k: 'Guide data',          v: 'Jellyfin', big: false },
      { k: 'Last synced',         v: '12 min ago', big: false }
    ],

    /* ── the Guide card ──────────────────────────────────────────────────────────────────────────
       The shipped schedule control (SchedulePickerHtml.kt) at its default `0 * * * *`, which the
       control reads as HOURS / n=1 / minute 0 — "every hour". The foot is the server's own sentence
       and its next five runs; the control is `canOff = false, floorMinutes = 15` for this page
       (DEB-4387 FR-5.1), so there is no *Off* in the unit menu.
       The zone is a deliberately neutral stand-in: the real one names where an instance is. */
    guide: {
      label: 'Refresh the guide',
      n: '1',
      minute: '0',
      zone: 'UTC',
      says: 'Every hour, at minute 0.',
      runs: [
        ['Today',    '14:00'],
        ['Today',    '15:00'],
        ['Today',    '16:00'],
        ['Today',    '17:00'],
        ['Today',    '18:00']
      ],
      hint: "How often jellystructure re-pulls now/next + the full schedule from Jellyfin's own guide."
    },

    /* ── the *Lineup changed* banner ─────────────────────────────────────────────────────────── */
    banner: { newCount: 1, goneCount: 1 },

    /* ── the lineup ──────────────────────────────────────────────────────────────────────────────
       `state` is the one the shipped page derives, not a second source of truth:
         shown   — in Ravilo
         hidden  — `tr.off`, the page-local 50 % fade
         new     — `tr.off new`, hidden but at FULL strength (wf.css:1085, FR-12)
         gone    — `tr.removed`, the red tint and *Remove from layout*
       `cat: ''` draws the shipped placeholder, which is the word *Uncategorized* in the input's
       placeholder ink and not a value. Row 5 is the long name on purpose. */
    channels: [
      { num: 1, name: 'Northwind One',                         initials: 'NOR', kind: 'tv',    cat: 'News',          guide: true,  state: 'shown'  },
      { num: 2, name: 'Northwind Two',                         initials: 'NOR', kind: 'tv',    cat: 'Entertainment', guide: true,  state: 'shown'  },
      { num: 3, name: 'Harbour News 24',                       initials: 'HAR', kind: 'tv',    cat: 'News',          guide: true,  state: 'shown'  },
      { num: 4, name: 'Fjordline Sport',                       initials: 'FJO', kind: 'tv',    cat: 'Sport',         guide: false, state: 'shown'  },
      { num: 5, name: 'Harbour Lights Documentary Channel HD', initials: 'HAR', kind: 'tv',    cat: 'Documentary',   guide: true,  state: 'hidden' },
      { num: 6, name: 'Cinema Nord',                           initials: 'CIN', kind: 'tv',    cat: '',              guide: false, state: 'new'    },
      { num: 7, name: 'Radio Tidewater',                       initials: 'RAD', kind: 'radio', cat: 'Music',         guide: true,  state: 'shown'  },
      { num: 8, name: 'Lighthouse FM',                         initials: 'LIG', kind: 'radio', cat: '',              guide: true,  state: 'hidden' },
      { num: 9, name: 'Old Pier Classics',                     initials: 'OLD', kind: 'tv',    cat: 'Film',          guide: true,  state: 'gone'   }
    ],

    /* ── every string in a picture ───────────────────────────────────────────────────────────────
       `phoneHint` and `openClose` are the round's NEW strings and are listed as such in REPORT.md.
       Everything else is the shipped wording, copied from LiveTv.kt. */
    t: {
      pageSub1: 'Ravilo watches Live TV through Jellyfin — ',
      pageSubB1: 'tuners and the program guide are configured in Jellyfin',
      pageSub2: '. Here you choose ',
      pageSubB2: 'which channels appear in Ravilo',
      pageSub3: ', set their number, logo & order, and how often the guide refreshes. Per-user access (who sees Live TV, and which channels) lives in the ',
      pageSubLink: 'Ravilo config',
      pageSub4: '.',

      sourceH: 'Source',
      sourceNote1: 'The tuner (HDHomeRun / M3U) and EPG are managed in ',
      sourceNoteB: 'Jellyfin ▸ Live TV',
      sourceNote2: '. Jellystructure reads the resulting channel list and guide — it never touches the tuner.',
      guideH: 'Guide',

      bannerBadge: 'Lineup changed',
      bannerShowNew: 'Show new channels',
      bannerRemoveMissing: 'Remove missing',

      lineupH: 'Channel lineup',
      searchPh: 'Search channels…',
      filterLead: 'show:',
      filters: [
        { f: 'all',     label: 'All' },
        { f: 'shown',   label: 'In Ravilo' },
        { f: 'hidden',  label: 'Hidden' },
        { f: 'new',     label: 'New' },
        { f: 'removed', label: 'Unavailable' },
        { f: 'radio',   label: 'Radio', mark: true }
      ],
      /* The shipped hint, unchanged, which every desktop frame carries. */
      hint: "Drag order with ▲▼ · toggle to show a channel in Ravilo · category is a free-text label (Jellyfin doesn't provide one). Hidden channels stay in Jellyfin — they just don't appear on the TV.",
      /* NEW STRINGS — B ONLY. A and C leave the shipped hint alone; see lineup-kit.js. */
      phoneHintB: "Tap a channel to edit it · toggle to show it in Ravilo · ▲▼ and the category are in the editor. Hidden channels stay in Jellyfin — they just don't appear on the TV.",
      openClose: 'Done',
      openEditing: 'Editing',
      /* NEW STRING — C ONLY. */
      swipe: 'Swipe the table sideways to reach Category, Guide and Status →',

      more: 'Showing all 8 channels Jellyfin currently provides · plus any flagged unavailable.',
      headings: ['Order', 'In Ravilo', '#', 'Channel', 'Type', 'Category', 'Guide', 'Status'],

      namePh: 'Channel name',
      catPh: 'Uncategorized',
      epg: 'EPG',
      noGuide: 'no guide',
      shown: 'Shown',
      hidden: 'Hidden',
      newBadge: '✦ New since sync',
      goneBadge: 'No longer in Jellyfin',
      remove: 'Remove from layout',
      tv: 'TV',
      radio: 'Radio',
      labelInRavilo: 'In Ravilo',
      topbarLogo: 'Jellystructure'
    }
  };
})();
