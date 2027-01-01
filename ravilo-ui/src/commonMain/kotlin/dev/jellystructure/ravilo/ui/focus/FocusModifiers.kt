package dev.jellystructure.ravilo.ui.focus

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.jellystructure.ravilo.ui.PlatformBackHandler
import dev.jellystructure.ravilo.ui.isTvPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Physical remote / keyboard media-transport keys (R44). Distinct from D-pad/OK so the player can
 * react to them no matter which on-screen control is focused, even with the chrome hidden.
 */
enum class MediaKey { PLAY_PAUSE, PLAY, PAUSE, STOP, FAST_FORWARD, REWIND, NEXT, PREVIOUS }

/**
 * R361 (dev review item 3) — whether focus actually moved. In Compose 1.9 `FocusRequester.requestFocus()` on a
 * requester with no attached node does **not** throw: it logs `FocusRelatedWarning` and returns `false` (the
 * `Unit` overload is hidden, so Kotlin calls the `Boolean` one). `runCatching { … }.isSuccess` is therefore `true`
 * whether focus moved or not, which made the retry loops below stop after their first, failed try. Read the
 * `Boolean`; a throw (older runtimes, a detached node mid-recomposition) still counts as a miss.
 */
fun FocusRequester.tryRequestFocus(): Boolean = runCatching { requestFocus() }.getOrDefault(false)

/**
 * R361 (FR-R361-1) — the suspending form of [requestFocusRetrying], for code already inside a coroutine (a
 * `LaunchedEffect` that has just scrolled its target into view): tries now, then once per frame for up to
 * [maxFrames] frames, and says whether focus moved.
 */
suspend fun FocusRequester.requestFocusAwaiting(maxFrames: Int = 30): Boolean {
    if (tryRequestFocus()) return true
    repeat(maxFrames) {
        withFrameNanos {}
        if (tryRequestFocus()) return true
    }
    return false
}

/**
 * R362 (FR-R362-3) — the one way to focus an item of a lazy list from a key handler: scroll the item into view only if
 * it is not fully visible, await the layout, then request it with the bounded retry; if it still cannot be focused,
 * run [fallback] (a native `moveFocus`, typically), so a key that was consumed always lands focus somewhere.
 */
suspend fun scrollThenFocus(
    state: androidx.compose.foundation.lazy.LazyListState,
    index: Int,
    requester: FocusRequester,
    fallback: () -> Unit,
) {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    val fullyVisible = item != null && item.offset >= info.viewportStartOffset && item.offset + item.size <= info.viewportEndOffset
    if (!fullyVisible) runCatching { state.scrollToItem(index) }
    withFrameNanos {}
    if (!requester.requestFocusAwaiting()) {
        println("Ravilo focus: scrollThenFocus gave up on item $index, falling back")
        fallback()
    }
}

/**
 * Bug fix: cross-screen focus bridges (hero↔nav-bar↔first-row jumps in HomeScreen) sat behind a bare
 * `runCatching { fr.requestFocus() }` — if the target was mid-recomposition at the exact moment the
 * key press fired (a lazy-list item just got replaced/rekeyed, or scrolled back into range),
 * `requestFocus()` throws because the requester isn't attached to any focus target yet, and the
 * swallowed exception left the user stuck with the key press silently doing nothing.
 *
 * R200: a single next-frame retry isn't always enough — reported live as a *permanent* stuck-on-hero/
 * nav-bar state (confirmed via adb: the same bridge failed on every subsequent Down press across
 * seconds, only an app restart recovered it), traced to a target composable that took more than one
 * frame to (re)attach after a live feed refresh reordered rows. Retries once per frame for up to
 * [maxFrames] frames, covering any recomposition slower than a single frame without adding visible
 * delay on the overwhelmingly common immediate-success path (the loop exits the instant a retry
 * succeeds).
 */
fun requestFocusRetrying(scope: CoroutineScope, focusRequester: FocusRequester, maxFrames: Int = 30) {
    if (focusRequester.tryRequestFocus()) return
    scope.launch {
        repeat(maxFrames) {
            withFrameNanos {}
            if (focusRequester.tryRequestFocus()) return@launch
        }
    }
}

/**
 * R236 (FR-R236-2) — the same retry loop as [requestFocusRetrying], but a cross-screen bridge press
 * (Down from the hero/app-bar) must never end as a completely dead key: when every retry still fails
 * (the bridge target genuinely isn't reachable, not just slow to attach), fall through to Compose's own
 * native focus search in [direction] instead of giving up silently. `dpadFocusable`'s `onDown`/`onUp`
 * callbacks always consume the key once supplied (see its own doc), so "let native search happen"
 * has to be done explicitly from inside the callback, as this function does, rather than by declining
 * to handle the key.
 */
fun requestFocusRetryingOrMoveNative(
    scope: CoroutineScope,
    focusRequester: FocusRequester,
    focusManager: FocusManager,
    direction: FocusDirection,
    maxFrames: Int = 30,
) {
    if (focusRequester.tryRequestFocus()) return
    scope.launch {
        repeat(maxFrames) {
            withFrameNanos {}
            if (focusRequester.tryRequestFocus()) return@launch
        }
        focusManager.moveFocus(direction)
    }
}

/**
 * D-pad focus helper.
 *
 * Directional callbacks (`onLeft`/`onRight`/`onUp`/`onDown`) are **opt-in overrides**: when a
 * callback is supplied the matching key is *consumed*, which suppresses Compose's native focus
 * search. For items inside a lazy list/grid leave them `null` — returning `false` lets the
 * framework move focus (it composes off-screen items in the search direction and scrolls them
 * into view, which a per-item `requestFocus()` cannot do reliably). Reserve the callbacks for
 * genuine *content actions* (e.g. carousel paging) or jumps the spatial search can't make.
 *
 * `focusRequester` is optional — only needed for an explicit entry point or a non-spatial bridge,
 * never one-per-item across a lazy list.
 *
 * Pointer support: when `onSelect` is supplied a tap (mouse click / touch) also fires it and pulls
 * focus to the item, so the same surface works on pointer platforms (web/desktop) as on a D-pad.
 * Pointer taps and key events are distinct input sources, so this never double-fires `onSelect`.
 *
 * R157: `onTap` lets a tap diverge from Enter-key (defaults to `onSelect`, so existing call sites
 * are unaffected); `moveFocusOnHover` (opt-in) shifts focus to this item on pointer hover, so the
 * visual focus state follows the mouse and a click/Enter agree on the target.
 */
fun Modifier.dpadFocusable(
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit = {},
    onBlurred: () -> Unit = {},
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onMediaKey: ((MediaKey) -> Unit)? = null,
    /**
     * DEB-11787 (FR-2) — a key going up: the player's ◀◀ / ▶▶ and ← / → end a hold here (a glide lands 0.8 s after it). Returns true when it took the key.
     * Key repeats arrive as further KeyDowns of a key that has not gone up, which the seek model ignores itself.
     */
    onKeyUp: ((Key) -> Boolean)? = null,
    // R157 — a tap/click can mean something different from Enter-key (e.g. the player root: Enter
    // activates the focused control, but a web click on empty space toggles chrome instead). Defaults
    // to `onSelect` everywhere this divergence doesn't apply — existing call sites are unaffected.
    onTap: (() -> Unit)? = onSelect,
    // R157 — mouse hover moves focus here, so the visual focus ring follows the cursor and a
    // subsequent click/Enter agree on the target. Opt-in (default off): most `dpadFocusable` call
    // sites are lazy-list items where untested hover-focus churn isn't worth the risk; the player's
    // transport controls turn it on explicitly.
    moveFocusOnHover: Boolean = false,
    /** DEB-5838 (FR-4) — what a screen reader is told this is (a tab, a switch…); a button by default. Only an item that can be pressed gets one. */
    role: Role = Role.Button,
    /** DEB-5838 (FR-4) — the label of the click action ("Open"), or null for the reader's own words. */
    clickLabel: String? = null,
): Modifier = this
    .then(
        // DEB-5838 (FR-4) — static per item: no state is read, so a focus move recomposes nothing and adds no work.
        if (onTap != null) Modifier.semantics(mergeDescendants = true) {
            this.role = role
            onClick(label = clickLabel) { onTap(); true }
        } else Modifier,
    )
    .onKeyEvent { ev ->
        if (ev.type == KeyEventType.KeyUp) return@onKeyEvent onKeyUp?.invoke(ev.key) ?: false
        if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
        // Media-transport keys are global content actions, not focus moves — handle them first and
        // independently of which child is focused (R44).
        if (onMediaKey != null) {
            val mk = when (ev.key) {
                Key.MediaPlayPause, Key.Spacebar -> MediaKey.PLAY_PAUSE
                Key.MediaPlay                    -> MediaKey.PLAY
                Key.MediaPause                   -> MediaKey.PAUSE
                Key.MediaStop                    -> MediaKey.STOP
                Key.MediaFastForward             -> MediaKey.FAST_FORWARD
                Key.MediaRewind                  -> MediaKey.REWIND
                Key.MediaNext                    -> MediaKey.NEXT
                Key.MediaPrevious                -> MediaKey.PREVIOUS
                else                             -> null
            }
            if (mk != null) { onMediaKey(mk); return@onKeyEvent true }
        }
        when (ev.key) {
            Key.DirectionLeft  -> onLeft?.invoke()?.let { true } ?: false
            Key.DirectionRight -> onRight?.invoke()?.let { true } ?: false
            Key.DirectionUp    -> onUp?.invoke()?.let { true } ?: false
            Key.DirectionDown  -> onDown?.invoke()?.let { true } ?: false
            Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> onSelect?.invoke()?.let { true } ?: false
            Key.Back, Key.Escape                            -> onBack?.invoke()?.let { true } ?: false
            else -> false
        }
    }
    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
    .onFocusChanged { if (it.isFocused) onFocused() else onBlurred() }
    .focusable()
    .then(
        // R337 — the hand under a mouse where a click does what Select does (a tile, a button, a row). Not where the
        // tap means something else than Select (the film player's whole surface toggles its chrome).
        if (onTap != null) Modifier.composed {
            // DEB-5838 (FR-3) — a pressed look from pointer-down until release or cancel: draw-only, and none on a TV (a remote sends no pointer).
            val pressed = if (isTvPlatform) null else remember { mutableStateOf(false) }
            (if (pressed != null) Modifier.pressedLook(pressed) else Modifier)
                .then(if (onTap === onSelect) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .pointerInput(onTap, focusRequester) {
                    detectTapGestures(
                        onPress = { if (pressed != null) { pressed.value = true; try { tryAwaitRelease() } finally { pressed.value = false } } },
                        onTap = {
                            // Pull focus so the focus ring follows the pointer and subsequent
                            // D-pad/keyboard navigation continues from the tapped item.
                            focusRequester?.let { runCatching { it.requestFocus() } }
                            onTap()
                        },
                    )
                }
        } else Modifier
    )
    .then(
        // hoverable()/HoverInteraction is cross-platform commonMain (unlike the lower-level
        // onPointerEvent, which is skiko-only — desktop/web — and unavailable on Android); composed{}
        // gives this non-@Composable modifier factory the composable scope remember/LaunchedEffect need.
        if (moveFocusOnHover && focusRequester != null) Modifier.composed {
            val interactionSource = remember { MutableInteractionSource() }
            LaunchedEffect(interactionSource) {
                interactionSource.interactions.collect { interaction ->
                    if (interaction is HoverInteraction.Enter) runCatching { focusRequester.requestFocus() }
                }
            }
            Modifier.hoverable(interactionSource)
        } else Modifier
    )

/** DEB-2446 (FR-R340-5) — an in-tree dialog keeps focus: a key with nowhere to go inside it does nothing, rather than reaching the screen behind. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.keepsFocusInside(): Modifier = this
    .focusProperties {
        onExit = {
            cancelFocusChange()
        }
    }
    .focusGroup()

/**
 * DEB-9885 (FR-1, FR-2) — a strip that sits above the page (the top bar, Search's field row) is never entered by a Right
 * press from outside it. With nothing to the right of a row's last tile the native search takes the nearest focusable up
 * there, which reads as "Right does Up". A move inside the strip, an Up or Down into it and a requester's own jump are
 * not Right moves into it, so they are untouched.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.notEnteredByRight(): Modifier = this
    .focusProperties {
        onEnter = {
            if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange()
        }
    }
    .focusGroup()

/**
 * DEB-9885 (FR-3) — a row keeps a Right press: Right from its last item finds nothing inside it, and the move the native
 * search then makes to something outside the row is cancelled, so focus stays on that item. Every other direction, and a
 * Right between two of the row's items, is the native move.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.rightStaysInside(): Modifier = this
    .focusProperties {
        onExit = {
            if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange()
        }
    }
    .focusGroup()

/**
 * DEB-10670 (FR-1) — a page that is a single column keeps Left and Right: a press no control under it handled is
 * consumed here, so the native search never reaches for a control above or below the focused one and focus stays. A
 * control's own Left/Right callback (a pill row, a stepper) runs first and is untouched; Up and Down are not looked at.
 */
fun Modifier.horizontalStaysInside(): Modifier = this.onKeyEvent { ev ->
    ev.type == KeyEventType.KeyDown && (ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight)
}

/**
 * R260 (FR-R260-1) — the player's Back decision (picker → rail → next-up → scrub → chrome → leave, or
 * Live TV's guide → number entry → leave) needs a **second** entrance: Android's system back
 * gesture/button never arrives as a `Key.Back` [KeyEvent] under gesture navigation (it's intercepted by
 * `OnBackPressedDispatcher` before Compose sees it), which left the phone's Back finishing the whole
 * Activity instead of running [onBack] at all. `dpadFocusable`'s `onBack` above stays the TV
 * remote/keyboard entrance; this is the platform-dispatcher entrance for the same decision.
 *
 * `isTvPlatform` keeps the TV byte-for-byte on the key-only path — which holds only because the TV activity
 * opts out of predictive back in the manifest (DEB-6411, `android:enableOnBackInvokedCallback="false"`); on
 * Android 16 without it the remote's Back skips the key path. The dispatcher entrance never turns
 * on there, so the bedroom-TV race that made the root step aside for the player (see `RaviloApp.kt`'s
 * `ownsItsOwnBack`) cannot return. Off the TV, a device where one physical Back reaches both entrances
 * (a Bluetooth keyboard's Escape, a gamepad's B) would otherwise run [onBack] twice for one press —
 * chrome visible → hidden, then hidden → leave, in one motion. [BackKeyEcho] stamps each Back/Escape key stroke on
 * the key entrance and the dispatcher entrance stays quiet for a short window after one (DEB-6821: a flag cleared on
 * `KeyUp` was already false when the platform ran the callback for that key, which it does on the up stroke); a gesture
 * or nav-bar tap sends no key and reaches the dispatcher normally.
 *
 * Kept as its own modifier rather than inlined into the player screens' bodies: `PlayerScreen` has
 * already tripped ART's release-build register-count verifier once (R258), and phase 231 gates every
 * release APK on that verifier passing.
 */
fun Modifier.playerBackGesture(onBack: () -> Unit): Modifier =
    if (isTvPlatform) this
    else this.then(
        Modifier.composed {
            val echo = remember { BackKeyEcho() }
            PlatformBackHandler(enabled = true) { if (echo.dispatcherMayAct()) onBack() }
            Modifier.stampsBackKeys(echo)
        }
    )

/**
 * DEB-7265 (DEB-6821, FR-R260-1) — stamps [echo] on every Back/Escape key stroke, on the **preview** pass. The stamp used
 * to sit on the bubbling `onKeyEvent` of [playerBackGesture], which is *outside* `dpadFocusable`; `dpadFocusable` handles the
 * Back key-down and returns true, so the bubbling event never reached the stamp, the echo window never opened, and the
 * platform callback that follows the key's up stroke hid the chrome and left the player in one press (lab phone, Android 16,
 * `input keyevent BACK`). The preview pass runs outer-to-inner before any handler can consume the event.
 */
internal fun Modifier.stampsBackKeys(echo: BackKeyEcho): Modifier = onPreviewKeyEvent { ev ->
    if (ev.key == Key.Back || ev.key == Key.Escape) echo.keyStroke()
    false
}
