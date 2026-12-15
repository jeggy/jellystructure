// Loads ReceiverAbr's FACTORY string from the Kotlin source and checks the 2026-10-09 fix with a fake Shaka manager.
const fs = require('fs');
const src = fs.readFileSync(process.argv[2], 'utf8');
const body = src.split('private const val FACTORY = """')[1].split('"""')[0];
const criteria = src.split('private const val CRITERIA = """')[1].split('"""')[0];
let interval = null;
global.setInterval = (f) => { interval = f; return 1; }; global.clearInterval = () => { interval = null; };
let buffered = { start: 0, end: 0 }, now = 0;
const el = { get currentTime() { return now; }, buffered: { length: 1, start: () => buffered.start, end: () => buffered.end } };
global.document = { querySelector: () => null };
let estimate = 5_000_000;
class Simple { getBandwidthEstimate() { return estimate; } init(cb) { this.cb = cb; } setVariants(v) {} setMediaElement(e) {} chooseVariant() { return null; } enable() {} disable() {} stop() {} release() {} }
global.shaka = { abr: { SimpleAbrManager: Simple } };
const notes = []; const switched = [];
const decide = (bands, cur, aheadMs, last) => (aheadMs < 20000 ? 12192000 : -1);   // always wants to step down when < 20 s
// DEB-5927 (FR-7): the estimate clause and the stall cap, with the pure rules of LadderRules stubbed the way ReceiverAbr hands them over.
const none = () => -1;
const estimateDown = (bands, cur, est, aheadMs) => { if (aheadMs >= 20000 || cur <= est * 0.8) return -1; const s = bands.slice().sort((a, b) => a - b); const p = s.filter((x) => x <= est * 0.8).pop() ?? s[0]; return p < cur ? p : -1; };
const stallCap = (bands, cur) => { const b = bands.filter((x) => x < cur).sort((a, b) => a - b); return b.length ? b[b.length - 1] : -1; };
const old = [{ bandwidth: 30192000 }, { bandwidth: 12192000 }];
Simple.prototype.chooseVariant = function () { return old[0]; };
const factory = eval(body)(decide, none, none, 120000, 10000, {}, (n) => notes.push(n));
const w = factory();
w.init((v) => switched.push(v)); w.setMediaElement(el); w.setVariants(old); w.enable();
buffered = { start: 0, end: 30 }; now = 0;
w.chooseVariant();                          // the first manifest plays its top variant: cur = old[0]
interval && interval();                     // 30 s ahead: last = 30000, no step
// --- restream: Shaka stops, loads a new manifest; buffer is empty (0 ms) before anything arrives
w.stop();
const fresh = [{ bandwidth: 30192000 }, { bandwidth: 12192000 }];
w.init((v) => switched.push(v)); w.setMediaElement(el); w.setVariants(fresh); w.enable();
buffered = { start: 0, end: 0 }; now = 0;
interval && interval();
let ok = true;
if (switched.some((v) => old.includes(v))) { console.log('FAIL: switched to a variant of the previous manifest'); ok = false; }
if (switched.length) { console.log('FAIL: switched at 0 ms buffered right after a load', switched.length); ok = false; }
// --- a genuinely falling buffer on the current manifest still steps down
// simulate the real chooseVariant path being wrapped: set cur through the wrapper again
const factory2 = eval(body)(decide, none, none, 120000, 10000, {}, (n) => notes.push(n)); const w2 = factory2();
const vs = [{ bandwidth: 30192000 }, { bandwidth: 12192000 }];
let picked = []; w2.init((v) => picked.push(v)); w2.setMediaElement(el); w2.setVariants(vs); w2.enable();
Simple.prototype.chooseVariant = function () { return vs[0]; };
buffered = { start: 0, end: 30 }; now = 0; w2.chooseVariant();           // 30 s ahead: no step (decide says -1 ≥ 20 s)
picked = []; interval && interval();                                        // records last = 30000
buffered = { start: 0, end: 15 };  interval && interval();                 // 15 s and falling → step down
if (!(picked.length === 1 && picked[0] === vs[1])) { console.log('FAIL: a falling buffer did not step down', picked); ok = false; }
// --- DEB-5927 (FR-7): a buffer pinned at 0.4 s is not falling, but the estimate x 0.8 is under the rung playing: step down.
{
  const hooks = {}; const n3 = [];
  const f3 = eval(body)((b, c, a, l) => -1, estimateDown, stallCap, 120000, 10000, hooks, (n) => n3.push(n)); const w3 = f3();
  const vs3 = [{ bandwidth: 3189074 }, { bandwidth: 2440000 }, { bandwidth: 1160000 }, { bandwidth: 700000 }];
  Simple.prototype.chooseVariant = function () { return vs3[0]; };
  const got = []; w3.init((v) => got.push(v)); w3.setMediaElement(el); w3.setVariants(vs3); w3.enable();
  buffered = { start: 0, end: 0.4 }; now = 0; estimate = 800000; w3.chooseVariant();
  interval && interval(); interval && interval();
  if (!(got.length === 1 && got[0] === vs3[3])) { console.log('FAIL: a pinned buffer with a low estimate did not step down to the rung under the line', got.map((v) => v.bandwidth)); ok = false; }
  // a fast path with the same pinned buffer stays where it is
  const w4 = eval(body)(none, estimateDown, stallCap, 120000, 10000, {}, () => {})(); const got4 = [];
  w4.init((v) => got4.push(v)); w4.setMediaElement(el); w4.setVariants(vs3); w4.enable(); estimate = 9_000_000; w4.chooseVariant();
  interval && interval(); interval && interval();
  if (got4.length) { console.log('FAIL: stepped down on a fast estimate', got4.length); ok = false; }
  // --- a stall caps one rung down at once, and a second stall inside the gap does nothing
  const hooks5 = {}; const w5 = eval(body)(none, none, stallCap, 120000, 10000, hooks5, () => {})(); const got5 = [];
  w5.init((v) => got5.push(v)); w5.setMediaElement(el); w5.setVariants(vs3); w5.enable(); w5.chooseVariant();
  hooks5.stall(); hooks5.stall();
  if (!(got5.length === 1 && got5[0] === vs3[1])) { console.log('FAIL: a stall did not cap exactly one rung down', got5.map((v) => v.bandwidth)); ok = false; }
  // --- the cap holds Shaka's own next pick below the rung it left
  const back = w5.chooseVariant();
  if (back !== vs3[0] && back.bandwidth > vs3[1].bandwidth) { console.log('FAIL: Shaka climbed above the stall cap', back.bandwidth); ok = false; }
  // --- the hook is let go with the wrapper
  w5.stop(); if (hooks5.stall) { console.log('FAIL: the stall hook outlived its wrapper'); ok = false; }
}
// --- DEB-6574 (FR-7): Shaka reuses a manager across loads (stop(), then init() again). The stall hook must be bound again, or a
// restreamed play (QA's 1.5 Mb/s leg) never caps on a stall.
{
  const hooks6 = {}; const n6 = []; const vs6 = [{ bandwidth: 2442000 }, { bandwidth: 1092000 }, { bandwidth: 642000 }];
  Simple.prototype.chooseVariant = function () { return vs6[0]; };
  const w6 = eval(body)(none, none, stallCap, 120000, 10000, hooks6, (n) => n6.push(n))(); const got6 = [];
  w6.init((v) => got6.push(v)); w6.setMediaElement(el); w6.setVariants(vs6); w6.enable(); w6.chooseVariant();
  w6.stop();                                                   // the unload of the first load
  w6.init((v) => got6.push(v)); w6.setMediaElement(el); w6.setVariants(vs6); w6.enable(); w6.chooseVariant();   // the restream
  buffered = { start: 0, end: 0.3 }; now = 0;
  if (typeof hooks6.stall !== 'function') { console.log('FAIL: no stall hook after the manager was reused'); ok = false; }
  else {
    hooks6.stall();
    if (!(got6.length === 1 && got6[0] === vs6[1])) { console.log('FAIL: a stall after a reload did not cap one rung down', got6.map((v) => v.bandwidth)); ok = false; }
    if (!n6.some((n) => n.startsWith('309 abr: step down 2442000 -> 1092000 (stall'))) { console.log('FAIL: no step-down line for the stall'); ok = false; }
  }
}
// --- DEB-6574: when a gate is shut the wrapper says which one (once, not every tick), so a play that never steps down is readable.
{
  const n7 = []; const vs7 = [{ bandwidth: 2442000 }, { bandwidth: 1092000 }];
  const hooks7 = {}; const w7 = eval(body)(none, none, stallCap, 120000, 10000, hooks7, (n) => n7.push(n))();
  w7.init(() => {}); w7.setMediaElement(el); w7.setVariants(vs7); w7.enable();       // enabled, but chooseVariant never ran: no current variant
  buffered = { start: 0, end: 3 }; now = 0;
  interval && interval(); interval && interval(); hooks7.stall();
  const said = n7.filter((n) => n.startsWith('309 abr: not acting (no current variant)'));
  if (said.length !== 1) { console.log('FAIL: a shut gate was said', said.length, 'times, not once:', n7.join(' / ')); ok = false; }
}
// --- DEB-6574 (second piece): a manager that is built and given variants but never enabled (QA's device: no tick line, no step down).
// The rules do not wait for enable(): the timer runs from init, so the estimate clause and a stall cap still act, and each call is said once.
{
  const n8 = []; const hooks8 = {}; const vs8 = [{ bandwidth: 2442000 }, { bandwidth: 1092000 }, { bandwidth: 642000 }];
  Simple.prototype.chooseVariant = function () { return vs8[0]; };
  const w8 = eval(body)((b, c, a, l) => -1, estimateDown, stallCap, 120000, 10000, hooks8, (n) => n8.push(n))(); const got8 = [];
  w8.init((v) => got8.push(v)); w8.setMediaElement(el); w8.setVariants(vs8); w8.chooseVariant();       // no enable()
  buffered = { start: 0, end: 3 }; now = 0; estimate = 400000;
  interval && interval(); interval && interval();
  if (!(got8.length === 1 && got8[0] === vs8[2])) { console.log('FAIL: a never-enabled manager did not step down on the estimate', got8.map((v) => v.bandwidth)); ok = false; }
  for (const want of ['call init', 'call setMediaElement', 'call setVariants count=3', 'call chooseVariant bandwidth=2442000', 'call tick']) {
    if (!n8.some((n) => n.startsWith('309 abr: ' + want))) { console.log('FAIL: no line for', want, '|', n8.join(' / ')); ok = false; }
  }
  if (n8.some((n) => n.startsWith('309 abr: call enable'))) { console.log('FAIL: said enable, which was never called'); ok = false; }
  w8.stop(); if (!n8.some((n) => n.startsWith('309 abr: call stop'))) { console.log('FAIL: no line for stop'); ok = false; }
  // each call once: a second chooseVariant adds no line
  const before = n8.length; w8.init(() => {}); w8.chooseVariant(); w8.chooseVariant();
  if (n8.slice(before).filter((n) => n.startsWith('309 abr: call chooseVariant')).length !== 1) { console.log('FAIL: chooseVariant was said more than once per cycle'); ok = false; }
  estimate = 5_000_000;
}
// --- DEB-6574 (third piece), from the DEB-6723 device run: Shaka calls stop() and then enable() on the OLD manager when a load reconfigures it
// (QA's 12:23:03 lines). A stopped wrapper must not start a timer again: it ticked for 2 minutes with no variants and no switch callback.
{
  const nA = []; const vsA = [{ bandwidth: 1092000 }, { bandwidth: 642000 }]; let ticks = 0;
  const wA = eval(body)(none, none, stallCap, 120000, 10000, {}, (n) => nA.push(n))();
  Simple.prototype.chooseVariant = function () { return vsA[0]; };
  wA.init(() => {}); wA.setMediaElement(el); wA.setVariants(vsA); wA.chooseVariant(); wA.enable();
  wA.stop(); interval = null; wA.enable();
  if (interval) { console.log('FAIL: a stopped wrapper started its timer again on enable()'); ok = false; }
}
// --- DEB-6574 (third piece): a stall that caps nothing says why, with the list it saw (two variants at the same bandwidth: no rung below).
{
  const nB = []; const hooksB = {}; const vsB = [{ bandwidth: 12192000 }, { bandwidth: 12192000 }];
  Simple.prototype.chooseVariant = function () { return vsB[0]; };
  const wB = eval(body)(none, none, stallCap, 120000, 10000, hooksB, (n) => nB.push(n))();
  wB.init(() => {}); wB.setMediaElement(el); wB.setVariants(vsB); wB.chooseVariant(); wB.enable();
  hooksB.stall();
  if (!nB.some((n) => n.startsWith('309 abr: not acting (no rung below 12192000) on stall bands=[12192000,12192000]'))) { console.log('FAIL: a stall that capped nothing was silent:', nB.join(' / ')); ok = false; }
}
// --- DEB-6574 (third piece): while the buffer is under 20 s the wrapper says what the estimate clause is looking at.
{
  const nC = []; const vsC = [{ bandwidth: 12192000 }, { bandwidth: 6192000 }];
  Simple.prototype.chooseVariant = function () { return vsC[0]; };
  const wC = eval(body)(none, estimateDown, stallCap, 120000, 10000, {}, (n) => nC.push(n))();
  wC.init(() => {}); wC.setMediaElement(el); wC.setVariants(vsC); wC.chooseVariant(); wC.enable();
  buffered = { start: 0, end: 9 }; now = 0; estimate = 82_000_000;
  interval && interval();
  if (!nC.some((n) => /^309 abr: watching ahead=9000 ms estimate=82000000 cur=12192000 bands=\[12192000,6192000\] clause=-1$/.test(n))) { console.log('FAIL: no watching line:', nC.join(' / ')); ok = false; }
  estimate = 5_000_000;
}
// --- DEB-6574 (fourth piece): each distinct variant list is said once with what tells the variants apart (DEB-7022: 4, then 2).
{
  const nD = [];
  const mkv = (bw, h, codecs) => ({ bandwidth: bw, video: { width: h * 16 / 9 | 0, height: h, codecs }, audio: { codecs: 'mp4a.40.2', channelsCount: 2 }, language: 'en' });
  const all = [mkv(12192000, 1080, 'hvc1.1.6.L123.B0'), mkv(6192000, 720, 'hvc1.1.6.L120.B0'), mkv(1092000, 360, 'hvc1.1.6.L93.B0'), mkv(642000, 240, 'hvc1.1.6.L90.B0')];
  Simple.prototype.chooseVariant = function () { return all[1]; };
  const wD = eval(body)(none, none, stallCap, 120000, 10000, {}, (n) => nD.push(n))();
  wD.init(() => {}); wD.setVariants(all); wD.setVariants(all); wD.setVariants([all[0], all[2]]);
  const said = nD.filter((n) => n.startsWith('309 abr: variants count='));
  if (said.length !== 2 || said[0] !== '309 abr: variants count=4 [12192000/1920x1080/hvc1.1.6.L123.B0/a:mp4a.40.2:2:en 6192000/1280x720/hvc1.1.6.L120.B0/a:mp4a.40.2:2:en 1092000/640x360/hvc1.1.6.L93.B0/a:mp4a.40.2:2:en 642000/426x240/hvc1.1.6.L90.B0/a:mp4a.40.2:2:en]' || !said[1].startsWith('309 abr: variants count=2 [12192000/')) {
    console.log('FAIL: variant lists were not said once each with their detail:', said.join(' // ')); ok = false;
  }
}
// --- DEB-6574 (fifth piece): a variant that leaves the list is said once, with whether Shaka disabled it (disabledUntilTime) or not.
{
  const nE = []; const mk = (bw) => ({ bandwidth: bw, video: { width: 1, height: 1, codecs: 'c' }, audio: { codecs: 'a', channelsCount: 2 }, language: 'en' });
  const a = mk(12192000), b = mk(6192000), c = mk(2442000), d = mk(1092000);
  c.decodingInfos = [{ supported: true, smooth: false, powerEfficient: true }, { supported: true, smooth: true }];
  Simple.prototype.chooseVariant = function () { return b; };
  const wE = eval(body)(none, none, stallCap, 120000, 10000, {}, (n) => nE.push(n))();
  wE.init(() => {}); wE.setVariants([a, b, c, d]);
  b.disabledUntilTime = Date.now() / 1000 + 25;
  wE.setVariants([a, c, d]); wE.setVariants([a, c, d]); wE.setVariants([a, d]);
  const gone = nE.filter((n) => n.startsWith('309 abr: variants gone'));
  if (gone.length !== 2 || !/^309 abr: variants gone \[6192000:disabled 2[0-9]s:di=none\]$/.test(gone[0]) || !/^309 abr: variants gone \[6192000:disabled 2[0-9]s:di=none 2442000:not disabled:di=s1m0p1,s1m1p\?\]$/.test(gone[1])) {
    console.log('FAIL: dropped variants were not said once each with their state:', gone.join(' // ')); ok = false;
  }
}
// --- DEB-7940: the Shaka version line, and decodingInfos on a variants line only when Shaka put them there.
{
  const nF = []; const f = { bandwidth: 1092000, video: { width: 640, height: 360, codecs: 'c' }, audio: { codecs: 'a', channelsCount: 2 }, language: 'en', decodingInfos: [{ supported: true, smooth: false, powerEfficient: false }] };
  Simple.prototype.chooseVariant = function () { return f; };
  global.shaka.Player = { version: 'v4.7.0-test' };
  const wF = eval(body)(none, none, stallCap, 120000, 10000, {}, (n) => nF.push(n))(); wF.init(() => {}); wF.setVariants([f]);
  if (!nF.includes('309 abr: shaka version=v4.7.0-test config=unreachable-from-manager')) { console.log('FAIL: no shaka version line:', nF.join(' / ')); ok = false; }
  if (!nF.some((n) => n.endsWith('/di:s1m0p0]'))) { console.log('FAIL: no decodingInfo on the variants line:', nF.join(' / ')); ok = false; }
  delete global.shaka.Player;
  const nG = []; eval(body)(none, none, stallCap, 120000, 10000, {}, (n) => nG.push(n))();
  if (!nG.includes('309 abr: shaka version=unknown config=unreachable-from-manager')) { console.log('FAIL: no unknown version line:', nG.join(' / ')); ok = false; }
}
// --- DEB-8547 (DEB-4541, FR-7): on a TS master RELOAD's AdaptationSet keeps only the rungs whose mime type equals the loaded start rung's,
// and a rung not loaded yet carries Shaka's guessed one. The criteria wrapper puts the others back (scripts/receiver/ts-ladder-measure.mjs
// measures the same thing in a real Shaka); stand-ins below apply the same rules as Shaka's own AdaptationSet.
{
  const split = (c) => (c || '').split(',').map((x) => x.trim()).filter(Boolean), base = (c) => c.split('.')[0];
  const cmp = (a, b) => a.mimeType === b.mimeType && split(a.codecs).map(base).sort().join() === split(b.codecs).map(base).sort().join();
  class AdaptationSet {
    constructor(root, cands, compareCodecs = true) { this.root = root; this.set = new Set([root]); for (const c of cands) if (AdaptationSet.areAdaptable(root, c, compareCodecs)) this.set.add(c); }
    values() { return this.set.values(); }
    static areAdaptable(a, b, compareCodecs) {
      if (a.language !== b.language || !!a.audio !== !!b.audio || !!a.video !== !!b.video) return false;
      if (a.audio && a.audio.channelsCount !== b.audio.channelsCount) return false;
      return !compareCodecs || ((!a.video || cmp(a.video, b.video)) && (!a.audio || cmp(a.audio, b.audio)));
    }
  }
  class Stock { configure() {} getConfiguration() { return null; } create(vs) { return new AdaptationSet(vs[0], vs, true); } }
  let made = 0;
  class Player { constructor() { made++; } getConfiguration() { return { adaptationSetCriteriaFactory: () => new Stock() }; } destroy() { return Promise.resolve(); } }
  const prior = global.shaka;
  // DEB-8768: CAF's Shaka 4.15.56 exports no AdaptationSet and no MimeUtils; the criteria wrapper must work without them (the stock
  // criteria here still use their own, the way Shaka's internals do).
  global.shaka = { abr: prior.abr, Player };
  const audio = { mimeType: 'video/mp2t', codecs: 'mp4a.40.2', channelsCount: 2 };
  const mkr = (bw, mimeType, codecs) => ({ bandwidth: bw, video: { mimeType, codecs }, audio, language: 'en' });
  const start = mkr(6192000, 'video/mp2t', 'hvc1.2.4.L93.B0');
  const rest = [mkr(30192000, 'video/mp4', 'hvc1.2.4.L153.B0'), mkr(12192000, 'video/mp4', 'hvc1.2.4.L123.B0'), mkr(2442000, 'video/mp4', 'hvc1.2.4.L90.B0')];
  const other = mkr(1000000, 'video/mp4', 'avc1.640028'), mono = { ...mkr(900000, 'video/mp4', 'hvc1.2.4.L90.B0'), language: 'fo' };
  const nC = []; const state = {};
  const factory = eval(criteria)((n) => nC.push(n), state);
  const c = factory();
  const got = [...c.create([start, ...rest, other, mono]).values()].map((v) => v.bandwidth);
  if (got.join() !== '6192000,30192000,12192000,2442000') { console.log('FAIL: the TS ladder was not kept, or a rung of another codec/language was let in:', got.join()); ok = false; }
  if (!nC.some((n) => n.startsWith('309 abr: kept 3 rung(s)'))) { console.log('FAIL: no line said the rungs were kept:', nC.join(' / ')); ok = false; }
  eval(criteria)(() => {}, state); factory();
  if (made !== 1) { console.log('FAIL: the stock criteria were read from a throwaway player more than once per page:', made); ok = false; }
  // a list that was whole stays whole (no new set)
  const whole = [start, mkr(2442000, 'video/mp2t', 'hvc1.2.4.L90.B0')];
  if ([...factory().create(whole).values()].length !== 2) { console.log('FAIL: a whole list lost a rung'); ok = false; }
  // no Player to read the stock criteria from: the wrapper's own grouping keeps the ladder, drops other codecs/languages, says so
  global.shaka = { abr: prior.abr };
  const nH = []; const own = eval(criteria)((n) => nH.push(n), {})();
  own.configure({ language: 'en' });
  const gotH = [...own.create([start, ...rest, other, mono]).values()].map((v) => v.bandwidth);
  if (gotH.join() !== '6192000,30192000,12192000,2442000') { console.log('FAIL: without a stock the ladder was not kept as one set:', gotH.join()); ok = false; }
  if (!nH.some((n) => n.startsWith('309 abr: kept 3 rung(s)'))) { console.log('FAIL: no kept line without a stock:', nH.join(' / ')); ok = false; }
  // no shaka at all: null, and it says so
  delete global.shaka;
  const nI = []; if (eval(criteria)((n) => nI.push(n), {}) !== null || !nI.length) { console.log('FAIL: no shaka must give null and say so'); ok = false; }
  global.shaka = prior;
}
console.log(ok ? 'PASS' : 'FAILED', '|', notes.filter(n => n.includes('step')).join(' / '));
process.exit(ok ? 0 : 1);
