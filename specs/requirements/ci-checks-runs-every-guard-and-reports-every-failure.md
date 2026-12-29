# `ci / checks` runs every guard and reports every failure

Task: DEB-11599

> Owner's ask on DEB-11559, 2026-12-29 (planned on DEB-11596, step S2): make the path from a push to `main` to prod faster.
> `ci / checks` was 36 steps, and a step that fails stops the job. On `cb284919a` `check-native-names` failed and hid
> `check-timeouts.sh`; fixing the first bought another red cycle, about 75–140 min of the single Publish slot.

## Scope

Touches `.github/workflows/ci.yml` (the `checks` job only), `scripts/run-checks.sh`, `scripts/checks.list` and
`scripts/test-run-checks.sh`. No product code, no wire, no change to what any guard checks. The job keeps its name
`ci / checks`, which the deploy kit reads. A later row makes the pre-push hook call the same script.

## Requirements

**FR-1 — one list, one runner.** `scripts/checks.list` holds every guard `ci / checks` runs, one per line as
`flags|title|command`, and `scripts/run-checks.sh` runs every line, including the `--selftest` and
`--version-bump "$BASE_SHA"` variants. `ci.yml`'s `checks` job runs that script and nothing else; a new guard is one line
in the list. The commands in the list are, in order, the commands the 36 steps ran, plus the runner's own selftest.

**FR-2 — every failure, not the first.** A failing check does not stop the run. At the end the script prints the full
list of what failed and exits non-zero; with nothing failed it exits zero.

**FR-3 — a failure is an annotation.** On GitHub Actions each check's output is a `::group::`, and each failure is one
`::error title=<check>::<command and the last lines of its output>` annotation (an annotation is public, the job log is
not: DEB-11114). Property and message text are escaped (`%`, newlines, and `,` `:` in the title). Off GitHub the same
text is plain.

**FR-4 — `--fast` skips only what is flagged `slow`.** `check-deanonymization.sh` is flagged `slow` (95 s of the
104 s the 36 take). `run-checks.sh --fast` skips it and says so; CI never passes `--fast`. Every other check runs in both
modes.

**FR-5 — a broken list is not a pass.** A line that is not `flags|title|command`, or that carries a flag other than `slow`,
is refused with exit 2 before any check runs.

## Test

`scripts/test-run-checks.sh` (a check in the list) plants two failing checks and one that must still run after them and
asserts both annotations, the escaping, the groups, BASE_SHA, `--fast`, `--list` and the refusals, and that the real
list names only scripts that exist, flags only `check-deanonymization.sh` slow, and that `ci.yml`'s `checks` job calls
nothing but the runner.
