#!/usr/bin/env bash
# Render every frame of this round. A prototype that lives beside the round it rendered — the
# permanent renderer is `scripts/render-design.sh`, which this calls, and which is the engineer's.
#
#   design/incoming/2026-12-14-person-profile/render-all.sh
#
# The light-theme frames are a SECOND render of the phone page: ravilo-phone.css declares its
# themes on `html[data-skin]` / `html[data-appearance]`, so a wrapper <div> carrying those
# attributes gets nothing at all, and the first attempt produced two "light theme" frames that
# were entirely dark.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
R=design/incoming/2026-12-14-person-profile
cd "$ROOT"

scripts/render-design.sh --html "$R/frames-tv.html"      --viewport 1980x1300 --all .pp-shot --prefix person-profile-
scripts/render-design.sh --html "$R/frames-phone.html"   --viewport 1400x1200 --all .pp-shot --prefix person-profile-
scripts/render-design.sh --html "$R/frames-phone.html"   --viewport 1400x1200 --all .pp-shot --prefix person-profile- --query '?theme=light'
scripts/render-design.sh --html "$R/frames-desktop.html" --viewport 1400x1000 --all .pp-shot --prefix person-profile-

# the geometry, measured rather than asserted
docker run --rm -v "$PWD":/work -w /work \
  -v "$HOME/.cache/ms-playwright":/ms-playwright-host \
  -e PLAYWRIGHT_BROWSERS_PATH=/ms-playwright-host -e HOME=/tmp \
  --user "$(id -u):$(id -g)" --network none \
  mcr.microsoft.com/playwright:v1.45.0-noble \
  node "$R/measure.mjs" | tee "$R/measurements.txt"
