/* ================================================================================================
   pd-kit.js — builds every frame of the round from pd-data.js. No literal time, title or string.

   K.FRAMES                 every frame of the round, in order; `id` is the PNG's name
   K.frame(spec)            one screen
       sf      'tv' | 'ph' | 'dk'
       title   PD.SERIES | PD.FILM
       chrome, paused, page          the state classes (see pd-round.css)
       panel   'cols' | 'tabs' | 'more'      col 'audio' | 'subs'      sub 'picture'      tab 'audio' | 'subs' | 'picture'
       slot    'intro' | 'nextup'            auto   Skip Intro is set to Auto: the pill carries the ring
       scrub   the bar is being scrubbed
       focus   'play' | 'bar' | 'tracks' | 'eps' | 'next' | 'a0' 'a1' 'a-out' | 's0'…'s3' 's-pic' | 'v0' 'v1' | 'skip' | 'nu-play' | 'nu-credits'
       paint   'A' (Calm) | 'B' (title colour) | 'C' (ring)        slotPaint  'C' | 'B'
       skin, floor
       all     the motion page's stage: every part is in the DOM and the state classes show it
   K.setting(spec)          the Settings › Playback excerpt with the new row
   K.fit(root)              measures the three lengths the paused page travels by (after fonts)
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
      + esc(S.t('se', { s: n.season, e: n.ep }) + ' · ' + n.title + ' · ' + S.t('min', { n: n.mins })) + '</div></div></div>';
  }
  /* what is playing: the logo and the episode line; paused, the synopsis; on the page, what is next */
  function ident(spec) {
    var t = spec.title, h = logo(t) + meta(t);
    if ((spec.paused || spec.all) && t.synopsis) h += syn(t.synopsis);
    if ((spec.page || spec.all) && t.next) h += nextLine(t.next);
    return '<div class="pd-identwrap cp rise"><div class="pd-ident">' + h + '</div></div>';
  }
  /* the wall clock: digits only, never focusable; a screen reader hears "Time 21:14" */
  function clock(c) {
    return '<span class="pd-clock' + (c ? ' ' + c : '') + '" role="img" aria-label="' + esc(S.t('time_now', { clock: S.clock() })) + '"><span class="ck">' + I.clock + '<span aria-hidden="true">' + S.clock() + '</span></span></span>';
  }

  /* ---- the bar and its times -------------------------------------------------------------------- */
  function where(spec) { return spec.scrub ? spec.title.scrubTo : spec.title.at; }
  function seek(spec) {
    var t = spec.title, p = S.pct(t), h = '';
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
      + esc(S.t('ends_at', { time: S.endsAt({ dur: t.dur, at: at }) })) + '</span></span></div>';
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
  function flag(cc) { return '<span class="pl-flag fi fi-' + cc + '" aria-hidden="true"></span>'; }
  var TICK = '<span class="tick" aria-hidden="true"><span>✓</span></span>';
  /* every row leads with a flag and a plain word; the format is a word too, never a codec */
  function opt(spec, id, on, lead, label, chip) {
    return '<div class="pl-opt fx row' + (on ? ' sel' : '') + f(spec, id) + '" role="option"' + (on ? ' aria-selected="true"' : '') + '>' + TICK + lead
      + '<div class="ol"><div class="on2"><span>' + esc(label) + '</span>' + (chip ? '<span class="pl-chip">' + esc(chip) + '</span>' : '') + '</div></div></div>';
  }
  function audioRows(spec) {
    var h = '';
    S.AUDIO.forEach(function (a, i) { h += opt(spec, 'a' + i, a.sel, flag(a.cc), a.label, S.t(a.fmt)); });
    return h;
  }
  function subRows(spec) {
    var h = '';
    S.SUBS.forEach(function (s, i) {
      h += opt(spec, 's' + i, s.sel, s.off ? '<span class="pl-flag off" aria-hidden="true">' + I.off + '</span>' : flag(s.cc), s.off ? S.t('off') : s.label, s.sdh ? S.t('sdh_short') : '');
    });
    return h;
  }
  function versionRows(spec) {
    var h = '';
    for (var i = 0; i < spec.title.versions; i++) h += opt(spec, 'v' + i, i === 0, '', S.t('version_n', { n: i + 1 }), '');
    return h;
  }
  /* a list's last row: what it is about over what it is set to, and a chevron because it opens */
  function foot(spec, id, key, value) {
    return '<div class="foot"><div class="pd-frow fx row' + f(spec, id) + '" role="button"><div class="l"><div class="k">' + esc(key) + '</div><div class="v">' + esc(value) + '</div></div>' + cls(I.chevR, 'go') + '</div></div>';
  }
  /* where the sound plays is the Android TV's own row (it ships at the end of the Audio list today) */
  function audioFoot(spec) { return spec.sf === 'tv' ? foot(spec, 'a-out', S.t('plays_on'), S.t('this_tv')) : ''; }
  function pictureFoot(spec) { return spec.title.versions >= 2 ? foot(spec, 's-pic', S.t('tab_picture'), S.t('version_n', { n: 1 })) : ''; }
  function col(id, cur, head, rows, ft) {
    return '<div class="col' + (cur ? ' cur' : '') + '" data-col="' + id + '" role="listbox" aria-label="' + esc(head.replace(/<[^>]+>/g, '')) + '"><div class="pd-colh">' + head + '</div><div class="rows">' + rows + '</div>' + ft + '</div>';
  }
  /* the two lists, side by side: what you hear, what you see */
  function colsPanel(spec) {
    var cur = spec.col || 'subs', right;
    if (spec.sub === 'picture') right = col('subs', cur === 'subs', I.chevL + '<span>' + esc(S.t('tab_picture')) + '</span>', versionRows(spec), '');
    else right = col('subs', cur === 'subs', esc(S.t('tab_subs')), subRows(spec), pictureFoot(spec));
    return '<div class="pd-panel" role="dialog" aria-label="' + esc(S.t('audio_subs')) + '"><div class="pd-cols">'
      + col('audio', cur === 'audio', esc(S.t('tab_audio')), audioRows(spec), audioFoot(spec)) + right + '</div></div>';
  }
  /* the alternative: what ships today in this round's paint — one list, the words above it are tabs */
  function tabsPanel(spec) {
    var tabs = ['audio', 'subs'], cur = spec.tab || 'subs', h = '<div class="pd-panel one" role="dialog" aria-label="' + esc(S.t('audio_subs')) + '"><div class="pd-tabs" role="tablist">';
    if (spec.title.versions >= 2) tabs.push('picture');
    tabs.forEach(function (k) { h += '<span class="pd-tab' + (k === cur ? ' cur' : '') + '" role="tab"' + (k === cur ? ' aria-selected="true"' : '') + '><span>' + esc(S.t('tab_' + k)) + '</span></span>'; });
    h += '</div><div class="pd-cols"><div class="col cur" role="listbox"><div class="rows">' + (cur === 'audio' ? audioRows(spec) : cur === 'subs' ? subRows(spec) : versionRows(spec)) + '</div>'
      + (cur === 'audio' ? audioFoot(spec) : '') + '</div></div></div>';
    return h;
  }
  /* the phone's More: what is left once Audio & Subs has its own button */
  function morePanel(spec) {
    var rows = [['lock', I.lock, 'lock'], ['pip', I.pip, 'pip']], h = '';
    if (spec.title.kind === 'series') rows.unshift(['eps', I.eps, 'episodes']);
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

  /* ---- the one action slot, bottom right --------------------------------------------------------- */
  function slot(spec) {
    var t = spec.title, h = '', n = t.next;
    if (!spec.slot && !spec.all) return '';
    /* Skip Intro as it ships: a plain pill when the setting is Prompt; when it is Auto the intro is
       skipped by itself once the seconds run out, and the pill's glyph is that ring */
    if (spec.slot === 'intro' || spec.all) {
      h += '<div class="pd-arr skip"><div class="pd-btn pri pd-skip fx' + f(spec, 'skip') + '" role="button">' + (spec.auto ? I.count(t.countdown / t.countdownFrom) : I.skip) + '<span>' + esc(S.t('skip_intro')) + '</span></div></div>';
    }
    if ((spec.slot === 'nextup' || spec.all) && n) {
      var left = spec.all ? t.countdownFrom : t.countdown;
      h += '<div class="pd-arr nu"><div class="pd-panel pd-nu"><div class="row1"><div class="th">' + pic('next') + '</div><div style="min-width:0">'
        + '<div class="k">' + esc(S.t('up_next')) + '</div><div class="tt">' + esc(S.t('se', { s: n.season, e: n.ep }) + ' · ' + n.title) + '</div>'
        + '<div class="d">' + esc(S.t('min', { n: n.mins })) + '</div></div></div>' + syn(n.synopsis)
        + '<div class="acts"><div class="pd-btn pri fx' + f(spec, 'nu-play') + '" role="button">' + I.count(left / t.countdownFrom) + '<span class="ct">' + esc(S.t('play_in', { secs: left })) + '</span></div>'
        + '<div class="pd-btn ghost fx' + f(spec, 'nu-credits') + '" role="button">' + esc(S.t('watch_credits')) + '</div></div></div></div>';
    }
    return '<div class="pd-slotwrap dir-' + (spec.slotPaint || 'C') + '"><div class="pd-slot-scrim"></div><div class="pd-slot">' + h + '</div></div>';
  }

  /* ---- phone / desktop top strip: Back, the clock and, on the phone, the cast button ------------- */
  function top(spec) {
    return '<div class="pd-top cp">' + iconBtn('back', I.chevL) + '<div class="sp"></div>' + clock() + (spec.sf === 'ph' ? iconBtn('cast', I.cast) : '') + '</div>';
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

    if (spec.chrome || spec.all) {
      var p = panel(spec), inGroup = spec.sf !== 'ph';
      h += '<div class="pd-chrome dir-' + (spec.paint || 'A') + '"><div class="pd-scrim cp"></div>';
      if (spec.page || spec.all) h += '<div class="pd-wash"></div>';
      h += '<div class="pd-corner cp"></div>' + (spec.sf === 'tv' ? clock('cp') : top(spec)) + ident(spec);
      h += '<div class="pd-group">' + (inGroup ? p : '') + seek(spec) + times(spec) + trans(spec) + '</div>' + (inGroup ? '' : p) + '</div>';
    }
    return h + slot(spec) + '</div>';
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
    Array.prototype.forEach.call(frames, function (fr) {
      var id = fr.querySelector('.pd-ident'); if (!id) return;
      var cs = getComputedStyle(fr), pageTop = parseFloat(cs.getPropertyValue('--page-top')), up = parseFloat(cs.getPropertyValue('--logo-up'));
      var y = 0, el = id; while (el && el !== fr) { y += el.offsetTop; el = el.offsetParent; }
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
    var tv = [
      ['01-playing', mk(up, { title: s, focus: 'play' })],
      ['02-playing-film', mk(up, { title: fl, focus: 'play' })],
      ['03-paused', mk(paused, { title: s, focus: 'play' })],
      ['04-paused-page', mk(paused, { title: s, page: true, focus: 'play' })],
      ['05-paused-clear', { title: s, paused: true }],
      ['06-tracks-open', mk(up, { title: s, panel: 'cols', col: 'subs', focus: 's1' })],
      ['07-tracks-left', mk(up, { title: s, panel: 'cols', col: 'audio', focus: 'a0' })],
      ['08-tracks-down', mk(up, { title: s, panel: 'cols', col: 'audio', focus: 'a1' })],
      ['09-tracks-picture', mk(up, { title: fl, panel: 'cols', col: 'subs', focus: 's-pic' })],
      ['10-tracks-picture-open', mk(up, { title: fl, panel: 'cols', col: 'subs', sub: 'picture', focus: 'v0' })],
      ['11-tracks-tabs-subs', mk(up, { title: s, panel: 'tabs', tab: 'subs', focus: 's1' })],
      ['12-tracks-tabs-audio', mk(up, { title: s, panel: 'tabs', tab: 'audio', focus: 'a0' })],
      ['13-skip-intro', { title: s, slot: 'intro', focus: 'skip' }],
      ['14-next-up', { title: s, slot: 'nextup', focus: 'nu-play' }],
      ['15-colour-skip-intro', { title: s, slot: 'intro', focus: 'skip', slotPaint: 'B' }],
      ['16-colour-next-up', { title: s, slot: 'nextup', focus: 'nu-play', slotPaint: 'B' }],
      ['17-colour-playing', mk(up, { title: s, focus: 'play', paint: 'B' })],
      ['18-colour-paused-page', mk(paused, { title: s, page: true, focus: 'play', paint: 'B' })],
      ['19-colour-tracks', mk(up, { title: s, panel: 'cols', col: 'subs', focus: 's1', paint: 'B' })],
      ['20-noir-playing', mk(up, { title: s, focus: 'play', skin: 'noir' })],
      ['21-noir-tracks', mk(up, { title: s, panel: 'cols', col: 'subs', focus: 's1', skin: 'noir' })],
      ['22-scrub', mk(up, { title: s, scrub: true, focus: 'bar' })],
      ['23-focus-audio-subs', mk(up, { title: s, focus: 'tracks' })],
      ['24-floor', mk(up, { title: s, panel: 'cols', col: 'subs', focus: 's1', floor: true })],
      ['25-ring-playing', mk(up, { title: s, focus: 'play', paint: 'C' })],
      ['26-ring-tracks', mk(up, { title: s, panel: 'cols', col: 'subs', focus: 's1', paint: 'C' })],
      ['29-skip-intro-auto', { title: s, slot: 'intro', focus: 'skip', auto: true }]
    ];
    var ph = [
      ['01-playing', mk(up, { title: s })],
      ['02-paused', mk(paused, { title: s })],
      ['03-paused-page', mk(paused, { title: s, page: true })],
      ['04-tracks', mk(up, { title: s, panel: 'cols', col: 'subs' })],
      ['05-more', mk(up, { title: s, panel: 'more' })],
      ['06-skip-intro', { title: s, slot: 'intro' }],
      ['07-next-up', { title: s, slot: 'nextup' }]
    ];
    /* the desktop shows the film where the state allows: a film has no synopsis and no next episode */
    var dk = [
      ['01-playing', mk(up, { title: fl })],
      ['02-paused', mk(paused, { title: s })],
      ['03-paused-page', mk(paused, { title: s, page: true })],
      ['04-tracks', mk(up, { title: fl, panel: 'cols', col: 'subs' })]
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
      { id: 'tv-27-setting-off', sf: 'tv', on: false, focus: true },
      { id: 'tv-28-setting-on', sf: 'tv', on: true, focus: true },
      { id: 'phone-08-setting', sf: 'ph', on: false }
    ];
  })();

  window.PDKit = K;
})();
