#!/usr/bin/env bash
# DEB-9165 (DEB-8494 FR-4) — the receiver's sync namespace broadcasts `pos` with no sender id. CAF takes `undefined` for a
# broadcast and refuses a JS `null`, which Kotlin's `null` becomes; the call sits in runCatching, so the refusal is silent
# and the sound-for-a-TV mode sent no `pos` at all. Every sendCustomMessage in ReceiverSync.kt must therefore take its
# target through the `undefined` mapping, never a raw nullable.
set -euo pipefail
cd "$(dirname "$0")/.."
f=ravilo-cast/src/jsMain/kotlin/dev/jellystructure/ravilo/cast/ReceiverSync.kt
if ! grep -q 'val target: dynamic = if (to == null) undefined else to' "$f"; then
  echo "check-receiver-sync-broadcast: $f must map a null target to undefined before sendCustomMessage" >&2; exit 1
fi
if grep -n 'sendCustomMessage(' "$f" | grep -v 'CAST_SYNC_NAMESPACE, target,'; then
  echo "check-receiver-sync-broadcast: a sendCustomMessage in $f passes something other than the mapped target" >&2; exit 1
fi
echo "check-receiver-sync-broadcast: ok"
