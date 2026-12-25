/* ================================================================================================
   hf-kit.js — builds every picture of the round from hf-data.js. It decides nothing: the shipped
   sizes are in hf-round.css (each with its source), the words and stand-ins are hf-data.js's.

   HFKit.frame(spec)       one 1920 × 1080 frame (spec from HF.FRAMES)
   HFKit.at(opt, ms)       the lean's state at a moment of the motion clip (motion.html)
   HFKit.inner(spec)       the inside of a frame, without its wrapper (motion.html redraws this)
   ================================================================================================ */
(function () {
  'use strict';
  var H = window.HF, K = {};
  function esc(s) { return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;'); }
  function rgb(h) { h = h.replace('#', ''); return [0, 2, 4].map(function (i) { return parseInt(h.substr(i, 2), 16); }).join(','); }

  K.vars = function (sk) {
    var c = H.THEMES[sk];
    return ['--bg:' + c.bg, '--bg-rgb:' + rgb(c.bg), '--surface:' + c.surface, '--acc:' + c.accent, '--acc2:' + c.acc2,
      '--ink:' + c.text, '--soft:' + c.soft, '--soft-rgb:' + rgb(c.soft), '--dim:' + c.dim, '--ring:' + c.ring,
      '--grad:linear-gradient(120deg,' + c.accent + ',' + c.acc2 + ')'].join(';');
  };

  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var I = {
    search: '<svg' + st + '><circle cx="11" cy="11" r="7"/><path d="M20 20l-4-4"/></svg>',
    left: '<svg viewBox="0 0 20 32" aria-hidden="true"><path d="M14 4L4 16l10 12" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    right: '<svg viewBox="0 0 20 32" aria-hidden="true"><path d="M6 4l10 12-10 12" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></svg>'
  };

  /* ---- what each option draws, from the state ---------------------------------------------------- */
  function marks(o, s) {
    var hero = s.focus === 'hero', many = !s.n1;
    var m = { dots: many, pill: 'solid', fill: 0, awake: false, dim: false, arrows: false, hint: false, veil: false, line: false, dotsShift: o === 'e' };
    if (o === 'a' && hero) {
      if (!many) m.hint = true;
      else if (s.still) m.awake = true;                 /* no countdown to show: falls back to B */
      else { m.pill = 'count'; m.fill = Math.max(0, Math.min(1, s.t / H.HERO.intervalMs)); }
    }
    if (o === 'b' && hero) { if (many) m.awake = true; else m.hint = true; }
    if (o === 'c' && !hero) m.dim = true;
    if (o === 'e' && hero) { if (many) m.arrows = true; else m.hint = true; }
    if (o === 'd' && !hero) m.veil = true;
    if (o === 'f' && hero) m.line = true;
    return m;
  }

  function drift(ms) { return 1 + (H.HERO.driftTo - 1) * Math.min(1, Math.max(0, ms) / H.HERO.driftMs); }

  function picture(slide, sf) {
    var sl = H.SLIDES[slide];
    if (sl.backdrop) return '<img class="bdimg ' + sf + '" src="' + sl.backdrop + '" alt="">';
    return '<div class="paint-' + sl.paint + '"><i class="sky"></i><i class="sun"></i><i class="isle"></i><i class="isle2"></i><i class="sea"></i></div>';
  }
  function layer(slide, alpha, scale, sf) {
    return '<div class="bd" style="opacity:' + alpha.toFixed(3) + '"><div class="xpic" style="transform:scale(' + scale.toFixed(4) + ')">' + picture(slide, sf) + '</div></div>';
  }

  function logoOrTitle(sl) {
    return sl.logo ? '<img class="xlogo" src="' + sl.logo + '" alt="' + esc(sl.title) + '">' : '<div class="ttl">' + esc(sl.title) + '</div>';
  }

  function dotsHtml(s, m, count) {
    var active = s.slide, h = '';
    for (var i = 0; i < count; i++) {
      if (i === active && m.pill === 'count') h += '<i class="d xon count"><b style="transform:scaleX(' + m.fill.toFixed(3) + ')"></b></i>';
      else h += '<i class="d' + (i === active ? ' xon' : '') + '"></i>';
    }
    var cls = 'dots' + (m.awake ? ' awake' : '') + (m.dotsShift ? ' shifted' : '');
    var out = '<div class="' + cls + '" data-probe="dots">' + h + '</div>';
    if (m.dotsShift) out += '<div class="arrows' + (m.arrows ? ' xon' : '') + '" data-probe="arrows"><span class="ar l">' + I.left + '</span><span class="ar r">' + I.right + '</span></div>';
    return out;
  }
  function hintHtml() { return '<div class="okhint" data-probe="hint"><span class="xkey">OK</span><span>' + esc(H.t('moreInfo')) + '</span></div>'; }

  /* ---- Android TV ------------------------------------------------------------------------------- */
  function atvBar(s) {
    var h = '<div class="bar"><div class="xbrand"><i></i>Ravilo</div><div class="tabs">';
    H.TABS.forEach(function (k, i) { h += '<div class="tab' + (k === 'home' ? ' xsel' : '') + (s.focus === 'bar' && i === 0 ? ' xfocused' : '') + '">' + esc(H.t(k)) + '</div>'; });
    return h + '</div><div class="xsp"></div><div class="xclock">20:14</div><div class="ib">' + I.search + '</div><div class="xav">J</div></div>';
  }
  function row(s, sf) {
    var h = '<div class="rowhead">' + esc(H.ROW_TITLE) + '</div><div class="xtrack">';
    H.CONTINUE.forEach(function (c, i) {
      h += '<div class="xtile' + (s.focus === 'row' && i === 0 ? ' xfocused' : '') + '"><div class="xart" style="background:' + c.grad + '">' +
        (c.img ? '<img src="' + c.img + '" alt="">' : '<span class="ini">' + esc(c.title) + '</span>') +
        (c.pct ? '<div class="prog"><b style="width:' + c.pct + '%"></b></div>' : '') + '</div>' +
        '<div class="cap"><div class="t">' + esc(c.title) + '</div><div class="s">' + esc(c.sub) + '</div></div></div>';
    });
    return h + '</div>';
  }

  function slidesOf(s) {
    var L = [];
    if (s.mix) {
      var prevT = s.fromT != null ? s.fromT : H.HERO.intervalMs + s.t;          /* the outgoing slide kept drifting through its interval */
      if (s.mix[1] > 0) L.push([s.from, s.mix[1], drift(prevT)]);
      L.push([s.slide, s.mix[0], drift(s.t)]);
    } else L.push([s.slide, 1, s.still ? 1 : drift(s.t)]);
    return L;
  }

  function atv(o, s) {
    var m = marks(o, s), sl = H.SLIDES[s.slide], h = '<div class="xhero">';
    slidesOf(s).forEach(function (l) { h += layer(l[0], l[1], l[2], 'atv'); });
    h += '<div class="tint"></div><div class="floor"></div><div class="head"></div>';
    if (m.veil) h += '<div class="veil"></div>';
    h += '<div class="body' + (m.dim ? ' dim' : '') + '"><div class="xbadge">' + esc(sl.badge) + '</div><div class="kick">' + esc(sl.tagline) + '</div>' + logoOrTitle(sl) +
      '<div class="xmeta">' + sl.year + ' · ' + esc(sl.rating) + '</div><div class="xsyn">' + esc(sl.syn) + '</div></div>';
    if (m.dots) h += dotsHtml(s, m, H.SLIDES.length);
    if (m.hint) h += hintHtml();
    if (m.line) h += '<div class="edge-line"></div>';
    h += '</div>';
    return h + row(s, 'atv') + atvBar(s);
  }

  /* ---- Samsung ---------------------------------------------------------------------------------- */
  function tzBar(s) {
    var h = '<div class="bar"><div class="xbrand"><i></i>Ravilo</div><div class="nav">';
    H.TABS.forEach(function (k, i) { h += '<div class="tab' + (k === 'home' ? ' xcur' : '') + (s.focus === 'bar' && i === 0 ? ' xfocused' : '') + '">' + esc(H.t(k)) + '</div>'; });
    return h + '</div><div class="xav">J</div></div>';
  }
  function tz(o, s) {
    var m = marks(o, s), h = '<div class="xhero">';
    slidesOf(s).forEach(function (l) {
      var sl = H.SLIDES[l[0]];
      /* on the Samsung the words are inside the slide and fade with it */
      h += '<div class="slide" style="opacity:' + l[1].toFixed(3) + '"><div class="xpic" style="transform:scale(' + l[2].toFixed(4) + ')">' + picture(l[0], 'tz') + '</div><div class="scrim"></div>' +
        /* every option on the Samsung carries Android TV's floor, under the words: today the dots sit on the raw picture */
        (o !== 'today' ? '<div class="tzfloor"></div>' : '') +
        '<div class="copy' + (m.dim ? ' dim' : '') + '"><div class="kick">' + esc(sl.tagline) + '</div>' + logoOrTitle(sl) + '<div><span class="xbadge">' + esc(sl.badge) + '</span></div>' +
        '<div class="xsyn">' + esc(sl.syn) + '</div></div></div>';
    });
    if (m.dots) h += dotsHtml(s, m, H.SLIDES.length);
    if (m.hint) h += hintHtml();
    h += '</div>';
    return tzBar(s) + h + row(s, 'tz');
  }

  K.inner = function (f) { return f.sf === 'tz' ? tz(f.opt, f.st) : atv(f.opt, f.st); };

  K.frame = function (f) {
    var o = H.OPTIONS.filter(function (x) { return x.id === f.opt; })[0];
    var label = o.name + ' · ' + (f.sf === 'tz' ? 'Samsung' : 'Android TV') + ' · ' + f.st.n + ' ' + f.st.name + (f.theme !== 'aurora' ? ' · ' + f.theme : '');
    return '<section class="hf-frame" id="' + f.id + '"><div class="hf-cap' + (o.fails ? ' failed' : '') + '">' + esc(label) +
      (o.fails ? '<span class="why">Fails: ' + esc(o.fails) + '</span>' : '') + '</div>' +
      '<div class="hf ' + f.sf + '" style="' + K.vars(f.theme) + '">' + K.inner(f) + '</div></section>';
  };

  /* ---- the motion clip's clock ------------------------------------------------------------------
     clip 0 = slide 1's interval starts, focused. 7 s: auto-advance to slide 2. 9 s: Down to the row.
     14 s: auto-advance back to slide 1 (unfocused). */
  K.at = function (ms) {
    var I = H.HERO.intervalMs, n = Math.floor(ms / I), t = ms - n * I, slide = n % 2;
    var s = { n: '', id: '', focus: ms < H.MOTION.focusUntil ? 'hero' : 'row', slide: slide, t: t };
    if (n > 0 && t < H.HERO.fadeInMs) { s.from = 1 - slide; s.mix = [t / H.HERO.fadeInMs, Math.max(0, 1 - t / H.HERO.fadeOutMs)]; }
    return s;
  };

  window.HFKit = K;
})();
