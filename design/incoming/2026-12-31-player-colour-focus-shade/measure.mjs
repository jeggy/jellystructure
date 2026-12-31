// The player's colour focus over white video — every contrast the report states, from pc-data.js (the values the
// frames draw). The worst pixel beside a focus mark is read at its highest edge, where the shade is thinnest.
//   node design/incoming/2026-12-31-player-colour-focus-shade/measure.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';
const here = fileURLToPath(new URL('.', import.meta.url));
const box = {};
vm.runInNewContext(readFileSync(here + 'pc-data.js', 'utf8'), box);
const S = box.PC, G = S.GEO, TH = Object.keys(S.THEMES);

const hex = h => [1, 3, 5].map(i => parseInt(h.substr(i, 2), 16));
const lin = c => { c /= 255; return c <= .03928 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); };
const L = r => .2126 * lin(r[0]) + .7152 * lin(r[1]) + .0722 * lin(r[2]);
const cr = (a, b) => { const x = L(a), y = L(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); };
const over = (fg, a, bg) => fg.map((v, i) => v * a + bg[i] * (1 - a));
const WHITE = [255, 255, 255], BLACK = [0, 0, 0], f2 = n => n.toFixed(2);
const shaded = a => over(BLACK, a, WHITE);            // black at a over plain white video

/* the least black over white that puts a light face at 3 : 1 above it */
const least = (face, rest = 0) => { for (let a = 0; a <= 1.0001; a += .001) { const p = over(WHITE, rest, shaded(a)); if (L(p) < L(face) && cr(face, p) >= S.FLOOR) return a; } return NaN; };

const out = [];
const table = (title, rows) => {
  out.push('\n### ' + title + '\n\n| | ' + TH.join(' | ') + ' |\n|---|' + TH.map(() => '---').join('|') + '|');
  for (const [k, fn] of rows) out.push('| ' + k + ' | ' + TH.map(t => { const v = fn(t); return typeof v === 'number' ? (k.startsWith('least') || k.startsWith('shade') ? v.toFixed(3) : f2(v)) : v; }).join(' | ') + ' |');
};
const ring = t => hex(S.THEMES[t].ring);
const at = (shade, h) => shaded(shade(h));
const today = h => S.shadeToday(h);
const shelfRow = t => h => S.shadeShelf(h, S.SHELF[t], S.SHELF_ROW);
const shelfBar = t => h => S.shadeShelf(h, S.SHELF[t], S.SHELF_BAR);
const shelfRest = t => h => S.shadeShelf(h, S.SHELF_REST[t], S.SHELF_BAR);
const trackOn = (page, groove) => groove ? over(hex(S.GROOVE.ink), S.GROOVE.a, page) : over(WHITE, S.BAR.track, page);

out.push('Heights (dp above the foot): focused ▶ top ' + f2(G.playTop) + ', focused pill top ' + f2(G.pillTop) + ', row middle ' + G.rowMid +
  ', bar ' + G.barMid + ', focused knob top ' + G.knobTop + ', shelf row ' + S.SHELF_ROW + ', shelf bar ' + S.SHELF_BAR + '.');

table('What it takes', [
  ['focusRing vs plain white video', t => cr(ring(t), WHITE)],
  ['least shade (black over white) for 3 : 1', t => least(ring(t))],
  ['shade value chosen (rounded up)', t => S.SHELF[t]],
  ['least shade for 3 : 1 against ▶ at rest (white 14 % on it)', t => least(ring(t), .14)],
  ['least shade for 3 : 1 against a pill at rest (white 10 % on it)', t => least(ring(t), .10)],
  ['shade value chosen for the rest floor too (rounded up)', t => S.SHELF_REST[t]],
  ['focusRing vs that shade over white', t => cr(ring(t), shaded(S.SHELF[t]))],
  ["shade today at the focused ▶'s top", t => today(G.playTop)],
  ["shade today at the focused knob's top", t => today(G.knobTop)]
]);

table('1 · The row over plain white video (the page beside the focused face, at its top edge)', [
  ['▶ · today', t => cr(ring(t), at(today, G.playTop))],
  ['pill · today', t => cr(ring(t), at(today, G.pillTop))],
  ['pill, at its middle · today', t => cr(ring(t), at(today, G.rowMid))],
  ['▶ · shelf to the row', t => cr(ring(t), at(shelfRow(t), G.playTop))],
  ['pill · shelf to the row', t => cr(ring(t), at(shelfRow(t), G.pillTop))],
  ['▶ · shelf to the bar', t => cr(ring(t), at(shelfBar(t), G.playTop))],
  ['label #0a0c13 on the face', t => cr(hex(S.INK), ring(t))],
  ['face vs ▶ at rest (white 14 %) · shelf to the bar', t => cr(ring(t), over(WHITE, .14, at(shelfBar(t), G.rowMid)))],
  ['face vs pill at rest (white 10 %) · shelf to the bar', t => cr(ring(t), over(WHITE, .10, at(shelfBar(t), G.rowMid)))],
  ['face vs ▶ at rest · today', t => cr(ring(t), over(WHITE, .14, at(today, G.rowMid)))],
  ['▶ · deeper shelf (rest floor)', t => cr(ring(t), at(shelfRest(t), G.playTop))],
  ['face vs ▶ at rest · deeper shelf', t => cr(ring(t), over(WHITE, .14, at(shelfRest(t), G.rowMid)))],
  ['face vs pill at rest · deeper shelf', t => cr(ring(t), over(WHITE, .10, at(shelfRest(t), G.rowMid)))],
  ['for scale: white face, ▶ · today', t => cr(WHITE, at(today, G.playTop))],
  ['for scale: white face vs ▶ at rest · today', t => cr(WHITE, over(WHITE, .14, at(today, G.rowMid)))]
]);

table('3 · The bar in focus over plain white video (played part and knob in focusRing)', [
  ['knob vs the page above it · today', t => cr(ring(t), at(today, G.knobTop))],
  ['knob vs the unplayed track (white 24 %) · today', t => cr(ring(t), trackOn(at(today, G.barMid), false))],
  ['knob vs the page above it · shelf to the bar', t => cr(ring(t), at(shelfBar(t), G.knobTop))],
  ['knob vs the unplayed track (white 24 %) · shelf to the bar', t => cr(ring(t), trackOn(at(shelfBar(t), G.barMid), false))],
  ['knob vs the buffered part (white 30 % over the track) · shelf to the bar', t => cr(ring(t), over(WHITE, S.BAR.buffered, trackOn(at(shelfBar(t), G.barMid), false)))],
  ['knob vs the groove (#0a0c13 60 %) · shelf to the bar', t => cr(ring(t), trackOn(at(shelfBar(t), G.barMid), true))],
  ['knob vs the buffered part on the groove (white 12 %) · shelf to the bar', t => cr(ring(t), over(WHITE, S.GROOVE.buffered, trackOn(at(shelfBar(t), G.barMid), true)))],
  ['groove vs the page beside it · shelf to the bar', t => cr(trackOn(at(shelfBar(t), G.barMid), true), at(shelfBar(t), G.barMid + G.barFocus / 2 + .5))],
  ['for scale: white knob vs the page · today', t => cr(WHITE, at(today, G.knobTop))],
  ['for scale: white knob vs the track · today', t => cr(WHITE, trackOn(at(today, G.barMid), false))]
]);

/* Skip Intro: the pixel beside the grown face. Shade fixed (today): rings 2–6 at its sides. Shade grown with the face: rings 1–6. */
const skipGround = (page) => over(hex(S.SKIP.ground.ink), S.SKIP.ground.a, page);
const beside = (k, from, under) => over(BLACK, S.tightAlpha(k, from), under);
const slotUnder = h => shaded(S.shadeToday(h));
table('2a · Skip Intro over plain white video, controls hidden (its foot at 27 dp, no chrome shade)', [
  ["its shade's alpha beside the face · today (rings 2–6)", () => S.tightAlpha(S.TIGHT.k, 2)],
  ['face vs its shade · today', t => cr(ring(t), beside(S.TIGHT.k, 2, WHITE))],
  ['face vs the page past the shade (white)', t => cr(ring(t), WHITE)],
  ['face vs Skip Intro at rest · today', t => cr(ring(t), over(WHITE, S.SKIP.rest, skipGround(beside(S.TIGHT.k, 1, WHITE))))],
  ['least shade beside the face for 3 : 1', t => least(ring(t))],
  ['k chosen (the shade grows with the face)', t => S.SKIP_K[t]],
  ["its shade's alpha beside the face · chosen", t => S.tightAlpha(S.SKIP_K[t], 1)],
  ['face vs its shade · chosen', t => cr(ring(t), beside(S.SKIP_K[t], 1, WHITE))],
  ['face vs Skip Intro at rest · chosen', t => cr(ring(t), over(WHITE, S.SKIP.rest, skipGround(beside(S.SKIP_K[t], 1, WHITE))))],
  ['for scale: white face vs its shade · today', () => cr(WHITE, beside(S.TIGHT.k, 2, WHITE))]
]);
table('2b · Skip Intro over plain white video, controls up (its foot at 126 dp, over the chrome shade)', [
  ['face vs its shade · today', t => cr(ring(t), beside(S.TIGHT.k, 2, slotUnder(G.slotUp + G.skipH)))],
  ['face vs its shade · chosen, over the shelf to the bar', t => cr(ring(t), beside(S.SKIP_K[t], 1, at(shelfBar(t), G.slotUp + G.skipH)))]
]);

const card = page => over(hex(S.CARD.ground.ink), S.CARD.ground.a, page);
const cardOnWhite = card(beside(S.TIGHT.k, 1, WHITE));
table('2c · The Next-up card over plain white video (controls hidden)', [
  ['focused button vs the card (what is beside it)', t => cr(ring(t), cardOnWhite)],
  ['focused button vs the other button at rest', t => cr(ring(t), over(hex(S.CARD.btnRest.ink), S.CARD.btnRest.a, cardOnWhite))],
  ['label #0a0c13 on the face', t => cr(hex(S.INK), ring(t))],
  ['for scale: the card vs plain white video', () => cr(cardOnWhite, WHITE)]
]);

/* the shade as stops for a vertical gradient over the bottom 300 dp (dp above the foot → black alpha); linear between
   stops stays within 0.01 of the curve, and from the shelf's top down it is the flat value (or today's, where deeper) */
const HS = [300, 270, 240, 210, 180, 160, 140, 125, 117, 100, 77, 50, 25, 0];
out.push('\n### The shade as gradient stops (black alpha at h dp above the foot)\n\n| h | today | ' + TH.map(t => t + ' shelf').join(' | ') + ' | aurora deep | graphite deep |\n|---|---|' + TH.map(() => '---').join('|') + '|---|---|');
for (const h of HS) out.push('| ' + h + ' | ' + f2(today(h)) + ' | ' + TH.map(t => f2(shelfBar(t)(h))).join(' | ') + ' | ' + f2(shelfRest('aurora')(h)) + ' | ' + f2(shelfRest('graphite')(h)) + ' |');

console.log(out.join('\n'));
