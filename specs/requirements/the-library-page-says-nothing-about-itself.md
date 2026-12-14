# The Library page says nothing about itself

Task: DEB-8699

> Owner, 2026-12-14 (DEB-8699): *"Everything Jellystructure manages. A red corner means at least one untagged
> track; an orange one means a mixed-language series. Click any title to open its detail page." Lets remove this
> useless text from Jellystructure library page. Do not replace it with anything, we just want to reduce it*

## Scope

Admin frontend only: the page template in `renderLibrary`
(`src/wasmJsMain/kotlin/dev/jellystructure/ui/Library.kt`). No route, no DTO, no schema, no CSS class, no Ravilo
client.

The sentence came in with the design-alignment pass of 2026-06-16 (`796fdc88d`) and no spec ever promised it, so
nothing is amended. It is the same call the owner made for the Music kind's sentence on 2026-12-04
(FR-278-17, DEB-7411): the page is clearer with no explanation than with one.

The design mockup `design/app/library.html` carries an older version of the sentence. A mockup is not what the
admin serves, and this spec does not change it.

## Requirements

### FR-1 — No explanatory sentence under the Library heading

The films, series and music-videos view of `#/library` (every kind except Music and Audiobooks, which draw their
own pages) no longer draws the `page-sub` paragraph *Everything Jellystructure manages. A red corner means … Click
any title to open its detail page.* Nothing replaces it: no other sentence, no tooltip, no help icon. The page bar
(*Library*, *Scan library*, the search box and the kind control) is followed by what followed the sentence before
(the held-back notice, the scan banner, the filter row).

The filter row must not touch the page bar: if the page bar's own margin leaves the two visibly crowded, the gap is
restored with spacing on the existing elements, never with a new class or a placeholder element.

Nothing else changes. The red and orange corners on the cards, their titles, the filters, *Needs attention*, the
grid and what a click opens all stay as they are.
