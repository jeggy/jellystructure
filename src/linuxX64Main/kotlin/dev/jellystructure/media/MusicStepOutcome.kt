package dev.jellystructure.media

import dev.jellystructure.log.Logger
import kotlinx.coroutines.CancellationException

/**
 * DEB-12110 (FR-7.2) — the line a Music or Audiobooks part closes with. A part the person cancelled
 * (*Cancel run* cancels the run's job, so the work throws [CancellationException]) says `cancelled`
 * with an info line; only a part that failed on its own says `failed — see the log` with its warning.
 */
internal suspend fun musicStepOutcome(step: String, result: Result<String>, category: String = "music"): String {
    val error = result.exceptionOrNull() ?: return result.getOrThrow()
    if (error is CancellationException) {
        Logger.info("$step cancelled", category)
        return "cancelled"
    }
    Logger.warn("$step failed: ${error.message}", category)
    return "failed — see the log"
}
