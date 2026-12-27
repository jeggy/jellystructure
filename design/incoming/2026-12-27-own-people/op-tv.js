/* ================================================================================================
   op-tv.js — every TV frame of the round, built from op-data.js. No literal title, count or name.

   ONE STAGE: 1920 × 1080, 1 dp = 2 px. The Timeline page is the adopted Timeline round's:
   gutter 96 · tile 512 × 288 · gap 32 · heading 40 + 20 · track 472 · row gap 72 · app bar 120. The
   header, chips, band headings and captions use ravilo.css's promoted .tl-* rules as they are.

   NEW HERE: the People control (.tl-chip with .tl-faces), Clear (.tl-clear), the picker (.tl-pick), the
   no-match line (.tl-nomatch), a person's band heading (FR-15) and the person's circle (.tl-face).

   SHIPPED, REDRAWN WITH OWN PEOPLE IN THEM:
     the title page's Cast & Crew tab — ravilo.css .dtabs / .dtab / .dgrid / .dgi.dgc (TitleGrid.kt,
       CastCircle.kt: 6 across, an 80 dp face, the name at 13 sp, the role at 11 sp; no photo → the
       first letter on surfaceVariant in textSecondary)
     the person page's header — ravilo.css .browsehead.pphead .bhline .bhphoto (PersonProfile.kt:
       a 35 × 52 dp portrait, the name as the page title, More only when there is a biography or a date)

   spec:
     lang 'en'|'da'|'fo'   skin 'aurora'|'midnight'|'noir'   order   group ('people' is FR-15)
     picked   [ids]  the People filter (FR-14)
     pick     true: the picker is open (with `picked` checked)
     pop      'group': the Group list is open
     scroll   'top' | a row key | 'end'
     focus    'tile:<row>:<i>' | 'chip-order' | 'chip-group' | 'chip-people' | 'clear' | 'pick:<i>' | 'opt:<i>'
     view     'cast' | 'person' | 'faces'  (otherwise the Timeline page)
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var st = ' viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';
  var I = {
    chev:   '<svg' + st + '><path d="M6 9.5l6 6 6-6"/></svg>',
    check:  '<svg' + st + ' stroke-width="2.8"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    x:      '<svg' + st + ' stroke-width="2.6"><path d="M6.5 6.5l11 11M17.5 6.5l-11 11"/></svg>',
    search: '<svg' + st + '><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/></svg>'
  };

  /* a person's circle: the stand-in "photo" is a flat colour and a drawn silhouette, never a photograph.
     No photo: the first letter, as CastCircle draws it. */
  var SIL = '<svg viewBox="0 0 100 100" aria-hidden="true"><g class="sil"><circle cx="50" cy="40" r="19"/><path d="M14 100c2-22 18-34 36-34s34 12 36 34z"/></g></svg>';
  K.face = function (p, extra) {
    /* an <i>, not a <span>: ravilo.css's `.tl-band-h span` (the count) would otherwise give it a margin */
    if (p.photo) return '<i class="tl-face ph-' + p.photo + (extra || '') + '" role="img" aria-label="' + esc(p.name) + '">' + SIL + '</i>';
    return '<i class="tl-face ini' + (extra || '') + '" role="img" aria-label="' + esc(p.name) + '">' + esc(p.name.charAt(0)) + '</i>';
  };

  var G = { gut: 96, barH: 120, headTop: 150, headH: 64, headGap: 40, tileW: 512, gap: 32, rhH: 40, rhPad: 20, trackPad: 40, rowGap: 72, safeB: 54 };
  G.trackH = G.trackPad + 288 + 16 + 46 + 36 + G.trackPad;

  function fx(spec, name) { return spec.focus === name ? ' focused' : ''; }

  /* ---- the page as rows -------------------------------------------------------------------------- */
  function rowsFor(spec) {
    var L = spec.lang, rows = [];
    rows.push({ key: 'cw', label: S.T(L, 'continue'), items: S.CONTINUE.map(function (c) { return { v: S.byTitle(c.t), pct: c.pct }; }) });
    if (spec.otd) {
      var o = S.onThisDayOf(spec.picked);
      if (o.length) rows.push({ key: 'otd', label: S.T(L, 'onThisDay'), count: o.length, otd: true, items: o.map(function (v) { return { v: v }; }) });
    }
    S.bandsOf(L, spec.order, spec.group, spec.picked).forEach(function (b) {
      rows.push({ key: b.key, label: b.label, person: b.person, count: b.items.length, items: b.items.map(function (v) { return { v: v }; }) });
    });
    return rows;
  }
  function layout(spec, rows, nomatch) {
    var y = G.headH + G.headGap;
    rows.forEach(function (r) {
      r.y = y; r.headed = r.label != null;
      r.artY = y + (r.headed ? G.rhH + G.rhPad : 0) + G.trackPad;
      r.h = (r.headed ? G.rhH + G.rhPad : 0) + G.trackH;
      y += r.h + G.rowGap;
    });
    if (nomatch) nomatch.y = y;
    var scroll = 0;
    if (spec.scroll === 'end') { var last = rows[rows.length - 1]; scroll = last.y + last.h - (1080 - G.safeB - G.headTop); }
    else if (spec.scroll && spec.scroll !== 'top') rows.forEach(function (r) { if (r.key === spec.scroll) scroll = r.y; });
    return scroll;
  }

  function picture(v) {
    if (!v.pic) return '<div class="pic fb" style="background:linear-gradient(180deg,hsl(' + S.hue(v.t) + ',38%,22%),var(--card))"><span>' + esc(v.t) + '</span></div>';
    return '<div class="pic sc-' + v.pic + '"></div>';
  }
  function tile(spec, it, x, y, focused, otd) {
    var v = it.v, L = spec.lang, watched = v.watched && it.pct == null;
    var cap = it.pct != null ? S.T(L, 'minLeft', { n: Math.round(v.min * (100 - it.pct) / 100) }) : S.caption(L, v, otd);
    var h = '<div class="op-tile' + (focused ? ' focused' : '') + (watched ? ' watched' : '') + '" style="left:' + x + 'px;top:' + y + 'px"><div class="art">' + picture(v);
    if (watched) h += '<div class="dim"></div><span class="wbadge" aria-hidden="true">' + I.check + '</span>';
    if (it.pct != null) h += '<div class="pbar"><i style="width:' + it.pct + '%"></i></div>';
    return h + '<div class="ring"></div></div><div class="tt">' + esc(v.t) + '</div><div class="tl-cap">' + esc(cap) + '</div></div>';
  }

  /* the People control: the word, or — with people picked — their faces and up to two names, then +n */
  function peopleLabel(L, picked) {
    var ns = picked.map(function (id) { return S.person(id).name; });
    return ns.length <= 2 ? ns.join(', ') : ns.slice(0, 2).join(', ') + ' +' + (ns.length - 2);
  }
  function header(spec) {
    var L = spec.lang, picked = spec.picked || [];
    var h = '<div class="tl-hdr"><h1>' + esc(S.COLLECTION) + '</h1>';
    h += '<div class="tl-chip' + fx(spec, 'chip-order') + '" data-chip="chip-order"><span>' + esc(S.T(L, 'order') + ': ' + S.T(L, spec.order)) + '</span>' + I.chev + '</div>';
    h += '<div class="tl-chip' + fx(spec, 'chip-group') + (spec.pop === 'group' ? ' open' : '') + '" data-chip="chip-group"><span>' + esc(S.T(L, 'group') + ': ' + S.T(L, spec.group)) + '</span>' + I.chev + '</div>';
    if (S.PEOPLE.length) {   /* FR-14: drawn only when someone is credited in the collection */
      h += '<div class="tl-chip' + (picked.length ? ' picked' : '') + fx(spec, 'chip-people') + (spec.pick ? ' open' : '') + '" data-chip="chip-people" role="button" aria-haspopup="listbox" aria-label="' + esc(S.T(L, 'people') + (picked.length ? ': ' + picked.map(function (id) { return S.person(id).name; }).join(', ') : '')) + '">';
      if (picked.length) {
        h += '<span class="tl-faces">' + picked.map(function (id) { return K.face(S.person(id)); }).join('') + '</span><span>' + esc(peopleLabel(L, picked)) + '</span>';
      } else h += '<span>' + esc(S.T(L, 'people')) + '</span>';
      h += I.chev + '</div>';
      if (picked.length) h += '<div class="tl-chip tl-clear' + fx(spec, 'clear') + '" role="button" aria-label="' + esc(S.T(L, 'clear') + ' ' + S.T(L, 'people').toLowerCase()) + '">' + I.x + '<span>' + esc(S.T(L, 'clear')) + '</span></div>';
    }
    return h + '</div>';
  }
  function bar(spec, ctx) {
    var L = spec.lang, h = '<div class="op-bar"><div class="op-brand"><i></i>Ravilo</div>';
    S.STR[L].nav.forEach(function (n) { h += '<div class="op-tab">' + esc(n) + '</div>'; });
    h += '<div class="op-ctx">· ' + esc(ctx) + '</div><div class="op-sp"></div><div class="op-clock">20:14</div>';
    return h + '<div class="op-ib" aria-label="' + esc(S.T(L, 'search')) + '">' + I.search + '</div><div class="op-av">' + esc(S.VIEWER.initial) + '</div></div>';
  }

  /* the picker (FR-14, TV): a list under People. OK toggles; Back closes it and applies. Counts are the
     person's videos in the collection, not narrowed by the picks so far (REPORT, question 3). */
  function picker(spec) {
    var L = spec.lang, picked = spec.pick === true ? (spec.picked || []) : [], h = '<div class="tl-pick" data-under="chip-people">';
    S.PEOPLE.forEach(function (p, i) {
      var on = (spec.pickOn || picked).indexOf(p.id) >= 0;
      h += '<div class="tl-pick-row' + (on ? ' on' : '') + fx(spec, 'pick:' + i) + '"><span class="mk">' + (on ? I.check : '') + '</span>' + K.face(p) +
        '<b>' + esc(p.name) + '</b><small>' + esc(S.count(L, p.count)) + '</small></div>';
    });
    return h + '</div>';
  }
  /* the Group list, with FR-15's People value; its example line is the first band's name */
  function groupList(spec) {
    var L = spec.lang, h = '<div class="tl-pick" data-under="chip-group" style="width:520px">';
    S.GROUPS_P.forEach(function (g, i) {
      var on = spec.group === g, sub = null;
      if (g === 'people') sub = S.PEOPLE[0].name;
      else if (g !== 'none') { var nb = S.bandsOf(L, 'newest', g)[0]; sub = nb.label; }
      h += '<div class="tl-pick-row' + (on ? ' on' : '') + fx(spec, 'opt:' + i) + '" style="height:auto;min-height:88px;padding-top:12px;padding-bottom:12px">' +
        '<span class="mk">' + (on ? I.check : '') + '</span><b style="font-size:28px;line-height:36px">' + esc(S.T(L, g)) +
        (sub ? '<span class="tl-sample" style="display:block;font-size:24px;line-height:32px;font-weight:400;opacity:' + (spec.focus === 'opt:' + i ? '.72' : '1') + ';color:' + (spec.focus === 'opt:' + i ? 'inherit' : 'var(--ink-soft)') + '">' + esc(sub) + '</span>' : '') + '</b></div>';
    });
    return h + '</div>';
  }

  function timeline(spec) {
    var L = spec.lang, rows = rowsFor(spec), bands = rows.filter(function (r) { return r.key !== 'cw' && r.key !== 'otd'; });
    var nomatch = (spec.picked && spec.picked.length && !bands.length) ? {} : null;
    var scroll = layout(spec, rows, nomatch), off = G.headTop - scroll, h = '', fr = null, fc = -1;
    if (spec.focus && spec.focus.indexOf('tile:') === 0) { var p = spec.focus.split(':'); fr = p[1]; fc = +p[2]; }
    h += '<div class="op-pg" style="transform:translateY(' + off + 'px)">' + header(spec);
    rows.forEach(function (r) {
      if (r.headed) h += '<div class="tl-band-h" style="top:' + r.y + 'px">' + (r.person ? K.face(r.person) : '') + '<b>' + esc(r.label) + '</b>' +
        (r.count != null ? '<span>· ' + esc(S.count(L, r.count)) + '</span>' : '') + '</div>';
      r.items.forEach(function (it, i) {
        var x = G.gut + i * (G.tileW + G.gap);
        if (x < 1920) h += tile(spec, it, x, r.artY, r.key === fr && i === fc, r.otd);
      });
    });
    if (nomatch) h += '<div class="tl-nomatch" role="status" style="position:absolute;left:0;top:' + nomatch.y + 'px">' + esc(S.T(L, 'noMatch')) + '</div>';
    h += '</div>';
    if (spec.pick) h += picker(spec);
    if (spec.pop === 'group') h += groupList(spec);
    return h + bar(spec, S.COLLECTION);
  }

  /* ---- a home video's title page, Cast & Crew open (focus in the grid, so the hero is folded) ------- */
  function castPage(spec) {
    var L = spec.lang, v = S.byTitle(spec.title), ppl = v.ppl.map(S.person);
    var h = '<div class="op-hero"><div class="pic sc-' + v.pic + '"></div></div>';
    /* the folded band: the title (no logo) and the meta line, 24 dp apart, 18 dp from the top */
    h += '<div style="position:absolute;z-index:3;left:96px;top:36px;display:flex;align-items:baseline;white-space:nowrap">' +
      '<span style="font:700 52px/72px \'Space Grotesk\',sans-serif;letter-spacing:-1px">' + esc(v.t) + '</span>' +
      '<span style="margin-left:48px;font-size:30px;font-weight:600;color:var(--ink-soft)">' + esc(S.date(L, v) + ' · ' + S.runtime(L, v.min)) + '</span></div>';
    h += '<div style="position:absolute;z-index:3;left:96px;right:0;top:152px;--dgut:96px">';
    h += '<div class="dtabs"><div class="dtab">' + esc(S.STR_SHIPPED[L].details) + '</div><div class="dtab cur">' + esc(S.STR_SHIPPED[L].cast) + '</div><div class="dtab">' + esc(S.STR_SHIPPED[L].related) + '</div></div>';
    h += '<div class="dtabbody"><div class="dgwin" style="height:auto"><div class="dgrid">';
    ppl.forEach(function (p, i) {
      var foc = spec.focus === 'cast:' + i;
      h += '<div class="dgi dgc c' + i + (foc ? ' focused' : '') + '">' + K.face(p, ' ph') + '<span class="pn">' + esc(p.name) + '</span><span class="pr">&nbsp;</span></div>';
    });
    h += '</div></div></div></div>';
    return h;
  }

  /* ---- an own person's page: the photo and the name, no More, no facts — the grid where it always is - */
  function personPage(spec) {
    var L = spec.lang, p = S.byName(spec.person);
    var vids = S.VIDEOS.filter(function (v) { return v.ppl.indexOf(p.id) >= 0; }).sort(function (a, b) { return a.t.localeCompare(b.t); });
    var h = '<div style="position:absolute;left:96px;right:96px;top:150px">';
    h += '<div class="browsehead pphead" style="display:flex"><div class="bhline">' +
      '<div class="bhphoto">' + (p.photo ? '<span class="ph-' + p.photo + '" style="position:absolute;inset:0">' + SIL.replace('<svg ', '<svg preserveAspectRatio="xMidYMid slice" style="position:absolute;inset:0;width:100%;height:100%" ') + '</span>' : '<span class="ppini">' + esc(p.name.charAt(0)) + '</span>') + '</div>' +
      '<h1 style="font:700 56px/71px \'Space Grotesk\',sans-serif;letter-spacing:-1.2px">' + esc(p.name) + '</h1><span class="bhgap"></span>' +
      '<span class="bhmeta"><span class="crumb">◂ ' + esc(S.COLLECTION) + '</span><span>·</span><span class="gridcount">' + esc(S.STR_SHIPPED[L].titles.replace('{count}', vids.length)) + '</span></span></div></div>';
    /* the grid as it ships: poster tiles, six across in 1728 px */
    var w = Math.floor((1728 - 5 * 32) / 6);
    h += '<div style="position:relative;height:1200px">';
    vids.forEach(function (v, i) {
      var c = i % 6, r = Math.floor(i / 6), foc = spec.focus === 'grid:' + i;
      h += '<div style="position:absolute;left:' + (c * (w + 32)) + 'px;top:' + (r * (w * 1.5 + 100)) + 'px;width:' + w + 'px">' +
        '<div style="position:relative;width:' + w + 'px;height:' + Math.round(w * 1.5) + 'px;border-radius:24px;overflow:hidden;background:var(--card);' + (foc ? 'transform:scale(1.1);box-shadow:inset 0 0 0 6px var(--ring),0 0 48px 4px var(--ring-glow);' : '') + '">' + picture(v) +
        (foc ? '<div style="position:absolute;inset:0;border-radius:24px;box-shadow:inset 0 0 0 6px var(--ring)"></div>' : '') + '</div>' +
        '<div style="margin-top:' + (foc ? 30 : 16) + 'px;font-size:30px;line-height:40px;font-weight:' + (foc ? 600 : 500) + ';color:' + (foc ? 'var(--ink)' : 'var(--ink-soft)') + ';white-space:nowrap;overflow:hidden;text-overflow:ellipsis">' + esc(v.t) + '</div></div>';
    });
    h += '</div></div>';
    return h + bar(spec, p.name);
  }

  /* ---- the face sheet: every person in every place a face appears, at the size it ships ------------ */
  function faceSheet(spec) {
    var L = spec.lang, h = '', x0 = 120;
    h += '<div class="op-sheet-lb" style="left:' + x0 + 'px;top:60px">Cast &amp; Crew · 80 dp · rest and focus</div>';
    h += '<div style="position:absolute;left:' + x0 + 'px;top:110px;--dgut:0px"><div class="dgrid">';
    S.PEOPLE.forEach(function (p, i) { h += '<div class="dgi dgc c' + i + '">' + K.face(p, ' ph') + '<span class="pn">' + esc(p.name) + '</span><span class="pr">&nbsp;</span></div>'; });
    S.PEOPLE.forEach(function (p, i) { if (i === 1 || i === 2) h += '<div class="dgi dgc' + ' focused">' + K.face(p, ' ph') + '<span class="pn">' + esc(p.name) + '</span><span class="pr">&nbsp;</span></div>'; });
    h += '</div></div>';
    h += '<div class="op-sheet-lb" style="left:' + x0 + 'px;top:500px">The People control · 22 dp faces · one, two, four picked</div>';
    h += '<div style="position:absolute;left:' + x0 + 'px;top:550px" class="tl-hdr" ><span style="display:none"></span>';
    [[-1], [-1, -2], [-1, -2, -3, -4]].forEach(function (pk, i) {
      h += '<div class="tl-chip picked' + (i === 1 ? ' focused' : '') + '"><span class="tl-faces">' + pk.map(function (id) { return K.face(S.person(id)); }).join('') + '</span><span>' + esc(peopleLabel(L, pk)) + '</span>' + I.chev + '</div>';
    });
    h += '</div>';
    h += '<div class="op-sheet-lb" style="left:' + x0 + 'px;top:680px">Group by People · the band heading (FR-15) · 20 dp face</div>';
    S.PEOPLE.forEach(function (p, i) {
      h += '<div class="tl-band-h" style="position:absolute;left:' + (x0 - 96 + (i % 2) * 600) + 'px;top:' + (730 + Math.floor(i / 2) * 70) + 'px">' + K.face(p) + '<b>' + esc(p.name) + '</b><span>· ' + esc(S.count(L, p.count)) + '</span></div>';
    });
    return h;
  }

  /* after insertion: hang each list under its control, as Browse's list hangs under its chip */
  K.place = function (root) {
    Array.prototype.forEach.call(root.querySelectorAll('.tl-pick'), function (p) {
      var f = p.closest('.optv'), c = f.querySelector('[data-chip="' + p.getAttribute('data-under') + '"]');
      if (!c) return;
      var fr = f.getBoundingClientRect(), cr = c.getBoundingClientRect();
      p.style.left = Math.round(Math.min(cr.left - fr.left, 1920 - 96 - p.offsetWidth)) + 'px';
      p.style.top = Math.round(cr.bottom - fr.top + 12) + 'px';
    });
  };

  K.frame = function (spec) {
    var body = spec.view === 'cast' ? castPage(spec) : spec.view === 'person' ? personPage(spec) : spec.view === 'faces' ? faceSheet(spec) : timeline(spec);
    var h = '<div class="frame optv' + (spec.tall ? ' tall' : '') + '" id="' + spec.id + '" data-skin="' + (spec.skin || 'aurora') + '" lang="' + spec.lang + '">' + body;
    if (S.CHECK) h += '<div class="check">' + esc(S.CHECK) + '</div>';
    return h + '</div>';
  };

  var D = { lang: 'en', order: 'newest', group: 'five', picked: [] };
  function f(o) { var r = {}; for (var k in D) r[k] = D[k]; for (var j in o) r[j] = o[j]; return r; }
  var AB = [-1, -2];
  K.FRAMES = [
    f({ id: 'tv-A-01-people-unpicked', scroll: 'top', focus: 'chip-people' }),
    f({ id: 'tv-A-02-picker-open', scroll: 'top', pick: true, pickOn: AB, focus: 'pick:2' }),
    f({ id: 'tv-A-03-filtered-clear', scroll: 'top', picked: AB, focus: 'clear' }),
    f({ id: 'tv-A-03b-filtered-bands', scroll: 'b-2020', picked: AB, otd: true, focus: 'tile:b-2020:0' }),
    f({ id: 'tv-A-04-no-match', scroll: 'top', picked: [-3, -4], focus: 'clear' }),
    f({ id: 'tv-05-cast-tab', view: 'cast', title: 'Bike lesson', focus: 'cast:1' }),
    f({ id: 'tv-05b-face-sheet', view: 'faces' }),
    f({ id: 'tv-06-own-person-page', view: 'person', person: 'Anna', focus: 'grid:0' }),
    f({ id: 'tv-07-group-people-list', scroll: 'top', pop: 'group', focus: 'opt:3' }),
    f({ id: 'tv-07b-group-by-people', group: 'people', scroll: 'p2', focus: 'tile:p2:0' }),
    f({ id: 'tv-08-faroese-filtered', lang: 'fo', scroll: 'top', picked: AB, focus: 'chip-people' }),
    f({ id: 'tv-09-noir-picker', skin: 'noir', scroll: 'top', pick: true, pickOn: AB, focus: 'pick:2' })
  ];
  window.OPTV = K;
})();
