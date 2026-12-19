// DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-1, FR-3..FR-8) — the Samsung package's loader.
//
// loader.html is the packaged document (config.xml's <content src>). This script chooses a build, puts that build's markup, CSS and scripts
// into the document and runs them, and exposes window.raviloLoader to the build. It runs on Tizen 3.0 (Chromium 47): plain ES5, no strings of
// its own and no DTOs. The build is index.html + screen.css + ravilo-screen.js + the two shims, either the cached copy of what the server
// serves (/screen/**) or the packed copy beside this file.
//
// Everything that DECIDES is a pure function in `core` below (the FR-4 choice, FR-6's stops and file checks, FR-7's reload rule, FR-8's
// verdict); ravilo-screen/test/loader.test.js loads this file under node and covers them. The rest is a thin shell around them.
(function () {
  'use strict';

  var API = 1;                          // FR-3 — the loader's API level
  var WATCHDOG_MS = 20000;              // FR-8 — a build that has not called booted() by now is bad
  var BACKGROUND_MS = 30 * 60 * 1000;   // FR-7 — hidden at least this long, with a pending build and no player: reload
  var MANIFEST_MS = 10000;              // FR-6 — the manifest's deadline
  var RECORD_KEY = 'ravilo.loader';
  var SERVER_KEY = 'ravilo.screen.serverUrl';
  var PATH_OK = /^[A-Za-z0-9][A-Za-z0-9._-]*$/;

  var core = {
    API: API,
    WATCHDOG_MS: WATCHDOG_MS,
    BACKGROUND_MS: BACKGROUND_MS,

    /** The record's shape: { active: {version, min}|null, pending: {version, min}|null, bad: [version…] }. Anything else reads as empty. */
    cleanState: function (raw) {
      var s = { active: null, pending: null, bad: [] };
      if (!raw || typeof raw !== 'object') return s;
      function build(b) {
        return b && typeof b.version === 'string' && b.version && typeof b.min === 'number' ? { version: b.version, min: b.min } : null;
      }
      s.active = build(raw.active);
      s.pending = build(raw.pending);
      if (raw.bad && raw.bad.length) for (var i = 0; i < raw.bad.length; i++) if (typeof raw.bad[i] === 'string') s.bad.push(raw.bad[i]);
      return s;
    },

    /** FR-4 — a pending build becomes active at this launch, before the choice (a pending build that is bad is dropped). */
    promote: function (state) {
      var s = core.cleanState(state);
      if (s.pending && s.bad.indexOf(s.pending.version) < 0) s.active = s.pending;
      s.pending = null;
      return s;
    },

    /** FR-4 — the active cached build when there is one, it is not marked bad and its loader_min ≤ api; otherwise the packed build. No network. */
    choose: function (state, api) {
      var a = state && state.active;
      if (a && state.bad.indexOf(a.version) < 0 && a.min <= api) return { source: 'cache', version: a.version };
      return { source: 'packed', version: null };
    },

    /** FR-6 — only an https:// server is ever asked for code. */
    serverAllowed: function (url) {
      return typeof url === 'string' && /^https:\/\/[^\/\s]/i.test(url.trim());
    },

    /**
     * FR-6 — what to do with a manifest answer. `answer` is { ok, header, manifest }: ok = HTTP 200, header = X-Ravilo-Screen's value,
     * manifest = the parsed body or null. Returns { action: 'stop', reason } or { action: 'download', version, min, files }.
     */
    judgeManifest: function (answer, state, api) {
      if (!answer || !answer.ok) return { action: 'stop', reason: 'no-manifest' };
      if (answer.header !== 'build') return { action: 'stop', reason: 'not-ours' };
      var m = answer.manifest;
      if (!m || typeof m.version !== 'string' || !m.version || typeof m.loader_min !== 'number' || !m.files || !m.files.length) {
        return { action: 'stop', reason: 'malformed' };
      }
      var hasIndex = false;
      for (var i = 0; i < m.files.length; i++) {
        var f = m.files[i];
        if (!f || typeof f.path !== 'string' || !PATH_OK.test(f.path) || typeof f.size !== 'number' || f.size < 0 || typeof f.sha256 !== 'string') {
          return { action: 'stop', reason: 'malformed' };
        }
        if (f.path === 'index.html') hasIndex = true;
      }
      if (!hasIndex) return { action: 'stop', reason: 'malformed' };
      if (m.loader_min > api) return { action: 'stop', reason: 'loader-min' };
      if (state.bad.indexOf(m.version) >= 0) return { action: 'stop', reason: 'bad' };
      if (state.active && state.active.version === m.version) return { action: 'stop', reason: 'same' };
      if (state.pending && state.pending.version === m.version) return { action: 'stop', reason: 'same' };
      return { action: 'download', version: m.version, min: m.loader_min, files: m.files };
    },

    /** FR-6 — a downloaded file must match its size, and its sha256 where the engine has crypto.subtle (hex === null when it has not). */
    fileOk: function (entry, byteLength, hex) {
      if (byteLength !== entry.size) return false;
      return hex === null || String(hex).toLowerCase() === String(entry.sha256).toLowerCase();
    },

    /** FR-6 — a call due while a player is open waits; the build calls again when the player closes. */
    checkNow: function (playerOpen) {
      return !playerOpen;
    },

    /** FR-7 — the app became visible after `hiddenMs`: reload to the pending build only after 30 minutes or more, with one waiting and no player. */
    reloadDue: function (hiddenMs, pending, playerOpen) {
      return pending != null && !playerOpen && hiddenMs >= BACKGROUND_MS;
    },

    /** FR-8 — the running build is bad when it threw before booted(), or has been silent for 20 s. The packed build is never bad. */
    verdict: function (source, booted, threw, elapsedMs) {
      if (source !== 'cache' || booted) return 'ok';
      return threw || elapsedMs >= WATCHDOG_MS ? 'bad' : 'wait';
    },

    /** FR-8 — the version goes on the bad list and off the active slot; the next launch then runs the packed build. */
    markBad: function (state, version) {
      var s = core.cleanState(state);
      if (s.bad.indexOf(version) < 0) s.bad.push(version);
      if (s.active && s.active.version === version) s.active = null;
      if (s.pending && s.pending.version === version) s.pending = null;
      return s;
    },
  };

  if (typeof module === 'object' && module && module.exports) { module.exports = core; return; }
  if (typeof window === 'undefined' || !window.document) return;

  // ── the shell ─────────────────────────────────────────────────────────────────────────────────────────────────────────────────────────
  var state = core.cleanState(null);
  var running = { source: 'packed', version: null };
  var bootedAt = null;
  var threw = false;
  var packageVersion = null;
  var checking = false;
  var anchor = document.currentScript;   // the build's markup goes in ahead of this script tag

  function log(msg) { try { console.log('ravilo-loader: ' + msg); } catch (e) { /* no console */ } }

  function readState() {
    try { return core.cleanState(JSON.parse(window.localStorage.getItem(RECORD_KEY))); } catch (e) { return core.cleanState(null); }
  }
  function writeState(s) {
    try { window.localStorage.setItem(RECORD_KEY, JSON.stringify(s)); } catch (e) { log('record not written'); }
  }

  // ── IndexedDB: one store, a whole build per version (FR-4: written whole before the record names it) ──
  function openDb(done) {
    var idb = window.indexedDB;
    if (!idb) { done(null); return; }
    var req;
    try { req = idb.open('ravilo-loader', 1); } catch (e) { done(null); return; }
    req.onupgradeneeded = function () { req.result.createObjectStore('builds'); };
    req.onsuccess = function () { done(req.result); };
    req.onerror = req.onblocked = function () { done(null); };
  }
  function getBuild(version, done) {
    openDb(function (db) {
      if (!db) { done(null); return; }
      var tx, req;
      try { tx = db.transaction('builds', 'readonly'); req = tx.objectStore('builds').get(version); } catch (e) { db.close(); done(null); return; }
      req.onsuccess = function () { db.close(); done(req.result || null); };
      req.onerror = function () { db.close(); done(null); };
    });
  }
  function putBuild(version, files, done) {
    openDb(function (db) {
      if (!db) { done(false); return; }
      var tx;
      try { tx = db.transaction('builds', 'readwrite'); tx.objectStore('builds').put({ version: version, files: files }, version); } catch (e) { db.close(); done(false); return; }
      tx.oncomplete = function () { db.close(); done(true); };
      tx.onerror = tx.onabort = function () { db.close(); done(false); };
    });
  }
  /** Drops every cached build the record no longer names (best effort). */
  function pruneBuilds(keep) {
    openDb(function (db) {
      if (!db) return;
      try {
        var tx = db.transaction('builds', 'readwrite');
        var store = tx.objectStore('builds');
        var cursor = store.openCursor();
        cursor.onsuccess = function () {
          var c = cursor.result;
          if (!c) return;
          if (keep.indexOf(c.key) < 0) c.delete();
          c['continue']();
        };
        tx.oncomplete = tx.onerror = tx.onabort = function () { db.close(); };
      } catch (e) { db.close(); }
    });
  }

  function request(url, type, timeoutMs, done) {
    var x = new XMLHttpRequest();
    var finished = false;
    function end(ok) {
      if (finished) return;
      finished = true;
      done(ok ? x : null);
    }
    try {
      x.open('GET', url, true);
      x.responseType = type;
      if (timeoutMs) x.timeout = timeoutMs;
      x.onload = function () { end(x.status === 200 || (x.status === 0 && x.response)); };
      x.onerror = x.ontimeout = x.onabort = function () { end(false); };
      x.send();
    } catch (e) { end(false); }
  }

  function decode(buffer) {
    return new TextDecoder('utf-8').decode(new Uint8Array(buffer));
  }

  function hex(buffer) {
    var bytes = new Uint8Array(buffer), out = '';
    for (var i = 0; i < bytes.length; i++) out += (bytes[i] < 16 ? '0' : '') + bytes[i].toString(16);
    return out;
  }

  /** sha256 of an ArrayBuffer as hex, or null when this engine has no crypto.subtle (the size check then stands alone). */
  function sha256(buffer, done) {
    var subtle = window.crypto && window.crypto.subtle;
    if (!subtle || !subtle.digest) { done(null); return; }
    try {
      subtle.digest('SHA-256', buffer).then(function (d) { done(hex(d)); }, function () { done(null); });
    } catch (e) { done(null); }
  }

  // ── running a build inside the packaged document (FR-1) ──
  function fail(why) {
    log('build ' + running.version + ' failed: ' + why);
    if (running.source !== 'cache') return;
    var version = running.version;
    running = { source: 'packed', version: null };   // one restart: a second failure never loops
    writeState(core.markBad(readState(), version));
    openDb(function (db) {
      if (!db) { window.location.reload(); return; }
      try {
        var tx = db.transaction('builds', 'readwrite');
        tx.objectStore('builds')['delete'](version);
        tx.oncomplete = tx.onerror = tx.onabort = function () { db.close(); window.location.reload(); };
      } catch (e) { db.close(); window.location.reload(); }
    });
  }

  function onError(event) {
    if (bootedAt !== null || running.source !== 'cache') return;
    threw = true;
    fail('threw before booted(): ' + (event && event.message));
  }

  function watchdog() {
    var v = core.verdict(running.source, bootedAt !== null, threw, WATCHDOG_MS);
    if (v === 'bad') fail('no booted() in ' + WATCHDOG_MS + ' ms');
  }

  /** Whether an inline <script> runs here. A page under a CSP with no 'unsafe-inline' (the CI test stack's static server) drops it without an error. */
  function inlineScriptsRun() {
    window.__ravilo_loader_inline = 0;
    var s = document.createElement('script');
    s.text = 'window.__ravilo_loader_inline = 1;';
    document.head.appendChild(s);
    document.head.removeChild(s);
    var ran = window.__ravilo_loader_inline === 1;
    try { delete window.__ravilo_loader_inline; } catch (e) { window.__ravilo_loader_inline = undefined; }
    return ran;
  }

  /** The build's script as an inline <script> (the way the probe ran it on 3.0 and 5.0); where the page forbids that, as an indirect eval, which runs as global code the same way. */
  function runScript(code, inline) {
    if (!inline) { (0, eval)(code); return; }   // eslint-disable-line no-eval
    var s = document.createElement('script');
    s.text = code;
    document.head.appendChild(s);
    document.head.removeChild(s);
  }

  /** `files` maps a build file's path to its text. index.html's body markup, CSS and scripts go into this document, scripts in document order. */
  function runBuild(files) {
    var parsed = new DOMParser().parseFromString(files['index.html'], 'text/html');
    var scripts = Array.prototype.slice.call(parsed.querySelectorAll('script'));
    var codes = [];
    for (var i = 0; i < scripts.length; i++) {
      var src = scripts[i].getAttribute('src');
      var code = src === null ? scripts[i].text : files[src];
      if (typeof code !== 'string') throw new Error('the build names ' + src + ', which it does not hold');
      codes.push(code);
      scripts[i].parentNode.removeChild(scripts[i]);
    }
    // CSS goes in as <style> text, never a <link>, so url(fonts/…) resolves against the package (amendment 2026-12-19).
    var links = Array.prototype.slice.call(parsed.querySelectorAll('link[rel="stylesheet"]'));
    for (var j = 0; j < links.length; j++) {
      var css = files[links[j].getAttribute('href')];
      if (typeof css !== 'string') throw new Error('the build names ' + links[j].getAttribute('href') + ', which it does not hold');
      var style = document.createElement('style');
      style.appendChild(document.createTextNode(css));
      document.head.appendChild(style);
      links[j].parentNode.removeChild(links[j]);
    }
    var inline = Array.prototype.slice.call(parsed.querySelectorAll('style'));
    for (var k = 0; k < inline.length; k++) document.head.appendChild(document.importNode(inline[k], true));
    var body = parsed.body;
    var nodes = Array.prototype.slice.call(body.childNodes);
    for (var m = 0; m < nodes.length; m++) document.body.insertBefore(document.importNode(nodes[m], true), anchor);
    var wasComplete = document.readyState === 'complete';
    var canInline = inlineScriptsRun();
    for (var n = 0; n < codes.length; n++) runScript(codes[n], canInline);
    // The build's main() waits for `load`; when the document finished loading while the build was being read, that event is already gone.
    if (wasComplete) window.dispatchEvent(new Event('load'));
  }

  var PACKED_ROOT = 'index.html';

  /** The packed build: index.html beside this file, then every file it names. */
  function loadPacked(done) {
    request(PACKED_ROOT, 'text', 0, function (x) {
      if (!x) { done(null); return; }
      var files = { 'index.html': x.responseText };
      var parsed = new DOMParser().parseFromString(x.responseText, 'text/html');
      var names = [];
      Array.prototype.forEach.call(parsed.querySelectorAll('script[src]'), function (e) { names.push(e.getAttribute('src')); });
      Array.prototype.forEach.call(parsed.querySelectorAll('link[rel="stylesheet"]'), function (e) { names.push(e.getAttribute('href')); });
      var left = names.length, failed = false;
      if (!left) { done(files); return; }
      names.forEach(function (name) {
        request(name, 'text', 0, function (r) {
          if (!r) failed = true; else files[name] = r.responseText;
          if (--left === 0) done(failed ? null : files);
        });
      });
    });
  }

  function start(files, label) {
    window.addEventListener('error', onError);
    window.raviloLoader = api;
    try { runBuild(files); } catch (e) { threw = true; log(label + ' did not run: ' + e); if (running.source === 'cache') fail(String(e)); }
  }

  // ── window.raviloLoader (FR-3) ──
  var api = {
    api: API,
    booted: function () {
      if (bootedAt === null) bootedAt = Date.now();
    },
    check: function () { check(); },
    reload: function () { window.location.reload(); },
    // Additive to the table (api stays 1): FR-7's rule, so the build's glue carries no rule of its own.
    reloadDue: function (hiddenMs, playerOpen) { return core.reloadDue(hiddenMs, api.pending, !!playerOpen); },
  };
  Object.defineProperty(api, 'pending', { enumerable: true, get: function () { var s = readState(); return s.pending ? s.pending.version : null; } });
  Object.defineProperty(api, 'packageVersion', { enumerable: true, get: function () { return packageVersion; } });

  // ── FR-6 — the check ──
  function check() {
    if (checking) return;
    var server = null;
    try { server = window.localStorage.getItem(SERVER_KEY); } catch (e) { /* none */ }
    if (!core.serverAllowed(server)) { log('check: no https server'); return; }
    if (!window.TextDecoder || !window.indexedDB) { log('check: this engine cannot keep a build'); return; }
    checking = true;
    var base = server.trim().replace(/\/+$/, '');
    var stop = function (why) { checking = false; log('check: ' + why); };
    request(base + '/screen/manifest.json', 'text', MANIFEST_MS, function (x) {
      if (!x) { stop('manifest not read'); return; }
      var manifest = null;
      try { manifest = JSON.parse(x.responseText); } catch (e) { /* malformed */ }
      var judged = core.judgeManifest({ ok: true, header: x.getResponseHeader('X-Ravilo-Screen'), manifest: manifest }, readState(), API);
      if (judged.action !== 'download') { stop(judged.reason); return; }
      var files = {}, left = judged.files.length, failed = false;
      judged.files.forEach(function (entry) {
        request(base + '/screen/' + encodeURIComponent(judged.version) + '/' + entry.path, 'arraybuffer', 0, function (r) {
          if (!r || !r.response) { failed = true; if (--left === 0) finish(); return; }
          var buffer = r.response;
          sha256(buffer, function (digest) {
            if (!core.fileOk(entry, buffer.byteLength, digest)) failed = true; else files[entry.path] = decode(buffer);
            if (--left === 0) finish();
          });
        });
      });
      function finish() {
        if (failed) { stop('a file did not match its manifest'); return; }
        putBuild(judged.version, files, function (stored) {
          if (!stored) { stop('build not stored'); return; }
          var s = readState();
          s.pending = { version: judged.version, min: judged.min };
          writeState(s);
          checking = false;
          log('check: ' + judged.version + ' is pending');
        });
      }
    });
  }

  // ── launch ──
  function version(done) {
    try {
      var info = window.tizen && window.tizen.application.getCurrentApplication().appInfo;
      if (info && info.version) { done(String(info.version)); return; }
    } catch (e) { /* fall through to config.xml */ }
    request('config.xml', 'text', 0, function (x) {
      var m = x && /<widget[^>]*\sversion="([^"]+)"/.exec(x.responseText.replace(/\s+/g, ' '));
      done(m ? m[1] : null);
    });
  }

  function launch() {
    state = core.promote(readState());
    writeState(state);
    var pick = core.choose(state, API);
    version(function (v) { packageVersion = v; });
    var keep = [];
    if (state.active) keep.push(state.active.version);
    var begin = function (files, source, ver) {
      running = { source: source, version: ver };
      start(files, source);
      pruneBuilds(keep);
      if (source === 'cache') window.setTimeout(watchdog, WATCHDOG_MS);
    };
    var packed = function () {
      loadPacked(function (files) {
        if (!files) { log('the packed build could not be read'); return; }
        begin(files, 'packed', null);
      });
    };
    if (pick.source !== 'cache') { packed(); return; }
    getBuild(pick.version, function (rec) {
      if (rec && rec.files && typeof rec.files['index.html'] === 'string') begin(rec.files, 'cache', pick.version);
      else {
        log('cached build ' + pick.version + ' is not there');
        state.active = null;
        writeState(state);
        packed();
      }
    });
  }

  launch();
})();
