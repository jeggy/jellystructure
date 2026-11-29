#!/usr/bin/env bash
# DEB-6209 FR-9 and FR-10 — `ci / android-release` takes the Robolectric android-all jars from a set it carries, not from Maven
# Central on a cold Gradle home. The Gradle half (a restored set asks no repository; a bumped version downloads only its jar) is
# measured by the acceptance builds in the spec, and in CI by ROBOLECTRIC_ANDROID_ALL_REQUIRE_SET; this holds what a push can
# break without anyone noticing: the list, the modules that read it, and the cache wiring.
set -uo pipefail
cd "$(dirname "$0")/.."
fail=0
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

list=gradle/robolectric-android-all.txt
entries=$(grep -v '^#' "$list" | grep -c .)
check "the list names at least one jar" "[ $entries -ge 1 ]"
check "every list line is '<version> <64 hex sha256>'" "! grep -v '^#' $list | grep . | grep -qvE '^[0-9][0-9A-Za-z._]*-robolectric-[0-9A-Za-z-]+ [0-9a-f]{64}\$'"
check "no version is listed twice" "[ \$(grep -v '^#' $list | grep . | cut -d' ' -f1 | sort -u | wc -l) -eq $entries ]"

for m in ravilo-ui ravilo-player; do
  f=$m/build.gradle.kts
  check "$m reads the list through the shared script" "grep -q 'apply(from = rootProject.file(\"gradle/robolectric-android-all.gradle.kts\"))' $f"
  check "$m keeps no android-all version of its own" "! grep -q 'android-all-instrumented:' $f"
  apis=$(grep robolectricAndroidAllApis "$f" | sed "s/.*listOf(//; s/).*//" | tr "," "\n" | tr -d "\" ")
  check "$m names at least one API" "[ -n '$apis' ]"
  for api in $apis; do
    check "$m's API $api has exactly one line in the list" "[ \$(grep -v '^#' $list | cut -d' ' -f1 | grep -c \"^$api-\") -eq 1 ]"
  done
done

wf=.github/workflows/ci.yml
check "ci.yml restores the set keyed on the list, falling back by prefix" \
  "grep -q \"key: robolectric-android-all-\\\${{ hashFiles('gradle/robolectric-android-all.txt') }}\" $wf && grep -q 'restore-keys: robolectric-android-all-' $wf"
check "ci.yml saves the set only on main, and only on a key miss" \
  "awk '/actions\\/cache\\/save@v4/{f=1} f&&/path: \\/tmp\\/robolectric-android-all-set/{ok=1} END{exit !ok}' $wf && grep -c \"github.ref == 'refs/heads/main' && steps.robolectric-set.outputs.cache-hit != 'true'\" $wf | grep -qx 2"
check "ci.yml saves from the directory it restores into (the cache version hashes the path)" \
  "[ \$(grep -c 'path: /tmp/robolectric-android-all-set' $wf) -eq 2 ]"
check "ci.yml hands the set to Gradle and turns a download on an exact hit into a failure" \
  "grep -q 'ROBOLECTRIC_ANDROID_ALL_SET: /tmp/robolectric-android-all-set' $wf && grep -q \"ROBOLECTRIC_ANDROID_ALL_REQUIRE_SET: \\\${{ steps.robolectric-set.outputs.cache-hit == 'true' }}\" $wf"
check "android-release's setup-gradle keeps the jars out of its Gradle-home entries (FR-10)" \
  "awk '/^  android-release:/{j=1} j&&/gradle-home-cache-excludes/{f=1} f&&/files-2.1\\/org.robolectric\\/android-all-instrumented/{ok=1} END{exit !ok}' $wf"

check "ci.yml fills a missing set from the mirror before Gradle, and the script checks every jar's SHA-256" \
  "grep -q 'scripts/fetch-robolectric-android-all.sh /tmp/robolectric-android-all-set' $wf && grep -q 'sha256sum' scripts/fetch-robolectric-android-all.sh"

[ $fail -eq 0 ] && echo "ok: the Robolectric android-all set is wired"
exit $fail
