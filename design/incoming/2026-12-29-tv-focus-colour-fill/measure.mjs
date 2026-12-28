// TV focus as a colour fill — every contrast pair the report states, computed from the same fo-data.js the
// pictures are drawn from (composited where a fill is translucent). No browser: the data file is loaded
// into a sandbox with the stand-in corpus stubbed, since no pair reads it.
//   node design/incoming/2026-12-29-tv-focus-colour-fill/measure.mjs
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';
const here = fileURLToPath(new URL('.', import.meta.url));
const box = { window: { RAVILO: { profiles: [{ name: 'Eyð', color: '#7b6ef0' }], castFor: () => [], grad: () => '' } } };
vm.runInNewContext(readFileSync(here + 'fo-data.js', 'utf8'), box);
const S = box.window.FO;

const hex = h => [1, 3, 5].map(i => parseInt(h.substr(i, 2), 16));
const toHex = a => '#' + a.map(v => ('0' + Math.round(v).toString(16)).slice(-2)).join('');
const lin = c => { c /= 255; return c <= .03928 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4); };
const L = h => { const r = hex(h); return .2126 * lin(r[0]) + .7152 * lin(r[1]) + .0722 * lin(r[2]); };
const cr = (a, b) => { const x = L(a), y = L(b); return Math.round((Math.max(x, y) + .05) / (Math.min(x, y) + .05) * 100) / 100; };
const over = (fg, a, bg) => toHex(hex(fg).map((v, i) => v * a + hex(bg)[i] * (1 - a)));
const ink = S.B.LABEL, NW = '#ebe7dd', WHITE_VIDEO = '#ffffff';
/* the player row sits ~130 px above the foot, where fo-round.css .pl-shade is rgba(4,5,8,≈.71) */
const SHADED = over('#040508', .71, WHITE_VIDEO);

const rows = {};
for (const k of Object.keys(S.THEMES)) {
  const c = S.THEMES[k], ring = S.fillOf(k, 'ring'), acc = c.accent, deep = S.B.DEEP[k];
  const sec = over(c.text, S.REST_PICK / 100, c.bg), tint = over(S.DANGER, S.B.DANGER_TINT_A, c.surface);
  rows[k] = {
    '— label on the fill —': '',
    'dark label on focusRing (lean)': cr(ink, ring),
    'dark label on accent': cr(ink, acc),
    'white label on accent': cr('#ffffff', acc),
    'white label on deep accent (alt.)': cr('#ffffff', deep),
    'second line (72 % dark) on focusRing': cr(over(ink, .72, ring), ring),
    'switch word (focusRing) on its #0a0c13 pill': cr(ring, ink),
    '— focus vs rest (focusRing fill) —': '',
    'vs secondary at rest (text 14 %)': cr(ring, sec),
    'vs surfaceVariant (chip, row, field, cell)': cr(ring, c.sv),
    'vs primary at rest (accentDim)': cr(ring, c.accentDim),
    'vs no fill (tab, icon, link, synopsis)': cr(ring, c.bg),
    'vs channel card (accent 28 % over card)': cr(ring, over(acc, .28, c.card)),
    'vs See all (card)': cr(ring, c.card),
    'vs logo plate #e8eaf0 (B)': cr(ring, S.B.PLATE.white),
    'vs logo plate #7e818c (kept)': cr(ring, S.PLATE_REST),
    'logo ink #1b1e2b on plate #e8eaf0': cr(S.PLATE_LOGO, S.B.PLATE.white),
    '— focus vs page —': '',
    'focusRing vs page': cr(ring, c.bg),
    'focusRing vs dialog surface': cr(ring, c.surface),
    '— selected —': '',
    'focusRing vs selected (accentDim) — lean': cr(ring, c.accentDim),
    'accent vs selected (accentDim) — brief': cr(acc, c.accentDim),
    'accent vs selected neutral (surfaceVariant)': cr(acc, c.sv),
    'onAccentDim on accentDim (selected label)': cr(c.onAccentDim, c.accentDim),
    'accent ✓ on surfaceVariant (neutral selected)': cr(acc, c.sv),
    '— destructive —': '',
    '#ff6b6b vs red tint rest (lean)': cr(S.B.DANGER_FOCUS, tint),
    '#ffa29c label on red tint': cr(S.B.DANGER_INK_TINT, tint),
    'red tint vs dialog surface (rest boundary)': cr(tint, c.surface),
    'dark label on #ff6b6b': cr(ink, S.B.DANGER_FOCUS),
    '#ff6b6b vs #e0393a (bright)': cr(S.B.DANGER_FOCUS, S.DANGER),
    'focusRing vs #e0393a (accent answer)': cr(ring, S.DANGER),
    '— player —': '',
    'focusRing vs plain white video, no shade': cr(ring, WHITE_VIDEO),
    'focusRing vs the row\'s page over white video (.pl-shade, ≈ .71 there)': cr(ring, SHADED),
    'focusRing vs a player button at rest, over white video': cr(ring, over('#0a0c13', .55, SHADED)),
    'white face vs a player button at rest, over white video': cr('#ffffff', over('#0a0c13', .55, SHADED)),
    'title blue #5b8def: dark label': cr(ink, S.B.TITLE),
    'title blue vs white video': cr(S.B.TITLE, WHITE_VIDEO),
    '— pictures (answer e, unchanged) —': '',
    'ring line vs near-white poster': cr(ring, NW),
    'ring line vs page': cr(ring, c.bg)
  };
}
const keys = Object.keys(rows.aurora), th = Object.keys(rows);
console.log('| Pair | ' + th.join(' | ') + ' |\n|---|' + th.map(() => '---').join('|') + '|');
for (const k of keys) console.log('| ' + k + ' | ' + th.map(t => rows[t][k] === '' ? '' : rows[t][k].toFixed(2)).join(' | ') + ' |');
