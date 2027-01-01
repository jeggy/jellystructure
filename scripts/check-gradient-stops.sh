#!/usr/bin/env bash
# DEB-11932 (FR-2 of a-shade-is-proven-by-what-it-draws.md) — a gradient's stops reach Skia in ascending order, by construction.
#
# Compose hands `colorStops` to Skia unchecked. A list in the wrong order is not an error anywhere: Skia pins each position to be no
# less than the one before, every later stop lands at the end and the rest is padded with the first colour. DEB-11753's shelf
# reversed a list that was already in order and shipped as a flat 82 % black box (DEB-11934, v1.89).
#
# In `ravilo-ui/src` this fails on
#   - a `colorStops =` whose argument is neither a literal `arrayOf(` nor `orderedStops(` (theme/GradientStops.kt, which sorts and
#     clamps), unless the line carries `// stops: authored CSS` (the channel card's brand fill reproduces a CSS gradient as authored);
#   - an `arrayOf(` given to `colorStops =` with a position that is not a number written out (that is a computed stop: use the helper);
#   - a literal list — that `arrayOf(`, or the positional `verticalGradient(0f to …, 0.5f to …)` form — whose numeric positions
#     descend. Equal positions stand: they are CSS's hard stop.
#
#   check-gradient-stops.sh            every .kt under ravilo-ui/src
#   check-gradient-stops.sh FILE...    just those files (how the reversed-stops case is fed to it)
#   check-gradient-stops.sh --selftest plants each failure in a temp file and proves the guard catches it
set -euo pipefail
cd "$(dirname "$0")/.."

scan() {
python3 -I - "$@" <<'PY'
import re, sys

MARK = "// stops: authored CSS"
NUM = r"-?(?:\d+\.?\d*|\.\d+)f?"
PAIR = re.compile(r"^\s*(" + NUM + r")\s+to\b")

def balanced(text, i):
    """text[i] is '(' -> (content, index after the closing paren); skips strings and char literals."""
    depth, j = 0, i
    while j < len(text):
        c = text[j]
        if c == '"':
            j += 1
            while j < len(text) and text[j] != '"':
                j += 2 if text[j] == "\\" else 1
        elif c == "'":
            j += 1
            while j < len(text) and text[j] != "'":
                j += 2 if text[j] == "\\" else 1
        elif c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
            if depth == 0:
                return text[i + 1:j], j + 1
        j += 1
    return text[i + 1:], len(text)

def top_level_split(s):
    parts, depth, cur, j = [], 0, [], 0
    while j < len(s):
        c = s[j]
        if c == '"':
            k = j + 1
            while k < len(s) and s[k] != '"':
                k += 2 if s[k] == "\\" else 1
            cur.append(s[j:k + 1]); j = k + 1; continue
        if c in "([{<" and not (c == "<" and depth == 0): depth += 1
        elif c in ")]}" : depth -= 1
        if c == "," and depth == 0:
            parts.append("".join(cur)); cur = []
        else:
            cur.append(c)
        j += 1
    parts.append("".join(cur))
    return parts

def positions(elements):
    out = []
    for e in elements:
        m = PAIR.match(e)
        if m:
            out.append(float(m.group(1).rstrip("f")))
    return out

bad = 0
for path in sys.argv[1:]:
    text = open(path, encoding="utf-8").read()
    def line_of(i): return text.count("\n", 0, i) + 1
    def line_text(i):
        a = text.rfind("\n", 0, i) + 1
        b = text.find("\n", i); b = len(text) if b < 0 else b
        return text[a:b]
    def fail(i, why):
        global bad
        bad += 1
        print(f"{path}:{line_of(i)}: {why}")

    for m in re.finditer(r"\bcolorStops\s*=\s*", text):
        if MARK in line_text(m.start()):
            continue
        rest = text[m.end():]
        if rest.startswith("orderedStops("):
            continue
        if rest.startswith("arrayOf("):
            content, _ = balanced(text, m.end() + len("arrayOf"))
            els = [e for e in top_level_split(content) if e.strip()]
            bad_el = [e for e in els if not PAIR.match(e)]
            if bad_el:
                fail(m.start(), "colorStops = arrayOf(…) with a position that is not a number written out — a computed stop goes through orderedStops(…)")
                continue
            p = positions(els)
            if any(b < a for a, b in zip(p, p[1:])):
                fail(m.start(), f"colorStops positions descend: {p}")
            continue
        fail(m.start(), "colorStops = … is neither a literal arrayOf(…) nor orderedStops(…) (or mark an authored CSS gradient with '" + MARK + "')")

    for m in re.finditer(r"\b(?:vertical|horizontal|radial|sweep)Gradient\(", text):
        content, _ = balanced(text, m.end() - 1)
        p = positions(top_level_split(content))
        if any(b < a for a, b in zip(p, p[1:])):
            fail(m.start(), f"gradient positions descend: {p}")

sys.exit(1 if bad else 0)
PY
}

if [ "${1:-}" = "--selftest" ]; then
  tmp=$(mktemp -d /var/tmp/check-gradient-stops-XXXXXX)
  trap 'rm -rf "$tmp"' EXIT
  expect() { # name, fail|pass, body
    printf 'package t\nfun f() {\n%s\n}\n' "$3" > "$tmp/$1.kt"
    if scan "$tmp/$1.kt" >/dev/null 2>&1; then got=pass; else got=fail; fi
    if [ "$got" != "$2" ]; then echo "SELFTEST: $1 should $2, it did $got"; exit 1; fi
  }
  expect literal-ascending  pass 'Brush.verticalGradient(colorStops = arrayOf(0f to A, 0.28f to B,
      1f to C))'
  expect literal-equal      pass 'Brush.verticalGradient(colorStops = arrayOf(0f to A, 0.5f to B, 0.5f to C, 1f to D))'
  expect helper             pass 'Brush.verticalGradient(colorStops = orderedStops(stops))'
  expect authored-css       pass 'LinearGradientShader(colorStops = stops, tileMode = T) // stops: authored CSS'
  expect positional-ascend  pass 'Brush.horizontalGradient(0f to A, 0.55f to B, 1f to C)'
  expect list-form          pass 'Brush.verticalGradient(listOf(A, B))'
  expect literal-descending fail 'Brush.verticalGradient(colorStops = arrayOf(1f to A, 0.5f to B, 0f to C))'
  expect positional-descend fail 'Brush.horizontalGradient(1f to A, 0.3f to B, 0f to C)'
  expect computed-array     fail 'Brush.verticalGradient(colorStops = arrayOf((300f - h) / 300f to A, 1f to B))'
  expect mapped-list        fail 'Brush.verticalGradient(colorStops = xs.map { (h, a) -> h to a }.reversed().toTypedArray())'
  expect bare-variable      fail 'Brush.verticalGradient(colorStops = stops.toTypedArray())'
  expect marker-elsewhere   fail '// stops: authored CSS
Brush.verticalGradient(colorStops = stops)'
  echo "OK — the guard passes the ordered cases and fails the planted ones."
  exit 0
fi

if [ "$#" -gt 0 ]; then
  files=("$@")
else
  mapfile -t files < <(find ravilo-ui/src -name '*.kt' | sort)
fi

if scan "${files[@]}"; then
  echo "OK — every gradient's stops are written in ascending order or go through orderedStops(…)."
else
  echo
  echo "A computed stop list goes through orderedStops(…) (ravilo-ui/.../theme/GradientStops.kt), which sorts it and clamps it to 0..1."
  echo "A literal list writes its positions in ascending order. An authored CSS gradient keeps its order and says so: '// stops: authored CSS'."
  exit 1
fi
