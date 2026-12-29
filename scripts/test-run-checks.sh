#!/usr/bin/env bash
# run-checks.sh runs every guard and reports every failure (DEB-11599, FR-1..FR-5): two planted failures both
# surface as annotations on one run, a clean list passes, --fast skips only what is flagged slow, a malformed list is refused.
set -uo pipefail
cd "$(dirname "$0")/.."

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fail=0
check() { # check <what> <condition command>
  if bash -c "$2" >/dev/null 2>&1; then echo "ok   $1"; else echo "FAIL $1"; fail=1; fi
}

cat >"$tmp/planted.list" <<'L'
# a comment, and a blank line below

|first passes|echo fine
|second fails, with a: colon|echo "first failure line"; echo 'a 100% line'; exit 3
slow|slow one passes|echo slow
|third fails|echo "second failure line" >&2; exit 1
|last passes after two failures|echo $BASE_SHA-seen
L
cat >"$tmp/clean.list" <<'L'
|a|true
slow|b|true
L
printf '%s\n' 'not three fields' >"$tmp/bad.list"
printf '%s\n' 'weird||true' >"$tmp/bad-flag.list"

GITHUB_ACTIONS=true RUN_CHECKS_MANIFEST="$tmp/planted.list" BASE_SHA=abc ./scripts/run-checks.sh >"$tmp/planted.out" 2>&1
rc=$?
check "a planted list exits non-zero" "[ $rc -eq 1 ]"
check "the first failure is an annotation titled by its check, comma and colon escaped" "grep -qF '::error title=second fails%2C with a%3A colon::exit 3:' $tmp/planted.out"
check "the annotation carries the check's output, % escaped, newlines as %0A" "grep -qF 'first failure line%0Aa 100%25 line' $tmp/planted.out"
check "the second failure is an annotation too — the run did not stop at the first" "grep -qF '::error title=third fails::exit 1:' $tmp/planted.out && grep -q 'second failure line' $tmp/planted.out"
check "a check after the failures still ran, with BASE_SHA exported" "grep -qx 'abc-seen' $tmp/planted.out"
check "each check's output is a group" "[ \$(grep -c '^::group::' $tmp/planted.out) -eq 5 ] && [ \$(grep -c '^::endgroup::' $tmp/planted.out) -eq 5 ]"
check "the end lists both failures" "awk '/failed:/{f=1} f' $tmp/planted.out | grep -q 'second fails' && awk '/failed:/{f=1} f' $tmp/planted.out | grep -q 'third fails'"
check "passing checks raise no annotation" "[ \$(grep -c '^::error' $tmp/planted.out) -eq 2 ]"

env -u GITHUB_ACTIONS RUN_CHECKS_MANIFEST="$tmp/planted.list" ./scripts/run-checks.sh >"$tmp/plain.out" 2>&1
check "off GitHub there are no workflow commands" "! grep -q '^::' $tmp/plain.out && grep -q 'FAILED' $tmp/plain.out"

RUN_CHECKS_MANIFEST="$tmp/clean.list" ./scripts/run-checks.sh >"$tmp/clean.out" 2>&1
check "a clean list passes" "[ $? -eq 0 ] && grep -q 'all 2 checks passed' $tmp/clean.out"
RUN_CHECKS_MANIFEST="$tmp/clean.list" ./scripts/run-checks.sh --fast >"$tmp/fast.out" 2>&1
check "--fast skips only the slow check" "[ $? -eq 0 ] && grep -q 'skipped (--fast): b' $tmp/fast.out && grep -q 'all 1 checks passed' $tmp/fast.out"
RUN_CHECKS_MANIFEST="$tmp/planted.list" ./scripts/run-checks.sh --list >"$tmp/list.out" 2>&1
check "--list prints every title and runs nothing" "[ \$(wc -l <$tmp/list.out) -eq 5 ] && ! grep -qx 'fine' $tmp/list.out"
RUN_CHECKS_MANIFEST="$tmp/bad.list" ./scripts/run-checks.sh >/dev/null 2>&1
check "a line that is not flags|title|command is refused" "[ $? -eq 2 ]"
RUN_CHECKS_MANIFEST="$tmp/bad-flag.list" ./scripts/run-checks.sh >/dev/null 2>&1
check "an unknown flag is refused" "[ $? -eq 2 ]"

# The real list: every entry names a script that exists, and the only slow one is the de-anonymisation scan.
missing=0
while read -r s; do [[ -f $s ]] || { echo "missing $s"; missing=1; }; done < <(./scripts/run-checks.sh --list | grep -o 'scripts/[A-Za-z0-9_.-]*\.sh' | sort -u)
check "every script the real list runs exists" "[ $missing -eq 0 ]"
check "only check-deanonymization is flagged slow" "[ \"\$(grep -c '^slow|' scripts/checks.list)\" = 1 ] && grep -q '^slow|.*check-deanonymization.sh\$' scripts/checks.list"
check "ci.yml's checks job calls run-checks.sh and no other guard" "awk '/^  checks:/{f=1;next} /^  [a-z-]+:/{f=0} f' .github/workflows/ci.yml | grep -q 'scripts/run-checks.sh' && ! awk '/^  checks:/{f=1;next} /^  [a-z-]+:/{f=0} f' .github/workflows/ci.yml | grep -q 'scripts/check-'"

exit $fail
