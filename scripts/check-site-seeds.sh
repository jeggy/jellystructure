#!/usr/bin/env bash
# DEB-9662 (FR-17.15) — runs every site reader's own tests under src/linuxX64Main/seeds/<domain>/ against its stand-in of the site's API. Python 3, standard library only.
set -euo pipefail
cd "$(dirname "$0")/.."
status=0
for d in src/linuxX64Main/seeds/*/; do
  ls "$d"test_*.py >/dev/null 2>&1 || { echo "check-site-seeds: $d has no test_*.py" >&2; status=1; continue; }
  python3 -m unittest discover -s "$d" -p 'test_*.py' || status=1
done
exit $status
