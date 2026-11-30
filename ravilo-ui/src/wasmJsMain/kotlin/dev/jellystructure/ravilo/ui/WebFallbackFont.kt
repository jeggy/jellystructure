package dev.jellystructure.ravilo.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.platform.Font as bytesFont
import jellystructure.ravilo_ui.generated.resources.Res
import jellystructure.ravilo_ui.generated.resources.web_fallback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.preloadFont

/**
 * R315 (FR-R315-2/3) — Compose on the web (Compose Multiplatform 1.9.3) has no system fonts: a character
 * that neither Sora nor Space Grotesk carries is drawn as a box. This registers the bundled fallback font
 * (a Noto subset holding exactly the app's symbols and every language name, `scripts/build-web-fallback-font.py`)
 * with the font resolver before [content] lays out any text, which is the mechanism Compose documents for
 * the web. A preloaded font also wins over the automatic download 1.12.0 introduces, so the app never
 * fetches fonts from a third party at runtime.
 *
 * The app waits for it at most [FALLBACK_WAIT_MS]: one ~100 KB file from the app's own origin, and never a
 * reason not to start (a failed load leaves only the rare symbol as a box, as before this phase).
 *
 * R315 (FR-R315-6/7) — the emoji font is a second fallback family, requested only after [content] has drawn
 * its first frames, see [EmojiFont].
 */
private const val FALLBACK_WAIT_MS = 3_000L

@OptIn(ExperimentalResourceApi::class)
@Composable
fun WithWebFallbackFont(content: @Composable () -> Unit) {
    val font = preloadFont(Res.font.web_fallback).value
    val resolver = LocalFontFamilyResolver.current
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(font) {
        if (font != null) {
            runCatching { resolver.preload(FontFamily(font)) }
            ready = true
        }
    }
    LaunchedEffect(Unit) {
        delay(FALLBACK_WAIT_MS)
        ready = true
    }
    if (ready) EmojiFont(fallback = font, content)
}

/**
 * FR-R315-6/7 — Noto Color Emoji (`font/noto_color_emoji.ttf`, the COLRv1 build, unsubsetted: an admin types any
 * emoji) as a second fallback family. It is read after two frames have drawn, so the first screen never waits for
 * it, and a failed read leaves the app as it was: emoji stay boxes.
 *
 * Text that was laid out before the font arrived does not lay itself out again (settled 2026-11-30, DEB-6527:
 * Compose 1.9.3 `FontFamily.Resolver.preload` keeps the registry per resolver and nothing observes it), so the
 * redraw is a fresh resolver, with both fallback fonts preloaded into it, provided through
 * [LocalFontFamilyResolver]. Every `Text` reads that local, so each recomposes and measures again. A changed
 * provider value rebuilds no subtree, so scroll, focus, an open sheet and the playing `<video>` are all kept.
 * The provider sits at the same place before and after, and until the swap it provides the app's own resolver.
 */
@OptIn(ExperimentalResourceApi::class, ExperimentalTextApi::class)
@Composable
private fun EmojiFont(fallback: Font?, content: @Composable () -> Unit) {
    val own = LocalFontFamilyResolver.current
    var withEmoji by remember { mutableStateOf<FontFamily.Resolver?>(null) }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        try {
            val emoji = bytesFont("noto_color_emoji", Res.readBytes("font/noto_color_emoji.ttf"))
            val resolver = createFontFamilyResolver()
            if (fallback != null) resolver.preload(FontFamily(fallback))
            resolver.preload(FontFamily(emoji))
            withEmoji = resolver
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // FR-R315-7 — emoji stay boxes, as before this amendment; the app is unaffected.
        }
    }
    CompositionLocalProvider(LocalFontFamilyResolver provides (withEmoji ?: own)) { content() }
}
