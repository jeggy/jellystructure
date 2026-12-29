#!/usr/bin/env bash
# DEB-11600 — scripts/publish-tested-image.sh pushes the archives ci built, asserts the registry holds the image the archive
# carries, and joins both platforms into one manifest list. Run here against a throwaway local registry and two archives of an
# empty image (`FROM scratch`: nothing runs, so the arm64 one builds without QEMU):
#   - the manifest list holds linux/amd64 and linux/arm64, and every tag names the same list digest
#   - the amd64 child's config digest is the one in the archive that was "tested"
#   - a missing arm64 archive stops the script before anything is joined
set -uo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d); name="publish-test-$$"; fail=0
cleanup() { docker rm -f "$name-reg" >/dev/null 2>&1; docker buildx rm "$name-builder" >/dev/null 2>&1; rm -rf "$work"; }
trap cleanup EXIT
check() { if ! eval "$2"; then echo "FAIL: $1"; fail=1; fi; }

docker run -d --name "$name-reg" -p 127.0.0.1::5000 registry:2 >/dev/null || { echo "FAIL: no registry"; exit 1; }
port=$(docker port "$name-reg" 5000/tcp | head -n 1 | sed 's/.*://')
docker buildx create --name "$name-builder" --driver docker-container >/dev/null || { echo "FAIL: no builder"; exit 1; }
printf 'FROM scratch\nARG BUILD_VERSION=dev\nENV V=$BUILD_VERSION\n' > "$work/Dockerfile"
mkdir "$work/src" "$work/archives"
for arch in amd64 arm64; do
  docker buildx build --builder "$name-builder" --provenance=false --platform "linux/$arch" --build-arg BUILD_VERSION=t \
    -t "jellystructure-ci/publish-test:$arch" -o "type=docker,dest=$work/$arch.tar" "$work" >/dev/null 2>&1 || { echo "FAIL: build $arch"; exit 1; }
  scripts/image-archive-config.sh "$work/$arch.tar" > "$work/$arch.config"
  zstd -q "$work/$arch.tar" -o "$work/src/image-publish-test-$arch.tar.zst"
done

image="127.0.0.1:$port/publish-test"; sha=0123456789abcdef
cp "$work"/src/* "$work/archives/"   # the script consumes what it loads
out=$(GITHUB_OUTPUT="$work/out" scripts/publish-tested-image.sh "$image" "$sha" linux/amd64,linux/arm64 "$work/archives" "$image:$sha" "$image:latest" 2>&1); rc=$?
check "a push of both archives succeeds" '[ $rc -eq 0 ] || { echo "$out"; false; }'
digest=$(sed -n 's/^digest=//p' "$work/out")
for tag in "$sha" latest; do
  got="sha256:$(docker buildx imagetools inspect --raw "$image:$tag" | sha256sum | cut -d' ' -f1)"
  check "tag $tag names the manifest list the script reported" '[ "$got" = "$digest" ]'
done
platforms=$(docker buildx imagetools inspect "$image:$sha" | sed -n 's/^ *Platform: *//p' | sort | tr '\n' ' ')
check "the manifest list holds amd64 and arm64 and nothing else" '[ "$platforms" = "linux/amd64 linux/arm64 " ]'
for arch in amd64 arm64; do
  child=$(docker buildx imagetools inspect --raw "$image:$sha" | jq -r --arg a "$arch" '.manifests[] | select(.platform.architecture == $a) | .digest')
  cfg=$(docker buildx imagetools inspect --raw "$image@$child" | jq -r '.config.digest')
  check "the $arch image in the list is the archive's image" '[ "$cfg" = "$(cat "$work/$arch.config")" ]'
done

cp "$work/src/image-publish-test-amd64.tar.zst" "$work/archives/"   # arm64 is not there
out=$(scripts/publish-tested-image.sh "$image" other linux/amd64,linux/arm64 "$work/archives" "$image:other" 2>&1); rc=$?
check "a missing arm64 archive fails" '[ $rc -ne 0 ]'
check "...and joins nothing" '! docker buildx imagetools inspect "$image:other" >/dev/null 2>&1'
exit $fail
