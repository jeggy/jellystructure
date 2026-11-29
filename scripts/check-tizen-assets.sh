#!/usr/bin/env bash
# DEB-4818 FR-17, FR-18 — the .wgt carries the real launcher icon and the on-screen mark.
# DEB-4893 (DEB-4889 FR-19) — and a flag for every country code `shared`'s language table names: the title page draws
# `flags/<cc>.png` from the widget and never fetches a flag from the server.
#   check-tizen-assets.sh                  checks ravilo-screen/wgt, and that ravilo-ui holds the source PNG for every flag the table names
#   check-tizen-assets.sh --packed <dir>   checks that <dir>/flags/<cc>.png exists for every flag the table names (a built widget)
# DEB-5852 (FR-2) — and the two fonts Android TV is set in: fonts/sora.woff2 and fonts/space-grotesk.woff2 packed, 64 KB together at most, and
# screen.css loading each with `font-display: fallback` from the widget's own files (never a URL).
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
  echo 'Tizen assets guard rejects a placeholder icon, a missing mark, a non-image mark, a flag the table names that is not packed, and a font that is missing, oversize or not loaded fallback from the widget'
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
check_shim "$root/ravilo-screen/wgt"
check_sources "$sources" "$table"
# A built widget (syncScreenReceiver has run) must carry them too.
[[ ! -d $root/ravilo-screen/wgt/flags ]] || check_flags "$root/ravilo-screen/wgt" "$table"
[[ ! -d $root/ravilo-screen/wgt/fonts ]] || check_fonts "$root/ravilo-screen/wgt"
echo "Tizen widget carries the 512x288 icon, a packed Ravilo mark and a flag for every language the table names"
