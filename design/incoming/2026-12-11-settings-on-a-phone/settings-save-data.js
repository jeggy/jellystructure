/* =============================================================================================
   settings-save-data.js — every number, string and row every frame in this round is drawn from.

   ONE ARRAY PER FACT (PROCESS.md: "derive every number in every picture from one array"). Nothing
   in the kit or in frames.html carries a literal that a reviewer would have to go and check: the
   tab list, the stand-in hosts, the bar's words, the nine Processing features and the sidebar are
   each here exactly once, so "do these fifty-six pictures agree with each other?" is something a
   reviewer can check rather than trust.

   THE STAND-INS ARE THE BRIEF'S, VERBATIM. Not one host, person, count or refusal below was
   invented here; `STAND` is a transcription of the brief's stand-in section. Where the brief did
   NOT name something a shipped element shows — the scan dock's current file line is the one case —
   the element is drawn EMPTY and REPORT.md says so, because a string nobody has written is the one
   thing in a mockup that gets read back later as a decision.
   ============================================================================================= */
(function (global) {
  'use strict';

  /* ---------------------------------------------------------------------------------- the tabs
     The eight tabs of `#/settings?tab=…`, in the shipped order, with the shipped labels — read
     from Settings.kt's eight `settingsNavItemHtml` calls. `badge` is the red `nav-badge` count;
     the brief puts 2 on Connections (two failing connections) and nothing anywhere else. */
  var TABS = [
    { id: 'connections',   label: 'Connections',    badge: 2 },
    { id: 'libraries',     label: 'Libraries',      badge: 0 },
    { id: 'processing',    label: 'Processing',      badge: 0 },
    { id: 'metadata',      label: 'Metadata',       badge: 0 },
    { id: 'downloads',     label: 'Download tools', badge: 0 },
    { id: 'notifications', label: 'Notifications',  badge: 0 },
    { id: 'ai',            label: 'AI',             badge: 0 },
    { id: 'advanced',      label: 'Advanced',       badge: 0 }
  ];

  /* ------------------------------------------------------------------------- the brief's stand-ins */
  var STAND = {
    jellyfinUrl:      'https://media.example.net',
    jellyfinInternal: 'http://10.0.0.20:8096',
    raviloWeb:        'https://watch.example.net',
    raviloWebEdited:  'watch.example.net/app',
    publicAddress:    'https://media.example.net',
    bazarrUrl:        'http://10.0.0.20:6767',
    bazarrEdited:     'http://10.0.0.21:6767',
    unchanged:        '(unchanged)',
    apiKeyName:       'Home Assistant',
    apiKeyActsAs:     'Anna Jacobsen',
    apiKeyLastUsed:   '2 hours ago',
    testFails:        2,
    dockDone:         412,
    dockTotal:        '1,280',
    /* The brief names no stand-in for `#dock-file`, the dock's current-file line, so it is drawn
       empty rather than filled with an invented path. REPORT.md asks Bárður for one. */
    dockFile:         ''
  };

  /* ------------------------------------------------------------------------------- the page's own
     The three shipped strings the page bar and the message line carry, verbatim from Settings.kt.
     `testLabelFail` is the real label: `applyConnFails` REWRITES the button's text to
     "Test connections — issues found" whenever any connection is failing, and that is the state
     every frame in this round but `processing` is in. It is 31 characters in a .btn.sm on a 412 px
     page bar, and what it costs is one of this round's findings. */
  var PAGE = {
    h1:            'Settings',
    sub:           'Configuration is persisted to <code>config.toml</code> on the server.',
    testLabel:     'Test connections',
    testLabelFail: 'Test connections &mdash; issues found',
    save:          'Save'
  };

  /* ------------------------------------------------------------------------------- the save bar
     The one new component in the round. Every string here is new and gets a Danish and a Faroese
     draft in I18N below. `Save` is NOT new — it is the shipped `action.save`, and the bar reuses
     it rather than inventing a second name for the same act (SKILL-house: a control keeps its
     name through the flow). */
  var BAR = {
    oneTab:   'Unsaved changes on',            /* + the tab name, as a link to that tab */
    /* When the only unsaved tab is the one the admin is standing on, naming it spends a
       word on telling them where they are. See the kit's `bar()`. */
    hereOnly: 'Unsaved changes',
    manyJoin: ' and ',
    discard:  'Discard',
    save:     'Save',
    saved:    'Saved.',
    /* The server's own words, which is why the field name is in front of them: the shipped
       refusal string for a bad `ravilo_web_url` is exactly "That does not look like a web
       address" (Settings.kt, the save handler's `result.field == "ravilo_web_url"` branch). */
    refusal:  'Ravilo Web address: That does not look like a web address'
  };

  /* -------------------------------------------------------------------------- the leave guard */
  var LEAVE = {
    title:  'Leave Settings without saving?',
    bodyOne:  'has a change that has not been sent to the server. Leaving loses it.',
    bodyMany: 'have changes that have not been sent to the server. Leaving loses them.',
    stay:   'Keep editing',
    go:     'Leave without saving',
    /* Which tabs the two leave frames name. State 6 carries both of the round's edits forward —
       the Ravilo Web address on Connections and the Bazarr URL on Download tools — so the picture
       shows the PLURAL string, which is the one that can break. */
    tabs:   ['Connections', 'Download tools']
  };

  /* --------------------------------------------------------------- Settings ▸ Processing, as shipped
     The nine features, in order, with the shipped names — read from ProcessingFeatures.ALL in
     src/linuxX64Main/.../config/Processing.kt. `find` is the locked one ("Always on"). State 8
     switches Subtitles OFF and leaves it unsaved. */
  var FEATURES = [
    { name: 'Find new &amp; changed',            on: true,  locked: true,
      why: 'Always on: this is how a new or changed title is found.',
      when: '<b>Every hour</b><br>ran 14 minutes ago &middot; in 46 minutes', chip: ['ok', 'On'] },
    { name: 'Metadata &amp; artwork',            on: true,  when: '<b>Daily</b><br>ran 6 hours ago &middot; in 18 hours', chip: ['ok', 'On'] },
    { name: 'Intro &amp; credits',               on: true,  when: '<b>Daily</b><br>ran 6 hours ago &middot; Nothing waiting', chip: ['ok', 'On'] },
    { name: 'File health',                       on: true,  when: '<b>Weekly</b><br>ran 2 days ago &middot; Nothing waiting', chip: ['ok', 'On'] },
    /* the one the admin has just switched off, and not yet saved */
    { name: 'Subtitles',                         on: false, dirty: true,
      when: '<b>Weekly</b><br>ran 2 days ago &middot; Nothing waiting', chip: ['ok', 'On'] },
    { name: 'Recommendations &amp; suggestions', on: true,  when: '<b>Daily</b><br>ran 11 hours ago &middot; in 13 hours', chip: ['ok', 'On'] },
    { name: 'Music',                             on: true,  when: '<b>Weekly</b><br>ran 4 days ago &middot; in 3 days', chip: ['ok', 'On'] },
    { name: 'Audiobooks',                        on: false,
      why: 'No audiobook library is mapped.', inert: true,
      when: '<b>Off</b><br>No audiobook library is mapped.', chip: ['flat', 'Not mapped'] },
    { name: 'Make files play directly',          on: true,
      why: 'Each repair has its own switch inside.',
      when: '<b>Daily</b><br>ran 7 hours ago &middot; Nothing waiting', chip: ['ok', 'On'] }
  ];

  var PROCESSING = {
    sub: 'Everything switched on here runs by itself. A new or changed title gets every feature at ' +
         'once; everything else is re-checked when its own interval says it is due. ' +
         '<a href="#/activity">See what is running now &rarr;</a>',
    holdName: 'Wait while someone is watching',
    holdWhy:  'Scans wait while a TV is playing. A title you refresh yourself never waits.',
    /* The note the bar replaces on a phone (the brief's lean, and this round's recommendation). */
    dirtyNote: 'Changes on this tab apply when you press Save.',
    tail: 'Nine features, and that is the whole list. There is no order to arrange: what runs when ' +
          'a title changes, and what order it runs in, is fixed.'
  };

  /* ---------------------------------------------------------------- the shipped admin sidebar
     BASE_NAV from Shell.kt, child for child. `Suggestions` and `AI` are `hidden = true` and are
     therefore not drawn; `Settings` is the active row. No library title appears anywhere in it. */
  var NAV = [
    { label: 'Dashboard' },
    { label: 'Library' },
    { label: 'Activity' },
    { group: 'Setup' },
    { label: 'Metadata' },
    { label: 'Settings', active: true },
    { group: 'Ravilo' },
    { label: 'Layout' },
    { label: 'Live TV' },
    { label: 'Requests' },
    { label: 'Users &amp; devices', tapped: true },
    { label: 'Samsung TV requests' },
    { label: 'Preferences' }
  ];

  /* ------------------------------------------------------------------------- the dock, as shipped
     Shell.kt's `injectDock`, child for child: the dot, the title, the count, the collapse caret,
     the bar, the (empty) file line, the scanned chip and the console link. */
  var DOCK = {
    title: 'Scanning',
    count: STAND.dockDone + ' / ' + STAND.dockTotal,
    pct:   Math.round(STAND.dockDone / 1280 * 100),
    scanned: STAND.dockDone,
    link: 'open console &#8599;'
  };

  /* ----------------------------------------------------------------------------- new strings, flat
     Every string this round introduces, with a Danish and a Faroese draft (SKILL-house: "Words").
     The admin ships in English only today, so these are drafts for the day it does not, and the
     shipped i18n/*.json wins wherever a string already exists — which is why `Save` carries the
     shipped `action.save` values rather than a new translation. */
  var I18N = [
    { en: 'Unsaved changes',                 da: 'Ikke-gemte ændringer',            fo: 'Ikki goymdar broytingar' },
    { en: 'Unsaved changes on {tab}',       da: 'Ikke-gemte ændringer på {tab}',  fo: 'Ikki goymdar broytingar á {tab}' },
    { en: 'Unsaved changes on {a} and {b}', da: 'Ikke-gemte ændringer på {a} og {b}', fo: 'Ikki goymdar broytingar á {a} og {b}' },
    { en: 'Discard',                        da: 'Forkast',                         fo: 'Vraka' },
    { en: 'Save',                           da: 'Gem',                             fo: 'Goym',
      note: 'shipped: i18n action.save — not a new string' },
    { en: 'Saved.',                          da: 'Gemt.',                           fo: 'Goymt.' },
    { en: 'Leave Settings without saving?',  da: 'Forlad Indstillinger uden at gemme?', fo: 'Fara úr Innstillingum uttan at goyma?' },
    { en: 'Keep editing',                    da: 'Bliv og ret videre',              fo: 'Vera og rætta víðari' },
    { en: 'Leave without saving',            da: 'Forlad uden at gemme',            fo: 'Fara uttan at goyma' }
  ];

  global.SSD = {
    TABS: TABS, STAND: STAND, PAGE: PAGE, BAR: BAR, LEAVE: LEAVE,
    FEATURES: FEATURES, PROCESSING: PROCESSING, NAV: NAV, DOCK: DOCK, I18N: I18N,

    /** The tab object for an id, so no frame ever repeats a label. */
    tab: function (id) {
      for (var i = 0; i < TABS.length; i += 1) { if (TABS[i].id === id) return TABS[i]; }
      return null;
    }
  };
}(window));
