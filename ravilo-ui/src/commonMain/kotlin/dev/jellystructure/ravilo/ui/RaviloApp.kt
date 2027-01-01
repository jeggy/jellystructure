package dev.jellystructure.ravilo.ui

import dev.jellystructure.ravilo.ui.components.WaitIndicator
import dev.jellystructure.ravilo.ui.components.WaitSize
import dev.jellystructure.ravilo.ui.music.asPlaylistWrites
import dev.jellystructure.ravilo.ui.music.asPlaylistChanges
import dev.jellystructure.ravilo.ui.screens.TvApproveStore
import dev.jellystructure.ravilo.ui.screens.TvClientApproveApi
import dev.jellystructure.ravilo.ui.screens.CastJoinInbox
import dev.jellystructure.ravilo.ui.screens.TvLinkInbox
import dev.jellystructure.ravilo.ui.screens.TvLinkAction
import dev.jellystructure.ravilo.ui.screens.isValidTvCode
import dev.jellystructure.ravilo.ui.screens.tvLinkAction
import dev.jellystructure.ravilo.ui.screens.tvLinkRoute
import dev.jellystructure.ravilo.ui.screens.moveOnReturnFocus
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import dev.jellystructure.ravilo.ui.screens.themeSettings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import dev.jellystructure.ravilo.ui.seams.windowDragArea
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocus
import dev.jellystructure.ravilo.ui.focus.arrowKeysMoveFocusFor
import dev.jellystructure.ravilo.ui.focus.keyboardMode
import dev.jellystructure.ravilo.ui.focus.BackToTopRegistry
import dev.jellystructure.ravilo.ui.focus.LocalBackToTop
import dev.jellystructure.ravilo.ui.homehook.HomeHook
import dev.jellystructure.ravilo.ui.homehook.HomeRequestAction
import dev.jellystructure.ravilo.ui.homehook.backAtHomeRootLeavesApp
import dev.jellystructure.ravilo.ui.homehook.homeRequestAction
import dev.jellystructure.ravilo.i18n.resolveAndRememberLanguage
import dev.jellystructure.ravilo.ui.screens.installDeviceLanguageStore
import dev.jellystructure.ravilo.ui.screens.BrowseKind
import dev.jellystructure.ravilo.ui.screens.BrowseScreen
import dev.jellystructure.ravilo.ui.screens.BrowseStore
import dev.jellystructure.ravilo.ui.screens.ChannelScreen
import dev.jellystructure.ravilo.ui.screens.ChannelStore
import dev.jellystructure.ravilo.ui.screens.SeededBrowseScreen
import dev.jellystructure.ravilo.ui.screens.SeededBrowseStore
import dev.jellystructure.ravilo.ui.screens.DiscoverDetailScreen
import dev.jellystructure.ravilo.ui.screens.DiscoverDetailStore
import dev.jellystructure.ravilo.ui.screens.DiscoverScreen
import dev.jellystructure.ravilo.ui.screens.DiscoverSegment
import dev.jellystructure.ravilo.ui.screens.DiscoverStore
import dev.jellystructure.ravilo.ui.screens.defaultDiscoverSegment
import dev.jellystructure.ravilo.ui.screens.discoverSegments
import dev.jellystructure.ravilo.ui.screens.nextDiscoverSegment
import dev.jellystructure.ravilo.ui.screens.seedFacet
import dev.jellystructure.ravilo.ui.screens.OneRemoteScreen
import dev.jellystructure.ravilo.ui.components.CastController
import dev.jellystructure.ravilo.ui.components.CastConnectingBar
import dev.jellystructure.ravilo.ui.components.CastSheetHost
import dev.jellystructure.ravilo.ui.components.AirPlayNoticeBar
import dev.jellystructure.ravilo.ui.seams.platformAirPlay
import dev.jellystructure.ravilo.ui.components.reconnectsTo
import dev.jellystructure.ravilo.ui.screens.castMiniBarVisible
import dev.jellystructure.ravilo.ui.components.LocalCast
import dev.jellystructure.ravilo.ui.components.LocalCastHandoff
import dev.jellystructure.ravilo.ui.components.castArtFor
import dev.jellystructure.ravilo.ui.components.castQueueFor
import dev.jellystructure.shared.tv.EventsCatchUp
import dev.jellystructure.ravilo.ui.seams.EventsSocketLog
import dev.jellystructure.shared.tv.ReconnectBackoff
import dev.jellystructure.ravilo.ui.seams.acceptsRemoteCommand
import dev.jellystructure.ravilo.ui.seams.acceptsPlayerCommand
import dev.jellystructure.ravilo.ui.seams.acceptsServerMessage
import dev.jellystructure.ravilo.ui.seams.MediaSocketHold
import dev.jellystructure.ravilo.ui.seams.rememberAppOnScreen
import dev.jellystructure.ravilo.ui.seams.rememberDeviceStateProbe
import dev.jellystructure.ravilo.ui.seams.rememberCastSender
import dev.jellystructure.ravilo.ui.screens.TaxonomyStore
import dev.jellystructure.ravilo.ui.screens.HomeScreen
import dev.jellystructure.ravilo.ui.screens.firstFeedWarmUrls
import dev.jellystructure.ravilo.ui.screens.homeSeedWarmUrls
import dev.jellystructure.ravilo.ui.screens.HomeSnapshot
import dev.jellystructure.ravilo.ui.screens.HomeSnapshotCache
import dev.jellystructure.ravilo.ui.screens.homeSeedFeed
import dev.jellystructure.ravilo.ui.screens.homeStoreKey
import dev.jellystructure.ravilo.ui.screens.HomeState
import dev.jellystructure.ravilo.ui.screens.HomeStore
import dev.jellystructure.ravilo.ui.screens.LiveTvGuideScreen
import dev.jellystructure.ravilo.ui.screens.LiveTvGuideStore
import dev.jellystructure.ravilo.ui.screens.LiveTvPlayerScreen
import dev.jellystructure.ravilo.ui.screens.LiveTvPlayerStore
import dev.jellystructure.ravilo.ui.screens.MovieDetailScreen
import dev.jellystructure.ravilo.ui.screens.MovieDetailStore
import dev.jellystructure.ravilo.ui.screens.MultiTokenStore
import dev.jellystructure.ravilo.ui.screens.LoginScreen
import dev.jellystructure.ravilo.ui.screens.TvSignInScreen
import dev.jellystructure.ravilo.ui.screens.LoginStore
import dev.jellystructure.ravilo.ui.screens.PlayerScreen
import dev.jellystructure.ravilo.ui.screens.PlayerStore
import dev.jellystructure.ravilo.ui.screens.ProfilePickerScreen
import dev.jellystructure.ravilo.ui.screens.ProfilePickerStore
import dev.jellystructure.ravilo.ui.screens.RaviloNavTarget
import dev.jellystructure.ravilo.ui.screens.raviloNavTarget
import dev.jellystructure.ravilo.ui.screens.SearchScreen
import dev.jellystructure.ravilo.ui.screens.SearchStore
import dev.jellystructure.ravilo.ui.screens.SeerrSearchScreen
import dev.jellystructure.ravilo.ui.screens.SeerrSearchStore
import dev.jellystructure.ravilo.ui.screens.SeriesDetailScreen
import dev.jellystructure.ravilo.ui.screens.SeriesDetailStore
import dev.jellystructure.ravilo.ui.screens.SettingsScreen
import dev.jellystructure.ravilo.ui.screens.SettingsStore
import dev.jellystructure.ravilo.ui.screens.signOutActiveSession
import dev.jellystructure.ravilo.ui.screens.UpcomingDetailScreen
import dev.jellystructure.ravilo.ui.screens.UpcomingDetailStore
import dev.jellystructure.ravilo.ui.screens.UpcomingStore
import dev.jellystructure.ravilo.ui.screens.DiscoverPrefs
import dev.jellystructure.ravilo.ui.screens.upcomingEmptyAfter
import dev.jellystructure.ravilo.ui.screens.WatchedBus
import dev.jellystructure.ravilo.ui.i18n.WithLocale
import dev.jellystructure.ravilo.ui.i18n.str
import coil3.compose.LocalPlatformContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import dev.jellystructure.ravilo.ui.theme.RaviloDimens
import dev.jellystructure.ravilo.ui.components.BottomNavItem
import dev.jellystructure.ravilo.ui.components.LibraryTypePill
import dev.jellystructure.ravilo.ui.components.OnReselect
import dev.jellystructure.ravilo.ui.components.RaviloBottomNav
import dev.jellystructure.ravilo.ui.components.ProfileMenu
import dev.jellystructure.ravilo.ui.components.ServerMessageHost
import dev.jellystructure.ravilo.ui.components.UpdateToast
import dev.jellystructure.ravilo.ui.perf.FrameTrackerOverlay
import dev.jellystructure.ravilo.ui.seams.prefetchImage
import dev.jellystructure.ravilo.ui.seams.safeAreaPadding
import dev.jellystructure.ravilo.ui.theme.LocalCompact
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloMotion
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.ravilo.ui.theme.rememberRaviloTheme
import dev.jellystructure.ravilo.ui.screens.passwordRow
import dev.jellystructure.ravilo.ui.samsungtv.asSamsungBackend
import dev.jellystructure.shared.tv.AcquisitionRecord
import dev.jellystructure.shared.tv.NavigateEnvelope
import dev.jellystructure.shared.tv.PlayItemEnvelope
import dev.jellystructure.shared.tv.REMOTE_DECLARATION_APP
import dev.jellystructure.shared.tv.RemoteCommand
import dev.jellystructure.shared.tv.remoteCommandOf
import dev.jellystructure.shared.tv.ServerMessageEnvelope
import dev.jellystructure.shared.tv.Channel
import dev.jellystructure.shared.tv.MediaCard
import dev.jellystructure.shared.tv.MediaKind
import dev.jellystructure.shared.tv.RowKind
import dev.jellystructure.shared.tv.Skin
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.tileScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * R33 live-config signal. The active session's WebSocket emits here on every `config_changed` (and on
 * (re)connect); the visible layout screen (Home/Channel/Settings) collects it for a silent refresh.
 */
val LocalLiveConfig = staticCompositionLocalOf<SharedFlow<Long>?> { null }

/** R49 — payload-bearing acquisition updates (Phase 56 `acquisition_changed`); Discover screens patch tiles live. */
val LocalLiveAcquisition = staticCompositionLocalOf<SharedFlow<AcquisitionRecord>?> { null }

/** R152 — Jellyfin dashboard "send message" events, relayed device-addressed via the Phase 110 session
 *  bridge; collected by [dev.jellystructure.ravilo.ui.components.ServerMessageHost] at the app root. */
val LocalServerMessages = staticCompositionLocalOf<SharedFlow<ServerMessageEnvelope>?> { null }

/**
 * R237 (FR-R237-3) — what to do when the player reports that this TV must sign in again: revoke and
 * forget just this profile, then land on the picker or the login gate (the same exit R234's forced
 * sign-out uses). Null ⇒ the player offers Back alone.
 *
 * Deliberately a CompositionLocal rather than a `PlayerScreen` parameter. It was a parameter first,
 * and that shipped a release-build crash: `PlayerScreen` already took 15 arguments, and the 16th
 * pushed the Compose compiler's generated `$changed`/`$default` mask arrangement into a shape ART's
 * verifier rejects outright — `java.lang.VerifyError: Verifier rejected class …PlayerScreen…
 * register v2 has type Precise Reference: java.lang.String but expected Integer`. The player died
 * the instant it was opened. It reproduces ONLY in the R8-minified release build, so every compile
 * check and unit test passed; it was caught by opening an episode on the stue TV. Adding another
 * parameter to `PlayerScreen` will bring it back — route new inputs through here or a holder object.
 */
val LocalReauthRequired = staticCompositionLocalOf<(() -> Unit)?> { null }

/** R159 — is the app's viewport currently taller than it is wide? Recomputed live on resize/rotation
 *  (TVs/desktop web: always false; a phone held upright: true; a resized browser window follows too).
 *  Drives portrait-only presentation overrides (starting with hero height) — the client only *selects*
 *  by its own viewport, both numbers are server-pushed, so this stays presentation selection, not
 *  derived state (same class as [LocalTileScale]'s uiDensity). */
val LocalPortrait = staticCompositionLocalOf { false }

/** Tile-size multiplier from the active user's `RaviloConfig.uiDensity`; read by [dev.jellystructure.ravilo.ui.components.Tile]. */
val LocalTileScale = staticCompositionLocalOf { 1f }

/** R174 — poster-grid items per row (all-movies/series browse + search + request search). Two values,
 *  server-pushed on the one config payload; the screen selects by [LocalPortrait] (same presentation-
 *  selection class as [LocalTileScale]). Defaults match the shared config: 6 landscape, 2 portrait. */
val LocalGridColumns = staticCompositionLocalOf { 6 }
val LocalPortraitGridColumns = staticCompositionLocalOf { 2 }

/** R61 — server base URL (e.g. `http://192.168.1.100:8080`); used to resolve relative logo/image URLs. */
val LocalServerBaseUrl = staticCompositionLocalOf { "" }

/** R65 — active user's Jellyfin avatar URL; null if the user has no profile picture. */
val LocalUserAvatarUrl = staticCompositionLocalOf<String?> { null }

/** DEB-2597 (FR-2) — the active viewer's id and name; every avatar draws `ProfileFace` from these and [LocalUserAvatarUrl]. */
data class UserProfile(val userId: String, val displayName: String)
val LocalUserProfile = staticCompositionLocalOf { UserProfile("", "") }

// ─── Navigation direction (drives AnimatedContent transitionSpec) ─────────────

private enum class NavDir { Forward, Back, Reset }

// ─── Navigation destinations ──────────────────────────────────────────────────

private var searchVisitCounter = 0L
/** R295 — see [Dest.Search.visit]. Main-thread only, like every navigation call. */
private fun nextSearchVisit(): Long = ++searchVisitCounter

/** DEB-3984 (FR-12) — the detail page the server's answer opens: the right kind, carrying the run so far plus this title. */
internal fun surpriseDest(answer: dev.jellystructure.shared.tv.SurpriseAnswer, shown: List<String>, displayName: String): Dest =
    if (answer.kind == MediaKind.SERIES) Dest.SeriesDetail(answer.id, displayName, shown + answer.id)
    else Dest.MovieDetail(answer.id, displayName, shown + answer.id)

/** DEB-4767 (FR-R370-9) — a play pushed over the app's own player takes its place; over any other page it is pushed. */
internal fun playPushReplacesTop(top: Dest?): Boolean = top is Dest.Player

internal sealed class Dest {
    data object Login : Dest()
    data object ProfilePicker : Dest()
    data class Home(val displayName: String) : Dest()
    data class ChannelView(val channel: Channel, val displayName: String) : Dest()
    data class Browse(val kind: BrowseKind, val displayName: String) : Dest()
    // R187 — the "→ See all" seeded browse page: [seedQuery]/[seedMediaKind] mirror Row's own fields
    // (null seedQuery = no additional filter, e.g. a Newly-Added-style kind-only seed). [continueWatching]
    // routes to the dedicated GET /tv/continue/all path instead (Continue Watching isn't seed-representable
    // — see the R187 spec's §G-4) and hides the facet bar (FR-RV-BROWSE1-1's "full in-progress list", not
    // a filterable catalog view). Not deep-linkable (the seed has no URL-safe encoding) — see toRoute().
    data class SeededBrowse(
        val seedQuery: dev.jellystructure.shared.tv.ConditionGroup?,
        val seedMediaKind: String?,
        val title: String,
        val breadcrumb: String?,
        val continueWatching: Boolean,
        val displayName: String,
        /** R187 fix — which section tab (if any) this seeded page IS, so the AppBar highlights it;
         *  -1 for a drill-in ("→ See all") page that isn't itself a tab. */
        val activeNav: Int = -1,
        /** R190 §B/§C — set only for a person seed: [personRoleLine] renders as the meta line under the
         *  person's name (FR-RV-PPL1-3), [personTmdbId] drives the Seerr overflow row fetch (§C). Both
         *  null for every other seed source (row/kind/channel). */
        val personRoleLine: String? = null,
        val personTmdbId: Int? = null,
        /** DEB-8695 (DEB-8652, FR-1) — the person's `w185` photo, as the face the viewer tapped drew it; the page draws it at once. */
        val personImageUrl: String? = null,
        /** R253 (FR-R253-2) — the row's own order (225's `Row.sort_by`/`sort_descending`), so the page OPENS
         *  in it. An initial value only; null = R187's default. The pin list never reaches the client. */
        val sortBy: String? = null,
        val sortDescending: Boolean? = null,
        /** R219 (FR-R219-6) — set only alongside [continueWatching] == true, when reached from a
         *  channel's own Continue row; forwarded to [SeededBrowseStore] unchanged. R318: also set for a
         *  channel's Recommended row. */
        val channelId: String? = null,
        /** R318 (FR-R318-2b) — the Recommended row's See all (see [SeededBrowseStore.recommendations]). */
        val recommendations: Boolean = false,
    ) : Dest()
    /** R277 — [focusInput] is set by tapping the bottom bar's Search item while Search is already
     *  showing, and is consumed by the screen (replaceTop with it cleared) so the next tap sets a
     *  fresh one. Same shape as [Discover.focusSegment], and for the same reason.
     *  R295 (FR-R295-1) — [visit] is new on every push and kept by copy(), so Search can tell "the
     *  viewer came Back to me" (same visit: land on the result they opened) from "the viewer came here
     *  afresh" (new visit: R277's text field and keyboard). */
    data class Search(val displayName: String, val focusInput: Boolean = false, val visit: Long = nextSearchVisit()) : Dest()
    // R170 — Coming Soon (the old Upcoming tab) and Request (the old Top-10/Discover tab) are now the
    // two segments of one merged Discover tab; `segment` decides which of UpcomingScreen/DiscoverScreen
    // actually renders (see DiscoverSegment/defaultDiscoverSegment in NavItems.kt).
    // R243 — [focusSegment] is set by a segment-bar switch (replaceTop), so the next screen keeps
    // focus on the chip that was pressed rather than parking it on the AppBar (FR-R243-7).
    // R310 (FR-R310-5) — `null` when no segment is available at all: Discover opens with no chips and
    // FR-R243-8's one sentence.
    data class Discover(val displayName: String, val segment: DiscoverSegment?, val focusSegment: Boolean = false) : Dest()
    // R171 — addressed by mediaType ("movie"|"tv") + tmdbId; Request rows have no rank concept.
    data class DiscoverItem(val mediaType: String, val tmdbId: Int, val displayName: String) : Dest()
    // R171 — the Request tab's Seerr-scoped search (FR-R171-3), a separate destination from the
    // library `Dest.Search` above (different result type/action: request tiles, not play tiles).
    data class SeerrSearch(val displayName: String, val query: String = "") : Dest()
    data class UpcomingDetail(val id: String, val displayName: String) : Dest()
    // DEB-3984 (FR-12) — [surpriseShown] is every id Surprise me has shown in this run, this page's own last; empty on an
    // ordinary detail page. It is what makes the SURPRISE kicker and *Another one* appear, and what Another one excludes.
    /** DEB-5839 (FR-4) — [card] is the tile it was opened from, a client value that never crosses the wire; null for a deep link, Surprise me or Search. */
    data class MovieDetail(val itemId: String, val displayName: String, val surpriseShown: List<String> = emptyList(), val card: MediaCard? = null) : Dest()
    data class SeriesDetail(val itemId: String, val displayName: String, val surpriseShown: List<String> = emptyList(), val card: MediaCard? = null) : Dest()
    data class Player(
        val itemId: String,
        val title: String,
        val kicker: String? = null,
        val nextEpId: String? = null,
        val nextEpLabel: String? = null,
        val nextEpTitle: String? = null,
        val displayName: String,
        val episodes: List<dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry>? = null,
        val currentEpIndex: Int = 0,
        /** FR-R375-8/9 — the counted series order; [episodes] remains the current season's rail. */
        val seriesEpisodes: List<dev.jellystructure.ravilo.ui.screens.PlayerEpisodeEntry> = emptyList(),
        /** R181 — the series' own item id (or, for a movie, the movie's own id — it's its own bucket)
         *  for per-series remembered audio/subtitle choices. */
        val seriesId: String? = null,
        /** R181/R180 — the title's original-audio language, for the player's "Dubbed" audio badge. */
        val originalLanguage: String? = null,
        /** R192 — poster fallback for the OS media session's artwork (movies; series derive a still
         *  from [episodes] instead, so this is left null on that path). */
        val posterUrl: String? = null,
        /** Phase 150 — this title's own intro/credits segments (R182 Skip Intro / Skip Credits). */
        val segments: dev.jellystructure.shared.tv.TvSegmentMarkers = dev.jellystructure.shared.tv.TvSegmentMarkers(),
        /** R303 (FR-R303-2) — what the chrome shows top right: the film's or the SERIES' clearlogo (R214's
         *  versioned proxy URL, straight from the detail payload or the play push) and its ink (Phase 232);
         *  [seriesName] only for an episode, the text fallback when there is no logo. The player fetches nothing. */
        val logoUrl: String? = null,
        val logoInk: String? = null,
        val seriesName: String? = null,
        /** R343 (FR-R343-4) — this start is a finished series' Start over (only the first episode carries it). */
        val startOver: Boolean = false,
        /** R343 (FR-R343-5, dev review item 14) — the shuffle this entry belongs to, in play order, and its place
         *  in it. Null = an ordinary play. Not saved: after a low-memory restore the shuffle ends with the entry. */
        val shufflePlan: List<dev.jellystructure.ravilo.ui.screens.EpisodePlayContext>? = null,
        val shuffleAt: Int = 0,
        /** R343 — this entry is a shuffled one (from 0:00, no resume point left behind); true with a plan, and on
         *  an entry restored from the resume record without one. */
        val shuffled: Boolean = false,
        /** R370/R372 — the place a film sent here by another app starts at (see PlayerScreen's `startAtMs`). */
        val startAtMs: Long? = null,
        /** R370 (FR-R370-7, DEB-781) — the queue a session hand-over gave this play, in play order, and [serverQueueAt]
         *  — where this entry sits in it; [serverSessionId] is the session it belongs to. Empty on every other road
         *  (an ordinary play, a rail pick, a shuffle — those carry [episodes] or [shufflePlan] instead). Not saved:
         *  after a low-memory restore the hand-over's queue ends with the entry, as a shuffle's plan does. */
        val serverQueue: List<dev.jellystructure.shared.tv.SessionQueueEntry> = emptyList(),
        val serverQueueAt: Int = 0,
        val serverSessionId: String? = null,
        /** R370 (FR-R370-8) — [nextEpId] is a shuffle's next entry, so the card says *UP NEXT · SHUFFLED* (R343
         *  FR-R343-8). A deliberate sibling of [shuffled], which means something else on this screen: *this entry
         *  was started from 0:00 and leaves no resume point*. A push carries the card's fact without the start's. */
        val shuffledNextUp: Boolean = false,
        /** DEB-2939 (FR-13) — nothing follows this episode (a newest-first series): no next, no credits card, and a
         *  rail pick plays on to nothing either; a cast of it sends this episode alone (FR-14). */
        val nothingFollows: Boolean = false,
        /** DEB-4072 (DEB-3995 FR-16) — played from the phone's own storage (the Downloads page): no server start, heartbeat, stop or restream; progress is queued. */
        val fromDownload: Boolean = false,
        /** DEB-5841 (FR-1) — a play of a film (`MediaKind.MOVIE`): at its end the player may open the after-film page. Set at every
         *  film start; an episode, a music video and a trailer never set it. Client-side. */
        val isFilm: Boolean = false,
        /** DEB-8622 (FR-5) — the film's release year, for the card the player's own cast reports. Client-side only; null where the play did not begin on the film's page. */
        val year: Int? = null,
        /** DEB-10070 (DEB-9778 FR-6) — the film's synopsis, for the calm player's paused card. Client-side only; null where the play did not begin on the film's page. */
        val overview: String? = null,
        /** DEB-5841 (FR-3) — the related titles the film's own page already held, carried so the after-film page needs no fetch.
         *  Null = unknown (the page fetches). Client-side only: never saved in the resume record. */
        val related: List<MediaCard>? = null,
        /** DEB-5841 (FR-5) — the film's backdrop for the after-film page; null when the play did not begin on the film's page. */
        val backdropUrl: String? = null,
        /** DEB-11525 (DEB-11501 FR-10) — the title's name when this play is one of its extras (the player's context line); null for every other play. Client-side only. */
        val extraOf: String? = null,
    ) : Dest()
    /** DEB-5841 (FR-1) — what opens in the player's place when a film ends; it holds no stream. No route of its own: a reload opens Home. */
    data class PostFilm(
        val itemId: String, val title: String, val displayName: String,
        val logoUrl: String? = null, val logoInk: String? = null, val backdropUrl: String? = null,
        val related: List<MediaCard>? = null,
    ) : Dest()
    /** DEB-11677 (DEB-11501 FR-8) — a concert's small page in music mode: its picture, Play and its extras. [video] is the artist row's card it opened from. */
    data class MusicVideoPage(val video: dev.jellystructure.shared.tv.MusicVideoCard, val artistName: String, val displayName: String) : Dest()
    data class Settings(val displayName: String) : Dest()
    // R304 (FR-R304-1) — the phone's Profile PAGE: the fifth bottom-bar item, on the stack like the other
    // four, so Back, the pill and scroll-to-top all work the way they do everywhere else. A re-tap of the
    // bar's item scrolls it to the top through the same [reselectTick] as the other four (FR-R304-1,
    // R267 FR-R267-9). Handset only — the TV keeps R170's dropdown.
    data class Profile(val displayName: String) : Dest()
    // R304 (FR-R304-4) — App language, pushed from Profile; the per-viewer setting R161/R162 shipped.
    data class AppLanguage(val displayName: String) : Dest()
    // R234 (FR-R234-1) — phone/web only; the caller gates the ProfileMenu row that reaches this on
    // !isTvPlatform, but the destination itself is reachable by any platform that pushes it.
    data class YourProfile(val displayName: String) : Dest()
    // R234 (FR-R234-4) — every platform, reached from Settings' Account section.
    data class ChangePassword(val displayName: String) : Dest()
    // DEB-2233 (FR-6) — *Sign in a TV*, on the phone, Ravilo Web and the desktop. [code] came in a link (`/tv?c=` or the App Link).
    data class SignInTv(val displayName: String, val code: String? = null) : Dest()
    // DEB-4843 (FR-1) — the experimental Samsung TV install guide; the Android phone only.
    data class SamsungTv(val displayName: String) : Dest()
    // Phase R177 — a deliberate sibling to Player (see LiveTvPlayerStore's doc comment): live channels
    // have no resume position and need Jellyfin's explicit open/close handshake, so this is its own
    // destination rather than a branch of Dest.Player. Never reached from raviloNavItems (no top-nav
    // tab) — only from the Home "On now" row or the guide below.
    data class LiveTv(val channelId: String, val displayName: String) : Dest()
    data class LiveTvGuide(val displayName: String) : Dest()
    // DEB-2185 (FR-1) — the one remote, for a playback on another place. Reached from the mini bar, from a *Playing
    // everywhere* row, from a detail screen's "Play on {device}", or by the hand-off from inside the local player.
    // [sessionId] is the server's row when the door knew it; null = the cast this app holds a link to. Whether the
    // remote is driven over this app's own link or through the server is not the destination's to say (FR-5).
    data class Remote(val displayName: String, val sessionId: String? = null) : Dest()
    /** R380 (FR-R380-3) — the TV's Now playing: music (or a book) the TV plays, a cast's or its own. TV only. */
    data class TvNowPlaying(val displayName: String) : Dest()
    // R321 — music mode's pages (the phone only). The four tabs sit on the bar; the three details hide it (R278's rule).
    data class MusicListen(val displayName: String) : Dest()
    /** [focusInput] — a re-tap of Browse raises the keyboard (R277's rule), consumed like [Search.focusInput]. */
    data class MusicBrowse(val displayName: String, val chip: String = "artists", val focusInput: Boolean = false) : Dest()   // R339 — Artists on arrival
    data class MusicPlaying(val displayName: String) : Dest()
    data class MusicQueue(val displayName: String) : Dest()
    data class AlbumDetail(val id: String, val displayName: String) : Dest()
    data class ArtistDetail(val id: String, val displayName: String) : Dest()
    data class PlaylistDetail(val id: String, val name: String, val displayName: String) : Dest()
    // R323 — a book and its author (the phone only; the bar hides, the mini bar stays).
    data class AudiobookDetail(val id: String, val displayName: String) : Dest()
    data class AudiobookAuthor(val id: String, val displayName: String) : Dest()
    // DEB-1501 — the viewer's support lane, reached from Profile (phone, web, Mac, Linux; never a TV). [SupportThread.number]
    // null is the first message of a ticket not yet filed; [seed] is the thread the 201 that filed it returned.
    /** DEB-4071 (DEB-3995 FR-9) — the phone's Downloads page, reached from Profile's Account card. Draws nothing on a device with no download controller. */
    data class Downloads(val displayName: String) : Dest()
    /** DEB-4912 (FR-11) — Apps and, inside it, All apps. [signedOut] is a screen opened from sign-in, the profile picker or server setup: no bar, and Back says where it goes (FR-12). */
    data class Apps(val displayName: String, val signedOut: Boolean = false) : Dest()
    data class SupportList(val displayName: String) : Dest()
    data class SupportThread(val displayName: String, val number: Long?, val seed: dev.jellystructure.shared.tv.SupportThread? = null) : Dest()

    // R80: each Dest maps to a hash route (web) or is ignored (android/TV).
    fun toRoute(): String = when (this) {
        is Login          -> "/login"
        is ProfilePicker  -> "/profiles"
        is Apps           -> "/apps"   // a TV screen: Ravilo Web never shows it, so nothing links here
        is SamsungTv      -> "/profile"   // DEB-4843 — Android phone only; a refresh lands on Profile
        is Home           -> "/home"
        is ChannelView    -> "/channel/${channel.id}"
        is Browse         -> "/browse/${kind.name.lowercase()}"
        is SeededBrowse   -> "/browse-seed" // not deep-linkable — the seed has no URL-safe encoding
        is Search         -> "/search"
        is Discover       -> "/discover"
        is DiscoverItem   -> "/discover/$mediaType/$tmdbId"
        is SeerrSearch    -> "/discover/search"
        is UpcomingDetail -> "/upcoming/$id"
        is MovieDetail    -> "/movie/$itemId"
        is SeriesDetail   -> "/series/$itemId"
        is Player         -> "/player/$itemId"
        is PostFilm       -> "/post-film/$itemId"   // DEB-5841 — routeToDest gives null for it: a reload opens Home
        is Settings       -> "/settings"
        is YourProfile    -> "/account/profile"
        is ChangePassword -> "/account/password"
        is SignInTv       -> "/account/tv"   // DEB-2233 — the code is never written into the URL
        is Profile        -> "/profile"            // R304
        is AppLanguage    -> "/account/language"   // R304
        is LiveTv         -> "/livetv/$channelId"
        is LiveTvGuide    -> "/livetv-guide"
        is Remote         -> "/remote"
        is TvNowPlaying   -> "/tv/now-playing"   // R380 — TV only
        is MusicListen    -> "/music"
        is MusicBrowse    -> "/music/browse"
        is MusicPlaying   -> "/music/playing"
        is MusicQueue     -> "/music/queue"
        is AlbumDetail    -> "/music/album/$id"
        is ArtistDetail   -> "/music/artist/$id"
        is MusicVideoPage -> "/music/video/${video.id}"   // DEB-11677 — routeToDest gives null for it: a reload opens Home, as for PostFilm
        is PlaylistDetail -> "/music/playlist/$id"
        is AudiobookDetail -> "/music/audiobook/$id"
        is AudiobookAuthor -> "/music/audiobook-author/$id"
        is Downloads      -> "/downloads"   // DEB-4071
        is SupportList    -> "/support"
        is SupportThread  -> if (number == null) "/support/new" else "/support/$number"
    }
}

/**
 * DEB-1738 (FR-2) — the inverse of [Dest.toRoute] for the routes a load or a browser Back/Forward may open. Edit the two
 * together. A playback (`/player`, `/livetv/<id>`, `/cast`, `/session`), a route that is not a place (`/login`,
 * `/profiles`, `/browse-seed`, `/support/new`), every `/music/…` route, a malformed route and `""` give `null`; so does
 * `/channel/<id>`, which needs the channel list ([channelIdOf]). `/home` gives Home: nothing on top of it.
 */
internal fun routeToDest(route: String, displayName: String): Dest? {
    val parts = route.split('/')
    if (parts.first() != "") return null
    val seg = parts.drop(1)
    if (seg.isEmpty() || seg.any { it.isEmpty() }) return null
    val head = seg[0]
    return when (seg.size) {
        1 -> when (head) {
            "home" -> Dest.Home(displayName)
            "search" -> Dest.Search(displayName)
            "discover" -> Dest.Discover(displayName, null)   // the screen lands on the segment a tap on the tab picks
            "livetv-guide" -> Dest.LiveTvGuide(displayName)
            "settings" -> Dest.Settings(displayName)
            "profile" -> Dest.Profile(displayName)
            "downloads" -> Dest.Downloads(displayName)   // DEB-4071
            "support" -> Dest.SupportList(displayName)
            else -> null
        }
        2 -> {
            val a = seg[1]
            when (head) {
                "movie" -> Dest.MovieDetail(a, displayName)
                "series" -> Dest.SeriesDetail(a, displayName)
                "upcoming" -> Dest.UpcomingDetail(a, displayName)
                "browse" -> BrowseKind.entries.firstOrNull { it.name.lowercase() == a }?.let { Dest.Browse(it, displayName) }
                "account" -> when (a) {
                    "profile" -> Dest.YourProfile(displayName)
                    "password" -> Dest.ChangePassword(displayName)
                    "tv" -> Dest.SignInTv(displayName)   // DEB-2233 (FR-6)
                    "language" -> Dest.AppLanguage(displayName)
                    else -> null
                }
                "discover" -> if (a == "search") Dest.SeerrSearch(displayName) else null
                "support" -> a.toLongOrNull()?.takeIf { it > 0 }?.let { Dest.SupportThread(displayName, it) }
                else -> null
            }
        }
        3 -> if (head == "discover" && (seg[1] == "movie" || seg[1] == "tv")) {
            seg[2].toIntOrNull()?.let { Dest.DiscoverItem(seg[1], it, displayName) }
        } else if (head == "account" && seg[1] == "tv") {
            // DEB-2233 (FR-6) — a code held across a sign-in or a profile pick ([tvLinkRoute]).
            seg[2].takeIf(::isValidTvCode)?.let { Dest.SignInTv(displayName, it) }
        } else null
        else -> null
    }
}

/** DEB-1738 (FR-2) — the id in `/channel/<id>`, or `null` for any other route. The `Channel` itself comes from the list. */
internal fun channelIdOf(route: String): String? =
    route.takeIf { it.startsWith("/channel/") }?.removePrefix("/channel/")?.takeIf { it.isNotEmpty() && '/' !in it }

// ─── Root composable ──────────────────────────────────────────────────────────

@Composable
fun RaviloApp(
    apiClient: TvApiClient,
    initialDisplayName: String = "",
    onChangeServer: () -> Unit = {},
    // R340 (FR-R340-3) — "Everyone on this TV": every session is already revoked; forget the server and say so.
    onSignedOutEveryone: () -> Unit = onChangeServer,
) {
    // R212 — the last-known Home feed + display settings for this device's single cached session
    // (if any), read once at cold start. Mirrors initialDest's own bare `remember{}` below: it only
    // ever matters for the single-session fast path — a profile switch mid-session is already
    // handled live by refreshConfig(), independent of this seed.
    val initialSnapshot = remember { MultiTokenStore.getActive()?.userId?.let { HomeSnapshotCache.load(it) } }
    // DEB-4396 (DEB-4390, FR-4.3) — Home draws from this snapshot on its first frame; its first screen's artwork is
    // asked for now, at the tile sizes, so it is a disk-cache hit by the time the tiles compose.
    val seedWarmCtx = coil3.compose.LocalPlatformContext.current
    val feedWarmed = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val feed = initialSnapshot?.feed ?: return@LaunchedEffect
        dev.jellystructure.ravilo.ui.seams.prefetchImages(seedWarmCtx, apiClient.baseUrl, homeSeedWarmUrls(feed))
    }

    // R279 — the language ladder: the signed-in user's own setting (carried on the cached snapshot
    // at cold start, refreshed by refreshConfig() below), else whatever this device last drew in,
    // else English. The middle rung is what makes the login screen, the profile picker and the
    // pre-config frames of a cold start come up in the household's language instead of English.
    remember { installDeviceLanguageStore() }
    var lang by remember { mutableStateOf(resolveAndRememberLanguage(initialSnapshot?.uiLanguage)) }
    var tileScale by remember { mutableStateOf(initialSnapshot?.tileScale ?: 1f) }
    // DEB-3966 (FR-6) — Screen scale, seeded from the snapshot so a cold start draws its first frame at the saved scale.
    var uiScalePct by remember { mutableStateOf(initialSnapshot?.uiScalePct ?: 100) }
    // DEB-3984 (FR-13) — the server has GET /api/tv/surprise. Not in the snapshot: until the first config answer there is no button.
    var surpriseMe by remember { mutableStateOf(false) }
    // R174 — grid columns, server-pushed on the config; portrait falls back to the built-in 2.
    var gridColumns by remember { mutableStateOf(initialSnapshot?.gridColumns ?: 6) }
    var portraitGridColumns by remember { mutableStateOf(initialSnapshot?.portraitGridColumns ?: 2) }
    val themeState = rememberRaviloTheme(
        initial = initialSnapshot?.skin ?: Skin.AURORA,
        initialSettings = initialSnapshot?.themeSettings(),   // R338 — the theme settings the last session drew
    )

    // Fetch the active user's config and apply server-owned interface prefs (language + skin)
    val configScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    // R245 / 218 (FR-218-3/11) — the cast capability rides the config snapshot: absent ⇒ no button.
    var castAppId by remember { mutableStateOf<String?>(null) }
    // R265 (dev review item 5) — same shape as castAppId: server-pushed, so the glyph can be present
    // for a household's very first screen (an empty device list alone can't answer "is this on at all").
    var screensEnabled by remember { mutableStateOf(false) }
    // R360 (dev review item 2) — `RaviloConfig.screens.paired`: the sheet has a TV row. [configRefreshes] counts the
    // config reads, so each one re-applies it over the open sheet's newer answer (item 4), even when unchanged.
    var screensPaired by remember { mutableStateOf(false) }
    var configRefreshes by remember { mutableStateOf(0) }
    // R324 (dev review 12) — `RaviloConfig.cast.music`: the receiver on this server plays music queues (286).
    var castMusic by remember { mutableStateOf(false) }
    // DEB-4070 (DEB-3995 FR-1, FR-2) — the phone's downloads. The controller exists only on an Android phone; the config's `downloads` (the
    // operator's per-user switch, false from an older server) decides whether this viewer sees any of it.
    val downloadsController = remember(apiClient) { dev.jellystructure.ravilo.ui.downloads.platformDownloads(apiClient) }
    var downloadsEnabled by remember { mutableStateOf(false) }
    var downloadsOff by remember { mutableStateOf(false) }
    // DEB-4072 (FR-11) — the last config read found no server at all (no answer, or a bad gateway). Offline, the phone's own downloads are the
    // only page that works, so the Downloads page and its play do not wait on the config's `downloads` flag. [firstConfigRead] is the launch's.
    var serverOffline by remember { mutableStateOf(false) }
    var firstConfigRead by remember { mutableStateOf(false) }
    // DEB-4071 (FR-8) — what is fully on this phone, for the mark on cards and episode thumbs. Empty wherever there is no download surface.
    val downloadPhases = downloadsController?.phases?.collectAsState()?.value.orEmpty()
    val downloadedIdSet = remember(downloadPhases, downloadsEnabled) {
        if (downloadsEnabled) dev.jellystructure.ravilo.ui.downloads.downloadedIds(downloadPhases) else emptySet()
    }
    val downloadRecords = downloadsController?.records?.collectAsState()?.value.orEmpty()
    val profileDownloadBytes = remember(downloadRecords, downloadPhases) {
        dev.jellystructure.ravilo.ui.downloads.buildDownloadsPage(downloadRecords, downloadPhases).profileBytes
    }
    // DEB-1738 — false until the first config answer; see the Support lane's close-on-off effect.
    var configAnswered by remember { mutableStateOf(false) }
    // DEB-1854 (FR-6, FR-7) — server-resolved per viewer, so it rides the same config read; the form until it says otherwise.
    var passwordRow by remember { mutableStateOf<dev.jellystructure.ravilo.ui.screens.PasswordRow>(dev.jellystructure.ravilo.ui.screens.PasswordRow.Form) }
    fun refreshConfig() {
        configScope.launch {
            val read = runCatching { apiClient.getConfig() }
            if (read.isSuccess) serverOffline = false
            else if (dev.jellystructure.ravilo.ui.downloads.isServerUnreachable(read.exceptionOrNull())) serverOffline = true
            firstConfigRead = true   // after serverOffline, so the launch check below reads this read's answer
            read.getOrNull()?.let { cfg ->
                castAppId = cfg.cast?.appId
                castMusic = cfg.cast?.music == true   // R324 (dev review 12)
                // DEB-1501 (FR-1) — an app that reads no flag draws nothing; a TV never does, even with the flag on.
                dev.jellystructure.ravilo.ui.support.SupportLane.enabled.value = cfg.supportEnabled && !isTvPlatform
                configAnswered = true   // DEB-1738
                passwordRow = cfg.passwordRow()   // DEB-1854
                screensEnabled = cfg.screens?.enabled == true
                screensPaired = cfg.screens?.paired == true
                configRefreshes++
                // Remembered as well as applied, so signing out of this profile does not take the
                // household's language with it.
                lang = resolveAndRememberLanguage(cfg.uiLanguage)
                themeState.apply(cfg)   // R338 — the viewer's theme settings (or, from an older server, the skin)
                tileScale = cfg.uiDensity.tileScale()
                uiScalePct = cfg.uiScalePct   // DEB-3966 (FR-6) — live on the next config rev
                surpriseMe = cfg.surpriseMe   // DEB-3984 (FR-13) — absent from an older server, so false
                downloadsEnabled = cfg.downloads   // DEB-4070 (FR-2) — absent from an older server, so false: the control stays hidden
                downloadsOff = cfg.downloadsOff   // DEB-10206 (FR-2) — the operator switched this viewer off; absent from an older server, so false
                downloadsController?.let { it.resetAllowed(); it.refresh() }   // a new read of the switch; and the profile may have changed
                gridColumns = cfg.gridColumns
                portraitGridColumns = cfg.portrait?.gridColumns ?: 2
            }
        }
    }

    // R33 — live config push. One WebSocket per active user; on connect (and on every change) we
    // re-pull config (skin/lang) and signal the visible screen to silently refresh. Reconnect with
    // backoff; the (re)connect emit catches anything missed while disconnected. The collect + the
    // socket run on background scopes, so navigation is never blocked.
    val liveConfig = remember { MutableSharedFlow<Long>(replay = 0, extraBufferCapacity = 16) }
    val liveAcquisition = remember { MutableSharedFlow<AcquisitionRecord>(replay = 0, extraBufferCapacity = 32) }
    val liveServerMessages = remember { MutableSharedFlow<ServerMessageEnvelope>(replay = 0, extraBufferCapacity = 8) }
    // R155 — remote-control commands (Phase 111 / Home Assistant + the Jellyfin dashboard cast menu).
    // play_item/navigate need push()/resetTo(), which aren't declared yet at this point in the
    // composable — collected further down, after those are in scope. R354 (FR-R354-2/-3) — playstate_command and
    // player_command are read once into a RemoteCommand and collected below on the main thread (the music engine is
    // main-thread only) by RemoteControl, which hands each to the open film player or else the music player.
    val livePlayItem = remember { MutableSharedFlow<PlayItemEnvelope>(replay = 0, extraBufferCapacity = 8) }
    val liveRemote = remember { MutableSharedFlow<RemoteCommand>(replay = 0, extraBufferCapacity = 16) }
    // R369 — commands for a session this device plays (or relays), and the session directives (detail, load, relay).
    val liveSessionCommands = remember { MutableSharedFlow<dev.jellystructure.shared.tv.SessionCommandEnvelope>(replay = 0, extraBufferCapacity = 16) }
    val liveSessionDirectives = remember { MutableSharedFlow<Pair<String, String>>(replay = 0, extraBufferCapacity = 16) }
    LaunchedEffect(apiClient) {
        dev.jellystructure.ravilo.ui.sessions.SessionRemote.api = apiClient
        dev.jellystructure.ravilo.ui.sessions.PlayOnStore.api = apiClient   // R370
    }
    val liveNavigate = remember { MutableSharedFlow<NavigateEnvelope>(replay = 0, extraBufferCapacity = 8) }
    // DEB-1933 (FR-R234-7) — a `signed_out` event, carrying the profile whose socket heard it; collected below, where the
    // stack can be reset. Never dropped off screen: the sign-in is already gone, so the device must not wake into the player.
    // DEB-5781 — (the socket's profile, the notice key for the event that ended it): `signed_out` and `sign_in_removed` take one route, two lines.
    val liveSignedOut = remember { MutableSharedFlow<Pair<String, String>>(replay = 0, extraBufferCapacity = 4) }
    // The line's key Login and the profile picker show after it (null = none), until a profile is signed in or picked.
    var signedOutNotice by remember { mutableStateOf<String?>(null) }
    // R248 (FR-R248-2) — the server folded a stop into this user's Home feed; collected below against
    // the retained Home/channel stores (not the screens), so a push that lands while the player is still
    // on top refreshes the feed the viewer is about to return to.
    val liveHome = remember { MutableSharedFlow<Long>(replay = 0, extraBufferCapacity = 16) }
    // R345 (FR-R345-3) — the events socket opened: the server answers again. An unknown music answer is asked again then.
    // A count, not an event: an open that lands while the first question is still out is not lost.
    val serverOpens = remember { MutableStateFlow(0) }
    var activeUserId by remember { mutableStateOf(MultiTokenStore.getActive()?.userId) }
    var activeAvatarUrl by remember { mutableStateOf(MultiTokenStore.getActive()?.avatarUrl) }
    var activeDisplayName by remember { mutableStateOf(MultiTokenStore.getActive()?.displayName) }

    // R293 (FR-R293-1/2) — an app that is off screen holds no connection open: the events socket, R141's
    // poll and Home's Live TV poll are all keyed on this, so leaving the foreground cancels their effects
    // (loop, backoff delay and all) and coming back restarts them. The probe and the log are FR-R293-6's
    // "next time, we know why"; the catch-up rule is FR-R293-3's "coming back catches up once".
    val appOnScreen = rememberAppOnScreen()
    val onScreenNow by rememberUpdatedState(appOnScreen)
    // The socket loop reads this flow rather than being cancelled: leaving the screen must send a proper
    // close frame (`1000 background`), and only a live session can send one.
    val onScreenFlow = remember { MutableStateFlow(true) }
    LaunchedEffect(appOnScreen) { onScreenFlow.value = appOnScreen }
    // R354 (FR-R354-5, amends R293 FR-R293-1) — the events socket is also wanted off screen while the music player
    // plays, and for 10 minutes after it pauses, so the Jellyfin dashboard can pause and resume it. Nothing else holds it.
    val socketWanted = remember { MutableStateFlow(true) }
    LaunchedEffect(Unit) {
        val hold = MediaSocketHold()
        // DEB-8851 (FR-R356-18) — a play this app started on another place, which the media card mirrors, holds it the same way.
        val mirrorHold = MediaSocketHold()
        val ticks = kotlinx.coroutines.flow.flow { while (true) { emit(Unit); delay(30_000L) } }
        kotlinx.coroutines.flow.combine(onScreenFlow, dev.jellystructure.ravilo.ui.music.MusicEngine.state, dev.jellystructure.ravilo.ui.sessions.PlayMirror.card, ticks) { on, st, mirrored, _ ->
            val now = Clock.System.now().toEpochMilliseconds()
            hold.update(active = st.active, playing = st.playing, nowMs = now)
            mirrorHold.update(active = mirrored != null, playing = mirrored?.card?.let { it.playing || it.buffering } == true, nowMs = now)
            on || hold.holds(now) || mirrorHold.holds(now)
        }.collect { socketWanted.value = it }
    }
    LaunchedEffect(Unit) { liveRemote.collect { cmd -> RemoteControl.dispatch(cmd) } }
    val deviceStateProbe = rememberDeviceStateProbe()
    val eventsCatchUp = remember { EventsCatchUp() }
    val eventsSocketLog = remember { EventsSocketLog() }

    LaunchedEffect(Unit) { liveConfig.collect { refreshConfig() } }
    LaunchedEffect(activeUserId) {
        if (activeUserId == null) return@LaunchedEffect
        // DEB-1933 — the profile this socket belongs to, fixed when it opens (the effect restarts on a switch).
        val socketUserId = activeUserId
        val backoff = ReconnectBackoff()
        while (true) {
            // FR-R293-1 — off screen there is no socket, no reconnect and no timer: the loop parks here
            // (suspended on the flow, not on a delay) until the app is back.
            socketWanted.first { it }
            // Bug fix (kept from before R293): a device whose token no longer matches any ravilo_device
            // row still completes the WS *upgrade* — the server rejects the token afterward, inside the
            // handler — so onOpen() fires for a doomed attempt. Only a socket held open a meaningful
            // time counts as healthy; ReconnectBackoff decides what "meaningful" is (5 minutes now, not
            // 2 seconds: FR-R293-4's rule, so a socket that dies every minute backs off to 60 s).
            var openedAt: kotlin.time.Instant? = null
            var how = "eof"
            try {
                how = apiClient.connectEvents(
                    previousSockets = eventsSocketLog.headerValue(),
                    closeWhen = { socketWanted.first { !it }; "background" },
                    remote = REMOTE_DECLARATION_APP,   // R354 (FR-R354-1)
                    // R368 (dev review item 2) — the phone, the computer and the web app opt into session events; the TV
                    // does not (FR-R368-10), and an installed app without this never receives one.
                    // R369 — every app obeys `session_command` (`session_control`); the TV declares only that (a place).
                    // R369 (FR-R369-9) — and a book-time seek where this app has a music engine to obey it in.
                    features = dev.jellystructure.shared.tv.eventsFeaturesQuery(dev.jellystructure.ravilo.ui.support.SupportModel.withSupportFeature(   // DEB-1501 (FR-7)
                        dev.jellystructure.ravilo.ui.sessions.eventsFeaturesFor(isTvPlatform, obeysSessionCommands = true,
                            groupControl = dev.jellystructure.ravilo.ui.seams.platformGroupController() != null,
                            bookSeek = dev.jellystructure.ravilo.ui.music.MusicEngine.supported, subtitleSize = true, nextUp = isTvPlatform),
                        mayFile = !isTvPlatform)),
                    onSupportChanged = { dev.jellystructure.ravilo.ui.support.SupportLane.changes.emit(it) },
                    onSessionList = { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.onList(it) },
                    onSessionState = { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.onState(it) },
                    onSessionCommand = { text ->
                        runCatching { dev.jellystructure.shared.tv.RaviloWireJson.decodeFromString(dev.jellystructure.shared.tv.SessionCommandEnvelope.serializer(), text) }
                            .getOrNull()?.let { liveSessionCommands.emit(it) }
                    },
                    onSessionDirective = { type, text -> liveSessionDirectives.emit(type to text) },
                    outgoing = dev.jellystructure.ravilo.ui.sessions.SessionRemote.outgoing,
                    // R370 (review item 6) — what this app plays: the web app has no music engine. R380 (FR-R380-1, dev
                    // review item 6) — the TV plays music and books too now (its Now playing), so it is offered as a place.
                    plays = dev.jellystructure.shared.tv.playsQuery(video = true,
                        music = dev.jellystructure.ravilo.ui.music.MusicEngine.supported,
                        book = dev.jellystructure.ravilo.ui.music.MusicEngine.supported),
                    castName = if (isTvPlatform) dev.jellystructure.ravilo.ui.seams.TvDeviceName.value else null,   // R380
                    onOpen = {
                        openedAt = Clock.System.now()
                        serverOpens.value = serverOpens.value + 1
                        // FR-R293-3 (dev review item 2) — an open is a config-rev check, not a refresh:
                        // the config re-pulls only when the rev moved, and Home only when the app was
                        // away longer than the server's push stream can be assumed to have covered.
                        // R369 (dev review item 13) — back on a socket: the open remote re-attaches and re-reads.
                        dev.jellystructure.ravilo.ui.sessions.SessionRemote.onSocketOpen()
                        dev.jellystructure.ravilo.ui.support.SupportLane.changes.emit(dev.jellystructure.ravilo.ui.support.SupportLane.ALL)   // DEB-1501 (FR-7) — a reconnect reads all three again
                        if (!isTvPlatform) dev.jellystructure.ravilo.ui.sessions.PlayOnStore.changed()   // R370 — the places, again
                        val rev = runCatching { apiClient.getConfigRev() }.getOrNull()
                        val d = eventsCatchUp.onOpen(rev, Clock.System.now().toEpochMilliseconds())
                        if (d.refreshConfig) liveConfig.emit(rev ?: 0L)
                        if (d.refreshHome) liveHome.emit(0L)
                    },
                    onEvent = { liveConfig.emit(it.rev) },
                    onAcquisition = { liveAcquisition.emit(it) },
                    // R354 (FR-R354-9a) — a message is for whoever looks at the screen: off screen it is dropped.
                    onServerMessage = { if (acceptsServerMessage(onScreenNow)) liveServerMessages.emit(it) else println("R354: dropped server_message while off screen") },
                    // FR-R293-5 — a command that lands in the gap between ON_STOP and the socket's close is
                    // dropped and logged, never applied: nothing may act while nobody is looking.
                    onPlayItem = { if (acceptsRemoteCommand(onScreenNow, true)) livePlayItem.emit(it) else println("R293: dropped play_item while off screen") },
                    // R354 (FR-R354-3/-5) — a playback command is accepted while the socket is open for the media too.
                    onPlaystateCommand = { env ->
                        val cmd = remoteCommandOf(env)
                        if (cmd != null && acceptsPlayerCommand(onScreenNow, socketWanted.value)) liveRemote.emit(cmd) else if (cmd != null) println("R293: dropped playstate_command while off screen")
                    },
                    onNavigate = { if (acceptsRemoteCommand(onScreenNow, true)) liveNavigate.emit(it) else println("R293: dropped navigate while off screen") },
                    onPlayerCommand = { env ->
                        val cmd = remoteCommandOf(env)
                        if (cmd != null && acceptsPlayerCommand(onScreenNow, socketWanted.value)) liveRemote.emit(cmd) else if (cmd != null) println("R293: dropped player_command while off screen")
                    },
                    onHomeChanged = { liveHome.emit(it) },
                    onSignedOut = { liveSignedOut.emit(socketUserId.orEmpty() to dev.jellystructure.ravilo.ui.screens.SIGNED_OUT_NOTICE_KEY) },
                    onSignInRemoved = { liveSignedOut.emit(socketUserId.orEmpty() to dev.jellystructure.ravilo.ui.screens.SIGN_IN_REMOVED_NOTICE_KEY) },
                    // Home-feed playstate cache/concurrency fix — a live Jellyfin fetch made to satisfy
                    // this or another device's own /api/tv/home request lands here; reuse the existing
                    // R147 patch-in-place path (WatchedBus) instead of forcing a re-fetch.
                    onPlaystateChanged = { patch -> WatchedBus.publish(patch) },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                // The effect was cancelled by a profile switch (leaving the screen is a close, not a
                // cancellation). Recorded, then rethrown — structured concurrency owns the rest.
                how = "us:user-switch"
                throw e
            } catch (e: Throwable) {
                how = "err:" + (e::class.simpleName ?: "Throwable")
            } finally {
                val now = Clock.System.now()
                val heldOpenMs = openedAt?.let { (now - it).inWholeMilliseconds } ?: 0L
                eventsSocketLog.record(heldOpenMs, how, deviceStateProbe())
                eventsCatchUp.onClosed(now.toEpochMilliseconds())
            }
            val heldOpenMs = openedAt?.let { (Clock.System.now() - it).inWholeMilliseconds } ?: 0L
            val wait = backoff.next(heldOpenMs)
            // A close we asked for is not a failure: no delay, the loop parks on the flow above instead.
            if (socketWanted.value) delay(wait)
        }
    }
    // R141: degrade-to-poll fallback — safety net for when the WS is down or a single event is missed.
    // Polls /api/tv/config/rev every 15 s; if the rev has advanced since last seen, emits on liveConfig
    // so the visible screen does its existing silent refresh (same path as WS events — no duplication risk).
    // R293 (FR-R293-2) — only while the app is on screen; the seen rev is shared with the socket's own check.
    LaunchedEffect("r141-poll:$activeUserId", appOnScreen) {
        if (activeUserId == null || !appOnScreen) return@LaunchedEffect
        while (true) {
            delay(15_000L)
            val rev = runCatching { apiClient.getConfigRev() }.getOrNull() ?: continue
            if (eventsCatchUp.onPollRev(rev)) liveConfig.emit(rev)
        }
    }

    // R338 (FR-R338-4, D6) — the device's own light/dark reaches the theme only where the layout has one: a phone
    // layout (a phone, the iPhone web app, a desktop window under 600 dp) and the desktop. The TV layout — a TV, the web
    // app in a desktop browser — is dark-only and shows the dark pick. Written here, before RaviloTheme reads it, so a
    // cold start on a light phone never draws one dark frame first.
    val appearanceWindow = LocalWindowInfo.current
    val appearanceDensity = LocalDensity.current
    val hasAppearance = dev.jellystructure.ravilo.ui.isDesktopPlatform ||
        isHandset(isTvPlatform, appearanceWindow.containerSize.width, appearanceWindow.containerSize.height, appearanceDensity.density)
    val systemDark = dev.jellystructure.ravilo.ui.seams.systemDarkAppearance()
    themeState.deviceDark = if (hasAppearance) (systemDark ?: true) else null
    dev.jellystructure.ravilo.ui.seams.SystemBarsAppearance(light = themeState.theme.isLight, background = themeState.colors.background)

    RaviloTheme(state = themeState) {
    WithLocale(lang) {
        // R292 (FR-R292-6, dev review item 4) — the ONE piece of saved state: the player's resume record as a
        // string. A low-memory destroy, a configuration recreation or a recents restore brings the viewer
        // back into the player at their position, never to Home. Nothing else on the stack is saved.
        val resumeJson = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        val playerResume = remember { dev.jellystructure.ravilo.ui.screens.PlayerResumeStore(resumeJson.value) { resumeJson.value = it } }
        // DEB-1738 (FR-1) — the URL this load opened with, read before the first composition writes any route.
        // DEB-2233 (FR-6, FR-7) — a code the link carried wins over the hash: it is what the viewer opened the app for.
        val loadRoute = remember { TvLinkInbox.take()?.let(::tvLinkRoute) ?: initialRoute() }
        // Determine starting screen based on cached sessions
        val initialStack: List<Dest> = remember {
            val sessions = MultiTokenStore.getAll()
            // DEB-6523 (FR-5) — a profile on the device at launch: no sign-in screen after this is a fresh arrival, so nothing starts by itself.
            if (sessions.isNotEmpty()) dev.jellystructure.ravilo.ui.screens.SsoAutoStart.process.disarm()
            val base = when {
                sessions.isEmpty() -> Dest.Login
                sessions.size == 1 -> {
                    MultiTokenStore.setActive(sessions.first().userId)
                    // R321 (FR-R321-1) — the mode is remembered across launches; a lost grant falls back below.
                    if (!isTvPlatform && dev.jellystructure.ravilo.ui.music.MusicEngine.supported && dev.jellystructure.ravilo.ui.music.ListeningMode.read() == dev.jellystructure.ravilo.ui.music.ListeningMode.MUSIC)
                        Dest.MusicListen(sessions.first().displayName)
                    else Dest.Home(sessions.first().displayName)
                }
                else -> Dest.ProfilePicker
            }
            val record = playerResume.record
            val active = MultiTokenStore.getActive()
            // DEB-1738 (FR-3) — a page the URL names sits on top of Home; the R292 record is not consulted then.
            val restored = if (base is Dest.Home) loadRoute?.let { routeToDest(it, base.displayName) } else null
            if (restored != null) {
                if (restored is Dest.Home) listOf(base) else listOf(base, restored)
            } else if (base is Dest.Home && record != null && active != null &&
                dev.jellystructure.ravilo.ui.screens.resumeRestorable(record, kotlin.time.Clock.System.now().toEpochMilliseconds())
            ) {
                listOf(base, Dest.Player(
                    itemId = record.itemId, title = record.title, kicker = record.kicker,
                    nextEpId = record.nextEpId, nextEpLabel = record.nextEpLabel, nextEpTitle = record.nextEpTitle,
                    displayName = record.displayName.ifBlank { active.displayName },
                    seriesId = record.seriesId, originalLanguage = record.originalLanguage, posterUrl = record.posterUrl,
                    logoUrl = record.logoUrl, logoInk = record.logoInk, seriesName = record.seriesName,
                    // R343 (dev review items 7 and 14) — the session restarts as it was: Start over still clears
                    // at 5 %, a shuffled entry still leaves no resume point. The plan itself is not saved.
                    startOver = record.startOver, shuffled = record.shuffle,
                    nothingFollows = record.nothingFollows,   // DEB-2939
                    isFilm = record.isFilm,   // DEB-5841
                ))
            } else {
                playerResume.clear()   // a record with nowhere to go (signed out, too old) is dropped, not kept
                listOf(base)
            }
        }
        var stack by remember { mutableStateOf(initialStack) }
        // DEB-1738 (FR-4) — signed out, or on the profile picker: the page the URL named waits here for the first Home.
        var heldRoute by remember { mutableStateOf(loadRoute.takeIf { initialStack.first().let { it is Dest.Login || it is Dest.ProfilePicker } }) }
        val navScope = androidx.compose.runtime.rememberCoroutineScope()
        // R92: direction that drives the AnimatedContent transitionSpec.
        var navDir by remember { mutableStateOf(NavDir.Forward) }
        var fpsOverlay by remember { mutableStateOf(false) }  // R94: toggle with F5
        // Top-level: track whether the Request (Seerr) segment is available; set from HomeStore, propagated to all screens.
        var discoverAvailable by remember { mutableStateOf(false) }
        // R160: same pattern for the Coming Soon segment (server-gated on [sonarr]/[radarr] presence).
        var upcomingAvailable by remember { mutableStateOf(false) }
        // R310 (FR-R310-3) — which library walls hold anything for this viewer; null = no answer (show all).
        var taxonomyWalls by remember { mutableStateOf<Set<DiscoverSegment>?>(null) }
        // R366 (owner decision) — the calendar's last answer, kept across launches: `true` makes Discover open on
        // the chip after Coming Soon. Written by the Discover frame below whenever its upcoming store answers.
        var upcomingEmpty by remember { mutableStateOf(DiscoverPrefs.upcomingEmpty()) }
        // R170 — the avatar opens this dropdown (My List/Settings/Switch profile/Unpair) instead of
        // pushing straight to the profile picker.
        var profileMenuOpen by remember { mutableStateOf(false) }
        // R267 (FR-R267-9) — bumped when the bottom bar's item for the page already on screen is tapped
        // again. One counter for all five pages: each reads it through OnReselect, which ignores the
        // value a page was composed with, so a page reached by Back never mistakes an old re-tap for a
        // new one. Never changes on a TV (no bottom bar there).
        var reselectTick by remember { mutableIntStateOf(0) }
        // DEB-2686 (FR-1, FR-3) — two Profile taps inside the platform's double-tap timeout, measured between the
        // two click events on a monotonic clock. The first tap is never held back (FR-2): it runs today's branch.
        val profileDoubleTapMs = androidx.compose.ui.platform.LocalViewConfiguration.current.doubleTapTimeoutMillis
        val profileTapGate = remember(profileDoubleTapMs) { dev.jellystructure.ravilo.ui.components.DoubleTapGate(profileDoubleTapMs) }
        val profileTapClock = remember { kotlin.time.TimeSource.Monotonic.markNow() }

        // R58: first-ever launch — initialDest called setActive() after activeUserId was already
        // initialized to null; sync the value so the WS LaunchedEffect fires and self-heals.
        LaunchedEffect(Unit) {
            if (activeUserId == null) activeUserId = MultiTokenStore.getActive()?.userId
        }

        // R40: retain screen stores across navigation so Back renders the cached screen instantly
        // (no Loading flash); each store refreshes silently on re-entry. Keyed by destination identity.
        val storeRegistry = remember { mutableMapOf<String, Any>() }
        @Suppress("UNCHECKED_CAST")
        fun <T : Any> keptStore(key: String, create: () -> T): T =
            storeRegistry.getOrPut(key) { create() } as T
        // R248 (FR-R248-2/4) — a `home_changed` push refreshes every retained Home and channel store,
        // visible or not; the screens themselves never re-derive anything (FR-R248-5).
        LaunchedEffect(Unit) {
            liveHome.collect {
                storeRegistry.values.forEach { s ->
                    when (s) {
                        is HomeStore -> s.onHomeChanged()
                        is ChannelStore -> s.onHomeChanged()
                    }
                }
                // R351 (FR-R351-7) / R343 (FR-R343-12) — a title's page in the stack (on screen, or under the remote or
                // the player) reads its playstate again; retained pages no longer in the stack are left alone.
                stack.forEach { d ->
                    when (d) {
                        is Dest.SeriesDetail -> (storeRegistry["series:${d.displayName}:${d.itemId}"] as? SeriesDetailStore)?.onHomeChanged()
                        is Dest.MovieDetail -> (storeRegistry["movie:${d.displayName}:${d.itemId}"] as? MovieDetailStore)?.onHomeChanged()
                        else -> {}
                    }
                }
            }
        }
        // DEB-6552 (DEB-4390, FR-7) — a film-side page in the stack whose own load failed is tried again by its store;
        // a retained store no longer in the stack stops. Keys are the ones the destinations register below.
        LaunchedEffect(stack) {
            val live = HashSet<String>()
            stack.forEach { d ->
                when (d) {
                    is Dest.ChannelView -> live += "channel:${d.displayName}:${d.channel.id}"
                    is Dest.SeededBrowse -> live += "seededBrowse:${d.displayName}:${d.title}:${d.continueWatching}:${d.channelId}:${d.recommendations}"
                    is Dest.Browse -> { live += "library:${d.displayName}:${d.kind}"; live += "seededTab:${d.displayName}:${d.kind}" }
                    is Dest.MovieDetail -> live += "movie:${d.displayName}:${d.itemId}"
                    is Dest.SeriesDetail -> live += "series:${d.displayName}:${d.itemId}"
                    else -> {}
                }
            }
            storeRegistry.forEach { (key, s) ->
                val inStack = key in live
                when (s) {
                    is ChannelStore -> s.setInStack(inStack)
                    is SeededBrowseStore -> s.setInStack(inStack)
                    is MovieDetailStore -> s.setInStack(inStack)
                    is SeriesDetailStore -> s.setInStack(inStack)
                }
            }
        }
        // DEB-6552 (FR-7) — a socket open is a nudge for a failed page, and for the tiles waiting on FR-1's schedule.
        LaunchedEffect(Unit) {
            serverOpens.drop(1).collect { dev.jellystructure.ravilo.ui.seams.ArtworkRetrySignal.nudge() }
        }
        // DEB-4091 FR-4 — one socket-open collector recovers every retained music entry loader, including hidden Browse chips.
        LaunchedEffect(Unit) {
            serverOpens.drop(1).collectLatest {
                dev.jellystructure.ravilo.ui.music.recoverMusicEntryStoresWithRetry(storeRegistry)
            }
        }
        // R352 (FR-R352-8) — a `playstate_changed` patch reaches a series page in the stack too, not only the tiles.
        LaunchedEffect(Unit) {
            WatchedBus.patches.collect { patch ->
                stack.forEach { d -> if (d is Dest.SeriesDetail) (storeRegistry["series:${d.displayName}:${d.itemId}"] as? SeriesDetailStore)?.onPlaystatePatch(patch) }
            }
        }
        // R293 (FR-R293-2, dev review item 1) — the Live TV "On now" poll is a job on a retained store, not
        // an effect, so it is told explicitly; every retained Home store hears the same answer.
        LaunchedEffect(appOnScreen) {
            storeRegistry.values.forEach { s -> if (s is HomeStore) s.setOnScreen(appOnScreen) }
        }

        // Load config when already on Home (single-session fast path)
        if (initialStack.first() is Dest.Home) {
            androidx.compose.runtime.LaunchedEffect(Unit) { refreshConfig() }
        }

        // R80: stable holder for the "this mutation originated from the browser" flag.
        // Prevents push/pop from issuing a redundant history.push/replace when we're already
        // reacting to a browser-initiated navigation (hashchange).
        val fromHistory = remember { object { var flag = false } }

        // R100: captured at composition so the detail-open click handlers can pre-warm a backdrop.
        val imageCtx = LocalPlatformContext.current

        // R337 — the desktop toolbar's Forward: the pages Back left, until the viewer goes somewhere new.
        var forwardStack by remember { mutableStateOf<List<Dest>>(emptyList()) }
        // R337 — on a computer Settings is a window of its own beside the app's (the mockup's T·e, ⌘, on the Mac), so
        // every way to Settings opens that window and the app's own page stays where it is.
        var deskSettingsOpen by remember { mutableStateOf(false) }
        // R386 (FR-R386-6) — a computer's window narrower than 600 dp shows the phone's screens (R337 FR-R337-1), and there
        // Settings is the phone's page, with About as a section of it: the window is the desktop family's. Read only when a
        // push asks, so a plain holder (set where [handset] is known, below) is enough.
        val phoneLayout = remember { BooleanArray(1) }
        // R365 (FR-R365-5) — the page the profile menu pushed Settings / My List / Your profile / the picker from: when it
        // is on top again (Back), its AppBar puts focus on the avatar (LocalAvatarReturn), once.
        val avatarReturn = remember { dev.jellystructure.ravilo.ui.focus.BarReturn<Dest>() }
        // DEB-9887 (FR-3) — and the page the bar's Search was pressed on: Back to it lands on the bar's Search.
        val searchReturn = remember { dev.jellystructure.ravilo.ui.focus.BarReturn<Dest>() }
        fun push(dest: Dest) {
            if (dest is Dest.Settings && isDesktopPlatform && !phoneLayout[0]) { deskSettingsOpen = true; return }
            // DEB-9887 (FR-4) — going somewhere else from the page a return waits on drops it; a push from a page above
            // it leaves it waiting underneath (the menu's and the bar's pushes set theirs after this).
            stack.lastOrNull().let { avatarReturn.pushedFrom(it); searchReturn.pushedFrom(it) }
            navDir = NavDir.Forward
            forwardStack = emptyList()
            // DEB-11971 — an artist page opened anew starts at the top; only Back to it (from a small page or a player) keeps its place.
            if (dest is Dest.ArtistDetail) storeRegistry.keys.removeAll { it.startsWith("martistlist:${dest.id}:") }
            stack = stack + dest
            if (!fromHistory.flag) pushRoute(dest.toRoute())
        }
        fun pop() {
            if (stack.size > 1) {
                navDir = NavDir.Back
                // A player is not a page to go forward to: leaving it is the end of that play.
                val left = stack.last()
                forwardStack = if (left is Dest.Player || left is Dest.LiveTv || left is Dest.Remote) emptyList() else forwardStack + left
                stack = stack.dropLast(1)
                // On browser, hashchange already moved the URL — don't push another entry.
                // On Android, replaceRoute is a no-op, so calling it is harmless.
                if (!fromHistory.flag) replaceRoute(stack.last().toRoute())
            }
        }
        // Replace the whole stack (tab resets, sign-out) and sync the browser URL.
        fun goForward() {
            val next = forwardStack.lastOrNull() ?: return
            navDir = NavDir.Forward
            forwardStack = forwardStack.dropLast(1)
            stack = stack + next
            if (!fromHistory.flag) pushRoute(next.toRoute())
        }
        fun resetTo(dest: Dest) {
            avatarReturn.spend(); searchReturn.spend()   // R365, DEB-9887 (FR-4)
            navDir = NavDir.Reset
            forwardStack = emptyList()
            stack = listOf(dest)
            if (!fromHistory.flag) replaceRoute(dest.toRoute())
        }
        // DEB-9887 (FR-3) — the bar's Search: Search opens over the page it was pressed on, and Back to that page lands on it.
        fun openSearchFromBar(name: String) {
            val under = stack.last()
            push(Dest.Search(name))
            searchReturn.waitOn(under)
        }
        // Replace the top of the stack in-place (episode navigation) and sync the browser URL.
        fun replaceTop(dest: Dest) {
            navDir = NavDir.Forward
            stack = if (stack.isEmpty()) listOf(dest) else stack.dropLast(1) + dest
            if (!fromHistory.flag) replaceRoute(dest.toRoute())
        }
        // DEB-4072 (DEB-3995 FR-11) — an unreachable launch with downloads opens the Downloads page with the offline line, not Home's
        // unreachable state. Decided once, on the launch's first config read, and only while the viewer is still on the launch Home: a viewer who
        // moved on stays, and a server that comes back later moves nobody.
        LaunchedEffect(firstConfigRead) {
            if (!firstConfigRead) return@LaunchedEffect
            val dc = downloadsController
            dc?.refresh()   // offline no config answer re-reads the library, so the page opens on what the phone holds
            val home = stack.singleOrNull() as? Dest.Home
            if (dev.jellystructure.ravilo.ui.downloads.launchTarget(
                    downloadsSurface = dc != null, serverUnreachable = serverOffline,
                    hasDownloads = dc?.hasPlayableDownloads() == true, onHome = home != null,
                ) == dev.jellystructure.ravilo.ui.downloads.LaunchTarget.DOWNLOADS_OFFLINE && home != null
            ) resetTo(Dest.Downloads(home.displayName))
        }
        // DEB-4072 (FR-12, FR-13, FR-15) — offline, ask the server every few seconds whether it is back. Reachable, send the outbox and refresh
        // every download (once per spell, and once at launch). A 401 sends this profile to sign-in with its downloads kept, as at sign-out;
        // a server that goes away again part-way goes back to asking.
        LaunchedEffect(downloadsController, activeUserId, serverOffline, firstConfigRead) {
            val dc = downloadsController ?: return@LaunchedEffect
            if (activeUserId == null || !firstConfigRead) return@LaunchedEffect
            if (serverOffline) {
                while (true) {
                    delay(8_000L)
                    val t = runCatching { apiClient.getConfig() }.exceptionOrNull()
                    if (!dev.jellystructure.ravilo.ui.downloads.isServerUnreachable(t)) { serverOffline = false; refreshConfig(); return@LaunchedEffect }
                }
            }
            when (dc.onReachable()) {
                dev.jellystructure.ravilo.ui.downloads.Reconnect.OK -> {}
                dev.jellystructure.ravilo.ui.downloads.Reconnect.UNREACHABLE -> serverOffline = true
                dev.jellystructure.ravilo.ui.downloads.Reconnect.REJECTED -> {
                    signedOutNotice = null
                    configScope.launch {
                        signOutActiveSession(apiClient)
                        resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker)
                    }
                }
            }
        }
        // DEB-1501 (FR-1, FR-2, FR-7) — the support lane. The unread count is read when the flag turns on, on every
        // `support_changed` and after a reconnect, and never counted here. When the flag goes, an open Support screen
        // returns to Profile: every route now answers 404.
        val supportGateway = remember(apiClient) { dev.jellystructure.ravilo.ui.support.TvSupportGateway(apiClient) }
        val supportLaneOpen by dev.jellystructure.ravilo.ui.support.SupportLane.enabled.collectAsState()
        LaunchedEffect(supportLaneOpen, activeUserId) {
            if (!supportLaneOpen || activeUserId == null) { dev.jellystructure.ravilo.ui.support.SupportLane.clear(); return@LaunchedEffect }
            dev.jellystructure.ravilo.ui.support.SupportLane.follow { dev.jellystructure.ravilo.ui.support.SupportLane.readUnread(supportGateway) }
        }
        // DEB-1738 — the lane reads `false` until the first config answer, so a restored Support page is not an
        // "off" lane: the page waits for the answer. A flag that goes off after it is answered returns as before.
        LaunchedEffect(supportLaneOpen, configAnswered) {
            if (configAnswered && !supportLaneOpen) while (stack.size > 1 && stack.last().let { it is Dest.SupportList || it is Dest.SupportThread }) pop()
        }

        // R100: single funnel for opening a movie/series detail — pre-warm the hero backdrop into
        // Coil so it's a cache hit (no late fade) when the detail composes, then push the right Dest.
        fun openDetail(card: MediaCard, displayName: String) {
            prefetchImage(imageCtx, apiClient.baseUrl, card.backdropUrl)
            // DEB-6771 (DEB-5839, FR-1) — a tile is a fresh arrival: the kept page opens on Play, never on a return target left unread.
            if (card.kind == MediaKind.SERIES) (storeRegistry["series:$displayName:${card.id}"] as? SeriesDetailStore)?.returnTarget?.clear()
            else (storeRegistry["movie:$displayName:${card.id}"] as? MovieDetailStore)?.returnTarget?.clear()
            if (card.kind == MediaKind.SERIES) push(Dest.SeriesDetail(card.id, displayName, card = card))
            else push(Dest.MovieDetail(card.id, displayName, card = card))
        }

        // R190 §A — OK on a cast/crew face opens the browse page seeded to that person's filmography
        // (FR-RV-PPL1-1/2). [person.id] is already the tmdbId stringified (see Person's doc comment /
        // DetailService.castFrom) so it round-trips straight into the cast_crew condition unchanged.
        fun openPersonBrowse(person: dev.jellystructure.shared.tv.Person, sourceTitle: String, displayName: String) {
            val personTmdbId = person.id.toIntOrNull()
            push(Dest.SeededBrowse(
                seedQuery = dev.jellystructure.shared.tv.ConditionGroup(children = listOf(
                    dev.jellystructure.shared.tv.Condition(facet = "cast_crew", op = "is_any_of", values = listOf(person.id)),
                )),
                seedMediaKind = null,
                title = person.name,
                breadcrumb = sourceTitle,
                continueWatching = false,
                displayName = displayName,
                personRoleLine = person.role,
                personTmdbId = personTmdbId,
                personImageUrl = person.imageUrl,
            ))
        }

        // R221 §B — OK on a genre chip opens the browse page seeded to that genre, the same contract
        // as openPersonBrowse above. A single chip seeds [genreNames] with one value; the `+N` chip
        // seeds the title's full genre set ("everything like this one" — FR-RV-GEN1-4).
        // Open question (spec §"Open questions" #3): whether this should inherit the detail page's own
        // channel scope rather than the whole library is left undecided — always global for now.
        fun openGenreBrowse(genreNames: List<String>, sourceTitle: String, displayName: String) {
            push(Dest.SeededBrowse(
                seedQuery = dev.jellystructure.shared.tv.ConditionGroup(children = listOf(
                    dev.jellystructure.shared.tv.Condition(facet = "genre", op = "is_any_of", values = genreNames),
                )),
                seedMediaKind = null,
                title = genreNames.joinToString(", "),
                breadcrumb = sourceTitle,
                continueWatching = false,
                displayName = displayName,
            ))
        }

        // R243 (FR-R243-5/6) — OK on a wall tile opens the browse page seeded to that value through the
        // SAME path an R221 genre chip uses (a workbench condition on the seeded endpoint), so a genre
        // tile opens exactly the page a genre chip opens. A network seed carries kind SERIES because
        // Phase 216 counts networks for series only (FR-216-4); studios and genres count every kind.
        fun openTaxonomyBrowse(segment: DiscoverSegment, item: dev.jellystructure.shared.tv.FacetItem, crumb: String, displayName: String) {
            push(Dest.SeededBrowse(
                seedQuery = dev.jellystructure.shared.tv.ConditionGroup(children = listOf(
                    dev.jellystructure.shared.tv.Condition(facet = segment.seedFacet(), op = "is_any_of", values = listOf(item.name)),
                )),
                seedMediaKind = if (segment == DiscoverSegment.NETWORKS) "SERIES" else null,
                title = item.name,
                breadcrumb = crumb,
                continueWatching = false,
                displayName = displayName,
            ))
        }

        // Shared by the remote-play collector and the R170 ProfileMenu (both need "whatever name the
        // currently visible screen is carrying," without an exhaustive `when` at every call site).
        fun destDisplayName(d: Dest?): String = when (d) {
            is Dest.Home -> d.displayName; is Dest.ChannelView -> d.displayName
            is Dest.Browse -> d.displayName; is Dest.SeededBrowse -> d.displayName; is Dest.Search -> d.displayName
            is Dest.Discover -> d.displayName; is Dest.DiscoverItem -> d.displayName
            is Dest.SeerrSearch -> d.displayName
            is Dest.UpcomingDetail -> d.displayName
            is Dest.MovieDetail -> d.displayName; is Dest.SeriesDetail -> d.displayName
            is Dest.PostFilm -> d.displayName   // DEB-5841
            is Dest.Player -> d.displayName; is Dest.Settings -> d.displayName; is Dest.Remote -> d.displayName
            is Dest.TvNowPlaying -> d.displayName   // R380
            is Dest.YourProfile -> d.displayName; is Dest.ChangePassword -> d.displayName; is Dest.SignInTv -> d.displayName; is Dest.SamsungTv -> d.displayName
            is Dest.Profile -> d.displayName; is Dest.AppLanguage -> d.displayName   // R304
            is Dest.MusicListen -> d.displayName; is Dest.MusicBrowse -> d.displayName; is Dest.MusicPlaying -> d.displayName   // R321
            is Dest.MusicQueue -> d.displayName; is Dest.AlbumDetail -> d.displayName; is Dest.ArtistDetail -> d.displayName
            is Dest.MusicVideoPage -> d.displayName   // DEB-11677
            is Dest.PlaylistDetail -> d.displayName
            is Dest.AudiobookDetail -> d.displayName; is Dest.AudiobookAuthor -> d.displayName   // R323
            is Dest.SupportList -> d.displayName; is Dest.SupportThread -> d.displayName   // DEB-1501
            is Dest.Downloads -> d.displayName   // DEB-4071
            is Dest.Apps -> d.displayName   // DEB-4912
            else -> null
        } ?: MultiTokenStore.getActive()?.displayName.orEmpty()

        // DEB-3984 (FR-12) — Surprise me. [shown] is the run so far (empty from the bar's pill); the server answers one title
        // outside it. [replace] is Another one: it swaps the page it was pressed on, so one Back still returns to where the
        // pill was pressed. A 204 says so and stays put; so does any failure, quietly. One ask at a time.
        val stillWatchingTracker = remember { dev.jellystructure.ravilo.ui.screens.StillWatchingTracker(tvClass = isTvPlatform) }
        val surpriseNone = str("surprise.none")
        var surpriseAsking by remember { mutableStateOf(false) }
        // DEB-4280 — the page Another one just opened opens with focus on Another one (the detail screen spends the mark).
        var anotherEntryFor by remember { mutableStateOf<Dest?>(null) }
        val surpriseScope = androidx.compose.runtime.rememberCoroutineScope()
        fun askSurprise(shown: List<String>, replace: Boolean) {
            if (surpriseAsking) return
            surpriseAsking = true
            val from = stack.lastOrNull()
            surpriseScope.launch {
                val answer = runCatching { apiClient.surprise(shown) }
                surpriseAsking = false
                val a = answer.getOrNull() ?: run {
                    // DEB-4273 — Home remembered the button for the Back-return when it was pressed; nothing opened, so forget it.
                    if (!replace) storeRegistry.values.filterIsInstance<HomeStore>().forEach { it.clearReturn() }
                    if (answer.isSuccess) dev.jellystructure.ravilo.ui.music.MusicToasts.show(surpriseNone)
                    return@launch
                }
                if (replace && stack.lastOrNull() !== from) return@launch   // the viewer already left the page
                val next = surpriseDest(a, shown, destDisplayName(stack.lastOrNull()))
                if (replace) { anotherEntryFor = next; replaceTop(next) } else push(next)
            }
        }

        // R155 — remote-control play (Phase 111 / Home Assistant, or the Jellyfin dashboard cast menu
        // via the Phase 110 bridge). Profile guard: only act while a profile is active — a command
        // addressed to a (user, device) that arrives while the picker is up or mid-switch is dropped,
        // never queued (FR-R155-1.2/.3).
        LaunchedEffect(Unit) {
            livePlayItem.collect { env ->
                if (activeUserId == null || stack.lastOrNull() is Dest.ProfilePicker || stack.lastOrNull() is Dest.Login) {
                    return@collect
                }
                // R293 (FR-R293-5, dev review item 4) — never while the app is off screen.
                if (!acceptsRemoteCommand(onScreenNow, true)) { println("R293: dropped play_item while off screen"); return@collect }
                val displayName = destDisplayName(stack.lastOrNull())
                when (env.kind) {
                    "series" -> push(Dest.SeriesDetail(env.jellyfinId, displayName))
                    else -> {
                        val handover = dev.jellystructure.ravilo.ui.sessions.ServerQueueHandover.claim(env.jellyfinId)
                        val playerDest = playerDestForPush(env, handover, displayName)
                        // DEB-4767 (FR-R370-9) — over the app's own player the push replaces it; it is not stacked above it.
                        if (playPushReplacesTop(stack.lastOrNull())) replaceTop(playerDest) else push(playerDest)
                        // DEB-7879 (R370 FR-R370-11) — an episode push carries its series: load it beside the play, never holding
                        // the start, and hand the player the series order so the binge goes past the first hop. A failed
                        // load keeps today's one hop and writes one line; the viewer sees nothing.
                        seriesToLoadForPush(env, handover)?.let { sid ->
                            launch {
                                runCatching { apiClient.getSeries(sid) }
                                    .onFailure { println("R370: series $sid not loaded for a pushed episode (${it.message}); one hop only") }
                                    .getOrNull()?.let { detail ->
                                        withLoadedSeries(stack.lastOrNull(), sid, detail, lang)?.let { filled -> replaceTop(filled) }
                                    }
                            }
                        }
                    }
                }
            }
        }
        // R266 — a Cast Connect LOAD (the Android TV app launched or reused by the Cast SDK, ravilo-android's
        // CastConnectReceiver). The play travels 236's road: the viewer's own token on this TV, a normal Dest.Player, so
        // 180 teardown, R216, requireVisible(), the ACL and kids gating all see an ordinary play (FR-R266-3).
        var castConnectRestore by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            dev.jellystructure.ravilo.ui.seams.CastConnectInbox.pending.collect { req ->
                if (req == null) return@collect
                dev.jellystructure.ravilo.ui.seams.CastConnectInbox.taken(req)
                val play = req.play
                // A launch LOAD lands as the activity comes up: give it a moment to be on screen (R293's gate).
                kotlinx.coroutines.withTimeoutOrNull(5_000L) { androidx.compose.runtime.snapshotFlow { onScreenNow }.first { it } }
                val held = MultiTokenStore.getAll()
                val verdict = dev.jellystructure.ravilo.ui.seams.castConnectVerdict(play.userId, held.map { it.userId }, activeUserId,
                    signingIn = stack.lastOrNull() is Dest.Login)
                println("R266: Cast Connect load of ${(play as? dev.jellystructure.ravilo.ui.seams.CastConnectPlay)?.itemId ?: "a music queue"} for ${play.userId}: $verdict")
                when (verdict) {
                    dev.jellystructure.ravilo.ui.seams.CastConnectVerdict.REFUSE_NO_TOKEN,
                    dev.jellystructure.ravilo.ui.seams.CastConnectVerdict.REFUSE_NOT_READY -> { req.answer.complete(false); return@collect }
                    dev.jellystructure.ravilo.ui.seams.CastConnectVerdict.SWITCH_THEN_PLAY -> {
                        val session = held.first { it.userId == play.userId }
                        // FR-R266-4 — remember the TV's own profile once (a second cast keeps the first one's).
                        if (castConnectRestore == null) castConnectRestore = activeUserId
                        MultiTokenStore.setActive(session.userId)
                        activeUserId = session.userId
                        activeAvatarUrl = session.avatarUrl
                        activeDisplayName = session.displayName
                        refreshConfig()
                        resetTo(Dest.Home(session.displayName))
                    }
                    dev.jellystructure.ravilo.ui.seams.CastConnectVerdict.PLAY -> Unit
                }
                val name = MultiTokenStore.getActive()?.displayName.orEmpty()
                // FR-R266-4 — an incoming cast replaces what plays (the player being left saves its position as on Back).
                if (stack.lastOrNull() is Dest.Player || stack.lastOrNull() is Dest.TvNowPlaying) pop()
                when (play) {
                    is dev.jellystructure.ravilo.ui.seams.CastConnectPlay -> {
                        // A film the phone hands over keeps the phone's place (R266 build notes' gap: position_ms was unused).
                        dev.jellystructure.ravilo.ui.music.MusicEngine.stopForVideo()   // FR-R380-2 — a film stops the music
                        dev.jellystructure.ravilo.ui.seams.TvCastChannel.startFilm()
                        // 309 (found live 2026-10-09) — a cast skips the detail page, where the speed test runs: run it here
                        // (the server answers 204 when this TV was measured within 24 h; nothing waits on it).
                        configScope.launch { apiClient.probe() }
                        push(Dest.Player(itemId = play.itemId, title = play.title, kicker = play.kicker, displayName = name, seriesId = play.itemId,
                            startAtMs = play.positionMs.takeIf { it > 0 }, isFilm = true))   // DEB-5841 — Cast Connect carries films
                    }
                    // R380 (FR-R380-1/2) — a music queue plays on the TV's own engine, under this viewer, and Now playing opens.
                    is dev.jellystructure.ravilo.ui.seams.CastConnectMusic -> with(dev.jellystructure.ravilo.ui.music.MusicCast) {
                        val engine = dev.jellystructure.ravilo.ui.music.MusicEngine
                        engine.attach(apiClient)
                        engine.loadPaused(play.tracks.map { it.toItem() }, play.currentIndex, play.positionMs,
                            dev.jellystructure.ravilo.ui.music.MusicContext("queue", play.tracks.getOrNull(play.currentIndex)?.album.orEmpty()))
                        val want = when (play.repeat) { "all" -> dev.jellystructure.ravilo.ui.music.RepeatMode.ALL; "one" -> dev.jellystructure.ravilo.ui.music.RepeatMode.ONE; else -> dev.jellystructure.ravilo.ui.music.RepeatMode.OFF }
                        repeat(3) { if (engine.state.value.repeat != want) engine.cycleRepeat() }
                        engine.play()
                        dev.jellystructure.ravilo.ui.seams.TvCastChannel.startMusic(play.queueId, play.queueTotal, play.queueStart, play.senderName)
                        push(Dest.TvNowPlaying(name))
                    }
                }
                req.answer.complete(true)
                // Dev review item 2 — the launch observation, for the admin card's line (acceptance 8).
                configScope.launch { runCatching { apiClient.reportCastConnectLaunch() }.onFailure { println("R266: launch observation not sent: ${it.message}") } }
            }
        }
        // FR-R266-4 — once the cast's player closes, the TV is back on its own last-selected profile.
        // R380 (dev review item 7) — a music cast: once the music stops, not when Now playing is hidden.
        val castMode by dev.jellystructure.ravilo.ui.seams.TvCastChannel.mode.collectAsState()
        LaunchedEffect(stack.lastOrNull(), castConnectRestore, castMode) {
            val prev = castConnectRestore ?: return@LaunchedEffect
            if (stack.lastOrNull() is Dest.Player) return@LaunchedEffect
            if (castMode == dev.jellystructure.ravilo.ui.seams.TvCastChannel.Mode.MUSIC) return@LaunchedEffect
            castConnectRestore = null
            val session = MultiTokenStore.getAll().firstOrNull { it.userId == prev } ?: return@LaunchedEffect
            if (session.userId == activeUserId) return@LaunchedEffect
            MultiTokenStore.setActive(session.userId)
            activeUserId = session.userId
            activeAvatarUrl = session.avatarUrl
            activeDisplayName = session.displayName
            refreshConfig()
            resetTo(Dest.Home(session.displayName))
        }
        // DEB-1933 (FR-R234-7) — the server ended a profile's sign-in. The active one returns to sign-in at once, wherever the
        // viewer is (the player included) and says why; a stored profile that is not active is dropped without a sound.
        LaunchedEffect(Unit) {
            liveSignedOut.collect { (userId, noticeKey) ->
                val route = dev.jellystructure.ravilo.ui.screens.applySignedOutToDevice(apiClient, userId.ifEmpty { null }) ?: return@collect
                signedOutNotice = noticeKey
                activeUserId = null
                activeAvatarUrl = null
                activeDisplayName = null
                resetTo(if (route == dev.jellystructure.ravilo.ui.screens.SignedOutRoute.PICKER) Dest.ProfilePicker else Dest.Login)
            }
        }
        LaunchedEffect(Unit) {
            liveNavigate.collect { env ->
                if (activeUserId == null) return@collect
                if (!acceptsRemoteCommand(onScreenNow, true)) { println("R293: dropped navigate while off screen"); return@collect }   // R293 (FR-R293-5)
                if (env.destination == "home") {
                    resetTo(Dest.Home(MultiTokenStore.getActive()?.displayName.orEmpty()))
                }
            }
        }

        // R328 (FR-R328-5) — the Mac's menu: *Settings…* (⌘,) opens Settings over what is on screen once a viewer is
        // signed in. Never over a film or live TV: opening a page there would end the playback.
        LaunchedEffect(Unit) {
            dev.jellystructure.ravilo.ui.components.AppCommands.requests.collect { cmd ->
                when (cmd) {
                    dev.jellystructure.ravilo.ui.components.AppCommand.OPEN_SETTINGS -> {
                        val top = stack.lastOrNull()
                        if (activeUserId != null && top !is Dest.Settings && top !is Dest.Player && top !is Dest.LiveTv) {
                            push(Dest.Settings(MultiTokenStore.getActive()?.displayName.orEmpty()))
                        }
                    }
                    // R386 (FR-R386-9) — *Check for Updates…*: About opens, and the check runs there. A finished check is
                    // shown in the block, never in a Sparkle alert. Signed out, there is no Settings: the check still runs.
                    dev.jellystructure.ravilo.ui.components.AppCommand.UPDATE_CHECK -> {
                        dev.jellystructure.ravilo.ui.components.SoftwareUpdate.actions.checkNow()
                        val top = stack.lastOrNull()
                        if (activeUserId != null && top !is Dest.Player && top !is Dest.LiveTv) {
                            dev.jellystructure.ravilo.ui.components.SoftwareUpdate.requestAbout()
                            if (top !is Dest.Settings) push(Dest.Settings(MultiTokenStore.getActive()?.displayName.orEmpty()))
                        }
                    }
                    else -> Unit   // R337 — the desktop's other commands are handled with the frame, below
                }
            }
        }

        // DEB-1738 (FR-2, FR-5) — a channel page needs the whole Channel, so it is found in the list first; an id the
        // list does not hold opens nothing. Null for every other route.
        suspend fun channelPageFor(route: String, name: String): Dest? {
            val id = channelIdOf(route) ?: return null
            return runCatching { apiClient.getChannels() }.getOrNull()?.firstOrNull { it.id == id }?.let { Dest.ChannelView(it, name) }
        }

        // DEB-1738 (FR-4) — the first Home after a sign-in or a profile pick: the held page goes on top of it, once.
        fun openHeldPage(name: String) {
            val route = heldRoute ?: return
            heldRoute = null
            val page = routeToDest(route, name)
            if (page != null) { if (page !is Dest.Home) push(page) }
            else if (channelIdOf(route) != null) navScope.launch {
                val channel = channelPageFor(route, name)
                if (channel != null && stack.lastOrNull() is Dest.Home) push(channel)
            }
        }

        // DEB-1738 (FR-6) — the browser landed on [route] (Back, Forward or a hand-edited hash): the stack becomes the
        // base (up to and including the first Home) and the page the route names, if any. The URL already shows it.
        fun openFromUrl(route: String, page: Dest?) {
            val home = stack.indexOfFirst { it is Dest.Home }
            if (home < 0) return   // signed out, or no profile picked yet: nothing to open a page over
            val base = stack.take(home + 1)
            avatarReturn.spend(); searchReturn.spend()
            forwardStack = emptyList()
            navDir = if (page != null && page !is Dest.Home) NavDir.Forward else NavDir.Back
            stack = if (page != null && page !is Dest.Home) base + page else base
        }

        // The song's ⋯ sheet (FR-R322-11); declared here so the browser-history listener below can close it.
        var trackSheet by remember { mutableStateOf<dev.jellystructure.ravilo.ui.music.TrackSheetRequest?>(null) }

        // DEB-11242 — true when a music sheet was up and this call closed it (R322's first step of Back, for the browser).
        fun closeMusicSheetsForBack(): Boolean {
            val flow = dev.jellystructure.ravilo.ui.music.PlaylistFlow
            when (dev.jellystructure.ravilo.ui.music.musicSheetToCloseOnBack(flow.nameSheet.value != null, flow.picker.value != null, trackSheet != null)) {
                dev.jellystructure.ravilo.ui.music.MusicSheet.NAME -> flow.closeName()
                dev.jellystructure.ravilo.ui.music.MusicSheet.PICKER -> flow.closePicker()
                dev.jellystructure.ravilo.ui.music.MusicSheet.TRACK -> trackSheet = null
                null -> return false
            }
            return true
        }

        // R80: write the initial URL on first composition, then listen for browser Back/Forward.
        LaunchedEffect(Unit) {
            replaceRoute(stack.last().toRoute())
            installHashListener { route ->
                // DEB-11242 — the browser has no system Back for PlatformBackHandler to bridge, so a popstate with the song's ⋯ sheet,
                // the playlist picker or the name sheet up closes that first: the URL the browser stepped back to is written over
                // with this page's again, and the page stays (the next Back leaves it).
                if (closeMusicSheetsForBack()) {
                    pushRoute(stack.last().toRoute())
                    return@installHashListener
                }
                val under = stack.getOrNull(stack.size - 2)
                if (route == stack.last().toRoute()) return@installHashListener
                if (under != null && under.toRoute() == route) {
                    fromHistory.flag = true
                    navDir = NavDir.Back  // R92: browser Back fires the reverse slide
                    pop()
                    fromHistory.flag = false
                } else if (channelIdOf(route) != null) {
                    val seen = stack
                    launch {
                        val channel = channelPageFor(route, destDisplayName(seen.lastOrNull()))
                        if (stack === seen) openFromUrl(route, channel)
                    }
                } else {
                    openFromUrl(route, routeToDest(route, destDisplayName(stack.lastOrNull())))
                }
            }
        }
        // DEB-2233 (FR-6, FR-7) — a code that arrives while the app runs (the phone's App Link opens the running activity):
        // over a signed-in viewer's page it opens *Sign in a TV*; otherwise it waits for the first Home, as a held page does.
        val linkedCode by TvLinkInbox.code.collectAsState()
        LaunchedEffect(linkedCode) {
            val code = TvLinkInbox.take() ?: return@LaunchedEffect
            when (tvLinkAction(stack)) {
                TvLinkAction.Hold -> heldRoute = tvLinkRoute(code)
                TvLinkAction.Replace -> {
                    val page = Dest.SignInTv(destDisplayName(stack.last()), code)
                    replaceTop(page)
                }
                TvLinkAction.Push -> {
                    val page = Dest.SignInTv(destDisplayName(stack.last()), code)
                    push(page)
                }
                TvLinkAction.LeaveIt -> Unit
            }
        }
        // DEB-11727 (FR-3, FR-4) — the Cast sheet's Ravilo icon joined (or already held) a cast the server lets this viewer see: its one remote opens over
        // whatever is showing. Never over the sign-in or the profile picker (the request is spent, not kept), and never twice over the same remote.
        val castJoin by CastJoinInbox.open.collectAsState()
        LaunchedEffect(castJoin) {
            val open = CastJoinInbox.take() ?: return@LaunchedEffect
            val top = stack.lastOrNull() ?: return@LaunchedEffect
            if (top is Dest.Login || top is Dest.ProfilePicker) return@LaunchedEffect
            if (top is Dest.Remote && (open.sessionId == null || top.sessionId == open.sessionId)) return@LaunchedEffect
            push(Dest.Remote(destDisplayName(top), open.sessionId))
        }
        // DEB-1738 (FR-2, FR-5) — a pasted `#/channel/<id>` over Home: pushed when the list answers, unless the viewer
        // has gone elsewhere by then. After the effect above, so the URL has been written as /home first.
        LaunchedEffect(Unit) {
            val route = loadRoute ?: return@LaunchedEffect
            val home = stack.singleOrNull() as? Dest.Home ?: return@LaunchedEffect
            val channel = channelPageFor(route, home.displayName) ?: return@LaunchedEffect
            if (stack.size == 1 && stack.last() is Dest.Home) push(channel)
        }

        val dest = stack.last()

        // R267 (FR-R267-5/-7) — which bottom item this destination IS, or null when the bar is absent.
        //
        // Absent on every PUSHED destination — detail pages, the player, the cast remote, the profile
        // picker, account screens, seeded grids — each of which has its own Back and sits on a higher
        // layer. The bar belongs to the four pages and nowhere else, which is also what stops it
        // overlaying video.
        //
        // My List is a pushed Browse (it arrives from the profile menu), so it is deliberately NOT
        // Library: `Dest.Browse` alone is not enough to decide.
        // R278 (FR-R278-1) — whether there IS a bar, which is a different question from which item is
        // lit and must not be answered by bottomItemOf() again. Absent only where the picture is
        // playing, where the page is one title's detail, and before a profile has been chosen (that
        // last one is R275 FR-R275-2's reasoning: four pages that do not exist for a signed-out
        // viewer). Everything else keeps it, including every pushed list and the account screens —
        // superseding R267 FR-R267-7's "absent on anything pushed over a page".
        // Owner, 2026-10-05: "The bottom navbar on Mobile should always be shown unless watching a movie/series in
        // fullscreen" — as music mode already had it (R326). So a title's detail, a remote and the Cast remote keep
        // it too (superseding R278's detail exception and R321/R323's in films mode); only the picture playing and
        // the screens before a profile exist are without it.
        fun bottomBarShows(d: Dest): Boolean = when (d) {
            is Dest.Player, is Dest.LiveTv -> false
            is Dest.Login, is Dest.ProfilePicker -> false
            // DEB-1501 (FR-5) — the thread's composer owns the bottom edge.
            is Dest.SupportThread -> false
            else -> true
        }

        fun bottomItemOf(d: Dest): BottomNavItem? = when {
            d is Dest.Home -> BottomNavItem.HOME
            d is Dest.Browse && d.kind != BrowseKind.MY_LIST -> BottomNavItem.LIBRARY
            d is Dest.Search -> BottomNavItem.SEARCH
            d is Dest.Discover -> BottomNavItem.DISCOVER
            d is Dest.Profile || d is Dest.Downloads || d is Dest.SamsungTv -> BottomNavItem.PROFILE   // R304 (FR-R304-1) — a page, so it takes the pill; DEB-4071: Downloads is Profile's child
            d is Dest.MusicListen -> BottomNavItem.LISTEN   // R321 (FR-R321-4)
            d is Dest.MusicBrowse -> BottomNavItem.BROWSE
            d is Dest.MusicPlaying -> BottomNavItem.PLAYING
            d is Dest.MusicQueue -> BottomNavItem.QUEUE
            else -> null
        }

        // R145: detect a handset-width screen → tighter gutters + full-width detail content (phone target).
        val windowInfo = LocalWindowInfo.current
        val density = LocalDensity.current
        val compact = remember(windowInfo.containerSize.width, density) {
            val wPx = windowInfo.containerSize.width
            wPx > 0 && with(density) { wPx.toDp() } < 600.dp
        }
        // Orientation-stable counterpart to `compact` — see LocalHandset's doc comment for why
        // width-only breaks for a rotated phone (e.g. video playback, which is landscape-only).
        // R256 — never from dp alone: a TV is 960 x 540 dp, i.e. "handset-sized". See [isHandset].
        val handset = remember(windowInfo.containerSize.width, windowInfo.containerSize.height, density) {
            isHandset(isTvPlatform, windowInfo.containerSize.width, windowInfo.containerSize.height, density.density)
        }
        phoneLayout[0] = handset
        // R337 (FR-R337-1) — the view family. A desktop window under 600 dp is handset by the same test (its minimum
        // height is 600, so "the shorter side is under 600" is "the width is under 600"): the phone's screens, unchanged.
        val family = when {
            handset -> dev.jellystructure.ravilo.ui.theme.LayoutFamily.PHONE
            isDesktopPlatform -> dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP
            else -> dev.jellystructure.ravilo.ui.theme.LayoutFamily.TV
        }
        val desktop = family == dev.jellystructure.ravilo.ui.theme.LayoutFamily.DESKTOP
        val windowWidth = with(density) { windowInfo.containerSize.width.toDp() }
        // R304 (FR-R304-1/5) — the avatar opens a PAGE on a phone and the dropdown on a TV. One place, so
        // the nine AppBar call sites cannot disagree; the phone's dropdown is gone by construction.
        fun openProfile() {
            // R337 (dev review 4, Q12) — a computer holds one viewer, as a phone does: Profile is its page there too.
            if (handset || desktop) {
                val top = stack.lastOrNull()
                if (top !is Dest.Profile) resetTo(Dest.Profile(destDisplayName(top)))
            } else profileMenuOpen = true
        }
        // R159 — orientation, not width: a resized browser window or a rotated phone flips this live.
        // Compact controls *sizing*; portrait controls *these overrides* — a portrait phone is usually
        // both, but they're independent signals (e.g. a narrow-but-landscape split-screen window).
        val portrait = remember(windowInfo.containerSize.width, windowInfo.containerSize.height) {
            windowInfo.containerSize.height > windowInfo.containerSize.width
        }

        // ─── R321/R322 — music mode ───────────────────────────────────────────────
        // FR-R321-1 — a per-device flag, read again whenever the viewer changes (a sign-out clears it).
        var musicMode by remember { mutableStateOf(dev.jellystructure.ravilo.ui.music.ListeningMode.read() == dev.jellystructure.ravilo.ui.music.ListeningMode.MUSIC) }
        // FR-R321-2 — absent, never greyed: only for a viewer with the music library, and only where it can play.
        var musicAvailable by remember { mutableStateOf<Boolean?>(null) }
        var booksAvailable by remember { mutableStateOf(false) }
        // R326 (FR-R326-3), DEB-2686 (FR-4) — the ONE switch: the Profile page's mode card and the bar's Profile double
        // tap both end here. It writes the mode, stays on Profile (only the bar changes) and toasts the mode now shown.
        val toastVideoName = str("mode.video")
        val toastMusicName = if (booksAvailable) str("mode.music_books") else str("mode.music")
        val switchListeningMode: (Boolean) -> Unit = { on ->
            musicMode = on
            dev.jellystructure.ravilo.ui.music.ListeningMode.write(if (on) dev.jellystructure.ravilo.ui.music.ListeningMode.MUSIC else dev.jellystructure.ravilo.ui.music.ListeningMode.VIDEO)
            dev.jellystructure.ravilo.ui.music.MusicToasts.show(if (on) toastMusicName else toastVideoName)
        }
        // DEB-2686 (FR-5) — offered exactly when the mode card is.
        val modeSwitchOffered = handset && musicAvailable == true && dev.jellystructure.ravilo.ui.music.MusicEngine.supported
        LaunchedEffect(apiClient) { dev.jellystructure.ravilo.ui.music.MusicEngine.attach(apiClient) }
        // R337 (dev review 3a) — the listening mode on a phone AND on the desktop, at every width.
        val listeningLayout = handset || desktop
        // R345 — asks the server. A definite no stores films (FR-R345-2), so the next launch opens there with no flip;
        // a failure is unknown (null): Ravilo stays in the stored mode and asks again when the server next answers.
        suspend fun askMusicNow() {
            val (books, answer) = dev.jellystructure.ravilo.ui.music.askMusicAvailability(apiClient)
            // R323 — the listening mode is there for music or for audiobooks (either is enough).
            booksAvailable = books == dev.jellystructure.ravilo.ui.music.MusicAnswer.SOMETHING
            musicAvailable = answer
            if (answer == false) {
                dev.jellystructure.ravilo.ui.music.ListeningMode.write(dev.jellystructure.ravilo.ui.music.ListeningMode.VIDEO)
                musicMode = false
            }
        }
        LaunchedEffect(activeUserId, listeningLayout) {
            musicMode = dev.jellystructure.ravilo.ui.music.ListeningMode.read() == dev.jellystructure.ravilo.ui.music.ListeningMode.MUSIC
            if (activeUserId == null || !listeningLayout || !dev.jellystructure.ravilo.ui.music.MusicEngine.supported) {
                booksAvailable = false
                musicAvailable = false
                return@LaunchedEffect
            }
            musicAvailable = null
            var seen = serverOpens.value
            askMusicNow()
            // FR-R345-3 — while the answer is unknown, the next socket open asks again (no timer, not every request).
            serverOpens.collect { n ->
                if (n != seen) {
                    seen = n
                    if (musicAvailable == null) askMusicNow()
                }
            }
        }
        val inMusic = listeningLayout && musicMode && musicAvailable != false && dev.jellystructure.ravilo.ui.music.MusicEngine.supported
        // R342 — the Mac's running Dock icon follows what the screen shows (a no-op everywhere else).
        LaunchedEffect(inMusic) { dev.jellystructure.ravilo.ui.seams.reportListeningMode(inMusic) }
        fun homeDest(name: String): Dest = if (inMusic) Dest.MusicListen(name) else Dest.Home(name)
        // DEB-9987 (seven-small-tv-papercuts FR-14) — Movies, Series or Discover in the bar sets the stack to Home and that
        // tab, from any page, so tab hops never pile up and Back from a tab is Home. Only the TV layout's bar draws the tabs
        // (the phone's row and the computer's toolbar have none), so every caller is the TV's. From Home alone it is still a
        // push to the browser's history; from anywhere else the top's entry is replaced.
        fun openTab(tab: Dest) {
            val fromHomeAlone = stack.singleOrNull() is Dest.Home
            avatarReturn.spend(); searchReturn.spend()   // DEB-9887 (FR-4) — the pages they waited on are gone
            navDir = NavDir.Forward
            forwardStack = emptyList()
            stack = tvTabStack(stack, tab, destDisplayName(tab))
            if (!fromHistory.flag) { if (fromHomeAlone) pushRoute(tab.toRoute()) else replaceRoute(tab.toRoute()) }
        }
        // DEB-9812 (FR-1, FR-2) — a search page's TV-layout bar: the tabs as a title's page has them, and the avatar.
        fun searchPageBar(name: String) = dev.jellystructure.ravilo.ui.screens.SearchPageBar(
            onNavSelect = { idx ->
                when (raviloNavTarget(idx)) {
                    RaviloNavTarget.HOME -> resetTo(homeDest(name))
                    RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, name))
                    RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, name))
                    RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(name, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                }
            },
            onProfile = { openProfile() },
        )
        // DEB-9845 (DEB-9828 FR-9) — a title page's TV-layout bar: a film's page, a series' page, Coming Soon's detail and the
        // request page all take their tabs and avatar from here, so the rule a tab opens its page by is written once.
        fun titlePageBar(name: String) = dev.jellystructure.ravilo.ui.screens.SearchPageBar(
            onNavSelect = { idx ->
                when (raviloNavTarget(idx)) {
                    RaviloNavTarget.HOME -> resetTo(Dest.Home(name))
                    RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, name))
                    RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, name))
                    RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(name, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                }
            },
            onProfile = { openProfile() },
        )
        // DEB-2482 (FR-R337-6) — leaving Playing pops to the page under it, or goes to the mode's first page when Playing is alone.
        fun leavePlaying() { leavePlayingTarget(stack, inMusic, destDisplayName(stack.lastOrNull()))?.let { resetTo(it) } ?: pop() }
        // R380 (FR-R380-6) — Back on the TV's Now playing only hides it: the music keeps playing and the pill
        // shows on Home. Found live on Stue TV: a cast that cold-starts the app has nothing under Now
        // playing (or a sign-in/profile screen, or the cast's finished film), so a plain pop()
        // left the app and the music stopped. Under it now lies a page, or Home.
        fun hideTvNowPlaying() {
            val rest = stack.dropLastWhile { it is Dest.TvNowPlaying }
            val under = rest.lastOrNull()
            println("R380: Now playing hides; under it ${under?.let { it::class.simpleName } ?: "nothing"}")
            if (under == null || under is Dest.Login || under is Dest.ProfilePicker || under is Dest.Player || under is Dest.LiveTv || under is Dest.Remote) {
                resetTo(homeDest(MultiTokenStore.getActive()?.displayName ?: destDisplayName(stack.last())))
            } else {
                navDir = NavDir.Back
                forwardStack = emptyList()
                stack = rest
                if (!fromHistory.flag) replaceRoute(rest.last().toRoute())
            }
        }
        // FR-R321-2 — a mode stored for a viewer who lost the grant falls back to video, silently.
        LaunchedEffect(musicAvailable) {
            if (musicAvailable == false && stack.any { it is Dest.MusicListen || it is Dest.MusicBrowse || it is Dest.MusicPlaying || it is Dest.MusicQueue || it is Dest.AudiobookDetail || it is Dest.AudiobookAuthor }) {
                resetTo(Dest.Home(destDisplayName(stack.lastOrNull())))
            }
        }
        val musicState by dev.jellystructure.ravilo.ui.music.MusicPlayback.state.collectAsState()
        val musicBarHidden by dev.jellystructure.ravilo.ui.music.MusicCast.barHidden.collectAsState()
        // R323 — the viewer's shelf and book pages, kept across navigation; commands to the engine run on the main thread.
        val bookStore = remember(activeUserId) { dev.jellystructure.ravilo.ui.music.AudiobookStore(apiClient) }
        // DEB-4091 FR-4 — the shelf and the book and author pages are not in storeRegistry; the same socket-open tick reloads the failed ones.
        LaunchedEffect(bookStore) { serverOpens.drop(1).collect { bookStore.reloadFailed() } }
        val uiScope = androidx.compose.runtime.rememberCoroutineScope()
        // FR-R322-12 — a video taking the screen stops the song (the queue stays, paused where it was).
        LaunchedEffect(stack.lastOrNull()) {
            val top = stack.lastOrNull()
            // A remote on a playback elsewhere (a *Playing everywhere* row) is not a picture taking this screen: only the cast this app holds is.
            if (top is Dest.Player || top is Dest.LiveTv || (top is Dest.Remote && top.sessionId == null)) dev.jellystructure.ravilo.ui.music.MusicEngine.stopForVideo()
        }
        // Dev review 12 — the notification permission is asked on the first play, never at launch.
        val askNotifications = dev.jellystructure.ravilo.ui.music.rememberNotificationAsk()
        LaunchedEffect(musicState.playing) { if (musicState.playing) askNotifications() }
        // FR-R337-6 / Q2 + Q10 — the page a pause happened on, while music is paused in films mode (see deskBarShows).
        var deskBarKeptOn by remember { mutableStateOf<Dest?>(null) }
        LaunchedEffect(musicState.playing, stack.lastOrNull()) {
            if (musicState.playing) deskBarKeptOn = stack.lastOrNull()
            else if (deskBarKeptOn != stack.lastOrNull()) deskBarKeptOn = null
        }
        // R368 (FR-R368-8) — with nothing playing on this device, the bar shows a session elsewhere: the one this app
        // touched last, else the latest playing one; in films mode only music and books.
        val sessionsNow by dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.collectAsState()
        val touchedSession by dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.touched.collectAsState()
        val barSession = dev.jellystructure.ravilo.ui.sessions.pickBarSession(sessionsNow.sessions, touchedSession, filmsMode = !inMusic)
        // FR-R368-8 (amended 2026-10-05) — "always the one this app touched last" also holds while this app casts music
        // somewhere: found with two sessions, pausing Gæsteværelse from a phone that cast Stue left Stue on the bar.
        // A session touched since this app's own player was last used takes the slot; using the player takes it back.
        val musicLinkedNow by dev.jellystructure.ravilo.ui.music.MusicCast.linked.collectAsState()
        val musicLinkedPlace by dev.jellystructure.ravilo.ui.music.MusicCast.deviceName.collectAsState()
        // A film or a station on screen, a song playing, or a linked cast: what DEB-5851's check and the web toast keep clear of.
        // It no longer holds the Mac's update back (DEB-3718): *Restart* is offered whatever plays.
        val updateTop = stack.lastOrNull()
        val updatePlaying = updateTop is Dest.Player || updateTop is Dest.LiveTv || updateTop is Dest.Remote || musicState.playing || musicLinkedNow
        // DEB-10063 (the-tv-rests FR-1) — the player, Live TV, or music playing on this device keeps the TV awake; the idle clock starts again when they end.
        LaunchedEffect(updateTop is Dest.Player || updateTop is Dest.LiveTv, musicState.playing) {
            dev.jellystructure.ravilo.ui.TvIdle.setBusy(updateTop is Dest.Player || updateTop is Dest.LiveTv || musicState.playing)
        }
        // FR-R386-13 — what the Mac's *Restart to update* writes down, read at the press; and, after the next start's
        // sign-in, what that record says to put back (once).
        DisposableEffect(Unit) {
            dev.jellystructure.ravilo.ui.components.UpdateResume.capture = {
                dev.jellystructure.ravilo.ui.components.resumeRecordFor(
                    stack.lastOrNull(), dev.jellystructure.ravilo.ui.music.MusicEngine.state.value,
                    dev.jellystructure.ravilo.ui.music.MusicCast.linked.value, Clock.System.now().toEpochMilliseconds(),
                    film = dev.jellystructure.ravilo.ui.components.UpdateResume.filmPlace())
            }
            onDispose { dev.jellystructure.ravilo.ui.components.UpdateResume.capture = { null } }
        }
        LaunchedEffect(activeUserId) {
            val uid = activeUserId ?: return@LaunchedEffect
            if (!isMacPlatform) return@LaunchedEffect
            dev.jellystructure.ravilo.ui.components.resumeAfterUpdate(apiClient, uid, Clock.System.now().toEpochMilliseconds()) open@{ target ->
                // FR-R386-13 — the first screen of a start is Home, so Back from the player lands there; anywhere else the viewer has already moved on.
                val top = stack.lastOrNull()
                if (top !is Dest.Home) return@open "not on Home"
                when (target) {
                    is dev.jellystructure.ravilo.ui.components.ResumeTarget.Live -> push(Dest.LiveTv(target.channelId, top.displayName))
                    is dev.jellystructure.ravilo.ui.components.ResumeTarget.Film -> {
                        // The R292 record is the way a player starts at a place with the viewer's own tracks (FR-R292-5/6); staged here, read once by the player.
                        val r = target.record
                        val id = r.itemId ?: return@open "no item"
                        playerResume.stageRestore(dev.jellystructure.ravilo.ui.screens.ResumeRecord(
                            itemId = id, positionMs = r.positionMs ?: 0L, playIntent = r.playing, awayAtMs = Clock.System.now().toEpochMilliseconds(),
                            audioIndex = r.audioIndex ?: 0, subIndex = r.subIndex ?: -1, burnedSubIndex = r.burnedSubIndex, sessionAudioIndex = r.sessionAudioIndex,
                            title = target.title, kicker = target.kicker, seriesId = r.seriesId, originalLanguage = target.originalLanguage,
                            posterUrl = target.posterUrl, logoUrl = target.logoUrl, logoInk = target.logoInk, seriesName = target.seriesName,
                            displayName = top.displayName, isFilm = target.isFilm,
                        ))
                        push(Dest.Player(
                            itemId = id, title = target.title, kicker = target.kicker, displayName = top.displayName,
                            seriesId = r.seriesId, originalLanguage = target.originalLanguage, posterUrl = target.posterUrl,
                            logoUrl = target.logoUrl, logoInk = target.logoInk, seriesName = target.seriesName, isFilm = target.isFilm,
                        ))
                    }
                }
                null
            }?.let { println(it) }
        }
        // DEB-5851 (FR-2) — Android TV, the phone and Linux ask the server's version once a day; never over a play. The Mac
        // has its own check (R386) and the web its service worker (FR-8).
        val clientUpdatePlayer = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
        LaunchedEffect(updatePlaying) { clientUpdatePlayer.value = updatePlaying; dev.jellystructure.ravilo.ui.seams.reportPlayerOpen(updatePlaying) }
        if (!isMacPlatform && !isWebPlatform) {
            LaunchedEffect(apiClient) {
                dev.jellystructure.ravilo.ui.components.ClientUpdate.run(apiClient, clientUpdatePlayer) { Clock.System.now().toEpochMilliseconds() }
            }
        }
        val sessionOverMusic = musicLinkedNow &&
            dev.jellystructure.ravilo.ui.sessions.touchedTakesBar(sessionsNow.sessions, touchedSession, filmsMode = !inMusic, linkedPlace = musicLinkedPlace)
        // FR-R322-10 — the music mini bar: wherever a song is loaded, except the Playing tab and anywhere a picture plays.
        // R352 (FR-R352-6) — on a computer the phone-layout window (< 600 dp) keeps the computer's films-mode rule
        // (Q2 + Q10): paused music stays only on the page it was paused on. A real phone keeps FR-R322-10.
        fun musicMiniOver(d: Dest) = handset && musicState.active && !musicBarHidden && !sessionOverMusic && d !is Dest.MusicPlaying && d !is Dest.Player && d !is Dest.LiveTv &&
            d !is Dest.Remote && d !is Dest.Login && d !is Dest.ProfilePicker &&
            (!isDesktopPlatform || inMusic || musicState.playing || deskBarKeptOn == d)
        fun sessionBarOver(d: Dest) = handset && (!musicState.active || sessionOverMusic) && barSession != null && d !is Dest.MusicPlaying && d !is Dest.Player &&
            d !is Dest.LiveTv && d !is Dest.Remote && d !is Dest.Login && d !is Dest.ProfilePicker
        /** The bottom slot the music bar or the session bar takes (the two never show together). */
        fun anyMusicBarOver(d: Dest) = musicMiniOver(d) || sessionBarOver(d)
        // FR-R324-7 — opening Playing brings a hidden bar back.
        LaunchedEffect(stack.lastOrNull()) { if (stack.lastOrNull() is Dest.MusicPlaying) dev.jellystructure.ravilo.ui.music.MusicCast.barHidden.value = false }
        // FR-R322-6 — landscape Playing is full-screen, not a tab.
        // R326 (FR-R326-2) — in music mode the bar stays on an album, an artist, a playlist, a book and its author
        // (R321/R322's "one title's detail hides the bar" holds for video mode only — R278 stands there).
        fun musicDetail(d: Dest) = d is Dest.AlbumDetail || d is Dest.ArtistDetail || d is Dest.MusicVideoPage || d is Dest.PlaylistDetail || d is Dest.AudiobookDetail || d is Dest.AudiobookAuthor
        fun barShows(d: Dest) = (bottomBarShows(d) || (inMusic && musicDetail(d))) && !(d is Dest.MusicPlaying && !portrait)

        // R337 — on a computer the focus ring follows the keyboard: it shows once Tab, an arrow, Enter or Esc is pressed and goes
        // when the pointer is used again (FR-R350-17: really moved or pressed), as the platforms' own focus rings do. (R298's rule for a phone: never.)
        val deskKeyboard = remember { dev.jellystructure.ravilo.ui.focus.KeyboardMode() }
        val deskKeyboardNav = deskKeyboard.on
        // DEB-2204 (FR-4) — read once per root composition, as R240 reads it.
        val reducedMotion = remember { dev.jellystructure.ravilo.ui.seams.systemPrefersReducedMotion() }
        // ─── R337 — the desktop's frame: sidebar or rail, the player bar, the queue panel ────────────────────────
        var queueOpen by remember { mutableStateOf(false) }
        var sidebarHidden by remember { mutableStateOf(runCatching { dev.jellystructure.ravilo.ui.music.MusicDeviceStore.get("desk_sidebar_hidden") }.getOrNull() == "1") }
        var deskMenuOpen by remember { mutableStateOf(false) }
        var shortcutsOpen by remember { mutableStateOf(false) }
        var deskSignOutAsk by remember { mutableStateOf(false) }
        val deskMedium = windowWidth < dev.jellystructure.ravilo.ui.theme.WindowWidths.EXPANDED
        val deskLarge = windowWidth >= dev.jellystructure.ravilo.ui.theme.WindowWidths.LARGE
        fun deskFramed(d: Dest) = desktop && activeUserId != null && d !is Dest.Player && d !is Dest.LiveTv && d !is Dest.Remote &&
            d !is Dest.Login && d !is Dest.ProfilePicker
        // FR-R337-9 — a film hides the sidebar, the rail and the bar; ⌃⌘S hides the sidebar at will (remembered).
        fun deskNavShows(d: Dest) = deskFramed(d) && !sidebarHidden
        fun deskPageOf(d: Dest): dev.jellystructure.ravilo.ui.components.DesktopPage? = when {
            d is Dest.Home -> dev.jellystructure.ravilo.ui.components.DesktopPage.HOME
            d is Dest.Discover -> dev.jellystructure.ravilo.ui.components.DesktopPage.DISCOVER
            d is Dest.Browse && d.kind == BrowseKind.MY_LIST -> dev.jellystructure.ravilo.ui.components.DesktopPage.MY_LIST
            d is Dest.Browse && d.kind == BrowseKind.MOVIES -> dev.jellystructure.ravilo.ui.components.DesktopPage.FILMS
            d is Dest.Browse && d.kind == BrowseKind.SERIES -> dev.jellystructure.ravilo.ui.components.DesktopPage.SERIES
            d is Dest.Search -> dev.jellystructure.ravilo.ui.components.DesktopPage.SEARCH
            d is Dest.MusicListen -> dev.jellystructure.ravilo.ui.components.DesktopPage.LISTEN
            d is Dest.MusicPlaying -> dev.jellystructure.ravilo.ui.components.DesktopPage.PLAYING
            d is Dest.MusicBrowse && d.focusInput -> dev.jellystructure.ravilo.ui.components.DesktopPage.SEARCH
            d is Dest.MusicBrowse -> when (d.chip) {
                "artists" -> dev.jellystructure.ravilo.ui.components.DesktopPage.ARTISTS
                "albums" -> dev.jellystructure.ravilo.ui.components.DesktopPage.ALBUMS
                "songs" -> dev.jellystructure.ravilo.ui.components.DesktopPage.SONGS
                "genres" -> dev.jellystructure.ravilo.ui.components.DesktopPage.GENRES
                "playlists" -> dev.jellystructure.ravilo.ui.components.DesktopPage.PLAYLISTS
                "audiobooks" -> dev.jellystructure.ravilo.ui.components.DesktopPage.AUDIOBOOKS
                else -> null
            }
            else -> null
        }
        // Dev review 6 — the lit row is worked out from the stack, never stored: the page itself, else the nearest page
        // below it (a detail opened from Albums keeps Albums lit). The phone's Browse(ALL) lights neither Films nor Series.
        // The sidebar's search: what is typed in its field. Music's results take the Browse page's place, films' the
        // Search page's; any page picked from the sidebar, and a change of mode, empties it.
        var deskQuery by remember { mutableStateOf("") }
        val deskSearchFocus = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        // The rail has no field: its Search item opens the mode's page with the page's own field.
        var deskRailSearch by remember { mutableStateOf(false) }
        val deskSidebarShown = desktop && !deskMedium && !sidebarHidden
        fun deskLit(): dev.jellystructure.ravilo.ui.components.DesktopPage? = when {
            deskRailSearch && deskMedium -> dev.jellystructure.ravilo.ui.components.DesktopPage.SEARCH
            deskQuery.isNotBlank() && deskSidebarShown && stack.lastOrNull() is Dest.MusicBrowse -> null
            else -> stack.asReversed().firstNotNullOfOrNull { deskPageOf(it) }
        }
        fun deskSearch(q: String) {
            deskQuery = q
            if (q.isBlank()) return
            val name = destDisplayName(stack.lastOrNull())
            val cur = stack.lastOrNull()
            if (inMusic) { if (cur !is Dest.MusicBrowse) resetTo(Dest.MusicBrowse(name)) }
            else if (cur !is Dest.Search) resetTo(Dest.Search(name))
        }
        fun openDeskPage(p: dev.jellystructure.ravilo.ui.components.DesktopPage) {
            val name = destDisplayName(stack.lastOrNull())
            val cur = stack.lastOrNull()
            if (p != dev.jellystructure.ravilo.ui.components.DesktopPage.SEARCH && p != dev.jellystructure.ravilo.ui.components.DesktopPage.QUEUE) { deskQuery = ""; deskRailSearch = false }
            when (p) {
                dev.jellystructure.ravilo.ui.components.DesktopPage.SEARCH ->
                    // The sidebar's own field takes ⌘F; the rail opens the page with its field.
                    if (deskSidebarShown) deskSearchFocus.tryEmit(Unit)
                    else if (inMusic) { deskRailSearch = true; resetTo(Dest.MusicBrowse(name, chip = (cur as? Dest.MusicBrowse)?.chip ?: "artists", focusInput = true)) }
                    else { deskRailSearch = true; resetTo(Dest.Search(name, focusInput = true)) }
                dev.jellystructure.ravilo.ui.components.DesktopPage.HOME -> resetTo(Dest.Home(name))
                dev.jellystructure.ravilo.ui.components.DesktopPage.DISCOVER -> resetTo(Dest.Discover(name, null))
                dev.jellystructure.ravilo.ui.components.DesktopPage.MY_LIST -> resetTo(Dest.Browse(BrowseKind.MY_LIST, name))
                dev.jellystructure.ravilo.ui.components.DesktopPage.FILMS -> resetTo(Dest.Browse(BrowseKind.MOVIES, name))
                dev.jellystructure.ravilo.ui.components.DesktopPage.SERIES -> resetTo(Dest.Browse(BrowseKind.SERIES, name))
                dev.jellystructure.ravilo.ui.components.DesktopPage.LISTEN -> resetTo(Dest.MusicListen(name))
                dev.jellystructure.ravilo.ui.components.DesktopPage.PLAYING -> resetTo(Dest.MusicPlaying(name))
                dev.jellystructure.ravilo.ui.components.DesktopPage.QUEUE -> queueOpen = !queueOpen
                dev.jellystructure.ravilo.ui.components.DesktopPage.ARTISTS -> resetTo(Dest.MusicBrowse(name, "artists"))
                dev.jellystructure.ravilo.ui.components.DesktopPage.ALBUMS -> resetTo(Dest.MusicBrowse(name, "albums"))
                dev.jellystructure.ravilo.ui.components.DesktopPage.SONGS -> resetTo(Dest.MusicBrowse(name, "songs"))
                dev.jellystructure.ravilo.ui.components.DesktopPage.GENRES -> resetTo(Dest.MusicBrowse(name, "genres"))
                dev.jellystructure.ravilo.ui.components.DesktopPage.PLAYLISTS -> resetTo(Dest.MusicBrowse(name, "playlists"))
                dev.jellystructure.ravilo.ui.components.DesktopPage.AUDIOBOOKS -> resetTo(Dest.MusicBrowse(name, "audiobooks"))
            }
        }
        // FR-R337-3 — the switch changes the sidebar and the content together; the mode's first page.
        fun switchMode(music: Boolean) {
            if (music == musicMode) return
            deskQuery = ""; deskRailSearch = false
            musicMode = music
            dev.jellystructure.ravilo.ui.music.ListeningMode.write(if (music) dev.jellystructure.ravilo.ui.music.ListeningMode.MUSIC else dev.jellystructure.ravilo.ui.music.ListeningMode.VIDEO)
            val name = destDisplayName(stack.lastOrNull())
            if (desktop) resetTo(if (music) Dest.MusicListen(name) else Dest.Home(name))
        }
        // FR-R337-6 / Q2 + Q10 — in music mode the bar is always there; in films mode only while music plays, and a pause
        // from the bar keeps it until the viewer leaves the page. (`deskBarKeptOn` is declared beside the mini bar's rule.)
        fun deskBarShows(d: Dest) = dev.jellystructure.ravilo.ui.music.deskMusicBarVisible(deskFramed(d), musicState.active, sessionOverMusic, inMusic, musicState.playing, deskBarKeptOn == d)
        // The queue panel goes where the bar goes: in films mode with nothing playing there is no bar, and a queue beside
        // a film's page would be a panel about nothing on screen.
        fun deskQueueShows(d: Dest) = deskFramed(d) && musicState.active && deskBarShows(d)
        // R368 (FR-R368-8) — the desktop's bar for a session elsewhere, when nothing plays on this computer.
        fun deskSessionBarShows(d: Dest) = deskFramed(d) && (!musicState.active || sessionOverMusic) && barSession != null
        // FR-R322-3 — nothing playing: the last queue this device kept (where it was), else the viewer's last-played song,
        // loaded paused and not started. The phone does it on the Playing tab; the desktop on entering music mode, where
        // the player bar is always there (FR-R337-6).
        suspend fun restoreLastListening() {
            if (musicState.active || dev.jellystructure.ravilo.ui.music.MusicPlayback.state.value.active) return
            val uid = MultiTokenStore.getActive()?.userId
            // R323 — the last thing listened to was a book: load it paused where this viewer is.
            val lastBook = dev.jellystructure.ravilo.ui.music.BookLastStore.load()?.takeIf { it.first == uid && dev.jellystructure.ravilo.ui.music.MusicQueueStore.load() == null }
            val book = lastBook?.let { runCatching { apiClient.getAudiobook(it.second) }.getOrNull() }
            if (book != null) { dev.jellystructure.ravilo.ui.music.MusicEngine.playBook(book, book.position?.part ?: 0, book.position?.positionMs ?: 0L, play = false); return }
            val snap = dev.jellystructure.ravilo.ui.music.MusicQueueStore.load()?.takeIf { it.userId == uid && it.tracks.isNotEmpty() }
            if (snap != null) dev.jellystructure.ravilo.ui.music.MusicEngine.loadPaused(snap.tracks, snap.index, snap.positionMs, snap.context)
            else runCatching { apiClient.lastPlayedMusic() }.getOrNull()?.let { lp ->
                dev.jellystructure.ravilo.ui.music.MusicEngine.loadPaused(listOf(lp.track), 0, 0L,
                    dev.jellystructure.ravilo.ui.music.MusicContext("album", lp.album?.title ?: lp.track.album.orEmpty(), lp.album?.id))
            }
        }
        LaunchedEffect(desktop, inMusic, activeUserId) { if (desktop && inMusic && activeUserId != null) restoreLastListening() }
        // FR-R337-3 — the counts beside Films, Series and the music Library, once per session.
        var deskCounts by remember { mutableStateOf<Map<dev.jellystructure.ravilo.ui.components.DesktopPage, Int>>(emptyMap()) }
        LaunchedEffect(activeUserId, desktop) {
            if (!desktop || activeUserId == null) return@LaunchedEffect
            val m = HashMap<dev.jellystructure.ravilo.ui.components.DesktopPage, Int>()
            runCatching { apiClient.getFacets(null).kindCounts }.getOrNull()?.let { k ->
                k["movie"]?.let { m[dev.jellystructure.ravilo.ui.components.DesktopPage.FILMS] = it }
                k["series"]?.let { m[dev.jellystructure.ravilo.ui.components.DesktopPage.SERIES] = it }
            }
            if (musicAvailable == true) {
                runCatching { apiClient.browseMusic("artists").total }.getOrNull()?.let { m[dev.jellystructure.ravilo.ui.components.DesktopPage.ARTISTS] = it }
                runCatching { apiClient.browseMusic("albums").total }.getOrNull()?.let { m[dev.jellystructure.ravilo.ui.components.DesktopPage.ALBUMS] = it }
                runCatching { apiClient.browseMusic("tracks").total }.getOrNull()?.let { m[dev.jellystructure.ravilo.ui.components.DesktopPage.SONGS] = it }
            }
            deskCounts = m
        }
        // FR-R337-10 — the View menu and the keys, from the desktop app (AppCommands).
        LaunchedEffect(Unit) {
            dev.jellystructure.ravilo.ui.components.AppCommands.requests.collect { cmd ->
                val top = stack.lastOrNull()
                when (cmd) {
                    dev.jellystructure.ravilo.ui.components.AppCommand.MODE_VIDEO -> if (activeUserId != null) switchMode(false)
                    dev.jellystructure.ravilo.ui.components.AppCommand.MODE_MUSIC -> if (activeUserId != null && musicAvailable == true) switchMode(true)
                    dev.jellystructure.ravilo.ui.components.AppCommand.SEARCH -> if (activeUserId != null && top !is Dest.Player) openDeskPage(dev.jellystructure.ravilo.ui.components.DesktopPage.SEARCH)
                    dev.jellystructure.ravilo.ui.components.AppCommand.TOGGLE_SIDEBAR -> {
                        sidebarHidden = !sidebarHidden
                        runCatching { dev.jellystructure.ravilo.ui.music.MusicDeviceStore.put("desk_sidebar_hidden", if (sidebarHidden) "1" else "0") }
                    }
                    dev.jellystructure.ravilo.ui.components.AppCommand.TOGGLE_QUEUE -> if (musicState.active) {
                        if (handset) { if (top !is Dest.MusicQueue) push(Dest.MusicQueue(destDisplayName(top))) } else queueOpen = !queueOpen
                    }
                    dev.jellystructure.ravilo.ui.components.AppCommand.SHOW_LYRICS -> if (top is Dest.MusicPlaying) leavePlaying() else if (musicState.active) push(Dest.MusicPlaying(destDisplayName(top)))
                    dev.jellystructure.ravilo.ui.components.AppCommand.SHORTCUTS -> shortcutsOpen = true
                    dev.jellystructure.ravilo.ui.components.AppCommand.NEXT_SONG -> if (musicState.active) dev.jellystructure.ravilo.ui.music.MusicPlayback.next()
                    dev.jellystructure.ravilo.ui.components.AppCommand.PREVIOUS_SONG -> if (musicState.active) dev.jellystructure.ravilo.ui.music.MusicPlayback.previous()
                    dev.jellystructure.ravilo.ui.components.AppCommand.VOLUME_UP -> dev.jellystructure.ravilo.ui.music.MusicVolume.nudge(0.1f)
                    dev.jellystructure.ravilo.ui.components.AppCommand.VOLUME_DOWN -> dev.jellystructure.ravilo.ui.music.MusicVolume.nudge(-0.1f)
                    dev.jellystructure.ravilo.ui.components.AppCommand.SIGN_OUT -> if (activeUserId != null) deskSignOutAsk = true
                    dev.jellystructure.ravilo.ui.components.AppCommand.OPEN_SETTINGS -> Unit   // handled above, where it always was
                    dev.jellystructure.ravilo.ui.components.AppCommand.UPDATE_CHECK -> Unit   // R386 — handled above, with Settings
                    dev.jellystructure.ravilo.ui.components.AppCommand.PLAY_PAUSE -> Unit   // DEB-4133 — handled below, once the bars and the cast controller are known
                }
            }
        }
        val musicFavoriteAdded = str("music.my_list_added")
        val musicFavoriteRemoved = str("music.my_list_removed")
        fun setMusicFavorite(t: dev.jellystructure.shared.tv.MusicTrackItem, fav: Boolean) {
            dev.jellystructure.ravilo.ui.music.MusicFavorites.set(t.id, fav)
            configScope.launch {
                val failure = runCatching { apiClient.setMusicFavorite(t.id, fav) }.exceptionOrNull()
                if (failure == null) dev.jellystructure.ravilo.ui.music.MusicToasts.show(if (fav) musicFavoriteAdded else musicFavoriteRemoved)
                else {
                    dev.jellystructure.ravilo.ui.music.MusicFavorites.set(t.id, !fav)
                    dev.jellystructure.ravilo.ui.music.writeFailedToast(failure)
                }
            }
        }

        // R245/R265 — one sender per app (composed: the platform Chromecast SDK where one exists, plus
        // the common ScreenSender always), one controller per server. Unlike R245 alone, the sender is
        // never null now (a screen needs no platform SDK) — presence of ANY button/sheet is instead
        // gated on castActive below, true when the server has EITHER capability (FR-R265-1).
        // R275 (FR-R275-5) — where a page declares its own top, for the one Back handler that a phone's
        // system Back actually reaches. Empty on the TV, which keeps the key-event path.
        val backToTop = remember { BackToTopRegistry() }
        // DEB-6771 (DEB-5839, FR-1) — on the TV the root has two entrances for one Back (the key below and the dispatcher's
        // callback); a pop by either shuts the other for 300 ms, so Home › film › person goes back to the film, not to Home.
        val backGate = remember { dev.jellystructure.ravilo.ui.focus.BackPressGate() }
        // DEB-4910 (FR-3) — the hook brought Ravilo up while it was already running (Home pressed inside Ravilo): land on the top of
        // Home, focus on its first target. A player, the Now playing page and every overlay are closed as Back would close them.
        // Sign-in and the profile picker have no Home to go to and stay as they are.
        LaunchedEffect(Unit) {
            HomeHook.homeRequests.collect {
                profileMenuOpen = false
                trackSheet = null
                val top = stack.last()
                // DEB-4912 (FR-12) — Apps opened from sign-in, the picker or server setup has no Home to go to either: Home returns to the screen it came from.
                if (top is Dest.Apps && top.signedOut) { pop(); return@collect }
                when (homeRequestAction(stack.size, top is Dest.Home || top is Dest.MusicListen, top is Dest.Login || top is Dest.ProfilePicker)) {
                    HomeRequestAction.Ignore -> {}
                    HomeRequestAction.ScrollToTop -> if (!backToTop.consumeHome()) reselectTick++
                    HomeRequestAction.ResetToHome -> {
                        val home = homeDest(destDisplayName(top))
                        // DEB-5891 — the kept Home store holds the scroll and the tile the viewer left from; Home comes up at the top.
                        if (home is Dest.Home) (storeRegistry["home:${home.displayName}"] as? HomeStore)?.resetToTop()
                        resetTo(home)
                    }
                }
            }
        }
        val castSender = rememberCastSender(apiClient)
        val castController = remember(castSender, apiClient) { CastController(castSender, apiClient, apiClient.baseUrl) }
        LaunchedEffect(castController, castAppId) { castAppId?.let { castController.appId = it } }
        SideEffect { castController.screensEnabled = screensEnabled; castController.userId = activeUserId; castController.musicEnabled = castMusic }
        // DEB-4133 (FR-R337-10, amendment 2026-11-09) — the desktop's Space. It does what the bar's ⏯ does, by the same
        // route: the session bar's play/pause when that bar is the one showing, else this computer's music (a song, the
        // radio, a book — here or cast), as `keyboard` for `pause_by` (a-song-that-waits-says-so.md FR-7). The phone layout
        // in a window counts its mini bars and the Playing and queue pages. A film's player takes the command itself
        // (PlayerScreenEffects); with no bar and no player, nothing. Read through rememberUpdatedState: the collector
        // below lives for the whole composition and must see this composition's bars, not the first one's.
        val playPauseByKey by rememberUpdatedState<() -> Unit> {
            val top = stack.lastOrNull() ?: return@rememberUpdatedState
            val sessionBarShowing = barSession != null && (deskSessionBarShows(top) || sessionBarOver(top))
            val musicBarShowing = deskBarShows(top) || musicMiniOver(top) ||
                (handset && musicState.active && !sessionOverMusic && (top is Dest.MusicPlaying || top is Dest.MusicQueue))
            when {
                sessionBarShowing -> { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.touch(barSession!!.id); castController.sessionPlayPause(barSession) }
                musicBarShowing -> {
                    dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.touchLocal()
                    dev.jellystructure.ravilo.ui.music.MusicPlayback.togglePlay(dev.jellystructure.ravilo.ui.music.PauseSource.KEYBOARD)
                }
                else -> Unit
            }
        }
        LaunchedEffect(Unit) {
            dev.jellystructure.ravilo.ui.components.AppCommands.requests.collect { if (it == dev.jellystructure.ravilo.ui.components.AppCommand.PLAY_PAUSE) playPauseByKey() }
        }
        LaunchedEffect(castController, screensPaired, configRefreshes) { castController.screensPaired = screensPaired }
        // R368 (amends FR-R360-1) — a *Playing everywhere* row counts toward the glyph like a device.
        LaunchedEffect(castController) {
            // R370 (review item 2) — and a place the server lists (a Ravilo app, a speaker a relay app sees) counts too.
            kotlinx.coroutines.flow.combine(dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state, dev.jellystructure.ravilo.ui.sessions.PlayOnStore.targets) { s, t ->
                s.sessions.count { it.state != "ended" } + t.orEmpty().count { !it.here && it.reachable }
            }.collect { castController.sessionRowCount.value = it }
        }
        // Another profile: nothing of the last viewer's household stays on screen until the new socket's list arrives.
        LaunchedEffect(activeUserId) { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.clear() }
        // R369 (FR-R369-2) — a command for a session: this device's own player when it plays here (stale ones dropped,
        // review item 4c), else this app's Cast link when it sent a cast that is in its reconnect gap (item 1).
        LaunchedEffect(castController) {
            liveSessionCommands.collect { env ->
                // R371 (review items 7 and 8) — a room op: this app holds the session's Cast link (or relays), and acts
                // through its routing controller; then says which rooms there are.
                val c = env.command
                if (c.op == "add_room" || c.op == "remove_room" || ((c.op == "set_volume" || c.op == "set_mute") && c.castDeviceId != null)) {
                    val g = dev.jellystructure.ravilo.ui.seams.platformGroupController()
                    val room = c.castDeviceId
                    dev.jellystructure.ravilo.ui.seams.sessionLog("R371: ${c.op} $room for ${env.sessionId} (from ${env.source}; link ${castController.sender.link.value}, on ${castController.connectedDeviceKey()}, place ${env.placeCastDeviceId})")
                    // DEB-8494 (FR-10) — a TV's film whose sound is on a speaker: this app is only the gateway. It has no music to take back or to put on the
                    // speaker again after the session drops, so the rejoin's bookkeeping is left alone, and its reports name the session, not an item.
                    val soundSession = dev.jellystructure.ravilo.ui.sessions.isFilmSoundSession(
                        dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.value.sessions.firstOrNull { it.id == env.sessionId })
                    if (soundSession) castController.gatewaySessionId = env.sessionId
                    else {
                        castController.lastRoomOpAtMs = kotlin.time.Clock.System.now().toEpochMilliseconds()
                        castController.lastRoomOpOnRadio = false
                        env.placeCastDeviceId?.let { castController.lastPlaceCastDeviceId = it }
                    }
                    if (g == null || room == null) { dev.jellystructure.ravilo.ui.seams.sessionLog("R371: no routing controller for ${c.op}"); return@collect }
                    val effectScope = this@LaunchedEffect
                    val apply = {
                        effectScope.launch {
                            val item = if (soundSession) null else dev.jellystructure.ravilo.ui.music.MusicCast.status.value?.itemId ?: castController.sender.status.value?.itemId
                            dev.jellystructure.ravilo.ui.sessions.applyRoomOp(g, c, item, sessionId = env.sessionId.takeIf { soundSession },
                                nameOf = { id -> dev.jellystructure.ravilo.ui.sessions.PlayOnStore.targets.value?.firstOrNull { it.castDeviceId == id }?.name
                                    ?: castController.routes.value.firstOrNull { it.deviceKey == id }?.name ?: id },
                                report = { r -> dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportMembers(r) })
                        }
                        Unit
                    }
                    // A relay that holds no link joins the session's Cast device first (relaying: it mirrors nothing),
                    // then acts — and keeps the link, so the next room op is immediate.
                    // DEB-8808 — the place's route is found by its key, its id's tail or its name, and given a moment to be listed again.
                    val placeName = env.placeCastDeviceId?.let { p -> dev.jellystructure.ravilo.ui.sessions.PlayOnStore.targets.value?.firstOrNull { it.castDeviceId == p }?.name }
                    val link = castController.sender.link.value
                    if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE && env.placeCastDeviceId != null) castController.awaitRoute(env.placeCastDeviceId!!, placeName)
                    val sees = env.placeCastDeviceId != null && dev.jellystructure.ravilo.ui.seams.routeForKey(castController.routes.value, env.placeCastDeviceId, placeName) != null
                    when (dev.jellystructure.ravilo.ui.seams.roomOpJoinPlan(castController.sender.link.value, castController.connectedDeviceKey(), env.placeCastDeviceId, sees)) {
                        dev.jellystructure.ravilo.ui.seams.RoomJoin.ACT -> apply()
                        dev.jellystructure.ravilo.ui.seams.RoomJoin.JOIN -> if (!castController.joinForRooms(env.placeCastDeviceId!!, apply, placeName))
                            dev.jellystructure.ravilo.ui.seams.sessionLog("R371: could not join ${env.placeCastDeviceId} for ${c.op}")
                        // The server retries nothing: say so, with what this phone's routes are, so the cause is read from the log, and tell the person an add failed.
                        dev.jellystructure.ravilo.ui.seams.RoomJoin.CANNOT -> {
                            dev.jellystructure.ravilo.ui.seams.sessionLog("R371: cannot reach ${env.placeCastDeviceId} for ${c.op} (link ${castController.sender.link.value}; this phone's routes are ${castController.routes.value.joinToString { "${it.name}=${it.deviceKey}|${it.id}" }})")
                            val item = dev.jellystructure.ravilo.ui.music.MusicCast.status.value?.itemId ?: castController.sender.status.value?.itemId
                            dev.jellystructure.ravilo.ui.sessions.unreachableRoomReport(c, item, env.sessionId,
                                nameOf = { id -> dev.jellystructure.ravilo.ui.sessions.PlayOnStore.targets.value?.firstOrNull { it.castDeviceId == id }?.name
                                    ?: castController.routes.value.firstOrNull { it.deviceKey == id }?.name ?: id })
                                ?.let { r -> dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportMembers(r) }
                        }
                    }
                    return@collect
                }
                val row = dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.value.sessions.firstOrNull { it.id == env.sessionId }
                val st = dev.jellystructure.ravilo.ui.music.MusicPlayback.state.value
                val musicLinked = dev.jellystructure.ravilo.ui.music.MusicCast.linked.value
                val filmLinked = castController.sender.link.value == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED
                val here = row?.here ?: !(musicLinked || filmLinked)
                val action = dev.jellystructure.ravilo.ui.sessions.sessionCommandAction(
                    env, here = here, holdsLink = musicLinked || filmLinked,
                    currentItemId = st.current?.id, currentIndex = st.index.takeIf { st.active && st.book == null },
                    queueRev = if (st.active) dev.jellystructure.ravilo.ui.sessions.queueRevOf(st.queue.map { it.id }) else null,
                )
                when (action) {
                    is dev.jellystructure.ravilo.ui.sessions.SessionCommandAction.Local ->
                        if (acceptsPlayerCommand(onScreenNow, socketWanted.value)) RemoteControl.dispatch(action.command)
                        else println("R369: dropped session_command while off screen")
                    is dev.jellystructure.ravilo.ui.sessions.SessionCommandAction.ViaLink ->
                        if (musicLinked) RemoteControl.dispatch(action.command) else when (val c = action.command) {
                            RemoteCommand.Play -> castController.sender.play()
                            RemoteCommand.Pause -> castController.sender.pause()
                            RemoteCommand.Toggle -> if (castController.sender.status.value?.playing == true) castController.sender.pause() else castController.sender.play()
                            RemoteCommand.Stop -> castController.stopCasting()
                            RemoteCommand.Next -> castController.command("next")
                            is RemoteCommand.SeekTo -> castController.sender.seekTo(c.positionMs)
                            else -> Unit
                        }
                    // Review item 4c — dropped; the queue report below says where this player really is.
                    dev.jellystructure.ravilo.ui.sessions.SessionCommandAction.Stale -> println("R369: dropped a stale ${env.command.op}")
                    dev.jellystructure.ravilo.ui.sessions.SessionCommandAction.Ignore -> Unit
                }
            }
        }
        LaunchedEffect(Unit) {
            liveSessionDirectives.collect { (type, text) ->
                if (type == "session_detail") runCatching {
                    dev.jellystructure.shared.tv.RaviloWireJson.decodeFromString(dev.jellystructure.shared.tv.SessionDetailEnvelope.serializer(), text)
                }.getOrNull()?.let { dev.jellystructure.ravilo.ui.sessions.SessionRemote.onDetail(it) }
                // R370 (review item 8) — a session started on this device from another app: a film or an episode opens the
                // player as a `play_item` does (and only on screen, R293's gate); music plays its queue.
                if (type == "session_load") runCatching {
                    dev.jellystructure.shared.tv.RaviloWireJson.decodeFromString(dev.jellystructure.shared.tv.SessionLoadEnvelope.serializer(), text)
                }.getOrNull()?.let { env ->
                    val id = env.items.getOrNull(env.index) ?: env.items.firstOrNull() ?: return@let
                    // R380 (FR-R380-11, DEB-919) — one arm per kind this app advertises in `plays=`, and an `else` that
                    // refuses loudly: a kind with no arm here used to fall out of this `when` (a book did, on every TV),
                    // nothing played, nothing was said, and the server's watchdog ended the session `failed` 11 s later.
                    when (dev.jellystructure.ravilo.ui.sessions.sessionLoadArm(env.kind)) {
                        dev.jellystructure.ravilo.ui.sessions.SessionLoadArm.MUSIC -> if (env.tracks.isNotEmpty() && dev.jellystructure.ravilo.ui.music.MusicEngine.supported) with(dev.jellystructure.ravilo.ui.music.MusicCast) {
                            // Found with two sessions (2026-10-05): *Play on this Mac* for Stue while the Mac drove
                            // Gæsteværelse loaded the songs paused and sent the play to Gæsteværelse — nothing happened and
                            // Stue played on. The session moved HERE, so this app lets go of the other speaker (it keeps
                            // playing, as a relay's does) and plays on its own engine.
                            if (linked.value) { dev.jellystructure.ravilo.ui.seams.sessionLog("R372: a move here while linked to ${deviceName.value}: leaving it playing"); leaveRelay() }
                            dev.jellystructure.ravilo.ui.music.MusicEngine.loadPaused(env.tracks.map { it.toItem() }, env.index.coerceIn(0, env.tracks.lastIndex), env.startMs, null)
                            dev.jellystructure.ravilo.ui.music.MusicEngine.play()
                            // R380 (found live 2026-10-09) — *Playing from {device}* and Home stopping it, as for a Cast LOAD.
                            if (isTvPlatform) dev.jellystructure.ravilo.ui.seams.TvCastChannel.startServerMusic(env.senderName)
                            // R380 (FR-R380-3) — a TV shows what it now plays (it has no listening pages to show it in).
                            if (isTvPlatform && stack.lastOrNull() !is Dest.TvNowPlaying && acceptsRemoteCommand(onScreenNow, true))
                                push(Dest.TvNowPlaying(MultiTokenStore.getActive()?.displayName.orEmpty()))
                        } else dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportLoadRefused(env.sessionId, env.kind)
                        // FR-R380-11 — a book: the book's own controls (FR-R380-3, and ◀ ▶ as ∓30 s, FR-R380-4) come
                        // with the engine's book state, so this arm loads the book and the TV's Now playing follows.
                        // The place is the envelope's book time, or — an older server, or a start that named none —
                        // this viewer's own stored place, which is where the book's progress lives anyway (281).
                        dev.jellystructure.ravilo.ui.sessions.SessionLoadArm.BOOK -> {
                            val book = env.bookId?.takeIf { it.isNotBlank() } ?: id
                            val detail = if (dev.jellystructure.ravilo.ui.music.MusicEngine.supported)
                                runCatching { apiClient.getAudiobook(book) }.getOrNull() else null
                            if (detail == null) dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportLoadRefused(env.sessionId, env.kind)
                            else with(dev.jellystructure.ravilo.ui.music.MusicCast) {
                                // As the music arm does: the session moved HERE, so this app lets go of the speaker it
                                // was driving (it keeps playing) and plays on its own engine.
                                if (linked.value) { dev.jellystructure.ravilo.ui.seams.sessionLog("R380: a book moved here while linked to ${deviceName.value}: leaving it playing"); leaveRelay() }
                                val place = env.bookMs?.let { dev.jellystructure.ravilo.ui.music.BookMath.locate(detail, it) }
                                    ?: detail.position?.takeIf { !it.finished }?.let { it.part to it.positionMs }
                                    ?: (0 to 0L)
                                dev.jellystructure.ravilo.ui.music.MusicEngine.playBook(detail, place.first, place.second)
                                if (isTvPlatform) dev.jellystructure.ravilo.ui.seams.TvCastChannel.startServerMusic(env.senderName)
                                if (isTvPlatform && stack.lastOrNull() !is Dest.TvNowPlaying && acceptsRemoteCommand(onScreenNow, true))
                                    push(Dest.TvNowPlaying(MultiTokenStore.getActive()?.displayName.orEmpty()))
                            }
                        }
                        dev.jellystructure.ravilo.ui.sessions.SessionLoadArm.VIDEO -> if (acceptsRemoteCommand(onScreenNow, true)) {
                            // 309 (found live 2026-10-09) — a start from another app skips the detail page's speed test.
                            if (isTvPlatform) configScope.launch { apiClient.probe() }
                            // R370 (FR-R370-7, DEB-781) — the whole queue travels with the play, not just the entry
                            // being started: the hand-over is offered here and claimed by the player that opens below,
                            // and `next_id` on the push is the queue's next entry (absent when this IS the last one, so
                            // a genuine last item still gets the last-item card). The titles come from the session's own
                            // detail — the app resolves nothing itself.
                            dev.jellystructure.ravilo.ui.sessions.ServerQueueHandover.offer(
                                env.sessionId,
                                dev.jellystructure.ravilo.ui.sessions.handoverQueue(apiClient, env.sessionId, env.items.ifEmpty { listOf(id) }),
                            )
                            val next = dev.jellystructure.ravilo.ui.sessions.ServerQueueHandover.claim(id)
                            livePlayItem.emit(playItemForSessionLoad(env, id, next)) } else println("R370: dropped session_load while off screen")
                        // FR-R380-11 — a kind this app has no arm for: refused on the session, naming the kind, never
                        // dropped in silence. The advertised set and the handled set are held equal by a test.
                        null -> dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportLoadRefused(env.sessionId, env.kind)
                    }
                }
                // R370 (owner decision 1) — launch the receiver for someone else's session, then leave it playing.
                if (type == "cast_relay_load") runCatching {
                    dev.jellystructure.shared.tv.RaviloWireJson.decodeFromString(dev.jellystructure.shared.tv.CastRelayLoadEnvelope.serializer(), text)
                }.getOrNull()?.let { env ->
                    // R378 (FR-R378-3) — a TV relays with its own Cast v2 sender: its Cast SDK sees no device, and it never casts.
                    val tvRelay = dev.jellystructure.ravilo.ui.seams.platformTvCastRelay()
                    // The TV launches the server's receiver id — the one its discovery asked each device about. A debug build's
                    // development Cast app (R266, there for Cast Connect into the debug TV app) is unavailable on every speaker:
                    // found 2026-10-09, Soveværelse TV relaying to the Køkken hub, LAUNCH of the dev app → not launched.
                    val sent = tvRelay?.relay(env.castDeviceId, castAppId ?: castController.appId, env.load) ?: castController.relayLoad(env.castDeviceId, env.load)
                    if (!sent) println("R370: cannot relay to ${env.castDeviceId}")
                }
                // R370 (review item 11) — an open *Play on…* list reads its places again.
                if (type == "targets_changed") dev.jellystructure.ravilo.ui.sessions.PlayOnStore.changed()
            }
        }
        // R370 (owner decision 1) — the relay: once the route connects, the LOAD goes out; once the receiver has it,
        // this app leaves (the receiver joined the server with its own hand-off) and takes nothing back.
        LaunchedEffect(castController) {
            var leftoverJob: kotlinx.coroutines.Job? = null
            var rejoinJob: kotlinx.coroutines.Job? = null
            castController.sender.link.collect { link ->
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED) {
                    rejoinJob?.cancel(); rejoinJob = null
                    castController.connectedDeviceKey()?.let { castController.lastLinkedKey = it }
                }
                // R371 (found on the Pixel 9 Pro, 10:25:37) — a session that dropped right after a room op (Play services'
                // Cast provider died) while the receiver plays on: rejoin it, rather than leave it with no controller.
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE && rejoinJob?.isActive != true) {
                    // The group's leader, as the server names the session's place (the link's own name reads *Stue + 1* in a
                    // group), else the device the link was last on.
                    val key = castController.lastPlaceCastDeviceId ?: castController.lastLinkedKey
                    val since = castController.lastRoomOpAtMs?.let { kotlin.time.Clock.System.now().toEpochMilliseconds() - it }
                    // A station has no server session: its room op says it was playing (DEB-3253).
                    val live = castController.lastRoomOpOnRadio || dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.value.sessions.any { s ->
                        s.state != "ended" && (s.target.castDeviceId == key || s.rooms.any { it.castDeviceId == key })
                    }
                    val onRadio = castController.lastRoomOpOnRadio
                    if (dev.jellystructure.ravilo.ui.sessions.rejoinAfterDrop(since, castController.stoppedHere, key, live)) rejoinJob = launch {
                        castController.lastRoomOpAtMs = null
                        dev.jellystructure.ravilo.ui.seams.sessionLog("R371: the session dropped ${since} ms after a room op; looking for $key to rejoin")
                        val joined = kotlinx.coroutines.withTimeoutOrNull(dev.jellystructure.ravilo.ui.sessions.REJOIN_SEARCH_MS) {
                            while (!castController.rejoin(key!!)) kotlinx.coroutines.delay(500)
                            castController.sender.link.first { it == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED }
                            true
                        }
                        if (joined == null) { dev.jellystructure.ravilo.ui.seams.sessionLog("R371: $key not found in ${dev.jellystructure.ravilo.ui.sessions.REJOIN_SEARCH_MS / 1000} s; the speaker plays on without this app"); return@launch }
                        // R371 (found on the Pixel 9 Pro, 10:38:33) — the receiver may have closed with the session (a group that
                        // shrank before receivers carried their state across): if nothing plays there after the join, the
                        // music this device took back goes there again from its place — a move, not a loss.
                        val playing = kotlinx.coroutines.withTimeoutOrNull(4_000) {
                            castController.sender.status.first { (it?.music == true || it?.radio == true) && it.loaded && !it.ended }
                        }
                        if (playing == null) {
                            // DEB-3253 — a station that did not come back is tuned on the speaker again; a song goes from its place.
                            val sent = if (onRadio) dev.jellystructure.ravilo.ui.music.MusicCast.retuneLastRadio()
                                else dev.jellystructure.ravilo.ui.music.MusicCast.resumeOnDevice()
                            dev.jellystructure.ravilo.ui.seams.sessionLog("R371: rejoined $key with nothing playing; ${if (sent) "sending the music again from its place" else "nothing to send"}")
                        } else dev.jellystructure.ravilo.ui.seams.sessionLog("R371: rejoined $key; it plays on")
                    }
                }
                // R372 — a move's own LOAD: this app keeps the link (it is the mover).
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED) castController.moveLoaded()?.let { castController.sender.load(it) }
                // R371 — a relay joined for a room op: act now that the link is up.
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED) castController.roomOpReady()?.invoke()
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED) castController.relayLoaded()?.let { load ->
                    castController.sender.load(load)
                    launch {
                        kotlinx.coroutines.withTimeoutOrNull(15_000) { castController.sender.status.first { dev.jellystructure.ravilo.ui.seams.relayLanded(it, load) } }
                        dev.jellystructure.ravilo.ui.music.MusicCast.leaveRelay()
                    }
                }
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE) { dev.jellystructure.ravilo.ui.music.MusicCast.relaying = false; castController.gatewaySessionId = null }
                dev.jellystructure.ravilo.ui.seams.sessionLog("cast link $link (on ${castController.connectedDeviceKey()})")
                // R371 (found with the speakers) — the Cast session ended and stayed ended (not a switch to another device):
                // a routing session the platform still holds to the speaker is released, or it kept the route alive and the
                // speaker came up with Google's Default Media Receiver.
                leftoverJob?.cancel()
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.CONNECTED) castController.stoppedHere = false
                if (link == dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE) leftoverJob = launch {
                    kotlinx.coroutines.delay(3_000)
                    if (castController.sender.link.value != dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE || !castController.stoppedHere) return@launch
                    castController.stoppedHere = false
                    val released = dev.jellystructure.ravilo.ui.seams.platformGroupController()?.releaseLeftover().orEmpty()
                    if (released.isNotEmpty()) dev.jellystructure.ravilo.ui.seams.sessionLog("R371: released leftover routing sessions: ${released.joinToString(" · ")}")
                }
            }
        }
        // R370 (owner decision 1) — an Android or desktop app says which Cast devices it sees, so the server can relay.
        LaunchedEffect(castController) {
            // R378 (FR-R378-2) — a TV reports what its own discovery finds (its Cast SDK's routes are always empty).
            val tvRelay = dev.jellystructure.ravilo.ui.seams.platformTvCastRelay()
            if (tvRelay != null) tvRelay.seen.collect { dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportCastDevices(it) }
            else if (dev.jellystructure.ravilo.ui.hasCastSdk) castController.routes.collect { routes ->
                dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportCastDevices(dev.jellystructure.ravilo.ui.sessions.castSeenOf(routes))
            }
        }
        // R378 (FR-R378-1) — and looks for Cast devices only while it is on screen (R293) and the server names a receiver app.
        LaunchedEffect(appOnScreen, castAppId) { dev.jellystructure.ravilo.ui.seams.platformTvCastRelay()?.discover(castAppId, appOnScreen) }
        // DEB-8494 (FR-12) — a TV offers a film's sound on a speaker only where the server announced it (`/api/health` features), read once the config has said the server is there.
        LaunchedEffect(apiClient, castAppId) {
            if (isTvPlatform && castAppId != null) dev.jellystructure.ravilo.ui.seams.TvSpeakerSound.setCapable(
                dev.jellystructure.shared.tv.SERVER_FEATURE_SPEAKER_SOUND in apiClient.serverFeatures())
        }
        // DEB-10059 (FR-1, FR-3) — the TV shows Night sound, and sends it, only where the server announced `night_sound`: read once the config has
        // answered (the server is there), and again for another server.
        LaunchedEffect(apiClient, configAnswered) {
            if (isTvPlatform && configAnswered) dev.jellystructure.ravilo.ui.screens.NightSound.setServed(
                dev.jellystructure.shared.tv.SERVER_FEATURE_NIGHT_SOUND in apiClient.serverFeatures())
        }
        // R371 (review item 5) — while this app holds a music cast, the group's rooms and their levels, on change (polled:
        // MediaRouter2 says nothing when a member's level moves on the speaker itself).
        LaunchedEffect(Unit) {
            val g = dev.jellystructure.ravilo.ui.seams.platformGroupController() ?: return@LaunchedEffect
            // R371 (found on the Pixel 9 Pro, 10:24) — a room gone is reported only when two reads agree (a route
            // republish showed the leader alone for a moment), and a room that left waits before it is added again.
            val debounce = dev.jellystructure.ravilo.ui.sessions.MembershipDebounce()
            while (true) {
                kotlinx.coroutines.delay(3_000)
                // DEB-8494 (FR-10) — a gateway for a film's sound reports its group's rooms as music's holder does, by session.
                val gateway = castController.gatewaySessionId.takeIf { !dev.jellystructure.ravilo.ui.music.MusicCast.linked.value }
                if (gateway == null && !dev.jellystructure.ravilo.ui.music.MusicCast.linked.value) { debounce.reset(); continue }
                val item = if (gateway != null) "" else dev.jellystructure.ravilo.ui.music.MusicCast.status.value?.itemId ?: continue
                val members = debounce.next(runCatching { g.members() }.getOrDefault(emptyList())) ?: continue
                val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                debounce.lastLeft.forEach { dev.jellystructure.ravilo.ui.sessions.RoomCooldowns.left(it, now) }
                dev.jellystructure.ravilo.ui.seams.sessionLog("R371: rooms ${members.joinToString { it.name }}${if (debounce.lastLeft.isNotEmpty()) " (left: ${debounce.lastLeft.joinToString()})" else ""}")
                // R371 — and which speakers can join, so *Add a speaker…* offers only those.
                dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportMembers(dev.jellystructure.shared.tv.SessionMembersReport(item, members,
                    runCatching { g.selectable() }.getOrNull(), sessionId = gateway))
            }
        }
        // R369 (dev review item 5) — this phone or computer's music queue, to the server on change only (ids).
        LaunchedEffect(Unit) {
            var last: dev.jellystructure.ravilo.ui.sessions.QueueKey? = null
            dev.jellystructure.ravilo.ui.music.MusicEngine.state.collect { st ->
                val cur = st.current ?: return@collect
                if (dev.jellystructure.ravilo.ui.music.MusicCast.linked.value || st.book != null) return@collect
                val ids = st.queue.map { it.id }
                // DEB-6646 (FR-14) — what the queue came from, worded as this app's own remote words it (and absent where it draws no line).
                val from = st.context?.let { c -> if (c.kind == "played" || c.label.isNotBlank()) dev.jellystructure.ravilo.ui.music.contextLabelIn(c, lang) else null }
                val key = dev.jellystructure.ravilo.ui.sessions.QueueKey(ids, st.index, st.shuffle, st.repeat.name.lowercase(), from)
                if (key == last) return@collect
                last = key
                dev.jellystructure.ravilo.ui.sessions.SessionRemote.reportQueue(dev.jellystructure.shared.tv.SessionQueueReport(
                    itemId = cur.id, queue = ids, queueRev = dev.jellystructure.ravilo.ui.sessions.queueRevOf(ids), queueIndex = st.index,
                    shuffle = st.shuffle, repeat = st.repeat.name.lowercase(), playingFrom = from,
                ))
            }
        }
        // R370 (FR-R370-4) — Play pressed while the same kind plays for this viewer elsewhere asks first, every time.
        var sameKindAsk by remember { mutableStateOf<dev.jellystructure.ravilo.ui.sessions.SameKindAsk?>(null) }
        fun playOrAsk(
            kind: String, itemId: String, title: String,
            kicker: String? = null, artUrl: String? = null, facts: dev.jellystructure.shared.tv.CastCardFacts = dev.jellystructure.shared.tv.CastCardFacts(),   // DEB-8622 (FR-5) — what *Play there* names on the card
            here: () -> Unit,
        ) {
            val other = dev.jellystructure.ravilo.ui.sessions.sameKindAskFor(dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.value.sessions, kind, isTvPlatform)
            if (other == null || castController.connectedForVideo) here()
            else sameKindAsk = dev.jellystructure.ravilo.ui.sessions.SameKindAsk(other, kind, itemId, title, kicker, artUrl, facts, here)
        }
        fun playThere(a: dev.jellystructure.ravilo.ui.sessions.SameKindAsk) {
            sameKindAsk = null
            dev.jellystructure.ravilo.ui.sessions.PlayOnStore.start(dev.jellystructure.ravilo.ui.sessions.sameKindStartRequest(a), onStarted = { r ->
                val castId = r.castDeviceId
                val sid = r.session?.id
                if (r.loadHere && castId != null && sid != null) castController.startLoad(castId, sid, a.itemId, a.title, a.kicker, a.artUrl, null, lang, a.facts)
                r.session?.let { s -> push(Dest.Remote(destDisplayName(stack.lastOrNull()), s.id)) }
            }, onRefused = { reason -> a.playHere(); dev.jellystructure.ravilo.ui.music.playOnRefusedToast(reason, a.elsewhere.target.name, lang, playingHere = true) })
        }

        /** R369 — the remote's extra parts; R371 (volume) and R372 (Move to…, Play here) fill them. */
        @Composable fun sessionRemoteExtras(): dev.jellystructure.ravilo.ui.remote.RemoteExtras = dev.jellystructure.ravilo.ui.remote.RemoteExtras(
            // R371 — and removing the group's first room moves the session to the next one (a Cast device this app sees is
            // its own LOAD, as *Move to…*).
            volume = { d ->
                dev.jellystructure.ravilo.ui.sessions.SessionVolumePanel(d) { castId ->
                    dev.jellystructure.ravilo.ui.sessions.SessionRemote.move(d.session.id, "cast:$castId") { cid, startMs ->
                        castController.moveLoad(cid, d.session.id, dev.jellystructure.ravilo.ui.sessions.SessionRemote.detail.value, startMs, lang)
                    }
                }
            },
            // R372 (FR-R372-2) — *Move to…*: through the server; a Cast device this app sees is its own LOAD.
            onMoveTo = { s, t ->
                dev.jellystructure.ravilo.ui.sessions.SessionRemote.move(s.id, if (t.here) "here" else t.id) { castId, startMs ->
                    castController.moveLoad(castId, s.id, dev.jellystructure.ravilo.ui.sessions.SessionRemote.detail.value, startMs, lang)
                }
            },
            // R372 (FR-R372-3, review item 3) — *Play here*: music this app casts comes back by R353's hand-back; anything
            // else is a move to this device.
            onPlayHere = { s ->
                if (s.kind == "music" && dev.jellystructure.ravilo.ui.music.MusicCast.linked.value && s.target.name == dev.jellystructure.ravilo.ui.music.MusicCast.deviceName.value)
                    dev.jellystructure.ravilo.ui.music.MusicCast.playHere()
                else dev.jellystructure.ravilo.ui.sessions.SessionRemote.move(s.id, "here")
                pop()
            },
            scrubSheet = { p, n -> apiClient.previewSheet(p.url, n) },   // DEB-8865 (DEB-8849 FR-6)
            playHereLabel = str(when { dev.jellystructure.ravilo.ui.isMacPlatform -> "cast.play_here_mac"; dev.jellystructure.ravilo.ui.isDesktopPlatform -> "cast.play_here_desk"; else -> "cast.play_here" }),
            openCastSheet = { castController.openSheet() },
            // DEB-2225 (FR-3) — a song's ♥, ⋯, album and artist, and a book's page and author, open from the remote as they did from Playing.
            music = dev.jellystructure.ravilo.ui.remote.MusicExtras(
                api = apiClient,
                books = bookStore,
                onOpenAlbum = { id -> push(Dest.AlbumDetail(id, destDisplayName(stack.lastOrNull()))) },
                onOpenArtist = { id -> push(Dest.ArtistDetail(id, destDisplayName(stack.lastOrNull()))) },
                onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) },
                onPlaceTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it, queueOps = false) },
                onFavorite = { t, fav -> setMusicFavorite(t, fav) },
                onOpenBook = { id -> push(Dest.AudiobookDetail(id, destDisplayName(stack.lastOrNull()))) },
                onOpenBookAuthor = { id -> push(Dest.AudiobookAuthor(id, destDisplayName(stack.lastOrNull()))) },
            ),
        )
        // R369 — a *Playing everywhere* row or the bar opens the session's remote; ⏯ and next go through the server
        // unless the session plays here.
        SideEffect {
            castController.openSession = { s ->
                val name = destDisplayName(stack.lastOrNull())
                when {
                    // This device's own playback: its own player is the remote.
                    s.here && (s.kind == "music" || s.kind == "audiobook") -> push(Dest.MusicPlaying(name))
                    s.here -> Unit
                    // FR-1 — one remote for the playback, whether this app holds a link to its place or not.
                    else -> push(Dest.Remote(name, s.id))
                }
            }
            castController.sessionPlayPause = { s ->
                if (s.here) RemoteControl.dispatch(RemoteCommand.Toggle)
                else dev.jellystructure.ravilo.ui.sessions.SessionRemote.command(s.id, dev.jellystructure.shared.tv.SessionCommandRequest(op = if (s.state == "playing") "pause" else "play"))
            }
            castController.sessionNext = { s ->
                if (s.here) RemoteControl.dispatch(RemoteCommand.Next)
                else dev.jellystructure.ravilo.ui.sessions.SessionRemote.command(s.id, dev.jellystructure.shared.tv.SessionCommandRequest(op = "next"))
            }
            // DEB-2667 (one-remote FR-7) — the capsule's Stop does what the remote's does: this app's own link ends its cast, the server ends the rest.
            castController.sessionStop = { s ->
                val linked = castController.sender.link.value != dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE
                when {
                    s.here -> RemoteControl.dispatch(RemoteCommand.Stop)
                    linked && dev.jellystructure.ravilo.ui.remote.holdsLinkTo(s, castController.sender.deviceName.value) -> castController.stopCasting()
                    else -> dev.jellystructure.ravilo.ui.sessions.SessionRemote.command(s.id, dev.jellystructure.shared.tv.SessionCommandRequest(op = "stop"))
                }
            }
        }
        // DEB-9325 (one-remote FR-6) — a move onto a place the server drives, picked on the Playing tab, opens that session's remote.
        LaunchedEffect(Unit) {
            dev.jellystructure.ravilo.ui.sessions.SessionRemote.moved.collect { id ->
                val top = stack.lastOrNull()
                if (top is Dest.MusicPlaying) push(Dest.Remote(destDisplayName(top), id))
            }
        }
        // R324 — the music bridge reads the one controller; the screens read MusicPlayback, which follows the link.
        LaunchedEffect(castController) { dev.jellystructure.ravilo.ui.music.MusicCast.bind(castController) }
        // R356 (FR-R356-6) — back on screen with a cast connected: the sender asks the receiver where it is, and rejoins
        // it if nothing answers (a frozen app's Cast connection may have been dropped by Play services).
        LaunchedEffect(castController, appOnScreen) { if (appOnScreen) castController.sender.onAppForeground() }
        // R265 (FR-R265-1) — the CAPABILITY: something can be cast to from this server or platform. R360: this alone no
        // longer shows a glyph (rememberCastIconShown decides, from the list); the reconnect, the mini bar, the connecting
        // bar and the player hand-off stay keyed on it, because a session can exist while the list is empty.
        val airplayAvailable by (platformAirPlay?.available ?: remember { MutableStateFlow(false) }).collectAsState()
        val castActive = if (castAppId != null || screensEnabled || airplayAvailable) castController else null
        // DEB-11525 (DEB-11501 FR-10) — an extra plays in the normal player (or on the connected TV), as a film does: no segments, no next, no after-film page,
        // and its title's name as the context line. [titleId] is the title's own remembered-tracks bucket; the title's own played state is never touched.
        fun playExtra(extra: dev.jellystructure.shared.tv.TvExtra, titleId: String, titleName: String, posterUrl: String?, displayName: String) {
            val art = resolveCastArt(apiClient.baseUrl, extra.imageUrl ?: posterUrl)
            val facts = dev.jellystructure.shared.tv.CastCardFacts(posterUrl = posterUrl)
            playOrAsk("film", extra.id, extra.title, kicker = titleName, artUrl = art, facts = facts) {
                if (castActive?.connectedForVideo == true) {
                    castActive.cast(itemId = extra.id, title = extra.title, kicker = titleName, artUrl = art, positionMs = null, lang = lang, facts = facts)
                    push(Dest.Remote(displayName))
                } else push(Dest.Player(
                    extra.id, extra.title, kicker = titleName, displayName = displayName, seriesId = titleId, posterUrl = extra.imageUrl ?: posterUrl,
                    nothingFollows = true, extraOf = titleName,
                ))
            }
        }
        // R265 (FR-R265-7) — reconnect is a list, not a session: on app start and on every return to the
        // screen, the server's device list decides. A screen playing something THIS viewer started ⇒
        // link to it, and the mini bar shows its live position; none ⇒ nothing at all (R245's silent
        // outcome). Never while a Chromecast or a screen is already linked — that one stands.
        LaunchedEffect(castActive, screensEnabled, activeUserId, appOnScreen) {
            val c = castActive ?: return@LaunchedEffect
            val me = activeUserId ?: return@LaunchedEffect
            if (!screensEnabled || !appOnScreen || c.sender.link.value != dev.jellystructure.ravilo.ui.seams.CastLinkState.NONE) return@LaunchedEffect
            c.screenDevices().firstOrNull { d -> reconnectsTo(d, me) }?.let { d -> c.joinScreen(d) }
        }
        // FR-R267-8 — whether the cast mini bar is floating over [d] right now: the mini bar's own
        // visibility rule, on the same screens it is drawn over (the overlay below).
        val castLinkNow by castController.sender.link.collectAsState()
        val castStatusNow by castController.sender.status.collectAsState()
        val castDeviceNow by castController.sender.deviceName.collectAsState()
        fun miniBarOver(d: Dest) = castActive != null && d !is Dest.Player && d !is Dest.LiveTv && d !is Dest.Remote &&
            castMiniBarVisible(castLinkNow, castStatusNow)
        val currentDisplayNameForCast = destDisplayName(dest)
        val appsReachable = remember(dest, windowInfo.isWindowFocused) { dev.jellystructure.ravilo.ui.apps.TvApps.reachable() }
        // R245 (FR-R245-4) / R265 (FR-R265-6) — the in-player hand-off, for a screen exactly as for a
        // Chromecast: CastController.cast() posts straight to a linked screen (no hand-off code) and only
        // mints one when the Chromecast is the side that connected, so the hand-off needs no gate beyond
        // "something can be cast to" (R265's first build gated it on castAppId, leaving a screen-only
        // household with no way to move a playing title to the TV).
        // R267 (FR-R267-5) — the bottom bar's one action, lifted so the phone top bar's brand (DEB-6526, FR-2, FR-5) runs the same branch.
        val onBottomItem: (BottomNavItem) -> Unit = { item ->
                // FR-R278-3 — "already here" is THIS DESTINATION being that page, never
                // "this page belongs to that section": otherwise tapping Discover from a list
                // opened out of Discover would count as a re-tap and do nothing.
                val alreadyHere = item == bottomItemOf(dest)
                // DEB-2686 (FR-3) — a tap on any other item breaks the pair.
                if (item != BottomNavItem.PROFILE) profileTapGate.reset()
                when (item) {
                    // FR-R267-5d — Profile is a menu, not a page, and never takes the pill:
                    // nothing about WHICH PAGE YOU ARE ON has changed when you open it.
                    // Re-tapping while it is open closes it, as tapping the scrim does.
                    // R304 (FR-R304-1) — Profile is a PAGE on a phone (R267 FR-R267-5d superseded):
                    // it takes the pill, and a re-tap scrolls it to the top like the other four.
                    // DEB-2686 (FR-1..FR-5) — the second of two close taps switches the listening mode and
                    // does nothing else (no scroll); every other tap runs today's branch at once (FR-2).
                    BottomNavItem.PROFILE ->
                        if (modeSwitchOffered && profileTapGate.tap(profileTapClock.elapsedNow().inWholeMilliseconds)) switchListeningMode(!musicMode)
                        else if (alreadyHere) reselectTick++
                        else resetTo(Dest.Profile(destDisplayName(dest)))
                    // FR-R267-9 — a re-tap scrolls the page to its top (OnReselect in each
                    // page's branch below); it never rebuilds the page or reloads it.
                    BottomNavItem.HOME ->
                        if (alreadyHere) reselectTick++
                        else resetTo(Dest.Home(destDisplayName(dest)))
                    // R321 (FR-R321-4) — music mode's four. Listen scrolls to top on a re-tap; Browse raises
                    // the keyboard on a re-tap (never on arrival); Playing and Queue do nothing.
                    BottomNavItem.LISTEN ->
                        if (alreadyHere) reselectTick++
                        else resetTo(Dest.MusicListen(destDisplayName(dest)))
                    BottomNavItem.BROWSE ->
                        if (alreadyHere && dest is Dest.MusicBrowse) replaceTop(dest.copy(focusInput = true))
                        else resetTo(Dest.MusicBrowse(destDisplayName(dest)))
                    BottomNavItem.PLAYING -> if (!alreadyHere) resetTo(Dest.MusicPlaying(destDisplayName(dest)))
                    BottomNavItem.QUEUE -> if (!alreadyHere) resetTo(Dest.MusicQueue(destDisplayName(dest)))
                    // FR-R267-5b — Movies and Series are one page on a phone. This is a
                    // presentation change, not a new screen: Dest.Browse is already one screen
                    // with a type parameter, so Library is that screen with its parameter
                    // exposed as a control instead of as two nav items.
                    // FR-R278-3 — resetTo, not replaceTop: from a pushed page, replacing the
                    // top would leave the section it came from underneath ([Discover, Search]),
                    // and Back would then return there instead of following R275's ladder. On
                    // one of the four pages the stack is already size 1, so the two are the
                    // same act.
                    // FR-R267-9 — a re-tap keeps the type: a viewer who filtered to Series and
                    // scrolled down wants the top of Series.
                    BottomNavItem.LIBRARY ->
                        if (alreadyHere) reselectTick++
                        else resetTo(Dest.Browse(BrowseKind.ALL, destDisplayName(dest)))
                    // FR-R267-5a — search is a PAGE on a phone, not the TV's right-cluster
                    // magnifier: a phone has a keyboard and a thumb, so it is one of the
                    // places a viewer goes.
                    // R277 (FR-R277-2) — re-tapping Search while on Search raises the
                    // keyboard, which is the one thing the bar's own item could not do (this
                    // was `if (!alreadyHere)`, i.e. a no-op). The flag is carried on the Dest
                    // and consumed by the screen, so it works on every tap and not just the
                    // first.
                    BottomNavItem.SEARCH ->
                        resetTo(Dest.Search(destDisplayName(dest), focusInput = alreadyHere))
                    // FR-R267-9 — re-tapping Discover returns to the FIRST AVAILABLE segment,
                    // written that way (not "Networks") so this and R268's declared order
                    // cannot disagree. This replaces R170's step-to-the-next-segment on the
                    // phone only; R170 stands on the TV, where the nav item is reached by
                    // D-pad and stepping is the cheaper gesture.
                    // The tick also scrolls the segment's content to its top: when the viewer
                    // is already on the first segment the destination does not change at all.
                    BottomNavItem.DISCOVER -> {
                        if (alreadyHere) reselectTick++
                        resetTo(Dest.Discover(
                            destDisplayName(dest),
                            defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty),
                        ))
                    }
                }
        }
        CompositionLocalProvider(dev.jellystructure.ravilo.ui.components.LocalMusicMode provides inMusic,
            // DEB-6526 (FR-2, FR-5) — a phone's brand is the bar's Home, or Listen in music mode; the brand never switches the mode.
            dev.jellystructure.ravilo.ui.components.LocalBrandHome provides (if (handset) { -> onBottomItem(if (inMusic) BottomNavItem.LISTEN else BottomNavItem.HOME) } else null), LocalCast provides castActive,
            // R380 (FR-R380-6) — the TV app bar's now-playing pill opens Now playing.
            dev.jellystructure.ravilo.ui.downloads.LocalDownloads provides (if (downloadsEnabled) downloadsController else null),
            dev.jellystructure.ravilo.ui.downloads.LocalDownloadsOff provides (downloadsOff && downloadsController != null),   // DEB-10206
            dev.jellystructure.ravilo.ui.downloads.LocalDownloadedIds provides downloadedIdSet,   // DEB-4071 (FR-8)
            // DEB-4912 (FR-10/FR-12) — Apps: a TV with the hook on. Read on each page and each time the window regains focus, because the
            // viewer may have switched the hook in Android's settings in between. Not offered on Apps itself.
            // DEB-9899 — this and Now playing below read the page on top when they run, and do not close over `dest`: these
            // locals are static, so a lambda that was new on every navigation recomposed everything under this provider —
            // the whole of the page that was leaving — in the first frame of every open and every Back.
            dev.jellystructure.ravilo.ui.components.LocalOpenApps provides (if (appsReachable && dest !is Dest.Apps) { ->
                val top = stack.last()
                push(Dest.Apps(destDisplayName(top), signedOut = top is Dest.Login || top is Dest.ProfilePicker))
            } else null),
            // DEB-3984 (FR-12/13), DEB-4273 — Home's closing Surprise me button: a TV, on a server that sends `surprise_me`.
            dev.jellystructure.ravilo.ui.components.LocalSurpriseMe provides (if (isTvPlatform && surpriseMe) { -> askSurprise(emptyList(), replace = false) } else null),
            dev.jellystructure.ravilo.ui.music.LocalOpenTvNowPlaying provides (if (isTvPlatform) { -> if (stack.last() !is Dest.TvNowPlaying) push(Dest.TvNowPlaying(MultiTokenStore.getActive()?.displayName.orEmpty())) } else null),
            LocalCastHandoff provides (if (castActive != null && dest is Dest.Player) { pos: Long ->
            val d = dest as Dest.Player
            // R343 (FR-R343-8, dev review item 14) — a shuffled player hands over the REST of its plan (this entry
            // first), not the season rail; Start over rides along while this session carries it.
            val rest = d.shufflePlan?.drop(d.shuffleAt)
            val queue = castQueueFor(d.episodes, d.currentEpIndex, d.nothingFollows, d.posterUrl)   // DEB-2939 (FR-14)
            val here = d.episodes?.getOrNull(d.currentEpIndex)
            castActive.cast(
                itemId = d.itemId, title = d.title, kicker = d.kicker,
                // DEB-8622 (FR-4) — a film has no episode still: its own backdrop is the picture.
                artUrl = resolveCastArt(apiClient.baseUrl, castArtFor(d.backdropUrl.takeIf { d.isFilm }, here?.stillUrls?.firstOrNull { it != null })),
                positionMs = pos,
                episodes = if (rest != null) castShuffle(rest) else queue.first,
                currentIndex = if (rest != null) 0 else queue.second, lang = lang,
                episodesShuffled = rest != null, startOver = d.startOver,
                facts = if (d.isFilm) dev.jellystructure.shared.tv.CastCardFacts(year = d.year, posterUrl = d.posterUrl)
                    else dev.jellystructure.ravilo.ui.components.castFactsOf(here, d.seriesName, d.posterUrl),   // DEB-8622 (FR-5)
            )
            replaceTop(Dest.Remote(d.displayName))
        } else null),
            LocalBackToTop provides backToTop,
            LocalLiveConfig provides liveConfig, LocalLiveAcquisition provides liveAcquisition, LocalServerMessages provides liveServerMessages, LocalTileScale provides tileScale, LocalGridColumns provides gridColumns, LocalPortraitGridColumns provides portraitGridColumns, LocalCompact provides compact, LocalHandset provides handset, dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily provides family, dev.jellystructure.ravilo.ui.theme.LocalWindowWidth provides windowWidth, dev.jellystructure.ravilo.ui.focus.LocalFocusVisible provides dev.jellystructure.ravilo.ui.focus.focusVisibleFor(isDesktopPlatform, isWebPlatform, handset, deskKeyboardNav), dev.jellystructure.ravilo.ui.theme.LocalReducedMotion provides reducedMotion, dev.jellystructure.ravilo.ui.components.LocalShimmerOnScreen provides appOnScreen, LocalPortrait provides portrait, LocalServerBaseUrl provides apiClient.baseUrl, LocalUserAvatarUrl provides activeAvatarUrl, LocalUserProfile provides UserProfile(activeUserId ?: "", activeDisplayName ?: ""),
            LocalReauthRequired provides {
                signedOutNotice = null   // DEB-1933 — this is the 401 route, not the event's
                configScope.launch {
                    signOutActiveSession(apiClient)
                    resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker)
                }
            }) {
        // Bug fix: the block below only catches Key.Back as a Compose KeyEvent, which a TV remote's
        // physical back key genuinely sends but Android's system back gesture/button does NOT under
        // gesture navigation — it's intercepted by OnBackPressedDispatcher before Compose ever sees a
        // KeyEvent. Confirmed live on the Pixel 9: back did nothing on any screen without its own
        // on-screen back affordance. This bridges the platform's real back action into the same pop().
        //
        // Bug fix: back at the true root (Home, nothing left to pop) used to fall through to the
        // platform's own default — measured (R260) to finish the Activity outright, not background it —
        // leaving the app closed in a way that reads as a crash rather than an intentional exit. Only
        // Home gets this treatment (not e.g. Login/ProfilePicker, which stay on the platform default) —
        // see rememberExitAction's doc comment.
        val exitApp = rememberExitAction()
        val atHomeRoot = stack.size == 1 && (stack.last() is Dest.Home || stack.last() is Dest.MusicListen)
        // Bug fix (live-tested on soveværelse TV): the Player/LiveTv screens own a deliberate two-step
        // Back (chrome visible -> hide it; chrome already hidden -> exit, PlayerScreen.kt's onBack doc
        // comment at R112). Both PlatformBackHandler here AND this root onKeyEvent block used to run
        // UNCONDITIONALLY regardless of which screen was on top, racing the player's own onBack for the
        // exact same physical Back press. Confirmed live: with the player's chrome visibly on screen, one
        // Back press exited straight to the previous screen instead of just hiding the chrome first --
        // this root-level pop() was winning the race and skipping the player's hide-first step entirely.
        // Excluding Player/LiveTv here lets their own dpadFocusable onBack be the single source of truth
        // for what Back does while one of them is on screen.
        // DEB-6411 — this (and the key-only Back below) works on Android 16 only because the TV activity opts out
        // of predictive back in the manifest (android:enableOnBackInvokedCallback="false"); without it the
        // remote's Back goes to the dispatcher, where the player registers nothing, and the app closes.
        val ownsItsOwnBack = dest is Dest.Player || dest is Dest.LiveTv
        // Bug fix: profileMenuOpen is local overlay state, not part of `stack`, so it was invisible to
        // both this handler and the raw KeyEvent block below. On TV the physical remote's Back key
        // reaches ProfileMenu's own dpadFocusable onKeyEvent first (topmost focusable wins) and closes
        // it — but Android's system back gesture/button never surfaces as a Compose KeyEvent (same gap
        // documented above for screens without their own back affordance) and instead skips straight to
        // this dispatcher-level handler, which had no idea the menu was open and either popped the
        // screen underneath it or exited the app while the menu stayed on screen. Reported live on
        // mobile as "can't be closed." Checking profileMenuOpen first here — and consuming it — fixes
        // both the gesture-back and physical-back-with-a-non-KeyEvent-dispatch cases in one place.
        // R275 — the four bottom-bar pages all arrive by replaceTop, so the stack is size 1 on every one
        // of them: on Library, Search and Discover this handler was not even enabled, the platform
        // default ran, and Back closed the app (R260 measured that default as an outright Activity
        // finish). FR-R275-2 gives them Home instead, scoped by the same bottomItemOf() the bar is drawn
        // from so the two cannot drift — and NOT extended to Login/ProfilePicker, which have no Home to
        // go to and keep the platform default per rememberExitAction's doc comment.
        // DEB-9987 (seven-small-tv-papercuts FR-14) — and on the TV layout a tab page alone on the stack goes Home too, where
        // Android used to finish the app. A tab press leaves Home under the tab, so this is the stack a reset or a restore
        // left; R275's handset rule is unchanged.
        val tvBackGoesHome = family == dev.jellystructure.ravilo.ui.theme.LayoutFamily.TV && stack.size == 1 && isTvTabPage(dest)
        val backGoesHome = (handset && bottomItemOf(dest) != null && dest !is Dest.Home && dest !is Dest.MusicListen) || tvBackGoesHome
        PlatformBackHandler(enabled = !ownsItsOwnBack && (profileMenuOpen || trackSheet != null || stack.size > 1 || backGoesHome || atHomeRoot || dest is Dest.TvNowPlaying)) {
            // FR-R275-4 — one order, stated once, first match wins. backToTop sits above the stack: a
            // scrolled pushed screen goes to its top before it pops, exactly as it does on the TV.
            when {
                profileMenuOpen -> { profileMenuOpen = false; avatarReturn.waitOn(stack.last()) }   // DEB-4278
                trackSheet != null -> trackSheet = null   // R322 — Back with the ⋯ sheet up closes the sheet
                dev.jellystructure.ravilo.ui.music.PlaylistEditBack.consume() -> Unit   // DEB-2254 (FR-10) — Back leaves a playlist's edit mode
                backToTop.consumeBack() -> Unit
                dest is Dest.TvNowPlaying -> hideTvNowPlaying()   // R380 — hide, never leave the app
                stack.size > 1 -> if (!isTvPlatform || backGate.accept("dispatcher")) pop()   // DEB-6771
                // R321 — Listen is music mode's Home. DEB-9987 (FR-14) — gated on the TV as a pop is, so the other entrance's
                // echo of this press does not reach Home's root below and leave the app.
                backGoesHome -> if (!isTvPlatform || backGate.accept("dispatcher")) resetTo(homeDest(destDisplayName(dest)))
                // DEB-4910 (FR-3/FR-4) — with the hook acting, leaving would only bring it back: Back at the top of Home does nothing.
                atHomeRoot -> if ((!isTvPlatform || backGate.accept("dispatcher")) && backAtHomeRootLeavesApp(HomeHook.active())) exitApp()
            }
        }
        // R261 (FR-R261-3/5, dev review item 4) — safe-area padding used to be applied here, wrapping
        // every destination including the player. It now lives per-destination inside AnimatedContent's
        // content lambda below (none for the two playing destinations; safeAreaPadding(), not plain
        // safeDrawing, for everything else) plus explicitly on the profile menu and FPS overlays, which
        // are this root Box's other children.
        // R337 (FR-R337-5) — the Mac's traffic lights go where the layout has room for them: inside the sidebar's or the
        // rail's glass, in the phone layout's 32 dp strip, and in the toolbar's own band where there is no sidebar.
        if (isMacPlatform) {
            val lights = when {
                handset -> 18f to 16f
                deskNavShows(dest) && deskMedium -> 26f to 29f
                deskNavShows(dest) -> 29f to 29f
                dest is Dest.Player || dest is Dest.LiveTv -> 24f to 34f   // beside the player's Back, in its 68 dp bar
                else -> 24f to 26f
            }
            LaunchedEffect(lights) { dev.jellystructure.ravilo.ui.seams.placeWindowControls(lights.first, lights.second) }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                // R337 — a computer's window is the page's colour edge to edge: the sidebar's glass and the toolbar sit on it.
                .then(if (isDesktopPlatform) Modifier.background(RaviloTheme.colors.background) else Modifier)
                // R350 (FR-R350-17) — keys turn the ring on; a pointer that really moves or presses turns it off.
                .then(if (isDesktopPlatform || isWebPlatform) Modifier.keyboardMode(deskKeyboard) else Modifier)
                // R350 (FR-R350-11/19) — an arrow no focused element consumed moves focus, as the D-pad does on a TV.
                .arrowKeysMoveFocus(arrowKeysMoveFocusFor(isDesktopPlatform, isWebPlatform, handset))
                .onKeyEvent { ev ->
                    when {
                        ev.type != KeyEventType.KeyDown -> false
                        ev.key == Key.F5 -> { fpsOverlay = !fpsOverlay; true }  // R94 debug toggle
                        ownsItsOwnBack -> false
                        // FR-R337-8 — Esc closes the queue while it lies over the content.
                        ev.key == Key.Escape && desktop && queueOpen && !deskLarge -> { queueOpen = false; true }
                        (ev.key == Key.Back || ev.key == Key.Escape || ev.key == Key.Backspace) && dest is Dest.TvNowPlaying ->
                            { hideTvNowPlaying(); true }
                        (ev.key == Key.Back || ev.key == Key.Escape || ev.key == Key.Backspace) && stack.size > 1 ->
                            { if (!isTvPlatform || backGate.accept("key")) pop(); true }   // DEB-6771
                        // DEB-9987 (FR-14) — a tab page alone on the TV layout's stack goes Home, gated as the handler above.
                        (ev.key == Key.Back || ev.key == Key.Escape || ev.key == Key.Backspace) && tvBackGoesHome ->
                            { if (!isTvPlatform || backGate.accept("key")) resetTo(homeDest(destDisplayName(dest))); true }
                        // Bug fix: same root-exit treatment as PlatformBackHandler above, for the TV
                        // remote's physical Back key (a real Compose KeyEvent, handled here rather than
                        // through PlatformBackHandler's system-gesture bridge).
                        (ev.key == Key.Back || ev.key == Key.Escape || ev.key == Key.Backspace) && atHomeRoot ->
                            { if ((!isTvPlatform || backGate.accept("key")) && backAtHomeRootLeavesApp(HomeHook.active())) exitApp(); true }   // DEB-4910 (FR-3) — see the handler above
                        else -> false
                    }
                }
        ) {
        // R92: direction-aware transitions — push slides left, pop slides right, resets fade.
        // Slide is 25% of screen width (subtle) at ScreenEnterMs/ScreenExitMs durations.
        // contentKey = class means same-class tab switches (Browse→Browse) skip the transition.
        // R337 (FR-R337-3/4) — on the desktop, the sidebar (≥ 840 dp) or the rail (600–839 dp) beside the page; the page
        // itself is the same AnimatedContent every layout uses.
        Row(Modifier.fillMaxSize()) {
        if (deskNavShows(dest)) dev.jellystructure.ravilo.ui.components.DesktopNav(
            rail = deskMedium,
            inMusic = inMusic,
            musicAvailable = dev.jellystructure.ravilo.ui.components.desktopMusicToggleVisible(musicAvailable, inMusic),
            booksAvailable = booksAvailable,
            lit = deskLit(),
            queueOpen = queueOpen,
            musicPlaying = musicState.playing,
            counts = deskCounts,
            viewerName = MultiTokenStore.getActive()?.displayName ?: destDisplayName(dest),
            onPage = ::openDeskPage,
            onMode = ::switchMode,
            onViewer = { openProfile() },
            onSettings = { push(Dest.Settings(destDisplayName(dest))) },
            onSignOut = { deskSignOutAsk = true },
            onMenu = { deskMenuOpen = !deskMenuOpen },
            searchQuery = deskQuery,
            onSearchQuery = ::deskSearch,
            searchFocus = deskSearchFocus,
        )
        Box(Modifier.weight(1f).fillMaxHeight()) {
        AnimatedContent(
            targetState = dest,
            transitionSpec = {
                when (navDir) {
                    NavDir.Forward ->
                        (slideInHorizontally(tween(RaviloMotion.SCREEN_ENTER_MS)) { it / 4 } +
                            fadeIn(tween(RaviloMotion.SCREEN_ENTER_MS))) togetherWith
                        (slideOutHorizontally(tween(RaviloMotion.SCREEN_EXIT_MS)) { -it / 4 } +
                            fadeOut(tween(RaviloMotion.SCREEN_EXIT_MS)))
                    NavDir.Back ->
                        (slideInHorizontally(tween(RaviloMotion.SCREEN_ENTER_MS)) { -it / 4 } +
                            fadeIn(tween(RaviloMotion.SCREEN_ENTER_MS))) togetherWith
                        (slideOutHorizontally(tween(RaviloMotion.SCREEN_EXIT_MS)) { it / 4 } +
                            fadeOut(tween(RaviloMotion.SCREEN_EXIT_MS)))
                    NavDir.Reset ->
                        fadeIn(tween(RaviloMotion.SCREEN_ENTER_MS)) togetherWith
                            fadeOut(tween(RaviloMotion.SCREEN_EXIT_MS))
                }
            },
            // R262 (FR-R262-3) — Home/Movies·Series/Discover are one section rail: switching between
            // them recomposes in place, same as the pre-existing Movies↔Series (`Dest.Browse`, same
            // class) treatment this generalises. Acceptance 1/5 require it — entering Discover from
            // Home, and Discover↔Movies, must never show two app bars mid-slide. The transition stays
            // for drilling into a detail page / the player / a seeded grid / See all, and for Back out
            // of those (still their own distinct class each).
            contentKey = { d -> if (d is Dest.Home || d is Dest.Browse || d is Dest.Discover) "section" else d::class },
        ) { dest ->
            // R261 (FR-R261-3/5, dev review item 4) — the two playing destinations render unpadded
            // (their picture owns the whole panel; the chrome pads itself). Dest.Remote is excluded
            // too: OneRemoteScreen.kt already self-pads with WindowInsets.safeDrawing at its own root,
            // predating this seam — wrapping it again here would double the inset. Everything else gets
            // safeAreaPadding() here (not on the root Box) so it composes with its final insets from the
            // first frame, instead of jumping once the bars finish animating back in (the measured 69 px
            // this phase fixes).
            val playingFullscreen = dest is Dest.Player || dest is Dest.LiveTv || dest is Dest.Remote
            // R267 (FR-R267-7/-12) — nothing scrolls under the bottom bar and nothing is clipped by
            // it. The height comes from RaviloDimens, never repeated as a literal: a phone value wrong
            // by one bar is exactly how a heading ends up underneath one, twice already (R257
            // FR-R257-5, R259 FR-R259-2). Applied here, where the per-destination insets already are,
            // so the four pages do not each have to remember it.
            val navBarInset = (if (handset && barShows(dest)) RaviloDimens.bottomNavHeight else 0.dp) +
                // R337 (FR-R337-6) — and by the desktop's player bar while it shows.
                (if (deskBarShows(dest) || deskSessionBarShows(dest)) dev.jellystructure.ravilo.ui.music.desktopMusicBarInset() else 0.dp) +
                // FR-R267-8 — "the content's bottom padding is the sum of the two": while the cast mini
                // bar floats over this page, the page pads by it as well, or its last row sits under it.
                (if (miniBarOver(dest)) RaviloDimens.castMiniBarHeight else 0.dp) +
                // R322 (dev review 10) — and by the music mini bar too, when it shows (R368: or the session bar).
                (if (anyMusicBarOver(dest)) RaviloDimens.musicMiniBarHeight else 0.dp)
            Box(
                modifier = if (playingFullscreen) Modifier.fillMaxSize()
                // R274 (FR-R274-3) — the bar's height goes INTO the seam, not after it: the result is
                // max(ime, systemBars + bar), so a keyboard-up page ends at the keys rather than 68 dp
                // above them, and a keyboard-down page still clears the gesture inset AND the bar.
                // R338 amendment (2026-10-03) — the page colour goes under the system bars too, before the padding
                // (as OneRemoteScreen does): the window behind them is Aurora's fixed #0A0C13, so a light theme had a
                // near-black status bar band with the clock drawn in dark ink on it.
                else Modifier.fillMaxSize().background(RaviloTheme.colors.background).safeAreaPadding(plusBottom = navBarInset)
                    // R337 (FR-R337-2) — the phone layout on a computer: a 32 dp strip at the top for the window's controls.
                    .padding(top = if (handset && isDesktopPlatform) 32.dp else 0.dp),
            ) {
            // DEB-3966 (FR-2/3/4) — Screen scale: a TV draws everything but the playing destinations at the admin's scale.
            // Inside the Box, so the safe-area padding above reads the base density, and inside `handset` / `compact` /
            // `family`, which were computed from it before this call.
            ScreenScale(pct = uiScalePct, enabled = isTvPlatform && !playingFullscreen) {
            // R337 — what the desktop's toolbar needs from the frame: a Back to offer, and room for the traffic lights.
            androidx.compose.runtime.CompositionLocalProvider(
                dev.jellystructure.ravilo.ui.components.LocalDesktopBack provides (if (stack.size > 1) ({ pop() }) else null),
                dev.jellystructure.ravilo.ui.components.LocalDesktopForward provides (if (forwardStack.isNotEmpty()) ({ goForward() }) else null),
                dev.jellystructure.ravilo.ui.components.LocalDesktopChromeStart provides (when {
                    deskNavShows(dest) -> 0.dp
                    isMacPlatform -> 78.dp
                    // GNOME with its buttons on the left and no sidebar to hold them: the toolbar starts after them.
                    else -> dev.jellystructure.ravilo.ui.seams.windowControlsWidth(true).let { if (it > 0.dp) it + 14.dp else 0.dp }
                }),
                dev.jellystructure.ravilo.ui.components.LocalDesktopTitle provides deskPageOf(dest)?.let { dev.jellystructure.ravilo.ui.components.desktopPageLabel(it) },
                // R365 (FR-R365-5) — only to the page the menu was opened from, and only while it is the top (never to
                // it while it slides out under the pushed page).
                dev.jellystructure.ravilo.ui.components.LocalAvatarReturn provides (
                    if (avatarReturn.isOfferedTo(dest, stack.last())) ({ avatarReturn.spend() }) else null),
                // DEB-9887 (FR-3) — the same for the bar's Search.
                dev.jellystructure.ravilo.ui.components.LocalSearchReturn provides (
                    if (searchReturn.isOfferedTo(dest, stack.last())) ({ searchReturn.spend() }) else null),
                // DEB-10678 — a film's or a series' page marks the tab it was opened from, and Up lands on it.
                LocalTitlePageSection provides (if (dest is Dest.MovieDetail || dest is Dest.SeriesDetail) titlePageSection(stack, dest) else -1),
            ) {
            when (dest) {
            is Dest.ProfilePicker -> {
                val store = remember { ProfilePickerStore() }
                ProfilePickerScreen(
                    store = store,
                    apiClient = apiClient,
                    signedOutNotice = signedOutNotice,
                    stillPicking = { stack.lastOrNull() === dest },   // DEB-8770 (FR-R266-4b) — a cast that took the screen wins
                    onProfileSelected = { session ->
                        signedOutNotice = null
                        activeUserId = session.userId
                        activeAvatarUrl = session.avatarUrl
                        activeDisplayName = session.displayName
                        refreshConfig()
                        push(Dest.Home(session.displayName))
                        openHeldPage(session.displayName)   // DEB-1738 (FR-4)
                    },
                    onSettings = {
                        push(Dest.Settings(MultiTokenStore.getActive()?.displayName ?: ""))
                    },
                )
            }

            is Dest.Login -> {
                // DEB-2233 (FR-6) — single sign-on leaves this page in the same tab, so the hold travels with the attempt and comes back with its claim.
                val store = remember { LoginStore(apiClient, heldRoute = { heldRoute }, onHeldRestored = { if (heldRoute == null) heldRoute = it }) }
                val onLoginSignedIn = {
                    signedOutNotice = null
                    val active = MultiTokenStore.getActive()
                    activeUserId = active?.userId
                    activeAvatarUrl = active?.avatarUrl
                    activeDisplayName = active?.displayName
                    refreshConfig()
                    // Reset the stack so Back from Home doesn't return to the login screen,
                    // and carry the freshly-signed-in user's display name.
                    val name = MultiTokenStore.getActive()?.displayName ?: ""
                    resetTo(Dest.Home(name))
                    openHeldPage(name)   // DEB-1738 (FR-4)
                }
                val passwordForm: @Composable () -> Unit = {
                    LoginScreen(
                        store = store,
                        signedOutNotice = signedOutNotice,
                        onSignedIn = onLoginSignedIn,
                        onChangeServer = { heldRoute = null; onChangeServer() },   // DEB-1738 (FR-4) — leaving for another server drops it
                        freshArrival = true,   // DEB-6523 (FR-5) — the process-wide gate decides whether this one is: it is spent by a start and disarmed by any sign-in
                    )
                }
                // DEB-2233 (FR-5) — a TV with no profiles opens on the code and QR; the password form is one press away.
                // Every other client keeps today's screen (their own entry is a later slice).
                if (isTvPlatform) TvSignInScreen(
                    apiClient = apiClient,
                    onSignedIn = onLoginSignedIn,
                    signedOutNotice = signedOutNotice,
                    passwordForm = passwordForm,
                ) else passwordForm()
            }

            is Dest.Home -> {
                // R187 — str() is @Composable; hoisted here since it's read inside the onSeeAll callback
                // below, which isn't composable context.
                val homeLabel = str("nav.home")
                // DEB-5839 (FR-3) — the store is the profile's own: keyed by its user id, seeded only from that id's snapshot.
                val homeUid = activeUserId
                val store = keptStore(homeStoreKey(homeUid)) { HomeStore(apiClient, seedFeed = homeSeedFeed(homeUid, HomeSnapshotCache::load)) }
                val da by store.discoverAvailable.collectAsState()
                SideEffect { discoverAvailable = da }
                val ua by store.upcomingAvailable.collectAsState()
                SideEffect { upcomingAvailable = ua }
                val tw by store.taxonomyWalls.collectAsState()
                SideEffect { taxonomyWalls = tw }
                // R141: on every Home re-entry (including Back-returns) the store does a silent re-pull.
                // HomeStore.refresh(silent=true) keeps the current content visible and swaps in the new
                // feed when it arrives — no Loading flash.
                // R248 (FR-R248-1) — the re-pull is the store's own `onReturn()` now (skipped when the
                // server's `home_changed` push already refreshed it while away), not a liveConfig emit —
                // which also re-pulled skin/lang on every return, work config_changed already covers.
                LaunchedEffect(Unit) { store.onReturn() }
                DisposableEffect(Unit) { onDispose { store.onLeave() } }
                // R267 (FR-R267-9) — re-tapping Home scrolls the page to its top. The list state is the
                // store's own (R137), so this needs nothing from HomeScreen.
                OnReselect(reselectTick) { runCatching { store.listState.animateScrollToItem(0) } }
                // R212 — write through the combined feed + display-settings snapshot whenever Home has
                // fresh content, so the next cold start can seed instantly instead of a bare shimmer.
                // Always an exact copy of what's already on screen — never computed/derived.
                val homeState by store.state.collectAsState()
                // DEB-6761 (DEB-4390, FR-4, am. 1) — a session with no snapshot warms the first screen's artwork off its first
                // loaded feed, once: [feedWarmed] outlives this Home entry, so coming back to Home does not enqueue it again.
                LaunchedEffect(homeState) {
                    val loaded = homeState as? HomeState.Loaded ?: return@LaunchedEffect
                    val urls = firstFeedWarmUrls(initialSnapshot != null, feedWarmed.value, loaded.feed)
                    feedWarmed.value = true
                    dev.jellystructure.ravilo.ui.seams.prefetchImages(seedWarmCtx, apiClient.baseUrl, urls)
                }
                LaunchedEffect(homeState, lang, themeState.skin, themeState.settings, tileScale, uiScalePct, gridColumns, portraitGridColumns) {
                    val loaded = homeState as? HomeState.Loaded ?: return@LaunchedEffect
                    val uid = homeUid ?: return@LaunchedEffect   // FR-3 — only under the profile this store was seeded and fetched for
                    HomeSnapshotCache.save(uid, HomeSnapshot(
                        feed = loaded.feed,
                        uiLanguage = lang,
                        skin = themeState.skin,
                        tileScale = tileScale,
                        uiScalePct = uiScalePct,
                        gridColumns = gridColumns,
                        portraitGridColumns = portraitGridColumns,
                        savedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
                        theme = themeState.settings?.single,
                        themeFollow = themeState.settings?.follow,
                        themeLight = themeState.settings?.light,
                        themeDark = themeState.settings?.dark,
                    ))
                }
                HomeScreen(
                    store = store,
                    apiClient = apiClient,
                    displayName = dest.displayName,
                    onProfile = { openProfile() },
                    onSignOut = { resetTo(Dest.Login) },
                    onSignedOutOne = { resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker) },
                    onSignedOutEveryone = onSignedOutEveryone,   // DEB-6460 — the server forgotten and the toast, as from the menu
                    // DEB-4072 (FR-11) — Home's unreachable state offers the downloads whenever the viewer has any on this phone.
                    onWatchDownloads = downloadsController?.takeIf { it.hasPlayableDownloads() }?.let { dc -> { dc.refresh(); push(Dest.Downloads(dest.displayName)) } },
                    onNavSelect = { idx ->
                        when (raviloNavTarget(idx)) {
                            RaviloNavTarget.HOME -> {} // already home
                            RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                            RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                            RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                        }
                    },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    onItemPlay = { card ->
                        when {
                            // A series needs episode-resolution (resume point + rail) that only the
                            // detail screen has, so Play opens it; a movie plays directly.
                            card.kind == MediaKind.SERIES -> push(Dest.SeriesDetail(card.id, dest.displayName))
                            else -> push(Dest.Player(card.id, card.title, displayName = dest.displayName, seriesId = card.id, posterUrl = card.posterUrl,
                                isFilm = card.kind == MediaKind.MOVIE))  // R192; DEB-5841 (FR-1)
                        }
                    },
                    onChannelSelect = { ch -> push(Dest.ChannelView(ch, dest.displayName)) },
                    // R187 (FR-RV-BROWSE1-1) — seeded to the row that was actually pressed, not the
                    // whole library; ContentRowItem only offers the tile when the row has a resolvable
                    // seed (see its canSeeAll check).
                    onSeeAll = { row ->
                        push(Dest.SeededBrowse(
                            seedQuery = row.seedQuery, seedMediaKind = row.seedMediaKind,
                            title = row.title, breadcrumb = homeLabel,
                            continueWatching = row.kind == RowKind.CONTINUE, displayName = dest.displayName,
                            sortBy = row.sortBy, sortDescending = row.sortDescending,   // R253
                            recommendations = row.recommendations,   // R318
                        ))
                    },
                    onLiveTvChannelSelect = { ch -> push(Dest.LiveTv(ch.channelId, dest.displayName)) },
                    onOpenLiveTvGuide = {
                        storeRegistry.remove("guide:${dest.displayName}")   // DEB-10005 (FR-15) — a new visit, not a return
                        push(Dest.LiveTvGuide(dest.displayName))
                    },
                )
            }

            is Dest.ChannelView -> {
                val store = keptStore("channel:${dest.displayName}:${dest.channel.id}") { ChannelStore(apiClient) }
                // R248 (FR-R248-4) — the return re-pull itself is ChannelScreen's R40 `load()`; this
                // only tells the store when the page went away, for the one-refresh-per-return rule.
                DisposableEffect(Unit) { onDispose { store.onLeave() } }
                ChannelScreen(
                    channel = dest.channel,
                    store = store,
                    displayName = dest.displayName,
                    onBack = { pop() },
                    onNavSelect = { idx ->   // R136: nav tabs on the channel page
                        when (raviloNavTarget(idx)) {
                            RaviloNavTarget.HOME -> resetTo(Dest.Home(dest.displayName))
                            RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                            RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                            RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                        }
                    },
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    onSeeAll = { row ->
                        push(Dest.SeededBrowse(
                            seedQuery = row.seedQuery, seedMediaKind = row.seedMediaKind,
                            title = row.title, breadcrumb = dest.channel.name,
                            continueWatching = row.kind == RowKind.CONTINUE, displayName = dest.displayName,
                            sortBy = row.sortBy, sortDescending = row.sortDescending,   // R253
                            // R219 (FR-R219-6) — dest.channel was already in scope here and simply
                            // unused for this case; only meaningful for the Continue row (a non-Continue
                            // row's seedQuery is already channel-aware via withChannelSeed server-side).
                            channelId = if (row.kind == RowKind.CONTINUE || row.recommendations) dest.channel.id else null,
                            recommendations = row.recommendations,   // R318
                        ))
                    },
                )
            }

            is Dest.SeededBrowse -> {
                // R219 (FR-R219-6): channelId is part of the key too — Home's and a channel's Continue
                // See-all otherwise share the same title ("Continue Watching") and would wrongly reuse
                // each other's cached store/result.
                val storeKey = "seededBrowse:${dest.displayName}:${dest.title}:${dest.continueWatching}:${dest.channelId}:${dest.recommendations}"
                val store = keptStore(storeKey) {
                    SeededBrowseStore(apiClient, dest.seedQuery, dest.seedMediaKind, dest.continueWatching, dest.personTmdbId, dest.channelId,
                        initialSort = if (dest.recommendations) dev.jellystructure.shared.tv.SortField.SOURCE to dev.jellystructure.shared.tv.SortDir.DESC
                            else dev.jellystructure.shared.tv.initialBrowseSort(dest.sortBy, dest.sortDescending),
                        recommendations = dest.recommendations, sourceLabel = dest.title)
                }
                SeededBrowseScreen(
                    store = store,
                    title = dest.title,
                    breadcrumb = dest.breadcrumb,
                    // R365 (FR-R365-7, owner decision 1) — the breadcrumb already says where the page came from; the
                    // line under the title carries only the count.
                    subtitle = null,
                    showTypeFacet = dest.seedMediaKind == null,
                    showFacetBar = !dest.continueWatching,
                    displayName = dest.displayName,
                    activeNav = dest.activeNav,
                    onBack = { pop() },
                    onNavSelect = { idx ->
                        when (raviloNavTarget(idx)) {
                            RaviloNavTarget.HOME -> resetTo(Dest.Home(dest.displayName))
                            RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                            RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                            RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                        }
                    },
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    personRoleLine = dest.personRoleLine,
                    personImageUrl = dest.personImageUrl,
                    onRequestSelect = dest.personTmdbId?.let { { e: dev.jellystructure.shared.tv.DiscoverEntry ->
                        push(Dest.DiscoverItem(if (e.entry.mediaKind == MediaKind.SERIES) "tv" else "movie", e.entry.tmdbId, dest.displayName))
                    } },
                )
            }

            // R187 fix (issue #1) — Movies/Series are no longer their own bespoke grid: they're
            // SeededBrowseScreen with a fixed seedMediaKind and no other seed, the SAME shared component
            // as a row's "→ See all" drill-in — full facet bar, sort, everything. My List keeps the old
            // BrowseStore/BrowseScreen: it isn't expressible as a ConditionGroup seed (it's per-user saved-
            // list membership, a different backend query shape entirely), so unifying it isn't a same-day change.
            // R267 (FR-R267-5b/-5c) — on a handset, Movies and Series are one page called **Library**,
            // and the type is a control in the top row rather than two nav items. This is a
            // presentation change, not a new screen: `Dest.Browse` is already one screen with a type
            // parameter, so Library is that screen with its parameter exposed. Its rows, grid, facets
            // and See-all behaviour are R187's, unchanged.
            //
            // My List keeps the old path — it arrives from the profile menu as a pushed destination,
            // it is not a Library type, and it is not expressible as a seed (see the R187 note below).
            is Dest.Browse -> if (handset && dest.kind != BrowseKind.MY_LIST) {
                val kind = dest.kind
                val seedKind = when (kind) {
                    BrowseKind.MOVIES -> "MOVIE"
                    BrowseKind.SERIES -> "SERIES"
                    BrowseKind.MUSIC -> "MUSIC_VIDEO"
                    else -> null   // ALL — no kind filter at all
                }
                val store = keptStore("library:${dest.displayName}:$kind") {
                    SeededBrowseStore(apiClient, seedQuery = null, seedMediaKind = seedKind, continueWatching = false)
                }
                // FR-R267-5c — all four counts from ONE call. `getFacets(kind = null)` answers with
                // `kind_counts` for every type (phase R267's backend half), so the dropdown never
                // needs four round trips and the client never sums anything itself.
                var kindCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
                LaunchedEffect(Unit) {
                    kindCounts = runCatching { apiClient.getFacets(kind = null).kindCounts }.getOrDefault(emptyMap())
                }
                // R267 (FR-R267-9) — re-tapping Library scrolls the grid to its top (the pill below
                // closes its menu on the same tick); the type itself is kept.
                OnReselect(reselectTick) { runCatching { store.gridState.animateScrollToItem(0) } }
                SeededBrowseScreen(
                    store = store,
                    title = str("nav.library"),
                    breadcrumb = null,
                    subtitle = null,
                    showTypeFacet = false,
                    showFacetBar = true,
                    displayName = dest.displayName,
                    activeNav = -1,   // the phone's selection lives in the bottom bar, not this row
                    onBack = { pop() },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    handsetTopSlot = {
                        LibraryTypePill(
                            current = kind,
                            counts = kindCounts,
                            closeTick = reselectTick,
                            // The choice is a browse control, not a setting: it rides the destination
                            // and does not persist across app restarts.
                            // R187 (FR-RV-BROWSE1-10) — a type picked is a new list, opened at its top.
                            // Each type keeps its own store (and so its own scroll), which Back needs.
                            onSelect = {
                                (storeRegistry["library:${dest.displayName}:$it"] as? SeededBrowseStore)
                                    ?.gridState?.requestScrollToItem(0)
                                replaceTop(Dest.Browse(it, dest.displayName))
                            },
                        )
                    },
                )
            } else if (dest.kind == BrowseKind.MOVIES || dest.kind == BrowseKind.SERIES) {
                val storeKey = "seededTab:${dest.displayName}:${dest.kind}"
                // /tv/browse/seeded's mediaKind matches MediaKind's enum name ("MOVIE"/"SERIES", see
                // BrowseService.browseByQuery) — NOT BrowseKind.apiKey's "movie"/"series", which is the
                // OLD plain /tv/browse endpoint's own (different) convention.
                val seedKind = if (dest.kind == BrowseKind.MOVIES) "MOVIE" else "SERIES"
                val store = keptStore(storeKey) {
                    SeededBrowseStore(apiClient, seedQuery = null, seedMediaKind = seedKind, continueWatching = false)
                }
                val tabTitle = if (dest.kind == BrowseKind.MOVIES) str("nav.movies") else str("nav.series")
                SeededBrowseScreen(
                    store = store,
                    title = tabTitle,
                    breadcrumb = null,
                    subtitle = null,
                    showTypeFacet = false,
                    showFacetBar = true,
                    displayName = dest.displayName,
                    activeNav = if (dest.kind == BrowseKind.MOVIES) 1 else 2,
                    onBack = { pop() },
                    onNavSelect = { idx ->
                        when (raviloNavTarget(idx)) {
                            RaviloNavTarget.HOME -> resetTo(Dest.Home(dest.displayName))
                            RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                            RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                            RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                        }
                    },
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    onItemSelect = { openDetail(it, dest.displayName) },
                )
            } else {
                val store = keptStore("browse:${dest.displayName}:${dest.kind}") { BrowseStore(apiClient) }
                BrowseScreen(
                    kind = dest.kind,
                    store = store,
                    displayName = dest.displayName,
                    onBack = { pop() },
                    onNavSelect = { idx ->
                        when (raviloNavTarget(idx)) {
                            RaviloNavTarget.HOME -> resetTo(Dest.Home(dest.displayName))
                            RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                            RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                            RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                        }
                    },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                )
            }

            is Dest.Search -> {
                val store = keptStore("search:${dest.displayName}") { SearchStore(apiClient) }
                val searchTitle = str("nav.search")
                SearchScreen(
                    store = store,
                    visit = dest.visit,
                    onBack = { pop() },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    focusInputOnEntry = dest.focusInput,
                    onFocusInputConsumed = { replaceTop(dest.copy(focusInput = false)) },
                    externalQuery = if (deskSidebarShown) deskQuery else null,   // R337 — the sidebar's field
                    profileKey = activeUserId,   // DEB-5842 (FR-7) — the recent searches are this profile's
                    onQueryChange = if (deskSidebarShown) { q -> deskSearch(q) } else null,   // a recent search fills the sidebar's field
                    // R325 (FR-R325-5) — a genre chip opens Browse seeded to it, R221's contract.
                    onOpenGenre = { hit -> openGenreBrowse(listOf(hit.label), searchTitle, dest.displayName) },
                    // DEB-5842 (FR-4) — a face opens R190's person page; the breadcrumb is Search and the role line is the one the face showed.
                    onOpenPerson = { hit, roleLine ->
                        openPersonBrowse(dev.jellystructure.shared.tv.Person(id = hit.id, name = hit.name, role = roleLine, imageUrl = hit.imageUrl), searchTitle, dest.displayName)
                    },
                    // DEB-8493 (FR-1, FR-3, FR-5) — a viewer who may request (Discover's Request tab's own test) also finds what they can request.
                    canRequest = discoverAvailable,
                    onOpenRequest = { mediaType, tmdbId -> push(Dest.DiscoverItem(mediaType, tmdbId, dest.displayName)) },
                    onSeeAllRequests = { q -> push(Dest.SeerrSearch(dest.displayName, q)) },
                    topBar = searchPageBar(dest.displayName),   // DEB-9812 (FR-1)
                )
            }

            // R170 — the merged Discover tab: `segment` picks which of the two (formerly separate-tab)
            // screens renders. Each gets a switch-pill to flip to the other segment in place
            // (replaceTop, same Dest class ⇒ AnimatedContent's contentKey skips the slide transition —
            // same treatment as any other same-class tab switch, e.g. Browse→Browse).
            is Dest.Discover -> {
                // R243 (FR-R243-1) — the segment bar shows every available segment; a chip press swaps
                // the segment in place (replaceTop, same Dest class ⇒ AnimatedContent's contentKey skips
                // the slide transition) and keeps focus on that chip via focusSegment.
                val segs = discoverSegments(upcomingAvailable, discoverAvailable, taxonomyWalls)
                val onSegment: (DiscoverSegment) -> Unit = { seg -> replaceTop(Dest.Discover(dest.displayName, seg, focusSegment = true)) }
                // R310 (FR-R310-4) — the segment on screen lost its chip (a refresh said its wall is now empty,
                // or the integration went away): move to the first chip left, in place, with focus on it. A
                // wall that gains values just appears in its declared place.
                val landing = if (dest.segment != null && dest.segment in segs) dest.segment else segs.firstOrNull()
                if (landing != dest.segment) LaunchedEffect(segs, dest.segment) { replaceTop(Dest.Discover(dest.displayName, landing, focusSegment = landing != null)) }
                // The Discover nav button while already on Discover: step to the next segment rather than
                // no-op (the R170 fix, generalised — this screen's two-stage Back routinely parks focus on it).
                val onNav: (Int) -> Unit = { idx ->
                    when (raviloNavTarget(idx)) {
                        RaviloNavTarget.HOME -> resetTo(Dest.Home(dest.displayName))
                        RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                        RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                        RaviloNavTarget.DISCOVER -> dest.segment?.let { cur -> nextDiscoverSegment(segs, cur) }?.let { replaceTop(Dest.Discover(dest.displayName, it)) } ?: Unit
                    }
                }
                // R262 (FR-R262-7) — one frame, warmed on entry regardless of which segment shows first:
                // a store is constructed here (and only here) exactly when its segment is available, so
                // an ungated household never fetches a Coming Soon/Request feed nobody can see.
                val upcomingStore = if (DiscoverSegment.COMING_SOON in segs) keptStore("upcoming:${dest.displayName}") { UpcomingStore(apiClient) } else null
                // R366 (owner decision) — remember whether the calendar is empty, for the next Discover entry.
                if (upcomingStore != null) LaunchedEffect(upcomingStore) {
                    upcomingStore.state.collect { st ->
                        val next = upcomingEmptyAfter(upcomingEmpty, st)
                        if (next != upcomingEmpty) { upcomingEmpty = next; DiscoverPrefs.setUpcomingEmpty(next) }
                    }
                }
                val requestStore = if (DiscoverSegment.REQUEST in segs) keptStore("discover:${dest.displayName}") { DiscoverStore(apiClient) } else null
                // R243 — the three library walls share one store (one facets fetch feeds all three); never gated.
                val taxonomyStore = keptStore("taxonomy:${dest.displayName}") { TaxonomyStore(apiClient) }
                DiscoverScreen(
                    segment = dest.segment,
                    segments = segs,
                    onSegment = onSegment,
                    focusSegmentOnEntry = dest.focusSegment,
                    // R262 (dev review item 2) — consumes the press token on the stack entry itself, so a
                    // later Back-return from a seeded grid doesn't re-steal focus from a tile restore.
                    onFocusSegmentConsumed = { replaceTop(dest.copy(focusSegment = false)) },
                    displayName = dest.displayName,
                    onNavSelect = onNav,
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    upcomingStore = upcomingStore,
                    onUpcomingItemSelect = { item ->
                        val itemId = item.itemId
                        when {
                            itemId != null && item.kind == MediaKind.SERIES -> push(Dest.SeriesDetail(itemId, dest.displayName))
                            itemId != null -> push(Dest.MovieDetail(itemId, dest.displayName))
                            else -> push(Dest.UpcomingDetail(item.id, dest.displayName))
                        }
                    },
                    requestStore = requestStore,
                    onEntrySelect = { mediaType, tmdbId -> push(Dest.DiscoverItem(mediaType, tmdbId, dest.displayName)) },
                    onSearchSeerr = { push(Dest.SeerrSearch(dest.displayName)) },
                    taxonomyStore = taxonomyStore,
                    onTileSelect = { seg, item, crumb -> openTaxonomyBrowse(seg, item, crumb, dest.displayName) },
                    reselectTick = reselectTick,
                )
            }

            is Dest.DiscoverItem -> {
                val store = remember(dest.mediaType, dest.tmdbId) {
                    DiscoverDetailStore(apiClient, dest.mediaType, dest.tmdbId, onLocalAcquisition = { liveAcquisition.tryEmit(it) })
                }
                DiscoverDetailScreen(
                    store = store,
                    onWatchMovie = { itemId, title -> push(Dest.Player(itemId, title, displayName = dest.displayName, seriesId = itemId, isFilm = true)) },   // DEB-5841 (FR-1)
                    onGoToSeries = { itemId -> push(Dest.SeriesDetail(itemId, dest.displayName)) },
                    onBack = { pop() },
                    topBar = titlePageBar(dest.displayName),   // DEB-9828 (FR-9)
                    onSearch = { openSearchFromBar(dest.displayName) },
                )
            }

            is Dest.SeerrSearch -> {
                val store = keptStore("seerrsearch:${dest.displayName}") { SeerrSearchStore(apiClient) }
                SeerrSearchScreen(
                    store = store,
                    onBack = { pop() },
                    onEntrySelect = { mediaType, tmdbId -> push(Dest.DiscoverItem(mediaType, tmdbId, dest.displayName)) },
                    initialQuery = dest.query,   // DEB-8493 (FR-3) — Search's *See all* arrives with the words already in the field
                    topBar = searchPageBar(dest.displayName),   // DEB-9812 (FR-2)
                    onOpenSearch = { openSearchFromBar(dest.displayName) },
                )
            }

            is Dest.UpcomingDetail -> {
                val store = remember(dest.id) { UpcomingDetailStore(apiClient, dest.id) }
                UpcomingDetailScreen(
                    store = store,
                    onBack = { pop() },
                    topBar = titlePageBar(dest.displayName),   // DEB-9828 (FR-9)
                    onSearch = { openSearchFromBar(dest.displayName) },
                )
            }

            is Dest.MovieDetail -> {
                val store = keptStore("movie:${dest.displayName}:${dest.itemId}") { MovieDetailStore(apiClient) }
                MovieDetailScreen(
                    itemId = dest.itemId,
                    store = store,
                    card = dest.card,
                    onBack = { pop() },
                    onPlay = { detail -> playOrAsk(
                        "film", detail.card.id, detail.card.title,
                        artUrl = resolveCastArt(apiClient.baseUrl, detail.card.backdropUrl), facts = dev.jellystructure.shared.tv.CastCardFacts(year = detail.card.year, posterUrl = detail.card.posterUrl),   // DEB-8622 (FR-5)
                    ) {
                        // R245 (FR-R245-4) — while a cast session is connected, Play casts; the server
                        // resolves the resume position exactly as it does for a TV.
                        if (castActive?.connectedForVideo == true) {
                            castActive.cast(
                                itemId = detail.card.id, title = detail.card.title, kicker = null,
                                artUrl = resolveCastArt(apiClient.baseUrl, detail.card.backdropUrl),
                                positionMs = null, lang = lang,
                                facts = dev.jellystructure.shared.tv.CastCardFacts(year = detail.card.year, posterUrl = detail.card.posterUrl),   // DEB-8622 (FR-5)
                            )
                            push(Dest.Remote(dest.displayName))
                        } else push(Dest.Player(
                            detail.card.id,
                            detail.card.title,
                            displayName = dest.displayName,
                            seriesId = detail.card.id,   // R181 — a movie is its own remembered bucket
                            originalLanguage = detail.originalLanguage,
                            segments = detail.segments,  // Phase 150
                            posterUrl = detail.card.posterUrl,  // R192
                            logoUrl = detail.logoUrl, logoInk = detail.logoInk,  // R303 — a film shows its own logo, no name fallback
                            isFilm = true, related = detail.related, backdropUrl = detail.card.backdropUrl ?: detail.card.posterUrl,   // DEB-5841 (FR-1, FR-3) — the page's own list rides along
                            year = detail.card.year,   // DEB-8622 (FR-5) — for the player's own cast
                            overview = detail.synopsis,   // DEB-10070 (DEB-9778 FR-6)
                        ))
                    } },
                    onRelatedSelect = { openDetail(it, dest.displayName) },
                    onPlayExtra = { d, extra -> playExtra(extra, d.card.id, d.card.title, d.card.posterUrl, dest.displayName) },   // DEB-11525 (FR-10)
                    onCastSelect = { person, sourceTitle -> openPersonBrowse(person, sourceTitle, dest.displayName) },
                    onGenreSelect = { genres, sourceTitle -> openGenreBrowse(genres, sourceTitle, dest.displayName) },
                    displayName = dest.displayName,
                    onNavSelect = titlePageBar(dest.displayName).onNavSelect,
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    onAnother = if (dest.surpriseShown.isEmpty()) null else { { askSurprise(dest.surpriseShown, replace = true) } },
                    anotherEntryFocus = anotherEntryFor === dest,
                    onAnotherFocused = { anotherEntryFor = null },
                )
            }

            is Dest.SeriesDetail -> {
                val store = keptStore("series:${dest.displayName}:${dest.itemId}") { SeriesDetailStore(apiClient) }
                SeriesDetailScreen(
                    itemId = dest.itemId,
                    store = store,
                    card = dest.card,
                    onBack = { pop() },
                    onPlay = { ctx -> playOrAsk(
                        "episode", ctx.episodeId, ctx.episodeTitle,
                        kicker = ctx.kicker, artUrl = resolveCastArt(apiClient.baseUrl, ctx.episodes.getOrNull(ctx.currentEpIndex)?.stillUrls?.firstOrNull { it != null }),
                        facts = dev.jellystructure.ravilo.ui.components.castFactsOf(ctx.episodes.getOrNull(ctx.currentEpIndex), ctx.seriesName, ctx.seriesPosterUrl),   // DEB-8622 (FR-5)
                    ) {
                        if (castActive?.connectedForVideo == true) {
                            // R245 (FR-R245-4/14) — the receiver gets the counted series order so it can advance by itself;
                            // DEB-2939 (FR-14) — an episode with nothing after it (newest first) goes alone.
                            val castAt = ctx.seriesEpisodes.indexOfFirst { it.id == ctx.episodes.getOrNull(ctx.currentEpIndex)?.id }
                            val queue = if (castAt >= 0) castQueueFor(ctx.seriesEpisodes, castAt, ctx.nothingFollows, ctx.seriesPosterUrl)
                                else castQueueFor(ctx.episodes, ctx.currentEpIndex, ctx.nothingFollows, ctx.seriesPosterUrl)
                            castActive.cast(
                                itemId = ctx.episodeId, title = ctx.episodeTitle, kicker = ctx.kicker,
                                artUrl = resolveCastArt(apiClient.baseUrl, ctx.episodes.getOrNull(ctx.currentEpIndex)?.stillUrls?.firstOrNull { it != null }),
                                // R343 (FR-R343-8) — Start over rides the cast: from 0:00, and the clear happens on the TV's play.
                                positionMs = if (ctx.startOver) 0L else null, lang = lang,
                                episodes = queue.first, currentIndex = queue.second,
                                startOver = ctx.startOver,
                                facts = dev.jellystructure.ravilo.ui.components.castFactsOf(ctx.episodes.getOrNull(ctx.currentEpIndex), ctx.seriesName, ctx.seriesPosterUrl),   // DEB-8622 (FR-5)
                            )
                            push(Dest.Remote(dest.displayName))
                        } else push(playerDestFor(ctx, dest.displayName))
                    } },
                    // R343 (FR-R343-5/8) — Shuffle: the whole order, here or on the connected TV (which plays the same order).
                    onShuffle = { plan ->
                        val first = plan.first()
                        if (castActive?.connectedForVideo == true) {
                            castActive.cast(
                                itemId = first.episodeId, title = first.episodeTitle, kicker = first.kicker,
                                artUrl = resolveCastArt(apiClient.baseUrl, first.episodes.getOrNull(first.currentEpIndex)?.stillUrls?.firstOrNull { it != null }),
                                positionMs = 0L, episodes = castShuffle(plan), currentIndex = 0, lang = lang, episodesShuffled = true,
                                facts = dev.jellystructure.ravilo.ui.components.castFactsOf(first.episodes.getOrNull(first.currentEpIndex), first.seriesName, first.seriesPosterUrl),   // DEB-8622 (FR-5)
                            )
                            push(Dest.Remote(dest.displayName))
                        } else push(playerDestFor(first, dest.displayName, plan, 0))
                    },
                    onRelatedSelect = { openDetail(it, dest.displayName) },
                    onPlayExtra = { d, extra -> playExtra(extra, d.card.id, d.card.title, d.card.posterUrl, dest.displayName) },   // DEB-11525 (FR-10)
                    onCastSelect = { person, sourceTitle -> openPersonBrowse(person, sourceTitle, dest.displayName) },
                    onGenreSelect = { genres, sourceTitle -> openGenreBrowse(genres, sourceTitle, dest.displayName) },
                    displayName = dest.displayName,
                    onNavSelect = titlePageBar(dest.displayName).onNavSelect,
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                    onAnother = if (dest.surpriseShown.isEmpty()) null else { { askSurprise(dest.surpriseShown, replace = true) } },
                    anotherEntryFocus = anotherEntryFor === dest,
                    onAnotherFocused = { anotherEntryFor = null },
                )
            }

            is Dest.Player -> dev.jellystructure.ravilo.ui.theme.KeepDark {   // R338 (FR-R338-2) — the film player stays dark
                // remember(dest.itemId) — an auto-advance/next-episode does replaceTop(Dest.Player(…)),
                // which keeps the SAME PlayerScreen composed and only swaps dest.itemId, so a new store
                // is built per episode. Bug fix: the outgoing one used to be silently dropped and kept
                // running — its 10s progress heartbeat went on POSTing for the finished episode's id with
                // the CURRENT episode's playhead (N episodes ⇒ N phantom "Now Playing" sessions on the
                // Jellyfin dashboard, and trashed resume positions ⇒ wrong Continue Watching). Closing it
                // on dispose cancels that heartbeat and reports a final stop for the episode we left.
                // R347 — the stop's "finished" rule needs this episode's credits marker; R343 — Start over and a
                // shuffled entry are this store's start flags (from 0:00; the server clears / restores).
                // DEB-8770 (FR-R266-4a) — the play is the viewer who opened it, from its first report to its last: the pin is made when
                // the player enters the stack and is kept across an auto-advance, so a profile press or a cast's switch back (both move
                // the active profile) change nothing about whose play it is.
                val viewer = remember { MultiTokenStore.getActive() }
                val viewerApi = remember(apiClient) { dev.jellystructure.ravilo.ui.screens.pinnedViewerApi(apiClient, viewer, noViewerToken = { TokenStore.get() }) }
                val store = remember(dest.itemId) {
                    PlayerStore(
                        viewerApi, viewerUserId = viewer?.userId, creditsStartMs = dest.segments.creditsStartMs, startOver = dest.startOver, shuffle = dest.shuffled,
                        local = if (dest.fromDownload) downloadsController?.localPlay(dest.itemId) else null,   // DEB-4072 (FR-16)
                    )
                }
                // DEB-4072 (FR-15) — a play from a download queued its progress; when the server is reachable the outbox goes out as the player closes.
                if (dest.fromDownload) DisposableEffect(dest.itemId) {
                    onDispose { downloadsController?.let { dc -> configScope.launch { if (!serverOffline) dc.onReachable() } } }
                }
                DisposableEffect(store) { onDispose { store.close() } }
                // R370 (FR-R370-7, DEB-781) — while this player is a handed-over queue's place, its queue report
                // names the session and the entry, so the session's index follows the play instead of standing at
                // the item it was started on. Nothing is reported for any other play (the queue stays empty, R266).
                DisposableEffect(dest.itemId, dest.serverSessionId) {
                    val sid = dest.serverSessionId
                    dev.jellystructure.ravilo.ui.screens.SessionVideoTracks.place =
                        if (sid != null && dest.serverQueue.isNotEmpty())
                            dev.jellystructure.ravilo.ui.screens.SessionVideoTracks.QueuePlace(sid, dest.serverQueue.map { it.id }, dest.serverQueueAt)
                        else null
                    onDispose { dev.jellystructure.ravilo.ui.screens.SessionVideoTracks.place = null }
                }
                // R343 (FR-R343-5) — the next-up card says *UP NEXT · SHUFFLED* while a shuffle has a next entry.
                CompositionLocalProvider(dev.jellystructure.ravilo.ui.screens.LocalStillWatching provides stillWatchingTracker,   // DEB-5843 (FR-3) — the app's, so a binge shares it across replaceTop
                    dev.jellystructure.ravilo.ui.screens.LocalShuffledNextUp provides (dest.shufflePlan != null || dest.shuffledNextUp),
                    dev.jellystructure.ravilo.ui.screens.LocalNothingFollows provides dest.nothingFollows,
                    // DEB-5841 (FR-1) — a finished film closes to the after-film page when it may have picks; until that page exists it is the same close.
                    dev.jellystructure.ravilo.ui.screens.LocalFilmEnd provides dev.jellystructure.ravilo.ui.screens.FilmEnd(
                        isFilm = dest.isFilm,
                        year = dest.year,   // DEB-10068 (FR-2) — the calm chrome's line under a film's logo
                        overview = dest.overview,   // DEB-10070 (DEB-9778 FR-6)
                        contextLine = dest.extraOf,   // DEB-11525 (DEB-11501 FR-10)
                        onFilmEnded = if (dev.jellystructure.ravilo.ui.screens.filmEndOpensPage(
                                dest.isFilm, dest.fromDownload,
                                picksKnownEmpty = dest.related?.let { dev.jellystructure.ravilo.ui.screens.postFilmPicks(it, dest.itemId).isEmpty() } ?: false,
                            )) { {
                                // FR-1 — the page takes the player's place on the stack, so Back from it returns to the page the film was opened from.
                                playerResume.clear()
                                replaceTop(Dest.PostFilm(dest.itemId, dest.title, dest.displayName, dest.logoUrl, dest.logoInk, dest.backdropUrl, dest.related))
                            } } else null,
                    ),
                    // DEB-4072 (FR-16) — casting needs the server; from a download the cast button is absent, never broken.
                    LocalCast provides (if (dest.fromDownload) null else LocalCast.current)) {
                PlayerScreen(
                    itemId           = dest.itemId,
                    itemTitle        = dest.title,
                    itemKicker       = dest.kicker,
                    nextEpisodeId    = dest.nextEpId,
                    nextEpisodeLabel = dest.nextEpLabel,
                    nextEpisodeTitle = dest.nextEpTitle,
                    episodes         = dest.episodes,
                    currentEpIndex   = dest.currentEpIndex,
                    seriesId         = dest.seriesId,
                    originalLanguage = dest.originalLanguage,
                    segments         = dest.segments,  // Phase 150
                    posterUrl        = dest.posterUrl,  // R192
                    logoUrl          = dest.logoUrl, logoInk = dest.logoInk, seriesName = dest.seriesName,  // R303
                    resume           = playerResume,  // R292
                    store            = store,
                    startAtMs        = dest.startAtMs,
                    // R292 — leaving the player on purpose drops the record: the next launch must not restore it.
                    onBack           = { playerResume.clear(); pop() },
                    onNavigateToEpisode = navigate@{ nextId ->
                        // R343 (dev review item 14) — in a shuffle, the plan's next entry continues it (Next,
                        // auto-advance, the card's Play). Any other id — a rail pick — leaves the shuffle and plays
                        // on in that season's order, as below.
                        val plan = dest.shufflePlan
                        val planNext = plan?.getOrNull(dest.shuffleAt + 1)
                        // R365 (FR-R365-9) — Back from here lands on the episode the player moved on to, on the series page
                        // below (only when that page is right below the player; a running shuffle keeps Shuffle).
                        val below = stack.dropLast(1).lastOrNull() as? Dest.SeriesDetail
                        val seriesStore = below?.let { storeRegistry["series:${it.displayName}:${it.itemId}"] as? SeriesDetailStore }
                        if (seriesStore != null) moveOnReturnFocus(
                            seriesStore.returnTarget.peek(), nextId,
                            shuffleActive = plan != null && planNext != null && planNext.episodeId == nextId,
                            seriesPageBelow = below.itemId == dest.seriesId,
                        )?.let { seriesStore.returnTarget.remember(it) }
                        if (plan != null && planNext != null && planNext.episodeId == nextId) {
                            replaceTop(playerDestFor(planNext, dest.displayName, plan, dest.shuffleAt + 1))
                            return@navigate
                        }
                        // R370 (FR-R370-7, DEB-781) — advancing inside a queue the server handed over: the queue and
                        // the place in it move with the play, so item 3 is already known while item 2 plays and the
                        // run reaches the end of the queue instead of stopping after one hand-over. The session is the
                        // same one throughout (it is not a new session): its id travels with the entry.
                        val queueNext = dest.serverQueue.getOrNull(dest.serverQueueAt + 1)
                        if (queueNext != null && queueNext.id == nextId) {
                            val after = dest.serverQueue.getOrNull(dest.serverQueueAt + 2)
                            replaceTop(dest.copy(
                                itemId = nextId,
                                title = queueNext.title ?: dest.nextEpTitle ?: dest.title,
                                kicker = queueNext.subtitle ?: dest.nextEpLabel,
                                nextEpId = after?.id, nextEpLabel = after?.subtitle, nextEpTitle = after?.title,
                                serverQueueAt = dest.serverQueueAt + 1,
                                // Phase 150 — a hand-over carries no markers, and the outgoing entry's must NOT be
                                // inherited (a stale credits marker fires the next-up countdown from 0:00 of the new
                                // stream). R384's no-marker rule governs the card instead.
                                segments = dev.jellystructure.shared.tv.TvSegmentMarkers(),
                                // The hand-over's start position belongs to the entry it was sent for, not to this one.
                                startAtMs = null,
                                isFilm = false, related = null,   // DEB-5841 — the next entry of a queue is not the film that was opened
                            ))
                            return@navigate
                        }
                        // Bug fix: this used to bail out silently whenever `dest.episodes` was absent or
                        // `nextId` wasn't in it — the player had no way to know the navigation never
                        // happened, so its credits card re-armed on the next poll tick and re-requested
                        // the same advance over and over ("the auto play next episode doesn't work and
                        // ends in a forever loop"). Now the target id ALWAYS plays: an id we can't place
                        // in the list falls back to the outgoing card's own next-episode labels and
                        // simply carries no further next-episode target (so the binge stops cleanly at
                        // that episode) instead of trapping playback in a retry loop.
                        val advanced = if (dest.fromDownload) null else dev.jellystructure.ravilo.ui.screens.advanceSeriesEpisode(
                            dest.seriesEpisodes, nextId, dest.nothingFollows,
                        )
                        val eps = advanced?.seasonEpisodes ?: dest.episodes
                        val newIdx = advanced?.seasonIndex ?: (eps?.indexOfFirst { it.id == nextId } ?: -1)
                        val newEp = advanced?.episode ?: if (newIdx >= 0) eps?.get(newIdx) else null
                        // DEB-2939 (FR-13) — a pick in a newest-first series' rail plays that episode and nothing after it.
                        val nextEp = if (advanced != null) advanced.next else if (newIdx >= 0 && !dest.nothingFollows) eps?.getOrNull(newIdx + 1) else null
                        // DEB-4072 (FR-16) — from a download, the one after it is offered only if it is on the phone too.
                        val nextDl = if (dest.fromDownload) downloadsController?.nextDownloadedEpisode(nextId) else null
                        if (nextId != dest.itemId) replaceTop(Dest.Player(
                            itemId         = nextId,
                            title          = newEp?.title ?: dest.nextEpTitle ?: dest.title,
                            kicker         = newEp?.kicker ?: dest.nextEpLabel,
                            nextEpId       = nextEp?.id ?: nextDl?.itemId,
                            nextEpLabel    = nextEp?.kicker ?: nextDl?.let { dev.jellystructure.ravilo.ui.downloads.downloadKicker(it) },
                            nextEpTitle    = nextEp?.title ?: nextDl?.title,
                            fromDownload   = dest.fromDownload,
                            displayName    = dest.displayName,
                            episodes       = eps,
                            currentEpIndex = newIdx.coerceAtLeast(0),
                            seriesEpisodes = dest.seriesEpisodes,
                            // R181 — same series, same original language, for the whole binge.
                            seriesId         = dest.seriesId,
                            originalLanguage = dest.originalLanguage,
                            // Phase 150 — the NEW episode's own segments; an unplaceable id has none, and
                            // must NOT inherit the outgoing episode's (a stale credits marker would fire
                            // the next-up countdown from the start of the new stream).
                            segments         = newEp?.segments ?: dev.jellystructure.shared.tv.TvSegmentMarkers(),
                            posterUrl        = dest.posterUrl,  // R194 — same series poster fallback for the whole binge
                            // R303 — same series, same logo and name for the whole binge.
                            logoUrl = dest.logoUrl, logoInk = dest.logoInk, seriesName = dest.seriesName,
                            nothingFollows = dest.nothingFollows,
                        ))
                    },
                )
                } // CompositionLocalProvider (R343)
            }

            // R380 (FR-R380-3/-6/-8) — Back hides it (the music plays on); the queue's end closes it.
            is Dest.TvNowPlaying -> dev.jellystructure.ravilo.ui.music.TvNowPlayingScreen(api = apiClient, onHide = { hideTvNowPlaying() })
            // DEB-2185 (FR-1) — the one remote. Over this app's own Cast / screen link where it holds one (R356's faster
            // path), through the server where it does not; the screen cannot tell which (FR-5).
            is Dest.Remote -> {
                val cc = castActive
                val remote = dev.jellystructure.ravilo.ui.remote.rememberOneRemote(
                    sessionId = dest.sessionId, cast = cc, extras = sessionRemoteExtras(), desktop = isDesktopPlatform, onGone = { pop() },
                )
                // R338 — the remote draws the film player's own picker sheets, so it stays dark like the player.
                if (remote == null) dev.jellystructure.ravilo.ui.theme.KeepDark {
                    Box(Modifier.fillMaxSize().background(RaviloTheme.colors.background).safeAreaPadding(includeIme = false), contentAlignment = Alignment.Center) {
                        Box(Modifier.align(Alignment.TopStart).size(46.dp).clickable { pop() }, contentAlignment = Alignment.Center) {
                            dev.jellystructure.ravilo.ui.components.DeskIcon(dev.jellystructure.ravilo.ui.components.DeskIcon.BACK, RaviloTheme.colors.text, 22.dp)
                        }
                        WaitIndicator(WaitSize.Alone)
                    }
                } else dev.jellystructure.ravilo.ui.theme.KeepDark { OneRemoteScreen(
                    remote = remote,
                    onBack = { pop() },
                    onPlayAgain = { itemId ->
                        val st = cc?.sender?.status?.value
                        cc?.cast(itemId = itemId, title = st?.title ?: "", kicker = st?.kicker, artUrl = st?.artUrl, positionMs = 0L, lang = lang,
                            facts = dev.jellystructure.shared.tv.CastCardFacts(seriesName = st?.seriesName))   // DEB-8622 (FR-5)
                    },
                    // R299 (FR-R299-2) — the receiver could not play it; end the cast (or Play would cast
                    // again, FR-R245-4) and open this phone's own player at the start.
                    onPlayHere = { itemId, title, kicker ->
                        // 2026-10-05 — the film goes on where the TV was, not at Jellyfin's resume point.
                        val at = cc?.sender?.status?.value?.positionMs?.let { dev.jellystructure.ravilo.ui.sessions.moveStartMs(it) }
                        cc?.sender?.stop()
                        pop()
                        push(Dest.Player(itemId = itemId, title = title, kicker = kicker, displayName = dest.displayName, startAtMs = at))
                    },
                ) }
            }

            is Dest.LiveTv -> {
                // remember(dest.channelId) — a zap/number-entry re-tune inside the player mutates the
                // SAME store instance in place (LiveTvPlayerStore.tune), it does not push a new Dest;
                // this key only matters if the caller navigates to a genuinely different channel Dest.
                val store = remember(dest.channelId) { LiveTvPlayerStore(apiClient) }
                dev.jellystructure.ravilo.ui.theme.KeepDark {   // R338 (FR-R338-2) — a player stays dark
                    LiveTvPlayerScreen(
                        channelId = dest.channelId,
                        store = store,
                        onBack = { pop() },
                    )
                }
            }

            is Dest.LiveTvGuide -> {
                // DEB-10005 (FR-15) — kept while a channel tuned from the guide plays, so Back finds the guide where it was left.
                val store = keptStore("guide:${dest.displayName}") { LiveTvGuideStore(apiClient) }
                LiveTvGuideScreen(
                    store = store,
                    displayName = dest.displayName,
                    onBack = { pop() },
                    // Bug fix: this used to replaceTop the guide itself with the LiveTv player, which
                    // dropped the guide from the stack — Back from the player then skipped straight to
                    // whatever was below the guide (Home), not back to the guide the user actually came
                    // from. push() keeps the guide on the stack so Back unwinds one screen at a time,
                    // same as tuning from anywhere else (e.g. Home's On Now row already pushes).
                    onTuneChannel = { ch -> push(Dest.LiveTv(ch.channelId, dest.displayName)) },
                    onNavSelect = { idx ->
                        when (raviloNavTarget(idx)) {
                            RaviloNavTarget.HOME -> resetTo(Dest.Home(dest.displayName))
                            RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                            RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                            RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                        }
                    },
                    onProfile = { openProfile() },
                    onSearch = { openSearchFromBar(dest.displayName) },
                )
            }

            // R304 — the phone's Profile page and its App language screen.
            is Dest.Profile -> {
                val active = MultiTokenStore.getActive()
                // FR-R304-7 — kept per viewer for the app run, so a second visit draws the last list on its first frame.
                val myListStore = keptStore("profile-mylist:${dest.displayName}") { dev.jellystructure.ravilo.ui.screens.ProfileMyListStore(apiClient) }
                dev.jellystructure.ravilo.ui.screens.ProfileScreen(
                    apiClient = apiClient,
                    myListStore = myListStore,
                    displayName = dest.displayName,
                    isAdmin = active?.isAdmin == true,
                    avatarUrl = activeAvatarUrl,
                    serverHost = apiClient.baseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                    onPhoto = { push(Dest.YourProfile(dest.displayName)) },
                    onMyListSeeAll = { push(Dest.Browse(BrowseKind.MY_LIST, dest.displayName)) },
                    onItemSelect = { openDetail(it, dest.displayName) },
                    onAppLanguage = { push(Dest.AppLanguage(dest.displayName)) },
                    onChangePassword = { push(Dest.ChangePassword(dest.displayName)) },
                    passwordRow = passwordRow,
                    onSignInTv = { push(Dest.SignInTv(dest.displayName)) },   // DEB-2233 (FR-6)
                    // DEB-4843 (FR-1) — *Samsung TV · Experimental*, after Sign in a TV; null (no row) off an Android phone.
                    onSamsungTv = if (dev.jellystructure.ravilo.ui.samsungtv.platformSamsungTv() != null) ({ push(Dest.SamsungTv(dest.displayName)) }) else null,
                    onSettings = { push(Dest.Settings(dest.displayName)) },
                    // DEB-4071 (FR-8) — *Downloads · {size}* in the Account card: this profile's total, opening the page. Only where downloads are on.
                    downloads = downloadsController?.takeIf { downloadsEnabled }?.let { dc ->
                        dev.jellystructure.ravilo.ui.screens.ProfileDownloads(
                            bytes = profileDownloadBytes,
                            onOpen = { push(Dest.Downloads(dest.displayName)) },
                        )
                    },
                    // DEB-1501 (FR-1) — the Support row, after Settings, while the flag is on.
                    onSupport = if (supportLaneOpen) ({ push(Dest.SupportList(dest.displayName)) }) else null,
                    // R191's shape: this one profile is revoked/forgotten; another cached profile goes to
                    // the picker, none goes to Login.
                    onSignedOut = { resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker) },
                    scrollToTopTick = reselectTick,
                    // R321 (FR-R321-3) — the mode card; R326 (FR-R326-3): a tap switches the mode and stays on Profile.
                    modeCard = if (modeSwitchOffered) ({
                        dev.jellystructure.ravilo.ui.music.ListeningModeCard(musicMode, withBooks = booksAvailable, onSwitch = switchListeningMode)
                    }) else null,
                )
            }

            // ─── R321/R322 — music mode ───
            is Dest.MusicListen -> {
                val loader = keptStore("mlisten:${dest.displayName}") { dev.jellystructure.ravilo.ui.music.musicListenLoader(activeUserId?.let { dev.jellystructure.ravilo.ui.music.UserMusicSnapshots(it) }) { apiClient.getMusicHome(radio = true).also { dev.jellystructure.ravilo.ui.music.MusicVersions.learn(it.versionTypes) } } }
                dev.jellystructure.ravilo.ui.music.MusicListenScreen(
                    loader = loader,
                    onProfile = { openProfile() },
                    onOpenAlbum = { id -> push(Dest.AlbumDetail(id, dest.displayName)) },
                    onOpenArtist = { id -> push(Dest.ArtistDetail(id, dest.displayName)) },
                    onSeeAllPlayed = {
                        keptStore("mbrowse:${dest.displayName}") { dev.jellystructure.ravilo.ui.music.MusicBrowseStore(apiClient, activeUserId?.let { dev.jellystructure.ravilo.ui.music.UserMusicSnapshots(it) }) }.setSort("songs", "played")
                        resetTo(Dest.MusicBrowse(dest.displayName, chip = "songs"))
                    },
                    onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) },
                    scrollToTopTick = reselectTick,
                    books = if (booksAvailable) bookStore else null,
                    onResumeBook = { id -> uiScope.launch { dev.jellystructure.ravilo.ui.music.resumeBook(apiClient, id); bookStore.refresh(id) } },
                    playAll = keptStore("mlistenplay:${dest.displayName}") { dev.jellystructure.ravilo.ui.music.PlayAll(apiClient) },
                )
            }
            is Dest.MusicBrowse -> {
                val store = keptStore("mbrowse:${dest.displayName}") { dev.jellystructure.ravilo.ui.music.MusicBrowseStore(apiClient, activeUserId?.let { dev.jellystructure.ravilo.ui.music.UserMusicSnapshots(it) }) }
                dev.jellystructure.ravilo.ui.music.MusicBrowseScreen(
                    store = store,
                    chip = dest.chip,
                    onChip = { c -> replaceTop(dest.copy(chip = c, focusInput = false)) },
                    focusInput = dest.focusInput,
                    onFocusInputConsumed = { replaceTop(dest.copy(focusInput = false)) },
                    externalQuery = if (deskSidebarShown) deskQuery else null,   // R337 — the sidebar's field
                    ownField = deskRailSearch,
                    onProfile = { openProfile() },
                    onOpenAlbum = { id -> push(Dest.AlbumDetail(id, dest.displayName)) },
                    onOpenArtist = { id -> push(Dest.ArtistDetail(id, dest.displayName)) },
                    onOpenPlaylist = { p -> push(Dest.PlaylistDetail(p.id, p.name, dest.displayName)) },
                    onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) },
                    scrollToTopTick = reselectTick,
                    books = if (booksAvailable) bookStore else null,
                    onResumeBook = { id -> uiScope.launch { dev.jellystructure.ravilo.ui.music.resumeBook(apiClient, id); bookStore.refresh(id) } },
                    onOpenBook = { id -> push(Dest.AudiobookDetail(id, dest.displayName)) },
                    onOpenBookAuthor = { id -> push(Dest.AudiobookAuthor(id, dest.displayName)) },
                )
            }
            is Dest.MusicPlaying -> {
                // FR-R322-3 — nothing playing: the last queue this phone kept (where it was), else the viewer's last-played
                // song, loaded paused and not started.
                LaunchedEffect(Unit) { restoreLastListening() }
                // DEB-2185 (FR-4) — the Playing tab is the one remote, inside the tab with the bottom nav under it.
                dev.jellystructure.ravilo.ui.screens.MusicPlayingTab(
                    cast = castActive,
                    extras = sessionRemoteExtras(),
                    onClose = { if (stack.size > 1) pop() else resetTo(homeDest(dest.displayName)) },
                )
            }
            is Dest.MusicQueue -> dev.jellystructure.ravilo.ui.music.MusicQueueScreen(
                onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) },
                onProfile = { openProfile() },
            )
            is Dest.AlbumDetail -> {
                val loader = keptStore("malbum:${dest.id}") { dev.jellystructure.ravilo.ui.music.MusicLoader { apiClient.getMusicAlbum(dest.id) } }
                dev.jellystructure.ravilo.ui.music.MusicAlbumScreen(
                    loader = loader,
                    onBack = { pop() },
                    onOpenArtist = { id -> push(Dest.ArtistDetail(id, dest.displayName)) },
                    onOpenAlbum = { id -> push(Dest.AlbumDetail(id, dest.displayName)) },
                    onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) },
                )
            }
            is Dest.ArtistDetail -> {
                val loader = keptStore("martist:${dest.id}:$lang") { dev.jellystructure.ravilo.ui.music.MusicLoader { apiClient.getMusicArtist(dest.id, lang) } }
                dev.jellystructure.ravilo.ui.music.MusicArtistScreen(
                    loader = loader,
                    onBack = { pop() },
                    onOpenAlbum = { id -> push(Dest.AlbumDetail(id, dest.displayName)) },
                    // FR-R321-11 — a music video is a video: the film player (which stops the music, FR-R322-12).
                    onPlayVideo = { v -> push(Dest.Player(itemId = v.id, title = v.title, displayName = dest.displayName, seriesId = v.id, posterUrl = v.imageUrl)) },
                    onOpenVideo = { v -> push(Dest.MusicVideoPage(v, artistName = (loader.state.value as? dev.jellystructure.ravilo.ui.music.Load.Ready)?.value?.artist?.name.orEmpty(), displayName = dest.displayName)) },   // DEB-11677 (FR-8)
                    onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) },
                    playAll = keptStore("martistplay:${dest.id}") { dev.jellystructure.ravilo.ui.music.PlayAll(apiClient) },
                    listState = keptStore("martistlist:${dest.id}:$lang") { androidx.compose.foundation.lazy.LazyListState() },   // DEB-11971
                )
            }
            // DEB-11677 (DEB-11501 FR-8) — the small page of a concert with extras. Play is the row's own play (the film player, which stops the music,
            // FR-R322-12); an extra plays as on a title's page (FR-10) and is never queued. Back is the artist page; the player's end returns here, on that extra's card.
            is Dest.MusicVideoPage -> {
                val v = dest.video
                val loader = keptStore("mvpage:${v.id}") { dev.jellystructure.ravilo.ui.music.MusicLoader { apiClient.getMovie(v.id) } }
                dev.jellystructure.ravilo.ui.music.MusicVideoPageScreen(
                    loader = loader, video = v, artistName = dest.artistName,
                    back = keptStore("mvpageback:${v.id}") { dev.jellystructure.ravilo.ui.music.MusicVideoPageReturn() },
                    onBack = { pop() },
                    onPlay = { push(Dest.Player(itemId = v.id, title = v.title, displayName = dest.displayName, seriesId = v.id, posterUrl = v.imageUrl)) },
                    onPlayExtra = { d, extra -> playExtra(extra, v.id, v.title, v.imageUrl, dest.displayName) },
                )
            }
            is Dest.AudiobookDetail -> dev.jellystructure.ravilo.ui.music.AudiobookDetailScreen(
                store = bookStore, api = apiClient, id = dest.id,
                onBack = { pop() },
                onOpenAuthor = { id -> push(Dest.AudiobookAuthor(id, dest.displayName)) },
                onOpenPlaying = { resetTo(Dest.MusicPlaying(dest.displayName)) },
            )
            is Dest.AudiobookAuthor -> dev.jellystructure.ravilo.ui.music.AudiobookAuthorScreen(
                store = bookStore, id = dest.id,
                onBack = { pop() },
                onOpenBook = { id -> push(Dest.AudiobookDetail(id, dest.displayName)) },
            )
            is Dest.PlaylistDetail -> {
                val loader = keptStore("mplaylist:${dest.id}") { dev.jellystructure.ravilo.ui.music.MusicLoader { apiClient.getMusicPlaylist(dest.id) } }
                // DEB-2254 (FR-8 to FR-12) — the page of a playlist of the viewer's own changes it through the viewer's own token.
                val playlistChanges = remember(apiClient) { apiClient.asPlaylistChanges() }
                dev.jellystructure.ravilo.ui.music.MusicPlaylistScreen(
                    id = dest.id,
                    name = dest.name,
                    loader = loader,
                    changes = playlistChanges,
                    onBack = { pop() },
                    onTrackMore = { trackSheet = it },
                    onRenamed = { n -> replaceTop(dest.copy(name = n)) },
                )
            }

            is Dest.AppLanguage -> dev.jellystructure.ravilo.ui.screens.AppLanguageScreen(
                apiClient = apiClient,
                onBack = { pop() },
            )

            // DEB-1501 — My tickets. Kept for the app run, so a list shown before the network was cut keeps its rows (FR-8).
            is Dest.SupportList -> {
                val listStore = keptStore("support-list:$activeUserId") { dev.jellystructure.ravilo.ui.support.SupportListStore(supportGateway) }
                dev.jellystructure.ravilo.ui.support.SupportListScreen(
                    store = listStore,
                    onBack = { pop() },
                    onOpen = { row -> push(Dest.SupportThread(dest.displayName, row.number)) },
                    onWrite = { push(Dest.SupportThread(dest.displayName, null)) },
                    onGone = { pop() },
                )
            }
            is Dest.SupportThread -> {
                val threadStore = remember(dest) {
                    dev.jellystructure.ravilo.ui.support.SupportThreadStore(supportGateway, dest.number, dest.seed) {
                        dev.jellystructure.ravilo.ui.support.SupportLane.readUnread(supportGateway)
                    }
                }
                dev.jellystructure.ravilo.ui.support.SupportThreadScreen(
                    store = threadStore,
                    viewerName = MultiTokenStore.getActive()?.displayName ?: dest.displayName,
                    isPhone = apiClient.platform == "phone",
                    onBack = { pop() },
                    onFiled = { t -> replaceTop(Dest.SupportThread(dest.displayName, t.ticket.number, seed = t)) },
                    // FR-5 — a 404 goes back to My tickets; the lane going closed is FR-1's pop, from the flag.
                    onGone = { pop() },
                )
            }

            // DEB-4071 (DEB-3995 FR-9, FR-10, FR-12) — the Downloads page. A device with no download surface has nothing to show: back to Profile.
            is Dest.Apps -> {
                val appsModel = dev.jellystructure.ravilo.ui.apps.TvApps.model
                if (appsModel == null) LaunchedEffect(Unit) { pop() }
                else dev.jellystructure.ravilo.ui.apps.AppsFlow(
                    model = appsModel,
                    onExit = null,   // Back on Apps is the stack's own pop
                    // FR-12 — with nobody signed in there is no bar: the screen draws sign-in's brand row and says where Back goes.
                    topBar = if (dest.signedOut) null else { navFR, onDown ->
                        dev.jellystructure.ravilo.ui.components.AppBar(
                            navItems = dev.jellystructure.ravilo.ui.screens.raviloNavItems(),
                            activeNav = -1,
                            navFR = navFR,
                            onDown = onDown,
                            onProfile = { openProfile() },
                            onSearch = { openSearchFromBar(dest.displayName) },
                            onNavSelect = { idx ->
                                when (raviloNavTarget(idx)) {
                                    RaviloNavTarget.HOME -> resetTo(homeDest(dest.displayName))
                                    RaviloNavTarget.MOVIES -> openTab(Dest.Browse(BrowseKind.MOVIES, dest.displayName))
                                    RaviloNavTarget.SERIES -> openTab(Dest.Browse(BrowseKind.SERIES, dest.displayName))
                                    RaviloNavTarget.DISCOVER -> openTab(discoverTabDest(dest.displayName, defaultDiscoverSegment(upcomingAvailable, discoverAvailable, taxonomyWalls, upcomingEmpty)))
                                }
                            },
                        )
                    },
                )
            }

            is Dest.SamsungTv -> {
                val platform = remember { dev.jellystructure.ravilo.ui.samsungtv.platformSamsungTv() }
                if (platform == null) LaunchedEffect(Unit) { replaceTop(Dest.Profile(dest.displayName)) }
                else {
                    val scope = rememberCoroutineScope()
                    val guide = remember(apiClient) { dev.jellystructure.ravilo.ui.samsungtv.SamsungGuide(platform, apiClient.asSamsungBackend(), scope) }
                    dev.jellystructure.ravilo.ui.samsungtv.SamsungGuideScreen(guide = guide, onBack = { pop() })
                }
            }

            is Dest.Downloads -> {
                // DEB-4072 (FR-11) — offline, the phone's own downloads are reachable whatever the config last said.
                val dc = downloadsController?.takeIf { downloadsEnabled || (serverOffline && it.hasPlayableDownloads()) }
                if (dc == null) LaunchedEffect(Unit) { replaceTop(Dest.Profile(dest.displayName)) }
                else dev.jellystructure.ravilo.ui.downloads.DownloadsScreen(
                    controller = dc, onBack = { pop() }, offline = serverOffline,
                    // DEB-4072 (FR-16) — a download plays in the normal player, from local storage.
                    onPlay = { r ->
                        val next = dc.nextDownloadedEpisode(r.itemId)
                        push(Dest.Player(
                            itemId = r.itemId, title = r.title, kicker = dev.jellystructure.ravilo.ui.downloads.downloadKicker(r),
                            nextEpId = next?.itemId, nextEpLabel = next?.let { dev.jellystructure.ravilo.ui.downloads.downloadKicker(it) }, nextEpTitle = next?.title,
                            displayName = dest.displayName, seriesId = r.seriesId ?: r.itemId, seriesName = r.seriesTitle, fromDownload = true,
                        ))
                    },
                )
            }

            // DEB-5841 (FR-1..FR-5) — the after-film page: no stream, no player, nothing counts down.
            is Dest.PostFilm -> dev.jellystructure.ravilo.ui.screens.PostFilmScreen(
                playedId = dest.itemId, title = dest.title, logoUrl = dest.logoUrl, logoInk = dest.logoInk,
                backdropUrl = dest.backdropUrl, related = dest.related,
                loadRelated = { apiClient.getMovie(dest.itemId).related },
                // FR-4 — the pick's own page replaces this one (it does not play); Back from it lands where the film was opened from.
                onSelect = { card ->
                    prefetchImage(imageCtx, apiClient.baseUrl, card.backdropUrl)
                    replaceTop(if (card.kind == MediaKind.SERIES) Dest.SeriesDetail(card.id, dest.displayName, card = card) else Dest.MovieDetail(card.id, dest.displayName, card = card))
                },
                onClose = { pop() },
                onBack = { pop() },
            )

            is Dest.Settings -> {
                val store = remember { SettingsStore(apiClient) }
                SettingsScreen(
                    store = store,
                    displayName = dest.displayName,
                    onSkinChange = { themeState.skin = it },
                    onThemeChange = { themeState.apply(it) },   // R338
                    // R191 — SettingsScreen already revoked/forgot just the active profile
                    // (store.signOutActiveSession()) before this fires; route to the profile picker
                    // if another cached profile remains, else all the way back to Login.
                    onSignOut = {
                        resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker)
                    },
                    onBack = { pop() },
                    // R340 — "Everyone on this TV" (store.unpairDevice() has already cleared MultiTokenStore):
                    // the server is forgotten too, so the TV starts again at server setup.
                    onSignedOutEveryone = onSignedOutEveryone,
                    onChangePassword = { push(Dest.ChangePassword(dest.displayName)) },
                    // DEB-2233 (FR-6, 2026-10-29) — only a wide web window: its avatar opens the menu, not Profile. A TV never gets it.
                    onSignInTv = if (isWebPlatform && !handset) { { push(Dest.SignInTv(dest.displayName)) } } else null,
                )
            }

            is Dest.YourProfile -> dev.jellystructure.ravilo.ui.screens.YourProfileScreen(
                apiClient = apiClient,
                displayName = dest.displayName,
                initialAvatarUrl = activeAvatarUrl,
                onBack = { pop() },
                onAvatarChanged = { activeAvatarUrl = it },
            )

            is Dest.SignInTv -> {
                val store = remember { TvApproveStore(TvClientApproveApi(apiClient)) }
                dev.jellystructure.ravilo.ui.screens.TvApproveScreen(
                    store = store,
                    displayName = dest.displayName,
                    linkCode = dest.code,
                    onBack = { pop() },
                    // FR-6 — the active profile approves; *Not you? Switch* is offered only when there is another to switch to.
                    // The code waits through the picker as a held page (DEB-1738 FR-4) and comes back on the new profile's Home.
                    onSwitch = if (MultiTokenStore.getAll().size > 1) ({ code -> heldRoute = tvLinkRoute(code); resetTo(Dest.ProfilePicker) }) else null,
                )
            }

            is Dest.ChangePassword -> {
            // DEB-1854 (FR-6a) — `/account/password` opened directly for an account managed elsewhere lands on Settings;
            // the config answer may arrive after the route does, so this watches it rather than reading it once.
            LaunchedEffect(passwordRow) { if (passwordRow.managedElsewhere) replaceTop(Dest.Settings(dest.displayName)) }
            dev.jellystructure.ravilo.ui.screens.ChangePasswordScreen(
                apiClient = apiClient,
                onBack = { pop() },
                // FR-R234-7 — this Jellyfin version never actually takes this branch (probed: tokens
                // survive a password change), but the client must still render the truth it's told,
                // not a hard-coded assumption — see ChangePasswordScreen's own doc.
                onForceSignOut = {
                    configScope.launch {
                        signOutActiveSession(apiClient)
                        resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker)
                    }
                },
            )
            }
        } } } } } // ScreenScale (DEB-3966) / CompositionLocalProvider (R337) / Box (per-dest insets, R261) / when / AnimatedContent
        // R337 (FR-R337-6) — the desktop's player bar at the content's foot.
        if (deskBarShows(dest)) dev.jellystructure.ravilo.ui.music.DesktopMusicBar(
            medium = deskMedium,
            queueOpen = queueOpen,
            onOpenPlaying = { push(Dest.MusicPlaying(destDisplayName(dest))) },
            onQueue = { queueOpen = !queueOpen },
            modifier = Modifier.align(Alignment.BottomCenter),
            queueOverlay = queueOpen && !deskLarge && deskQueueShows(dest),
            onOpenAlbum = { id -> push(Dest.AlbumDetail(id, destDisplayName(dest))) },
            onPlayingPage = dest is Dest.MusicPlaying,
            onLeavePlaying = { leavePlaying() },
            resolveAlbumId = { id -> apiClient.getMusicTrack(id)?.albumId },
        )
        val deskSession = barSession
        if (deskSession != null && deskSessionBarShows(dest)) dev.jellystructure.ravilo.ui.music.DesktopSessionBar(
            session = deskSession,
            more = dev.jellystructure.ravilo.ui.sessions.barMoreCount(sessionsNow.sessions, deskSession),
            onOpen = { s -> castController.openSession(s) },
            onMore = { castController.openSheet(music = inMusic) },
            onPlayPause = { s -> castController.sessionPlayPause(s) },
            onNext = castController.sessionNext,
            onStop = castController.sessionStop,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        // R337 (FR-R337-8) — 600–1199 dp: the queue over the content, from the right.
        if (desktop && queueOpen && !deskLarge && deskQueueShows(dest)) {
            // A click beside the panel closes it (the capsule's queue button and Esc do too).
            Box(Modifier.fillMaxSize().padding(bottom = dev.jellystructure.ravilo.ui.music.desktopMusicBarInset())
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { queueOpen = false })
            dev.jellystructure.ravilo.ui.music.DesktopQueuePanel(overlay = true, onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) }, modifier = Modifier.align(Alignment.TopEnd))
        }
        // FR-R337-2/5 — the window's own controls where Ravilo draws the frame (GNOME), and the drag area.
        // The start buttons (a desktop that keeps them on the left) are the sidebar's or the rail's while that shows; the
        // page's own toolbar moves the window on a framed page, so the strip only adds its drag area where there is none.
        if (desktop || (handset && isDesktopPlatform)) dev.jellystructure.ravilo.ui.seams.DesktopTitleStrip(
            Modifier.align(Alignment.TopCenter), startControls = !deskNavShows(dest), drag = !deskFramed(dest) && dest !is Dest.Player,   // DEB-11988 — the player draws its own drag area under its chrome (PlayerWindowDragArea)
        )
        // FR-R337-2 — the phone layout on a Mac: its 32 dp strip holds the traffic lights and moves the window.
        if (handset && isMacPlatform) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(32.dp).windowDragArea())
        } // Box (the page)
        // R337 (FR-R337-8) — 1200 dp and wider: the queue as a side panel that pushes the content.
        if (desktop && queueOpen && deskLarge && deskQueueShows(dest)) {
            dev.jellystructure.ravilo.ui.music.DesktopQueuePanel(overlay = false, onTrackMore = { trackSheet = dev.jellystructure.ravilo.ui.music.TrackSheetRequest(it) })
        }
        } // Row (R337)
        // R337 — GNOME's primary menu ☰ (FR-R337-10), the keyboard shortcuts window, and Sign out (R304's one-profile ask).
        if (deskMenuOpen) dev.jellystructure.ravilo.ui.components.DesktopPrimaryMenu(
            viewerName = MultiTokenStore.getActive()?.displayName ?: "",
            musicAvailable = musicAvailable == true,
            onDismiss = { deskMenuOpen = false },
            onMode = { deskMenuOpen = false; switchMode(it) },
            onSettings = { deskMenuOpen = false; push(Dest.Settings(destDisplayName(dest))) },
            onShortcuts = { deskMenuOpen = false; shortcutsOpen = true },
            onAbout = { deskMenuOpen = false; dev.jellystructure.ravilo.ui.seams.showAboutWindow() },
            onSignOut = { deskMenuOpen = false; deskSignOutAsk = true },
        )
        if (shortcutsOpen) dev.jellystructure.ravilo.ui.components.DesktopShortcutsOverlay(onDismiss = { shortcutsOpen = false })
        // R337 — the Settings window. Change password and Sign out are the app's own page and question: the window
        // closes and the app's window takes over.
        LaunchedEffect(activeUserId) { if (activeUserId == null) deskSettingsOpen = false }
        if (deskSettingsOpen && activeUserId != null) {
            val settingsName = MultiTokenStore.getActive()?.displayName.orEmpty()
            val settingsStore = remember(activeUserId) { SettingsStore(apiClient) }
            dev.jellystructure.ravilo.ui.seams.DesktopSettingsWindow(title = str(if (isMacPlatform) "nav.settings" else "desk.preferences"), onClose = { deskSettingsOpen = false }) {
                dev.jellystructure.ravilo.ui.screens.DesktopSettingsPanel(
                    store = settingsStore,
                    displayName = settingsName,
                    onSkinChange = { themeState.skin = it },
                    onThemeChange = { themeState.apply(it) },
                    onChangePassword = { deskSettingsOpen = false; push(Dest.ChangePassword(settingsName)) },
                    onSignOut = { deskSettingsOpen = false; deskSignOutAsk = true },
                    onClose = { deskSettingsOpen = false },
                    onSignInTv = { deskSettingsOpen = false; push(Dest.SignInTv(settingsName)) },   // DEB-2233 (FR-6, F6)
                )
            }
        }
        if (deskSignOutAsk) dev.jellystructure.ravilo.ui.screens.ConfirmOverlay(
            title = str("profile.signout_title_desk"),
            description = str("profile.signout_body"),
            confirmLabel = str("profile.signout_confirm"),
            onCancel = { deskSignOutAsk = false },
            onConfirm = {
                deskSignOutAsk = false
                uiScope.launch {
                    dev.jellystructure.ravilo.ui.screens.signOutActiveSession(apiClient)
                    resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker)
                }
            },
        )

        // R267 (FR-R267-5/-7/-10) — the phone's page navigation. Drawn HERE, as a child of the root
        // Box, deliberately outside AnimatedContent: a bar that animated in and out with every content
        // transition is exactly the two-bars-mid-slide problem R262 FR-R262-3 exists to prevent.
        //
        // No hide-on-scroll (FR-R267-10): it is the one affordance that says where you are, and a bar
        // that disappears while you read a row is a bar you have to go looking for.
        // R278 (FR-R278-2) — the page itself when it is one of the four, else the nearest one below it
        // on the stack, so a list opened from Discover keeps Discover lit. Null when nothing below it
        // answers either (My List, the account screens): the bar draws with no pill, which is honest —
        // it is none of the four.
        val pageItem = bottomItemOf(dest)
        val litItem = pageItem ?: stack.lastOrNull { bottomItemOf(it) != null }?.let { bottomItemOf(it) }
        if (handset && barShows(dest)) {
            // R274 (FR-R274-2) — includeIme = false: the bar is window furniture, so the keyboard is
            // drawn OVER it. Unioning the IME here is what made it climb onto the keyboard's top edge,
            // and (since union takes the larger side) swallowed its own navigation-bar inset on the way,
            // leaving the labels flush against the keys.
            Box(Modifier.fillMaxSize().safeAreaPadding(includeIme = false), contentAlignment = Alignment.BottomCenter) {
                RaviloBottomNav(
                    // R321 (FR-R321-4) — music mode's bar: Listen · Browse · Playing · Queue · Profile.
                    items = if (inMusic) dev.jellystructure.ravilo.ui.components.MUSIC_BAR else dev.jellystructure.ravilo.ui.components.VIDEO_BAR,
                    selected = litItem,
                    // DEB-2686 (FR-6) — under TalkBack a double tap is "activate", so the switch is an action instead.
                    profileModeAction = if (modeSwitchOffered) {
                        str(if (musicMode) "mode.switch_video" else "mode.switch_music") to { switchListeningMode(!musicMode) }
                    } else null,
                    onSelect = onBottomItem,
                )
            }
        }

        // R170 — the avatar's dropdown: My List/Settings/Switch profile/Unpair, replacing the old
        // straight-to-picker click. Rendered over whatever screen is current, same tier as the
        // debug/message overlays below.
        if (profileMenuOpen) {
            val currentDisplayName = destDisplayName(dest)
            // R261 — this root Box no longer pads itself; the menu is one of its two children (with the
            // FPS overlay below) that need it explicitly rather than through a per-destination wrapper.
            Box(Modifier.fillMaxSize().safeAreaPadding()) {
            ProfileMenu(
                apiClient = apiClient,
                // DEB-4278 — Back closes the menu onto the page it was opened from: the avatar gets focus, as on the way back from Settings.
                onClose = { profileMenuOpen = false; avatarReturn.waitOn(stack.last()) },
                onMyList = { profileMenuOpen = false; val under = stack.last(); push(Dest.Browse(BrowseKind.MY_LIST, currentDisplayName)); avatarReturn.waitOn(under) },
                onSettings = { profileMenuOpen = false; val under = stack.last(); push(Dest.Settings(currentDisplayName)); if (!isDesktopPlatform) avatarReturn.waitOn(under) },
                onSwitchProfile = { profileMenuOpen = false; val under = stack.last(); push(Dest.ProfilePicker); avatarReturn.waitOn(under) },   // DEB-9887 (FR-1)
                // DEB-1501 (FR-1) — the web's profile menu, on a window wide enough to use it: Support after Settings.
                onSupport = if (supportLaneOpen && !isTvPlatform) ({ profileMenuOpen = false; push(Dest.SupportList(currentDisplayName)) }) else null,
                onYourProfile = { profileMenuOpen = false; val under = stack.last(); push(Dest.YourProfile(currentDisplayName)); avatarReturn.waitOn(under) },
                // R191 — mirrors onUnpair's shape but only one profile was revoked/forgotten; go to
                // the picker if another cached profile remains, else all the way to Login.
                onSignedOut = {
                    profileMenuOpen = false
                    resetTo(if (MultiTokenStore.getAll().isEmpty()) Dest.Login else Dest.ProfilePicker)
                },
                onSignedOutEveryone = { profileMenuOpen = false; onSignedOutEveryone() },
            )
            }
        }
        // R245 (FR-R245-3/6) — the connecting bar and the mini bar float over every screen except the
        // three that own the picture or ARE the remote. The mini bar never dismisses while a cast runs.
        if (castActive != null && dest !is Dest.Player && dest !is Dest.LiveTv && dest !is Dest.Remote) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.align(Alignment.TopCenter)) { CastConnectingBar() }
                // R267 (FR-R267-8) — the mini bar DOCKS directly above the nav bar; the pair moves as
                // one block and the mini bar keeps its own tap target and its rule (never dismissible
                // while a cast runs). On a pushed screen, where the nav bar is absent, it returns to
                // its own inset exactly as before. Same one-place height as the content padding.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        // R278 (FR-R278-4) — the same "is there a bar" answer the content pads by.
                        .padding(bottom = (if (handset && barShows(dest)) RaviloDimens.bottomNavHeight else 0.dp) +
                            // R322 (FR-R322-10) — with a film casting too the bars stack: the cast bar on top, music under it.
                            (if (anyMusicBarOver(dest)) RaviloDimens.musicMiniBarHeight else 0.dp)),
                ) {
                    // DEB-2185 (FR-9) — the same bar as a session elsewhere (below), read from this app's own link.
                    val st = castStatusNow
                    val linkName = castDeviceNow
                    val row = dev.jellystructure.ravilo.ui.remote.rowForLink(sessionsNow.sessions, linkName)
                    if (st != null) dev.jellystructure.ravilo.ui.components.OneMiniBar(
                        item = dev.jellystructure.ravilo.ui.components.linkMiniBarItem(st, linkName.orEmpty(), row?.target?.icon),
                        more = dev.jellystructure.ravilo.ui.sessions.barMoreCount(sessionsNow.sessions, row),
                        onOpen = { push(Dest.Remote(currentDisplayNameForCast)) },
                        onMore = { castController.openSheet(music = inMusic) },
                        onPlayPause = { if (st.playing) castController.sender.pause() else castController.sender.play() },
                        card = true,
                        visible = castMiniBarVisible(castLinkNow, st),
                    )
                }
            }
        }
        // R322 (FR-R322-10) — the music mini bar docks on top of the bottom bar, where the cast mini bar docks; on a
        // detail page (no bar) it sits at the bottom inset. Tap → the Playing tab.
        if (musicMiniOver(dest)) {
            Box(Modifier.fillMaxSize().safeAreaPadding(includeIme = false), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.padding(bottom = if (handset && barShows(dest)) RaviloDimens.bottomNavHeight else 0.dp)) {
                    dev.jellystructure.ravilo.ui.music.MusicMiniBar(onOpen = {
                        if (inMusic) resetTo(Dest.MusicPlaying(destDisplayName(dest))) else push(Dest.MusicPlaying(destDisplayName(dest)))
                    })
                }
            }
        }
        // R368 (FR-R368-8) — the same slot, for a session elsewhere when nothing plays here.
        val shownSession = barSession
        if (shownSession != null && sessionBarOver(dest)) {
            Box(Modifier.fillMaxSize().safeAreaPadding(includeIme = false), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.padding(bottom = if (handset && barShows(dest)) RaviloDimens.bottomNavHeight else 0.dp)) {
                    // DEB-2185 (FR-9) — one bar: the same component the cast's slot draws.
                    dev.jellystructure.ravilo.ui.components.OneMiniBar(
                        item = dev.jellystructure.ravilo.ui.components.sessionMiniBarItem(shownSession),
                        more = dev.jellystructure.ravilo.ui.sessions.barMoreCount(sessionsNow.sessions, shownSession),
                        onOpen = { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.touch(shownSession.id); castController.openSession(shownSession) },
                        onMore = { castController.openSheet(music = inMusic) },
                        onPlayPause = { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.touch(shownSession.id); castController.sessionPlayPause(shownSession) },
                        onNext = castController.sessionNext?.let { next -> { dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.touch(shownSession.id); next(shownSession) } },
                    )
                }
            }
        }
        // DEB-7939 (FR-R372-2) — a move that never reached its new place says so, on every remote.
        dev.jellystructure.ravilo.ui.sessions.MoveFailedToastEffect(lang)
        // DEB-2254 — the song's ⋯ sheet, the playlist picker and name sheet, and the toast that answers them, on a computer
        // as well: they were drawn on the phone layout only, so a song's ⋯ opened nothing on the desktop.
        // DEB-3984 (FR-12) — the TV answers Surprise me's 204 with the same toast, so it needs the host too (it drew none).
        if (!handset && !desktop && isTvPlatform) {
            Box(Modifier.fillMaxSize().safeAreaPadding(includeIme = false)) {
                dev.jellystructure.ravilo.ui.music.MusicToastHost(40.dp)
            }
        }
        // DEB-5835 (FR-5) — the wide web layout is none of the three: it drew no toast host.
        if (!handset && !desktop && !isTvPlatform) {
            Box(Modifier.fillMaxSize().safeAreaPadding(includeIme = false)) {
                dev.jellystructure.ravilo.ui.music.MusicToastHost(40.dp)
            }
        }
        if (handset || desktop) {
            Box(Modifier.fillMaxSize().safeAreaPadding(includeIme = false)) {
                dev.jellystructure.ravilo.ui.music.MusicToastHost(
                    if (desktop) dev.jellystructure.ravilo.ui.music.desktopMusicBarInset()
                    else (if (barShows(dest)) RaviloDimens.bottomNavHeight else 0.dp) + (if (anyMusicBarOver(dest)) RaviloDimens.musicMiniBarHeight else 0.dp),
                )
            }
        }
        // DEB-11041 — the sheets are hosted wherever a song's ⋯ can be pressed: a wide browser window too.
        if (dev.jellystructure.ravilo.ui.music.hostsMusicSheets(isTvPlatform, dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily.current)) {
            // DEB-2254 (FR-3, FR-4, FR-14) — one picker and one name sheet over every music page.
            val playlistWrites = remember(apiClient) { apiClient.asPlaylistWrites() }
            dev.jellystructure.ravilo.ui.music.PlaylistHost(playlistWrites)
            // FR-R322-11 — ⋯ on a song, over every music page.
            dev.jellystructure.ravilo.ui.music.TrackActionsSheet(
                request = trackSheet,
                onDismiss = { trackSheet = null },
                onGoAlbum = { id -> push(Dest.AlbumDetail(id, destDisplayName(dest))) },
                onGoArtist = { id -> push(Dest.ArtistDetail(id, destDisplayName(dest))) },
                onFavorite = { t, fav -> setMusicFavorite(t, fav) },
                loadCopies = { id -> apiClient.getMusicCopies(id) },   // R373 (FR-R373-4)
            )
        }
        // R265 — the "Play on a TV" sheet, drawn once over every screen (incl. the player), above the bottom
        // bar AND the cast mini bar (drawn before it here, the mini bar sat on top of the open sheet — seen
        // on the Pixel 9). Every cast glyph only asks for it (CastController.openSheet).
        castActive?.let { CastSheetHost(it) }
        // FR-R245-8 — the cast remote's audio & subtitles sheet, likewise above the bottom bar.
        if (dest is Dest.Remote) dev.jellystructure.ravilo.ui.screens.OneRemoteTrackSheetHost()
        // R372 (FR-R372-6, owner decision 3) — the TV's Speakers panel: the player's button follows the viewer's group
        // session (the TV reads the session list since R372), and the panel closes with the player.
        if (isTvPlatform) {
            LaunchedEffect(Unit) {
                dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.collect { s ->
                    val t = dev.jellystructure.ravilo.ui.screens.tvSpeakersSession(s.sessions)
                    dev.jellystructure.ravilo.ui.screens.TvSpeakers.sessionId = t?.id
                    dev.jellystructure.ravilo.ui.screens.TvSpeakers.available = t != null
                    if (t == null) dev.jellystructure.ravilo.ui.screens.TvSpeakers.open = false
                }
            }
            // DEB-8494 (FR-10) — the rooms of the group the film's sound is on, from the TV's own session: the panel draws them and the engine follows the receiver onto them.
            LaunchedEffect(Unit) {
                dev.jellystructure.ravilo.ui.sessions.PlaybackSessions.state.collect { st ->
                    dev.jellystructure.ravilo.ui.seams.TvSpeakerSound.setRooms(dev.jellystructure.ravilo.ui.screens.filmSoundSession(st.sessions)?.rooms.orEmpty())
                }
            }
            // DEB-8494 (FR-1) — the Speakers button follows the film's sound: it shows while the sound is on a speaker and goes when it is back on the TV.
            LaunchedEffect(Unit) {
                dev.jellystructure.ravilo.ui.seams.TvSpeakerSound.place.collect { p ->
                    dev.jellystructure.ravilo.ui.screens.TvSpeakers.filmPlace = p
                    if (p == null && !dev.jellystructure.ravilo.ui.screens.TvSpeakers.available) dev.jellystructure.ravilo.ui.screens.TvSpeakers.open = false
                }
            }
            LaunchedEffect(stack.lastOrNull()) { if (stack.lastOrNull() !is Dest.Player) dev.jellystructure.ravilo.ui.screens.TvSpeakers.open = false }
            dev.jellystructure.ravilo.ui.screens.TvSpeakersPanelHost()
        }
        // R370 (FR-R370-4) — the same-kind ask, over every screen.
        sameKindAsk.let { a ->
            dev.jellystructure.ravilo.ui.screens.HandsetSheet(visible = a != null, onDismiss = { sameKindAsk = null }) {
                if (a != null) dev.jellystructure.ravilo.ui.sessions.SameKindAskBody(a,
                    playHereLabel = str(when { dev.jellystructure.ravilo.ui.isMacPlatform -> "cast.play_here_mac"; isDesktopPlatform -> "cast.play_here_desk"; else -> "cast.play_here" }),
                    // 2026-10-05 — the SAME title elsewhere is not a second film: *there* resumes that session, *here*
                    // moves it (R372 Play here, 2 s back). Pressing Play on Copper Static paused on the TV at 2:31 started it
                    // again at 0:00 on either side and left the other copy behind.
                    onThere = {
                        if (dev.jellystructure.ravilo.ui.sessions.sameTitle(a)) {
                            sameKindAsk = null
                            dev.jellystructure.ravilo.ui.sessions.SessionRemote.command(a.elsewhere.id, dev.jellystructure.shared.tv.SessionCommandRequest(op = "play"))
                            push(Dest.Remote(destDisplayName(stack.lastOrNull()), a.elsewhere.id))
                        } else playThere(a)
                    },
                    onHere = {
                        sameKindAsk = null
                        if (dev.jellystructure.ravilo.ui.sessions.sameTitle(a)) dev.jellystructure.ravilo.ui.sessions.SessionRemote.move(a.elsewhere.id, "here")
                        else a.playHere()
                    })
            }
        }
        // R270 (FR-R270-2) — the AirPlay caveat, once, when the picture moves to the TV (web only).
        AirPlayNoticeBar()
        // R261 — see the profile-menu comment above; the overlay itself has no inset awareness of its
        // own (a plain 6dp corner offset), so without this it could sit under a notch/status bar.
        Box(Modifier.fillMaxSize().safeAreaPadding()) { FrameTrackerOverlay(fpsOverlay) }  // R94: F5 toggles; no-op when false
        ServerMessageHost()  // R152: floats over every screen incl. the player (reads LocalServerMessages)
        UpdateToast(held = updatePlaying)  // R263 (FR-R263-5): no-op off the web; DEB-5851 (FR-9) not over a play
        // DEB-10079 (the-tv-rests FR-8, FR-9) — the resting face, above the page, the bar and every overlay; Home's feed as the store holds it, nothing fetched.
        if (isTvPlatform) {
            val idle by TvIdle.state.collectAsState()
            if (idle != IdleState.Awake) {
                val restFeed = remember {
                    val loaded = activeUserId?.let { (storeRegistry[homeStoreKey(it)] as? HomeStore)?.state?.value } as? dev.jellystructure.ravilo.ui.screens.HomeState.Loaded
                    loaded?.feed
                }
                RestingFace(restFeed)
            }
        }
        dev.jellystructure.ravilo.ui.seams.DesktopWindowFrame()  // R337 — GNOME's undecorated window: resize edges and a border
        } // Box (back-intercept)
        } // CompositionLocalProvider (live config)
    } // WithLocale
    } // RaviloTheme
}

/** R245 — the Cast SDK hands art URLs straight to the receiver and the notification, so a relative
 *  `/api/tv/image/...` path must be absolute here (RemoteImage does this itself for on-screen art). */
private fun resolveCastArt(baseUrl: String, url: String?): String? =
    url?.let { if (it.startsWith("/") && baseUrl.isNotBlank()) "$baseUrl$it" else it }

/**
 * The player destination for one series episode — the page's Play, a rail pick, Start over (R343, the context
 * carries `startOver`) or one entry of a shuffle ([plan] in play order, [at] this entry's place in it).
 */
private fun playerDestFor(
    ctx: dev.jellystructure.ravilo.ui.screens.EpisodePlayContext,
    displayName: String,
    plan: List<dev.jellystructure.ravilo.ui.screens.EpisodePlayContext>? = null,
    at: Int = 0,
): Dest.Player = Dest.Player(
    itemId        = ctx.episodeId,
    title         = ctx.episodeTitle,
    kicker        = ctx.kicker,
    nextEpId      = ctx.nextEpId,
    nextEpLabel   = ctx.nextEpLabel,
    nextEpTitle   = ctx.nextEpTitle,
    displayName   = displayName,
    episodes      = ctx.episodes,
    currentEpIndex = ctx.currentEpIndex,
    seriesEpisodes = ctx.seriesEpisodes,
    seriesId      = ctx.seriesId,
    logoUrl = ctx.logoUrl, logoInk = ctx.logoInk, seriesName = ctx.seriesName,  // R303 — the SERIES' logo, never an episode's
    originalLanguage = ctx.originalLanguage,
    segments      = ctx.segments,  // Phase 150
    posterUrl     = ctx.seriesPosterUrl,  // R194
    startOver     = ctx.startOver,   // R343
    shufflePlan   = plan, shuffleAt = at, shuffled = plan != null,   // R343
    nothingFollows = ctx.nothingFollows,   // DEB-2939
)

/** R343 (FR-R343-8) — a shuffle as the Chromecast's episode list, in play order: each entry its own id, title,
 *  `Shuffle · S02E07` kicker, still and markers. */
private fun castShuffle(plan: List<dev.jellystructure.ravilo.ui.screens.EpisodePlayContext>): List<dev.jellystructure.shared.tv.CastEpisode> {
    var posterBefore: String? = null
    return plan.map { c ->
        val e = c.episodes.getOrNull(c.currentEpIndex)
        val poster = (e?.seasonPosterUrl ?: c.seriesPosterUrl)?.takeIf { it.isNotBlank() }
        dev.jellystructure.shared.tv.CastEpisode(
            id = c.episodeId, title = c.episodeTitle, kicker = c.kicker,
            stillUrl = e?.stillUrls?.firstOrNull { it != null },
            introStartMs = c.segments.introStartMs, introEndMs = c.segments.introEndMs, creditsStartMs = c.segments.creditsStartMs,
            // DEB-8622 (FR-5) — each entry its own numbers and date; the poster only where it changes along the order (the series is the load's).
            season = e?.seasonNumber, episode = e?.episodeNumber, airDate = e?.airDate,
            posterUrl = poster?.takeIf { it != posterBefore },
        ).also { if (poster != null) posterBefore = poster }
    }
}
