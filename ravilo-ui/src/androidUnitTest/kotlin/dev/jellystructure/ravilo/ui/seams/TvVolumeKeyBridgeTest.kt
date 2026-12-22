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
    private class FakeStream(var top: Int = 100, var level: Int = 5, var mute: Boolean = false, var volumeFixed: Boolean = false) : MusicStream {
        var onChange: (() -> Unit)? = null
            override fun fixed() = volumeFixed
        override fun max() = top
        override fun index() = if (mute) 0 else level
        override fun muted() = mute
        override fun setIndex(index: Int) { level = index; onChange?.invoke() }
        override fun setMuted(muted: Boolean) { mute = muted; onChange?.invoke() }
        override fun listen(onChange: () -> Unit): () -> Unit { this.onChange = onChange; return { this.onChange = null } }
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

    @Test fun `engaging parks the stream in the middle and releasing puts the level back`() {
        bridge.engage(); idle()
        assertEquals(50, stream.level)
        assertTrue(TvVolumeKeyBridge.parked)
        assertTrue(keys.isEmpty(), "parking is not a key")
        bridge.release(); idle()
        assertEquals(5, stream.level)
        assertFalse(TvVolumeKeyBridge.parked)
        assertTrue(keys.isEmpty(), "putting back is not a key")
    }

    @Test fun `a key up or down is one key for the speaker and the stream goes back to the middle`() {
        bridge.engage(); idle()
        stream.key(+1); idle()
        stream.key(-1); idle()
        stream.key(-1); idle()
        assertEquals(listOf(TvVolumeKey.UP, TvVolumeKey.DOWN, TvVolumeKey.DOWN), keys)
        assertEquals(50, stream.level, "the next key has room both ways")
    }

    @Test fun `two steps that land together are two keys, at most four`() {
        bridge.engage(); idle()
        stream.key(+2); idle()
        assertEquals(listOf(TvVolumeKey.UP, TvVolumeKey.UP), keys)
        keys.clear()
        stream.key(-9); idle()
        assertEquals(4, keys.size)
        assertEquals(50, stream.level)
    }

    @Test fun `the mute key is one mute for the speaker and the TV is not left muted`() {
        bridge.engage(); idle()
        stream.muteKey(); idle()
        assertEquals(listOf(TvVolumeKey.MUTE), keys, "the index reading 0 under the mute is not a volume down")
        assertFalse(stream.mute)
        assertEquals(50, stream.level)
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
        assertEquals(5, stream.level)
    }

    @Test fun `a volume the platform hands to a soundbar is left alone`() {
        stream.volumeFixed = true
        bridge.engage(); idle()
        assertFalse(TvVolumeKeyBridge.parked)
        assertEquals(5, stream.level)
        assertTrue(logged.any { "fixed" in it })
    }

    @Test fun `after release a change of the stream is nobody's key`() {
        bridge.engage(); idle()
        bridge.release(); idle()
        stream.key(+1); idle()
        assertTrue(keys.isEmpty())
        assertEquals(6, stream.level)
    }
}
