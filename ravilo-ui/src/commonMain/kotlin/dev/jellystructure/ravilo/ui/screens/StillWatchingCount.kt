package dev.jellystructure.ravilo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jellystructure.ravilo.ui.components.DeskIcon
import dev.jellystructure.ravilo.ui.focus.dpadFocusable
import dev.jellystructure.ravilo.ui.focus.focusRing
import dev.jellystructure.ravilo.ui.focus.rememberFocusVisual
import dev.jellystructure.ravilo.ui.i18n.str
import dev.jellystructure.ravilo.ui.theme.LocalHandset
import dev.jellystructure.ravilo.ui.theme.RaviloTheme
import dev.jellystructure.shared.tv.STILL_WATCHING_MAX
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/*
 * DEB-8928 (FR-5a) — the still-watching count's controls. One − n + for Android TV, the phone and Ravilo Web
 * ([StillWatchingCountRow]); a field with an NSStepper-style ▲/▼ for the Mac ([MacCountRow]); the Adwaita spin row's end
 * for Linux ([CountKey] and [CountField], assembled in GnomePreferences). Every control calls the store's
 * `stepStillWatching` / `setStillWatchingCount`, and its `commitStillWatching` when focus leaves.
 */

/** A hold on a touch key repeats after this long, then at [COUNT_REPEAT_MS] (FR-5a). */
private const val COUNT_REPEAT_AFTER_MS = 400L
private const val COUNT_REPEAT_MS = 120L

/** The key just stepped with fills with the accent for this long (a cut, not a fade, so reduced motion changes nothing). */
private const val COUNT_FLASH_MS = 200L

/** A second digit within this long of the first makes a two-digit number (FR-5a, D-pad). */
private const val DIGIT_PAIR_MS = 1_500L

/**
 * The remote's number keys (FR-5a): a digit replaces the number, a second digit within 1.5 s makes two (1 then 5 → 15),
 * a third starts again. A 0, or 00, on its own gives nothing: Off is the switch.
 */
internal class DigitEntry {
    private var typed = ""
    private var atMs = 0L

    /** The count [digit] makes at [nowMs], or null when it makes none (0 or 00). */
    fun key(digit: Int, nowMs: Long): Int? {
        typed = if (typed.length == 1 && nowMs - atMs <= DIGIT_PAIR_MS) typed + digit else digit.toString()
        atMs = nowMs
        return typed.toInt().takeIf { it in 1..STILL_WATCHING_MAX }
    }
}

private fun digitOf(key: Key): Int? = when (key) {
    Key.Zero, Key.NumPad0 -> 0
    Key.One, Key.NumPad1 -> 1
    Key.Two, Key.NumPad2 -> 2
    Key.Three, Key.NumPad3 -> 3
    Key.Four, Key.NumPad4 -> 4
    Key.Five, Key.NumPad5 -> 5
    Key.Six, Key.NumPad6 -> 6
    Key.Seven, Key.NumPad7 -> 7
    Key.Eight, Key.NumPad8 -> 8
    Key.Nine, Key.NumPad9 -> 9
    else -> null
}

/**
 * One round − or + key: [size] drawn, at least [hit] to touch. [lit] is the focused row's (both keys); [flash] fills it
 * with the accent (the one a Left or Right just used). At an end [enabled] is false and the glyph is drawn disabled.
 * [repeat] makes a hold step again, for touch; a click or a press steps once either way.
 */
@Composable
internal fun CountKey(
    glyph: String,
    label: String,
    enabled: Boolean,
    lit: Boolean,
    flash: Boolean,
    size: Dp,
    hit: Dp = size,
    fontSize: Float = 18f,
    repeat: Boolean = false,
    onStep: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val step by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()
    Box(
        Modifier.size(hit)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                if (enabled) onClick { step(); true } else disabled()
            }
            .pointerInput(enabled, repeat) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    step()
                    val holding = if (repeat) scope.launch { delay(COUNT_REPEAT_AFTER_MS); while (true) { step(); delay(COUNT_REPEAT_MS) } } else null
                    tryAwaitRelease()
                    holding?.cancel()
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(if (flash) colors.accent else colors.fg.copy(alpha = if (lit) 0.16f else 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                glyph, fontSize = fontSize.sp, fontWeight = FontWeight.Bold,
                color = if (flash) colors.onAccent else if (lit) colors.text else colors.textSecondary,
                modifier = Modifier.alpha(if (enabled) 1f else 0.35f),
            )
        }
    }
}

/**
 * The number as a field (FR-5a): digits only, two at most; every change to 1–99 is taken as it is typed (the store writes
 * once, after the last), an empty field or a 0 is not a count. Losing focus, or Done, ends the edit — the shown number is
 * then the store's. [onArrow] makes ↑/↓ step while the field has focus (the Mac).
 */
@Composable
internal fun CountField(
    count: Int,
    onSet: (Int) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle,
    onArrow: ((Int) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
) {
    val colors = RaviloTheme.colors
    val focusManager = LocalFocusManager.current
    var field by remember { mutableStateOf(TextFieldValue(count.toString())) }
    var focused by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    // A step from outside (the arrows, ▲/▼) shows in the field; a field the viewer is clearing for a new number does not jump back.
    LaunchedEffect(count) {
        if (field.text.toIntOrNull() != count) field = TextFieldValue(count.toString(), TextRange(count.toString().length))
    }
    BasicTextField(
        value = field,
        onValueChange = { v ->
            val digits = v.text.filter { it in '0'..'9' }.take(2)
            field = TextFieldValue(digits, TextRange(minOf(v.selection.start, digits.length), minOf(v.selection.end, digits.length)))
            digits.toIntOrNull()?.takeIf { it in 1..STILL_WATCHING_MAX }?.let(onSet)
        },
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                if (it.isFocused) {
                    hadFocus = true
                    // The whole number is selected, so a typed digit replaces it instead of landing after it.
                    if (!focused) field = field.copy(selection = TextRange(0, field.text.length))
                } else if (hadFocus) {
                    hadFocus = false
                    field = TextFieldValue(count.toString())
                    onCommit()
                }
                focused = it.isFocused
            }
            .then(
                if (onArrow == null) Modifier else Modifier.onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) false
                    else when (ev.key) {
                        Key.DirectionUp -> { onArrow(+1); true }
                        Key.DirectionDown -> { onArrow(-1); true }
                        else -> false
                    }
                },
            ),
    )
}

/**
 * Android TV, the phone and Ravilo Web (FR-5a): a row shaped like the switch rows above it — the label, then a round −
 * key, the number, a round + key. On a D-pad **the row is one focus target** (the ring is the whole row's, both keys lit):
 * Left and Right step, the number keys type. On touch the keys are 48 dp targets that repeat while held, and on the phone
 * the number turns into a field with the numeric keyboard.
 */
@Composable
internal fun StillWatchingCountRow(
    label: String,
    count: Int,
    focusRequester: FocusRequester,
    onStep: (Int) -> Unit,
    onSet: (Int) -> Unit,
    onCommit: () -> Unit,
    onUp: (() -> Unit)? = null,
    onDown: (() -> Unit)? = null,
) {
    val colors = RaviloTheme.colors
    val handset = LocalHandset.current
    var focused by rememberFocusVisual()
    var flashDir by remember { mutableIntStateOf(0) }
    var flashSeq by remember { mutableIntStateOf(0) }
    LaunchedEffect(flashSeq) { if (flashSeq > 0) { delay(COUNT_FLASH_MS); flashDir = 0 } }
    fun step(dir: Int) { flashDir = dir; flashSeq++; onStep(dir) }
    var editing by remember { mutableStateOf(false) }
    val digits = remember { DigitEntry() }
    val clock = remember { TimeSource.Monotonic.markNow() }
    val keySize = if (handset) 36.dp else 28.dp
    val numberSp = if (handset) 17.sp else 18.sp
    val fewer = str("settings.still_watching_fewer")
    val more = str("settings.still_watching_more")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceVariant, RoundedCornerShape(10.dp))
            .focusRing(focused, RoundedCornerShape(10.dp), colors.focusRing, 2.dp)
            // The remote's number keys: the row's own key handler (Left, Right, Up, Down) is closer to the focus and goes first.
            .onKeyEvent { ev ->
                val d = if (ev.type == KeyEventType.KeyDown && !editing) digitOf(ev.key) else null
                if (d == null) false
                else { digits.key(d, clock.elapsedNow().inWholeMilliseconds)?.let(onSet); true }
            }
            .dpadFocusable(
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onBlurred = { focused = false; onCommit() },
                onLeft = { step(-1) },
                onRight = { step(+1) },
                onUp = onUp,
                onDown = onDown,
                onSelect = null,
            )
            .padding(horizontal = 20.dp, vertical = if (handset) 8.dp else 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (focused) colors.text else colors.textSecondary,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(if (handset) 4.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CountKey("−", fewer, enabled = count > 1, lit = focused, flash = flashDir < 0, size = keySize, hit = if (handset) 48.dp else keySize, repeat = true) { step(-1) }
            if (handset && editing) {
                val fieldFR = remember { FocusRequester() }
                val countLabel = str("settings.still_watching_count")
                LaunchedEffect(Unit) { runCatching { fieldFR.requestFocus() } }
                CountField(
                    count, onSet, onCommit = { editing = false; onCommit() },
                    modifier = Modifier.widthIn(min = 40.dp).semantics { contentDescription = countLabel },
                    style = TextStyle(color = colors.text, fontSize = numberSp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    focusRequester = fieldFR,
                )
            } else {
                Text(
                    count.toString(), color = colors.text, fontSize = numberSp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = if (handset) 40.dp else 32.dp)
                        .then(if (handset) Modifier.clickable { editing = true } else Modifier),
                )
            }
            CountKey("+", more, enabled = count < STILL_WATCHING_MAX, lit = focused, flash = flashDir > 0, size = keySize, hit = if (handset) 48.dp else keySize, repeat = true) { step(+1) }
        }
    }
}

/** The Mac (FR-5a): the label, then a two-digit field with the `NSStepper` ▲/▼ beside it, in a `ToggleRow`-shaped row. */
@Composable
internal fun MacCountRow(
    label: String,
    count: Int,
    onStep: (Int) -> Unit,
    onSet: (Int) -> Unit,
    onCommit: () -> Unit,
) {
    val colors = RaviloTheme.colors
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    val outline = colors.fg.copy(alpha = 0.16f)
    Row(
        Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = colors.text, fontSize = 13.5.sp, fontFamily = ui, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 40.dp, height = 24.dp).clip(RoundedCornerShape(6.dp)).background(colors.surfaceVariant).border(1.dp, outline, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                CountField(
                    count, onSet, onCommit,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                    style = TextStyle(color = colors.text, fontSize = 13.sp, fontFamily = ui, textAlign = TextAlign.Center),
                    onArrow = onStep,
                )
            }
            Column(Modifier.size(width = 15.dp, height = 24.dp).clip(RoundedCornerShape(5.dp)).background(colors.surfaceVariant).border(1.dp, outline, RoundedCornerShape(5.dp))) {
                StepperHalf(up = true, enabled = count < STILL_WATCHING_MAX, label = str("settings.still_watching_more")) { onStep(+1) }
                StepperHalf(up = false, enabled = count > 1, label = str("settings.still_watching_fewer")) { onStep(-1) }
            }
        }
    }
}

@Composable
private fun StepperHalf(up: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    val colors = RaviloTheme.colors
    Box(
        Modifier.fillMaxWidth().height(11.dp)
            .semantics { contentDescription = label; role = Role.Button; if (!enabled) disabled() }
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        DeskIcon(DeskIcon.UP, if (enabled) colors.textSecondary else colors.textDim.copy(alpha = 0.4f), 7.dp, Modifier.graphicsLayer { rotationZ = if (up) 0f else 180f })
    }
}

/** The Linux spin row's end (FR-5a): the number (typing works), then − and + as 32 dp round buttons. */
@Composable
internal fun GnomeCountEnd(count: Int, onStep: (Int) -> Unit, onSet: (Int) -> Unit, onCommit: () -> Unit) {
    val colors = RaviloTheme.colors
    val ui = dev.jellystructure.ravilo.ui.theme.SystemUiFont
    val countLabel = str("settings.still_watching_count")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CountField(
            count, onSet, onCommit,
            modifier = Modifier.widthIn(min = 28.dp).semantics { contentDescription = countLabel },
            style = TextStyle(color = colors.text, fontSize = 13.sp, fontFamily = ui, textAlign = TextAlign.End),
            onArrow = onStep,
        )
        CountKey("−", str("settings.still_watching_fewer"), enabled = count > 1, lit = false, flash = false, size = 32.dp) { onStep(-1) }
        CountKey("+", str("settings.still_watching_more"), enabled = count < STILL_WATCHING_MAX, lit = false, flash = false, size = 32.dp) { onStep(+1) }
    }
}
