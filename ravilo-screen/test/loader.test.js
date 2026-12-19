// DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-4, FR-6, FR-7, FR-8) — run by scripts/check-tizen-loader.sh.
// The loader's decisions are the pure `core` of wgt/loader.js; this file covers the cases the spec's Verification section lists.
'use strict';
const assert = require('assert');
const fs = require('fs');
const path = require('path');

const file = path.join(__dirname, '..', 'wgt', 'loader.js');
const source = fs.readFileSync(file, 'utf8');
const core = require(file);

const MIN = 60 * 1000;
const state = (o) => core.cleanState(o);
const build = (version, min = 1) => ({ version, min });
const manifest = (o = {}) => ({
  version: '1.90.0', loader_min: 1,
  files: [
    { path: 'index.html', size: 10, sha256: 'aa' }, { path: 'screen.css', size: 5, sha256: 'bb' }, { path: 'ravilo-screen.js', size: 99, sha256: 'cc' },
    { path: 'abort-polyfill.js', size: 3, sha256: 'dd' }, { path: 'regexp-u-shim.js', size: 4, sha256: 'ee' },
  ],
  ...o,
});
const ours = (m, extra = {}) => ({ ok: true, header: 'build', manifest: m, ...extra });

// ── packaging: the budget and the engine ─────────────────────────────────────
assert.ok(Buffer.byteLength(source) < 40 * 1024, 'FR-1: loader.js is under 40 KB');
assert.strictEqual(core.API, 1);
// Tizen 3.0 is Chromium 47: no arrow functions, let/const, classes or template literals in the loader.
const code = source.replace(/\/\/.*$/gm, '').replace(/\/\*[\s\S]*?\*\//g, '');
assert.ok(!/=>/.test(code), 'no arrow functions');
assert.ok(!/\b(let|const|class)\s/.test(code), 'no let/const/class');
assert.ok(!/`/.test(code), 'no template literals');

// ── FR-4: which build runs ────────────────────────────────────────────────────
assert.deepStrictEqual(core.choose(state(null), 1), { source: 'packed', version: null }, 'no cache runs the packed build');
assert.deepStrictEqual(core.choose(state({ active: build('1.90.0') }), 1), { source: 'cache', version: '1.90.0' }, 'an active build runs');
assert.deepStrictEqual(core.choose(state({ active: build('1.90.0'), bad: ['1.90.0'] }), 1), { source: 'packed', version: null }, 'a bad active build does not');
assert.deepStrictEqual(core.choose(state({ active: build('1.90.0', 2) }), 1), { source: 'packed', version: null }, 'loader_min above api does not');
assert.deepStrictEqual(core.choose(state({ active: build('1.90.0', 2) }), 2), { source: 'cache', version: '1.90.0' }, 'loader_min equal to api does');
// A pending build becomes active at this launch, before the choice.
const promoted = core.promote(state({ active: build('1.89.0'), pending: build('1.90.0') }));
assert.deepStrictEqual(promoted.active, build('1.90.0'));
assert.strictEqual(promoted.pending, null);
assert.deepStrictEqual(core.choose(promoted, 1), { source: 'cache', version: '1.90.0' });
assert.strictEqual(core.promote(state({ active: build('1.89.0'), pending: build('1.90.0'), bad: ['1.90.0'] })).active.version, '1.89.0', 'a pending build that is bad is not promoted');
assert.deepStrictEqual(core.promote(state({ active: build('1.89.0') })).active, build('1.89.0'), 'nothing pending keeps the active build');
// A record that is not the record's shape reads as empty.
for (const junk of [null, 'x', 7, [], { active: 'x' }, { active: { version: 1, min: 1 } }, { active: { version: '1', min: '1' } }]) {
  assert.deepStrictEqual(core.choose(state(junk), 1), { source: 'packed', version: null });
}

// ── FR-6: only https asks the server for code ────────────────────────────────
assert.ok(core.serverAllowed('https://tv.example'));
assert.ok(core.serverAllowed(' https://tv.example/ '));
assert.ok(!core.serverAllowed('http://tv.example'), 'a plain-HTTP server never sends code to a TV');
assert.ok(!core.serverAllowed('tv.example'));
assert.ok(!core.serverAllowed(null));
assert.ok(!core.serverAllowed('https://'));

// ── FR-6: the manifest's stops ───────────────────────────────────────────────
const none = state(null);
const download = core.judgeManifest(ours(manifest()), none, 1);
assert.strictEqual(download.action, 'download');
assert.strictEqual(download.version, '1.90.0');
assert.strictEqual(download.files.length, 5);
const stops = (answer, s, reason, api = 1) => {
  const r = core.judgeManifest(answer, s, api);
  assert.deepStrictEqual([r.action, r.reason], ['stop', reason]);
};
stops({ ok: false, header: null, manifest: null }, none, 'no-manifest');                                            // 404, an older server
stops(ours(manifest(), { header: null }), none, 'not-ours');                                                          // a captive portal's 200
stops(ours(manifest(), { header: 'other' }), none, 'not-ours');
stops(ours(null), none, 'malformed');
stops(ours({}), none, 'malformed');
stops(ours(manifest({ version: '' })), none, 'malformed');
stops(ours(manifest({ loader_min: '1' })), none, 'malformed');
stops(ours(manifest({ files: [] })), none, 'malformed');
stops(ours(manifest({ files: [{ path: '../x', size: 1, sha256: 'a' }, { path: 'index.html', size: 1, sha256: 'a' }] })), none, 'malformed');   // a path outside the build
stops(ours(manifest({ files: [{ path: 'screen.css', size: 1, sha256: 'a' }] })), none, 'malformed');                                           // no index.html
stops(ours(manifest()), state({ active: build('1.90.0') }), 'same');                                                  // the version equals the active one
stops(ours(manifest()), state({ pending: build('1.90.0') }), 'same');                                                 // already downloaded
stops(ours(manifest()), state({ bad: ['1.90.0'] }), 'bad');                                                           // marked bad
stops(ours(manifest({ loader_min: 2 })), none, 'loader-min');                                                         // above the loader's api
// A different version counts, not only a newer one: a server rolled back is followed back.
assert.strictEqual(core.judgeManifest(ours(manifest({ version: '1.80.0' })), state({ active: build('1.90.0') }), 1).action, 'download');
assert.strictEqual(core.judgeManifest(ours(manifest()), state({ active: build('1.89.0'), bad: ['1.88.0'] }), 1).action, 'download', 'the next different version is downloaded');

// ── FR-6: each file's size, and its hash where the engine has crypto.subtle ───
const entry = { path: 'ravilo-screen.js', size: 99, sha256: 'ABCDEF' };
assert.ok(core.fileOk(entry, 99, 'abcdef'), 'size and hash match (case does not matter)');
assert.ok(core.fileOk(entry, 99, null), 'no crypto.subtle: the size stands alone');
assert.ok(!core.fileOk(entry, 98, 'abcdef'), 'a wrong size fails');
assert.ok(!core.fileOk(entry, 99, '000000'), 'a wrong hash fails');
assert.ok(!core.fileOk(entry, 98, null), 'a wrong size fails without a hash too');

// ── FR-6: never during a play ────────────────────────────────────────────────
assert.ok(core.checkNow(false));
assert.ok(!core.checkNow(true));

// ── FR-7: when a pending build starts ────────────────────────────────────────
assert.ok(!core.reloadDue(29 * MIN, '1.90.0', false), '29 minutes hidden: no reload');
assert.ok(core.reloadDue(30 * MIN, '1.90.0', false), '30 minutes hidden: reload');
assert.ok(core.reloadDue(31 * MIN, '1.90.0', false), '31 minutes hidden: reload');
assert.ok(!core.reloadDue(31 * MIN, '1.90.0', true), 'a player open: never');
assert.ok(!core.reloadDue(31 * MIN, null, false), 'nothing pending: never');
assert.ok(!core.reloadDue(0, '1.90.0', false));

// ── FR-8: a build that fails to start is never run twice ─────────────────────
assert.strictEqual(core.verdict('cache', false, true, 100), 'bad', 'a throw before booted()');
assert.strictEqual(core.verdict('cache', false, false, 20000), 'bad', '20 s of silence');
assert.strictEqual(core.verdict('cache', false, false, 19999), 'wait');
assert.strictEqual(core.verdict('cache', true, true, 30000), 'ok', 'after booted() a throw is the build\'s own business');
assert.strictEqual(core.verdict('cache', true, false, 30000), 'ok');
assert.strictEqual(core.verdict('packed', false, true, 100), 'ok', 'the packed build is never marked');
assert.strictEqual(core.verdict('packed', false, false, 60000), 'ok');
const marked = core.markBad(state({ active: build('1.90.0'), pending: build('1.91.0') }), '1.90.0');
assert.deepStrictEqual(marked.bad, ['1.90.0']);
assert.strictEqual(marked.active, null, 'dropped from the active slot');
assert.deepStrictEqual(marked.pending, build('1.91.0'), 'the next different version stays pending');
assert.deepStrictEqual(core.choose(marked, 1), { source: 'packed', version: null }, 'the next launch runs the packed build');
assert.deepStrictEqual(core.markBad(marked, '1.90.0').bad, ['1.90.0'], 'marked once');
assert.strictEqual(core.markBad(state({ pending: build('1.91.0') }), '1.91.0').pending, null, 'a pending build that is bad is dropped');
// And it is not downloaded again; the next different version is.
stops(ours(manifest()), marked, 'bad');
assert.strictEqual(core.judgeManifest(ours(manifest({ version: '1.91.0' })), marked, 1).action, 'stop', 'already pending');
assert.strictEqual(core.judgeManifest(ours(manifest({ version: '1.92.0' })), marked, 1).action, 'download');

console.log('loader.test.js: ok');
