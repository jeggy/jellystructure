/* ================================================================================================
   lineup-kit.js — builds every frame from window.LTV and nothing else.

   THIS ROUND'S COPY, and the two differences from the copy committed with
   design/incoming/2026-12-11-livetv-lineup-on-a-phone/ are both in `head()`: the inline `<th>`
   widths are the ones the BUILD landed (Type 130, not the round's 86), and a `window.LTV_TH` switch
   draws either that shipped header row or this round's proposed one. Everything else is byte for
   byte the reported kit, including option B's and option C's builders — this round draws option A's
   markup only (`option = 'a'`), those paths never run, and they are left in rather than edited so
   that a diff against the previous round reads as the two intended changes and nothing else.

   THE MARKUP IS THE SHIPPED MARKUP. Every element, class, inline style and attribute order in the
   builders below is copied from the production source, so a picture here is the production layout
   and not a re-interpretation of it:

     the page              src/wasmJsMain/kotlin/dev/jellystructure/ui/LiveTv.kt
                           (`renderLiveTvFull`, `renderLineupBody`, `lineupBannerHtml`,
                           `statusCellHtml`, `radioMarkHtml`)
     the page bar          src/wasmJsMain/kotlin/dev/jellystructure/ui/BrandMark.kt (`raviloPageBar`)
     the phone top bar     src/wasmJsMain/kotlin/dev/jellystructure/ui/Shell.kt (`.app-topbar`)
     the schedule control  src/commonMain/kotlin/dev/jellystructure/ui/SchedulePickerHtml.kt
                           (`schedulePickerField` at HOURS / n=1 / minute 0)

   WHAT EACH OPTION CHANGES IN THE MARKUP — the whole of the Kotlin cost, in one place:

     A  NOTHING. Not one element, not one class, not one attribute. A is `lineup-round.css`'s
        `@media (max-width: 640px)` block and nothing else, and that is the strongest thing about
        it. (The ONE markup change below is not A's — it is the Guide card's inline `width:340px`,
        which all three options need; see `guideCard`.)
     B  two additions per channel — a read-only `.ltv-ro` name beside the name field, and, for the
        ONE open channel, an extra `<tr class="ltv-ed">` holding the editor — plus the open/closed
        fold state in the frontend that decides which channel gets it.
     C  one wrapper — `<div class="ltv-scroll">` around the table, with the edge fade as its own
        `::after` and a `.ltv-swipe` hint line above it.

   NO ids inside a frame, with ONE documented exception, and every SVG gradient id is minted from a
   counter. A document here holds two frames (dark and light) and a duplicated id is the trap
   PROCESS.md names: `url(#id)` resolves to the first match in the DOCUMENT, so the second frame's
   mark would paint from the first frame's defs. The exception is the *Lineup changed* banner, which
   keeps its shipped `id="ltv-banner"` because the shared phone rule in `lineup-round.css` targets
   that id rather than adding a class — so the drawing has to carry what the rule matches. It is
   duplicated across the two theme frames, which is invalid HTML and harmless here: nothing in these
   pictures is interactive, nothing reads it with `getElementById`, and no paint server is involved.
   Frame ids are the PNG names and are set in frames.html.
   ================================================================================================ */

(function () {
  'use strict';

  var D = window.LTV;
  var T = D.t;

  var esc = function (s) {
    return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  };

  /* Every SVG paint-server id in this document comes from here. */
  var uid = 0;
  var nextId = function (stem) { return stem + '-' + (++uid); };

  /* ──────────────────────────────────────────────────────────────────────────────────────────────
     1 · THE MARKS (BrandMark.kt, LiveTv.kt)
     ────────────────────────────────────────────────────────────────────────────────────────────── */

  function raviloMark() {
    var g = nextId('ravJelly');
    return '<svg viewBox="12 20 76 76" aria-hidden="true" style="width:1.12em;height:1.12em;flex:none;' +
      'filter:drop-shadow(0 0 8px rgba(123,110,240,.5))"><defs><linearGradient id="' + g + '" x1="0" y1="0" x2="1" y2="1">' +
      '<stop offset="0" stop-color="#7b6ef0"/><stop offset="1" stop-color="#3fb6f5"/></linearGradient></defs>' +
      '<path d="M22 52 C22 24 78 24 78 52 C66 45 59 45 50 49 C41 45 34 45 22 52 Z" fill="url(#' + g + ')"/>' +
      '<g stroke="url(#' + g + ')" stroke-width="4.5" stroke-linecap="round" fill="none">' +
      '<path d="M33 51 q-5 12 1 20 q5 8 0 14" opacity=".9"/><path d="M44 52 q-4 13 1 21 q4 9 0 13" opacity=".72"/>' +
      '<path d="M56 52 q4 13 -1 21 q-4 9 0 13" opacity=".72"/><path d="M67 51 q5 12 -1 20 q-5 8 0 14" opacity=".9"/></g></svg>';
  }

  function brandMark(attrs) {
    var g = nextId('jsg');
    return '<svg ' + attrs + ' viewBox="0 0 100 100" aria-hidden="true"><defs><linearGradient id="' + g + '" x1="0" y1="0" x2="1" y2="1">' +
      '<stop offset="0" stop-color="#b15cd0"/><stop offset=".52" stop-color="#7b6ef0"/><stop offset="1" stop-color="#00a4dc"/></linearGradient></defs>' +
      '<rect width="100" height="100" rx="30" fill="url(#' + g + ')"/>' +
      '<g transform="translate(13 13) scale(.74)" fill="#fff"><rect x="10" y="10" width="35" height="35" rx="9"/>' +
      '<rect x="55" y="10" width="35" height="35" rx="9" opacity=".5"/><rect x="10" y="55" width="35" height="35" rx="9" opacity=".5"/>' +
      '<rect x="55" y="55" width="35" height="35" rx="9" fill="none" stroke="#fff" stroke-width="6"/>' +
      '<path d="M68 64 L84 72.5 L68 81 Z"/></g></svg>';
  }

  /* The broadcast mark, `((•))`. No paint server, so no id — the five paths exactly as the page
     emits them, with the stroke treatment coming from wf.css's `.radiomark`. */
  function radioMark() {
    return '<span class="radiomark" aria-label="Radio" role="img"><svg viewBox="0 0 24 24" aria-hidden="true">' +
      '<circle cx="12" cy="12" r="2.3"/><path d="M15.7 8.3A5.2 5.2 0 0 1 15.7 15.7"/>' +
      '<path d="M18.2 5.8A8.8 8.8 0 0 1 18.2 18.2"/><path d="M8.3 8.3A5.2 5.2 0 0 0 8.3 15.7"/>' +
      '<path d="M5.8 5.8A8.8 8.8 0 0 0 5.8 18.2"/></svg></span>';
  }

  /* ──────────────────────────────────────────────────────────────────────────────────────────────
     2 · THE PAGE ABOVE THE LINEUP — identical in all three options
     ────────────────────────────────────────────────────────────────────────────────────────────── */

  /* Shell.kt's `.app-topbar`, which app.css shows at ≤ 980 px and hides above it. Drawn in every
     frame; at 1280 the shipped `display: none` takes it away by itself, which is why the desktop
     frame carries it too and shows nothing. */
  function topBar() {
    return '<header class="app-topbar">' +
      '<button class="burger" aria-label="Open navigation">' +
      '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">' +
      '<line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="18" x2="21" y2="18"/></svg>' +
      '</button>' +
      '<div class="tb-logo">' + brandMark('class="brand-mark"') + ' ' + esc(T.topbarLogo) + '</div>' +
      '</header>';
  }

  /* raviloPageBar("Ravilo · Live TV", "app config", <the page's own controls>). */
  function pageBar() {
    var b = D.bar;
    var controls =
      '<span class="badge ok" title="Live TV is served by Jellyfin; jellystructure organizes how it appears in Ravilo.">' +
        esc(b.reach) + '</span>' +
      '<button class="btn sm ghost">' + esc(b.refresh) + '</button>' +
      '<span class="chip" style="gap:9px"><span class="tiny muted">' + esc(b.masterLabel) + '</span>' +
      '<span class="toggle' + (b.masterOn ? ' on' : '') + '"></span></span>';
    return '<div class="pagebar" style="position:sticky;top:0;z-index:50;background:var(--bg);' +
      'border-bottom:1px solid var(--line);margin-bottom:18px">' +
      '<h1 style="display:flex;align-items:center;gap:.4em">' + raviloMark() + ' ' + esc(b.title) + '</h1>' +
      '<span class="badge info" style="margin-left:2px">' + esc(b.badge) + '</span>' +
      '<span class="spacer"></span>' + controls + '</div>';
  }

  function pageSub() {
    return '<p class="page-sub">' + esc(T.pageSub1) + '<b>' + esc(T.pageSubB1) + '</b>' + esc(T.pageSub2) +
      '<b>' + esc(T.pageSubB2) + '</b>' + esc(T.pageSub3) + '<a href="#">' + esc(T.pageSubLink) + '</a>' +
      esc(T.pageSub4) + '</p>';
  }

  function sourceCard() {
    var kv = D.source.map(function (s) {
      return '<div><div class="k">' + esc(s.k) + '</div><div class="v"' +
        (s.big ? '' : ' style="font-size:.95rem"') + '>' + esc(s.v) + '</div></div>';
    }).join('');
    return '<div class="card fill">' +
      '<div class="row center"><h3 style="margin:0;font-size:1.05rem">' + esc(T.sourceH) + '</h3></div>' +
      '<hr class="dash" style="margin:11px 0">' +
      '<div class="ltv-kv">' + kv + '</div>' +
      '<div class="note blue" style="margin-top:14px">' + esc(T.sourceNote1) + '<b>' + esc(T.sourceNoteB) +
      '</b>' + esc(T.sourceNote2) + '</div>' +
      '</div>';
  }

  /* THE ONE MARKUP CHANGE ALL THREE OPTIONS SHARE.
     Shipped: `<div class="card" style="width:340px">`. An inline width cannot be answered by a media
     query — a stylesheet rule loses to the style attribute without `!important`, and a round does
     not hand the promotion an `!important` — so the width moves to a class, `ltv-guidecard`, which
     is 340 px above 640 and takes the column below it. Measured at 375: the shipped inline card is
     340 px inside a 339 px content column (375 − the 18 px `.app-main2` padding either side), so
     the Guide card is a 1 px overflow of its own, before any option is considered. */
  function guideCard() {
    var g = D.guide;

    /* schedulePickerField(key, HOURS/n=1/minute=0, SchedOptions(canOff = false, label = …)):
       two lines (Repeat every N <unit>, at minute M <zone>) and the foot (the server's sentence and
       its next five runs). `canOff = false`, so the unit menu has no *Off*. */
    var unit =
      '<select class="select sch-unit">' +
        '<option>hour</option><option>day</option><option>week</option>' +
        '<option>month</option><option>year</option><option>Custom (cron)</option>' +
      '</select>';
    var lines =
      '<div class="sch-line"><span class="sch-lead">Repeat every</span>' +
        '<input class="input sch-n" type="number" min="1" max="100" value="' + esc(g.n) + '">' + unit + '</div>' +
      '<div class="sch-line"><span class="sch-lead">at minute</span>' +
        '<input class="input mono sch-min" type="number" min="0" max="59" value="' + esc(g.minute) + '">' +
        '<span class="sch-zone">' + esc(g.zone) + '</span></div>';
    var runs = '<ol class="sch-runs">' + g.runs.map(function (r) {
      return '<li><span class="d">' + esc(r[0]) + '</span><span class="t mono">' + esc(r[1]) + '</span></li>';
    }).join('') + '</ol>';
    var foot =
      '<div class="sch-says">' + esc(g.says) + '</div>' +
      '<div class="sch-next"><div class="sch-next-h">Next five runs</div>' + runs + '</div>';
    var field =
      '<div class="field sch-field"><label>' + esc(g.label) + '</label>' +
        '<div class="sch"><div class="sch-lines">' + lines + '</div>' +
        '<div class="sch-foot">' + foot + '</div></div></div>';

    return '<div class="card ltv-guidecard">' +
      '<h3 style="margin:0 0 4px;font-size:1.05rem">' + esc(T.guideH) + '</h3>' +
      '<div style="margin-top:12px">' + field + '</div>' +
      '<span class="hint">' + esc(g.hint) + '</span>' +
      '</div>';
  }

  /* lineupBannerHtml() with newCount = 1 and unavailableCount = 1, so both buttons are drawn and
     both singular branches fire ("1 new channel appeared and 1 is no longer in Jellyfin"). */
  function banner() {
    var b = D.banner;
    return '<div class="note" id="ltv-banner" style="margin-top:16px;display:flex;gap:12px;align-items:center;' +
      'background:var(--warn-soft);border-color:rgba(245,181,66,.4)">' +
      '<span class="badge warn" style="flex:none">' + esc(T.bannerBadge) + '</span>' +
      '<div class="tiny" style="flex:1;line-height:1.5"><b>' + b.newCount + '</b> new channel' +
      (b.newCount === 1 ? '' : 's') + ' appeared and <b>' + b.goneCount + '</b> ' +
      (b.goneCount === 1 ? 'is' : 'are') + ' no longer in Jellyfin since the last sync. New channels stay ' +
      '<b>hidden</b> until you show them, so your Ravilo layout never changes on its own.</div>' +
      '<button class="btn sm">' + esc(T.bannerShowNew) + '</button>' +
      '<button class="btn sm ghost">' + esc(T.bannerRemoveMissing) + '</button>' +
      '</div>';
  }

  /* ──────────────────────────────────────────────────────────────────────────────────────────────
     3 · THE LINEUP CARD
     ────────────────────────────────────────────────────────────────────────────────────────────── */

  /* THE HEADER ROW, IN ONE OF TWO MARKUPS. `window.LTV_TH` says which, and nothing else in this kit
     reads it:

       'shipped'   exactly what `renderLiveTvFull` emits on `main` at 435f89141 — seven inline
                   `<th>` widths (Order 44, In Ravilo 64, # 60, Channel none, Type 130,
                   Category 130, Guide 90, Status 160) and `In&nbsp;Ravilo`, which is a heading
                   with NO wrap point in it.
       'nowidth'   this round's proposed markup: no inline width on any `<th>`, and the non-breaking
                   space in *In Ravilo* back to an ordinary one. Both are the whole Kotlin cost of
                   the round, and both are in the report.

     The inline widths were 86 px on Type in the previous round's kit; the build landed 130 (DEB-8273).
     This copy carries the SHIPPED number, because a budget drawn against a stale one is arithmetic
     about a page that does not exist. */
  function head() {
    var proposed = window.LTV_TH === 'nowidth';
    var w = proposed
      ? ['', '', '', '', '', '', '', '']
      : ['width:44px', 'width:64px', 'width:60px', '', 'width:130px', 'width:130px', 'width:90px', 'width:160px'];
    return '<thead><tr>' + T.headings.map(function (h, i) {
      /* `lineup-data.js` carries *In Ravilo* with a literal U+00A0 between the words, because that
         is what LiveTv.kt emits (`In&nbsp;Ravilo`). The proposed markup turns it back into an
         ordinary space — which is the entire second half of this round's Kotlin change, and is the
         only reason that heading can wrap. */
      var text = proposed ? h.replace(/ /g, ' ') : h;
      return '<th' + (w[i] ? ' style="' + w[i] + '"' : '') + '>' + text + '</th>';
    }).join('') + '</tr></thead>';
  }

  /* renderLineupBody()'s one `<tr>`, exactly. `option` only ever ADDS to it — see the header. */
  function row(c, option, open) {
    var hidden = c.state === 'hidden' || c.state === 'new';
    var gone = c.state === 'gone';
    var rowCls = gone ? 'removed' : (hidden ? (c.state === 'new' ? 'off new' : 'off') : '');

    var toggle = gone
      ? '<span class="tiny muted">—</span>'
      : '<span class="toggle' + (c.state === 'shown' ? ' on' : '') + '"></span>';

    var logo = '<span class="tvlogo">' + esc(c.initials) + '</span>';

    var nameInput = '<input class="cname nameinput" value="' + esc(c.name) + '" placeholder="' + esc(T.namePh) + '">';
    /* OPTION B — the read-only name the closed line shows. Drawn for every channel; the CSS shows
       the span and hides the input below 640, and swaps them back inside an open row. Above 640 the
       span is `display: none` and the shipped input is what the page has always had. */
    var nameRo = option === 'b' ? '<span class="ltv-ro">' + esc(c.name) + '</span>' : '';
    var nameBody = nameRo + nameInput;
    /* The mark's own 7 px of air is the gap to the name, so mark and field sit in one gap-less pair. */
    var nameField = c.kind === 'radio'
      ? '<span class="row center" style="flex:1;min-width:0;gap:0">' + radioMark() + nameBody + '</span>'
      : nameBody;

    var typeSelect = '<select class="catinput">' +
      '<option' + (c.kind !== 'radio' ? ' selected' : '') + '>' + esc(T.tv) + '</option>' +
      '<option' + (c.kind === 'radio' ? ' selected' : '') + '>' + esc(T.radio) + '</option></select>';

    var guideBadge = c.guide
      ? '<span class="badge ok" style="font-size:.62rem">' + esc(T.epg) + '</span>'
      : '<span class="badge warn" style="font-size:.62rem">' + esc(T.noGuide) + '</span>';

    var status = c.state === 'new'
      ? '<span class="badge info">' + esc(T.newBadge) + '</span>'
      : (gone ? '<span class="badge bad">' + esc(T.goneBadge) + '</span>'
              : '<span class="tiny muted">' + esc(c.state === 'shown' ? T.shown : T.hidden) + '</span>');
    /* The unavailable row's Status cell holds the *Remove from layout* button and NOT a badge today
       (`actions = if (c.unavailable) <button> else statusCellHtml(c)`), so the only cue on the
       shipped page is the row's red tint. The badge is added here, phone-only via `ltv-gone-say`
       (`display: none` above 640), because a phone has no Status heading to read the tint under.
       This and the Guide card's class are the only two markup changes ALL THREE options need. */
    var actions = gone
      ? '<span class="badge bad ltv-gone-say">' + esc(T.goneBadge) + '</span>' +
        '<button class="btn sm" style="background:var(--bad);color:#fff;border-color:var(--bad)">' + esc(T.remove) + '</button>'
      : status;

    var tr = '<tr class="' + rowCls + (open ? ' ltv-isopen' : '') + '">' +
      '<td><span class="ord"><button>▲</button><button>▼</button></span></td>' +
      '<td>' + toggle + '</td>' +
      '<td class="cnum">' + c.num + '</td>' +
      '<td><div class="row center" style="gap:11px">' + logo + nameField + '</div></td>' +
      '<td>' + typeSelect + '</td>' +
      '<td><input class="catinput" value="' + esc(c.cat) + '" placeholder="' + esc(T.catPh) + '"></td>' +
      '<td>' + guideBadge + '</td>' +
      '<td>' + actions + '</td>' +
      '</tr>';

    /* OPTION B — the editor, for the ONE open channel. The frontend emits this row for that channel
       and for no other; `gone` rows get *Remove from layout* inside it as well as the badge. */
    if (option === 'b' && open) {
      tr += '<tr class="ltv-ed"><td colspan="8">' +
        '<div class="ltv-edgrid">' +
          '<label class="ltv-edf"><span>Name</span>' +
            '<input class="cname nameinput" value="' + esc(c.name) + '" placeholder="' + esc(T.namePh) + '"></label>' +
          '<label class="ltv-edf"><span>Type</span>' + typeSelect + '</label>' +
          '<label class="ltv-edf"><span>Category</span>' +
            '<input class="catinput" value="' + esc(c.cat) + '" placeholder="' + esc(T.catPh) + '"></label>' +
          '<div class="ltv-edrow">' +
            '<span class="ord"><button>▲</button><button>▼</button></span>' +
            (gone ? '<button class="btn sm" style="background:var(--bad);color:#fff;border-color:var(--bad)">' +
              esc(T.remove) + '</button>' : '') +
            '<span class="spacer"></span>' +
            /* Not `ghost`: closing the editor is the one thing this row must offer, and a
               transparent button on a phone reads as a word somebody forgot to style. */
            '<button class="btn sm">' + esc(T.openClose) + '</button>' +
          '</div>' +
        '</div></td></tr>';
    }
    return tr;
  }

  /* The lineup card. `option` is 'a' | 'b' | 'c'; `openNum` is B's one open channel (or 0);
     `firstN` truncates the body for the page-top frames. */
  function lineupCard(option, openNum, firstN) {
    var list = firstN ? D.channels.slice(0, firstN) : D.channels;
    var body = list.map(function (c) { return row(c, option, option === 'b' && c.num === openNum); }).join('');

    var chips = '<span class="muted tiny">' + esc(T.filterLead) + '</span>' + T.filters.map(function (f) {
      return '<span class="chip fchip' + (f.f === 'all' ? ' on' : '') + '">' +
        (f.mark ? radioMark() : '') + esc(f.label) + '</span>';
    }).join('');

    /* THE HINT. A and C leave the shipped string exactly as it is: neither changes how ordering
       works — it is ▲▼ on a phone as it is on a desktop — so there is nothing new to say and no new
       string. B DOES change it (tap a line to edit), and a string that differs by width has to be
       in the DOM twice with the CSS choosing: that is two new classes and one new string, and it is
       part of B's cost, not a shared cost. */
    var hint = option === 'b'
      ? '<div class="tiny muted ltv-hint-desk" style="margin:4px 0 12px">' + esc(T.hint) + '</div>' +
        '<div class="tiny muted ltv-hint-phone" style="margin:4px 0 12px">' + esc(T.phoneHintB) + '</div>'
      : '<div class="tiny muted" style="margin:4px 0 12px">' + esc(T.hint) + '</div>';

    var table = '<table class="lineup">' + head() + '<tbody>' + body + '</tbody></table>';
    /* OPTION C — two wrappers plus the hint that says which way to swipe. `.ltv-scroll` is the
       POSITIONED one and carries the edge fade as its own `::after`; `.ltv-scroll-in` is the one
       that actually scrolls. They cannot be the same element: an absolutely positioned child of an
       `overflow-x: auto` box scrolls with the box's content, so a fade drawn inside the scroller
       slides off the right edge on the first swipe. */
    if (option === 'c') {
      table = '<div class="ltv-swipe tiny muted">' + esc(T.swipe) + '</div>' +
        '<div class="ltv-scroll"><div class="ltv-scroll-in">' + table + '</div></div>';
    }

    return '<div class="card" style="margin-top:16px">' +
      '<div class="row center"><h3 style="margin:0;font-size:1.05rem">' + esc(T.lineupH) + '</h3>' +
      '<span class="spacer"></span>' +
      '<span class="ltv-searchwrap"><input type="search" placeholder="' + esc(T.searchPh) + '"></span></div>' +
      '<div class="ltv-filterrow">' + chips + '</div>' +
      hint + table +
      (firstN ? '' : '<div class="tiny muted" style="margin-top:12px">' + esc(T.more) + '</div>') +
      '</div>';
  }

  /* ──────────────────────────────────────────────────────────────────────────────────────────────
     4 · THE FRAMES
     ────────────────────────────────────────────────────────────────────────────────────────────── */

  /* `kind`:
       'top'     the page from the bar down to the lineup card's first rows (shared by all options)
       'lineup'  the lineup card alone, all nine rows, in the given option
       'desktop' the whole shipped page at 1280, all nine rows                                  */
  function page(kind, option, openNum) {
    if (kind === 'top') {
      return topBar() + '<div class="app-main2">' + pageBar() + pageSub() +
        '<div class="row" style="align-items:stretch;gap:16px;margin-top:6px">' + sourceCard() + guideCard() + '</div>' +
        banner() + lineupCard(option, 0, 3) + '</div>';
    }
    if (kind === 'desktop') {
      return topBar() + '<div class="app-main2">' + pageBar() + pageSub() +
        '<div class="row" style="align-items:stretch;gap:16px;margin-top:6px">' + sourceCard() + guideCard() + '</div>' +
        banner() + lineupCard(option, 0, 0) + '</div>';
    }
    return topBar() + '<div class="app-main2">' + lineupCard(option, openNum, 0) + '</div>';
  }

  /* A frame is a slice of the admin at the width in its id, in the theme in its id. `data-theme` is
     on the FRAME, not on <html>, so each picture is a real theme boundary and both themes of one
     option can be rendered in a single run. */
  function frame(id, theme, width, kind, option, openNum) {
    var el = document.createElement('div');
    el.className = 'rnd-frame ltvo-' + option + (theme === 'light' ? ' rnd-light' : '');
    el.id = id;
    el.setAttribute('data-theme', theme);
    el.style.width = width + 'px';
    el.innerHTML = page(kind, option, openNum);
    return el;
  }

  window.LTVKit = { frame: frame };
})();
