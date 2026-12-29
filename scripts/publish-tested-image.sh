#!/usr/bin/env bash
# DEB-11600 — push the images `ci` built and `ci / e2e` ran, and join them into one manifest list. publish.yml used to build the
# backend and ravilo-web again, from scratch, for both platforms (35-52 min); now ci.yml's `image` jobs build each once at t=0, e2e
# runs the amd64 archive, and this pushes exactly those archives after every `ci / *` job is green (FR-231-4: nothing reached a
# registry before).
#
#   publish-tested-image.sh <image ref without tag> <sha> <platforms, comma separated> <archive dir> <tag ref>...
#
# For each platform: loads `<archive dir>/*-<arch>.tar.zst`, pushes it as `<image>:<sha>-<arch>`, and asserts that the manifest the
# registry now holds names the config digest the archive carries (the image that was tested, not a rebuild of it). Then
# `docker buildx imagetools create` joins the per-arch images into every <tag ref> (`:<sha>` for a push to main, `:latest` and
# `:<version>` for a release). Prints the manifest list's digest as `digest=<sha256:…>` (and to $GITHUB_OUTPUT when it is set).
set -euo pipefail
cd "$(dirname "$0")/.."

image="${1:?usage: publish-tested-image.sh <image> <sha> <platforms> <archive dir> <tag ref>...}"
sha="${2:?}"; platforms="${3:?}"; dir="${4:?}"; shift 4
[ "$#" -gt 0 ] || { echo "publish-tested-image: no tag to push" >&2; exit 2; }

sources=()
for platform in ${platforms//,/ }; do
  arch="${platform#linux/}"
  archives=("$dir"/*-"$arch".tar.zst)
  [ "${#archives[@]}" -eq 1 ] && [ -f "${archives[0]}" ] || { echo "::error::expected exactly one $arch archive in $dir, found: ${archives[*]}"; exit 1; }
  tar_file="${archives[0]%.zst}"
  zstd -d --rm -q "${archives[0]}" -o "$tar_file"
  want="$(./scripts/image-archive-config.sh "$tar_file")"
  loaded="$(docker load -i "$tar_file" | sed -n 's/^Loaded image: //p' | head -n 1)"
  rm -f "$tar_file"
  [ -n "$loaded" ] || { echo "::error::docker load printed no image name for the $arch archive"; exit 1; }
  ref="$image:$sha-$arch"
  docker tag "$loaded" "$ref"
  docker push "$ref"
  manifest="$(docker buildx imagetools inspect --raw "$ref")"
  got="$(jq -r '.config.digest // empty' <<<"$manifest")"
  if [ -z "$got" ]; then   # a single-image index: follow its one manifest
    child="$(jq -r '.manifests[0].digest' <<<"$manifest")"
    got="$(docker buildx imagetools inspect --raw "$image@$child" | jq -r '.config.digest // empty')"
  fi
  if [ "$got" != "$want" ]; then
    echo "::error::$ref holds config $got, but the archive ci tested carries $want"; exit 1
  fi
  echo "$arch: pushed $ref, config $got == the tested archive's"
  sources+=("$ref")
done

args=()
for tag in "$@"; do args+=(-t "$tag"); done
docker buildx imagetools create "${args[@]}" "${sources[@]}"

# A manifest's digest is the sha256 of its bytes, so the digest is the same whichever of the tags it is read through.
digest="sha256:$(docker buildx imagetools inspect --raw "$1" | sha256sum | cut -d' ' -f1)"
echo "digest=$digest"
[ -z "${GITHUB_OUTPUT:-}" ] || echo "digest=$digest" >> "$GITHUB_OUTPUT"
