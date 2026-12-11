/* ================================================================================================
   overflows-kit.js — builds the frames from window.PO and nothing else.

   THE MARKUP IS THE SHIPPED MARKUP. Every element, class, inline style and attribute order below is
   copied from the two production files, so a picture here is the production layout and not a
   re-interpretation of it:

     Samsung blocks  src/wasmJsMain/kotlin/dev/jellystructure/ui/SamsungTvRequests.kt
                     (`draw()`, `samsungGroups()`, `samsungRow()`)
     Hero rows       src/wasmJsMain/kotlin/dev/jellystructure/ui/RaviloConfig.kt (`renderHeroes()`)

   Each builder takes an option — 'today', 'a' or 'b' — and the deltas are marked `OPTION A` /
   `OPTION B` inline. 'today' is the shipped page with the shipped stand-ins: it is the thing the two
   options are measured against, and it is the frame that reproduces the defect.

   NO ids on anything inside a frame. The shipped page gives the note input and the Withdrawn fold
   ids, but a document here holds several frames, and a duplicated id is the trap that takes a round
   out at render time (PROCESS.md's SVG-id note is the same trap in a different costume). Nothing in
   these pictures is interactive, so the ids carry nothing. Frame ids are the PNG names and are set
   in frames.html.
   ================================================================================================ */

(function () {
  'use strict';

  var PO = window.PO;
  var T = PO.t;

  var esc = function (s) {
    return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  };
  var fill = function (s, vars) {
    return s.replace(/\{(\w+)\}/g, function (_, k) { return vars[k]; });
  };

  /* samsungCount(): the i18n count key for a known state. Every state this round draws is known. */
  var STATE_ORDER = ['REQUESTED', 'APPROVED', 'READY', 'REJECTED', 'WITHDRAWN'];
  var count = function (state, n) { return fill(T['count_' + state.toLowerCase()], { n: n }); };

  /* ==============================================================================================
     1 · SAMSUNG TV REQUESTS
     ============================================================================================== */

  /* samsungRow() — one `.card` per TV. `requester` is passed in because the brief fixes it: "the
     card's Requester: … line repeats whatever the heading says", which is what the option decides. */
  function samsungRow(tv, requester, option) {
    /* OPTION A and OPTION B both add `wrap-any` to the Requester line and to the DUID <code>.
       `.wrap-any` is a SHIPPED class (design/app/app.css:124 — `overflow-wrap: anywhere; min-width: 0`),
       so neither option adds a line of CSS here. 'today' is drawn without it, as shipped. */
    var wrapCls = option === 'today' ? '' : ' wrap-any';
    var codeCls = option === 'today' ? '' : ' class="wrap-any"';

    return '' +
      '<div class="card" style="padding:16px;margin-bottom:12px">' +
        '<div style="display:flex;gap:12px;align-items:center;flex-wrap:wrap">' +
          '<strong>' + esc(tv.name) + '</strong>' +
          '<span class="badge info">' + esc(T['state_' + tv.state.toLowerCase()]) + '</span>' +
          '<span class="spacer"></span>' +
          '<span class="tiny muted">' + esc(tv.created) + '</span>' +
        '</div>' +
        '<div class="tiny muted' + wrapCls + '">' +
          esc(T.requester) + ': ' + esc(requester) + ' · ' + esc(T.model) + ': ' + esc(tv.model) +
          ' · Tizen ' + esc(tv.tizen) +
        '</div>' +
        '<div style="display:flex;gap:8px;align-items:center;margin-top:8px">' +
          '<code' + codeCls + '>' + esc(tv.duid) + '</code>' +
          '<button class="btn sm ghost">' + esc(T.copy) + '</button>' +
        '</div>' +
        (tv.decided
          ? '<div class="tiny muted">' + esc(T.decided) + ': ' + esc(tv.decided) + ' · ' + esc(PO.decidedBy) + '</div>'
          : '') +
        (tv.readyFrom
          ? '<div class="tiny muted">' + esc(T.ready_release) + ': ' + esc(tv.readyFrom) + '</div>'
          : '') +
        (tv.state === 'REQUESTED'
          ? '<div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-top:12px">' +
              '<input type="text" maxlength="500" placeholder="' + esc(T.note_optional) + '" ' +
                     'aria-label="' + esc(T.note_optional) + '">' +
              '<button class="btn sm">' + esc(T.approve) + '</button>' +
              '<button class="btn sm ghost">' + esc(T.reject) + '</button>' +
            '</div>'
          : '') +
      '</div>';
  }

  /* samsungGroups() — one `<section>` per viewer. THIS is the function the round is about: the
     three options differ only in what heads the nameless block, and in nothing else. */
  function samsungGroups(option) {
    return PO.viewers.map(function (v) {

      var byState = {};
      v.tvs.forEach(function (tv) { byState[tv.state] = (byState[tv.state] || 0) + 1; });
      var badges = STATE_ORDER.filter(function (s) { return byState[s]; }).map(function (s) {
        return '<span class="badge">' + esc(count(s, byState[s])) + '</span>';
      }).join('');

      /* ---- the heading, and the only place the options disagree ---- */
      var heading, idLine = '', requester;

      if (v.name) {
        /* A named viewer is identical in all three options. In option A, Bruno's name came from the
           Jellyfin account rather than from a paired device, and the picture shows that this is
           invisible — which is the argument for A. */
        heading = '<h2 style="margin:0">' + esc(v.name) + '</h2>';
        requester = v.name;

      } else if (option === 'a') {
        /* OPTION A — the heading is always a name. An account Jellyfin no longer has is the only
           nameless case left, and it reads `Removed viewer`. The raw id moves to a `tiny muted`
           monospace line under the heading that wraps anywhere, so it is still copyable and still
           searchable but no longer sets the page's width.
           `.wrap-any` is shipped (app.css:124). No new CSS. */
        heading = '<h2 style="margin:0">' + esc(T.removed_viewer) + '</h2>';
        idLine = '<div class="tiny muted wrap-any" style="margin:-2px 0 9px">' +
                   '<code>' + esc(v.accountId) + '</code>' +
                 '</div>';
        requester = T.removed_viewer;

      } else if (option === 'b') {
        /* OPTION B — today's heading kept. The id IS the heading; it only stops setting the page's
           width. `wrap-any` on the h2 is a shipped class, so B adds no CSS either. */
        heading = '<h2 class="wrap-any" style="margin:0">' + esc(v.accountId) + '</h2>';
        requester = v.accountId;

      } else {
        /* TODAY — the shipped heading. 32 hex characters, one word, no break opportunity, in an h2
           at the UA's 1.5em over Space Grotesk 600. This is the overflow. */
        heading = '<h2 style="margin:0">' + esc(v.accountId) + '</h2>';
        requester = v.accountId;
      }

      var live = v.tvs.filter(function (tv) { return tv.state !== 'WITHDRAWN'; });
      var withdrawn = v.tvs.filter(function (tv) { return tv.state === 'WITHDRAWN'; });

      return '' +
        '<section class="samsung-viewer" style="margin-bottom:24px">' +
          '<div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;margin-bottom:8px">' +
            heading + badges +
          '</div>' +
          idLine +
          live.map(function (tv) { return samsungRow(tv, requester, option); }).join('') +
          (withdrawn.length
            /* The brief asks for this fold OPEN, so the one Withdrawn row is in the picture. */
            ? '<details open>' +
                '<summary class="tiny muted" style="cursor:pointer;margin-bottom:8px">' +
                  esc(fill(T.withdrawn_group, { n: withdrawn.length })) +
                '</summary>' +
                withdrawn.map(function (tv) { return samsungRow(tv, requester, option); }).join('') +
              '</details>'
            : '') +
        '</section>';
    }).join('');
  }

  /* The page around the list. The page bar and the certificate/release lines are out of scope per
     the brief and are drawn exactly as shipped, so the blocks sit where they really sit. */
  function samsungPage(option) {
    return '' +
      '<div class="pagebar">' +
        '<h1>' + esc(T.title) + '</h1>' +
        '<span class="spacer"></span>' +
        '<button class="btn sm ghost">' + esc(T.refresh) + '</button>' +
      '</div>' +
      '<p class="page-sub">' + esc(T.intro) + '</p>' +
      '<div role="status" aria-live="polite" class="tiny muted"></div>' +
      '<div class="card" style="padding:16px;margin:16px 0">' +
        '<div class="tiny muted">' + esc(T.release) + ': ' + esc(PO.release.tag) + ' · ' +
          esc(T.checked) + ': ' + esc(PO.release.checked) + '</div>' +
        '<button class="btn sm">' + esc(T.copy_all) + '</button>' +
      '</div>' +
      '<div class="samsung-rows">' + samsungGroups(option) + '</div>';
  }

  /* ==============================================================================================
     2 · RAVILO → LAYOUT, THE HERO-ITEM ROW
     ============================================================================================== */

  function heroGradient(hue) {
    return 'linear-gradient(145deg,hsl(' + hue + ' 48% 36%),hsl(' + ((hue + 45) % 360) + ' 52% 14%))';
  }

  function heroRow(h, option) {
    var badgeHtml = h.badge
      ? '<span class="badge" style="font-size:.6rem;vertical-align:middle">' + esc(h.badge) + '</span>'
      : '';
    var tagHtml = h.tagline
      ? '<div class="tiny" style="color:var(--ink-soft);margin-top:1px;font-style:italic;' +
        'overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' + esc(h.tagline) + '</div>'
      : '';

    /* OPTION A and OPTION B both add one class to the row, `hero-row`, which is what scopes every
       new rule to the hero list and leaves collection rows, Top 10 and the builders alone. Checked
       against design/app/wf.css and against every hero-/cfg- name in design/app and src/wasmJsMain:
       `hero-row`, `hero-ctl` and `hero-state` are all free. */
    var rowCls = 'cfg-row' + (option === 'today' ? '' : ' hero-row') + (h.enabled ? '' : ' off');

    var lead = '' +
      '<span class="drag-handle" style="cursor:grab;user-select:none;flex-shrink:0">⠿</span>' +
      '<div class="hero-thumb" style="background:' + heroGradient(h.hue) + '">' +
        '<span class="t">' + esc(h.short) + '</span>' +
      '</div>' +
      /* `flex:1` is already `1 1 0%`, so the title column's hypothetical main size is zero and it
         stays on line one under option A's wrap. Nothing here changes. */
      '<div style="flex:1;min-width:0">' +
        '<div class="nm" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">' +
          esc(h.title) + ' ' + badgeHtml +
        '</div>' +
        '<div class="src">' + esc(h.meta) + '</div>' +
        tagHtml +
      '</div>';

    /* The four controls, in the shipped order. `hero-state` is the show/hidden word; it carries a
       class in A and B so option B can hide it at phone width and A can keep it. */
    var stateCls = 'muted tiny' + (option === 'today' ? '' : ' hero-state');
    var controls = '' +
      '<button class="btn sm ghost" title="Edit badge &amp; tagline" style="flex-shrink:0;padding:4px 8px">✎</button>' +
      '<span class="' + stateCls + '" style="flex-shrink:0;font-size:.75rem">' +
        (h.enabled ? 'show' : 'hidden') +
      '</span>' +
      '<span class="toggle' + (h.enabled ? ' on' : '') + '" style="cursor:pointer;flex-shrink:0"></span>' +
      '<button class="btn sm ghost" style="flex-shrink:0">✕</button>';

    /* OPTION A — the only markup change either option needs: the four controls get one wrapper, so
       they can move to a second line as a group and stay right-aligned. On the desktop the wrapper
       is `flex: none` with the row's own 12 px gap inside it, which is pixel-for-pixel today's row.
       OPTION B and TODAY keep the four controls as flat children of the row. */
    if (option === 'a') controls = '<div class="hero-ctl">' + controls + '</div>';

    return '<div class="' + rowCls + '" draggable="true">' + lead + controls + '</div>';
  }

  function heroPage(option) {
    return '' +
      '<div class="pagebar"><h1>Ravilo</h1></div>' +
      '<div class="card" style="padding:18px 20px;margin-bottom:18px">' +
        '<div class="row center" style="margin-bottom:8px">' +
          '<div style="font-weight:600;font-size:1.02rem">Home hero carousel</div>' +
          '<span class="badge info" style="margin-left:8px;flex-shrink:0">1–10 items</span>' +
          '<span class="spacer"></span>' +
          '<button class="btn sm ghost">+ Add hero item</button>' +
        '</div>' +
        '<p style="font-size:.82rem;color:var(--ink-soft);margin:0 0 14px">' +
          'The top banner on the Home page. Drag to reorder; the carousel auto-advances on the TV. ' +
          'Each collection can have its own hero too — set it in the collection&rsquo;s editor.' +
        '</p>' +
        '<div style="display:flex;flex-direction:column;gap:9px">' +
          PO.heroes.map(function (h) { return heroRow(h, option); }).join('') +
        '</div>' +
      '</div>';
  }

  /* ==============================================================================================
     3 · THE FRAME
     ============================================================================================== */

  /* A frame is a slice of the admin's content column at the width named in its id. The option class
     `po-a` / `po-b` is on the frame and exists ONLY so both options can live in one document: the
     shipped form of every rule in overflows-round.css drops that one ancestor selector, and the
     file says so beside each rule. */
  function frame(id, kind, option, width) {
    var el = document.createElement('div');
    el.className = 'rnd-frame po-' + option;
    el.id = id;
    el.setAttribute('data-theme', 'light');
    el.style.width = width + 'px';

    var main = document.createElement('div');
    main.className = 'app-main2';
    main.innerHTML = kind === 'samsung' ? samsungPage(option) : heroPage(option);
    el.appendChild(main);
    return el;
  }

  window.POKit = { frame: frame };
})();
