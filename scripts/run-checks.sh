#!/usr/bin/env bash
# Run every guard in scripts/checks.list and report every failure, not the first (DEB-11599).
#
# `ci / checks` used to be 36 steps, and a step that fails stops the job: on cb284919a check-native-names failed and hid
# check-timeouts, so fixing the first bought a second red cycle of the single Publish slot. Here each check runs, its output
# is kept, and the script exits non-zero at the end with the full list of what failed. ci.yml's `checks` job and the
# pre-push hook both run this, so CI and the hook cannot disagree about what a guard is.
#
#   run-checks.sh           every check (CI)
#   run-checks.sh --fast    skips the checks flagged `slow` in the list (the hook: check-deanonymization is 95 s of the 104)
#   run-checks.sh --list    prints the titles and commands, runs nothing
#
# On GitHub Actions each check's output is a ::group:: and each failure is a ::error title=<check>:: annotation carrying the
# last lines of that output — an annotation is public, the job log is not (DEB-11114). Elsewhere the same text is plain.
# RUN_CHECKS_MANIFEST points at another list (scripts/test-run-checks.sh plants failures this way); BASE_SHA is the commit a
# push replaced, which check-tizen-assets.sh --version-bump compares against (empty: it skips).
set -uo pipefail
cd "$(dirname "$0")/.."

manifest="${RUN_CHECKS_MANIFEST:-scripts/checks.list}"
fast=0
list=0
for arg in "$@"; do
  case "$arg" in
    --fast) fast=1 ;;
    --list) list=1 ;;
    *) echo "usage: run-checks.sh [--fast] [--list]" >&2; exit 2 ;;
  esac
done
export BASE_SHA="${BASE_SHA:-}"
gha="${GITHUB_ACTIONS:-}"

# Workflow-command escaping: a message escapes % and newlines, a property also , and :.
esc_data() { local s="${1//'%'/%25}"; s="${s//$'\r'/}"; printf '%s' "${s//$'\n'/%0A}"; }
esc_prop() { local s; s="$(esc_data "$1")"; s="${s//:/%3A}"; printf '%s' "${s//,/%2C}"; }

[[ -r $manifest ]] || { echo "run-checks: cannot read $manifest" >&2; exit 2; }

titles=(); commands=(); flags=()
n=0
while IFS= read -r line || [[ -n $line ]]; do
  n=$((n + 1))
  [[ -z $line || $line == \#* ]] && continue
  IFS='|' read -r f t c <<<"$line"
  if [[ -z ${t:-} || -z ${c:-} || ( -n $f && $f != slow ) ]]; then
    echo "run-checks: $manifest:$n is not 'flags|title|command' with flags empty or 'slow': $line" >&2
    exit 2
  fi
  flags+=("$f"); titles+=("$t"); commands+=("$c")
done <"$manifest"

if ((list)); then
  for i in "${!titles[@]}"; do printf '%s\t%s\n' "${titles[$i]}" "${commands[$i]}"; done
  exit 0
fi

out="$(mktemp)"
trap 'rm -f "$out"' EXIT
failed=(); skipped=0; ran=0
for i in "${!titles[@]}"; do
  t="${titles[$i]}"
  if ((fast)) && [[ ${flags[$i]} == slow ]]; then
    skipped=$((skipped + 1))
    echo "skipped (--fast): $t"
    continue
  fi
  ran=$((ran + 1))
  started=$SECONDS
  bash -c "${commands[$i]}" >"$out" 2>&1 </dev/null
  rc=$?
  took=$((SECONDS - started))
  if [[ -n $gha ]]; then echo "::group::$t"; else echo "── $t"; fi
  cat "$out"
  if [[ -n $gha ]]; then echo "::endgroup::"; fi
  if ((rc == 0)); then
    echo "ok (${took}s): $t"
    continue
  fi
  failed+=("$t")
  tail_text="$(sed 's/\x1b\[[0-9;]*m//g' "$out" | tail -n 15 | tail -c 1500)"
  [[ -n $tail_text ]] || tail_text="(no output)"
  tail_text="exit $rc: ${commands[$i]}"$'\n'"$tail_text"
  if [[ -n $gha ]]; then
    echo "::error title=$(esc_prop "$t")::$(esc_data "$tail_text")"
  else
    echo "FAILED (${took}s): $t"
  fi
done

echo
if ((${#failed[@]} == 0)); then
  echo "run-checks: all $ran checks passed${skipped:+ ($skipped skipped)}"
  exit 0
fi
echo "run-checks: ${#failed[@]} of $ran checks failed:"
printf '  - %s\n' "${failed[@]}"
exit 1
