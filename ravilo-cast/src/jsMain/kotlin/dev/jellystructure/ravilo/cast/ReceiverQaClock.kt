package dev.jellystructure.ravilo.cast

/**
 * DEB-4768 (DEB-2205 FR-5, 2026-11-16 amendment) — the QA clock hold's reach into the video element. Only `playbackRate` is
 * written: never `pause()`, a seek or `defaultPlaybackRate`. The element is the one [ReceiverAbr] reads.
 */
internal object ReceiverQaClock {
    fun element(): dynamic {
        val read: dynamic = js("""(function () {
          var p = document.querySelector('cast-media-player');
          var v = (p && p.shadowRoot) ? p.shadowRoot.querySelector('video') : null;
          return v || document.querySelector('video') || null;
        })""")
        return read()
    }

    /** The element's `playbackRate`, or null with no element. */
    fun rate(v: dynamic): Double? = if (v == null) null else (v.playbackRate as? Number)?.toDouble()

    /** The element's clock in ms, or null with no element. */
    fun currentTimeMs(v: dynamic): Long? = if (v == null) null else (v.currentTime as? Number)?.toDouble()?.let { (it * 1000.0).toLong() }

    /** Whether the element has a resource: a hold is adopted by it only then, so the first load's own `loadstart` is not "the next load". */
    fun loaded(v: dynamic): Boolean = v != null && (v.currentSrc as? String)?.isNotEmpty() == true

    fun setRate(v: dynamic, rate: Double) { if (v != null) runCatching { v.playbackRate = rate } }

    /** [onLoad] runs at the element's next `loadstart` (once). */
    fun onNextLoad(v: dynamic, onLoad: () -> Unit): dynamic {
        val listener: dynamic = { _: dynamic -> onLoad() }
        v.addEventListener("loadstart", listener, js("({once: true})"))
        return listener
    }

    fun forget(v: dynamic, listener: dynamic) { if (v != null && listener != null) runCatching { v.removeEventListener("loadstart", listener) } }
}
