`ravilo-tizen-v1.70.wgt` is the public release asset from
https://github.com/jeggy/jellystructure/releases/download/v1.70/ravilo-tizen-1.70.wgt
(downloaded 2026-11-17). SHA-256:
`af83ff90aabca4503691ffa09b5fc31bb7436ddcd7859bdd183b16cbb55b4b0d`.
It contains both DUIDs in the distributor leaf certificate in `signature1.xml`.

`ravilo-tizen-no-version.wgt` (DEB-9214) is that package cut down to its two signature files and its `config.xml`, with the
`<widget>`'s `version` attribute removed: a package whose version cannot be read, which must still decide readiness on device ids.
