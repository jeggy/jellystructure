#!/usr/bin/env bash
# DEB-8301 FR-R333-9 — flatpak/ravilo starts the app with the soft core limit at 0 (the JDK launcher's child aborts at
# every launch; without a core the desktop reports no crash), leaves the hard limit alone, and passes every argument on.
set -uo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
fail=0
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

cat >"$tmp/Ravilo" <<'S'
#!/bin/sh
echo "soft=$(ulimit -S -c) hard=$(ulimit -H -c) args=$#:$1|$2"
S
chmod +x "$tmp/Ravilo"
grep -q '^exec /app/ravilo/bin/Ravilo "\$@"$' flatpak/ravilo || { echo "FAIL: flatpak/ravilo no longer execs /app/ravilo/bin/Ravilo \"\$@\""; exit 1; }
sed "s#/app/ravilo/bin/Ravilo#$tmp/Ravilo#" flatpak/ravilo >"$tmp/ravilo"

# Start from a generous limit, as a desktop session has, so the 0 is the launcher's doing.
out=$( (ulimit -S -c unlimited 2>/dev/null; hard_before=$(ulimit -H -c); echo "before=$hard_before"; sh "$tmp/ravilo" "a b" --mpv-bench) 2>&1 )
check "the soft core limit is 0" 'grep -q "soft=0 " <<<"$out"'
check "the hard core limit is what it was" '[ "$(grep -o "hard=[a-z0-9]*" <<<"$out")" = "hard=$(grep -o "before=[a-z0-9]*" <<<"$out" | cut -d= -f2)" ]'
check "every argument arrives as given" 'grep -q "args=2:a b|--mpv-bench" <<<"$out"'

[ "$fail" = 0 ] && echo "test-flatpak-launcher: ok"
exit "$fail"
