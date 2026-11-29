#!/usr/bin/env bash
# DEB-4656 FR-13, lowered by DEB-6217 — Chromium 47 (Tizen 3.0) CSS floor for the shipped Tizen widget.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ ${1:-} == --selftest ]]; then
  fixture="$(mktemp -d)"
  trap 'rm -rf "$fixture"' EXIT
  plants=(
    '.tile { display: flex; gap: 12px; }'
    ':root { --ink: #fff; }'
    '.tile { color: var(--ink); }'
    '.tile { display: grid; }'
    '.tile { position: sticky; top: 0; }'
    '.tile:focus-within { color: red; }'
    '.tile { filter: drop-shadow(0 0 4px #000); }'
  )
  for plant in "${plants[@]}"; do
    rm -f "$fixture"/*.css
    printf '%s\n' "$plant" > "$fixture/planted.css"
    if "$0" "$fixture" >/dev/null 2>&1; then
      echo "Tizen CSS guard accepted a planted: $plant" >&2
      exit 1
    fi
  done
  rm -f "$fixture"/*.css
  printf '.tile { -webkit-filter: blur(2px); filter: blur(2px); }\n' > "$fixture/clean.css"
  "$0" "$fixture" >/dev/null || { echo 'Tizen CSS guard rejected a filter with its -webkit- twin' >&2; exit 1; }
  echo 'Tizen CSS guard rejects every planted feature'
  exit 0
fi

widget="${1:-$root/ravilo-screen/wgt}"
if [[ ! -d $widget ]]; then
  echo "Tizen widget CSS directory missing: $widget" >&2
  exit 1
fi
shopt -s nullglob
pages=("$widget"/*.html)
files=("$widget"/*.css "${pages[@]}")
if (( ${#files[@]} == 0 )); then
  echo 'Tizen widget CSS files missing' >&2
  exit 1
fi
if grep -Ein '(^|[;{[:space:]])(-webkit-)?(gap|aspect-ratio|inset|backdrop-filter)[[:space:]]*:|:focus-visible' "${files[@]}"; then
  echo 'Tizen widget CSS uses a feature newer than Chromium 47' >&2
  exit 1
fi
# Chromium 47 (FR-13, DEB-6217): no custom properties (49), no grid (57), no sticky (56), no :focus-within (60).
if grep -Ein 'var\(--|(^|[;{[:space:]])--[a-z0-9-]+[[:space:]]*:|display[[:space:]]*:[[:space:]]*(inline-)?grid|position[[:space:]]*:[[:space:]]*sticky|:focus-within' "${files[@]}"; then
  echo 'Tizen widget CSS uses a feature newer than Chromium 47' >&2
  exit 1
fi
# An unprefixed filter (53) needs its -webkit-filter twin in the same rule.
if ! python3 - "${files[@]}" <<'PY'
import re, sys
bad = 0
for path in sys.argv[1:]:
    css = re.sub(r'/\*.*?\*/', '', open(path, encoding='utf-8').read(), flags=re.S)
    for rule in re.finditer(r'([^{}]*)\{([^{}]*)\}', css):
        body = rule.group(2)
        if re.search(r'(^|[;{\s])filter\s*:', body) and not re.search(r'(^|[;{\s])-webkit-filter\s*:', body):
            print('%s: %s has filter: with no -webkit-filter: twin' % (path, rule.group(1).strip()))
            bad = 1
sys.exit(bad)
PY
then
  echo 'Tizen widget CSS has a filter without its -webkit- twin' >&2
  exit 1
fi
if (( ${#pages[@]} )) && grep -Ein '<style([[:space:]>])' "${pages[@]}"; then
  echo 'Tizen widget CSS must stay in a scanned stylesheet' >&2
  exit 1
fi
echo 'Tizen widget CSS passes Chromium 47 guard'
