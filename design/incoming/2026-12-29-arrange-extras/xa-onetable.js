/* ================================================================================================
   xa-onetable.js — the one-table pass (owner decision 334abeb8; FR-12's 2026-12-30 amendment).

   Loaded after xa-kit.js. Uses only what xa-kit.js exports (rows, count, shell, frame, dashPage), so
   every signal, default kind, default name and resulting path is the same computation the cards
   used. The data is xa-data.js, unchanged; the Kestrel Lane concert's own row is derived from its
   `role: 'title'` file and the title's `ownFolder`.

   What FR-12 already rules, drawn as ruled: no tick column; Becomes a <select class="input">; each
   title's Apply right-aligned on its header row with the disabled reason beside it; a refused row
   with no controls and a Won't move .badge bad in Goes to; the dashed `name` slot in the live path.
   What this pass settles: the folder-of-its-own sub-row (`tr.xa-own`) and the 412 px stack (every
   <td> carries its column label in data-label, which the phone rule prints).
   ================================================================================================ */
(function (global) {
  'use strict';
  var D = global.XAD, K = global.XAKit;
  function esc(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  function wb(s) { return esc(s).replace(/\//g, '/<wbr>'); }
  function base(f) { return f.replace(/^.*\//, ''); }
  function ext(f) { var m = f.match(/\.[a-z0-9]+$/i); return m ? m[0] : ''; }
  function kind(id) { return D.KINDS.filter(function (k) { return k.id === id; })[0]; }
  function gb(mb) { return mb >= 1000 ? (Math.round(mb / 100) / 10) + ' GB' : Math.round(mb) + ' MB'; }

  var COLS = ['File', 'Becomes', 'Kind', 'Name', 'Goes to'];
  function td(i, inner, cls) {
    return '<td data-label="' + COLS[i] + '"' + (cls ? ' class="' + cls + '"' : '') + '>' + (inner || '') + '</td>';
  }
  function becomesSel(r) {
    var lab = { extra: 'An extra', main: 'The main title', leave: 'Leave it' }[r.becomes];
    return '<select class="input xa-becomes" aria-label="' + esc(base(r.f.f)) + ' becomes"><option>' + lab + '</option></select>';
  }
  function goesTo(r) {
    if (r.refuse) return '<span class="xa-rf"><span class="badge bad">Won’t move</span> <span class="xa-rsn">Radarr has this as the film’s file</span></span>';
    if (r.becomes === 'leave') return '<span class="xa-left">Stays where it is. It isn’t proposed again unless the file changes.</span>';
    if (r.becomes === 'main' && r.to === r.path) return '<span class="xa-left">Stays where it is, as the title Jellyfin shows.</span>';
    var to = r.err === 'empty' ? wb(r.to).replace('null', '<span class="xa-gap">name</span>')
      : r.err === 'bad' ? wb(r.to.slice(0, r.to.length - r.name.length - ext(r.f.f).length)) + '<span class="xa-gap xa-gapbad">' + esc(r.name) + '</span>' + ext(r.f.f) : wb(r.to);
    return '<code class="xa-goes">' + to + '</code>';
  }
  function fileTd(path, min, size, sig, note) {
    return td(0, '<code class="xa-path">' + wb(path) + '</code><div class="xa-meta">' + min + ' min · ' + size + (note ? ' · ' + note : '') + '</div>' +
      (sig && sig.length ? '<div class="xa-sig">' + sig.map(function (s) { return '<span class="badge flat">' + esc(s.t) + '</span>'; }).join('') + '</div>' : ''), 'xa-fc');
  }
  function tableRow(r) {
    var live = !r.refuse && r.becomes === 'extra';
    var nameC = live ? '<input class="input' + (r.err ? ' rec-bad' : '') + '" aria-label="Name" aria-required="true" value="' + esc(r.name) + '"' +
      (r.err === 'empty' ? ' placeholder="Name it as viewers should see it"' : '') + '>' : '';
    return '<tr class="xa-fr' + (r.refuse ? ' xa-r-refused' : '') + (r.becomes === 'leave' ? ' xa-r-left' : '') + '">' +
      fileTd(r.f.f, r.min, r.size, r.sig) +
      td(1, r.refuse ? '' : becomesSel(r)) +
      td(2, live ? '<select class="input xa-kind" aria-label="Kind"><option>' + kind(r.kind).en + '</option></select>' : '') +
      td(3, nameC, live && r.err === 'empty' ? 'xa-nc xa-empty' : 'xa-nc') +
      td(4, goesTo(r), 'xa-gc') + '</tr>';
  }
  K.overviewOneTable = function (o) {
    o = o || {};
    var c = K.count();
    var body = D.TITLES.map(function (t) {
      var rs = K.rows(t, o.edits);
      var empty = rs.filter(function (r) { return r.err === 'empty' && !r.refuse; }).length;
      var bad = rs.filter(function (r) { return r.err === 'bad' && !r.refuse; }).length;
      var why = empty ? (empty === 1 ? 'Name the video to apply' : 'Name both videos to apply') : bad ? 'Fix the name to apply' : '';
      var head = '<tr class="xa-tg"><td colspan="5"><div class="xa-tgi"><div class="xa-tgt"><b>' + (t.artist ? esc(t.artist) + ' <span class="xa-sep">·</span> ' : '') + esc(t.name) + '</b>' +
        (t.year ? ' <span class="muted">(' + t.year + ')</span>' : '') + ' <span class="badge flat">' + t.libLabel + '</span> <code class="xa-folder">' + esc(t.folder) + '/</code></div>' +
        '<div class="xa-tga">' + (why ? '<span class="tiny xa-whynot" id="why-' + t.key + '">' + why + '</span>' : '') +
        '<button class="btn sm primary" type="button"' + (why ? ' disabled aria-describedby="why-' + t.key + '"' : '') + '>Apply</button></div></div></td></tr>';
      /* the pass's first answer: a full-width sub-row in the header's ink, then the main title's own row */
      var own = '';
      if (t.sharedFolder) {
        own = '<tr class="xa-own"><td colspan="5"><span class="dot info"></span>Gets a folder of its own: Jellyfin only finds extras beside a video that has one.</td></tr>';
        t.files.filter(function (f) { return f.role === 'title'; }).forEach(function (f) {
          own += '<tr class="xa-fr xa-r-title">' + fileTd(f.f, f.min, gb(f.min * D.RATE[t.lib]), null, 'Jellyfin’s title') +
            td(1, '<span class="xa-fixed">The main title</span>') + td(2) + td(3, '', 'xa-nc') +
            td(4, '<code class="xa-goes">' + wb(t.ownFolder + '/' + f.f) + '</code>', 'xa-gc') + '</tr>';
        });
      }
      return '<tbody class="xa-grp">' + head + own + rs.map(tableRow).join('') + '</tbody>';
    }).join('');
    return '<div class="mu-modal xa-modal on" role="dialog" aria-labelledby="xa-h"><div class="card xa">' +
      '<div class="xa-mh"><h3 id="xa-h">Videos that look like extras</h3><span class="spacer"></span><span class="btn ghost sm" role="button">Close</span></div>' +
      '<p>' + c.videos + ' videos sit where Jellyfin doesn’t look for extras, so viewers can’t find them. Choose what each one becomes, name it as viewers should see it, then apply each title on its own. ' +
      'A move renames the file on the same disk: torrents keep seeding, Radarr keeps its file, watch history comes along. <b>Nothing has been changed yet.</b></p>' +
      '<table class="wf-table xa-tbl"><colgroup><col class="xa-c1"><col class="xa-c2"><col class="xa-c3"><col class="xa-c4"><col class="xa-c5"></colgroup>' +
      '<thead><tr>' + COLS.map(function (h) { return '<th>' + h + '</th>'; }).join('') + '</tr></thead>' + body + '</table></div></div>';
  };
}(window));
