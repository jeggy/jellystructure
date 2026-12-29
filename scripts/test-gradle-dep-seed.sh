#!/usr/bin/env bash
# DEB-5992 FR-7 and FR-8 — the image build neither fetches test-only configurations nor asks a repository for what a
# carried dependency set already holds. The Gradle half is measured by the acceptance builds in the spec; this holds what
# a push can break without anyone noticing: the seed script's three cases and the wiring that hands the set to every build.
set -uo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
fail=0
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

# --- scripts/seed-gradle-cache.sh --------------------------------------------------------------------------------
mkseed() { mkdir -p "$1/modules-2/files-2.1/g/a/1/h" "$1/modules-2/metadata-2.107"; echo jar >"$1/modules-2/files-2.1/g/a/1/h/a-1.jar"; }

mkseed "$tmp/seed"
out=$(GRADLE_USER_HOME="$tmp/home1" scripts/seed-gradle-cache.sh "$tmp/seed" 2>&1); rc=$?
check "an empty Gradle home is seeded with the carried set" '[ "$rc" -eq 0 ] && [ -f "$tmp/home1/caches/modules-2/files-2.1/g/a/1/h/a-1.jar" ] && [ -d "$tmp/home1/caches/modules-2/metadata-2.107" ]'

mkdir -p "$tmp/home2/caches/modules-2/files-2.1/x/y/2/h"; echo newer >"$tmp/home2/caches/modules-2/files-2.1/x/y/2/h/y-2.jar"
out=$(GRADLE_USER_HOME="$tmp/home2" scripts/seed-gradle-cache.sh "$tmp/seed" 2>&1); rc=$?
check "a cache that already holds artifacts is left alone" '[ "$rc" -eq 0 ] && [ -f "$tmp/home2/caches/modules-2/files-2.1/x/y/2/h/y-2.jar" ] && [ ! -e "$tmp/home2/caches/modules-2/files-2.1/g" ]'

mkdir -p "$tmp/empty"
out=$(GRADLE_USER_HOME="$tmp/home3" scripts/seed-gradle-cache.sh "$tmp/empty" 2>&1); rc=$?
check "an empty seed is not an error and seeds nothing" '[ "$rc" -eq 0 ] && [ ! -e "$tmp/home3/caches" ] && grep -q "everything is downloaded" <<<"$out"'
out=$(GRADLE_USER_HOME="$tmp/home4" scripts/seed-gradle-cache.sh "$tmp/does-not-exist" 2>&1); rc=$?
check "a missing seed is not an error" '[ "$rc" -eq 0 ]'

# --- FR-7: the init script ----------------------------------------------------------------------------------------
check "the fetch step skips the Robolectric android-all configurations" \
  "grep -q \"it.canBeResolved && !it.name.startsWith('robolectricAndroidAll_')\" scripts/fetch-dependencies.init.gradle"

# --- FR-8: every image build is handed the set ---------------------------------------------------------------------
for f in Dockerfile ravilo-web/Dockerfile ravilo-screen/Dockerfile; do
  check "$f has an empty default gradle-dep-seed stage, so a plain docker build still works" "grep -qx 'FROM scratch AS gradle-dep-seed' $f"
  check "$f seeds the Gradle home before its fetch step" \
    "grep -q 'seed-gradle-cache.sh /gradle-dep-seed && ./scripts/fetch-dependencies.sh' $f && grep -q 'type=bind,from=gradle-dep-seed,target=/gradle-dep-seed' $f"
done
check "the app Dockerfile has the export target" "grep -qx 'FROM scratch AS gradle-dep-export' Dockerfile"
for svc in app ravilo-web ravilo-screen; do
  check "docker-compose.test.yml gives $svc the carried set" \
    "awk -v s='  $svc:' '\$0==s{f=1;next} f&&/^  [a-z]/{f=0} f&&/gradle-dep-seed: \\\$\\{GRADLE_DEP_SEED_DIR/{ok=1} END{exit !ok}' docker-compose.test.yml"
done
# DEB-11600 — the images are built by ci.yml's `image` jobs through one composite action, not by compose in e2e or by publish.yml.
A=.github/actions/build-image/action.yml
check "the image build hands the restored set to the build" "grep -q 'gradle-dep-seed=/tmp/gradle-dep-seed' $A && grep -q 'actions/cache/restore@v4' $A"
check "publish.yml builds nothing, so it neither restores nor writes the set" "! grep -q 'gradle-dep-seed\\|actions/cache' .github/workflows/publish.yml"
check "the image build saves the set only on main" "grep -q \"refs/heads/main\" $A && grep -q 'export-gradle-dep-seed.sh' $A"
check "the image build saves the set from the directory it restores it into (the cache version hashes the path)" "awk '/Carry the Gradle dependency set/{f=1} f&&/path:/{print \$2; exit}' $A | grep -qx /tmp/gradle-dep-seed"
check "a pull request restores the set and never writes it" "grep -B3 'export-gradle-dep-seed.sh' $A | grep -q 'refs/heads/main'"

# --- FR-11/FR-12: every runner Gradle job restores the same set, read-only -----------------------------------------
# The key is the one ci / e2e restores, and the path is part of the cache version, so a job that drifts from either
# restores nothing and says nothing. FR-12: GRADLE_RO_DEP_CACHE is what keeps the set out of setup-gradle's own bundle.
want_key="key: gradle-dep-seed-\${{ hashFiles('gradle/libs.versions.toml', 'gradle/wrapper/gradle-wrapper.properties', 'settings.gradle.kts') }}"
e2e_keys=$(cat .github/workflows/ci.yml .github/actions/build-image/action.yml | grep -c -F -- "$want_key")
for f in .github/workflows/ci.yml .github/workflows/deploy-play-store.yml .github/workflows/deploy-tizen-tv.yml; do
  restores=$(grep -c 'name: Restore the carried Gradle dependency set (read-only)' "$f")
  ro=$(grep -c 'GRADLE_RO_DEP_CACHE: /tmp/gradle-dep-seed$' "$f")
  # each restore step: its path is /tmp/gradle-dep-seed, its key is e2e's, its prefix is gradle-dep-seed-
  bad=$(awk '/name: Restore the carried Gradle dependency set \(read-only\)/{f=1;n=0;next} f{n++; if($1=="path:" && $2!="/tmp/gradle-dep-seed")b++; if($1=="restore-keys:" && $2!="gradle-dep-seed-")b++; if(n>6)f=0} END{print b+0}' "$f")
  keys=$(awk '/name: Restore the carried Gradle dependency set \(read-only\)/{f=1;n=0;next} f{n++; if(index($0,k))c++; if(n>6)f=0} END{print c+0}' k="$want_key" "$f")
  check "$f has a read-only restore step" "[ $restores -ge 1 ]"
  check "$f sets GRADLE_RO_DEP_CACHE in every job that restores the set" "[ $ro -eq $restores ]"
  check "$f restores the set under e2e's path and prefix" "[ $bad -eq 0 ]"
  check "$f restores the set under e2e's key" "[ $keys -eq $restores ]"
done
for f in .github/workflows/deploy-play-store.yml .github/workflows/deploy-tizen-tv.yml; do
  check "$f restores the set and never writes it" "! grep -q 'actions/cache/save' $f"
done
check "ci / unit and ci / android-release both read the set" "[ $(grep -c 'GRADLE_RO_DEP_CACHE: /tmp/gradle-dep-seed$' .github/workflows/ci.yml) -eq 2 ]"
check "the image build's restore and save use the key the runner jobs use" "[ $e2e_keys -ge 4 ]"
check "the Flatpak capture keeps its empty home (FR-11 exclusion)" "! grep -q 'gradle-dep-seed\\|GRADLE_RO_DEP_CACHE' .github/workflows/deploy-linux.yml"

exit $fail
