package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.ProcessingFeatures
import dev.jellystructure.log.Logger
import dev.jellystructure.model.MediaItem
import dev.jellystructure.model.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * DEB-8897 (FR-4) — the language cascade's follow-through: after a read changed a title's ordered audio languages, the title runs
 * *Metadata & artwork* for itself ([TitleRefresh.run], FR-10.2 of the processing spec), as a background job and never on the pass.
 * The run keeps every field the operator wrote by hand (FR-5, [HandEdits]). A film runs once; a series runs each changed episode's
 * season once, and itself again only when its majority language changed.
 */
class MetadataFollower(
    private val refresh: TitleRefresh,
    private val store: MediaStore,
    private val history: MediaHistory,
    private val config: () -> AppConfig,
    private val scope: CoroutineScope,
    private val context: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext,
) : LanguageFollower {

    override fun blocked(item: MediaItem, season: Int?, cfg: AppConfig): String? = refresh.pullSkip(item, season, cfg)

    override fun start(itemId: String, seasons: List<Int>, series: Boolean) {
        scope.launch(context) { followThrough(itemId, seasons, series) }
    }

    internal suspend fun followThrough(itemId: String, seasons: List<Int>, series: Boolean) {
        val item = store.get(itemId) ?: return
        val keep = HandEdits.keepFor(item, history.forItem(itemId))
        val cfg = config()
        val runs: List<Int?> = if (item.kind == MediaKind.TV_SHOW) seasons + (if (series) listOf<Int?>(null) else emptyList()) else listOf(null)
        for (season in runs) {
            val fresh = store.get(itemId) ?: return
            val outcome = runCatching { refresh.run(fresh, ProcessingFeatures.METADATA, season, cfg, keep) }
            val line = outcome.getOrNull()?.let { o ->
                when (o) {
                    is TitleRefresh.Outcome.Done -> "done"
                    is TitleRefresh.Outcome.Refused -> "refused: ${o.reason}"
                    is TitleRefresh.Outcome.Failed -> "failed: ${o.reason}"
                }
            } ?: "failed: ${outcome.exceptionOrNull()?.message}"
            Logger.info("Tracks: audio languages changed under $itemId${season?.let { " season $it" } ?: ""}; Metadata & artwork $line", "media")
        }
    }
}
