/* ================================================================================================
   overflows-data.js — every number, string and date this round draws, in one place.

   PROCESS.md: "Derive every number in every picture from one array." Nothing in overflows-kit.js
   invents a value; it only shapes what is here. So "do these twelve pictures agree with each other?"
   is something a reviewer can check rather than trust.

   THE DATES ARE TABLED, NOT COMPUTED. SamsungTvRequests.kt formats with `new Date(ms).toLocaleString()`
   and Chromium in the render container has no Faroese locale and no household timezone — a computed
   date would be reporting a rendering accident. These are the shape Chromium's en-US default produces,
   which is what the shipped page shows today.

   THE BRIEF DID NOT NAME THE DATES, the release tag or the decider. Those four values are therefore
   neutral stand-ins chosen here and they are flagged in REPORT.md as a gap in the brief, not filled
   silently. Everything the brief DID name — the two viewer names, the four friendly names, the four
   models, the Tizen versions, the four DUIDs, the Ready release, the removed viewer's account id, the
   four hero titles, the badge, the tagline and the two meta lines — is copied from it verbatim.
   ================================================================================================ */

window.PO = {

  /* ---------------------------------------------------------------------------------------------
     The strings. Every one is the shipped i18n/en.json value for its key, copied verbatim, so the
     pictures cannot drift from the product's own words. SKILL-house.md: the shipped i18n wins.
     --------------------------------------------------------------------------------------------- */
  t: {
    title: 'Samsung TV requests',
    refresh: 'Refresh',
    intro: 'Approve a TV, then add its DUID to the distributor certificate and publish a release. ' +
           'Ready appears automatically when the latest signed package covers it.',
    release: 'Latest release',
    checked: 'Checked',
    copy_all: 'Copy all approved DUIDs',
    copy: 'Copy',
    requester: 'Requester',
    model: 'Model',
    decided: 'Decided',
    note: 'Note',
    ready_release: 'Ready from release',
    note_optional: 'Optional note',
    approve: 'Approve',
    reject: 'Reject',
    state_requested: 'Requested',
    state_approved: 'Approved, waiting for release',
    state_ready: 'Ready',
    state_rejected: 'Rejected',
    state_withdrawn: 'Withdrawn',
    count_requested: '{n} requested',
    count_approved: '{n} approved',
    count_ready: '{n} ready',
    count_rejected: '{n} rejected',
    count_withdrawn: '{n} withdrawn',
    withdrawn_group: 'Withdrawn ({n})',

    /* The one new string either option needs. Option A only. Danish and Faroese drafts are in
       REPORT.md, flat, as SKILL-house.md asks. */
    removed_viewer: 'Removed viewer'
  },

  /* The release card above the list. Out of scope per the brief — drawn as shipped so the blocks
     below sit where they really sit on the page. */
  release: { tag: 'v1.78', checked: '12/11/2026, 9:40:12 AM' },

  /* The decider. One generic admin account name; see the header on tabled values. */
  decidedBy: 'admin',

  /* ---------------------------------------------------------------------------------------------
     THE THREE VIEWER BLOCKS, in the order samsungGroups() would put them: a block is ranked by its
     newest row, and rows inside a block are newest first. `name: null` is the nameless viewer —
     what the two options disagree about is exactly what heads that one block.

     `nameFrom` is not drawn. It records, for the report, WHERE option A's heading would have come
     from: 'device' is today's source (a paired device still carries the name), 'jellyfin' is
     option A's new fallback, and `null` is the only case A leaves nameless.
     --------------------------------------------------------------------------------------------- */
  viewers: [
    {
      name: 'Ada',
      nameFrom: 'device',
      accountId: null,              /* not drawn in either option: the heading is a name */
      tvs: [
        {
          name: 'Living room', state: 'REQUESTED',
          model: 'QE55Q80C', tizen: '7.0', duid: 'EXAMPLEDUID00001',
          created: '12/10/2026, 8:12:04 PM'
        },
        {
          name: 'Bedroom', state: 'READY',
          model: 'UE43CU7100', tizen: '7.0', duid: 'EXAMPLEDUID00002',
          created: '12/4/2026, 7:55:31 PM',
          decided: '12/5/2026, 9:30:08 AM',
          readyFrom: 'v1.78'
        }
      ]
    },
    {
      /* "a second named viewer with one TV (this one's name was found in Jellyfin, but it looks
         exactly like the first)" — the brief. That IS the point of the frame: in option A there is
         no visible difference between a name off a paired device and a name off the Jellyfin
         account, which is what makes the heading always a name. */
      name: 'Bruno',
      nameFrom: 'jellyfin',
      accountId: null,
      tvs: [
        {
          name: 'Den', state: 'APPROVED',
          model: 'QE65S90C', tizen: '7.0', duid: 'EXAMPLEDUID00003',
          created: '12/2/2026, 6:40:55 PM',
          decided: '12/3/2026, 10:05:17 AM'
        }
      ]
    },
    {
      /* The defect's own case. No paired device carries a name and the account is gone from
         Jellyfin, so the server has nothing but the raw id: 32 hex characters, one word, no break
         opportunity. Option A heads the block `Removed viewer`; option B heads it with the id. */
      name: null,
      nameFrom: null,
      accountId: '4f1c9a0e7b2d4c58a9e3f06b1d7c2a95',
      tvs: [
        {
          name: 'Kitchen', state: 'WITHDRAWN',
          model: 'UE50CU8000', tizen: '6.5', duid: 'EXAMPLEDUID00004',
          created: '11/26/2026, 5:20:46 PM'
        }
      ]
    }
  ],

  /* ---------------------------------------------------------------------------------------------
     THE FOUR HERO ITEMS, in the brief's order: one with a badge and a tagline, one switched off,
     one with a long title, one with a short one.

     `hue` stands in for RaviloConfig.kt's heroGradient(), which hashes the item id to a hue and
     builds `linear-gradient(145deg, hsl(h 48% 36%), hsl(h+45 52% 14%))`. The brief says the thumbs
     use the gradient fallback and no artwork, so the hue is tabled here rather than hashed off an
     invented item id.

     `short` is what the thumb's `.t` caption shows. renderHeroes() computes it as
     `title.take(12) + "…"` when the title is longer than 12 characters, so these are that
     function's output for these four titles, written out rather than recomputed.
     --------------------------------------------------------------------------------------------- */
  heroes: [
    {
      title: 'Example Film A', short: 'Example Film…', meta: 'Film · 2024',
      badge: 'New', tagline: 'A stand-in tagline for the round',
      enabled: true, hue: 212
    },
    {
      title: 'Example Film B', short: 'Example Film…', meta: 'Series · 2023',
      badge: null, tagline: null,
      enabled: false, hue: 318
    },
    {
      title: 'An Example Film With a Rather Long Title That Will Not Fit', short: 'An Example F…',
      meta: 'Film · 2024',
      badge: null, tagline: null,
      enabled: true, hue: 46
    },
    {
      title: 'Example C', short: 'Example C', meta: 'Series · 2023',
      badge: null, tagline: null,
      enabled: true, hue: 158
    }
  ]
};
