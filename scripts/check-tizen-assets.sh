#!/usr/bin/env bash
# DEB-4818 FR-17, FR-18 — the .wgt carries the real launcher icon and the on-screen mark.
# DEB-4893 (DEB-4889 FR-19) — and a flag for every country code `shared`'s language table names: the title page draws
# `flags/<cc>.png` from the widget and never fetches a flag from the server.
#   check-tizen-assets.sh                  checks ravilo-screen/wgt, and that ravilo-ui holds the source PNG for every flag the table names
#   check-tizen-assets.sh --packed <dir>   checks that <dir>/flags/<cc>.png exists for every flag the table names (a built widget)
# DEB-5852 (FR-2) — and the two fonts Android TV is set in: fonts/sora.woff2 and fonts/space-grotesk.woff2 packed, 64 KB together at most, and
# screen.css loading each with `font-display: fallback` from the widget's own files (never a URL).
# DEB-9214 (a-samsung-tv-takes-its-app-from-the-server FR-9) — `config.xml`'s version is a committed package version (2.0.0 up), not stamped from the
# release tag, and a change to anything packed that the server does not serve itself raises it.
#   check-tizen-assets.sh --version-bump <base-sha>   fails when ravilo-screen/wgt changed since <base-sha> outside the packed build's own files and config.xml's version did not
#   check-tizen-assets.sh --selftest       plants a placeholder icon, a missing mark, a missing flag and a missing, oversize or fetched font and expects the guard to fail
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# png_size <file> prints "<width>x<height>" from the IHDR chunk (bytes 16-23, big-endian).
png_size() {
  local w h
  read -r w h < <(od -An -tu1 -j16 -N8 "$1" | awk '{print $1*16777216+$2*65536+$3*256+$4, $5*16777216+$6*65536+$7*256+$8}')
  echo "${w}x${h}"
}

# png_header <w> <h> writes the 24 bytes png_size reads: the signature, an IHDR length and tag, then width and height.
png_header() {
  local v
  printf '\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR'
  for v in $1 $2; do
    printf "$(printf '\\x%02x\\x%02x\\x%02x\\x%02x' $((v>>24&255)) $((v>>16&255)) $((v>>8&255)) $((v&255)))"
  done
}

table="$root/shared/src/commonMain/kotlin/dev/jellystructure/shared/tv/LanguageFlags.kt"
sources="$root/ravilo-ui/src/commonMain/composeResources/drawable"

# table_ccs <table file> prints every country code the language table maps to, once.
table_ccs() {
  grep -oE '"[a-z0-9-]+" to "[a-z]{2}"' "$1" | sed 's/.* to "//; s/"$//' | sort -u
}

# check_flags <dir holding flags/> <table file> — every country code in the table has a flags/<cc>.png.
check_flags() {
  local dir="$1" cc ccs missing=0
  ccs=$(table_ccs "$2")
  if [[ -z $ccs ]]; then
    echo "$2 names no flag country codes: the guard could not read the language table" >&2
    return 1
  fi
  while read -r cc; do
    [[ -s $dir/flags/$cc.png ]] || { echo "$dir/flags/$cc.png is missing: the language table maps a language to '$cc'" >&2; missing=1; }
  done <<< "$ccs"
  return $missing
}

# check_sources <drawable dir> <table file> — every country code in the table has the ravilo-ui flag_<cc>.png the build packs.
check_sources() {
  local dir="$1" cc ccs missing=0
  ccs=$(table_ccs "$2")
  [[ -n $ccs ]] || { echo "$2 names no flag country codes: the guard could not read the language table" >&2; return 1; }
  while read -r cc; do
    [[ -s $dir/flag_$cc.png ]] || { echo "$dir/flag_$cc.png is missing: the language table maps a language to '$cc'" >&2; missing=1; }
  done <<< "$ccs"
  return $missing
}

# check_fonts <dir holding fonts/ and screen.css> — both faces packed, at most 64 KB together, and loaded from the widget with font-display: fallback.
FONT_BUDGET_BYTES=65536
check_fonts() {
  local dir="$1" font total=0 size
  for font in sora space-grotesk; do
    [[ -s $dir/fonts/$font.woff2 ]] || { echo "$dir/fonts/$font.woff2 is missing: the shell is set in Sora and Space Grotesk" >&2; return 1; }
    size=$(stat -c %s "$dir/fonts/$font.woff2")
    total=$((total + size))
    grep -qE "url\(\"?fonts/$font\.woff2\"?\)" "$dir/screen.css" || { echo "$dir/screen.css does not load fonts/$font.woff2 from the widget" >&2; return 1; }
  done
  if (( total > FONT_BUDGET_BYTES )); then
    echo "the two fonts weigh $total bytes; FR-2's budget is $FONT_BUDGET_BYTES" >&2
    return 1
  fi
  [[ $(grep -c 'font-display: *fallback' "$dir/screen.css") -ge 2 ]] || { echo "$dir/screen.css: each @font-face needs font-display: fallback (text is never held for a font)" >&2; return 1; }
  if grep -E "@font-face|src: *url" "$dir/screen.css" | grep -qE 'url\(["]?(https?:)?//'; then
    echo "$dir/screen.css fetches a font from the network; the faces load from the widget's own files" >&2
    return 1
  fi
}

# check_shim <dir holding index.html> — DEB-6206: regexp-u-shim.js is packed and index.html loads it (ordering is check-tizen-abort.sh's job).
check_shim() {
  [[ -s $1/regexp-u-shim.js ]] || { echo "$1/regexp-u-shim.js is missing: Chromium 47 has no RegExp u flag" >&2; return 1; }
  grep -q 'src="regexp-u-shim.js"' "$1/index.html" || { echo "$1/index.html does not load regexp-u-shim.js" >&2; return 1; }
}


# The five files of the packed build — the ones the server serves itself (FR-2) and a TV runs from its cache, so a change to them needs no new package.
# Anything else under ravilo-screen/wgt (the loader, config.xml, an icon, the mark, a font, a flag) is the package, and a package change raises its version.
PACKED_BUILD_FILES="index.html screen.css ravilo-screen.js abort-polyfill.js regexp-u-shim.js"

# package_version <config.xml text on stdin> prints the <widget version="…"> attribute.
package_version() {
  tr '\n' ' ' | sed -n 's|.*<widget[^>]* version="\([^"]*\)".*|\1|p'
}

# check_package_version <wgt dir> — a MAJOR.MINOR.PATCH inside Tizen's [0-255].[0-255].[0-65535] ceiling, from 2.0.0 up (above every 1.x package installed before the loader).
check_package_version() {
  local v
  v=$(package_version < "$1/config.xml")
  if ! [[ $v =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
    echo "$1/config.xml: the widget's version '$v' is not MAJOR.MINOR.PATCH" >&2
    return 1
  fi
  if (( BASH_REMATCH[1] > 255 || BASH_REMATCH[2] > 255 || BASH_REMATCH[3] > 65535 )); then
    echo "$1/config.xml: version $v exceeds Tizen's [0-255].[0-255].[0-65535] ceiling" >&2
    return 1
  fi
  if (( BASH_REMATCH[1] < 2 )); then
    echo "$1/config.xml: version $v is below 2.0.0; the loader must install over every 1.x package as an update" >&2
    return 1
  fi
}

# check_version_bump <repo dir> <base sha> — see --version-bump.
check_version_bump() {
  local repo="$1" base="$2" changed pkg f before after
  changed=$(git -C "$repo" diff --name-only "$base" HEAD -- ravilo-screen/wgt/) || { echo "cannot diff against $base" >&2; return 1; }
  pkg=""
  while IFS= read -r f; do
    [[ -n $f ]] || continue
    case " $PACKED_BUILD_FILES " in *" ${f#ravilo-screen/wgt/} "*) continue ;; esac
    pkg+="$f "
  done <<< "$changed"
  [[ -n $pkg ]] || return 0
  before=$(git -C "$repo" show "$base:ravilo-screen/wgt/config.xml" 2>/dev/null | package_version || true)
  after=$(git -C "$repo" show "HEAD:ravilo-screen/wgt/config.xml" | package_version)
  # The commit that introduces the loader IS the 2.0.0 package (FR-9: it starts at 2.0.0 and installs over every 1.x one): a base with no loader.js has shipped no loader to raise past.
  if [[ $before == 2.0.0 && $after == 2.0.0 ]] && ! git -C "$repo" cat-file -e "$base:ravilo-screen/wgt/loader.js" 2>/dev/null; then
    return 0
  fi
  if [[ -n $before && $before == "$after" ]]; then
    echo "ravilo-screen/wgt changed since ${base:0:12} ($pkg) but config.xml's version is still $after: raise it (minor) in the commit that changes the package (a-samsung-tv-takes-its-app-from-the-server FR-9)" >&2
    return 1
  fi
}

# check_wgt <wgt dir>
check_wgt() {
  local dir="$1" icon size src
  icon=$(sed -n 's|.*<icon src="\([^"]*\)".*|\1|p' "$dir/config.xml" | head -1)
  if [[ -z $icon || ! -s $dir/$icon ]]; then
    echo "$dir/config.xml names icon '$icon', which is not in the widget" >&2
    return 1
  fi
  size=$(png_size "$dir/$icon")
  if [[ $size != 512x288 ]]; then
    echo "$dir/$icon is $size; the Smart Hub tile takes the icon's own shape, so the launcher icon is the 16:9 512x288" >&2
    return 1
  fi
  # Every <img class="mark" src="…"> must name a file packed beside index.html.
  local marks
  marks=$(grep -oE '<img class="(brand-)?mark" src="[^"]*"' "$dir/index.html" | sed 's|.*src="||; s|"$||' || true)
  if [[ -z $marks ]]; then
    echo "$dir/index.html has no <img class=\"mark\">: the setup screen would draw no Ravilo logo" >&2
    return 1
  fi
  while read -r src; do
    case $src in http*|//*) echo "$dir/index.html fetches its mark from $src; it must be packed in the widget" >&2; return 1 ;; esac
    [[ -s $dir/$src ]] || { echo "$dir/index.html names mark '$src', which is not in the widget" >&2; return 1; }
  done <<< "$marks"
}

if [[ ${1:-} == --selftest ]]; then
  fixture="$(mktemp -d)"
  trap 'rm -rf "$fixture"' EXIT
  printf '<icon src="icon.png"/>\n' > "$fixture/config.xml"
  png_header 128 128 > "$fixture/icon.png"
  printf '<img class="mark" src="mark.svg" alt="">\n' > "$fixture/index.html"
  if check_wgt "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a 128x128 icon' >&2; exit 1; fi
  png_header 512 288 > "$fixture/icon.png"
  if check_wgt "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a mark that is not packed' >&2; exit 1; fi
  printf '<div class="mark"></div>\n' > "$fixture/index.html"
  if check_wgt "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a mark that is not an image' >&2; exit 1; fi
  printf '<svg/>' > "$fixture/mark.svg"
  printf '<img class="mark" src="mark.svg" alt="">\n' > "$fixture/index.html"
  check_wgt "$fixture"
  # FR-19 — a flag the table names but the widget (or the source drawables) lacks.
  printf 'val T = mapOf("en" to "gb", "da" to "dk")\n' > "$fixture/table.kt"
  mkdir -p "$fixture/flags" "$fixture/drawable"
  printf 'png' > "$fixture/flags/gb.png"
  if check_flags "$fixture" "$fixture/table.kt" 2>/dev/null; then echo 'Tizen assets guard accepted a table flag that is not packed' >&2; exit 1; fi
  printf 'png' > "$fixture/flags/dk.png"
  check_flags "$fixture" "$fixture/table.kt"
  printf 'png' > "$fixture/drawable/flag_gb.png"
  if check_sources "$fixture/drawable" "$fixture/table.kt" 2>/dev/null; then echo 'Tizen assets guard accepted a table flag with no source image' >&2; exit 1; fi
  printf 'png' > "$fixture/drawable/flag_dk.png"
  check_sources "$fixture/drawable" "$fixture/table.kt"
  printf 'nothing here\n' > "$fixture/empty.kt"
  if check_flags "$fixture" "$fixture/empty.kt" 2>/dev/null; then echo 'Tizen assets guard accepted a table it could not read' >&2; exit 1; fi
  # FR-2 — a font that is not packed, too heavy, or not loaded `fallback` from the widget.
  mkdir -p "$fixture/fonts"
  printf '@font-face { font-family: "Sora"; font-display: fallback; src: url("fonts/sora.woff2") format("woff2"); }\n@font-face { font-family: "Space Grotesk"; font-display: fallback; src: url("fonts/space-grotesk.woff2") format("woff2"); }\n' > "$fixture/screen.css"
  printf 'x' > "$fixture/fonts/sora.woff2"
  if check_fonts "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a font that is not packed' >&2; exit 1; fi
  head -c 40000 /dev/zero > "$fixture/fonts/sora.woff2"; head -c 30000 /dev/zero > "$fixture/fonts/space-grotesk.woff2"
  if check_fonts "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted fonts over the 64 KB budget' >&2; exit 1; fi
  head -c 20000 /dev/zero > "$fixture/fonts/sora.woff2"
  check_fonts "$fixture"
  sed -i 's/font-display: fallback/font-display: swap/' "$fixture/screen.css"
  if check_fonts "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a font that is not font-display: fallback' >&2; exit 1; fi
  sed -i 's/font-display: swap/font-display: fallback/' "$fixture/screen.css"
  check_fonts "$fixture"
  printf '@font-face { font-family: "Sora"; font-display: fallback; src: url("https://fonts.example/sora.woff2"); }\n' >> "$fixture/screen.css"
  if check_fonts "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a font fetched from the network' >&2; exit 1; fi
  # DEB-6206 — the u-flag shim, packed and loaded.
  if check_shim "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted a widget with no regexp shim' >&2; exit 1; fi
  echo '// stub' > "$fixture/regexp-u-shim.js"
  if check_shim "$fixture" 2>/dev/null; then echo 'Tizen assets guard accepted an index.html that does not load the regexp shim' >&2; exit 1; fi
  printf '<script src="regexp-u-shim.js"></script>\n' > "$fixture/index.html"
  check_shim "$fixture"
  # DEB-9214 (FR-9) — the package version: a shape, a ceiling, a floor of 2.0.0; and a package change that leaves it alone.
  mkdir -p "$fixture/ver"
  for bad in 1.0.0 1.70.0 2.0 2.256.0 256.0.0 2.0.65536 abc; do
    printf '<widget xmlns="http://www.w3.org/ns/widgets"\n        id="x"\n        version="%s"\n        viewmodes="fullscreen">\n<tizen:application required_version="2.4"/></widget>\n' "$bad" > "$fixture/ver/config.xml"
    if check_package_version "$fixture/ver" 2>/dev/null; then echo "Tizen assets guard accepted the package version $bad" >&2; exit 1; fi
  done
  printf '<widget xmlns="http://www.w3.org/ns/widgets"\n        id="x"\n        version="2.0.0"\n        viewmodes="fullscreen">\n<tizen:application required_version="2.4"/></widget>\n' > "$fixture/ver/config.xml"
  check_package_version "$fixture/ver"
  repo="$fixture/repo"
  mkdir -p "$repo/ravilo-screen/wgt"
  git -C "$repo" init -q
  git -C "$repo" config user.email guard@example.invalid
  git -C "$repo" config user.name guard
  cp "$fixture/ver/config.xml" "$repo/ravilo-screen/wgt/config.xml"
  echo a > "$repo/ravilo-screen/wgt/index.html"
  echo a > "$repo/ravilo-screen/wgt/screen.css"
  echo a > "$repo/unrelated.txt"
  git -C "$repo" add -A && git -C "$repo" commit -qm base
  base=$(git -C "$repo" rev-parse HEAD)
  commit() { git -C "$repo" add -A && git -C "$repo" commit -qm "$1"; }
  check_version_bump "$repo" "$base"                                                  # nothing changed
  echo b > "$repo/unrelated.txt"; commit unrelated
  check_version_bump "$repo" "$base"                                                  # outside the widget
  echo b > "$repo/ravilo-screen/wgt/index.html"; echo b > "$repo/ravilo-screen/wgt/screen.css"; commit build
  check_version_bump "$repo" "$base"                                                  # the packed build changes freely
  echo b > "$repo/ravilo-screen/wgt/loader.js"; commit loader
  check_version_bump "$repo" "$base"                                                  # the commit that introduces the loader ships as 2.0.0
  loaded=$(git -C "$repo" rev-parse HEAD)
  echo c > "$repo/ravilo-screen/wgt/loader.js"; commit loader2
  if check_version_bump "$repo" "$loaded" 2>/dev/null; then echo 'Tizen assets guard accepted a changed loader.js with the version unchanged' >&2; exit 1; fi
  sed -i 's/version="2.0.0"/version="2.1.0"/' "$repo/ravilo-screen/wgt/config.xml"; commit bump
  check_version_bump "$repo" "$loaded"                                                # raised: fine
  base2=$(git -C "$repo" rev-parse HEAD)
  echo c > "$repo/ravilo-screen/wgt/icon.png"; commit icon
  if check_version_bump "$repo" "$base2" 2>/dev/null; then echo 'Tizen assets guard accepted a changed icon with the version unchanged' >&2; exit 1; fi
  base3=$(git -C "$repo" rev-parse HEAD)
  sed -i 's/required_version="2.4"/required_version="2.3"/' "$repo/ravilo-screen/wgt/config.xml"; commit privilege
  if check_version_bump "$repo" "$base3" 2>/dev/null; then echo 'Tizen assets guard accepted a config.xml change with the version unchanged' >&2; exit 1; fi
  echo 'Tizen assets guard rejects a placeholder icon, a missing mark, a non-image mark, a flag the table names that is not packed, a font that is missing, oversize or not loaded fallback from the widget, and a package change that leaves config.xml'"'"'s version alone'
  exit 0
fi

if [[ ${1:-} == --version-bump ]]; then
  base="${2:-}"
  if [[ -z $base || $base =~ ^0+$ ]]; then
    echo "no base commit (a new branch or a first push): nothing to compare the package version against"
    exit 0
  fi
  if ! git -C "$root" cat-file -e "$base^{commit}" 2>/dev/null; then
    git -C "$root" fetch --no-tags --depth=1 origin "$base" 2>/dev/null || { echo "base $base is not reachable (a force-push?): not comparing the package version"; exit 0; }
  fi
  check_version_bump "$root" "$base"
  echo "ravilo-screen/wgt's package version is raised wherever the package changed since ${base:0:12}"
  exit 0
fi

if [[ ${1:-} == --packed ]]; then
  check_flags "${2:?usage: check-tizen-assets.sh --packed <dir>}" "$table"
  check_fonts "$2"
  check_shim "$2"
  echo "Widget at $2 packs a flag for every country code the language table names, Sora and Space Grotesk within 64 KB, and regexp-u-shim.js"
  exit 0
fi

check_wgt "$root/ravilo-screen/wgt"
check_package_version "$root/ravilo-screen/wgt"
check_shim "$root/ravilo-screen/wgt"
check_sources "$sources" "$table"
# A built widget (syncScreenReceiver has run) must carry them too.
[[ ! -d $root/ravilo-screen/wgt/flags ]] || check_flags "$root/ravilo-screen/wgt" "$table"
[[ ! -d $root/ravilo-screen/wgt/fonts ]] || check_fonts "$root/ravilo-screen/wgt"
echo "Tizen widget (package version $(package_version < "$root/ravilo-screen/wgt/config.xml")) carries the 512x288 icon, a packed Ravilo mark and a flag for every language the table names"
