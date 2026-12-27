/* ================================================================================================
   tl-admin.js — the admin frames. The collection editor is the shipped page's own markup
   (src/wasmJsMain/.../ui/RaviloConfig.kt, openChannelEditorPage) with stand-in values, plus FR-5's
   Layout card above Page hero. With Timeline, Page hero and Content rows are not drawn and the
   Timeline card stands in their place. The Recorded field is the shipped Metadata card's first row
   (MediaDetail.kt overviewMainHtml) with Year renamed and widened (FR-2).

   Theme comes from ?theme=light|dark on <html data-theme>; the frame ids carry it.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var PRESETS = ['linear-gradient(135deg,#3b2a78,#15102e)', 'linear-gradient(135deg,#e50914,#831010)', 'linear-gradient(135deg,#003399,#001a66)',
    'linear-gradient(135deg,#1c1c1e,#000000)', 'linear-gradient(135deg,#e3122b,#7d0a1a)', 'linear-gradient(135deg,#1455d8,#0a2766)',
    'linear-gradient(135deg,#0a93a6,#063d47)', 'linear-gradient(135deg,#f5a623,#8a620d)', 'linear-gradient(135deg,#1a7a3e,#0d3d1e)', 'linear-gradient(135deg,#1a1a2e,#0a0a14)'];
  var FILL = PRESETS[6];

  function undatedCount() { return S.VIDEOS.filter(function (v) { return v.prec === 'none'; }).length; }

  /* radio names are minted per frame: two frames in one document would otherwise share a group, and
     the browser would uncheck the first frame's choice (seen in the first render) */
  var fid = 0;
  function radio(name, label, on) { return '<label><input type="radio" name="' + name + fid + '"' + (on ? ' checked' : '') + '> ' + esc(label) + '</label>'; }

  function leftColumn() {
    var sw = PRESETS.map(function (g) {
      var ring = g === FILL ? 'outline:2px solid var(--hi);outline-offset:2px;' : '';
      return '<button style="width:26px;height:26px;border-radius:6px;border:none;cursor:pointer;background:' + g + ';box-shadow:inset 0 0 0 1px rgba(255,255,255,.14);' + ring + '"></button>';
    }).join('');
    return '<div>' +
      '<div class="card" style="padding:18px 20px;margin-bottom:14px"><b>Collection button</b>' +
        '<div style="margin-top:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap">' + radio('st', 'Logo', false) + radio('st', 'Text', true) + '</div>' +
        '<div style="margin-top:10px"><label class="tiny muted">Name</label><input class="input" value="' + esc(S.COLLECTION) + '" style="width:100%;margin-top:4px"></div>' +
        '<div style="margin-top:14px"><label class="tiny muted">Brand fill</label>' +
          '<div style="background:' + FILL + ';width:100%;aspect-ratio:2.383;border-radius:5%;margin:6px 0 10px;display:flex;align-items:center;justify-content:center;color:#fff;font-family:\'Space Grotesk\',sans-serif;font-weight:700;font-size:.82rem;overflow:hidden;max-height:80px">' + esc(S.COLLECTION) + '</div>' +
          '<div style="display:flex;gap:5px;flex-wrap:wrap;margin-bottom:10px">' + sw + '</div>' +
          '<div style="display:flex;gap:8px;align-items:center"><span style="width:36px;height:36px;border:1px solid var(--line);border-radius:8px;flex:none;background:#0a93a6"></span>' +
          '<input class="input" style="flex:1;font-size:.8rem" value="' + esc(FILL) + '"><button class="btn sm" style="flex:none">Fill builder ▾</button></div></div>' +
        '<div class="tiny" style="margin-top:14px">▸ Padding</div>' +
      '</div>' +
      '<div class="card" style="padding:18px 20px"><div style="display:flex;align-items:center;gap:10px;margin-bottom:10px"><b>Content filter</b><button class="btn sm ghost" style="margin-left:auto">⚙ Edit filter</button></div>' +
        '<div style="font-size:.8rem;color:var(--ink-soft)">Type is Home video</div></div>' +
    '</div>';
  }

  /* FR-5 — the new card, above Page hero */
  function layoutCard(tl) {
    return '<div class="card" style="padding:18px 20px;margin-bottom:14px"><b>Layout</b>' +
      '<div style="margin-top:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap">' + radio('lay', 'Rows', !tl) + radio('lay', 'Timeline', tl) + '</div>' +
      '<p class="tiny muted" style="margin:8px 0 0">' + (tl ? 'Every video in this collection, in bands by the year it was recorded. Viewers can change the order and the bands on the page.'
        : 'A page hero and content rows, as on Home.') + '</p></div>';
  }
  function heroCard() {
    return '<div class="card" style="padding:18px 20px"><div style="display:flex;align-items:center;gap:10px;margin-bottom:12px"><b>Page hero</b>' +
      '<label style="display:flex;align-items:center;gap:5px;font-size:.82rem;margin-left:auto"><input type="checkbox"> Enabled</label></div>' +
      '<div style="opacity:.45;pointer-events:none;"><p class="tiny muted" style="margin:0 0 10px">Height and auto-advance follow the global Home hero settings.</p>' +
      '<div style="font-size:.82rem;color:var(--ink-soft);margin-bottom:8px">Hero items: <b>0</b></div><button class="btn sm ghost">✎ Edit hero items</button></div></div>';
  }
  function rowsCard() {
    return '<div class="card" style="padding:18px 20px;margin-top:14px"><div style="display:flex;align-items:center;gap:12px;margin-bottom:10px"><b>Content rows</b>' +
      '<label style="display:flex;align-items:center;gap:5px;font-size:.82rem"><input type="radio" name="rm' + fid + '" checked> Same as Home</label>' +
      '<label style="display:flex;align-items:center;gap:5px;font-size:.82rem"><input type="radio" name="rm' + fid + '"> Custom</label></div>' +
      '<p class="tiny muted" style="margin:0;">Shows the global Home rows scoped to this collection — the default behaviour.</p></div>';
  }
  /* FR-5 — the Timeline defaults, in Page hero's place; only existing classes and the page's own inline idiom */
  function timelineCard() {
    var L = 'en', n = undatedCount();
    function grp(label, name, opts, cur) {
      return '<div style="margin-top:12px"><label class="tiny muted">' + esc(label) + '</label>' +
        '<div style="margin-top:6px;display:flex;gap:6px 14px;align-items:center;flex-wrap:wrap">' +
        opts.map(function (o) { return radio(name, S.T(L, o), o === cur); }).join('') + '</div></div>';
    }
    return '<div class="card" style="padding:18px 20px"><b>Timeline</b>' +
      '<p class="tiny muted" style="margin:6px 0 0">What a viewer sees first. Each viewer can change Order and Group on the page; their choice stays on their device.</p>' +
      grp('Order', 'ord', S.ORDERS, 'newest') +
      grp('Group', 'grp', S.GROUPS, 'five') +
      '<div style="margin-top:14px;display:flex;align-items:center;gap:10px"><span style="font-size:.88rem">Continue watching at the top</span>' +
        '<span class="toggle on" role="switch" aria-checked="true" aria-label="Continue watching at the top" style="margin-left:auto"></span></div>' +
      '<div style="margin-top:14px;padding-top:12px;border-top:1px dashed var(--line-2);font-size:.82rem;color:var(--ink-soft)">' +
        '<b style="color:var(--ink)">' + n + ' title' + (n === 1 ? '' : 's') + '</b> in this collection ' + (n === 1 ? 'has' : 'have') + ' no recorded date. They show under Undated. ' +
        '<a href="#">Show them in the Library →</a></div>' +
    '</div>';
  }

  function editor(tl) {
    fid++;
    return '<div class="pagebar" style="margin-bottom:18px"><button class="btn sm ghost">‹ Back to layout</button>' +
      '<h2 style="margin:0;flex:1;text-align:center">' + esc(S.COLLECTION) + '</h2><button class="btn sm ghost">Cancel</button><button class="btn primary">Save changes</button></div>' +
      '<div style="display:grid;grid-template-columns:1fr 1fr;gap:18px">' + leftColumn() +
      '<div>' + layoutCard(tl) + (tl ? timelineCard() : heroCard()) + '</div></div>' + (tl ? '' : rowsCard());
  }

  /* FR-2 — the Recorded field, five ways, each in the Metadata card's first row */
  var REC = [
    { cap: 'Set by you', title: 'Old reel 1', val: '2019-07-14', src: 'set by you' },
    { cap: 'From the file', title: 'Beach day', val: '2026-07-14', src: 'from the file' },
    { cap: 'From Jellyfin', title: 'Holiday drive', val: '2012', src: 'from Jellyfin' },
    { cap: 'Not known', title: 'Old reel 1', val: '', src: 'not known' },
    { cap: 'Refused input', title: 'Old reel 1', val: '14/07/2019', src: 'not known', bad: true }
  ];
  function recorded() {
    var h = '';
    REC.forEach(function (r) {
      h += '<div class="sh-cap">' + esc(r.cap) + '</div><div class="card"><div class="row center" style="margin-bottom:10px;"><h4 style="margin:0;">Metadata</h4><span class="spacer"></span><span class="tiny muted">saved automatically</span></div>' +
        '<div class="row"><div class="field fill"><label>Title <button class="diff-trigger">≠</button></label><input class="input" value="' + esc(r.title) + '" style="width:100%;"></div>' +
        '<div class="field" style="width:240px;"><label for="rec' + REC.indexOf(r) + '">Recorded <button class="diff-trigger">≠</button><span class="rec-src">' + esc(r.src) + '</span></label>' +
        '<input id="rec' + REC.indexOf(r) + '" class="input' + (r.bad ? ' rec-bad' : '') + '" value="' + esc(r.val) + '" placeholder="YYYY-MM-DD" inputmode="numeric"' + (r.bad ? ' aria-invalid="true" aria-describedby="rece"' : '') + ' style="width:100%;">' +
        (r.bad ? '<div class="rec-err" id="rece" role="alert">Use YYYY, YYYY-MM or YYYY-MM-DD.</div>' : '') + '</div></div></div>';
    });
    return h;
  }

  K.frames = function (theme) {
    return '<div class="frame adf" id="admin-01-editor-rows-' + theme + '">' + editor(false) + '</div>' +
      '<div class="frame adf" id="admin-02-editor-timeline-' + theme + '">' + editor(true) + '</div>' +
      '<div class="frame adf narrow" id="admin-03-recorded-field-' + theme + '">' + recorded() + '</div>';
  };
  window.TLAD = K;
})();
