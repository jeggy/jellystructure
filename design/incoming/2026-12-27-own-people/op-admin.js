/* ================================================================================================
   op-admin.js — the admin frames. Built from op-data.js; the markup is the shipped admin's own:
     the title page's tab bar (MediaDetail.kt: .tabs2 > span[data-tab]) and Cast & crew card
       (renderMovieCastTabHtml, renderPersonCardHtml: .cast-grid > .person > .prm .ph .pbody .pname .prole)
     the Add person modal (.diff-modal-overlay > .diff-modal, its results as .menu-item rows)
     the Metadata page (Metadata.kt: .pagebar, .tabs2#metadata-tabs, the Tags tab's hint and header row)
   What is new is in op-admin.css (.op-* proposed for wf.css): the face in a result row, the section
   labels of the modal, the square crop, and the own-people rows.

   An own person without a photo is drawn as the admin draws any person without one: up to two
   initials on a palette colour picked from the name (renderPersonCardHtml's `pal`).
   Theme comes from ?theme=light|dark on <html data-theme>; the frame ids carry it.
   ================================================================================================ */
(function () {
  'use strict';
  var S = window.TL, K = {};
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  var PAL = ['#7b6ef0', '#2dd49a', '#f5b542', '#3fb6f5', '#e36588', '#5b8def', '#19d6c6', '#b15cd0'];
  function palette(name) { var s = 0; for (var i = 0; i < name.length; i++) s += name.charCodeAt(i); return PAL[s % PAL.length]; }
  function initials(name) { return name.split(' ').filter(Boolean).slice(0, 2).map(function (w) { return w[0].toUpperCase(); }).join(''); }
  var SIL = '<svg viewBox="0 0 100 100" preserveAspectRatio="xMidYMid slice" aria-hidden="true" style="position:absolute;inset:0;width:100%;height:100%"><g class="sil"><circle cx="50" cy="40" r="19"/><path d="M14 100c2-22 18-34 36-34s34 12 36 34z"/></g></svg>';
  /* a round face for rows (32 / 44 px) */
  function face(p, size) {
    var st = 'width:' + size + 'px;height:' + size + 'px;';
    if (p.photo) return '<span class="op-face ph-' + p.photo + '" style="' + st + '" role="img" aria-label="' + esc(p.name) + '">' + SIL + '</span>';
    return '<span class="op-face" style="' + st + 'background:' + palette(p.name) + ';font-size:' + Math.round(size * .36) + 'px" role="img" aria-label="' + esc(p.name) + '">' + esc(initials(p.name)) + '</span>';
  }
  function homeVideos(n) { return n + ' home video' + (n === 1 ? '' : 's'); }
  function videos(n) { return n + ' video' + (n === 1 ? '' : 's'); }

  /* the person card as renderPersonCardHtml draws it; an own person has no character, so the role line
     says what they are instead of offering "＋ role" (REPORT, question 5) */
  function card(p) {
    var ph = p.photo ? '<div class="ph ph-' + p.photo + '">' + SIL + '</div>'
      : '<div class="ph" style="background:' + palette(p.name) + ';color:#fff;">' + esc(initials(p.name)) + '</div>';
    return '<div class="person"><button class="prm" aria-label="Remove ' + esc(p.name) + '">✕</button>' + ph +
      '<div class="pbody"><div class="pname">' + esc(p.name) + '</div><div class="prole"><span class="muted">Own person</span></div></div></div>';
  }

  function pageHead(v) {
    var tabs = [['overview', 'Overview'], ['tracks', 'Tracks &amp; subtitles'], ['seeding', 'Seeding'], ['artwork', 'Artwork'], ['cast', 'Cast &amp; crew'], ['nfo', 'NFO (raw)'], ['history', 'History']];
    return '<div class="pagebar"><button class="btn sm ghost">‹ Library</button><h1 style="font-size:1.6rem">' + esc(v.t) + '</h1><span class="badge flat">Home video</span><span class="spacer"></span></div>' +
      '<div class="tabs2" id="detail-tabs">' + tabs.map(function (t) { return '<span' + (t[0] === 'cast' ? ' class="on"' : '') + ' data-tab="' + t[0] + '">' + t[1] + '</span>'; }).join('') + '</div>';
  }
  function castCard(v) {
    var ppl = v.ppl.map(S.person);
    return '<div class="card" style="margin-bottom:16px;"><div class="row center" style="margin-bottom:14px;"><h4 style="margin:0;">Cast &amp; crew</h4><span class="spacer"></span></div>' +
      '<h5 style="margin:0 0 10px;color:var(--fg-2);font-size:.8rem;letter-spacing:.06em;text-transform:uppercase;">Cast</h5>' +
      '<div class="cast-grid" id="cast-grid">' + ppl.map(card).join('') + '</div>' +
      '<div style="margin-top:14px;display:flex;gap:8px;align-items:center;"><button class="btn sm ghost" id="add-cast-btn">＋ Add person</button></div>' +
      '<hr class="dash" style="margin:18px 0;"><h5 style="margin:0 0 10px;color:var(--fg-2);font-size:.8rem;letter-spacing:.06em;text-transform:uppercase;">Crew</h5>' +
      '<div id="crew-list"><span class="muted tiny">No crew.</span></div><div style="margin-top:14px;"><button class="btn sm ghost">＋ Add crew member</button></div></div>';
  }

  /* FR-11: ＋ Add person — own people (searched by name, with photos), then New person, then TMDB as today.
     The query matches anywhere in the name; people already on this video are not offered. */
  var TMDB_STANDINS = [['Ana Moreno', 'Acting'], ['Annika Holm', 'Acting'], ['Dan Ellery', 'Writing']];   /* invented */
  function addModal(v, q) {
    var own = S.PEOPLE.filter(function (p) { return v.ppl.indexOf(p.id) < 0 && p.name.toLowerCase().indexOf(q) >= 0; });
    var h = '<div class="diff-modal op-modal" style="max-width:480px;"><div class="row center" style="margin-bottom:14px;"><h4 style="margin:0;">Add person</h4><span class="spacer"></span><button class="btn sm ghost btn-ico" aria-label="Close">✕</button></div>' +
      '<input class="input" type="text" value="' + esc(q) + '" placeholder="Search your people and TMDB…" style="width:100%;margin-bottom:10px;">' +
      '<div style="max-height:none;">';
    h += '<div class="op-sec">Your people</div>';
    own.forEach(function (p, i) {
      h += '<div class="menu-item op-pres' + (i === 0 ? ' op-hover' : '') + '">' + face(p, 32) + '<span class="op-pn">' + esc(p.name) + '<span class="mi-sub">' + homeVideos(p.count) + '</span></span></div>';
    });
    h += '<div class="menu-item op-pres op-new"><span class="op-face op-plus" style="width:32px;height:32px">＋</span><span class="op-pn">New person<span class="mi-sub">A name and, if you like, a photo. Only you and this server ever see them.</span></span></div>';
    h += '<div class="op-sec">TMDB</div>';
    TMDB_STANDINS.forEach(function (r) { h += '<div class="menu-item person-result" style="padding:8px 10px;border-radius:7px;">' + esc(r[0]) + ' · ' + esc(r[1]) + '</div>'; });
    return h + '</div></div>';
  }

  /* FR-11: New person — a name, and a photo cropped square in the browser before it is sent. Nothing
     is listed as saved until the server answers (constitution: server-pushed state only). */
  function newModal(name) {
    var h = '<div class="diff-modal op-modal" style="max-width:520px;"><div class="row center" style="margin-bottom:14px;"><button class="btn sm ghost">‹ Back</button><h4 style="margin:0 0 0 6px;">New person</h4><span class="spacer"></span><button class="btn sm ghost btn-ico" aria-label="Close">✕</button></div>';
    h += '<div class="field"><label for="opnm">Name</label><input id="opnm" class="input" value="' + esc(name) + '" style="width:100%;"></div>';
    h += '<div class="field" style="margin-top:14px;"><label>Photo <span class="op-opt">optional</span></label>' +
      '<div class="op-cropwrap"><div class="op-src"><div class="op-scene"></div><div class="as-crop op-sq" style="left:105px;top:26px;width:150px;height:150px;bottom:auto">' +
      '<span class="third" style="left:33.3%;top:0;bottom:0;width:1px"></span><span class="third" style="left:66.6%;top:0;bottom:0;width:1px"></span><span class="third" style="top:33.3%;left:0;right:0;height:1px"></span><span class="third" style="top:66.6%;left:0;right:0;height:1px"></span>' +
      '<span class="as-hdl tl"></span><span class="as-hdl tr"></span><span class="as-hdl bl"></span><span class="as-hdl br"></span></div></div>' +
      /* the preview is the same picture, scaled by 96 / 150 and moved so the square fills the circle */
      '<div class="op-prev"><div class="op-prev-c"><div class="op-scene" style="transform-origin:0 0;transform:scale(.64) translate(-105px,-26px)"></div></div><span class="tiny muted">How it shows</span></div></div>' +
      '<div class="row center" style="margin-top:8px;gap:10px;"><span class="tiny muted">garden-portrait.png · 2.4 MB · drag the square to move it, a corner to resize</span><span class="spacer"></span><button class="btn sm ghost">Choose another</button></div>' +
      '<div class="tiny muted" style="margin-top:4px;">JPEG, PNG or WebP, up to 5 MB. Saved as a 512 px square.</div></div>';
    h += '<div class="row center" style="margin-top:18px;gap:8px;"><span class="spacer"></span><button class="btn ghost">Cancel</button><button class="btn primary">Add and credit</button></div>';
    return h + '</div>';
  }

  /* FR-11: the own-people page — a People tab on the Metadata page, beside Tags */
  function metadataPage(withConfirm) {
    var tabs = ['Studios', 'Networks', 'Genres', 'Music genres', 'Versions', 'Tags', 'People', 'Age ratings', 'Trackers'];
    var h = '<div class="pagebar"><h1>Metadata</h1><span class="spacer"></span><input class="input" placeholder="Filter…" style="width:220px"><select class="select"><option>Most used</option></select></div>';
    h += '<div class="tabs2" id="metadata-tabs">' + tabs.map(function (t) { return '<span' + (t === 'People' ? ' class="on"' : '') + '>' + t + '</span>'; }).join('') + '</div>';
    h += '<p class="hint" style="margin:0 0 16px">Own people are family and friends who are not on TMDB. Credit them on a home video from its Cast &amp; crew tab. Their names and photos stay on this server: they are never sent to Jellyfin, TMDB or an AI, and a viewer sees a person only on a video that viewer can see.</p>';
    h += '<div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:12px"><h3 style="font-size:.95rem;margin:0">Own people</h3><button class="btn sm">+ New person</button></div>';
    h += '<div class="op-plist">';
    S.PEOPLE.forEach(function (p) {
      h += '<div class="card op-prow">' + face(p, 44) + '<span class="op-pcol"><span class="op-pname">' + esc(p.name) + '</span><span class="tiny muted">' + (p.photo ? 'Photo' : 'No photo') + '</span></span>' +
        '<a href="#" class="badge info" style="text-decoration:none">' + homeVideos(p.count) + '</a><span class="spacer"></span>' +
        '<button class="btn sm ghost">Rename</button>' + (p.photo ? '<button class="btn sm ghost">Change photo</button><button class="btn sm ghost">Remove photo</button>' : '<button class="btn sm ghost">Add photo</button>') +
        '<button class="btn sm ghost usr-danger">Delete</button></div>';
    });
    h += '</div>';
    if (withConfirm) {
      var p = S.byName('Clara'), vids = S.VIDEOS.filter(function (v) { return v.ppl.indexOf(p.id) >= 0; }).map(function (v) { return v.t; });
      h += '<div class="op-overlay"><div class="diff-modal op-modal" style="max-width:440px;" role="alertdialog" aria-labelledby="opdc">' +
        '<div class="row center" style="gap:12px;margin-bottom:12px">' + face(p, 44) + '<h4 id="opdc" style="margin:0;">Remove ' + esc(p.name) + ' from ' + videos(vids.length) + '?</h4></div>' +
        '<p style="margin:0 0 8px;color:var(--ink-soft);font-size:.88rem;line-height:1.55">' + esc(p.name) + ' is credited on ' + esc(vids.slice(0, -1).join(', ')) + ' and ' + esc(vids[vids.length - 1]) + '. Deleting removes ' + esc(p.name) + ' from all of them. The videos stay.</p>' +
        '<div class="row center" style="margin-top:18px;gap:8px;"><span class="spacer"></span><button class="btn ghost">Cancel</button><button class="btn bad">Delete ' + esc(p.name) + '</button></div></div></div>';
    }
    return h;
  }

  K.frames = function (theme) {
    var v = S.byTitle('Bike lesson');
    return '<div class="frame adf" id="admin-01-cast-tab-' + theme + '">' + pageHead(v) + castCard(v) + '</div>' +
      '<div class="frame adf" id="admin-02-add-person-' + theme + '">' + pageHead(v) + castCard(v) + '<div class="op-overlay">' + addModal(v, 'an') + '</div></div>' +
      '<div class="frame adf" id="admin-03-new-person-crop-' + theme + '">' + pageHead(v) + castCard(v) + '<div class="op-overlay">' + newModal('Dora') + '</div></div>' +
      '<div class="frame adf" id="admin-04-own-people-page-' + theme + '">' + metadataPage(false) + '</div>' +
      '<div class="frame adf" id="admin-05-delete-confirm-' + theme + '">' + metadataPage(true) + '</div>';
  };
  window.OPAD = K;
})();
