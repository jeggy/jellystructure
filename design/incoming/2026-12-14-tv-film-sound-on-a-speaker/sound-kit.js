/* ================================================================================================
   sound-kit.js — builds every frame from window.SND and nothing else.

   THE MARKUP IS THE SHIPPED MARKUP. Every element, class and order below is copied from the source
   it specifies, so a picture here is the production layout and not a re-interpretation of it:

     the player, its chrome, its transport row, its buffering screen, its track picker
                       design/ravilo/ravilo-player.js  (the `root.innerHTML` template: .pl-stage,
                       .pl-chrome, .pl-top, .pl-bottom, .pl-seekrow, .pl-controls, .pl-buffer,
                       .pl-picker, and the inline icon set `I`)
                  over design/ravilo/ravilo-player.css + design/ravilo/ravilo.css
     the two-level picker and its crumb
                       ravilo-player.js `renderPicker` / `pickerSelect` (R195), and
                       ravilo-ui/.../screens/PlayerScreen.kt `TrackPicker` + `extraRow`
     the flags         design/flags.css, through `.pl-flag` + `.fi fi-<cc>` as ravilo-player.js's
                       own `plFlag`/`PL_CC` build them

   WHAT IS NEW, and therefore what this round is actually proposing:
     .pl-spk     the Speakers panel        — `.pl-picker`'s shell, `.pl-opt`'s rows and focus ring
     .spk-row    a control row             — `.pl-bar`'s track, `.pl-opt.focused`'s ring
     .pl-sline   the transient line        — new element; the TV player has no toast today
     .pl-tvvol   the speaker's volume      — new element; the TV player has no volume readout today
   Nothing else is invented, and no third focus treatment is minted.
   ================================================================================================ */
(function () {
  'use strict';

  var S = window.SND;
  var K = {};

  function esc(s) {
    return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  }
  K.esc = esc;

  /* ---- icons. The first eight are ravilo-player.js's `I`, character for character. ----------- */
  var I = {
    play:  '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>',
    pause: '<svg viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>',
    back10:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M11 4 6 9l5 5"/><path d="M6 9h8a5 5 0 0 1 0 10h-3"/></svg>',
    fwd10: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M13 4 18 9l-5 5"/><path d="M18 9h-8a5 5 0 0 0 0 10h3"/></svg>',
    cc:    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M9.5 10.2A2.2 2.2 0 0 0 7.8 13.4 2.2 2.2 0 0 0 9.5 14M16 10.2a2.2 2.2 0 0 0-1.7 3.2 2.2 2.2 0 0 0 1.7.6"/></svg>',
    chev:  '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M15 5 8 12l7 7"/></svg>',
    audio: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 9v6h4l5 4V5L8 9z"/><path d="M17 8a5 5 0 0 1 0 8"/></svg>',
    chevdown: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M6 9l6 6 6-6"/></svg>',
    /* New glyphs, drawn in the same hand: 24-box, 2 px round stroke, no fill.
       EVERY ONE CARRIES ITS OWN fill/stroke ATTRIBUTES, as ravilo-player.js's set does. The shipped
       chrome sets only `width`/`height` on `.pl-text-ctrl svg` and `.pl-flag.none svg`, so a glyph
       that leaves fill to CSS paints as a solid black shape in exactly those two places — round 8's
       black-icon defect. It was in this file's first draft and the picture is what would have
       caught it; it is cheaper to carry the attributes. */
    speaker: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="2.5" width="12" height="19" rx="3"/><circle cx="12" cy="15.5" r="3.2"/><circle cx="12" cy="7" r="1.1"/></svg>',
    tvset:   '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="2.5" y="4.5" width="19" height="13" rx="2.5"/><path d="M8 21h8"/></svg>',
    vol:     '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 9v6h4l5 4V5L8 9z"/><path d="M17 8a5 5 0 0 1 0 8"/></svg>',
    plus:    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14M5 12h14"/></svg>',
    left:    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M15 5 8 12l7 7"/></svg>',
    right:   '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M9 5l7 7-7 7"/></svg>',
  };
  K.I = I;

  /* ravilo-player.js's PL_CC, for the four languages this round's track list uses. */
  var CC = { en: 'gb', da: 'dk', fo: 'fo' };

  /* ================================================================================================
     THE PLAYER
     `spec` names a state; nothing here decides anything the frame did not ask for.
       chrome      the transport is up
       paused      the pause treatment
       buffering   the shipped buffering screen, with `blab` as its label
       spkBtn      'none' | 'plain' | 'room' | 'label'   — the Speakers button in the transport
       focus       which focusable thing carries `.focused`
       panel       a built Speakers panel, or ''
       picker      a built track picker, or ''
       sline       a built transient line, or ''
       tvvol       a built volume readout, or ''
     ================================================================================================ */
  K.player = function (spec) {
    var F = S.FILM;
    var cls = ['player', 'on'];
    if (spec.chrome) cls.push('chrome');
    if (spec.paused) cls.push('paused');
    /* The question REPLACES the pause glyph. Both are centred, and both say the same thing — that
       nothing is playing — so drawing them together is two cards saying one thing twice, and on a
       1920 stage they would overlap outright. */
    if (spec.ask) cls.push('asking');
    if (spec.buffering) cls.push('buffering');
    /* `.pl-picker` ships at `opacity: 0` and is raised by `.player.picker`. The Speakers panel uses
       that same shell, so it needs the same class — the first render of this round drew ten frames
       with no panel in them at all, which is only visible in the picture. */
    if (spec.picker || spec.panel) cls.push('picker');

    var foc = function (name) { return spec.focus === name ? ' focused' : ''; };

    /* The Speakers button. 'plain' is the control at rest; 'room' adds `.tk` naming the room
       (indicator variant 2); 'label' REPLACES the word Speakers with the room (the brief's lean). */
    var spk = '';
    if (spec.spkBtn && spec.spkBtn !== 'none') {
      var inner;
      if (spec.spkBtn === 'label') inner = '<span>' + esc(S.byId('stue').name) + '</span>';
      else if (spec.spkBtn === 'room') inner = '<span>' + esc(S.t('speakers')) + '</span><span class="tk room">' + esc(spec.room || S.byId('stue').name) + '</span>';
      else inner = '<span>' + esc(S.t('speakers')) + '</span>';
      spk = '<div class="pl-text-ctrl' + foc('speakers') + '" data-pf="speakers">' + I.speaker + inner + '</div>';
    }

    return '<div class="snd-stage" data-skin="' + (spec.skin || 'aurora') + '">'
      + '<div class="' + cls.join(' ') + '">'
      +   '<div class="pl-stage"><div class="snd-still"></div><div class="pl-vignette"></div><div class="pl-grain"></div><div class="pl-dim"></div></div>'
      +   (spec.sub ? '<div class="pl-sub on">' + esc(spec.sub) + '</div>' : '<div class="pl-sub"></div>')
      +   '<div class="pl-center"><div class="pl-pausemark">' + I.play + '</div></div>'
      +   '<div class="pl-buffer"><div class="pl-spin"></div><div class="blab">' + (spec.blab || '') + '</div><div class="bstill"></div></div>'
      +   '<div class="pl-chrome">'
      +     '<div class="pl-scrim-top"></div><div class="pl-scrim-bot"></div>'
      +     '<div class="pl-top">'
      +       '<div class="pl-back' + foc('back') + '" data-pf="back"><span class="chev">' + I.chev + '</span><span class="bk-label">Back</span></div>'
      +       '<div class="spacer"></div>'
      +       '<div class="pl-stream"><div class="pl-pill"><span class="dot"></span><span>Direct Play</span><span class="mut">1080p</span></div></div>'
      +       '<div class="pl-ident"></div>'
      +     '</div>'
      +     '<div class="pl-bottom">'
      +       '<div class="pl-meta">'
      +         '<div class="pl-kicker"></div>'
      +         '<div class="pl-title">' + esc(F.title) + '</div>'
      +         '<div class="pl-sub2">' + F.year + ' · 1 h 52 min</div>'
      +       '</div>'
      +       '<div class="pl-seekrow">'
      +         '<div class="pl-time cur">' + F.atLabel + '</div>'
      +         '<div class="pl-bar-wrap' + foc('bar') + '" data-pf="bar"><div class="pl-bar">'
      +           '<div class="pl-buffered" style="width:' + F.bufferedPct + '%"></div>'
      +           '<div class="pl-played" style="width:' + F.playedPct + '%"></div>'
      +           '<div class="pl-handle" style="left:' + F.playedPct + '%"></div>'
      +         '</div></div>'
      +         '<div class="pl-time dur">' + F.durLabel + '</div>'
      +       '</div>'
      +       '<div class="pl-controls">'
      +         '<div class="pl-skip' + foc('back10') + '" data-pf="back10">' + I.back10 + '<span class="n">-10</span></div>'
      +         '<div class="pl-ctrl big' + foc('play') + '" data-pf="play">' + (spec.paused ? I.play : I.pause) + '</div>'
      +         '<div class="pl-skip' + foc('fwd10') + '" data-pf="fwd10"><span class="n">+30</span>' + I.fwd10 + '</div>'
      +         '<div class="gap"></div>'
      +         '<div class="pl-text-ctrl' + foc('tracks') + '" data-pf="tracks">' + I.cc + '<span>' + esc(S.t('tracks_btn')) + '</span></div>'
      +         spk
      +       '</div>'
      +     '</div>'
      +   '</div>'
      +   (spec.picker || '')
      +   (spec.panel || '')
      +   (spec.ask || '')
      +   (spec.sline || '')
      +   (spec.tvvol || '')
      + '</div></div>';
  };

  /* ================================================================================================
     THE SPEAKERS PANEL
       where     null (sound on this TV) | 'stue' | ['stue','gaeste']
       showList  draw the "Sound plays on" section (Option A always; Option B never)
       focus     'stue' | 'delay' | 'add' | 'volume' | 'offer' | …
       hint      'pick' | 'keys' | 'delay'
       addOpen   Add a speaker… has been pressed and offers the next room
       gateway   an Android phone at home has Ravilo open
       left      a room that has just left, drawn on the place line
     ================================================================================================ */
  K.panel = function (spec) {
    var where = spec.where == null ? [] : (typeof spec.where === 'string' ? [spec.where] : spec.where);
    var on = where.length > 0;
    var place = on ? S.placeLine(where) : '';
    var rows = '';

    /* ---- the heading ---------------------------------------------------------------------- */
    var head = '<div class="spk-head"><h2>' + esc(S.t('speakers')) + '</h2>'
      + (on ? '<span class="where">' + esc(S.t('sound_on', { speaker: place })) + '</span>' : '')
      + '</div>';

    /* ---- section 1: where the sound plays (Option A only) ---------------------------------- */
    if (spec.showList) {
      rows += '<div class="spk-sec">' + esc(S.t('sound_plays_on')) + '</div>';
      rows += row({ id: 'tv', label: S.t('this_tv'), icon: I.tvset, sel: !on, focus: spec.focus === 'tv' });
      S.SPEAKERS.forEach(function (sp) {
        rows += row({
          id: sp.id, label: sp.name, icon: I.speaker,
          sub: sp.busyApp ? null : sp.model,
          why: sp.busyApp ? S.t('busy_with', { app: sp.busyApp }) : null,
          off: !!sp.busyApp,
          sel: where.indexOf(sp.id) >= 0,
          focus: spec.focus === sp.id,
        });
      });
    }

    /* ---- section 2: the controls, once the sound is on a speaker ---------------------------- */
    if (on) {
      /* The section label earns its place only when there is a list above it to separate from.
         With no list (Option B) the heading two lines up already says the same place, and two
         cards saying the same thing twice is round 11's defect. The room that just left still
         needs a line, so when the label is dropped that line takes its own row. */
      if (spec.showList) {
        rows += '<div class="spk-sec">' + esc(place) + (spec.left ? ' · <span style="text-transform:none;letter-spacing:0;color:var(--ink-soft)">' + esc(S.t('room_left', { room: S.byId(spec.left).name })) + '</span>' : '') + '</div>';
      } else if (spec.left) {
        rows += '<div class="spk-left">' + esc(S.t('room_left', { room: S.byId(spec.left).name })) + '</div>';
      }

      /* FR-R372: one Volume when one room, a master Volume plus a row per room when several. */
      if (where.length === 1) {
        rows += level({ label: S.t('volume'), pct: S.byId(where[0]).level, focus: spec.focus === 'volume' });
      } else {
        rows += level({ label: S.t('volume'), pct: S.MASTER, focus: spec.focus === 'volume' });
        where.forEach(function (id) {
          rows += level({ label: S.byId(id).name, pct: S.byId(id).level, sub: true, focus: spec.focus === id });
        });
      }

      /* FR-9 — Audio delay, ◀▶ in 10 ms steps, kept per speaker on this TV. */
      var ms = spec.delay == null ? S.DELAY_DEFAULT : spec.delay;
      rows += '<div class="spk-row' + (spec.focus === 'delay' ? ' focused' : '') + '">'
        + '<span class="lb">' + esc(S.t('delay')) + '</span>'
        + '<span class="step"><span class="ch">' + I.left + '</span>'
        + '<span class="val">' + esc(S.delayLabel(ms)) + '</span>'
        + '<span class="ch">' + I.right + '</span></span>'
        + '</div>';

      /* FR-10 — Add a speaker…, last, disabled with its reason when no gateway phone is at home. */
      var reason = spec.gateway ? null : S.t(spec.briefWords ? 'needs_phone_brief' : 'needs_phone');
      rows += '<div class="spk-row add' + (spec.gateway ? '' : ' off') + (spec.focus === 'add' ? ' focused' : '') + '">'
        + '<span class="plus">' + I.plus + '</span>'
        + '<span class="tx"><b>' + esc(S.t('add_speaker')) + '</b>'
        + (reason ? '<span>' + esc(reason) + '</span>' : '')
        + '</span></div>';

      /* The room it offers, when it has been pressed. One press adds it; no confirm. */
      if (spec.addOpen) {
        var next = S.SPEAKERS.filter(function (sp) { return where.indexOf(sp.id) < 0 && !sp.busyApp; })[0];
        if (next) {
          rows += '<div class="spk-offer">'
            + row({ id: next.id, label: next.name, icon: I.speaker, sub: next.model, focus: spec.focus === 'offer' })
            + '</div>';
        }
      }
    }

    var hints = { pick: 'keys_pick', keys: 'keys', delay: 'keys_delay' };
    return '<div class="pl-picker pl-spk">' + head
      + '<div class="pl-cols">' + rows + '</div>'
      + '<div class="spk-keys">' + esc(S.t(hints[spec.hint || 'keys'])) + '</div>'
      + '</div>';
  };

  /* A choice row: the shipped `.pl-opt`, tick and all. */
  function row(o) {
    return '<div class="pl-opt' + (o.sel ? ' sel' : '') + (o.off ? ' off' : '') + (o.focus ? ' focused' : '') + '">'
      + '<span class="tick">✓</span>'
      + '<span class="spk-ic">' + o.icon + '</span>'
      + '<span class="ol"><span class="on2">' + esc(o.label)
      +   (o.sub ? '<span class="on-sub">' + esc(o.sub) + '</span>' : '') + '</span>'
      +   (o.why ? '<span class="why">' + esc(o.why) + '</span>' : '')
      + '</span></div>';
  }

  /* A level row: the shipped `.pl-bar` track, the level as tabular mono. */
  function level(o) {
    return '<div class="spk-row' + (o.sub ? ' sub' : '') + (o.focus ? ' focused' : '') + '">'
      + '<span class="lb">' + esc(o.label) + '</span>'
      + '<span class="tr"><i style="width:' + o.pct + '%"></i><u style="left:' + o.pct + '%"></u></span>'
      + '<span class="v">' + o.pct + ' %</span>'
      + '</div>';
  }

  /* ================================================================================================
     THE TRACK PICKER (Option B). The shipped two tabs and list, with the round's extra row at the
     foot of the AUDIO list, and its second level.
     ================================================================================================ */
  K.picker = function (spec) {
    var body;
    if (spec.level === 'where') {
      /* Level two: R195's crumb, then the same rows the Speakers panel draws. */
      /* The crumb is R195's own markup: the flag plate, then `.cr-t` and `.cr-s` as DIRECT flex
         children of `.pl-crumb` with its 14 px gap. Wrapping them in a span, as this file first
         did, collapses them into one run — the picture read "Sound plays onCannery Lights". */
      body = '<div class="pl-crumb"><span class="pl-flag none">' + I.speaker + '</span>'
        + '<span class="cr-t">' + esc(S.t('sound_plays_on')) + '</span>'
        + '<span class="cr-s">' + esc(S.t('found_n', { n: S.SPEAKERS.length })) + '</span></div>'
        + '<div class="pl-cols">'
        + row({ id: 'tv', label: S.t('this_tv'), icon: I.tvset, sel: !spec.where, focus: spec.focus === 'tv' })
        + S.SPEAKERS.map(function (sp) {
            return row({
              id: sp.id, label: sp.name, icon: I.speaker,
              sub: sp.busyApp ? null : sp.model,
              why: sp.busyApp ? S.t('busy_with', { app: sp.busyApp }) : null,
              off: !!sp.busyApp, sel: spec.where === sp.id, focus: spec.focus === sp.id,
            });
          }).join('')
        + '</div>'
        + '<div class="spk-keys">' + esc(S.t('keys_pick')) + '</div>';
    } else {
      body = '<div class="pl-picker-head">'
        + '<div class="pl-tab cur' + (spec.focus === 'tab-audio' ? ' focused' : '') + '" data-tab="audio">' + I.audio + '<span>' + esc(S.t('tab_audio')) + '</span>'
        +   '<span class="pl-tab-flag"><span class="fi fi-fo"></span></span></div>'
        + '<div class="pl-tab' + (spec.focus === 'tab-subs' ? ' focused' : '') + '" data-tab="subs">' + I.cc + '<span>' + esc(S.t('tab_subs')) + '</span>'
        +   '<span class="pl-tab-flag"></span></div>'
        + '</div>'
        + '<div class="pl-cols">'
        + '<div class="pl-swhint">Select one to switch instantly</div>'
        + S.AUDIO.map(function (a, i) {
            return '<div class="pl-opt' + (i === S.AUDIO_SEL ? ' sel' : '') + (spec.focus === 'a' + i ? ' focused' : '') + '">'
              + '<span class="tick">✓</span>'
              + (a.lang ? '<span class="pl-flag fi fi-' + CC[a.lang] + '"></span>' : '<span class="pl-flag none">' + I.audio + '</span>')
              + '<span class="ol"><span class="on2">' + esc(a.label) + '</span>'
              + '<span class="pl-badges"><span class="pl-chip fmt">' + esc(a.fmt) + '</span>'
              + (a.def ? '<span class="pl-chip def">Default</span>' : '')
              + (a.note ? '<span class="pl-chip tag">' + esc(a.note) + '</span>' : '')
              + (i === S.AUDIO_SEL ? '<span class="pl-chip now">Playing now</span>' : '')
              + '</span></span></div>';
          }).join('')
        /* THE ROUND'S ROW. `extraRow` exists on TrackPicker but the TV passes null today, and the
           one caller that fills it — the Subtitle size row — sits at the foot of the SUBTITLES
           list on a handset and a desktop. See the REPORT. */
        + '<div class="pl-xrow">'
        /* NO `.tick`. The shipped `.pl-opt .tick` always draws its circle, and an empty circle on a
           row that is not an option reads as an option nobody has picked — which is the opposite of
           what this row is. R195's crumb anchors on its glyph alone and so does this. */
        +   '<div class="pl-opt nav' + (spec.focus === 'where' ? ' focused' : '') + '">'
        +     '<span class="spk-ic">' + I.speaker + '</span>'
        +     '<span class="ol"><span class="on2">' + esc(S.t('sound_plays_on')) + '</span></span>'
        +     '<span class="pl-more">' + esc(spec.whereLabel || S.t('this_tv')) + I.right + '</span>'
        +   '</div>'
        + '</div>'
        + '</div>';
    }
    return '<div class="pl-picker">' + body + '</div>';
  };

  /* ================================================================================================
     THE TRANSIENT LINE and THE VOLUME READOUT
     ================================================================================================ */
  /* ================================================================================================
     THE DROP QUESTION (FR-7, owner 2026-12-14: pause and ask).
     Built from the shipped card vocabulary, not a new one:
       the plate   `.pl-nextup`'s radius, border, shadow and padding
       the title   `.pl-fail .pf-h`'s face and size — it is the same weight of moment
       the choices `.pl-nu-btn` and `.pl-nu-btn.primary`, with `.focused`'s own treatment
     CENTRED, not bottom-right, because FR-7 says *nothing plays until the viewer chooses*: the
     bottom-right corner is where this player puts things a viewer may ignore (Next Up, the picker).
     And it sits over the player's OWN paused dim, so the frame the speaker reached stays visible —
     which is the thing FR-7 pauses at.
     ================================================================================================ */
  K.dropAsk = function (id, focus) {
    var sp = S.byId(id);
    return '<div class="pl-ask">'
      + '<div class="ask-h">' + esc(S.t('dropped', { speaker: sp.name })) + '</div>'
      + '<div class="ask-acts">'
      +   '<div class="pl-nu-btn primary' + (focus !== 'retry' ? ' focused' : '') + '">' + esc(S.t('play_on_tv')) + '</div>'
      +   '<div class="pl-nu-btn' + (focus === 'retry' ? ' focused' : '') + '">' + I.speaker + '<span>' + esc(S.t('try_again', { speaker: sp.name })) + '</span></div>'
      + '</div></div>';
  };

  K.sline = function (text) {
    return '<div class="pl-sline">' + I.speaker + '<span>' + esc(text) + '</span>'
      + '<span class="secs">' + S.TOAST_SECONDS + ' s</span></div>';
  };

  K.tvvol = function (id, pct) {
    return '<div class="pl-tvvol">' + I.vol
      + '<span class="who">' + esc(S.byId(id).name) + '</span>'
      + '<span class="tr"><i style="width:' + pct + '%"></i></span>'
      + '<span class="v">' + pct + ' %</span></div>';
  };

  /* ================================================================================================
     CANVAS: the band, and the D-pad key rail
     ================================================================================================ */
  K.band = function (b) {
    return '<div class="snd-band"><div class="snd-band-h"><b>' + b.title + '</b>'
      + (b.tag ? '<span class="snd-tag">' + esc(b.tag) + '</span>' : '') + '</div>'
      + (b.notes && b.notes.length
          ? '<div class="snd-band-notes">' + b.notes.map(function (n) {
              return '<div class="snd-note' + (n.warn ? ' warn' : '') + '">' + n.text + '</div>';
            }).join('') + '</div>'
          : '')
      + (b.keys ? keyrail(b.keys) : '')
      + '</div>';
  };

  function keyrail(k) {
    return '<div class="snd-keys">' + k.presses.map(function (p) { return '<span class="snd-key">' + esc(p) + '</span>'; }).join('<span class="arrow">›</span>')
      + '<span class="arrow">—</span><span class="dst">' + k.to + '</span></div>';
  }

  window.SNDKit = K;
})();
