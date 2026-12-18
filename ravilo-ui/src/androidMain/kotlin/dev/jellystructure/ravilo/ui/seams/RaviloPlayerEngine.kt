package dev.jellystructure.ravilo.ui.seams

import android.content.Context
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.extractor.ExtractorsFactory

/**
 * Indirection so `:ravilo-ui` can build ExoPlayer with an FFmpeg-capable [RenderersFactory] without
 * linking the GPL decoder itself.
 *
 * `:ravilo-android` (which depends on the GPL-contained `:ravilo-player`) sets
 * [renderersFactoryProvider] at startup; [RaviloPlayer] uses it when constructing ExoPlayer and
 * falls back to the default renderers when it is unset (e.g. unit tests). This keeps the GPL
 * boundary in `:ravilo-player` while the player code stays in the shared module. See R31.
 */
object RaviloPlayerEngine {
    /** R379 — the Boolean is `preferExtensions`: FFmpeg before the device's own audio decoders (the video
     *  player's one retry after a platform decoder failed); `false` = the device's decoders first. */
    var renderersFactoryProvider: ((Context, Boolean) -> RenderersFactory)? = null

    /** DEB-9198 (DEB-9197, FR-R379-2) — the video player's factory, which also passes over a platform audio decoder
     *  that already failed on a track's mime in this process. Unset means [renderersFactoryProvider] is used; the music
     *  engine never reads this one. */
    var videoRenderersFactoryProvider: ((Context, Boolean) -> RenderersFactory)? = null

    /** DEB-9198 — told (decoder name, the failing track's own sample mime) when the video player's retry fires because
     *  a platform audio decoder failed; the app wires it to `:ravilo-player`'s record of passed-over decoders. */
    var audioDecoderFailureRecorder: ((String, String) -> Unit)? = null

    /** R294 — the extractor set, so a Matroska file with `Tracks` after its first Cluster starts at once.
     *  Unset (e.g. unit tests) means Media3's defaults. */
    var extractorsFactoryProvider: (() -> ExtractorsFactory)? = null
}
