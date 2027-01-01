#!/usr/bin/env bash
# ci / e2e runs on four shards, each with its own stack, and one summary job keeps the name (DEB-11604, FR-1..FR-4).
set -uo pipefail
cd "$(dirname "$0")/.."

python3 -I - <<'PY'
import re, sys
text = open('.github/workflows/ci.yml').read()

def job(name):
    m = re.search(r'^  %s:\n(.*?)(?=^  [a-z][a-z0-9-]*:\n|\Z)' % re.escape(name), text, re.S | re.M)
    body = m.group(1) if m else ''
    return '\n'.join(l for l in body.split('\n') if not l.lstrip().startswith('#'))

shard, summary, ff = job('e2e-shard'), job('e2e'), job('fail-fast-e2e')
compose = open('docker-compose.test.yml').read()
checks = {
    'shard job is named e2e (n/N)': "name: e2e (${{ matrix.shard }}/${{ inputs.e2e_shards == '4' && 4 || 1 }})" in shard,
    'shard matrix is 1..4 when e2e_shards is 4, else 1, and does not cancel its siblings': "inputs.e2e_shards == '4' && '[1, 2, 3, 4]' || '[1]'" in shard and 'fail-fast: false' in shard,
    'the dispatch input e2e_shards is 1 or 4 and defaults to 1': re.search(r'e2e_shards:\n(?:        .*\n)*?        default: "1"', text) is not None and 'options: ["1", "4"]' in text,
    'shard waits for the images and builds none': 'needs: image' in shard and 'docker build' not in shard and 'up --no-build' in shard,
    'PW_ARGS carries the shard and the blob reporter': '--shard=${{ matrix.shard }}/${{ inputs.e2e_shards == \'4\' && 4 || 1 }}' in shard and '--reporter=list,blob' in shard,
    'compose passes PW_ARGS to playwright test': 'npx playwright test ${PW_ARGS:-}' in compose,
    'the checks of the images run on shard 1 only': 'if [ "$SHARD" = 1 ]' in shard and 'check-graceful-stop.sh' in shard,
    'every shard uploads its blob': 'name: playwright-blob-${{ matrix.shard }}' in shard,
    'the summary is the job `e2e` and needs the shards': 'needs: e2e-shard' in summary,
    'the summary runs after a failed shard, not after a cancelled run': '!cancelled()' in summary,
    'the summary fails unless every shard succeeded': 'needs.e2e-shard.result' in summary and 'exit 1' in summary,
    'the summary merges with the github reporter': 'merge-reports --reporter=github,html,json' in summary,
    'the cast spec scans the library before it boots the screen': open('tests/e2e/ravilo-screen-cast.spec.ts').read().find('ensureScannedLibrary(request)') != -1 and open('tests/e2e/ravilo-screen-cast.spec.ts').read().find('ensureScannedLibrary(request)') < open('tests/e2e/ravilo-screen-cast.spec.ts').read().find('page.goto(SCREEN_URL'),
    'scan-dialog fails, not skips, when no library card is drawn': 'no library is mapped in this install' not in open('tests/e2e/scan-dialog.spec.ts').read(),
    'the summary names the skipped tests': 'e2e skipped tests' in summary,
    'the summary uploads one playwright-report': 'name: playwright-report' in summary,
    'fail-fast-e2e waits for the summary': '    needs: e2e\n' in ff,
    'title-refresh and title-chips scan for themselves and do not skip': all('ensureScannedLibrary(' in open('tests/e2e/' + f).read() and 'no film in the library yet' not in open('tests/e2e/' + f).read() for f in ('title-refresh.spec.ts', 'title-chips-on-a-phone.spec.ts')),
    'the suite is not forced serial for the shards': 'workers: 1' in open('tests/playwright.config.ts').read(),
}
bad = 0
for k, v in checks.items():
    print(('ok   ' if v else 'FAIL ') + k)
    bad |= not v
sys.exit(1 if bad else 0)
PY
