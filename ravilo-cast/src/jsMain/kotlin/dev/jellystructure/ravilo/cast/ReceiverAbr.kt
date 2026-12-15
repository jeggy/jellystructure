package dev.jellystructure.ravilo.cast

import dev.jellystructure.shared.tv.LadderRules

/**
 * Phase 309 (FR-309-4/-5) — the receiver enforces the ladder rule over Shaka's own ABR, as Android's track selection does
 * over Media3's: never past the next rung up (and only with enough buffered), and down below the playing rung as soon as
 * the buffer is under 20 s and falling — whatever Shaka's throughput estimate says. Shaka's ABR is throughput-only: on
 * 2026-10-06 a cast stayed on a 24.6 Mbps rung while its own estimate said 15.4 Mbps and stalled 29 s with no step
 * down.
 *
 * CAF does not hand out its Shaka instance, but it passes `PlaybackConfig.shakaConfig` to `player.configure()`, and
 * Shaka builds its ABR manager from the config's `abrFactory`. The factory below wraps Shaka's own
 * `shaka.abr.SimpleAbrManager`: every call is forwarded, Shaka still chooses within the bound, and a timer every 2 s
 * applies the step-down when Shaka would not. The rule itself is [LadderRules] (shared, tested); this file only reads
 * the video element's buffer and the variants' bandwidths.
 *
 * Not verified on a device yet (no Chromecast in reach of this build): if CAF copies the config without its functions,
 * or this framework build's Shaka has another ABR interface, the factory is never called or returns null and Shaka's
 * own manager runs exactly as before — the wrapper can make nothing worse than today.
 */
internal object ReceiverAbr {
    /** The same video element and buffered range that the ABR wrapper's ahead() reads. */
    fun bufferedAheadMs(): Long {
        val read: dynamic = js("""(function () {
          var p = document.querySelector('cast-media-player');
          var v = (p && p.shadowRoot) ? p.shadowRoot.querySelector('video') : null;
          v = v || document.querySelector('video');
          if (!v || !v.buffered) return -1;
          var t = v.currentTime;
          for (var i = 0; i < v.buffered.length; i++) {
            if (v.buffered.start(i) <= t + 0.5 && v.buffered.end(i) >= t) return (v.buffered.end(i) - t) * 1000;
          }
          return 0;
        })""")
        return ((read() as? Number)?.toDouble() ?: -1.0).toLong()
    }

    /** DEB-5928 — the same element's `readyState` (2 or less: nothing to play past the frame on screen); -1 = unreadable. */
    fun readyState(): Int {
        val read: dynamic = js("""(function () {
          var p = document.querySelector('cast-media-player');
          var v = (p && p.shadowRoot) ? p.shadowRoot.querySelector('video') : null;
          v = v || document.querySelector('video');
          return v ? v.readyState : -1;
        })""")
        return (read() as? Number)?.toInt() ?: -1
    }

    /** Set from each ticket: on our own encoder every rung is running, so a climb needs only the stock buffer. */
    var oursEncoder: Boolean = false

    /** [LadderRules.allowedMaxBps] for the wrapper: -1 = no bound. [last] < 0 = no earlier sample. */
    private val decide: (dynamic, Double, Double, Double) -> Double = { rungs, current, buffered, last ->
        val list = (rungs as Array<Double>).map { it.toLong() }
        if (current < 0) -1.0
        else LadderRules.allowedMaxBps(list, current.toLong(), buffered.toLong(), if (last < 0) null else last.toLong(), oursEncoder)?.toDouble() ?: -1.0
    }

    /** DEB-5927 (FR-7) — segment fetches of this item so far; the estimate clause trusts Shaka's estimate only from 3. Set from each ticket. */
    var segmentsFetched: () -> Int = { 0 }

    /** [LadderRules.estimateStepDown] for the wrapper: the rung to fall to, or -1 for none. */
    private val estimateDown: (dynamic, Double, Double, Double) -> Double = { rungs, current, estimate, buffered ->
        val list = (rungs as Array<Double>).map { it.toLong() }
        LadderRules.estimateStepDown(list, current.toLong(), estimate.toLong(), segmentsFetched(), buffered.toLong())?.toDouble() ?: -1.0
    }

    /** [LadderRules.stallCapBps] for the wrapper: the rung one below, or -1 for none. */
    private val stallCap: (dynamic, Double) -> Double = { rungs, current ->
        val list = (rungs as Array<Double>).map { it.toLong() }
        LadderRules.stallCapBps(list, current.toLong())?.toDouble() ?: -1.0
    }

    /** The newest wrapper's hooks; the receiver calls [onStall] when a delivery stall ends. */
    private val hooks: dynamic = js("({})")

    /** DEB-5927 (FR-7) — a `buffer_empty` stall of 1 s or more caps the play one rung down at once (a no-op when no wrapper is live). */
    fun onStall() {
        val hook: dynamic = hooks.stall
        if (hook == null || jsTypeOf(hook) != "function") {
            // DEB-6574 — a stall that finds no wrapper to cap says so, once per factory, instead of failing silently.
            if (!saidNoHook) { saidNoHook = true; say("309 abr: stall seen, no wrapper hook (no manager was init'ed, or it was stopped)") }
            return
        }
        runCatching { hook() }.onFailure { say("309 abr: stall hook threw: ${it.message}") }
    }

    private var saidNoHook = false
    private var say: (String) -> Unit = {}

    /**
     * DEB-8547 (DEB-4541, FR-7) — the `adaptationSetCriteriaFactory` to put in `shakaConfig`, or null when there is no `shaka` at all
     * (Shaka's own criteria then run, as before). DEB-8768: CAF's Shaka 4.15.56 exports neither `AdaptationSet` nor `MimeUtils`, so the
     * wrapper's first version (which needed both) never installed on a Chromecast; it now needs only `shaka`, takes the stock criteria
     * from a throwaway `shaka.Player` when there is one, and has its own language-and-codec grouping when there is not.
     *
     * Measured on Shaka 4.15.56 and 4.16 (`scripts/receiver/ts-ladder-measure.mjs`) and on a Chromecast (DEB-7942): on a TS master Shaka keeps
     * only the start rung. The start rung's media playlist is the one loaded, and a loaded TS stream is `video/mp2t`, while a rung
     * not yet loaded still carries Shaka's guessed `video/mp4`. A device without MSE `changeType` (every Chromecast) uses the RELOAD
     * codec strategy, whose `AdaptationSet` refuses to adapt between two mime types, so it drops every rung but the loaded one
     * before the ABR manager sees the list. The wrapper below puts back the rungs that differ from the root only by that guess.
     */
    fun criteriaFactory(note: (String) -> Unit): dynamic = js(CRITERIA)(note, criteriaState)

    /** The stock criteria factory, read once per page from a throwaway player. */
    private val criteriaState: dynamic = js("({})")

    /** The `abrFactory` to put in `shakaConfig`; [note] writes the receiver's debug line. */
    fun factory(note: (String) -> Unit): dynamic {
        say = note; saidNoHook = false
        return js(FACTORY)(decide, estimateDown, stallCap, LadderRules.STALL_CAP_HOLD_MS.toDouble(), LadderRules.STALL_CAP_GAP_MS.toDouble(), hooks, note)
    }
}

private const val CRITERIA = """(function (note, state) {
  var S = (typeof shaka !== 'undefined') ? shaka : null;
  // The receiver's Shaka (CAF's, 4.15.56) exports neither AdaptationSet nor MimeUtils (DEB-8552), so the wrapper uses neither: the stock
  // criteria are taken from the configuration of a throwaway player (once per page) when this build has a Player to ask, and the
  // adaptable-rung rule is written out below. The result only has to answer values(), which is all Shaka calls on it.
  if (!S) { note('309 abr: no shaka here; Shaka picks the rungs alone'); return null; }
  if (!state.tried) {
    state.tried = true;
    var p = null;
    try {
      if (typeof S.Player === 'function') {
        p = new S.Player();
        var f = p.getConfiguration().adaptationSetCriteriaFactory;
        if (typeof f === 'function') state.stock = f;
      }
    } catch (e) { note('309 abr: stock criteria unreadable: ' + e); }
    try { if (p) Promise.resolve(p.destroy()).catch(function () {}); } catch (e) { /* a probe player only */ }
    note('309 abr: criteria stock=' + (state.stock ? 'read' : 'none') + ' player=' + (typeof S.Player) + ' media=' + (typeof (S.media && S.media.AdaptationSet)) + ' util=' + (typeof (S.util && S.util.MimeUtils)));
  }
  var stock = state.stock;
  // The base codecs, whatever the mime type says: a rung not loaded yet carries Shaka's guessed video/mp4 while the loaded TS rung is
  // video/mp2t, and RELOAD's AdaptationSet refuses to adapt between the two. Everything else AdaptationSet.areAdaptable checks is kept.
  function bases(s) {
    return String((s && s.codecs) || '').split(',').map(function (c) { return c.trim().split('.')[0]; }).filter(Boolean).sort().join(',');
  }
  function same(a, b) { return String((a || []).slice().sort()) === String((b || []).slice().sort()); }
  function adaptable(r, v) {
    if (!!r.audio !== !!v.audio || !!r.video !== !!v.video || r.language !== v.language) return false;
    if (r.audio) {
      var x = r.audio, y = v.audio;
      if (((!x.channelsCount || !y.channelsCount || x.channelsCount > 2 || y.channelsCount > 2) && x.channelsCount !== y.channelsCount) ||
          x.spatialAudio !== y.spatialAudio || x.groupId !== y.groupId || !same(x.roles, y.roles) || bases(x) !== bases(y)) return false;
    }
    if (r.video && (!same(r.video.roles, v.video.roles) || bases(r.video) !== bases(v.video))) return false;
    return true;
  }
  var said = {}, saidN = 0;
  function sayKept(root, extra) {
    var text = extra.map(function (v) { return v.bandwidth + ':' + ((v.video && v.video.mimeType) || '?') + '!=' + ((root.video && root.video.mimeType) || '?'); }).join(' ');
    if (!said[text] && saidN < 4) { said[text] = true; saidN++; note('309 abr: kept ' + extra.length + ' rung(s) Shaka dropped for a mime type it had only guessed [' + text + ']'); }
  }
  function wrap(set, kept, extra) {
    var all = kept.concat(extra), w = Object.create(set);
    w.values = function () { return all.values(); };
    return w;
  }
  // With no stock criteria to wrap: the first variant's language (or the configured one) and everything adaptable to it.
  function own() {
    var cfg = {};
    return {
      configure: function (c) { cfg = c || {}; },
      create: function (variants) {
        var want = String(cfg.language || '').split('-')[0].toLowerCase();
        var root = (want && variants.filter(function (v) { return String(v.language || '').split('-')[0].toLowerCase() === want; })[0]) || variants[0];
        var kept = root ? variants.filter(function (v) { return v === root || adaptable(root, v); }) : [];
        var odd = kept.filter(function (v) { return v !== root && v.video && root.video && v.video.mimeType !== root.video.mimeType; });
        if (odd.length) sayKept(root, odd);
        return { values: function () { return kept.values(); } };
      }
    };
  }
  return function () {
    var c = stock ? stock.apply(null, arguments) : own();
    var create = c.create;
    c.create = function (variants) {
      var set = create.apply(c, arguments);
      try {
        var kept = Array.from(set.values()), root = kept[0];
        if (!root) return set;
        var extra = (variants || []).filter(function (v) { return kept.indexOf(v) < 0 && adaptable(root, v); });
        if (!extra.length) return set;
        sayKept(root, extra);
        return wrap(set, kept, extra);
      } catch (e) { return set; }
    };
    return c;
  };
})"""

private const val FACTORY = """(function (decide, estimateDown, stallCap, holdMs, gapMs, hooks, note) {
  return function () {
    var S = (typeof shaka !== 'undefined' && shaka.abr && shaka.abr.SimpleAbrManager) ? shaka.abr.SimpleAbrManager : null;
    if (!S) { note('309 abr: no shaka.abr.SimpleAbrManager here; Shaka chooses alone'); return null; }
    var inner = new S();
    var w = {};
    var proto = Object.getPrototypeOf(inner);
    while (proto && proto !== Object.prototype) {
      Object.getOwnPropertyNames(proto).forEach(function (k) {
        if (k !== 'constructor' && typeof inner[k] === 'function' && !(k in w)) {
          w[k] = function () { return inner[k].apply(inner, arguments); };
        }
      });
      proto = Object.getPrototypeOf(proto);
    }
    var cb = null, variants = [], media = null, cur = null, last = -1, enabled = false, timer = null;
    // DEB-5927 (FR-7) — the ceiling a stall set, when it was set, and how many checks in a row found the video starved.
    var ceiling = -1, ceilingAt = 0, lastCapAt = -1e9, starved = 0;
    function element() {
      if (media) return media;
      var p = document.querySelector('cast-media-player');
      var v = (p && p.shadowRoot) ? p.shadowRoot.querySelector('video') : null;
      return v || document.querySelector('video');
    }
    function ahead(el) {
      if (!el || !el.buffered) return -1;
      var t = el.currentTime;
      for (var i = 0; i < el.buffered.length; i++) {
        if (el.buffered.start(i) <= t + 0.5 && el.buffered.end(i) >= t) return (el.buffered.end(i) - t) * 1000;
      }
      return 0;
    }
    function bands() { return variants.map(function (x) { return x.bandwidth; }); }
    function best(max) {
      var b = null;
      variants.forEach(function (x) { if (x.bandwidth <= max && (!b || x.bandwidth > b.bandwidth)) b = x; });
      return b;
    }
    function held() {
      if (ceiling >= 0 && Date.now() - ceilingAt >= holdMs) ceiling = -1;
      return ceiling;
    }
    function bound(v) {
      if (!v || !variants.length) return v;
      var cap = held();
      if (cap >= 0 && v.bandwidth > cap) v = best(cap) || v;
      var a = ahead(element());
      if (a < 0) return v;
      var max = decide(bands(), cur ? cur.bandwidth : -1, a, last);
      if (max < 0 || v.bandwidth <= max) return v;
      return best(max) || v;
    }
    function switchTo(b, why, a) {
      note('309 abr: step down ' + cur.bandwidth + ' -> ' + b.bandwidth + ' (' + why + ', ' + Math.round(a) + ' ms buffered)');
      cur = b;
      try { cb(b, false); } catch (e) { note('309 abr: switch refused: ' + e); }
    }
    // DEB-6574 — why a rule cannot act right now, or '' when it can. Both FR-7 rules and the buffer rule share these gates.
    function closed() {
      if (!cb) return 'no switch callback';
      if (!variants.length) return 'no variants';
      if (!cur) return 'no current variant';
      if (variants.indexOf(cur) < 0) return 'current variant not in the list';
      return '';
    }
    // DEB-6574 (second piece) — CAF's real call order: each manager call said once per init/stop cycle, 40 lines per wrapper at most.
    var traced = {}, tracedN = 0, watched = 0, watchedN = 0;
    function trace(name, extra) {
      if (traced[name] || tracedN >= 40) return;
      traced[name] = true; tracedN++;
      note('309 abr: call ' + name + (extra ? ' ' + extra : ''));
    }
    // A closed gate is said once per reason and every 30 s at most, 12 lines per wrapper: the QA read of a play that never steps down.
    var saidWhy = '', saidAt = -1e9, said = 0;
    function say(why, extra) {
      var now = Date.now();
      if (said >= 24 || (why === saidWhy && now - saidAt < 30000)) return;
      saidWhy = why; saidAt = now; said++;
      note('309 abr: not acting (' + why + ')' + (extra ? ' ' + extra : ''));
    }
    // FR-7 — a stall caps one rung down at once and holds the play under the rung it left until 120 s pass without another.
    function capDown(why, a) {
      var now = Date.now();
      var shut = closed();
      if (shut) { say(shut, 'on ' + why); return; }
      if (now - lastCapAt < gapMs) return;
      var to = stallCap(bands(), cur.bandwidth);
      // DEB-6574 (third piece) — none of these returns may be silent: a stall that caps nothing says why, with the list it saw.
      if (to < 0) { say('no rung below ' + cur.bandwidth, 'on ' + why + ' bands=[' + bands().join(',') + ']'); return; }
      var b = best(to);
      if (!b || b === cur || variants.indexOf(b) < 0) { say('no variant for rung ' + to, 'on ' + why + ' bands=[' + bands().join(',') + ']'); return; }
      lastCapAt = now; ceiling = b.bandwidth; ceilingAt = now;
      switchTo(b, why, a);
    }
    var mine = function () { capDown('stall', Math.max(ahead(element()), 0)); };
    hooks.stall = mine;
    function starving(el) {
      return !!el && !el.paused && !el.seeking && !el.ended && el.readyState < 3 && el.currentTime > 0;
    }
    function tick() {
      var a = ahead(element());
      trace('tick', 'ahead=' + Math.round(a) + ' ms enabled=' + enabled + ' variants=' + variants.length + ' cur=' + (cur ? cur.bandwidth : 'none'));
      if (a < 0) say('video element unreadable', 'variants=' + variants.length);
      // A status line every 10 s while the buffer is under 20 s (24 per wrapper): what the estimate clause is looking at.
      if (a >= 0 && a < 20000 && cur && variants.length && typeof inner.getBandwidthEstimate === 'function' && ++watched % 5 === 1 && watchedN < 24) {
        watchedN++;
        var est0 = inner.getBandwidthEstimate();
        note('309 abr: watching ahead=' + Math.round(a) + ' ms estimate=' + Math.round(est0) + ' cur=' + cur.bandwidth + ' bands=[' + bands().join(',') + '] clause=' + estimateDown(bands(), cur.bandwidth, est0, a));
      }
      // 2026-10-09 (R291 live): right after a (re)load the buffer reads 0 ms before anything arrived. That is not a
      // falling buffer, and acting on it switched Shaka to a variant of the previous manifest: error 7999
      // ("Cannot read property 'retryParameters' of null"). Only a buffer that was positive and fell counts, and only
      // a variant of the current manifest is ever handed to Shaka.
      var falling = a > 0 || last > 0;
      var shut = closed();
      if (shut && a >= 0 && a < 20000) say(shut, 'ahead=' + Math.round(a) + ' ms variants=' + variants.length);
      if (a >= 0 && falling && cb && cur && variants.length && variants.indexOf(cur) >= 0) {
        var max = decide(bands(), cur.bandwidth, a, last);
        if (max >= 0 && cur.bandwidth > max) {
          var b = best(max);
          if (b && b !== cur && variants.indexOf(b) >= 0) switchTo(b, 'buffer', a);
        }
      }
      // DEB-5927 (FR-7) — a buffer pinned near empty is not "falling", so the two rules above never see it. FR-309-5's estimate clause:
      // Shaka's estimate x 0.8 under the rung playing, from 3 fetched segments, with under 20 s buffered.
      if (a >= 0 && cb && cur && variants.length && variants.indexOf(cur) >= 0 && typeof inner.getBandwidthEstimate === 'function') {
        var est = estimateDown(bands(), cur.bandwidth, inner.getBandwidthEstimate(), a);
        if (est >= 0) {
          var e2 = best(est);
          if (e2 && e2 !== cur && variants.indexOf(e2) >= 0) { ceiling = e2.bandwidth; ceilingAt = Date.now(); switchTo(e2, 'estimate', a); }
        }
      }
      // ... and a video that has had nothing to play for two checks in a row is a stall the buffer rules cannot see.
      starved = (a >= 0 && a < 1000 && starving(element())) ? starved + 1 : 0;
      if (starved >= 2) { starved = 0; capDown('starved', a); }
      if (a >= 0) last = a;
    }
    w.init = function (switchCb) {
      cb = switchCb;
      trace('init');
      // The rules do not wait for Shaka's enable(): the timer runs from init, so a manager that is built and fed variants but never enabled still steps down.
      if (!timer) timer = setInterval(tick, 2000);
      // DEB-6574 — Shaka reuses a manager across loads (stop() then init() again); stop() let the hook go, so bind it again here.
      hooks.stall = mine;
      return inner.init(function (v) {
        var args = Array.prototype.slice.call(arguments);
        var c = bound(v);
        cur = c;
        args[0] = c;
        return switchCb.apply(null, args);
      });
    };
    // DEB-6574 (fourth piece) — DEB-7022 saw setVariants count=4 and then a list of 2 (the floor 1.09 Mb/s above the 0.8 Mb/s cap): Shaka
    // narrows the list to the variants it can adapt between. Say each distinct list once, with what tells the variants apart.
    var listsSaid = {}, listsN = 0;
    // DEB-7940 — what the device's own MediaCapabilities.decodingInfo said, which Shaka keeps on each variant: s=supported, m=smooth,
    // p=powerEfficient (1/0/?), one group per decodingInfo. A rung Shaka dropped for 'better codec available' differs per load only here.
    function decoding(v) {
      var d = v && v.decodingInfos;
      if (!d || !d.length) return 'none';
      var f = function (x) { return x === true ? '1' : x === false ? '0' : '?'; };
      return d.map(function (i) { return 's' + f(i && i.supported) + 'm' + f(i && i.smooth) + 'p' + f(i && i.powerEfficient); }).join(',');
    }
    function describe(v) {
      var vid = v.video || {}, aud = v.audio || {};
      return v.bandwidth + '/' + (vid.width || '?') + 'x' + (vid.height || '?') + '/' + (vid.codecs || '?') + '/a:' + (aud.codecs || '?') + ':' + (aud.channelsCount || '?') + ':' + (v.language || '?') +
        ((v.allowedByApplication === false || v.allowedByKeySystem === false) ? '/blocked' : '') +
        (v.decodingInfos && v.decodingInfos.length ? '/di:' + decoding(v) : '');
    }
    function sayList(vs) {
      var text;
      try { text = vs.map(describe).join(' '); } catch (e) { text = 'unreadable: ' + e; }
      if (listsSaid[text] || listsN >= 6) return;
      listsSaid[text] = true; listsN++;
      note('309 abr: variants count=' + vs.length + ' [' + text + ']');
    }
    // DEB-6574 (fifth piece) — DEB-7254: the list is cut after init (4 -> 3 -> 2), a different rung each load. A variant Shaka turned off
    // after a failed request carries disabledUntilTime (seconds since the epoch) on the very object it handed us before; one a capability
    // check dropped does not. Say which, once per dropped set.
    var known = [], dropsSaid = {};
    function sayDrops(vs) {
      try {
        var gone = known.filter(function (k) { return vs.indexOf(k) < 0; });
        if (gone.length) {
          var text = gone.map(function (g) {
            var dis = g.disabledUntilTime > 0 ? 'disabled ' + Math.round(g.disabledUntilTime - Date.now() / 1000) + 's' : 'not disabled';
            return g.bandwidth + ':' + dis + (g.allowedByApplication === false ? ':app-blocked' : '') + (g.allowedByKeySystem === false ? ':key-blocked' : '') + ':di=' + decoding(g);
          }).join(' ');
          if (!dropsSaid[text] && Object.keys(dropsSaid).length < 8) { dropsSaid[text] = true; note('309 abr: variants gone [' + text + ']'); }
        }
        vs.forEach(function (v) { if (known.indexOf(v) < 0) known.push(v); });
      } catch (e) { /* diagnostics only */ }
    }
    w.setVariants = function (vs) { variants = vs || []; trace('setVariants', 'count=' + variants.length); sayDrops(variants); sayList(variants); if (cur && variants.indexOf(cur) < 0) { cur = null; last = -1; } return inner.setVariants.apply(inner, arguments); };
    if (typeof inner.setMediaElement === 'function') {
      w.setMediaElement = function (el) { media = el; trace('setMediaElement'); return inner.setMediaElement.apply(inner, arguments); };
    }
    w.chooseVariant = function () {
      var c = bound(inner.chooseVariant.apply(inner, arguments));
      cur = c;
      trace('chooseVariant', 'bandwidth=' + (c ? c.bandwidth : 'none'));
      return c;
    };
    w.enable = function () { trace('enable'); enabled = true; if (!timer && cb) timer = setInterval(tick, 2000); return inner.enable.apply(inner, arguments); };
    w.disable = function () { trace('disable'); enabled = false; return inner.disable.apply(inner, arguments); };
    w.stop = function () { trace('stop'); traced = {}; cb = null; known = []; if (timer) { clearInterval(timer); timer = null; } enabled = false; variants = []; cur = null; last = -1; media = null; ceiling = -1; starved = 0; if (hooks.stall === mine) hooks.stall = null; return inner.stop.apply(inner, arguments); };
    w.release = function () {
      trace('release');
      if (timer) { clearInterval(timer); timer = null; }
      if (hooks.stall === mine) hooks.stall = null;
      return typeof inner.release === 'function' ? inner.release.apply(inner, arguments) : undefined;
    };
    // DEB-7940 — which Shaka filtered the list (the receiver pins no shakaVersion), once per wrapper. The player's own configuration
    // (preferredDecodingAttributes, preferredVideoCodecs, restrictions) is not handed to an ABR manager, so it is not read here.
    try { note('309 abr: shaka version=' + ((typeof shaka !== 'undefined' && shaka.Player && shaka.Player.version) || 'unknown') + ' config=unreachable-from-manager'); } catch (e) { /* diagnostics only */ }
    note('309 abr: Shaka bounded by the ladder rule');
    return w;
  };
})"""
