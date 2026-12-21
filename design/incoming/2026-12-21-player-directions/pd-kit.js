/* ================================================================================================
   pd-kit.js — builds every frame of the round from pd-data.js. No literal time, title or string.

   K.FRAMES                 every frame of the round, in order; `id` is the PNG's name
   K.frame(spec)            one screen
       dir    'A' | 'B' | 'C'
       sf     'tv' | 'ph' | 'dk'
       title  PD.SERIES | PD.FILM | PD.NOLOGO
       state  'playing' | 'paused' | 'scrub' | 'tracks' | 'more' | 'speed' | 'episodes' | 'nextup' | 'intro'
       focus  'play' | 'bar' | 'more' | 'm-tracks' | 's2' | 'speed-125' | 'tab-audio_subs' | 'ep1' | 'nu-play' | 'skip'
       skin, chapters, floor
   K.focusSheet()           today's focus beside each direction's, aurora then noir

   Everything that can take focus carries `.fx`; `.focused` on it is the whole of focus (the three
   treatments are in pd-round.css under FOCUS). The kit never draws an edge of its own.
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
    speed: '<svg' + st + '><path d="M4.5 17a8.5 8.5 0 1 1 15 0"/><path d="M12 13l4-4"/></svg>',
    eps:   '<svg' + st + '><rect x="3" y="7" width="14" height="12" rx="2"/><path d="M7 4h12a2 2 0 0 1 2 2v9"/></svg>',
    speaker:'<svg' + st + '><rect x="6" y="2.5" width="12" height="19" rx="3"/><circle cx="12" cy="15.5" r="3.2"/><circle cx="12" cy="7" r="1.1"/></svg>',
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
  /* ▶ inside a ring that is `left` of the way round: the countdown, on the button's own glyph */
  I.count = function (left) {
    var c = 2 * Math.PI * 10.5;
    return '<svg class="count" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" aria-hidden="true"><circle cx="12" cy="12" r="10.5" opacity=".28"/>'
      + '<circle cx="12" cy="12" r="10.5" stroke-linecap="round" stroke-dasharray="' + (c * left).toFixed(2) + ' ' + c.toFixed(2) + '" transform="rotate(-90 12 12)"/>'
      + '<path d="M9.6 7.6v8.8l7-4.4z" fill="currentColor" stroke="none"/></svg>';
  };
  K.I = I;
  function cls(svg, c) { return svg.replace('<svg', '<svg class="' + c + '"'); }

  /* ---- colour: the sampled title colour and the ink it takes (house rule: ink per fill) ---------- */
  function rgb(hex) { var n = parseInt(hex.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; }
  function lin(c) { c /= 255; return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); }
  function lum(c) { return .2126 * lin(c[0]) + .7152 * lin(c[1]) + .0722 * lin(c[2]); }
  function ratio(a, b) { var x = lum(a) + .05, y = lum(b) + .05; return x > y ? x / y : y / x; }
  K.ratio = function (h1, h2) { return ratio(rgb(h1), rgb(h2)); };
  var DARK = '#0a0c13', WHITE = '#ffffff';
  K.inkFor = function (hex) { return K.ratio(hex, WHITE) >= K.ratio(hex, DARK) ? WHITE : DARK; };
  function pcVars(hex) {
    return '--pc:' + hex + ';--pc-rgb:' + rgb(hex).join(',') + ';--pc-ink:' + K.inkFor(hex) + ';';
  }
  K.pcVars = pcVars;

  /* ---- small pieces ----------------------------------------------------------------------------- */
  function pic(kind) { return '<div class="pd-pic pic-' + kind + '"></div>'; }
  function f(spec, name) { return spec.focus === name ? ' focused' : ''; }
  function sel(list) { for (var i = 0; i < list.length; i++) if (list[i].sel) return list[i]; return list[0]; }
  var CK = '<span class="ck" aria-hidden="true">✓</span>';

  function name(t) { return t.show || t.title; }
  /* what is playing (R303): the title's logo, or its name as a plate */
  function logo(t) {
    if (!t.logo) return '<span class="pd-plate">' + esc(name(t)) + '</span>';
    return '<span class="pd-logo ' + t.logo.kind + '" role="img" aria-label="' + esc(name(t)) + '"><i>' + esc(t.logo.parts[0]) + '</i><b>' + esc(t.logo.parts[1]) + '</b></span>';
  }
  function epLine(t) { return S.t('se', { s: t.season, e: t.ep }) + ' · ' + t.epTitle; }
  function meta(t) { return '<span class="pd-meta">' + esc(t.kind === 'film' ? String(t.year) : epLine(t)) + '</span>'; }
  function ident(t, extra, c) { return '<div class="pd-ident' + (c ? ' ' + c : '') + '">' + logo(t) + meta(t) + (extra || '') + '</div>'; }
  /* the wall clock: digits only, never focusable; a screen reader hears "Time 21:14" */
  function clock() {
    return '<span class="pd-clock" role="img" aria-label="' + esc(S.t('time_now', { clock: S.clock() })) + '">' + I.clock + '<span aria-hidden="true">' + S.clock() + '</span></span>';
  }
  function endPill(t) { return '<span class="pd-endpill">' + I.clock + '<span>' + esc(S.t('ends_at', { time: S.endsAt(t) })) + '</span></span>'; }
  function syn(text) { return text ? '<div class="pd-syn">' + esc(text) + '</div>' : ''; }
  function head(spec) {
    var t = spec.title, quiet = spec.dir === 'A' && spec.state === 'paused';
    return '<div class="pd-head">' + ident(t, quiet ? syn(t.synopsis) : '', quiet ? 'quiet' : '') + clock() + '</div>';
  }

  /* ---- the bar and its times -------------------------------------------------------------------- */
  function where(spec) { return spec.state === 'scrub' ? spec.title.scrubTo : spec.title.at; }
  function seek(spec) {
    var t = spec.title, p = S.pct(t), h = '';
    var foc = spec.focus === 'bar' || spec.state === 'scrub';
    var label = S.t('seek_state', { position: S.mmss(where(spec)), duration: S.mmss(t.dur) });
    h += '<div class="pd-seek"><div class="pd-bar-wrap' + (foc ? ' focused' : '') + '" role="slider" aria-label="' + esc(label) + '"><div class="pd-bar">';
    h += '<div class="pd-buf" style="width:' + t.buffered + '%"></div>';
    if (spec.state === 'scrub') {
      var q = S.pct(t, t.scrubTo);
      h += '<div class="pd-played" style="width:' + p + '%"></div>';
      h += '<div class="pd-ahead" style="left:' + p + '%;width:' + (q - p).toFixed(2) + '%"></div>';
      h += ticks(spec) + '<div class="pd-hdl" style="left:' + q + '%"></div>';
    } else h += '<div class="pd-played" style="width:' + p + '%"></div>' + ticks(spec) + '<div class="pd-hdl" style="left:' + p + '%"></div>';
    h += '</div></div>';
    if (spec.state === 'scrub') {
      var ch = '';
      if (spec.chapters && t.chapters) {
        var n = 0; t.chapters.forEach(function (m, i) { if (m * 60 <= t.scrubTo) n = i + 1; });
        ch = '<div class="ch">' + esc(S.t('chapter_n', { n: n })) + '</div>';
      }
      h += '<div class="pd-trick" style="left:' + S.pct(t, t.scrubTo) + '%"><div class="shot">' + pic(t.id) + '</div><div class="tc">' + S.mmss(t.scrubTo) + '</div>' + ch + '</div>';
    }
    return h + '</div>';
  }
  function ticks(spec) {
    var t = spec.title, h = '';
    if (spec.chapters && t.chapters) t.chapters.forEach(function (m, i) { if (i) h += '<div class="pd-tick" style="left:' + (m * 60 / t.dur * 100).toFixed(2) + '%"></div>'; });
    return h;
  }
  function tPos(spec) { return '<span class="pd-t">' + S.mmss(where(spec)) + '</span>'; }
  function ends(spec) { return '<span class="ends">' + esc(S.t('ends_at', { time: S.endsAt({ dur: spec.title.dur, at: where(spec) }) })) + '</span>'; }
  /* remaining, and when it ends — in the same place playing and paused. B's paused page is the one
     exception: it says when under its own big clock, so the bar keeps the remaining time alone. */
  function tEnd(spec) {
    var h = '<span class="pd-t"><span class="rt">' + S.remaining(spec.title, where(spec)) + '</span>';
    if (!(spec.dir === 'B' && spec.state === 'paused')) h += '<span class="sep">·</span>' + ends(spec);
    return h + '</span>';
  }
  function keys(spec) {
    if (spec.sf !== 'tv' || spec.focus !== 'bar') return '';
    return '<span class="pd-keys" aria-hidden="true"><kbd>◀</kbd>−' + S.SKIP.back + ' s · +' + S.SKIP.fwd + ' s<kbd>▶</kbd></span>';
  }
  function times(spec) { return '<div class="pd-times">' + tPos(spec) + keys(spec) + tEnd(spec) + '</div>'; }

  /* ---- controls --------------------------------------------------------------------------------- */
  function playBtn(spec, c) {
    var paused = spec.state === 'paused';
    return '<div class="' + (c || 'pd-play') + ' fx' + f(spec, 'play') + '" role="button" aria-label="' + esc(S.t(paused ? 'play' : 'pause')) + '">' + (paused ? I.play : I.pause) + '</div>';
  }
  /* R244: the amount is written under the arrow */
  function skipBtn(kind) {
    var b = kind === 'b';
    return '<div class="pd-ib skip bare" role="button" aria-label="' + esc(S.t(b ? 'back10' : 'fwd30')) + '">' + (b ? I.back10 : I.fwd30)
      + '<span class="amt" aria-hidden="true">' + (b ? '−' + S.SKIP.back : '+' + S.SKIP.fwd) + '</span></div>';
  }
  function iconBtn(word, icon, c) { return '<div class="pd-ib ' + (c || 'bare') + '" role="button" aria-label="' + esc(S.t(word)) + '">' + icon + '</div>'; }
  function moreBtn(spec) {
    if (spec.sf === 'ph') return '<div class="pd-ib disc fx' + f(spec, 'more') + '" role="button" aria-label="' + esc(S.t('more')) + '">' + I.more + '</div>';
    return '<div class="pd-tc fx' + f(spec, 'more') + '" role="button">' + I.more + '<span>' + esc(S.t('more')) + '</span></div>';
  }
  function nextBtn(spec) {
    if (spec.title.kind !== 'series') return '';
    return '<div class="pd-tc fx' + f(spec, 'next') + '" role="button">' + I.next + '<span>' + esc(S.t('next')) + '</span></div>';
  }
  function volume() { return '<div class="pd-vol" role="slider" aria-label="' + esc(S.t('volume')) + '">' + I.vol + '<span class="trk"><i></i></span></div>'; }
  function zones(l, c, r) { return '<div class="pd-trans"><div class="z l">' + l + '</div><div class="z c">' + c + '</div><div class="z r">' + r + '</div></div>'; }

  /* A / B: ▶ centred, at most three other controls */
  function transAB(spec) {
    if (spec.sf === 'tv') return zones('', playBtn(spec), nextBtn(spec) + moreBtn(spec));
    var c = skipBtn('b') + playBtn(spec) + skipBtn('f');
    if (spec.sf === 'ph') return zones('', c, moreBtn(spec));
    return zones(volume(), c, nextBtn(spec) + moreBtn(spec) + iconBtn('fullscreen', I.full));
  }
  /* C: the chrome is the bar and this one row — the times ride it, ▶ in the middle */
  function transC(spec) {
    if (spec.sf === 'tv') return zones(tPos(spec) + keys(spec), playBtn(spec), tEnd(spec));
    var c = skipBtn('b') + playBtn(spec) + skipBtn('f');
    if (spec.sf === 'ph') return zones(tPos(spec), c, tEnd(spec));
    return zones(tPos(spec) + volume(), c, tEnd(spec) + iconBtn('fullscreen', I.full));
  }

  /* ---- C's tabs ---------------------------------------------------------------------------------- */
  var C_TABS = ['info', 'episodes', 'audio_subs', 'speed', 'speakers'];
  var TAB_OF = { paused: 'info', tracks: 'audio_subs', speed: 'speed', episodes: 'episodes' };
  function cTabs(spec) {
    return C_TABS.filter(function (k) {
      if (k === 'speakers') return spec.sf === 'tv';        /* a TV's own choice; a phone casts instead */
      if (k === 'episodes') return spec.title.kind === 'series';
      return true;
    });
  }
  function tabs(spec, cur, extra, c) {
    var h = '<div class="pd-tabs' + (c ? ' ' + c : '') + '" role="tablist">';
    cTabs(spec).forEach(function (k) {
      h += '<span class="pd-tab fx' + (k === cur ? ' cur' : '') + f(spec, 'tab-' + k) + '" role="tab"' + (k === cur ? ' aria-selected="true"' : '') + '>' + esc(S.t(k)) + '</span>';
    });
    return h + (extra || '') + '</div>';
  }

  /* ---- panel bodies ------------------------------------------------------------------------------ */
  function flag(cc) { return '<span class="pl-flag fi fi-' + cc + '" aria-hidden="true"></span>'; }
  var TICK = '<span class="tick" aria-hidden="true">✓</span>';
  /* R180: every row leads with a flag and a plain word; the format is a word too, never a codec */
  function tracks(spec) {
    var h = '<div class="pd-cols"><div class="col"><div class="colh">' + esc(S.t('tab_audio')) + '</div>';
    S.AUDIO.forEach(function (a, i) {
      h += '<div class="pl-opt fx row' + (a.sel ? ' sel' : '') + f(spec, 'a' + i) + '" role="option"' + (a.sel ? ' aria-selected="true"' : '') + '>' + TICK + flag(a.cc)
        + '<div class="ol"><div class="on2"><span>' + esc(a.label) + '</span><span class="pl-chip fmt">' + esc(S.t(a.fmt)) + '</span></div></div></div>';
    });
    h += '</div><div class="col"><div class="colh">' + esc(S.t('tab_subs')) + '</div>';
    S.SUBS.forEach(function (s, i) {
      var fl = s.off ? '<span class="pl-flag off" aria-hidden="true">' + I.off + '</span>' : flag(s.cc);
      h += '<div class="pl-opt fx row' + (s.sel ? ' sel' : '') + f(spec, 's' + i) + '" role="option"' + (s.sel ? ' aria-selected="true"' : '') + '>' + TICK + fl
        + '<div class="ol"><div class="on2"><span>' + esc(s.off ? S.t('off') : s.label) + '</span>' + (s.sdh ? '<span class="pl-chip">' + esc(S.t('sdh_short')) + '</span>' : '') + '</div></div></div>';
    });
    return h + '</div></div>';
  }
  function speeds(spec) {
    var h = '<div class="pd-speeds" role="listbox">';
    S.SPEEDS.forEach(function (x) {
      var on = x === S.SPEED_SEL;
      h += '<div class="pd-sp fx' + (on ? ' sel' : '') + f(spec, 'speed-' + String(x).replace('.', '')) + '" role="option"' + (on ? ' aria-selected="true"' : '') + '>'
        + '<span class="v">' + (on ? CK : '') + S.speedLabel(x) + '</span>' + (x === 1 ? '<span class="n">' + esc(S.t('speed_normal')) + '</span>' : '') + '</div>';
    });
    return h + '</div><div class="pd-note">' + esc(S.t('playing_at', { x: S.speedLabel(S.SPEED_SEL) })) + '</div>';
  }
  function episodes(spec) {
    var t = spec.title, h = '<div class="pd-eps">';
    S.EPISODES.forEach(function (e, i) {
      var th = e.cur ? pic(t.id) + '<span class="now">' + esc(S.t('now_playing')) + '</span><span class="pg"><i style="width:' + S.pct(t) + '%"></i></span>'
        : pic(e.title ? 'next' : 'blank');
      var mins = e.cur ? Math.round(t.dur / 60) : e.mins;
      h += '<div class="pd-epc fx' + f(spec, 'ep' + i) + '" role="button"><div class="th">' + th + '</div>'
        + '<div class="t">' + esc(e.title ? e.ep + ' · ' + e.title : S.t('episode_n', { n: e.ep })) + '</div>'
        + (mins ? '<div class="s">' + esc(S.t('min', { n: mins })) + '</div>' : '') + '</div>';
    });
    return h + '</div>';
  }
  /* A/B's first level: every row says what it is set to, so most visits end here */
  function moreMenu(spec) {
    var t = spec.title, rows = [
      ['tracks', I.cc, S.t('audio_subs'), sel(S.AUDIO).label + ' · ' + sel(S.SUBS).label],
      ['speed', I.speed, S.t('speed'), S.speedLabel(S.SPEED_SEL)]
    ];
    if (t.kind === 'series') rows.push(['eps', I.eps, S.t('episodes'), S.t('season') + ' ' + t.season]);
    if (spec.sf === 'tv') rows.push(['spk', I.speaker, S.t('speakers'), S.t('this_tv')]);
    if (spec.sf === 'ph') rows.push(['lock', I.lock, S.t('lock'), ''], ['pip', I.pip, S.t('pip'), '']);
    var h = '';
    rows.forEach(function (r) {
      h += '<div class="pd-mrow fx row' + f(spec, 'm-' + r[0]) + '" role="button">' + cls(r[1], 'lead') + '<span class="lbl">' + esc(r[2]) + '</span>'
        + (r[3] ? '<span class="val">' + esc(r[3]) + '</span>' : '') + (r[0] === 'lock' || r[0] === 'pip' ? '' : cls(I.chevR, 'go')) + '</div>';
    });
    return h;
  }
  function crumb(label, back) { return '<div class="pd-crumb">' + (back ? I.chevL : '') + '<span>' + esc(label) + '</span></div>'; }
  function morePanel(spec) {
    var s = spec.state;
    if (s === 'more') return '<div class="pd-panel more">' + crumb(S.t('more')) + moreMenu(spec) + '</div>';
    if (s === 'tracks') return '<div class="pd-panel more wide">' + crumb(S.t('audio_subs'), true) + tracks(spec) + '</div>';
    if (s === 'speed') return '<div class="pd-panel more wide">' + crumb(S.t('speed'), true) + speeds(spec) + '</div>';
    return '';
  }

  /* next episode, as one line of facts */
  function nextFacts(n, withSyn) {
    return '<div class="row1"><div class="th">' + pic('next') + '</div><div style="min-width:0">'
      + '<div class="k">' + esc(S.t('up_next')) + '</div><div class="tt">' + esc(S.t('se', { s: n.season, e: n.ep }) + ' · ' + n.title) + '</div>'
      + '<div class="d">' + esc(S.t('min', { n: n.mins })) + '</div></div></div>' + (withSyn ? syn(n.synopsis) : '');
  }
  /* C · Info: the paused screen's facts, in the panel */
  function infoBody(spec) {
    var t = spec.title;
    var l = '<div class="l">' + (t.kind === 'series' ? '<div class="ept">' + esc(epLine(t)) + '</div>' : '') + syn(t.synopsis) + '</div>';
    var r = t.next ? '<div class="r"><div class="pd-nu">' + nextFacts(t.next, spec.sf !== 'ph') + '</div></div>' : '';
    return '<div class="pd-info">' + l + r + '</div>';
  }
  function cPanel(spec) {
    var cur = TAB_OF[spec.state], extra = '', mini = '';
    if (spec.sf === 'ph') {
      /* the phone's panel takes the transport's place, so its head carries ▶ and where the episode is */
      mini = '<div class="pd-mini" aria-hidden="true"><i style="width:' + S.pct(spec.title) + '%"></i></div>';
      extra = '<div class="acts">' + iconBtn('lock', I.lock) + iconBtn('pip', I.pip) + playBtn(spec, 'pd-ib disc') + '</div>';
    }
    var h = '<div class="pd-panel pd-cpanel">' + mini + tabs(spec, cur, extra) + '<div class="body" role="tabpanel">';
    if (cur === 'info') h += infoBody(spec);
    else if (cur === 'audio_subs') h += tracks(spec);
    else if (cur === 'speed') h += speeds(spec);
    else if (cur === 'episodes') h += episodes(spec);
    return h + '</div></div>';
  }

  /* ---- the one action slot, bottom right --------------------------------------------------------- */
  function slot(spec) {
    var t = spec.title;
    if (spec.state === 'intro') return '<div class="pd-slot-scrim"></div><div class="pd-slot"><div class="pd-btn pri pd-skip fx' + f(spec, 'skip') + '" role="button">' + I.skip + '<span>' + esc(S.t('skip_intro')) + '</span></div></div>';
    if (spec.state !== 'nextup') return '';
    return '<div class="pd-slot-scrim"></div><div class="pd-slot"><div class="pd-panel pd-nu">' + nextFacts(t.next, true)
      + '<div class="acts"><div class="pd-btn pri fx' + f(spec, 'nu-play') + '" role="button">' + I.count(t.countdown / t.countdownFrom) + '<span class="ct">' + esc(S.t('play_in', { secs: t.countdown })) + '</span></div>'
      + '<div class="pd-btn ghost fx' + f(spec, 'nu-credits') + '" role="button">' + esc(S.t('watch_credits')) + '</div></div></div></div>';
  }

  /* ---- phone / desktop top corners: Back, and on the phone the cast button. A TV has neither. ---- */
  function topCorners(spec, withIdent) {
    if (spec.sf === 'tv') return '';
    return '<div class="pd-scrim-top"></div><div class="pd-top">' + iconBtn('back', I.chevL)
      + (withIdent ? ident(spec.title) : '') + '<div class="sp"></div>' + (withIdent ? clock() + '<span class="pd-t"><span class="sep">·</span>' + ends(spec) + '</span>' : '')
      + (spec.sf === 'ph' ? iconBtn('cast', I.cast) : '') + '</div>';
  }

  /* B's paused screen: an editorial page, the backdrop pulled forward */
  function editorial(spec) {
    var t = spec.title, n = t.next;
    return '<div class="pd-edit-wash"></div><div class="pd-edit">' + logo(t)
      + '<div class="kick">' + esc(t.kind === 'series' ? epLine(t) : String(t.year)) + '</div>' + syn(t.synopsis)
      + (n ? '<div class="pd-edit-next"><div class="th">' + pic('next') + '</div><div><div class="l1">' + esc(S.t('next_ep')) + '</div><div class="l2">'
        + esc(S.t('se', { s: n.season, e: n.ep }) + ' · ' + n.title + ' · ' + S.t('min', { n: n.mins })) + '</div></div></div>' : '')
      + '</div><div class="pd-edit-clock"><span class="big" role="img" aria-label="' + esc(S.t('time_now', { clock: S.clock() })) + '"><span aria-hidden="true">' + S.clock() + '</span></span>' + endPill(t) + '</div>';
  }

  /* ================================================================================================
     A frame.
     ================================================================================================ */
  K.frame = function (spec) {
    var t = spec.title, d = spec.dir;
    var chromeUp = spec.state !== 'nextup' && spec.state !== 'intro';
    var cOpen = d === 'C' && !!TAB_OF[spec.state];
    var abOpen = d !== 'C' && ['tracks', 'more', 'speed'].indexOf(spec.state) >= 0;
    var c = ['pd-frame', 'sf-' + spec.sf, 'dir-' + d];
    if (chromeUp) c.push('chrome');
    if (spec.state === 'paused') c.push('paused');
    if (cOpen || abOpen) c.push('panel');
    if (d === 'B' && spec.state === 'paused') c.push('editorial');
    if (spec.floor) c.push('floor');

    var h = '<div class="' + c.join(' ') + '"' + (spec.id ? ' id="' + spec.id + '"' : '') + ' data-skin="' + (spec.skin || 'aurora') + '" style="' + pcVars(t.colour) + '">';
    h += pic(spec.state === 'nextup' ? 'credits' : t.id) + '<div class="pic-dim"></div>';

    if (chromeUp) {
      h += '<div class="pd-chrome"><div class="pd-scrim"></div>';
      if (d === 'B' && spec.state === 'paused') h += editorial(spec);
      if (d === 'C') {
        if (cOpen && spec.sf === 'ph') h += topCorners(spec, true) + cPanel(spec);
        else {
          h += topCorners(spec);
          h += '<div class="pd-group"' + (cOpen ? ' data-lift' : '') + '>' + head(spec) + seek(spec) + transC(spec) + (cOpen ? '' : tabs(spec, null, '', 'pd-strip')) + '</div>';
          if (cOpen) h += cPanel(spec);
        }
      } else {
        var p = morePanel(spec), inGroup = spec.sf !== 'ph';
        h += topCorners(spec);
        h += '<div class="pd-group">' + (inGroup ? p : '') + (d === 'B' && spec.state === 'paused' ? '' : head(spec)) + seek(spec) + times(spec) + transAB(spec) + '</div>' + (inGroup ? '' : p);
      }
      h += '</div>';
    }
    return h + slot(spec) + '</div>';
  };

  /* ================================================================================================
     The round's frames. The brief's states 1–5 on every surface, 6–7 on the TV, and the TV's extras.
     ================================================================================================ */
  (function () {
    var out = [], s = S.SERIES, fl = S.FILM;
    ['A', 'B', 'C'].forEach(function (d) {
      var ab = d !== 'C';
      var tv = [
        ['01-playing', { title: s, state: 'playing', focus: 'play' }],
        ['02-paused', { title: s, state: 'paused', focus: 'play' }],
        ['03-scrub', { title: s, state: 'scrub' }],
        ['04-audio-subs', { title: s, state: 'tracks', focus: 's2' }],
        ['05-next-up', { title: s, state: 'nextup', focus: 'nu-play' }],
        ['05b-skip-intro', { title: s, state: 'intro', focus: 'skip' }],
        ['06-focus-bar', { title: s, state: 'playing', focus: 'bar' }],
        ['07-focus-secondary', ab ? { title: s, state: 'playing', focus: 'more' } : { title: s, state: 'tracks', focus: 'tab-audio_subs' }],
        ab ? ['08-more', { title: s, state: 'more', focus: 'm-tracks' }] : ['08-episodes', { title: s, state: 'episodes', focus: 'ep1' }],
        ['09-speed', { title: s, state: 'speed', focus: 'speed-125' }],
        ['10-chapters', { title: fl, state: 'scrub', chapters: true }],
        ['11-no-logo', { title: S.NOLOGO, state: 'playing', focus: 'play' }],
        ['12-noir', { title: s, state: 'playing', focus: 'play', skin: 'noir' }],
        ['13-tizen-floor', { title: s, state: 'tracks', focus: 's2', floor: true }]
      ];
      var ph = [
        ['01-playing', { title: s, state: 'playing' }],
        ['02-paused', { title: s, state: 'paused' }],
        ['03-scrub', { title: s, state: 'scrub' }],
        ['04-audio-subs', { title: s, state: 'tracks' }],
        ['05-next-up', { title: s, state: 'nextup' }],
        ['05b-skip-intro', { title: s, state: 'intro' }]
      ];
      /* the desktop shows the film where the state allows: a film has no synopsis and no next episode */
      var dk = [
        ['01-playing', { title: fl, state: 'playing' }],
        ['02-paused', { title: s, state: 'paused' }],
        ['03-scrub', { title: fl, state: 'scrub' }],
        ['04-audio-subs', { title: fl, state: 'tracks' }],
        ['05-next-up', { title: s, state: 'nextup' }],
        ['05b-skip-intro', { title: s, state: 'intro' }]
      ];
      [['tv', tv], ['ph', ph], ['dk', dk]].forEach(function (g) {
        g[1].forEach(function (r) {
          var spec = r[1]; spec.dir = d; spec.sf = g[0];
          spec.id = d + '-' + { tv: 'tv', ph: 'phone', dk: 'desktop' }[g[0]] + '-' + r[0];
          out.push(spec);
        });
      });
    });
    K.FRAMES = out;
  })();

  /* ================================================================================================
     The focus sheet (the brief's first amendment): today · A · B · C, at rest and in focus.
     A, B and C's specimens are the frames' own classes — nothing is restyled for the sheet.
     ================================================================================================ */
  function spec2(row, on, col) {
    var foc = on ? ' focused' : '', w = row.word ? S.t(row.word) : '', today = col === 'today';
    switch (row.id) {
      case 'primary': return today ? '<span class="td td-btn pri' + foc + '">' + I.play + esc(w) + '</span>'
        : '<span class="pd-btn pri fx' + foc + '">' + I.play + '<span>' + esc(w) + '</span></span>';
      case 'ghost': return today ? '<span class="td td-btn ghost' + foc + '">' + esc(w) + '</span>'
        : '<span class="pd-btn ghost fx' + foc + '">' + esc(w) + '</span>';
      case 'chip-sel': return today ? '<span class="td td-chip sel' + foc + '">' + esc(S.FOCUS_CHIPS[0]) + '</span>'
        : '<span class="pd-chip sel fx' + foc + '">' + CK + esc(S.FOCUS_CHIPS[0]) + '</span>';
      case 'chip': return today ? '<span class="td td-chip' + foc + '">' + esc(S.FOCUS_CHIPS[1]) + '</span>'
        : '<span class="pd-chip fx' + foc + '">' + esc(S.FOCUS_CHIPS[1]) + '</span>';
      case 'tile': return today ? '<span class="td pd-poster td-tile' + foc + '"></span>' : '<span class="pd-poster fx tile' + foc + '"></span>';
      case 'round': return today ? '<span class="td td-round' + foc + '" aria-label="' + esc(w) + '">' + I.chevL + '</span>'
        : '<span class="pd-ib disc fx' + foc + '" aria-label="' + esc(w) + '">' + I.chevL + '</span>';
      default: return today ? '<span class="td td-round td-play' + foc + '" aria-label="' + esc(w) + '">' + I.pause + '</span>'
        : '<span class="pd-play fx' + foc + '" aria-label="' + esc(w) + '">' + I.pause + '</span>';
    }
  }
  function sheet(skin) {
    var W = S.FOCUS_WORDS, accent = S.TODAY[skin].accent;
    var h = '<div class="fs-sheet" data-skin="' + skin + '"><div class="fs-h1">' + esc(W.title) + '</div><div class="fs-sub">' + esc(W.lede) + '</div>';
    h += '<div class="fs-row head"><div class="fs-lab"></div>';
    S.FOCUS_COLS.forEach(function (c) { h += '<div class="fs-cell' + (c.id === 'today' ? ' today' : '') + '"><div class="fs-col">' + esc(c.name) + '</div><div class="fs-colsub">' + esc(c.sub) + '</div></div>'; });
    h += '</div>';
    S.FOCUS_ROWS.forEach(function (row) {
      var onPic = row.id === 'round' || row.id === 'transport';
      h += '<div class="fs-row' + (row.id === 'tile' ? ' tile' : '') + '"><div class="fs-lab">' + esc(row.label) + '</div>';
      S.FOCUS_COLS.forEach(function (c) {
        /* B outside the player has no picture to take a colour from: it falls back to the skin's accent */
        var style = c.id === 'B' ? ' style="' + pcVars(onPic ? S.SERIES.colour : accent) + '"' : '';
        var cap = c.id === 'today' ? '<div class="fs-cap' + (row.double ? ' bad' : '') + '"><b>' + esc(row.today) + '</b> ' + esc(row.src) + '</div>'
          : row.notes && row.notes[c.id] ? '<div class="fs-cap">' + esc(row.notes[c.id]) + '</div>' : '';
        h += '<div class="fs-cell' + (c.id === 'today' ? ' today' : ' dir-' + c.id) + '"' + style + '><div class="fs-pair' + (onPic ? ' fs-onpic' : '') + '">' + (onPic ? pic('series') : '')
          + '<div class="fs-spec"><div class="box">' + spec2(row, false, c.id) + '</div><div class="w">' + esc(W.rest) + '</div></div>'
          + '<div class="fs-spec"><div class="box">' + spec2(row, true, c.id) + '</div><div class="w">' + esc(W.focused) + '</div></div></div>' + cap + '</div>';
      });
      h += '</div>';
    });
    return h + '</div>';
  }
  K.focusSheet = function () { return '<div class="fs-wrap" id="focus-sheet">' + sheet('aurora') + sheet('noir') + '</div>'; };

  window.PDKit = K;
})();
