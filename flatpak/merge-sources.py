#!/usr/bin/env python3
# DEB-8278 (FR-2) — merges the per-architecture `flatpak-sources.json` captures into the one list the manifest names, so
# one manifest builds both x86_64 and aarch64. An artefact every list holds is kept once, as it was; an artefact only
# some lists hold gets `only-arches` (flatpak-builder skips it on the others). Two lists that put different bytes at the
# same place fail: that is a capture bug, not something to pick a side on.
#
#   flatpak/merge-sources.py <out.json> <arch>=<flatpak-sources.json> [<arch>=<flatpak-sources.json> …]
#
# Run it with `python3 -I`. With a single list the output is that list unchanged — no `only-arches` on anything.
import json
import sys


def key(e):
    # Where the file lands in the offline repository: what flatpak-builder writes, and what Gradle reads.
    return (e.get("dest"), e.get("dest-filename") or e.get("url", "").rsplit("/", 1)[-1])


def main(argv):
    if len(argv) < 3:
        sys.exit("usage: merge-sources.py <out.json> <arch>=<flatpak-sources.json> …")
    out, specs = argv[1], argv[2:]
    arches, merged, held_by = [], {}, {}
    for spec in specs:
        arch, _, path = spec.partition("=")
        if not arch or not path:
            sys.exit(f"merge-sources.py: '{spec}' is not <arch>=<path>")
        if arch in arches:
            sys.exit(f"merge-sources.py: {arch} given twice")
        arches.append(arch)
        for e in json.load(open(path)):
            k = key(e)
            if k in merged:
                if merged[k].get("sha256") != e.get("sha256"):
                    sys.exit(f"merge-sources.py: {k[0]}/{k[1]} differs between {held_by[k][0]} and {arch} "
                             f"({merged[k].get('sha256')} vs {e.get('sha256')})")
                held_by[k].append(arch)
            else:
                merged[k] = dict(e)
                held_by[k] = [arch]
    only = {a: 0 for a in arches}
    for k, e in merged.items():
        if len(held_by[k]) < len(arches):
            e["only-arches"] = sorted(held_by[k])
            for a in held_by[k]:
                only[a] += 1
    with open(out, "w") as f:
        json.dump(list(merged.values()), f, indent=2)
        f.write("\n")
    detail = ", ".join(f"{only[a]} {a}-only" for a in arches)
    print(f"merge-sources.py: {len(merged)} artefacts from {', '.join(arches)} ({detail})", file=sys.stderr)


if __name__ == "__main__":
    main(sys.argv)
