# The artwork studio, on phone and desktop — report

Round `2026-12-26-artwork-studio`. **Product design** (every instance ships it). Surfaces: the admin only,
at 1440 px with a mouse and 412 px with touch, dark and light. No Ravilo client is drawn except the small
slots inside the preview.

## Files

- `frames.html` builds every frame from `data.js` (`?w=desktop` / `?w=phone`, `&theme=light`).
- `studio.css` holds the round's **new classes**: `.as-*` for the studio, `.art-*` for the Artwork tab,
  `.atm-*` for *Artwork to make* and `.fb-*` for the fill builder. These promote by hand into `app.css`
  (FR-6.4), with one `@media (pointer: coarse)` block, `html`-led like the shipped one.
- `shipped-art.css` is a verbatim copy of the rail rules that `MediaDetail.kt`'s `injectArtworkStyles()`
  puts in at run time. They are in no stylesheet, so the rig carries them. It promotes nothing.
- `canvas.css` is `rnd-*` furniture only.
- `fonts/` holds the poster-text faces (Latin-1 woff2, with their OFL licences).
- `assets/` holds three pictures derived from the stand-in PNGs:
  - the *Fit* blur;
  - the opening frame at 1280 px;
  - the same frame with its baked-in title erased by a real harmonic fill, solved coarse-to-fine at a
    quarter size, as FR-13.3 says.
- `contrast.py` measures the "Hard to read here" ratio on the stand-in pixels.
- `render.mjs` is the coarse-pointer renderer, copied from the 12-13 promotion rig. It adds a DOM sizes
  pass, written to `png/sizes-*.json`.
- PNGs are in `png/`, named `as-<direction>-<d|p>-<state>[-light].png`.
- Rendering: desktop uses `scripts/render-design.mjs` through the same Docker image as
  `render-design.sh`, but with `--memory 4g`. The shared script starts its container with no memory
  cap, and this host is prod (CLAUDE.md, DEB-10157). Phone uses `render.mjs` with `hasTouch` +
  `isMobile`, and asserts `(pointer: coarse)` before and after every capture.

## What is fixed in every direction

- **Steps:** Pick a picture → Crop and fix → Text → Save, as a row on desktop and a three-segment bar on
  the phone. *Logo* and *Collection logo* open on Text. Their first two steps are shown disabled, with
  the reason as `title=`.
- **The stage is dark in both themes.** A picture is judged on neutral dark. Everything around the stage
  follows the admin theme.
- **Nothing is drawn as saved before the answer.** *Saving poster…* is disabled and busy. The tab,
  the tick on the rail and the toast appear only in the after-answer frame.
- **Desktop navigation:** *Back* sits in the head beside ✕, and the panel foot holds one row: the logo
  tick and the one primary action. This came out of the PNG pass. With Back in the foot, the Text panel
  could not show Edge, so the brief's "edge as a shadow" was invisible.
- **The pick grid puts the sources first** (current poster, current backdrop, Upload), then the
  snapshots. *More snapshots* then only ever adds to the end, and "the earlier ones stay above" is
  literally true. With the sources at the end, they sat between the first six and the new six.
- **Poster guides are the tile's corners, not a band:**
  - the top-left badge row (`Tile.kt` TopStart);
  - the top-right mark (TopEnd `RadioMarkPlate`);
  - the bottom-left progress and downloaded corner;
  - the 12 dp rounded corner.

  Drawn as a full-width band, they put the brief's top-placed title "under a badge". Only the guides-on
  frame showed that.
- **The font set** (FR-4.2, the round's pick), all SIL OFL 1.1:
  - **Space Grotesk**, the admin's own face, already served;
  - **Bebas Neue**, condensed capitals;
  - **Archivo Black**, a heavy grotesque;
  - **Playfair Display**, a high-contrast serif;
  - **Caveat**, handwritten, meant for home videos.

  The four new faces are Latin-1 subsets of 13 to 75 KB. At promotion they move to `design/app/fonts/`,
  which `syncDesignAssets` already copies (`fonts/**`), so no Gradle edit is needed. They are used for
  the draft only and never in the admin's own interface.

## The open decisions

| Decision | Recommended (drawn in full) | Alternative | What it gives / what it costs |
|---|---|---|---|
| 1 · desktop controls | **Right-hand panel** (`as-lean-d-*`) | Strip under the picture (`as-strip-d-text`) | The panel holds every Text control, with the preview strip under a 347 × 520 poster. The strip gives a bigger poster (390 × 585), but then the preview has no room, the font list drops to four, *Size and spacing* drops out, and the logo tick crowds the head. |
| 2 · phone Text step | **Bottom sheet**, with the picture fitted *above* the sheet's resting height (`as-lean-p-text`, `-text-up`) | Controls below the picture, page scrolls (`as-scroll-p-text`) | The sheet keeps the picture in view while a colour is picked. Dragged up, the picture becomes a strip that is still visible. Scrolling puts the picture off the top exactly while the fill is being chosen. |
| 2 · (the lean taken literally) | — | Sheet *over* the picture (`as-overlay-p-text`) | **Fails.** It covers the bottom-centre layer, which is where the house style puts a title. I drew it so the reason is visible. My recommended sheet is the lean with one change: it is over the stage, not over the picture. |
| 3 · preview | **A strip under the picture on desktop; a *Preview* button in the phone's top bar that opens a sheet** | — | As briefed. The strip follows every frame of the Crop and Text steps. |
| 4 · Artwork to make | **Rows** | — | As briefed. |

## States drawn (recommended direction)

| Brief state | Desktop | Phone |
|---|---|---|
| 1 · Artwork tab, unmatched series, *Make artwork* first, *Edit*, *Previous (2)* | `d-tab` | `p-tab` |
| 2 · Pick a picture, and six more cutting | `d-pick`, `d-pick-more` | `p-pick`, `p-pick-more` |
| 3 · Crop 16:9 → 2:3 with guides, size line and note; *Fit* with blur | `d-crop`, `d-fit` | `p-crop`, `p-fit` |
| 4 · Erase with *Hold to compare*; *Enlarge ×2* labelled | `d-erase`, `d-erase-compare`, `d-enlarge` | `p-erase`, `p-enlarge` |
| 5 · Text: two layers, gradient fill + shadow, swatches, snap guide | `d-text` | `p-text`, `p-text-up` |
| 6 · *Hard to read here* + *Add shadow*; *Hidden on the TV* | `d-warn`, `d-hidden` | `p-warn`, `p-hidden` |
| 7 · Preview: poster tile; backdrop as TV hero and phone hero | the strip in `d-crop`…`d-text` (poster) and `d-erase`/`d-hidden` (backdrop) | `p-preview-poster`, `p-preview-backdrop` |
| 8 · Save with the logo ticked, then after the answer | `d-save`, `d-saved` | `p-save`, `p-saved` |
| 9 · *Apply style*; *Save style*; season 1 of 2 with *Skip* | `d-style-apply`, `d-style-save`, `d-season` | `p-style-apply`, `p-season` |
| 10 · *Artwork to make*, default and *Home videos* | `d-missing`, `d-missing-home` | `p-missing`, `p-missing-home` |
| 11 · Collection editor, *Make logo*, fill builder open | `d-coll-editor`, `d-coll-logo` | `p-coll` |
| 12 · A `502` in the grid; a failed save | `d-err-cut`, `d-err-save` | `p-err-cut`, `p-err-save` |

Every frame is also rendered `-light`. That makes 47 frames, and 94 PNGs.

**Not drawn**, and why:

- the ask-first dialog when the studio closes with changes (FR-1), which is not in the brief's list;
- the picture saving while the logo fails (FR-8.5);
- the note naming a missing template token (FR-11.2). The brief's only style uses `{title}`, which is
  always stored. The *Save style* dialog says which tokens exist;
- the *Logo* target on its own. *Make logo* on Classics shows the same Text-only studio, over the brand
  fill instead of a checkerboard;
- the *Edge colours* and *Colour* fills, which are named in the Fit segment but not drawn as pictures;
- loading slower than "cutting…";
- a lost socket;
- Danish and Faroese in the pictures. They are drafts below, not drawn.

## What only the PNGs showed

1. **The house style does not fit a poster.** *Evening title* sets Space Grotesk at 9 % of the
   height. "The Evening Hour" then needs about 0.86 of the height in width, but a 2:3 poster is 0.67
   wide, so on one line it runs off both edges. I drew it wrapping at the 5 % safe margin
   (`d-style-save`, `d-season`). **The spec says nothing about a layer wider than the picture.** That is
   open question 1.
2. **The guides moved the title.** With guides off, the top title looked fine. With them on, it sat in
   the badge row, so the title moved down to 15.5 %. That is what the guides are for. The full-width
   band was also wrong about the tile, which is why the guides are now corners.
3. **The harmonic fill on a big box over foliage reads as a smudge** (`d-erase`). This is honest
   output of the method at quarter size, not a drawing choice. *Hold to compare* is there for exactly
   this. Small boxes over flat areas, such as sky or a gradient band, fill invisibly.
4. **A `.box` class collides with wf.css's card** (`.box, .card`). The logo checkbox drew as a glass
   card. It was renamed `.as-tick`. Linking production CSS caught it, as it is meant to.
5. **The rail rules live only in Kotlin** (`injectArtworkStyles()`), so a rig that links only the CSS
   draws the rail unstyled. The rig now carries a copy (`shipped-art.css`).
6. **The light theme needed its own inks.** These are fixed in `studio.css`:
   - the done-step tick, which used `--ok`, at 1.8 : 1;
   - the info note's title, which picked up the warning ink;
   - *Enlarged ×2*, at 4.4 : 1;
   - the warning ink in the layer list;
   - *Delete layer*;
   - the replace hint.
7. On the phone, the crop box's dimming spilled over the controls below it, because the stage didn't
   clip. The stage tokens were also declared only on the desktop root, so the phone stage went light in
   the light theme.
8. The phone error tile clipped its own *Try again*. It now grows.

## Open questions for Bárður

1. **A layer wider than the picture:** wrap it at the safe margin (as drawn), shrink it to fit, or
   leave it and warn? The house style hits this on every poster with a title of about 12 characters or
   more.
2. **Decision 2's lean:** is "the sheet over the stage, with the picture fitted above it" an acceptable
   reading of "over the lower part of the picture"? Taken literally, the lean hides the title
   (`as-overlay-p-text`).
3. **The poster's top-right mark** is `RadioMarkPlate`, which a tile draws only for radio. Should the
   poster guides include it for a film or series? I drew it.
4. **Geometry I could not read.** The TV logo box (`FocusDetailScrims.kt`) and the phone hero's crop
   are drawn at plausible values, and the round's guide table says so line by line in `data.js`. The
   build reads the real constants (FR-9.2).
5. **The phone Artwork tab:** I drew the asset rail as a *Asset* select, so the poster is on the first
   screen. The shipped phone layout stacks the whole rail first. That is a change to a shipped layout:
   adopt it, or keep the stack?
6. **Stand-in gaps, filled and named:**
   - The brief names four snapshot frames and moments for a six-tile grid. Tiles 5 and 6 reuse two
     frames at another crop, at 09:31 and 11:04.
   - The four PNGs are 1920 × 1000 on disk and are labelled 1920 × 1080, as the brief says.
   - The second layer, "Every Sunday", is text the admin typed. The studio never invents text.
   - The three collection-row neighbours (*Film F1*, *Series S1*, *Collection C2*) are fallback tiles
     with no picture.
7. **State 1 and state 10 are at different times.** The tab in state 1 shows the poster *after* this
   session's save, because *Edit* needs a recipe. The *Artwork to make* row in state 10 shows The
   Evening Hour *before* it, still *Not poster-shaped*.

## Contrast (measured, WCAG)

| Theme | Pair | Ratio |
|---|---|---|
| dark | `--ink-soft` on the panel `--bg-2` | 6.5 : 1 |
| light | `--ink-soft` on the panel `--bg-2` | 5.0 : 1 |
| both | stage secondary ink on the stage | 8.6 : 1 |
| both | guide label on its plate | 12.3 : 1 |
| both | layer warning tag on its plate | 11.3 : 1 |
| dark / light | *Enlarged ×2* on its tint | 5.6 / 5.3 : 1 |
| dark / light | warning title on its tint | 6.8 / 4.6 : 1 |
| dark / light | refusal title on its tint | 5.9 / 4.6 : 1 |
| dark / light | current step ink on its tint | 7.9 / 4.7 : 1 |
| light | done-step tick (icon) | 4.2 : 1 |
| both | crop outline on the dimmed frame | 9.5 : 1 |
| both | snap line, selection outline and warning outline on a bright sky | 1.2 to 2.4 : 1 |

The on-picture lines in the last row each carry a dark companion: the snap line has a 1 px edge at 60 %,
and a selected layer has a black outer ring. The warning always carries words on a dark plate as well,
so state is never shown by colour alone. The draft's own text is the admin's content, and the studio
measures it itself (FR-10).

Measured on the stand-in pixels with `contrast.py`: the title box averages `#deeef0` (sky). A white fill
is **1.2 : 1**, the number the warning prints. The gradient's worse stop is 1.2 : 1 too, but that layer
has a shadow, so FR-10.2 shows no warning on it.

## Sizes (from the DOM, `png/sizes-w=phone.json`)

- **Smallest text on the phone:** 11.5 px, the shipped `.badge` (*No TMDB match*). Fields are 16 px.
- **Smallest drawn targets:**
  - `.toggle` at 44 × 25. Its label row now has a 44 px minimum height (`.atm-sw`).
  - The `2 seasons` fact chip at 28 px. This is shipped and exempt as a fact, not a control (app.css).
  - Chips at 36, which get the shipped 44 px hit area.
  - Swatches at 36, with a 4 px `::after` to 44.
- **Crop handles** are drawn at 22 px with a 44 × 44 `::after`. Layer handles are 18 px with 44 × 44.
  Sheet section tabs are 44 tall.
- A hit area drawn with `::after` is not in `getBoundingClientRect`. These are listed from the rules in
  `studio.css`'s coarse block.

## Reduced motion

| Motion | Reduced |
|---|---|
| The phone sheet opening and being dragged | becomes a cut between resting heights |
| Cutting tiles | the skeleton shows and does not sweep (that is what is drawn) |
| The snap guide | appears without a fade |
| *Hold to compare* | becomes a cut |
| The toast | appears as a cut |
| The preview following the draft | jumps to its end value |

## Names and reading order

Icon-only controls:

| Control | Key | en | da | fo |
|---|---|---|---|---|
| ✕ | `studio.close` | Close the studio | Luk studiet | Lat studioið aftur |
| ↶ | `studio.undo` | Undo | Fortryd | Angra |
| ↷ | `studio.redo` | Redo | Gentag | Ger umaftur |
| sheet handle | `studio.sheet_grab` | Drag up for more controls | Træk op for flere indstillinger | Drag upp fyri fleiri stillingar |
| swatch | `studio.swatch` | Colour {hex} | Farve {hex} | Litur {hex} |
| ✕ on the preview | `studio.preview_close` | Close the preview | Luk forhåndsvisningen | Lat undanvísingina aftur |

Reading order:

- **Desktop studio:** head (title, steps, Back, Close) → tools → picture → preview → panel, top to
  bottom → foot (logo tick, primary).
- **Phone studio:** top bar → step bar → picture → tools or sheet → bottom bar.
- **Artwork to make:** filters → count → rows. Each row reads title, kind, badges, then *Make artwork*,
  and its badges read as one sentence ("Problems: No poster, No backdrop, No logo").

## Words (English; Danish and Faroese drafts)

The shipped `i18n` forms are reused for *Back* (Tilbage / Aftur), *Save* (Gem / Goym), *Try again*
(Prøv igen / Royn aftur), *Skip* (Spring over / Leyp um), *Edit* (Rediger / Broyt), *Clear*
(Ryd / Reinsa) and *Close* (Luk / Lat aftur).

| en | da | fo |
|---|---|---|
| Make artwork | Lav billeder | Ger myndir |
| Pick a picture · Crop and fix · Text | Vælg et billede · Beskær og ret · Tekst | Vel eina mynd · Sker til og rætta · Tekstur |
| Six snapshots from the middle 80 % of each episode, never a black frame | Seks stillbilleder fra de midterste 80 % af hvert afsnit, aldrig et sort billede | Seks stillmyndir úr miðjuni 80 % av hvørjum parti, ongantíð ein svørt mynd |
| More snapshots · Cutting… | Flere stillbilleder · Klipper… | Fleiri stillmyndir · Sker… |
| Pick a moment · Cut | Vælg et tidspunkt · Klip | Vel eina løtu · Sker |
| Upload a picture · Current poster | Upload et billede · Nuværende plakat | Legg eina mynd upp · Núverandi plakat |
| Could not cut {ep} at {time}: the file could not be read. | Kunne ikke klippe {ep} ved {time}: filen kunne ikke læses. | Kundi ikki skera {ep} við {time}: fílan kundi ikki lesast. |
| Crop · Fit · Fill the bands: Blur · Colour · Edge colours | Beskær · Tilpas · Fyld kanterne: Slør · Farve · Kantfarver | Sker til · Pass inn · Fyll kantarnar: Kámað · Litur · Kantlitir |
| {w} × {h} from a 1080p frame | {w} × {h} fra et 1080p-billede | {w} × {h} úr eini 1080p-mynd |
| Smaller than a TMDB poster; fine for Ravilo | Mindre end en TMDB-plakat; fint til Ravilo | Minni enn ein TMDB-plakatur; hóskandi til Ravilo |
| Enlarge · Enlarged ×2 from {size} · Undo enlarge | Forstør · Forstørret ×2 fra {size} · Fortryd forstørrelse | Stórgera · Stórgjørd ×2 úr {size} · Angra stórgering |
| Erase · + Box · Hold to compare · Filled from its edges. | Slet · + Felt · Hold for at sammenligne · Udfyldt fra kanterne. | Strika · + Kassi · Halt fyri at samanbera · Fylt úr kantunum. |
| Guides · Snapping to the centre | Hjælpelinjer · Fastgør til midten | Leiðarlinjur · Festir til miðjuna |
| + Add text · Apply style · Save style · Replace style | + Tilføj tekst · Brug stil · Gem stil · Erstat stil | + Legg tekst afturat · Nýt stíl · Goym stíl · Skift stíl út |
| A style called {name} exists. Saving replaces it. | Der findes en stil med navnet {name}. Gem erstatter den. | Ein stílur við navninum {name} er til. Goym skiftir hann út. |
| Font · Size and spacing · Fill · Edge | Skrift · Størrelse og afstand · Fyld · Kant | Stavsnið · Stødd og millumrúm · Fylling · Kantur |
| Solid · Gradient · Angle | Ensfarvet · Forløb · Vinkel | Einlittur · Litgongd · Vinkul |
| None · Shadow · Outline · Glow | Ingen · Skygge · Kontur · Glød | Eingin · Skuggi · Umriss · Ljómi |
| From the picture under the crop, then white and black | Fra billedet under beskæringen, så hvid og sort | Úr myndini undir tilskeringini, so hvítt og svart |
| Hard to read here · Add shadow | Svær at læse her · Tilføj skygge | Ringt at lesa her · Legg skugga afturat |
| Hidden on the TV · Cut off on a phone · Under a badge | Skjult på tv'et · Skåret af på en telefon · Under et mærke | Fjalt á sjónvarpinum · Skorið av á telefon · Undir einum merki |
| The TV draws the logo over the backdrop. Text here may show twice. | Tv'et tegner logoet oven på baggrunden. Tekst her kan blive vist to gange. | Sjónvarpið teknar logoið omanyvir bakgrundina. Tekstur her kann vísast tvær ferðir. |
| Also save the text as the logo · This title has no logo yet. | Gem også teksten som logo · Titlen har endnu intet logo. | Goym eisini tekstin sum logo · Heitið hevur einki logo enn. |
| Save poster · Saving poster… · Save backdrop · Save logo | Gem plakat · Gemmer plakat… · Gem baggrund · Gem logo | Goym plakat · Goymir plakat… · Goym bakgrund · Goym logo |
| Poster saved. The text was saved as the logo. | Plakaten er gemt. Teksten er gemt som logo. | Plakaturin er goymdur. Teksturin er goymdur sum logo. |
| The poster did not save. The server answered {code}. Your draft is kept. | Plakaten blev ikke gemt. Serveren svarede {code}. Din kladde er bevaret. | Plakaturin varð ikki goymdur. Ambætarin svaraði {code}. Uppkastið er varðveitt. |
| Previous ({n}) · Restore · Fetched · Made here | Tidligere ({n}) · Gendan · Hentet · Lavet her | Fyrr ({n}) · Endurstovna · Heintað · Gjørt her |
| Make every season poster · Season {n} of {m} · Skip season · Stop · Save, then season {n} | Lav alle sæsonplakater · Sæson {n} af {m} · Spring sæson over · Stop · Gem, så sæson {n} | Ger allar røðplakatir · Røð {n} av {m} · Leyp um røðina · Steðga · Goym, so røð {n} |
| Artwork to make ({n}) | Billeder der mangler ({n}) | Myndir at gera ({n}) |
| No poster · Not poster-shaped · No backdrop · No logo · {n} seasons without a poster | Ingen plakat · Ikke plakatformet · Ingen baggrund · Intet logo · {n} sæsoner uden plakat | Eingin plakatur · Ikki plakatskapaður · Eingin bakgrund · Einki logo · {n} røðir uttan plakat |
| No TMDB match or home video · Home videos | Intet TMDB-match eller hjemmevideo · Hjemmevideoer | Einki TMDB-samsvar ella heimavideo · Heimavideoir |
| Make logo · Fill builder · + Third stop · From the logo's colours | Lav logo · Forløbsbygger · + Tredje punkt · Fra logoets farver | Ger logo · Litgongdarbyggjari · + Triðja punkt · Úr litunum í logoinum |

## Kept out

Nothing in this round's inputs was a `STATUS.md`, a `specs/` file, a `scripts/` file or a `CLAUDE.md`.
No task id or phase number appears in any drawing. Every picture is stand-in data: the four Big Buck
Bunny frames and its poster and logo (CC-BY, already in `design/ravilo/assets/`), plus the brief's
invented names.
