# A push of `main` runs the fast guards on the pushed commit first

Task: DEB-11603

> Owner's ask on DEB-11559, 2026-12-29 (planned on DEB-11596, step S3): make the path from a push to `main` to prod faster.
> Three of the seven red Publish runs that day were `ci / checks` failures (`70b8e674a`, `cb284919a`, `564eb0df7`). Each held
> the single Publish slot for about 75 min after failing in its first minute, and the same guards take about 9 s locally.

## Scope

Touches `scripts/pre-push-checks.sh`, `scripts/test-pre-push-checks.sh`, `scripts/checks.list` (one line), `CLAUDE.md`'s push
rule, and the shared checkout's `.git/hooks/pre-push`. No product code, no wire, no change to what any guard checks. It sits on
`scripts/run-checks.sh --fast` (DEB-11599, `ci-checks-runs-every-guard-and-reports-every-failure.md`), so the hook and
`ci / checks` cannot disagree about what a guard is. Supersedes nothing: `check-deanonymization.sh` stays a step of the
push recipe in `CLAUDE.md`, because it is the one guard `--fast` skips.

## Requirements

**FR-1 — the pushed commit, not the working tree.** For a push of `refs/heads/main`, the hook exports the commit being pushed
with `git archive` into `/var/tmp/deb11603-prepush-XXXXXX` and runs that copy's `scripts/run-checks.sh --fast` there. The
shared checkout always carries other seats' uncommitted edits, so nothing is ever run against it: an uncommitted edit neither
mends a failing commit nor breaks a passing one. The export is removed whatever the verdict. `design/incoming` is left out of
the export (690 MB that no guard reads).

**FR-2 — the guards see a git directory.** The export gets a git directory of its own that borrows the real object store and
has `HEAD` at the pushed commit, because `check-native-names.sh` lists files with `git ls-files` and
`check-tizen-assets.sh --version-bump` diffs against the base. `BASE_SHA` is the remote sha the push replaces (all zeros: empty).

**FR-3 — a failure refuses the push.** A failing guard prints the run's output, with the list of every failed check at the end
(not only the first), and the push is refused. A planted guard failure is refused in under 15 s and a clean push adds under 15 s.
A push of any ref other than `refs/heads/main`, and a deletion, run nothing.

**FR-4 — Emmy5's refusal stays first.** The DEB-2299 block of the hook (Emmy5 never pushes) is unchanged and runs before
anything here. The hook is not versioned because that block names her agent id; only `scripts/pre-push-checks.sh` is, and
the hook reads it from the pushed commit, so the hook and the script cannot drift. A pushed commit that has no such script (older
than this one) is let through with a note. Install: the hook is the DEB-2299 block followed by a loop over the refs on stdin that
runs `bash <(git show <sha>:scripts/pre-push-checks.sh) <local sha> <remote sha>` and exits 1 on a non-zero status; `CLAUDE.md`'s
push rule says so.

## Test

`scripts/test-pre-push-checks.sh` (a line in `scripts/checks.list`) builds a small repository with a clean and a planted commit
and asserts the clean pass, the planted refusal with the full list, that the slow check is skipped, that a dirty working tree
changes neither verdict, the all-zero base, a sha that is no commit, a commit with no runner, and that no export is left in
`/var/tmp`. The hook itself is not in the repository; its Emmy5 block, its refusal and its pass were exercised by hand on the
task (DEB-11603), and a push with a planted failure and a clean push were timed there.
