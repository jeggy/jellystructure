/* ==============================================================================================
   marks-kit.js — the builders every frame in this round is drawn from.

   The markup is the SHIPPED markup (Shell.kt, Settings, LiveTv.kt, the dock in Shell.kt's
   injectDock). No builder knows that an option exists: an option is ONE class on the frame —
   .m3-fa / .m3-fb (focus), .m3-da / .m3-db (dock), .m3-wa / .m3-wb (drawer), .m3-la / .m3-lb
   (lineup) — and marks-round.css hangs every proposed rule off that class with `:where()`, so each
   rule has exactly the specificity it would have in wf.css/app.css. A frame with no option class
   is the shipped picture ("now").

   Two states a screenshot cannot hold are carried by a class the candidate rule also names:
     .rnd-f    "this field has keyboard focus"   (the rule is written `:focus-visible, .rnd-f`)
     .rnd-hov  "the pointer / the finger is on this" (the shipped `:hover` rule, repeated)
   Both are (0,1,0), the same as the pseudo-class they stand for, so the cascade is unchanged.
   ============================================================================================== */
(function (global) {
  'use strict';

  var D = global.M3D;
  var esc = function (s) {
    return String(s).replace(/&(?!amp;|#)/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;');
  };

  /* SVG ids from a counter (PROCESS.md, trap 1). */
  var gradN = 0;
  function mark(cls) {
    gradN += 1;
    var id = 'm3Mark' + gradN;
    return '<svg viewBox="12 20 76 76" aria-hidden="true" class="' + cls + '">' +
      '<defs><linearGradient id="' + id + '" x1="0" y1="0" x2="1" y2="1">' +
      '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
      '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + id + ')"/>' +
      '<g stroke="url(#' + id + ')" stroke-width="4.5" stroke-linecap="round" fill="none">' +
      '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
      '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>' +
      '</g></svg>';
  }

  var BURGER = '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" ' +
    'stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg>';

  /* The pointer drawn over row 2 of the lineup. Canvas furniture; no id. */
  var POINTER = '<svg class="rnd-pointer" viewBox="0 0 16 22" aria-hidden="true">' +
    '<path d="M1 1 L1 17 L5 13.4 L8 20.5 L10.6 19.4 L7.7 12.5 L13 12.5 Z" fill="#111" stroke="#fff" ' +
    'stroke-width="1.3" stroke-linejoin="round"/></svg>';

  var RADIO = '<span class="radiomark" role="img" aria-label="Radio"><svg viewBox="0 0 24 24" aria-hidden="true">' +
    '<circle cx="12" cy="12" r="2.2"/><path d="M8.2 8.2a5.4 5.4 0 0 0 0 7.6"/><path d="M15.8 8.2a5.4 5.4 0 0 1 0 7.6"/>' +
    '<path d="M5.2 5.2a9.6 9.6 0 0 0 0 13.6"/><path d="M18.8 5.2a9.6 9.6 0 0 1 0 13.6"/></svg></span>';

  function topbar() {
    return '<header class="app-topbar"><button class="burger" aria-label="Open navigation">' + BURGER +
      '</button><div class="tb-logo">' + mark('brand-mark') + ' Jellystructure</div></header>';
  }

  /** The shipped sidebar. `current` gets `.active`, `tapped` gets the hover stand-in. */
  function sidebar(current, tapped) {
    var out = '<aside class="app-side"><div class="logo">' + mark('brand-mark') + ' Jellystructure</div>' +
      '<button class="cmdk-pill"><span>&#8981; Search&hellip;</span><span class="kbd">&#8984;K</span></button>';
    var open = false;
    D.NAV.forEach(function (n) {
      if (n.group) {
        if (open) out += '</div></div>';
        out += '<div class="nav-group"><button type="button" class="group-label group-toggle">' + n.group +
          '<span class="grp-chev">&#9662;</span></button><div class="nav-group-items">';
        open = true;
        return;
      }
      var cls = 'nav' + (n.label === current ? ' active' : '') + (n.label === tapped ? ' rnd-hov' : '');
      out += '<a class="' + cls + '" href="#"><span class="l"><span class="ico"></span>' + n.label + '</span></a>';
    });
    if (open) out += '</div></div>';
    out += '<div class="grow"></div><div class="status">' +
      '<div class="row"><span class="dot ok"></span> Jellyfin</div>' +
      '<div class="row"><span class="dot ok"></span> TMDB</div>' +
      '<div class="row"><a id="logout-btn" href="#">Sign out</a></div></div>' +
      '<div class="theme-seg"><button>Light</button><button>Dark</button><button class="on">System</button></div></aside>';
    return out;
  }

  /** One render target. `id` IS the PNG name (render-design.sh --all). */
  function frame(id, theme, w, h, inner, cls) {
    var el = document.createElement('div');
    el.className = 'rnd-frame' + (cls ? ' ' + cls : '');
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = w + 'px';
    if (h) el.style.height = h + 'px';
    el.innerHTML = inner;
    return el;
  }

  /** The shell around a page. A desktop frame carries the sidebar; a phone frame the top bar. */
  function page(main, desk, navCurrent) {
    return '<div class="shell">' + (desk ? sidebar(navCurrent || D.NAV_CURRENT, null) : '') +
      '<div class="app-main-col">' + (desk ? '' : topbar()) +
      '<main class="app-main2 wide">' + main + '</main></div></div>';
  }

  /* =============================================================================================
     PART 1 · FOCUS
     ============================================================================================= */

  function field(label, control, hint, extraCls) {
    return '<div class="field' + (extraCls ? ' ' + extraCls : '') + '"><label>' + label + '</label>' + control +
      (hint ? '<span class="hint">' + hint + '</span>' : '') + '</div>';
  }

  /* The specimen: every kind of field the admin focuses, in one card, each labelled with the class
     it is. The labels are canvas furniture (mono, --ink-soft); the controls are shipped markup. */
  function specimen() {
    var s = D.SELECT, e = D.ERR, c = D.SCH;
    var rows = [
      ['input · empty', '<input class="input" value="" placeholder="">'],
      ['input · filled', '<input class="input" value="http://jellyfin:8096">'],
      ['input · focused', '<input class="input rnd-f" value="https://media.example.org">'],
      ['select.input · focused (keyboard)', '<select class="input rnd-f"><option>' + s.value + '</option></select>'],
      /* The brief's Q1: under `:focus-visible`, does a mouse-clicked select ring? probe.mjs clicks this
         exact element with the mouse in Chromium 149: `:focus-visible` MATCHES. So it is drawn ringed. */
      ['select.input · clicked with the mouse<br>(:focus-visible matches)', '<select class="input rnd-clicked rnd-f"><option>' + s.value + '</option></select>'],
      ['textarea.input · focused', '<textarea class="input rnd-f" rows="3"></textarea>'],
      ['input.rec-bad · focused', '<div class="field"><label>' + e.label + '</label>' +
        '<input class="input rec-bad rnd-f" value="' + e.value + '"><span class="rec-err">' + e.hint + '</span></div>'],
      ['.sch · focused number', '<div class="sch"><div class="sch-lines"><span class="sch-line">' + c.lead +
        ' <input class="input sch-n rnd-f" value="' + c.n + '"><select class="select sch-unit"><option>' + c.unit +
        '</option></select></span></div></div>'],
      ['div.input · read-only', '<div class="input mono">' + esc(D.PATH) + '</div>'],
      ['.code-inputs · focused digit', '<div class="code-inputs"><input class="rnd-f" value=""><input value="">' +
        '<input value=""><input value=""></div>'],
      ['.lineup .nameinput · focused', '<table class="lineup rnd-mini"><tbody><tr><td><div class="row center" ' +
        'style="gap:11px"><span class="tvlogo">NOR</span><input class="cname nameinput rnd-f" value="Northwind One" ' +
        'placeholder="Channel name"></div></td></tr></tbody></table>']
    ];
    return '<div class="card rnd-spec">' + rows.map(function (r) {
      return '<div class="rnd-srow"><div class="rnd-sname">' + r[0] + '</div><div class="rnd-sctl">' + r[1] + '</div></div>';
    }).join('') + '</div>';
  }

  /** Settings · Connections, the card. `edited` marks Public URL as the one unsaved change. */
  function connCard(focus, edited) {
    var fields = D.CONN.fields.map(function (f) {
      var cls = 'input' + (f.mono ? ' mono' : '') + (f.focus && focus ? ' rnd-f' : '') + (f.focus && edited ? ' set-edited' : '');
      return field(f.label, '<input class="' + cls + '" value="' + f.value + '" style="width:100%">');
    }).join('');
    return '<div class="card set-section"><h3 class="rnd-cardh">' + D.CONN.title + '</h3>' + fields +
      field(D.SELECT.label, '<select class="input" style="width:100%"><option>' + D.SELECT.value + '</option></select>') +
      '<div class="rnd-cardact"><button class="btn sm">' + D.CONN.test + '</button></div></div>';
  }

  function settingsPage(focus, edited) {
    return '<div class="pagebar"><h1>Settings</h1></div>' + connCard(focus, edited);
  }

  function filterPage() {
    var list = D.TITLES.map(function (t) { return '<div class="rnd-li">' + t + '</div>'; }).join('');
    return '<div class="pagebar"><h1>Metadata</h1></div>' +
      '<input class="input rnd-f rnd-filter" value="" placeholder="' + D.FILTER_PH + '">' +
      '<div class="card rnd-list">' + list + '</div>';
  }

  /* =============================================================================================
     PART 2 · DOCK and DRAWER
     ============================================================================================= */

  /* Shell.kt's injectDock(), verbatim but for the values the socket would have written. */
  function dock(collapsed) {
    var d = D.DOCK;
    return '<div class="dock' + (collapsed ? ' collapsed' : '') + '" id="ambient-dock">' +
      '<div class="dock-head" id="dock-head"><span class="dot ok"></span><b>' + d.title + '</b>' +
      '<span class="spacer"></span><span class="tiny mono">' + d.count + '</span>' +
      '<span class="kbd toggle-dock" style="cursor:pointer;padding:0 4px">' + (collapsed ? '⌃' : '⌄') + '</span></div>' +
      '<div class="dock-body"><div class="bar"><i style="width:' + d.pct + '%"></i></div>' +
      '<div class="mono tiny" style="margin-top:9px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' + esc(d.file) + '</div>' +
      '<div class="row center" style="gap:7px;margin-top:11px"><span class="chip" style="font-size:.68rem">' +
      '<span class="dot ok"></span> ' + d.chip + '</span><span class="spacer"></span>' +
      '<a href="#" class="tiny">' + d.link + '</a></div></div></div>';
  }

  function dash() {
    var d = D.DASH;
    var chips = d.chips.map(function (c, i) { return '<button class="chip' + (i === 0 ? ' on' : '') + '">' + c + '</button>'; }).join('');
    var rows = d.rows.map(function (t) {
      return '<div class="ov-row sev-warning"><span class="ov-sev"></span>' +
        '<div class="ov-main"><div class="rnd-ovt"><span class="imgslot rnd-poster"><span>no poster</span></span>' +
        '<div class="rnd-ovtx"><div class="ov-l"><span class="ov-dom">' + d.domain + '</span><a href="#">' + t + '</a></div>' +
        '<div class="ov-s">' + d.sentence + '</div></div></div></div>' +
        '<div class="ov-act"><span class="btn sm">' + d.action + '</span>' +
        '<button class="btn sm ghost btn-ico" title="Hide this row">&#10005;</button></div></div>';
    }).join('');
    return '<div class="pagebar"><h1>Dashboard</h1><span class="spacer"></span>' +
      '<button class="btn sm ghost">Browse library</button></div>' +
      '<div class="ov-chips">' + chips + '</div>' +
      '<div class="ov-list"><section class="ov-band w-warning"><div class="ov-sh"><h3>' + d.heading + '</h3></div>' +
      rows + '</section></div>';
  }

  /* SettingsUnsaved.kt's bar, "dirty" with one change on this tab: the sentence is "Unsaved changes". */
  function setBar() {
    var b = D.BAR;
    return '<div class="set-bar on set-bar-dirty" id="set-bar"><div class="set-barmsg"><span class="set-bardot"></span>' +
      '<span class="set-bartext">' + b.text + '</span></div><div class="set-baracts">' +
      '<button type="button" class="btn set-barbtn">' + b.discard + '</button>' +
      '<button type="button" class="btn primary set-barbtn set-barsave">' + b.save + '</button></div></div>';
  }

  /* The open drawer at a phone width, over the Dashboard; or the sidebar at 1280, beside Settings. */
  function drawer(desk) {
    if (desk) {
      return '<div class="shell">' + sidebar(D.NAV_CURRENT, D.NAV_TAPPED) +
        '<div class="app-main-col"><main class="app-main2 wide">' + settingsPage(false, false) + '</main></div></div>';
    }
    return '<div class="shell rnd-open">' + sidebar(D.NAV_CURRENT, D.NAV_TAPPED) +
      '<div class="app-main-col">' + topbar() + '<main class="app-main2 wide">' + settingsPage(false, false) +
      '</main></div><div class="nav-backdrop rnd-backdrop"></div></div>';
  }

  /* =============================================================================================
     PART 3 · LINEUP — LiveTv.kt's renderLineupBody(), one <tr> per channel, exactly.
     ============================================================================================= */

  function row(c, hover) {
    var L = D.LINEUP;
    var gone = c.state === 'gone';
    var rowCls = gone ? 'removed' : (c.state === 'hidden' ? 'off' : (c.state === 'new' ? 'off new' : ''));
    var toggle = gone ? '<span class="tiny muted">—</span>'
      : '<span class="toggle' + (c.state === 'shown' ? ' on' : '') + '"></span>';
    var nameInput = '<input class="cname nameinput" value="' + esc(c.name) + '" placeholder="' + L.namePh + '">';
    var nameField = c.kind === 'radio'
      ? '<span class="row center" style="flex:1;min-width:0;gap:0">' + RADIO + nameInput + '</span>' : nameInput;
    var typeSelect = '<select class="catinput"><option' + (c.kind !== 'radio' ? ' selected' : '') + '>' + L.tv +
      '</option><option' + (c.kind === 'radio' ? ' selected' : '') + '>' + L.radio + '</option></select>';
    var guide = c.guide ? '<span class="badge ok" style="font-size:.62rem">' + L.epg + '</span>'
      : '<span class="badge warn" style="font-size:.62rem">' + L.noGuide + '</span>';
    var status = c.state === 'new' ? '<span class="badge info">' + L.newBadge + '</span>'
      : '<span class="tiny muted">' + (c.state === 'shown' ? L.shown : L.hidden) + '</span>';
    var actions = gone
      ? '<span class="badge bad ltv-gone-say">' + L.goneBadge + '</span><button class="btn sm" ' +
        'style="background:var(--bad);color:#fff;border-color:var(--bad)">' + L.remove + '</button>'
      : status;
    return '<tr class="' + rowCls + (hover ? ' rnd-hov' : '') + '">' +
      '<td><span class="ord"><button>▲</button><button>▼</button></span></td>' +
      '<td>' + toggle + '</td>' +
      '<td class="cnum">' + c.num + '</td>' +
      '<td><div class="row center" style="gap:11px"><span class="tvlogo">' + c.initials + '</span>' + nameField +
        (hover ? POINTER : '') + '</div></td>' +
      '<td>' + typeSelect + '</td>' +
      '<td><input class="catinput" value="' + esc(c.cat) + '" placeholder="' + L.catPh + '"></td>' +
      '<td>' + guide + '</td>' +
      '<td>' + actions + '</td></tr>';
  }

  function lineupCard(count) {
    var L = D.LINEUP;
    var list = L.channels.slice(0, count);
    var body = list.map(function (c) { return row(c, c.num === 2); }).join('');
    var chips = '<span class="muted tiny">' + L.filterLead + '</span>' + L.filters.map(function (f, i) {
      return '<span class="chip fchip' + (i === 0 ? ' on' : '') + '">' + (f === 'Radio' ? RADIO : '') + f + '</span>';
    }).join('');
    return '<div class="card rnd-lcard">' +
      '<div class="row center"><h3 style="margin:0;font-size:1.05rem">' + L.title + '</h3><span class="spacer"></span>' +
      '<span class="ltv-searchwrap"><input type="search" placeholder="' + L.searchPh + '"></span></div>' +
      '<div class="ltv-filterrow">' + chips + '</div>' +
      '<div class="tiny muted" style="margin:4px 0 12px">' + esc(L.hint) + '</div>' +
      '<div class="ltv-tablebox"><table class="lineup"><thead><tr>' +
      L.headings.map(function (h) { return '<th>' + h + '</th>'; }).join('') + '</tr></thead><tbody>' + body +
      '</tbody></table></div></div>';
  }

  global.M3Kit = {
    frame: frame, page: page, specimen: specimen, settingsPage: settingsPage, filterPage: filterPage,
    dock: dock, dash: dash, setBar: setBar, drawer: drawer, lineupCard: lineupCard
  };
}(window));
