/* ================================================================================================
   xa-kit.js — the round's builders. Every frame is a string of HTML built from xa-data.js, so the
   Dashboard row, the overview, the result states and the title page cannot disagree about a name,
   a kind, a minute or a count.

   PREFIXES
     xar-*   canvas furniture (captions, the frame box, the drawn stand-in for a native list).
             Promotes to NOTHING.
     xa-*    the proposal: the overview's title card, its rows and its foot. Everything else on
             the page is shipped wf.css / app.css / music.css / dashboard.css markup.
   ================================================================================================ */
(function (global) {
  'use strict';
  var D = global.XAD, K = {};

  function wb(s) { return esc(s).replace(/\//g, '/<wbr>'); }
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function kind(id) { return D.KINDS.filter(function (k) { return k.id === id; })[0]; }
  function base(f) { return f.replace(/^.*\//, ''); }
  function ext(f) { var m = f.match(/\.[a-z0-9]+$/i); return m ? m[0] : ''; }
  function gb(mb) { return mb >= 1000 ? (Math.round(mb / 100) / 10) + ' GB' : Math.round(mb) + ' MB'; }

  /* ---------------------------------------------------------------------------------------------
     FR-11 / FR-12, derived. One row per candidate; the title's other files only feed "much shorter".
     --------------------------------------------------------------------------------------------- */
  var RIP = /^(title_t\d+|[A-Z]\d+_t\d+|VTS_\d+_\d+)$/i;
  var RIP_TAIL = /([ _-]*)(title_t\d+|[A-Z]\d+_t\d+|VTS_\d+_\d+)$/i;

  function signals(t, file) {
    var stem = base(file.f).replace(/\.[^.]+$/, ''), low = stem.toLowerCase(), out = [], word = null;
    D.WORDS.some(function (w) { if (low.indexOf(w[0]) >= 0) { word = w; return true; } return false; });
    if (word) out.push({ k: 'word', t: 'says “' + word[0] + '”' });
    var rip = RIP.test(stem);
    if (rip) out.push({ k: 'rip', t: 'disc-rip name' });
    var dir = file.f.indexOf('/') > 0 ? file.f.split('/')[0] : null;
    if (dir && D.ODD_FOLDERS.indexOf(dir.toLowerCase()) >= 0) out.push({ k: 'folder', t: 'in ' + dir + '/' });
    var longest = Math.max.apply(null, t.files.map(function (x) { return x.min; }));
    if (rip && file.min < longest / 2) out.push({ k: 'short', t: 'much shorter (' + file.min + ' of ' + longest + ' min)' });
    return { list: out, kind: word ? word[1] : 'extra' };
  }

  function nameError(n) {
    if (n === '') return 'empty';
    if (/[\/\\]/.test(n) || n.charAt(0) === '.') return 'bad';
    return null;
  }

  function titleFolder(t) { return t.sharedFolder ? t.ownFolder : t.folder; }

  /** rows for a title under one set of edits */
  function rows(t, editsKey) {
    var E = D.EDITS[editsKey] || {};
    return t.files.filter(function (f) { return f.cand; }).map(function (f) {
      var s = signals(t, f), e = E[t.key + '/' + f.f] || {};
      var stem = base(f.f).replace(/\.[^.]+$/, '');
      var defName = stem.replace(RIP_TAIL, '').trim();
      var r = {
        t: t, f: f, path: t.folder + '/' + f.f, min: f.min, size: gb(f.min * (f.rate || D.RATE[t.lib])),
        sig: s.list, becomes: e.becomes || (f.main ? 'main' : 'extra'), kind: e.kind || s.kind,
        name: e.name !== undefined ? e.name : defName, kindOpen: !!e.kindOpen, refuse: f.refuse
      };
      r.err = r.becomes === 'extra' ? nameError(r.name) : null;
      if (r.becomes === 'extra') r.to = titleFolder(t) + '/' + kind(r.kind).dir + '/' + (r.err === 'empty' ? null : r.name) + ext(f.f);
      else if (r.becomes === 'main') r.to = titleFolder(t) + '/' + base(f.f);
      return r;
    });
  }
  K.rows = rows;

  /** FR-11's Dashboard count: candidates that default to an extra (a proposed main title is not one) */
  K.count = function () {
    var v = 0, n = 0;
    D.TITLES.forEach(function (t) { var c = rows(t, 'proposal').filter(function (r) { return r.becomes === 'extra'; }).length; v += c; if (c) n += 1; });
    return { videos: v, titles: n };
  };

  /* ---------------------------------------------------------------------------------------------
     The shell (as the feature-page round drew it: shipped sidebar, top bar under 980 px)
     --------------------------------------------------------------------------------------------- */
  var markN = 0;
  function mark(cls) {
    markN += 1;
    var id = 'xaMark' + markN;   /* SVG ids from a counter (PROCESS.md, trap 1) */
    return '<svg viewBox="12 20 76 76" aria-hidden="true" class="' + cls + '">' +
      '<defs><linearGradient id="' + id + '" x1="0" y1="0" x2="1" y2="1">' +
      '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
      '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + id + ')"/>' +
      '<g stroke="url(#' + id + ')" stroke-width="4.5" stroke-linecap="round" fill="none">' +
      '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
      '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>' +
      '</g></svg>';
  }
  var BURGER = '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg>';

  function sidebar(current) {
    var out = '<aside class="app-side"><div class="logo">' + mark('brand-mark') + ' Jellystructure</div>' +
      '<button class="cmdk-pill"><span>&#8981; Search&hellip;</span><span class="kbd">&#8984;K</span></button>';
    var open = false;
    D.NAV.forEach(function (n) {
      if (n.group) {
        if (open) out += '</div></div>';
        out += '<div class="nav-group"><button type="button" class="group-label group-toggle">' + n.group +
          '<span class="grp-chev">&#9662;</span></button><div class="nav-group-items">';
        open = true; return;
      }
      out += '<a class="nav' + (n.label === current ? ' active' : '') + '" href="#"><span class="l"><span class="ico"></span>' + n.label + '</span></a>';
    });
    if (open) out += '</div></div>';
    return out + '<div class="grow"></div><div class="status"><div class="row"><span class="dot ok"></span> Jellyfin</div>' +
      '<div class="row"><span class="dot ok"></span> TMDB</div><div class="row"><a href="#">Sign out</a></div></div>' +
      '<div class="theme-seg"><button>Light</button><button>Dark</button><button class="on">System</button></div></aside>';
  }
  K.shell = function (main, desk, nav, over) {
    return '<div class="shell">' + (desk ? sidebar(nav) : '') + '<div class="app-main-col">' +
      (desk ? '' : '<header class="app-topbar"><button class="burger" aria-label="Open navigation">' + BURGER + '</button><div class="tb-logo">' + mark('brand-mark') + ' Jellystructure</div></header>') +
      '<main class="app-main2 wide">' + main + '</main></div></div>' + (over || '');
  };
  K.frame = function (id, theme, w, inner, cls) {
    var el = document.createElement('div');
    el.className = 'xar-frame' + (cls ? ' ' + cls : '');
    el.id = id; el.setAttribute('data-theme', theme); el.style.width = w + 'px';
    el.innerHTML = inner;
    return el;
  };

  /* ---------------------------------------------------------------------------------------------
     FRAME 1 — the Dashboard, with FR-11's row in phase 285's grammar at the yellow level
     --------------------------------------------------------------------------------------------- */
  function ovRow(r) {
    var n = r.n !== undefined ? '<span class="ov-n"><b>' + r.n + '</b> ' + r.u + '</span>' : '';
    var act = r.open ? '<span class="ov-fix k-open">Open the item</span><a class="btn sm ghost" href="#">' + r.a + ' →</a>'
      : '<span class="ov-fix k-here">One click here</span><span class="btn sm">' + r.a + '</span>';
    return '<div class="ov-row sev-warning' + (r.mine ? ' xar-mine' : '') + '"><span class="ov-sev" title="warning"></span><div class="ov-main"><div class="ov-l"><span class="ov-dom">' + r.dom +
      '</span><a href="#">' + r.t + '</a></div><div class="ov-s">' + r.s + '</div></div>' + n + '<div class="ov-act">' + act + '</div></div>';
  }
  K.dashPage = function () {
    var c = K.count();
    var mine = { mine: true, dom: 'Files', t: 'Videos that look like extras Jellyfin can’t see',
      s: c.videos + ' videos look like extras that Jellyfin can’t see · ' + c.titles + ' titles. Viewers can’t find them until each is in a folder Jellyfin reads. Nothing moves until you apply a title.',
      n: c.videos, u: 'videos', a: 'Arrange…' };
    var rows = [D.DASH_ROWS[0], mine, D.DASH_ROWS[1]].map(ovRow).join('');
    return '<div class="pagebar"><h1>Dashboard</h1><span class="spacer"></span><button class="btn sm ghost">Browse library</button></div>' +
      '<div class="ov-chips"><button class="chip on">All · 9</button><button class="chip">Files · 4</button><button class="chip">Metadata · 3</button><button class="chip">Settings · 2</button></div>' +
      '<div class="ov-list"><section class="ov-band w-critical"><div class="ov-sh"><h3>Critical</h3><span class="ov-size">1 row</span></div>' +
      '<div class="ov-row sev-critical"><span class="ov-sev"></span><div class="ov-main"><div class="ov-l"><span class="ov-dom">Settings</span><a href="#">Backups haven’t run for 9 days</a></div><div class="ov-s">The last backup finished on Sunday.</div></div><div class="ov-act"><span class="ov-fix k-else">Change on the host</span></div></div></section>' +
      '<section class="ov-band w-warning"><div class="ov-sh"><h3>To fix</h3><span class="ov-size">3 rows</span></div>' + rows + '</section></div>';
  };

  /* ---------------------------------------------------------------------------------------------
     THE OVERVIEW — the shipped modal (music.css .mu-modal, LooseFilmsUi's shape), a card per title
     o: { edits, results, phone, at (title key the title page opened it at) }
     --------------------------------------------------------------------------------------------- */
  function seg(r, dis) {
    var opts = [['extra', 'An extra'], ['main', 'The main title'], ['leave', 'Leave it']];
    return '<span class="seg xa-seg' + (dis ? ' xa-dis' : '') + '" role="radiogroup" aria-label="' + esc(base(r.f.f)) + ' becomes">' + opts.map(function (o) {
      return '<span role="radio" aria-checked="' + (r.becomes === o[0]) + '"' + (r.becomes === o[0] ? ' class="on"' : '') + '>' + o[1] + '</span>';
    }).join('') + '</span>';
  }
  function kindSelect(r) {
    var k = kind(r.kind);
    var sel = '<select class="input xa-kind" aria-label="Kind"><option>' + k.en + '</option></select>';
    if (!r.kindOpen) return sel;
    /* a native <select>'s list is drawn by the OS and never reaches a screenshot: this is a drawn
       stand-in for Chromium's own popup, canvas only (xar-), so the frame can show it open */
    return '<span class="xar-pickwrap">' + sel.replace('xa-kind"', 'xa-kind xar-focus"') + '<span class="xar-list" aria-hidden="true">' + D.KINDS.map(function (x) {
      return '<span' + (x.id === r.kind ? ' class="on"' : '') + '>' + x.en + '</span>';
    }).join('') + '</span></span>';
  }
  function nameField(r) {
    var bad = r.err === 'bad', empty = r.err === 'empty';
    return '<span class="field xa-name' + (bad ? ' xa-bad' : '') + '"><input class="input' + (bad || empty ? ' rec-bad' : '') + '" aria-label="Name" aria-required="true"' +
      (empty ? ' placeholder="Name it as viewers should see it"' : '') + ' value="' + esc(r.name) + '"' + (bad ? ' aria-invalid="true"' : '') + '>' +
      (bad ? '<span class="rec-err">A name can’t hold / or \\ or start with a dot</span>' : '') +
      (empty ? '<span class="hint xa-req">Required</span>' : '') + '</span>';
  }
  function toLine(r) {
    if (r.refuse) return '<div class="xa-to xa-refused"><span class="badge bad">Won’t move</span> Radarr has this as the film’s file. Change it in Radarr, then open this again.</div>';
    if (r.becomes === 'leave') return '<div class="xa-to xa-left">Stays where it is. It isn’t proposed again unless the file changes.</div>';
    if (r.becomes === 'main') {
      var same = r.to === r.path;
      return '<div class="xa-to"><span class="xa-arrow" aria-hidden="true">→</span>' + (same ? '<span>Stays where it is, as the title Jellyfin shows.</span>' : '<code>' + esc(r.to) + '</code>') + '</div>';
    }
    var to = r.err === 'empty' ? esc(r.to).replace('null', '<span class="xa-gap">name</span>')
      : r.err === 'bad' ? esc(r.to.slice(0, r.to.length - r.name.length - ext(r.f.f).length)) + '<span class="xa-gap xa-gapbad">' + esc(r.name) + '</span>' + ext(r.f.f) : esc(r.to);
    return '<div class="xa-to"><span class="xa-arrow" aria-hidden="true">→</span><code>' + to + '</code></div>';
  }
  function fileCell(r) {
    return '<div class="xa-file"><code class="xa-path">' + wb(r.path) + '</code><div class="xa-meta">' + r.min + ' min · ' + r.size + '</div>' +
      '<div class="xa-sig">' + r.sig.map(function (s) { return '<span class="badge flat">' + esc(s.t) + '</span>'; }).join('') + '</div></div>';
  }
  function rowHtml(r) {
    var tick = '<input type="checkbox" class="xa-tick"' + (r.refuse ? ' disabled' : ' checked') + ' aria-label="Include ' + esc(base(r.f.f)) + '">';
    var ctl;
    if (r.refuse) ctl = '<div class="xa-ctl xa-ctl-off">' + seg(r, true) + '</div>';
    else if (r.becomes === 'extra') ctl = '<div class="xa-ctl">' + seg(r) + kindSelect(r) + nameField(r) + '</div>';
    else ctl = '<div class="xa-ctl">' + seg(r) + '</div>';
    return '<div class="xa-row' + (r.refuse ? ' xa-r-refused' : '') + (r.becomes === 'leave' ? ' xa-r-left' : '') + '">' + tick + fileCell(r) + ctl + toLine(r) + '</div>';
  }

  function titleHead(t, extra) {
    var nm = t.artist ? esc(t.artist) + ' <span class="xa-sep">·</span> ' : '';
    return '<div class="xa-th"><h4>' + nm + esc(t.name) + (t.year ? ' <span class="muted">(' + t.year + ')</span>' : '') + '</h4>' +
      '<span class="badge flat">' + t.libLabel + '</span>' + (extra || '') + '<span class="spacer"></span><code class="xa-folder">' + esc(t.folder) + '/</code></div>';
  }

  /* the title's other videos, as context: what is the title, what is another title's */
  function contextLines(t) {
    var out = '';
    t.files.forEach(function (f) {
      if (f.role === 'title') {
        var moves = t.sharedFolder;
        out += '<div class="xa-ctx"><span class="badge info">The title</span><code>' + esc(f.f) + '</code><span class="xa-meta">' + f.min + ' min</span>' +
          (moves ? '<span class="xa-arrow" aria-hidden="true">→</span><code>' + esc(t.ownFolder + '/' + f.f) + '</code>' : '<span class="xa-meta">stays where it is</span>') + '</div>';
      }
      if (f.role === 'other') out += '<div class="xa-ctx xa-other"><span class="badge flat">Another title</span><code>' + esc(f.f) + '</code><span class="xa-meta">' + f.min + ' min · not touched</span></div>';
    });
    if (t.sharedFolder) out += '<div class="xa-why"><span class="dot info"></span>This folder holds two concerts, and Jellyfin reads extras only from a title’s own folder, so <b>' + esc(t.name) + '</b> moves into <code>' + esc(t.ownFolder) + '/</code> with them.</div>';
    if (t.proposed) out += '<div class="xa-why"><span class="dot info"></span>Jellyfin has no title here yet. The longest video is proposed as the title; change it on its row.</div>';
    return out;
  }

  function owner(t) {
    if (!t.owners) return '';
    return '<label class="xa-owner"><span class="tiny muted">These belong to</span><select class="input xa-kind" aria-label="Which title these belong to">' +
      '<option>' + esc(t.name) + '</option></select><span class="badge warn">proposed</span></label>';
  }

  function foot(t, rs, res) {
    var tick = rs.filter(function (r) { return !r.refuse; });
    var moving = tick.filter(function (r) { return r.becomes === 'extra' || (r.becomes === 'main' && r.to !== r.path); }).length + (t.sharedFolder ? 1 : 0);
    var left = tick.filter(function (r) { return r.becomes === 'leave'; }).length;
    var empty = tick.filter(function (r) { return r.err === 'empty'; }).length;
    var bad = tick.filter(function (r) { return r.err === 'bad'; }).length;
    var parts = [];
    if (moving) parts.push(moving + (moving === 1 ? ' file moves' : ' files move') + ' on the same disk');
    else parts.push('Nothing moves');
    if (left) parts.push(left + ' left as ' + (left === 1 ? 'it is' : 'they are'));
    var why = empty ? (empty === 1 ? 'Name the video to apply' : 'Name both videos to apply') : bad ? 'Fix the name to apply' : '';
    if (res && res.state === 'moved') return '<div class="xa-tf"><span class="tiny muted">Undo is in the title’s History.</span><span class="spacer"></span><a class="btn sm ghost" href="#">History →</a></div>';
    if (res && res.state === 'partial') return '<div class="xa-tf"><span class="tiny muted">Undo is in the title’s History.</span><span class="spacer"></span><a class="btn sm ghost" href="#">History →</a></div>';
    return '<div class="xa-tf"><span class="tiny muted">' + parts.join(' · ') + '. Nothing is copied.</span><span class="spacer"></span>' +
      (why ? '<span class="tiny xa-whynot" id="why-' + t.key + '">' + why + '</span>' : '') +
      '<button class="btn primary" type="button"' + (why ? ' disabled aria-describedby="why-' + t.key + '"' : '') + '>Apply</button></div>';
  }

  function resultBlock(t, rs, res) {
    if (!res) return '';
    if (res.state === 'moved') {
      return '<div class="xa-res xa-ok"><span class="badge ok">Moved</span><span>Jellyfin lists both as extras of this film.</span></div>' +
        '<div class="xa-steps">' + rs.filter(function (r) { return !r.refuse; }).map(function (r) { return '<div><span class="xa-y">✓</span><code>' + esc(base(r.f.f)) + '</code> → <code>' + esc(r.to.replace(titleFolder(t) + '/', '')) + '</code></div>'; }).join('') + '</div>';
    }
    if (res.state === 'partial') {
      return '<div class="xa-res xa-part"><span class="badge warn">Partly done</span><span>Every file is in its new place. Jellyfin hasn’t found <b>Backstage</b> in its new place yet.</span></div>' +
        '<div class="xa-steps"><div><span class="xa-y">✓</span>the concert → <code>' + esc(t.ownFolder) + '/</code></div>' +
        rs.map(function (r) { var miss = base(r.f.f) === res.missing; return '<div' + (miss ? ' class="xa-miss"' : '') + '><span class="' + (miss ? 'xa-q' : 'xa-y') + '">' + (miss ? '…' : '✓') + '</span><code>' + esc(base(r.f.f)) + '</code> → <code>' + esc(r.to.replace(titleFolder(t) + '/', '')) + '</code>' + (miss ? ' <span class="xa-missw">Jellyfin hasn’t found it in its new place yet</span>' : '') + '</div>'; }).join('') + '</div>';
    }
    return '<div class="xa-res xa-stop"><span class="badge bad">Stopped</span><span>Nothing moved: someone started playing <code>' + esc(res.at) + '</code> at 21:04. Apply again when it has stopped.</span></div>';
  }

  function titleCard(t, o) {
    var rs = rows(t, o.edits);
    var res = o.results && D.RESULTS[t.key];
    var done = res && (res.state === 'moved' || res.state === 'partial');
    var body;
    if (done) {
      var still = rs.filter(function (r) { return r.refuse; });
      body = resultBlock(t, rs, res) + (still.length ? '<div class="xa-rows">' + still.map(rowHtml).join('') + '</div>' : '');
    } else {
      body = (res ? resultBlock(t, rs, res) : '') + contextLines(t) + '<div class="xa-rows">' + rs.map(rowHtml).join('') + '</div>';
    }
    return '<section class="xa-t' + (o.at === t.key ? ' xa-at' : '') + '">' + titleHead(t, done ? '' : owner(t)) + body + foot(t, rs, res) + '</section>';
  }

  K.overview = function (o) {
    o = o || {};
    var c = K.count();
    var cards = D.TITLES.map(function (t) { return titleCard(t, o); }).join('');
    return '<div class="mu-modal xa-modal on" role="dialog" aria-labelledby="xa-h"><div class="card xa">' +
      '<div class="xa-mh"><h3 id="xa-h">Videos that look like extras</h3><span class="spacer"></span><span class="btn ghost sm" role="button">Close</span></div>' +
      '<p>' + c.videos + ' videos sit where Jellyfin doesn’t look for extras, so viewers can’t find them. Choose what each one becomes, name it as viewers should see it, then apply each title on its own. ' +
      'A move renames the file on the same disk: torrents keep seeding, Radarr keeps its file, watch history comes along. ' + (o.results ? 'Each title says below what its Apply did.</p>' : '<b>Nothing has been changed yet.</b></p>') +
      cards + '</div></div>';
  };

  /* ---------------------------------------------------------------------------------------------
     DIRECTION B — one table (owner decision 334abeb8), the follow-up pass.
     Five columns, no tick: File · Becomes · Kind · Name · Goes to. Each title is its own <tbody>:
       header row  — the title, its library, *these belong to*, and its folder (→ its own folder)
       context     — the title's own video and another title's, as read-only rows of the table
       why         — the folder-of-its-own line, full width, right under the title's own video
       candidates  — a refused row merges Becomes…Goes to into one cell: the refusal and its reason
       foot        — what Apply will do, the disabled reason, Apply: right under the title's last row
     At 640 px and under the same table reflows: every row a block, the cells stacked (xa-round.css).
     --------------------------------------------------------------------------------------------- */
  function rel(t, to) { return to.indexOf(titleFolder(t) + '/') === 0 ? to.slice(titleFolder(t).length + 1) : to; }
  function relTo(r) {
    var t = r.t, k = kind(r.kind).dir + '/';
    if (r.err === 'empty') return esc(k) + '<span class="xa-gap">name</span>' + ext(r.f.f);
    if (r.err === 'bad') return esc(k) + '<span class="xa-gap xa-gapbad">' + esc(r.name) + '</span>' + ext(r.f.f);
    return wb(rel(t, r.to));
  }
  function bFile(r) {
    /* the title's folder is on its header row, so a row names the file inside it */
    return '<td class="xb-file" data-l="File"><div class="xa-file"><code class="xa-path">' + wb(r.f.f) + '</code><div class="xa-meta">' + r.min + ' min · ' + r.size + '</div>' +
      '<div class="xa-sig">' + r.sig.map(function (x) { return '<span class="badge flat">' + esc(x.t) + '</span>'; }).join('') + '</div></div></td>';
  }
  function bRow(r) {
    if (r.refuse) return '<tr class="xb-r xb-refused">' + bFile(r) + '<td colspan="4" class="xb-why-cell"><span class="badge bad">Won’t move</span>' +
      '<span>Radarr has this as the film’s file. Change it in Radarr, then open this again.</span></td></tr>';
    var cells = '<td class="xb-seg">' + seg(r) + '</td>';
    if (r.becomes === 'extra') {
      cells += '<td data-l="Kind">' + kindSelect(r) + '</td><td data-l="Name">' + nameField(r) + '</td>' +
        '<td class="xb-to" data-l="Goes to"><span class="xa-arrow" aria-hidden="true">→</span><code>…/' + relTo(r) + '</code></td>';
    } else if (r.becomes === 'leave') {
      cells += '<td colspan="3" class="xb-line xa-left">Stays where it is. It isn’t proposed again unless the file changes.</td>';
    } else {
      cells += '<td colspan="3" class="xb-line">' + (r.to === r.path ? 'Stays where it is, as the title Jellyfin shows.' :
        '<span class="xa-arrow" aria-hidden="true">→</span><code>' + wb(r.to) + '</code>') + '</td>';
    }
    return '<tr class="xb-r' + (r.becomes === 'leave' ? ' xb-left' : '') + '">' + bFile(r) + cells + '</tr>';
  }
  function bDone(r, mark, note) {
    return '<tr class="xb-r xb-done">' + bFile(r) + '<td class="xb-line xb-was">' + (r.becomes === 'extra' ? kind(r.kind).en : 'The title') + '</td><td colspan="3" class="xb-line"><span class="' + (mark === '…' ? 'xa-q' : 'xa-y') + '" aria-hidden="true">' + mark + '</span>' +
      '<code>…/' + wb(rel(r.t, r.to)) + '</code>' + (note ? ' <span class="xa-missw">' + note + '</span>' : '') + '</td></tr>';
  }
  function bContext(t, moved) {
    var out = '';
    t.files.forEach(function (f) {
      if (f.role === 'title') {
        var moves = t.sharedFolder;
        out += '<tr class="xb-ctx"><td class="xb-file" data-l="File"><div class="xa-file"><code class="xa-path">' + wb(f.f) + '</code><div class="xa-meta">' + f.min + ' min</div></div></td>' +
          '<td><span class="badge info">The title</span></td><td colspan="3" class="xb-line">' +
          (moves ? '<span class="' + (moved ? 'xa-y' : 'xa-arrow') + '" aria-hidden="true">' + (moved ? '✓' : '→') + '</span><code>' + wb(t.ownFolder + '/' + f.f) + '</code>' : 'Stays where it is.') + '</td></tr>';
        if (moves && !moved) out += '<tr class="xb-note"><td colspan="5"><div class="xa-why"><span class="dot info"></span>This folder holds two concerts, and Jellyfin reads extras only from a title’s own folder, so <b>' +
          esc(t.name) + '</b> moves into <code>' + esc(t.ownFolder) + '/</code> with them.</div></td></tr>';
      }
      if (f.role === 'other') out += '<tr class="xb-ctx xa-other"><td class="xb-file" data-l="File"><div class="xa-file"><code class="xa-path">' + wb(f.f) + '</code><div class="xa-meta">' + f.min + ' min</div></div></td>' +
        '<td><span class="badge flat">Another title</span></td><td colspan="3" class="xb-line">Not touched.</td></tr>';
    });
    if (t.proposed && !moved) out += '<tr class="xb-note"><td colspan="5"><div class="xa-why"><span class="dot info"></span>Jellyfin has no title here yet. The longest video is proposed as the title; change it on its row.</div></td></tr>';
    return out;
  }
  function bHead(t, res) {
    var nm = t.artist ? esc(t.artist) + ' <span class="xa-sep">·</span> ' : '';
    var folder = t.sharedFolder && !(res && res.state !== 'stopped') ? '<code class="xa-folder">' + esc(t.folder) + '/ <span aria-hidden="true">→</span> ' + esc(t.ownFolder) + '/</code>'
      : '<code class="xa-folder">' + esc(titleFolder(t)) + '/</code>';
    return '<tr class="xb-g"><th colspan="5" scope="rowgroup"><div class="xa-th"><h4>' + nm + esc(t.name) + (t.year ? ' <span class="muted">(' + t.year + ')</span>' : '') + '</h4>' +
      '<span class="badge flat">' + t.libLabel + '</span>' + (res && res.state !== 'stopped' ? '' : owner(t)) + '<span class="spacer"></span>' + folder + '</div></th></tr>';
  }
  function bFoot(t, rs, res) {
    var f = foot(t, rs, res && res.state !== 'stopped' ? res : null);
    if (res && res.state === 'partial') f = f.replace('<a class="btn sm ghost"', '<button class="btn sm" type="button">Check again</button><a class="btn sm ghost"');
    return '<tr class="xb-f"><td colspan="5">' + f + '</td></tr>';
  }
  function bResult(t, res) {
    if (!res) return '';
    return '<tr class="xb-note xb-res"><td colspan="5">' + (res.state === 'moved' ? '<div class="xa-res xa-ok"><span class="badge ok">Moved</span><span>Jellyfin lists both as extras of this film.</span></div>'
      : res.state === 'partial' ? '<div class="xa-res xa-part"><span class="badge warn">Partly done</span><span>Every file is in its new place. Jellyfin hasn’t found <b>Backstage</b> in its new place yet.</span></div>'
      : '<div class="xa-res xa-stop"><span class="badge bad">Stopped</span><span>Nothing moved: someone started playing <code>' + esc(res.at) + '</code> at 21:04. Apply again when it has stopped.</span></div>') + '</td></tr>';
  }
  function bTitle(t, o) {
    var rs = rows(t, o.edits), res = o.results && D.RESULTS[t.key];
    var done = res && (res.state === 'moved' || res.state === 'partial');
    var body = bHead(t, res) + bResult(t, res);
    if (done) {
      body += bContext(t, true) + rs.map(function (r) {
        if (r.refuse) return bRow(r);
        var miss = base(r.f.f) === res.missing;
        return bDone(r, miss ? '…' : '✓', miss ? 'Jellyfin hasn’t found it in its new place yet' : '');
      }).join('');
    } else {
      body += bContext(t, false) + rs.map(bRow).join('');
    }
    return '<tbody class="xb-t">' + body + bFoot(t, rs, res) + '</tbody>';
  }
  K.table = function (o) {
    o = o || {};
    var c = K.count();
    return '<div class="mu-modal xa-modal xb-modal on" role="dialog" aria-labelledby="xa-h"><div class="card xa">' +
      '<div class="xa-mh"><h3 id="xa-h">Videos that look like extras</h3><span class="spacer"></span><span class="btn ghost sm" role="button">Close</span></div>' +
      '<p>' + c.videos + ' videos sit where Jellyfin doesn’t look for extras, so viewers can’t find them. Choose what each one becomes, name it as viewers should see it, then apply each title on its own. ' +
      'A move renames the file on the same disk: torrents keep seeding, Radarr keeps its file, watch history comes along. ' + (o.results ? 'Each title says below what its Apply did.</p>' : '<b>Nothing has been changed yet.</b></p>') +
      '<table class="wf-table xb"><colgroup><col class="xb-c-file"><col class="xb-c-seg"><col class="xb-c-kind"><col class="xb-c-name"><col class="xb-c-to"></colgroup>' +
      '<thead><tr><th scope="col">File</th><th scope="col">Becomes</th><th scope="col">Kind</th><th scope="col">Name</th><th scope="col">Goes to</th></tr></thead>' +
      D.TITLES.map(function (t) { return bTitle(t, o); }).join('') + '</table></div></div>';
  };


  /* ---------------------------------------------------------------------------------------------
     FRAME 5 — the admin title page's Extras card (FR-9: existing classes only, no new CSS)
     --------------------------------------------------------------------------------------------- */
  K.titlePage = function (variant) {
    var listed = variant === 'listed';
    var n = listed ? 1 : 3;
    var line = '<div class="row center" style="gap:9px;margin-top:' + (listed ? '14' : '2') + 'px;flex-wrap:wrap"><span class="dot warn"></span><span class="tiny">' + n + (n === 1 ? ' video beside this film looks like an extra' : ' videos beside this film look like extras') +
      '</span><span class="tiny muted">·</span><span class="btn sm">Arrange…</span></div>';
    var table = listed ? '<table class="wf-table" style="font-size:.84rem"><thead><tr><th>Name</th><th>Kind</th><th>Runtime</th><th>File</th></tr></thead><tbody>' +
      '<tr><td>Making of</td><td>Behind the scenes</td><td class="num">24 min</td><td><code>behind the scenes/Making of.mkv</code></td></tr>' +
      '<tr><td>trailer final</td><td>Trailer</td><td class="num">2 min</td><td><code>trailers/trailer final.mp4</code></td></tr></tbody></table>'
      : '<div class="tiny muted">Jellyfin lists no extras for this film.</div>';
    var extras = '<div class="card" id="extras-card" style="margin-top:16px;"><div class="row center"><h4 style="margin:0;">Extras</h4>' +
      '<span class="badge flat" style="margin-left:8px;">from Jellyfin</span><span class="spacer"></span><span class="tiny muted">shown as Extras in Ravilo</span></div>' +
      '<hr class="dash" style="margin:10px 0 14px;">' + table + line + '</div>';
    var trailer = '<div class="card" id="trailer-card" style="margin-top:16px;"><div class="row center"><h4 style="margin:0;">Trailer</h4><span class="badge info" style="margin-left:8px;">from TMDB</span>' +
      '<span class="spacer"></span><span class="tiny muted">TMDB <b>videos</b> → shown as ▷ Trailer in Ravilo</span></div><hr class="dash" style="margin:10px 0 14px;">' +
      '<div class="row" style="gap:16px;align-items:flex-start;"><span class="tr-thumb xar-thumb"><span class="tr-play">▶</span></span><div style="flex:1;min-width:0;">' +
      '<div class="row center" style="gap:9px;"><b>Official Trailer</b><span class="tr-src yt">YouTube</span></div><div class="pill-row" style="margin-top:11px;">' +
      '<span class="btn sm">▷ Preview ↗</span><span class="btn sm ghost">Re-fetch from TMDB</span><span class="btn sm ghost">Clear</span></div>' +
      '<div class="mono tiny muted" style="margin-top:9px;">youtube · xa0000demo</div></div></div></div>';
    return '<a class="tiny muted" href="#">← Films</a><div class="pagebar" style="margin-top:6px"><h1>The Glass Harbour <span class="muted" style="font-weight:400">(2021)</span></h1><span class="spacer"></span><span class="btn sm ghost">Open in Jellyfin ↗</span></div>' +
      '<div class="tabs2"><span class="on">Overview</span><span>Metadata</span><span>Artwork</span><span>Versions</span><span>History</span></div>' +
      '<div class="xar-tp">' + trailer + extras + '</div>';
  };

  global.XAKit = K;
}(window));
