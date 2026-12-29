package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.ChipLabel
import dev.jellystructure.ravilo.ui.components.rememberChipLook
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.focus.dialogOpens
import dev.jellystructure.ravilo.ui.focus.GROW_CONTROL
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusFace
import dev.jellystructure.ravilo.ui.focus.keepsFocusInside
import dev.jellystructure.ravilo.ui.components.PageTitle
import dev.jellystructure.ravilo.ui.theme.accentGradient
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import dev.jellystructure.shared.tv.RaviloThemes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.horizontalScroll
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import dev.jellystructure.ravilo.ui.components.LoadErrorState
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.loadErrorKindOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import dev.jellystructure.ravilo.ui.homehook.HomeHook
import dev.jellystructure.ravilo.ui.homehook.HomeHookState
import dev.jellystructure.ravilo.ui.homehook.HomeHookToggle
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import dev.jellystructure.ravilo.ui.focus.horizontalStaysInside
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.i18n.LastLanguage
import dev.jellystructure.ravilo.i18n.SUPPORTED_LANGUAGES
import dev.jellystructure.ravilo.ui.components.InstallCardIfEligible
import dev.jellystructure.ravilo.ui.components.handCursor
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.isWebPlatform
import dev.jellystructure.ravilo.ui.seams.windowDragArea
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.shared.tv.RaviloConfig
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.STILL_WATCHING_EPISODES
import dev.jellystructure.shared.tv.STILL_WATCHING_MAX
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** DEB-8928 (FR-5a) — the quiet time after the last step of the still-watching count before its one write. */
internal const val STILL_WATCHING_DEBOUNCE_MS = 1_000L

sealed class SettingsState {
    data object Loading : SettingsState()
    data class Loaded(val config: RaviloConfig) : SettingsState()
    data class Error(val message: String, val kind: LoadErrorKind = LoadErrorKind.GENERIC) : SettingsState()
}

class SettingsStore(
    private val apiClient: TvApiClient,
    private val onWriteFailed: (Throwable?) -> Unit = { dev.jellystructure.ravilo.ui.music.writeFailedToast(it) },
    /** DEB-8928 (FR-5a) — how long after the last step of the still-watching count its one write goes out. */
    private val stillWatchingDebounceMs: Long = STILL_WATCHING_DEBOUNCE_MS,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<SettingsState>(SettingsState.Loading)
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    init { load() }

    // R280 (FR-R280-3) — the error surface offers Retry, so the load has to be reachable.
    fun load() {
        _state.value = SettingsState.Loading
        scope.launch {
            _state.value = runCatching { SettingsState.Loaded(apiClient.getConfig()) }
                .getOrElse { SettingsState.Error(it.message ?: "", loadErrorKindOf(it)) }
        }
    }

    /** R33 live refresh: re-pull config in place (no Loading flash) when the layout changes elsewhere. */
    fun refresh(silent: Boolean = true) {
        if (!silent) { load(); return }
        scope.launch {
            // DEB-8928 (FR-5a) — while a run of count steps waits or is in flight the pushed config does not move the
            // number (the echo of an earlier step must not undo a later one); when the run ends the config is read again.
            val epoch = withContext(serial) { countEpoch.also { if (countRun != null) pushHeld = true } }
            val fetched = runCatching { apiClient.getConfig() }.getOrNull() ?: return@launch
            withContext(serial) {
                if (epoch != countEpoch) { refresh(); return@withContext }   // a run ended meanwhile: this read may predate its write
                val run = countRun
                _state.value = SettingsState.Loaded(
                    if (run == null) fetched
                    else fetched.copy(stillWatchingEpisodes = (_state.value as? SettingsState.Loaded)?.config?.stillWatchingEpisodes ?: fetched.stillWatchingEpisodes),
                )
            }
        }
    }

    /** DEB-5835 (FR-7) — a failed write puts the config back to [before] (unless a newer change moved it on) and says so. */
    private fun write(before: RaviloConfig, after: RaviloConfig, undo: () -> Unit = {}, call: suspend () -> Unit) {
        scope.launch {
            val failure = runCatching { call() }.exceptionOrNull() ?: return@launch
            if ((_state.value as? SettingsState.Loaded)?.config == after) _state.value = SettingsState.Loaded(before)
            undo()
            onWriteFailed(failure)
        }
    }

    fun saveSkin(skin: Skin, onUndo: (Skin) -> Unit = {}) {
        val cur = (_state.value as? SettingsState.Loaded)?.config ?: return
        val updated = cur.copy(viewerSkinOverride = skin)
        _state.value = SettingsState.Loaded(updated)
        write(cur, updated, undo = { onUndo(cur.effectiveSkin()) }) { apiClient.putViewerSettings(skin = skin) }
    }

    /**
     * R338 (FR-R338-3/5) — the theme settings; only the fields given change. Applied here at once (the drawn theme
     * follows the returned config) and confirmed by the server's push. Returns the updated config, or null when
     * Settings has not loaded.
     */
    fun saveTheme(theme: String? = null, follow: Boolean? = null, light: String? = null, dark: String? = null, onUndo: (RaviloConfig) -> Unit = {}): RaviloConfig? {
        val cur = (_state.value as? SettingsState.Loaded)?.config ?: return null
        val updated = cur.copy(
            theme = theme ?: cur.theme, themeFollow = follow ?: cur.themeFollow,
            themeLight = light ?: cur.themeLight, themeDark = dark ?: cur.themeDark,
        )
        _state.value = SettingsState.Loaded(updated)
        write(cur, updated, undo = { onUndo(cur) }) { apiClient.putViewerSettings(theme = theme, themeFollow = follow, themeLight = light, themeDark = dark) }
        return updated
    }

    fun saveAutoplayNext(v: Boolean) {
        val cur = (_state.value as? SettingsState.Loaded)?.config ?: return
        val updated = cur.copy(autoplayNext = v)
        _state.value = SettingsState.Loaded(updated)
        write(cur, updated) { apiClient.putViewerSettings(autoplayNext = v) }
    }

    /** DEB-8666 (FR-5) — a still-watching count taken and written at once (0 = never): put back when the write fails. */
    fun saveStillWatchingEpisodes(n: Int) = takeStillWatching(n, atOnce = true)

    /**
     * DEB-8928 (FR-5a) — the switch *Ask if I'm still watching*: off writes 0, on writes the household default
     * (`still_watching_default`, so the viewer follows it again), both at once.
     */
    fun setStillWatchingAsk(on: Boolean) {
        val cur = (_state.value as? SettingsState.Loaded)?.config ?: return
        takeStillWatching(if (!on) 0 else cur.stillWatchingDefault.takeIf { it in 1..STILL_WATCHING_MAX } ?: STILL_WATCHING_EPISODES, atOnce = true)
    }

    /** DEB-8928 (FR-5a) — one step of the count, −1 or +1: stops at 1 and 99, shows at once, writes 1 s after the last step. */
    fun stepStillWatching(delta: Int) {
        val cur = (_state.value as? SettingsState.Loaded)?.config?.stillWatchingEpisodes ?: return
        setStillWatchingCount(cur + delta)
    }

    /** DEB-8928 (FR-5a) — the count typed or stepped to [n] (clamped to 1–99): shown at once, written with the rest of its run. */
    fun setStillWatchingCount(n: Int) {
        val cur = (_state.value as? SettingsState.Loaded)?.config?.stillWatchingEpisodes ?: return
        val to = n.coerceIn(1, STILL_WATCHING_MAX)
        if (to != cur) takeStillWatching(to, atOnce = false)
    }

    /** DEB-8928 (FR-5a) — focus left the count: a waiting run is written now. */
    fun commitStillWatching() {
        scope.launch(serial) { countRun?.let { flushCount(it) } }
    }

    /** A run of changes to the count: [before] is the number the run started from, [pending] the one not yet sent. */
    private class CountRun(val before: Int) {
        var pending: Int? = null
        var inFlight = 0
        var timer: Job? = null
    }

    // The run's bookkeeping is touched on [serial] only. The shown number is set in the caller, so it changes at once.
    private val serial = Dispatchers.Default.limitedParallelism(1)
    private var countRun: CountRun? = null
    private var countEpoch = 0
    private var pushHeld = false
    private val countWrites = Mutex()

    private fun takeStillWatching(n: Int, atOnce: Boolean) {
        var before = 0
        var taken = false
        _state.update { s ->
            if (s is SettingsState.Loaded) { before = s.config.stillWatchingEpisodes; taken = true; SettingsState.Loaded(s.config.copy(stillWatchingEpisodes = n)) } else s
        }
        if (!taken) return
        scope.launch(serial) {
            val run = countRun ?: CountRun(before).also { countRun = it }
            run.pending = n
            run.timer?.cancel()
            run.timer = null
            if (atOnce) flushCount(run) else run.timer = launch { delay(stillWatchingDebounceMs); flushCount(run) }
        }
    }

    /** Sends what the run has pending, in the order the writes were taken; on [serial]. */
    private fun flushCount(run: CountRun) {
        val n = run.pending ?: return
        run.pending = null
        run.timer?.cancel()
        run.timer = null
        run.inFlight++
        scope.launch(serial) {
            val failure = countWrites.withLock { runCatching { apiClient.putViewerSettings(stillWatchingEpisodes = n) }.exceptionOrNull() }
            run.inFlight--
            if (failure != null) {
                // A failed run puts back the number it started from — unless a later step has moved the number on.
                if (run.pending == null) _state.update { s ->
                    if (s is SettingsState.Loaded && s.config.stillWatchingEpisodes == n) SettingsState.Loaded(s.config.copy(stillWatchingEpisodes = run.before)) else s
                }
                onWriteFailed(failure)
            }
            if (run.pending == null && run.inFlight == 0) {
                countRun = null
                countEpoch++
                if (pushHeld) { pushHeld = false; refresh() }
            }
        }
    }

    /** R161: a per-user viewer override, resolved server-side (R162) against the admin override then
     *  the global default. Re-localizing the whole UI happens automatically: RaviloApp's live-config
     *  push re-pulls `getConfig()` after any settings write and re-sets `WithLocale(cfg.uiLanguage)`. */
    fun saveUiLanguage(lang: String) {
        val cur = (_state.value as? SettingsState.Loaded)?.config ?: return
        val updated = cur.copy(uiLanguage = lang)
        _state.value = SettingsState.Loaded(updated)
        // R279 — remembered device-wide the moment it is chosen, not only when the config push comes
        // back: choosing a language and then signing out must not drop the screen back to English.
        val was = LastLanguage.read()
        LastLanguage.remember(lang)
        write(cur, updated, undo = { was?.let { LastLanguage.remember(it) } }) { apiClient.putViewerSettings(uiLanguage = lang) }
    }

    /** R161 — "Unpair this TV". Delegates to [unpairAllSessions] (also used by R170's avatar
     *  ProfileMenu, which unpairs without loading the rest of Settings' state). */
    suspend fun unpairDevice() = unpairAllSessions(apiClient)

    /** R191 — "Sign out" (this profile only). Delegates to [signOutActiveSession]. */
    suspend fun signOutActiveSession() = dev.jellystructure.ravilo.ui.screens.signOutActiveSession(apiClient)
}

/**
 * R161/R170 — revokes every session this device holds (not just the active one), then clears the
 * local store. Distinct from per-session Sign out ([signOutActiveSession]). Best-effort per token —
 * a failed revoke for one session doesn't stop the others; the local store is cleared regardless so
 * the device always ends up back at the pairing gate.
 */
suspend fun unpairAllSessions(apiClient: TvApiClient) {
    val sessions = MultiTokenStore.getAll()
    for (session in sessions) {
        runCatching { apiClient.unpair(session.deviceToken) }
    }
    MultiTokenStore.clear()
    sessions.forEach {
        PlaybackPrefsStore.clearProfile(it.userId)   // R181 — local playback memory
        HomeSnapshotCache.clear(it.userId)           // R212 — cached Home snapshot
        dev.jellystructure.ravilo.ui.music.MusicSnapshots.device.clear(it.userId)   // DEB-4091 (FR-5) — and the music copy
    }
    dev.jellystructure.ravilo.ui.music.forgetListening()   // R340 — as signOutActiveSession does; the next viewer starts in video mode
}

/**
 * R191 — signs out ONLY the currently active profile: best-effort revokes its session server-side
 * (`TvApiClient.signOutSession`) and forgets it locally, leaving every other cached profile on this
 * device untouched — unlike [unpairAllSessions], which tears down every profile. The revoke is
 * best-effort (mirroring [unpairAllSessions]'s own `runCatching`): a network failure never blocks
 * the local sign-out, it just leaves a stale token to be cleaned up later (e.g. by the Phase 143
 * admin console). Returns whether any other profile is still cached locally, so the caller can
 * route to the profile picker instead of all the way back to the login gate.
 */
suspend fun signOutActiveSession(apiClient: TvApiClient): Boolean {
    val active = MultiTokenStore.getActive() ?: return MultiTokenStore.getAll().isNotEmpty()
    runCatching { apiClient.signOutSession(active.userId) }
    MultiTokenStore.remove(active.userId)
    PlaybackPrefsStore.clearProfile(active.userId)   // R181 — local playback memory doesn't outlive the profile
    HomeSnapshotCache.clear(active.userId)           // R212 — cached Home snapshot doesn't outlive the profile either
    dev.jellystructure.ravilo.ui.music.MusicSnapshots.device.clear(active.userId)   // DEB-4091 (FR-5) — nor does the music copy
    dev.jellystructure.ravilo.ui.music.forgetListening()   // R321 (FR-R321-1) — the next viewer starts in video mode
    return MultiTokenStore.getAll().isNotEmpty()
}

@Composable
fun SettingsScreen(
    store: SettingsStore,
    displayName: String,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    onSkinChange: (Skin) -> Unit = {},
    // R338 — the theme settings changed here; the caller redraws in them at once.
    onThemeChange: (RaviloConfig) -> Unit = {},
    // R340 (FR-R340-3) — fires after "Everyone on this TV": every session this device holds is revoked
    // (store.unpairDevice() has completed); the caller forgets the server and returns to server setup.
    onSignedOutEveryone: () -> Unit = {},
    // R234 (FR-R234-4) — every platform (TV included); opens the dedicated Change password screen.
    onChangePassword: () -> Unit = {},
    // DEB-2233 (FR-6, amendment 2026-10-29) — *Sign in a TV* directly after the password place. Non-null only in a wide
    // Ravilo Web window, where Profile is not the page the avatar opens; null draws nothing and leaves the chain as it was.
    onSignInTv: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    // Bug fix: Sign out used to fire immediately on Select, no confirmation at all — unlike Unpair,
    // even though "Sign out" here means the same thing (the string is literally "Sign out / Unpair")
    // and needs the Jellyfin username+password to recover. Confirmed live on soveværelse TV: an
    // ordinary D-pad navigation slip signed the device out with zero warning. Same confirm-overlay
    // treatment as Unpair now applies.
    var showSignOutConfirm by remember { mutableStateOf(false) }
    // R263 (FR-R263-8) — the only way back to the install card once dismissed.
    var showInstallCard by remember { mutableStateOf(false) }
    // DEB-4910 (FR-2) — the plain-words screen before Android's own accessibility warning.
    var showHomeHookDisclosure by remember { mutableStateOf(false) }

    // R33: silently re-pull settings when the user's config changes elsewhere.
    val live = dev.jellystructure.ravilo.ui.LocalLiveConfig.current
    LaunchedEffect(live) { live?.collect { store.refresh(silent = true) } }

    // Bug fix: this "‹ Back" label had no dpadFocusable/onClick at all — a purely decorative dead
    // affordance on every input platform. Also gives Loading/Error something to focus (previously
    // nothing was focused until SettingsContent's first control, once Loaded).
    val backFR = remember { FocusRequester() }
    var backFocused by rememberFocusVisual()
    // R350 re-test (FR-R350-16) — Settings opens at the top with focus on its first control, ‹ Back, and keeps it once
    // the settings load (SettingsContent used to move it to the Playback toggle, scrolling the page to the middle with
    // a setting one stray OK away from flipping). Down from Back enters the first section ([firstFR]).
    LaunchedEffect(Unit) { runCatching { backFR.requestFocus() } }
    val firstFR = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    // R229 bug fix: 80dp/side was sized for a TV's 10-foot canvas and never adapted for a phone
    // window — on a ~360-400dp-wide handset it left ~200dp for content, which is what pushed the
    // Appearance/Language pill rows and the toggle pills into the squeezed/character-wrapped state
    // reported live. LocalCompact (< 600dp width, R145) already exists for exactly this.
    val compact = LocalCompact.current
    val deskLayout = dev.jellystructure.ravilo.ui.theme.isDesktopLayout
    // Bug fix (found via live TV testing) — this Column had no scroll at all: on a display short
    // enough that Playback is the last visible section, the whole Account block (identity, Change
    // password, Sign out) and the Unpair section below it were composed but permanently off-screen
    // with no way to reveal them — not a D-pad dead-end alone (see the explicit onUp/onDown chain
    // added below), but a hard requirement for it, since even correct focus navigation can't show
    // what never scrolls into view.
    val scrollState = rememberScrollState()
    // R386 (FR-R386-9) — *Check for Updates…* in the phone family: the page scrolls to About, where the check shows.
    val aboutRequested by dev.jellystructure.ravilo.ui.components.SoftwareUpdate.aboutRequested.collectAsState()
    LaunchedEffect(aboutRequested, state is SettingsState.Loaded) {
        if (aboutRequested && state is SettingsState.Loaded) {
            kotlinx.coroutines.delay(150)   // the sections have measured by now
            scrollState.animateScrollTo(scrollState.maxValue)
            dev.jellystructure.ravilo.ui.components.SoftwareUpdate.aboutShown()
        }
    }
    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .horizontalStaysInside()   // DEB-10670 (FR-1) — Left/Right on a control with nothing beside it do nothing
                .padding(horizontal = if (compact) 20.dp else if (deskLayout) 28.dp else 80.dp, vertical = if (deskLayout) 0.dp else 40.dp)
                // R337 — a computer's Settings is a column of its own width (the mockup's 600 dp sheet), under the toolbar.
                .then(if (deskLayout) Modifier.padding(top = 58.dp, bottom = 28.dp).widthIn(max = 640.dp) else Modifier),
        ) {
            // DEB-11547 (FR-1, FR-3, FR-13) — on the TV Back is a text link: the theme's focusRing face behind the word, the word faceInk, no ring; it rests on the
            // gutter, so it grows away from it. The phone keeps its ring.
            val backTv = LocalLayoutFamily.current == LayoutFamily.TV
            val backFace = rememberFocusFace(backTv && backFocused, RoundedCornerShape(8.dp), Color.Transparent, colors.focusRing, GROW_CONTROL, 0f)
            if (!deskLayout) Text(
                "‹ ${str("action.back")}",
                color = if (backTv || !backFocused) colors.textSecondary else colors.text,
                fontSize = 13.sp,
                modifier = (if (backTv) backFace.modifier else Modifier.focusRing(backFocused, RoundedCornerShape(6.dp), colors.focusRing, 2.dp))
                    .dpadFocusable(
                        focusRequester = backFR,
                        onFocused = { backFocused = true }, onBlurred = { backFocused = false },
                        onSelect = onBack,
                        onDown = {
                            if (state is SettingsState.Loaded) runCatching { firstFR.requestFocus() }
                            else focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .then(if (backTv) backFace.inkedBy(colors.textSecondary, colors.faceInk) else Modifier),
            )
            Spacer(Modifier.height(8.dp))
            PageTitle(str("nav.settings"))   // R364 (FR-R364-4) — the TV's heading was the platform's default font
            Spacer(Modifier.height(if (deskLayout) 22.dp else 40.dp))

            when (val s = state) {
                is SettingsState.Loading -> dev.jellystructure.ravilo.ui.components.SettingsLoadingRows()
                is SettingsState.Error   -> LoadErrorState(s.kind, onRetry = { store.load() }, onBack = onBack)
                is SettingsState.Loaded  -> SettingsContent(
                    config = s.config,
                    displayName = displayName,
                    store = store,
                    onSignOut = { showSignOutConfirm = true },
                    onSkinChange = onSkinChange,
                    onThemeChange = onThemeChange,
                    onChangePassword = onChangePassword,
                    onSignInTv = onSignInTv,
                    onInstallRavilo = { showInstallCard = true },
                    onHomeHookDisclosure = { showHomeHookDisclosure = true },
                    // Desktop layout draws no Back here (the toolbar has it), so the first section has nothing above it.
                    topFR = if (deskLayout) null else backFR,
                    firstFR = firstFR,
                )
            }
        }
        if (showInstallCard) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                    .dpadFocusable(onBack = { showInstallCard = false }),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.padding(40.dp).widthIn(max = 480.dp)) {
                    InstallCardIfEligible(forceShow = true, onDismiss = { showInstallCard = false })
                }
            }
        }
        if (showHomeHookDisclosure) {
            HomeHookDisclosure(
                needsRestart = HomeHook.controller?.needsRestart() == true,
                onContinue = { showHomeHookDisclosure = false; HomeHook.controller?.continueToAndroid() },
                onCancel = { showHomeHookDisclosure = false },
            )
        }
        // R337 — the desktop's toolbar (Back, Play on…) in place of the page's own Back.
        if (deskLayout) dev.jellystructure.ravilo.ui.components.AppBar()
        // R161: 2-D nav is "steps out one level" for Back/Esc — the confirm overlay owns input while
        // shown (dpadFocusable's onBack on Cancel closes it) and defaults focus to the non-destructive
        // Cancel choice.
        // R340 (FR-R340-2/3) — in the TV layout Settings' Sign out opens the same dialog as the profile menu:
        // this profile only, or everyone on this TV (the old Unpair, plus the server forgotten). The phone
        // keeps R304's one-profile sign-out, worded as its Profile page words it.
        if (showSignOutConfirm) {
            if (!LocalHandset.current) {
                SignOutChoiceOverlay(
                    displayName = displayName,
                    onCancel = { showSignOutConfirm = false },
                    // R191 — revoke + forget only this profile; onSignOut decides Login vs ProfilePicker.
                    onOnly = { showSignOutConfirm = false; scope.launch { store.signOutActiveSession(); onSignOut() } },
                    onEveryone = { showSignOutConfirm = false; scope.launch { store.unpairDevice(); onSignedOutEveryone() } },
                )
            } else {
                ConfirmOverlay(
                    title = str("profile.signout_title"),
                    description = str("profile.signout_body"),
                    confirmLabel = str("profile.signout_confirm"),
                    onCancel = { showSignOutConfirm = false },
                    onConfirm = {
                        showSignOutConfirm = false
                        scope.launch { store.signOutActiveSession(); onSignOut() }
                    },
                )
            }
        }
    }
}

/**
 * DEB-4910 (FR-2) — the plain-words screen that comes before Android's own accessibility warning, and the in-app disclosure
 * Google Play asks for. It says what the hook does and, as plainly, what it does not read. Focus lands on *Continue*; Back is *Not now*.
 */
@Composable
internal fun HomeHookDisclosure(needsRestart: Boolean = false, onContinue: () -> Unit, onCancel: () -> Unit) {
    val colors = RaviloTheme.colors
    val continueFR = remember { FocusRequester() }
    val cancelFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { continueFR.requestFocus() } }
    Box(
        modifier = Modifier.fillMaxSize().dialogOpens().background(colors.overlay).keepsFocusInside(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .dialogOpens(rise = true)
                .widthIn(max = 640.dp)
                .background(colors.surface, RoundedCornerShape(14.dp))
                .padding(32.dp),
        ) {
            Text(str("home_hook.disclosure_title"), color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(str("home_hook.disclosure_body"), color = colors.text, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            // DEB-5061 (FR-2) — Android does not list Ravilo yet: one restart first. Once it does, the next step names where to look.
            if (needsRestart) {
                Text(str("home_hook.disclosure_restart"), color = colors.textSecondary, fontSize = 14.sp)
            } else {
                Text(str("home_hook.disclosure_next"), color = colors.textSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(str("home_hook.disclosure_find"), color = colors.textSecondary, fontSize = 14.sp)
            }
            Spacer(Modifier.height(28.dp))
            if (LocalLayoutFamily.current == LayoutFamily.TV) {
                // DEB-11330 (FR-4) — the TV's dialog buttons are RaviloButtons: Continue is the primary, Not now rests on `surfaceVariant`, focus is the white face.
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RaviloButton(
                        str("home_hook.disclosure_continue"), continueFR, ButtonStyle.PRIMARY,
                        onRight = { runCatching { cancelFR.requestFocus() } }, onSelect = onContinue, onBack = onCancel,
                    )
                    RaviloButton(
                        str("home_hook.disclosure_cancel"), cancelFR, ButtonStyle.NEUTRAL,
                        onLeft = { runCatching { continueFR.requestFocus() } }, onSelect = onCancel, onBack = onCancel,
                    )
                }
            } else
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                var continueFocused by rememberFocusVisual()
                Box(
                    modifier = Modifier
                        .background(colors.accent, RoundedCornerShape(8.dp))
                        .focusRing(continueFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp)
                        .dpadFocusable(
                            focusRequester = continueFR,
                            onFocused = { continueFocused = true },
                            onBlurred = { continueFocused = false },
                            onRight = { runCatching { cancelFR.requestFocus() } },
                            onSelect = onContinue,
                            onBack = onCancel,
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) { Text(str("home_hook.disclosure_continue"), color = colors.onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                var cancelFocused by rememberFocusVisual()
                Box(
                    modifier = Modifier
                        .background(colors.surfaceVariant, RoundedCornerShape(8.dp))
                        .focusRing(cancelFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp)
                        .dpadFocusable(
                            focusRequester = cancelFR,
                            onFocused = { cancelFocused = true },
                            onBlurred = { cancelFocused = false },
                            onLeft = { runCatching { continueFR.requestFocus() } },
                            onSelect = onCancel,
                            onBack = onCancel,
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) { Text(str("home_hook.disclosure_cancel"), color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/**
 * R337 — what a computer's Settings window holds (`DesktopSettingsWindow`; the mockup's T·e and T·h). The same
 * settings as the page on a TV and a phone, written through the same [SettingsStore] — this is only their desktop form.
 *
 * - **The Mac**: three tabs in the window's bar — *General* (theme, language), *Playback* (the playback and listening
 *   switches), *Account* (who is signed in, an update when there is one, the password, Sign out).
 * - **GNOME**: one page, the same three under their headings, as a preferences dialog with few rows is.
 *
 * Change password and Sign out are the app's own pages and questions, so they close this window and hand over.
 */
@Composable
fun DesktopSettingsPanel(
    store: SettingsStore,
    displayName: String,
    onSkinChange: (Skin) -> Unit,
    onThemeChange: (RaviloConfig) -> Unit,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
    onClose: () -> Unit,
    // DEB-2233 (FR-6, amendment 2026-10-29, finding F6) — the desktop app's Profile has no account rows, so this window
    // carries *Sign in a TV* after the password place; null draws nothing.
    onSignInTv: (() -> Unit)? = null,
) {
    // The window is a desktop surface whatever the app's own window is doing (it may be as narrow as a phone).
    androidx.compose.runtime.CompositionLocalProvider(
        dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily provides dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP,
        LocalCompact provides false,
        LocalHandset provides false,
    ) {
        val colors = RaviloTheme.colors
        val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
        val state by store.state.collectAsState()
        val live = dev.jellystructure.ravilo.ui.LocalLiveConfig.current
        LaunchedEffect(live) { live?.collect { store.refresh(silent = true) } }
        val mac = dev.jellystructure.ravilo.ui.isMacPlatform
        // FR-R386-9 — *Check for Updates…* opens this window on About.
        val aboutRequested by dev.jellystructure.ravilo.ui.components.SoftwareUpdate.aboutRequested.collectAsState()
        var tab by remember { mutableStateOf(if (aboutRequested && mac) 3 else 0) }
        LaunchedEffect(aboutRequested) {
            if (aboutRequested) { if (mac) tab = 3; dev.jellystructure.ravilo.ui.components.SoftwareUpdate.aboutShown() }
        }
        val tabs = listOf(
            dev.jellystructure.ravilo.ui.components.DeskIcon.SIDEBAR to str("settings.general"),
            dev.jellystructure.ravilo.ui.components.DeskIcon.PLAY to str("settings.playback"),
            dev.jellystructure.ravilo.ui.components.DeskIcon.PERSON to str("settings.account"),
            // R386 (FR-R386-6, D5) — About, after Account: the version, the Software update block and the server.
            dev.jellystructure.ravilo.ui.components.DeskIcon.INFO to str("mac.update.about"),
        )

        @Composable
        fun heading(text: String, first: Boolean = false) {
            if (!first) Spacer(Modifier.height(20.dp))
            Text(text, color = colors.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = ui)
            Spacer(Modifier.height(10.dp))
        }
        @Composable
        fun note(text: String) = Text(text, color = colors.textDim, fontSize = 12.sp, fontFamily = ui, modifier = Modifier.padding(start = 2.dp, top = 6.dp))

        @Composable
        fun general(config: RaviloConfig) {
            if (config.allowSkinOverride && config.hasThemes()) {
                DeskThemeSection(config, store, remember { FocusRequester() }, onThemeChange)
                Spacer(Modifier.height(20.dp))
            } else if (config.allowSkinOverride) {
                // A server from before R338: the three skins.
                heading(str("settings.appearance"), first = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Skin.entries.forEach { skin ->
                        DeskChoice(skin.name.lowercase().replaceFirstChar { it.uppercaseChar() }, config.effectiveSkin() == skin) {
                            store.saveSkin(skin, onSkinChange); onSkinChange(skin)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
            heading(str("settings.language"), first = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UI_LANGUAGES.forEach { (code, label) -> DeskChoice(label, config.uiLanguage == code) { store.saveUiLanguage(code) } }
            }
        }

        @Composable
        fun playback(config: RaviloConfig, first: Boolean) {
            heading(str("settings.playback"), first)
            ToggleRow(str("settings.autoplay_next"), config.autoplayNext, remember { FocusRequester() },
                onToggle = { store.saveAutoplayNext(!config.autoplayNext) })
            // DEB-8928 (FR-5a) — shown whether Autoplay is on or off: the switch, and under it the count while it is on.
            val askOn = config.stillWatchingEpisodes > 0
            Spacer(Modifier.height(10.dp))
            ToggleRow(str("settings.still_watching"), askOn, remember { FocusRequester() },
                onToggle = { store.setStillWatchingAsk(!askOn) })
            if (askOn) {
                Spacer(Modifier.height(10.dp))
                MacCountRow(str("settings.still_watching_count"), config.stillWatchingEpisodes,
                    onStep = store::stepStillWatching, onSet = store::setStillWatchingCount, onCommit = store::commitStillWatching)
                note(str("settings.still_watching_sub"))
            }
            // R322 (FR-R322-9) / R323 (FR-R323-9) — the listening switches, where music plays.
            if (dev.jellystructure.ravilo.ui.music.MusicEngine.supported) {
                heading(str("music.listening"))
                var even by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.MusicPrefs.evenVolume) }
                ToggleRow(str("music.even_volume"), even, remember { FocusRequester() },
                    onToggle = { even = !even; dev.jellystructure.ravilo.ui.music.MusicEngine.setEvenVolume(even) })
                note(str("music.even_volume_sub"))
                if (dev.jellystructure.ravilo.ui.music.playerSkipsSilence) {
                    Spacer(Modifier.height(10.dp))
                    var silence by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.BookPrefs.skipSilence) }
                    ToggleRow(str("ab.skip_silence"), silence, remember { FocusRequester() },
                        onToggle = { silence = !silence; dev.jellystructure.ravilo.ui.music.MusicEngine.setSkipSilence(silence) })
                    note(str("ab.skip_silence_sub"))
                }
                Spacer(Modifier.height(10.dp))
                var fade by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.BookPrefs.sleepFade) }
                ToggleRow(str("ab.sleep_fade"), fade, remember { FocusRequester() },
                    onToggle = { fade = !fade; dev.jellystructure.ravilo.ui.music.BookPrefs.sleepFade = fade })
                note(str("ab.sleep_fade_sub"))
            }
        }

        @Composable
        fun account(first: Boolean) {
            heading(str("settings.account"), first)
            Text(str("profile.signed_in", mapOf("name" to displayName)), color = colors.text, fontSize = 13.5.sp, fontFamily = ui)
            Spacer(Modifier.height(16.dp))
            val pwRow = (state as? SettingsState.Loaded)?.config?.passwordRow() ?: PasswordRow.Form
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
            // DEB-1854 (FR-6) — the link or the one sentence for an account managed elsewhere; the form's button otherwise.
            if (pwRow is PasswordRow.Line) {
                PasswordElsewhereLine(13)
                Spacer(Modifier.height(14.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (pwRow) {
                    is PasswordRow.Link -> dev.jellystructure.ravilo.ui.components.DeskButton(str("account.pw_change"), trailingIcon = dev.jellystructure.ravilo.ui.components.DeskIcon.EXTERNAL, onClick = { uriHandler.openUri(pwRow.url) })
                    PasswordRow.Form -> dev.jellystructure.ravilo.ui.components.DeskButton(str("account.pw_change"), onClick = onChangePassword)
                    else -> {}
                }
                if (onSignInTv != null) dev.jellystructure.ravilo.ui.components.DeskButton(str("tvcode.row"), onClick = onSignInTv)
                dev.jellystructure.ravilo.ui.components.DeskButton(str("profile.sign_out"), onClick = onSignOut)
            }
            if (pwRow is PasswordRow.Link) {
                Spacer(Modifier.height(8.dp))
                Text(str("account.pw_elsewhere_sub"), color = colors.textDim, fontSize = 12.sp, fontFamily = ui)
            }
        }

        Column(Modifier.fillMaxWidth()) {
            if (mac) {
                // `.setw .tb` — 74 points, the tabs in the middle under the lights' line; empty bar moves the window.
                Box(Modifier.fillMaxWidth().height(74.dp).background(colors.surface).windowDragArea()) {
                    Row(Modifier.align(Alignment.Center).padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        tabs.forEachIndexed { i, (icon, label) ->
                            val on = tab == i
                            Column(
                                Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) colors.fg.copy(alpha = 0.10f) else Color.Transparent)
                                    .handCursor().clickable { tab = i }.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                dev.jellystructure.ravilo.ui.components.DeskIcon(icon, if (on) colors.text else colors.textSecondary, 18.dp)
                                Text(label, color = if (on) colors.text else colors.textSecondary, fontSize = 11.5.sp, fontFamily = ui, maxLines = 1)
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(colors.fg.copy(alpha = 0.08f)))
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = if (mac) 22.dp else 8.dp, bottom = 28.dp)) {
                when (val s = state) {
                    is SettingsState.Loading -> dev.jellystructure.ravilo.ui.components.SettingsLoadingRows()
                    is SettingsState.Error -> LoadErrorState(s.kind, onRetry = { store.load() }, onBack = onClose)
                    is SettingsState.Loaded -> if (mac) when (tab) {
                        0 -> general(s.config)
                        1 -> playback(s.config, first = true)
                        2 -> account(first = true)
                        else -> dev.jellystructure.ravilo.ui.components.AboutSection(desk = true)
                    } else GnomePreferences(s.config, store, displayName, onSkinChange, onThemeChange, onChangePassword, onSignOut, onSignInTv)
                }
            }
        }
    }
}

/**
 * R337 — GNOME's preferences (the mockup's T·h, an `AdwPreferencesDialog`): groups of rows in boxed lists. A switch row
 * is a switch, a choice is a combo row with the pick and ▾ at its end, an action is a row with ›. Appearance follows
 * R338: *Match the system appearance*; on, a Light row and a Dark row, the one in use saying so; off, one Theme row
 * with all five.
 */
@Composable
private fun GnomePreferences(
    config: RaviloConfig,
    store: SettingsStore,
    displayName: String,
    onSkinChange: (Skin) -> Unit,
    onThemeChange: (RaviloConfig) -> Unit,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
    onSignInTv: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    fun save(theme: String? = null, follow: Boolean? = null, light: String? = null, dark: String? = null) {
        store.saveTheme(theme, follow, light, dark, onUndo = onThemeChange)?.let(onThemeChange)
    }
    @Composable
    fun themeDot(id: String) {
        val t = (dev.jellystructure.ravilo.ui.theme.ThemeId.of(id) ?: dev.jellystructure.ravilo.ui.theme.ThemeId.AURORA).colors()
        Box(Modifier.size(14.dp).clip(CircleShape).background(if (t.isLight) t.background else t.accent).border(1.dp, colors.fg.copy(alpha = 0.25f), CircleShape))
    }
    if (config.allowSkinOverride) {
        AdwGroup(str("settings.appearance"), note = if (config.hasThemes()) str("theme.synced") else null, first = true) {
            if (config.hasThemes()) {
                val follow = config.themeFollow == true
                val drawn = dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme.current
                // Turning it off keeps the theme in use at that moment (R338's T·g), whichever pick that was.
                AdwRow(str("theme.follow_desk"), onClick = { save(follow = !follow, theme = if (follow) drawn.id else null) }) { DeskSwitch(follow) }
                if (follow) {
                    AdwCombo(str("theme.light"), if (drawn.isLight) str("theme.in_use") else null, RaviloThemes.lightThemes.map { it to str("theme.$it") }, config.themeLight,
                        lead = { themeDot(it) }) { id -> save(light = id) }
                    AdwCombo(str("theme.dark"), if (!drawn.isLight) str("theme.in_use") else null, RaviloThemes.darkThemes.map { it to str("theme.$it") }, config.themeDark,
                        lead = { themeDot(it) }) { id -> save(dark = id) }
                } else {
                    AdwCombo(str("theme.one"), null, RaviloThemes.all.map { it to str("theme.$it") }, config.theme, lead = { themeDot(it) }) { id ->
                        save(theme = id, dark = id.takeIf { RaviloThemes.isDark(it) })
                    }
                }
            } else {
                // A server from before R338: the three skins.
                AdwCombo(str("theme.one"), null, Skin.entries.map { it.name to it.name.lowercase().replaceFirstChar { c -> c.uppercaseChar() } }, config.effectiveSkin().name) { name ->
                    Skin.entries.firstOrNull { it.name == name }?.let { store.saveSkin(it, onSkinChange); onSkinChange(it) }
                }
            }
        }
    }
    AdwGroup(str("settings.language"), first = !config.allowSkinOverride) {
        AdwCombo(str("settings.language"), null, UI_LANGUAGES, config.uiLanguage) { code -> store.saveUiLanguage(code) }
    }
    AdwGroup(str("settings.playback")) {
        AdwRow(str("settings.autoplay_next"), onClick = { store.saveAutoplayNext(!config.autoplayNext) }) { DeskSwitch(config.autoplayNext) }
        // DEB-8928 (FR-5a) — the switch, and while it is on the spin row: the number, − and +, the line as its subtitle.
        val askOn = config.stillWatchingEpisodes > 0
        AdwRow(str("settings.still_watching"), onClick = { store.setStillWatchingAsk(!askOn) }) { DeskSwitch(askOn) }
        if (askOn) AdwRow(str("settings.still_watching_count"), str("settings.still_watching_sub")) {
            GnomeCountEnd(config.stillWatchingEpisodes, onStep = store::stepStillWatching, onSet = store::setStillWatchingCount, onCommit = store::commitStillWatching)
        }
    }
    // R322 (FR-R322-9) / R323 (FR-R323-9) — the listening switches, where music plays.
    if (dev.jellystructure.ravilo.ui.music.MusicEngine.supported) AdwGroup(str("music.listening")) {
        var even by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.MusicPrefs.evenVolume) }
        AdwRow(str("music.even_volume"), str("music.even_volume_sub"), onClick = { even = !even; dev.jellystructure.ravilo.ui.music.MusicEngine.setEvenVolume(even) }) { DeskSwitch(even) }
        if (dev.jellystructure.ravilo.ui.music.playerSkipsSilence) {
            var silence by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.BookPrefs.skipSilence) }
            AdwRow(str("ab.skip_silence"), str("ab.skip_silence_sub"), onClick = { silence = !silence; dev.jellystructure.ravilo.ui.music.MusicEngine.setSkipSilence(silence) }) { DeskSwitch(silence) }
        }
        var fade by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.BookPrefs.sleepFade) }
        AdwRow(str("ab.sleep_fade"), str("ab.sleep_fade_sub"), onClick = { fade = !fade; dev.jellystructure.ravilo.ui.music.BookPrefs.sleepFade = fade }) { DeskSwitch(fade) }
    }
    AdwGroup(str("settings.account")) {
        AdwRow(str("profile.signed_in", mapOf("name" to displayName)))
        // DEB-1854 (FR-6) — managed elsewhere: the link row, or the one sentence as a quiet row; never the form.
        val pwRow = config.passwordRow()
        val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
        when (pwRow) {
            is PasswordRow.Link -> AdwRow(str("account.pw_change"), str("account.pw_elsewhere_sub"), onClick = { uriHandler.openUri(pwRow.url) }) {
                ExternalLinkGlyph(colors.textDim)
            }
            PasswordRow.Line -> AdwRow(str("account.pw_elsewhere_none"))
            PasswordRow.Hidden -> {}
            PasswordRow.Form -> AdwRow(str("account.pw_change"), onClick = onChangePassword) { AdwChevron() }
        }
        if (onSignInTv != null) AdwRow(str("tvcode.row"), onClick = onSignInTv) { AdwChevron() }
        AdwRow(str("profile.sign_out"), onClick = onSignOut) { AdwChevron() }
    }
    // R386 (FR-R386-6) — About: the version and the server. The Software update block is the Mac release build's (nothing on
    // Linux ever sets its model, so it stays empty — the test driver's `update <state>` is what shows it, to be looked at).
    val updateModel by dev.jellystructure.ravilo.ui.components.SoftwareUpdate.model.collectAsState()
    if (updateModel != null) {
        Spacer(Modifier.height(18.dp))
        dev.jellystructure.ravilo.ui.components.SoftwareUpdateBlock(desk = true)
    }
    dev.jellystructure.ravilo.ui.components.MarkUpdateSeen(dev.jellystructure.ravilo.ui.components.UpdateSurface.LinuxAbout)
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    AdwGroup(str("mac.update.about")) {
        val mono = androidx.compose.ui.text.font.FontFamily.Monospace
        AdwRow(str("mac.update.row_version")) { Text(dev.jellystructure.shared.raviloVersion(), color = colors.textSecondary, fontSize = 13.sp, fontFamily = mono) }
        // DEB-5851 (FR-7) — a newer Ravilo is out: the quiet line between Version and Server; a click opens the releases page.
        val update = dev.jellystructure.ravilo.ui.components.clientUpdateNotice()
        if (update != null) {
            AdwRow(
                dev.jellystructure.ravilo.ui.components.clientUpdateHeadline(update),
                str(dev.jellystructure.ravilo.ui.components.clientUpdateSecondLineKey(dev.jellystructure.ravilo.ui.components.installSource())),
                onClick = { runCatching { uriHandler.openUri(dev.jellystructure.ravilo.ui.components.clientUpdateUrl(dev.jellystructure.ravilo.ui.components.installSource())) } },
            ) { ExternalLinkGlyph(colors.textDim) }
        }
        AdwRow(str("mac.update.row_server")) { Text(dev.jellystructure.ravilo.ui.components.aboutServerHost(), color = colors.textSecondary, fontSize = 13.sp, fontFamily = mono) }
    }
}

/** `.gn.setw h6` + `.grp` — a heading, an optional line under it, and the rows in one bordered card with hairlines between them. */
@Composable
private fun AdwGroup(title: String, note: String? = null, first: Boolean = false, rows: @Composable AdwGroupScope.() -> Unit) {
    val colors = RaviloTheme.colors
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    if (!first) Spacer(Modifier.height(18.dp))
    Text(title, color = colors.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = ui)
    if (note != null) Text(note, color = colors.textDim, fontSize = 12.sp, fontFamily = ui, modifier = Modifier.padding(top = 2.dp))
    Spacer(Modifier.height(10.dp))
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.surface).border(1.dp, colors.fg.copy(alpha = 0.08f), shape)) {
        AdwGroupScope().rows()
    }
}

/** Counts the rows of one group, so every row after the first draws the hairline above it. */
private class AdwGroupScope { var rows = 0 }

/** `.grp > div` — one row: 52 dp at least, its name (and a quieter line under it), its control at the end. */
@Composable
private fun AdwGroupScope.AdwRow(title: String, sub: String? = null, badge: String? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val colors = RaviloTheme.colors
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    val index = remember { rows++ }
    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.fg.copy(alpha = 0.08f)))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).then(if (onClick != null) Modifier.deskHoverRow().handCursor().clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            if (badge == null) Text(title, color = colors.text, fontSize = 13.5.sp, fontFamily = ui)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = colors.text, fontSize = 13.5.sp, fontFamily = ui, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Text(badge.uppercase(), color = ExperimentalBadgeGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                    modifier = Modifier.background(ExperimentalBadgeGreen.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            if (sub != null) Text(sub, color = colors.textDim, fontSize = 12.sp, fontFamily = ui)
        }
        trailing?.invoke()
    }
}

@Composable
private fun Modifier.deskHoverRow(): Modifier {
    val source = remember { MutableInteractionSource() }
    val hovered = source.collectIsHoveredAsState().value
    return this.hoverable(source).then(if (hovered) Modifier.background(RaviloTheme.colors.fg.copy(alpha = 0.04f)) else Modifier)
}

@Composable
private fun AdwChevron() = dev.jellystructure.ravilo.ui.components.DeskIcon(dev.jellystructure.ravilo.ui.components.DeskIcon.FORWARD, RaviloTheme.colors.textDim, 14.dp)

/** `.combo` — a row whose end reads the pick and ▾; a click opens the choices under it, the pick ticked. */
@Composable
private fun AdwGroupScope.AdwCombo(
    title: String,
    sub: String?,
    options: List<Pair<String, String>>,
    picked: String?,
    lead: (@Composable (String) -> Unit)? = null,
    onPick: (String) -> Unit,
) {
    val colors = RaviloTheme.colors
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    var open by remember { mutableStateOf(false) }
    AdwRow(title, sub, onClick = { open = true }) {
        Box {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (picked != null) lead?.invoke(picked)
                Text(options.firstOrNull { it.first == picked }?.second ?: picked.orEmpty(), color = colors.textSecondary, fontSize = 13.sp, fontFamily = ui)
                dev.jellystructure.ravilo.ui.components.DeskIcon(dev.jellystructure.ravilo.ui.components.DeskIcon.UP, colors.textSecondary, 12.dp, Modifier.graphicsLayer { rotationZ = 180f })
            }
            if (open) androidx.compose.ui.window.Popup(
                alignment = Alignment.TopEnd,
                offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { 26.dp.roundToPx() }),
                onDismissRequest = { open = false },
                properties = androidx.compose.ui.window.PopupProperties(focusable = true),
            ) {
                val shape = RoundedCornerShape(12.dp)
                Column(Modifier.width(200.dp).shadow(18.dp, shape).clip(shape).background(colors.surfaceVariant).border(1.dp, colors.fg.copy(alpha = 0.10f), shape).padding(6.dp)) {
                    options.forEach { (id, label) ->
                        Row(
                            Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(6.dp)).deskHoverRow().handCursor().clickable { open = false; if (id != picked) onPick(id) }.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            lead?.invoke(id)
                            Text(label, color = colors.text, fontSize = 13.sp, fontFamily = ui, modifier = Modifier.weight(1f))
                            if (id == picked) dev.jellystructure.ravilo.ui.components.CheckGlyph(colors.text, 12.dp)
                        }
                    }
                }
            }
        }
    }
}

/** The platforms' switch, drawn: a 38 × 22 track in the accent when on, a white knob. */
@Composable
private fun DeskSwitch(checked: Boolean) {
    val colors = RaviloTheme.colors
    Box(
        Modifier.size(width = 38.dp, height = 22.dp).background(if (checked) colors.accent else colors.fg.copy(alpha = 0.16f), RoundedCornerShape(11.dp)).padding(2.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(18.dp).background(Color.White, CircleShape)) }
}

/** A choice among a few, on a computer (the language, an old server's skins): a small plate, the pick in the accent. */
@Composable
private fun DeskChoice(label: String, selected: Boolean, onPick: () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        Modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) colors.accent else colors.fg.copy(alpha = 0.08f))
            .handCursor().clickable(onClick = onPick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) colors.onAccent else colors.text, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontFamily = dev.jellystructure.ravilo.ui.theme.SystemUiFont, maxLines = 1)
    }
}

/**
 * Generic danger-confirm overlay — extracted so Sign out gets the same "are you sure" treatment as
 * Unpair (it used to fire immediately on Select with zero confirmation; confirmed live on
 * soveværelse TV that an ordinary D-pad navigation slip can sign the device out with no warning).
 */
@Composable
fun ConfirmOverlay(title: String, description: String, confirmLabel: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = RaviloTheme.colors
    val cancelFR = remember { FocusRequester() }
    val confirmFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFR.requestFocus() } }
    Box(
        modifier = Modifier.fillMaxSize().dialogOpens().background(colors.overlay).keepsFocusInside(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .dialogOpens(rise = true)
                .background(colors.surface, RoundedCornerShape(14.dp))
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(description, color = colors.textSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogButton(
                    str("action.cancel"), danger = false, focusRequester = cancelFR,
                    onRight = { runCatching { confirmFR.requestFocus() } }, onSelect = onCancel, onBack = onCancel,
                )
                DialogButton(
                    confirmLabel, danger = true, focusRequester = confirmFR,
                    onLeft = { runCatching { cancelFR.requestFocus() } }, onSelect = onConfirm, onBack = onCancel,
                )
            }
        }
    }
}

/**
 * DEB-11327 (FR-2) — a dialog's *Cancel* ([danger] false) or its destructive confirm ([danger] true). The TV layout draws the one focus look through
 * [RaviloButton]: *Cancel* rests on `surfaceVariant`, the confirm on red at 24 % with a `#ffa29c` label, and the focused one is the face (FR-13). The phone and the
 * desktop keep the boxes they always drew.
 */
@Composable
private fun DialogButton(
    label: String, danger: Boolean, focusRequester: FocusRequester,
    onUp: (() -> Unit)? = null, onLeft: (() -> Unit)? = null, onRight: (() -> Unit)? = null, onSelect: () -> Unit, onBack: () -> Unit,
) {
    if (LocalLayoutFamily.current == LayoutFamily.TV) {
        RaviloButton(
            label, focusRequester, if (danger) ButtonStyle.DESTRUCTIVE else ButtonStyle.NEUTRAL,
            onUp = onUp, onLeft = onLeft, onRight = onRight, onSelect = onSelect, onBack = onBack,
        )
        return
    }
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    Box(
        modifier = Modifier
            .background(if (danger) Color(0xFFE0393A) else colors.surfaceVariant, RoundedCornerShape(8.dp))
            .focusRing(focused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onUp = onUp, onLeft = onLeft, onRight = onRight, onSelect = onSelect, onBack = onBack,
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) { Text(label, color = if (danger) Color.White else colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

/**
 * R340 (FR-R340-3) — the one way out of a TV: Sign out asks whom. Two radio rows — **Only {name}** (the default, and
 * where focus lands) and **Everyone on this TV** — then Cancel · the confirm button, whose label says what it will do.
 * Used by Settings and by R170's avatar [dev.jellystructure.ravilo.ui.components.ProfileMenu]. D-pad: ↑/↓ between the
 * rows, OK picks one, ↓ from the second row reaches the buttons, Back cancels. It is the only confirmation — there is
 * no second one for Everyone. [onOnly] is R191's per-profile sign-out; [onEveryone] is what *Unpair this TV* did, and
 * the caller also forgets the server.
 */
@Composable
fun SignOutChoiceOverlay(displayName: String, onCancel: () -> Unit, onOnly: () -> Unit, onEveryone: () -> Unit) {
    val colors = RaviloTheme.colors
    val signedIn = remember { MultiTokenStore.getAll().size.coerceAtLeast(1) }
    var everyone by remember { mutableStateOf(false) }
    val oneFR = remember { FocusRequester() }
    val allFR = remember { FocusRequester() }
    val cancelFR = remember { FocusRequester() }
    val confirmFR = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { oneFR.requestFocus() } }
    val confirm = { if (everyone) onEveryone() else onOnly() }
    Box(
        modifier = Modifier.fillMaxSize().dialogOpens().background(colors.overlay).keepsFocusInside(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .dialogOpens(rise = true)
                .padding(24.dp)
                .widthIn(max = 620.dp)
                .background(colors.surface, RoundedCornerShape(14.dp))
                .padding(32.dp),
        ) {
            Text(str("signout.title"), color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            SignOutChoiceRow(
                title = str("signout.one", mapOf("name" to displayName)),
                sub = str(if (signedIn > 1) "signout.one_sub" else "signout.one_sub_last"),
                selected = !everyone,
                focusRequester = oneFR,
                onUp = null,
                onDown = { allFR.requestFocus() },
                onSelect = { everyone = false },
                onBack = onCancel,
            )
            Spacer(Modifier.height(12.dp))
            SignOutChoiceRow(
                title = str("signout.all"),
                sub = if (signedIn > 1) str("signout.all_sub", mapOf("n" to signedIn.toString())) else str("signout.all_sub_one"),
                selected = everyone,
                focusRequester = allFR,
                onUp = { oneFR.requestFocus() },
                onDown = { confirmFR.requestFocus() },
                onSelect = { everyone = true },
                onBack = onCancel,
            )
            Spacer(Modifier.height(26.dp))
            Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DialogButton(
                    str("action.cancel"), danger = false, focusRequester = cancelFR,
                    onUp = { allFR.requestFocus() }, onRight = { runCatching { confirmFR.requestFocus() } }, onSelect = onCancel, onBack = onCancel,
                )
                DialogButton(
                    str(if (everyone) "signout.yes_all" else "settings.sign_out_yes"), danger = true, focusRequester = confirmFR,
                    onUp = { allFR.requestFocus() }, onLeft = { runCatching { cancelFR.requestFocus() } }, onSelect = confirm, onBack = onCancel,
                )
            }
        }
    }
}

/** R340 — one radio row of [SignOutChoiceOverlay]: a ring that fills with the accent when chosen, the title, one line. */
@Composable
internal fun SignOutChoiceRow(
    title: String,
    sub: String,
    selected: Boolean,
    focusRequester: FocusRequester,
    onUp: (() -> Unit)?,
    onDown: () -> Unit,
    onSelect: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    // DEB-11330 (FR-4) — a list row on the TV: no fill at rest, the radio (an 11 dp ring and dot in `accent`) marks the choice, the white face marks focus.
    val shape = RoundedCornerShape(12.dp)
    val look = rememberRowLook(focused, shape, colors, Color.Transparent,
        Modifier.background(if (focused || selected) colors.surfaceVariant else Color.Transparent, shape)
            .focusRing(focused, shape, colors.focusRing, 2.dp, resting = colors.textDim.copy(alpha = 0.25f)))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(look.surface)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onUp = onUp,
                onDown = onDown,
                onSelect = onSelect,
                onBack = onBack,
            )
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .then(look.ink()),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.padding(top = 2.dp).size(22.dp)
                .border(2.dp, if (selected) colors.accent else colors.textDim, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(if (look.tv) 11.dp else 12.dp).background(colors.accent, CircleShape).testTag(SIGN_OUT_RADIO_DOT))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = if (look.tv && !selected) colors.textSecondary else colors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(sub, color = colors.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

// R161 — endonyms, not translated (a language picker names languages in themselves regardless of
// the currently active UI language, same convention the admin editor's language list already uses).
// R279 — the list is no longer written here. It is whatever `i18n/*.json` declares, so dropping an
// `es.json` in makes Spanish appear on this screen with no Kotlin edit.
private val UI_LANGUAGES: List<Pair<String, String>>
    get() = SUPPORTED_LANGUAGES.map { it.code to it.name }

@Composable
private fun SettingsContent(
    config: RaviloConfig,
    displayName: String,
    store: SettingsStore,
    onSignOut: () -> Unit,
    onSkinChange: (Skin) -> Unit,
    onThemeChange: (RaviloConfig) -> Unit = {},
    onChangePassword: () -> Unit = {},
    // DEB-2233 (FR-6) — null: no row, and the chain below is the one it was.
    onSignInTv: (() -> Unit)? = null,
    // R263 (FR-R263-8) — "re-surfaced only from Settings → Install Ravilo"; absent entirely off the
    // web (isWebPlatform), never a greyed/inert row.
    onInstallRavilo: () -> Unit = {},
    // DEB-4910 (FR-2) — opens the plain-words screen that comes before Android's accessibility settings.
    onHomeHookDisclosure: () -> Unit = {},
    // R350 re-test (FR-R350-16) — Back above the first section (null: nothing drawn above it), and the requester the
    // first section's first control wears, so Back's Down lands there.
    topFR: FocusRequester? = null,
    firstFR: FocusRequester = remember { FocusRequester() },
) {
    val colors = RaviloTheme.colors

    // Bug fix (found via live TV testing) — none of this screen's sections wired an explicit
    // onUp/onDown chain; default Compose focus search never reliably crossed section boundaries once
    // the outer Column had no scroll to reveal what it jumped to (see SettingsScreen's own fix note),
    // leaving Account (identity, Change password, Sign out) and the whole Unpair section unreachable
    // by D-pad. Every section below now names its entry-point FocusRequester up front and links
    // explicitly to its neighbours, the same explicit-chain idiom ProfileMenu already uses.
    val themesFirst = config.allowSkinOverride && config.hasThemes()
    val skinsFirst = config.allowSkinOverride && !config.hasThemes()
    val skinFRs = if (config.allowSkinOverride) remember(skinsFirst) { Skin.entries.mapIndexed { i, _ -> if (i == 0 && skinsFirst) firstFR else FocusRequester() } } else null
    val langFRs = remember(themesFirst, skinsFirst) {
        UI_LANGUAGES.mapIndexed { i, _ -> if (i == 0 && !themesFirst && !skinsFirst) firstFR else FocusRequester() }
    }
    val goTop: (() -> Unit)? = topFR?.let { fr -> { runCatching { fr.requestFocus() }; Unit } }
    val autoplayFR = remember { FocusRequester() }
    // DEB-8928 (FR-5a) — the still-watching switch and, while it is on, the count sit between Autoplay and whatever Down from
    // it reached before. From below the chain lands on the count, or on the switch when the count is not drawn.
    val stillSwitchFR = remember { FocusRequester() }
    val stillCountFR = remember { FocusRequester() }
    val stillOn = config.stillWatchingEpisodes > 0
    val lastPlaybackFR = if (stillOn) stillCountFR else stillSwitchFR   // the last row of Playback
    // DEB-4910 (FR-1) — TV only: the Home screen section sits between Playback and Account. The state is read once per composition
    // and again each time the screen comes back on (the viewer returns from Android's settings: FR-2 shows the true state).
    val hhController = HomeHook.controller.takeIf { HomeHook.sectionShows() }
    var hhTick by remember { mutableIntStateOf(0) }
    val hhOnScreen = dev.jellystructure.ravilo.ui.seams.rememberAppOnScreen()
    LaunchedEffect(hhOnScreen) { hhTick++ }
    val hhState = remember(hhTick, hhController) { hhController?.state() ?: HomeHookState.Off }
    val hhToggleFR = remember { FocusRequester() }
    val hhActionFR = remember { FocusRequester() }
    val hhHasAction = hhState == HomeHookState.On || hhState == HomeHookState.NeedsAndroidStep || hhState == HomeHookState.NeedsRestart
    val aboveAccountFR = if (hhController == null) lastPlaybackFR else if (hhHasAction) hhActionFR else hhToggleFR
    val changePwFR = remember { FocusRequester() }
    val installFR = remember { FocusRequester() }
    val signInTvFR = remember { FocusRequester() }
    val signOutFR = remember { FocusRequester() }
    val aboutFR = remember { FocusRequester() }
    // DEB-1854 (FR-6, FR-7) — the account's password place, from the config; the chain below closes over a row not drawn.
    val pwRow = config.passwordRow()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    // DEB-2233 (FR-6) — *Sign in a TV* sits after the password place and before Install: password → Sign in a TV → Install → Sign out.
    val hasSignInTv = onSignInTv != null
    val aboveSignInTvFR = if (pwRow.focusable) changePwFR else aboveAccountFR
    val belowSignInTvFR = if (isWebPlatform) installFR else signOutFR
    val belowPasswordFR = if (hasSignInTv) signInTvFR else if (isWebPlatform) installFR else signOutFR
    val belowAutoplayFR = if (pwRow.focusable) changePwFR else belowPasswordFR
    val aboveInstallFR = if (hasSignInTv) signInTvFR else if (pwRow.focusable) changePwFR else aboveAccountFR
    val aboveSignOutFR = if (isWebPlatform) installFR else if (hasSignInTv) signInTvFR else if (pwRow.focusable) changePwFR else aboveAccountFR

    // R338 — the theme settings, when the server has them (FR-R338-5); an older server keeps the three skins below.
    val themeEntryFR = if (themesFirst) firstFR else remember { FocusRequester() }
    if (config.allowSkinOverride && config.hasThemes()) {
        ThemeSection(config, store, entryFR = themeEntryFR, downFR = langFRs[0], onThemeChange = onThemeChange, upFR = topFR)
        Spacer(Modifier.height(32.dp))
    }
    // Skin section
    if (config.allowSkinOverride && !config.hasThemes()) {
        SectionHeader(str("settings.appearance"))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Skin.entries.forEachIndexed { i, skin ->
                val isActive = config.effectiveSkin() == skin
                var focused by rememberFocusVisual()

                val look = rememberChipLook(focused, isActive, RoundedCornerShape(10.dp), colors, if (isActive) colors.accent else colors.surfaceVariant, originX = if (i == 0) 0f else 0.5f)
                Box(
                    modifier = Modifier
                        .then(look.surface)
                        .dpadFocusable(
                            focusRequester = skinFRs!![i],
                            onFocused = { focused = true },
                            // Bug fix (found via live TV testing) — onBlurred was never wired here
                            // either, so a skin/language pill's focus ring never cleared on navigating
                            // away — the same stale-ring bug ToggleRow had.
                            onBlurred = { focused = false },
                            onLeft  = { if (i > 0) skinFRs[i - 1].requestFocus() },
                            onRight = { if (i < Skin.entries.lastIndex) skinFRs[i + 1].requestFocus() },
                            onUp = goTop,
                            onDown = { langFRs[0].requestFocus() },
                            onSelect = { store.saveSkin(skin, onSkinChange); onSkinChange(skin) },
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ChipLabel(look, skin.name.lowercase().replaceFirstChar { it.uppercaseChar() }, if (isActive) colors.onAccent else if (focused) colors.text else colors.textSecondary,
                        if (isActive || focused) FontWeight.SemiBold else FontWeight.Normal, 14.sp)
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    // R161: interface language — a per-user viewer override (server-owned, R162), never written back
    // to the Jellystructure profile itself. Endonyms, current highlighted, left/right within the row.
    SectionHeader(str("settings.language"))
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        UI_LANGUAGES.forEachIndexed { i, (code, label) ->
            val isActive = config.uiLanguage == code
            var focused by rememberFocusVisual()
            val look = rememberChipLook(focused, isActive, RoundedCornerShape(10.dp), colors, if (isActive) colors.accent else colors.surfaceVariant, originX = if (i == 0) 0f else 0.5f)
            Box(
                modifier = Modifier
                    .then(look.surface)
                    .dpadFocusable(
                        focusRequester = langFRs[i],
                        onFocused = { focused = true },
                        onBlurred = { focused = false },
                        onLeft  = { if (i > 0) langFRs[i - 1].requestFocus() },
                        onRight = { if (i < UI_LANGUAGES.lastIndex) langFRs[i + 1].requestFocus() },
                        onUp = if (config.allowSkinOverride && config.hasThemes()) ({ themeEntryFR.requestFocus() })
                            else skinFRs?.let { frs -> { frs[0].requestFocus() } } ?: goTop,
                        onDown = { autoplayFR.requestFocus() },
                        onSelect = { store.saveUiLanguage(code) },
                    )
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                ChipLabel(look, label, if (isActive) colors.onAccent else if (focused) colors.text else colors.textSecondary,
                    if (isActive || focused) FontWeight.SemiBold else FontWeight.Normal, 14.sp)
            }
        }
    }
    Spacer(Modifier.height(32.dp))

    // Playback prefs
    SectionHeader(str("settings.playback"))
    Spacer(Modifier.height(12.dp))
    ToggleRow(
        label = str("settings.autoplay_next"),
        checked = config.autoplayNext,
        focusRequester = autoplayFR,
        onToggle = { store.saveAutoplayNext(!config.autoplayNext) },
        onUp = { langFRs[0].requestFocus() },
        onDown = { stillSwitchFR.requestFocus() },
    )
    Spacer(Modifier.height(16.dp))
    // DEB-8928 (FR-5a) — Ask if I'm still watching: a switch (off writes 0, on writes the household default) and, while on,
    // the count as one − n + row. Down from either leaves for the row the pills used to lead to.
    val belowStillFR = if (hhController != null) hhToggleFR else belowAutoplayFR
    ToggleRow(
        label = str("settings.still_watching"),
        checked = stillOn,
        focusRequester = stillSwitchFR,
        onToggle = { store.setStillWatchingAsk(!stillOn) },
        onUp = { autoplayFR.requestFocus() },
        onDown = { (if (stillOn) stillCountFR else belowStillFR).requestFocus() },
    )
    if (stillOn) {
        Spacer(Modifier.height(16.dp))
        StillWatchingCountRow(
            label = str("settings.still_watching_count"),
            count = config.stillWatchingEpisodes,
            focusRequester = stillCountFR,
            onStep = store::stepStillWatching,
            onSet = store::setStillWatchingCount,
            onCommit = store::commitStillWatching,
            onUp = { stillSwitchFR.requestFocus() },
            onDown = { belowStillFR.requestFocus() },
        )
        Spacer(Modifier.height(6.dp))
        Text(str("settings.still_watching_sub"), color = colors.textSecondary, fontSize = 13.sp)
    }
    // R322 (FR-R322-9, J6's lean) — Settings ▸ Listening: *Even out volume*, on by default. Wherever music plays
    // and the device is not a TV: the phone, and (R329) the Mac.
    if ((dev.jellystructure.ravilo.ui.theme.LocalHandset.current || !dev.jellystructure.ravilo.ui.isTvPlatform) && dev.jellystructure.ravilo.ui.music.MusicEngine.supported) {
        Spacer(Modifier.height(32.dp))
        SectionHeader(str("music.listening"))
        Spacer(Modifier.height(12.dp))
        var even by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.MusicPrefs.evenVolume) }
        ToggleRow(
            label = str("music.even_volume"),
            checked = even,
            focusRequester = remember { FocusRequester() },
            onToggle = { even = !even; dev.jellystructure.ravilo.ui.music.MusicEngine.setEvenVolume(even) },
        )
        Spacer(Modifier.height(6.dp))
        Text(str("music.even_volume_sub"), color = colors.textSecondary, fontSize = 13.sp)
        // R323 (FR-R323-9) — the two book settings: skip silences (off) and the sleep timer's fade (on).
        // R329 — skipping silences is a player's feature, and only where the player has it (not AVPlayer).
        if (dev.jellystructure.ravilo.ui.music.playerSkipsSilence) {
            Spacer(Modifier.height(16.dp))
            var silence by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.BookPrefs.skipSilence) }
            ToggleRow(
                label = str("ab.skip_silence"),
                checked = silence,
                focusRequester = remember { FocusRequester() },
                onToggle = { silence = !silence; dev.jellystructure.ravilo.ui.music.MusicEngine.setSkipSilence(silence) },
            )
            Spacer(Modifier.height(6.dp))
            Text(str("ab.skip_silence_sub"), color = colors.textSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(16.dp))
        var fade by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.BookPrefs.sleepFade) }
        ToggleRow(
            label = str("ab.sleep_fade"),
            checked = fade,
            focusRequester = remember { FocusRequester() },
            onToggle = { fade = !fade; dev.jellystructure.ravilo.ui.music.BookPrefs.sleepFade = fade },
        )
        Spacer(Modifier.height(6.dp))
        Text(str("ab.sleep_fade_sub"), color = colors.textSecondary, fontSize = 13.sp)
    }
    // DEB-4070 (DEB-3995 FR-17) — Downloads: *Wi-Fi only*, on this phone only. Device-local (it depends on this phone's network, not on the
    // viewer): never synced and never in the server config. Drawn only where the phone has downloads at all.
    dev.jellystructure.ravilo.ui.downloads.LocalDownloads.current?.let { downloads ->
        Spacer(Modifier.height(32.dp))
        SectionHeader(str("settings.downloads"))
        Spacer(Modifier.height(12.dp))
        var wifiOnly by remember { mutableStateOf(downloads.wifiOnly) }
        ToggleRow(
            label = str("settings.wifi_only"),
            checked = wifiOnly,
            focusRequester = remember { FocusRequester() },
            onToggle = { wifiOnly = !wifiOnly; downloads.setWifiOnly(wifiOnly) },
        )
        Spacer(Modifier.height(6.dp))
        Text(str("settings.wifi_only_sub"), color = colors.textSecondary, fontSize = 13.sp)
    }
    // R350 re-test (FR-R350-16) — no focus grab here any more: this put the Playback toggle under the viewer's OK on
    // arrival. SettingsScreen keeps focus on ‹ Back, at the top.

    // DEB-4910 (FR-1–FR-5, FR-8) — Home screen: one switch, what it is doing, and the one thing it can still need. TV only.
    if (hhController != null) {
        Spacer(Modifier.height(32.dp))
        SectionHeader(str("home_hook.title"))
        Spacer(Modifier.height(12.dp))
        ToggleRow(
            label = str("home_hook.use"),
            checked = hhState == HomeHookState.On,   // FR-2 — never On while Android's switch is off
            focusRequester = hhToggleFR,
            onToggle = {
                if (hhController.toggle() == HomeHookToggle.NeedsDisclosure) onHomeHookDisclosure()
                hhTick++
            },
            onUp = { lastPlaybackFR.requestFocus() },
            onDown = { (if (hhHasAction) hhActionFR else belowAutoplayFR).requestFocus() },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            str(when (hhState) {
                HomeHookState.Off -> "home_hook.state_off"
                HomeHookState.NeedsRestart -> "home_hook.state_needs_restart"
                HomeHookState.NeedsAndroidStep -> "home_hook.state_needs_android"
                HomeHookState.Paused -> "home_hook.state_paused"
                HomeHookState.On -> "home_hook.state_on"
            }),
            color = colors.textSecondary, fontSize = 13.sp,
        )
        if (hhHasAction) {
            Spacer(Modifier.height(12.dp))
            var actionFocused by rememberFocusVisual()
            val stockLabel = remember(hhTick) { hhController.stockHomeLabel() }
            val actionLook = rememberRowLook(actionFocused, RoundedCornerShape(8.dp), colors, colors.surfaceVariant, Modifier.background(colors.surfaceVariant, RoundedCornerShape(8.dp)).focusRing(actionFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp))
            Box(
                modifier = Modifier
                    .then(actionLook.surface)
                    .dpadFocusable(
                        focusRequester = hhActionFR,
                        onFocused = { actionFocused = true },
                        onBlurred = { actionFocused = false },
                        onUp = { hhToggleFR.requestFocus() },
                        onDown = { belowAutoplayFR.requestFocus() },
                        // FR-2: the one step Android still needs, through the same plain-words screen. FR-5: the stock home.
                        onSelect = { if (hhState == HomeHookState.On) hhController.openStockHome() else onHomeHookDisclosure() },
                    )
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .then(actionLook.ink()),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (hhState == HomeHookState.On) {
                    Column {
                        // FR-5 — labelled with the stock home's own name as Android reports it.
                        Text(stockLabel ?: str("home_hook.stock_home_fallback"), color = colors.text, fontSize = 14.sp)
                        Text(str("home_hook.stock_home_sub"), color = colors.textSecondary, fontSize = 12.sp)
                    }
                } else {
                    Text(str("home_hook.open_android"), color = colors.text, fontSize = 14.sp)
                }
            }
        }
    }

    Spacer(Modifier.height(32.dp))

    // Account
    SectionHeader(str("settings.account"))
    Spacer(Modifier.height(12.dp))
    Text(str("profile.signed_in", mapOf("name" to displayName)), color = colors.textSecondary, fontSize = 15.sp)
    Spacer(Modifier.height(16.dp))
    // R234 (FR-R234-4) — a password is a credential, not a preference, so it lives here on every
    // platform (TV included) rather than gated like the phone/web-only "Your profile" photo screen.
    var changePwFocused by rememberFocusVisual()
    if (pwRow.focusable) {
        val changePwLook = rememberRowLook(changePwFocused, RoundedCornerShape(8.dp), colors, colors.surfaceVariant, Modifier.background(colors.surfaceVariant, RoundedCornerShape(8.dp)).focusRing(changePwFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp))
        Box(
            modifier = Modifier
                .then(changePwLook.surface)
                .dpadFocusable(
                    focusRequester = changePwFR,
                    onFocused = { changePwFocused = true },
                    onBlurred = { changePwFocused = false },
                    onUp = { aboveAccountFR.requestFocus() },
                    onDown = { belowPasswordFR.requestFocus() },
                    // FR-6a — the page is opened and nothing is awaited; no screen of ours opens.
                    onSelect = { if (pwRow is PasswordRow.Link) uriHandler.openUri(pwRow.url) else onChangePassword() },
                )
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .then(changePwLook.ink()),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(str("account.pw_change"), color = colors.text, fontSize = 14.sp)
                    if (pwRow is PasswordRow.Link) ExternalLinkGlyph(colors.text)
                }
                if (pwRow is PasswordRow.Link) Text(str("account.pw_elsewhere_sub"), color = colors.textSecondary, fontSize = 12.sp)
            }
        }
    } else if (pwRow is PasswordRow.Line) {
        // FR-6b — a sentence, not a control: nothing for the chain to land on. FR-7 (Hidden) draws nothing at all.
        PasswordElsewhereLine()
    }
    if (pwRow !is PasswordRow.Hidden) Spacer(Modifier.height(16.dp))
    if (onSignInTv != null) {
        var signInTvFocused by rememberFocusVisual()
        val signInTvLook = rememberRowLook(signInTvFocused, RoundedCornerShape(8.dp), colors, colors.surfaceVariant, Modifier.background(colors.surfaceVariant, RoundedCornerShape(8.dp)).focusRing(signInTvFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp))
        Box(
            modifier = Modifier
                .testTag(TvApproveTags.SETTINGS_ROW)
                .then(signInTvLook.surface)
                .dpadFocusable(
                    focusRequester = signInTvFR,
                    onFocused = { signInTvFocused = true },
                    onBlurred = { signInTvFocused = false },
                    onUp = { aboveSignInTvFR.requestFocus() },
                    onDown = { belowSignInTvFR.requestFocus() },
                    onSelect = onSignInTv,
                )
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .then(signInTvLook.ink()),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(str("tvcode.row"), color = colors.text, fontSize = 14.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
    if (isWebPlatform) {
        var installFocused by rememberFocusVisual()
        val installLook = rememberRowLook(installFocused, RoundedCornerShape(8.dp), colors, colors.surfaceVariant, Modifier.background(colors.surfaceVariant, RoundedCornerShape(8.dp)).focusRing(installFocused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp))
        Box(
            modifier = Modifier
                .then(installLook.surface)
                .dpadFocusable(
                    focusRequester = installFR,
                    onFocused = { installFocused = true },
                    onBlurred = { installFocused = false },
                    onUp = { aboveInstallFR.requestFocus() },
                    onDown = { signOutFR.requestFocus() },
                    onSelect = onInstallRavilo,
                )
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .then(installLook.ink()),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(str("settings.install"), color = colors.text, fontSize = 14.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
    // DEB-11327 (FR-2) — on the TV Sign out rests on red and takes the red face in focus (FR-13); the phone keeps its row.
    if (LocalLayoutFamily.current == LayoutFamily.TV) {
        RaviloButton(
            str("profile.sign_out"), signOutFR, ButtonStyle.DESTRUCTIVE,
            onUp = { aboveSignOutFR.requestFocus() },
            onDown = if (dev.jellystructure.ravilo.ui.isTvPlatform) ({ aboutFR.requestFocus() }) else null,
            onSelect = onSignOut,
        )
    } else {
        var focused by rememberFocusVisual()
        Box(
            modifier = Modifier
                .background(colors.surfaceVariant, RoundedCornerShape(8.dp))
                .focusRing(focused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp)
                .dpadFocusable(
                    focusRequester = signOutFR,
                    onFocused = { focused = true },
                    // Bug fix (found via live TV testing) — onBlurred was never wired; Sign out's focus
                    // ring would have stuck the same way ToggleRow's did.
                    onBlurred = { focused = false },
                    onUp = { aboveSignOutFR.requestFocus() },
                    onDown = if (dev.jellystructure.ravilo.ui.isTvPlatform) ({ aboutFR.requestFocus() }) else null,
                    onSelect = onSignOut,
                )
                .padding(horizontal = 24.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(str("profile.sign_out"), color = colors.text, fontSize = 14.sp)
        }
    }

    // R340 (FR-R340-2) — the separate "Unpair this TV" section is gone: Sign out above asks whom, and
    // "Everyone on this TV" is what it did (plus the server forgotten). One way out, and it always asks.

    // DEB-5851 (FR-6) — the TV's About: the version, and the quiet line when a newer Ravilo is out. One focus stop that does
    // nothing on select: a TV has no browser to send anyone to.
    if (dev.jellystructure.ravilo.ui.isTvPlatform) {
        dev.jellystructure.ravilo.ui.components.MarkUpdateSeen(dev.jellystructure.ravilo.ui.components.UpdateSurface.TvSettings)
        Spacer(Modifier.height(32.dp))
        TvAboutSection(
            notice = dev.jellystructure.ravilo.ui.components.clientUpdateNotice(),
            source = dev.jellystructure.ravilo.ui.components.installSource(),
            focusRequester = aboutFR,
            onUp = { signOutFR.requestFocus() },
        )
    }

    // R386 (FR-R386-6, D5) — the desktop target's About, in the phone family: the version, the Software update block
    // (the Mac release build only) and the server. Nothing on a TV, a phone or the web.
    if (dev.jellystructure.ravilo.ui.isDesktopPlatform) {
        Spacer(Modifier.height(32.dp))
        SectionHeader(str("mac.update.about"))
        Spacer(Modifier.height(12.dp))
        dev.jellystructure.ravilo.ui.components.AboutSection(desk = false)
    }
}

const val TV_ABOUT_TAG = "tv-about-section"

/** DEB-11330 (FR-4) — the dot inside a chosen radio of a TV list row; tests read its ink. */
const val SIGN_OUT_RADIO_DOT = "list-row-radio-dot"

/**
 * DEB-5851 (FR-6) — Settings ▸ About on a TV, under the *About* heading R386 gave the desktop: the version, and the
 * quiet update line when there is a [notice]. A single focus stop, not actionable.
 */
@Composable
internal fun TvAboutSection(
    notice: dev.jellystructure.shared.tv.RaviloVersion?,
    source: dev.jellystructure.ravilo.ui.components.InstallSource,
    focusRequester: FocusRequester,
    onUp: () -> Unit,
) {
    val colors = RaviloTheme.colors
    SectionHeader(str("mac.update.about"))
    Spacer(Modifier.height(12.dp))
    var focused by rememberFocusVisual()
    val aboutLook = rememberRowLook(focused, RoundedCornerShape(8.dp), colors, colors.surfaceVariant, Modifier.background(colors.surfaceVariant, RoundedCornerShape(8.dp)).focusRing(focused, RoundedCornerShape(8.dp), colors.focusRing, 2.dp))
    Column(
        modifier = Modifier
            .testTag(TV_ABOUT_TAG)
            .then(aboutLook.surface)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onUp = onUp,
            )
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .then(aboutLook.ink()),
    ) {
        Text("Ravilo ${dev.jellystructure.shared.raviloVersion()}", color = colors.text, fontSize = 14.sp)
        dev.jellystructure.ravilo.ui.components.ClientUpdateLine(notice, source, openable = false, modifier = Modifier.padding(top = 6.dp))
    }
}

/**
 * R338 (FR-R338-5) — Settings ▸ Theme.
 *
 * - **A TV-layout device** (a TV, the web app in a desktop browser) is dark-only (D6): one row of the four dark themes,
 *   *This TV is always dark*. A pick is the dark pick, and also the one pick while the viewer is not following the
 *   system and their one pick is dark — so a pick on the TV is what the viewer sees on every dark screen.
 * - **A phone, or the desktop**: *Match the phone's light and dark* (the computer's wording on the desktop); on, a
 *   light row (Daylight) and a dark row (the four), the row in use marked; off, one row of all five. A dark one pick
 *   is also written as the dark pick, so the TV follows it.
 *
 * The foot line says the settings are the viewer's, on every device.
 */
@Composable
private fun ThemeSection(
    config: RaviloConfig,
    store: SettingsStore,
    entryFR: FocusRequester,
    downFR: FocusRequester,
    onThemeChange: (RaviloConfig) -> Unit,
    upFR: FocusRequester? = null,
) {
    val colors = RaviloTheme.colors
    val desk = dev.jellystructure.ravilo.ui.isDesktopPlatform
    if (dev.jellystructure.ravilo.ui.theme.isDesktopLayout) { DeskThemeSection(config, store, entryFR, onThemeChange); return }
    val darkOnly = !(LocalHandset.current || desk)
    val follow = config.themeFollow == true
    val drawnLight = dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme.current.isLight
    val drawn = dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme.current.id
    fun save(theme: String? = null, follow: Boolean? = null, light: String? = null, dark: String? = null) {
        store.saveTheme(theme, follow, light, dark, onUndo = onThemeChange)?.let(onThemeChange)
    }
    class ThemeRow(val caption: String?, val ids: List<String>, val active: String?, val pick: (String) -> Unit)
    val rows: List<ThemeRow> = when {
        darkOnly -> listOf(ThemeRow(null, RaviloThemes.darkThemes, config.themeDark) { id ->
            save(dark = id, theme = if (!follow && RaviloThemes.isDark(config.theme)) id else null)
        })
        follow -> listOf(
            ThemeRow(
                str(if (desk) "theme.light" else "theme.when_light") + if (drawnLight) " · " + str("theme.in_use") else "",
                RaviloThemes.lightThemes, config.themeLight,
            ) { id -> save(light = id) },
            ThemeRow(
                str(if (desk) "theme.dark" else "theme.when_dark") + if (!drawnLight) " · " + str("theme.in_use") else "",
                RaviloThemes.darkThemes, config.themeDark,
            ) { id -> save(dark = id) },
        )
        else -> listOf(ThemeRow(null, RaviloThemes.all, config.theme) { id ->
            save(theme = id, dark = id.takeIf { RaviloThemes.isDark(it) })
        })
    }
    val pillFRs = remember(rows.map { it.ids.size }) { rows.map { r -> r.ids.map { FocusRequester() } } }
    val followFR = entryFR

    SectionHeader(str("settings.appearance"))
    Spacer(Modifier.height(12.dp))
    if (!darkOnly) {
        ToggleRow(
            label = str(if (desk) "theme.follow_desk" else "theme.follow"),
            checked = follow,
            focusRequester = followFR,
            // Turning it off keeps the theme in use at that moment (R338's T·g), whichever pick that was.
            onToggle = { save(follow = !follow, theme = if (follow) drawn else null) },
            onUp = upFR?.let { fr -> { runCatching { fr.requestFocus() }; Unit } },
            onDown = { pillFRs.firstOrNull()?.firstOrNull()?.requestFocus() },
        )
        if (!desk) {
            Spacer(Modifier.height(6.dp))
            Text(str("theme.follow_sub"), color = colors.textSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
    rows.forEachIndexed { r, row ->
        row.caption?.let {
            Text(it, color = colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            row.ids.forEachIndexed { i, id ->
                // The requester a pill really wears. On a TV the first pill wears the section's entry requester, and
                // its neighbours used to ask the one it does not wear: Left from the second theme did nothing, so a
                // viewer on Midnight could not step back to Aurora (bedroom TV, 2026-09-30).
                fun frOf(row: Int, col: Int) = if (darkOnly && row == 0 && col == 0) entryFR else pillFRs[row][col]
                ThemePill(
                    id = id,
                    active = id == row.active,
                    focusRequester = frOf(r, i),
                    onLeft = { if (i > 0) frOf(r, i - 1).requestFocus() },
                    onRight = { if (i < row.ids.lastIndex) frOf(r, i + 1).requestFocus() },
                    onUp = when {
                        r > 0 -> ({ frOf(r - 1, 0).requestFocus() })
                        !darkOnly -> ({ followFR.requestFocus() })
                        else -> upFR?.let { fr -> { runCatching { fr.requestFocus() }; Unit } }
                    },
                    onDown = { if (r < rows.lastIndex) frOf(r + 1, 0).requestFocus() else downFR.requestFocus() },
                    onSelect = { row.pick(id) },
                    originX = if (i == 0) 0f else 0.5f,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (darkOnly) {
        Text(str(if (dev.jellystructure.ravilo.ui.seams.isWebPlatform) "theme.dark_only_web" else "theme.dark_only"), color = colors.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
    }
    Text(str("theme.synced"), color = colors.textDim, fontSize = 13.sp)
}

/**
 * R338 in a computer's window, drawn to the mockup's Settings sheet (`.setw`, `.throw`, `.slot`, `.sw` in
 * `design/ravilo/desktop-directions.css`): a checkbox *Match the system appearance*; on, a **Light** row and a **Dark**
 * row of swatches, the row in use now saying so; off, one row of all five. The same fields as every other device's
 * Theme section — this is only their desktop form.
 */
@Composable
private fun DeskThemeSection(config: RaviloConfig, store: SettingsStore, entryFR: FocusRequester, onThemeChange: (RaviloConfig) -> Unit) {
    val colors = RaviloTheme.colors
    val follow = config.themeFollow == true
    val drawnLight = dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme.current.isLight
    val drawnId = dev.jellystructure.ravilo.ui.theme.LocalRaviloTheme.current.id
    fun save(theme: String? = null, follow: Boolean? = null, light: String? = null, dark: String? = null) {
        store.saveTheme(theme, follow, light, dark, onUndo = onThemeChange)?.let(onThemeChange)
    }
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    Text(str("settings.appearance"), color = colors.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = ui)
    Spacer(Modifier.height(10.dp))
    var boxFocused by rememberFocusVisual()
    Row(
        Modifier.clip(RoundedCornerShape(6.dp))
            .focusRing(boxFocused, RoundedCornerShape(6.dp), colors.focusRing, 2.dp)
            // Turning it off keeps the theme in use at that moment (the mockup's T·g), whichever pick that was.
            .dpadFocusable(focusRequester = entryFR, onFocused = { boxFocused = true }, onBlurred = { boxFocused = false }, onSelect = { save(follow = !follow, theme = if (follow) drawnId else null) })
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(16.dp).clip(RoundedCornerShape(4.dp))
                .then(if (follow) Modifier.background(colors.accent) else Modifier.border(1.5.dp, colors.textDim, RoundedCornerShape(4.dp))),
            contentAlignment = Alignment.Center,
        ) { if (follow) Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        Text(str("theme.follow_desk"), color = colors.text, fontSize = 13.sp, fontFamily = ui)
    }
    Spacer(Modifier.height(14.dp))
    @Composable
    fun swatches(ids: List<String>, active: String?, columns: Int, pick: (String) -> Unit) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ids.forEach { id -> ThemeSwatch(id, id == active, Modifier.weight(1f)) { pick(id) } }
            repeat(columns - ids.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    @Composable
    fun slot(label: String, inUse: Boolean, ids: List<String>, active: String?, pick: (String) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.width(120.dp).padding(top = 10.dp)) {
                Text(label, color = colors.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = ui)
                if (inUse) Text(str("theme.in_use"), color = colors.accentSecondary, fontSize = 11.5.sp, fontFamily = ui, modifier = Modifier.padding(top = 3.dp))
            }
            Box(Modifier.weight(1f)) { swatches(ids, active, 4, pick) }
        }
    }
    if (follow) {
        slot(str("theme.light"), drawnLight, RaviloThemes.lightThemes, config.themeLight) { id -> save(light = id) }
        slot(str("theme.dark"), !drawnLight, RaviloThemes.darkThemes, config.themeDark) { id -> save(dark = id) }
    } else {
        swatches(RaviloThemes.all, config.theme, 5) { id -> save(theme = id, dark = id.takeIf { RaviloThemes.isDark(it) }) }
    }
    Spacer(Modifier.height(14.dp))
    Text(str("theme.synced"), color = colors.textDim, fontSize = 12.sp, fontFamily = ui)
}

/** `.sw > div` — a theme as a small picture of itself: its page colour, a bar of its accent, its name under it; the pick wears a ring. */
@Composable
private fun ThemeSwatch(id: String, active: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val colors = RaviloTheme.colors
    val theme = (dev.jellystructure.ravilo.ui.theme.ThemeId.of(id) ?: dev.jellystructure.ravilo.ui.theme.ThemeId.AURORA).colors()
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.dpadFocusable(onFocused = { focused = true }, onBlurred = { focused = false }, onSelect = onPick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                .then(if (active) Modifier.border(3.dp, colors.accent, shape) else Modifier.border(1.dp, colors.fg.copy(alpha = if (focused) 0.5f else 0.16f), shape))
                .padding(if (active) 3.dp else 1.dp).clip(RoundedCornerShape(if (active) 7.dp else 9.dp)).background(theme.background),
            contentAlignment = androidx.compose.ui.BiasAlignment(-0.62f, 0.62f),
        ) { Box(Modifier.fillMaxWidth(0.58f).fillMaxHeight(0.14f).background(theme.accentGradient, RoundedCornerShape(4.dp))) }
        Text(str("theme.$id"), color = if (active) colors.text else colors.textSecondary, fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, fontFamily = dev.jellystructure.ravilo.ui.theme.SystemUiFont)
    }
}

/** R338 — one theme: a small two-tone swatch (the theme's page and its accent), then its name. */
@Composable
internal fun ThemePill(
    id: String,
    active: Boolean,
    focusRequester: FocusRequester,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: () -> Unit,
    onSelect: () -> Unit,
    /** DEB-11471 (DEB-11324 FR-1) — the first pill of a row rests on the page's gutter and grows away from it: 0 there, 0.5 elsewhere. */
    originX: Float = 0.5f,
) {
    val colors = RaviloTheme.colors
    val swatch = (dev.jellystructure.ravilo.ui.theme.ThemeId.of(id) ?: dev.jellystructure.ravilo.ui.theme.ThemeId.AURORA).colors()
    var focused by rememberFocusVisual()
    // DEB-11328 (FR-3, FR-4) — a choice of pills: each is the filter chip, with the ✓ when chosen. The look is always in the chain (R338): a modifier that
    // comes and goes ahead of the focus target re-creates it (bedroom TV, 2026-09-30).
    val look = rememberChipLook(focused, active, RoundedCornerShape(10.dp), colors, if (active) colors.accent else colors.surfaceVariant, originX = originX)
    Row(
        modifier = Modifier
            .then(look.surface)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false },
                onLeft = onLeft,
                onRight = onRight,
                onUp = onUp,
                onDown = onDown,
                onSelect = onSelect,
            )
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.size(18.dp).clip(CircleShape).border(1.dp, colors.fg.copy(alpha = 0.25f), CircleShape)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(swatch.background))
            Box(Modifier.weight(1f).fillMaxHeight().background(swatch.accent))
        }
        ChipLabel(look, str("theme.$id"), if (active) colors.onAccent else if (focused) colors.text else colors.textSecondary,
            if (active || focused) FontWeight.SemiBold else FontWeight.Normal, 14.sp)
    }
}

/** DEB-4843's Experimental badge colour, as the profile's Samsung row draws it. */
private val ExperimentalBadgeGreen = Color(0xFF2FA866)

@Composable
private fun SectionHeader(title: String) {
    val colors = RaviloTheme.colors
    Text(title, color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
}

/**
 * DEB-11330 (FR-4) — the TV's switch: a pill with the word and a knob. On is `accentDim` with the word on the left of a knob on the right; Off is outlined with
 * the knob on the left and the word on the right, so On and Off differ by fill, position and word. In focus the switch is redrawn in `faceInk` — On a filled pill
 * whose word and knob are the face's own colour (`focusRing`, FR-13) so they read on it, Off an outlined pill with word and knob `faceInk`. The row's ink does not reach the
 * switch (DEB-11468): a `SrcIn` over a filled pill would turn the pill, the word and the knob one colour.
 */
@Composable
internal fun TvSwitch(checked: Boolean, focused: Boolean) {
    val colors = RaviloTheme.colors
    val shape = RoundedCornerShape(50)
    val fill = if (focused) colors.faceInk else colors.accentDim
    val onInk = if (focused) colors.focusRing else colors.onAccentDim
    val offInk = if (focused) colors.faceInk else colors.textSecondary
    val knob: @Composable () -> Unit = {
        Box(Modifier.size(14.dp).background(if (checked) onInk else offInk, CircleShape).testTag(if (checked) TV_SWITCH_KNOB_ON else TV_SWITCH_KNOB_OFF))
    }
    Row(
        Modifier.testTag(if (checked) TV_SWITCH_ON else TV_SWITCH_OFF)
            .then(if (checked) Modifier.background(fill, shape) else Modifier.border(1.5.dp, offInk, shape))
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (checked) {
            Text(str("on"), color = onInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            knob()
        } else {
            knob()
            Text(str("off"), color = offInk, fontSize = 12.sp)
        }
    }
}

const val TV_SWITCH_ON = "tv-switch-on"
const val TV_SWITCH_OFF = "tv-switch-off"
const val TV_SWITCH_KNOB_ON = "tv-switch-knob-on"
const val TV_SWITCH_KNOB_OFF = "tv-switch-knob-off"

@Composable
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    focusRequester: FocusRequester,
    onToggle: () -> Unit,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    /** DEB-10068 (FR-1) — a small pill after the label (*Experimental*), in the green of the profile's Samsung row. */
    badge: String? = null,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val deskLayout = dev.jellystructure.ravilo.ui.theme.isDesktopLayout   // R337 — a switch, the platforms' own control

    // DEB-11330 (FR-4) — on the TV the row is `surfaceVariant` at rest and the white face in focus, and its switch has a knob; elsewhere the box and ring stay.
    val rowShape = RoundedCornerShape(10.dp)
    val look = rememberRowLook(focused, rowShape, colors, colors.surfaceVariant,
        Modifier.background(if (deskLayout) colors.surface else colors.surfaceVariant, rowShape).focusRing(focused, rowShape, colors.focusRing, 2.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(look.surface)
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                // Bug fix (found via live TV testing) — onBlurred was never wired, so once a row was
                // focused its border never cleared: both Playback rows showed the focus ring
                // simultaneously after navigating away from the first one.
                onBlurred = { focused = false },
                onSelect = onToggle,
                onUp = onUp,
                onDown = onDown,
            )
            .padding(horizontal = if (deskLayout) 14.dp else 20.dp, vertical = if (deskLayout) 11.dp else 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // R229 bug fix: an unweighted label next to a fixed-size On/Off pill let a long label (e.g.
        // "Show progress on Continue Watching") claim the row's full width before the pill was ever
        // measured, squeezing the pill to near-zero width and wrapping its text one letter per line.
        // weight(1f) reserves the pill's own natural size first and lets the label wrap into the
        // remainder instead, on any screen width.
        Row(Modifier.weight(1f).padding(end = 12.dp).then(look.ink()), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = if (focused || deskLayout) colors.text else colors.textSecondary,
                fontSize = if (deskLayout) 13.5.sp else 15.sp,
                fontFamily = if (deskLayout) dev.jellystructure.ravilo.ui.theme.SystemUiFont else null,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (badge != null) {
                Spacer(Modifier.width(8.dp))
                Text(badge.uppercase(), color = ExperimentalBadgeGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                    modifier = Modifier.background(ExperimentalBadgeGreen.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
        if (deskLayout) DeskSwitch(checked)
        else if (look.tv) TvSwitch(checked, focused)
        else Box(
            modifier = Modifier
                .background(if (checked) colors.accent else colors.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(if (checked) str("on") else str("off"), color = if (checked) colors.onAccent else colors.textSecondary, fontSize = 12.sp)
        }
    }
}
