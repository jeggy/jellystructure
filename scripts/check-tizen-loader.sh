#!/usr/bin/env bash
# DEB-9215 (a-samsung-tv-takes-its-app-from-the-server FR-1, FR-4, FR-6..FR-8) — the Samsung loader's decisions: which build runs, what a check
# stops on, when a pending build starts, when a build is bad. Runs ravilo-screen/test/loader.test.js under node against wgt/loader.js, and checks
# that the packaged document is the loader and nothing else (never a remote <content src>).
#   check-tizen-loader.sh             the decision tests and the packaging checks
#   check-tizen-loader.sh --selftest  plants a remote content src and a missing loader and expects the guard to fail
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# check_package <wgt dir> — config.xml's content is a local loader.html that loads loader.js, and the packed build's index.html is still beside it.
check_package() {
  local dir="$1" content
  content=$(sed -n 's|.*<content src="\([^"]*\)".*|\1|p' "$dir/config.xml" | head -1)
  case $content in
    http*|//*) echo "$dir/config.xml sets a remote <content src> ($content): the packaged document is always the document (FR-1)" >&2; return 1 ;;
  esac
  if [[ $content != loader.html || ! -s $dir/loader.html ]]; then
    echo "$dir/config.xml's content is '$content'; it must be the packaged loader.html" >&2
    return 1
  fi
  # DEB-9378: a `--` inside a comment made config.xml ill-formed and the package unbuildable.
  # Parsed with python3's expat, which the runner always has; a missing python3 fails the guard rather than skipping the check (DEB-9382).
  command -v python3 >/dev/null || { echo "python3 is required to check config.xml is well-formed" >&2; return 1; }
  python3 -I -c 'import sys, xml.dom.minidom as m; m.parse(sys.argv[1])' "$dir/config.xml" 2>/dev/null || { echo "$dir/config.xml is not well-formed XML" >&2; return 1; }
  grep -q 'src="loader.js"' "$dir/loader.html" || { echo "$dir/loader.html does not load loader.js" >&2; return 1; }
  [[ -s $dir/loader.js ]] || { echo "$dir/loader.js is missing" >&2; return 1; }
  [[ -s $dir/index.html ]] || { echo "$dir/index.html (the packed build's page) is missing" >&2; return 1; }
}

if [[ ${1:-} == --selftest ]]; then
  fixture="$(mktemp -d)"
  trap 'rm -rf "$fixture"' EXIT
  printf '<content src="loader.html"/>\n' > "$fixture/config.xml"
  if check_package "$fixture" 2>/dev/null; then echo 'Tizen loader guard accepted a package with no loader' >&2; exit 1; fi
  printf '<widget><content src="loader.html"/></widget>\n' > "$fixture/config.xml"
  printf '<script src="loader.js"></script>\n' > "$fixture/loader.html"; echo '//' > "$fixture/loader.js"; echo '<html>' > "$fixture/index.html"
  check_package "$fixture"
  printf '<widget><!-- a -- b --><content src="loader.html"/></widget>\n' > "$fixture/config.xml"
  if check_package "$fixture" 2>/dev/null; then echo 'Tizen loader guard accepted an ill-formed config.xml' >&2; exit 1; fi
  printf '<content src="https://tv.example/app/index.html"/>\n' > "$fixture/config.xml"
  if check_package "$fixture" 2>/dev/null; then echo 'Tizen loader guard accepted a remote content src' >&2; exit 1; fi
  printf '<content src="index.html"/>\n' > "$fixture/config.xml"
  if check_package "$fixture" 2>/dev/null; then echo 'Tizen loader guard accepted a package that launches the build directly' >&2; exit 1; fi
  echo 'Tizen loader guard rejects a package with no loader, a remote content src and a package that skips the loader'
  exit 0
fi

command -v node >/dev/null || { echo "node is required for the loader tests" >&2; exit 1; }
check_package "$root/ravilo-screen/wgt"
node "$root/ravilo-screen/test/loader.test.js"
