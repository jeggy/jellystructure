#!/usr/bin/env bash
# DEB-11881 — the Actions cache sat at 10.7 GB against a 9 GB target; 3.1 GB of it was the Flatpak builder state and the Tizen
# Studio tree, stored on every release tag. A tag's cache is readable by that tag and the default branch only, so the next
# release never hit them. The release workflows restore and never save.
set -uo pipefail
cd "$(dirname "$0")/.."
fail=0
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

check "the Flatpak build restores its builder state but does not save it" \
  "awk '/flatpak-github-actions\/flatpak-builder@/{f=1} f&&/save-cache: false/{ok=1} END{exit !ok}' .github/workflows/deploy-linux.yml"
check "the Tizen Studio tree is restored, never saved" \
  "grep -q 'actions/cache/restore@v4' <(grep -A2 'name: Restore Tizen Studio' .github/workflows/deploy-tizen-tv.yml) && ! grep -q 'uses: actions/cache@' .github/workflows/deploy-tizen-tv.yml"
check "no release workflow saves a cache with actions/cache@" \
  "! grep -q 'uses: actions/cache@\\|actions/cache/save@' .github/workflows/deploy-linux.yml .github/workflows/deploy-tizen-tv.yml .github/workflows/deploy-play-store.yml .github/workflows/deploy-macos.yml"
exit $fail
