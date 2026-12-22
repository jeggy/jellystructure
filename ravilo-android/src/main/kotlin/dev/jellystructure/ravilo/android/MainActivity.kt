package dev.jellystructure.ravilo.android

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.view.KeyEvent
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.jellystructure.ravilo.ui.IdleState
import dev.jellystructure.ravilo.ui.RestKeyGate
import dev.jellystructure.ravilo.ui.TvIdle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.jellystructure.ravilo.android.castconnect.CastConnectReceiver
import dev.jellystructure.ravilo.player.PassedOverAudioDecoders
import dev.jellystructure.ravilo.player.RaviloExtractorsFactory
import dev.jellystructure.ravilo.player.RaviloRenderers
import dev.jellystructure.ravilo.player.RemoteClockPort
import dev.jellystructure.ravilo.ui.seams.SpeakerClock
import dev.jellystructure.ravilo.ui.RaviloAppContext
import dev.jellystructure.ravilo.ui.RaviloRoot
import dev.jellystructure.ravilo.ui.seams.RaviloPlayerEngine

// R245 amendment (2026-09-18) — a FragmentActivity (itself a ComponentActivity, so setContent is
// unchanged): androidx.mediarouter's MediaRouteButton shows its device chooser as a DialogFragment and
// throws "The activity must be a subclass of FragmentActivity" on the first tap otherwise — the Cast
// button crashed the app outright on a Pixel 9.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        RaviloAppContext.init(this) // also wires SvgDecoder via SingletonImageLoader
        // R31: route player renderers through the GPL-contained FFmpeg decoders (DTS/TrueHD/AC3).
        // DEB-8494 (FR-5) — the picture follows the speaker's clock while a film's sound plays on a Cast speaker.
        RaviloPlayerEngine.renderersFactoryProvider = { ctx, prefer ->
            RaviloRenderers.create(ctx, prefer, RemoteClockPort(SpeakerClock.active, SpeakerClock.positionUs, SpeakerClock.finished))
        }
        // DEB-9198 (FR-R379-2) — the video player alone passes over a platform audio decoder that failed on a mime earlier in this process.
        RaviloPlayerEngine.videoRenderersFactoryProvider = { ctx, prefer ->
            RaviloRenderers.create(ctx, prefer, RemoteClockPort(SpeakerClock.active, SpeakerClock.positionUs, SpeakerClock.finished), passOverFailedAudioDecoders = true)
        }
        RaviloPlayerEngine.audioDecoderFailureRecorder = PassedOverAudioDecoders::record
        RaviloPlayerEngine.extractorsFactoryProvider = { RaviloExtractorsFactory() }

        // DEB-10063 (the-tv-rests FR-3) — the screen is held while the TV is awake, resting or busy, and let go at Released.
        // Go full-screen (leanback style).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    TvIdle.state.collect { s ->
                        if (s == IdleState.Released) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
                while (true) { TvIdle.refresh(); delay(IDLE_TICK_MS) }
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { ctrl ->
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setContent {
            // R213 — test tags become UiAutomator resource ids, so the baseline-profile journey (a separate
            // instrumentation APK) can find the setup, sign-in and Home screens without depending on the language.
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                RaviloRoot()
            }
        }
        // R266 — launched by Cast Connect: the SDK reads its LAUNCH/LOAD intent and calls the load callback.
        CastConnectReceiver.handleIntent(intent)
    }

    // R266 — a cast to a TV already running Ravilo (singleTask).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CastConnectReceiver.handleIntent(intent)
        // DEB-4910 (FR-3) — the hook brought Ravilo up while it was already running: Home inside Ravilo lands on the top of Home.
        if (intent.getBooleanExtra(dev.jellystructure.ravilo.ui.homehook.EXTRA_FROM_HOME_HOOK, false)) {
            dev.jellystructure.ravilo.ui.homehook.HomeHook.requestHome()
        }
    }

    // R266 (FR-R266-2) — the receiver lives while the app is on screen and is stopped with it: never held across a
    // backgrounded player.
    override fun onStart() {
        super.onStart()
        TvIdle.activity()   // DEB-10063 (the-tv-rests FR-1, FR-6) — coming to the foreground starts the idle time again
        CastConnectReceiver.start()
        dev.jellystructure.ravilo.ui.homehook.HomeHook.activityForeground(true)   // DEB-4910 (FR-8)
    }

    // DEB-10063 (the-tv-rests FR-1, FR-5) — any key, down or up, volume included, resets the idle time; the key is then handled as always.
    // DEB-10079 (FR-8) — the first key while the resting face is up only takes the face down: the page never sees it. Volume and mute are Android's.
    private val restKeys = RestKeyGate()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        val consumed = restKeys.consume(TvIdle.state.value, event.keyCode, event.action == KeyEvent.ACTION_DOWN, volume)
        TvIdle.activity()
        return if (consumed) true else super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        // R380 (found live 2026-10-09) — Home ends music the server started on this TV too, not only a Cast LOAD's.
        dev.jellystructure.ravilo.ui.seams.TvCastChannel.appLeftScreen()
        CastConnectReceiver.stop()
        dev.jellystructure.ravilo.ui.homehook.HomeHook.activityForeground(false)  // DEB-4910 (FR-8) — a clean leave, not a close
        super.onStop()
    }
}

private const val IDLE_TICK_MS = 15_000L
