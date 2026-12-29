/* ================================================================================================
   ub-kit.js — builds the round's pictures from ub-data.js. It decides nothing: every size is the
   Kotlin's or screen.css's (ub-data.js SURF), every word and stand-in is ub-data.js's.

   UBKit.frame(spec)   one frame (spec from UB.FRAMES)
   UBKit.settle(root)  after layout: decides one line or two for every `fit` badge, then marks every
                       badge whose text is still clipped (`.cut`, a red dashed edge) and writes the count
                       into the frame's header. The pictures report their own failures.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.UB, R = window.RAVILO, K = {};
  function esc(s) { return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function opt(id) { for (var i = 0; i < S.OPTIONS.length; i++) if (S.OPTIONS[i].id === id) return S.OPTIONS[i]; return null; }
  function vars(sk) {
    var c = S.THEMES[sk];
    return '--bg:' + c.bg + ';--surface:' + c.surface + ';--sv:' + c.sv + ';--acc:' + c.accent + ';--on-acc:' + c.onAccent + ';--ink:' + c.text + ';--soft:' + c.soft +
      ';--dim:' + c.dim + ';--ring:' + c.ring + ';--glow:' + c.glow + ';--prog-bg:' + c.progBg + ';--prog:' + c.progFill + ';--grad:linear-gradient(120deg,' + c.accent + ',' + c.acc2 + ');--tr:' + c.r + 'px';
  }
  K.vars = vars;
  var TICK = '<svg viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>';
  var DL = '<svg viewBox="0 0 12 12" fill="none" stroke="' + S.MARK_INK + '" stroke-width="2.04" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 1v6.4M3.1 4.8L6 7.7l2.9-2.9M2.4 11h7.2"/></svg>';

  /* ---- the badges ----------------------------------------------------------------------------------- */
  /* the upcoming badge. mode: never (today — one line, the whole text ellipsizes) · fit · always.
     bare: drawn inside the ribbon (no pill of its own). dot: false on Samsung today. */
  K.up = function (str, mode, o) {
    o = o || {};
    var dot = o.dot === false ? '' : '<i class="dot"></i>';
    if (mode === 'never') return '<span class="ub m-never' + (o.bare ? ' bare' : '') + '">' + dot + '<span class="tx">' + esc(str.when) + ' • ' + esc(str.code) + '</span></span>';
    return '<span class="ub m-' + mode + (mode === 'always' ? ' two' : '') + (o.bare ? ' bare' : '') + '"><span class="w">' + dot + '<span class="l">' + esc(str.when) + '</span></span><span class="sep"> • </span><span class="c"><span class="l">' + esc(str.code) + '</span></span></span>';
  };
  K.ep = function (txt) { return '<span class="eb"><span class="l">' + esc(txt) + '</span></span>'; };
  K.tick = function () { return '<span class="tk">' + TICK + '</span>'; };
  K.newb = function (lang) { return '<span class="nb">' + esc(S.NEW[lang || 'fo']) + '</span>'; };
  K.qual = function () { return '<span class="qb">' + esc(S.QUALITY) + '</span>'; };
  K.dl = function () { return '<span class="dm">' + DL + '</span>'; };

  /* ---- a tile ------------------------------------------------------------------------------------------
     sf      surface id;  op   option id;  st   the state ({watched, pct, quality, cont, dl, isNew})
     str     the string, or null (no upcoming badge);  title;  o.focus  o.cap (false: no caption)
     o.ep    Continue's episode badge text  o.lang  for NEW */
  K.tile = function (sf, opId, st, str, title, o) {
    o = o || {};
    var s = S.SURF[sf], op = opt(opId), land = !!st.cont, w = land ? s.lw : s.w, h = land ? s.lh : s.h;
    var mode = op.wrap, dot = sf === 'samsung' && opId === 'today' ? false : true;
    var watched = !!st.watched, focus = !!o.focus;
    var h_ = '<div class="t s-' + sf + ' o-' + opId + (land ? ' land' : '') + (focus ? ' focused' : '') + (o.edge ? ' ' + o.edge : '') + '" style="width:' + w + 'px;--sp:' + s.sp + 'px;--padx:' + (op.padX || 6) + 'px">';
    h_ += '<div class="art' + (S.light(title) ? ' light' : '') + '" style="width:' + w + 'px;height:' + h + 'px;background:' + S.art(title) + '">';
    h_ += '<div class="ttl">' + esc(title) + '</div>';
    if (watched && !focus) h_ += '<div class="scrim"></div>';
    var epTxt = st.cont ? (o.ep || S.EPISODE_BADGE) : null;
    var upH = str ? K.up(str, mode, { dot: dot }) : '';
    var tickH = watched ? K.tick() : '';
    var newH = !str && !epTxt && st.isNew && !watched ? K.newb(o.lang) : '';
    var foot = '';                                  /* the bottom-start marks */
    if (st.quality || st.dl) foot = '<div class="marks">' + (st.quality ? K.qual() : '') + (st.dl ? K.dl() : '') + '</div>';
    var prog = st.pct && !watched ? '<div class="prog"><i style="width:' + st.pct + '%"></i></div>' : '';

    if (op.place === 'row') {
      /* one row across the top. Today: the top-end keeps its width, the top-start gets the rest (Tile.kt
         R295 FR-6). B and D: the same, except on Continue the episode badge keeps its width and the
         upcoming badge, pushed to top-end, takes the rest. Samsung today: two anchors, max-width 70 %. */
      if (sf === 'samsung' && opId === 'today') {
        var a = epTxt ? K.ep(epTxt) : upH || newH, b = tickH || (epTxt && str ? upH : '');
        h_ += (a ? '<div class="anc st70">' + a + '</div>' : '') + (b ? '<div class="anc en70">' + b + '</div>' : '');
      } else if (epTxt) {
        h_ += opId === 'today'
          ? '<div class="ubrow"><div class="cs grow">' + K.ep(epTxt) + '</div><div class="ce keep">' + (tickH || upH) + '</div></div>'
          : '<div class="ubrow"><div class="cs keep">' + K.ep(epTxt) + '</div><div class="ce grow">' + (tickH ? tickH : upH) + '</div></div>';
      } else {
        h_ += '<div class="ubrow"><div class="cs grow">' + (upH || newH) + '</div>' + (tickH ? '<div class="ce keep">' + tickH + '</div>' : '') + '</div>';
      }
      h_ += prog;
      if (foot) h_ += '<div class="foot' + (s.qEnd ? ' end' : '') + '">' + foot + '</div>';
    } else if (op.place === 'line') {
      /* A — the upcoming badge alone across the top; Continue's episode badge above it; the ✓ bottom-end */
      h_ += '<div class="cline">' + (epTxt ? '<div>' + K.ep(epTxt) + '</div>' : '') + (upH || newH ? '<div>' + (upH || newH) + '</div>' : '') + '</div>';
      h_ += prog;
      if (foot) h_ += '<div class="foot">' + foot + '</div>';
      if (tickH) h_ += '<div class="tkb' + (prog ? ' over-prog' : '') + '">' + tickH + '</div>';
    } else if (op.place === 'ribbon') {
      /* C — the top corners keep ✓, NEW and the episode badge; the badge is a full-width strip above the bar */
      var ts = epTxt ? K.ep(epTxt) : newH;
      h_ += '<div class="ubrow"><div class="cs grow">' + ts + '</div>' + (tickH ? '<div class="ce keep">' + tickH + '</div>' : '') + '</div>';
      h_ += '<div class="rfoot">' + (foot ? foot.replace('class="marks"', 'class="marks on-rib"') : '') + (str ? '<div class="rib">' + K.up(str, mode, { bare: true }) + '</div>' : '') + (prog ? '<div class="prog in">' + prog.replace(/^<div class="prog">|<\/div>$/g, '') + '</div>' : '') + '</div>';
    }
    h_ += '</div>';
    if (o.cap !== false) h_ += '<div class="cap c-' + s.capRole + '" style="font-size:' + s.capSp + 'px;font-weight:' + s.capW + '">' + esc(title) + '</div>' +
      (o.sub !== false ? '<div class="csub" style="font-size:' + s.subSp + 'px">' + esc(o.sub || S.YEARS[title] || '') + '</div>' : '');
    return h_ + '</div>';
  };

  /* ---- frame headers (dark ink on the light canvas) ------------------------------------------------ */
  function head(title, line, extra) {
    return '<div class="fh"><div class="fh-t">' + esc(title) + '</div>' + (line ? '<div class="fh-l">' + esc(line) + '</div>' : '') + (extra || '') + '<div class="fh-cut"></div></div>';
  }

  /* ---- the sheet: one option on one surface. Rows: the five strings. Columns: the states ---------- */
  K.sheet = function (sp) {
    var op = opt(sp.opt), s = S.SURF[sp.surf], states = S.STATES.filter(function (x) { return !x.phoneOnly || s.dl; });
    var h = '<div class="ubf ubs" id="' + sp.id + '" style="' + vars('aurora') + '">';
    h += head(op.name + ' — ' + s.name, op.line, '<div class="fh-m">' + s.name + ': poster ' + s.w + ' × ' + s.h + ' dp, Continue ' + s.lw + ' × ' + s.lh + ' dp, badge ' + s.sp + ' sp · ' + s.note + ' · drawn at 2 px per dp · a red dashed edge = the text is cut</div>');
    h += '<div class="sh"><div class="sh-r sh-hd"><div class="sh-k"></div>';
    states.forEach(function (x) { h += '<div class="sh-c" style="width:' + ((x.cont ? s.lw : s.w) + 24) + 'px">' + esc(x.name) + '</div>'; });
    h += '</div>';
    S.STRINGS.forEach(function (str) {
      h += '<div class="sh-r"><div class="sh-k"><div class="k1">' + esc(str.when + ' • ' + str.code) + '</div><div class="k2">' + esc(str.what) + '</div></div>';
      states.forEach(function (x) {
        var title = str.id === 'fo-date' && !x.cont ? 'Glasberget' : str.id === 'fo-daily' && !x.cont ? 'Phantom Circuit' : (x.cont ? 'Nordvest' : S.SHEET_TITLE);
        h += '<div class="sh-c" style="width:' + ((x.cont ? s.lw : s.w) + 24) + 'px">' + K.tile(sp.surf, sp.opt, x, str, title, { cap: false }) + '</div>';
      });
      h += '</div>';
    });
    return h + '</div></div>';
  };

  /* ---- the comparison: every option, the longest string, every surface's tightest state ----------- */
  K.compare = function (sp) {
    var str = S.STRINGS[3], cols = [
      { sf: 'tv', st: S.STATES[1], n: 'TV · ✓' }, { sf: 'desk', st: S.STATES[1], n: 'Mac · ✓' }, { sf: 'phone', st: S.STATES[5], n: 'Phone · ✓ + downloaded' },
      { sf: 'samsung', st: S.STATES[1], n: 'Samsung · ✓' }, { sf: 'tv', st: S.STATES[4], n: 'TV · Continue' }
    ];
    var h = '<div class="ubf ubs" id="' + sp.id + '" style="' + vars('aurora') + '">';
    h += head('The longest string, «' + str.when + ' • ' + str.code + '», in the tightest state on every surface', 'One row per option. Recommended: ' + opt(S.RECOMMENDED).name + '. A red dashed edge = the text is cut.');
    h += '<div class="sh"><div class="sh-r sh-hd"><div class="sh-k wide"></div>';
    cols.forEach(function (c) { var s = S.SURF[c.sf]; h += '<div class="sh-c" style="width:' + ((c.st.cont ? s.lw : s.w) + 24) + 'px">' + esc(c.n) + '</div>'; });
    h += '</div>';
    S.OPTIONS.forEach(function (op) {
      h += '<div class="sh-r' + (op.id === S.RECOMMENDED ? ' rec' : '') + '"><div class="sh-k wide"><div class="k1">' + esc(op.name) + (op.id === S.RECOMMENDED ? ' — recommended' : '') + '</div><div class="k2">' + esc(op.line) + '</div></div>';
      cols.forEach(function (c) { var s = S.SURF[c.sf]; h += '<div class="sh-c" style="width:' + ((c.st.cont ? s.lw : s.w) + 24) + 'px">' + K.tile(c.sf, op.id, c.st, str, c.st.cont ? 'Nordvest' : 'Phantom Circuit', { cap: false }) + '</div>'; });
      h += '</div>';
    });
    return h + '</div></div>';
  };

  /* ---- the widths, measured from the DOM (filled in by settle) ------------------------------------ */
  K.widths = function (sp) {
    var h = '<div class="ubf ubs" id="' + sp.id + '" style="' + vars('aurora') + '">';
    h += head('Every string, measured', 'Sora Bold, the badge\'s own padding (6 × 3 dp) and dot (5 dp + 4 dp) included. One line: the badge as today. Two lines: the day over the code, no separator. The room is what each surface leaves; Samsung\'s is screen.css\'s 70 % in today\'s layout.');
    h += '<div class="wt" id="wt-' + sp.id + '"></div>';
    /* the specimens the table measures, off to one side and invisible */
    h += '<div class="specimens" aria-hidden="true">';
    S.STRINGS.concat(S.EXTRA_STRINGS).forEach(function (str, i) {
      [10, 11].forEach(function (sz) {
        h += '<span class="spec" data-i="' + i + '" data-sz="' + sz + '" data-m="one" style="--sp:' + sz + 'px">' + K.up(str, 'never') + '</span>';
        h += '<span class="spec" data-i="' + i + '" data-sz="' + sz + '" data-m="two" style="--sp:' + sz + 'px">' + K.up(str, 'always') + '</span>';
      });
    });
    h += '<span class="spec" data-ep="1" data-sz="10" style="--sp:10px">' + K.ep(S.EPISODE_BADGE) + '</span><span class="spec" data-ep="1" data-sz="11" style="--sp:11px">' + K.ep(S.EPISODE_BADGE) + '</span>';
    h += '<span class="ref100"></span>';
    return h + '</div></div></div>';
  };

  /* ---- the TV Home row: 960 × 540 dp, aurora or noir -------------------------------------------------- */
  function bar(lang) {
    var tabs = { fo: ['Heim', 'Filmar', 'Seriur', 'Uppdaga', 'Beinleiðis', 'Appir'] }[lang];
    return '<div class="tvbar"><div class="ubbrand"><i></i>Ravilo</div>' + tabs.map(function (t, i) { return '<span class="tab' + (i === 0 ? ' sel' : '') + '">' + esc(t) + '</span>'; }).join('') +
      '<span class="sp"></span><span class="ubclock">20:14</span><span class="av" style="background:' + S.VIEWER.color + '">' + esc(S.VIEWER.name.charAt(0)) + '</span></div>';
  }
  K.tvrow = function (sp) {
    var op = opt(sp.opt), s = S.SURF.tv, gap = 18;
    var h = '<div class="wrap2"><div class="ubf tv" id="' + sp.id + '" style="' + vars(sp.skin) + '">';
    h += bar('fo');
    h += '<div class="rh" style="top:84px">' + esc(S.ROW_TITLE.fo) + '</div>';
    S.ROW.forEach(function (p, i) {
      var str = p.str || (p.up != null ? S.STRINGS[p.up] : null), st = { watched: !!p.watched, isNew: !!p.isNew };
      h += '<div class="slot" style="left:' + (48 + i * (s.w + gap)) + 'px;top:120px">' + K.tile('tv', sp.opt, st, str, p.t, { focus: i === S.ROW_FOCUS }) + '</div>';
    });
    h += '<div class="rh" style="top:432px">' + esc(S.CONT_TITLE.fo) + '</div>';
    S.CONTINUE.forEach(function (c, i) {
      var str = i === 0 ? S.STRINGS[1] : i === 1 ? S.STRINGS[0] : i === 3 ? S.STRINGS[2] : null;
      h += '<div class="slot" style="left:' + (48 + i * (s.lw + gap)) + 'px;top:468px">' + K.tile('tv', sp.opt, { cont: true, pct: c.pct }, str, c.t, { ep: c.ep, cap: false }) + '</div>';
    });
    h += '<div class="stamp">' + esc(op.name) + ' · ' + sp.skin + ' · 1920 × 1080 stage · focus on the second poster (grown 1.10, 3 dp ring)</div>';
    return h + '</div></div>';
  };

  /* ---- the phone grid: 412 dp wide, three across -------------------------------------------------- */
  K.phone = function (sp) {
    var op = opt(sp.opt), s = S.SURF.phone;
    var h = '<div class="wrap2"><div class="ubf phone" id="' + sp.id + '" style="' + vars(sp.skin) + '">';
    h += '<div class="ph-sb"><span>20:14</span><span class="sp"></span><span>▾ ▴ ▮</span></div>';
    h += '<div class="ph-top"><span class="bk">‹</span><span class="tt">' + esc(S.ROW_TITLE.fo) + '</span></div>';
    S.ROW.forEach(function (p, i) {
      var c = i % 3, r = Math.floor(i / 3), str = p.str || (p.up != null ? S.STRINGS[p.up] : null), st = { watched: !!p.watched, isNew: !!p.isNew, dl: i === 2 };
      h += '<div class="slot" style="left:' + (20 + c * (s.w + 12)) + 'px;top:' + (112 + r * 232) + 'px">' + K.tile('phone', sp.opt, st, str, p.t, {}) + '</div>';
    });
    h += '<div class="stamp ph">' + esc(op.name) + ' · Pixel 9, 412 dp · posters 116 × 174 dp</div>';
    return h + '</div></div>';
  };

  /* ---- the Mac layout: a 1280 × 720 dp window --------------------------------------------------------- */
  K.mac = function (sp) {
    var op = opt(sp.opt), s = S.SURF.desk;
    var h = '<div class="wrap2"><div class="ubf mac" id="' + sp.id + '" style="' + vars(sp.skin) + '">';
    h += '<div class="mac-chrome"><i style="background:#ff5f57"></i><i style="background:#febc2e"></i><i style="background:#28c840"></i><span>Ravilo</span></div>';
    h += '<div class="mac-bar"><div class="ubbrand"><i></i>Ravilo</div>' + ['Heim', 'Filmar', 'Seriur', 'Uppdaga', 'Beinleiðis'].map(function (t, i) { return '<span class="tab' + (i === 0 ? ' sel' : '') + '">' + esc(t) + '</span>'; }).join('') + '</div>';
    h += '<div class="rh d" style="top:96px">' + esc(S.ROW_TITLE.fo) + '</div>';
    S.ROW.forEach(function (p, i) {
      var str = p.str || (p.up != null ? S.STRINGS[p.up] : null);
      h += '<div class="slot" style="left:' + (28 + i * (s.w + 14)) + 'px;top:126px">' + K.tile('desk', sp.opt, { watched: !!p.watched, isNew: !!p.isNew }, str, p.t, { focus: i === S.ROW_FOCUS, edge: 'desk-focus' }) + '</div>';
    });
    h += '<div class="rh d" style="top:400px">' + esc(S.CONT_TITLE.fo) + '</div>';
    S.CONTINUE.forEach(function (c, i) {
      var str = i === 0 ? S.STRINGS[1] : i === 1 ? S.STRINGS[0] : i === 3 ? S.STRINGS[2] : null;
      h += '<div class="slot" style="left:' + (28 + i * (s.lw + 14)) + 'px;top:430px">' + K.tile('desk', sp.opt, { cont: true, pct: c.pct }, str, c.t, { ep: c.ep, sub: false }) + '</div>';
    });
    h += '<div class="stamp">' + esc(op.name) + ' · the desktop layout · posters 138 × 207 dp, Continue 236 × 133 dp · keyboard focus on the second poster (ring and glow, no growth)</div>';
    return h + '</div></div>';
  };

  K.frame = function (sp) { return K[sp.kind](sp); };

  /* ---- after layout --------------------------------------------------------------------------------- */
  function cutIn(el) {
    var ls = el.querySelectorAll('.l, .tx'), i;
    if (el.scrollWidth > el.clientWidth + 0.5) return true;
    for (i = 0; i < ls.length; i++) if (ls[i].scrollWidth > ls[i].clientWidth + 0.5) return true;
    return false;
  }
  K.settle = function (root) {
    var fits = root.querySelectorAll('.ub.m-fit'), i;
    for (i = 0; i < fits.length; i++) fits[i].classList.remove('two');
    for (i = 0; i < fits.length; i++) if (fits[i].scrollWidth > fits[i].clientWidth + 0.5) fits[i].classList.add('two');
    Array.prototype.forEach.call(root.querySelectorAll('.ubf'), function (fr) {
      var n = 0, cut = 0;
      Array.prototype.forEach.call(fr.querySelectorAll('.t .ub, .t .eb'), function (b) {
        n++; b.classList.remove('cut');
        if (cutIn(b)) { b.classList.add('cut'); cut++; }
      });
      var out = fr.querySelector('.fh-cut');
      if (out) out.textContent = n ? (cut ? cut + ' of ' + n + ' badges cut' : 'none of ' + n + ' badges cut') : '';
      fr.setAttribute('data-cut', cut + '/' + n);
    });
    Array.prototype.forEach.call(root.querySelectorAll('.wt'), K.fillWidths);
  };

  /* the widths table, from the specimens */
  K.fillWidths = function (wt) {
    var fr = wt.parentNode, all = S.STRINGS.concat(S.EXTRA_STRINGS), m = {};
    var unit = fr.querySelector('.ref100').getBoundingClientRect().width / 100;   /* px per dp, whatever the zoom */
    Array.prototype.forEach.call(fr.querySelectorAll('.spec'), function (sp) {
      var w = sp.firstChild.getBoundingClientRect().width / unit;
      if (sp.getAttribute('data-ep')) { m['ep' + sp.getAttribute('data-sz')] = w; return; }
      m[sp.getAttribute('data-i') + '-' + sp.getAttribute('data-sz') + '-' + sp.getAttribute('data-m')] = w;
    });
    var T = S.SURF, rooms = [
      { n: 'TV alone', w: T.tv.w - 16, sz: 11 }, { n: 'TV beside ✓', w: T.tv.w - 16 - 30, sz: 11 }, { n: 'TV Compact beside ✓', w: Math.floor(T.tv.w * S.TILE_SCALES.compact) - 46, sz: 11 },
      { n: 'Mac beside ✓', w: T.desk.w - 46, sz: 10 }, { n: 'Phone alone', w: T.phone.w - 16, sz: 10 }, { n: 'Phone beside ✓', w: T.phone.w - 46, sz: 10 },
      { n: 'Samsung, 70 %', w: T.samsung.w * 0.7, sz: 10 },
      { n: 'D: phone beside ✓, 4 dp padding', w: T.phone.w - 46, sz: 10, d: true }, { n: 'D: TV Compact beside ✓, 4 dp', w: Math.floor(T.tv.w * S.TILE_SCALES.compact) - 46, sz: 11, d: true }
    ];
    var h = '<table><thead><tr><th>String</th><th>1 line, 10 sp</th><th>2 lines, 10 sp</th><th>1 line, 11 sp</th><th>2 lines, 11 sp</th>';
    rooms.forEach(function (r) { h += '<th>' + esc(r.n) + '<br><span>' + r.w.toFixed(1) + ' dp</span></th>'; });
    h += '</tr></thead><tbody>';
    all.forEach(function (str, i) {
      var o10 = m[i + '-10-one'], t10 = m[i + '-10-two'], o11 = m[i + '-11-one'], t11 = m[i + '-11-two'];
      h += '<tr><td class="s">' + esc(str.when + ' • ' + str.code) + ' <span>' + str.lang + '</span></td><td>' + o10.toFixed(1) + '</td><td>' + t10.toFixed(1) + '</td><td>' + o11.toFixed(1) + '</td><td>' + t11.toFixed(1) + '</td>';
      rooms.forEach(function (r) {
        var one = r.sz === 11 ? o11 : o10, two = r.sz === 11 ? t11 : t10;
        var c = one <= r.w ? 'ok' : two <= r.w ? 'two' : 'no';
        if (r.d) c = two - 4 <= r.w ? 'two' : 'no';
        h += '<td class="' + c + '">' + (r.d ? (c === 'no' ? 'cut' : (two - 4).toFixed(1) + ' fits') : c === 'ok' ? '1 line' : c === 'two' ? '2 lines' : 'cut') + '</td>';
      });
      h += '</tr>';
    });
    h += '<tr><td class="s">' + esc(S.EPISODE_BADGE) + ' <span>episode badge</span></td><td>' + (m['ep10'] || 0).toFixed(1) + '</td><td></td><td>' + (m['ep11'] || 0).toFixed(1) + '</td><td></td><td colspan="' + rooms.length + '" class="note">Continue: the room the upcoming badge gets is the tile\'s width − 16 − 6 − this</td></tr>';
    wt.innerHTML = h + '</tbody></table>';
    window.UB_WIDTHS = m;
  };

  window.UBKit = K;
})();
