// The seek glide round — every contrast and size REPORT.md states, from sg-data.js (the values the frames draw).
// The worst case is plain white video behind the chrome's shade; a real frame is darker, so every number here is a floor.
//   node design/incoming/2027-01-01-seek-glide/measure.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';
const here = fileURLToPath(new URL('.', import.meta.url));
const box = {};
vm.runInNewContext(readFileSync(here + 'sg-data.js', 'utf8'), box);
const D = box.SG, G = D.GEO, TH = Object.keys(D.THEMES);

const hex = h => [1, 3, 5].map(i => parseInt(h.substr(i, 2), 16));
const lin = c => { c /= 255; return c <= .03928 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); };
const L = r => .2126 * lin(r[0]) + .7152 * lin(r[1]) + .0722 * lin(r[2]);
const cr = (a, b) => { const x = L(a), y = L(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); };
const over = (fg, a, bg) => fg.map((v, i) => v * a + bg[i] * (1 - a));
const WHITE = [255, 255, 255], BLACK = [0, 0, 0], INK = hex(D.INK), f2 = n => n.toFixed(2);
const DARKVID = hex('#1d2733');   // the stand-in picture's darkest band (the 2026-12-31 round's "picture")
const out = [];
const row = (k, vals) => out.push('| ' + k + ' | ' + vals.map(v => typeof v === 'number' ? f2(v) : v).join(' | ') + ' |');

/* ---- 1 · the TV: the time and the speed mark under the tile -------------------------------------------- */
out.push('### 1 · TV — the time and the mark, beside each other under the tile (h = ' + G.timeMid + ' dp above the foot)\n');
out.push('| | ' + TH.join(' | ') + ' |\n|---|' + TH.map(() => '---').join('|') + '|');
const shadeAt = (t, h) => D.shade(t, h);
const bgWhite = (t, h) => over(BLACK, shadeAt(t, h), WHITE);
const bgDark = (t, h) => over(BLACK, shadeAt(t, h), DARKVID);
row('shade (black alpha) at the time line', TH.map(t => shadeAt(t, G.timeMid)));
row('shade at the time line\'s top (h ' + (G.timeBottom + G.timeLine) + ')', TH.map(t => shadeAt(t, G.timeBottom + G.timeLine)));
row('white time / chevron mark vs the shade over white video (line middle)', TH.map(t => cr(WHITE, bgWhite(t, G.timeMid))));
row('… at the line\'s top, the worst pixel', TH.map(t => cr(WHITE, bgWhite(t, G.timeBottom + G.timeLine))));
row('… over the stand-in picture', TH.map(t => cr(WHITE, bgDark(t, G.timeMid))));
row('white mark vs the tile\'s ground #0a0c13 (were it to touch the tile)', TH.map(() => cr(WHITE, INK)));
row('A · chevrons: 2 below ' + D.MARK.thresholds[0] + '×, 3 from ' + D.MARK.thresholds[0] + '× (held ' + D.heldFor(D.MARK.thresholds[0]).toFixed(2) + ' s), 4 at the top ' + D.TOP + '× (held ' + D.heldFor(D.TOP).toFixed(2) + ' s)', TH.map(() => '—'));
row('B · the streak is solid white, so its contrast is the chevrons\' (above); its thinnest end is ' + D.MARK.streak.tail * 2 + ' px', TH.map(() => '—'));
out.push('\nFloors: the chevrons are an icon that carries meaning (≥ 3 : 1); the time and C\'s number are text at 38 stage px, under the TV\'s 48 px exemption (≥ 4.5 : 1).');

/* ---- sizes --------------------------------------------------------------------------------------------- */
const M = D.MARK;
out.push('\n### Sizes on the 1920 stage (px; the mark is drawn from these numbers, not measured off the PNG)\n');
out.push('| | px |\n|---|---|');
out.push('| the time under the tile (19 sp, JetBrains Mono 700) | ' + G.timeSp * 2 + ' |');
out.push('| A · one chevron, w × h | ' + M.chev.w * 2 + ' × ' + M.chev.h * 2 + ' |');
out.push('| A · the mark with 2 / 3 / 4 chevrons, width | ' + [2, 3, 4].map(n => n * M.chev.pitch * 2).join(' / ') + ' |');
out.push('| gap from the time | ' + M.gap * 2 + ' |');
out.push('| B · the streak at held 1 / 2 / 3 / 4 s (50× / 120× / 285× / top), length | ' + [1, 2, 3, 4].map(h => (D.streakLen(D.speedAt(h)) * 2).toFixed(0)).join(' / ') + ' (from ' + M.streak.min * 2 + ' at 30× to ' + M.streak.max * 2 + ' at the top) |');
out.push('| B · the streak\'s thickness, head / tail | ' + M.streak.head * 2 + ' / ' + M.streak.tail * 2 + ' |');
out.push('| C · number, "530×" at 19 sp | ' + M.number.sp * 2 + ' tall |');

/* ---- the ramp --------------------------------------------------------------------------------------------- */
out.push('\n### The ramp (FR-1, spec f19a79583) and what each mark shows\n');
out.push('| held (s) | speed | A chevrons | B streak (px) | B reduced motion (px) | C number | C reduced motion |\n|---|---|---|---|---|---|---|');
for (const h of [0.5, 1, 1.5, 2, 2.5, 3, 3.5, D.heldFor(D.TOP), 4.5]) {
  const x = D.speedAt(h), r = D.reducedSpeed(x);
  out.push('| ' + h.toFixed(2) + ' | ' + Math.round(x) + '× | ' + D.chevCount(x) + ' | ' + (D.streakLen(x) * 2).toFixed(0) + ' | ' + (D.streakLen(r) * 2).toFixed(0) + ' | ' + Math.round(x) + '× | ' + Math.round(r) + '× |');
}
out.push('\nOn a 2 h film the top is ' + Math.round(D.topSpeed(7200)) + '×, reached after ' + D.heldFor(D.topSpeed(7200)).toFixed(2) + ' s held; the third chevron still comes at ' + D.heldFor(100).toFixed(2) + ' s.');

/* ---- Samsung ------------------------------------------------------------------------------------------- */
const S = D.SAMSUNG;
const chipH = 222, band = 560, ovA = .78 * (1 - chipH / band);   // #ov-bottom: clear at its top (560 px) to black 78 % at the foot; the chip's middle sits ~222 px up
out.push('\n### 1b · Samsung — the mark with the time chip (#ov-scrub)\n');
out.push('| | ratio |\n|---|---|');
out.push('| A · the chevrons in the chip: #0a0c13 on white | ' + f2(cr(INK, WHITE)) + ' |');
out.push('| B · the streak in the chip: #0a0c13 on white | ' + f2(cr(INK, WHITE)) + ' |');
out.push('| (for scale) white marks beside the chip instead: vs #ov-bottom (black ' + Math.round(ovA * 100) + ' %) over white video | ' + f2(cr(WHITE, over(BLACK, ovA, WHITE))) + ' |');
out.push('| the chip itself vs white video (its edge; shipped) | ' + f2(cr(WHITE, WHITE)) + ' |');

/* ---- the phone ----------------------------------------------------------------------------------------- */
const bub = over(hex('#0a0c13'), .94, WHITE), bubDark = over(hex('#0a0c13'), .94, DARKVID);
out.push('\n### 2, 3 · Phone\n');
out.push('| | ratio |\n|---|---|');
out.push('| the bubble\'s time #f3f4fb on rgba(10,12,19,.94), over white video / over the picture | ' + f2(cr(hex('#f3f4fb'), bub)) + ' / ' + f2(cr(hex('#f3f4fb'), bubDark)) + ' |');
out.push('| the tile\'s edge, white 55 %, vs the ground #0a0c13 | ' + f2(cr(over(WHITE, .55, INK), INK)) + ' |');
out.push('| the ripple\'s "+90 s", white (shadowed), vs white 14 % over the picture | ' + f2(cr(WHITE, over(WHITE, .14, DARKVID))) + ' |');
const ring = over(INK, .7, WHITE);
out.push('| the thin bar\'s knob edge (#0a0c13 70 %) vs white video | ' + f2(cr(ring, WHITE)) + ' |');
out.push('| the white knob vs its own edge | ' + f2(cr(WHITE, ring)) + ' |');
out.push('| the thin bar\'s pending stretch (white 60 %) vs its track (white 24 %) over the picture | ' + f2(cr(over(WHITE, .6, DARKVID), over(WHITE, .24, DARKVID))) + ' |');
for (const [k, c] of Object.entries(D.PHONE.SKINS)) out.push('| the thin bar\'s played part, ' + k + ' accent ' + c.accent + ', vs the picture | ' + f2(cr(hex(c.accent), DARKVID)) + ' |');

/* ---- geometry the report states ------------------------------------------------------------------------ */
const P = D.PHONE, col = P.tile.h + P.bubGap + P.bubH;
out.push('\n### Where the swipe\'s tile stands (dp)\n');
out.push('| | sideways (finger at y ' + P.swipe.side.y + ') | upright (finger at y ' + P.swipe.up.y + ') |\n|---|---|---|');
const aTop = P.side.barY - 12 - 6 - col;
out.push('| A · over the bar: the column\'s band | ' + aTop + ' – ' + (aTop + col) + ' | above the bar, in the black under the picture |');
out.push('| B · centred: the column\'s band | 24 – ' + (24 + col) + ' | ' + Math.round((80 + P.up.vidTop) / 2 - col / 2) + ' – ' + (Math.round((80 + P.up.vidTop) / 2 - col / 2) + col) + ' |');
out.push('| C · near the finger: the column\'s band | ' + (P.swipe.side.y - P.finger.tip / 2 - P.finger.clear - col) + ' – ' + (P.swipe.side.y - P.finger.tip / 2 - P.finger.clear) + ' | ' + (P.swipe.up.y - P.finger.tip / 2 - P.finger.clear - col) + ' – ' + (P.swipe.up.y - P.finger.tip / 2 - P.finger.clear) + ' |');
out.push('| the fingertip\'s top (contact ' + P.finger.tip + ' dp) | ' + (P.swipe.side.y - P.finger.tip / 2) + ' | ' + (P.swipe.up.y - P.finger.tip / 2) + ' |');
out.push('| the ripple\'s width / the tile\'s | ' + Math.round(P.side.w * P.rippleW) + ' / ' + P.tile.w + ' | ' + Math.round(P.up.w * P.rippleW) + ' / ' + P.tile.w + ' |');

console.log(out.join('\n'));
