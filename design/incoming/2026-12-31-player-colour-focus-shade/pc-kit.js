/* The player's colour focus over white video — draws every frame from pc-data.js. Every size is dp × 2 (the
   1920 stage), every colour and alpha is PC's, so the frame and measure.mjs read the same numbers. */
(function () {
  'use strict';
  var S = window.PC, G = S.GEO, K = {};
  var px = function (dp) { return (dp * 2) + 'px'; };
  var rgba = function (h, a) { var n = [1, 3, 5].map(function (i) { return parseInt(h.substr(i, 2), 16); }); return 'rgba(' + n.join(',') + ',' + (+a).toFixed(4) + ')'; };
  var esc = function (s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;'); };

  var GL = {
    prev: '<svg viewBox="0 0 24 24"><path d="M18 5L9 12l9 7z" fill="currentColor"/><rect x="5" y="5" width="2.6" height="14" rx="1" fill="currentColor"/></svg>',
    eps: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><rect x="3" y="4" width="18" height="12" rx="2"/><path d="M8 20h8"/></svg>',
    subs: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="M7 15h4M13 15h4M7 11h10"/></svg>',
    next: '<svg viewBox="0 0 24 24"><path d="M6 5l9 7-9 7z" fill="currentColor"/><rect x="16.4" y="5" width="2.6" height="14" rx="1" fill="currentColor"/></svg>',
    pause: '<svg viewBox="0 0 24 24"><rect x="6" y="4.5" width="4" height="15" rx="1" fill="currentColor"/><rect x="14" y="4.5" width="4" height="15" rx="1" fill="currentColor"/></svg>',
    fwd: '<svg viewBox="0 0 24 24"><path d="M2 3l11 9-11 9zM12 3l11 9-11 9z" fill="currentColor"/></svg>',
    play: '<svg viewBox="0 0 24 24"><path d="M5 3l16 9-16 9z" fill="currentColor"/></svg>',
    clock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>'
  };

  /* the chrome's bottom shade: sampled every 2 dp from the shade function, so the CSS gradient is the function */
  function shadeCss(fn) {
    var stops = [];
    for (var h = 0; h <= S.TODAY.band; h += 2) stops.push('rgba(0,0,0,' + fn(h).toFixed(4) + ') ' + px(h));
    return 'linear-gradient(to top,' + stops.join(',') + ')';
  }
  K.shade = function (theme, which) {
    if (which === 'today') return S.shadeToday;
    var v = which === 'deep' ? S.SHELF_REST[theme] : S.SHELF[theme];
    return function (h) { return S.shadeShelf(h, v, S.SHELF_BAR); };
  };

  /* a face: the row's pill or ▶, the slot's buttons. In focus: focusRing, #0a0c13 ink, grown 5 %. */
  function face(on, theme, restBg, extra) {
    return 'background:' + (on ? S.THEMES[theme].ring : restBg) + ';color:' + (on ? S.INK : '#fff') + ';' + (on ? 'transform:scale(' + G.grow + ');' : '') + (extra || '');
  }
  function pill(theme, on, glyph, word) {
    return '<div class="pc-pill" style="' + face(on, theme, 'rgba(255,255,255,.10)') + '">' + GL[glyph] + '<span>' + esc(word) + '</span></div>';
  }

  /* ---- the chrome (controls up) ---------------------------------------------------------------------- */
  function chrome(f) {
    var P = S.PLAYER, T = S.THEMES[f.theme], h = '', bar = f.focus === 'bar';
    h += '<div class="pc-shade" style="height:' + px(S.TODAY.band) + ';background:' + shadeCss(K.shade(f.theme, f.shade)) + '"></div>';
    h += '<div class="pc-top"></div><div class="pc-clock" style="top:' + px(G.foot) + ';right:' + px(G.gutter) + '">' + GL.clock + '<span>' + P.clock + '</span></div>';
    h += '<div class="pc-id" style="left:' + px(G.gutter) + ';bottom:' + px(G.barTop + 10) + '"><div class="lg">' + esc(P.series) + '</div><div class="ln">' + esc(P.line) + '</div></div>';
    /* the bar */
    var th = bar ? G.barFocus : G.barRest, kn = bar ? G.knobFocus : G.knobRest, groove = bar && f.groove;
    var trackBg = groove ? rgba(S.GROOVE.ink, S.GROOVE.a) : 'rgba(255,255,255,' + S.BAR.track + ')';
    var bufBg = groove ? 'rgba(255,255,255,' + S.GROOVE.buffered + ')' : 'rgba(255,255,255,' + S.BAR.buffered + ')';
    var played = bar ? T.ring : 'linear-gradient(90deg,' + T.accent + ',' + T.accentS + ')';
    h += '<div class="pc-bar" style="left:' + px(G.gutter) + ';right:' + px(G.gutter) + ';bottom:' + px(G.barMid - G.barBand / 2) + ';height:' + px(G.barBand) + '">' +
      '<div class="tr" style="height:' + px(th) + ';margin-top:' + px(-th / 2) + ';border-radius:' + px(th / 2) + ';background:' + trackBg + '">' +
      '<div class="bf" style="width:' + P.buffered + '%;background:' + bufBg + '"></div>' +
      '<div class="pd" style="width:' + P.pct + '%;background:' + played + '"></div></div>' +
      '<div class="kn" style="left:' + P.pct + '%;width:' + px(2 * kn) + ';height:' + px(2 * kn) + ';margin:' + px(-kn) + ' 0 0 ' + px(-kn) + ';background:' + (bar ? T.ring : '#fff') + '"></div></div>';
    h += '<div class="pc-times" style="left:' + px(G.gutter) + ';right:' + px(G.gutter) + ';bottom:' + px(G.timesBottom) + ';height:' + px(G.times) + '"><span>' + P.pos + '</span><span class="sp"></span><span class="lt">−' + P.left + '  ·  ' + S.WORDS.endsAt + P.ends + '</span></div>';
    /* the row: Previous · Episodes at the left gutter, ▶ in the middle, Audio & Subs · Next at the right */
    var on = function (k) { return f.focus === k; };
    h += '<div class="pc-row" style="left:' + px(G.gutter) + ';right:' + px(G.gutter) + ';bottom:' + px(G.foot) + ';height:' + px(G.row) + '">' +
      '<div class="grp l">' + pill(f.theme, on('prev'), 'prev', S.WORDS.previous) + pill(f.theme, on('eps'), 'eps', S.WORDS.episodes) + '</div>' +
      '<div class="pc-play" style="' + face(on('play'), f.theme, 'rgba(255,255,255,.14)') + '">' + GL.pause + '</div>' +
      '<div class="grp r">' + pill(f.theme, on('tracks'), 'subs', S.WORDS.audioSubs) + pill(f.theme, on('next'), 'next', S.WORDS.next) + '</div></div>';
    return h;
  }

  /* ---- calmTightShade: six rounded rectangles of falling alpha, no blur ------------------------------- */
  function tight(k, reach, radius) {
    var h = '';
    for (var i = S.TIGHT.steps; i >= 1; i--) {
      var g = reach * i / S.TIGHT.steps, a = k * (1 - (i - 1) / S.TIGHT.steps) / 3;
      h += '<i class="ts" style="left:' + px(-g) + ';top:' + px(-g) + ';right:' + px(-g) + ';bottom:' + px(-g) + ';border-radius:' + px(radius + g) + ';background:rgba(0,0,0,' + a.toFixed(4) + ')"></i>';
    }
    return h;
  }

  /* Skip Intro, focused, at the slot's foot with the controls hidden. today: the shade stays put while the face
     grows (k 0.64); chosen: the shade grows with the face, k per theme. */
  function skip(f) {
    var chosen = f.skip === 'chosen', k = chosen ? S.SKIP_K[f.theme] : S.TIGHT.k;
    var pillH = '<div class="pc-skip" style="height:' + px(G.skipH) + ';border-radius:' + px(G.skipRadius) + ';background:' + rgba(S.SKIP.ground.ink, S.SKIP.ground.a) + '">' +
      '<div class="fc" style="background:' + S.THEMES[f.theme].ring + ';color:' + S.INK + '">' + GL.fwd + '<span>' + esc(S.WORDS.skip) + '</span></div></div>';
    var shade = tight(k, S.TIGHT.reach, G.skipRadius);
    var body = chosen
      ? '<div class="pc-grow" style="transform:scale(' + G.grow + ')">' + shade + pillH + '</div>'
      : shade + '<div class="pc-grow" style="transform:scale(' + G.grow + ')">' + pillH + '</div>';
    return '<div class="pc-slot" style="right:' + px(G.gutter + G.slotEdge) + ';bottom:' + px(G.slotHidden) + '">' + body + '</div>';
  }

  /* the Next-up card, *Spæl um 8s* in focus, at the slot's foot with the controls hidden; its shade unchanged */
  function card(f) {
    var W = S.CARD_WORDS, T = S.THEMES[f.theme];
    var btn = function (on, glyph, word) {
      return '<div class="pc-cbtn" style="height:' + px(G.cardBtnH) + ';' + face(on, f.theme, rgba(S.CARD.btnRest.ink, S.CARD.btnRest.a), on ? '' : 'box-shadow:inset 0 0 0 2px rgba(255,255,255,' + S.CARD.btnLine + ');') + '">' + (glyph ? GL[glyph] : '') + '<span>' + esc(word) + '</span></div>';
    };
    return '<div class="pc-slot" style="right:' + px(G.gutter + G.slotEdge) + ';bottom:' + px(G.slotHidden) + '">' + tight(S.TIGHT.k, S.TIGHT.reachCard, G.cardRadius) +
      '<div class="pc-card" style="border-radius:' + px(G.cardRadius) + ';background:' + rgba(S.CARD.ground.ink, S.CARD.ground.a) + ';box-shadow:inset 0 0 0 2px rgba(255,255,255,' + S.CARD.border + ')">' +
      '<div class="top"><div class="pic" style="background:linear-gradient(160deg,#5d7891,#2a3a4c 60%,#151d27)"><div class="disc"><svg viewBox="0 0 32 32"><circle cx="16" cy="16" r="13" fill="none" stroke="rgba(255,255,255,.3)" stroke-width="4"/><path d="M16 3a13 13 0 1 1-12.4 17" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round"/></svg></div></div>' +
      '<div class="words"><div class="kk">' + esc(W.kicker) + '</div><div class="bg">' + esc(W.big) + '</div><div class="un">' + esc(W.under) + '</div></div></div>' +
      '<div class="acts">' + btn(true, 'play', W.play) + btn(false, null, W.stay) + '</div></div></div>';
  }

  K.frame = function (f) {
    var h = '<div class="pc-video" style="' + S.VIDEO[f.video] + '"></div>';
    if (f.kind === 'chrome') h += chrome(f);
    if (f.kind === 'skip') h += skip(f);
    if (f.kind === 'card') h += card(f);
    return '<div class="pc-frame" id="' + f.id + '">' + h + '</div>';
  };

  /* ---- the frames ------------------------------------------------------------------------------------ */
  var F = [];
  ['aurora', 'graphite', 'midnight', 'noir'].forEach(function (t) {
    var shades = t === 'aurora' || t === 'graphite' ? ['today', 'shelf', 'deep'] : ['today', 'shelf'];
    shades.forEach(function (sh) {
      ['white', 'picture'].forEach(function (v) { F.push({ id: 'row-' + t + '-' + sh + '-' + v, kind: 'chrome', theme: t, shade: sh, video: v, focus: 'play' }); });
    });
    F.push({ id: 'bar-' + t + '-today-white', kind: 'chrome', theme: t, shade: 'today', video: 'white', focus: 'bar' });
    F.push({ id: 'bar-' + t + '-shelf-white', kind: 'chrome', theme: t, shade: 'shelf', video: 'white', focus: 'bar' });
    F.push({ id: 'bar-' + t + '-shelf-groove-white', kind: 'chrome', theme: t, shade: 'shelf', video: 'white', focus: 'bar', groove: true });
    F.push({ id: 'bar-' + t + '-shelf-groove-picture', kind: 'chrome', theme: t, shade: 'shelf', video: 'picture', focus: 'bar', groove: true });
    F.push({ id: 'skip-' + t + '-today-white', kind: 'skip', theme: t, skip: 'today', video: 'white' });
    F.push({ id: 'skip-' + t + '-chosen-white', kind: 'skip', theme: t, skip: 'chosen', video: 'white' });
    F.push({ id: 'skip-' + t + '-chosen-picture', kind: 'skip', theme: t, skip: 'chosen', video: 'picture' });
    F.push({ id: 'card-' + t + '-white', kind: 'card', theme: t, video: 'white' });
  });
  F.push({ id: 'row-aurora-deep-pill-white', kind: 'chrome', theme: 'aurora', shade: 'deep', video: 'white', focus: 'tracks' });
  F.push({ id: 'card-aurora-picture', kind: 'card', theme: 'aurora', video: 'picture' });
  K.FRAMES = F;

  window.PCKit = K;
})();
