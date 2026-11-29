// DEB-6206 (DEB-4654 FR-13) — the `u` regex flag arrived in Chromium 50; Tizen 3.0's engine is 47. Kotlin/JS's
// kotlin.text.Regex always passes `u` (`new RegExp(pattern, "gu")`), so on a 3.0 set the bundle died on its first
// line with "Invalid flags supplied to RegExp constructor 'gu'" and the screen stayed black. The flags are built
// at runtime, so a transpiler cannot rewrite them. This file runs before ravilo-screen.js, probes once, and only
// where `u` throws replaces window.RegExp with a wrapper that drops `u` from the flags and calls the original.
//
// What dropping `u` costs: a pattern that needs it (`\u{…}`, `\p{…}`, a class over characters outside the BMP).
// Ravilo's patterns use none; their only non-ASCII characters are BMP letters, which match the same without it.
// `y` (sticky, Chromium 49) is not handled: scripts/check-tizen-abort.sh fails the build if the bundle passes it.
// Written as ES5: scripts/check-tizen-bundle.sh parses it at that floor, and check-tizen-abort.sh runs it in Node.
(function (global) {
  try {
    new global.RegExp('', 'u');
    return; // an engine with `u` (Tizen 5.0 and later) keeps its own RegExp
  } catch (e) {}

  var Native = global.RegExp;

  function RegExpWithoutU(pattern, flags) {
    return new Native(pattern, flags === undefined ? flags : String(flags).replace(/u/g, ''));
  }

  // The same prototype, so `instanceof RegExp` holds for both the wrapper and the original.
  RegExpWithoutU.prototype = Native.prototype;
  try { Native.prototype.constructor = RegExpWithoutU; } catch (e) {}

  // Static members ($1…$9, input, lastMatch, …). Accessors are copied as accessors so they stay live.
  var names = Object.getOwnPropertyNames(Native);
  for (var i = 0; i < names.length; i++) {
    var name = names[i];
    if (name === 'prototype' || name === 'length' || name === 'name') continue;
    try {
      Object.defineProperty(RegExpWithoutU, name, Object.getOwnPropertyDescriptor(Native, name));
    } catch (e) {}
  }

  global.RegExp = RegExpWithoutU;
})(this);
