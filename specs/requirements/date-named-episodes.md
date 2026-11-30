# A date-named episode gets its season and episode from its air date, and from Sonarr when TMDB has none

Task: DEB-6379

> Owner, 2026-11-30 (decision card on DEB-6355): fix it in jellystructure. The library files are not renamed or
> edited.

## Scope

Backend only. No field is added, removed or retyped on the wire: an episode already carries `seasonNumber`,
`episodeNumber`, `airDate`, `title` and `overview`, and a client reads them as before. The fix is additive: it
runs only for an episode file that **no existing rule numbered** — no `SxxEyy`, no `NxNN`, and no season/episode
Jellyfin already gave the same file (phase 160). Every file that has a number today keeps it, by the same code,
for every other series.

Why: a daily release is named for its day (`Show.2026.11.27.NORDiC.1080p…mkv`), not for a number. Jellyfin
assigns no `IndexNumber`, the scanner finds none, and the episode NFO is written empty. Ravilo shows every such
episode as `S00E00`. TMDB lists the daily show as one season of one episode, so a TMDB lookup by number has
nothing to answer with; Sonarr (TheTVDB) lists all of them, year-numbered.

## Requirements

**FR-1 — an air date in the filename.** When the filename holds no `SxxEyy` and no `NxNN`, a calendar date is
read from it: four-digit year (`19xx` or `20xx`), month `01`–`12`, day `01`–`31`, joined by `.`, `-`, `_` or a
space, with no digit directly before the year or after the day. Both `2026.11.27` and `2026-11-27` read as
`2026-11-27`. A resolution or codec token (`1080p`, `x264`, `H.264`, `5.1`) is never a date. Only the filename
is read, never a folder.

**FR-2 — TMDB first, by date.** A file with an air date and no number is looked up by that date among the
episodes TMDB lists for the series' matched id (one season request per season TMDB reports). Exactly one match
gives its season and episode. Two or more episodes on one date, or none, give no number from TMDB.

**FR-3 — Sonarr when TMDB has no match.** The series is found in Sonarr by its folder (the series path, then the
Jellyfin path, then the folder name). Sonarr's episode list gives the episode by its `airDate`; exactly one
episode on that date gives its season and episode. A file whose name holds no date at all (a special named for
the programme) is matched to the episode Sonarr already imported it as, by file name
(`/api/v3/episodefile`). Sonarr off, unreachable or without the series leaves the file unnumbered, as today.

**FR-4 — nothing is invented.** A number found by FR-2 or FR-3 is written to the episode and so to its NFO
(`<season>`, `<episode>`, `<aired>`). A title and plot are taken from the source that gave the number, only when
that source has one; a Sonarr title that is empty, `TBA`, or only the date is no title and stays empty. A number
from Sonarr is TheTVDB's, not TMDB's, so **TMDB is never asked for that episode's details or credits** — the
same numbers on TMDB may be a different episode.

**FR-5 — one lookup per series per pass.** The TMDB and Sonarr lists are fetched lazily, once per series per
scan (and per Sync), and only when a file needs them. A series whose files are all numbered by an existing rule
makes neither request. (A number is not carried between scans: it would lose which source numbered it, and FR-4's
rule about TMDB depends on that.)

**FR-6 — the ordinary path is untouched.** A file with `SxxEyy`, `NxNN` or a Jellyfin number is numbered exactly
as before, and a series with no such file makes no TMDB season or Sonarr request.

## Tests

`ScannerFilenameParsingTest` (date forms, tokens that are not dates), `DateNamedEpisodesTest` (TMDB-first
order, Sonarr fallback by date and by file name, ambiguity, no invented title). Real-library proof — Jellyfin and
Ravilo showing S2026E45, S2026E46, S2026E48 and S00E06 — is on the QA ticket.
