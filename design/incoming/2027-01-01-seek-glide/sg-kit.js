/* The seek glide round — draws every frame from sg-data.js. TV sizes are dp × 2 (the 1920 stage), phone sizes are dp at 1 px
   (rendered at --scale 2). No literal time, title or colour: every one is SG's, so the frames and measure.mjs agree.

   SGKit.tvFrames()      the TV's speed-mark frames (question 1)
   SGKit.phoneFrames(s)  the phone's swipe and double-tap frames (questions 2 and 3); s = skin, or null for the options set
   SGKit.place(root)     after layout: puts the upright bar-drag tile over its thumb (the 2026-12-17 round's rule) */
(function () {
  'use strict';
  var D = window.SG, G = D.GEO, K = {};
  var px = function (dp) { return (dp * 2) + 'px'; };
  var esc = function (s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;'); };
  var svgN = 0;   /* every SVG id minted from a counter (PROCESS.md) — none are needed yet, kept for the rule */

  /* ---- the stand-in still (the 2026-12-17 round's markup) ------------------------------------------------ */
  function scene(s) {
    var L = D.look(s);
    var st = '--s0:' + L.sky[0] + ';--s1:' + L.sky[1] + ';--s2:' + L.sky[2] + ';--orb:' + L.orb + ';--ox:' + L.orbX + '%';
    var h = '<div class="scn" style="' + st + '"><div class="orb" style="left:' + L.orbX + '%;top:' + L.orbY + '%"></div>';
    L.ridges.forEach(function (pts, k) {
      var poly = pts.map(function (p) { return p[0] + '% ' + p[1] + '%'; }).join(',') + ',100% 100%,0% 100%';
      h += '<div class="rg k' + k + '" style="clip-path:polygon(' + poly + ')"></div>';
    });
    if (L.water) h += '<div class="wt"></div>';
    return h + '</div>';
  }
  K.scene = scene;

  /* ---- glyphs ------------------------------------------------------------------------------------------------ */
  /* one solid chevron, w × h (in the unit given), pointing the way of travel */
  function chev(dir, w, h, unit, fill) {
    var d = dir > 0 ? 'M0 0L' + w + ' ' + (h / 2) + 'L0 ' + h + 'Z' : 'M' + w + ' 0L0 ' + (h / 2) + 'L' + w + ' ' + h + 'Z';
    return '<svg aria-hidden="true" width="' + (w * unit) + '" height="' + (h * unit) + '" viewBox="0 0 ' + w + ' ' + h + '" style="display:block;flex:none"><path d="' + d + '" fill="' + (fill || 'currentColor') + '"/></svg>';
  }
  K.chev = chev;
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var sf = ' viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"';
  var I = {
    pause: '<svg' + sf + '><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>',
    prev:  '<svg' + sf + '><path d="M19 5v14L9 12z"/><rect x="5" y="5" width="3" height="14" rx="1"/></svg>',
    next:  '<svg' + sf + '><path d="M5 5v14l10-7z"/><rect x="16" y="5" width="3" height="14" rx="1"/></svg>',
    eps:   '<svg' + st + '><rect x="3" y="7" width="14" height="12" rx="2"/><path d="M7 4h12a2 2 0 0 1 2 2v9"/></svg>',
    cc:    '<svg' + st + '><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M9.5 10.2A2.2 2.2 0 0 0 7.8 13.4 2.2 2.2 0 0 0 9.5 14M16 10.2a2.2 2.2 0 0 0-1.7 3.2 2.2 2.2 0 0 0 1.7.6"/></svg>',
    clock: '<svg' + st + '><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/></svg>',
    back10:'<svg' + st + '><path d="M11 4 6 9l5 5"/><path d="M6 9h8a5 5 0 0 1 0 10h-3"/></svg>',
    fwd30: '<svg' + st + '><path d="M13 4 18 9l-5 5"/><path d="M18 9h-8a5 5 0 0 0 0 10h3"/></svg>',
    more:  '<svg' + sf + '><circle cx="5" cy="12" r="2"/><circle cx="12" cy="12" r="2"/><circle cx="19" cy="12" r="2"/></svg>',
    chevL: '<svg' + st + ' stroke-width="2.4"><path d="M15 5 8 12l7 7"/></svg>',
    cast:  '<svg' + st + '><path d="M3 18.5a2.5 2.5 0 0 1 2.5 2.5M3 14.5A6.5 6.5 0 0 1 9.5 21M3 10.5A10.5 10.5 0 0 1 13.5 21"/><path d="M7 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3"/></svg>',
    /* the upright mockup's own (ravilo-mobile-player.css markup) */
    mBack: '<svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg>',
    mB10:  '<svg viewBox="0 0 24 24"><path d="M11 5.2V2.4L6 6.3l5 3.9V7.4a5 5 0 1 1-5 5"/></svg>',
    mF30:  '<svg viewBox="0 0 24 24"><path d="M13 5.2V2.4L18 6.3l-5 3.9V7.4a5 5 0 1 0 5 5"/></svg>',
    mPause:'<svg viewBox="0 0 24 24" fill="currentColor" stroke="none"><rect x="7" y="5" width="3.6" height="14" rx="1.2"/><rect x="13.4" y="5" width="3.6" height="14" rx="1.2"/></svg>',
    mSubs: '<svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="14" rx="2.5"/><path d="M7 14h4M14 14h3"/></svg>',
    mEps:  '<svg viewBox="0 0 24 24"><path d="M4 6h10M4 12h10M4 18h7"/><path d="M17 9l4 3-4 3z"/></svg>',
    mLock: '<svg viewBox="0 0 24 24"><rect x="5" y="11" width="14" height="9" rx="2.2"/><path d="M8.5 11V8.5a3.5 3.5 0 0 1 7 0V11"/></svg>',
    mCast: '<span class="rc-ic"><span class="bx"></span><span class="fl"></span></span>'
  };

  /* ================================================================================================== */
  /* 1 · THE TV                                                                                         */
  /* ================================================================================================== */

  /* The speed mark, in the TV's dp (unit 2 px). dir ±1; x the speed (0: a tap, no mark); top the title's top speed. */
  function streak(dir, len, unit) {
    var S = D.MARK.streak, hh = S.head * unit, tt = S.tail * unit, a = ((hh - tt) / 2).toFixed(2), b = ((hh + tt) / 2).toFixed(2);
    var poly = dir > 0 ? '0 ' + a + 'px,100% 0,100% 100%,0 ' + b + 'px' : '0 0,100% ' + a + 'px,100% ' + b + 'px,0 100%';
    return '<span class="stk" style="width:' + (len * unit).toFixed(1) + 'px;height:' + hh + 'px;clip-path:polygon(' + poly + ')"></span>'; /* a span: the Samsung's screen.css collapses every i inside #ov-track */
  }
  function markHtml(kind, dir, x, unit, top) {
    var M = D.MARK, h = '';
    if (!x) return '';
    if (kind === 'chevrons') {
      for (var i = 0, n = D.chevCount(x, top); i < n; i++) h += chev(dir, M.chev.w, M.chev.h, unit);
      return '<span class="sg-mark">' + h + '</span>';
    }
    if (kind === 'streak') {
      var S = M.streak, st = streak(dir, D.streakLen(x, top), unit), hd = chev(dir, S.chevW, S.chevH, unit);
      return '<span class="sg-mark streak">' + (dir > 0 ? st + hd : hd + st) + '</span>';
    }
    /* number */
    var nn = M.number, c = chev(dir, nn.chevW, nn.chevH, unit) + chev(dir, nn.chevW, nn.chevH, unit);
    var num = '<b style="font-size:' + (nn.sp * unit) + 'px;' + (dir > 0 ? 'margin-left:' : 'margin-right:') + (nn.afterChev * unit) + 'px">' + Math.round(x) + '×</b>';
    return '<span class="sg-mark number">' + (dir > 0 ? '<span class="cc">' + c + '</span>' + num : num + '<span class="cc">' + c + '</span>') + '</span>';
  }
  K.markHtml = markHtml;

  /* the chrome's bottom shade, sampled every 2 dp from the shipped shelf */
  function shadeCss(theme) {
    var stops = [];
    for (var h = 0; h <= G.shadeBand; h += 2) stops.push('rgba(0,0,0,' + D.shade(theme, h).toFixed(4) + ') ' + px(h));
    return 'linear-gradient(to top,' + stops.join(',') + ')';
  }
  function tileLeft(s) {   /* ScrubPreviewTileOverlay: centred on the fraction, clamped to the bar's ends (dp from the screen's left) */
    var x = G.barW * D.frac(s) - G.tileW / 2;
    return G.gutter + Math.min(Math.max(x, 0), G.barW - G.tileW);
  }
  K.tileLeft = tileLeft;

  /* one TV screen. f: {theme, mark, shot (D.TV.*), video: 'picture' | 'white'} */
  function tvStage(f) {
    var T = D.THEMES[f.theme], s = f.shot, at = s.to, h = '';
    h += '<div class="sg-video">' + (f.video === 'white' ? '<div style="position:absolute;inset:0;background:#fff"></div>' : scene(D.playingS)) + '</div>';
    h += '<div class="sg-topshade"></div>';
    h += '<div class="sg-clock" style="top:' + px(G.foot) + ';right:' + px(G.gutter) + '">' + I.clock + '<span>' + D.clock(D.clockAtPlaying) + '</span></div>';
    h += '<div class="sg-shade" style="height:' + px(G.shadeBand) + ';background:' + shadeCss(f.theme) + '"></div>';
    h += '<div class="sg-id" style="left:' + px(G.gutter) + ';bottom:' + px(G.barTop + 10) + '"><div class="lg"><i>' + D.logo[0] + '</i><b>' + D.logo[1] + '</b></div><div class="ln">' + esc(D.se + ' · ' + D.episode) + '</div></div>';
    /* the bar, in focus: thick, the played part and the knob in focusRing over the groove; the knob at the target, a faint mark at
       the real position */
    var pl = D.frac(D.playingS) * 100, hd = D.frac(at) * 100, bf = D.frac(D.bufferedS) * 100;
    h += '<div class="sg-bar" style="left:' + px(G.gutter) + ';right:' + px(G.gutter) + ';bottom:' + px(G.barMid - G.barBand / 2) + ';height:' + px(G.barBand) + '">' +
      '<div class="tr" style="height:' + px(G.barFocus) + ';margin-top:' + px(-G.barFocus / 2) + ';border-radius:' + px(G.barFocus / 2) + ';background:rgba(10,12,19,.6)">' +
      '<div class="bf" style="width:' + bf + '%;background:rgba(255,255,255,.12)"></div><div class="pd" style="width:' + pl + '%;background:' + T.ring + '"></div></div>' +
      '<div class="gh" style="left:' + pl + '%"></div>' +
      '<div class="kn" style="left:' + hd + '%;width:' + px(2 * G.knobFocus) + ';height:' + px(2 * G.knobFocus) + ';margin:' + px(-G.knobFocus) + ' 0 0 ' + px(-G.knobFocus) + ';background:' + T.ring + '"></div></div>';
    h += '<div class="sg-times" style="left:' + px(G.gutter) + ';right:' + px(G.gutter) + ';bottom:' + px(G.timesBottom) + ';height:' + px(G.times) + '"><span>' + D.hms(at) + '</span><span class="sp"></span><span class="lt">' + D.left(at) + '  ·  </span><span>Ends at ' + D.endsAt(at) + '</span></div>';
    var pill = function (g, w) { return '<div class="sg-pill">' + I[g] + '<span>' + w + '</span></div>'; };
    h += '<div class="sg-row" style="left:' + px(G.gutter) + ';right:' + px(G.gutter) + ';bottom:' + px(G.foot) + ';height:' + px(G.row) + '">' +
      '<div class="grp l">' + pill('prev', 'Previous') + pill('eps', 'Episodes') + '</div><div class="sg-play">' + I.pause + '</div>' +
      '<div class="grp r">' + pill('cc', 'Audio &amp; Subs') + pill('next', 'Next') + '</div></div>';
    /* the tile, the time under it, and the mark beside the time on the side of travel */
    var mk = markHtml(f.mark, s.dir, s.x, 2);
    h += '<div class="sg-tile" style="left:' + px(tileLeft(at)) + ';bottom:' + px(G.timeBottom) + ';width:' + px(G.tileW) + '">' +
      '<div class="shot" style="width:' + px(G.tileW) + ';height:' + px(G.tileH) + ';border-radius:' + px(G.tileR) + '">' + scene(at) + '</div>' +
      '<div class="tl" style="margin-top:' + px(G.timeGap) + ';height:' + px(G.timeLine) + '"><span class="tc" style="font-size:' + px(G.timeSp) + '">' + D.hms(at) +
      (mk ? '<span class="sg-mhold ' + (s.dir > 0 ? 'fw' : 'bk') + '" style="' + (s.dir > 0 ? 'left' : 'right') + ':calc(100% + ' + px(D.MARK.gap) + ')">' + mk + '</span>' : '') +
      '</span></div></div>';
    return h;
  }
  K.tvStage = tvStage;

  function cap(tag, title, note, pick) {
    return '<div class="sg-cap"><span class="tag' + (pick ? ' pick' : '') + '">' + tag + '</span><h3>' + title + '</h3>' + (note ? '<p>' + note + '</p>' : '') + '</div>';
  }
  var MARK_NAME = { chevrons: 'A · Chevrons at thresholds', streak: 'B · Streak', number: 'C · Number' };
  var SHOT_NAME = function (s) {
    return s.x ? (s.dir > 0 ? 'Forward' : 'Back') + ', held ' + s.held + ' s — ' + s.x + '×' + (s.top ? ' (the top)' : '') : 'One tap, +' + D.STEP.fwd + ' s — no glide, no mark';
  };
  var GLIDES = function () { var S = D.TV; return [S.h1, S.h2, S.h3, S.h4, S.b2]; };

  K.tvFrames = function () {
    var F = [], S = D.TV, order = [S.tap].concat(GLIDES());
    /* the recommended mark, every shot, all four themes */
    ['aurora', 'midnight', 'noir', 'graphite'].forEach(function (t) {
      order.forEach(function (s) {
        F.push({ id: 'tv-chevrons-' + t + '-' + s.id, theme: t, mark: 'chevrons', shot: s, video: 'picture', pick: true,
          tag: MARK_NAME.chevrons + ' · ' + t, title: SHOT_NAME(s) + ' · ' + D.hms(s.to) });
      });
    });
    /* the two other marks, aurora, every glide */
    ['streak', 'number'].forEach(function (m) {
      GLIDES().forEach(function (s) {
        F.push({ id: 'tv-' + m + '-aurora-' + s.id, theme: 'aurora', mark: m, shot: s, video: 'picture', tag: MARK_NAME[m] + ' · aurora', title: SHOT_NAME(s) + ' · ' + D.hms(s.to) });
      });
    });
    /* the worst case: plain white video, the two themes whose shelf is lightest, and aurora */
    ['aurora', 'noir', 'midnight'].forEach(function (t) {
      F.push({ id: 'tv-chevrons-' + t + '-fwd-held-4s-top-white', theme: t, mark: 'chevrons', shot: S.h4, video: 'white', pick: true,
        tag: MARK_NAME.chevrons + ' · ' + t + ' · white video', title: 'The worst case: plain white video behind the shelf' });
    });
    F.push({ id: 'tv-streak-noir-fwd-held-3s-white', theme: 'noir', mark: 'streak', shot: S.h3, video: 'white',
      tag: MARK_NAME.streak + ' · noir · white video', title: 'The streak over plain white video' });
    return F.map(function (f) {
      return '<div class="sg-frame tv" id="' + f.id + '">' + cap(f.tag, f.title, null, f.pick) + '<div class="sg-stage">' + tvStage(f) + '</div></div>';
    }).join('') + K.tvCompare() + K.tvRamp();
  };

  /* the three marks side by side at stage size: a 384 × 330 px window onto each glide, around the tile */
  K.tvCompare = function () {
    var out = '';
    D.MARK_OPTIONS.forEach(function (m) {
      var w = '';
      GLIDES().forEach(function (s) {
        var cx = (tileLeft(s.to) + G.tileW / 2) * 2, top = 1080 - G.tileTop * 2 - 24, at = s.dir > 0 ? 168 : 216;
        w += '<div class="sg-win"><div class="sg-stage" style="left:' + (at - cx) + 'px;top:' + (-top) + 'px">' + tvStage({ theme: 'aurora', mark: m, shot: s, video: 'picture' }) + '</div>' +
          '<span class="lbl">' + (s.dir > 0 ? 'Forward ' : 'Back ') + s.held + ' s · ' + s.x + '×</span></div>';
      });
      out += '<div class="sg-frame tv" id="tv-compare-' + m + '">' + cap(MARK_NAME[m] + (m === D.MARK_RECOMMENDED ? ' · recommended' : ''), 'The five glides side by side, at stage size (1 px = 1 px of a 1080p set)', null, m === D.MARK_RECOMMENDED) +
        '<div class="sg-wins">' + w + '</div></div>';
    });
    return out;
  };

  /* the ramp, held second by held second: each mark as it grows, and under reduced motion */
  K.tvRamp = function () {
    var out = '', HELD = [0.5, 1, 1.5, 2, 2.5, 3, 3.5, D.heldFor(D.TOP), 4.5];
    D.MARK_OPTIONS.forEach(function (m) {
      var row = function (reduced) {
        return '<div class="sg-ramp">' + HELD.map(function (h) {
          var x = D.speedAt(h), shown = reduced ? D.reducedSpeed(x) : x;
          return '<div class="cell"><div class="pan"><span class="tc">' + D.hms(D.playingS) + '</span><span class="mk">' + markHtml(m, +1, shown, 2) + '</span></div>' +
            '<div class="cap">' + h.toFixed(h === D.heldFor(D.TOP) ? 2 : 1) + ' s · ' + Math.round(x) + '×' + (x >= D.TOP ? ' top' : '') + '</div></div>';
        }).join('') + '</div>';
      };
      out += '<div class="sg-frame tv" id="tv-ramp-' + m + '">' + cap(MARK_NAME[m] + (m === D.MARK_RECOMMENDED ? ' · recommended' : ''),
        'The ramp, by seconds held (30× doubling every 0.8 s to ' + D.TOP + '×) — above as it runs, below under reduced motion', null, m === D.MARK_RECOMMENDED) +
        '<div class="sg-rampwrap"><div class="rl">runs</div>' + row(false) + '<div class="rl">reduced motion</div>' + row(true) + '</div></div>';
    });
    return out;
  };

  /* ================================================================================================== */
  /* 2, 3 · THE PHONE                                                                                   */
  /* ================================================================================================== */
  var P = D.PHONE;

  /* the tile and its bubble: the 2026-12-17 round's .mp-trick, at the phone's 160 × 90 */
  function trick(s) {
    return '<div class="mp-trick" style="--tw:' + P.tile.w + 'px;--th:' + P.tile.h + 'px"><div class="shot">' + scene(s) + '</div><div class="mp-bub on">' + D.hms(s) + '</div></div>';
  }
  var COL_H = P.tile.h + P.bubGap + P.bubH;   /* the tile's column, 128 dp */

  /* a thumb on the glass: the contact disc, the thumb's body running off toward the hand, and the swipe's trail */
  function finger(x, y, from, dir, land) {
    var h = '';
    if (from != null) {
      var a = Math.min(from, x), b = Math.max(from, x);
      h += '<div class="sg-trail" style="left:' + a + 'px;top:' + y + 'px;width:' + (b - a) + 'px"></div>';
      h += '<div class="sg-start" style="left:' + from + 'px;top:' + y + 'px"></div>';
    }
    /* the body: a right thumb, from below right */
    h += '<div class="sg-thumb" style="left:' + x + 'px;top:' + y + 'px;width:' + P.finger.tip + 'px;margin-left:' + (-P.finger.tip / 2) + 'px;height:' + (land ? 300 : 760) + 'px;transform:rotate(' + (land ? -38 : -22) + 'deg)"></div>';
    h += '<div class="sg-tip" style="left:' + x + 'px;top:' + y + 'px;width:' + P.finger.tip + 'px;height:' + P.finger.tip + 'px;margin:' + (-P.finger.tip / 2) + 'px 0 0 ' + (-P.finger.tip / 2) + 'px"></div>';
    return h;
  }
  function tapRing(x, y) { return '<div class="sg-tap" style="left:' + x + 'px;top:' + y + 'px"></div>'; }

  /* ---- upright: HandsetPlayerChrome, as the mockup draws it ------------------------------------------------ */
  function upBar(targetS, tileOnBar) {
    var f = D.frac(targetS), pl = D.frac(D.playingS);
    var h = '<div class="skw"' + (tileOnBar ? ' data-frac="' + f + '"' : '') + '>';
    if (tileOnBar) h += trick(targetS);
    h += '<div class="mp-bar drag"><span class="gh" style="left:' + (pl * 100) + '%"></span><i style="width:' + (pl * 100) + '%"></i><u style="left:' + (f * 100) + '%"></u></div></div>';
    return h + '<div class="mp-t"><span>' + D.hms(targetS) + '</span><span>' + D.hms(D.durationS) + '</span></div>';
  }
  function upRest() {
    var f = D.frac(D.playingS);
    return '<div class="skw"><div class="mp-bar"><i style="width:' + (f * 100) + '%"></i><u style="left:' + (f * 100) + '%"></u></div></div>' +
      '<div class="mp-t"><span>' + D.hms(D.playingS) + '</span><span>' + D.hms(D.durationS) + '</span></div>';
  }
  /* o: {chrome, drag, bar, overlay, ripple, thin} */
  function playerUp(o) {
    var rail = '<div class="mp-rail"><button class="it"><span class="c">' + I.mSubs + '</span><span class="l">Subtitles</span></button>' +
      '<button class="it"><span class="c">' + I.mEps + '</span><span class="l">Episodes</span></button>' +
      '<button class="it"><span class="c">' + I.mLock + '</span><span class="l">Lock</span></button></div>';
    var h = '<div class="mp on' + (o.chrome ? '' : ' hid') + (o.drag ? ' drag' : '') + '">';
    h += '<div class="mp-vid">' + scene(D.playingS) + (o.thin || '') + '</div><div class="mp-sct"></div><div class="mp-scb"></div>';
    if (o.ripple) h += o.ripple;
    h += '<div class="mp-top"><button class="mp-b flat">' + I.mBack + '</button><div class="mp-ttl"><div class="mp-kick">' + D.series + ' · ' + D.se + '</div><div class="mp-nm">' + D.episode + '</div></div>' +
      '<button class="mp-b flat">' + I.mCast + '</button></div>';
    h += '<div class="mp-mid"><div class="mp-sk"><button class="mp-b">' + I.mB10 + '</button><span>10 s</span></div><button class="mp-b big">' + I.mPause + '</button>' +
      '<div class="mp-sk"><button class="mp-b">' + I.mF30 + '</button><span>30 s</span></div></div>';
    h += '<div class="mp-bot">' + rail + (o.bar || upRest()) + '</div>';
    return h + (o.overlay || '') + '</div>';
  }

  /* ---- sideways: the new player's phone surface (calmMetrics(PHONE)) ------------------------------------------ */
  function playerSide(o, skin) {
    var Sd = P.side, C = P.SKINS[skin], at = o.target != null ? o.target : D.playingS, h = '';
    var grad = 'linear-gradient(90deg,' + C.accent + ',' + C.accentS + ')';
    h += '<div class="mp on sg-side' + (o.chrome ? '' : ' hid') + '">';
    h += '<div class="sg-pvid">' + scene(D.playingS) + (o.thin || '') + '</div>';
    if (o.ripple) h += o.ripple;
    if (o.chrome) {
      h += '<div class="sg-ptop"></div><div class="sg-pbot"></div>';
      h += '<div class="sg-pstrip" style="left:' + Sd.padH + 'px;right:' + Sd.padH + 'px;top:' + Sd.padTop + 'px;height:' + Sd.stripH + 'px"><span class="ic">' + I.chevL + '</span><span class="sp"></span>' +
        '<span class="ck">' + I.clock + '<b>' + D.clock(D.clockAtPlaying) + '</b></span><span class="ic">' + I.cast + '</span></div>';
      h += '<div class="sg-pid" style="left:' + Sd.padH + 'px;bottom:' + (Sd.h - Sd.barY + 19.5) + 'px"><div class="lg"><i>' + D.logo[0] + '</i><b>' + D.logo[1] + '</b></div><div class="ln">' + esc(D.se + ' · ' + D.episode) + '</div></div>';
      var pl = D.frac(D.playingS) * 100, hd = D.frac(at) * 100, bf = D.frac(D.bufferedS) * 100, dragging = o.target != null;
      h += '<div class="sg-pbar" style="left:' + Sd.padH + 'px;right:' + Sd.padH + 'px;top:' + (Sd.barY - 12) + 'px">' +
        '<div class="tr"><div class="bf" style="width:' + bf + '%"></div><div class="pd" style="width:' + pl + '%;background:' + grad + '"></div></div>' +
        (dragging ? '<div class="gh" style="left:' + pl + '%"></div>' : '') +
        '<div class="kn' + (dragging ? ' big' : '') + '" style="left:' + hd + '%"></div></div>';
      h += '<div class="sg-ptimes" style="left:' + Sd.padH + 'px;right:' + Sd.padH + 'px;top:' + (Sd.timesY - 10) + 'px"><span>' + D.hms(at) + '</span><span class="sp"></span><span class="lt">' + D.left(at) + '  ·  </span><span class="en">Ends at ' + D.endsAt(at) + '</span></div>';
      h += '<div class="sg-prow" style="left:' + Sd.padH + 'px;right:' + Sd.padH + 'px;top:' + (Sd.rowY - 28) + 'px">' +
        '<div class="c"><span class="sk">' + I.back10 + '<em>−' + D.STEP.back + '</em></span><span class="pp" style="background:' + grad + '">' + I.pause + '</span><span class="sk">' + I.fwd30 + '<em>+' + D.STEP.fwd + '</em></span></div>' +
        '<div class="r"><span class="pill">' + I.cc + '<b>Audio &amp; Subs</b></span><span class="more">' + I.more + '</span></div></div>';
    }
    return h + (o.overlay || '') + '</div>';
  }

  function dev(land, inner, extra, light) {
    return '<div class="sk-dev' + (land ? ' land' : '') + (light ? ' light' : '') + '"><div class="pnch"></div><div class="home"></div>' + inner + (extra || '') + '</div>';
  }

  /* where the tile's column stands, per option (px from the device's top-left; null = on the bar, placed after layout) */
  function column(opt, land, fx, fy) {
    var W = land ? P.side.w : P.up.w, edge = land ? P.side.padH : 12;
    if (opt === 'over-bar') {
      if (!land) return null;
      return { top: P.side.barY - 12 - 6 - COL_H, cx: P.side.padH + (P.side.w - 2 * P.side.padH) * 0 };   /* cx filled by caller */
    }
    if (opt === 'centred-high') {
      if (land) return { top: 24, cx: W / 2 };
      return { top: Math.round((80 + P.up.vidTop) / 2 - COL_H / 2), cx: W / 2 };
    }
    /* near the finger: the column's foot 20 dp above the fingertip's top, centred on it, kept inside the edges */
    return { top: fy - P.finger.tip / 2 - P.finger.clear - COL_H, cx: Math.min(Math.max(fx, edge + P.tile.w / 2), W - edge - P.tile.w / 2) };
  }
  function colHtml(c, s) {
    return '<div class="sg-col" style="left:' + (c.cx - P.tile.w / 2) + 'px;top:' + c.top + 'px;width:' + P.tile.w + 'px">' + trick(s) + '</div>';
  }

  function swipeDev(opt, land, which, skin) {
    var sw = D.SWIPE[which], geo = land ? P.swipe.side : P.swipe.up, g = geo[which], s = sw.to;
    var vidLeft = 0, fy = land ? geo.y : geo.y, fx = vidLeft + g.x1;
    var fing = finger(fx, fy, vidLeft + g.x0, sw.dir, land);
    var light = skin === 'daylight';
    if (land) {
      var c = column(opt, true, fx, fy);
      if (opt === 'over-bar') {
        var bw = P.side.w - 2 * P.side.padH, x = bw * D.frac(s) - P.tile.w / 2;
        c.cx = P.side.padH + Math.min(Math.max(x, 0), bw - P.tile.w) + P.tile.w / 2;
      }
      return dev(true, playerSide({ chrome: true, target: s, overlay: colHtml(c, s) + fing }, skin), '', light);
    }
    if (opt === 'over-bar') return dev(false, playerUp({ chrome: true, drag: true, bar: upBar(s, true), overlay: fing }), '', light);
    var cu = column(opt, false, fx, fy);
    return dev(false, playerUp({ chrome: true, drag: true, bar: upBar(s, false), overlay: colHtml(cu, s) + fing }), '', light);
  }

  /* the double-tap run: three double-taps on the right, +90 s pending */
  function thinBar(skin, land) {
    var C = P.SKINS[skin], pl = D.frac(D.playingS) * 100, tg = D.frac(D.RUN.to) * 100, T = P.thin;
    var pos = land ? 'left:' + P.side.padH + 'px;right:' + P.side.padH + 'px;bottom:28px' : 'left:16px;right:16px;bottom:8px';
    return '<div class="sg-thin" style="' + pos + ';height:' + T.h + 'px"><i class="pd" style="width:' + pl + '%;background:linear-gradient(90deg,' + C.accent + ',' + C.accentS + ')"></i>' +
      '<i class="pn" style="left:' + pl + '%;width:' + (tg - pl) + '%;background:rgba(255,255,255,' + T.pending + ')"></i>' +
      '<b style="left:' + tg + '%;width:' + T.knob + 'px;height:' + T.knob + 'px;margin:' + (-T.knob / 2) + 'px 0 0 ' + (-T.knob / 2) + 'px"></b></div>';
  }
  function runDev(opt, land, skin) {
    var amt = '<b class="am">+' + D.RUN.total + ' s</b>';
    var inner = opt === 'ripple-tile' && land ? '<div class="tbw">' + trick(D.RUN.to) + amt + '</div>' : amt;
    var rip = '<div class="mp-rip r on">' + inner + '</div>';
    var W = land ? P.side.w : P.up.w, tx = W - (land ? 70 : 40), ty = land ? 330 : P.up.vidTop + P.up.vidH - 34;   /* the last tap, low in the right third, clear of the total */
    var thin = opt === 'ripple-bar' ? thinBar(skin, land) : '';
    var o = { chrome: false, ripple: rip, thin: thin, overlay: tapRing(tx, ty) };
    return dev(land, land ? playerSide(o, skin) : playerUp(o), '', skin === 'daylight');
  }

  function phFrame(id, tag, title, note, devs, pick, wide) {
    return '<div class="sg-frame ph' + (wide ? ' wide' : '') + '" id="' + id + '">' + cap(tag, title, note, pick) + '<div class="sk-row">' + devs.join('') + '</div></div>';
  }

  var SW_NAME = { 'over-bar': 'A · Over the bar', 'centred-high': 'B · Centred, above the finger', 'near-finger': 'C · Near the finger' };
  var SW_NOTE = {
    'over-bar': 'Where a bar drag puts it: over the bar at the target, the controls up. Upright the finger on the picture is far above it. Sideways the tile stands in the band where a thumb swipes, so the finger covers it whenever the target and the finger line up — the backward swipe below does.',
    'centred-high': 'A fixed place, centred: sideways at the top of the screen under the strip\'s empty middle, upright in the black above the picture. The bar below still shows the knob at the target. The finger is mid-screen and the tile never moves, so the eye stays put.',
    'near-finger': 'The column stands 20 dp above the fingertip and follows it sideways, kept inside the edges. Never under the finger, but it moves with every movement of the thumb, and the time moves with it.'
  };
  var RUN_NAME = { 'ripple': 'A · The ripple alone', 'ripple-bar': 'B · The ripple and a thin bar', 'ripple-tile': 'C · The ripple and the tile (sideways only)' };
  var RUN_NOTE = {
    'ripple': 'Today\'s ripple with the running total. The controls stay down and the video keeps playing at ' + D.hms(D.playingS) + '; nothing says where ' + D.hms(D.RUN.to) + ' is in the episode.',
    'ripple-bar': 'The ripple, plus a 3 dp bar at the picture\'s foot: played to now, the pending stretch white 60 %, a 10 dp knob at ' + D.hms(D.RUN.to) + '. No times, no buttons; the controls stay down. It goes with the landing.',
    'ripple-tile': 'The ripple carries the tile of ' + D.hms(D.RUN.to) + ' and its time above the total. Sideways the ripple is ' + Math.round(P.side.w * P.rippleW) + ' dp and the tile fits. Upright it does not (157 dp ripple, 160 dp tile), so upright stays A.'
  };

  K.phoneFrames = function (skin) {
    var out = '', sk = skin || 'aurora';
    var swOpts = skin ? [D.SWIPE_RECOMMENDED] : D.SWIPE_OPTIONS, runOpts = skin ? [D.RUN_RECOMMENDED] : D.RUN_OPTIONS;
    var sfx = skin ? '-' + skin : '';
    swOpts.forEach(function (o) {
      var pick = o === D.SWIPE_RECOMMENDED, tag = SW_NAME[o] + (pick ? ' · recommended' : '') + (skin ? ' · ' + skin : '');
      ['fwd', 'back'].forEach(function (w) {
        var sw = D.SWIPE[w], t = (w === 'fwd' ? 'Swiping forward ' : 'Swiping back ') + (sw.by > 0 ? '+' : '−') + D.hms(Math.abs(sw.by)) + ' to ' + D.hms(sw.to);
        out += phFrame('swipe-' + o + '-side-' + w + sfx, tag, t + ' · sideways', skin ? null : SW_NOTE[o], [swipeDev(o, true, w, sk)], pick, true);
        out += phFrame('swipe-' + o + '-up-' + w + sfx, tag, t + ' · upright', skin ? null : SW_NOTE[o], [swipeDev(o, false, w, sk)], pick);
      });
    });
    runOpts.forEach(function (o) {
      var pick = o === D.RUN_RECOMMENDED, tag = RUN_NAME[o] + (pick ? ' · recommended' : '') + (skin ? ' · ' + skin : '');
      var t = 'Three double-taps on the right, +' + D.RUN.total + ' s pending';
      out += phFrame('run-' + o + '-side' + sfx, tag, t + ' · sideways', skin ? null : RUN_NOTE[o], [runDev(o, true, sk)], pick, true);
      if (o !== 'ripple-tile') out += phFrame('run-' + o + '-up' + sfx, tag, t + ' · upright', skin ? null : RUN_NOTE[o], [runDev(o, false, sk)], pick);
    });
    return out;
  };

  /* the upright bar-drag tile: over its thumb, clamped to the bar's ends (the TV's rule; the 2026-12-17 round's script) */
  K.place = function (root) {
    Array.prototype.forEach.call(root.querySelectorAll('.skw[data-frac]'), function (w) {
      var W = w.getBoundingClientRect().width, f = +w.dataset.frac, t = w.querySelector(':scope > .mp-trick');
      var ew = t.getBoundingClientRect().width, x = Math.min(Math.max(W * f - ew / 2, 0), W - ew);
      t.style.left = x + 'px'; t.style.bottom = '22px';
    });
  };

  window.SGKit = K;
})();
