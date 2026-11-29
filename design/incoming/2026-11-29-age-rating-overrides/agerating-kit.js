/* agerating-kit.js — the two surfaces, built from agerating-data.js.

   Two builders and nothing else:
     ARK.card(spec)  the title page's Age rating card, in whatever state `spec` describes
     ARK.tab(spec)   the Metadata → Age ratings tab's new section, likewise

   Every rating, age, tier and reason in a picture comes out of AR's transcriptions of
   CertificationResolver — the kit never writes a resolution out by hand. An override is a
   parameter (`spec.ov`), which is how the server would hold it, so the same builder draws
   the card with and without one and a difference in a picture is a difference in state.

   The strings are collected at the top as STR, so the report's string list is read off this
   object rather than grepped out of the markup. The admin frontend has no i18n layer (its
   copy is English in Kotlin string templates — see MediaDetail.kt), so these are English
   only and the report says so. */
window.ARK = (function () {
  'use strict';
  var AR = window.AR;

  var STR = {
    /* the card */
    h_card: 'Age rating',
    b_cascade: 'region cascade',          /* shipped */
    b_none: 'no rating',
    b_set: 'set here',
    none_lead: 'TMDB has no certification for this title, and neither has any country on your cascade. ' +
               'Set one here and Ravilo uses it everywhere.',
    none_band: 'Treated as 18',
    none_band_sub: 'hidden from kids profiles',
    set_action: 'Set an age rating…',
    trace_none_hd: 'Cascade walked · no certification in any of its 5 regions',
    trace_would_hd: 'Cascade would pick',
    tmdb_has_hd: 'TMDB has',
    tmdb_has_none: 'no rating for this title',
    set_lead: 'Set in jellystructure, not by TMDB. Re-scans and TMDB pulls never overwrite it.',
    set_by: 'Set by {who} · {when}',
    replaced_hd: 'Replaced',
    replaced_src: 'from TMDB, via your cascade ({region})',
    use_tmdb: 'Use TMDB&rsquo;s {region} {code} instead',
    later_note: 'TMDB now has {region} {code} ({age}) for this title. Your override still applies — ' +
                'nothing changes by itself.',
    in_use: 'In use',
    from_tmdb: 'From TMDB',
    switch_to: 'Use this instead',
    nomap_note: '<b>{region} {code}</b> is not on your scale yet, so Ravilo still treats this title as ' +
                '<b>18</b> and hides it from kids profiles.',
    nomap_link: 'Map {code} on Metadata → Age ratings',
    change: 'Change…',
    clear: 'Clear override',
    cleared_toast: 'Override cleared · this title follows TMDB again',
    saving: 'Saving…',
    save_failed: 'The server refused the rating, so <b>nothing changed</b>. Try again.',
    series_note: 'Applies to the whole series. Episodes keep the series&rsquo; rating.',
    nfo_line: 'Written to this title&rsquo;s NFO as <span class="mono">&lt;mpaa&gt;{code}&lt;/mpaa&gt;</span>, ' +
              'which is how Jellyfin sees it.',
    later_hd: 'TMDB now has a different rating',
    later_foot: 'Nothing changes by itself. The override stays until you clear it.',
    nfo_none: 'Nothing is written to this title&rsquo;s NFO <span class="mono">&lt;mpaa&gt;</span> until a rating is set.',
    stored_line: 'Stored on the item &amp; filterable in the <a href="#/library">Library workbench</a>.',  /* shipped */
    also_has: 'TMDB also has: {list} — add a region to your cascade to use one.',                          /* shipped */

    /* the picker */
    p_title: 'Set age rating',
    p_title_bulk: 'Set age rating for {n} titles',
    p_region: 'Region',
    p_code: 'Code',
    p_result: 'In Ravilo',
    p_in_ravilo: '{age}, {label}',
    p_replaces_none: 'Overrides TMDB for this title. TMDB has no rating for it.',
    p_replaces: 'Overrides TMDB&rsquo;s {region} {code} ({age}) for this title.',
    p_replaces_bulk: 'Overrides TMDB on all {n} titles. None of them has a TMDB rating.',
    p_nomap: 'not on your scale',
    p_nomap_line: '{code} has no age on your scale, so this stays <b>treated as 18</b> until you map it.',
    p_set: 'Set {region} {code}',
    p_set_age: 'Set age {age}',
    p_apply: 'Apply to {n} titles',
    p_apply_scope: 'Apply to {n} titles in {scope}',
    p_cancel: 'Cancel',
    p_age_only: 'No certification code is stored, so the NFO&rsquo;s <span class="mono">&lt;mpaa&gt;</span> stays ' +
                'empty and Jellyfin still sees no rating.',

    /* the tab's section */
    s_title: 'Titles with no age rating',
    s_sub: '{n} of {total} · treated as 18 and hidden from kids profiles in Ravilo',
    s_title_set: 'Age ratings set in jellystructure',
    s_sub_set: '{n} titles · set here, and never overwritten by TMDB',
    s_view_none: 'No rating ({n})',
    s_view_set: 'Set here ({n})',
    s_f_all: 'All reasons',
    s_f_nothing: 'TMDB has nothing ({n})',
    s_f_outside: 'Outside your cascade ({n})',
    r_nothing: 'TMDB has no rating',
    r_outside: 'TMDB has {chip}, outside your cascade',
    s_open: 'Open →',
    s_selected: '{n} selected',
    s_clear_sel: 'Clear selection',
    s_applied: '{n} titles set to {region} {code} — {age}, {label} in Ravilo.',
    s_sethere_sub: 'Every rating set in jellystructure, newest first. Clearing one puts the title back above.',
    s_clear_one: 'Clear',
    s_empty: 'Every movie and series has an age rating. Nothing is being treated as 18 for want of one.',
    s_ladder_nochip: 'no rating',
    s_ladder_incl: 'incl. {n} set here',
    s_scope: 'Set a rating for',
    s_scope_ticked: 'Ticked titles',
    s_scope_coll: 'A collection',
    s_scope_studio: 'A studio',
    s_scope_count: '{n} titles · {m} with no rating'
  };

  function f(s, o) {
    return String(s).replace(/\{(\w+)\}/g, function (_, k) { return o && o[k] !== undefined ? o[k] : '{' + k + '}'; });
  }

  /* ------------------------------------------------------------------- shipped small parts */

  /* the shipped certification chip, coloured by the production tier function */
  function cert(region, code) {
    return '<span class="cert lvl-' + AR.tierFor(code) + '"><span class="cert-rg">' + region +
      '</span><span class="cert-code">' + code + '</span></span>';
  }
  /* the age the map gives a code, as Ravilo states it */
  function ageText(code) {
    var a = AR.ageFor(code);
    return a === null ? '18' : String(a);
  }
  function ageLabelFor(code) {
    var a = AR.ageFor(code);
    /* the band's bold slot is one short statement; the gate's reason belongs in the note
       under it, which says it once and says it properly */
    return a === null ? 'Treated as 18' : AR.ageLabel(a);
  }

  /* the shipped cascade trace box. `o.walk` is the compact form for the case where every
     row says the same thing: the heading states the outcome once and the strip names the
     regions in the order they were walked. */
  function traceBox(tmdb, o) {
    o = o || {};
    if (o.walk) {
      return '<div class="ar-hd">' + o.hd + '</div><div class="ar-walk">' +
        AR.CASCADE.map(function (rg) { return '<span class="rc-cc">' + rg + '</span>'; }).join('') +
        '</div>';
    }
    var rows = AR.trace(tmdb).map(function (st) {
      var rg = AR.REGIONS[st.region], label = rg.name + ' · ' + rg.system;
      if (st.outcome === 'use') {
        return '<div class="rc-tr use"><span class="rc-cc">' + st.region + '</span><span class="rc-tn">' +
          label + '</span>' + cert(st.region, st.code) + '</div>';
      }
      if (st.outcome === 'skip') {
        return '<div class="rc-tr skip"><span class="rc-cc">' + st.region + '</span><span class="rc-tn">' +
          label + '</span><span class="rc-tv">no certification</span></div>';
      }
      return '<div class="rc-tr rest"><span class="rc-cc">' + st.region + '</span><span class="rc-tn">' +
        label + '</span><span class="rc-tv">not reached</span></div>';
    }).join('');
    return (o.hd ? '<div class="ar-hd">' + o.hd + '</div>' : '') +
      '<div class="box flat' + (o.dim ? ' ar-dim' : '') + '" style="margin-top:10px;background:var(--bg-2);">' +
      '<div class="rc-trace">' + rows + '</div></div>';
  }

  /* the shipped "TMDB also has" line */
  function alsoHas(tmdb) {
    var out = AR.outside(tmdb);
    if (!out.length) return '';
    var list = out.map(function (rg) { return rg + ' ' + tmdb[rg]; }).join(' · ');
    return '<div class="tiny muted" style="margin-top:8px;">' + f(STR.also_has, { list: list }) + '</div>';
  }

  /* ----------------------------------------------------------------------------- the picker */

  /* spec: { region, code, bulk, scope, opt, title } */
  function picker(p) {
    var opt = p.opt || 'code';
    /* option `age` picks no region and no code at all, which is the whole of the difference */
    var reg = opt === 'code' ? AR.REGIONS[p.region] : null;
    var rgRow = opt !== 'code' ? '' : AR.CASCADE.map(function (rg) {
      return '<span class="ar-rg' + (rg === p.region ? ' on' : '') + '">' + rg + '</span>';
    }).join('');
    var codes = opt !== 'code' ? '' : reg.codes.map(function (c) {
      var a = AR.ageFor(c), no = a === null;
      return '<span class="ar-code' + (c === p.code ? ' on' : '') + (no ? ' nomap' : '') + '">' +
        '<b>' + c + '</b><i>' + (no ? STR.p_nomap : '→ ' + a) + '</i></span>';
    }).join('');

    var chosenAge = opt === 'code' ? AR.ageFor(p.code) : (p.age === undefined ? 0 : p.age);
    var gate = chosenAge === null;
    var preview = '<div class="ar-hd">' + STR.p_result + '</div>' +
      '<div class="ar-prev' + (gate ? ' gate' : '') + '">' +
      (opt === 'code' ? cert(p.region, p.code) + '<span class="ar-arrow">→</span>' : '') +
      '<span class="ar-age">' + (gate ? '18' : chosenAge) + '</span>' +
      '<span class="tiny">' + (gate ? 'treated as 18' : AR.ageLabel(chosenAge)) + '</span></div>' +
      (gate ? '<div class="ar-note warn" style="margin-top:9px;"><span class="ar-ic">▲</span><span>' +
        f(STR.p_nomap_line, { code: p.region + ' ' + p.code }) + '</span></div>' : '');

    /* what it replaces — stated in the picker, before anything is saved */
    var repl;
    if (p.bulk) repl = f(STR.p_replaces_bulk, { n: p.bulk });
    else {
      var r = p.title ? AR.resolve(p.title.tmdb) : null;
      repl = r ? f(STR.p_replaces, { region: r.region, code: r.code, age: '→ ' + ageText(r.code) })
               : STR.p_replaces_none;
    }

    var confirm = p.bulk
      ? (p.scope ? f(STR.p_apply_scope, { n: p.bulk, scope: p.scope }) : f(STR.p_apply, { n: p.bulk }))
      : (opt === 'code' ? f(STR.p_set, { region: p.region, code: p.code })
                        : f(STR.p_set_age, { age: chosenAge }));

    var body;
    if (opt === 'code') {
      body =
        '<div class="ar-msec"><div class="ar-hd">' + STR.p_region + '</div><div class="ar-rgs">' + rgRow + '</div>' +
        '<div class="ar-sys">' + reg.name + ' · ' + reg.system + '</div></div>' +
        '<div class="ar-msec"><div class="ar-hd">' + STR.p_code + '</div><div class="ar-codes">' + codes + '</div></div>' +
        '<div class="ar-msec">' + preview +
        '<div class="tiny muted" style="margin-top:9px;line-height:1.5;">' + repl + '</div></div>';
    } else {
      /* option `age`: the tab's own stepper, no code, nothing for <mpaa> to carry */
      body =
        '<div class="ar-msec"><div class="ar-hd">' + STR.p_result + '</div>' +
        '<div class="row center" style="gap:10px;"><span class="age-step"><span class="st-btn">−</span>' +
        '<span class="st-val">' + (p.age === undefined ? 0 : p.age) + '</span><span class="st-btn">+</span></span>' +
        '<span class="tiny">' + AR.ageLabel(p.age === undefined ? 0 : p.age) + '</span></div>' +
        '<div class="ar-note warn" style="margin-top:10px;"><span class="ar-ic">▲</span><span>' +
        STR.p_age_only + '</span></div>' +
        '<div class="tiny muted" style="margin-top:9px;line-height:1.5;">' + repl + '</div></div>';
    }

    return '<div class="ar-menu open' + (p.panel ? ' ar-panel' : '') + '">' +
      '<div class="ar-mhd"><b>' + (p.bulk ? f(STR.p_title_bulk, { n: p.bulk }) : STR.p_title) + '</b></div>' +
      body +
      '<div class="ar-mft"><span class="btn sm primary">' + confirm + '</span>' +
      '<span class="btn sm ghost">' + STR.p_cancel + '</span></div></div>';
  }

  /* ------------------------------------------------------------------------------- the card
     spec:
       t        the title (its raw TMDB map is what the cascade walks)
       ov       {region, code} — the override held in jellystructure, or null
       picker   a picker spec to draw open, or null
       phase    'saving' | 'error' | null
       cleared  draw the cleared confirmation toast beside the card
       cmp      draw state (e) as the two-row comparison instead of a note
       opt      'code' | 'age'
       series   the title is a series
  */
  function card(spec) {
    var t = spec.t, ov = spec.ov || null, opt = spec.opt || 'code';
    /* the picker hangs off the BUTTON that opens it, not off the card, so it appears under
       the control that was pressed rather than under everything */
    var pick = spec.picker ? picker(spec.picker) : '';
    var resolved = AR.resolve(t.tmdb);
    var variant = ov ? ' ar-set' : (resolved ? '' : ' ar-none');
    var badge = ov ? '<span class="badge ok">' + STR.b_set + '</span>'
      : (resolved ? '<span class="badge info">' + STR.b_cascade + '</span>'
                  : '<span class="badge warn">' + STR.b_none + '</span>');

    var out = [];
    out.push('<div class="row center"><h4 style="margin:0;">' + STR.h_card + '</h4><span class="spacer"></span>' +
      badge + '</div>');

    if (ov) {
      /* ---- (c) (d) (e) (f) (i): a rating set in jellystructure ---- */
      var gate = AR.ageFor(ov.code) === null;
      out.push('<div class="ar-band set">' +
        (opt === 'code' ? cert(ov.region, ov.code) + '<span class="ar-arrow">→</span>' : '') +
        '<span class="ar-age' + (gate ? ' gate' : '') + '">' + ageText(ov.code) + '</span>' +
        '<span class="ar-bt"><b>' + ageLabelFor(ov.code) + '</b></span></div>');
      /* who and when sit under the band, not inside it: at 240px the chip, the arrow and the
         age leave the band's text column four words wide (first render) */
      out.push('<div class="tiny muted" style="margin-top:6px;">' +
        f(STR.set_by, { who: AR.SET_BY, when: AR.SET_WHEN }) + '</div>');
      out.push('<div class="tiny" style="margin-top:9px;">' + STR.set_lead + '</div>');
      if (spec.series) out.push('<div class="tiny muted" style="margin-top:6px;">' + STR.series_note + '</div>');

      if (gate) {
        out.push('<div class="ar-note warn"><span class="ar-ic">▲</span><span>' +
          f(STR.nomap_note, { region: ov.region, code: ov.code }) + ' ' +
          '<a href="#/settings?tab=metadata">' + f(STR.nomap_link, { code: ov.code }) + '</a></span></div>');
      }

      /* TMDB has gained a different rating since the override was set */
      if (spec.later) {
        var lr = AR.resolve(spec.later);
        if (spec.cmp) {
          out.push('<div class="ar-hd">' + STR.later_hd + '</div>');
          out.push('<div class="ar-cmp">' +
            '<div class="ar-cmp-r use"><span class="ar-src">' + STR.in_use + '</span>' +
            cert(ov.region, ov.code) + '<span class="ar-to">→ ' + ageText(ov.code) + '</span></div>' +
            '<div class="ar-cmp-r"><span class="ar-src">' + STR.from_tmdb + '</span>' +
            cert(lr.region, lr.code) + '<span class="ar-to">→ ' + ageText(lr.code) + '</span></div></div>' +
            '<div class="tiny muted" style="margin-top:7px;">' + STR.later_foot + '</div>' +
            '<div class="pill-row" style="margin-top:9px;"><span class="btn sm ghost fill" style="justify-content:center;">' +
            f(STR.use_tmdb, { region: lr.region, code: lr.code }) + '</span></div>');
        } else {
          out.push('<div class="ar-note warn"><span class="ar-ic">▲</span><span>' +
            f(STR.later_note, { region: lr.region, code: lr.code, age: '→ ' + ageText(lr.code) }) + '</span></div>');
          out.push('<div class="pill-row" style="margin-top:9px;"><span class="btn sm ghost fill" style="justify-content:center;">' +
            f(STR.use_tmdb, { region: lr.region, code: lr.code }) + '</span></div>');
        }
      }

      /* what the override replaced, or the fact that TMDB holds nothing */
      if (resolved && !spec.later) {
        out.push('<div class="ar-hd">' + STR.replaced_hd + '</div>' +
          '<div class="row center" style="gap:9px;"><span class="ar-was">' + cert(resolved.region, resolved.code) +
          '</span><span class="tiny muted">→ ' + ageText(resolved.code) + ' · ' +
          f(STR.replaced_src, { region: resolved.region }) + '</span></div>' +
          '<div class="pill-row" style="margin-top:9px;"><span class="btn sm ghost fill" style="justify-content:center;">' +
          f(STR.use_tmdb, { region: resolved.region, code: resolved.code }) + '</span></div>');
        out.push(traceBox(t.tmdb, { hd: STR.trace_would_hd, dim: true }));
      } else if (!resolved && !spec.later) {
        out.push('<div class="ar-hd">' + STR.tmdb_has_hd + '</div>' +
          '<div class="tiny muted">' + STR.tmdb_has_none + '</div>');
      }
      out.push(alsoHas(t.tmdb));

      out.push('<div class="pill-row ar-wrap" style="margin-top:11px;"><span class="btn sm fill" style="justify-content:center;">' +
        STR.change + '</span>' + pick + '</div>' +
        '<div class="pill-row" style="margin-top:6px;"><span class="btn sm ghost fill" style="justify-content:center;">' +
        STR.clear + '</span></div>');
      out.push('<div class="tiny muted" style="margin-top:9px;">' +
        (opt === 'code' ? f(STR.nfo_line, { code: ov.code }) : STR.nfo_none) + '</div>');

    } else if (!resolved) {
      /* ---- (a) (g): nothing resolves ---- */
      out.push('<div class="ar-band none"><span class="ar-age">18</span>' +
        '<span class="ar-bt"><b>' + STR.none_band + '</b><span class="tiny">' + STR.none_band_sub +
        '</span></span></div>');
      out.push('<div class="tiny" style="margin-top:9px;">' + STR.none_lead + '</div>');
      out.push(alsoHas(t.tmdb));
      out.push(traceBox(t.tmdb, { hd: STR.trace_none_hd, walk: true }));
      if (spec.phase === 'error') {
        out.push('<div class="ar-note bad"><span class="ar-ic">●</span><span>' + STR.save_failed + '</span></div>');
      }
      out.push('<div class="pill-row ar-wrap" style="margin-top:11px;"><span class="btn sm primary fill"' +
        (spec.phase === 'saving' ? ' style="justify-content:center;opacity:.55;"' : ' style="justify-content:center;"') +
        '>' + (spec.phase === 'saving' ? STR.saving : (spec.phase === 'error' ? 'Try again' : STR.set_action)) +
        '</span>' + pick + '</div>');
      out.push('<div class="tiny muted" style="margin-top:9px;">' + STR.nfo_none + '</div>');

    } else {
      /* ---- the shipped card, for reference: resolved from TMDB, no override ---- */
      out.push('<div class="tiny" style="margin-top:8px;">The certification shown in Ravilo is resolved by walking ' +
        'the global <b>region cascade</b> and using the first region TMDB has a rating for. ' +
        '<a href="#/settings?tab=metadata">Settings → Metadata →</a></div>');
      out.push(traceBox(t.tmdb, {}));
      out.push(alsoHas(t.tmdb));
      out.push('<div class="pill-row ar-wrap" style="margin-top:11px;"><span class="btn sm fill" style="justify-content:center;">' +
        STR.set_action + '</span>' + pick + '</div>');
      out.push('<div class="tiny muted" style="margin-top:9px;">' + STR.stored_line + '</div>');
    }

    return '<div class="ar-rail">' +
      '<div class="override' + variant + '">' + out.join('') + '</div>' +
      (spec.cleared ? '<div class="toast">' + STR.cleared_toast + '</div>' : '') +
      '</div>';
  }

  /* ------------------------------------------------------------------------- the tab section */

  function reasonOf(row) {
    var out = AR.outside(row.tmdb);
    if (!out.length) return { kind: 'nothing', html: STR.r_nothing };
    var rg = out[0];
    return {
      kind: 'outside',
      html: f(STR.r_outside, { chip: '<span class="mono-cert">' + rg + ' ' + row.tmdb[rg] + '</span>' })
    };
  }

  /* the shipped ladder, optionally with the overrides counted in and the section's own chip */
  function ladder(o) {
    o = o || {};
    var rungs = AR.ladder(o.extra).map(function (r) {
      return '<span class="age-chip"><b>' + r.age + '+</b><span class="tiny">' + r.certs + ' cert' +
        (r.certs > 1 ? 's' : '') + ' · ' + r.items + ' items' +
        (r.extra ? '<br>' + f(STR.s_ladder_incl, { n: r.extra }) : '') + '</span></span>';
    }).join('');
    var noRating = o.noRating === undefined ? AR.UNRATED.length : o.noRating;
    var unmappedN = AR.UNMAPPED.length;
    return '<div class="row center" style="margin-bottom:10px;"><h3 style="margin:0;font-size:1.15rem;">' +
      'Normalized scale</h3><span class="tiny muted" style="margin-left:10px;">what viewers see in Ravilo</span>' +
      '<span class="spacer"></span><span class="btn sm ghost">Suggest mappings</span></div>' +
      '<div class="age-ladder">' + rungs +
      (noRating ? '<span class="age-chip warn ar-nochip"><b>' + noRating + '</b><span class="tiny">' +
        STR.s_ladder_nochip + '</span></span>' : '') +
      '<span class="age-chip warn"><b>' + unmappedN + '</b><span class="tiny">unmapped</span></span></div>';
  }

  function row(r, o) {
    o = o || {};
    var why = reasonOf(r);
    return '<div class="ar-row' + (o.on ? ' on' : '') + (o.sel === undefined ? ' go' : '') + '">' +
      (o.sel === undefined ? '<span></span>'
        : '<span class="ar-chk' + (o.on ? ' on' : '') + '">✓</span>') +
      '<span class="ar-po" style="background:' + AR.grad(r.nm) + ';">' + AR.initials(r.nm) + '</span>' +
      '<span class="ar-tnm">' + r.nm + ' <i>' + r.yr + '</i></span>' +
      '<span class="ar-kind"><span class="badge flat">' + r.kind + '</span></span>' +
      '<span class="ar-why">' + (o.why || why.html) + '</span>' +
      '<span class="ar-go">' + (o.go || STR.s_open) + '</span></div>';
  }

  /* spec:
       view     'none' (the unrated list) | 'set' (the overrides) | 'empty'
       sel      how many of the Pebble & Fern seven are ticked (0 = no selection)
       picker   a picker spec to draw as a panel under the action bar
       applied  {region, code, n} — the confirmation after an apply
       scope    'collection' | 'studio' — the other bulk option
       ladder   draw the ladder above the section (default true)
  */
  function tab(spec) {
    spec = spec || {};
    var showLadder = spec.ladder !== false;
    var applied = spec.applied || null;
    var done = applied ? AR.UNRATED.slice(0, applied.n) : [];
    var left = applied ? AR.UNRATED.slice(applied.n) : AR.UNRATED;
    var out = [];

    if (showLadder) {
      out.push(ladder({
        extra: applied ? { age: AR.ageFor(applied.code), n: applied.n } : null,
        noRating: spec.view === 'empty' ? 0 : left.length
      }));
    }

    out.push('<div class="ar-sec">');

    if (spec.view === 'empty') {
      out.push('<div class="row center" style="margin:0 0 4px;"><h3 style="margin:0;font-size:1.05rem;">' +
        STR.s_title + '</h3></div>');
      out.push('<div class="ar-empty">' + STR.s_empty + '</div>');
      out.push('</div>');
      return out.join('');
    }

    /* heading + the two views. The heading follows the view: a list of overrides under a
       heading that says "no age rating" contradicts itself. */
    var setN = applied ? applied.n : 0;
    out.push('<div class="row center" style="margin:0 0 4px;flex-wrap:wrap;">' +
      '<h3 style="margin:0;font-size:1.05rem;">' +
      (spec.view === 'set' ? STR.s_title_set : STR.s_title) + '</h3>' +
      '<span class="tiny muted" style="margin-left:10px;">' +
      (spec.view === 'set' ? f(STR.s_sub_set, { n: setN })
                           : f(STR.s_sub, { n: left.length, total: AR.LIBRARY_TOTAL })) + '</span></div>');
    out.push('<div class="ar-filters"><span class="seg">' +
      '<span class="' + (spec.view === 'set' ? '' : 'on') + '">' + f(STR.s_view_none, { n: left.length }) + '</span>' +
      '<span class="' + (spec.view === 'set' ? 'on' : '') + '">' + f(STR.s_view_set, { n: setN }) + '</span>' +
      '</span>');
    if (spec.view !== 'set') {
      var nothingN = left.filter(function (r) { return reasonOf(r).kind === 'nothing'; }).length;
      var outsideN = left.length - nothingN;
      out.push('<span class="chip active-chip">' + STR.s_f_all + '</span>' +
        '<span class="chip ghost">' + f(STR.s_f_nothing, { n: nothingN }) + '</span>' +
        '<span class="chip ghost">' + f(STR.s_f_outside, { n: outsideN }) + '</span>');
    }
    out.push('</div>');

    if (applied && spec.view !== 'set') {
      out.push('<div class="ar-note ok" style="margin-bottom:11px;"><span class="ar-ic">✓</span><span>' +
        f(STR.s_applied, {
          n: applied.n, region: applied.region, code: applied.code,
          age: ageText(applied.code), label: AR.ageLabel(AR.ageFor(applied.code))
        }) + '</span></div>');
    }

    if (spec.view === 'set') {
      out.push('<div class="tiny muted" style="margin:0 0 11px;">' + STR.s_sethere_sub + '</div>');
      out.push('<div class="ar-list">' + done.map(function (r) {
        return row(r, {
          why: 'Set here · <b>' + applied.region + ' ' + applied.code + '</b> → ' + ageText(applied.code) +
               ' · ' + AR.SET_BY + ', ' + AR.SET_WHEN,
          go: STR.s_clear_one
        });
      }).join('') + '</div>');
      out.push('</div>');
      return out.join('');
    }

    /* the scope row of the other bulk option */
    if (spec.scope) {
      var scopeName = spec.scope === 'collection' ? AR.COLLECTION : AR.STUDIO;
      out.push('<div class="ar-scope"><span class="tiny muted">' + STR.s_scope + '</span>' +
        '<span class="seg"><span>' + STR.s_scope_ticked + '</span>' +
        '<span class="' + (spec.scope === 'collection' ? 'on' : '') + '">' + STR.s_scope_coll + '</span>' +
        '<span class="' + (spec.scope === 'studio' ? 'on' : '') + '">' + STR.s_scope_studio + '</span></span>' +
        '<span class="ar-sel"><span class="select" style="width:280px;">' + scopeName + ' ▾</span>' +
        '<span class="tiny muted">' + f(STR.s_scope_count, { n: 7, m: 7 }) + '</span></span></div>');
    }

    /* the list */
    var sel = spec.sel || 0;
    out.push('<div class="ar-list">' + left.map(function (r, i) {
      return row(r, sel ? { sel: 1, on: i < sel && r.pf === 1 } : (spec.scope ? { sel: 1, on: r.pf === 1 } : {}));
    }).join('') + '</div>');

    /* the action bar a selection raises */
    if (sel || spec.scope) {
      var n = spec.scope ? 7 : sel;
      out.push('<div class="ar-bulk"><span class="ar-chk some">–</span>' +
        '<span class="ar-n">' + f(STR.s_selected, { n: n }) + '</span>' +
        (spec.scope ? '<span class="tiny muted">' + (spec.scope === 'collection' ? AR.COLLECTION : AR.STUDIO) +
          '</span>' : '<span class="btn sm ghost">' + STR.s_clear_sel + '</span>') +
        '<span class="ar-wrap" style="margin-left:auto;"><span class="btn sm primary">' +
        f(STR.p_title_bulk, { n: n }) + '</span></span></div>');
      if (spec.picker) {
        var p = Object.assign({}, spec.picker, { bulk: n, panel: true });
        if (spec.scope) p.scope = spec.scope === 'collection' ? AR.COLLECTION : AR.STUDIO;
        out.push(picker(p));
      }
    }

    out.push('</div>');
    return out.join('');
  }

  return { card: card, tab: tab, picker: picker, ladder: ladder, STR: STR, f: f };
})();
