/* ================================================================================================
   pd-kit.js — builds every frame of the round from pd-data.js. No literal time, title or string.

   K.FRAMES                 every frame of the round, in order; `id` is the PNG's name
   K.frame(spec)            one screen
       sf      'tv' | 'ph' | 'dk'
       title   PD.SERIES | PD.FILM
       chrome, paused, page          the state classes (see pd-round.css)
       later   seconds gone by on the wall while the film stood still (the page, ten minutes on)
       panel   'cols' | 'tabs' | 'more'      col 'audio' | 'subs' | 'picture'      tab 'audio' | 'subs' | 'picture'
               lvl2  the language with two versions is open      long  the title with twenty subtitle rows
       slot    'intro' | 'nextup'            auto   Skip Intro is set to Auto: the pill carries the ring
               card  'next' | 'scene' | 'end' | 'ask'   the card's four modes, as they ship
       moment  'intro' | 'credits'           where the film is, when it is not the brief's 18:42 (a slot sets it)
       scrub   the bar is being scrubbed
       focus   'play' | 'bar' | 'tracks' | 'eps' | 'next' | 'a0' 'a1' 'a-out' | 's0'…'s19' | 'e0' 'e1' | 'v0' 'v1' | 'skip' | 'nu-play' | 'nu-credits'
       paint   'A' (Calm) | 'B' (title colour)        slotPaint  'A' | 'B'
       skin, floor
       all     the motion page's stage: every part is in the DOM and the state classes show it

   THE CONTROLS ARE IN EVERY FRAME'S DOM, shown or not: the action slot stands on top of them, and
   where it stands is measured from them (K.fit), so it is in the same place whether they are up.
   K.setting(spec)          the Settings › Playback excerpt with the new row
   K.fit(root)              measures the lengths the paused page travels by, and where the slot stands (after fonts)
   K.motionVars()           pd-data.js MOTION as custom properties, for pd-round.css

   Everything that can take focus carries `.fx` and `data-f`; `.focused` on it is the whole of
   focus. The kit never draws an edge of its own.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.PD, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  K.esc = esc;

  /* ---- icons: 24-box, round 2 px stroke, every one carries its own fill/stroke ------------------ */
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var sf = ' viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"';
  var sc = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var I = {
    play:  '<svg' + sf + '><path d="M8 5v14l11-7z"/></svg>',
    pause: '<svg' + sf + '><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>',
    back10:'<svg' + st + '><path d="M11 4 6 9l5 5"/><path d="M6 9h8a5 5 0 0 1 0 10h-3"/></svg>',
    fwd30: '<svg' + st + '><path d="M13 4 18 9l-5 5"/><path d="M18 9h-8a5 5 0 0 0 0 10h3"/></svg>',
    more:  '<svg' + sf + '><circle cx="5" cy="12" r="2"/><circle cx="12" cy="12" r="2"/><circle cx="19" cy="12" r="2"/></svg>',
    next:  '<svg' + sf + '><path d="M5 5v14l10-7z"/><rect x="16" y="5" width="3" height="14" rx="1"/></svg>',
    cc:    '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M9.5 10.2A2.2 2.2 0 0 0 7.8 13.4 2.2 2.2 0 0 0 9.5 14M16 10.2a2.2 2.2 0 0 0-1.7 3.2 2.2 2.2 0 0 0 1.7.6"/></svg>',
    eps:   '<svg' + st + '><rect x="3" y="7" width="14" height="12" rx="2"/><path d="M7 4h12a2 2 0 0 1 2 2v9"/></svg>',
    lock:  '<svg' + st + '><rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/></svg>',
    pip:   '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="2"/><rect x="12" y="11" width="7" height="6" rx="1"/></svg>',
    chevL: '<svg' + sc + '><path d="M15 5 8 12l7 7"/></svg>',
    chevR: '<svg' + sc + '><path d="M9 5l7 7-7 7"/></svg>',
    cast:  '<svg' + st + '><path d="M3 18.5a2.5 2.5 0 0 1 2.5 2.5M3 14.5A6.5 6.5 0 0 1 9.5 21M3 10.5A10.5 10.5 0 0 1 13.5 21"/><path d="M7 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3"/></svg>',
    full:  '<svg' + st + '><path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/></svg>',
    vol:   '<svg' + st + '><path d="M4 9v6h4l5 4V5L8 9z"/><path d="M17 8a5 5 0 0 1 0 8"/></svg>',
    clock: '<svg' + st + '><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/></svg>',
    skip:  '<svg' + sf + '><path d="M4 6v12l8-6zM12 6v12l8-6z"/></svg>',
    off:   '<svg' + st + '><circle cx="12" cy="12" r="8"/><path d="M6.5 17.5l11-11"/></svg>'
  };
  /* ▶ inside a ring that is `left` of the way round: the countdown, on the button's own glyph.
     The ring is one dash as long as the circle, pushed off its end as the seconds fall. */
  var RING = 2 * Math.PI * 10.5;
  K.ringOffset = function (left) { return (RING * (1 - left)).toFixed(2); };
  I.count = function (left) {
    return '<svg class="count" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" aria-hidden="true"><circle cx="12" cy="12" r="10.5" opacity=".28"/>'
      + '<circle class="run" cx="12" cy="12" r="10.5" stroke-dasharray="' + RING.toFixed(2) + ' ' + RING.toFixed(2) + '" style="stroke-dashoffset:' + K.ringOffset(left) + '" transform="rotate(-90 12 12)"/>'
      + '<path d="M9.6 7.6v8.8l7-4.4z" fill="currentColor" stroke="none"/></svg>';
  };
  /* the same ring with nothing in it, on a dark disc: the countdown on the next episode's picture,
     where it is today */
  function ring(left) {
    return '<svg class="count" viewBox="-3 -3 30 30" fill="none" stroke="currentColor" stroke-width="3" aria-hidden="true"><circle class="bg" cx="12" cy="12" r="15" stroke="none"/><circle class="trk" cx="12" cy="12" r="10.5"/>'
      + '<circle class="run" cx="12" cy="12" r="10.5" stroke-linecap="round" stroke-dasharray="' + RING.toFixed(2) + ' ' + RING.toFixed(2) + '" style="stroke-dashoffset:' + K.ringOffset(left) + '" transform="rotate(-90 12 12)"/></svg>';
  }
  K.I = I;
  function cls(svg, c) { return svg.replace('<svg', '<svg class="' + c + '"'); }

  /* ---- colour: the title's colour and the ink it takes (house rule: ink per fill) ---------------- */
  function rgb(hex) { var n = parseInt(hex.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; }
  function lin(c) { c /= 255; return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); }
  function lum(c) { return .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2]); }
  function ratio(a, b) { var x = lum(a) + .05, y = lum(b) + .05; return x > y ? x / y : y / x; }
  K.ratio = function (h1, h2) { return ratio(rgb(h1), rgb(h2)); };
  var DARK = '#0a0c13', WHITE = '#ffffff';
  K.inkFor = function (hex) { return K.ratio(hex, WHITE) >= K.ratio(hex, DARK) ? WHITE : DARK; };
  function pcVars(hex) { return '--pc:' + hex + ';--pc-rgb:' + rgb(hex).join(',') + ';--pc-ink:' + K.inkFor(hex) + ';'; }

  /* pd-data.js MOTION, as the custom properties pd-round.css reads */
  K.motionVars = function () {
    var v = '--c-arrive:' + S.CURVE.arrive + ';--c-travel:' + S.CURVE.travel + ';';
    S.MOTION.forEach(function (m) { v += '--m-' + m.id + ':' + m.ms + 'ms;'; if (m.delay) v += '--m-' + m.id + '-d:' + m.delay + 'ms;'; });
    return '<style>:root{' + v + '}</style>';
  };

  /* ---- small pieces ----------------------------------------------------------------------------- */
  function pic(kind, c) { return '<div class="pd-pic pic-' + kind + (c ? ' ' + c : '') + '"' + (c !== undefined ? ' data-pic="' + kind + '"' : '') + '></div>'; }
  function f(spec, name) { return (spec.focus === name ? ' focused' : '') + '" data-f="' + name; }
  function name(t) { return t.show || t.title; }
  function logo(t) {
    return '<span class="pd-logo ' + t.logo.kind + '" role="img" aria-label="' + esc(name(t)) + '"><i>' + esc(t.logo.parts[0]) + '</i><b>' + esc(t.logo.parts[1]) + '</b></span>';
  }
  function epLine(t) { return S.t('se', { s: t.season, e: t.ep }) + ' · ' + t.epTitle; }
  function meta(t) { return '<span class="pd-meta">' + esc(t.kind === 'film' ? String(t.year) : epLine(t)) + '</span>'; }
  function syn(text) { return text ? '<div class="pd-syn">' + esc(text) + '</div>' : ''; }
  /* the next episode, one line: only the paused page shows it */
  function nextLine(n) {
    return '<div class="pd-next"><div class="th">' + pic('next') + '</div><div><div class="l1">' + esc(S.t('next_ep')) + '</div><div class="l2">'
      + esc(S.t('se', { s: n.season, e: n.ep }) + ' · ' + n.title) + '</div></div></div>';
  }
  /* what is playing: the logo and the episode line; paused, the synopsis; on the page, what is next */
  function ident(spec) {
    var t = spec.title, h = logo(t) + meta(t);
    if ((spec.paused || spec.all) && t.synopsis) h += syn(t.synopsis);
    if ((spec.page || spec.all) && t.next) h += nextLine(t.next);
    return '<div class="pd-identwrap cp rise"><div class="pd-ident">' + h + '</div></div>';
  }
  /* the wall clock: digits only, never focusable; a screen reader hears "Time 21:14" */
  function clock(spec, c) {
    var now = S.clock(later(spec));
    return '<span class="pd-clock' + (c ? ' ' + c : '') + '" role="img" aria-label="' + esc(S.t('time_now', { clock: now })) + '"><span class="ck">' + I.clock + '<span aria-hidden="true">' + now + '</span></span></span>';
  }

  /* ---- where the film is, and what the wall says -------------------------------------------------
     The brief's moment is 18:42 at 21:14. A frame that shows the intro or the credits shows another
     moment of the same evening: the film is somewhere else, and the wall clock is as much earlier or
     later, so "Ends at" does not change. */
  function moment(spec) { return spec.moment || (spec.slot === 'intro' ? 'intro' : spec.slot === 'nextup' ? 'credits' : null); }
  function head(spec) {
    var t = spec.title, m = moment(spec);
    return m === 'intro' && t.introAt != null ? t.introAt : m === 'credits' && t.creditsAt != null ? t.creditsAt : t.at;
  }
  function later(spec) { return (spec.later || 0) + head(spec) - spec.title.at; }

  /* ---- the bar and its times -------------------------------------------------------------------- */
  function where(spec) { return spec.scrub ? spec.title.scrubTo : head(spec); }
  function seek(spec) {
    var t = spec.title, p = S.pct(t, head(spec)), h = '';
    var label = S.t('seek_state', { position: S.mmss(where(spec)), duration: S.mmss(t.dur) });
    h += '<div class="pd-seek cp rise"><div class="pd-bar-wrap' + (spec.focus === 'bar' ? ' focused' : '') + '" data-f="bar" role="slider" aria-label="' + esc(label) + '"><div class="pd-bar">';
    h += '<div class="pd-buf" style="width:' + t.buffered + '%"></div><div class="pd-played" style="width:' + p + '%"></div>';
    if (spec.scrub) {
      var q = S.pct(t, t.scrubTo);
      h += '<div class="pd-ahead" style="left:' + p + '%;width:' + (q - p).toFixed(2) + '%"></div><div class="pd-hdl" style="left:' + q + '%"></div>';
    } else h += '<div class="pd-hdl" style="left:' + p + '%"></div>';
    h += '</div></div>';
    if (spec.scrub) h += '<div class="pd-trick" style="left:' + S.pct(t, t.scrubTo) + '%"><div class="shot">' + pic(t.id) + '</div><div class="tc">' + S.mmss(t.scrubTo) + '</div></div>';
    return h + '</div>';
  }
  /* what a key does, and only on the TV: the bar's two arrows while the bar has focus (the middle of
     the times row); while paused, that Back hides the controls — it already does, and nobody is told
     (the row's left end) */
  function keys(spec) {
    if (spec.sf !== 'tv') return '';
    if (spec.focus === 'bar') return '<span class="pd-keys" aria-hidden="true"><kbd>◀</kbd>−' + S.SKIP.back + ' s · +' + S.SKIP.fwd + ' s<kbd>▶</kbd></span>';
    return '';
  }
  function hint(spec) {
    if (spec.sf !== 'tv' || !(spec.paused || spec.all)) return '';
    return '<span class="pd-keys hint"><kbd>' + esc(S.t('back')) + '</kbd>' + esc(S.t('hide_controls')) + '</span>';
  }
  /* where the film is on the left; on the right what is left of it and when it ends. The time of
     day is not here: it stands alone, top right. */
  function times(spec) {
    var t = spec.title, at = where(spec);
    return '<div class="pd-times cp rise"><span class="pd-t">' + S.mmss(at) + '</span>' + keys(spec)
      + '<span class="pd-t"><span class="rt">' + S.remaining(t, at) + '</span><span class="sep">·</span><span class="ends">'
      + esc(S.t('ends_at', { time: S.endsAt({ dur: t.dur, at: at }, later(spec)) })) + '</span></span></div>';
  }

  /* ---- controls --------------------------------------------------------------------------------- */
  function playBtn(spec) {
    return '<div class="pd-play fx' + f(spec, 'play') + '" role="button" aria-label="' + esc(S.t(spec.paused ? 'play' : 'pause')) + '">'
      + '<span class="g g-pause">' + I.pause + '</span><span class="g g-play">' + I.play + '</span></div>';
  }
  /* the amount is written under the arrow */
  function skipBtn(kind) {
    var b = kind === 'b';
    return '<div class="pd-ib skip bare" role="button" aria-label="' + esc(S.t(b ? 'back10' : 'fwd30')) + '">' + (b ? I.back10 : I.fwd30)
      + '<span class="amt" aria-hidden="true">' + (b ? '−' + S.SKIP.back : '+' + S.SKIP.fwd) + '</span></div>';
  }
  function iconBtn(word, icon, c) { return '<div class="pd-ib ' + (c || 'bare') + '" role="button" aria-label="' + esc(S.t(word)) + '">' + icon + '</div>'; }
  function wordBtn(spec, id, icon, word) { return '<div class="pd-tc fx' + (id === 'tracks' && (spec.panel === 'cols' || spec.panel === 'tabs') ? ' open' : '') + f(spec, id) + '" role="button">' + icon + '<span>' + esc(S.t(word)) + '</span></div>'; }
  function tracksBtn(spec) { return wordBtn(spec, 'tracks', I.cc, 'audio_subs'); }
  function seriesBtns(spec) { return spec.title.kind === 'series' ? wordBtn(spec, 'eps', I.eps, 'episodes') + wordBtn(spec, 'next', I.next, 'next') : ''; }
  function volume() { return '<div class="pd-vol" role="slider" aria-label="' + esc(S.t('volume')) + '">' + I.vol + '<span class="trk"><i></i></span></div>'; }
  function zones(l, c, r) { return '<div class="pd-trans cp rise"><div class="z l">' + l + '</div><div class="z c">' + c + '</div><div class="z r">' + r + '</div></div>'; }
  /* ▶ in the middle. Audio & Subs is the first thing to its right, on every surface, by name. */
  function trans(spec) {
    if (spec.sf === 'tv') return zones(hint(spec), playBtn(spec), tracksBtn(spec) + seriesBtns(spec));
    var c = skipBtn('b') + playBtn(spec) + skipBtn('f');
    if (spec.sf === 'ph') return zones('', c, tracksBtn(spec) + '<div class="pd-ib disc fx' + f(spec, 'more') + '" role="button" aria-label="' + esc(S.t('more')) + '">' + I.more + '</div>');
    return zones(volume(), c, tracksBtn(spec) + seriesBtns(spec) + iconBtn('fullscreen', I.full));
  }

  /* ---- Audio & Subs ----------------------------------------------------------------------------- */
  var CAP = '<span class="pl-flag none" aria-hidden="true">' + I.cc + '</span>', OFF = '<span class="pl-flag off" aria-hidden="true">' + I.off + '</span>';
  /* a language the flag sheet does not carry takes the captions glyph, as it does in the app */
  function flag(cc) { return cc ? '<span class="pl-flag fi fi-' + cc + '" aria-hidden="true"></span>' : CAP; }
  var TICK = '<span class="tick" aria-hidden="true"><span>✓</span></span>';
  /* every row leads with a flag and a plain word; the format is a word too, never a codec.
     o: on, lead, label, chip, more (it opens: "2 versions" and a chevron), sub (a sentence under the name) */
  function opt(spec, id, o) {
    return '<div class="pl-opt fx row' + (o.on ? ' sel' : '') + (o.sub ? ' two' : '') + f(spec, id) + '" role="option"' + (o.on ? ' aria-selected="true"' : '') + '>' + TICK + (o.lead || '')
      + '<div class="ol"><div class="on2"><span>' + esc(o.label) + '</span>' + (o.chip ? '<span class="pl-chip">' + esc(o.chip) + '</span>' : '') + '</div>'
      + (o.sub ? '<div class="os">' + esc(o.sub) + '</div>' : '') + '</div>'
      + (o.more ? '<span class="more">' + esc(o.more) + '</span>' + cls(I.chevR, 'go') : '') + '</div>';
  }
  function audioRows(spec) {
    var h = '';
    S.AUDIO.forEach(function (a, i) { h += opt(spec, 'a' + i, { on: a.sel, lead: flag(a.cc), label: a.label, chip: S.t(a.fmt) }); });
    return h;
  }
  /* the subtitle list. A list longer than the panel shows a window of it round the row in focus:
     { html, from, to, of } says which rows, so the box can say there is more above and below */
  function subRows(spec) {
    var list = spec.long ? S.SUBS_LONG : S.SUBS, n = S.LIST_ROWS[spec.sf], a = 0, b = list.length, h = '';
    if (b > n) { a = Math.max(0, Math.min(b - n, S.LONG_AT - Math.floor(n / 2))); b = a + n; }
    for (var i = a; i < b; i++) {
      var s = list[i];
      h += opt(spec, 's' + i, { on: s.sel, lead: s.off ? OFF : flag(s.cc), label: s.off ? S.t('off') : s.label, more: s.versions ? S.t('versions_count', { n: s.versions.length }) : '' });
    }
    return { html: h, from: a, to: b, of: list.length };
  }
  function rowsBox(r) {
    if (typeof r === 'string') return '<div class="rows">' + r + '</div>';
    if (r.of <= r.to - r.from) return '<div class="rows">' + r.html + '</div>';
    return '<div class="rows cut' + (r.from > 0 ? ' up' : '') + (r.to < r.of ? ' down' : '') + '">' + r.html
      + '<i class="thumb" style="top:' + (r.from / r.of * 100).toFixed(1) + '%;height:' + ((r.to - r.from) / r.of * 100).toFixed(1) + '%"></i></div>';
  }
  /* a language with several versions opens: the same language, one row a version, each with the
     shipped sentence that says what it is */
  function withVersions() { for (var i = 0; i < S.SUBS.length; i++) if (S.SUBS[i].versions) return S.SUBS[i]; return null; }
  function lvl2Head(s) {
    return I.chevL + flag(s.cc) + '<span>' + esc(s.label) + '</span><span class="n">' + esc(S.t('versions_count', { n: s.versions.length })) + '</span>';
  }
  function lvl2Rows(spec, s) {
    var h = '';
    s.versions.forEach(function (v, i) {
      h += opt(spec, 'e' + i, { on: false, label: s.label, chip: v.kind === 'sdh' ? S.t('sound_described') : '', sub: S.t('variant_' + v.kind) });
    });
    return h;
  }
  function pictureRows(spec) {
    var h = '';
    for (var i = 0; i < spec.title.versions; i++) h += opt(spec, 'v' + i, { on: i === 0, label: S.t('version_n', { n: i + 1 }) });
    return h;
  }
  /* a list's last row: what it is about over what it is set to, and a chevron because it opens */
  function foot(spec, id, key, value) {
    return '<div class="foot"><div class="pd-frow fx row' + f(spec, id) + '" role="button"><div class="l"><div class="k">' + esc(key) + '</div><div class="v">' + esc(value) + '</div></div>' + cls(I.chevR, 'go') + '</div></div>';
  }
  /* where the sound plays is the Android TV's own row (it ships at the end of the Audio list today) */
  function audioFoot(spec) { return spec.sf === 'tv' ? foot(spec, 'a-out', S.t('plays_on'), S.t('this_tv')) : ''; }
  function col(id, cur, head, rows, ft, c) {
    return '<div class="col' + (cur ? ' cur' : '') + (c ? ' ' + c : '') + '" data-col="' + id + '" role="listbox" aria-label="' + esc(head.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim()) + '"><div class="pd-colh">' + head + '</div>' + rowsBox(rows) + (ft || '') + '</div>';
  }
  /* the lists, side by side: what you hear, what you read and — on a film that has two — which
     picture. They are the shipped tabs with every list open at once. */
  function colsPanel(spec) {
    var cur = spec.col || 'subs', three = spec.title.versions >= 2, sv = withVersions(), subs;
    if (spec.lvl2) subs = col('subs', cur === 'subs', lvl2Head(sv), lvl2Rows(spec, sv), '', 'lvl2');
    else subs = col('subs', cur === 'subs', esc(S.t('tab_subs')), subRows(spec), '');
    return '<div class="pd-panel' + (three ? ' three' : '') + '" role="dialog" aria-label="' + esc(S.t('audio_subs')) + '"><div class="pd-cols">'
      + col('audio', cur === 'audio', esc(S.t('tab_audio')), audioRows(spec), audioFoot(spec)) + subs
      + (three ? col('picture', cur === 'picture', esc(S.t('tab_picture')), pictureRows(spec), '', 'narrow') : '') + '</div></div>';
  }
  /* beside it: what ships today in this round's paint — one list, and the words above it are tabs */
  function tabsPanel(spec) {
    var tabs = ['audio', 'subs'], cur = spec.tab || 'subs', sv = withVersions(), body;
    var h = '<div class="pd-panel one" role="dialog" aria-label="' + esc(S.t('audio_subs')) + '"><div class="pd-tabs" role="tablist">';
    if (spec.title.versions >= 2) tabs.push('picture');
    tabs.forEach(function (k) { h += '<span class="pd-tab' + (k === cur ? ' cur' : '') + '" role="tab"' + (k === cur ? ' aria-selected="true"' : '') + '><span>' + esc(S.t('tab_' + k)) + '</span></span>'; });
    if (cur === 'subs' && spec.lvl2) body = '<div class="pd-colh">' + lvl2Head(sv) + '</div>' + rowsBox(lvl2Rows(spec, sv));
    else if (cur === 'subs') body = rowsBox(subRows(spec));
    else if (cur === 'audio') body = rowsBox(audioRows(spec)) + audioFoot(spec);
    else body = rowsBox(pictureRows(spec));
    return h + '</div><div class="pd-cols"><div class="col cur' + (spec.lvl2 ? ' lvl2' : '') + '" role="listbox">' + body + '</div></div></div>';
  }
  /* the phone's More: Episodes and Next (a series), Lock, Picture in picture */
  function morePanel(spec) {
    var rows = [['lock', I.lock, 'lock'], ['pip', I.pip, 'pip']], h = '';
    if (spec.title.kind === 'series') rows.unshift(['eps', I.eps, 'episodes'], ['next', I.next, 'next']);
    rows.forEach(function (r) {
      h += '<div class="pd-mrow fx row' + f(spec, 'm-' + r[0]) + '" role="button">' + cls(r[1], 'lead') + '<span class="lbl">' + esc(S.t(r[2])) + '</span></div>';
    });
    return '<div class="pd-panel one" role="dialog" aria-label="' + esc(S.t('more')) + '"><div class="pd-crumb"><span>' + esc(S.t('more')) + '</span></div>' + h + '</div>';
  }
  function panel(spec) {
    if (spec.panel === 'tabs') return tabsPanel(spec);
    if (spec.panel === 'more') return morePanel(spec);
    if (spec.panel === 'cols' || spec.all) return colsPanel(spec);
    return '';
  }

  /* ---- the one action slot: Skip Intro or the card at the credits, above the bar on the right ------
     The card is the shipped card (PlayerScreen.kt CreditsCardMode), in its four modes, and carries what
     the shipped one carries: a kicker, one title line, the next episode's picture with the countdown
     ring on it, two buttons. What each mode says and does is the app's; only the look is this round's. */
  var CARD = {
    next:  { kicker: 'up_next', thumb: true, ring: true, pri: 'play_in', icon: I.play, sec: 'watch_credits' },
    scene: { kicker: 'credits_kicker', badge: 'stinger_badge', title: 'stinger_title', pri: 'skip_to_scene', icon: I.skip, sec: 'watch_credits' },
    end:   { kicker: 'credits_kicker', title: 'end_of_movie', pri: 'skip_credits', icon: I.skip, sec: 'watch_credits' },
    ask:   { kicker: 'still_watching', thumb: true, pri: 'continue_watching', icon: I.play, sec: 'back' }
  };
  function slot(spec) {
    var t = spec.title, h = '', n = t.next;
    if (!spec.slot && !spec.all) return '';
    /* Skip Intro as it ships: a plain pill when the setting is Prompt; when it is Auto the intro is
       skipped by itself once the seconds run out, and the pill's glyph is that ring */
    if (spec.slot === 'intro' || spec.all) {
      h += '<div class="pd-arr skip"><div class="pd-btn pri pd-skip fx' + f(spec, 'skip') + '" role="button">' + (spec.auto ? I.count(t.countdown / t.countdownFrom) : I.skip) + '<span>' + esc(S.t('skip_intro')) + '</span></div></div>';
    }
    if (spec.slot === 'nextup' || spec.all) {
      var mode = spec.card || 'next', c = CARD[mode], left = spec.all ? t.countdownFrom : t.countdown;
      var title = c.title ? S.t(c.title) : S.t('se', { s: n.season, e: n.ep }) + ' · ' + n.title;
      h += '<div class="pd-arr nu"><div class="pd-panel pd-nu ' + mode + '"><div class="row1">';
      /* a film has no next picture: the card is the words and the buttons (today it is a grey box) */
      if (c.thumb) h += '<div class="th">' + pic('next') + (c.ring ? ring(left / t.countdownFrom) : '') + '</div>';
      h += '<div class="tx"><div class="k">' + esc(S.t(c.kicker)) + '</div>' + (c.badge ? '<div class="b"><span aria-hidden="true">★</span>' + esc(S.t(c.badge)) + '</div>' : '')
        + '<div class="tt">' + esc(title) + '</div></div></div>'
        + '<div class="acts"><div class="pd-btn pri fx' + f(spec, 'nu-play') + '" role="button">' + c.icon + '<span class="ct">' + esc(S.t(c.pri, { secs: left })) + '</span></div>'
        + '<div class="pd-btn ghost fx' + f(spec, 'nu-credits') + '" role="button">' + esc(S.t(c.sec)) + '</div></div></div></div>';
    }
    return '<div class="pd-slotwrap dir-' + (spec.slotPaint || 'A') + '"><div class="pd-slot">' + h + '</div></div>';
  }

  /* ---- phone / desktop top strip: Back, the clock and, on the phone, the cast button ------------- */
  function top(spec) {
    return '<div class="pd-top cp">' + iconBtn('back', I.chevL) + '<div class="sp"></div>' + clock(spec) + (spec.sf === 'ph' ? iconBtn('cast', I.cast) : '') + '</div>';
  }

  /* ================================================================================================
     A frame.
     ================================================================================================ */
  K.frame = function (spec) {
    var t = spec.title, c = ['pd-frame', 'pd-shot', 'sf-' + spec.sf];
    if (spec.chrome) c.push('st-chrome');
    if (spec.paused) c.push('st-paused');
    if (spec.page) c.push('st-page');
    if (spec.panel) c.push('st-panel');
    if (spec.slot === 'intro') c.push('st-intro');
    if (spec.slot === 'nextup') c.push('st-nextup');
    if (spec.floor) c.push('floor');

    var h = '<div class="' + c.join(' ') + '"' + (spec.id ? ' id="' + spec.id + '"' : '') + ' data-skin="' + (spec.skin || 'aurora') + '" style="' + pcVars(t.colour) + '">';
    if (spec.all) h += pic(t.id, '') + pic('credits', 'off');
    else h += pic(spec.slot === 'nextup' ? 'credits' : t.id);
    h += '<div class="pic-dim"></div>';

    var p = panel(spec), inGroup = spec.sf !== 'ph';
    h += '<div class="pd-chrome dir-' + (spec.paint || 'A') + '"><div class="pd-scrim cp"></div>';
    if (spec.page || spec.all) h += '<div class="pd-wash"></div>';
    h += '<div class="pd-corner cp"></div>' + (spec.sf === 'tv' ? clock(spec, 'cp') : top(spec)) + ident(spec);
    h += '<div class="pd-group">' + (inGroup ? p : '') + seek(spec) + times(spec) + trans(spec) + '</div>' + (inGroup ? '' : p) + '</div>';
    return h + slot(spec) + '</div>';
  };

  /* the motion page moves its one stage to another moment of the film: the bar, its times, the clock */
  K.moveTo = function (fr, spec) {
    var swap = function (sel, html) { var el = fr.querySelector(sel); if (el) el.outerHTML = html; };
    swap('.pd-seek', seek(spec)); swap('.pd-times', times(spec)); swap('.pd-clock', clock(spec, 'cp'));
  };

  /* ================================================================================================
     The setting. Settings › Playback as it ships, with one new row; off until the viewer turns it on.
     ================================================================================================ */
  K.setting = function (spec) {
    function row(label, on, extra, foc) {
      return '<div class="trow' + (foc ? ' focused' : '') + '" role="switch" aria-checked="' + (on ? 'true' : 'false') + '"><span class="lbl"><span>' + esc(label) + '</span>' + (extra || '') + '</span>'
        + '<span class="pill' + (on ? ' on' : '') + '">' + esc(S.t(on ? 'on' : 'set_off')) + '</span></div>';
    }
    return '<div class="pd-set pd-shot sf-' + spec.sf + '" id="' + spec.id + '" data-skin="aurora"><div class="col"><div class="sec">' + esc(S.t('set_playback')) + '</div>'
      + row(S.t('set_autoplay'), true) + row(S.t('set_still'), false)
      + row(S.t('new_player'), spec.on, '<span class="badge">' + esc(S.t('experimental')) + '</span>', spec.focus)
      + '<div class="help">' + esc(S.t('new_player_sub')) + '</div></div></div>';
  };

  /* ================================================================================================
     The paused page travels by lengths only the laid-out frame knows. Measured once the fonts are in;
     offsetTop and offsetHeight do not see transforms, so a frame can be measured in any state.
     ================================================================================================ */
  K.fit = function (root) {
    var frames = (root || document).querySelectorAll('.pd-frame');
    function topIn(fr, el) { var y = 0; while (el && el !== fr) { y += el.offsetTop; el = el.offsetParent; } return y; }
    Array.prototype.forEach.call(frames, function (fr) {
      var id = fr.querySelector('.pd-ident'), gr = fr.querySelector('.pd-group'); if (!id || !gr) return;
      var cs = getComputedStyle(fr), pageTop = parseFloat(cs.getPropertyValue('--page-top')), up = parseFloat(cs.getPropertyValue('--logo-up'));
      /* the slot stands one gap above the bar, whether the controls are showing or not */
      fr.style.setProperty('--slot-bot', (fr.offsetHeight - topIn(fr, gr) + parseFloat(cs.getPropertyValue('--gap'))).toFixed(1) + 'px');
      var y = topIn(fr, id);
      var lg = id.querySelector('.pd-logo'), sy = id.querySelector('.pd-syn');
      fr.style.setProperty('--syn-drop', (sy ? sy.offsetHeight + parseFloat(getComputedStyle(sy).marginTop) : 0) + 'px');
      fr.style.setProperty('--logo-grow', (lg.offsetHeight * (up - 1)).toFixed(1) + 'px');
      fr.style.setProperty('--page-rise', (y - pageTop).toFixed(1) + 'px');
    });
  };
  /* fit now, and again when each family has really arrived (the logo's height is the font's) */
  K.fitWhenReady = function (root) {
    K.fit(root);
    if (!document.fonts || !document.fonts.load) return;
    Promise.all(['700 40px "Space Grotesk"', '400 40px "Space Grotesk"', '600 20px "Sora"', '400 20px "Sora"', '600 20px "JetBrains Mono"'].map(function (x) {
      return document.fonts.load(x).catch(function () {});
    })).then(function () { K.fit(root); });
  };

  /* ================================================================================================
     The round's frames.
     ================================================================================================ */
  (function () {
    var out = [], s = S.SERIES, fl = S.FILM;
    var up = { chrome: true }, paused = { chrome: true, paused: true };
    function mk(base, more) { var o = {}, k; for (k in base) o[k] = base[k]; for (k in more) o[k] = more[k]; return o; }
    var cols = mk(up, { title: s, panel: 'cols' }), tabs = mk(up, { title: s, panel: 'tabs' });
    var tv = [
      ['01-playing', mk(up, { title: s, focus: 'play' })],
      ['02-playing-film', mk(up, { title: fl, focus: 'play' })],
      ['03-paused', mk(paused, { title: s, focus: 'play' })],
      ['04-paused-page', mk(paused, { title: s, page: true, focus: 'play' })],
      ['05-paused-page-later', mk(paused, { title: s, page: true, focus: 'play', later: S.PAUSED_LATER_S })],
      ['06-paused-clear', { title: s, paused: true }],
      /* the lists side by side */
      ['07-tracks-open', mk(cols, { col: 'subs', focus: 's1' })],
      ['08-tracks-left', mk(cols, { col: 'audio', focus: 'a0' })],
      ['09-tracks-down', mk(cols, { col: 'audio', focus: 'a1' })],
      ['10-tracks-versions', mk(cols, { col: 'subs', lvl2: true, focus: 'e1' })],
      ['11-tracks-long', mk(cols, { col: 'subs', long: true, focus: 's' + S.LONG_AT })],
      ['12-tracks-sound', mk(cols, { col: 'audio', focus: 'a-out' })],
      ['13-tracks-picture', mk(cols, { title: fl, col: 'picture', focus: 'v1' })],
      /* the shipped model, restyled: one list under tabs */
      ['14-tabs-subs', mk(tabs, { tab: 'subs', focus: 's1' })],
      ['15-tabs-audio', mk(tabs, { tab: 'audio', focus: 'a0' })],
      ['16-tabs-versions', mk(tabs, { tab: 'subs', lvl2: true, focus: 'e1' })],
      ['17-tabs-long', mk(tabs, { tab: 'subs', long: true, focus: 's' + S.LONG_AT })],
      ['18-tabs-picture', mk(tabs, { title: fl, tab: 'picture', focus: 'v1' })],
      /* the slot. While the card is up it has the keys, so the controls under it show no focus. */
      ['19-skip-intro', { title: s, slot: 'intro', focus: 'skip' }],
      ['20-skip-intro-auto', { title: s, slot: 'intro', focus: 'skip', auto: true }],
      ['21-skip-intro-controls', mk(up, { title: s, slot: 'intro', focus: 'play' })],
      ['22-next-up', { title: s, slot: 'nextup', focus: 'nu-play' }],
      ['23-next-up-controls', mk(up, { title: s, slot: 'nextup', focus: 'nu-play' })],
      ['24-next-up-scene', { title: fl, slot: 'nextup', card: 'scene', focus: 'nu-play' }],
      ['25-next-up-end', { title: fl, slot: 'nextup', card: 'end', focus: 'nu-play' }],
      ['26-next-up-still-watching', { title: s, slot: 'nextup', card: 'ask', paused: true, focus: 'nu-play' }],
      /* the title's colour switched on: the same frames as 01, 04, 07 and 22 */
      ['27-colour-playing', mk(up, { title: s, focus: 'play', paint: 'B' })],
      ['28-colour-paused-page', mk(paused, { title: s, page: true, focus: 'play', paint: 'B' })],
      ['29-colour-tracks', mk(cols, { col: 'subs', focus: 's1', paint: 'B' })],
      ['30-colour-next-up', { title: s, slot: 'nextup', focus: 'nu-play', slotPaint: 'B' }],
      ['31-noir-playing', mk(up, { title: s, focus: 'play', skin: 'noir' })],
      ['32-noir-tracks', mk(cols, { col: 'subs', focus: 's1', skin: 'noir' })],
      ['33-scrub', mk(up, { title: s, scrub: true, focus: 'bar' })],
      ['34-focus-audio-subs', mk(up, { title: s, focus: 'tracks' })],
      ['35-floor', mk(cols, { col: 'subs', focus: 's1', floor: true })]
    ];
    var ph = [
      ['01-playing', mk(up, { title: s })],
      ['02-paused', mk(paused, { title: s })],
      ['03-paused-page', mk(paused, { title: s, page: true })],
      ['04-tracks', mk(cols, { col: 'subs' })],
      ['05-more', mk(up, { title: s, panel: 'more' })],
      ['06-skip-intro', { title: s, slot: 'intro' }],
      ['07-next-up', mk(up, { title: s, slot: 'nextup' })]
    ];
    /* the desktop shows the film where the state allows: a film has no synopsis and no next episode */
    var dk = [
      ['01-playing', mk(up, { title: fl })],
      ['02-paused', mk(paused, { title: s })],
      ['03-paused-page', mk(paused, { title: s, page: true })],
      ['04-tracks', mk(cols, { title: fl, col: 'subs' })]
    ];
    [['tv', tv], ['ph', ph], ['dk', dk]].forEach(function (g) {
      g[1].forEach(function (r) {
        var spec = r[1]; spec.sf = g[0];
        spec.id = { tv: 'tv', ph: 'phone', dk: 'desktop' }[g[0]] + '-' + r[0];
        out.push(spec);
      });
    });
    K.FRAMES = out;
    K.SETTINGS = [
      { id: 'tv-36-setting-off', sf: 'tv', on: false, focus: true },
      { id: 'tv-37-setting-on', sf: 'tv', on: true, focus: true },
      { id: 'phone-08-setting', sf: 'ph', on: false }
    ];
  })();

  window.PDKit = K;
})();
