#!/usr/bin/env bash
# pre-push-checks.sh runs the fast guards on the pushed commit and nothing else (DEB-11603, FR-1..FR-4): a planted failure in the
# commit refuses, a clean commit passes, an uncommitted edit in the checkout changes neither verdict, BASE_SHA reaches the
# guards, the export is cleaned up, and a commit with no runner is let through.
set -uo pipefail
cd "$(dirname "$0")/.."
src="$PWD"
# The copies below run the real run-checks.sh; a manifest or a CI flag inherited from the caller (test-run-checks.sh plants
# failures through RUN_CHECKS_MANIFEST) would point them at the outer list (DEB-11642).
unset RUN_CHECKS_MANIFEST GITHUB_ACTIONS

tmp="$(mktemp -d /var/tmp/deb11603-test-XXXXXX)"
trap 'rm -rf "$tmp"' EXIT
fail=0
check() { # check <what> <condition command>
  if bash -c "$2" >/dev/null 2>&1; then echo "ok   $1"; else echo "FAIL $1"; fail=1; fi
}

repo="$tmp/repo"
mkdir -p "$repo/scripts"
git init -q "$repo"
git -C "$repo" config user.email guard@example.invalid
git -C "$repo" config user.name guard
cp "$src/scripts/run-checks.sh" "$src/scripts/pre-push-checks.sh" "$repo/scripts/"
cat >"$repo/scripts/checks.list" <<'L'
|passes|true
|reads the committed file|test "$(cat marker.txt)" = committed
|sees the base|echo "base=$BASE_SHA" >&2; test -z "$BASE_SHA" || test -n "$BASE_SHA"
|lists the files git knows|test "$(git ls-files marker.txt)" = marker.txt
slow|slow one is skipped|exit 9
L
echo committed >"$repo/marker.txt"
git -C "$repo" add -A && git -C "$repo" commit -qm clean
clean=$(git -C "$repo" rev-parse HEAD)
printf '%s\n' '|planted failure|echo "planted: this guard fails" >&2; exit 1' >>"$repo/scripts/checks.list"
git -C "$repo" commit -qam planted
planted=$(git -C "$repo" rev-parse HEAD)
git -C "$repo" checkout -q "$clean" 2>/dev/null

before=$(ls /var/tmp | grep -c '^deb11603-prepush-' || true)
run() { (cd "$repo" && bash "$src/scripts/pre-push-checks.sh" "$@") ; }

run "$clean" "$clean" >"$tmp/clean.out" 2>&1
check "a clean commit passes" "[ $? -eq 0 ] && grep -q 'fast guards pass' $tmp/clean.out"

run "$planted" "$clean" >"$tmp/planted.out" 2>&1
rc=$?
check "a planted failure refuses the push" "[ $rc -eq 1 ] && grep -q 'push refused' $tmp/planted.out"
check "the slow check is skipped, the others run" "grep -q 'skipped (--fast): slow one' $tmp/planted.out && grep -q 'ok .*: reads the committed file' $tmp/planted.out"
check "the failure's own output and the list are printed" "grep -q 'planted: this guard fails' $tmp/planted.out && grep -q '  - planted failure' $tmp/planted.out"

# The checkout is dirty: one edit would break a guard on the clean commit, one would mend the planted one.
echo dirty >"$repo/marker.txt"
git -C "$repo" show "$clean:scripts/checks.list" >"$repo/scripts/checks.list"
run "$planted" "$clean" >"$tmp/dirty-planted.out" 2>&1
check "an uncommitted edit does not mend a failing commit" "[ $? -eq 1 ]"
git -C "$repo" show "$planted:scripts/checks.list" >"$repo/scripts/checks.list"
run "$clean" "$clean" >"$tmp/dirty-clean.out" 2>&1
check "an uncommitted edit does not break a passing commit" "[ $? -eq 0 ]"
git -C "$repo" checkout -q -- . 2>/dev/null

run "$clean" 0000000000000000000000000000000000000000 >"$tmp/newbranch.out" 2>&1
check "an all-zero remote sha is no base, not an error" "[ $? -eq 0 ]"
run deadbeefdeadbeefdeadbeefdeadbeefdeadbeef >"$tmp/nosuch.out" 2>&1
check "a sha that is not a commit is refused" "[ $? -eq 2 ]"

# A commit older than the runner has nothing to run and is let through.
git -C "$repo" checkout -q --orphan old && git -C "$repo" rm -rfq . && echo x >"$repo/x" && git -C "$repo" add x && git -C "$repo" commit -qm old
old=$(git -C "$repo" rev-parse HEAD)
run "$old" "$clean" >"$tmp/old.out" 2>&1
check "a commit with no run-checks.sh is let through" "[ $? -eq 0 ] && grep -q 'nothing to run' $tmp/old.out"

after=$(ls /var/tmp | grep -c '^deb11603-prepush-' || true)
check "no export is left behind" "[ $before -eq $after ]"

# The real list runs this test. (It does not run the real commit through pre-push-checks.sh: the list would run this test again.)
check "the real list runs this test" "grep -q 'test-pre-push-checks.sh' scripts/checks.list"

exit $fail
