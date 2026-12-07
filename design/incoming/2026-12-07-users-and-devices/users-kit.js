/* users-kit.js — every frame in this round, built from users-data.js.
 *
 * Nothing here holds a number, a date, a title or a count: it all comes from window.UD. That is
 * what makes "do these pictures agree with each other?" checkable (PROCESS.md).
 *
 * Four builders:
 *   K.today(state)  the SHIPPED page, same data, for comparison
 *   K.optA(state)   person cards, calm at rest — technical lines behind *Details*
 *   K.optB(state)   roster first — one table of people, a row opens in place
 *   K.optC(state)   the ledger card — identity column + device column, technical lines at rest
 *
 * `state` is 'top' | 'warn' | 'open' | 'narrow' | 'kids' | 'nokids'; see K.PEOPLE_FOR.
 */
(function (global) {
  'use strict';

  var UD = global.UD;
  var h = function (s) { return s == null ? '' : String(s); };

  /* ============================================================== 1 · the eight FR-4 glyphs.
     One stroke weight (1.6 on a 24 viewBox), currentColor, no fill, round caps and joins, and NO
     SVG id anywhere — which also sidesteps the paint-server trap (a gradient defined inside a
     display:none frame paints nothing in a visible one, and does not reproduce when that frame is
     opened alone). */
  var SVG_OPEN = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" ' +
                 'stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">';

  var GLYPHS = {
    /* a television: the screen and two splayed legs */
    'tv': '<rect x="2.5" y="4" width="19" height="13" rx="2"/><path d="M8.5 20.5l1.6-3.5M15.5 20.5l-1.6-3.5"/>',
    /* a Samsung set: the same screen on a centre stem and a base bar — distinct from `tv` in
       SHAPE, not in colour, because colour alone is what FR-4 forbids */
    'tizen': '<rect x="2.5" y="4" width="19" height="12" rx="2"/><path d="M12 16v4M8 20h8"/>',
    /* a handset */
    'phone': '<rect x="6.5" y="2.5" width="11" height="19" rx="2.5"/><path d="M10.5 18.6h3"/>',
    /* a browser: the globe */
    'web': '<circle cx="12" cy="12" r="9"/><path d="M3 12h18"/><ellipse cx="12" cy="12" rx="4.2" ry="9"/>',
    /* a Chromecast: the screen with the cast arcs inside its corner */
    'cast': '<rect x="2.5" y="3" width="19" height="15" rx="2"/>' +
            '<path d="M6.5 13a2.5 2.5 0 0 1 2.5 2.5"/><path d="M6.5 10a5.5 5.5 0 0 1 5.5 5.5"/>' +
            '<circle cx="6.5" cy="15.5" r=".95" fill="currentColor" stroke="none"/>',
    /* a Chromecast that takes audio only: the speaker and its arcs */
    'cast-audio': '<rect x="3" y="3" width="11.5" height="18" rx="2.5"/>' +
                  '<circle cx="8.75" cy="14.5" r="3.1"/><circle cx="8.75" cy="7.2" r="1.15"/>' +
                  '<path d="M18 9.2a5.5 5.5 0 0 1 0 5.6"/><path d="M20.7 6.6a10 10 0 0 1 0 10.8"/>',
    /* the desktop app on a Mac: the laptop */
    'mac': '<rect x="4" y="3.5" width="16" height="12" rx="1.8"/><path d="M1.5 18.5h21"/>',
    /* the desktop app's development build on Linux: a terminal window */
    'linux': '<rect x="2.5" y="4" width="19" height="16" rx="2"/>' +
             '<path d="M7 10.5l2.4 2.5L7 15.5"/><path d="M12.6 15.5h4.4"/>'
  };

  function glyph(platform) {
    return SVG_OPEN + (GLYPHS[platform] || GLYPHS.web) + '</svg>';
  }

  /** The platform as a glyph AND the word (FR-4), plus the shipped `audio only` badge. */
  function platformWord(d) {
    var p = UD.platforms[d.platform] || { word: d.platform };
    return h(p.word) + (p.audioOnly ? ' <span class="badge flat">audio only</span>' : '');
  }

  /* ========================================================== 2 · the shell and the shared bar.
     NOT IN SCOPE. The bar is BrandMark.kt's raviloPageBar plus RaviloUsers.kt's own controls,
     reproduced exactly, in every option and every frame. The sidebar is drawn only so the content
     column has its true width at 1440 (1440 − 248 sidebar − 76 padding = 1116). */

  var JELLY =
    '<svg viewBox="12 20 76 76" aria-hidden="true" style="width:1.12em;height:1.12em;flex:none">' +
    '<defs><linearGradient id="rndJelly" x1="0" y1="0" x2="1" y2="1">' +
    '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
    '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#rndJelly)"/>' +
    '<g stroke="url(#rndJelly)" stroke-width="4.5" stroke-linecap="round" fill="none">' +
    '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
    '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>' +
    '</g></svg>';

  /* The jellyfish mark is the ONE gradient in the round, and its id is minted from a counter so a
     document holding nine frames never defines the same id twice (PROCESS.md's trap 1). */
  var gradN = 0;
  function jelly() {
    gradN += 1;
    return JELLY.replace(/rndJelly/g, 'rndJelly' + gradN);
  }

  function bar() {
    var b = UD.bar;
    return '<div class="pagebar" style="position:sticky;top:0;z-index:50;background:var(--bg);' +
           'border-bottom:1px solid var(--line);margin-bottom:18px">' +
           '<h1 style="display:flex;align-items:center;gap:.4em">' + jelly() + ' ' + b.title + '</h1>' +
           '<span class="badge info" style="margin-left:2px">' + b.badge + '</span>' +
           '<span class="spacer"></span>' +
           '<span class="tiny muted" style="margin-right:10px">' + b.summary + '</span>' +
           '<span class="chip" style="font-size:.72rem;margin-right:8px">' + b.chip + '</span>' +
           '<button class="btn sm ghost">Refresh</button>' +
           '<button class="btn sm primary" style="margin-left:8px">Invite a viewer</button>' +
           '</div>';
  }

  var NAV = [
    ['Dashboard', 0], ['Library', 0], ['Activity', 0],
    ['Ravilo · Overview', 0], ['Users &amp; devices', 1], ['Live TV', 0], ['Settings', 0]
  ];

  function sidebar() {
    return '<aside class="app-side">' +
      '<div class="logo">' + jelly() + ' jellystructure</div>' +
      NAV.map(function (n) {
        return '<a class="nav' + (n[1] ? ' active' : '') + '"><span class="l">' + n[0] + '</span></a>';
      }).join('') +
      '<div class="rnd-sidefade"></div></aside>';
  }

  /* ================================================================= 3 · the section header.
     The round's one new piece of page furniture, and what makes *Playing now*, *People* and
     *Removed* read as one system. */
  function sec(title, count, ctl) {
    return '<div class="usr-sec"><h2>' + h(title) + '</h2>' +
           (count ? '<span class="usr-sec-n">' + h(count) + '</span>' : '') +
           '<span class="usr-rule"></span>' +
           (ctl ? '<span class="usr-sec-ctl">' + ctl + '</span>' : '') +
           '</div>';
  }

  /* ====================================================================== 4 · Playing now.
     The table, the *Ended today* fold and the remote stay EXACTLY as shipped — .ses-tbl, .usr-hd,
     .ses-fold, .ses-what, .ses-pr, .ses-pg. Only the header above the card is this round's. */

  function pnIcon(kind) { return kind === 'phone' ? '📱' : '📺'; }

  function pnRow(r) {
    var pct = (r.posSec / r.durSec) * 100;
    return '<tr class="ses-r">' +
      '<td style="white-space:nowrap"><b>' + h(r.person) + '</b></td>' +
      '<td><span class="ses-what">' +
        '<span class="ses-art' + (r.kind === 'film' || r.kind === 'episode' ? ' w' : '') +
        '" style="background:var(--line-2)"></span>' +
        '<span><b>' + h(r.what) + (r.sub ? ' · ' + h(r.sub) : '') + '</b></span></span></td>' +
      '<td style="white-space:nowrap">' + pnIcon(r.icon) + ' ' + h(r.place) + '</td>' +
      '<td style="white-space:nowrap">' + h(r.state) + '</td>' +
      '<td><span class="ses-pr">' + h(r.pos) +
        '<span class="ses-pg"><i style="width:' + pct.toFixed(1) + '%"></i></span>' +
        '<span class="muted">' + h(r.dur) + '</span></span></td>' +
      '<td class="tiny muted" style="white-space:nowrap">' + h(r.running) + '</td>' +
      '</tr>';
  }

  function playingTable() {
    var p = UD.playing;
    return '<div style="overflow-x:auto"><table class="wf-table usr-table ses-tbl" style="min-width:760px">' +
      '<tr class="usr-hd"><td>Person</td><td>What</td><td>Place</td><td>State</td>' +
      '<td>Position</td><td>Running</td></tr>' +
      p.rows.map(pnRow).join('') +
      '<tr class="usr-hd ses-fold"><td colspan="6"><span class="ses-fg">▸</span> Ended today · ' +
      p.endedToday + '</td></tr>' +
      '</table></div>';
  }

  /** The shipped control, unchanged — a real checkbox, because FR-1 keeps its behaviour. */
  function playingCtl() {
    return '<label class="tiny" style="display:flex;align-items:center;gap:6px;cursor:pointer">' +
           '<input type="checkbox"> ' + h(UD.playing.control) + '</label>';
  }

  /** The new section header + the shipped card. `styled` false draws the shipped h2 instead. */
  function playingNow(styled) {
    var p = UD.playing;
    var head = styled
      ? sec('Playing now', p.count, playingCtl())
      : '<div class="row center" style="gap:10px;margin:6px 0 6px"><h2 style="margin:0;font-size:1rem">Playing now</h2>' +
        '<span class="tiny muted">' + p.count + '</span><span class="spacer"></span>' + playingCtl() + '</div>';
    return head +
      '<div class="tiny muted" style="margin:-2px 0 8px">' + p.hint + '</div>' +
      '<div class="card" style="padding:8px 16px 10px;margin-bottom:4px">' + playingTable() + '</div>';
  }

  /* ========================================================== 5 · which people a state draws. */
  var PEOPLE_FOR = {
    'top':    [0, 1],          /* Anna and Jónas, at rest */
    'warn':   [1, 2, 3, 4],    /* Jónas, Marit, Óli, Sara — every FR-2 warning on the page */
    'open':   [0],             /* Anna, everything opened */
    'narrow': [0],             /* Anna, at rest, at 390 */
    'kids':   [2],             /* Marit WITH the kids badge   (open decision 3) */
    'nokids': [2]              /* Marit WITHOUT it            (open decision 3) */
  };
  function peopleFor(state) {
    return PEOPLE_FOR[state].map(function (i) { return UD.people[i]; });
  }
  /* Open decision 3 is a property of the FRAME, never of the data file. */
  function badgesFor(p, state) {
    return p.badges.filter(function (b) { return !(b.decision === 3 && state === 'nokids'); });
  }
  function isOpen(state) { return state === 'open'; }

  function avatar(p, big) {
    return '<span class="usr-av' + (big ? ' usr-av-lg' : '') + '" style="background:' +
           UD.GRADIENTS[p.grad] + '">' + h(p.initials) + '</span>';
  }

  function badgeHtml(b) {
    if (b.k === 'plain') return '<span class="badge flat">' + h(b.t) + '</span>';
    return '<span class="badge ' + b.k + ' usr-lift">' + h(b.t) + '</span>';
  }

  /* ======================================================================================
     6 · TODAY — the shipped page, same data. Markup shape taken from RaviloUsers.kt's
     refreshUsersList: a .card per person, nine stacked lines of .tiny/.tiny muted per device,
     one grey, one size, nothing ranked.
     ====================================================================================== */

  function todayDevice(d) {
    var lines = [];
    lines.push('<div class="tiny muted">created ' + h(d.created) + ' · last seen ' + h(d.lastSeen) + '</div>');
    lines.push('<div class="tiny muted usr-cap">' + h(d.cap) + '</div>');
    lines.push('<div class="tiny muted usr-cap">' + d.version +
      (d.versionCount > 1 ? ' <span class="usr-vh-btn">' + d.versionCount + ' versions ▾</span>' : '') + '</div>');
    if (d.unstable) lines.push('<div class="tiny usr-cap unstable"><b>Unstable connection:</b> ' + h(d.unstable) + '</div>');
    if (d.behind) lines.push('<div class="tiny usr-cap behind"><b>' + h(d.behind) + '</b> ' + h(d.behindHint) + '</div>');
    if (d.playing) lines.push('<div class="tiny" style="color:var(--acc-ink)">▶ playing ' + h(d.playing) + '</div>');
    if (d.quality) lines.push('<div class="tiny" style="margin-top:2px"><span class="badge warn">quality</span> ' + h(d.quality) + '</div>');
    return '<div class="row center" style="padding:7px 0;border-top:1px solid var(--line)">' +
      '<div style="flex:1;min-width:0"><b class="tiny">' + h(d.name) + '</b>' +
      (d.conn ? '<span class="badge ok" style="margin-left:6px">connected</span>' : '') +
      lines.join('') + '</div>' +
      '<button class="btn sm ghost">Revoke</button></div>';
  }

  function todayPerson(p, state) {
    var shown = p.devices.filter(function (d) { return !d.hidden; });
    var acc = [p.access, p.accessWarn].filter(Boolean).join(' · ');
    return '<div class="card" style="margin-bottom:12px;padding:14px 16px">' +
      '<div class="row center" style="margin-bottom:4px">' + avatar(p, false) +
        '<b>' + h(p.name) + '</b>' +
        badgesFor(p, state).map(function (b) {
          return '<span class="badge' + (b.k === 'plain' ? '' : ' ' + b.k) + '" style="margin-left:6px">' + h(b.t) + '</span>';
        }).join('') +
        '<span class="spacer"></span>' +
        '<button class="btn sm ghost" style="color:var(--bad)">Sign out everywhere</button></div>' +
      '<div class="tiny muted" style="margin-bottom:6px">' + h(acc) + '</div>' +
      (p.devices.length === 0
        ? '<div class="tiny muted" style="padding:6px 0">No Ravilo devices.</div>'
        : shown.map(todayDevice).join('') +
          (p.nHidden ? '<button class="tiny" style="background:none;border:none;color:var(--acc-ink);cursor:pointer;padding:6px 0 0">+ ' +
            p.nHidden + ' devices' + (p.hiddenConnected ? ' · ' + p.hiddenConnected + ' connected' : '') + '</button>' : '')) +
      (p.sessions.length
        ? '<div class="tiny muted" style="margin-top:10px;margin-bottom:2px">Admin web sessions</div>' +
          p.sessions.map(function (s) {
            return '<div class="row center" style="padding:7px 0;border-top:1px solid var(--line)">' +
              '<div style="flex:1;min-width:0"><b class="tiny">Web session</b>' +
              (s.current ? '<span class="badge info" style="margin-left:6px">this session</span>' : '') +
              '<div class="tiny muted">created ' + h(s.created) + ' · last used ' + h(s.used) + '</div></div>' +
              '<button class="btn sm ghost">Revoke</button></div>';
          }).join('')
        : '') +
      '<div style="margin-top:10px"><button class="tiny" style="background:none;border:none;color:var(--acc-ink);cursor:pointer;padding:0">Recently watched ▾</button></div>' +
      '<div style="margin-top:8px"><button class="tiny" style="background:none;border:none;color:var(--acc-ink);cursor:pointer;padding:0">Recommended for ' + h(p.name) + ' ▾</button></div>' +
      '</div>';
  }

  function today(state) {
    var i = UD.intro;
    return bar() +
      '<p class="page-sub">' + i.lead + ' ' + i.rest + '</p>' +
      playingNow(false) +
      '<h2 style="margin:6px 0 6px;font-size:1rem">People</h2>' +
      peopleFor(state).map(function (p) { return todayPerson(p, state); }).join('') +
      (state === 'warn' ? UD.removed.map(function (r) { return '<div class="tiny muted">' + h(r) + '</div>'; }).join('') : '');
  }

  /* ======================================================================================
     7 · SHARED PIECES for A, B and C — the intro, the device row, the card footer.
     ====================================================================================== */

  function intro(open) {
    var i = UD.intro;
    /* The toggle sits INSIDE the sentence's paragraph, at its end — not as a sibling the page
       pushes to the far right, which is where a flex .usr-intro put it in the first render. */
    return '<div class="usr-intro"><p>' + i.lead +
      '<button class="usr-fold-btn">How this page works ' + (open ? '▴' : '▾') + '</button></p></div>' +
      '<div class="usr-fold-body' + (open ? ' open' : '') + '"><p class="usr-intro-rest">' + i.rest + '</p></div>';
  }

  /** The technical lines as a ranked key/value grid. Used behind *Details* in A and B, and at
      rest in C — the same markup either way, which is what makes open decision 2 a pure
      placement question rather than two different designs. */
  function techGrid(d) {
    /* The shipped line is one sentence beginning "picture it can take · …". In a key/value grid
       that prefix becomes the KEY, so printing it again in the value said the same five words
       twice, 12 px apart — visible only in the render. Nothing is lost: the words are still on
       the page, they are just the label now. */
    var cap = h(d.cap).replace(/^picture it can take · /, '');
    var rows = [['Picture it can take', cap]];
    rows.push(['Version', d.version + (d.versionCount > 1 ? ' <span class="usr-fold-btn">' + d.versionCount + ' versions ▾</span>' : d.versionCount === 1 ? ' <span class="usr-mt">· no update seen</span>' : '')]);
    rows.push(['Created', h(d.created)]);
    rows.push(['Last seen', h(d.lastSeen)]);
    return '<dl class="usr-kvs">' + rows.map(function (r) {
      return '<dt>' + r[0] + '</dt><dd>' + r[1] + '</dd>';
    }).join('') + '</dl>';
  }

  /** The shipped version-history timeline (.usr-vh-wrap/.usr-vh/.vh-r), unchanged. */
  function history(d, open) {
    if (!d.history) return '';
    return '<div class="usr-vh-wrap' + (open ? ' open' : '') + '"><div class="usr-vh">' +
      d.history.map(function (v) {
        return '<div class="vh-r' + (v.now ? ' now' : '') + '">' +
          '<span class="vh-v">' + h(v.v) + '</span>' +
          '<span class="vh-when">' + h(v.when) + (v.span ? ' <span class="muted">· ' + h(v.span) + '</span>' : '') + '</span>' +
          '<span class="vh-note">' + h(v.note) + '</span></div>';
      }).join('') + '</div></div>';
  }

  /** The FR-2 warning strips. Never folded, in any option, in any state. */
  function flags(d) {
    var out = '';
    if (d.unstable) {
      out += '<div class="usr-d-wide usr-flag warn"><span class="badge warn usr-lift">unstable</span>' +
             '<span class="usr-flag-t"><b>Unstable connection:</b> ' + h(d.unstable) + '</span></div>';
    }
    if (d.behind) {
      out += '<div class="usr-d-wide usr-flag warn"><span class="badge warn usr-lift">behind</span>' +
             '<span class="usr-flag-t"><b>' + h(d.behind) + '</b>' +
             '<span class="usr-flag-h">' + h(d.behindHint) + '</span></span></div>';
    }
    if (d.quality) {
      out += '<div class="usr-d-wide usr-flag warn"><span class="badge warn usr-lift">quality</span>' +
             '<span class="usr-flag-t">' + h(d.quality) + '</span></div>';
    }
    return out;
  }

  /** The playing strip — the one accent-filled thing on the page. */
  function playStrip(d) {
    var r = UD.playing.rows.filter(function (x) { return x.place === d.name; })[0];
    var pct = r ? (r.posSec / r.durSec) * 100 : 0;
    return '<div class="usr-d-wide usr-play"><span class="usr-play-t">▶ ' + h(d.playing) + '</span>' +
      (r ? '<span class="usr-play-b"><i style="width:' + pct.toFixed(1) + '%"></i></span>' +
           '<span class="usr-play-c">' + h(r.pos) + ' / ' + h(r.dur) + '</span>' : '') +
      '</div>';
  }

  /** One device row. `tech` is 'fold' (A, B) or 'rest' (C). */
  function deviceRow(d, tech, open) {
    var icCls = d.playing ? ' play' : d.conn ? ' on' : (d.unstable || d.behind || d.quality) ? ' warn' : '';
    var body =
      '<div class="usr-d-main">' +
        '<div class="usr-d-top"><span class="usr-dn">' + h(d.name) + '</span>' +
          (d.conn ? '<span class="badge ok usr-lift"><i class="usr-dot"></i>connected</span>' : '') +
        '</div>' +
        '<div class="usr-mt"><span class="usr-pf">' + platformWord(d) + '</span>' +
          '<span class="usr-sep">·</span>last seen ' + h(d.lastSeen) +
          (tech === 'fold' ? '<span class="usr-sep">·</span><button class="usr-det-btn">Details ' +
            (open ? '▴' : '▾') + '</button>' : '') +
        '</div>' +
      '</div>';
    var wide = (d.playing ? playStrip(d) : '') + flags(d);
    var techHtml = tech === 'rest'
      ? '<div class="usr-d-wide" style="margin-top:8px">' + techGrid(d) + history(d, open) + '</div>'
      : '<div class="usr-d-wide usr-det' + (open ? ' open' : '') + '">' + techGrid(d) + history(d, open) + '</div>';
    return '<div class="usr-d"><span class="usr-ic' + icCls + '">' + glyph(d.platform) + '</span>' +
      body + '<div class="usr-d-act"><button class="btn sm ghost">Revoke</button></div>' +
      wide + techHtml + '</div>';
  }

  function deviceList(p, tech, state) {
    if (!p.devices.length) {
      return '<div class="usr-none">No Ravilo devices.' +
        '<button class="btn sm ghost">Invite a viewer</button></div>';
    }
    var open = isOpen(state);
    var shown = p.devices.filter(function (d) { return !d.hidden; });
    var rest = p.devices.filter(function (d) { return d.hidden; });
    /* FR-5 — three shown, the rest in the page but hidden behind one line. The *Details* of the
       first device is open only in the 'open' state, which is the brief's state 3. */
    return '<div class="usr-dl">' +
      shown.map(function (d, i) { return deviceRow(d, tech, open && i === 0); }).join('') +
      '</div>' +
      (rest.length
        ? '<button class="usr-plusn">' + (open ? 'Show less' : '+ ' + rest.length + ' devices' +
            (p.hiddenConnected ? ' · ' + p.hiddenConnected + ' connected' : '')) + '</button>' +
          '<div class="usr-rest' + (open ? ' open' : '') + '"><div class="usr-dl">' +
          rest.map(function (d) { return deviceRow(d, tech, false); }).join('') + '</div></div>'
        : '');
  }

  function sessionRows(p) {
    return p.sessions.map(function (s) {
      return '<div class="usr-ses"><span class="usr-ic">' + glyph('web') + '</span>' +
        '<div class="usr-d-main"><div class="usr-d-top"><span class="usr-dn">Web session</span>' +
        (s.current ? '<span class="badge info usr-lift">this session</span>' : '') + '</div>' +
        '<div class="usr-mt">created ' + h(s.created) + '<span class="usr-sep">·</span>last used ' + h(s.used) + '</div></div>' +
        '<div class="usr-d-act"><button class="btn sm ghost">Revoke</button></div></div>';
    }).join('');
  }

  function watchedRows(p) {
    return p.watched.map(function (w) {
      return '<div class="usr-hr"><span class="usr-hr-t">' + h(w.title) + '</span>' +
        (w.ep ? '<span class="usr-hr-w">' + h(w.ep) + '</span>' : '') +
        '<span class="usr-hr-w">' + h(w.when) + '</span>' +
        '<span class="usr-hr-m' + (w.done ? '' : ' part') + '">' + h(w.mark) + '</span></div>';
    }).join('') + '<div class="usr-hfoot">Full history lives in Jellyfin.</div>';
  }

  /** The quiet footer row of folds. *Recommended for …* stays closed in every frame. */
  function cardFooter(p, state) {
    var open = isOpen(state);
    var items = [];
    if (p.sessions.length) items.push('<button class="usr-fold-btn">Admin web sessions · ' + p.sessions.length + ' ▾</button>');
    items.push('<button class="usr-fold-btn">Recently watched ' + (open && p.watched.length ? '▴' : '▾') + '</button>');
    items.push('<button class="usr-fold-btn">Recommended for ' + h(p.name) + ' ▾</button>');
    var body = '';
    if (p.sessions.length) body += '<div class="usr-fold-body">' + sessionRows(p) + '</div>';
    if (p.watched.length) {
      body += '<div class="usr-fold-body' + (open ? ' open' : '') + '">' +
              '<div class="usr-lb" style="margin-bottom:5px">Recently watched</div>' + watchedRows(p) + '</div>';
    }
    return '<div class="usr-foot">' + items.join('') + '</div>' +
           (body ? '<div class="usr-foot-body">' + body + '</div>' : '');
  }

  /** The summary line FR-3 asks for, and the access line under it. */
  function summaryLine(p) {
    var bits = '<b>' + p.nDevices + '</b> device' + (p.nDevices === 1 ? '' : 's');
    if (p.nDevices) bits += '<span class="usr-sep">·</span><b>' + p.nConnected + '</b> connected';
    /* The separator lives INSIDE the item it precedes, so a "▶ title" that wraps to the next line
       takes its "·" with it instead of leaving one stranded at the end of the line above. */
    var on = p.watchingNow.map(function (t) {
      return '<span class="usr-on-now"><span class="usr-sep">·</span>▶ ' + h(t) + '</span>';
    }).join('');
    return '<div class="usr-p-sum">' + bits + on + '</div>';
  }

  function accessLine(p) {
    return '<div class="usr-p-acc">' + (p.access ? h(p.access) : '') +
      (p.accessWarn ? '<span class="usr-acc-w">' + h(p.accessWarn) + '</span>' : '') + '</div>';
  }

  /** The card's status rail (§7 of the stylesheet). A WARNING outranks something playing: the
      rail has one width, and on an admin page the question it answers is "who needs attention",
      not "who is watching". The playing state is never lost by losing the rail — it is the accent
      strip on the device row and the ▶ in the summary line, both of which are louder. (Drawn the
      other way round first; Jónas is both at once, and the picture decided it.) */
  function railClass(p) {
    var warn = p.devices.some(function (d) { return d.unstable || d.behind || d.quality; });
    if (warn || p.accessWarn) return ' has-warn';
    return p.watchingNow.length ? ' has-play' : '';
  }

  /* ====================================================================================== 8 · A */

  function personA(p, state) {
    return '<div class="card usr-p' + railClass(p) + '">' +
      '<div class="usr-p-hd">' + avatar(p, true) +
        '<div class="usr-p-who">' +
          '<div class="usr-p-top"><span class="usr-nm">' + h(p.name) + '</span>' +
            badgesFor(p, state).map(badgeHtml).join('') + '</div>' +
          summaryLine(p) + accessLine(p) +
        '</div>' +
        '<div class="usr-p-act"><button class="btn sm ghost" style="color:var(--bad)">Sign out everywhere</button></div>' +
      '</div>' +
      deviceList(p, 'fold', state) + cardFooter(p, state) + '</div>';
  }

  function optA(state) {
    return bar() + intro(false) + playingNow(true) +
      sec('People') +
      peopleFor(state).map(function (p) { return personA(p, state); }).join('') +
      removedBlock(state);
  }

  /* ====================================================================================== 9 · B */

  function rosterRow(p, state) {
    var open = isOpen(state);
    var warns = [];
    p.devices.forEach(function (d) {
      if (d.unstable) warns.push('<span class="badge warn usr-lift">unstable</span>');
      if (d.behind) warns.push('<span class="badge warn usr-lift">behind</span>');
      if (d.quality) warns.push('<span class="badge warn usr-lift">quality</span>');
    });
    var row = '<div class="usr-ros-row' + (open ? ' open' : '') + '">' +
      '<div class="usr-ros-who">' + avatar(p, false) +
        '<div style="min-width:0"><div class="usr-nm">' + h(p.name) + '</div>' +
        '<div class="usr-ros-w" style="margin-top:3px">' + badgesFor(p, state).map(badgeHtml).join('') + '</div></div></div>' +
      '<div class="usr-ros-c" data-l="Access">' + (p.access ? h(p.access) : '') +
        (p.accessWarn ? '<span class="usr-acc-w">' + h(p.accessWarn) + '</span>' : '') + '</div>' +
      '<div class="usr-ros-c" data-l="Devices"><b>' + p.nDevices + '</b> / ' + p.nConnected + ' connected</div>' +
      '<div class="usr-ros-c" data-l="Watching now">' + (p.watchingNow.length
        ? '<span class="usr-on-now" style="font-weight:600">▶ ' + h(p.watchingNow.join(' · ')) + '</span>'
        : '<span class="usr-mt">—</span>') + '</div>' +
      '<div class="usr-ros-c usr-ros-w" data-l="Warnings">' + (warns.join('') || '<span class="usr-mt">none</span>') + '</div>' +
      '<div class="usr-chev">' + (open ? '▾' : '▸') + '</div>' +
      '</div>';
    if (!open) return row;
    return row + '<div class="usr-ros-det">' +
      '<div class="usr-foot" style="border-top:0;background:transparent">' +
      '<button class="btn sm ghost" style="color:var(--bad)">Sign out everywhere</button></div>' +
      deviceList(p, 'fold', state) + cardFooter(p, state) + '</div>';
  }

  function optB(state) {
    return bar() + intro(false) + playingNow(true) +
      sec('People') +
      '<div class="card usr-ros">' +
        '<div class="usr-ros-cols"><div>Person</div><div>Access</div><div>Devices</div>' +
        '<div>Watching now</div><div>Warnings</div><div></div></div>' +
        peopleFor(state).map(function (p) { return rosterRow(p, state); }).join('') +
      '</div>' + removedBlock(state);
  }

  /* ===================================================================================== 10 · C */

  function personC(p, state) {
    return '<div class="card usr-led' + railClass(p) + '">' +
      '<div class="usr-led-id">' + avatar(p, true) +
        '<div><div class="usr-nm">' + h(p.name) + '</div>' +
        '<div class="usr-ros-w" style="margin-top:6px">' + badgesFor(p, state).map(badgeHtml).join('') + '</div></div>' +
        summaryLine(p) + accessLine(p) +
        '<div class="usr-p-act"><button class="btn sm ghost" style="color:var(--bad)">Sign out everywhere</button></div>' +
      '</div>' +
      '<div class="usr-led-dev">' + deviceList(p, 'rest', state) + cardFooter(p, state) + '</div>' +
      '</div>';
  }

  function optC(state) {
    return bar() + intro(false) + playingNow(true) +
      sec('People') +
      peopleFor(state).map(function (p) { return personC(p, state); }).join('') +
      removedBlock(state);
  }

  function removedBlock(state) {
    if (state !== 'warn') return '';
    return sec('Removed in the last seven days') +
      '<div class="usr-rm">' + UD.removed.map(function (r) { return '<div>' + h(r) + '</div>'; }).join('') + '</div>';
  }

  /* ===================================================================================== 11 · the frame */

  var BUILD = { today: today, a: optA, b: optB, c: optC };

  /**
   * One render target. `id` is what the PNG is named after (render-design.sh --all names each PNG
   * from the element's id, with --prefix 'users-' in front), so an id here is exactly the brief's
   * `<option>-<state>-<theme>`.
   */
  function frame(id, opt, state, theme, width) {
    var el = document.createElement('div');
    el.className = 'rnd-frame';
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = width + 'px';
    el.innerHTML =
      '<div class="shell">' + (width >= 981 ? sidebar() : '') +
      '<main class="app-main2">' +
      (width <= 980 ? '<div class="app-topbar"><span class="burger"></span>' +
        '<span class="tb-logo">' + jelly() + ' jellystructure</span></div>' : '') +
      BUILD[opt](state) + '</main></div>';
    return el;
  }

  global.UDKit = {
    glyph: glyph, GLYPHS: GLYPHS, frame: frame, sec: sec,
    today: today, optA: optA, optB: optB, optC: optC,
    PEOPLE_FOR: PEOPLE_FOR
  };
})(this);
