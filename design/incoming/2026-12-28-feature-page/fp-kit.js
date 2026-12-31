/* ==============================================================================================
   fp-kit.js — the builders every frame of the *feature page* round is drawn from.

   The markup around the page is the SHIPPED markup: Shell.kt's sidebar and top bar, Activity.kt's
   `.pfx` host, `.pagebar`, `.page-sub` and `.seg`, ActivityLive.kt's run card, `.lane`, `.prog`,
   `.logbox`, `.pf-offline`, `.pf-stale` and its `button()` (a live `.btn.sm`, or `.rr-wrap` +
   `.btn.sm.dis` with its reason), and Shell.kt's dock. The page itself is new and every new class
   is `fpg-*`, under `.pfx`, in fp-round.css § 2 — written to be promoted as it stands.

   No builder computes a value. Every count, percentage, "and N more", speed and ETA is read out of
   fp-data.js as the string the server would send. A direction is a LAYOUT of the same five blocks:
   the blocks do not know which direction they are in.
   ============================================================================================== */
(function (global) {
  'use strict';

  var D = global.FPD;

  /* SVG ids from a counter (PROCESS.md, trap 1). */
  var gradN = 0;
  function mark(cls) {
    gradN += 1;
    var id = 'fpMark' + gradN;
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

  function topbar() {
    return '<header class="app-topbar"><button class="burger" aria-label="Open navigation">' + BURGER +
      '</button><div class="tb-logo">' + mark('brand-mark') + ' Jellystructure</div></header>';
  }

  function sidebar(current) {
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
      out += '<a class="nav' + (n.label === current ? ' active' : '') + '" href="#"><span class="l"><span class="ico"></span>' +
        n.label + '</span></a>';
    });
    if (open) out += '</div></div>';
    return out + '<div class="grow"></div><div class="status">' +
      '<div class="row"><span class="dot ok"></span> Jellyfin</div>' +
      '<div class="row"><span class="dot ok"></span> TMDB</div>' +
      '<div class="row"><a href="#">Sign out</a></div></div>' +
      '<div class="theme-seg"><button>Light</button><button>Dark</button><button class="on">System</button></div></aside>';
  }

  /** The shell around a page. Activity stays lit for the feature page: it is `#/activity?feature=`. */
  function shell(main, desk, navCurrent, after) {
    return '<div class="shell">' + (desk ? sidebar(navCurrent || 'Activity') : '') +
      '<div class="app-main-col">' + (desk ? '' : topbar()) +
      '<main class="app-main2 wide">' + main + '</main></div></div>' + (after || '');
  }

  function frame(id, theme, w, inner, cls) {
    var el = document.createElement('div');
    el.className = 'fpr-frame' + (cls ? ' ' + cls : '');
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = w + 'px';
    el.innerHTML = inner;
    return el;
  }

  /* ---------------------------------------------------------------------------------------------
     The vocabulary
     --------------------------------------------------------------------------------------------- */
  function badge(kind, text) { return '<span class="badge ' + kind + '">' + text + '</span>'; }

  /* ActivityLive.kt's button(): live, or shown-disabled with its reason (FR-11). `o.pop` draws the
     reason open as the desktop popover; `o.line` is drawn by the caller as the phone's line. */
  function btn(label, o) {
    o = o || {};
    var cls = 'btn sm' + (o.primary ? ' primary' : '') + (o.ghost ? ' ghost' : '') + (o.bad ? ' bad' : '');
    if (!o.dis) return '<span class="' + cls + '" role="button" tabindex="0">' + label + '</span>';
    return '<span class="rr-wrap"><span class="' + cls + ' dis" role="button" tabindex="0" aria-disabled="true">' + label +
      '</span>' + (o.pop ? '<span class="pf-pop">' + o.why + '</span>' : '') + '</span>';
  }

  /* The door. A link, not a button: it navigates, and it must not add a button's weight to Now. */
  function door(label) {
    return '<a class="fpg-open" href="#">' + (label || 'Open') + '<span aria-hidden="true">&nbsp;›</span></a>';
  }

  /* ---------------------------------------------------------------------------------------------
     THE FIVE BLOCKS
     o: { off(line): socket down, phone, popRetry, whyLine }
     --------------------------------------------------------------------------------------------- */

  function header(p, o) {
    var chip = o.offline ? badge('flat', 'last seen ' + D.CHIP[p.state][1].toLowerCase()) : badge(D.CHIP[p.state][0], D.CHIP[p.state][1]);
    var whyLine = '';
    var acts = p.controls.map(function (c) {
      if (c.link) return '<a class="fpg-set" href="#">' + c.link + '</a>';
      var dis = o.offline || !!c.why;
      var why = o.offline ? D.OFFLINE.why : c.why;
      if (dis && o.whyLine && !whyLine) whyLine = '<div class="pf-why-line tiny muted fpg-why">' + why + '</div>';
      return btn(c.l, { dis: dis, why: why });
    }).join('');
    var sub = p.does + (p.inRun ? ' <span class="fpg-inrun">' + (o.offline ? D.OFFLINE.runAge : p.inRun) + '</span>' : '');
    return '<a class="fpg-back" href="#">← Activity</a>' +
      '<div class="pagebar fpg-bar"><h1>' + p.name + '</h1>' + chip + '<span class="spacer"></span>' +
      '<span class="fpg-acts">' + acts + '</span></div>' + whyLine +
      '<p class="page-sub fpg-sub">' + sub + '</p>';
  }

  function nowBlock(p, o) {
    var stale = o.offline ? ' pf-stale' : '';
    if (p.hold) {
      var h = p.hold;
      return '<section class="card fpg-now fpg-hold' + stale + '"><div class="fpg-k">Now</div>' +
        '<div class="fpg-item">' + h.line + '</div>' +
        '<div class="fpg-say">' + h.say + '</div>' +
        '<div class="fpg-meta"><span>' + h.count + '</span></div></section>';
    }
    if (p.idle) {
      return '<section class="card fpg-now fpg-quiet' + stale + '">' +
        '<dl class="fpg-kv">' + p.idle.map(function (kv) { return '<div><dt>' + kv[0] + '</dt><dd>' + kv[1] + '</dd></div>'; }).join('') +
        '</dl></section>';
    }
    if (p.offNote) {
      return '<section class="card pf-hi fpg-offnote">' + p.offNote + '</section>';
    }
    var n = p.now;
    if (!n) return '';
    var meta = ['<span>' + n.count + '</span>'];
    if (n.speed) meta.push('<span>' + n.speed.v + '</span>');
    if (n.eta) meta.push('<span class="fpg-eta">' + n.eta.v + '</span>');
    return '<section class="card fpg-now' + stale + '">' +
      '<div class="fpg-k">Now' + (n.part ? ' · ' + n.part : '') + '</div>' +
      '<div class="fpg-item">' + n.item + (n.by ? '<span class="fpg-by"> — ' + n.by + '</span>' : '') + '</div>' +
      (n.sub ? '<div class="fpg-say">' + n.sub + '</div>' : '') +
      '<div class="prog fpg-prog"><i style="width:' + n.pct + '%"></i></div>' +
      '<div class="fpg-meta">' + meta.join('') + '</div></section>';
  }

  var MK = { done: '✓', running: '', waiting: '', skipped: '–', blocked: '!' };
  function partsBlock(p, o) {
    if (!p.parts || !p.parts.length) return '';
    var stale = o.offline ? ' pf-stale' : '';
    var rows = p.parts.map(function (r) {
      var say = r.st === 'waiting' && !r.say ? 'Waiting' : (r.say || '');
      var right = r.count ? '<div class="fpg-pc">' + r.count + '</div>' : '<div class="fpg-pc"></div>';
      var bar = r.st === 'running' ? '<div class="prog"><i style="width:' + r.pct + '%"></i></div>' : '';
      return '<div class="fpg-part st-' + r.st + '"><span class="fpg-mk">' + MK[r.st] + '</span>' +
        '<div class="fpg-pn"><div class="n">' + r.n + '</div>' + (say ? '<div class="s">' + say +
        (r.link ? ' <a href="#">' + r.link + '</a>' : '') + '</div>' : '') + bar + '</div>' + right + '</div>';
    }).join('');
    return '<section class="card fpg-card' + stale + '"><div class="fpg-h"><h3>Parts</h3>' +
      (p.partsHead ? '<span class="fpg-hn">' + p.partsHead + '</span>' : '') + '</div>' +
      '<div class="fpg-parts">' + rows + '</div></section>';
  }

  function cap(list, o) { return o.phone && list.length > 3 ? list.slice(0, 3) : list; }

  function waitFailBlock(p, o) {
    var failed = p.failed || [], waiting = p.waiting || [];
    if (!failed.length && !waiting.length) return '';
    var stale = o.offline ? ' pf-stale' : '';
    var out = '';
    if (failed.length) {
      out += '<div class="fpg-h"><h3>' + p.failedHead + '</h3></div><div class="fpg-list">' +
        cap(failed, o).map(function (f, i) {
          var dis = o.offline;
          return '<div class="fpg-row fpg-fail"><div class="fpg-rt"><div class="fpg-it">' + f.item +
            '<span class="fpg-by"><span class="fpg-sep"> · </span>' + f.by + '</span></div><div class="fpg-err">' + f.err +
            ' <span class="fpg-when">' + f.when + '</span></div></div><div class="fpg-ra">' +
            btn('Retry', { dis: dis, why: D.OFFLINE.why, pop: dis && o.popRetry && i === 0 && !o.whyUnder }) + '</div>' +
            /* FR-9.4: in the narrow pane the reason opens as a line under its row, not a popover over the next */
            (dis && o.popRetry && i === 0 && o.whyUnder ? '<div class="pf-why-line tiny muted" role="status">' + D.OFFLINE.why + '</div>' : '') +
            '</div>';
        }).join('') + '</div>' +
        (o.phone && failed.length > 3 ? '<a class="fpg-all" href="#">Show all</a>' : '');
    }
    if (waiting.length) {
      out += '<div class="fpg-h' + (failed.length ? ' fpg-h2' : '') + '"><h3>' + p.waitHead + '</h3></div><div class="fpg-list">' +
        cap(waiting, o).map(function (w) {
          var c = p.cancelWaiting ? btn('Cancel', { ghost: true, dis: o.offline, why: D.OFFLINE.why }) : '';
          return '<div class="fpg-row' + (c ? '' : ' no-act') + '"><div class="fpg-rt"><div class="fpg-it">' + w.g +
            (w.by ? '<span class="fpg-by"><span class="fpg-sep"> · </span>' + w.by + '</span>' : '') + '</div></div>' +
            '<div class="fpg-rn">' + w.n + '</div><div class="fpg-ra">' + c + '</div></div>';
        }).join('') + '</div>' +
        (p.more && !(o.phone && waiting.length > 3) ? '<div class="fpg-more">' + p.more + '</div>' : '') +
        (o.phone && waiting.length > 3 ? '<a class="fpg-all" href="#">Show all</a>' : '');
    }
    return '<section class="card fpg-card' + stale + '">' + out + '</section>';
  }

  function logBlock(p, o) {
    if (p.logLink) return '<p class="fpg-loglink">' + p.logLink + '</p>';
    if (!p.log || !p.log.length) return '';
    var lines = o.phone ? p.log.slice(-4) : p.log;
    var rows = lines.map(function (l) {
      return '<div' + (l[3] === 'warn' ? ' class="fpg-lw"' : '') + '><span class="run">' + l[0] + '</span> ' +
        (l[1] ? '<b>' + l[1] + '</b> · ' : '') + l[2] + '</div>';
    }).join('');
    return '<section class="card fpg-card' + (o.offline ? ' pf-stale' : '') + '"><div class="row center fpg-logh">' +
      '<h3>This run’s log</h3><span class="spacer"></span>' +
      '<label class="fpg-eo"><span class="toggle"></span> Errors only</label></div>' +
      '<div class="logbox">' + rows + '</div>' +
      (o.phone && p.log.length > 4 ? '<a class="fpg-all" href="#">Show all</a>' : '') + '</section>';
  }

  /* ---------------------------------------------------------------------------------------------
     THE TWO DIRECTIONS — the same blocks, two layouts
     --------------------------------------------------------------------------------------------- */
  function featurePage(id, dir, o) {
    o = o || {};
    var p = D.PAGES[id];
    var off = o.offline ? '<div class="pf-offline"><span>◴</span><div>' + D.OFFLINE.banner + '</div></div>' : '';
    /* FR-9.4: on the page a row's reason is always a line under its row: a popover covered the next row */
    if (dir === 'panes') o.whyUnder = true;
    var head = header(p, o);
    var now = nowBlock(p, o), parts = partsBlock(p, o), wf = waitFailBlock(p, o), log = logBlock(p, o);
    var body;
    /* FR-9 (DEB-11745): two panes only for a feature with a Parts block that is neither idle nor off; at
       640 px and below processing.css drops the same DOM to one track, so the phone frames get panes markup. */
    if (dir === 'panes' && parts && p.state !== 'idle' && p.state !== 'off') {
      body = '<div class="fpg-panes"><div class="fpg-pl">' + now + parts + '</div><div class="fpg-pr">' + wf + log + '</div></div>';
    } else {
      body = '<div class="fpg-col">' + now + parts + wf + log + '</div>';
    }
    return '<div class="pfx fpg' + (p.state === 'off' ? ' fpg-isoff' : '') + '">' + off + head + body + '</div>';
  }

  /* ---------------------------------------------------------------------------------------------
     NOW with the doors (act-now / act-now-phone), Schedule with the doors, the dock, and the
     rejected drawer.
     --------------------------------------------------------------------------------------------- */
  function seg(on) {
    return '<span class="seg viewseg"><span' + (on === 'now' ? ' class="on"' : '') + '>Now</span><span' +
      (on === 'schedule' ? ' class="on"' : '') + '>Schedule</span><span>History</span></span>';
  }
  function actHead(on, sub) {
    return '<div class="pagebar"><h1>Activity</h1><span class="spacer"></span>' + seg(on) + '</div>' +
      '<p class="page-sub">' + sub + '</p>';
  }
  var NOW_SUB = 'What is running now, and what is waiting to be read. Every feature’s schedule — including the ones that run inside the run and have nothing waiting — is on <a href="#">Schedule</a>.';

  function runCard(doors) {
    var lines = D.NOW.runLines.map(function (l) {
      var s = l.hold ? badge('warn', 'Holding') + ' ' + l.s : l.chip ? l.s + ' · ' + badge('info', l.chip) : l.s;
      return '<div class="lane' + (doors ? ' fpg-dl' : '') + '"><div class="dot ' + l.dot + '"></div><div><div class="t">' + l.name +
        '</div><div class="s">' + s + '</div></div>' + (doors ? '<div class="acts">' + door() + '</div>' : '<div></div>') + '</div>';
    }).join('');
    return '<div class="card" style="margin-bottom:16px"><div class="row center" style="margin-bottom:12px">' +
      '<div class="fill"><div style="font-weight:600;font-size:1.02rem">' + D.RUN.title + '</div>' +
      '<div class="tiny muted" style="margin-top:3px">' + D.RUN.sub + '</div></div>' + badge('warn', 'Running') +
      '<span style="display:inline-flex;gap:8px;margin-left:10px">' + btn('Cancel run') + '</span></div>' +
      '<div class="pf-queued">' + lines + '</div></div>';
  }

  function queuedLane(q, doors, drawer) {
    var s = q.hold ? badge('warn', 'Holding') + ' ' + q.s : q.s;
    var prog = q.pct ? '<div class="prog"><i style="width:' + q.pct + '%"></i></div>' : '';
    var acts = btn('Run now', { dis: !!q.run, why: q.run }) + btn('Empty', { dis: !q.empty, why: q.emptyWhy });
    return '<div class="lane' + (drawer ? ' fpg-open-lane' : '') + '"><div class="dot ' + q.dot + '"></div><div><div class="t">' + q.name +
      '</div><div class="s">' + s + '</div>' + prog + '</div><div class="acts">' + acts +
      (doors ? door() : '') + (drawer !== undefined ? '<span class="fpg-chev" aria-hidden="true">' + (drawer ? '⌃' : '⌄') + '</span>' : '') +
      '</div>' + (drawer || '') + '</div>';
  }

  function queuedCard(doors, drawerFor, phone) {
    var lanes = D.NOW.queued.map(function (q) {
      return queuedLane(q, doors, drawerFor === undefined ? undefined : (q.id === drawerFor ? drawer(phone) : ''));
    }).join('');
    return '<div class="card" style="margin-bottom:16px"><h3 style="font-size:1.05rem">Queued work</h3>' +
      '<div class="tiny muted" style="margin-bottom:6px">The four features that queue work, and what is waiting for each. <i>Empty</i> clears only that feature’s waiting work. A feature that is holding is waiting for a TV, not stuck.</div>' +
      '<div class="pf-queued">' + lanes + '</div></div>';
  }

  function restOfNow() {
    return '<div class="card" style="margin-bottom:14px;"><div class="row center"><h4 style="margin:0;">Outbound pacing</h4></div>' +
      '<div class="tiny muted" style="margin-top:4px">TMDB is the only host paced today — its own token bucket, adjusted down on every 429 and back up on sustained success.</div>' +
      '<hr class="dash" style="margin:10px 0 4px;"><div class="tiny muted">40 requests a second · no 429 in the last hour</div></div>' +
      '<div class="card"><div class="row center"><h4 style="margin:0;">Playback quality</h4></div>' +
      '<div class="tiny muted" style="margin-top:4px">Recent Ravilo sessions across every device. Only sessions with a rebuffer or dropped frame are badged — a clean session isn’t flagged at all.</div>' +
      '<hr class="dash" style="margin:10px 0 4px;"><div class="tiny muted">No session was flagged today.</div></div>';
  }

  function nowPage(o) {
    o = o || {};
    return '<div class="pfx">' + actHead('now', NOW_SUB) + runCard(o.doors) +
      queuedCard(o.doors, o.drawer ? 'intro' : undefined, o.phone) + restOfNow() + '</div>';
  }

  /* option B of the investigation: the same blocks as a drawer under the line */
  function drawer(phone) {
    var p = D.PAGES.intro;
    var o = { phone: phone, bare: true };
    var n = p.now;
    var w = p.waiting.map(function (x) {
      return '<div class="fpg-row"><div class="fpg-rt"><div class="fpg-it">' + x.g + (x.by ? '<span class="fpg-by"><span class="fpg-sep"> · </span>' + x.by + '</span>' : '') +
        '</div></div><div class="fpg-rn">' + x.n + '</div><div class="fpg-ra">' + btn('Cancel', { ghost: true }) + '</div></div>';
    }).join('');
    var f = p.failed.map(function (x) {
      return '<div class="fpg-row fpg-fail"><div class="fpg-rt"><div class="fpg-it">' + x.item + '<span class="fpg-by"><span class="fpg-sep"> · </span>' + x.by +
        '</span></div><div class="fpg-err">' + x.err + ' <span class="fpg-when">' + x.when + '</span></div></div><div class="fpg-ra">' + btn('Retry') + '</div></div>';
    }).join('');
    var log = p.log.map(function (l) {
      return '<div' + (l[3] === 'warn' ? ' class="fpg-lw"' : '') + '><span class="run">' + l[0] + '</span> ' + l[2] + '</div>';
    }).join('');
    return '<div class="fpg-drawer">' +
      '<div class="fpg-dsec"><div class="fpg-k">Now</div><div class="fpg-item">' + n.item + '</div><div class="fpg-say">' + n.sub +
      '</div><div class="fpg-meta"><span>' + n.count + '</span><span>' + n.speed.v + '</span><span class="fpg-eta">' + n.eta.v + '</span></div></div>' +
      '<div class="fpg-dsec"><div class="fpg-h"><h3>' + p.failedHead + '</h3></div><div class="fpg-list">' + f + '</div></div>' +
      '<div class="fpg-dsec"><div class="fpg-h"><h3>' + p.waitHead + '</h3></div><div class="fpg-list">' + w + '</div></div>' +
      '<div class="fpg-dsec"><div class="row center fpg-logh"><h3>This run’s log</h3><span class="spacer"></span><label class="fpg-eo"><span class="toggle"></span> Errors only</label></div>' +
      '<div class="logbox">' + log + '</div></div></div>';
  }

  function schedPage() {
    var rows = D.SCHED.map(function (r) {
      var run = btn('Run now', { dis: !!r.runWhy, why: r.runWhy });
      var empty = r.empty ? btn('Empty', { dis: !!r.emptyWhy, why: r.emptyWhy }) : '';
      return '<tr' + (r.off ? ' class="off"' : '') + '><td><div class="f">' + r.f + '</div>' + (r.sub ? '<div class="sub">' + r.sub + '</div>' : '') +
        '</td><td>' + r.every + '</td><td>' + r.last + '</td><td>' + r.next + '</td><td class="num">' + r.wait +
        '</td><td><div class="acts">' + run + empty + door() + '</div></td></tr>';
    }).join('');
    return '<div class="pfx">' + actHead('schedule', 'Every feature, when it last ran, when it runs next, and what is waiting. Nothing here is a guess: each value is the one the server sent.') +
      '<div class="card"><table class="sched"><thead><tr><th>Feature</th><th>Every</th><th>Last ran</th><th>Next</th><th>Waiting</th><th></th></tr></thead><tbody>' +
      rows + '</tbody></table></div><div class="tiny muted" style="margin-top:14px"><i>Empty</i> removes that feature’s waiting work and never stops what is running. It asks once and cannot be undone.</div></div>';
  }

  function dock(kind) {
    var d = D.DOCK[kind];
    var chip = kind === 'feature'
      ? '<span class="chip" style="font-size:.68rem"><span class="dot ok"></span> ' + d.done + '</span>'
      : '<span class="chip" style="font-size:.68rem"><span class="dot ok"></span> ' + d.chip + '</span>';
    return '<div class="dock" id="ambient-dock"><div class="dock-head"><span class="dot ok"></span><b>' + d.title + '</b>' +
      '<span class="spacer"></span><span class="tiny mono">' + d.count + '</span>' +
      '<span class="kbd toggle-dock" style="cursor:pointer;padding:0 4px">⌄</span></div>' +
      '<div class="dock-body"><div class="bar"><i style="width:' + d.pct + '%"></i></div>' +
      '<div class="' + (kind === 'feature' ? 'tiny' : 'mono tiny') + '" style="margin-top:9px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' + d.file + '</div>' +
      '<div class="row center" style="gap:7px;margin-top:11px">' + chip + '<span class="spacer"></span>' +
      '<a href="#" class="tiny' + (kind === 'feature' ? ' fpg-dockopen' : '') + '">' + d.link + '</a></div></div></div>';
  }

  function dashPage() {
    var d = D.DASH;
    var chips = d.chips.map(function (c, i) { return '<button class="chip' + (i === 0 ? ' on' : '') + '">' + c + '</button>'; }).join('');
    var rows = d.rows.map(function (r) {
      return '<div class="ov-row sev-warning"><span class="ov-sev"></span><div class="ov-main"><div class="ov-l"><span class="ov-dom">' + r.dom +
        '</span><a href="#">' + r.t + '</a></div><div class="ov-s">' + r.s + '</div></div><div class="ov-act"><span class="btn sm">' + r.a + '</span></div></div>';
    }).join('');
    return '<div class="pagebar"><h1>Dashboard</h1><span class="spacer"></span><button class="btn sm ghost">Browse library</button></div>' +
      '<div class="ov-chips">' + chips + '</div><div class="ov-list"><section class="ov-band w-warning"><div class="ov-sh"><h3>' + d.heading +
      '</h3></div>' + rows + '</section></div>';
  }

  global.FPKit = { frame: frame, shell: shell, featurePage: featurePage, nowPage: nowPage, schedPage: schedPage, dock: dock, dashPage: dashPage };
}(window));
