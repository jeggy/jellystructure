/* The player's colour focus over white video — every value the frames draw and measure.mjs measures.
   One file for both, so a number in REPORT.md and a pixel in a PNG cannot drift apart.

   Sizes are the TV's dp (the 1920 × 1080 stage at 2 px a dp), read from the Kotlin as it ships:
     PlayerCalmChrome.kt  — the bottom shade (300 dp, clear → black 82 %), calmMetrics(TV), CALM_PLAY_SIZE,
                            CALM_TIMES_HEIGHT, CALM_BAR_BAND, CalmSeekBar, CalmFace, CalmRestPlay / CalmRestPill
     PlayerCalmSlot.kt    — CALM_ROW_GAP, CALM_SLOT_GAP, CalmSkipIntro, CalmNextUpCard, CalmSlotButton,
                            calmTightShade, CalmSlotGround, CalmCardGround, CalmSkipRest
     Dimens.kt / Motion.kt — tvSafeV 27, screenPadH 48, CALM_FOCUS_SCALE 1.05
     theme/Colors.kt      — focusRing, accent, accentSecondary per theme
   A height `h` below is dp above the screen's foot. */
(function (root) {
  'use strict';
  var PC = {};

  PC.THEMES = {
    aurora:   { ring: '#8e82ff', accent: '#7b6ef0', accentS: '#3fb6f5' },
    midnight: { ring: '#28e6d6', accent: '#19d6c6', accentS: '#2a8cf0' },
    noir:     { ring: '#ffcf6b', accent: '#f5b542', accentS: '#e0792f' },
    graphite: { ring: '#4f8ef0', accent: '#4f8ef0', accentS: '#6fb0f5' }
  };
  PC.INK = '#0a0c13';           /* the label on the face (CalmFaceInk) */
  PC.FLOOR = 3;                 /* FR-4, FR-12: a focus mark ≥ 3 : 1 against the page beside it */

  /* ---- where things stand (dp above the foot) ----------------------------------------------------- */
  var G = PC.GEO = {
    screenH: 540, screenW: 960, gutter: 48, foot: 27,
    row: 44, pill: 32, pillRadius: 8, play: 44, grow: 1.05, rowGap: 6, times: 16, barBand: 24,
    barRest: 4, barFocus: 7, knobRest: 4.5, knobFocus: 8,
    slotGap: 21, slotEdge: 4, skipH: 36, skipRadius: 8, cardRadius: 10, cardBtnH: 33
  };
  G.rowMid = G.foot + G.row / 2;                                   /* 49 */
  G.playTop = G.rowMid + G.play * G.grow / 2;                      /* 72.1: the focused ▶'s top, the row's highest focus edge */
  G.pillTop = G.rowMid + G.pill * G.grow / 2;                      /* 65.8 */
  G.timesBottom = G.foot + G.row + G.rowGap;                       /* 77 */
  G.barMid = G.timesBottom + G.times + G.barBand / 2;              /* 105 */
  G.knobTop = G.barMid + G.knobFocus;                              /* 113: the focused knob's top */
  G.barTop = G.barMid + G.barBand / 2;                             /* 117: the bar band's top */
  G.slotUp = G.barMid + G.slotGap;                                 /* 126: the slot's foot with the controls up (CALM_SLOT_BOTTOM) */
  G.slotHidden = G.foot;                                           /* 27: with the controls hidden (FR-23) */

  /* ---- the shade behind the chrome --------------------------------------------------------------- */
  /* Today: one linear ramp, clear at 300 dp, black 82 % at the foot. */
  PC.TODAY = { band: 300, end: 0.82 };
  PC.shadeToday = function (h) { return PC.TODAY.end * Math.max(0, PC.TODAY.band - h) / PC.TODAY.band; };
  /* The answer: a shelf. Clear at 300 dp, easing in (smoothstep, so neither end shows an edge) to `v` at the shelf's
     top `top`, and holding `v` to the foot; never lighter than today's anywhere (so at the foot today's 82 % still
     wins). A straight ramp into the shelf drew a visible corner at its top. */
  PC.shadeShelf = function (h, v, top) {
    var t = Math.min(1, Math.max(0, (PC.TODAY.band - h) / (PC.TODAY.band - top)));
    return Math.max(PC.shadeToday(h), v * t * t * (3 - 2 * t));
  };
  /* The shelf's two heights: the row's (the times line's foot, above the focused ▶ at 72.1) and the bar's (the
     bar band's top, above the focused knob at 113). */
  PC.SHELF_ROW = G.timesBottom;   /* 77 */
  PC.SHELF_BAR = G.barTop;        /* 117 */
  /* The shelf's value per theme — measure.mjs derives the least that clears 3 : 1 and this is it rounded up to
     the next 2 %. Midnight and noir need it only for the bar (their row clears today's shade). */
  PC.SHELF = { aurora: 0.74, midnight: 0.56, noir: 0.54, graphite: 0.76 };
  /* FR-4 also asks the face for 3 : 1 against the control at rest. The row's controls rest on white 14 % (▶) and
     10 % (a pill) over the shade, so in aurora and graphite that floor needs a deeper shelf than the page's.
     Midnight and noir already clear it on their bar shelf. */
  PC.SHELF_REST = { aurora: 0.86, midnight: 0.56, noir: 0.54, graphite: 0.88 };

  /* ---- the bar -------------------------------------------------------------------------------------- */
  PC.BAR = { track: 0.24, buffered: 0.30 };
  /* The groove: in focus, the unplayed track turns dark instead of white 24 %, so the focusRing played part and
     knob stand on it. */
  PC.GROOVE = { ink: '#0a0c13', a: 0.6, buffered: 0.12 };   /* the buffered part, white 12 % over the groove instead of 30 % over the track */

  /* ---- Skip Intro and the card --------------------------------------------------------------------- */
  PC.SKIP = { ground: { ink: '#0a0c13', a: 0xC7 / 255 }, rest: 0.16 };
  PC.CARD = { ground: { ink: '#0e1119', a: 0xF2 / 255 }, border: 0.10, btnRest: { ink: '#0a0c13', a: 0x80 / 255 }, btnLine: 0.34 };
  /* calmTightShade: six rounded rectangles, the i-th reaching reach·i/6 past the edge at alpha k·(1−(i−1)/6)/3.
     Today k = 0.64, reach 12 dp (the card's 22). The shade is drawn behind the face and does not grow with it,
     so a focused Skip Intro (grown 5 %, ≈ 3 dp at each side) covers the first ring: the pixel beside its side is
     rings 2–6 only. */
  PC.TIGHT = { steps: 6, reach: 12, reachCard: 22, k: 0.64 };
  PC.tightAlpha = function (k, from) {   /* the shade's alpha where rings from..6 overlap */
    var clear = 1;
    for (var i = from; i <= PC.TIGHT.steps; i++) clear *= 1 - k * (1 - (i - 1) / PC.TIGHT.steps) / 3;
    return 1 - clear;
  };
  /* The answer for Skip Intro: the shade grows with the face (drawn inside the focus scale), so the pixel beside
     the face is all six rings, and k per theme. Midnight and noir keep k and only move the shade inside the scale. */
  PC.SKIP_K = { aurora: 1.0, midnight: 0.64, noir: 0.64, graphite: 1.02 };

  /* ---- the stand-in -------------------------------------------------------------------------------- */
  PC.PLAYER = { series: 'NORDVEST', line: 'S2 · E3 · Djúpið', pos: '23:41', left: '34:19', ends: '21:49', pct: 41, buffered: 52, clock: '21:14' };
  PC.CARD_WORDS = { kicker: 'NÆSTI', big: 'Fjøran', under: 'S2 · E4', play: 'Spæl um 8s', stay: 'Síggj eftirtekstir' };
  PC.WORDS = { previous: 'Undanfarni', episodes: 'Partar', audioSubs: 'Ljóð & undirtekstir', next: 'Næsti', skip: 'Skip intro', endsAt: 'Liðugt kl. ' };
  /* The round's normal stand-in picture (the DEB-11474 player frames' sky), and plain white video. */
  PC.VIDEO = {
    white: 'background:#ffffff',
    picture: 'background:radial-gradient(ellipse at 70% 30%, rgba(255,240,214,.55), rgba(255,240,214,0) 45%), linear-gradient(170deg,#9fb6c9 0%,#6f8aa3 30%,#3d5268 58%,#1d2733 100%)'
  };

  root.PC = PC;
})(typeof window !== 'undefined' ? window : globalThis);
