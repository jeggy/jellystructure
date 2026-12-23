#!/usr/bin/env bash
# DEB-7140 FR-1 — mac-diff-base.sh picks the newest earlier run whose Mac decision held, and says nothing (so the
# workflow builds) when there is none. The GitHub API is replaced by fixtures; the git history is a throwaway repo.
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
fail=0
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

cd "$tmp" && git init -q . && git config user.email t@t && git config user.name t
for n in a b c d; do echo "$n" >f; git add f; git commit -qm "$n"; eval "$n=\$(git rev-parse HEAD)"; done
git checkout -q --detach "$d"
git checkout -q -b side "$a"; echo x >g; git add g; git commit -qm side; side=$(git rev-parse HEAD)
git checkout -q --detach "$d"

export GITHUB_REPOSITORY=o/r GITHUB_WORKFLOW="Mac build on main" GITHUB_RUN_ID=99
# shellcheck source=mac-diff-base.sh
source "$here/mac-diff-base.sh"

# runs.txt: "id sha conclusion", newest first. jobs-<id>: "<changed> <macos>" conclusions, "-" for a job that never ran.
api() {
  case "$1" in
    actions/runs\?*) jq -n --rawfile r "$tmp/runs.txt" '{workflow_runs: ($r | split("\n") | map(select(length>0) | split(" ")
        | {id: (.[0]|tonumber), name: "Mac build on main", head_sha: .[1], conclusion: .[2]}))}' ;;
    actions/runs/*/jobs*) id=${1#actions/runs/}; id=${id%%/*}; read -r ch mac <"$tmp/jobs-$id" || return 1
      jq -n --arg ch "$ch" --arg mac "$mac" '{jobs: [{name: "macos / changed", conclusion: (if $ch=="-" then null else $ch end)},
        {name: "macos / macos", conclusion: (if $mac=="-" then null else $mac end)}]}' ;;
    *) return 1 ;;
  esac
}
base() { main 2>/dev/null; }

# The DEB-6855 shape: c's run was cancelled with its Mac job never run; b built fine. The base is b, so c's change is diffed.
printf '3 %s cancelled\n2 %s success\n' "$c" "$b" >"$tmp/runs.txt"
echo "success skipped" >"$tmp/jobs-2"; echo "success cancelled" >"$tmp/jobs-3"
check "a cancelled run whose Mac job never ran is passed over" '[ "$(base)" = "$b" ]'

echo "success skipped" >"$tmp/jobs-3"
check "a cancelled run with a SKIPPED Mac job is ambiguous, so passed over" '[ "$(base)" = "$b" ]'

echo "success success" >"$tmp/jobs-3"
check "a cancelled run whose Mac build finished is a base" '[ "$(base)" = "$c" ]'

echo "success failure" >"$tmp/jobs-3"
check "an advisory Mac failure still built, so it is a base" '[ "$(base)" = "$c" ]'

printf '3 %s success\n2 %s success\n' "$c" "$b" >"$tmp/runs.txt"; echo "success skipped" >"$tmp/jobs-3"
check "a finished run that skipped the Mac build (nothing Mac-shaped) is a base" '[ "$(base)" = "$c" ]'

echo "- -" >"$tmp/jobs-3"; echo "failure -" >"$tmp/jobs-2"
check "no run with a finished decision: prints nothing, the caller builds" '[ -z "$(base)" ]'

printf '3 %s success\n2 %s success\n' "$side" "$b" >"$tmp/runs.txt"; echo "success success" >"$tmp/jobs-3"; echo "success success" >"$tmp/jobs-2"
check "a run on a commit that is not an ancestor of HEAD is skipped" '[ "$(base)" = "$b" ]'

: >"$tmp/runs.txt"
check "no earlier run at all: prints nothing" '[ -z "$(base)" ]'

[ "$fail" = 0 ] && echo "test-mac-diff-base: ok"
exit "$fail"
