package dev.jellystructure.ravilo.ui.downloads

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DEB-4248 (DEB-3995 FR-7, FR-17; acceptance 13) — Wi-Fi only is off on a fresh phone, and a phone with no network at all does not say Wi-Fi. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadWifiDefaultTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun `a fresh install reads Wi-Fi only off, and turning it on is remembered`() {
        app.getSharedPreferences("ravilo_downloads", Context.MODE_PRIVATE).edit().clear().commit()
        val prefs = AndroidDownloadPrefs(app)
        assertFalse(prefs.wifiOnly)
        prefs.wifiOnly = true
        assertTrue(AndroidDownloadPrefs(app).wifiOnly)
    }

    @Test fun `no network with Wi-Fi only off reads waiting for a connection, with it on Wi-Fi, and a met requirement reads nothing`() {
        val noNetwork = Requirements.NETWORK
        val noUnmetered = Requirements.NETWORK or Requirements.NETWORK_UNMETERED
        assertEquals(DownloadPhase.WaitingNetwork, RaviloDownloadEngine.waitingPhase(noNetwork, wifiOnly = false))
        assertEquals(DownloadPhase.WaitingWifi, RaviloDownloadEngine.waitingPhase(noUnmetered, wifiOnly = true))
        assertEquals(DownloadPhase.WaitingWifi, RaviloDownloadEngine.waitingPhase(Requirements.NETWORK_UNMETERED, wifiOnly = true))
        assertNull(RaviloDownloadEngine.waitingPhase(0, wifiOnly = false))
        assertNull(RaviloDownloadEngine.waitingPhase(0, wifiOnly = true))
    }
}
