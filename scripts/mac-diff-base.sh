#!/usr/bin/env bash
# DEB-7140 (restores FR-R331-7) — the commit ci-macos.yml's `changed` job should diff HEAD against on a push to main:
# the newest earlier run of this workflow whose Mac decision actually held, i.e. its `changed` job finished and its
# `macos` job was not cancelled or left unrun. `github.event.before` is the previous PUSH's tip, and a push that a newer
# one replaced while pending is cancelled — its Mac change would fall between two diffs and never be built.
#
# Prints the SHA, or nothing when none can be found (the caller then builds). Needs GH_TOKEN with `actions: read`,
# GITHUB_REPOSITORY, GITHUB_WORKFLOW (the caller's name, "Mac build on main",
# which ci-macos-push.yml fixes and must not rename) and GITHUB_RUN_ID; run inside a full checkout.
set -uo pipefail

api() { curl -fsS -H "Authorization: Bearer ${GH_TOKEN:-}" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/$GITHUB_REPOSITORY/$1"; }

# Newest first; a cancelled run is a candidate too, because its `changed` job may have finished.
candidates() {
  api "actions/runs?branch=main&event=push&status=completed&per_page=30" |
    jq -r --arg wf "$GITHUB_WORKFLOW" --arg me "${GITHUB_RUN_ID:-0}" \
      '.workflow_runs[] | select(.name == $wf and (.id | tostring) != $me) | "\(.id) \(.head_sha) \(.conclusion)"'
}

# 0 when the run's Mac decision held. A skipped `macos` job in a CANCELLED run is ambiguous (nothing Mac-shaped, or never
# evaluated), so it does not count — the cost of a wrong "no" is one extra Mac build, the cost of a wrong "yes" is this bug.
decision_held() {
  local run_id=$1 conclusion=$2
  api "actions/runs/$run_id/jobs?per_page=100" | jq -e --arg c "$conclusion" '
    (.jobs | map(select(.name == "macos / changed")) | first | .conclusion) == "success"
    and ((.jobs | map(select(.name == "macos / macos")) | first | .conclusion) as $m
         | $m == "success" or $m == "failure" or ($m == "skipped" and $c != "cancelled"))' >/dev/null
}

main() {
  local run_id sha conclusion
  while read -r run_id sha conclusion; do
    git cat-file -e "$sha^{commit}" 2>/dev/null || continue
    git merge-base --is-ancestor "$sha" HEAD 2>/dev/null || continue
    if decision_held "$run_id" "$conclusion"; then
      echo "$sha"
      return 0
    fi
  done < <(candidates || true)
  return 0
}

if [ "${BASH_SOURCE[0]}" = "$0" ]; then main; fi
