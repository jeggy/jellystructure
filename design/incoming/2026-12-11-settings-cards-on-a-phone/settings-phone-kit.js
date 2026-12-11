/* =============================================================================================
   settings-phone-kit.js — the builders every frame in this round is drawn from.

   THE ONE IDEA WORTH READING BEFORE THE CSS:

   All three age-rating options emit THE SAME MARKUP, and so does the desktop row. The `li.rc-item`
   always holds three wrappers —

       .rcp-head   grip · ord · code · name · (option C's ⋯)
       .rcp-meta   board · code chips · `shown by default`
       .rc-actions ▲ ▼ ✕   (option B's carry a label span as well)

   — and at desktop width those wrappers are `display: contents` with an `order` on each child, so
   the li's flex children come out in exactly the shipped sequence (grip, ord, code, name, board,
   chips, tag, actions) with the shipped 10px gap and the shipped `margin-left: auto` on .rc-actions.
   That is how "desktop is unchanged" is PROVED rather than asserted: the desktop frames in this
   round render from the phone markup through the shipped rules, with no option class doing anything.

   The switch is a CONTAINER QUERY on .rc-list, not a media query on the viewport — the brief asks
   for the list width, and the list width is what decides whether the row fits. See
   settings-phone-round.css §3.

   `rcpOpt` therefore only selects which of the three `@container` blocks applies, and whether the
   ⋯ node exists at all.
   ============================================================================================= */
(function (global) {
  'use strict';

  var D = global.SPD;

  function h(s) { return String(s); }

  /* ---------------------------------------------------------------------------------------------
     The jellyfish mark. Its gradient id is minted from a counter: a document holding a dozen frames
     must never define the same SVG id twice, or Chromium refuses to resolve the paint server in a
     hidden subtree and every later reference paints nothing — in a VISIBLE frame (PROCESS.md trap 1).
     --------------------------------------------------------------------------------------------- */
  var JELLY =
    '<svg viewBox="12 20 76 76" aria-hidden="true" style="width:1.12em;height:1.12em;flex:none">' +
    '<defs><linearGradient id="spJelly" x1="0" y1="0" x2="1" y2="1">' +
    '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
    '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#spJelly)"/>' +
    '<g stroke="url(#spJelly)" stroke-width="4.5" stroke-linecap="round" fill="none">' +
    '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
    '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/>' +
    '</g></svg>';
  var gradN = 0;
  function jelly() { gradN += 1; return JELLY.replace(/spJelly/g, 'spJelly' + gradN); }

  /* The shell. The sidebar is out of scope and is drawn only so the content column has its true
     width at 1280 (1280 − 248 sidebar − 76 .app-main2 padding = 956). */
  var NAV = [
    ['Dashboard', 0], ['Library', 0], ['Activity', 0],
    ['Ravilo &middot; Overview', 0], ['Users &amp; devices', 0], ['Live TV', 0], ['Settings', 1]
  ];

  function sidebar() {
    return '<aside class="app-side">' +
      '<div class="logo">' + jelly() + ' jellystructure</div>' +
      NAV.map(function (n) {
        return '<a class="nav' + (n[1] ? ' active' : '') + '"><span class="l">' + n[0] + '</span></a>';
      }).join('') +
      '<div class="rnd-sidefade"></div></aside>';
  }

  var BURGER =
    '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" ' +
    'stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg>';

  function topbar() {
    return '<div class="app-topbar"><span class="burger">' + BURGER + '</span>' +
           '<span class="tb-logo">' + jelly() + ' jellystructure</span></div>';
  }

  /* =============================================================================================
     1 · THE AGE-RATING CARD
     ============================================================================================= */

  /** ▲ ▼ ✕, in that order, with the shipped `.dis` on the ends and the shipped `title`s. */
  function actions(i, n, opt) {
    var lbl = function (word) { return opt === 'b' ? '<span class="rcp-lbl">' + word + '</span>' : ''; };
    var cls = opt === 'b' ? ' rcp-lbl-btn' : '';
    return '<span class="rc-actions rcp-acts' + (opt === 'b' ? ' rcp-strip' : '') + '">' +
      '<span class="rc-btn up' + cls + (i === 0 ? ' dis' : '') + '" title="' + D.RC_CARD.titles.up + '">' +
        '<span class="rcp-g">&#9650;</span>' + lbl(D.RC_CARD.titles.up) + '</span>' +
      '<span class="rc-btn down' + cls + (i === n - 1 ? ' dis' : '') + '" title="' + D.RC_CARD.titles.down + '">' +
        '<span class="rcp-g">&#9660;</span>' + lbl(D.RC_CARD.titles.down) + '</span>' +
      '<span class="rc-btn rm' + cls + ' rcp-rm" title="' + D.RC_CARD.titles.remove + '">' +
        '<span class="rcp-g">&#10005;</span>' + lbl(D.RC_CARD.titles.remove) + '</span>' +
      '</span>';
  }

  /** Option C's ⋯ and its popover. `.menu-wrap` / `.menu` / `.menu-item` are the shipped popover. */
  function moreMenu(open) {
    return '<span class="menu-wrap rcp-more' + (open ? ' open' : '') + '">' +
      '<span class="rc-btn rcp-more-btn" title="' + D.RC_CARD.titles.more + '">&#8943;</span>' +
      '<span class="menu rcp-menu">' +
        D.RC_CARD.menu.map(function (m) {
          return '<span class="menu-item rcp-mi' + (m.key === 'remove' ? ' rcp-mi-bad' : '') + '">' +
                 '<span class="mi-ic">' + m.glyph + '</span>' + h(m.label) + '</span>';
        }).join('') +
      '</span></span>';
  }

  /**
   * One region row. Identical for every option bar C's ⋯ node; the layout comes from the option
   * class on the .rc-list and the container query, never from here.
   */
  function rcItem(r, i, n, opt, menuOpen) {
    /* The ONE markup difference between the options, and it is one node: the brief puts
       `shown by default` on line 1 in B and on line 2 in A and C. At desktop `order: 7` returns it
       to the shipped place from either wrapper, so the desktop row is identical in all three. */
    var tag = i === 0 ? '<span class="rc-top-tag">' + D.RC_CARD.topTag + '</span>' : '';
    return '<li class="rc-item' + (i === 0 ? ' top' : '') + '" draggable="true">' +
      '<span class="rcp-head">' +
        '<span class="rc-grip">&#10239;</span>' +
        '<span class="rc-ord">' + (i + 1) + '</span>' +
        '<span class="rc-cc">' + h(r.code) + '</span>' +
        '<span class="rc-name rcp-name">' + h(r.name) + '</span>' +
        (opt === 'b' ? tag : '') +
        (opt === 'c' ? moreMenu(!!menuOpen) : '') +
      '</span>' +
      '<span class="rcp-meta">' +
        '<span class="rc-sys">' + h(r.system) + '</span>' +
        '<span class="rc-scale">' + r.scale.map(function (c) { return '<span>' + h(c) + '</span>'; }).join('') + '</span>' +
        (opt === 'b' ? '' : tag) +
      '</span>' +
      actions(i, n, opt) +
      '</li>';
  }

  /**
   * The whole shipped card — `.card.set-section#sect-ageratings` — with its title, badge and hint
   * verbatim, the list, and the shipped `+ Add region` control untouched below it.
   *
   * `opt` is 'a' | 'b' | 'c'; at 1280 it changes nothing, which is the point.
   */
  function rcCard(opt, menuRow) {
    var C = D.RC_CARD;
    var n = D.CASCADE.length;
    return '<div class="card set-section tab-show" id="sect-ageratings">' +
      '<div class="row center"><h3 style="font-size:1rem;margin:0;">' + C.title + '</h3>' +
        '<span class="badge info" style="margin-left:8px;">' + C.badge + '</span></div>' +
      '<div class="tiny muted" style="margin:8px 0 2px;line-height:1.6;">' + C.hint + '</div>' +
      '<ol class="rc-list rcp-' + opt + '">' +
        D.CASCADE.map(function (r, i) {
          return rcItem(r, i, n, opt, menuRow === i);
        }).join('') +
      '</ol>' +
      '<div class="rc-add">' +
        '<span class="btn sm">' + C.add + '</span>' +
        '<span class="tiny muted">' + C.addHint + '</span>' +
      '</div></div>';
  }

  /* =============================================================================================
     2 · THE AI CARD

     THERE IS NO `phone` SWITCH HERE, and that is the point. Every AI frame in this round — 375, 412
     and 1280 — renders from exactly this markup; the layout comes from a container query on the job
     box in settings-phone-round.css §4.

     The one change from the shipped markup is that the three control widths LEAVE IT. Shipped,
     they are inline (`style="width:340px;max-width:100%"`, `width:120px`, `width:110px`), and an
     inline width cannot be beaten from a stylesheet without `!important`. They move, unchanged, to
     `.aim-row .aim-model` / `.aim-effort` / `.aim-limit` / `.aim-steps`. That is why the desktop
     frame is still the shipped card: same numbers, different file.
     ============================================================================================= */

  /**
   * One field. A REAL `<select>` / `<input>`, not a div dressed as one: the whole question in the
   * AI card is how a closed native select behaves when the text is longer than the control, and a
   * div would answer a question nobody asked.
   */
  function aiField(f, key, value, wide, numeric) {
    var cls = 'field aim-f' + (wide ? ' aim-f-wide' : '');
    var ctl = 'input aim-' + key + (numeric ? ' aim-num' : ' aim-sel');
    var control = numeric
      ? '<input class="' + ctl + '" type="number" value="' + h(value) + '">'
      : '<select class="' + ctl + '">' +
          (f.options || [value]).map(function (o) {
            return '<option' + (o === value ? ' selected' : '') + '>' + h(o) + '</option>';
          }).join('') +
        '</select>';
    return '<div class="' + cls + '" style="margin:0">' +
      '<label>' + f.label + '</label>' + control + '</div>';
  }

  function aiCard(job) {
    var F = D.AI_FIELDS;
    return '<div class="box aim-box" style="border:1px solid var(--line);border-radius:8px;padding:14px 16px;margin:14px 0 0">' +
      '<div style="display:flex;align-items:center;justify-content:space-between">' +
        '<span style="font-size:.92rem;font-weight:600">' + h(job.title) + '</span>' +
        '<span class="toggle on" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span></div>' +
      '<p class="hint" style="margin:6px 0 10px">' + job.what + '</p>' +
      '<div class="aim-row" style="display:flex;gap:14px;flex-wrap:wrap;align-items:flex-end">' +
        aiField(F.model, 'model', job.model, true, false) +
        aiField(F.effort, 'effort', job.effort, false, false) +
        aiField(F.limit, 'limit', job.limit, false, true) +
        (job.steps ? aiField(F.steps, 'steps', job.steps, false, true) : '') +
      '</div>' +
      job.status.map(function (s) {
        return '<div class="tiny muted" style="margin-top:10px">' + h(s) + '</div>';
      }).join('') +
      '</div>';
  }

  /**
   * The two job cards, and nothing else.
   *
   * The shipped `#sect-ai` card also holds the installation toggle, the provider select, the API-key
   * field and three other jobs. None of that is in scope and none of it is drawn — and no heading or
   * hint is INVENTED to stand in for it either, because a string nobody has written is the one thing
   * in a mockup that gets read back as a decision. Each job card carries its own shipped title and
   * its own shipped `what` paragraph, verbatim, which is the title and hint the brief asks for.
   */
  function aiSection() {
    return '<div class="card set-section tab-show" id="sect-ai" style="padding-top:2px">' +
      D.AI_JOBS.map(function (j) { return aiCard(j); }).join('') +
      '</div>';
  }

  /* =============================================================================================
     3 · THE RENDER TARGET

     One PNG per `.rnd-frame`, named from the element's id, so an id here IS the brief's file name.
     ============================================================================================= */
  function frame(id, theme, width, inner, extraMainCls) {
    var el = document.createElement('div');
    el.className = 'rnd-frame';
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = width + 'px';
    el.innerHTML =
      '<div class="shell">' + (width >= 981 ? sidebar() : '') +
      '<main class="app-main2' + (extraMainCls ? ' ' + extraMainCls : '') + '">' +
      (width <= 980 ? topbar() : '') + inner + '</main></div>';
    return el;
  }

  global.SPKit = { rcCard: rcCard, aiSection: aiSection, frame: frame, jelly: jelly };
}(window));
