#!/usr/bin/env bash
# Renders this round's whole package. A prototype that lives beside the round it
# rendered, never scripts/ — the permanent renderer is the engineer's
# (PROCESS.md). It is a loop around scripts/render-design.sh and nothing else.
#
#   design/incoming/2026-12-04-browse-header/render-all.sh
#
# One frame per invocation, because both production stylesheets declare
# `overflow: hidden` on body and position their one stage/#fit absolutely: see
# the header of bh-build.js.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
HTML=design/incoming/2026-12-04-browse-header/frames.html
R="$ROOT/scripts/render-design.sh"
cd "$ROOT"

tv()    { "$R" --html "$HTML" --query "?opt=$1&s=tv&st=$2"   --viewport 1920x1080 --element '#stage'         --name "$1-tv-$2"    --prefix browse-header- >/dev/null; echo "  tv    $1 $2"; }
desk()  { "$R" --html "$HTML" --query "?opt=$1&s=desk&st=$2" --viewport 1440x900  --element '#stage'         --name "$1-mac-$2"   --prefix browse-header- >/dev/null; echo "  mac   $1 $2"; }
phone() { "$R" --html "$HTML" --query "?opt=$1&s=phone&st=$2${3:-}" --viewport 412x915 --element '.phone .screen' --name "$1-phone-$2${4:-}" --prefix browse-header- >/dev/null; echo "  phone $1 $2${4:-}"; }

# The TV is the brief's first surface and carries every state.
TV_STATES="seeded person movies discover long long-dropped loading singular faroese danish"
for opt in a b c; do
  for st in $TV_STATES; do tv "$opt" "$st"; done
done

# Today, for comparison. The seeded page is the brief's named frame; the person
# page is here too because it is the one that loses FOUR lines rather than three
# and the saving is not the same number.
tv today seeded
tv today person
tv today loading

# The Mac, 1440 wide.
for opt in today a b c; do desk "$opt" seeded; done

# The phone, 412 wide. Decision 2 is the two `long` frames for each direction:
# one line with the title ellipsised, against the title wrapping.
for opt in today a b c; do phone "$opt" seeded; done
phone a long
phone a long '&wrap=1' -wrap
phone b long
phone b long '&wrap=1' -wrap
phone c long
phone c long '&wrap=1' -wrap

echo "done · $(ls "$ROOT/design/incoming/2026-12-04-browse-header/png"/*.png | wc -l) png"
