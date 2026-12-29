#!/usr/bin/env bash
# A failed ci / * job cancels its own run (DEB-11607, FR-1, FR-2, FR-5): every job in ci.yml ends with the fail-fast step, and every
# workflow that calls or contains ci.yml declares actions: write.
set -uo pipefail
cd "$(dirname "$0")/.."

fail=0
ok() { echo "ok   $1"; }
bad() { echo "FAIL $1"; fail=1; }

python3 -I - <<'PY' || fail=1
import re, sys
text = open('.github/workflows/ci.yml').read()
bad = 0
for j in ['checks', 'home-assistant', 'autofetch-sandbox', 'unit', 'android-release', 'image', 'image-arm64', 'e2e']:
    m = re.search(r'^  %s:\n(.*?)(?=^  [a-z][a-z0-9-]*:\n|\Z)' % re.escape(j), text, re.S | re.M)
    body = m.group(1) if m else ''
    last = body[body.rfind('      - name:'):]
    good = ("if: failure() && github.event_name != 'pull_request'" in last
            and 'GH_TOKEN: ${{ github.token }}' in last
            and 'fail-fast: ${{ github.job }} failed — run cancelled so the queued run starts' in last
            and 'gh run cancel ${{ github.run_id }}' in last
            and last.count('- name:') == 1)
    print(('ok   ' if good else 'FAIL ') + f'{j} ends with the fail-fast step')
    bad |= not good
sys.exit(1 if bad else 0)
PY

for f in ci publish deploy-linux deploy-macos deploy-play-store deploy-tizen-tv; do
  if awk '/^permissions:/{p=1;next} /^[a-z]/{p=0} p' ".github/workflows/$f.yml" | grep -q '^  actions: write'; then ok "$f.yml declares actions: write"; else bad "$f.yml declares actions: write"; fi
done

if grep -rq 'maxFailures' tests/playwright.config.* 2>/dev/null; then bad "Playwright has no maxFailures"; else ok "Playwright has no maxFailures"; fi
exit $fail
