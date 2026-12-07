# The Users & devices page reads at a glance

Task: DEB-7902

> Owner, 2026-12-07 (DEB-7902), on `#/ravilo-users`: *"[The] users page could [be] more attractive. Can you
> please make it more beautiful to look at"*

## Scope

Admin frontend only: `RaviloUsers.kt`, the *Playing now* section's frame in `PlayingNow.kt`, and new classes
in `design/app/wf.css`. No backend, no wire, no Ravilo client.

The page has grown one line at a time since phase 143, and every line was added in the same idiom: `tiny muted`
text with inline styles. What it shows today, top to bottom:

- the shared Ravilo bar (DEB-2806): title, `from Jellyfin` badge, *N users · N devices · N connected now*, the
  *latest Ravilo* chip, *Refresh*, *Invite a viewer*;
- a 90-word paragraph explaining the page;
- *Playing now* (phase 304): the household switch, a hint line, and the sessions table;
- *People*: one card per Jellyfin user. A card is the avatar, the name, `admin` / `restricted` / `kids` badges
  (`kids` is set when the Jellyfin policy has a maximum parental rating; the product has no kids concept, owner
  on DEB-1667, 2026-10-17), *Sign out everywhere*, the access line, then up to three device rows (the rest behind *+ N devices*,
  phase 267), up to three admin web sessions, and the *Recently watched ▾* and *Recommended for … ▾* folds;
- a device row is up to nine stacked lines of small text: name and `connected`; created and last seen; what
  picture it can take (phase 185, DEB-2205, phase 309); Ravilo version, platform and since when, with the
  version history fold (phases 224, 259); unstable connection (256); releases behind (256); `▶ playing`;
  the quality badge (177); and *Revoke*;
- the users removed in the last seven days (DEB-2675).

Every fact is right. Nothing is ranked: a TV that is playing now and a decode ceiling measured last month are
set in the same size and the same grey. The look is chosen by a design round on this task; this file holds what
any direction must keep, and the owner's answers are written back below.

## Requirements

**FR-1 — Nothing is lost.** Every fact and every action listed under *Scope* stays on the page. A fact may move
behind a fold the admin opens on purpose, except those FR-2 names. *Revoke*, *Sign out everywhere*, *Refresh*,
*Invite a viewer* and every *Playing now* control keep their behaviour, their confirmations and their element
ids (`tests/e2e/ravilo-users-sessions.spec.ts` stays green unchanged).

**FR-2 — A warning is never folded away.** These read without opening anything: a device's `connected` state, what
it is playing now, *Unstable connection*, *N releases behind*, the quality badge, a person's `admin` and
`restricted` badges, and an access line that says *not in Jellyfin*, *policy unknown* or *a device is still on an
older policy*.

**FR-3 — A person reads at a glance.** Without opening anything, each person's card says who they are (photo or
initials, name, badges), how many Ravilo devices they have and how many are connected now, what they are watching
now if anything, and their access line.

**FR-4 — A device says what it is.** Each device row carries its platform (TV, Tizen, Phone, Web, Chromecast,
Chromecast audio only, Mac, Linux) as a glyph **and** the word, never colour alone. A device that never reported
one says so, as today.

**FR-5 — The rules already on the page stay.** Three devices and three web sessions shown, the rest one click away,
an opened list surviving a re-render (phase 267); *Recently watched* and *Recommended for …* fetched only when
opened (phase 143, phase 269); *Ended today* closed on every load (FR-304-8); the photo-or-initials chip
(FR-187-9); the shared bar (DEB-2806).

**FR-6 — The look lives in `wf.css`.** The page's markup carries classes, not inline `style=` for its look (a
`display` toggle a script flips is not look). New classes are named `usr-*`. The rules `check-mobile-css.sh`
fences for this page (`.usr-cap`, `.usr-av`, `.usr-vh`, `.usr-cap.unstable`, `.usr-cap.behind`, `.ses-fold`)
stay or are replaced by their successors in the same commit, with the fence updated to match.

**FR-7 — Both themes, every width, legible.** The page reads in the dark and the light theme and at 390 px. Body
text and every line FR-2 names reach 4.5:1 against their background in both themes; `--ink-dim` is not used for
text a reader needs.

**FR-8 — Server-pushed state only.** Every count, chip and badge is read from what the server sent. The page
derives nothing it does not already derive today.

## Open decisions (answered on DEB-7902 before the build)

1. The direction, chosen from the round's pictures.
2. Whether a device's technical lines (picture it can take, version and history, stream record) are shown at rest
   or behind a per-device fold.
3. Whether the `kids` badge goes. The access line already says *max rating …* for the same policy, and the
   badge names a concept the product does not have. Dropping it is the one exception FR-1 would allow.

## Non-goals

- No change to what the server sends, to Jellyfin, or to any Ravilo client.
- No new action, no edit of a Jellyfin account or policy (the page stays read-only against Jellyfin).
- The rest of the admin's Ravilo section is not restyled here.
