#!/usr/bin/env bash
# DEB-11600 — print the config digest (`sha256:<hex>`) of the one image in a docker archive, read from the archive's own
# manifest.json. That digest is the image's name in the classic and the containerd image store alike (`docker image inspect`'s
# Id is the config digest in one and the manifest digest in the other), and it is what a registry's manifest names as `config`,
# so `publish` can assert that the image it pushed is the image `ci / e2e` loaded from the same archive.
#
#   image-archive-config.sh <archive.tar>
set -euo pipefail
tar_file="${1:?usage: image-archive-config.sh <archive.tar>}"
python3 -I - "$tar_file" <<'PY'
import json, sys, tarfile
with tarfile.open(sys.argv[1]) as t:
    manifest = json.load(t.extractfile("manifest.json"))
if len(manifest) != 1:
    sys.exit(f"image-archive-config: {sys.argv[1]} holds {len(manifest)} images, expected exactly one")
config = manifest[0]["Config"]
name = config.rsplit("/", 1)[-1]
print("sha256:" + (name[:-5] if name.endswith(".json") else name))
PY
