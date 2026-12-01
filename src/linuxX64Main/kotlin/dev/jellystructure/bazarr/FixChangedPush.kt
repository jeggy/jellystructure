package dev.jellystructure.bazarr

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * DEB-6817 (DEB-6732 FR-2) — what a fix run's `onFixChanged` does: tell the open pages *now*, and ask for the held Dashboard
 * overview to be rebuilt after, off the event's path. The rebuild takes seconds on prod and the build waits for it, so an event
 * that waited for one reached the pages only after the run had ended; the rebuild's own `DashboardUpdated` push is what moves
 * the Dashboard row once it lands.
 */
fun fixChangedPush(scope: CoroutineScope, push: suspend (String) -> Unit, rebuild: suspend () -> Unit): suspend (String) -> Unit = { group ->
    scope.launch { push(group); rebuild() }
}
