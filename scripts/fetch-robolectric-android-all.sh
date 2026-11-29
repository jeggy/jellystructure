#!/usr/bin/env bash
# DEB-6209 FR-9 — fill the carried set (default /tmp/robolectric-android-all-set) with the jars gradle/robolectric-android-all.txt names
# that it does not already hold, from Google's read-only mirror of Maven Central rather than Central itself: Central answered a cold
# runner 429 for ~419 MB of them (the first `main` run with the carried set, which had nothing to carry yet, hit exactly that).
# A jar is kept only when its SHA-256 is the one the list names, so the mirror is not trusted. A failure here is not fatal: Gradle's
# own download (Central) is still the fallback for a jar this left out.
set -uo pipefail
cd "$(dirname "$0")/.."
dir="${1:-/tmp/robolectric-android-all-set}"
mirror="${ROBOLECTRIC_ANDROID_ALL_MIRROR:-https://maven-central.storage-download.googleapis.com/maven2}"
mkdir -p "$dir"
rc=0
while read -r version sha; do
  jar="android-all-instrumented-$version.jar"
  if [ -f "$dir/$jar" ] && [ "$(sha256sum "$dir/$jar" | cut -d' ' -f1)" = "$sha" ]; then echo "have $jar"; continue; fi
  tmp="$dir/$jar.part"
  if curl -fsSL --retry 5 --retry-delay 5 --retry-all-errors -o "$tmp" "$mirror/org/robolectric/android-all-instrumented/$version/$jar" \
     && [ "$(sha256sum "$tmp" | cut -d' ' -f1)" = "$sha" ]; then
    mv "$tmp" "$dir/$jar"; echo "fetched $jar"
  else
    rm -f "$tmp"; echo "could not fetch $jar from the mirror; Gradle will ask Central for it" >&2; rc=1
  fi
done < <(grep -v '^#' gradle/robolectric-android-all.txt | grep .)
exit $rc
