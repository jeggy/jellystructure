# Own people and the People filter on the Timeline page · REPORT

> **Adopted 2026-12-27 and pruned to this file.** The owner picked **A** on the phone (decision `7c8d8462`): a People
> chip after Order and Group that opens a sheet. TV and admin had no alternative and go as drawn. Promoted by hand,
> additions only:
> - `design/ravilo/ravilo.css`: `.tl-face`, `.tl-chip .tl-faces`, `.tl-chip.picked`, `.tl-clear`, `.tl-nomatch`,
>   `.tl-pick*`, `.tl-band-h .tl-face`.
> - `design/ravilo/mobile/ravilo-phone.css`: `.tlp-face`, `.tlp-chip .tlp-faces`, `.tlp-chip.picked`, `.tlp-clear`,
>   `.tlp-nomatch`, `.tlp-sheet`, `.tlp-prow`, `.tlp-bh .tlp-face`.
> - `design/app/wf.css`, after the cast and crew block: the round's `op-*` rules under the name `ownp-*`
>   (`.ownp-face`, `.ownp-sec`, `.ownp-res`, `.ownp-pn`, `.ownp-plus`, `.ownp-new`, `.ownp-opt`, `.ownp-crop`,
>   `.ownp-src`, `.ownp-prev`, `.ownp-prev-c`, `.ownp-list`, `.ownp-row`, `.ownp-col`, `.ownp-name`). The canvas-only
>   hover state became `.ownp-res:hover, .ownp-res.active`. The crop now wraps and its source keeps 5 : 3 at
>   `max-width: 100%`, so it fits a phone-width admin.
>
> **Not promoted:** B (the face strip, `.tlp-strip` / `.tlp-sf`) and the canvas. The sources and 31 PNGs are read
> from `90872942f`.
>
> **Copy fix (Bárður's review, FR-11):** the New person line reads *A name and, if you like, a photo. They stay on
> this server and never go to TMDB.* The drawn line, *Only you and this server ever see them*, was wrong: every
> viewer who can see one of the person's videos sees them (FR-12).
>
> **For the builder of piece 2b:**
> - **Nothing inside `.tl-band-h` may be a `span`.** Its count's rule would give it a margin and the count's font.
> - **Add these lines to `scripts/check-mobile-css.sh`** for the hand-authored `wf.css` rules:
>   ```
>   check "$WF" "Own people: a person's round face (.ownp-face)" ".ownp-face {"
>   check "$WF" "Own people: Add person's section label (.ownp-sec)" ".ownp-sec {"
>   check "$WF" "Own people: Add person's result row (.ownp-res)" ".ownp-res {"
>   check "$WF" "Own people: the New person row's plus (.ownp-plus)" ".ownp-plus {"
>   check "$WF" "Own people: the optional word beside a label (.ownp-opt)" ".ownp-opt {"
>   check "$WF" "Own people: the square crop wrapper (.ownp-crop)" ".ownp-crop {"
>   check "$WF" "Own people: the crop source (.ownp-src)" ".ownp-src {"
>   check "$WF" "Own people: the round crop preview (.ownp-prev-c)" ".ownp-prev-c {"
>   check "$WF" "Own people: Metadata > People rows (.ownp-row)" ".ownp-row {"
>   ```
> - The answers to the round's eight questions are in the spec (FR-11, FR-12, FR-14). One example: with nothing typed,
>   Add person lists every own person, and the two-letter minimum applies to TMDB only.

A product-design round: every jellystructure instance ships this. It draws FR-11, FR-12, FR-14 and FR-15 of
`specs/ravilo/requirements/a-collection-can-use-the-timeline-layout.md` on TV, phone and admin, on top of the
Timeline round the owner picked from: two chips (Order, Group), a heading per band on TV, and no phone scrubber.

It uses the brief's stand-in data only:
- the `Home movies` collection and its 17 invented videos from the Timeline round;
- "today" is still 27 December 2026;
- four own people: Anna (photo, 9 videos), Ben (photo, 6), Clara (initials only, 3) and Grandpa Joe (photo, 2).

The photos are flat colour with a drawn head-and-shoulders silhouette. None of them is a photograph.

**Files.** `Own People - Directions.html` is the page to read. Every frame is built from one data file, `op-data.js`,
forked from the Timeline round's `tl-data.js`. It holds the credits, the every-picked-person filter, the recomputed
bands and On this day, FR-15's People bands and the strings. The builders are:
- `tv.html` + `op-tv.js` + `op-tv.css`;
- `phone.html` + `op-phone.js` + `op-phone.css`;
- `admin.html` + `op-admin.js` + `op-admin.css`.

`png/` holds the 31 pictures. When it loads, `op-data.js` checks the brief's numbers: Anna and Ben together on
exactly `Beach day`, `Lake swim`, `Christmas morning` and `Snowball fight`, and the counts 9 / 6 / 3 / 2. Both match.
A mismatch would paint a red bar on every frame.

**What is linked rather than copied:**
- **TV:** `design/ravilo/ravilo.css`. This time it is linked, as the brief asks, because the Timeline round's rules
  are now promoted there. The frames use these rules as they ship:
  - `.tl-hdr`, `.tl-chip`, `.tl-band-h`, `.tl-cap`;
  - the title page's `.dtabs`, `.dtab`, `.dgrid`, `.dgi.dgc`;
  - the person page's `.browsehead.pphead`, `.bhphoto`.

  Everything new is prefixed `tl-` or `op-`, so it does not collide with the older mockup `.tile` and `.chip`.
- **Phone:** `design/ravilo/mobile/ravilo-phone.css`, with its skins, chrome, bottom sheet, `.pphead` and the promoted
  `.tlp-*`. **The brief's path `design/ravilo/ravilo-mobile.css` does not exist**, as in the last brief. The phone's
  tokens live in `ravilo-phone.css`, which `PROCESS.md` names.
- **Admin:** `design/app/wf.css` and `app.css`. The markup is the shipped admin's own:
  - `.tabs2`;
  - `.cast-grid` / `.person` from `renderPersonCardHtml`;
  - the `.diff-modal` that Add person opens today;
  - `.menu-item` rows;
  - the Metadata page's pagebar and its Tags tab's hint-and-header shape;
  - the artwork studio's `.as-crop` / `.as-hdl` / `.third` for the square crop.

**Nothing in the round's inputs needed dropping:** no `STATUS.md`, `CLAUDE.md`, `specs/` or `scripts/`.

## The decisions, each with what the pictures showed

1. **Header: A, a People control (recommended), or B, a face strip (phone only).**
   - **A** (`tv-A-01` to `tv-A-04`, `phone-A-01` to `phone-A-03`) is a third chip, drawn the same way as Order and
     Group.
     - Once people are picked, the chip shows their faces, overlapping by a quarter, with the first person on top,
       then up to two names and then `+n`. **Clear** is the next chip to the right.
     - The Faroese header (`tv-08`) is the longest. It ends 236 px inside the right edge.
     - On the phone the chips wrap to two lines from the start (`phone-A-01`), because three chips do not fit in
       372 dp. Picking people does not add a third line.
   - **B** (`phone-B-04`) puts 56 dp faces in a strip under the chips. A tap toggles a person, and a ✕ *Clear* slot
     ends the strip.
     - It is the quickest to use, one tap per person.
     - It adds a second row above Continue watching for every viewer on every visit.
     - At 72 dp a slot, *Grandpa Joe* is already cut to *Grandpa …*, and a fifth person would make the strip scroll.
   - My lean stays **A**.
2. **Admin: the own-people page is a People tab on the Metadata page, after Tags.** I drew the lean (`admin-04`).
   - Each person is a row: face, name, *Photo* / *No photo*, then the home-video count as the same `badge info` link
     the Tags tab uses for its counts.
   - The actions are shown, not hidden on hover: *Rename*, *Change photo* and *Remove photo* (or *Add photo*), then
     *Delete*.
   - *Delete* opens the confirm in `admin-05`: *Remove Clara from 3 videos?* It names the three videos and says that
     the videos stay.

## Drawn beyond the brief's frame list

- **Group by People (FR-15)**, which the spec's scope puts in this round:
  - the Group list with *People* between Decade and None, whose example line is the first band's name, `Anna`
    (`tv-07`);
  - a band per person on TV, with the face in the heading (`tv-07b`);
  - the phone with Ben's heading stuck at the top while his band scrolls (`phone-06`).
- **A face sheet (`tv-05b`)** showing all four people in every place a face appears, at rest and in focus. This is
  because of question 1 below.
- **`tv-A-03b`**: the filtered page further down, so the recounted bands are visible. In `tv-A-03` the focus is on
  Clear, so only the first band shows.
- **States beyond the frame list:** no match on the phone, Faroese on TV and phone, noir on the TV picker, and
  daylight on the phone sheet.

## Found only in the pictures (and fixed before this report)

- **The first face in the People chip was hidden.** The second face, drawn on top, covered almost all of Anna. Now
  the first person is on top and the overlap is 10 px rather than 14 px.
- **A person's band heading started 10 px right of the gutter.** ravilo.css's `.tl-band-h span` (the count's rule)
  also matched the face's `<span>`. The face is now an `<i>`.
  - **Note for whoever promotes this:** any element put inside `.tl-band-h` must not be a `span`.
- **On the phone, the photo colours inside the People chip were replaced by the grey initials tint.** The tint rule
  was more specific than `.ph-*`. It now applies to initials only.
- **The person page's posters were empty on TV.** `.pic` was positioned only inside a Timeline tile. On the phone, a
  long title (*Christmas morning*) widened its grid column, so the third column's posters were taller. The columns
  are now `minmax(0, 1fr)`.
- **The New person crop.** Its preview showed the wrong part of the picture, and in the light theme the preview hung
  outside the modal. The source is now 360 × 216 and the preview is the same picture scaled by 96 / 150.
- **The initial in the picker and in small headings read as a lowercase *c*** at 24 px in a 64 px circle. Initials
  are now about 45 % of the circle.
- **The phone sheet's tick was white on aurora's accent**, at 3.94 : 1. It now uses the house `--accent-ink`, which is
  dark on aurora and white in daylight.

## For Bárður: questions the round could not settle

1. **No video can credit three or four own people under the brief's own facts.** The facts are:
   - Anna and Ben together on exactly four videos;
   - Clara on her three;
   - Grandpa Joe on his two.

   Clara's videos and Grandpa Joe's are separate, so at most two own people share a video. That makes two frames
   impossible as written: TV 5 (*four own people, two with photos, two with initials*) and admin 1 (*three own
   people*). There is also only one person with initials.
   - I drew both on `Bike lesson`, which credits Ben (photo) and Clara (initials), so both kinds of face show.
   - I added the face sheet (`tv-05b`), which shows all four.
   - If you want a fuller cast, say which fact to bend. It is one line in `op-data.js`'s `S.CREDITS`.
2. **New person needs a name, and the brief gives none.** I typed `Dora` into `admin-03` and invented nothing else.
   The Add person frame's TMDB results are invented too: `Ana Moreno`, `Annika Holm`, `Dan Ellery`.
3. **The picker's counts are the person's videos in the whole collection** (9, 6, 3, 2). They do not narrow as people
   are picked. Narrowed counts would show Clara at 0 once Anna and Ben are picked, which tells the viewer ahead of
   time that a pick will find nothing.
   - That might be wanted. FR-14 says only "the number of videos each is in".
4. **What the picked People chip shows.** I drew the faces and then the names, up to two and then `+n`. The brief
   says it "shows their faces". Faces alone are shorter, but a person with no photo is then a letter in a circle.
5. **The admin card's role line.** An own person has no character (FR-10). So instead of the shipped `＋ role` the
   card reads *Own person* in muted ink. This is a new admin string. Without it, the role line is an empty gap.
6. **Where the own person's square photo sits on the person page.** The person page's shipped photo slot is a 2:3
   portrait (`.bhphoto`, `.pph-photo`). The admin saves a square. I filled the portrait with the square, cropped at
   its middle (`tv-06`, `phone-05`). The alternative is to letterbox it, or a round face for own people only.
7. **Two initials styles already ship.**
   - The apps draw a person with no photo as the first letter on `surfaceVariant` (CastCircle, the phone's cast list).
     That is what this round uses on TV and phone.
   - The mockup's person-page fallback (`.ppini`) puts the letter on a colour.
   - The admin uses two initials on a palette colour, and this round keeps that in the admin.
8. **Add person with an empty search.** I drew a two-letter search, `an`, which matches Anna and Grand**pa**… in
   *Grandpa Joe*. Today's modal shows nothing under two letters. Own people are local, so they could be listed with
   no query at all: everyone not yet on this video.

## Drift between shipped code and this round

- **The admin's initials are white on palette colours.** White on `#3fb6f5`, the colour Clara gets, is 2.28 : 1.
  That is shipped behaviour (`renderPersonCardHtml`) and I did not change it.
- **The admin's `.btn.bad`** is white on `#ff6f61`, 2.73 : 1. It is shipped, and *Delete Clara* uses it.
- **Two phone sizes come from shipped code:**
  - the phone person page's cluster is `.pph-meta` at 12 sp, below the 13 sp floor;
  - the admin's `.prm` ✕ is 11.2 px.

## States: drawn and skipped

- **Drawn:**
  - TV: unpicked, picker open, filtered (header and bands), no match, Group list, Group by People, Faroese, noir.
  - Title page: Cast & Crew tab, plus the face sheet.
  - Person page: TV and phone.
  - Phone: header, sheet, filtered, no match, B, Group by People, Faroese, daylight.
  - Admin: all five frames in light and dark.
- **Skipped,** because they are unchanged from today or from the Timeline round: loading, error, offline, the empty
  collection, and an upload that fails (too large or the wrong type), which is the artwork studio's existing refusal.
  - The New person *saving* state is not drawn. It follows the constitution: nothing is listed until the server
    answers.

## Contrast (computed from the tokens; the dimmest text and the focus marks)

| Pair | aurora | midnight | noir |
|---|---|---|---|
| picker count (`ink-soft`) on the list | 7.85 | 8.33 | 9.30 |
| count on the focused (white) row, `bg` at 72 % | 7.69 | 7.64 | 8.00 |
| initial on its face (`ink-soft` on `card-2`) | 7.85 | 8.33 | 9.30 |
| initial in the chip (`ink` on the chip tint) | 10.93 | 11.04 | 11.41 |
| no-match line on the page | 9.48 | 10.14 | 10.96 |
| focus ring vs chip / vs page | 5.23 / 6.31 | 10.05 / 12.23 | 11.65 / 13.73 |
| ✓ (accent) on the list (a mark, not text) | 4.11 | 8.62 | 9.37 |

- **Phone:**
  - In aurora, the sheet's counts are 9.14 and an initial is 7.85.
  - In daylight, the sheet's counts are 7.25, an initial is 6.74 and the strip's names are 7.85.
  - The tick is on `--accent-ink`.
- **Admin:** the muted *Own person* and the second lines are 5.95 in dark and 5.47 in light.

## Sizes, motion, names

- **Measured from the DOM** (`getBoundingClientRect`, touch emulated on the phone):
  - TV: the smallest text is 24 px (the picker's counts, at the floor for read-to-act text). The smallest control is
    64 px tall.
  - Phone: the smallest text this round adds is 13 sp. The 12 sp minimum on the page is shipped `.pph-meta`. Every
    target is at least 48 dp: the chips are drawn at 34 dp and hit at 48 dp, the sheet rows are 64 dp, and the strip
    slots are 72 × 83 dp.
  - Admin: mouse density. The smallest button is the shipped `btn sm` at 28 px.
- **Reduced motion:**
  - The picker and the sheet appear as a cut.
  - A toggle re-bands with no animation in either mode.
  - A face's focus growth (`.dgi` at 1.04) jumps to its end value.
- **Screen-reader names:**
  - The People chip is *"People, button, opens a list"*. Picked, it is *"People: Anna and Ben, button, opens a
    list"*.
  - Clear is *"Clear people"*.
  - A picker row is *"Anna, 9 videos, checkbox, checked"* (`role="checkbox"` on the phone).
  - The no-match line is `role="status"`.
  - A face is `role="img"` named by the person.
  - A person's band heading reads *"Anna, 9 videos"*.
  - The admin confirm is `role="alertdialog"`, labelled by its question.
  - The card's ✕ is *"Remove Ben"*.
- **Reading order** is the visual order: name, Order, Group, People, Clear, Continue watching, then the bands. In the
  picker: each person, top to bottom.

## Words (en · da · fo; da and fo are drafts; shipped keys are marked)

| Key | en | da | fo |
|---|---|---|---|
| people (shipped `search.people`) | People | Personer | Fólk |
| clear (shipped `search.clear`) | Clear | Ryd | Reinsa |
| no match | No videos with all of them | Ingen videoer med dem alle | Eingi sjónbond við øllum teimum |
| no people added (FR-15) | No people added | Ingen personer tilføjet | Einki fólk lagt afturat |

- **Shipped strings used as they are:**
  - the title page's tabs (`detail.details`, `detail.cast`, `section.related`);
  - the person page's count (`browse.titles`);
  - `n videos` from the Timeline round.
- **The admin strings are English only**, matching the admin:
  - *Add person* (today *Search person*), *Search your people and TMDB…*, *Your people*, *TMDB*;
  - *New person* and its line: *A name and, if you like, a photo. They stay on this server and never go to TMDB.* (corrected at adoption);
  - *Name*, *Photo*, *optional*, *Choose another*, the file and drag line;
  - *JPEG, PNG or WebP, up to 5 MB. Saved as a 512 px square.*;
  - *Add and credit*, *Own person*, *n home videos*;
  - *People* (the Metadata tab), the tab's hint, *Own people*, *+ New person*;
  - *Photo* / *No photo*, *Rename*, *Change photo*, *Remove photo*, *Add photo*, *Delete*;
  - *Remove {name} from {n} videos?*, its line, and *Delete {name}*.

## Promotion notes

- **Ravilo is reference.** The TV and phone CSS is the specification to reimplement in Compose. Each file's
  `PROMOTE` block is what goes into `ravilo.css` / `ravilo-phone.css` under the DEB-11094 Timeline block, as
  additions only:
  - TV: `.tl-face`, `.tl-chip .tl-faces`, `.tl-chip.picked`, `.tl-clear`, `.tl-nomatch`, `.tl-pick*`,
    `.tl-band-h .tl-face`.
  - Phone: `.tlp-face`, `.tlp-chip .tlp-faces`, `.tlp-chip.picked`, `.tlp-clear`, `.tlp-nomatch`, `.tlp-sheet`,
    `.tlp-prow`, `.tlp-bh .tlp-face`.
  - B's `.tlp-strip` / `.tlp-sf` promote only if B is picked.
- **The admin's `PROMOTE` block is proposed for `wf.css`**, next to the Phase 76 cast and crew block:
  - `.op-face`, `.op-sec`, `.op-pres`, `.op-plus`, `.op-opt`;
  - the crop wrapper and preview (the crop box itself is the studio's `.as-crop`);
  - the own-people rows.

  Each needs a line in `check-mobile-css.sh` and a real name (not `op-`) when it is promoted.
- **Canvas deviations:**
  - The admin modal is drawn inside its frame. In production, `.diff-modal-overlay` is `position: fixed`.
  - Admin cards are drawn flat (`--blur: none`).
