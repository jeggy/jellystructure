#!/usr/bin/env bash
# e2e builds its fixtures inside the tested app image and installs nothing from apt (DEB-11645, FR-1..FR-2). DEB-11604: the job is `e2e-shard`.
set -uo pipefail
cd "$(dirname "$0")/.."

python3 -I - <<'PY'
import re, sys
text = open('.github/workflows/ci.yml').read()
m = re.search(r'^  e2e-shard:\n(.*?)(?=^  [a-z][a-z0-9-]*:\n|\Z)', text, re.S | re.M)
body = m.group(1) if m else ''
# strip comments so a note about the removed install does not trip the check
code = '\n'.join(l for l in body.split('\n') if not l.lstrip().startswith('#'))
step = re.search(r'- name: Build test fixtures\n(.*?)(?=\n      - name:|\Z)', code, re.S)
step = step.group(1) if step else ''
checks = {
    'e2e has no apt-get': 'apt-get' not in code,
    'e2e has no apt-install status': 'apt-install' not in code,
    'fixtures run in $APP_IMAGE': 'docker run' in step and '"$APP_IMAGE"' in step and '/build-fixtures.sh' in step,
    'APP_IMAGE is the loaded app image': 'APP_IMAGE: jellystructure-ci/app:amd64' in step,
}
bad = 0
for k, v in checks.items():
    print(('ok   ' if v else 'FAIL ') + k)
    bad |= not v
sys.exit(1 if bad else 0)
PY
