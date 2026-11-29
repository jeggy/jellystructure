#!/usr/bin/env bash
# DEB-4727 FR-13 — a bundle that calls AbortController needs the polyfill ahead of it on Chromium 63.
# DEB-6206 (DEB-4654 FR-13) — and a bundle that builds a RegExp with the `u` flag needs regexp-u-shim.js ahead of it on Chromium 47
# (`u` is Chromium 50), and may not pass `y` (49), which the shim does not handle.
#   check-tizen-abort.sh [bundle.js]   polyfill and shim behaviour tests; with a bundle, also the load-order checks
#   check-tizen-abort.sh --selftest    plants a widget with no polyfill and one with no shim and expects the guard to fail
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# check_order <index.html> <bundle.js>
check_order() {
  local html="$1" bundle="$2"
  grep -q 'AbortController' "$bundle" || return 0
  local poly script
  poly=$(grep -n 'src="abort-polyfill.js"' "$html" | head -1 | cut -d: -f1 || true)
  script=$(grep -n 'src="ravilo-screen.js"' "$html" | head -1 | cut -d: -f1 || true)
  if [[ -z $script ]]; then
    echo "$html does not load ravilo-screen.js" >&2
    return 1
  fi
  if [[ -z $poly || $poly -gt $script ]]; then
    echo "$bundle references AbortController (Chromium 66) but $html has no abort-polyfill.js ahead of it" >&2
    return 1
  fi
  [[ -s $(dirname "$html")/abort-polyfill.js ]] || { echo "abort-polyfill.js is missing next to $html" >&2; return 1; }
}

# A flags string with a `u` (or `y`) in a call's arguments: kotlin.text.Regex builds `new RegExp(pattern, dh(flags, "gu"))`, `"ui":"u"` and the like.
regexp_flag() { # <flag> <bundle.js>
  grep -qE "RegExp\\([^;]{0,160}\"[gimsuy]*$1[gimsuy]*\"" "$2"
}

# check_regexp_order <index.html> <bundle.js>
check_regexp_order() {
  local html="$1" bundle="$2"
  if regexp_flag y "$bundle"; then
    echo "$bundle passes a y (sticky) flag to RegExp; Chromium 48 and older reject it and regexp-u-shim.js does not handle it" >&2
    return 1
  fi
  regexp_flag u "$bundle" || return 0
  local shim script
  shim=$(grep -n 'src="regexp-u-shim.js"' "$html" | head -1 | cut -d: -f1 || true)
  script=$(grep -n 'src="ravilo-screen.js"' "$html" | head -1 | cut -d: -f1 || true)
  if [[ -z $script ]]; then
    echo "$html does not load ravilo-screen.js" >&2
    return 1
  fi
  if [[ -z $shim || $shim -gt $script ]]; then
    echo "$bundle builds a RegExp with the u flag (Chromium 50) but $html has no regexp-u-shim.js ahead of it" >&2
    return 1
  fi
  [[ -s $(dirname "$html")/regexp-u-shim.js ]] || { echo "regexp-u-shim.js is missing next to $html" >&2; return 1; }
}

if [[ ${1:-} == --selftest ]]; then
  fixture="$(mktemp -d)"
  trap 'rm -rf "$fixture"' EXIT
  printf 'var c = new AbortController();\n' > "$fixture/ravilo-screen.js"
  printf '<script src="ravilo-screen.js"></script>\n' > "$fixture/index.html"
  if check_order "$fixture/index.html" "$fixture/ravilo-screen.js" 2>/dev/null; then
    echo 'Tizen abort guard accepted a bundle with no polyfill' >&2
    exit 1
  fi
  printf '<script src="ravilo-screen.js"></script>\n<script src="abort-polyfill.js"></script>\n' > "$fixture/index.html"
  echo '// stub' > "$fixture/abort-polyfill.js"
  if check_order "$fixture/index.html" "$fixture/ravilo-screen.js" 2>/dev/null; then
    echo 'Tizen abort guard accepted a polyfill loaded after the bundle' >&2
    exit 1
  fi
  echo 'Tizen abort guard rejects a missing and a late polyfill'
  # DEB-6206 — a bundle that builds RegExps with `u`, a widget without the shim, one that loads it late, one with it first, and a `y` flag.
  printf 'var r = new RegExp(t, dh(n, "gu"));\n' > "$fixture/ravilo-screen.js"
  printf '<script src="ravilo-screen.js"></script>\n' > "$fixture/index.html"
  rm -f "$fixture/regexp-u-shim.js"
  if check_regexp_order "$fixture/index.html" "$fixture/ravilo-screen.js" 2>/dev/null; then
    echo 'Tizen RegExp guard accepted a bundle with no shim' >&2
    exit 1
  fi
  printf '<script src="ravilo-screen.js"></script>\n<script src="regexp-u-shim.js"></script>\n' > "$fixture/index.html"
  echo '// stub' > "$fixture/regexp-u-shim.js"
  if check_regexp_order "$fixture/index.html" "$fixture/ravilo-screen.js" 2>/dev/null; then
    echo 'Tizen RegExp guard accepted a shim loaded after the bundle' >&2
    exit 1
  fi
  printf '<script src="regexp-u-shim.js"></script>\n<script src="ravilo-screen.js"></script>\n' > "$fixture/index.html"
  check_regexp_order "$fixture/index.html" "$fixture/ravilo-screen.js"
  printf 'var r = new RegExp(t, e ? "uy" : "u");\n' > "$fixture/ravilo-screen.js"
  if check_regexp_order "$fixture/index.html" "$fixture/ravilo-screen.js" 2>/dev/null; then
    echo 'Tizen RegExp guard accepted a bundle that passes y' >&2
    exit 1
  fi
  echo 'Tizen RegExp guard rejects a missing and a late shim and a y flag'
  exit 0
fi

node "$root/ravilo-screen/test/abort-polyfill.test.js"
node "$root/ravilo-screen/test/regexp-u-shim.test.js"
if [[ -n ${1:-} ]]; then
  test -s "$1" || { echo "Missing ravilo-screen bundle: $1" >&2; exit 1; }
  check_order "$root/ravilo-screen/wgt/index.html" "$1"
  echo "AbortController is covered by the polyfill: $1"
  check_regexp_order "$root/ravilo-screen/wgt/index.html" "$1"
  echo "The RegExp u flag is covered by the shim, and no y flag is passed: $1"
fi
