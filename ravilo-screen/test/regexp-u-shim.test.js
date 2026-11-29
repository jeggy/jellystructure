// DEB-6206 (DEB-4654 FR-13) — run by scripts/check-tizen-abort.sh. Loads the shim into a context whose RegExp throws on
// the `u` flag, as Chromium 47 does, and into one whose RegExp accepts it.
'use strict';
const assert = require('assert');
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const source = fs.readFileSync(path.join(__dirname, '..', 'wgt', 'regexp-u-shim.js'), 'utf8');

// A context whose RegExp is a stand-in that throws on `u` exactly as Chromium 47 words it.
function chromium47() {
  const context = vm.createContext({});
  vm.runInContext(`
    var Real = RegExp;
    var seen = [];
    function Old(pattern, flags) {
      seen.push(flags);
      if (flags !== undefined && String(flags).indexOf('u') >= 0) {
        throw new SyntaxError("Invalid flags supplied to RegExp constructor '" + flags + "'");
      }
      return new Real(pattern, flags);
    }
    Old.prototype = Real.prototype;
    Old.custom = 5;
    var hits = 0;
    Object.defineProperty(Old, 'live', { get: function () { return ++hits; }, configurable: true });
    RegExp = Old;
  `, context);
  return context;
}

function run(context) {
  vm.runInContext(source, context);
}

// Without the shim the stand-in really does throw, so the cases below prove something.
{
  const c = chromium47();
  assert.throws(() => vm.runInContext('new RegExp("a", "gu")', c), /Invalid flags/);
}

// "gu", "gui", "u" and "ui" each lose only the `u`; the original sees the stripped flags.
for (const [given, kept] of [['gu', 'g'], ['gui', 'gi'], ['u', ''], ['ui', 'i']]) {
  const c = chromium47();
  run(c);
  const flags = vm.runInContext(`new RegExp("a+", ${JSON.stringify(given)}).flags`, c);
  assert.strictEqual(flags, kept, `"${given}" should keep "${kept}"`);
  assert.strictEqual(vm.runInContext('seen[seen.length - 1]', c), kept);
}

// The wrapper still builds a working expression, with and without `new` or flags, and from another expression.
{
  const c = chromium47();
  run(c);
  assert.strictEqual(vm.runInContext('"xAAy".replace(new RegExp("a+", "gui"), "-")', c), 'x-y');
  assert.strictEqual(vm.runInContext('RegExp("b", "g").global', c), true);
  assert.strictEqual(vm.runInContext('new RegExp("b").source', c), 'b');
  assert.strictEqual(vm.runInContext('new RegExp(/c/gi).flags', c), 'gi');
}

// instanceof holds for the wrapper, for a literal and for the original, and the prototype is shared.
{
  const c = chromium47();
  run(c);
  assert.strictEqual(vm.runInContext('new RegExp("a", "gu") instanceof RegExp', c), true);
  assert.strictEqual(vm.runInContext('/a/g instanceof RegExp', c), true);
  assert.strictEqual(vm.runInContext('new Real("a") instanceof RegExp', c), true);
  assert.strictEqual(vm.runInContext('RegExp.prototype === Real.prototype', c), true);
  assert.strictEqual(vm.runInContext('RegExp !== Real', c), true);
}

// Static members are copied.
{
  const c = chromium47();
  run(c);
  assert.strictEqual(vm.runInContext('RegExp.custom', c), 5);
  // An accessor stays an accessor: each read runs the getter.
  assert.strictEqual(vm.runInContext('RegExp.live + "," + RegExp.live', c), '1,2');
}

// An engine that accepts `u` keeps its own RegExp, untouched.
{
  const c = vm.createContext({});
  const before = vm.runInContext('RegExp', c);
  run(c);
  assert.strictEqual(vm.runInContext('RegExp', c), before);
  assert.strictEqual(vm.runInContext('new RegExp("a", "gu").flags', c), 'gu');
}

console.log('regexp-u-shim: drops only `u` where it throws, keeps instanceof and statics, does nothing where `u` works');
