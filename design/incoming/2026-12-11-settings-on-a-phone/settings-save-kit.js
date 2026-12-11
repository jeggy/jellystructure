/* =============================================================================================
   settings-save-kit.js — the builders every frame in this round is drawn from.

   THE ONE IDEA WORTH READING BEFORE THE CSS

   All three options emit THE SAME PAGE, and so does the desktop frame. `page()` below always
   writes, in the shipped order:

       .set-head  ▸ .pagebar (h1 · spacer · Test connections · Save)
       .page-sub
       #settings-msg
       .set-tabwrap   ▸ the horizontally scrolling tab strip      (option A)
       .set-pickwrap  ▸ a native <select> tab picker              (options B and C)
       .row       ▸ nav (the shipped 160 px rail) + .col.fill (the cards)
       .set-bar   ▸ the save bar                                  (option A)
       .set-fab   ▸ the floating Save                             (option C)

   — and WHICH of those is drawn is a media query at 640 px plus one option class on the frame,
   never a second markup path. Above 640 px `.set-head` is a bare wrapper that generates no box of
   its own, every picker and the bar and the fab are `display: none`, and the shipped rail is back:
   so the 1280 frame renders from the phone markup through the shipped rules and IS the current
   page rather than a redrawing of it. That is how "desktop is unchanged" is PROVED in this round
   rather than asserted — and `settings-desktop-identical.png` checks it child by child.

   THE FRAME IS A REAL SCROLLING WINDOW. `.rnd-screen` is `overflow-y: auto` at the device's exact
   screen size, so `position: sticky` resolves against it exactly as it resolves against the real
   viewport: the 54 px top bar pins to the top, option B's header pins under it, and the save bar
   pins to the bottom. A `scrolled` frame is a real `scrollTop`, not a negative margin, which is
   the only way a picture of a sticky layout can be trusted.
   ============================================================================================= */
(function (global) {
  'use strict';

  var D = global.SSD;

  /* ---------------------------------------------------------------------------------------------
     The jellyfish mark. Its gradient id is minted from a counter: one document holds a dozen
     frames, and Chromium will not resolve a paint server defined inside a `display: none`
     subtree — every later reference to that id then paints nothing, in a VISIBLE frame
     (PROCESS.md, trap 1). This bit me in no round because of the counter, and it is why.
     --------------------------------------------------------------------------------------------- */
  var JELLY =
    '<svg viewBox="12 20 76 76" aria-hidden="true" style="width:1.12em;height:1.12em;flex:none">' +
    '<defs><linearGradient id="ssJelly" x1="0" y1="0" x2="1" y2="1">' +
    '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
    '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#ssJelly)"/>' +
    '<g stroke="url(#ssJelly)" stroke-width="4.5" stroke-linecap="round" fill="none">' +
    '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
    '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>' +
    '</g></svg>';
  var gradN = 0;
  function jelly() { gradN += 1; return JELLY.replace(/ssJelly/g, 'ssJelly' + gradN); }

  var BURGER =
    '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" ' +
    'stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg>';

  /* =============================================================================================
     1 · THE SHELL
     ============================================================================================= */

  function topbar() {
    return '<div class="app-topbar"><span class="burger">' + BURGER + '</span>' +
           '<span class="tb-logo">' + jelly() + ' Jellystructure</span></div>';
  }

  /**
   * The shipped sidebar. At 1280 it is the 248 px column, so the content column has its true
   * width; at a phone width the same markup is the drawer, and `open` slides it in.
   */
  function sidebar(open) {
    var out = '<aside class="app-side' + (open ? ' rnd-open' : '') + '">' +
      '<div class="logo">' + jelly() + ' Jellystructure</div>';
    var group = null, items = '';
    function flush() {
      if (group === null) return;
      out += '<div class="nav-group" data-group="' + group + '">' +
        '<button type="button" class="group-label group-toggle">' + group + '</button>' +
        '<div class="nav-group-items">' + items + '</div></div>';
      group = null; items = '';
    }
    D.NAV.forEach(function (n) {
      if (n.group) { flush(); group = n.group; return; }
      /* The tap highlight belongs to the OPEN DRAWER and nowhere else. It leaked into the 1280
         frame on the first render — `Users & devices` sitting there hovered in a picture whose
         whole job is to be the page exactly as it is today. */
      var a = '<a class="nav' + (n.active ? ' active' : '') + (open && n.tapped ? ' rnd-tapped' : '') + '">' +
              '<span class="l">' + n.label + '</span></a>';
      if (group === null) out += a; else items += a;
    });
    flush();
    return out + '<div class="grow"></div><div class="rnd-sidefade"></div></aside>';
  }

  /* =============================================================================================
     2 · THE PAGE HEAD — the shipped page bar, and the two pickers
     ============================================================================================= */

  /**
   * The shipped `#set-pagebar`, child for child, including the danger state `applyConnFails`
   * puts it in: the label becomes "Test connections — issues found", a red count pill appears,
   * and the button's border and ink go to `var(--bad)` via inline style, exactly as shipped.
   */
  function pagebar(fails) {
    var danger = fails > 0;
    var dangerStyle = danger ? ' style="border-color:var(--bad);color:var(--bad)"' : '';
    return '<div class="pagebar" id="set-pagebar">' +
      '<h1>' + D.PAGE.h1 + '</h1>' +
      '<span class="spacer"></span>' +
      '<button id="test-connections" class="btn sm ghost"' + dangerStyle + '>' +
        '<span id="test-conn-label">' + (danger ? D.PAGE.testLabelFail : D.PAGE.testLabel) + '</span>' +
        (danger
          ? '<span id="test-conn-count" style="margin-left:6px;background:var(--bad);color:#fff;' +
            'border-radius:99px;padding:0 7px;font-size:.72rem;font-weight:600">' + fails + '</span>'
          : '') +
      '</button>' +
      '<button id="save-settings" class="btn primary">' + D.PAGE.save + '</button>' +
      '</div>';
  }

  /**
   * Option A's picker: one row, horizontally scrolling, every tab present and every tab's red
   * count present. `nav-badge` is the SHIPPED badge class and the shipped inline style, moved
   * from `settingsNavItemHtml` unchanged — the count in the strip is the same node, not a
   * lookalike.
   */
  function tabStrip(active) {
    return '<div class="set-tabwrap"><div class="set-tabs">' +
      D.TABS.map(function (t) {
        return '<button class="set-tab' + (t.id === active ? ' on' : '') + '" data-tab="' + t.id + '">' +
          '<span>' + t.label + '</span>' +
          (t.badge > 0
            ? '<span class="nav-badge" style="background:var(--bad);color:#fff;border-radius:99px;' +
              'padding:0 6px;font-size:.7rem;font-weight:600;flex-shrink:0">' + t.badge + '</span>'
            : '') +
          '</button>';
      }).join('') +
      '</div></div>';
  }

  /**
   * Options B and C's picker: a REAL native `<select>`, not a div dressed as one. The whole
   * question about a select here is what it can and cannot show when closed, and a div would
   * answer a question nobody asked. The count rides in the OPTION TEXT, which is the only place
   * a closed native select can carry it — and only for the selected tab. That is a real limit of
   * B and C and REPORT.md measures it rather than hiding it.
   */
  function tabSelect(active) {
    return '<div class="set-pickwrap"><select class="input set-pick">' +
      D.TABS.map(function (t) {
        return '<option' + (t.id === active ? ' selected' : '') + '>' +
          t.label + (t.badge > 0 ? '  ' + t.badge : '') + '</option>';
      }).join('') +
      '</select></div>';
  }

  /* =============================================================================================
     3 · THE SAVE BAR, THE FLOATING SAVE AND THE LEAVE GUARD
     ============================================================================================= */

  /**
   * The bar. `kind` is 'dirty' | 'saved' | 'refused'.
   *
   * It is the LAST CHILD OF THE SCROLLER and `position: sticky; bottom: 0`, which is the
   * `.ar-bulk` pattern the brief points at (metadata.css) rather than a `position: fixed`
   * overlay — and the choice is not only about rendering. A sticky bar at the end of the page
   * reserves its own room at the bottom of the document, so the last card is never covered by
   * it; a fixed bar needs a matching `padding-bottom` that somebody has to remember to keep in
   * step with the bar's height. REPORT.md recommends sticky for the build for that reason.
   */
  /**
   * The bar. `kind` is 'dirty' | 'saved' | 'refused'; `here` is the tab the admin is looking at.
   *
   * WHEN THE ONLY UNSAVED TAB IS THE ONE YOU ARE ON, THE BAR DOES NOT NAME IT. The brief's string
   * is the other-tab case — *Unsaved changes on Download tools* — and the frames showed why that
   * matters: on the Processing frame the same string reads *Unsaved changes on Processing* while
   * the admin is standing on Processing, which spends a tab name on telling them where they
   * already are. Naming a tab is then meaningful: a name in this bar means the change is SOMEWHERE
   * ELSE, and it is a link that goes there.
   */
  function bar(kind, tabs, here) {
    var msg, acts;
    if (kind === 'saved') {
      msg = '<span class="badge ok">' + D.BAR.saved + '</span>';
      acts = '';
    } else if (kind === 'refused') {
      msg = '<span class="badge bad">' + D.BAR.refusal + '</span>';
      acts = '<button class="btn set-barbtn">' + D.BAR.discard + '</button>' +
             '<button class="btn primary set-barbtn set-barsave">' + D.BAR.save + '</button>';
    } else {
      var list = tabs || [];
      var hereName = here ? (D.tab(here) || {}).label : null;
      var text;
      if (list.length === 1 && list[0] === hereName) {
        text = D.BAR.hereOnly;
      } else {
        text = D.BAR.oneTab + ' ' + list.map(function (n) {
          return '<a class="set-barlink">' + n + '</a>';
        }).join(D.BAR.manyJoin);
      }
      msg = '<span class="set-bardot"></span><span class="set-bartext">' + text + '</span>';
      acts = '<button class="btn set-barbtn">' + D.BAR.discard + '</button>' +
             '<button class="btn primary set-barbtn set-barsave">' + D.BAR.save + '</button>';
    }
    return '<div class="set-bar set-bar-' + kind + '">' +
      '<div class="set-barmsg">' + msg + '</div>' +
      (acts ? '<div class="set-baracts">' + acts + '</div>' : '') +
      '</div>';
  }

  /**
   * Option C's floating Save. 56 px round, the shipped `.btn.primary` fill.
   *
   * UNCONDITIONAL, like option B's header and unlike option A's bar. That is what makes C a
   * distinct answer rather than a worse A: it holds R2 at every scroll position on every tab with
   * nothing conditional about it, and it costs no layout at all to do it.
   *
   * `dirty` adds a `--warn` dot. Without it C says nothing whatsoever about there being unsaved
   * work — the first render of the dock frame was a bare floppy-disk glyph with no label, no dot
   * and no difference between a page with eight tabs of edits on it and a page with none — and a
   * direction drawn at its weakest is not a direction the owner can fairly choose against.
   */
  function fab(dirty) {
    return '<button class="btn primary set-fab' + (dirty ? ' set-fabdirty' : '') +
      '" title="' + D.BAR.save + '">' +
      '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" ' +
      'stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round">' +
      '<path d="M5 4h11l3 3v13H5z"/><path d="M8 4v6h7V4"/><path d="M8 20v-6h8v6"/></svg>' +
      '<span class="set-fablbl">' + D.BAR.save + '</span></button>';
  }

  /**
   * The leave guard. The shipped modal is `.pair-back` + a `.card`, so this is that and not a
   * new surface. Two buttons, and the safe one is the primary: a dialog whose default action
   * loses work is a dialog that loses work.
   */
  function leaveDialog() {
    var t = D.LEAVE.tabs;
    var names = t.map(function (n) { return '<b>' + n + '</b>'; }).join(D.BAR.manyJoin);
    var body = names + ' ' + (t.length > 1 ? D.LEAVE.bodyMany : D.LEAVE.bodyOne);
    return '<div class="pair-back open set-leave"><div class="card pair-modal set-leavecard">' +
      '<h3 style="font-size:1.08rem;margin:0 0 8px">' + D.LEAVE.title + '</h3>' +
      '<p class="set-leavebody">' + body + '</p>' +
      '<div class="set-leaveacts">' +
        '<button class="btn set-leavego">' + D.LEAVE.go + '</button>' +
        '<button class="btn primary set-leavestay">' + D.LEAVE.stay + '</button>' +
      '</div></div></div>';
  }

  /* =============================================================================================
     4 · THE SCAN DOCK, as shipped
     ============================================================================================= */

  /**
   * Shell.kt's `injectDock`, child for child. Drawn inside `#dock-stack` because that is where
   * it lives (app.css: the stack is the fixed column and the dock inside it is `position:
   * static`), and `#dock-file` is left EMPTY — the brief names no stand-in path for it, and a
   * filename is exactly the kind of string this repository must not invent.
   */
  function dock() {
    var K = D.DOCK;
    return '<div class="rnd-dockstack" id="dock-stack"><div class="dock" id="ambient-dock">' +
      '<div class="dock-head">' +
        '<span class="dot ok"></span><b>' + K.title + '</b><span class="spacer"></span>' +
        '<span class="tiny mono">' + K.count + '</span>' +
        '<span class="kbd" style="padding:0 4px">&#8964;</span>' +
      '</div>' +
      '<div class="dock-body">' +
        '<div class="bar"><i style="width:' + K.pct + '%"></i></div>' +
        '<div class="mono tiny" style="margin-top:9px;overflow:hidden;text-overflow:ellipsis;' +
        'white-space:nowrap">' + D.STAND.dockFile + '</div>' +
        '<div class="row center" style="gap:7px;margin-top:11px">' +
          '<span class="chip" style="font-size:.68rem"><span class="dot ok"></span> ' + K.scanned + '</span>' +
          '<span class="spacer"></span><a href="#" class="tiny">' + K.link + '</a>' +
        '</div>' +
      '</div></div></div>';
  }

  /* =============================================================================================
     5 · THE CARDS — the shipped Settings sections, verbatim
     =============================================================================================

     Every card below is Settings.kt's own markup with the stand-in values filled in. Nothing is
     restyled and no card is invented: an `edited` value gets the shipped `.input` with the new
     text in it, and a refused field gets the shipped red hint, which is literally
     `<span style="color:var(--bad)">…</span>` inside the same `.hint` node (Settings.kt's save
     handler). The round touches the page's CHROME, so the cards have to be the shipped ones or
     the pictures prove nothing about what the chrome costs.
     --------------------------------------------------------------------------------------------- */

  function field(label, value, hintHtml, opts) {
    opts = opts || {};
    var cls = 'input' + (opts.mono ? ' mono' : '') + (opts.edited ? ' set-edited' : '');
    /* The wrapper carries the hook too, so a frame can be scrolled to the FIELD (label, control
       and hint together) rather than to the control, which would put the label under the bar. */
    return '<div class="field' + (opts.edited ? ' set-editedfield' : '') + '">' +
      '<label>' + label + (opts.badge ? ' <span class="badge ' + opts.badge[0] + '" style="margin-left:8px">' + opts.badge[1] + '</span>' : '') + '</label>' +
      '<input class="' + cls + '" type="text" value="' + value + '">' +
      (hintHtml ? '<span class="hint">' + hintHtml + '</span>' : '') +
      '</div>';
  }

  function connectionsCards(o) {
    var S = D.STAND;
    var webHint = o.refused
      ? '<span style="color:var(--bad)">' + 'That does not look like a web address' + '</span>'
      : 'Optional. Where Ravilo Web is served. A TV&rsquo;s sign-in code links here. Scheme and host, no query.';
    var webValue = (o.webEdited || o.refused) ? S.raviloWebEdited : S.raviloWeb;

    return '' +
      /* ---- Connections ---- */
      '<div class="card set-section tab-show" id="sect-connections">' +
        '<h3 style="font-size:1rem;margin:0 0 14px">Connections</h3>' +
        field('Jellyfin URL', S.jellyfinUrl, '') +
        field('Jellyfin machine token', S.unchanged, 'Background jobs &mdash; not your login token', { badge: ['ok', 'set'] }) +
        field('TMDB API key (v3)', S.unchanged, '', { badge: ['ok', 'set'] }) +
        field('Password page for accounts managed outside Jellyfin', '',
          'Optional. Where an account whose password Jellyfin does not keep changes it. Ravilo on a phone, in a browser or on a computer opens it in the browser.', { mono: true }) +
        field('Ravilo Web address', webValue, webHint, { mono: true, edited: o.webEdited || o.refused }) +
        field('Jellyfin internal address', S.jellyfinInternal,
          'Optional. The address jellystructure reaches Jellyfin at without going through a proxy. Blank uses the Jellyfin URL above.', { mono: true }) +
        '<div class="field" style="margin-bottom:0">' +
          '<div style="display:flex;align-items:center;justify-content:space-between">' +
            '<div><label style="margin:0">Sign in with single sign-on only</label>' +
            '<span class="hint" style="display:block;margin-top:2px">Ravilo and this admin show only the single sign-on button and never ask for a password. Devices already signed in stay signed in.</span></div>' +
            '<span class="toggle on" style="flex-shrink:0;margin-left:12px"></span>' +
          '</div>' +
        '</div>' +
      '</div>' +

      /* ---- API keys ---- */
      '<div class="card set-section tab-show" id="sect-apikeys">' +
        '<h3 style="font-size:1rem;margin:0 0 14px">API keys</h3>' +
        '<p class="hint" style="margin:0 0 12px">For external tools (Home Assistant etc.) to control Ravilo devices via <span class="mono">/api/remote/**</span> &mdash; a key acts as one Jellyfin user and can list/play/command that user&rsquo;s paired TVs.</p>' +
        '<details style="margin-bottom:12px;font-size:.82rem;color:var(--ink-soft)">' +
          '<summary style="cursor:pointer;color:var(--ink-soft)">What can an API key do? (full reference + curl examples)</summary>' +
        '</details>' +
        '<div class="row center" style="padding:8px 0;border-top:1px solid var(--line)">' +
          '<div style="flex:1;min-width:0"><b style="font-size:.88rem">' + D.STAND.apiKeyName + '</b>' +
          '<div class="tiny muted">acts as ' + D.STAND.apiKeyActsAs + ' &middot; last used ' + D.STAND.apiKeyLastUsed + '</div></div>' +
          '<button class="btn sm ghost">Revoke</button>' +
        '</div>' +
      '</div>' +

      /* ---- Public address ---- */
      '<div class="card set-section tab-show" id="sect-public">' +
        '<div class="row center"><h3 style="font-size:1.05rem;margin:0">Public address</h3><span class="spacer"></span></div>' +
        '<div class="field" style="margin-top:12px;margin-bottom:0">' +
          '<div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">' +
            '<input class="input mono" type="text" value="' + S.publicAddress + '" style="flex:1;min-width:220px">' +
            '<button class="btn sm ghost" style="flex:none">Check</button>' +
          '</div>' +
          '<span class="hint">Reachable &mdash; checked 3 hours ago</span>' +
        '</div>' +
      '</div>' +

      /* ---- Chromecast (the shipped `off` state: switch + one paragraph) ---- */
      '<div class="card set-section tab-show" id="sect-cast">' +
        '<div class="row center"><h3 style="font-size:1.05rem;margin:0">Chromecast</h3>' +
          '<span class="badge info" style="margin-left:8px">Ravilo</span><span class="spacer"></span>' +
          '<span class="muted tiny">enable</span><span class="toggle"></span></div>' +
        '<div class="tiny muted" style="margin-top:10px;line-height:1.6">Optional. Lets a phone cast to a Chromecast, with Jellystructure serving the receiver itself. While this is off, Ravilo shows <b>no cast button at all</b> &mdash; the phone is told there is nothing to cast to and never guesses.</div>' +
      '</div>' +

      /* ---- Play on a TV (the screens help card) ---- */
      '<div class="card set-section tab-show" id="sect-screens-help">' +
        '<div class="row center"><h3 style="font-size:1.05rem;margin:0">Play on a TV</h3>' +
          '<span class="badge info" style="margin-left:8px">Ravilo</span></div>' +
        '<div class="tiny muted" style="margin-top:10px;line-height:1.6">' +
          '<p style="margin:0 0 6px">A phone sends a title to a TV from its cast button. A TV running the Ravilo receiver shows a six-character code; a viewer types it once under <b>Add a TV</b>, and that TV is theirs from then on. TVs on the same internet address as the phone are listed first.</p>' +
          '<p style="margin:0">On an iPhone, <b>AirPlay</b> is offered too. Your phone has to stay on and in Ravilo &mdash; the TV stops when you close the app.</p>' +
        '</div>' +
      '</div>';
  }

  function notificationsCard() {
    function fire(name, hint, on) {
      return '<div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">' +
        '<div><span style="font-size:.9rem">' + name + '</span>' +
        (hint ? '<div class="hint" style="margin-top:2px">' + hint + '</div>' : '') + '</div>' +
        '<span class="toggle' + (on ? ' on' : '') + '" style="flex-shrink:0;margin-left:12px"></span></div>';
    }
    return '<div class="card set-section tab-show" id="sect-notifications">' +
      '<h3 style="font-size:1rem;margin:0 0 14px">Notifications</h3>' +
      '<div class="field"><label>Webhook URL</label>' +
        '<input class="input" type="text" value="">' +
        '<span class="hint">POST with JSON body; leave blank to disable webhooks</span></div>' +
      '<div style="margin-bottom:12px"><button class="btn sm ghost">Test</button></div>' +
      '<div style="font-size:.83rem;font-weight:500;margin-bottom:8px;color:var(--ink-soft)">Fire for&hellip;</div>' +
      fire('Scan finished', '', true) +
      fire('No TMDB match found', 'Fires once per scan if any items remain unmatched', false) +
      fire('Track write failed', '', true) +
      fire('Drift detected', '', false) +
      fire('Server recovered from a crash', '', true) +
      '</div>';
  }

  function downloadsCard(edited) {
    var S = D.STAND;
    return '<div class="card set-section tab-show" id="sect-bazarr">' +
      '<div class="row center"><h3 style="font-size:1.05rem;margin:0">Bazarr</h3>' +
        '<span class="badge info" style="margin-left:8px">subtitles</span><span class="spacer"></span>' +
        '<span class="muted tiny">enable</span><span class="toggle on"></span></div>' +
      '<div class="tiny muted" style="margin:8px 0 0">Optional. Jellystructure <strong>stores nothing about subtitles</strong> &mdash; it reads Bazarr live and issues commands to it.</div>' +
      '<div style="margin-top:14px">' +
        field('Bazarr URL', edited ? S.bazarrEdited : S.bazarrUrl, '', { edited: edited }) +
        '<div class="field"><label>API key <span class="badge ok" style="margin-left:8px">set</span></label>' +
          '<div style="display:flex;gap:8px;align-items:center">' +
            '<input class="input" type="password" value="xxxxxxxxxxxx" style="flex:1;min-width:0">' +
            '<button class="btn sm ghost" style="flex:none">Show</button></div>' +
          '<span class="hint">Bazarr &rarr; Settings &rarr; General &rarr; Security &rarr; API Key. Leave it blank to keep the saved key.</span></div>' +
        '<div style="display:flex;align-items:center;gap:8px;margin-bottom:10px">' +
          '<button class="btn sm ghost">Test connection</button></div>' +
        '<div class="row center" style="margin-top:2px"><span class="tiny">Auto-search when new media is added</span><span class="spacer"></span><span class="toggle on"></span></div>' +
        '<div class="row center" style="margin-top:8px"><span class="tiny">Show subtitle history on title pages</span><span class="spacer"></span><span class="toggle on"></span></div>' +
      '</div></div>';
  }

  /**
   * Settings ▸ Processing. `.pfx` is the scope processing.css needs, and processing.css ALREADY
   * carries a ≤ 640 px layout for `.pf-head` from an earlier round — so this tab is drawn through
   * that rule and this round adds nothing to it. The only thing this round changes here is
   * whether `#pf-dirty` is drawn at a phone width at all.
   */
  function processingSection(opts) {
    var P = D.PROCESSING;
    return '<div class="set-section pfx tab-show" id="sect-processing">' +
      '<p class="page-sub" style="margin:0 0 16px">' + P.sub + '</p>' +
      '<div class="card" style="margin-bottom:18px"><div class="row center">' +
        '<div><span class="toggle on"></span></div>' +
        '<div class="fill"><div style="font-weight:600;font-size:.95rem">' + P.holdName + '</div>' +
        '<div class="tiny muted" style="margin-top:3px">' + P.holdWhy + '</div></div>' +
      '</div></div>' +
      (opts.showNote ? '<div class="pf-note warn set-pfnote" style="margin-bottom:14px">' + P.dirtyNote + '</div>' : '') +
      '<div class="card"><div class="pf-list">' +
        D.FEATURES.map(function (f) {
          return '<div class="pf-row' + (f.on ? '' : ' off') + (f.inert ? ' inert' : '') +
            (f.dirty ? ' set-pfdirtyrow' : '') + '">' +
            '<div class="pf-head">' +
              '<div><span class="toggle' + (f.on ? ' on' : '') + '" role="switch"></span></div>' +
              '<div class="pf-name">' + f.name +
                (f.why ? '<span class="pf-why">' + f.why + '</span>' : '') +
                (f.dirty ? '<span class="badge warn set-pfdirty">unsaved</span>' : '') +
              '</div>' +
              '<div class="pf-when">' + f.when + '</div>' +
              '<div><span class="badge ' + f.chip[0] + '">' + f.chip[1] + '</span></div>' +
              '<div class="pf-chev">&#8964;</div>' +
            '</div></div>';
        }).join('') +
      '</div></div>' +
      '<div class="tiny muted" style="margin-top:14px">' + P.tail + '</div>' +
      '</div>';
  }

  /** The shipped 160 px rail. Hidden at ≤ 640 px; the only thing drawn above it. */
  function rail(active) {
    return '<nav class="set-rail" style="width:160px;flex-shrink:0;position:sticky;top:88px">' +
      '<div style="display:flex;flex-direction:column;gap:2px">' +
      D.TABS.map(function (t) {
        var on = t.id === active;
        return '<button data-tab="' + t.id + '" class="settings-nav-item" style="display:flex;' +
          'align-items:center;gap:6px;background:' + (on ? 'var(--hi-soft)' : 'none') + ';border:none;' +
          'text-align:left;padding:5px 8px;border-radius:5px;font-size:.85rem;cursor:pointer;color:' +
          (on ? 'var(--ink)' : 'var(--ink-soft)') + (on ? ';font-weight:600' : '') + '">' +
          '<span style="flex:1">' + t.label + '</span>' +
          (t.badge > 0
            ? '<span class="nav-badge" style="display:inline-block;background:var(--bad);color:#fff;' +
              'border-radius:99px;padding:0 6px;font-size:.7rem;font-weight:600;flex-shrink:0">' + t.badge + '</span>'
            : '') +
          '</button>';
      }).join('') +
      '</div></nav>';
  }

  function cardsFor(tab, o) {
    if (tab === 'notifications') return notificationsCard();
    if (tab === 'downloads') return downloadsCard(o.bazarrEdited);
    if (tab === 'processing') return processingSection(o);
    return connectionsCards(o);
  }

  /* =============================================================================================
     6 · THE PAGE, and the frame it is rendered in
     ============================================================================================= */

  /**
   * `o` is the whole state of a frame, and every field of it is a fact from the brief:
   *   tab           which tab is showing
   *   option        'a' | 'b' | 'c' — chooses the picker, the bar and the fab
   *   fails         the Test connections / Connections count (2 in every frame but `processing`)
   *   bar           false | 'dirty' | 'saved' | 'refused'
   *   dirtyTabs     the tab names the bar and the dialog name
   *   webEdited     the Ravilo Web address carries its edited value
   *   bazarrEdited  the Bazarr URL carries its edited value
   *   refused       the Ravilo Web address shows the server's refusal, in the field and in the bar
   *   showNote      Processing's own `Changes on this tab apply when you press Save.` note
   */
  function page(o) {
    var picker = o.option === 'a' ? tabStrip(o.tab) : tabSelect(o.tab);
    /* WHERE THE PICKER GOES is itself a decision, and it differs by option on purpose.
       Option B's whole direction is that the page bar and the picker stick TOGETHER, so B's picker
       is inside `.set-head` with the bar. A's and C's sit where the rail sits on the desktop page —
       after the `.page-sub` line and immediately above the cards they switch. The first render put
       A's strip under the page bar instead, and the `.page-sub` line then separated the tab from
       its own content; only the picture showed how wrong that reads. */
    return '<div class="set-head">' + pagebar(o.fails) +
        (o.option === 'b' ? picker : '') + '</div>' +
      '<p class="page-sub">' + D.PAGE.sub + '</p>' +
      '<div id="settings-msg" style="display:none"></div>' +
      (o.option === 'b' ? '' : picker) +
      '<div class="row set-body" style="align-items:flex-start;gap:22px;flex-wrap:wrap">' +
        rail(o.tab) +
        '<div class="col fill" style="min-width:280px">' + cardsFor(o.tab, o) + '</div>' +
      '</div>';
  }

  /**
   * One render target. Width AND height are the device's screen, and `.rnd-screen` is the
   * scroller — so sticky resolves against it exactly as it would against the real viewport.
   * `scrollTo` is a selector; the frame is scrolled so that element's top sits just under
   * whatever is sticky above it, measured after the fonts are real.
   */
  function frame(id, theme, w, h, o) {
    var el = document.createElement('div');
    el.className = 'rnd-frame set-opt-' + o.option + (o.bar ? ' set-dirty' : '');
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = w + 'px';
    el.style.height = h + 'px';

    var phone = w <= 980;
    el.innerHTML =
      '<div class="rnd-screen">' +
        '<div class="shell">' +
          (phone ? topbar() : sidebar(false)) +
          '<main class="app-main2">' + page(o) + '</main>' +
        '</div>' +
        (o.bar && o.option === 'a' ? bar(o.bar, o.dirtyTabs, o.tab) : '') +
      '</div>' +
      (o.dock ? dock() : '') +
      (o.option === 'c' ? fab(!!o.bar) : '') +
      /* ONE SCRIM, NOT TWO. The drawer's own `.nav-backdrop` and the dialog's `.pair-back` are
         both ~0.65 black, and stacked they take the drawer behind them to about 12 % of its own
         contrast — the first render of state 6 came back with an open drawer nobody could read.
         When the guard is up, the guard's scrim is the page's scrim: the drawer is still open
         behind it, under one layer, which is also what the build should do. */
      (o.drawer ? (o.leave ? '' : '<div class="nav-backdrop rnd-back"></div>') + sidebar(true) : '') +
      (o.leave ? leaveDialog() : '');

    if (o.scrollTo) el.setAttribute('data-scroll-to', o.scrollTo);
    return el;
  }

  /**
   * Applies every frame's `data-scroll-to`, AFTER the faces are real — Sora is wider than the
   * fallback, so a scroll offset computed at parse time lands a few dozen pixels off and the
   * picture shows the wrong card. Re-applied once more on a timer because a scroll offset that is
   * one layout pass stale is a picture of the wrong thing, and this costs nothing.
   */
  function applyScrolls(root) {
    function once() {
      /* THE STRIP SCROLLS TO ITS OWN CURRENT CHIP, and this is a build requirement rather than a
         convenience for the drawing. Option A's picker is one row of eight chips that is 932 px
         long inside 412 px of screen, so a tab past the third is simply NOT ON THE SCREEN at
         scrollLeft 0 — and the first render of state 3 proved it: the admin was on *Notifications*
         and the strip was showing *Connections* highlighted, with the tab they were actually
         looking at 522 px off to the right. A picture of a tab picker that does not show the
         current tab is a picture of a different direction.

         The lead-in is 44 px and the number is not arbitrary: the wrap's left fade is 30 px wide,
         and at the 26 px the first version used, the *Processing* frame came back with the P of
         its own current chip sitting under the fade. A current chip that is dimmed at one edge is
         a current chip that does not read as current. 44 clears the fade and still leaves a sliver
         of the previous chip showing, which says there is more to the left in the same way the
         clipped chip on the right says there is more to the right. */
      [].slice.call(root.querySelectorAll('.set-tabs')).forEach(function (strip) {
        var on = strip.querySelector('.set-tab.on');
        if (!on) return;
        strip.scrollLeft = Math.max(0, on.offsetLeft - strip.offsetLeft - 44);

        /* THE FADES FOLLOW THE SCROLL. A fade that is always on paints over the first chip when
           the strip is already at its start — the light 412 `top` frame came back with the C of
           its own current chip dimmed, which is a fade apologising for a scroll that has not
           happened. Each edge's fade is on only while there is something past that edge, and the
           build does the same with a `scroll` listener. */
        var wrap = strip.parentNode;
        wrap.classList.toggle('set-tabwrap-l', strip.scrollLeft > 2);
        wrap.classList.toggle('set-tabwrap-r',
          strip.scrollLeft < strip.scrollWidth - strip.clientWidth - 2);
      });

      [].slice.call(root.querySelectorAll('.rnd-frame[data-scroll-to]')).forEach(function (f) {
        var screen = f.querySelector('.rnd-screen');
        var target = f.querySelector(f.getAttribute('data-scroll-to'));
        if (!screen || !target) return;
        var sticky = f.querySelector('.app-topbar');
        var head = f.classList.contains('set-opt-b') ? f.querySelector('.set-head') : null;
        var cover = (sticky ? sticky.getBoundingClientRect().height : 0) +
                    (head ? head.getBoundingClientRect().height : 0);
        screen.scrollTop += target.getBoundingClientRect().top -
                            screen.getBoundingClientRect().top - cover - 10;
      });
    }
    once();
    window.setTimeout(once, 60);
    window.setTimeout(once, 160);
  }

  /** The bar's own height, published as a custom property so the dock can stand clear of it. */
  function publishBarHeight(root) {
    [].slice.call(root.querySelectorAll('.rnd-frame')).forEach(function (f) {
      var b = f.querySelector('.set-bar');
      if (b) f.style.setProperty('--set-bar-h', Math.round(b.getBoundingClientRect().height) + 'px');
    });
  }

  global.SSKit = {
    frame: frame, page: page, applyScrolls: applyScrolls, publishBarHeight: publishBarHeight,
    rail: rail, pagebar: pagebar, jelly: jelly, bar: bar, cardsFor: cardsFor
  };
}(window));
