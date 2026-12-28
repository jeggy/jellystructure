package dev.jellystructure.ravilo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.screens.MultiTokenStore
import dev.jellystructure.ravilo.ui.screens.ServerSetupScreen
import dev.jellystructure.ravilo.ui.screens.ServerInviteInbox
import dev.jellystructure.ravilo.ui.screens.serverUrlFromAddress
import dev.jellystructure.shared.tv.TvApiClient

/** Platform-specific: creates the HttpClient configured for the given target. */
expect fun createTvApiClient(baseUrl: String, deviceTokenProvider: () -> String?): TvApiClient

/** Platform-provides the jellystructure server base URL. Returns empty string if not yet configured. */
expect fun raviloBaseUrl(): String

/** Persists a user-entered server URL. */
expect fun saveBaseUrl(url: String)

/** Token storage — platform-specific persist across restarts. */
expect object TokenStore {
    fun get(): String?
    fun set(token: String)
    fun clear()
}

/**
 * Phase 141/R175 — a stable id for this physical device, generated once and persisted forever
 * (unlike the retired pairing flow's server-minted id). The server folds it — together with the
 * signed-in user — into the Jellyfin identity it authenticates under, so re-logins (e.g. `Add user`
 * on a shared TV) are recognized as the same device instead of minting an unrelated one each time.
 */
expect object DeviceIdStore {
    fun get(): String
}

/** A short, human-readable label for this device/platform, sent at login so the server's device list
 *  (Phase 143) shows something friendlier than "Ravilo TV <id>" when nothing better is known. */
expect fun deviceDisplayName(): String

private val HEX_CHARS = "0123456789abcdef"

/** Portable across every KMP target — used by each [DeviceIdStore] actual to mint a fresh id on first
 *  use; storage (where it's persisted) is the only platform-specific part. */
internal fun randomDeviceId(): String {
    val bytes = kotlin.random.Random.nextBytes(16)
    return buildString {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }
}

// ─── R80: Browser history / URL navigation seam ──────────────────────────────

/** Push a hash route into browser history. No-op on non-web targets. */
expect fun pushRoute(route: String)

/** Replace the current history entry's hash without adding a new entry. No-op on non-web targets. */
expect fun replaceRoute(route: String)

/**
 * DEB-1738 (FR-1) — the location's hash without its leading `#` (so `/movie/<id>`), read once at load by the web app,
 * or `null` when there is none. Every target without a URL answers `null`.
 */
expect fun initialRoute(): String?

/**
 * Install a listener that fires whenever the browser's current hash URL changes (back/forward/manual).
 * Returns an unsubscribe function. No-op (and returns `{}`) on non-web targets.
 */
expect fun installHashListener(onRoute: (String) -> Unit): () -> Unit

/**
 * Bug fix: the app's whole back-navigation stack was driven only by `Key.Back` KeyEvents (RaviloApp's
 * root `.onKeyEvent{}`), which a TV remote's physical back key genuinely sends — but on Android phones
 * with gesture navigation (the default since Android 10, and Pixel's default), a back-swipe is handled
 * entirely by the system's OnBackPressedDispatcher/predictive-back and never reaches Compose as a
 * KeyEvent at all. Confirmed live: on the Pixel 9, back did nothing on the standalone Live TV Guide
 * screen (or any screen without its own explicit back affordance). PlatformBackHandler bridges the
 * platform's native back gesture into the same pop() the D-pad/remote path already uses — a no-op on
 * platforms where system back doesn't bypass Compose's key-event system (web: browser back already
 * goes through installHashListener above).
 */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/**
 * Bug fix: pressing back at the root of the stack (Home, nothing left to pop) fell through to
 * Android's own default back behavior. R260's dev review measured what that default actually is on a
 * launcher-affinity root activity (both the TV and phone apps are `LEANBACK_LAUNCHER`/launcher-category,
 * `targetSdk 36`, `OnBackInvokedDispatcher`): the Activity is **finished** — `dumpsys activity
 * activities` lists no record for it afterward — not backgrounded via `moveTaskToBack` as an earlier
 * version of this comment assumed. Either way the app wasn't closing on purpose: a finish leaves the
 * process/Recents entry behind for `onCreate` to cold-start back into the profile picker, which reads
 * identically to "the app closed" from the viewer's chair. Returns an action that properly closes the
 * app; a no-op on web, where there's no equivalent to "close the tab" and back is already handled by
 * browser history (see [PlatformBackHandler]'s doc comment).
 */
@Composable
expect fun rememberExitAction(): () -> Unit

/** DEB-5850 (FR-7) — Connect's check: a Ravilo server answers `/api/health` here, within 8 s. Not on Ravilo Web (CORS). */
internal suspend fun probeServer(url: String): Boolean =
    kotlinx.coroutines.withTimeoutOrNull(8_000L) { createTvApiClient(url) { null }.healthOk() } ?: false

/** DEB-8528 (FR-R279-12) — no server and no viewer yet: the language this device last drew in, else English. Read only; setup never writes it. */
internal fun setupLanguage(): String =
    dev.jellystructure.ravilo.i18n.resolveLanguage(null, dev.jellystructure.ravilo.i18n.LastLanguage.read())

/** DEB-5002 (FR-3) — repair an old saved address on its first startup read. */
internal fun cleanSavedBaseUrl(saved: String, persist: (String) -> Unit): String {
    val clean = serverUrlFromAddress(saved).orEmpty()
    if (clean != saved) persist(clean)
    return clean
}

@Composable
fun RaviloRoot() {
    // DEB-11092 (DEB-9778 FR-19) — the video player's retired switches (`old_video_player`, and `new_video_player` before it) are no longer read; the first start takes them out of the device store.
    remember { dev.jellystructure.ravilo.ui.screens.forgetRetiredVideoPlayerKeys() }
    var baseUrl by remember { mutableStateOf(cleanSavedBaseUrl(raviloBaseUrl(), ::saveBaseUrl)) }
    // R340 (FR-R340-3) — "Everyone on this TV" lands here, and the setup screen says what just happened.
    var signedOutEveryone by remember { mutableStateOf(false) }
    // R349 (FR-R349-8) — the address in use before *Wrong server?*, offered back in the setup field (kept in memory
    // only; *Everyone on this TV* forgets it on purpose, R340).
    var lastAddress by remember { mutableStateOf("") }
    // DEB-5850 (FR-5, FR-6) — the address an invite link carried. Taken once, and only while no address is saved; it fills the setup field and
    // nothing is saved until Connect. Read here as well as collected below so a link that opened the app is in the field on its first frame.
    var invite by remember { mutableStateOf(ServerInviteInbox.takeFor(baseUrl)) }
    val offered by ServerInviteInbox.origin.collectAsState()
    LaunchedEffect(offered, baseUrl) { if (offered != null) ServerInviteInbox.takeFor(baseUrl)?.let { invite = it } }

    if (baseUrl.isEmpty()) {
        // DEB-4912 (FR-12) — no server yet, so no navigation stack either: Apps opens in place of the setup screen and Back returns to it.
        var appsOpen by remember { mutableStateOf(false) }
        val appsModel = dev.jellystructure.ravilo.ui.apps.TvApps.model
        val reachable = androidx.compose.runtime.remember(appsOpen) { dev.jellystructure.ravilo.ui.apps.TvApps.reachable() }
        dev.jellystructure.ravilo.ui.i18n.WithLocale(setupLanguage()) {
        androidx.compose.runtime.CompositionLocalProvider(
            dev.jellystructure.ravilo.ui.components.LocalOpenApps provides (if (reachable && !appsOpen) { { appsOpen = true } } else null),
        ) {
        androidx.compose.foundation.layout.Box {
            if (appsOpen && appsModel != null) dev.jellystructure.ravilo.ui.apps.AppsFlow(appsModel, onExit = { appsOpen = false }, topBar = null, backHintKey = "apps.back_to_setup")
            else key(invite) {
                ServerSetupScreen(
                    notice = if (signedOutEveryone) str("toast.signed_out_all") else null,
                    initialAddress = invite ?: lastAddress,
                    fromInvite = invite != null,
                    probe = if (isWebPlatform) null else ::probeServer,
                    onUrlSaved = { url ->
                        saveBaseUrl(url)
                        signedOutEveryone = false
                        invite = null
                        baseUrl = url
                    },
                )
            }
            // R337 — GNOME's window is drawn by Ravilo, here too: without these the first screen a new viewer sees could
            // be neither moved nor closed (seen in the Fedora container, 2026-09-30). Nothing on any other platform.
            dev.jellystructure.ravilo.ui.seams.DesktopTitleStrip()
            dev.jellystructure.ravilo.ui.seams.DesktopWindowFrame()
        }
        }
        }
        return
    }

    val apiClient = remember(baseUrl) {
        createTvApiClient(baseUrl) {
            MultiTokenStore.getActive()?.deviceToken ?: TokenStore.get()
        }
    }
    RaviloApp(
        apiClient = apiClient,
        onChangeServer = {
            lastAddress = baseUrl
            saveBaseUrl("")
            baseUrl = ""
        },
        onSignedOutEveryone = {
            lastAddress = ""
            saveBaseUrl("")
            signedOutEveryone = true
            baseUrl = ""
        },
    )
}
