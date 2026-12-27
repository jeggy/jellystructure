package dev.jellystructure.ravilo.ui.seams

import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-8494 (FR-8, amended 2026-12-22, DEB-10089) — the TV's `STREAM_MUSIC` as the volume keys' road: parked in the middle while the sound is on a
 * speaker, every move away from the middle one key for the speaker, the level and mute put back after. The fake stream behaves as the
 * BRAVIAs did in QA DEB-10092: a key steps the index, the mute key sets the mute flag and the index reads 0, an unmute brings the index back.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TvVolumeKeyBridgeTest {
    private class FakeStream(var top: Int = 100, var level: Int = 40, var mute: Boolean = false, var volumeFixed: Boolean = false) : MusicStream {
        var onChange: (() -> Unit)? = null
            override fun fixed() = volumeFixed
        override fun max() = top
        override fun index() = if (mute) 0 else level
        override fun muted() = mute
        override fun setIndex(index: Int) { level = index; onChange?.invoke() }
        override fun setMuted(muted: Boolean) { mute = muted; onChange?.invoke() }
        override fun listen(onChange: () -> Unit): () -> Unit { this.onChange = onChange; return { this.onChange = null } }
        /** The disk: what a kill leaves behind. */
        var disk: ParkedLevel? = null
        override fun recorded() = disk
        override fun record(parked: ParkedLevel?) { disk = parked }
        /** The remote: a volume key steps the index, a mute key flips the flag. */
        fun key(delta: Int) { level += delta; onChange?.invoke() }
        fun muteKey() { mute = !mute; onChange?.invoke() }
    }

    private val stream = FakeStream()
    private val keys = mutableListOf<TvVolumeKey>()
    private val logged = mutableListOf<String>()
    private lateinit var bridge: TvVolumeKeyBridge

    @Before fun setUp() { bridge = TvVolumeKeyBridge(stream, Handler(Looper.getMainLooper()), { keys += it }, { logged += it }) }
    @After fun tearDown() { bridge.release() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun `engaging parks the stream low and releasing puts the level back`() {
        bridge.engage(); idle()
        assertEquals(5, stream.level, "5 % of the range, not the middle")
        assertTrue(TvVolumeKeyBridge.parked)
        assertTrue(keys.isEmpty(), "parking is not a key")
        bridge.release(); idle()
        assertEquals(40, stream.level)
        assertEquals(null, stream.disk, "released: nothing left on disk")
        assertFalse(TvVolumeKeyBridge.parked)
        assertTrue(keys.isEmpty(), "putting back is not a key")
    }

    @Test fun `a key up or down is one key for the speaker and the stream goes back to the middle`() {
        bridge.engage(); idle()
        stream.key(+1); idle()
        stream.key(-1); idle()
        stream.key(-1); idle()
        assertEquals(listOf(TvVolumeKey.UP, TvVolumeKey.DOWN, TvVolumeKey.DOWN), keys)
        assertEquals(5, stream.level, "the next key has room both ways")
    }

    @Test fun `two steps that land together are two keys, at most four`() {
        bridge.engage(); idle()
        stream.key(+2); idle()
        assertEquals(listOf(TvVolumeKey.UP, TvVolumeKey.UP), keys)
        keys.clear()
        stream.key(-9); idle()
        assertEquals(4, keys.size)
        assertEquals(5, stream.level)
    }

    @Test fun `the mute key is one mute for the speaker and the TV is not left muted`() {
        bridge.engage(); idle()
        stream.muteKey(); idle()
        assertEquals(listOf(TvVolumeKey.MUTE), keys, "the index reading 0 under the mute is not a volume down")
        assertFalse(stream.mute)
        assertEquals(5, stream.level)
        stream.muteKey(); idle()
        assertEquals(listOf(TvVolumeKey.MUTE, TvVolumeKey.MUTE), keys, "the second press unmutes the speaker")
    }

    @Test fun `a TV found muted is unmuted while parked and muted again after`() {
        stream.mute = true
        bridge.engage(); idle()
        assertFalse(stream.mute)
        assertTrue(keys.isEmpty())
        bridge.release(); idle()
        assertTrue(stream.mute)
        assertEquals(40, stream.level)
    }

    @Test fun `a volume the platform hands to a soundbar is left alone`() {
        stream.volumeFixed = true
        bridge.engage(); idle()
        assertFalse(TvVolumeKeyBridge.parked)
        assertEquals(40, stream.level)
        assertEquals(null, stream.disk)
        assertTrue(logged.any { "fixed" in it })
    }

    @Test fun `after release a change of the stream is nobody's key`() {
        bridge.engage(); idle()
        bridge.release(); idle()
        stream.key(+1); idle()
        assertTrue(keys.isEmpty())
        assertEquals(41, stream.level)
    }

    @Test fun `the park is never above the level the TV had and keeps room to go down`() {
        assertEquals(5, TvVolumeKeyBridge.parkLevel(100, 40))
        assertEquals(3, TvVolumeKeyBridge.parkLevel(100, 3), "a TV at 3 is not raised to 5")
        assertEquals(2, TvVolumeKeyBridge.parkLevel(100, 0), "a TV at 0 is parked at 2: a down must land above 0")
        assertEquals(2, TvVolumeKeyBridge.parkLevel(15, 9))
        assertEquals(1, TvVolumeKeyBridge.parkLevel(2, 2), "two steps: room for an up")
    }

    @Test fun `a TV at 0 is parked at 2 and a down is still a down`() {
        stream.level = 0
        bridge.engage(); idle()
        assertEquals(2, stream.level)
        stream.key(-1); idle()
        assertEquals(listOf(TvVolumeKey.DOWN), keys)
        bridge.release(); idle()
        assertEquals(0, stream.level)
    }

    @Test fun `the level before the park is on disk from the park until the release`() {
        bridge.engage(); idle()
        assertEquals(ParkedLevel(saved = 40, muted = false, park = 5), stream.disk)
        bridge.release(); idle()
        assertEquals(null, stream.disk)
    }

    @Test fun `an app killed while parked puts the level back at its next start`() {
        bridge.engage(); idle()
        // the kill: no release. A new process finds the stream at the park and the record on disk.
        TvVolumeKeyBridge.restoreLeftover(stream) { logged += it }
        assertEquals(40, stream.level)
        assertEquals(null, stream.disk)
        assertTrue(logged.any { "did not release" in it })
    }

    @Test fun `a muted TV left parked by a kill is put back muted`() {
        stream.mute = true
        bridge.engage(); idle()
        TvVolumeKeyBridge.restoreLeftover(stream) { logged += it }
        assertEquals(40, stream.level)
        assertTrue(stream.mute)
    }

    @Test fun `a level the viewer set after the kill is theirs and stays`() {
        bridge.engage(); idle()
        stream.level = 12   // turned up by hand after the app was gone
        TvVolumeKeyBridge.restoreLeftover(stream) { logged += it }
        assertEquals(12, stream.level)
        assertEquals(null, stream.disk, "the record goes either way")
    }

    @Test fun `a start with nothing on disk touches nothing`() {
        TvVolumeKeyBridge.restoreLeftover(stream) { logged += it }
        assertEquals(40, stream.level)
        assertTrue(logged.isEmpty())
    }

    @Test fun `a start of the sound over a leftover park keeps the viewer's level, not the park`() {
        stream.level = 5
        stream.disk = ParkedLevel(40, false, 5)   // left by a run that was killed
        bridge.engage(); idle()
        assertEquals(ParkedLevel(40, false, 5), stream.disk)
        bridge.release(); idle()
        assertEquals(40, stream.level)
    }
}
