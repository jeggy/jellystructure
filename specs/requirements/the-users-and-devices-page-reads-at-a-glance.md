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

## Owner decisions (2026-12-07, DEB-7902)

Rannvá drew three directions (`design/incoming/2026-12-07-users-and-devices/`, commit `9863a5d42`). The owner
answered in the Decisions tab:

1. **Direction A — person cards, calm at rest.** C (the ledger card) was taller than today's page; B (roster first)
   failed FR-2.
2. **A device's technical lines go behind a per-device *Details* fold.**
3. **The `kids` badge is dropped.** This is the one exception to FR-1.

## Direction A (DEB-7902)

The round's direction A is the drawing of record: `users-kit.js` (`personA` and what it calls) for the markup and
`users-round.css` for the rules. Where they and this file disagree, this file wins.

**FR-9 — The intro is one sentence.** *Every Jellyfin user with their **Ravilo devices** and **admin web sessions** —
created, last used, and whether it's connected now.* The rest of today's paragraph moves, word for word, behind
*How this page works ▾*, which is closed on every load.

**FR-10 — One section header.** *Playing now*, *People* and *Removed in the last seven days* share one treatment:
the title, its quiet count where it has one, and a rule to the right. *Playing now*'s switch, hint line, table,
*Ended today* fold and remote are unchanged, except that its column heads and the fold row move from `--ink-dim`
to `--ink-soft` (FR-7). The removed-users section appears only when the server sent at least one.

**FR-11 — The person card.** Its header holds a larger avatar (photo or initials), the name, the `admin` and
`restricted` badges, and *Sign out everywhere*. Under the name:
- one summary line: *N devices · N connected*, then *▶ <title>* for each device that is playing now. The counts
  and the titles come from the same `devices` the server sent;
- the access line. When it says *not in Jellyfin*, *policy unknown* or *a device is still on an older policy*,
  that clause is a warning pill.

A 3 px **status rail** runs down the card's left edge. It is the warning colour when any of that person's devices
carries an FR-12 warning or the access line carries a warning pill; otherwise the accent gradient when a device is
playing; otherwise the neutral line. The rail never carries a state on its own: every state it shows is also a
badge or a sentence inside the card.

**FR-12 — The device row.** Two lines and the warnings, with *Revoke* on the right:
- the platform glyph (FR-4; eight line glyphs, one stroke weight, `currentColor`), the device name, and the
  `connected` pill with its dot;
- the platform word · *last seen …* · *Details ▾*. A cast speaker's platform reads *Chromecast* with an
  `audio only` badge;
- when the device is playing, a strip reading *▶ <title>*. **It shows the title only.** The drawing also shows a
  position and a progress bar, but the overview carries no position, and FR-8 and the non-goals rule out adding
  one. The position lives in *Playing now*;
- each FR-2 warning as a strip holding its badge and its full sentence, word for word as today: *Unstable
  connection: N reconnects in the last hour*; *Ravilo X — N releases behind since …* with the Google Play hint;
  the `quality` badge with its rebuffers, frozen pictures, dropped frames and link.

**FR-13 — *Details*.** The fold holds a key/value list: *Picture it can take* (today's sentence, without its
*picture it can take ·* prefix, which the key now carries), *Version* (with the *N versions ▾* toggle and phase
259's timeline under it), *Created* and *Last seen*. Every device's *Details* starts closed on a page load. The
ones the admin opens stay open across *Refresh* and a re-render after *Revoke*, the same way FR-267-4 keeps an
opened device list open.

**FR-14 — The card footer.** One quiet row of folds: *Admin web sessions · N ▾* (only when N > 0),
*Recently watched ▾* and *Recommended for <name> ▾*. **This amends FR-5's web-session rule:** the sessions move
inside their fold, and FR-267-3's "three shown, the rest behind one line" applies inside it. The fold starts closed
and stays open across a re-render, as FR-13 does. History and recommendations stay lazy (FR-5).

**FR-15 — No `kids` badge.** The badge is not rendered. The access line keeps *max rating …*.

**FR-16 — A person with no Ravilo devices** reads *No Ravilo devices.* in place of the device list. The drawing
adds an *Invite a viewer* link there; it is not built, because the bar already carries that action.

> *Amended 2026-12-15 (DEB-8819).* The bar no longer carries it either: the owner removed *Invite a viewer*
> (`an-invite-link-sets-up-a-new-viewers-app.md`, FR-2 retired). FR-1's list of kept actions and *Scope*'s bar
> line lose it; the empty person still reads only *No Ravilo devices.*

**FR-17 — The badges pass FR-7 on this page.** The shipped `.badge` ink misses 4.5:1 on its own tint (light
theme: ok, info, warn and bad; dark theme: bad). The page's badges take the round's `usr-lift` modifier. The shared
`.badge` is not changed here (DEB-7909).

> *Amended 2026-12-11 (DEB-7909).* The shared `.badge` now carries these inks for every admin page
> (`every-admin-badge-reads-at-4-5-to-1.md`, FR-1), and `usr-lift` is retired (FR-2 there). This page's badges are
> plain `.badge` again and still pass FR-7. The page looks the same.

**FR-18 — Promotion.** Direction A's `usr-*` rules, `usr-lift`, the glyphs' sizing and the `--ink-soft` moves move
from `users-round.css` into `design/app/wf.css`. B's and C's rules (`usr-ros*`, `usr-led*`) and the canvas rules
(`rnd-*`) do not. `design/app/ravilo-users.html` is redrawn to direction A, and `check-mobile-css.sh` names the new
rules that replace `.usr-cap`.

## Non-goals

- No change to what the server sends, to Jellyfin, or to any Ravilo client.
- No new action, no edit of a Jellyfin account or policy (the page stays read-only against Jellyfin).
- The rest of the admin's Ravilo section is not restyled here.
