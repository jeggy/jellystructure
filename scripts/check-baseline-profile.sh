#!/usr/bin/env bash
# Guards Android's start-up profile (DEB-5839 FR-6; DEB-6045).
#
# R213's first profile was generated from a signed-out TV that never left the server setup screen: it named no Home, row,
# tile, title-page or player class, so the classes a viewer waits on at launch ran interpreted. A profile that does not
# name them is a profile that does nothing, and nothing else notices — the build, the unit tests and the app all pass.
#
# Fails when the committed baseline-prof.txt names no class from any one of: HomeScreen, ContentRow, Tile, a detail
# screen (MovieDetailScreen or SeriesDetailScreen) or PlayerScreen.
#
# Usage: scripts/check-baseline-profile.sh [path/to/baseline-prof.txt]   (default: ravilo-android/src/main/baseline-prof.txt)
set -euo pipefail
cd "$(dirname "$0")/.."
FILE=${1:-ravilo-android/src/main/baseline-prof.txt}
[ -f "$FILE" ] || { echo "FAIL — no $FILE"; exit 2; }

status=0
check() {  # <label> <ERE matching a profile line that names the class>
  local n
  n=$(grep -cE "^[HSP]*L[^;]*($2)" "$FILE" || true)
  if [ "$n" -gt 0 ]; then echo "ok   $1: $n lines"; else echo "FAIL $1: no class named in $FILE"; status=1; fi
}
check HomeScreen 'HomeScreen'
check ContentRow 'ContentRow'
check Tile 'Tile'
check "a detail screen" 'MovieDetailScreen|SeriesDetailScreen'
check PlayerScreen 'PlayerScreen'
[ "$status" -eq 0 ] || echo "Regenerate it on a TV: ravilo-android-benchmark/README.md"
exit "$status"
