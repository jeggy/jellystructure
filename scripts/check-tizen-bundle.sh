#!/usr/bin/env bash
# DEB-4674 FR-13, lowered by DEB-6217: parse the built production widget at the Tizen 3.0 (Chromium 47) syntax floor.
set -euo pipefail
bundle="${1:?usage: scripts/check-tizen-bundle.sh path/to/ravilo-screen.js}"
test -s "$bundle" || { echo "Missing ravilo-screen bundle: $bundle" >&2; exit 1; }
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
widget="$root/ravilo-screen/wgt"
# Pin the parser so the CI check cannot drift with the runner's Node installation.
acorn() { npm exec --yes --package=acorn@8.17.0 -- acorn --ecma5 "$@" > /dev/null; }
acorn "$bundle"
acorn "$widget/abort-polyfill.js"
acorn "$widget/regexp-u-shim.js"
# index.html's inline scripts: every <script> without a src, parsed on its own.
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
python3 - "$widget/index.html" "$tmp" <<'PY'
import re, sys
html = open(sys.argv[1], encoding='utf-8').read()
n = 0
for m in re.finditer(r'<script(?![^>]*\bsrc=)[^>]*>(.*?)</script>', html, re.S | re.I):
    n += 1
    open('%s/inline-%d.js' % (sys.argv[2], n), 'w', encoding='utf-8').write(m.group(1))
PY
for f in "$tmp"/inline-*.js; do
  [[ -e $f ]] || continue
  acorn "$f"
done
# Web APIs newer than Chromium 47 (FR-13): none may appear in the built bundle.
newer='URLSearchParams|IntersectionObserver|ResizeObserver|Object\.entries|Object\.values|padStart|\.finally\(|\.prepend\(|\.replaceWith\('
if grep -qE "$newer" "$bundle"; then
  grep -noE ".{0,40}($newer).{0,40}" "$bundle" | head -20
  echo "ravilo-screen bundle uses a web API newer than Chromium 47" >&2
  exit 1
fi
# DEB-9378: the loader runs the bundle as inline text, where webpack's automatic public path throws on Tizen 3.0 and 5.0.
if grep -q 'Automatic publicPath is not supported' "$bundle"; then
  echo "ravilo-screen bundle derives its public path from a <script src>: set output.publicPath in webpack.config.d (DEB-9378)" >&2
  exit 1
fi
echo "ES5 parse passed: $bundle"
