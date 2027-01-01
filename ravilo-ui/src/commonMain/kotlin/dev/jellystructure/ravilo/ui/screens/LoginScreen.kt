package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.graphics.Color
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.DeviceIdStore
import dev.jellystructure.ravilo.ui.TokenStore
import dev.jellystructure.ravilo.ui.deviceDisplayName
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.components.InstallCardIfEligible
import dev.jellystructure.ravilo.ui.components.LoadErrorKind
import dev.jellystructure.ravilo.ui.components.MacDiagnosis
import dev.jellystructure.ravilo.ui.components.handCursor
import dev.jellystructure.ravilo.ui.components.loadErrorBodyKey
import dev.jellystructure.ravilo.ui.components.loadErrorTitleKey
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.seams.reportTextFieldFocus
import dev.jellystructure.ravilo.ui.seams.rememberSsoPlatform
import dev.jellystructure.ravilo.ui.components.rememberRowLook
import dev.jellystructure.ravilo.ui.components.fieldCaretColor
import dev.jellystructure.ravilo.ui.components.RaviloButton
import dev.jellystructure.ravilo.ui.components.ButtonStyle
import dev.jellystructure.ravilo.ui.theme.LayoutFamily
import dev.jellystructure.ravilo.ui.theme.LocalLayoutFamily
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.PairResult
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** R348/R349 — test tags for the sign-in form (the Robolectric keyboard and D-pad tests find the fields by them). */
object LoginTags {
    const val USERNAME = "login-username"
    const val PASSWORD = "login-password"
    const val SIGN_IN = "login-sign-in"
    const val CHANGE_SERVER = "login-change-server"
    const val CANCEL = "login-cancel"
    /** DEB-6523 (FR-5) — the not-available line and its Retry, drawn in place of the form when the server signs in with single sign-on only and offers none. */
    const val SSO_UNAVAILABLE = "login-sso-unavailable"
    const val SSO_RETRY = "login-sso-retry"
}

/** Phase 141/R175 — replaces the retired code-pairing flow (see git history for `PairingScreen`). */
enum class LoginErrorKind { REQUIRED, INVALID, UNREACHABLE }

sealed class LoginState {
    data object Idle : LoginState()
    data object SigningIn : LoginState()
    data class Success(val displayName: String) : LoginState()
    data class Errored(val kind: LoginErrorKind) : LoginState()
}

class LoginStore(
    private val apiClient: TvApiClient,
    /** DEB-2233 (FR-6) — the page held through this sign-in, and where a single sign-on round trip that reloaded the page gives it back. */
    heldRoute: () -> String? = { null },
    onHeldRestored: (String) -> Unit = {},
    /** DEB-6523 (FR-5) — the process-wide gate on a start by itself; a test passes its own. */
    autoStart: SsoAutoStart = SsoAutoStart.process,
) {
    // R225 — read by LoginScreen's server indicator, so it reflects exactly what this store's client
    // is actually using rather than being threaded a second value that could drift from it.
    val baseUrl: String get() = apiClient.baseUrl
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<LoginState>(LoginState.Idle)
    val state: StateFlow<LoginState> = _state.asStateFlow()

    /** DEB-2233 (FR-12) — *Sign in with ‹name›*. A claim's [PairResult] is stored exactly as a password sign-in's is. */
    val sso = SsoSignInStore(
        api = TvSsoApi(apiClient), scope = scope, deviceId = { DeviceIdStore.get() }, deviceName = { deviceDisplayName() },
        onPaired = { r -> persistSignIn(r); _state.value = LoginState.Success(r.session.displayName) },
        heldRoute = heldRoute, onHeldRestored = onHeldRestored, autoStart = autoStart,
    )

    private val _ssoOnlyRefusals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** DEB-7285 (FR-6) — one emission per 403 `sso_only` that [signIn] handed to the host instead of redrawing by (see its `handOff`). */
    val ssoOnlyRefusals: SharedFlow<Unit> = _ssoOnlyRefusals

    /** [handOff] — the host has a code screen to return to (a TV's [TvSignInScreen]): a 403 `sso_only` is reported on [ssoOnlyRefusals] and the list is not read here, because the code screen asks again and draws by its own answer. */
    fun signIn(username: String, password: String, handOff: Boolean = false) {
        if (username.isBlank() || password.isBlank()) {
            _state.value = LoginState.Errored(LoginErrorKind.REQUIRED)
            return
        }
        _state.value = LoginState.SigningIn
        scope.launch {
            val result = runCatching {
                apiClient.login(username, password, DeviceIdStore.get(), deviceDisplayName())
            }
            result.fold(
                onSuccess = { r ->
                    persistSignIn(r)
                    _state.value = LoginState.Success(r.session.displayName)
                },
                onFailure = { e ->
                    val http = e as? TvApiError.Http
                    if (http?.isSsoOnly == true && handOff) {
                        // DEB-7285 (FR-6) — a TV starts no provider itself, so FR-5's redraw would draw buttons that start nothing: back to the code screen.
                        _state.value = LoginState.Idle
                        _ssoOnlyRefusals.tryEmit(Unit)
                    } else if (http?.isSsoOnly == true) {
                        // DEB-6523 (FR-5) — not a wrong password and not an unreachable server: the server signs in with single sign-on only, so the list is read again and the screen redraws by it.
                        _state.value = LoginState.Idle
                        sso.refresh()
                    } else {
                        _state.value = LoginState.Errored(if (http?.status == 401) LoginErrorKind.INVALID else LoginErrorKind.UNREACHABLE)
                    }
                },
            )
        }
    }

    /** Back to the editable form after an error, keeping whatever the user typed. */
    fun dismissError() { _state.value = LoginState.Idle }
}

/**
 * Persist token + append the profile so the session survives app restart — same shape the retired pairing flow wrote
 * (MultiTokenStore is unchanged) — and switch to it: every entry point (first launch, ProfilePicker's Add-user tile,
 * ProfileMenu's Add-user row) lands the viewer on the freshly signed-in profile. DEB-2233 (FR-5) — the TV's code sign-in
 * ([TvSignInStore]) stores its `PairResult` through this too, "exactly as a password sign-in does".
 */
internal fun persistSignIn(r: PairResult) {
    SsoAutoStart.process.disarm()   // DEB-6523 (FR-5) — whatever signs in, a sign-in screen after it is not a fresh arrival
    TokenStore.set(r.deviceToken)
    MultiTokenStore.add(LocalSession(
        userId = r.session.userId,
        displayName = r.session.displayName,
        deviceToken = r.deviceToken,
        isAdmin = r.session.isAdmin,
        isKids = r.session.isKids,
        avatarUrl = r.session.avatarUrl,
    ))
    MultiTokenStore.setActive(r.session.userId)
}

/** DEB-7285 (FR-6) — set by the host that has a code screen to go back to (the TV's [TvSignInScreen]); a [LoginScreen] inside it hands a 403 `sso_only` to this instead of redrawing. Null everywhere else. */
internal val LocalOnSsoOnlyRefusal = compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun LoginScreen(
    store: LoginStore,
    onSignedIn: () -> Unit,
    onChangeServer: () -> Unit = {},
    /** R175 (found live 2026-10-09) — *Add user* is escapable: a Cancel in the form's own flow, under Sign in. It used
     *  to be an overlay pinned to the screen's foot, which the system keyboard pushed up over *Sign in*. */
    onCancel: (() -> Unit)? = null,
    /** DEB-1933 (FR-R234-7) — the device was signed out by a password change elsewhere; says so under the title. */
    signedOutNotice: String? = null,
    /** DEB-6523 (FR-5) — this is the sign-in screen reached with no profile on the device (not *Add profile*): with single sign-on only and one provider, it may start that provider by itself, once per process. */
    freshArrival: Boolean = false,
) {
    val colors = RaviloTheme.colors
    val state by store.state.collectAsState()

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val usernameFR = remember { FocusRequester() }
    val passwordFR = remember { FocusRequester() }
    val signInFR = remember { FocusRequester() }
    val changeServerFR = remember { FocusRequester() }
    val cancelFR = remember { FocusRequester() }
    // DEB-2233 (FR-12) — the buttons, from the names the server lists; none on a TV (no platform) and none when it lists none.
    val ssoPlatform = rememberSsoPlatform()
    val ssoNames by store.sso.providers.collectAsState()
    val ssoState by store.sso.state.collectAsState()
    val ssoFRs = remember(ssoNames) { ssoNames.map { FocusRequester() } }
    val ssoCancelFR = remember { FocusRequester() }
    // DEB-6523 (FR-5) — the server signs in with single sign-on only: no fields, no divider, and the buttons (or the line that says there are none) are the screen.
    val passwordSignIn by store.sso.passwordSignIn.collectAsState()
    val ssoOnly = !passwordSignIn
    val retryFR = remember { FocusRequester() }
    val closeTabText = str("ssopage.close_tab")
    // FR-11 — the attempt's secret lives in this screen's saved state (a process death while the Custom Tab is open) and nowhere else.
    val savedAttempt = rememberSaveable { mutableStateOf("") }
    LaunchedEffect(ssoPlatform) {
        store.sso.onAttemptChanged = { savedAttempt.value = it?.encode().orEmpty() }
        store.sso.attach(ssoPlatform, SsoAttempt.decode(savedAttempt.value), fresh = freshArrival, closeTabText = closeTabText)
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    // R350 re-test (FR-R350-15) — on a TV each field is focused first (a ring, no keyboard) and edited on OK.
    val usernameEdit = rememberOkToEdit()
    val passwordEdit = rememberOkToEdit()

    LaunchedEffect(Unit) { awaitFieldReady(); runCatching { usernameFR.requestFocus() } }   // R350 re-test — see OkToEdit
    // DEB-6523 (FR-5) — with no fields, the first thing to focus is the first button, or Retry.
    LaunchedEffect(ssoOnly, ssoNames, ssoState is SsoState.Waiting) {
        if (ssoOnly && ssoState !is SsoState.Waiting) { awaitFieldReady(); runCatching { (ssoFRs.firstOrNull() ?: retryFR).requestFocus() } }
    }

    LaunchedEffect(state) {
        if (state is LoginState.Success) {
            delay(1_200)
            onSignedIn()
        }
    }

    // DEB-9890 (FR-1) — Sign in is disabled while it is signing in, so the focus it held is gone by the time the error draws and would fall to *Wrong server?*: a wrong password puts it back on the password, any other error on Sign in.
    LaunchedEffect(state) {
        (state as? LoginState.Errored)?.let { e ->
            runCatching { (if (e.kind == LoginErrorKind.INVALID) passwordFR else signInFR).requestFocus() }
        }
    }

    val onSsoOnlyRefusal = LocalOnSsoOnlyRefusal.current
    LaunchedEffect(store, onSsoOnlyRefusal) {
        if (onSsoOnlyRefusal != null) store.ssoOnlyRefusals.collect { onSsoOnlyRefusal() }
    }

    fun submit() {
        keyboardController?.hide()
        store.signIn(username, password, handOff = onSsoOnlyRefusal != null)
    }

    // R349 (FR-R349-1) — scrolls inside what the system keyboard leaves; centred as before while it all fits.
    KeyboardAwareForm(modifier = Modifier.background(colors.background)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(40.dp).width(420.dp)) {
            Text("Ravilo", color = colors.accent, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Spacer(Modifier.height(16.dp))

            when (val s = state) {
                is LoginState.Success -> {
                    Spacer(Modifier.height(32.dp))
                    Text(
                        "✓ ${str("login.success", mapOf("name" to s.displayName))}",
                        color = colors.badgeWatched, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                else -> if (ssoState is SsoState.Waiting) {
                    SsoWaiting(cancelRequester = ssoCancelFR, onCancel = { store.sso.cancel() })
                    LaunchedEffect(Unit) { runCatching { ssoCancelFR.requestFocus() } }
                } else {
                    Text(str("login.title"), color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    // DEB-6523 (FR-5) — that line tells the viewer to type a username and password, which is the confusion the setting exists to end.
                    if (!ssoOnly) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            str("login.subtitle"), color = colors.textSecondary, fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    signedOutNotice?.let { noticeKey ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            str(noticeKey), color = colors.accent, fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(28.dp))

                    val locked = s is LoginState.SigningIn
                    if (ssoNames.isNotEmpty()) {
                        SsoButtons(
                            names = ssoNames, requesters = ssoFRs, enabled = !locked && ssoState !is SsoState.Starting,
                            onChosen = { name -> keyboardController?.hide(); store.sso.start(name, closeTabText) },
                            onUpFromFirst = {},
                            onDownFromLast = { if (!ssoOnly) usernameFR.requestFocus() else if (onCancel != null) cancelFR.requestFocus() else changeServerFR.requestFocus() },
                            withDivider = !ssoOnly, primary = ssoOnly,
                        )
                    }
                    (ssoState as? SsoState.Errored)?.let { e ->
                        Text(
                            str(if (e.kind == SsoErrorKind.UNREACHABLE) "login.error_unreachable" else "sso.failed"),
                            color = colors.badgeNew, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.testTag(SsoTags.ERROR),
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    if (ssoOnly) {
                        // DEB-6523 (FR-5) — no provider to offer (the list is empty, or every start answered unavailable): a line and Retry, never the form.
                        if (ssoNames.isEmpty()) {
                            Text(
                                str("login.sso_unavailable"), color = colors.text, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.testTag(LoginTags.SSO_UNAVAILABLE),
                            )
                            Spacer(Modifier.height(20.dp))
                            LoginButton(
                                label = str("action.retry"), focusRequester = retryFR, enabled = true, tag = LoginTags.SSO_RETRY,
                                onSelect = { store.sso.refresh() }, onUp = {},
                                onDown = { if (onCancel != null) cancelFR.requestFocus() else changeServerFR.requestFocus() },
                            )
                        }
                    } else {
                    LoginField(
                        label = str("login.username"),
                        value = username,
                        onValueChange = { username = it },
                        focusRequester = usernameFR,
                        edit = usernameEdit,
                        tag = LoginTags.USERNAME,
                        enabled = !locked,
                        imeAction = ImeAction.Next,
                        // The keyboard's Next: the viewer is typing, so the password field takes the typing on.
                        onImeAction = { passwordEdit.continueTyping(); passwordFR.requestFocus() },
                        onMoveUp = if (ssoFRs.isNotEmpty()) ({ ssoFRs.last().requestFocus() }) else null,
                        onMoveDown = { passwordFR.requestFocus() },
                    )
                    Spacer(Modifier.height(14.dp))
                    LoginField(
                        label = str("login.password"),
                        value = password,
                        onValueChange = { password = it },
                        focusRequester = passwordFR,
                        edit = passwordEdit,
                        tag = LoginTags.PASSWORD,
                        enabled = !locked,
                        masked = true,
                        imeAction = ImeAction.Done,
                        onImeAction = { submit() },
                        onMoveUp = { usernameFR.requestFocus() },
                        onMoveDown = { signInFR.requestFocus() },
                    )

                    if (s is LoginState.Errored) {
                        Spacer(Modifier.height(14.dp))
                        // R385 (FR-R385-5) — this is one of the three places the Mac showed "try again" for a state no
                        // number of tries could change. Where the app can name the cause, it says that instead; the
                        // form itself is untouched, so what the viewer typed is still there either way.
                        val mac = if (s.kind == LoginErrorKind.UNREACHABLE) MacDiagnosis.refinedUnreachable() else null
                        if (mac != null) {
                            Text(
                                str(loadErrorTitleKey(mac)), color = colors.badgeNew, fontSize = 14.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            loadErrorBodyKey(mac)?.let { key ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    str(key), color = colors.textSecondary, fontSize = 13.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                            // The way to the pane, as a line rather than a focusable: the sign-in form's D-pad chain is
                            // explicit (R349) and this surface is a Mac, where a click needs no focus.
                            if (mac == LoadErrorKind.MAC_LOCAL_NETWORK) MacDiagnosis.openLocalNetworkSettings?.let { open ->
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    str("mac.open_settings"), color = colors.accent, fontSize = 13.sp,
                                    modifier = Modifier.handCursor().clickable(onClick = open),
                                )
                            }
                        } else Text(
                            when (s.kind) {
                                LoginErrorKind.REQUIRED -> str("login.error_required")
                                LoginErrorKind.INVALID -> str("login.error_invalid")
                                LoginErrorKind.UNREACHABLE -> str("login.error_unreachable")
                            },
                            color = colors.badgeNew, fontSize = 13.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }

                    Spacer(Modifier.height(28.dp))
                    LoginButton(
                        label = if (locked) str("login.signing_in") else str("login.sign_in"),
                        focusRequester = signInFR,
                        enabled = !locked,
                        onSelect = { submit() },
                        // R349 (FR-R349-3) — explicit, whatever the height the keyboard leaves.
                        onUp = { passwordFR.requestFocus() },
                        onDown = { if (onCancel != null) cancelFR.requestFocus() else changeServerFR.requestFocus() },
                    )
                    }

                    if (onCancel != null) {
                        Spacer(Modifier.height(12.dp))
                        LoginLink(
                            label = str("profile.cancel"), tag = LoginTags.CANCEL, focusRequester = cancelFR,
                            onSelect = onCancel, onBack = onCancel,
                            onUp = { if (ssoOnly) (ssoFRs.lastOrNull() ?: retryFR).requestFocus() else if (locked) passwordFR.requestFocus() else signInFR.requestFocus() },
                            onDown = { changeServerFR.requestFocus() },
                            fontSize = 14,
                        )
                    }

                    Spacer(Modifier.height(18.dp))
                    LoginLink(
                        label = str("login.change_server"), tag = LoginTags.CHANGE_SERVER,
                        focusRequester = changeServerFR,
                        onSelect = onChangeServer,
                        onUp = {
                            if (onCancel != null) cancelFR.requestFocus()
                            else if (ssoOnly) (ssoFRs.lastOrNull() ?: retryFR).requestFocus()
                            else if (locked) passwordFR.requestFocus() else signInFR.requestFocus()
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    ServerIndicator(store.baseUrl)

                    // R263 (FR-R263-8) — auto-shown at most once per device; a no-op on every platform
                    // but the web, and there only in a browser tab under 900 dp (never standalone).
                    Spacer(Modifier.height(24.dp))
                    InstallCardIfEligible()
                }
            }
        }
    }
}

@Composable
internal fun LoginField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    edit: OkToEdit,
    tag: String,
    enabled: Boolean,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    masked: Boolean = false,
    // Bug fix (found via live TV testing) — the on-screen keyboard's own Next/Done glyph moved focus
    // fine, but with the keyboard dismissed (e.g. a remote's Back key closes it, common muscle memory)
    // a bare focused BasicTextField swallows Up/Down for cursor movement, so there was no way to reach
    // the other field with the D-pad alone — the viewer was stuck re-opening the same field's keyboard,
    // and a second Back press popped the whole Login screen (losing anything typed) instead of doing
    // nothing. These callbacks fire on a hardware Up/Down key regardless of keyboard visibility, letting
    // the D-pad move between fields the same way it does everywhere else in this app.
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // R349 (FR-R349-2) — the label and the box come into view together while the field has focus.
    val fieldShape = RoundedCornerShape(12.dp)
    val fieldLook = rememberRowLook(edit.focused, fieldShape, colors, colors.surfaceVariant,
        Modifier.background(colors.surfaceVariant, fieldShape).focusRing(edit.focused, fieldShape, colors.focusRing, 3.dp))
    Column(modifier = Modifier.fillMaxWidth().keepInViewWhileFocused()) {
        Text(label, color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.testTag("$tag-label"))
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                // DEB-11330 (FR-4) — on the TV a focused field is the white face (text and placeholder `faceInk`, caret `accentDim`); elsewhere the box and ring stay.
                .then(fieldLook.surface)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Native IME text field (matches SearchScreen) — no reusable on-screen keyboard exists in
            // this codebase. The OS keyboard handles D-pad/remote text entry while it's shown; the
            // onPreviewKeyEvent below covers Up/Down once it's dismissed (see the onMoveUp/onMoveDown doc).
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                readOnly = edit.readOnly,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag(tag)
                    .reportTextFieldFocus()
                    // R350 re-test (FR-R350-15) — on a TV, D-pad focus never opens the keyboard; OK does.
                    .okToEdit(edit, keyboard)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionUp -> onMoveUp?.let { it(); true } ?: false
                            Key.DirectionDown -> onMoveDown?.let { it(); true } ?: false
                            else -> false
                        }
                    },
                textStyle = TextStyle(color = if (fieldLook.tv && edit.focused) colors.faceInk else colors.text, fontSize = 16.sp),
                singleLine = true,
                visualTransformation = if (masked) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                // R348 — a password field must say so to the keyboard, not only draw dots.
                keyboardOptions = if (masked) secretKeyboardOptions(imeAction) else handleKeyboardOptions(imeAction),
                keyboardActions = KeyboardActions(
                    onNext = { onImeAction() },
                    onDone = { onImeAction() },
                ),
                cursorBrush = SolidColor(fieldCaretColor(colors, fieldLook.tv)),
            )
        }
    }
}

// R225 — read-only reflection of what LoginStore's TvApiClient is actually pointed at (host only, no
// scheme — matches ServerSetupScreen's separate host/useHttps fields). Never focusable/actionable;
// ChangeServerLink above it is the only way to act on this.
@Composable
private fun ServerIndicator(baseUrl: String) {
    val colors = RaviloTheme.colors
    val host = baseUrl.substringAfter("://").trimEnd('/')
    if (host.isBlank()) return
    Text(host, color = colors.textSecondary, fontSize = 11.sp)
}

// R349 (FR-R349-5) — focused, the link is a filled pill like Sign in (accent, onAccent text, focus ring); a colour
// change alone read as unfocused from a sofa. Down from *Change server* stays put: it is the last focusable on the screen.
@Composable
private fun LoginLink(
    label: String, tag: String, focusRequester: FocusRequester, onSelect: () -> Unit, onUp: () -> Unit,
    onDown: () -> Unit = {}, onBack: (() -> Unit)? = null, fontSize: Int = 12,
) {
    val colors = RaviloTheme.colors
    var focused by rememberFocusVisual()
    val shape = RoundedCornerShape(16.dp)
    // DEB-11330 (FR-1, FR-3) — on the TV a text link is the white face with the word `faceInk`, grown 1.05; the other layouts keep the accent pill.
    val look = rememberRowLook(focused, shape, colors, Color.Transparent,
        Modifier.focusRing(focused, shape, colors.focusRing, 2.dp, fillFocused = colors.accent, fillResting = Color.Transparent), grow = 1.05f)
    Box(
        modifier = Modifier
            .testTag(tag)
            .then(look.surface)
            .dpadFocusable(
                focusRequester = focusRequester, onFocused = { focused = true }, onBlurred = { focused = false },
                onSelect = onSelect, onUp = onUp, onDown = onDown, onBack = onBack,
            )
            .padding(vertical = 6.dp, horizontal = 14.dp)
            .then(look.ink()),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (focused) colors.onAccent else colors.textSecondary,
            fontSize = fontSize.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun LoginButton(label: String, focusRequester: FocusRequester, enabled: Boolean, onSelect: () -> Unit, onUp: () -> Unit, onDown: () -> Unit, tag: String = LoginTags.SIGN_IN) {
    val colors = RaviloTheme.colors
    // DEB-11330 (FR-2) — on the TV an enabled Sign in is the primary RaviloButton (white face in focus); the other layouts and a disabled one keep the box.
    if (enabled && LocalLayoutFamily.current == LayoutFamily.TV) {
        RaviloButton(label, focusRequester, ButtonStyle.PRIMARY, Modifier.fillMaxWidth().testTag(tag), onSelect = onSelect, onUp = onUp, onDown = onDown)
        return
    }
    var focused by rememberFocusVisual()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .background(
                if (!enabled) colors.surfaceVariant else if (focused) colors.accent else colors.surfaceVariant,
                RoundedCornerShape(10.dp),
            )
            .focusRing(focused && enabled, RoundedCornerShape(10.dp), colors.focusRing, 2.dp)
            .then(
                if (enabled) {
                    Modifier.dpadFocusable(
                        focusRequester = focusRequester,
                        onFocused = { focused = true },
                        onBlurred = { focused = false },
                        onSelect = onSelect,
                        onUp = onUp,
                        onDown = onDown,
                    )
                } else Modifier
            )
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (!enabled) colors.textSecondary else if (focused) colors.onAccent else colors.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
