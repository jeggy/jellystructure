/* users-data.js — the one array every number in every picture of this round comes from.
 *
 * PROCESS.md: "Derive every number in every picture from one array." Nothing in users-kit.js
 * invents a count, a date or a string; it reads this file. So "do these pictures agree with each
 * other?" is checkable rather than something a reviewer has to trust.
 *
 * Every person, device, title, duration and count below is the brief's STAND-IN section, copied
 * exactly. Two kinds of value are NOT the brief's, and both are marked in place:
 *
 *   `createdSupplied: 1`  The brief names a `created` date for Living room TV only. FR-1 keeps
 *                         "created · last seen" on every device row, so the slot has to hold
 *                         something in four other rows. These four dates are mine. They carry no
 *                         meaning, nothing downstream reads them, and REPORT.md says so — they are
 *                         there to make the slot a real length instead of an em dash.
 *
 *   `cap: CAP_UNMEASURED` / `CAP_AUDIO`  Not invented: these are the exact strings the shipped
 *                         code renders when a device has no measurement (RaviloUsers.kt,
 *                         decodeCapabilityLine). A device the brief gives no ceiling for shows what
 *                         the real page would show it as.
 *
 * The library titles are the brief's inventions (The Harbour Lights, Northern Tides, Long Light
 * North) and nothing in the household's library appears here.
 */
(function (global) {
  'use strict';

  /* The shipped fallback lines, from RaviloUsers.kt — not this round's words. */
  var CAP_UNMEASURED = 'picture it can take · not measured yet';
  var CAP_AUDIO = 'audio only · MP3 · AAC · FLAC · Opus direct; WMA converted on the server · ' +
                  'counts as a session only while converting';

  /* The six avatar gradients, verbatim from RaviloUsers.kt's USR_GRADIENTS. A person's index into
     them is the hash of their user id there; here it is written down per person so the pictures are
     reproducible. */
  var GRADIENTS = [
    'linear-gradient(120deg,#7b6ef0,#3fb6f5)', 'linear-gradient(120deg,#e0792f,#f5b542)',
    'linear-gradient(120deg,#19d6c6,#2a8cf0)', 'linear-gradient(120deg,#2dd49a,#3fb6f5)',
    'linear-gradient(120deg,#e0567a,#7b6ef0)', 'linear-gradient(120deg,#e0639a,#b15cd0)'
  ];

  var UD = {
    CAP_UNMEASURED: CAP_UNMEASURED,
    CAP_AUDIO: CAP_AUDIO,
    GRADIENTS: GRADIENTS,

    /* ------------------------------------------------------------------ the shared Ravilo bar.
       NOT IN SCOPE — drawn exactly as shipped (BrandMark.kt raviloPageBar + RaviloUsers.kt's
       controls) in every option and every frame, so the round changes nothing above the intro. */
    bar: {
      title: 'Ravilo · Users &amp; devices',
      badge: 'from Jellyfin',
      summary: '5 users · 11 devices · 3 connected now',
      chip: 'latest Ravilo <b class="mono">1.77</b> <span class="muted">· 2 devices behind</span>'
    },

    /* ------------------------------------------------------------------------------ Playing now.
       Two live rows and a closed *Ended today* fold. The table, the fold and the remote stay as
       shipped; only the section header above them is this round's. `pct` is computed from the
       brief's own clocks, not asserted: 23:10/48:00 and 1:02:00/1:51:00. */
    playing: {
      count: '2 playing',
      control: "Household members can control each other's playing",
      hint: 'Click a row for the remote and its history. What you do here shows in the viewer’s apps ' +
            'straight away, marked <i>from the admin</i>; <b>End</b> stops it and keeps the resume point.',
      rows: [
        {
          person: 'Anna Jacobsen', what: 'The Harbour Lights', sub: 'S2 E4', kind: 'episode',
          place: 'Living room TV', icon: 'tv', state: 'Playing',
          pos: '23:10', dur: '48:00', posSec: 23 * 60 + 10, durSec: 48 * 60,
          running: '23 min · Anna Jacobsen'
        },
        {
          person: 'Jónas Hansen', what: 'Northern Tides', sub: null, kind: 'film',
          place: 'Galaxy S24', icon: 'phone', state: 'Playing',
          pos: '1:02:00', dur: '1:51:00', posSec: 62 * 60, durSec: 111 * 60,
          running: '1 h 4 min · Jónas Hansen'
        }
      ],
      endedToday: 3
    },

    /* ------------------------------------------------------------------------------- the people.
       `conn` on a device is the server's `connected`. `hidden: 1` means the row sits behind
       *+ N devices* (FR-5: three shown). Warnings are their own fields, because FR-2 forbids any of
       them being folded away, and a direction that holds them in a `lines` array would be one
       refactor away from folding one. */
    people: [
      {
        name: 'Anna Jacobsen', initials: 'AJ', grad: 0,
        badges: [{ t: 'admin', k: 'info' }],
        access: 'All libraries · Music: yes', accessWarn: null,
        devices: [
          {
            name: 'Living room TV', platform: 'tv', conn: 1,
            created: '12 Mar', lastSeen: 'just now',
            playing: 'The Harbour Lights · S2 E4',
            cap: 'picture it can take · advertised up to 120 Mbps HEVC · advertised up to 80 Mbps H.264 · ' +
                 'measured 2 days ago · holds 42 Mbps',
            version: 'Ravilo <b>1.77</b> · TV · since 3 Dec',
            versionCount: 4,
            history: [
              { v: '1.77', when: '3 Dec → now', note: 'current', now: 1 },
              { v: '1.76', when: '26 Nov → 3 Dec', span: '7 days', note: '' },
              { v: '1.75', when: '20 Nov → 26 Nov', span: '6 days', note: '' },
              { v: '1.74', when: '', note: 'already on it when history began' }
            ]
          },
          {
            name: 'MacBook Air', platform: 'mac', conn: 0,
            created: '4 Feb', createdSupplied: 1, lastSeen: '3 hours ago',
            cap: CAP_UNMEASURED, version: 'Ravilo <b>1.77</b> · Mac', versionCount: 1
          },
          {
            name: 'Pixel 8', platform: 'phone', conn: 0,
            created: '19 Apr', createdSupplied: 1, lastSeen: 'yesterday',
            cap: CAP_UNMEASURED, version: 'Ravilo <b>1.77</b> · Phone', versionCount: 1
          },
          {
            name: 'Kitchen speaker', platform: 'cast-audio', conn: 0, hidden: 1,
            created: '2 Jun', createdSupplied: 1, lastSeen: '4 days ago',
            cap: CAP_AUDIO, version: 'Ravilo <b>1.77</b> · Chromecast · <span class="badge">audio only</span>',
            versionCount: 1
          },
          {
            name: 'Chrome on Windows', platform: 'web', conn: 0, hidden: 1,
            created: '8 Aug', createdSupplied: 1, lastSeen: '2 weeks ago',
            cap: CAP_UNMEASURED, version: 'Ravilo <b>1.77</b> · Web', versionCount: 1
          }
        ],
        sessions: [
          { current: 1, created: 'today', used: 'just now' },
          { current: 0, created: '28 Nov', used: '2 days ago' }
        ],
        /* Opened only in state 3, and only on Anna. *Recommended for …* stays closed everywhere. */
        watched: [
          { title: 'Northern Tides', ep: null, when: '2 Dec', done: 1, mark: '✓ finished' },
          { title: 'The Harbour Lights', ep: 'S2 E3', when: '1 Dec', done: 1, mark: '✓ finished' },
          { title: 'Long Light North', ep: null, when: '29 Nov', done: 0, mark: '▶ stopped at 41%' }
        ]
      },

      {
        name: 'Jónas Hansen', initials: 'JH', grad: 2,
        badges: [],
        access: 'All libraries · Music: yes', accessWarn: null,
        devices: [
          {
            name: 'Bedroom TV', platform: 'tizen', conn: 1,
            created: '21 Jan', createdSupplied: 1, lastSeen: 'just now',
            cap: CAP_UNMEASURED, version: 'Ravilo <b>1.77</b> · Tizen', versionCount: 1,
            unstable: '38 reconnects in the last hour'
          },
          {
            name: 'Galaxy S24', platform: 'phone', conn: 1,
            created: '3 May', createdSupplied: 1, lastSeen: 'just now',
            playing: 'Northern Tides',
            cap: CAP_UNMEASURED, version: 'Ravilo <b>1.77</b> · Phone', versionCount: 1,
            quality: '2 rebuffers (6s) · wifi 38 Mbps'
          }
        ],
        sessions: [], watched: []
      },

      {
        name: 'Marit Dahl', initials: 'MD', grad: 4,
        /* The `kids` badge is open decision 3 — every direction draws it, and the recommended one is
           drawn both ways (`kidsBadge` is switched by the frame, never by this file). */
        badges: [{ t: 'restricted', k: 'warn' }, { t: 'kids', k: 'plain', decision: 3 }],
        access: '3 of 5 libraries · blocked tags horror · max rating 12 · Music: tagged only',
        accessWarn: null,
        devices: [
          {
            name: 'Study TV', platform: 'tv', conn: 0,
            created: '17 Feb', createdSupplied: 1, lastSeen: '5 days ago',
            cap: CAP_UNMEASURED, version: 'Ravilo <b>1.74</b> · TV · since 22 Nov', versionCount: 1,
            behind: 'Ravilo 1.74 — 3 releases behind since 22 Nov.',
            behindHint: 'If this device installs from Google Play, check that its account is a tester ' +
                        'on the track releases go to.'
          }
        ],
        sessions: [], watched: []
      },

      {
        name: 'Óli Petersen', initials: 'ÓP', grad: 1,
        badges: [],
        access: 'All libraries', accessWarn: 'a device is still on an older policy',
        devices: [
          {
            name: 'Pixel 7', platform: 'phone', conn: 0,
            created: '30 Sep', createdSupplied: 1, lastSeen: '3 weeks ago',
            cap: CAP_UNMEASURED, version: 'version · not reported yet', versionUnknown: 1,
            versionCount: 0
          }
        ],
        sessions: [], watched: []
      },

      {
        name: 'Sara Poulsen', initials: 'SP', grad: 3,
        badges: [],
        /* FR-2: an access line that says *policy unknown* reads without opening anything. */
        access: null, accessWarn: 'policy unknown · Jellyfin did not answer',
        devices: [], sessions: [], watched: []
      }
    ],

    removed: [
      'Test Account was removed 2 days ago: no longer in Jellyfin (1 device).'
    ],

    /* The one sentence the intro paragraph becomes, and the rest behind *How this page works ▾*.
       Both halves are the shipped paragraph's own words (RaviloUsers.kt's .page-sub) cut in two —
       no new copy, so FR-1 loses nothing and the i18n string set does not grow. */
    intro: {
      lead: 'Every Jellyfin user with their <b>Ravilo devices</b> and <b>admin web sessions</b> — created, ' +
            'last used, and whether it’s connected now.',
      rest: '<b>Revoke</b> signs one device/browser out; <b>Sign out everywhere</b> clears all of a ' +
            'user’s devices <i>and</i> web sessions. The <b>access</b> line mirrors each user’s ' +
            'Jellyfin policy — Ravilo serves only what it permits. <b>Now watching</b> / <b>recently ' +
            'watched</b> come from Jellyfin. A device’s <b>version history</b> is dated when this ' +
            'server first saw the version in a request — a TV that stays off updates on its first ' +
            'request after it wakes. Read-only against Jellyfin — edit accounts &amp; policies there.'
    },

    /* The eight platforms FR-4 names, each as the word the shipped code prints. The glyph for each
       is drawn in users-kit.js. `audioOnly` carries the shipped `audio only` badge beside the word. */
    platforms: {
      'tv':         { word: 'TV' },
      'tizen':      { word: 'Tizen' },
      'phone':      { word: 'Phone' },
      'web':        { word: 'Web' },
      'cast':       { word: 'Chromecast' },
      'cast-audio': { word: 'Chromecast', audioOnly: 1 },
      'mac':        { word: 'Mac' },
      'linux':      { word: 'Linux' }
    }
  };

  /* Derived, never written twice: the counts under a person's name are computed from `devices`, so
     a picture cannot disagree with the array it was drawn from. */
  UD.people.forEach(function (p) {
    p.nDevices = p.devices.length;
    p.nConnected = p.devices.filter(function (d) { return d.conn; }).length;
    p.nHidden = p.devices.filter(function (d) { return d.hidden; }).length;
    p.hiddenConnected = p.devices.filter(function (d) { return d.hidden && d.conn; }).length;
    p.watchingNow = p.devices.filter(function (d) { return d.playing; })
                             .map(function (d) { return d.playing; });
  });

  global.UD = UD;
})(this);
