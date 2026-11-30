/* agerating-kit.js — the two surfaces, built from agerating-data.js.

   Revision 2 (2026-11-30), the owner's answer: a BARE AGE 0–18 set with a stepper, the two
   kinds the server decides (*until TMDB rates it* / *replaces TMDB*), and the side-by-side
   comparison in both directions.

   Two builders and nothing else:
     ARK.card(spec)  the title page's Age rating card, in whatever state `spec` describes
     ARK.tab(spec)   the Metadata → Age ratings tab's new section, likewise

   Which age a card shows as in use, and whether it says TMDB took over, is NEVER written
   out here: every state asks AR.effective(tmdb, set) and draws its answer. That is the one
   place FR-2's table lives, so a picture cannot disagree with the spec by a typo. Likewise
   the KIND of an age set here is AR.kindAtSave()'s answer against the map the title had at
   save time, because under FR-1 the operator never picks it.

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
    b_tmdb: 'TMDB',
    none_lead: 'TMDB has no certification for this title, and neither has any country on your cascade. ' +
               'Set an age here and Ravilo uses it everywhere.',
    none_band: 'Treated as 18',
    none_band_sub: 'hidden from kids profiles',
    set_action: 'Set an age rating…',
    trace_none_hd: 'Cascade walked · no certification in any of its 5 regions',
    tmdb_has_hd: 'TMDB has',
    tmdb_has_none: 'no rating for this title',
    set_lead: 'Set in jellystructure. Re-scans, TMDB pulls and Jellyfin imports never overwrite it.',
    set_by: 'Set by {who} · {when}',
    /* the two kinds, in the spec's own words */
    kind_gap_line: 'Used until TMDB has a rating for this title.',
    kind_replace_line: 'Always used, whatever TMDB says.',
    took_over_line: 'TMDB has rated this title since. Its rating is used.',
    took_over_hd: 'TMDB took over',
    in_use: 'In use',
    from_tmdb: 'From TMDB',
    set_unused: 'Set here, not used',
    use_mine: 'Use mine instead',
    remove_mine: 'Remove mine',
    change: 'Change…',
    clear: 'Clear',
    cleared_toast_18: 'Age rating cleared · this title is treated as 18 again',
    cleared_toast_tmdb: 'Age rating cleared · this title follows TMDB again',
    saving: 'Saving…',
    try_again: 'Try again',
    save_failed: 'Couldn&rsquo;t save — <b>nothing changed</b>.',
    series_note: 'Applies to the whole series. Episodes keep the series&rsquo; rating.',
    nfo_none: 'The title&rsquo;s NFO is not changed: Jellyfin keeps whatever rating TMDB gives it. ' +
              'Ravilo reads the age from jellystructure.',
    stored_line: 'Stored on the item &amp; filterable in the <a href="#/library">Library workbench</a>.',  /* shipped */
    also_has: 'TMDB also has: {list} — add a region to your cascade to use one.',                          /* shipped */

    /* the stepper */
    p_title: 'Set age rating',
    p_title_bulk: 'Set age rating for {n} titles',
    p_age: 'Age',
    p_result: 'In Ravilo',
    p_will_gap: 'Used until TMDB rates this title',
    p_will_replace: 'Replaces TMDB&rsquo;s {code} ({age}) on this title, always',
    p_will_bulk: 'None of the {n} has a TMDB rating, so each is used until TMDB rates it.',
    p_save: 'Save',
    p_apply: 'Apply to {n} titles',
    p_cancel: 'Cancel',

    /* the tab's section */
    s_title: 'Titles with no age rating',
    s_sub: '{n} of {total} · treated as 18 and hidden from kids profiles in Ravilo',
    s_title_set: 'Age ratings set in jellystructure',
    s_sub_set: '{n} titles · newest first',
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
    s_applied: '{n} titles set to age {age} — {label} in Ravilo.',
    s_sethere_sub: 'Every age set in jellystructure. Clearing one puts the title back above.',
    s_clear_one: 'Clear',
    s_empty: 'Every movie and series has an age rating. Nothing is being treated as 18 for want of one.',
    s_ladder_nochip: 'no rating',
    s_ladder_incl: 'incl. {n} set here',
    s_took_hd: 'TMDB took over ({n})',
    s_took_sub: 'TMDB has since rated these, so its rating is used and the age set here is not. Check each one.',
    s_set_hd: 'In use ({n})',
    s_kind_gap: 'until TMDB rates it',
    s_kind_replace: 'replaces TMDB',
    s_col_age: 'Age',
    s_col_kind: 'Kind',
    s_col_who: 'Set by'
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

  /* --------------------------------------------------------------------------- the stepper

     ONE component, three places: the card's popover, the phone's inline panel and the tab's
     bulk panel. − / + over 0–18 (the tab's own shipped `.age-step`), the age it will mean in
     Ravilo, and ONE line saying what will happen — which is the kind the server would decide
     if it saved now, never a kind the operator picks.

     spec: { age, title, bulk, panel } */
  function stepper(p) {
    var age = p.age === undefined ? 0 : p.age;
    var low = age <= 0, high = age >= 18;

    /* what will happen, from the title's state NOW — AR.kindAtSave is the same function the
       card's kinds come from, so the stepper's promise and the saved card cannot disagree */
    var will;
    if (p.bulk) will = f(STR.p_will_bulk, { n: p.bulk });
    else {
      var t = p.title ? AR.tmdbRating(p.title.tmdb) : null;
      will = t ? f(STR.p_will_replace, { code: t.code, age: t.age }) : STR.p_will_gap;
    }
    var replaces = !p.bulk && p.title && AR.tmdbRating(p.title.tmdb);

    return '<div class="ar-menu open' + (p.panel ? ' ar-panel' : '') + '">' +
      '<div class="ar-mhd"><b>' + (p.bulk ? f(STR.p_title_bulk, { n: p.bulk }) : STR.p_title) + '</b></div>' +
      '<div class="ar-msec">' +
        '<div class="ar-hd">' + STR.p_age + '</div>' +
        '<div class="ar-steprow">' +
          '<span class="age-step ar-step"><span class="st-btn' + (low ? ' off' : '') + '">−</span>' +
          '<span class="st-val">' + age + '</span>' +
          '<span class="st-btn' + (high ? ' off' : '') + '">+</span></span>' +
          '<span class="ar-stepv"><b>' + STR.p_result + '</b>' +
          '<span class="tiny">' + AR.ageLabel(age) + '</span></span>' +
        '</div>' +
        '<div class="ar-note ' + (replaces ? 'warn' : 'info') + '" style="margin-top:11px;">' +
        '<span class="ar-ic">' + (replaces ? '▲' : 'i') + '</span><span>' + will + '</span></div>' +
      '</div>' +
      '<div class="ar-mft"><span class="btn sm primary">' +
      (p.bulk ? f(STR.p_apply, { n: p.bulk }) : STR.p_save) + '</span>' +
      '<span class="btn sm ghost">' + STR.p_cancel + '</span></div></div>';
  }

  /* ------------------------------------------------------- the side-by-side comparison

     Two rows, one marked in use, used in BOTH directions: *replaces TMDB* puts the age set
     here on top, *TMDB took over* puts TMDB's rating on top. The row that is in force is the
     tinted one and carries the badge naming where it comes from, so the precedence rule is
     structural rather than a sentence under the card.

     a row: { label, badge:[class,text], chip:[region,code]|null, age, sub } */
  function cmpRow(r, inUse) {
    return '<div class="ar-cmp-r' + (inUse ? ' use' : '') + '">' +
      '<div class="ar-cmp-top"><span class="ar-src">' + r.label + '</span>' +
      (r.badge ? '<span class="badge ' + r.badge[0] + '">' + r.badge[1] + '</span>' : '') + '</div>' +
      '<div class="ar-cmp-bot">' + (r.chip ? cert(r.chip[0], r.chip[1]) + '<span class="ar-arrow">→</span>' : '') +
      '<span class="ar-to">' + r.age + '</span>' +
      '<span class="tiny">' + AR.ageLabel(r.age) + '</span></div>' +
      (r.sub ? '<div class="ar-cmp-sub">' + r.sub + '</div>' : '') + '</div>';
  }
  function cmp(a, b) {
    return '<div class="ar-cmp">' + cmpRow(a, true) + cmpRow(b, false) + '</div>';
  }

  /* ------------------------------------------------------------------------------- the card
     spec:
       t        the title (its raw TMDB map is what the cascade walks)
       set      the age set here: {age, kind, who, when}, or null
       stepper  a stepper spec to draw open, or null
       phase    'saving' | 'error' | null
       cleared  draw the cleared confirmation toast beside the card
       series   the title is a series
  */
  function card(spec) {
    var t = spec.t, set = spec.set || null;
    /* the stepper hangs off the BUTTON that opens it, not off the card, so it appears under
       the control that was pressed rather than under everything */
    var pick = spec.stepper ? stepper(spec.stepper) : '';
    var eff = AR.effective(t.tmdb, set);          /* FR-2, the only precedence in the round */
    var tr = eff.tmdb;                            /* TMDB's rating now, or null */

    var variant, badge;
    if (eff.source === 'set_here') {
      variant = ' ar-set'; badge = '<span class="badge ok">' + STR.b_set + '</span>';
    } else if (eff.source === 'tmdb') {
      variant = eff.tookOver ? ' ar-took' : '';
      badge = '<span class="badge info">' + (eff.tookOver ? STR.b_tmdb : STR.b_cascade) + '</span>';
    } else {
      variant = ' ar-none'; badge = '<span class="badge warn">' + STR.b_none + '</span>';
    }

    var out = [];
    out.push('<div class="row center"><h4 style="margin:0;">' + STR.h_card + '</h4><span class="spacer"></span>' +
      badge + '</div>');

    if (set && eff.tookOver) {
      /* ---- TMDB took over: the comparison the other way round ---- */
      out.push(cmp(
        { label: STR.in_use, badge: ['info', STR.b_tmdb], chip: [tr.region, tr.code], age: tr.age },
        { label: STR.set_unused, chip: null, age: set.age, sub: f(STR.set_by, { who: set.who, when: set.when }) }
      ));
      out.push('<div class="ar-note warn"><span class="ar-ic">▲</span><span>' + STR.took_over_line + '</span></div>');
      if (spec.series) out.push('<div class="tiny muted" style="margin-top:8px;">' + STR.series_note + '</div>');
      out.push(alsoHas(t.tmdb));
      out.push('<div class="pill-row ar-wrap" style="margin-top:11px;"><span class="btn sm fill" style="justify-content:center;">' +
        STR.use_mine + '</span>' + pick + '</div>' +
        '<div class="pill-row" style="margin-top:6px;"><span class="btn sm ghost fill" style="justify-content:center;">' +
        STR.remove_mine + '</span></div>');
      out.push('<div class="tiny muted" style="margin-top:9px;">' + STR.nfo_none + '</div>');

    } else if (set) {
      /* ---- an age set here, in force: the two kinds ---- */
      var isReplace = set.kind === AR.REPLACE;
      if (isReplace && tr) {
        /* replaces TMDB — side by side, ours on top */
        out.push(cmp(
          { label: STR.in_use, badge: ['ok', STR.b_set], chip: null, age: set.age,
            sub: f(STR.set_by, { who: set.who, when: set.when }) },
          { label: STR.from_tmdb, chip: [tr.region, tr.code], age: tr.age }
        ));
        out.push('<div class="ar-note info"><span class="ar-ic">i</span><span>' +
          STR.kind_replace_line + '</span></div>');
      } else {
        /* until TMDB rates it — one age, and the band states it */
        out.push('<div class="ar-band set">' +
          '<span class="ar-age">' + set.age + '</span>' +
          '<span class="ar-bt"><b>' + AR.ageLabel(set.age) + '</b>' +
          '<span class="tiny">' + f(STR.set_by, { who: set.who, when: set.when }) + '</span></span></div>');
        out.push('<div class="ar-note info"><span class="ar-ic">i</span><span>' +
          STR.kind_gap_line + '</span></div>');
        out.push('<div class="ar-hd">' + STR.tmdb_has_hd + '</div>' +
          '<div class="tiny muted">' + STR.tmdb_has_none + '</div>');
      }
      out.push('<div class="tiny" style="margin-top:9px;">' + STR.set_lead + '</div>');
      if (spec.series) out.push('<div class="tiny muted" style="margin-top:6px;">' + STR.series_note + '</div>');
      out.push(alsoHas(t.tmdb));
      out.push('<div class="pill-row ar-wrap" style="margin-top:11px;"><span class="btn sm fill" style="justify-content:center;">' +
        STR.change + '</span>' + pick + '</div>' +
        '<div class="pill-row" style="margin-top:6px;"><span class="btn sm ghost fill" style="justify-content:center;">' +
        STR.clear + '</span></div>');
      out.push('<div class="tiny muted" style="margin-top:9px;">' + STR.nfo_none + '</div>');

    } else if (!tr) {
      /* ---- unrated: nothing resolves, nothing set. NO bare 18 as the rating (FR-5). ---- */
      out.push('<div class="ar-band none"><span class="ar-ic">▲</span>' +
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
        '>' + (spec.phase === 'saving' ? STR.saving : (spec.phase === 'error' ? STR.try_again : STR.set_action)) +
        '</span>' + pick + '</div>');
      out.push('<div class="tiny muted" style="margin-top:9px;">' + STR.nfo_none + '</div>');

    } else {
      /* ---- the shipped card, for reference: resolved from TMDB, nothing set here ---- */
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
      (spec.cleared ? '<div class="toast">' +
        (AR.tmdbRating(t.tmdb) ? STR.cleared_toast_tmdb : STR.cleared_toast_18) + '</div>' : '') +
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

  /* the shipped ladder, optionally with the ages set here counted in and the section's chip */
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

  /* a row of the NO RATING list */
  function row(r, o) {
    o = o || {};
    var why = reasonOf(r);
    return '<div class="ar-row' + (o.on ? ' on' : '') + (o.sel === undefined ? ' go' : '') + '">' +
      (o.sel === undefined ? '<span></span>'
        : '<span class="ar-chk' + (o.on ? ' on' : '') + '">✓</span>') +
      '<span class="ar-po" style="background:' + AR.grad(r.nm) + ';">' + AR.initials(r.nm) + '</span>' +
      '<span class="ar-tnm">' + r.nm + ' <i>' + r.yr + '</i></span>' +
      '<span class="ar-kind"><span class="badge flat">' + r.kind + '</span></span>' +
      '<span class="ar-why">' + why.html + '</span>' +
      '<span class="ar-go">' + STR.s_open + '</span></div>';
  }

  /* a row of the SET HERE list. Its own grid, because its columns are different ones: the
     age in use, the kind of the age set here, who set it and when. A row where TMDB took
     over carries TWO ages — the one in use and the stored one that is not. */
  function setRow(r) {
    var eff = AR.effective(r.tmdb, r.set);
    var took = eff.tookOver;
    return '<div class="ar-row ar-srow' + (took ? ' took' : '') + '">' +
      '<span class="ar-po" style="background:' + AR.grad(r.nm) + ';">' + AR.initials(r.nm) + '</span>' +
      '<span class="ar-tnm">' + r.nm + ' <i>' + r.yr + '</i></span>' +
      '<span class="ar-kind"><span class="badge flat">' + r.kind + '</span></span>' +
      '<span class="ar-agec">' +
        (took ? cert(eff.tmdb.region, eff.tmdb.code) + '<span class="ar-arrow">→</span>' : '') +
        '<b>' + eff.age + '</b>' +
        (took ? '<span class="badge info">' + STR.b_tmdb + '</span>'
              : '<span class="badge ok">' + STR.b_set + '</span>') +
      '</span>' +
      '<span class="ar-kindc">' +
        (took ? '<b class="ar-tookw">' + STR.took_over_hd + '</b><span class="tiny">' +
                  r.set.age + ' set here, not used</span>'
              : '<span class="tiny">' + (r.set.kind === AR.REPLACE ? STR.s_kind_replace : STR.s_kind_gap) +
                '</span>' +
                (eff.tmdb ? '<span class="tiny muted">TMDB has ' + eff.tmdb.region + ' ' +
                   eff.tmdb.code + ' → ' + eff.tmdb.age + '</span>' : '')) +
      '</span>' +
      '<span class="ar-who"><span class="tiny">' + r.set.who + '</span>' +
        '<span class="tiny muted">' + r.set.when + '</span></span>' +
      '<span class="ar-go">' + STR.s_clear_one + '</span></div>';
  }

  /* spec:
       view     'none' (the no-rating list) | 'set' (the ages set here) | 'empty'
       sel      how many of the Pebble & Fern seven are ticked (0 = no selection)
       stepper  a stepper spec to draw as a panel under the action bar
       applied  {age, n} — the confirmation after an apply
       ladder   draw the ladder above the section (default true)
       rows     how many rows of the list to build (default all 148)
  */
  function tab(spec) {
    spec = spec || {};
    var showLadder = spec.ladder !== false;
    var applied = spec.applied || null;
    var left = applied ? AR.UNRATED.slice(applied.n) : AR.UNRATED;
    var out = [];

    if (showLadder) {
      out.push(ladder({
        extra: applied ? { age: applied.age, n: applied.n } : null,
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

    /* ------------------------------------------------------------- the SET HERE view */
    if (spec.view === 'set') {
      /* the seven bulk-set titles, then the two the brief names. Each carries the age set
         here with its kind derived from the TMDB map it had at save time, so the view's
         `until TMDB rates it` / `replaces TMDB` column is computed, never typed. */
      var np0 = AR.T.nightPirates.nm;
      /* the took-over title is its own story and must not also appear among the seven the
         bulk frames set to 0 — the first render listed `…and the Night Pirates` twice, once
         in each group, which reads as a defect in the list rather than as two states */
      var gapRows = AR.UNRATED.filter(function (r) { return r.nm !== np0; }).slice(0, 7).map(function (r) {
        return { nm: r.nm, yr: r.yr, kind: r.kind, tmdb: r.tmdb,
                 set: { age: 0, kind: AR.kindAtSave(r.tmdb), who: AR.SET_BY, when: AR.SET_WHEN } };
      });
      var aq = AR.T.aquarium, np = AR.T.nightPirates;
      var replaceRow = { nm: aq.nm, yr: aq.yr, kind: aq.kind, tmdb: aq.tmdb, set: AR.SET.aquarium };
      var tookRow = { nm: np.nm, yr: np.yr, kind: np.kind, tmdb: np.tmdb, set: AR.SET.nightPirates };
      var all = [tookRow].concat(gapRows, [replaceRow]);
      var took = all.filter(function (r) { return AR.effective(r.tmdb, r.set).tookOver; });
      var inUse = all.filter(function (r) { return !AR.effective(r.tmdb, r.set).tookOver; });

      out.push('<div class="row center" style="margin:0 0 4px;flex-wrap:wrap;">' +
        '<h3 style="margin:0;font-size:1.05rem;">' + STR.s_title_set + '</h3>' +
        '<span class="tiny muted" style="margin-left:10px;">' + f(STR.s_sub_set, { n: all.length }) +
        '</span></div>');
      out.push('<div class="ar-filters"><span class="seg">' +
        '<span>' + f(STR.s_view_none, { n: left.length }) + '</span>' +
        '<span class="on">' + f(STR.s_view_set, { n: all.length }) + '</span></span></div>');
      out.push('<div class="tiny muted" style="margin:0 0 11px;">' + STR.s_sethere_sub + '</div>');

      /* TMDB took over FIRST, under its own heading — the operator has to check these */
      if (took.length) {
        out.push('<div class="ar-grp warn"><b>' + f(STR.s_took_hd, { n: took.length }) + '</b>' +
          '<span class="tiny">' + STR.s_took_sub + '</span></div>');
        out.push('<div class="ar-list">' + took.map(setRow).join('') + '</div>');
      }
      out.push('<div class="ar-grp"><b>' + f(STR.s_set_hd, { n: inUse.length }) + '</b></div>');
      out.push('<div class="ar-list">' + inUse.map(setRow).join('') + '</div>');
      out.push('</div>');
      return out.join('');
    }

    /* ----------------------------------------------------------- the NO RATING view */
    out.push('<div class="row center" style="margin:0 0 4px;flex-wrap:wrap;">' +
      '<h3 style="margin:0;font-size:1.05rem;">' + STR.s_title + '</h3>' +
      '<span class="tiny muted" style="margin-left:10px;">' +
      f(STR.s_sub, { n: left.length, total: AR.LIBRARY_TOTAL }) + '</span></div>');
    var nothingN = left.filter(function (r) { return reasonOf(r).kind === 'nothing'; }).length;
    out.push('<div class="ar-filters"><span class="seg">' +
      '<span class="on">' + f(STR.s_view_none, { n: left.length }) + '</span>' +
      '<span>' + f(STR.s_view_set, { n: applied ? applied.n : 0 }) + '</span></span>' +
      '<span class="chip active-chip">' + STR.s_f_all + '</span>' +
      '<span class="chip ghost">' + f(STR.s_f_nothing, { n: nothingN }) + '</span>' +
      '<span class="chip ghost">' + f(STR.s_f_outside, { n: left.length - nothingN }) + '</span></div>');

    if (applied) {
      out.push('<div class="ar-note ok" style="margin-bottom:11px;"><span class="ar-ic">✓</span><span>' +
        f(STR.s_applied, { n: applied.n, age: applied.age, label: AR.ageLabel(applied.age) }) +
        '</span></div>');
    }

    var sel = spec.sel || 0;
    out.push('<div class="ar-list">' + left.map(function (r, i) {
      return row(r, sel ? { sel: 1, on: i < sel && r.pf === 1 } : {});
    }).join('') + '</div>');

    /* the action bar a selection raises. `position: sticky; bottom` in production, which is
       what keeps it in view over a 148-row list — the frame scrolls so the picture shows it
       doing that rather than asserting it. */
    if (sel) {
      out.push('<div class="ar-bulk"><span class="ar-chk some">–</span>' +
        '<span class="ar-n">' + f(STR.s_selected, { n: sel }) + '</span>' +
        '<span class="btn sm ghost">' + STR.s_clear_sel + '</span>' +
        '<span class="ar-wrap" style="margin-left:auto;"><span class="btn sm primary">' +
        f(STR.p_title_bulk, { n: sel }) + '</span>' +
        (spec.stepper ? stepper(Object.assign({}, spec.stepper, { bulk: sel, panel: true })) : '') +
        '</span></div>');
    }

    out.push('</div>');
    return out.join('');
  }

  return { card: card, tab: tab, stepper: stepper, ladder: ladder, STR: STR, f: f };
})();
