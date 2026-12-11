/* ==============================================================================================
   touch-kit.js — the builders every frame in this round is drawn from.

   THE ONE IDEA WORTH READING BEFORE THE CSS

   The markup here is the SHIPPED markup. Not one builder in this file has an option in it, and the
   two options differ by a single class on the frame's wrapper:

       (nothing)      mouse density — the shipped classes, untouched. Every 1280 frame.
       .tt-touch      option A — every control is visibly 44 px.
       .tt-touch .tt-touch-b   option B — A, with chips drawn 36 px and a 44 px hit area.

   That is the whole mechanism, and it is deliberate: the rule this round proposes is a change to
   `.btn.sm`, `.chip`, `.tabs2`, `.input`, `.toggle`, `.usr-fold-btn` and `#logout-btn` themselves,
   not a parallel component set. Nothing in this file knows that the rule exists.

   WHY A FRAME CLASS AND NOT A MEDIA QUERY: render-design.sh cannot emulate `pointer: coarse`, and
   the rule must NOT be a width breakpoint — a 1280 touch screen gets the big targets and a 375 px
   desktop window does not. The build moves every `.tt-touch` block under `@media (pointer: coarse)`
   verbatim. REPORT.md says this too.

   The only markup the brief asks for that the shipped pages do not have is a one-character marker
   on an icon-only button (`.btn-ico`): an icon-only `.btn.sm.ghost` carries nothing today that
   tells it apart from a labelled one, and "44 × 44" needs a width as well as a height. It is in
   REPORT.md as an open question with a lean, not as a decision taken here.
   ============================================================================================== */
(function (global) {
  'use strict';

  var D = global.TTD;

  /* ---------------------------------------------------------------------------------------------
     The jellyfish mark, and the Ravilo mark. Both gradient ids are minted from a counter: a
     document holding thirty frames must never define one SVG id twice, or Chromium refuses to
     resolve the paint server from a hidden subtree and every later reference paints nothing — in a
     VISIBLE frame (PROCESS.md, trap 1).
     --------------------------------------------------------------------------------------------- */
  var gradN = 0;
  function mark(cls) {
    gradN += 1;
    var id = 'ttMark' + gradN;
    return '<svg viewBox="12 20 76 76" aria-hidden="true" class="' + cls + '">' +
      '<defs><linearGradient id="' + id + '" x1="0" y1="0" x2="1" y2="1">' +
      '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
      '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + id + ')"/>' +
      '<g stroke="url(#' + id + ')" stroke-width="4.5" stroke-linecap="round" fill="none">' +
      '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
      '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>' +
      '</g></svg>';
  }

  /* The platform glyphs `.usr-ic` holds on the shipped page: one stroke weight on a 24 viewBox,
     currentColor, no fill — and no SVG id at all, which also sidesteps the paint-server trap. */
  var GLYPH = {
    tv: '<path d="M4 6h16v10H4z"/><path d="M9 20h6M12 16v4"/>',
    phone: '<rect x="7" y="3" width="10" height="18" rx="2"/><path d="M11 18h2"/>',
    web: '<circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.2 2.4 3.3 5.3 3.3 8.5s-1.1 6.1-3.3 8.5c-2.2-2.4-3.3-5.3-3.3-8.5S9.8 5.9 12 3.5z"/>'
  };
  function glyph(kind) {
    return '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" ' +
      'stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">' + GLYPH[kind] + '</svg>';
  }

  var BURGER =
    '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" ' +
    'stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg>';

  /* The shipped phone chrome. app.css shows `.app-topbar` at 980 px and under, which is why every
     phone frame in this round is rendered in a viewport of its own width (a media query reads the
     VIEWPORT, never the element). */
  function topbar() {
    return '<header class="app-topbar"><button class="burger" aria-label="Open navigation">' + BURGER +
      '</button><div class="tb-logo">' + mark('brand-mark') + ' Jellystructure</div></header>';
  }

  /** The shipped sidebar, nav groups and all. Drawn at 1280 for the content column's true width, and
      at 375 as the open drawer. */
  function sidebar() {
    var out = '<aside class="app-side"><div class="logo">' + mark('brand-mark') + ' Jellystructure</div>' +
      '<button class="cmdk-pill"><span>&#8981; Search&hellip;</span><span class="kbd">&#8984;K</span></button>';
    var open = false;
    D.NAV.forEach(function (n, i) {
      if (n.group) {
        if (open) out += '</div></div>';
        out += '<div class="nav-group" data-group="' + n.group + '">' +
          '<button type="button" class="group-label group-toggle">' + n.group +
          '<span class="grp-chev">&#9662;</span></button><div class="nav-group-items">';
        open = true;
        return;
      }
      out += '<a class="nav' + (i === 0 ? ' active' : '') + '" href="#"><span class="l">' +
        '<span class="ico"></span>' + n.label + '</span></a>';
    });
    if (open) out += '</div></div>';
    out += '<div class="grow"></div>' +
      '<div class="status">' +
        '<div class="row"><span class="dot ok"></span> Jellyfin</div>' +
        '<div class="row" style="margin-top:2px"><span class="dot ok"></span> TMDB</div>' +
        '<div class="row" style="margin-top:6px"><span class="dot ok"></span> alex</div>' +
        /* The shipped `Sign out` sets its colour and size INLINE (Shell.kt), which no stylesheet can
           override. It is drawn here with the inline style removed, because the rule cannot reach it
           otherwise — REPORT.md carries that as a build note. */
        '<div class="row" style="margin-top:3px"><a id="logout-btn" href="#">' + D.SIGN_OUT + '</a></div>' +
      '</div>' +
      '<div style="padding:8px 0 4px"><div class="seg" style="width:100%;font-size:.75rem">' +
        '<span>Light</span><span>Dark</span><span class="on">System</span>' +
      '</div></div></aside>';
    return out;
  }

  /**
   * One render target.
   *   id     the element id, which IS the PNG's file name (render-design.sh --all)
   *   theme  written to data-theme ON THE FRAME, so a frame is a real theme boundary
   *   w      the frame's width in px, or 'max' for width: max-content (the sheets)
   *   inner  the frame's content
   *   o      { touch: null | 'a' | 'b', shell: bool, cls: extra class }
   */
  function frame(id, theme, w, inner, o) {
    o = o || {};
    var el = document.createElement('div');
    el.className = 'rnd-frame' + (o.cls ? ' ' + o.cls : '');
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = (w === 'max' ? 'max-content' : w + 'px');
    el.innerHTML = inner;
    return el;
  }

  /** The admin shell around a page's content. `touch` puts the rule's class on the shell. */
  function page(main, touch, withSide) {
    var cls = 'shell' + (touch ? ' tt-touch' : '') + (touch === 'b' ? ' tt-touch-b' : '');
    return '<div class="' + cls + '">' +
      (withSide ? sidebar() : '') +
      '<div class="app-main-col">' + (withSide ? '' : topbar()) +
      '<main class="app-main2 wide">' + main + '</main></div></div>';
  }

  /* =============================================================================================
     1 · THE SPECIMEN SHEET

     Two columns of the same markup. The left column has no class on it and is therefore the shipped
     density, pixel for pixel; the right column carries `.tt-touch`. At 1280 BOTH columns are the
     left one, which is the frame that says the mouse is untouched.
     ============================================================================================= */

  var ROWS = {
    '.btn': '<button class="btn">Browse library</button>',
    '.btn.primary': '<button class="btn primary">Invite a viewer</button>',
    '.btn.sm': '<button class="btn sm">+ New tag</button>',
    '.btn.sm.ghost': '<button class="btn sm ghost">Show all</button>',
    '.btn.sm + ✎': '<button class="btn sm ghost btn-ico" title="Edit">&#9998;</button>',
    '.btn.sm + ✕': '<button class="btn sm ghost btn-ico" title="Remove">&#10005;</button>',
    '.chip': '<span class="chip">Films · 4</span>',
    '.chip.act': '<span class="chip act">All · 9</span>',
    '.chip.ghost': '<span class="chip ghost">+ Add</span>',
    '.seg': '<span class="seg"><span>Light</span><span>Dark</span><span class="on">System</span></span>',
    '.seg-pill': '<span class="seg-pill"><button>Films</button><button class="on">Series</button></span>',
    '.tabs2': '<div class="tabs2"><span class="on">Genres</span><span>Tags</span><span>People</span></div>',
    '.input (empty)': '<span class="input ph">http://localhost:8096</span>',
    '.input (filled)': '<input class="input" value="http://jellyfin:8096">',
    '.input (focused)': '<input class="input rnd-focus" value="https://media.example.org">',
    'select.input': '<select class="input"><option>' + D.SELECT_LONG + '</option></select>',
    '.toggle': '<span class="toggle on"></span>',
    'checkbox + label': '<label class="usr-ctl-lbl"><input type="checkbox" checked> ' +
      'Household members can control each other&rsquo;s playing</label>',
    '.usr-fold-btn': '<button class="usr-fold-btn">How this page works &#9662;</button>'
  };

  function specColumn(head, touch, colW) {
    var rows = D.SPECIMEN.map(function (s) {
      return '<div class="rnd-srow" data-hit="' + s.hit + '"' + (s.pseudo ? ' data-pseudo="1"' : '') + '>' +
        '<div class="rnd-sname">' + s.cls + '</div>' +
        '<div class="rnd-sctl">' + ROWS[s.cls] + '</div>' +
        '<div class="rnd-snum">&mdash;</div></div>';
    }).join('');
    return '<div class="rnd-scol' + (touch ? ' tt-touch' : '') + (touch === 'b' ? ' tt-touch-b' : '') +
      '" style="width:' + colW + 'px"><div class="rnd-scolhd">' + head + '</div>' + rows + '</div>';
  }

  function specimen(touch, colW, bothMouse) {
    return '<div class="rnd-sheet">' +
      specColumn('mouse &mdash; the shipped classes', null, colW) +
      specColumn(bothMouse ? 'mouse &mdash; the shipped classes' : 'touch', bothMouse ? null : touch, colW) +
      '</div>';
  }

  /* =============================================================================================
     2 · DASHBOARD — the page bar, the domain chips, one attention group
     ============================================================================================= */

  function dash() {
    var d = D.DASH;
    var chips = d.chips.map(function (c) {
      return '<button class="chip' + (c.on ? ' on' : '') + '">' + c.label + '</button>';
    }).join('');
    var rows = d.band.rows.map(function (r, i) {
      return '<div class="ov-row sev-warning">' +
        '<span class="ov-sev"></span>' +
        '<div class="ov-main"><div class="rnd-ovt">' +
          '<span class="imgslot rnd-poster"><span>no poster</span></span>' +
          '<div class="rnd-ovtx"><div class="ov-l"><span class="ov-dom">' + d.band.domain + '</span>' +
          '<a href="#">' + r.title + '</a></div>' +
          '<div class="ov-s">' + r.sentence + '</div></div></div></div>' +
        '<div class="ov-act"><span class="ov-fix k-here">' + d.band.fix + '</span>' +
        '<span class="btn sm">' + d.band.action + '</span>' +
        '<button class="btn sm ghost btn-ico" title="Hide this row">&#10005;</button></div>' +
        (i === 0 ? '' : '') + '</div>';
    }).join('');

    return '<div class="pagebar"><h1>Dashboard</h1><span class="spacer"></span>' +
      '<button class="btn sm ghost">Browse library</button>' +
      '<button class="btn primary">&#9654; Scan library</button></div>' +
      '<p class="page-sub">Single source of truth for your media metadata.</p>' +
      '<div class="ov-top"><span class="ov-big">' + d.headline + '</span>' +
      '<span class="tiny muted">' + d.things + '</span><span class="spacer" style="flex:1"></span>' +
      '<button class="btn sm ghost">Show all</button></div>' +
      '<div class="ov-chips">' + chips + '</div>' +
      '<div class="ov-list"><section class="ov-band w-warning">' +
        '<div class="ov-sh"><h3>' + d.band.heading + '</h3><span class="ov-size">' + d.band.size +
        '</span></div>' + rows +
      '</section></div>';
  }

  /* =============================================================================================
     3 · METADATA · TAGS — the heading, + New tag, the filter field, the cloud

     The shipped *Other tags* cloud is NOT `.chip`: Metadata.kt draws each one as an `<a>` with an
     inline `padding: 4px 10px; border-radius: 99px` — a chip in everything but the class. It is
     drawn here as `.chip`, which is what the rule reaches, and REPORT.md says the build has to give
     those pills the class (or repeat the rule) or the biggest chip page in the admin keeps its 29 px
     targets. That is a finding, not a decision.
     ============================================================================================= */

  function tags(showHit) {
    var cloud = D.TAGS.map(function (t) {
      var style = t.accent ? ' style="background:var(--hi)"' : '';
      return '<span class="chip' + (showHit ? ' rnd-hit' : '') + '"' + style + '>' + t.name + '</span>';
    }).join('');
    return '<div class="pagebar"><h1>Metadata</h1><span class="spacer"></span>' +
      '<button class="btn sm ghost">Refresh</button></div>' +
      '<div class="tabs2"><span>Genres</span><span class="on">Tags</span><span>People</span></div>' +
      '<div class="rnd-tagshd"><h3>' + D.TAGS_HEAD + '</h3>' +
      '<button class="btn sm">' + D.TAGS_NEW + '</button></div>' +
      '<input class="input rnd-filter" value="" placeholder="' + D.TAGS_FILTER + '">' +
      '<div class="rnd-cloud">' + cloud + '</div>';
  }

  /* =============================================================================================
     4 · RAVILO · USERS & DEVICES

     The page bar, the intro with its fold, two person cards. The first user's device row carries the
     icon-only ✎ ✕ pair the brief asks about; the second carries the SHIPPED action, which is a
     labelled *Revoke* (`.btn.sm.ghost`) — RaviloUsers.kt has no ✎ or ✕ on this page at all, so both
     are drawn and both are measured. REPORT.md says which is which.
     ============================================================================================= */

  function userCard(u, i) {
    var d = u.device;
    var acts = i === 0
      ? '<button class="btn sm ghost btn-ico" title="Rename this device">&#9998;</button>' +
        '<button class="btn sm ghost btn-ico" title="Revoke this device">&#10005;</button>'
      : '<button class="btn sm ghost">Revoke</button>';
    var ses = u.sessions.length === 0 ? '' :
      '<div class="usr-foot"><button class="usr-fold-btn">' + D.USERS_SES_FOLD + '</button>' +
      '<button class="usr-fold-btn">Recently watched &#9662;</button></div>' +
      '<div class="usr-foot-body"><div class="usr-fold-body open">' +
        u.sessions.map(function (s) {
          return '<div class="usr-ses"><span class="usr-ic">' + glyph('web') + '</span>' +
            '<div class="usr-d-main"><div class="usr-d-top"><span class="usr-dn">' + s.what + '</span>' +
            (s.current ? '<span class="badge info">this browser</span>' : '') + '</div>' +
            '<div class="usr-mt">last used ' + s.seen + '</div></div>' +
            '<div class="usr-d-act"><button class="btn sm ghost">Revoke</button></div></div>';
        }).join('') +
      '</div></div>';
    if (!ses) {
      ses = '<div class="usr-foot"><button class="usr-fold-btn">Recently watched &#9662;</button></div>';
    }

    return '<div class="card usr-p' + (d.connected ? ' has-play' : '') + '">' +
      '<div class="usr-p-hd"><span class="usr-av usr-av-lg ' + u.grad + '">' + u.initials + '</span>' +
        '<div class="usr-p-who">' +
          '<div class="usr-p-top"><span class="usr-nm">' + u.name + '</span>' +
          (u.admin ? '<span class="badge info">Administrator</span>' : '') + '</div>' +
          '<div class="usr-p-sum">' + u.summary + '</div>' +
          '<div class="usr-p-acc">' + u.access + '</div>' +
        '</div>' +
        '<div class="usr-p-act"><button class="btn sm ghost usr-danger">Sign out everywhere</button></div>' +
      '</div>' +
      '<div class="usr-dl"><div class="usr-d"><span class="usr-ic' + (d.connected ? ' on' : '') + '">' +
        glyph(d.platform === 'Android' ? 'phone' : 'tv') + '</span>' +
        '<div class="usr-d-main"><div class="usr-d-top"><span class="usr-dn">' + d.name + '</span>' +
          (d.connected ? '<span class="badge ok"><i class="usr-dot"></i>connected</span>' : '') + '</div>' +
          '<div class="usr-mt"><span class="usr-pf">' + d.platform + '</span>' +
          '<span class="usr-sep">·</span>' + d.version + '<span class="usr-sep">·</span>last seen ' +
          d.seen + '<span class="usr-sep">·</span>' +
          '<button class="usr-det-btn">Details &#9662;</button></div></div>' +
        '<div class="usr-d-act">' + acts + '</div>' +
      '</div></div>' + ses + '</div>';
  }

  function users() {
    return '<div class="pagebar rnd-pagebar"><h1>' + mark('rnd-rmark') + ' ' + D.USERS_TITLE + '</h1>' +
      '<span class="badge info">' + D.USERS_BADGE + '</span><span class="spacer"></span>' +
      '<button class="btn sm ghost">Refresh</button>' +
      '<button class="btn sm primary">Invite a viewer</button></div>' +
      '<div class="usr-intro"><p>' + D.USERS_INTRO +
      '<button class="usr-fold-btn">' + D.USERS_FOLD + '</button></p></div>' +
      D.USERS.map(userCard).join('');
  }

  /* =============================================================================================
     5 · SETTINGS · CONNECTIONS — the card only

     Settings' tab list and its Save button are DEB-8240's own round and are left out, as the brief
     says. The page bar is left out with them.
     ============================================================================================= */

  function form() {
    var fields = D.CONN.fields.map(function (f) {
      var pw = f.label === 'Jellyfin API key';
      return '<div class="field"><label>' + f.label + '</label>' +
        '<input class="input' + (f.focus ? ' rnd-focus' : '') + (pw ? ' mono' : '') +
        '" value="' + f.value + '" style="width:100%">' +
        (f.focus ? '<span class="hint">Where viewers reach Ravilo from outside the house.</span>' : '') +
        '</div>';
    }).join('');
    return '<div class="card set-section"><h3 class="rnd-cardh">' + D.CONN.title + '</h3>' + fields +
      '<div class="rnd-cardact"><button class="btn sm ghost">' + D.CONN.test + '</button></div></div>';
  }

  /* =============================================================================================
     6 · THE DRAWER — the shipped off-canvas sidebar, open

     CANVAS CONCESSION: app.css gives the open drawer `position: fixed`, which escapes a frame
     entirely (it positions against the VIEWPORT and ignores the frame's `overflow: hidden`). In this
     document, which holds thirty frames, a fixed drawer would paint one drawer over all of them. The
     drawer frame makes it `absolute` inside itself instead; every other declaration — the 274 px
     width, the padding, the shadow — is the shipped one. REPORT.md repeats this.
     ============================================================================================= */

  function drawer(touch) {
    var cls = 'shell rnd-open' + (touch ? ' tt-touch' : '') + (touch === 'b' ? ' tt-touch-b' : '');
    return '<div class="' + cls + '">' + sidebar() +
      '<div class="app-main-col">' + topbar() +
      '<main class="app-main2 wide"><div class="pagebar"><h1>Dashboard</h1></div></main></div>' +
      '<div class="nav-backdrop rnd-backdrop"></div></div>';
  }

  global.TTKit = {
    frame: frame, page: page, specimen: specimen,
    dash: dash, tags: tags, users: users, form: form, drawer: drawer
  };
}(window));
