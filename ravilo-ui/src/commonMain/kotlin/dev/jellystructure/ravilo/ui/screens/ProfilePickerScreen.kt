package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.ravilo.ui.components.ProfileFace
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.components.GearGlyph
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import dev.jellystructure.ravilo.ui.seams.RemoteImage
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.focus.GROW_PICTURE
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.rememberFocusPicture
import dev.jellystructure.ravilo.ui.focus.rememberPictureEdgeProbe
import dev.jellystructure.ravilo.ui.isTvPlatform
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.TvApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ─── Multi-user session model ─────────────────────────────────────────────────

/**
 * A locally-cached user session: the device token + display info.
 * The token is persisted via [MultiTokenStore]; only the active token is passed to TvApiClient.
 */
data class LocalSession(
    val userId: String,
    val displayName: String,
    val deviceToken: String,
    val isAdmin: Boolean,
    val isKids: Boolean = false,
    val avatarUrl: String? = null,
)

/** Platform-specific: persists multiple device tokens per device. */
expect object MultiTokenStore {
    fun getAll(): List<LocalSession>
    fun add(session: LocalSession)
    fun remove(userId: String)
    fun getActive(): LocalSession?
    fun setActive(userId: String)
    fun clear()
}

// ─── ProfilePickerStore ───────────────────────────────────────────────────────

sealed class ProfilePickerState {
    data class Picking(val sessions: List<LocalSession>) : ProfilePickerState()
    data object AddingUser : ProfilePickerState()
}

class ProfilePickerStore {
    private val _state = MutableStateFlow<ProfilePickerState>(
        ProfilePickerState.Picking(MultiTokenStore.getAll())
    )
    val state: StateFlow<ProfilePickerState> = _state.asStateFlow()

    fun selectProfile(session: LocalSession) {
        MultiTokenStore.setActive(session.userId)
    }

    fun showAddUser() { _state.value = ProfilePickerState.AddingUser }
    fun cancelAdd() { _state.value = ProfilePickerState.Picking(MultiTokenStore.getAll()) }

    fun removeSession(userId: String) {
        MultiTokenStore.remove(userId)
        PlaybackPrefsStore.clearProfile(userId)   // R181 — local playback memory doesn't outlive the profile
        HomeSnapshotCache.clear(userId)           // R212 — cached Home snapshot doesn't outlive the profile either
        dev.jellystructure.ravilo.ui.music.MusicSnapshots.device.clear(userId)   // DEB-4091 (FR-5) — nor does the music copy
        _state.value = ProfilePickerState.Picking(MultiTokenStore.getAll())
    }
}

// ─── ProfilePickerScreen ──────────────────────────────────────────────────────

/**
 * DEB-8770 (FR-R266-4b) — a press on *Who's watching?*: [select] makes the profile active and [open] goes to its Home, both only while
 * the picker is still the screen. A cast that took the screen first owns the active profile and the stack, so the press changes neither.
 * Returns whether the choice was acted on.
 */
internal fun chooseProfile(stillPicking: () -> Boolean, select: () -> Unit, open: () -> Unit): Boolean {
    if (!stillPicking()) return false
    select()
    open()
    return true
}

/** R213 (FR-RV-R213-1) — the picker's tag, so the baseline-profile journey can tell it from Home and take the first profile. */
object ProfilePickerTags {
    const val PICKING = "profile-picker"
}

@Composable
fun ProfilePickerScreen(
    store: ProfilePickerStore,
    apiClient: TvApiClient,
    onProfileSelected: (LocalSession) -> Unit,
    onSettings: () -> Unit = {},
    /** DEB-1933 (FR-R234-7) — the device was signed out by a password change elsewhere; says so under the title. */
    signedOutNotice: String? = null,
    /** DEB-8770 (FR-R266-4b) — is this picker still the screen? A choice that arrives after a cast took the screen is dropped whole. */
    stillPicking: () -> Boolean = { true },
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()
    // DEB-2233 (FR-11) — single sign-on's return found the picker: Ravilo Web is loaded afresh by the redirect, and a device that already has a
    // profile opens here, not on the sign-in screen the viewer left. *Add user* is where the claim is made.
    // Once, on arrival: a return nobody claims stays in the inbox, and a Cancel from *Add user* must not open it again.
    LaunchedEffect(Unit) {
        if (ssoReturnInbox.pending.value != null && !isTvPlatform && store.state.value is ProfilePickerState.Picking) store.showAddUser()
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
        when (val s = state) {
            is ProfilePickerState.Picking -> {
                // Settings is only offered once a user is active (it needs the active token);
                // at a cold-start gate with no active session it is hidden.
                val showSettings = remember(s.sessions) { MultiTokenStore.getActive() != null }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag(ProfilePickerTags.PICKING)) {
                    Text(str("profile.who"), color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    signedOutNotice?.let { noticeKey ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            str(noticeKey), color = colors.textSecondary, fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                    Spacer(Modifier.height(40.dp))
                    // R259 — was a plain Row: four tiles are wider than a phone, so the first sat flush at x = 0
                    // and "Settings" was cut off at the right edge (Pixel 9, 2026-09-17). Wraps, centred, inside
                    // the page gutter; on a TV it still lays out as one line until a household has more
                    // profiles than fit, where wrapping also beats clipping. Left/Right stay index-based.
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        // DEB-4912 (FR-12) — with the hook on, Apps is one tile away from the picker: Wi-Fi and the stock home stay reachable.
                        val openApps = dev.jellystructure.ravilo.ui.components.LocalOpenApps.current
                        val extras = 1 + (if (showSettings) 1 else 0) + (if (openApps != null) 1 else 0)   // Add user (+ Settings) (+ Apps)
                        val frs = remember(s.sessions.size, showSettings, openApps != null) {
                            List(s.sessions.size + extras) { FocusRequester() }
                        }
                        val addIdx = s.sessions.size
                        val settingsIdx = addIdx + 1
                        val appsIdx = if (showSettings) settingsIdx + 1 else addIdx + 1
                        LaunchedEffect(Unit) { runCatching { frs.firstOrNull()?.requestFocus() } }

                        s.sessions.forEachIndexed { i, session ->
                            ProfileTile(
                                session = session,
                                focusRequester = frs[i],
                                onLeft  = { if (i > 0) frs[i - 1].requestFocus() },
                                onRight = { frs[i + 1].requestFocus() },
                                onSelect = { chooseProfile(stillPicking, { store.selectProfile(session) }) { onProfileSelected(session) } },
                            )
                        }

                        // "Add user" tile
                        AddUserTile(
                            focusRequester = frs[addIdx],
                            onLeft  = { if (s.sessions.isNotEmpty()) frs[s.sessions.lastIndex].requestFocus() },
                            onRight = { if (showSettings) frs[settingsIdx].requestFocus() else if (openApps != null) frs[appsIdx].requestFocus() },
                            onSelect = { store.showAddUser() },
                        )

                        // "Settings" tile (only with an active session)
                        if (showSettings) {
                            ActionTile(
                                glyph = { tint -> GearGlyph(tint, 30.dp) },   // R315 — drawn, not typed
                                label = str("nav.settings"),
                                focusRequester = frs[settingsIdx],
                                onLeft  = { frs[addIdx].requestFocus() },
                                onRight = { if (openApps != null) frs[appsIdx].requestFocus() },
                                onSelect = onSettings,
                            )
                        }

                        if (openApps != null) {
                            ActionTile(
                                glyph = { tint -> dev.jellystructure.ravilo.ui.components.AppsGlyph(tint, androidx.compose.ui.Modifier.size(30.dp)) },
                                label = str("nav.apps"),
                                focusRequester = frs[appsIdx],
                                onLeft  = { frs[appsIdx - 1].requestFocus() },
                                onSelect = openApps,
                            )
                        }
                    }
                }
            }

            is ProfilePickerState.AddingUser -> {
                // R175 — reuse LoginScreen to add a user; LoginStore caches the token via
                // MultiTokenStore and switches the active profile to it, so a successful sign-in
                // here navigates on (same as tapping a tile) rather than just returning to the picker.
                val loginStore = remember { LoginStore(apiClient) }
                // Found live 2026-10-09 — Cancel is part of the form (under Sign in), so it scrolls with it inside what the
                // system keyboard leaves; as an overlay pinned to the foot it drew over Sign in with the keyboard up.
                val onAddedSignedIn = {
                    val active = MultiTokenStore.getActive()
                    if (active != null) { if (stillPicking()) onProfileSelected(active) } else store.cancelAdd()
                }
                val passwordForm: @Composable () -> Unit = {
                    LoginScreen(store = loginStore, onSignedIn = onAddedSignedIn, onCancel = { store.cancelAdd() })
                }
                // DEB-2233 (FR-4, FR-5) — on a TV, *Add user* opens the code and QR; Back returns to the picker.
                if (isTvPlatform) TvSignInScreen(
                    apiClient = apiClient, onSignedIn = onAddedSignedIn, onBack = { store.cancelAdd() }, passwordForm = passwordForm,
                ) else passwordForm()
            }
        }
    }
}

@Composable
private fun ProfileTile(
    session: LocalSession,
    focusRequester: FocusRequester,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onSelect: () -> Unit,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    // DEB-11329 (FR-7) — an avatar in focus grows 1.10 and draws one 3 dp line in the ring colour inside its circle: nothing outside it.
    val probe = rememberPictureEdgeProbe(session.avatarUrl)   // DEB-11706 — the line takes `ringDeep` on a light photo; a letter-on-gradient avatar has no bitmap and keeps `focusRing`
    val picture = rememberFocusPicture(focused, CircleShape, colors.focusRing, GROW_PICTURE, deep = colors.ringDeep, probe = probe)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.dpadFocusable(
            focusRequester = focusRequester,
            onFocused = { focused = true },
            onBlurred = { focused = false },
            onLeft = onLeft,
            onRight = onRight,
            onSelect = onSelect,
        ),
    ) {
        val avatarUrl = session.avatarUrl
        ProfileFace(session.userId, session.displayName, avatarUrl, 96.dp, picture.modifier, onLoaded = { probe.onLoaded(it) })
        Spacer(Modifier.height(12.dp))
        Text(session.displayName, color = if (focused) colors.text else colors.textSecondary, fontSize = 14.sp)
        if (session.isAdmin) {
            Spacer(Modifier.height(4.dp))
            Text(str("profile.admin"), color = colors.accent, fontSize = 11.sp)
        } else if (session.isKids) {
            Spacer(Modifier.height(4.dp))
            Text(str("profile.kids"), color = colors.accent, fontSize = 11.sp)
        }
    }
}

@Composable
private fun AddUserTile(
    focusRequester: FocusRequester,
    onLeft: () -> Unit,
    onSelect: () -> Unit,
    onRight: () -> Unit = {},
) = ActionTile(
    glyph = { tint -> Text("+", color = tint, fontSize = 36.sp, fontWeight = FontWeight.Thin) },
    label = str("profile.add_user"),
    focusRequester = focusRequester,
    onLeft = onLeft,
    onRight = onRight,
    onSelect = onSelect,
)

@Composable
private fun ActionTile(
    glyph: @Composable (tint: androidx.compose.ui.graphics.Color) -> Unit,
    label: String,
    focusRequester: FocusRequester,
    onLeft: () -> Unit,
    onSelect: () -> Unit,
    onRight: () -> Unit = {},
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.dpadFocusable(
            focusRequester = focusRequester,
            onFocused = { focused = true },
            onBlurred = { focused = false },
            onLeft = onLeft,
            onRight = onRight,
            onSelect = onSelect,
        ),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .background(colors.surfaceVariant, CircleShape)
                .focusRing(focused, CircleShape, colors.focusRing, 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            glyph(if (focused) colors.text else colors.textSecondary)
        }
        Spacer(Modifier.height(12.dp))
        Text(label, color = if (focused) colors.text else colors.textSecondary, fontSize = 14.sp)
    }
}
