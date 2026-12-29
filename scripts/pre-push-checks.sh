#!/usr/bin/env bash
# Run the fast guards on the commit a push to main is about to publish (DEB-11603).
#
#   pre-push-checks.sh <local sha> [<remote sha>]
#
# The shared checkout's .git/hooks/pre-push calls this (read from the pushed commit, not the working tree) once per
# `refs/heads/main` line git hands it. The hook itself is not versioned — it opens with the DEB-2299 Emmy5 refusal, which
# names her agent id — so this script is the part that is. It exports the commit with `git archive` into
# /var/tmp/deb11603-prepush-XXXX and runs that copy's scripts/run-checks.sh --fast, so the shared checkout's uncommitted
# edits never reach the verdict. The copy gets a git directory of its own that borrows the real object store, because
# check-native-names.sh lists files with `git ls-files` and check-tizen-assets.sh --version-bump diffs against the base.
# BASE_SHA is the commit the push replaces (all zeros or empty: a new branch, nothing to compare).
set -uo pipefail

sha="${1:?usage: pre-push-checks.sh <local sha> [<remote sha>]}"
base="${2:-}"
[[ $base =~ ^0+$ ]] && base=""

git rev-parse --verify -q "$sha^{commit}" >/dev/null || { echo "pre-push-checks: $sha is not a commit here" >&2; exit 2; }
objects="$(git rev-parse --path-format=absolute --git-path objects)"

work="$(mktemp -d /var/tmp/deb11603-prepush-XXXXXX)" || exit 2
trap 'rm -rf "$work"' EXIT

# design/incoming is 690 MB of design rounds that no guard reads (3 s of the extract); a guard that starts to read it fails here
# on a missing file, which is a refusal worth looking at, not a pass.
git archive "$sha" -- . ':(exclude)design/incoming' | tar -x -C "$work" || { echo "pre-push-checks: cannot export $sha" >&2; exit 2; }
if [[ ! -x $work/scripts/run-checks.sh ]]; then
  echo "pre-push-checks: $sha has no scripts/run-checks.sh; nothing to run"
  exit 0
fi
git init -q "$work" && echo "$objects" >"$work/.git/objects/info/alternates" \
  && git -C "$work" update-ref --no-deref HEAD "$sha" && git -C "$work" read-tree HEAD \
  || { echo "pre-push-checks: cannot set up a git directory for the export" >&2; exit 2; }

started=$SECONDS
out="$work/.pre-push.out"
BASE_SHA="$base" "$work/scripts/run-checks.sh" --fast >"$out" 2>&1
rc=$?
took=$((SECONDS - started))
if ((rc == 0)); then
  echo "pre-push: the fast guards pass on ${sha:0:12} (${took}s)"
  exit 0
fi
# The whole run: a failed check's own output sits under its "── title" line, above the closing list.
cat "$out" >&2
echo "pre-push: the fast guards fail on ${sha:0:12} (${took}s); push refused." >&2
exit 1
