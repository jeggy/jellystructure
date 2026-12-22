package dev.jellystructure.ravilo.ui.desktop

import com.sun.jna.Memory
import com.sun.jna.Pointer
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * FR-R335-3 / FR-R329-1 — the three-buffer ring both desktop engines write the picture into, and the Skia images that
 * wrap it without a copy (DEB-10156). The ring's memory is allocated once per picture size and freed by [close] or the
 * next [resize], never left for the garbage collector: a collector that runs every few minutes while the picture is
 * 8–20 MB per frame is what took a film to 10 GB of resident memory.
 *
 * The images are the small part: one `SkImage` over a slot's memory per frame (a fresh one, so the GPU cache never
 * holds a stale texture for a slot that has been written again), closed [buffers] frames later, when the screen has
 * long since drawn them. Must be called on one thread at a time; a lock covers a [close] from another.
 */
internal class FrameRing(
    private val buffers: Int = 3,
    private val allocate: (Long) -> Memory = { Memory(it) },
    private val free: (Memory) -> Unit = ::freeLater,
) {
    private var ring = arrayOfNulls<Memory>(buffers)
    private val shown = ArrayDeque<Image>()
    private var at = 0

    /** What each slot holds, in bytes; 0 before the first [resize] and after [close]. */
    @get:Synchronized val bytes: Long get() = ring[0]?.size() ?: 0L

    /** The slot the next frame is written into, or null when the ring has no memory. */
    @Synchronized fun slot(): Memory? = ring[at]

    /** Replaces the ring with [buffers] slots of [bytes] each; the old memory and the images over it go. */
    @Synchronized fun resize(bytes: Long) {
        drop()
        for (i in ring.indices) ring[i] = allocate(bytes)
    }

    /** The slot just written, as a Skia image of [info]; advances the ring and closes the images the screen is done with. */
    @Synchronized fun publish(info: ImageInfo): Image? {
        val buf = ring[at] ?: return null
        val rowBytes = info.width * 4
        val data = Data.makeWithoutCopy(Pointer.nativeValue(buf), rowBytes * info.height, OWNER)
        val image = try { Image.makeRaster(info, data, rowBytes) } finally { data.close() }
        at = (at + 1) % buffers
        shown.addLast(image)
        while (shown.size > buffers) shown.removeFirst().close()
        return image
    }

    /** Frees the ring: every image over it is closed first, then the memory. Idempotent. */
    @Synchronized fun close() = drop()

    private fun drop() {
        while (shown.isNotEmpty()) shown.removeFirst().close()
        for (i in ring.indices) { ring[i]?.let(free); ring[i] = null }
        at = 0
    }

    companion object {
        /** Skia keeps a reference to the "owner" of wrapped memory; ours is the ring, so any object will do. */
        private val OWNER: Data by lazy { Data.makeEmpty() }

        /**
         * A draw already recorded for the screen may still read the memory of the frame before the ring went (a window
         * closing under its last frame), so the free is a moment later — deterministic, not the collector's.
         */
        const val FREE_DELAY_MS = 2_000L
        private val freer by lazy {
            Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "ravilo-frame-free").apply { isDaemon = true } }
        }
        private fun freeLater(m: Memory) { freer.schedule({ runCatching { m.close() } }, FREE_DELAY_MS, TimeUnit.MILLISECONDS) }
    }
}
