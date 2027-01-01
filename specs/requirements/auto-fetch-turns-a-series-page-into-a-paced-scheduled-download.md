# Auto-fetch turns a broadcaster's series page into a paced, scheduled download

Task: DEB-2474

> Owner, 2026-10-14 (DEB-1076): round 2 of the design studio, *"We just got some new AI designs in the design
> tool"*. Its first feature is Auto-fetch: paste a series page and a TMDB id, the model works out how the page serves
> its videos, confirms it is a series, maps its episode titles to seasons and episodes, and stores a fetch that re-runs
> on a schedule.
>
> Owner, 2026-10-25 (DEB-799, comment `232bfa9e`): *"Yes"* to Tróndur's recommendation: investigate and spec Auto-fetch
> now, build it after the processing slices.

## Scope

Backend and admin. No Ravilo client calls anything this spec adds, so the wire rule does not bind it. It adds the
**Fetchers** tab to the AI page that DEB-1253 built (`suggestions-as-a-tab-on-the-ai-page.md` FR-2, tab order
*Support · Fetchers · Suggestions*), an `autofetch` job on phase 270's AI rail, and a *Not on TMDB yet* queue.

The design is round 2, quarantined at `design/incoming/2026-10-14-admin-ai/` (`02ae8b21`), re-skinned to the stand-in
corpus under DEB-1246 (`8bc5c18f`) and carried in `design/app/ai.html`, `ai.js` and `ai.css`. It draws six states:
*Fetchers*, *Investigating*, *Found · review*, *Not a series*, *Not on TMDB yet* and *No AI key*. Where the picture and
this file disagree, this file wins and the picture is a defect. FR-14 lists the later rounds that draw what round 2
did not.

It amends nothing shipped. Phase 270 gains a job and an FR-270-8 line (its dated amendment is in this file's *Amends*
section and goes into 270 at build). Phase 183 paced TMDB only (its build note); the per-site lane here is new and
modelled on its limiter, which is not changed.

**Amended 2026-10-27 (DEB-2626)**, before any of it was built: a fetcher may be **page-only**, with no TMDB id
(FR-15); a page-only fetcher may number a daily programme **by its air date** (FR-4.5); and every fetcher has a
**retention** setting, *keep the newest N* with a default of 12, which makes FR-16 the one path in this file that
deletes a file. The lines this changes elsewhere point at those FRs.

**Amended 2026-10-27 (DEB-2698)**, after the first fetcher was proven against a live site: a request may be answered by
a redirect to **another host the recipe records**, and the lane then trusts that answer and reads relative references
in it against the **final** URL (FR-2.7).

**Amended 2026-10-29 (DEB-2814)**, after that fetcher's first run: a subtitle rendition whose segments are named
`.webvtt` is read (FR-6.4). 11 of 12 items failed because ffmpeg's HLS demuxer refuses that extension by default.

**Amended 2026-10-29 (DEB-2872, owner decision on DEB-13)**: a subtitle is never a reason an episode does not arrive.
When the source's subtitle rendition cannot be read or muxed, the episode is placed without it (FR-6.4), and only a
video or audio failure counts toward FR-6.5's three failures.

**Amended 2026-11-01 (DEB-2477)**, as *Not on TMDB yet* and the Fetchers tab were built:
- FR-9.1: an episode is also filed when TMDB cannot be reached as it is placed.
- FR-9.3: when a row is first checked, and that a cleared row is checked while FR-8.4's marker is still on.
- FR-8.1: the scan takes the page's words for a TMDB fetcher's episode only for a queued one, and only the fields the marker names.
- FR-9.4 and FR-12: *Pick a different moment* has a route, and the retention preview answers three counts.
- FR-11: a run is an entry on Activity's run list.
- *Build order*: the form's tick and the review state belong to slice 4.

**Amended 2026-11-02 (DEB-2478)**, as the investigation was built (FR-5):
- FR-5.1: `fetch` keeps an inline script's first 1.5 kB, because an item page's media id (`var media = '…'`) lives there; external scripts, styles, SVG and comments go. `probe` may reach a media host the page itself names, never an address or an internal name. The reads are capped at 20, leaving the proof the rest of FR-2.3's 25. Three of the five steps follow what this server saw, not what the model says.
- FR-5.1 and FR-4.2: the model's answer carries **examples**, two to four episodes it read and the number its recipe gives each. The engine compares them with what it read. A recipe the engine cannot stand behind is told back to the model at most twice, inside the 12 turns.
- FR-5.4: the worst case before each turn is *the turns left × (this request's input + one more 60 kB answer) + `max_tokens` each*, at the full rate.
- FR-1.2: a refused key is shown in the failed state (*The key was refused — Settings ▸ AI*); the button is not disabled for it, because only a call can find that out.
- FR-4.1: a recipe the model wrote may record only public host names. An IP address, `localhost`, a name with no dot and the usual internal suffixes are refused.

**Amended 2026-11-02 (DEB-2479)**, as mapped numbering was built (FR-4.3):
- FR-4.3: where the approved table lives, what the model's proposal must satisfy before the admin sees it, what *waiting for a number* is, and what the two routes do.
- FR-10.1, FR-10.2, FR-12: the accept tick carries item ids; the list row's count; the shape of the two routes.

**Amended 2026-11-02 (DEB-2480)**, as the yt-dlp reader was built (FR-6.3, slice 6):
- FR-6.3: yt-dlp is in the image, pinned to one release and checked against its published SHA-256 at the image build; the refusal sentence *this site needs a reader that is not installed yet* is gone. What a `ytdlp` recipe reads, how yt-dlp is held to FR-2's lane, and what it may never reach.
- FR-4.1: the `ytdlp` list and media kinds are defined: which yt-dlp fields a listing reads by default, and that a media `ytdlp` takes an item's link.
- FR-5.1: the model may answer `ytdlp` for a list or a media kind; the proof (FR-4.2) runs it through the same reader, so a site yt-dlp has no extractor for is told back to the model and never stored.

**Amended 2026-11-02 (DEB-3405)**, after QA ran the yt-dlp reader against live sites (DEB-3390). Two of its findings changed what this file promises:
- FR-4.1 and FR-15.8: a flat playlist gives no date. On a YouTube channel, a PeerTube channel, Dailymotion and an Internet Archive item, every `--flat-playlist` entry read `upload_date: null`. FR-4.2's TMDB check, FR-4.5's identity, FR-16.3's order and the air date in FR-8.2 and FR-15.4 all read the published date, so a page-only `date` fetcher could not be saved at all. Now an item with no date in its entry is dated from its own yt-dlp answer: once, when it is new, and stored on its row. The proof dates three items. A run dates at most 20.
- FR-4.1 and *Non-goals*: a recipe cannot rewrite a link, and the Internet Archive is outside the `ytdlp` reader. Its playlist lists `archive.org/download/<id>/<file>` links, which yt-dlp has no extractor for (it reads `/details/`). The proof's refusal of them, *no extractor*, is right.

**Amended 2026-11-02 (DEB-3434)**, after QA's check 7 on DEB-3390 (finding D). A recipe with `subtitle: "eng"` on a YouTube channel placed every episode without its manual English track, and said nothing. The engine asked yt-dlp for `--sub-langs 'eng.*'`. YouTube names that track `en`, so yt-dlp selected nothing and printed `There are no subtitles for the requested languages`. That is not a failure, so FR-6.4's retry never ran and no suffix was written.
- FR-6.3: the recipe still names a 639-2 code, but yt-dlp is now asked for that language under its 639-1 code as well as its 639-2 code, each with an optional region (`en(-.+)?,eng(-.+)?`).
- FR-6.3: when the source has subtitles but none in the recipe's language, the run line now says so. A source with no subtitles at all stays silent, as FR-6.4 already says.

**Amended 2026-11-03 (DEB-3459)**, after QA's check 16 on DEB-3373. A real model ran three times on one TMDB fixture, whose items are titled as TMDB names them and carry no number. Only one run reached the review. One run ended on *maps to no season and episode*, because the model kept a `source` pattern instead of `mapped`. The other ended on *the pattern is not a valid regular expression* in an `item_page` regex. Neither failure could be read afterwards.
- FR-4.1: a named group is written `(?<name>…)`. Python's spelling `(?P<name>…)` is read as that and stored as that. A pattern that does not compile is refused with the engine's own error message, not a bare sentence.
- FR-5.1: the prompt and the schema name the group syntax. The prompt says that items with no number of their own are `mapped` on a TMDB fetcher and `date` on a page-only one. The reason told back for *maps to no season and episode* says the same.
- FR-5.6 (new): every answer of the model's that the engine refuses is written to the server log with the engine's reason.

**Amended 2026-11-03 (DEB-3460)**, after QA on DEB-3373. The open row's recipe header was drawn as `# recipe v1 · <name> · … · written by the model, read-only here`, without a date. The date was stored but never shown, so after *Re-investigate page* and saving, an admin could not tell from the screen whether the recipe had been replaced. The `v1` does not help: it is the schema version, and every recipe has it.
- FR-4.4: the header names the day the recipe was written, after the model: `· written by claude-sonnet-5 on 2026-11-03 ·`. A recipe written by hand has neither. The `v1` stays the schema version and is not a revision count.

**Amended 2026-11-04 (DEB-3566, owner on DEB-799, comment `f54bca69`):** *"make sure that the "Auto Fetcher" tab is not even showed in the case of it being disabled."* The owner opened AI ▸ Fetchers with the Auto-fetch job switched off, pasted a page and could not press *Investigate*. The only reason given was the footer line *Auto-fetch is switched off in Settings ▸ AI*, and he did not see it.
- FR-1.1 and FR-1.2: the tab is present only while a new fetcher could be set up. That needs a key, AI switched on, the Auto-fetch job switched on and `[autofetch] enabled`. A refused key and a spent limit keep the tab, because the owner did not choose them. The *AI is switched off* and *Auto-fetch is switched off* reasons are no longer drawn on the tab.
- FR-1.3: while the tab is hidden, a stopped site's Dashboard row opens Settings ▸ AI and not the hidden tab. On 2026-11-04 Activity ▸ Schedule, where FR-11 lists the fetchers, was not built (DEB-2197). Until it is, a hidden tab leaves the fetchers' runs visible only as entries on Activity ▸ History.
- Acceptance 1 says the same.

**Amended 2026-11-04 (DEB-3569, owner on DEB-799, comment `87543d72`):** *"the github link to file a bug report, is showing very little information. I think it should include more information than this."* The pre-fill was the host, the TMDB id and five words for the steps. It did not carry the failure reason the card shows just above the link.
- FR-10.4: the server writes the report, and it carries the reason, every refused turn's reason, the turns and the site requests, the server version, the model, each step's time, and the last recipe's shape. Every reason goes through a fixed redaction: a quoted span becomes `'<text n>'`, a URL keeps only its host, a path becomes `/…`, a host other than the page's becomes `<host>`, and another program's message is left out. The model's own words, selectors, JSON paths and patterns are never in the report.
- FR-10.4: the TMDB id is no longer sent, because one TMDB lookup turns it into the title. The report says *TMDB series* or *page only* instead.
- FR-10.4: the link drops `template=autofetch.yml`, because no such template exists, and it is cut to fit 8,000 characters.
- Acceptance 19 says the same.

**Amended 2026-11-04 (DEB-3567, owner on DEB-799, comment `a8cf8378`):** *"This series is a news series, so new episodes every day (even multiple times a day)."* The owner set up a page-only fetcher for a broadcaster's news programme. The model's recipe was right: an `html` listing, `ytdlp` media and `date` numbering. Two of our own gaps stopped it. The page prints each item's date with its time and length after it (`3. Nov. 2026 18.30 | 25m`). That was not read as a date, so no item had a number. And with three items on one date, FR-4.5 refused the recipe at save, so a programme that airs more than once a day could never be set up.
- FR-4.5: a date is read the way the page prints it even when a time or other text follows it. That is what FR-4.5 already said, so this part is a fix and not a change.
- FR-4.1 and FR-4.5: a new numbering, `datetime`, for a page-only programme that airs more than once a day. The season is the year and the week, and the episode is the day and the time. 3 November 2026 at 18.30 is `S2644E808`. `date` is unchanged, so no saved fetcher is renumbered.
- FR-5.1, FR-15.8: the model is told when to choose `datetime`. A `date` recipe refused for two items on one date says so to the model.
- *Stand-in data*, *Acceptance* 10 and *Non-goals* say the same.

**Amended again 2026-11-04 (DEB-3567, owner on DEB-799, comments `87543d72` and `5c120580`):** *"We shouldn't have a date reader. We should have AI to solve this. So AI should investigate everything and after fully having all the overview of the specific page and it's way of ordering episodes, then it'll create the script."* This replaces the first bullet above. The engine does not learn another printed date form.
- FR-4.1 and FR-4.5: the model writes how *this* page prints its dates into the recipe, as `numbering.when`. That is a pattern with named groups for the year, month, day and, for `datetime`, hour and minute, plus the page's month names. The engine runs it and proves it against the page. `isoDate` is not widened.
- The recipe stays data. The model writes no code that runs on the server, because a saved recipe re-runs unattended on a schedule (FR-4.1, *Nothing in a recipe is executed*).
- FR-5.1: the model's examples carry the date and time it read, and the engine checks them against what `when` reads.

**Amended 2026-11-04 (DEB-3567, owner's answer on card `3ac0225b`):** QA (DEB-3571) found that the numbering works on the owner's page: all 6 items were numbered under `datetime`. The investigation still ended *Not a series*, because the site plays its videos only to a signed-in viewer. The owner: *"Say it didn't work and why and then give options for just giving up or work together with ai and help with providing credentials/session/cookie or something etc."*
- FR-3.3 and the new FR-3.6: a site that plays only to a signed-in viewer ends as *Needs a sign-in*, never as *Not a series*. The admin may then give up, or paste their own browser session for that site and investigate again. A password is never asked for or stored. DRM is still refused.
- FR-2.1, FR-5.2, FR-10.8, FR-12, Acceptance 21 and *Non-goals* say the same.

**Amended 2026-11-04 (DEB-3573, owner on DEB-3570, comment `38f1ee6e`):** *"when it says 4t 0m, it's because it's currently live. So not actually 4hours. It would be nice for the AI parsing and testing, to figure that out, so this episode would be skipped and at a later point it would download it."* The broadcaster's page lists the bulletin that is on air now with its slot length, `4. Nov. 2026 6.00 | 4t 0m`. Downloaded now, it is a partial file whose duration is not within 10 % of the listing's. FR-6.5 then fails it three times and marks it *failed*, so the finished bulletin is never fetched.
- FR-4.1: the recipe may carry `list.live`, a pattern the model writes for how *this* page marks an item that is still on air or not out yet. An item it matches is skipped on that run with `<title>: live now, on a later run`. That is not a failure, it does not count toward FR-6.5's three, and the next run looks at the item again. It is data like `numbering.when`, and it applies under every numbering, not only `date` and `datetime`.
- FR-4.1: a `live` match on an item dated two or more days before the run no longer holds. So a pattern that also matches a finished programme delays it by two days and does not lose it.
- FR-4.2: the proof sets live items aside. It fails when `live` leaves fewer than two items, or matches more than half of them, and the reason goes back to the model.
- FR-6.3: a `ytdlp` download also refuses an entry yt-dlp itself calls live or upcoming, with the same line. That needs no extra request.
- FR-5.1, FR-10.1 and FR-10.4: the model is told to look for such a marker. The review shows a live row as *live now · on a later run*. The bug report says whether the recipe has a `live` rule, never its pattern.
- *Stand-in data* and *Acceptance* 10 say the same.

**Amended 2026-11-04 (DEB-3591, owner on DEB-3591):** *"Let's add a disrespect flag. So I can check this disrespect rules and then it will do it anyway."* The owner's investigation of a broadcaster's series page stopped at *Read the page* with *this site's robots.txt does not allow* a path under the site's own video player. FR-2.2 offered no way past that.
- FR-2.8 (new): a fetcher may be set to **ignore this site's `robots.txt`**. It is a tick, off by default, chosen per fetcher by the admin and kept on the saved fetcher. It lifts only `robots.txt`'s *Disallow* rules, for that fetcher's requests. The User-Agent, the pacing (the site's `Crawl-delay` included), the back-off, and the stop when the site blocks us all still hold.
- FR-2.2, FR-2.5, FR-5.2 and FR-6.3 each carry the exception where they say `robots.txt` binds.
- FR-10.4, FR-10.7 (new) and FR-12: the form gets the tick, and a robots.txt refusal says the tick is there. The open row lets the tick be changed. The list row and the bug report say when it is set. The routes carry `ignoreRobots`.
- *Acceptance* 20 says the same. Phase 270's FR-270-8 line has a dated line saying the same.

**Amended 2026-11-05 (DEB-3643, owner on DEB-3643):** *"Our simple usecase of kvf.fo won't work yet."* The owner's
investigation of a daily programme's page on kvf.fo ended *Not a series*. The model's own reason said the page *is* a
recurring programme with many dated episodes, but that no manifest could be reached. It had guessed Wowza addresses on a
host the page never names, and they answered `404` and `310`. The engine had already read the item's media id
(`var media = '…'`). The stream address is built from that id by the site's own player script on `kvf.fo`, a 15 kB file
that `robots.txt` allows. The model never saw it, because `fetch` removes every external `<script src>` tag, address
included, so the model could not even ask for the file. This is the first site Auto-fetch was written for (FR-4.1's
`item_page` example), and the household's hand scripts use that same template.
- FR-5.7 (new): `fetch` keeps the address of an external script on the page's own site, as an empty tag, and the model
  may `fetch` that script. A script on another site is still removed, address and all.
- FR-2.7: the right address would still have failed. KVF's manifest host redirects to a rotating edge on the same
  registrable domain, and the lane refused the edge as an unrecorded host (`310`). A redirect within the asked host's
  own registrable domain is now trusted.
- FR-5.8 (new): a page that is a series but whose videos the model could not find ends as *Videos not found*, never as
  *Not a series*. The step that failed is the one shown as failed.
- FR-10.9 and *Acceptance* 22 say the same.

**Amended 2026-11-05 (DEB-3695, owner on DEB-1076):** the household's first page-only fetcher, a daily `date`
programme, lost an episode, and its page could no longer be investigated. Both come from something this file never
considered: a broadcaster that **re-uploads** an episode. On 2026-10-30 the page listed a re-upload of the 10-29 episode
as a new item, dated by its upload, 10-30, beside the original. The run placed it as `S2026E303 - 2026-10-30`. Later the
page re-dated it 10-29 and dropped the original, which retention then deleted as *left the page*. The engine renumbered
the item's row to `E302` and left its file named `E303`. Since then the real 10-30 episode has been skipped on every run
as *shares 2026-10-30 with an episode already placed*, and the run summary said *no new episodes*. Nothing in the engine
shifts a date: the stored rows allow no other reading than the page changing the date after placement. When the owner
re-ran *Investigate*, the model answered on the last of its 12 turns. Its answer was refused because two items in the
page's older listing had one date and time, most likely another re-upload, and no turn was left to correct it. Its stream
address was a guess on a host the page never names. That is what FR-5.7 (DEB-3643) fixes, and it was not built yet.
- FR-4.5 (new bullets *A date that moves* and *A re-upload*): a placed file follows its item's date. When the page
  re-dates a placed item, its file is renamed to the new number before the run's diff, if that number is free. A
  re-upload whose number belongs to a placed episode that has left the page replaces that episode in place. The engine
  never moves a file onto a date its item does not carry.
- FR-6.8: a run's summary counts the items it skipped and the ones that failed, so *no new episodes* is never the whole
  line while an item waits.
- FR-4.2: two items on one number no longer fail the proof by themselves under `date` and `datetime`. The proof refuses
  a listing where three items share a number, or more than a quarter of the items share one.
- FR-5.9 (new): the model is told how many turns are left, and its two corrections get two turns of their own past the
  12. Running out of turns is no longer *Not a series*.
- FR-6.6 and FR-16.2 carry the exception and the new row state. *Acceptance* 10 and 23 say the same. No route, DTO or
  screen is added. The misfiled episode is repaired by the engine's own first run after the build, never by hand.

**Amended again 2026-11-05 (DEB-3695, owner on DEB-1076, 12:03Z):** *"Let's also make the 12 step limit a
configuration. And make it clear that it failed because of that, cause then opening a github issue might not make sense
(Up to the user themself)"*.
- FR-5.10 (new): the number of steps is a setting on the *Auto-fetch* job card, 12 by default, from 6 to 30, read when
  an investigation starts. FR-5.9's notice, its two correction turns and FR-5.4's worst case follow it.
- FR-5.10 and FR-10.10 (new): running out of steps is its own ending, *Out of steps*, never *Not a series*. It names the
  limit, the step it stopped on and the setting, and offers *Try again*. The bug-report link stays on it, but it is not
  the first action: whether to report is the admin's call.
- FR-13 and *Acceptance* 24 say the same. *Not a series* keeps its words for a page the model judged not to be a series.

**Amended 2026-11-06 (DEB-3831, owner on DEB-3831):** *"Didn't work. This was also after I pasted the session
cookie in"*. The owner's DR news page ended *Videos not found*, with a session pasted. Prod's log and a check by hand
found three causes. None of them was the session.
- **DR does not need a sign-in for this page.** *Log ind for at afspille* is the text DR's player shows a signed-out
  viewer. DR's own API serves the stream to the anonymous token every visitor gets: plain HLS, `drm: None`. The first
  investigation answered `needs_sign_in` from that text alone, and that is why the owner was asked for a session.
  FR-3.6's own account of the page (*the stream comes from a token API on another host*) is right about the host and
  wrong about the sign-in.
- **Ours: DR writes its episode links with a doubled slash** (`https://www.dr.dk//drtv/episode/…`). yt-dlp's DR
  extractor does not match that, so the probe answered *yt-dlp has no extractor for this site* and the model gave up on
  yt-dlp. FR-6.3 (new bullet *A link yt-dlp can read*): the link handed to yt-dlp has each run of `/` in its path made
  one. Nothing stored changes.
- **Not ours: yt-dlp's DR extractor fails on every DR episode.** Since about 2026-11-02, DR's page data carries a UUID
  as the item id, and release 2026.10.26 sends it to DR's stream API, which answers `400`. The numeric id at the end
  of the link still works. Upstream has the issue (yt-dlp #17979) and a three-line fix (PR #17980, open). Until the
  image carries a release with it, no DR fetch can download, with or without a session.

**Amended again 2026-11-06 (DEB-3831, owner's answers on card `98e19fc5`):** *Patch our copy of yt-dlp now* and *Only
when something actually refused*.
- FR-6.3: the image carries release 2026.10.26 with upstream's PR #17980 applied to its DR extractor, recorded as
  patch `0013` in the household's patch queue. The patch goes when a release carries the fix.
- FR-3.6 (*Found, and said*): `needs_sign_in` needs proof. The server accepts it only when a read in this
  investigation was actually refused: a `401` or `403` on one of the site's hosts, or yt-dlp saying it needs a login
  or cookies. Text on the page that asks the viewer to sign in is not proof. An answer without proof is refused back
  to the model as a correction.

**Amended 2026-11-12 (DEB-4341, owner on DEB-4341):** *"Still fails. It should be straight forward for a page like
that. This is only for the "Re-investigate page" feature on the already existing auto-fetcher."* The owner pressed
*Re-investigate page* on the household's kvf.fo fetcher. It ended *Videos not found* on turn 12 after 339 s: 120 items
listed, series confirmed. That fetcher's saved recipe still runs every day, and its `media` part is exactly what was
needed: `item_page` reads `var media = '…'` and the template is on `vod.kringvarp.fo`. Prod's log (investigation
`78bfb1f1`) shows two of our own gaps. Neither is the model's.
- **Re-investigate starts from nothing.** It passes the fetcher's URL, TMDB id, mode and `ignoreRobots`, and nothing
  else. The model never sees the saved recipe that already works, so it has to find the site again from scratch.
- **`fetch` cut the media id away.** On a kvf.fo item page, `var media = '…'` is at character 6,126 of a 6,354-character
  inline script. FR-5.1 keeps an inline script's first 1.5 kB. The model's own answer says so: the media id *"sits in
  an inline script whose body my read truncated"*. Its node-id guesses answered `404`.
- **A good recipe was thrown away.** The model's `videos_not_found` answer still carried a full recipe. Its `media`
  part had the right template and an `item_page` pattern that matches the page. The engine never proved it. The proof
  reads the item page's whole source, not the trimmed text, so it would have passed.
- **The changes:**
  - FR-5.11 (new): *Re-investigate page* proves the saved recipe against today's page before the first turn, and the
    first turn carries the saved recipe and that proof's result.
  - FR-5.12 (new): an answer of `videos_not_found` or `not_a_series` that carries a recipe with a `media` part is
    proved first. If the proof passes, the investigation goes to the review.
  - FR-5.1 and FR-5.7: an inline script past the 1.5 kB cut also keeps each line that assigns a short quoted string.
  - *Acceptance* 25 says the same. No route, DTO, screen or migration is added.

**Amended 2026-12-08 (DEB-8045, owner on DEB-8045):** *"This should work. It's a new ongoing show. So each episode
will come when it arrives in a few days time or weeks or whatever they decide to air it on."* The owner investigated a
broadcaster's page for a series whose first episode had aired two days before, with its TMDB id. It ended *Not a
series*: the page lists one episode, TMDB has one, and FR-3.1, FR-4.2's proof and the model's instructions all say a
series needs two. That was right by this file and wrong for the household. A series that has just started is the case
Auto-fetch is most for, because every later episode is exactly what it would fetch.
- FR-3.1, FR-4.2 (new *The listing floor*): a TMDB fetcher whose series TMDB calls **still airing** needs one listed
  item, not two. *Still airing* is TMDB's own fact from `/tv/{id}`, never the model's or the page's. The one item
  must agree with an episode TMDB has, by FR-4.2's test. A one-item listing that TMDB does not back is still *Not a
  series*.
- FR-4.2 (new *Proven as it airs*): a fetcher saved unproven becomes proven on the first run where its own listing
  gives two agreements with TMDB and none against. No model call and no admin step are needed.
- FR-3.6, FR-5.8, FR-5.12 and FR-5.1's instructions: each *two items* counted there is the listing floor. The first
  turn tells the model when the floor is one.
- FR-3.3: the instructions told the model to answer `not_a_series` when it thinks a stream has DRM, so a DRM refusal
  read *Not a series*, with the model's guess as the reason. That was against FR-3.3, which has its own words and
  is the probe's call. The model now gives its recipe and lets the probe decide. This part restores FR-3.3 and
  changes nothing it promises.
- Unchanged: a page-only fetcher (FR-15) keeps two, because nothing outside the page says the programme recurs. A
  TMDB series that has ended keeps two. *Acceptance* 26. No route, DTO, screen or migration is added.

**Amended 2026-12-14 (DEB-8645, owner on DEB-8645):** *"It should work fine, even though the episode is not yet in
tmdb..."* The owner investigated a broadcaster's page for a series that had just started. Its items carry an episode
number in the title (`2. <name>`) and no season. That is not `source` numbering, which needs both
(`Numbering.fromSource`), so the model answered `mapped` and placed the second item on `S01E02`. TMDB did not have
`S01E02` yet. FR-4.3's proof refuses a whole proposal when any row names an episode TMDB lacks, so the investigation
failed on *Map episode titles to seasons and episodes* and nothing was written. That was right by this file and wrong
for the household. A series that has just started is the case Auto-fetch is most for (DEB-8045), and on such a series
the newest item is almost always one TMDB lacks.
- FR-4.3 *The proposal*: a row naming an episode TMDB does not have is **kept, not refused**. Its row in the review
  carries the *not on TMDB* badge that a `source` review already shows. The admin's tick approves it like any other
  row. The proposal is still refused when two items share a number, or when no row resolves.
- FR-4.3 *Propose*: the same holds for one waiting item. A proposal naming an episode TMDB lacks is kept.
- FR-9.1: an episode placed under a number **the admin approved**, which TMDB lacks, is filed under *Not on TMDB yet*.
  Until now, only a proven fetcher's episodes were filed, and a `mapped` fetcher is never proven. So an approved
  `S01E02` would have been placed with no page words and no daily check.
- FR-5.1's instructions: step 5 says a mapped row may name an episode TMDB does not list yet, when the item's own
  number or its place in the listing says which one it is.
- This needs no owner card. Q1 already files an episode TMDB lacks into the library and its queue. Q2 makes the
  admin's tick the approval of a mapped number. A refusal sat between the two decisions and served neither.
- Unchanged: the listing floor. A lone item must still be one TMDB has (FR-4.2), because with one item nothing else
  says the page is this series. `source` numbering still needs a season and an episode. A rule giving `source` a
  default season was considered and not added. It would leave this page's second episode waiting until TMDB had two episodes, and
  the tick gets it the same day. *Acceptance* 27. No route, DTO, screen or migration is added. `AfReviewRow.notOnTmdb`
  already exists.

**Amended 2026-12-17 (DEB-8850, owner on DEB-8850):** *"Once again this didn't work. We want it to be AI based, so it
won't have issues. The AI should even be able to generate scripts or install use cli tools or run docker commands or
whatever."* A DR series page ended on yt-dlp's *No video formats found!*. DR now plays that programme only to a
signed-in viewer and hands the anonymous token a stream address that answers `404`. yt-dlp's DR reader cannot sign in,
so a newer yt-dlp would not help, and neither would FR-3.6's pasted session. FR-17 is new:
- the investigation gets a sandbox of its own (`shell`, `write_file`, `prove`; a browser, any tool it installs), with
  no Docker on the server, no house network and no library;
- a **script recipe**, run in the sandbox and checked and placed by the engine as before;
- the session stays out of the model's sight;
- an anonymous media read that fails on two listed items now counts as proof of a sign-in wall;
- a broken run repairs itself once a day, and is saved without the admin only when no placed episode moves;
- `max_turns` becomes 40 by default, from 6 to 100.

Two non-goals give way: *a model-written script run on the server* (now in the sandbox, never the backend) and *a
model call on a schedule* (the repair only). The owner's ask is the decision. Docker on the server was rejected: that is
root on the host that serves prod. DRM is still refused. *Acceptance* 28. This needs a new container on the server, so
it is a stack change, and the estate (Munin) answers where it runs and how it is kept off the house network.

**Amended 2026-12-21 (DEB-9751, on DEB-9749 and DEB-9750):** the admin accepted a `dr.dk` session that could never
sign in. FR-17.15's DR reader reached `login.dr.dk` with the owner's stored session, and DR answered `login_required`.
DEB-9750 read the stored session (names, domains and flags only, no value). It holds 12 cookies, all front-end, consent
and player cookies from `www.dr.dk`. It does not hold DR's sign-in pair, `session` and `session.sig`. `login.dr.dk`
keeps that pair for itself, and it is `HttpOnly`. The paste was a `Cookie:` header, which is what FR-10.8's hint offers.
A header copied from a `www.dr.dk` request, a *Copy as cURL* of one, and `document.cookie` all leave the pair out. The
admin saved it anyway: the 12 cookies are on `dr.dk`, so by domain they cover `login.dr.dk`, and FR-3.6's only check is
*a cookie for the site*. This is also the likeliest reading of DEB-3831's *"after I pasted the session cookie in"*.
- FR-3.6 *A sign-in cookie the site names* (new): a site's reader (FR-17.15) may name the host that signs a viewer in
  and the cookies that carry the sign-in. A paste without them is refused at save (`422`), and nothing is stored.
- FR-10.8: on such a site the hint asks for a `cookies.txt` export only and says why. It no longer offers a header. On
  every other site the hint is unchanged.
- FR-12: the failed investigation's view, and each site in `GET /api/autofetch`, carry `signInHost`. FR-17.15's
  `seed.json` names the host and the cookies. *Acceptance* 29.
- Not an owner card. This is a refusal message and one hint's words on a screen the owner already has, and it changes
  nothing he decided. The paste he is being asked for now (decision `8857a68c`, a `cookies.txt` export) already passes it.

**Amended 2026-12-22 (DEB-8850, on DEB-9750):** the stored `dr.dk` session never signed in, so no DR investigation ever
had a signed-in read. The model answered `needs_sign_in` on DR three times and was right each time. FR-17.12 refused
that answer, and FR-17.14 then had the engine tell the model *The session works here* after a `200` that DR gives
without a sign-in. FR-17.16 is new:
- the engine says only what it measured: the address answered with the cookies sent, which is not a sign-in;
- `needs_sign_in` with a session stored is accepted once the model has tried with the session through `try_script`.
  The wall itself must still be proved as FR-3.6 and FR-17.7 say;
- the ending then says the stored session did not open the episodes, and asks for a new one;
- a repair that ends this way says so in Activity once, and the fetcher gets no further repair until a session is
  saved for its site.

Not an owner card: it changes what the model is told, one sentence on a screen the owner already has, and one Activity
line. *Acceptance* 28, *A session that does not sign in*.

**Amended 2026-12-22 (DEB-10143, owner on DEB-9749):** asked for a fresh `dr.dk` session as a `cookies.txt` export, the
owner answered: *"This is too complicated. If we can't extract the cookies in a nice way, then we will fail and tell
the user it failed as it requires authentication and our implementation doesn't support authenticating and extracting
the cookie"*. A `dr.dk` sign-in lives in two `HttpOnly` cookies that only `login.dr.dk` receives, so no paste from the
page itself can carry it. That is the case he rules out. This replaces DEB-9751's export ask:
- FR-3.6 *A sign-in auto-fetch cannot take* (new, replacing *A sign-in cookie the site names*): a site whose reader
  (FR-17.15) names a sign-in host of its own takes no session at all. An investigation there that meets the sign-in
  ends at once, with no model call, saying that the site needs a sign-in and auto-fetch can't sign in to it. The admin
  offers no paste and asks for no export. The cookie check at save goes.
- FR-10.8: on such a site the failed state offers only *Dismiss*, and the fetchers list offers no *Replace session*.
- FR-12: `signInHost` stays and now means that. `PUT …/session` answers `422` on such a site.
- Clean-up: the stored `dr.dk` session is forgotten at the next start. A repair on such a site keeps its daily try,
  which ends at the reader with no model call (FR-17.16). `drtv.py`'s signed-in half goes (FR-17.15).
- A paste stays wherever it can work: every site with no reader, or whose reader names no sign-in host, is unchanged.
- Not an owner card: the owner decided it. *Acceptance* 30 replaces 29.

**Amended 2027-01-01 (DEB-11810, owner on DEB-11806):** *"Please fix the auto fetcher setup for `<fetcher>`. It's stuck I
think"* … *"Also file a bug report, so it won't get stuck like this in the future."* A `mapped` DR fetcher placed
nothing for a month while its row read **ok** and its runs read *no new episodes*. It was stopped twice, and neither
stop showed as a problem. First, a new item waited 29 days for a number (FR-4.3). Its listed title was exactly TMDB's
name for the next free episode, yet the only sign was the row's small *1 item waiting for a number*. Second, once the
number was approved, the download met DR's sign-in wall. The repair ended at the reader with FR-3.6's sentence, at
$0, but that sentence reached only Activity and the repair's record. The fetcher stayed `ok`, enabled and on its
schedule. A second DR fetcher has failed every 6 hours since about 4 December and still reads `ok`.
- FR-3.6 *A sign-in auto-fetch cannot take*: a fetcher that meets such a wall **stops its own schedule**. It stays
  stopped until the admin presses *Try again* or the page is re-investigated. It spends no strike. This reverses the
  clause *does not stop the site* for the fetcher only: the site itself is still not stopped.
- FR-4.3: a `mapped` item whose listed title is **exactly one** TMDB episode's name is approved on the run, with no
  admin, when that number is free. The run line says so. Anything less certain still waits.
- FR-10.2 and FR-12: two new row states, **Can't sign in** and **Waiting for you**. Each shows its one sentence on the
  row. Each also gives one Dashboard row and one notification on entry, as *Site stopped* does. The wire gains an added
  field, `attention`.
- FR-17.8 and FR-17.16: a repair's reader try, which costs nothing, no longer waits for AI to be on or for the month's
  limit. The limit still gates every model call.
- Not an owner card. The owner asked that nothing get stuck like this again, and each change follows from that. The
  one rule that needs judgement, the title match, fails closed on anything but one exact match to a real name on a
  free number (Tróndur, DEB-11810). *Acceptance* 31.

### What the household does by hand today

The household fetches broadcaster series with hand-run scripts kept outside this repository, one per title, plus an
NFO writer and a manifest-driven downloader that fails closed. Auto-fetch is the general form of those scripts. Their
rules are the household's, learned the hard way, and every one of them becomes a rule of the engine here:

| Hand-tool rule | Where it lands |
|---|---|
| Highest quality variant, best audio | FR-6.3 |
| Tag the spoken language at the first mux, never after with `mkvpropedit` | FR-6.4 |
| Look for the source's subtitle track every time, embed it, and check a chunk, not just the playlist | FR-6.4 |
| `Tracks` before the first `Cluster` (`mkvinfo -v`), language checked with `ffprobe` | FR-6.5 |
| Remux to a temporary name and swap on success; never overwrite a file that is there | FR-6.6 |
| Titles and overviews are the source's own wording verbatim, or empty | FR-8.2 |
| Staging metadata is never written into the library | FR-8.3 |
| The source's order is not an episode's identity for a dub; a mapping is verified, and anything new fails closed | FR-4.3 |
| A one-off programme is not automatically a film; a recurring annual broadcast is a series with year-seasons | FR-3.2 |

The scripts are not called and not replaced. They stay what they are: the tool for films, one-offs and anything
Auto-fetch refuses.

## Investigation findings

1. **The model writes a recipe, never code.** The drawn panel is called a *script*, but what it shows is declarative:
   `source · list · manifest · pattern · diff · fetch · tmdb · done`. Running code a model wrote from a third-party
   page's content is a remote-code-execution path for anyone who can put text on that page, and this server holds
   every key the household has. So the model's output is a **recipe**: data in a fixed schema, read by a fixed engine
   written in Kotlin (FR-4). The panel shows the recipe, and keeps the word *script* only as its heading.
2. **The model runs once per fetcher, not once per run.** A scheduled run is deterministic and costs nothing: it reads
   the listing, applies the recipe and downloads what is missing. The model is called to set a fetcher up and when the
   admin presses *Re-investigate page*. Never on a schedule (FR-5).
3. **The investigation cannot use the Batches API.** Phase 270 sends everything through Message Batches, which can
   take up to 24 hours. The investigation is watched live (*Investigating*, five steps, a *Stop* button), so it uses
   the synchronous Messages API at full price, under its own job's monthly limit (FR-5.4).
4. **Our server reads the site, the model never does.** Anthropic's own fetch tool reads the web as Anthropic's
   agent, from Anthropic's addresses. One of the two broadcaster sites the household uses today forbids Anthropic's
   agents by name in its `robots.txt`; both allow a general crawler on their programme pages, and the other asks for
   ten seconds between requests. So this server fetches, under its own name, within the `robots.txt` rules for a
   general crawler, and hands the model what it read (FR-2, FR-5.2). A site that forbids AI agents by name gets the
   same treatment as any other: the owner decided so (Q3). Since 2026-11-04 the admin may lift the `robots.txt`
   rules for one fetcher (FR-2.8, DEB-3591). The rest of this paragraph holds for that fetcher too.
5. **A scheduled fetcher is a bot, and the first site that notices will block it.** Today nothing in jellystructure
   paces a download, and phase 183's limiter only paces requests. A site gets one lane for every fetcher pointed at
   it, and a block stops the whole site, not one fetcher (FR-2).
6. **Not on TMDB yet is not a tenth processing feature.** A fetched file is a new episode on disk like any other. It
   enters through *Find new & changed* and gets every enabled feature (`processing-runs-as-nine-features.md` FR-3.1).
   The queue is what *Metadata & artwork* reports when TMDB has no such episode, and it clears when a later re-check
   finds one (FR-9).
7. **The episode stills need no model.** The drawn copy says the model picked three frames. A fixed rule can pick
   them as well (no black frame, no title card, spread across the runtime), costs nothing, and sends no picture
   anywhere. The owner chose the fixed rule (Q4).

## Owner decisions

Asked on this task as one card (`6cad194f`) and answered by the owner on 2026-10-25 at 18:46Z. Three answers took the
recommended option and one did not (Q3).

- **Q1 — An episode TMDB does not have yet.** *Decided:* file it into the library under the page's own numbering,
  and queue it under *Not on TMDB yet*, as drawn, **but only once the fetcher's pattern has been proven against the
  episodes TMDB does have** (FR-4.2). Rejected: holding it outside the library until TMDB has it or the admin approves
  its number.
- **Q2 — A source whose numbering is not its own** (a dub, a re-cut, a site that only lists in order). *Decided:*
  the model proposes a mapping to TMDB from titles and descriptions, the admin approves it at save, and every new item
  after that **waits for the admin's approval** of the model's proposal before it is downloaded (FR-4.3). Rejected:
  leaving it out of scope.
- **Q3 — A site whose `robots.txt` forbids AI agents by name.** *Decided, against the recommendation:* this server is
  the one that fetches, under its own name and within the general-crawler rules, so **what it read goes to the model
  like any other site's** (FR-5.2). Rejected: sending such a site nothing and setting it up without the model.
- **Q4 — Episode stills.** *Decided:* three frames picked by a fixed rule on this server; no frame leaves the house
  (FR-9.4). Rejected: the model picking them.

Owner, 2026-10-27, on DEB-1076, when a daily programme was moved onto Auto-fetch:

- **A programme TMDB will never have.** *"[it] will most likely not ever be added to tmdb"* (08:22Z). This led to the
  page-only fetcher (FR-15).
- **A cap on how many it keeps.** *"in the ai fetcher have support for some max number of episodes"* (08:20Z), and
  then *"Let's make 12 the default, but this should be a configuration within the auto-fetcher setup"* (08:26Z).
  This led to retention (FR-16).

Owner, 2026-12-22, on DEB-9749, asked for a fresh `dr.dk` session as a `cookies.txt` export:

- **A sign-in we can't take in a nice way.** *"This is too complicated. If we can't extract the cookies in a nice way,
  then we will fail and tell the user it failed as it requires authentication and our implementation doesn't support
  authenticating and extracting the cookie"*. This led to FR-3.6's *A sign-in auto-fetch cannot take* (DEB-10143).

## Requirements

### FR-1 — The Fetchers tab and its gate

1. The **Fetchers** tab is present on the AI page whenever an AI key is set, the same key test the AI page already uses
   (non-blank, `suggestions-as-a-tab-on-the-ai-page.md` FR-1). `GET /api/ai/page` gains `"fetchers"`, in the fixed
   order *Support · Fetchers · Suggestions*.

   *Amended 2026-11-04 (DEB-3566):* the tab is present only while a new fetcher could be set up. That means all four of
   these hold: the key is set, AI is switched on (`[ai] enabled`), the Auto-fetch job is switched on
   (`[ai.autofetch] enabled`, its card on Settings ▸ AI), and Auto-fetch itself is on (`[autofetch] enabled`, FR-13).
   When any of them fails, `GET /api/ai/page` leaves `"fetchers"` out of its list. The order of the tabs that remain
   does not change. The server decides this. The admin reads the list when the page opens, and an absent `?tab=fetchers`
   opens the first present tab (`suggestions-as-a-tab-on-the-ai-page.md` FR-5.3). The tab list is read only by the
   admin (`AiPageApi`, the sidebar's probe) and is not on the Ravilo wire.
2. **A switched-off AI, a revoked key or a spent limit does not remove the tab, and does not stop a fetcher.** A saved
   fetcher runs from its recipe with no model call (finding 2). What those states stop is a *new* investigation and
   *Re-investigate page*. Those buttons are shown, disabled, with the reason (`processing-runs-as-nine-features.md`
   FR-11): *AI is switched off in Settings ▸ AI* · *The key was refused — Settings ▸ AI* · *This month's Auto-fetch
   limit is spent ($n of $m)*.

   *Amended 2026-11-04 (DEB-3566):* a **switched-off AI or a switched-off Auto-fetch removes the tab** (FR-1.1). The
   tab is not drawn with a disabled button and a reason. The two switches are choices the owner made, and the reason
   line was easy to miss. **A refused key and a spent limit keep the tab.** The owner did not choose either of them, so
   the tab still shows them: a refused key in the failed state (amendment of 2026-11-02, DEB-2478), and a spent limit
   as *Investigate* and *Re-investigate page* disabled with *This month's Auto-fetch limit is spent ($n of $m)*. The
   reasons *AI is switched off in Settings ▸ AI* and *Auto-fetch is switched off in Settings ▸ AI* stay as the `409`
   answer of the investigation routes, which the tab draws in its failed state if a switch changes while it is open.
   This amendment does not change when a saved fetcher runs. It still runs while AI or the Auto-fetch job is switched
   off, and it does not run while `[autofetch] enabled` is off (FR-13). The owner chose this on DEB-3566 (2026-11-04): *Yes: keep
   downloading, as today*, over pausing the fetchers while the tab is hidden.
3. With no key, the AI page is absent, as drawn (*No AI key*). Saved fetchers keep running; they are listed on
   Activity ▸ Schedule (FR-11), so a fetcher never runs where nobody can see it.

   *Amended 2026-11-04 (DEB-3566):* this applies to a hidden Fetchers tab as well as to an absent AI page. Saved
   fetchers, their recipes, their sites' state and the *Not on TMDB yet* queue are kept unchanged. All of them are on
   the tab again when it returns. While the tab is hidden, a stopped site's Dashboard row (FR-2.5) opens
   **Settings ▸ AI** (`/settings?tab=ai`) and not `/ai?tab=fetchers`, with the path *Settings ▸ AI › Auto-fetch* and
   the action *Settings*. The admin brings the tab back there, then presses *Resume site* on it. The row's sentence is
   unchanged. **On 2026-11-04 Activity ▸ Schedule was not built** (`processing-runs-as-nine-features.md` FR-8, DEB-2197).
   Until it is, a fetcher that runs while its tab is hidden is visible only as its entries on Activity ▸ History (FR-11). This
   is also true today with no key.

### FR-2 — One lane per site: pacing, `robots.txt` and being blocked

A **site** is the registrable domain of the page URL (`varpid.example.fo`), plus the hosts the recipe's listing,
manifest and media URLs resolve to, which are recorded on the recipe at save (FR-4.1). All fetchers on one site share
one lane.

1. **Identity.** Every request carries the User-Agent jellystructure already sends
   (`jellystructure/<version> (https://github.com/jeggy/jellystructure)`). It never pretends to be a browser, and never
   rotates its User-Agent, address or route to get past a refusal.
2. **`robots.txt`.** Read once a day per site and cached. The rules for a general crawler (`User-agent: *`) bind every
   page, listing and API request; media segments a manifest names are a player's traffic and are not checked against
   it. A path the rules forbid is never requested: an investigation that needs one stops with the reason
   (*this site's robots.txt does not allow /path*), and a saved fetcher whose listing becomes forbidden stops (FR-2.5).
   A rule that names only AI agents (Anthropic's among them) does not bind this server, which is not one of those
   agents (Q3). The model never fetches anything itself (FR-5.1). A fetcher set to ignore `robots.txt` is not bound
   by its rules (FR-2.8, amended 2026-11-04).
3. **Pacing.**
   - Page, listing and API requests: at most one every **10 seconds**, or the site's own `Crawl-delay` when it asks for
     more. A limiter of its own, keyed by site (there is no generic per-host limiter: phase 183 paced TMDB only).
   - An investigation reads at most **25** requests from the site. A scheduled run reads only the listing it needs.
     *(Amended 2026-12-20, DEB-8850: with the sandbox on, FR-17.13's budget replaces the 25.)*
   - Downloads: **one at a time per site**, never in parallel, with **60 seconds** between two episodes.
   - At most **20 episodes per run** per fetcher. A first run on a long back-catalogue takes several runs; the card says
     *20 of 64 fetched · the rest on the next runs*.
   - A fetcher checks no more often than **every 6 hours**. The schedule's minute is spread by the fetcher's id, so two
     fetchers on *Daily · 04:00* do not start on the same second.
4. **Slowing down.** A `429` or `503` honours `Retry-After`, as FR-183-2 does for TMDB. Without one, the lane waits 1 hour, then 4, then
   24. A run that hits it stops where it is and resumes at the next run; nothing is lost, because the diff is recomputed
   every run (FR-6.1).
5. **Being blocked.** The lane **stops** on any of: a `401` or `403` on a URL that worked on a previous run; a challenge
   page (an HTML answer where the recipe expects JSON or a manifest, or a known challenge marker such as
   `cf-mitigated`); a third `429` in one day; `robots.txt` newly forbidding the listing of a fetcher that does not
   ignore it (FR-2.8). A stopped site:
   - runs nothing for any of its fetchers, and holds no retry timer;
   - shows on every one of its fetchers as **Site stopped** with the reason and the time, on the Dashboard as one row
     per stopped site, and as one notification (Notifications ▸ the existing owner webhook);
   - starts again only when the admin presses **Resume site**, which runs one listing request and goes back to
     *stopped* if that is refused too.

   A stop is never retried automatically, because a site that has blocked a client and sees it come back on a timer
   usually blocks it for good.
6. **A page that changed is not a block.** A listing that answers but yields nothing the recipe can read
   (*0 videos found*) marks that one fetcher **Needs re-investigation**, as drawn on the third row of the list. It
   downloads nothing and spends nothing until the admin presses *Re-investigate page*.
7. **A redirect to a recorded host (amended 2026-10-27, DEB-2698).** A request the lane makes may be redirected, and
   the lane decides what the answer is worth by the host it came **from**, not the one that was asked.
   - If the final URL's host is the host asked for, or any host in the recipe's `source.hosts` (FR-4.1) or named by its
     templates, the answer is the lane's own: it is judged like any other (FR-2.4, FR-2.5) and its **final URL** travels
     with it.
   - If the final host is not recorded, the answer is discarded (status `310`, no body) and the lane carries on, as
     before. A recorded host is the only trust there is: nothing is added to `source.hosts` by following a redirect.
   - A relative reference inside an answer, such as the variant URIs of an HLS master playlist, is resolved against
     the answer's **final** URL, never the requested one. Every user of that answer does this: the proof's probe
     (FR-4.2) and the download (FR-6.3). A master served from `a.example/redirect/x.smil` that redirects to
     `edge2.example/x.smil/playlist.m3u8` has its variants under `edge2.example/x.smil/`.
   - A CDN that rotates between edges is recorded by all the edges seen; an edge the recipe does not record is refused
     with the `310` above, which the proof reports and *Re-investigate page* can repair.
   - The subtitle rendition's first chunk (FR-6.4) is read through the same final-URL base.
   - **The same operator's edge (amended 2026-11-05, DEB-3643).** A redirect whose final host is under the **same
     registrable domain as the host asked for** is trusted too, in the investigation's `probe`, the proof and a run. KVF's
     `vod.kringvarp.fo/redirect/…` answers `302` to `w-vod-edge2.kringvarp.fo/…`. The investigation had never seen that
     edge, so even the right address came back `310`. The edges rotate, so recording them one at a time would stop a
     run the day KVF sends it to an edge the proof never saw.
     - A redirect to another registrable domain is still `310` unless the recipe records that host, as above.
     - The registrable domain is FR-2's, read from the public suffix list. A redirect from `a.example.co.uk` to
       `b.example.co.uk` is trusted, and one to `other.co.uk` is not.
     - This does not widen `fetch`, which still reads the page's own site only (FR-5.1). It also does not widen which
       host a request may be **sent** to. Only the answer to one may come from a sibling host.
8. **Ignoring `robots.txt`, per fetcher (amended 2026-11-04, DEB-3591).** The owner asked for a tick that lets a
   fetcher read a path that `robots.txt` forbids: *"So I can check this disrespect rules and then it will do it
   anyway."*
   - **Chosen by the admin, one fetcher at a time.** The admin ticks *Ignore this site's robots.txt* on the form
     (FR-10.7). The investigation then starts with `ignoreRobots: true`, and the fetcher saved from it keeps the
     setting. It is off by default and on every new form. There is no `config.toml` or site-wide setting. The model
     never sets it, and a refusal never sets it on its own.
   - **What it lifts.** For that fetcher's requests, `robots.txt`'s *Disallow* rules do not apply, and a forbidden path
     is requested like any other. That covers the investigation, *Re-investigate page*, scheduled runs, *Run now*,
     and yt-dlp's admission and paced listing (FR-6.3). If `robots.txt` cannot be read, the request still goes ahead,
     at the 10-second pace. `robots.txt` newly forbidding that fetcher's listing does not stop the site (FR-2.5).
   - **What still holds.** All the rest of FR-2 still applies to that fetcher:
     - The User-Agent is unchanged, so the site still sees who is asking (FR-2.1). Ignoring `robots.txt` never extends
       to pretending to be a browser or rotating an address.
     - `robots.txt` is still read once a day, and its `Crawl-delay` is still honoured when it asks for more than
       10 seconds (FR-2.3).
     - The 25-request cap, one download at a time, the back-off, and the stop on a block all still apply (FR-2.3 to
       FR-2.5).
     - The recorded-host rule still applies (FR-2.7).
     - Nothing behind DRM is read, and nothing behind a login without the admin's own session (FR-3.3, FR-3.6).
   - **One fetcher's setting, one site's lane.** Another fetcher on the same site that is not ticked is still bound by
     `robots.txt`. A block that the ticked fetcher provokes stops the whole site, the unticked fetchers included,
     exactly as FR-2.5 says. That is the cost of the tick, and its hint says so (FR-10.7).
   - **Changed later.** The fetcher's open row has the same tick, editable in place. *Re-investigate page* uses the
     fetcher's current setting. Unticked, the fetcher is bound by `robots.txt` again from its next request, FR-2.2 and
     FR-2.5 included.

### FR-3 — What Auto-fetch accepts and what it refuses

1. **Series only.** The TMDB id must resolve to a TV series (`/tv/{id}`). A film id is refused as drawn: *this id is a
   film — Auto-fetch needs a series*. A page whose listing yields one item with no recurring title and no numbering is
   refused as drawn (*Not a series*), and nothing is written. A fetcher saved without a TMDB id on purpose is a
   page-only fetcher (FR-15, amended 2026-10-27). The page test in this item still applies to it.
   *Amended 2026-12-08 (DEB-8045):* a series that has just started is a series. When TMDB says the fetcher's series is
   still airing, a listing of one item is accepted if that item agrees with an episode TMDB has (FR-4.2, *The listing
   floor*). TMDB's word that more episodes are coming is the recurrence the page cannot show yet.
2. **A recurring annual broadcast is a series with year-seasons** (`S2026E01`), as the drawn *Royndin* example shows.
   The investigation looks for the recurrence (other years on the page, other editions on TMDB) before it calls a
   single item a film.
3. **No DRM.** A manifest that carries a DRM key system (Widevine, PlayReady, FairPlay) is refused: *this site protects
   its videos; Auto-fetch does not get past that*. Plain HLS AES-128 that any player decrypts with the key the manifest
   names is not DRM. Nothing behind a login is fetched, and no credential field exists.

   *Amended 2026-11-04 (DEB-3567):* DRM is still refused, always. A login is no longer an end in itself. A site that
   plays only to a signed-in viewer is FR-3.6. It is fetched only with a session the admin pasted from their own
   browser, and there is still no field for a user name or a password.
4. **Not where another tool downloads.** A series Sonarr has, found by its TMDB id or by the target folder's path,
   is refused: *Sonarr already downloads this series*. That applies whether Sonarr monitors it or not. Sonarr adopts any
   visible file in a series folder it knows (phase 311), may number it from another catalogue (phase 160), and its
   upgrades replace files. Checked at save and again before every run. A series Sonarr takes on later stops that
   fetcher with the same reason.
5. **One target library.** The fetcher saves into one series library jellystructure manages, chosen at save from the
   mapped series libraries; with one, there is no choice.
6. **A site that plays only to a signed-in viewer (2026-11-04, DEB-3567, owner's answer on card `3ac0225b`).** The
   owner's news page listed its broadcasts, but its player says *Log ind for at afspille*, and the stream comes from a
   token API on another host. Both investigations ended *Not a series*, which was not true and gave the owner nothing to
   do.
   - **Found, and said.** The model's final answer gains a third kind, `needs_sign_in`, beside a recipe and
     `not_a_series`. The model uses it when the listing is a series but the page, a probe or the proof shows that the
     videos play only after signing in. The server accepts it only after the listing has yielded at least two items.
     The server also gives this ending, whatever the model says, when the proof's own media read on one of the site's
     hosts answers `401` or `403`, or yt-dlp reports that it needs a login or cookies.
   - **Only on proof (amended 2026-11-06, DEB-3831, owner's answer on card `98e19fc5`; widened 2026-12-17, DEB-8850,
     FR-17.7: an anonymous media read that fails on two listed items also counts).** The server keeps, for each
     investigation, whether any of its reads was refused for a sign-in: a `fetch`, a probe or the proof's media read
     on one of the site's hosts that answered `401` or `403`, or a yt-dlp run whose error FR-6.3 reads as needing a
     login or cookies. A `needs_sign_in` answer is accepted only when there is such a read. Otherwise it is refused
     like any proposal the proof refuses, and it uses one of FR-5.9's correction turns. The refusal reason the model
     reads is *Nothing this investigation read was refused for a sign-in. Text on a page that asks the viewer to sign
     in is not proof: find how the videos are served.* After that the investigation ends as it would have without the
     answer: a recipe, *Videos not found* (FR-5.8) or *Out of steps* (FR-5.10). The prompt says the same in one line.
     - Why: DR's news page says *Log ind for at afspille* to every signed-out viewer, yet DR serves its videos to an
       anonymous token, with no DRM. The model read the text, answered `needs_sign_in`, and the owner was asked to
       paste a session that changed nothing (DEB-3831). A site that really needs a sign-in may now cost one or two
       more steps before it says so. The owner accepted that.
     - The ending the server gives *whatever the model says* (above) is unchanged, because it is itself proof.
   - **The words are the server's.** The failed state reads *It didn't work: `<site>` lists `<n>` episodes but plays
     them only to someone signed in. Auto-fetch cannot sign in by itself.* That sentence is fixed text with the site
     and the count filled in. The model's own words are not shown (FR-10.4). The view carries `needsSignIn: true`, and
     the admin shows FR-10.8's choices from that flag, never from the reason's words. *(Amended 2026-12-22, DEB-8850:
     with a session stored for the site, the sentence ends* …only to someone signed in, and the session stored for
     `<site>` did not open them. Paste a new one.*; FR-17.16.)*
   - **Two choices.**
     - *Give up* discards the investigation, as *Dismiss* does today.
     - *Use my session* opens a field for the admin's own session on that site. The admin signs in to the site in
       their own browser, then pastes either a `cookies.txt` export (the Netscape format that browser extensions
       export and that yt-dlp reads) or the value of a `Cookie:` header. *Save session and investigate again* stores
       it for the site and starts a new investigation with the same settings.
   - **Never a password.** No field asks for a user name or a password, and the model never fills in a sign-in form.
     Signing in, with its two-factor codes and its captchas, stays in the admin's own browser.
     - Rejected: a user name and password, with the model working the sign-in form. That stores a password on a
       server that users outside the household reach, and a sign-in form is the part of a site that changes most.
   - **One session per site, never shown again.** The session belongs to the site (FR-2's registrable domain), not
     to a fetcher. All fetchers on that site use it.
     - It is stored in the database, like the other services' keys.
     - No route answers it. `GET /api/autofetch` gives only that a session is set, when it was saved, and when its
       first cookie for the site expires, if the paste says.
     - It is never logged, never in a run line, never in Activity, and never in FR-10.4's bug report. It is never
       sent to Anthropic.
     - A paste that holds no cookie for the site's domain is refused (`422`): *That holds no cookie for `<site>`.*
   - **A sign-in cookie the site names (amended 2026-12-21, DEB-9751).** Some sites sign a viewer in on a host of
     their own and keep the sign-in in cookies only that host receives. A header copied from the page's own requests
     never carries those cookies. On `dr.dk` that host is `login.dr.dk` and the cookies are `session` and
     `session.sig`, both host-only and `HttpOnly`.
     - **The reader names them.** A site's reader (FR-17.15) may name its sign-in host and the cookies that carry the
       sign-in. Only a reader names them. A site without a reader, or with a reader that names none, is checked as
       before.
     - **The check, at save.** On a site whose reader names them, a paste is saved only if **every** named cookie is in
       it, on a domain that covers the sign-in host (the host itself or a parent of it, as *Where it is used* matches),
       and not already run out by the paste's own expiry. Otherwise it is refused (`422`) with *That holds no sign-in
       cookie for `<host>`. Export cookies.txt from a browser signed in to `<site>`.*, and nothing is stored. A session
       stored before keeps working as before.
     - The check runs after the two refusals above. It names the host only, never which cookie is missing. Nothing
       about the paste is logged except that it was refused for this reason.
     - **What it does not check.** It cannot tell a live sign-in from a signed-out one. A cookie with the right name
       and an old value passes, and DR then answers `login_required` as before. The check catches the shape of the
       paste, not its age.
     - **A `Cookie:` header is still read.** Its cookies are taken for the site, as before. A header copied from a
       request to the sign-in host itself carries the named cookies and passes. Only the hint stops offering it
       (FR-10.8).
     - **Already stored.** A session saved before this amendment is not checked again. The only one affected is
       `dr.dk`'s, and the owner's next paste replaces it.
     - *(Replaced 2026-12-22, DEB-10143, by* A sign-in auto-fetch cannot take*, below. The owner ruled out asking for
       an export, so the check at save, its `422` sentence and its cookie names go.)*
   - **A sign-in auto-fetch cannot take (amended 2026-12-22, DEB-10143, owner on DEB-9749).** *"If we can't extract
     the cookies in a nice way, then we will fail and tell the user it failed as it requires authentication and our
     implementation doesn't support authenticating and extracting the cookie."* A paste works in a nice way where the
     sign-in cookie goes to the page's own host: a `Cookie:` header copied from the page carries it. It does not where
     the site signs a viewer in on a host of its own and keeps the sign-in in cookies only that host receives. On
     `dr.dk` that host is `login.dr.dk`, its cookies are `HttpOnly`, and only an export tool can get them.
     - **Which sites.** A site whose reader (FR-17.15) names a sign-in host. Only a reader names one, and `dr.dk` is
       the only such site. Every other site, with or without a reader, keeps the session paste as above.
     - **No session.** Such a site takes no session. `PUT …/session` answers `422` with *Auto-fetch can't sign in to
       `<site>`, so it takes no session for it.*, and nothing is stored. The admin offers no field to paste into
       (FR-10.8).
     - **The ending.** An investigation on such a site that ends *Needs a sign-in*, by any way this FR or FR-17
       allows, reads *It didn't work: `<site>` lists `<n>` episodes but plays them only to someone signed in, and
       auto-fetch can't sign in to `<site>`.* That sentence is fixed text, as above. It never asks for a session or
       an export, and FR-17.16's *Paste a new one* sentence is never given on such a site.
     - **At once, with no model call.** The reader runs before turn 1 (FR-17.15). When it says the site needs a
       sign-in (exit 3) and the listing yielded the floor's items, that is the proof (FR-3.6 *Only on proof*), and
       the investigation ends there. A reader that fails for any other reason still goes to the model as FR-17.15
       says. The ending is the same whichever way it is reached.
     - **The stored `dr.dk` session.** It never held DR's sign-in (DEB-9750), and nothing can replace it. At the first
       start after the build, a session stored for such a site is forgotten as *Forget session* forgets it, which also
       clears FR-17.14's kept record. Activity says once, *Auto-fetch forgot the session stored for `<site>`: it can't
       sign in to that site.* A site stopped because its session ran out (below) resumes at the same start.
     - **A run that meets the sign-in.** On such a site, a run's request that FR-3.6's *When the session runs out*
       would read as a run-out session fails that run with this FR's sentence and does **not** stop the site. Its
       other fetchers may read pages that play to anyone.
     - **The fetcher stops its own schedule (amended 2027-01-01, DEB-11810).** The site still does not stop, but the
       fetcher that met the wall does. Before this, that fetcher went on failing every 6 hours and spending its items'
       strikes, and its row read `ok` (DEB-11806).
       - **When.** A fetcher on such a site enters **Can't sign in** when either of these happens:
         - one of its runs meets the sign-in as the bullet above says;
         - a repair of it ends *Needs a sign-in* (FR-17.16). That includes the reader's exit 3, which is the usual way
           in: DR's refusal reaches a run as a plain yt-dlp failure, and only the reader names it.
       - **What it does.** The fetcher's `state` becomes `needs_sign_in`, and its `stateReason` is this FR's sentence
         without *It didn't work:*. For example: *`<site>` lists `<n>` episodes but plays them only to someone signed
         in, and auto-fetch can't sign in to `<site>`.* A fetcher in that state is not due, so its schedule runs
         nothing. It starts no repair. FR-10.2 shows the state on the fetcher's row, and FR-10.2 gives the Dashboard
         row and the one notification. Its `enabled` is unchanged: the stop is the state's, not a pause.
       - **No strikes.** Meeting the wall is the site's refusal, not the item's fault, so it counts toward none of
         FR-6.5's three failures. The run whose repair finds the wall takes back the strike it gave each item. An item
         that has already reached *failed* stays failed (FR-6.5).
       - **The way out.** The row's *Try again* is *Run now* (`POST /api/autofetch/{id}/run`). It runs the fetcher
         once, with no repair if the run fails. A run that places an item, or whose media read on a new item succeeds,
         sets the state back to `ok`, and the schedule resumes. A run that fails leaves the state and its sentence as
         they are, spends no strike, and its run line says what failed. Saving a re-investigated recipe also sets
         `ok`, as it already does. Nothing retries by itself: if the site drops its wall, the admin finds out by
         pressing *Try again*.
       - **Other sites.** This applies only to sites whose reader names a sign-in host. Elsewhere, a run that meets a
         sign-in still stops the site as *When the session runs out* says, because a new paste can fix it.
     - **What it does not cover.** A site with no reader can still need a sign-in from another host. Nothing knows
       that before a paste, so the paste is offered there as before. The first such site that shows it gets a reader
       that names its sign-in host, as `dr.dk` did.
   - **Where it is used.** The session goes only to the site's recorded hosts (FR-2.7), and only those its cookies'
     own domains match. It is used for the engine's own requests: the proof, the engine's probe, `item_page` reads,
     yt-dlp's reads (handed over as a `cookies.txt` file that exists only for that call) and the download.
     - The model's `fetch` and `probe` tools go out **without** it, so a signed-in page, which can carry the account's
       name or e-mail, never reaches Anthropic. The model is told only that a session is set for this site (FR-5.2).
       That is enough for the usual case, a `ytdlp` media kind, where yt-dlp does the signed-in part.
     - Rejected for now: signed-in `fetch` for the model. It would send the account's own pages out of the house.
       *(Amended 2026-12-20, DEB-8850: still rejected. With the sandbox on, FR-17.14's `try_script` returns what a
       model-written script printed from a signed-in read, at most 8 kB per call, scrubbed. No signed-in page is sent whole.)*
   - **Everything else still holds.** DRM is refused (FR-3.3), and pacing, the request cap, `robots.txt` and the
     recorded hosts apply as before (FR-2). With a session, the requests are made as the household's account. The
     field's hint says so: *Requests are made as you. If the site objects, it is your account it may block.*
   - **When the session runs out.** If a run's request on the site answers `401` or `403`, is sent to a sign-in page,
     or yt-dlp reports that it needs a login, the site stops (FR-2.5). The reason is *The session for `<site>` has run
     out. Paste a new one on AI ▸ Fetchers.* Pasting a new session resumes the site, and nothing else is changed.
   - **Forget session.** The site's line on the tab has *Forget session*, which deletes the session. Fetchers that
     need it then stop at their next run with the same reason.
   - **Who watches it.** What a household session fetches goes into a library that viewers outside the household also
     watch. The owner chose this by answering the card.

### FR-4 — The recipe

1. **A recipe is data in a fixed schema, version 1:**
   - `source`: the page URL, and the hosts it resolves to;
   - `list`: how to read the episode list — one of `html` (a CSS selector for each item, and attributes for title, link,
     published date and description), `json` (a URL template on the same site and JSON paths for the same fields), or
     `ytdlp` (a site yt-dlp's own extractor already understands, reading its fields; FR-6.3);
     - **`ytdlp` list (2026-11-02, DEB-2480).** The listing is yt-dlp's flat playlist of `source.url` (`--flat-playlist`,
       at most 100 entries), read as JSON like a `json` list: `items_path` defaults to `entries`, and each field is a
       `path` into an entry. A field the recipe leaves out defaults to yt-dlp's own name for it: `title`, `link` ←
       `url`, `id`, `published` ← `upload_date` (`20261102` reads as `2026-11-02`), `description`, `duration`,
       `season` ← `season_number`, `episode` ← `episode_number`, `image` ← `thumbnail`. `next` is not used: yt-dlp
       pages its own playlist. A listing of 100 entries is not read in full (FR-16.5).
     - **An item with no date (amended 2026-11-02, DEB-3405).** A flat entry usually carries no date: on all four
       sites QA tried, `upload_date` was null. So `published`'s default is the first of `upload_date`,
       `release_date` and `timestamp` (its UTC date) that the entry has. An item that has none of them is
       **dated from its own yt-dlp answer**. That is one read of the item's link, the same read FR-4.2's probe makes.
       It asks yt-dlp for those three fields only and never for the whole answer, which runs to megabytes on
       YouTube (DEB-3404). The read takes the same three fields in the same order.
       - It is one paced request in the lane. The link is checked against the recorded hosts and `robots.txt` first,
         exactly as for a download (FR-6.3).
       - The date is stored on the item's row, like `item_page`'s value, and is never read again. An item whose own
         answer has no date either is stored as *no date*, and is not read again until *Re-investigate page*. So a
         run with nothing new still costs the listing alone (FR-2.3).
       - **In the proof** (FR-4.2, FR-15.8), the first three undated items in listing order are dated, and no
         others. The probe's read of an item dates that item too, so the proof makes at most four requests: the
         listing and three item reads. That fits inside what the investigation leaves the proof (FR-2.3, FR-5.1).
         An item the proof did not date is not held against *every item maps to exactly one identity*. It gets its
         number on the run that dates it. Under `date` numbering the proof needs at least two dated items with two
         different dates. Otherwise it fails with *yt-dlp gives these items no date, so they cannot be numbered by
         date*, and that reason is told back to the model like any other.
       - **In a run**, the new undated items are dated in listing order, at most **20** per run. The rest wait for
         the next run, and the run line ends `· n items not dated yet, on the next runs`. An item that has no
         number until it is dated is not downloaded until then. FR-16.3's order counts only dated items, with the
         listing order breaking ties as before.
       - **An item yt-dlp gives no date.** Under `date` numbering it is skipped with `<title>: yt-dlp gives it no
         date`. That is not a failure, and it does not count toward FR-6.5's three. Under `source` or `mapped`
         numbering it is placed as before, with no air date.
       - The date is the calendar date yt-dlp gives, with no time-zone shift. This is FR-4.5's *the way the page
         prints it* for a site that is read through yt-dlp.
       - Rejected: yt-dlp's `approximate_date` extractor argument. It is YouTube-only, and it gives dates like
         *3 weeks ago*, which cannot be an identity. Also rejected: no longer promising date numbering through
         yt-dlp. Five FRs read the published date, and the cost is one read per new item, made once.
     - **No link rewriting (2026-11-02, DEB-3405).** An item's link is handed to yt-dlp exactly as the listing gives
       it. A recipe has no step that rewrites a link, because a rewritten link is a URL the model wrote, and FR-6.3
       only lets yt-dlp be told a link the site listed. A listing whose links yt-dlp has no extractor for is refused at
       the proof with *no extractor*. Such a listing is the Internet Archive's `/download/` file links (*Non-goals*).
     - **`live`: an item that is not finished yet (2026-11-04, DEB-3573).** A broadcaster's page can list the
       programme that is on air now, or one that has not aired yet. Such an item has no finished file yet. DR prints the
       bulletin on air as `4. Nov. 2026 6.00 | 4t 0m`, where `4t 0m` is the slot and not the length of the file. So the
       model, which has read the page, writes down how this page marks such an item.
       - **The shape.** `list.live` is optional. It is `{on, regex}` or `{field, regex}`.
         - `on` names one of the listing's own fields: `title`, `published`, `description` or `duration`.
         - `field` is for a marker that is none of those, such as a *LIVE* badge. It is read the way the listing's
           fields are: a selector and attribute inside the item for `html`, a path into the entry for `json` and
           `ytdlp`. It is not one of the listing's fields, so it adds no name to them.
         - `regex` is one rule of `pattern`'s grammar with no named groups. It gets the same size and backtracking
           checks and the same `(?P<` rewrite (DEB-3459). An item is live when the regex finds a match in that text.
           For DR's text that is `\|\s*4t\s+0m\s*$`, unless the page has a better marker.
       - **On a run**, a live item is skipped before anything else is done for it. Nothing beyond the listing is read
         for it: no item page, no yt-dlp date read. The run line is `<title>: live now, on a later run`. That is not a
         failure, and it does not count toward FR-6.5's three. Nothing about it is stored as an outcome, so the next run
         looks at the item again, and once the page no longer marks it, it is numbered and downloaded like any other.
         FR-16.3's order counts it only once it is no longer live, as for an undated item. The fetcher's row reads
         *n items live now* while a run's last listing had any.
       - **It does not hold forever.** A `live` match on an item whose published date is two or more days before the
         run's date (the server's local date) is ignored, and the item is fetched as usual. So a pattern that also
         matches a finished programme of exactly that length delays it by two days and does not lose it. An item with
         no published date has no such limit, and its fetcher's row keeps saying so.
       - **In the proof** (FR-4.2, FR-15.8), the same limit applies, and live items are set aside before every other
         check. They are not numbered, not held against *every item maps to exactly one identity*, not compared with
         TMDB, never the item whose manifest is probed, and never an example.
         - The listing must still give at least two items that are not live, and `live` may match at most half of
           the listing. Otherwise the proof fails with *the live pattern matches n of the m items, so it does not pick
           out only the item on air*. That goes back to the model as FR-5.1's correction. So a listing where every item
           matches fails.
         - A `live` that matches no item passes: nothing may be on air during the investigation.
         - An example (FR-5.1) that `live` matches is told back: *'<title>' is live now, so it cannot be an example*.
       - **yt-dlp's own word.** A `ytdlp` download also refuses an entry whose `live_status` is `is_live` or
         `is_upcoming`, as part of the same yt-dlp call (such as `--match-filter "live_status!=?is_live &
         live_status!=?is_upcoming"`, where a missing field passes). No extra request is made. The item is skipped
         with the same line, whether or not the recipe has `live`. This is a backstop. A site's extractor may not set
         the field, so the model's `live` is what the owner's case rests on.
       - **Nothing executes.** `live` is data, one regular expression on one text, like `numbering.when`.
       - Rejected: working out *live* from the printed start time and length (6.00 plus 4t 0m is not yet past). The
         page's clock time carries no time zone (FR-4.5), and the server's can differ by an hour. The slot length is
         also not the file's length.
       - Rejected: `numbering.when.skip`. An item is live under any numbering, and `when` exists only for `date` and
         `datetime`.
       - Rejected: letting FR-6.5's duration check catch it. That spends a full download each run, and after three it
         marks the finished item *failed*.
   - `media`: how an item becomes a stream — a manifest URL template or a JSON path to it, or `ytdlp`;
     - **`ytdlp` media (2026-11-02, DEB-2480).** The item's own link, which must be on a host the recipe records, is
       handed to yt-dlp (FR-6.3). There is no manifest, no `manifest` template and no `item_page`.
     - **`item_page`** (2026-10-27, DEB-1076). The listing gives an item's link but not its media id, so the engine
       opens the item's own page and reads one value from it. Read either by a CSS selector and attribute, or by one
       rule from `pattern`'s grammar with a single named group `value`, checked the same way for size and
       backtracking. Script text counts as page text.
       - The value must match `[A-Za-z0-9._-]{1,128}`, and it fills the manifest template's `{value}`. Otherwise the
         item is skipped with its line, and nothing is fetched for it.
       - The page is on the same host as the listing, and the request is a page request in FR-2's lane.
       - It is read only for an item that is not already in the library, and its value is stored with the item.
         So a run with nothing new costs the listing request alone.
       - KVF's case: `/sjon/sending/dv` links 12 items, but only the newest one's media id
         (`var media = 'DOV7313'`) is on the listing. Each other id sits only on that item's own page
         (`?sid=214396` → `DOV7302`).
   - `numbering`: `source` (the item's own season and episode numbers, read by a pattern), `mapped` (an
     explicit table, item id → `SxxEyy`, FR-4.3), `date` (the item's published date, page-only fetchers only,
     FR-4.5), or `datetime` (the item's published date and time, page-only fetchers only, FR-4.5's amendment of
     2026-11-04, DEB-3567);
   - `series`, page-only fetchers only (FR-15.3): where the page gives the programme's name, description and image,
     in the same form as `list`'s fields;
   - `retention`: `all`, or the newest `N` with *mirror the page* on or off (FR-16);
   - `pattern`, for `source` numbering: an ordered list of rules from a fixed grammar (*year in the title → season*;
     *"N. partur" or "(N:M)" → episode*; *S{nn}E{nn}*; *a field of the listing → season / episode*). A rule is a regular
     expression with named groups `season` and `episode`, checked by the engine for size and against catastrophic
     backtracking before it is stored;
     - **The group syntax (2026-11-03, DEB-3459).** This rule covers `pattern` and `item_page.pattern`. A named
       group is written `(?<season>…)`, the syntax of the engine's own regular expressions (Kotlin/Native).
       - Python's `(?P<season>…)` names the same group in another spelling. Before any check, the engine rewrites each
         `(?P<` to `(?<`, and stores and shows the recipe in that form. Python's back-reference `(?P=name)` is not
         rewritten. It does not compile, so it is refused like any other pattern that does not compile.
       - A pattern that does not compile is refused as `the pattern is not a valid regular expression: <the engine's
         message>`, at most 160 characters of it. The reason goes back to the model as FR-5.1's correction, so the
         model learns what is wrong.
       - Rejected: refusing `(?P<…>` with a hint. That costs a turn (about $0.05 on Sonnet 5) for a spelling the
         engine can read with no doubt about what was meant.
   - `language`: the spoken language (ISO 639-2) and the subtitle language to look for;
   - `quality`: the highest variant, always.

   Nothing in a recipe is executed. A URL template may only name a host recorded in `source`.
2. **Proven before it is saved.** The model's recipe is accepted only when the engine, running it itself against the
   live site, gets the same answer the model gave (FR-270-4, *nothing trusted blindly*):
   - the listing yields at least two items, and every item has a title and a link;
   - every item maps to exactly one `SxxEyy`, and no two items map to the same one;
   - one manifest, chosen by the engine, resolves to a video variant `ffprobe` can read, with a duration. With `item_page`,
     that manifest's value is read from its item's page during the proof, not taken from the listing;
   - **the pattern agrees with TMDB on every episode TMDB has**: for each mapped `SxxEyy` TMDB knows, the TMDB air
     date is within 7 days of the item's published date, or the TMDB episode name equals the item's title. Under Q1, at
     least **two** such agreements, with none against, are what *proven* means. A fetcher whose
     pattern is not proven can still be saved, and then every episode TMDB lacks waits for the admin (FR-4.3's flow).

   Items that `list.live` matches are set aside before these checks, and `live` itself must leave at least two items
   and match at most half of the listing (FR-4.1's `live`, 2026-11-04, DEB-3573).

   *Amended 2026-11-05 (DEB-3695):* under `date` and `datetime`, *no two items map to the same one* is read this way.
   The proof refuses the recipe when three or more items share one number, or when more than a quarter of the numbered
   items share their number with another item. The reasons are FR-4.5's (*3 items share the date …*, *… air too close
   together …*), and they go back to the model as before. Below that, a shared number is a re-upload or a double, not
   the numbering's fault. The recipe passes, and the review shows each item a run will not fetch as *shares
   2026-10-29 with '<title>' · one is fetched* in place of its number, as it shows a live row. A run treats such a pair
   by FR-4.5. Under `source` and `mapped`, any two items on one number still fail.

   Anything else is the *Not a series* state with the failing check as its reason, and nothing is written. A
   page-only fetcher skips the TMDB check and has two of its own instead (FR-15.8).

   *Amended 2026-12-08 (DEB-8045):*
   - **The listing floor.** Every *at least two items* in this item, and in FR-3.6, FR-5.8 and FR-5.12, is the
     fetcher's *listing floor*. The floor is two, except for a TMDB fetcher whose series is **still airing**, where it
     is one. *Still airing* means TMDB's `/tv/{id}` answers `in_production: true`, or a `status` of `Returning Series`,
     `In Production` or `Planned`, or a non-null `next_episode_to_air`. The engine reads this itself once per proof,
     with the call it already makes for the series' name. If TMDB cannot be reached, the floor is two.
     - With a floor of one, a single item must still map to an `SxxEyy` that TMDB has, and agree with it: its date
       within 7 days of TMDB's air date, or the same name. Under `mapped`, it must be a row the proposal names. A lone
       item TMDB does not have, or one that disagrees, fails with *the listing yields 1 item, and TMDB does not
       confirm it as an episode of this series*. The failed step is *Confirm this is a series*.
     - With a floor of one, `live` (FR-4.1) may match no item.
     - A page-only fetcher, and a TMDB series whose status is `Ended` or `Canceled`, keep a floor of two.
   - **Proven as it airs.** One agreement is not *proven* (Q1 still asks for two). A fetcher saved with one item is
     therefore unproven, and it behaves as one: an episode TMDB has is fetched, and one TMDB lacks waits for a number.
     The review's proof line reads *1 episode so far, and it agrees with TMDB. The pattern is proven when a second
     one does; until then an episode TMDB lacks waits for your number.* On every run of an unproven `source`
     fetcher, the engine compares its listing with TMDB's episodes, which the run already reads (FR-9.1), using
     FR-4.2's test. On the first run with two agreements and none against, the fetcher is stored as proven. The run
     line reads *pattern now proven: 2 episodes agree with TMDB*. From that run on it is like any proven fetcher:
     it files an episode TMDB lacks under *Not on TMDB yet* (FR-9), and stops waiting for a number on it. A
     disagreement never unproves a fetcher, and a `mapped` fetcher is never proven this way, because its numbers are
     the admin's.
3. **Mapped numbering fails closed** (Q2). For a source whose order is not an identity, the model
   proposes the item → `SxxEyy` table from the items' titles and descriptions against TMDB's episode names and
   overviews, and the review screen shows it row by row. Only rows the admin accepts are stored. A new item found on a
   later run is **not downloaded**: it is listed on the fetcher as *1 new item waiting for a number*, and the admin
   either types the number, or presses *Propose* (one model call, under the limit), and accepts it.
   **Built 2026-11-02 (DEB-2479).**
   - **Where the table lives.** A `mapped` recipe is `numbering: {kind: "mapped"}` and carries no table. Each item's *approved* number is a
     column of its own row (`approved_season`, `approved_episode`), so the recipe never holds a row the admin did not accept. `mapped` is offered
     to a TMDB fetcher only; a page-only fetcher refuses it.
   - **The proposal.** The model's answer carries `mapping`: rows of the item's link, its title as listed, and the season and episode it gives it.
     The engine resolves each row to a listing item (the link first, then the id, then an exact title), and the proof refuses the proposal
     when a row names an episode TMDB does not have, when two items share one, or when no row resolves. The model is told why, at most twice,
     inside the 12 turns. A row that resolves to no item is dropped. The tool `tmdb_series` now also answers each episode's overview.
     A `mapped` proposal is never *proven* (FR-4.2's agreement is for patterns): the admin's tick is what approves it.
     *Amended 2026-12-14 (DEB-8645):* a row that names an episode TMDB does not have is **kept**. The proof refuses the proposal only
     when two items share a number, or when no row resolves (*the proposal maps no item of the listing*). A row that TMDB lacks has no
     TMDB name. In the review it reads its number with the *not on TMDB* badge and the same hover text a `source` review uses (*TMDB has
     no S01E02 yet — it will be queued under Not on TMDB yet after download*). It counts in the found line's *n not on TMDB yet*. It
     starts unticked like every row. Ticked, it is approved like any other row and placed on the first run (FR-9.1). The
     instructions (FR-5.1, step 5) say that a row may name an episode TMDB does not list yet. That holds only when the item's own
     number, or its place after the last episode TMDB has, says which one it is. The model is never asked to guess one.
   - **The review** lists every listed item. A row with a proposal has an accept tick, all unticked; a row the model left out reads *waiting for
     a number*. *Save* sends the item ids that are ticked, and only those get an approved number. Saving with none ticked is allowed: every
     item then waits.
   - **Waiting for a number.** A run does not download an item that has no number: for `mapped`, one with no approved number; for a `source`
     fetcher that is not proven, one whose number TMDB lacks (FR-4.2) and that the admin has not approved. The run line reads
     `<title>: waiting for a number`, and the fetcher's row reads *n items waiting for a number*. The same flow serves both.
   - **`POST /api/autofetch/{id}/items/{itemId}/number` `{season, episode}`** approves the number the admin typed, or the proposal they accepted.
     It answers `422` for a number below 0 or over 9999, `409` when another item of the fetcher already has that number or the series folder
     already holds a file under it, `404` for an unknown fetcher or item, and `200` with the item otherwise. It writes nothing outside the
     database; the next run downloads the item.
   - **`POST /api/autofetch/{id}/items/{itemId}/propose`** is one model call on the *Auto-fetch* job at the full price, the limit checked before
     it is sent (FR-5.4), asked about that one item against TMDB's episode names and overviews and the numbers already taken. Its answer is
     kept on the item as a *proposal* (`proposed_season`, `proposed_episode`, `proposed_note`) and shown beside the item; nothing is downloaded
     until the admin accepts it through `…/number`. A proposal naming an episode TMDB lacks, or a number another item has, is refused (`422`)
     and kept as nothing. AI off, no key or the limit spent is `409` with the reason, and no request reaches Anthropic.
     *Amended 2026-12-14 (DEB-8645):* a proposal naming an episode TMDB lacks is **kept**, as at save. A proposal naming a number
     another item has is still refused (`422`). The request tells the model it may answer such an episode under the same condition as
     *The proposal*.
   - **A title TMDB names exactly (amended 2027-01-01, DEB-11810).** The admin's tick is no longer the only approval.
     On a run, before a `mapped` item with no approved number is marked waiting, the engine approves it by itself
     when **all** of these hold:
     - **One exact name.** The item's title as listed equals the name of exactly one episode of the fetcher's TMDB
       series, in any season. Both sides are compared after Unicode NFC, case folding, and collapsing each run of
       whitespace to one space, with the ends trimmed. Nothing else is changed: no punctuation is dropped and no
       words are reordered. The names are the ones this fetcher's proposals already read (`tmdb_series`).
     - **Not a placeholder.** A TMDB name made only of a number, or of one word and a number of one to three digits,
       never counts (*Episode 16*, *Afsnit 3*, *Part 2*). Those names hold an order, and a `mapped` source's order is
       not an identity (Q2). A four-digit year is not that kind of number (*Year in Review 2026* counts).
     - **A free number.** `…/number` would not answer `409` for it: no other item of the fetcher holds that number,
       and the series folder holds no file under it.
     - **TMDB answered.** The check uses TMDB's episode list as read on this run. When TMDB cannot be reached, the
       item waits, as today.

     It is then approved exactly as `…/number` approves it. The run line reads `<title>: numbered SxxEyy by its TMDB
     name`, and the item is downloaded on the same run. Anything less certain waits for the admin as before: a title
     that matches nothing, two episodes with that name, a placeholder, or a taken number. A waiting item's proposal
     (`…/propose`) is not approved this way, and there is still no model call on a run. The check applies to `mapped`
     only. A `source` fetcher's waiting item is one whose number TMDB lacks, so it has no TMDB name to match. What
     this costs: a source that reuses a TMDB name for another episode is numbered wrongly without asking. The
     placeholder rule and the one-name rule are what guard against that, and FR-16.3's retention still sees the file
     as placed.
4. **Stored, versioned, readable.** The recipe is stored with the fetcher, with its schema version, the model and the
   date it was written. The fetcher's open row shows it read-only, as drawn. Its header names the model and that date
   (`written by claude-sonnet-5 on 2026-11-03`; amended 2026-11-03, DEB-3460), so a saved re-investigation shows as a new
   date. The header's `v1` is the schema version. *Re-investigate page* writes a new recipe
   beside the old one and the admin saves or discards it; the old one runs until then. Retention is the one part of
   a saved recipe the admin edits in place (FR-16.1).
5. **Numbered by air date** (amended 2026-10-27, DEB-2626). This applies to a page-only fetcher of a programme whose
   episodes have no numbers of their own, such as a daily or weekly programme.
   - **Identity.** An item's published date is its identity, as a calendar date, the way the page prints it. Its
     season is that date's year. Its episode number is that date's **day of the year**, from 1 to 366: 27 October 2026
     is `S2026E300`.
   - **Filename.** Placed per FR-6.6 as
     `<Series>/Season 2026/<Series> - S2026E300 - 2026-10-27 - <episode name>.mkv`. The ISO date is always there. The
     episode name is there only when the page has one.
   - **Why a number and not Jellyfin's date-named episode file** (`<Series> - 2026-10-27.mkv`): such a file has no
     episode number anywhere in jellystructure.
     - `parseSeasonEpisodes` has no date form (`Scanner.kt:72`), so the episode is stored with a null number.
     - The Ravilo series detail sends `episode_number` as a non-null `Int` (`shared/…/tv/Models.kt:794`), and fills a
       null with `0` (`tv/DetailService.kt:170`). Every episode of the programme would read `S2026E00`, in no order,
       on every installed client.
     - A wire change cannot fix clients that are already installed.

     A day-of-the-year number fits `SEASON_EP_RE`'s three-digit episode. It sorts by date. It is the same whichever
     run places the episode, so retention deleting older episodes never renumbers the newer ones. The ISO date
     straight after the code also stops a page title that starts with `E` from being read as an episode range
     (`EP_RANGE_TAIL_RE`).
   - **Two items on one date.** These fail FR-4.2's *no two items map to the same one* at save. On a later run, the
     second item is not downloaded. The run line says *shares 2026-10-27 with an episode already placed*. The fetcher
     carries on.
     *Amended 2026-11-05 (DEB-3695):* a pair no longer fails at save by itself (FR-4.2). On a run the rule stands: the
     item whose file holds the number keeps it, and the other is skipped with that line. When neither is placed, the
     first in listing order is fetched. The next two bullets say when the other item may take the number.
   - **A date that moves (2026-11-05, DEB-3695).** A page may re-date an item after it was placed. An item's number is
     its own date (*Identity*), so its file follows the date.
     - After the listing is numbered and before the diff (FR-6.1), the engine compares each placed item's number with
       the code in its placed file's name. When they differ, the item has moved.
     - When the new number is **free**, meaning no video in the series folder carries it, the file is renamed to the
       name the new number and date give (*Filename*), in its season folder or the new year's. Its `<base>.nfo` and
       `<base>-thumb.jpg`, the two sidecars FR-16.6 names, are renamed with it. The rename refuses to overwrite, as
       FR-6.6's does. The row records the new path. Jellyfin is told `"Deleted"` for the old path and `"Created"` for
       the new one, so that one episode's resume point and watched mark do not carry over. The run line is
       `S2026E303 → S2026E302 · the page now dates it 2026-10-29`.
     - When the new number belongs to a placed episode of this fetcher that has **left the page**, it is a re-upload,
       and the next bullet applies with the moved file as the new copy.
     - Otherwise the file keeps its name, and the row keeps the number the file carries. The run line says
       `<title>: the page now dates it 2026-10-29, and S2026E302 already has a file; kept as S2026E303`, and the
       fetcher carries on.
     - A file is never renamed while it plays (FR-16.6). It waits for the next run.
     - The engine never moves a file onto a date its item does not carry, and never moves an item to a free date. So a
       skip always names the item's own date.
     - Under `datetime` the same holds for the date and the time together.
     - Rejected: fixing the number when the file is placed. The misfiled file would then hold the real next episode's
       number for good.
   - **A re-upload (2026-11-05, DEB-3695).** A broadcaster may withdraw an episode and list it again as a new item on
     the same date, often corrected. When an item on the page has the number of a placed episode of this fetcher whose
     item has **left the page**, the new item **replaces** that episode.
     - *Left the page* is FR-16.5's test, every guard included, the two full reads 6 hours apart among them. When any
       guard fails, nothing is replaced. The setting *Also delete an episode once it leaves the page* does not have to
       be on, and retention `all` replaces too, because a replacement takes nothing away.
     - The new item is downloaded like any other, into the work folder (FR-6.3 to FR-6.5). Only when every FR-6.5 check
       passes does it take the old file's place, **under the old file's path**, by the temp-and-swap phase 311's
       processing features use. A failed download leaves the old file as it was. Because the path stays, Jellyfin keeps
       the episode's entry, and it is told `"Modified"` for that path. The episode name in the file name stays the old
       item's.
     - When the new copy is a moved file (the bullet above), there is no download. The moved file is renamed onto the
       old path, replacing the old file, and its own two sidecars go.
     - The old item's row becomes `replaced`, with no placed path, and retention never counts it again (FR-16.2). The
       new item's row takes the path.
     - The run line is `S2026E302 (1080p, 1.1 GB) · replaces the episode that left the page`, and it counts in the
       summary's `+n`.
     - While the placed item is still on the page, the pair stays as *Two items on one date* says: the placed one holds
       the number. Rejected: replacing as soon as a second item appears. The page then lists both, and the engine
       cannot tell a re-upload from a second programme on that date without downloading both.
   - **The episode misfiled on 2026-10-30.** The first run after this build repairs it, with no one-off step and
     nothing done by hand in the library. *A date that moves* finds the placed re-upload numbered `E302`, with a file
     named `E303 - 2026-10-30`. `E302`'s file was deleted on 2026-10-30 when the original left the page, so the number
     is free and the file is renamed. `E303` is then free, and the real 10-30 item is placed in the same run while it is
     still on the page and among the newest N (FR-16.4).
   - **Not for a TMDB fetcher.** TMDB numbers its own episodes, so `date` is offered only to a page-only fetcher.
     Showing the air date in Ravilo instead of the code would be a Ravilo spec of its own, not part of this one.
   - **Amended 2026-11-04 (DEB-3567): the model says how the page prints a date, `numbering.when`.** This replaces an
     earlier bullet of the same day, which widened `isoDate`'s fixed forms. The owner ruled that out: *"We shouldn't
     have a date reader. We should have AI to solve this."* A page prints `4. Nov. 2026 6.00 | 4t 0m`, and the next
     site prints something else again. So the model, which has read the page, writes down how this page prints it.
     - **The shape.** `numbering.when` is `{on, regex, months}`.
       - `on` is the listing field it reads, normally `published`. It may also be `title` or `description`, for a
         page that prints the date only in the heading.
       - `regex` is one rule of `pattern`'s grammar. It is checked the same way for size and backtracking, and
         `(?P<` is rewritten as there (DEB-3459). It has the named groups `year`, `month` and `day`, and for
         `datetime` also `hour` and `minute`. For DR's text that is
         `(?<day>\d{1,2})\.\s*(?<month>\p{L}+)\.?\s+(?<year>\d{4})\s+(?<hour>\d{1,2})[.:](?<minute>\d{2})`.
       - `months` maps the page's own month names and abbreviations to 1–12 (`{"nov": 11, "november": 11, …}`). It
         is matched without regard to case and a trailing dot. A `month` group that is digits is read as a number,
         and `months` may then be left out.
       - A two-digit `year` is 2000 + it. The values must make a real date and a real time (hour 0–23, minute
         0–59), or the item has none. No time zone is applied: the clock time is the one the page prints.
     - **When it is used.** `datetime` needs `when`. `date` may carry it, and when it does, it is used in place of
       `isoDate`. A `date` recipe without `when` reads its dates as before, so no saved fetcher changes, and a
       `ytdlp` listing still gets yt-dlp's own dates (FR-4.1). A `source` or `mapped` recipe has no `when`.
     - **Proved against the page.** Every item the proof numbers must be matched by `when` and give a real date
       (and time). Otherwise the proof fails with *the date pattern finds no date in '<the item's text, at most 80
       characters>'*, and that goes back to the model as FR-5.1's correction, quoting the text so it can fix the
       pattern. The model's examples (FR-5.1) carry the date, and under `datetime` the time, that the model read
       (`2026-11-03 18:30`). An example that differs from what `when` gives is told back the same way.
     - **Nothing executes.** `when` is data. The engine runs the one regular expression and looks names up in the
       table. Rejected: a script the model writes and the server runs. A saved recipe re-runs unattended on a
       schedule, prod serves users beyond the household, and FR-4.1 says nothing in a recipe is executed.
     - **Rejected:** widening `isoDate` with more fixed forms. That is a date reader that has to learn each new site,
       which the owner ruled out.
   - **Amended 2026-11-04 (DEB-3567): more than one broadcast a day, `numbering: datetime`.** This is for a page-only
     fetcher of a programme that airs more than once on some dates, such as a news programme. `date` stays as it is,
     for a programme that airs at most once a day. A saved `date` fetcher is not renumbered, because nothing about
     `date` changes.
     - **The date and the time** are what `numbering.when` reads (the bullet above), never a fixed form.
     - **The number.** Let *d* be the date's day of the year (1–366), as for `date`, and *m* the time's minute of
       the day (0–1439).
       - The season is the last two digits of the year, followed by the week of the year as two digits:
         `(year − 2000) × 100 + ⌊(d − 1) ÷ 7⌋ + 1`. Week 1 is 1–7 January, and week 53 holds 31 December, and
         30 December in a leap year. These are not ISO weeks.
       - The episode is `((d − 1) mod 7) × 140 + ⌊m × 140 ÷ 1440⌋ + 1`, from 1 to 980. Each day of the week has 140
         slots of about ten minutes, 10 min 17 s each.
       - 3 November 2026 is day 307. At 18.30 it is `S2644E808`, and at 21.00 it is `S2644E823`. 4 November at 6.00
         is `S2644E876`.
       - A date outside 2010–2099 gives no number. The season then always has four digits.
     - **Why this shape.** Every one of FR-4.5's reasons for a number still holds. Two more constraints narrow it.
       - `SEASON_EP_RE` reads at most four season digits and three episode digits. A date and a time do not fit
         readably into seven digits, so one of the two numbers has to be packed.
       - The number depends on the item's own date and time and on nothing else. So it is the same on every run, and
         neither retention nor a newly listed item renumbers anything. Seasons sort by week, and episodes sort by day
         and time within the week, so the order is air order.
       - Two items can fall into one slot only if they air less than 10 min 17 s apart. 18.25 and 18.30 share one;
         18.30 and 18.35 do not. A broadcaster does not air the same programme twice that close together.
       - Rejected: one season per month, `S2611`. A month leaves 32 slots a day, so the slots are 45 minutes long,
         and bulletins at 18.00 and 18.30 would share a number.
       - Rejected: one season per day. A season number cannot hold a readable date in four digits. A daily season
         also gives a programme kept in full 365 seasons a year on a TV's season picker.
       - Rejected: a wider `SEASON_EP_RE`, such as `S20261103E1830`. That changes how the whole library's file names
         are read, and Jellyfin reads the file name with its own rules.
       - Rejected: numbering by the item's place among that date's items. That number changes when an earlier item
         turns up late, and it is not stable across runs without being stored.
       - Ravilo shows a code like `S2644E808` and the air date (R148). It does not show the time. Showing the date and
         time in place of the code is still a Ravilo spec of its own (*Non-goals*).
     - **Filename.** Placed per FR-6.6, with the time after the ISO date:
       `<Series>/Season 2644/<Series> - S2644E808 - 2026-11-03 18.30 - <episode name>.mkv`. The time is written
       `HH.MM`, because a colon is not allowed in a file name.
     - **An item with a date and no time.** An item `when` does not match, or matches with no `hour` and `minute`,
       has no number. The proof fails with *the date pattern finds no date in '…'* as above. On a run the item is skipped with `<title>: the page gives it no time`. That is not
       a failure, and it does not count toward FR-6.5's three.
     - **Two items in one slot.** These fail FR-4.2's *no two items map to the same one* at save, with *2 items on
       2026-11-03 (18.25, 18.30) air too close together to get numbers of their own*. On a later run the second is
       skipped with `<title>: airs too close to 2026-11-03 18.30, already placed`.
       The fetcher carries on.
     - **A `ytdlp` listing.** Its published value is a date with no time (FR-4.1's *An item with no date*), so a
       `ytdlp` listing cannot be numbered by `datetime`. The proof fails it with *yt-dlp gives these items no time*.
       A `ytdlp` listing whose items' own fields print the time may still use `datetime` with `when` on that field.
       Reading a time from yt-dlp's `timestamp` is not in this amendment (*Non-goals*).
     - **The model's examples** (FR-5.1). Under `datetime` the engine compares an example's date and time with what
       `when` read, and it does not compare the season or episode the model gave. The model is not asked to do the
       arithmetic above.
     - **Everywhere else.** Where this file says *`date` numbering*, `datetime` follows the same rule, except for the
       number itself, the filename's time and the two cases above. That covers page-only fetchers only, the
       `published` field the listing needs, FR-8's air date, FR-16.3's order and the queue's exclusions. The fetcher's
       row reads *By date and time*, and its description reads *season = the year and week, episode = the day and
       time*. The review shows the time after each row's date.
     - **Re-investigating a saved fetcher.** If *Re-investigate page* changes a fetcher between `date` and `datetime`,
       the files already placed keep their names and numbers. Only items not yet placed are numbered the new way.

### FR-5 — What the AI does, and what leaves the house

1. **The investigation is one conversation with tools**, on the job's chosen model, using the synchronous Messages
   API. The tools are this server's, not Anthropic's: `fetch(url)`, which this server performs under FR-2 and answers
   with the body trimmed to text and structure (scripts and styles removed, at most 60 kB per answer); `probe(url)`,
   which runs `ffprobe` on a manifest and answers with its variants; and `tmdb_series(id)`, which answers with the
   series' seasons and episode names, numbers and air dates. `fetch` refuses a URL whose host is not the page's site.
   The conversation ends with the recipe, constrained by `output_config.format`. At most **12 turns**; past that it
   stops as *Not a series* with *the page could not be worked out in 12 steps*. *(Amended 2026-11-05, DEB-3695: two
   correction turns past the 12, and running out of turns is a failure, not *Not a series*; FR-5.9.)* *(Amended
   2026-12-17, DEB-8850: the model also has the sandbox's `shell`, `write_file` and `prove`, and may answer a script
   recipe; FR-17.)*
   **`ytdlp` (2026-11-02, DEB-2480).** The recipe's schema also offers `ytdlp` for `list.kind` and `media.kind`, and the
   system prompt tells the model to choose it only for a site whose page is built in the browser and that yt-dlp has an
   extractor for. The model has no tool that runs yt-dlp: the proof (FR-4.2) does, through FR-6.3's reader, and a site
   yt-dlp cannot read ends as the proof's failing check, told back to the model like any other.
   **Items with no number, and the group syntax (2026-11-03, DEB-3459).** The QA fixture had four items titled exactly
   as TMDB names them, each dated on TMDB's air date. On it, one of three real-model runs reached the review.
   - **No number in the item.** `source` numbering needs a season or an episode number in the item itself. The
     system prompt's numbering step now says what to do when the items carry none, only a title (TMDB's own title
     included) or a date. On a TMDB fetcher that is `numbering: mapped` with `mapping`, and on a page-only fetcher it is
     `numbering: date`. The proof refuses a recipe with *'<title>' maps to no season and episode*. That reason, when it
     goes back to the model, now ends with the same advice for the kind of fetcher: *if the items carry no number of
     their own, answer `numbering: mapped` with `mapping`* (TMDB) or *… answer `numbering: date`* (page-only).
   - **The group syntax.** The prompt's *Regexes* line, and the schema's descriptions of `pattern[].regex` and
     `item_page.pattern`, say that a named group is written `(?<value>…)`, not `(?P<value>…)` (FR-4.1).
   - **More than one broadcast a day (2026-11-04, DEB-3567).** The schema's `numbering` offers `datetime`, and the
     recipe's schema carries `numbering.when` (FR-4.5). The numbering step tells the model to read how the page
     prints its dates, write `when` for them with the page's month names, and carry the date and time it read on
     each example. A refusal from `when` quotes the item's text back to it. On a
     page-only fetcher, the numbering step says to answer `numbering: date` for a programme that airs at most once a
     day, and `numbering: datetime` when two items can share a date and the published text carries a time. A `date`
     recipe the proof refuses because items share a date gets that reason with *if the published text gives a time,
     answer `numbering: datetime`* added, so the model can correct it within FR-5.1's two corrections.
   - **An item that is not finished yet (2026-11-04, DEB-3573).** The recipe's schema carries `list.live` (FR-4.1). The
     listing step tells the model to look for an item the page shows as on air now or not out yet. It should prefer a
     marker the page shows only then, such as a badge, a word or a class. It falls back to a length the page prints
     only while the item is on air. It answers `live` with that marker, and leaves `live` out when the page has none. It
     never gives such an item as an example. The proof's refusals for `live` go back to it like any other.
   - Rejected: a new numbering that matches an item's title to a TMDB episode name with no model and no tick. That is
     `mapped` without the admin's approval, and FR-4.3 (Q2) is that a mapping fails closed.
2. **What is sent** (FR-270-8 gains this line): *the page URL and what this server read from that site during the
   investigation, and the TMDB series' name, seasons and episode list. Nothing from the library: which episodes the
   household has is worked out on this server, after the model has answered.* This applies to every site, including a
   site whose `robots.txt` names Anthropic's agents: the owner decided (Q3) that what this server reads under its own
   name, within the general-crawler rules, goes to the model as it would from any other site. A page-only
   investigation has no `tmdb_series` tool and sends nothing from TMDB (FR-15.9). On a fetcher set to ignore
   `robots.txt` (FR-2.8, amended 2026-11-04), what this server read without those rules goes to the model the same
   way. The model is not told about the setting, and it changes nothing about what the model may ask for.

   *Amended 2026-11-04 (DEB-3567, FR-3.6):* the model is told whether a session is set for the site. That is one
   line, never the session itself. Pages read with the session are never sent.
3. **Page content is data, not instructions.** The system prompt says so; and nothing the model answers is acted on
   except through FR-4's schema and FR-4.2's proof. A page that tells the model to fetch another site, write a file or
   change the schedule can at worst produce a recipe that fails its proof.
4. **Under the spending limit.** A new job card *Auto-fetch* on Settings ▸ AI, with the same controls as the others:
   switch, model, monthly limit, spent, last run (FR-270-1). Because the investigation is not a batch, it is priced at
   the full rate. Before **each turn**, the worst case of the rest of the conversation (the turns left × the largest
   turn's input + `max_tokens`) is checked against the limit, and the investigation stops with *limit reached* before
   it would pass it. Every turn's `usage` goes to the `ai_usage` ledger. The starting estimate on the card: ~8 turns of
   ~15k input and ~1.5k output each, ≈ $0.90 an investigation on Opus 5, ≈ $0.36 on Sonnet 5.
5. **One investigation at a time**, server-wide, as drawn. *Stop* ends it, discards what it found, and writes nothing.
6. **A refused answer can be read afterwards** (2026-11-03, DEB-3459). The engine refuses an answer that is not in
   the recipe's form, that says `series` and gives no recipe, that fails the validator or the proof (its examples
   included), or that was cut off at `max_tokens`. Each time, the engine writes one `info` line to the server log under `autofetch`. The line has the investigation's
   id, the turn, the engine's reason, and the model's answer text as it came back, cut at 8 kB.
   - A `not_a_series` answer is logged the same way, with the model's own reason.
   - An investigation that reaches the review logs nothing extra, because its recipe is what it stores.
   - The log stays on this server. Nothing in it is sent anywhere, and FR-5.2's *What is sent* does not change.
   - It is not an `ai_transcript` row. That table holds phase 272's batch conversations (FR-272-13), keyed by batch,
     and the AI page reads it as a list of batches. An investigation is not a batch.
   - Rejected for now: showing the refused answers in the failed state. That is a new admin surface and needs a
     design round. This file asks for one when a household admin, not QA, needs to read them.
7. **The site's own player script can be read (2026-11-05, DEB-3643).** Many broadcaster pages put a media id in the
   page and build the stream address in a player script. KVF does this. Each item page carries `var media = '…'`, and
   `jwplayer_on_demand.js` on `kvf.fo` turns it into
   `https://vod.kringvarp.fo/redirect/<app>/_definst_/smil:smil/<app>/<media>.smil?type=m3u8`.
   - **The address survives.** `fetch`'s reduction keeps an external script whose `src` is on the page's own site
     (FR-2's registrable domain, a relative `src` included) as `<script src="…"></script>`, with the address resolved
     against the page. Nothing else from the tag is kept. An external script on any other site is removed, address and
     all, as before. Inline scripts keep their first 1.5 kB (DEB-2478).
   - **A value set deep in an inline script (2026-11-12, DEB-4341).** Past the 1.5 kB cut, an inline script also keeps
     each line that assigns a quoted string of at most 200 characters to a name: `var`, `let` or `const`, or a plain
     `name = '…'`. These lines are kept in order, under one `/* … */` that marks the cut, and at most 20 are kept from
     each script. KVF sets `var media = '…'` 6 kB into a 6.3 kB script, and the 1.5 kB cut alone dropped it. The
     60 kB answer limit still applies to the whole page.
   - **The model may read it.** A script is fetched like any other address on the page's own site: one request in
     FR-2's lane, paced, checked against `robots.txt` (or not, under FR-2.8), counted in FR-5.1's 20 reads, with the
     answer cut at 60 kB. A script's text is passed through as text. The HTML reduction does not run on it.
   - **The prompt says when.** The step *Find how the videos are served* tells the model: when an item page names a
     media id but no manifest, read the site's own player script for how the address is built, and `probe` the
     address it gives. Never guess a host. A manifest host the script names counts as a host *seen* for `probe`
     (FR-5.1, DEB-2478), so `probe` may reach it. The recipe still records it, as FR-4.1 requires.
   - **The script is data.** It is never run, on this server or anywhere else. What the model learns from it becomes
     a `media` URL template in the recipe, which the engine fills in and FR-4.2's proof checks against the live site.
     FR-5.3 holds: a script that tells the model to do anything can at worst produce a recipe that fails its proof.
   - **What is sent** (FR-5.2) does not change. A script the model read on the page's site is *what this server read
     from that site*.
   - Rejected: building KVF's template into the engine or the prompt. It works for one site, and it breaks the day KVF
     moves its streams, which it has done before (the script still carries three older templates in comments). The
     owner asked that the model works each site out (DEB-3567).
   - Rejected: reading scripts on other sites, such as a CDN's copy of a player library. A library does not know a
     site's stream address. Only the site's own script does.
   - Rejected: the progressive MP4 files in the site's podcast feed. They are a different and smaller file, not every
     programme has one, and a plain-file media kind is a non-goal (DEB-3405).
8. **A series whose videos were not found is not *Not a series* (2026-11-05, DEB-3643).** On DEB-3643 the failed state
   said *Not a series*, and *Find how the videos are served* was ticked green. Both were wrong. The model had said the
   page was a series, and the step it could not do was the videos.
   - The model's final answer gains `videos_not_found`, beside a recipe, `not_a_series` and `needs_sign_in`
     (FR-3.6). The server accepts it only after the listing has yielded at least two items. With fewer, it is
     `not_a_series`, as before.
   - The server gives the same ending, whatever the model says, when it answers `not_a_series` after the listing has
     yielded two or more items and no manifest `probe` has succeeded.
   - **The words are the server's.** The failed state reads *It didn't work: `<site>` lists `<n>` episodes, but
     Auto-fetch could not find how it plays them.* That sentence is fixed text with the site and the count filled
     in. The view carries `videosNotFound: true`, and never `notASeries`.
   - **The steps tell the truth.** *Read the page* and *Confirm this is a series* are done. *Find how the videos are
     served* is the failed step. The later steps are not started.
   - The bug report (FR-10.4) is kept, and its ending reads *videos not found*. The run line on Activity and the
     AI job's last run read the same.
   - Rejected: asking the owner for the stream address in the failed state. That is a new surface, and the address
     belongs in the recipe the model writes and the proof checks.
9. **Room for the answer (2026-11-05, DEB-3695).** On DEB-3695 the model used 11 turns and 18 reads on the page, its
   item pages and guessed stream hosts, and answered on turn 12. The proof refused that answer, and FR-5.1's two
   corrections had no turn left, so the investigation ended *Not a series* for a page the model had called a series.
   - From turn 9 on, every tool answer ends with one line: *Turn 9 of 12. Answer with the recipe by turn 12; the engine
     keeps two more turns for its corrections.*
   - Each of FR-5.1's two corrections gets one turn past the 12, so an investigation takes at most 14 turns. A turn past
     the 12 that asks for a tool is refused and ends the investigation. FR-5.4's worst case counts the 14 turns. At the
     card's estimate the two turns add about $0.09 on Sonnet 5 at worst, and nothing when the answer passes.
   - When the turns run out, the investigation **fails** and never reads *Not a series*, since the model has not said
     that. After a refused answer, the reason is that refusal's own, on its own step. With no answer it is *the page
     could not be worked out in 12 steps*, on the step that was running. FR-5.8 still applies when the model answers
     `not_a_series` after the listing yielded two items.
   - Rejected: a larger budget, such as 20 turns. The model reached an answer inside 12, and what it lacked was one turn
     to correct it. Every extra turn raises each investigation's worst case, and FR-5.4 checks that against the limit
     before every turn.
   - Rejected: a fixed engine step that reads one item page outside the model's budget. The model had read the item
     page, and it said in its answer that the media id is there. What it could not find was the stream address, and the
     site's own player script (FR-5.7) is what gives it. The engine also cannot know which link is an item before a
     recipe exists.
10. **The step limit is a setting, and running out of it says so (2026-11-05, DEB-3695, owner on DEB-1076).**
   - **The setting.** The *Auto-fetch* job card on Settings ▸ AI (FR-5.4) gains *Steps per investigation*: a whole
     number from 6 to 30, 12 by default. It is stored as `[ai.autofetch] max_turns`, beside the card's other settings,
     and saved the way they are. A value outside 6–30 is refused with `400` and the bounds. *(Amended 2026-12-17,
     DEB-8850: 40 by default, from 6 to 100; FR-17.9.)*
   - **Read once.** An investigation reads the setting when it starts and keeps it to the end, so a change affects only
     the next one. Every place this file says *12 turns* or *turn 12* means that number, N. The notice of FR-5.9
     starts at turn N − 3 and reads *Turn 9 of N …*. The two correction turns come after turn N, so the most an
     investigation takes is N + 2. FR-5.4's worst case counts N + 2. The prompt's *at most N turns* names N.
   - **Its own ending.** An investigation that runs out of turns ends as **Out of steps**, never *Not a series* and
     never a plain failure. That replaces FR-5.9's *the investigation fails*, but its two rules about the reason stay.
     - The view carries `outOfSteps: true`, `stepLimit: N`, and `notASeries: false`. It is additive, admin-only wire
       (FR-12).
     - The sentence is the server's: *Auto-fetch stopped after N steps, its limit, while on '<step>'.* `<step>` is the
       label of the step that was running, or of the refused answer's step (FR-5.9). Under it the failed state's line
       reads *The limit is Steps per investigation on Settings ▸ AI.* When an answer was refused on the last turn,
       one more line gives that refusal's reason, as the failed state shows a proof's reason today.
     - The step list marks that step as the failed one, and the later steps as not started.
     - The run line on Activity and the AI job's last run read *out of steps · N*, then the cost.
     - The bug report (FR-10.4) is still written, and its ending reads *out of steps (limit N)*.
   - *Not a series* keeps its words for an answer of `not_a_series` that FR-5.8 does not turn into *Videos not found*,
     and for a proof failure on *Confirm this is a series*.
   - Rejected: the limit on `config.toml` only. The owner asked for a setting, and the AI job's other limits are on
     its card. Rejected: no upper bound. Each step is a full-price call, and FR-5.4's check before every turn is the
     only brake, so a typo of 120 would let one investigation spend most of a month's limit.
11. **Re-investigate starts from the saved recipe (2026-11-12, DEB-4341).** *Re-investigate page* is pressed on a
   fetcher that has a recipe. Until now the investigation threw that recipe away and started blind.
   - **Proved first, with no model call.** When the investigation has a `fetcherId`, the engine runs FR-4.2's proof on
     the fetcher's saved recipe against today's page before turn 1. The reads are the proof's own, in FR-2's lane and
     inside FR-2.3's 25. They are not counted in FR-5.1's 20 reads, and no turn is spent. *Read the page* is marked
     with the proof's listing read.
   - **Handed to the model.** The first user message carries the saved recipe as JSON, without `mapping`, and one
     line with the proof's result. That line is either *the saved recipe still proves: N items, the media probe
     answered* or the failing check with its reason, as a correction turn would say it (FR-5.1). The prompt adds one
     line: *keep every part of the saved recipe that still proves and change only what fails. If it all proves,
     answer it unchanged unless the page shows something it misses.* The approved numbers of a mapped fetcher stay on
     its items, as today (FR-4.3). The model writes `mapping` afresh.
   - **What leaves the house.** The recipe is selectors, a URL template and host names read from this page. Nothing in
     it is new to the model, because the page is what it reads anyway (FR-5.2). The bug report (FR-10.4) does not gain
     the saved recipe.
   - **The rest is unchanged.** The admin still saves or discards what comes back, and the old recipe runs until then
     (FR-4.4). If the saved recipe does not parse under today's schema, the line says *the saved recipe could not be
     read* and the investigation runs as a new one.
   - Rejected: skipping the model when the saved recipe proves. The admin presses the button because something looks
     wrong, such as numbering, a field, or the page's series text. That is a judgement a proof cannot make. The model's
     turn costs what one investigation turn costs, and FR-5.4 checks it.
12. **A recipe in a give-up answer is proved first (2026-11-12, DEB-4341).** The model may answer `videos_not_found`,
   or `not_a_series` after the listing yielded two items (FR-5.8), with a recipe whose `media` part is filled in: a
   `manifest` template, a `manifest_field`, or `ytdlp`. The engine then runs FR-4.2's proof on that recipe before it
   accepts the ending.
   - **It proves.** The investigation goes to the review exactly as if the model had answered with the recipe. The
     review carries nothing that says the model doubted it. The proof is the check.
   - **It fails on the media.** When FR-5.1 still has a correction left, the proof's reason goes back to the model as
     a correction, as for any refused recipe. Without one, the investigation ends *Videos not found* (FR-5.8), never
     *Out of steps*: the model did answer.
   - **It fails earlier, on the listing or the series.** The model's own ending stands, under FR-5.8 and FR-5.10 as
     today. No correction is spent.
   - An answer of `not_a_series` with no listing of two items, or a recipe with an empty `media` part, is not proved.
     It ends as it does today.
   - Why: the proof reads an item page's whole source (FR-4.1's `item_page`), while the model reads `fetch`'s trimmed
     text. A model that wrote the right pattern but could not see it match had every reason to give up. The engine
     can see what the model could not.

### FR-6 — A run

1. **Idempotent by construction.** A run reads the listing, maps every item, and diffs against the library: an
   `SxxEyy` that has a file in the series' folder is skipped, whoever put it there. A run that finds nothing new is a
   success (*no new episodes*), as drawn. An item that would fall outside the fetcher's retention the moment it landed
   is skipped as well, and so is one retention has already deleted (FR-16.4).
2. **When it runs.** At its schedule (*Every 6 h* · *Daily at* · *Weekly on*, the presets of
   `processing-runs-as-nine-features.md` FR-3.2, no Custom below 6 hours); on *Run now*; and on *Run all now*, which
   queues every enabled fetcher into its site's lane. A paused fetcher keeps its recipe and history. A run waits while
   someone is watching, like every background job (FR-262-1); *Run now* does not wait.
3. **The download.** The highest video variant and the best audio, written to MKV. An HLS or DASH manifest is read
   with the image's own `ffmpeg`, the way the hand scripts do it.
   **yt-dlp (amended 2026-11-02, DEB-2480).** A `ytdlp` recipe reads its listing and downloads its items with yt-dlp,
   which is in the runtime image of the backend (never in a Ravilo image): release 2026.10.26, the `yt-dlp` Python
   zipapp, downloaded at the image build and checked against the SHA-256 that release publishes in `SHA2-256SUMS`. The
   build fails when it does not match, and runs `yt-dlp --version` once. The sentence *this site needs a reader that is
   not installed yet* is gone. A server without the binary (a development machine) answers *yt-dlp is not installed on
   this server* where it would have run it, and nothing else changes.
   - **A patched yt-dlp (amended 2026-11-06, DEB-3831, owner's answer on card `98e19fc5`).** Release 2026.10.26's DR
     extractor answers `400` on every DR episode. The image build therefore applies upstream's PR #17980
     (`yt_dlp/extractor/drtv.py`) to the zipapp after the SHA-256 check, and fails if the patch does not apply. The
     household records the patch as `0013` in its patch queue, byte for byte the PR's diff. `yt-dlp --version` still
     reads `2026.10.26`. When a release carries the fix, the pin moves to it and the patch step goes. Nothing else
     about yt-dlp changes.
   - **Held to the lane (FR-2).** yt-dlp is a program making its own requests, so the engine holds it to what the lane
     promises. The listing is one paced page request against `source.url` (checked against `robots.txt` for a general
     crawler, stopped and backed off like any other). An item's link is checked against `robots.txt` before yt-dlp
     opens it. On a fetcher set to ignore `robots.txt`, neither check applies (FR-2.8, amended 2026-11-04). The rest of
     this item still holds. The download runs inside the lane's download slot (one at a time, 60 s between two episodes). yt-dlp is
     started with this server's own User-Agent (FR-2.1), `--sleep-requests 10`, `--ignore-config` and no cache, and
     with its `generic` extractor off (`--use-extractors default,-generic`): only a site yt-dlp has an extractor for is
     read, and a page cannot send it to whatever its markup names. What yt-dlp's last error says is judged like an
     answer: `HTTP Error 429` backs the lane off (FR-2.4), `HTTP Error 401`/`403` on a site that worked before stops it
     (FR-2.5).
   - **A link yt-dlp can read (amended 2026-11-06, DEB-3831).** Every link the engine hands to yt-dlp, for the proof's
     probe, an item's date and the download, has each run of two or more `/` in its path made one `/`. The path is
     everything after the host and before `?` or `#`; the `//` after the scheme and anything in the query are left as
     they are. The `robots.txt` check reads the same link that yt-dlp is handed. The item's stored link, its id and the
     fetcher's history keep what the page printed, so a saved fetcher's items are the same items after the build.
     DR prints `https://www.dr.dk//drtv/episode/…`, which yt-dlp's extractor does not match, and it answered *yt-dlp has
     no extractor for this site*. A listing URL the admin pasted is handed over as pasted.
   - **No DRM (FR-3.3).** yt-dlp saying *DRM protected*, or an item whose every format is marked DRM, refuses the item
     as FR-3.3 does: *this site protects its videos; Auto-fetch does not get past that*.
   - **Quality.** `-f "bv*+ba/b"`: the best video and the best audio, merged into MKV (`--merge-output-format mkv`); a
     source that serves one combined file is remuxed to MKV (`--remux-video mkv`).
   - **Language at the first mux.** The audio tag is given to yt-dlp's own ffmpeg step, `--postprocessor-args` for
     `Merger` and for `VideoRemuxer`: `-metadata:s:a:0 language=<audio>`. Never after (FR-6.4). The language and the
     duration are then checked by FR-6.5 like any other file.
   - **Subtitles.** `--write-subs --embed-subs`, and `--sub-langs` naming the recipe's subtitle language (`all,-live_chat`
     when the recipe names none). Only the source's own subtitles are asked for, never its automatic captions.
     A subtitle never fails the episode (FR-6.4): when yt-dlp fails and its last output mentions a subtitle, it is run
     once more without them, and the run line ends `· no subtitle: yt-dlp could not embed it: <its last line>`.
     **The language under every code a site uses (amended 2026-11-02, DEB-3434).** The recipe names its subtitle
     language as an ISO 639-2 code, like the audio one (FR-4.1, unchanged). Sites name their tracks by ISO 639-1 code
     instead: YouTube, PeerTube and Dailymotion call English `en`, or `en-GB`. So `--sub-langs` lists the language under
     each form it has, each followed by `(-.+)?` for a region:
     - the recipe's own code;
     - its other 639-2 form, where the bibliographic and terminological codes differ (`ger` and `deu`);
     - its 639-1 form.

     The forms come from `LanguageResolver`'s tables. For `eng` that is `en(-.+)?,eng(-.+)?`, and for `fao` it is
     `fo(-.+)?,fao(-.+)?`. A language with no 639-1 form in those tables is asked for by its 639-2 forms only.
     The region suffix is deliberately not `.*`. yt-dlp matches each entry against the whole code, ignoring case, so
     `fo.*` would also take `fon`, a different language. This was checked against the pinned 2026.10.26 build: `eng.*`
     selects nothing from `en`/`en-GB`, and `fo.*` selects `fon`. Every track that matches is embedded. yt-dlp tags each
     with its own 639-2 form (`en` is embedded as `language=eng`). FR-6.5 does not check that tag.
     **A language the source does not have (amended 2026-11-02, DEB-3434).** The download also writes the source's
     subtitle list to a file in its `.part` folder (`--print-to-file "before_dl:%(subtitles)j" …`). Unlike `--print`,
     this keeps the download's own output and does not make it a simulation. When nothing was embedded:
     - the source lists no subtitles, or the file cannot be read: no suffix, as FR-6.4 says for a source with no
       rendition;
     - the source lists subtitles, but none in the recipe's language: the episode is placed and the run line ends
       `· no subtitle: none in <subtitle>; the source has <codes>`. The codes are the source's own, sorted, at most
       five, then `+<n> more`. Like every subtitle outcome, it is not a failure (FR-6.5) and is not retried.
   - **Work files.** yt-dlp writes only under the work folder (FR-6.6): the output is `<work file>` and its
     intermediate files go to a folder `<work file>.part` beside it, removed when the item ends, whatever the outcome.
   - **What it can never be told.** The command line is built from the item's link, the work path and the two language
     codes, each shell-quoted; a link that is not `http(s)` on a recorded host is skipped with its line and nothing is
     started.
4. **Language and subtitles at the first mux.** The audio track is tagged with the recipe's language during the
   download's own mux, never afterwards. The source's subtitle rendition is looked for on every episode; when one
   exists and its first chunk holds cues, it is embedded with the same language tag, and no sidecar is left behind.
   **Segment extension (amended 2026-10-29, DEB-2814).** A subtitle rendition's segments may be named `.webvtt`, which
   ffmpeg's HLS demuxer refuses by default (`extension vtt mismatches allowed extensions`, then *Invalid data found*).
   The subtitle input, and only that input, is opened with `-extension_picky 0`; the video and audio inputs keep
   ffmpeg's extension check. Proven against ffmpeg 5.1.9, the image's own build.
   **A subtitle never fails the episode (amended 2026-10-29, DEB-2872; owner on DEB-13: *"If no subtitles are available
   (which will be a normal scenario) then it will still be downloaded, just without the subtitles"*).** When the
   source has no subtitle rendition, the episode is placed without one, as before. So it is when the rendition is
   advertised but its first chunk holds no cues or cannot be read, and when ffmpeg fails with the subtitle input in the
   mux: the mux is run **once more without the subtitle input**, and the file that comes out is the episode. The run
   line for a placed episode then ends `· no subtitle: <reason>` (`the first chunk holds no cues`, or
   `ffmpeg could not mux it: <ffmpeg's last line>`); an episode whose source simply has no rendition has no such
   suffix. Only if the mux without the subtitle also fails is the item failed, and that is a video or audio failure
   (FR-6.5). Nothing retries the subtitle later.
5. **Checked before it is placed.** `ffprobe` shows the tagged language and a duration within 10 % of the listing's,
   where the listing gives one; `mkvinfo -v` shows the first top-level `Tracks` before the first `Cluster`. A file that
   fails is deleted from the temporary directory and the run line says why; it is retried on the next run, and after
   three failures the item is marked *failed* until *Re-investigate page*.
   The check never asks for a subtitle stream, and a missing or unusable subtitle (FR-6.4) is not a failure here:
   only the video, the audio, the language, the duration and `Tracks` count toward the three.
   An item that FR-4.1's `live` or yt-dlp's own `live_status` marks as live never reaches this check (2026-11-04,
   DEB-3573).
6. **Placed atomically, never over anything.** The file is written under phase 311's work folder in its destination
   season folder (`<Season folder>/.jellystructure/`, which Sonarr, Radarr and Jellyfin all skip, and which the
   leftover sweep already cleans), then renamed into `<Series>/Season NN/<Series> - SxxEyy - <episode name>.mkv`
   (year-seasons as `Season 2026`, as drawn). The rename refuses to overwrite: if anything is at that path, the file is
   discarded and nothing is replaced. The series folder is created only on a fetcher's first placed episode. The
   episode name in the filename is the page's, cleaned of path characters, or absent when the page has none.
   *Amended 2026-11-05 (DEB-3695):* there is one exception to *never over anything*. A re-upload replaces a file this
   fetcher placed, for an item that has left the page, under FR-4.5's *A re-upload*, and only after the new copy passes
   FR-6.5. Nothing else is ever replaced.
7. **Then jellystructure takes it from there.** The placed file is announced to Jellyfin by path (*Created*), exactly
   as a new file is today, and handed to the single-title run every new episode gets
   (`processing-runs-as-nine-features.md` FR-3.1). No per-item Jellyfin metadata refresh is ever triggered.
8. **What a run records.** One line per run on the fetcher (*+1 · S2026E01 (1080p, 1.9 GB) · not on TMDB → queued*, as
   drawn) and an Activity entry (FR-11). Delete removes the fetcher, its recipe and its history, **never a file**, as
   drawn. Retention is the one thing that deletes a file, and only under FR-16's rules (amended 2026-10-27). When a
   fetcher is deleted or paused, or its retention is set to *All*, nothing is deleted. Files it placed stay in the
   library as ordinary files.
   *Amended 2026-11-05 (DEB-3695):* the summary says what the run left behind. After *no new episodes* or the `+n`
   part, it adds ` · <n> skipped` for every item skipped with a line, and ` · <n> failed` for every item that failed.
   An item that is *live now* (FR-4.1) is not counted, and neither is one outside retention (FR-6.1). A re-file adds
   ` · <n> re-filed` (FR-4.5). On the runs of DEB-3695 the line would have read *no new episodes · 1 skipped*. The list
   row and Activity show the summary as before, so no screen changes.

### FR-7 — Where it sits among the processing features

A fetcher is a **source of new files**, not a processing feature. It does not appear in Settings ▸ Processing or the
Scan dialog, it is not switched by them, and a manual scan does not run fetchers. Its runs are listed on Activity
beside the features' (FR-11).

### FR-8 — Metadata: jellystructure's, and the page's own words where TMDB has none

1. **An episode TMDB has is an ordinary episode.** *Metadata & artwork* writes its NFO, artwork and Jellyfin data as for
   any other, in the language phase 184 chooses. The page's text is not used.
   *Amended 2026-11-01 (DEB-2477):* for a TMDB fetcher the scan therefore reads the page's words only for an episode that is, or
   was, in the queue, and only for the fields FR-8.4's marker names. An episode placed because TMDB already had it never takes the
   page's text, even where TMDB leaves a field blank. A page-only fetcher's episodes always take it (FR-15.4).
2. **An episode TMDB does not have** takes its title and overview from the page **verbatim, or empty**: the item's own
   heading and description, never joined, shortened, rewritten or translated. When the page has none, the field is
   empty and the queue says so plainly, as drawn (*source incomplete*). Its air date is the item's published date.
3. **That text lives in jellystructure's database**, beside the queue row, and reaches the library only through the
   NFO jellystructure itself writes (`write_nfo`). No staging folder is written into the library, and the episode stills
   live in the application's own data directory until the admin downloads one.
4. **TMDB's arrival wins, field by field.** When a later re-check finds the episode on TMDB, the episode becomes
   ordinary (FR-8.1) and the next NFO write is TMDB's — **except for a field TMDB leaves blank**, which keeps the
   page's text. A freshly added TMDB episode often has a number and no name yet. Today a metadata re-pull overwrites an
   episode's title and overview with whatever TMDB returns, blank included. So this needs a per-episode marker
   (*title/overview from the source page*) that the re-pull and the season sync read. Once TMDB has text for both
   fields, the marker goes and the page text stays on the queue row only as history.

### FR-9 — *Not on TMDB yet*

1. **What lands in it.** An episode a fetcher placed for which TMDB has no such `SxxEyy`. Under Q1,
   only from a fetcher whose pattern is proven (FR-4.2); from any other, the episode is not placed until the admin
   accepts its number. A page-only fetcher's episodes never land here (FR-15.6).
   *Amended 2026-11-01 (DEB-2477):* when TMDB cannot be reached as the episode is placed, it is filed anyway. That is not a claim
   that TMDB lacks it: a row is only ever what the last look found, and the daily check (FR-9.3) clears any that TMDB turns out
   to have. Guessing it is there would leave a page-only-style episode with no queue row and no page words behind it.
   *Amended 2026-12-14 (DEB-8645):* the admin's approval counts as Q1's proof for that one episode. An episode placed under a number
   the admin approved, which TMDB lacks, is filed here whatever the fetcher's proof says. That number may come from a ticked mapped
   row, from `…/number`, or from an accepted proposal. This covers a `mapped` fetcher, which is never proven, and an unproven
   `source` fetcher's waiting item. Without it such an episode is placed with no page words and is never checked against TMDB.
2. **What it holds**, as drawn: series and `SxxEyy`, the page's own label for it, when it was downloaded, the runtime,
   the page's episode name and overview with where each came from, the air date, and three stills.
3. **How it clears.** Every queued episode's season is re-checked on TMDB **daily**, whatever the release-age interval
   of *Metadata & artwork* says. That check asks TMDB explicitly. A scan does not ask TMDB about an episode that already
   has a title and an overview, so a scan alone would never clear a row that carries page text. When TMDB returns the episode, the row clears itself and the episode is ordinary
   (FR-8.4). *Mark as submitted* is the admin's note that they have entered it on TMDB; the row stays, marked, until TMDB
   returns it. Nothing is ever sent to TMDB: TMDB takes no submissions by API, and phase 307's rule holds anyway.
   *Amended 2026-11-01 (DEB-2477):* a row filed at placement counts as looked at, so its first daily check is a day later. A row
   that TMDB has returned is *cleared* and leaves the list, but it is checked every day for as long as FR-8.4's marker holds a
   field, because a freshly added TMDB episode often has a number and no name yet, and the scan will not ask TMDB about an
   episode that already has a title and an overview. When the check finds the episode, each marked field whose text is no longer
   the page's own words is TMDB's, and its marker goes. A row whose file was moved or deleted by hand is not asked about.
4. **Stills** (Q4). Three frames picked on this server from the middle 80 % of the runtime: not black,
   not a near-duplicate of the frame before, and not in the first or last minute where title and credit cards sit;
   1920×1080 JPEG at the source's resolution or below, never upscaled. *Pick a different moment* takes a timestamp.
5. **Only fetched episodes.** An episode placed by hand that TMDB lacks is not listed here: there is no page text to
   carry across. Today such an episode has no state of its own (its TMDB episode id is simply empty, and the scan keeps
   whatever title it has), and that is unchanged.

### FR-10 — The screens

As drawn in round 2, with these changes:

1. **The review state** shows the proof (FR-4.2): *pattern agrees with TMDB on 3 of 3 episodes TMDB has*, or, with
   fewer than two agreements, that the pattern is *not proven* and what that means: every episode TMDB lacks will wait
   for the admin's number. A disagreement is not a review state: it fails the proof, so it is the failed state, its
   reason naming the check and the disagreeing rows listed under it (corrected 2026-10-25, DEB-2481: this line said
   the review state showed the disagreement, which FR-4.2 rules out). For `mapped` numbering, every mapping row has an
   accept tick, all unticked. A row that `list.live` matched reads *live now · on a later run* in place of its number
   (2026-11-04, DEB-3573).
2. **The fetchers list** gains two states per row: **Site stopped** (FR-2.5, with *Resume site*) and **n items waiting
   for a number** (FR-4.3). *n items live now* (FR-4.1's `live`, 2026-11-04, DEB-3573) is a note on the row in the same
   place, not a state. *Needs re-investigation* is the drawn third row.

   *Amended 2027-01-01 (DEB-11810):* a fetcher that cannot place what its listing offers no longer reads as fine. The
   count above was the only sign that an item had waited 29 days. Two row states are added, and each one carries its
   sentence **on the row**, where *Site stopped* carries its reason. Neither is only in Activity or in a repair's
   record.
   - **Can't sign in** (FR-3.6, `state: needs_sign_in`). The sentence is the fetcher's `stateReason`, followed by
     *Auto-fetch stopped this fetcher's schedule.* The row offers **Try again** (FR-3.6's way out), and its other
     controls are unchanged. The last run's line stays under it as before.
   - **Waiting for you** (FR-4.3). The fetcher has items on the page now that wait for a number: those FR-4.3's
     *Waiting for a number* counts, after *A title TMDB names exactly* has had its try. The sentence is *`n` items
     wait for your number, the oldest published `<date>`. Auto-fetch downloads nothing it cannot number.* (*1 item
     waits …* for one).
     The date is the earliest published date among them, and the clause is left out when none of them has one. It
     is read from the items' stored dates, so no column is added. The row's existing controls for typing a number and
     for *Propose* stay where they are. This state does not stop the schedule: runs go on placing what they can
     number and picking up numbers as they are given. The row leaves the state when no item waits.
   - **Which shows.** *Site stopped* wins over both, then *Can't sign in*, then *Needs re-investigation*, then
     *Waiting for you*. A paused fetcher (`enabled: false`) still shows its state, so a paused fetcher that waits
     for the admin says so.
   - **Told once, like *Site stopped*.** Each fetcher in either state is one Dashboard row, under *Auto-fetch*, beside
     the stopped sites' rows. The row has the state's name, the fetcher's name and the sentence, and its action opens
     the fetcher on AI ▸ Fetchers, or Settings ▸ AI while the tab is hidden (FR-1.3). On entering either state, the
     server sends one notification through the owner's existing webhook (`autofetch_fetcher_sign_in` or
     `autofetch_fetcher_waiting`, with the fetcher's name, site and sentence). It also writes one Activity warning
     with the same sentence. Neither is sent again until the fetcher has left that state and come back to it. More
     items waiting on a fetcher that is already waiting does not count as entering again.
   - **No new CSS class.** Both states reuse the look of the *Site stopped* row state and its button. The Dashboard
     rows reuse the stopped site's row. If the build finds it needs a class, a design round with Rannvá comes first
     (`design/PROCESS.md`).
3. **The still copy** reads *Three frames picked from the video* instead of *the model picked* (Q4).
4. **The bug-report link** (*File a bug report on GitHub*) is kept on the failed state, and a stopped investigation
   still has none. *Amended 2026-11-04 (DEB-3569).* Until then it was pre-filled with the URL's host, the TMDB id and
   the five steps' outcomes, and nothing else. The owner found that too little to act on (DEB-799, comment `87543d72`).
   The repository is public, so the report is public. What it may carry is therefore set here by rule, never by
   judgement, and a title is a title whatever kind of programme it names.
   - **Who writes it.** The server writes the issue's title and body and pushes them on the investigation
     (`InvestigationView.report`, `{title, body}`, present on a `failed` investigation only). Only the server holds
     the turns, the refused answers and the last recipe. The admin URL-encodes the two into
     `https://github.com/jeggy/jellystructure/issues/new?title=…&body=…` and adds nothing. `template=autofetch.yml` is
     dropped. There is no such file in `.github/`, and if one were added as an issue form, GitHub would ignore `body`.
   - **The title.** `Auto-fetch: could not set up <host>`, then ` · <step>` when a step failed, where `<step>` is that
     step's key (`page`, `videos`, `series`, `pattern`, `script`).
   - **The body**, in this order:
     1. `Host:` the page URL's host. Never its path, query or fragment.
     2. `Fetcher: TMDB series` or `Fetcher: page only`. **The TMDB id is no longer sent.** One lookup on TMDB turns it
        into the title, so it names what the household wants as surely as the title does. When the investigation
        ignored `robots.txt` (FR-2.8), the line ends ` · robots.txt ignored` (amended 2026-11-04, DEB-3591).
     3. `Server:` the running server's version (`ServerVersion.current`, such as `v1.62-54-g8bb7b638`).
     4. `Model:` the Auto-fetch job's model id and effort.
     5. `Ended:` `not a series`, `limit reached` or `failed`, then `· turns: t of 12 · site requests: n of 20 · cost: $x`.
     6. `Reason:` the failed state's reason, redacted as below.
     7. `Steps:` one line per step: its key, its state and its time where it has one (`pattern: fail · 3.1s`). A step's
        text is never sent, because the *series* step's text names TMDB's title.
     8. `Recipe (shape only):` the last recipe the model answered, when one parsed. It lists:
        - the list kind, and the names of the fields it sets, from FR-4.1's fixed set (`title, link, published`);
        - whether it reads a next page;
        - the media kind, and `item_page` by selector or by pattern, when it has one;
        - the numbering kind and the number of pattern rules;
        - whether it has a `live` rule, and `on <field>` or `own field`, never its regex (2026-11-04, DEB-3573);
        - whether it has a `series` block;
        - the audio and subtitle language codes;
        - how many hosts it records besides the page's.

        With no recipe, the line reads `Recipe: none`.
     9. `Proof:` the counts from the last proof the engine ran: items listed, items numbered, TMDB episodes checked
        and TMDB episodes agreeing. The line is left out when no proof ran.
     10. `Refused turns:` one line for each answer FR-5.6 logs, in turn order, as `turn 5: <the engine's reason,
         redacted>`. A `not_a_series` answer reads `turn 7: the model answered not_a_series (its reason quotes the page
         and is left out)`.
     11. A last line: `Titles, the page's content, the model's answers and the URL's path are left out by rule. The
         server's log holds the full answers under autofetch, investigation <id>.`
   - **Never in it:**
     - a title of any kind: an item's, the programme's, TMDB's;
     - an item's link, or the page URL's path, query or fragment;
     - any text the page served, and any text the model wrote;
     - a CSS selector, a JSON path, a regular expression or a URL template;
     - a host other than the page's;
     - a file name or a library path.

     The selectors, JSON paths and patterns are the site's markup, but the model writes them, and on the sites seen so
     far they carry the programme's slug: KVF's listing is `/sjon/sending/dv` (FR-4.1). Without the page they select
     from, a developer could not check them anyway.
   - **The redaction.** Every reason in the body goes through these steps, in this order:
     1. A reason in the model's own words is never shown. A `not_a_series` reason, which the failed state shows as
        the model wrote it, is replaced as in item 10, and so is the `Reason:` line when that is how it ended.
     2. Every span in single quotes becomes `'<text n>'`. It is numbered by first appearance in the body, so the
        same title reads the same everywhere in it. The engine quotes every title, link and unknown kind it names
        this way: `'<text 1>' maps to no season and episode`, and `on '<text 2>' you said episode 3, and the engine
        reads S01E04`.
     3. Every `http://` or `https://` URL becomes its host followed by `/…`.
     4. Every other word that starts with `/` becomes `/…`, so `this site's robots.txt does not allow /…`.
     5. Every word that reads as a host name and is not the page's host becomes `<host>`. A host name here is two or
        more labels of letters, digits and hyphens, joined by dots, and ending in a label of two or more letters. This
        covers `the recipe records <host>, which is not a public host name`.
     6. When a reason ends in another program's message after a colon, that message becomes `<message left out>`.
        The reasons that carry one today are:
        - `the pattern is not a valid regular expression:` (its message quotes the pattern);
        - `the request failed:`;
        - `Anthropic could not be reached:`;
        - a failure carrying yt-dlp's, ffmpeg's or ffprobe's own output (`LaneOutcome.Failed` from
          `programFailure`; yt-dlp's message quotes the link).

        A new reason that carries another program's text must mark where that text starts, so this step never has
        to guess. Each redacted reason is then cut at 300 characters.

     *As built (2026-11-04, DEB-3572, `4980b502`).* Step 6 runs before step 2, so a quote inside a program's message
     never takes a number and the numbers have no gaps. Three engine sentences that name a host get `<host>` by their
     position in the sentence, not by step 5's pattern. The *unknown placeholder* sentence now quotes the name, so step 2
     covers it. None of the three changes what the report may carry. An investigation that fails with an unexpected
     error is a failed investigation as well, and it gets a report like any other (DEB-3572 left it with none).
   - **Length.** GitHub refuses a new-issue link much over 8 kB. So the link, encoded the way the admin encodes it
     (`afUrlEncode`), is at most 8,000 characters, and the server cuts the body to fit. It drops the refused turns
     first, oldest first, and leaves `(n earlier refused turns left out)`. Then it drops the *Proof* and *Recipe*
     lines. The title and items 1 to 7 are never cut.
   - **The note beside the link** reads *The report is pre-filled with how the investigation went: the host, the
     steps, the turns and the recipe's shape. Never a title, the page's content or the URL's path.* It is the same
     line, reworded, so no new surface and no design round.
   - **The admin still reads it first.** GitHub opens the issue form with the body in it, and the admin can read or
     edit it before submitting. That is a second look, not the rule: the body is clean without it.
   - Rejected:
     - the model's last answer, even cut short, because it quotes the page;
     - the selectors, JSON paths and patterns, for the reason above;
     - recognising a title to redact it, from a list of the household's titles or from TMDB's name. Recognition
       misses a title it has not seen, while the quotes are in the engine's own sentences;
     - keeping the TMDB id because a developer could open the series on TMDB. That is exactly why it identifies it.
5. The drawn *Investigating* spinner is an infinite animation, which the screenshot fence forbids (round 2's
   `MANIFEST.md`, *Open at promotion*); the promotion replaces it (FR-14).
6. **The page-only choice and retention** (amended 2026-10-27, DEB-2626; drawn by FR-14.4's round,
   `design/incoming/2026-10-27-auto-fetch-retention/`):
   - **The form.**
     - It gains the tick *This programme is not on TMDB* under the TMDB id (FR-15.1).
     - Ticked, the id field is disabled and empty. Its hint reads *The episodes keep the page's own titles and
       descriptions, and nothing asks TMDB*.
     - The *series only* badge and the series test stay.
   - **The review state, page-only.**
     - The *Series* line reads *Dagbók · page only · not on TMDB* in place of the TMDB id and the *confirmed series*
       mark.
     - The proof line reads *12 items, each with its own date*, in place of the TMDB agreement.
     - The *Becomes* column shows the code and the date (`S2026E300 · 2026-10-27`).
     - The echo line under the form shows the page's own name and image, not TMDB's.
   - **The review state, every fetcher.** The settings box gains **Keep**, between *Check for new episodes* and *Run
     the first time*.
     - A choice of *All episodes* or *The newest [12]*, with the number editable from 1 to 999.
     - A tick under it, *Also delete an episode once it leaves the page*, shown only with *The newest*.
     - Its hint names the cost in plain words, from the server's own count: *Keeps 12 of the 12 on the page. Older
       ones are deleted from the library.*
     - On the review state only, one line under that hint says why saving is safe (added 2026-10-27, DEB-2631):
       *Nothing is deleted when you save: retention only ever removes episodes this fetcher has placed itself, and
       it has placed none yet.* A fetcher being reviewed has placed nothing, so FR-16.2 leaves it nothing to delete.
       The open row has no such line; it has the preview instead.
     - The defaults are in FR-16.1.
   - **The fetcher's open row** shows the same **Keep** control, editable in place. It names what a change will do
     before it is saved: *Saving this deletes 4 episodes at the next run*.
   - **The run line** gains the deletions, one line each, as FR-16.6 words them.
   - **The fetchers list.** A row with retention shows it beside the schedule: *Daily · 04:00 · keeps newest 12*.
7. **Ignoring `robots.txt`** (amended 2026-11-04, DEB-3591; FR-2.8). This needs no design round. It reuses the form's
   existing tick, the failed state's existing line under the reason, and the list row's existing note beside the
   schedule. It adds no CSS class.
   - **The form.**
     - It gains a tick, *Ignore this site's robots.txt*, under *This programme is not on TMDB*. It is unticked on
       every new form, and pressing *Dismiss* unticks it.
     - Ticked, its hint reads *Reads pages this site asks crawlers to leave alone. Requests stay paced and say who is
       asking. If the site blocks them, every fetcher on this site stops.*
   - **The failed state.** When the server marks a failure as a `robots.txt` refusal (`robotsRefused`, FR-12), a line
     under the reason reads *Tick "Ignore this site's robots.txt" and investigate again to read it anyway.* The line is
     never shown on an investigation that already ignored `robots.txt`, and never for any other reason. The server
     decides when the line shows. The admin does not work it out from the reason's words.
   - **The review state.** The settings box shows one line, *Ignores this site's robots.txt*, when the investigation
     did.
   - **The fetcher's open row** has the same tick, editable in place, with the same hint. Saving it is the `PATCH`.
   - **The fetchers list.** A row that ignores `robots.txt` says so beside the schedule, after any retention note:
     *Daily · 04:00 · keeps newest 12 · ignores robots.txt*.

8. **Needs a sign-in** (amended 2026-11-04, DEB-3567; FR-3.6). This reuses the failed state, its line under the
   reason (FR-10.7), and the form's existing field and button classes. It adds no CSS class. If the build finds it
   needs one, that is a design round with Rannvá first (`design/PROCESS.md`).
   - **The failed state**, when `needsSignIn` is set, shows FR-3.6's sentence as its reason, then two buttons:
     *Give up* and *Use my session*.
   - **Use my session** opens, in the same panel, a field for the paste, with the hint *Sign in to `<site>` in your
     own browser, export its cookies as cookies.txt (or copy the Cookie header), and paste them here. Requests are
     made as you. If the site objects, it is your account it may block.* Under it is *Save session and investigate
     again*. A `422` is shown under the field in the server's words.
     - *Amended 2026-12-21 (DEB-9751, FR-3.6 *A sign-in cookie the site names*):* when the view's `signInHost` is set,
       the hint is *Sign in to `<site>` in your own browser, export its cookies as cookies.txt, and paste them here. A
       copied Cookie header cannot carry `<host>`'s sign-in. Requests are made as you. If the site objects, it is your
       account it may block.* The field's placeholder then shows only the `cookies.txt` form (`# Netscape HTTP Cookie
       File …`), not `name=value; name=value`. With `signInHost` null, the hint and placeholder are unchanged. The same
       holds for *Replace session* on the fetchers list, which takes `signInHost` from the site's entry. No CSS class is
       added. *(Replaced 2026-12-22, DEB-10143, below.)*
   - **A sign-in auto-fetch cannot take (amended 2026-12-22, DEB-10143; FR-3.6).** When the view's `signInHost` is
     set, the failed state shows FR-3.6's sentence for such a site and one button, *Dismiss*, as *Not a series* has.
     There is no *Use my session*, no hint, no field and no word about cookies or an export. The bug-report link
     (FR-10.4) stays. With `signInHost` null, the state is as above. No CSS class is added.
   - **The fetchers list.** A site with a session says so on its line: *Signed in with your session · saved 4 Nov ·
     runs out 3 Dec* (or *· no expiry given*), with *Replace session* and *Forget session*. A stopped site shows FR-2.5's
     reason as before, and *Replace session* is offered there. *(Amended 2026-12-22, DEB-10143: a site whose entry
     carries `signInHost` is never offered *Replace session* or any other way to paste one. If a session is still
     stored for it, *Forget session* stays.)*
9. **Videos not found** (amended 2026-11-05, DEB-3643; FR-5.8). This reuses the failed state and adds no CSS class.
   When `videosNotFound` is set, the failed state's heading is *Videos not found*, not *Not a series*. Its reason is
   FR-5.8's sentence. The bug-report link (FR-10.4) and *Dismiss* stay as they are on *Not a series*. The step list marks
   *Find how the videos are served* as the failed step.
10. **Out of steps** (amended 2026-11-05, DEB-3695; FR-5.10). This reuses the failed state, its line under the reason
   (FR-10.7) and the buttons of *Needs a sign-in* (FR-10.8). It adds no CSS class. If the build finds it needs one,
   that is a design round with Rannvá first (`design/PROCESS.md`).
   - When `outOfSteps` is set, the heading is *Out of steps*, and the reason is FR-5.10's sentence with its lines.
   - Two buttons follow: **Try again**, the primary one, and *Dismiss*. *Try again* starts a new investigation of the
     same page with the same choices: the same TMDB id or page-only, and the same `robots.txt` tick. It posts the
     form's own route, `POST /api/autofetch/investigate`, from the values the view carries. Nothing else changes.
   - The bug-report link comes after the buttons, as a plain link, *Report this as a bug on GitHub*, never as a
     button. Running out of steps is often not a bug, and whether it is one is the admin's call.
   - *Not a series*, *Videos not found* and *Needs a sign-in* are unchanged.

### FR-11 — Activity

Each run is an entry on Activity ▸ History (*Auto-fetch · Royndin · +1 episode*), and Activity ▸ Schedule lists every
enabled fetcher with its next run, under the heading **Fetchers**, beside the processing features
(`processing-runs-as-nine-features.md` FR-8). A stopped site shows there as well. A run that deleted something says so
in its entry (*Auto-fetch · Dagbók · +1 episode · −1 by retention*). Each deletion is a line under that entry
(FR-16.6).

*Added 2026-10-27 (DEB-2631):* Activity ▸ History is `processing-runs-as-nine-features.md` FR-8.4's list of past
runs, drawn as `act-hist` in that file's processing-features round. A fetcher's run is one row there, in that
list's own components, and opens its log the way every other row does. It needs no surface or round of its own.

*Added 2026-11-01 (DEB-2477):* a run is recorded as an entry on Activity's run list (scope `auto-fetch`), with its lines logged
under it: what was placed, queued, deleted by retention and refused, in the words of the fetcher's own run record.

### FR-12 — Routes

All admin-only, behind the admin's existing auth, not on the Ravilo wire:

- `GET /api/autofetch` — the fetchers, their sites' state, and the queue;
- `POST /api/autofetch/investigate` `{url, tmdbId}` → the investigation's id; its progress is pushed over the existing
  WebSocket as the five steps; `POST /api/autofetch/investigate/{id}/stop`;
- `POST /api/autofetch` (save a reviewed recipe), `PATCH`/`DELETE /api/autofetch/{id}`, `POST /api/autofetch/{id}/run`,
  `POST /api/autofetch/run-all`;
- `POST /api/autofetch/{id}/retention/preview` `{retention}` → what saving that retention would delete at the next
  run, counted by the server (FR-10.6, FR-16.1). Saving it is the `PATCH`. `POST /api/autofetch/investigate` takes
  `{url, tmdbId: null, pageOnly: true}` for a page-only fetcher (FR-15.1);
- *Added 2026-11-04 (DEB-3591, FR-2.8):* `POST /api/autofetch/investigate` takes `ignoreRobots` (default `false`). A
  *Re-investigate page* ignores the body's value and takes the fetcher's own setting. The investigation's pushed view
  carries `ignoreRobots`, and a failed one carries `robotsRefused: true` when a `robots.txt` refusal ended it. The
  saved fetcher takes `ignoreRobots` from the investigation it was saved from, not from the save's body, as
  `pageOnly` already does. Each fetcher in `GET /api/autofetch` carries `ignoreRobots`, and
  `PATCH /api/autofetch/{id}` accepts `{ignoreRobots}`;
- `POST /api/autofetch/sites/{site}/resume`;
- *Added 2026-11-04 (DEB-3567, FR-3.6):* `PUT /api/autofetch/sites/{site}/session` `{cookies}` stores the site's
  session. It answers `200 {set: true, savedAt, expiresAt}` (`expiresAt` is null when the paste gives none), and `422`
  with the reason for a paste it cannot read or one with no cookie for the site. A stopped site whose reason is an
  expired session resumes. `DELETE /api/autofetch/sites/{site}/session` forgets it. Each site in `GET /api/autofetch`
  carries `session: {set, savedAt, expiresAt}` or null, never the value. A failed investigation's view carries
  `needsSignIn` and `site`. `POST /api/autofetch/investigate` takes no session field: it uses the site's stored session
  by itself;
- *Added 2026-12-21 (DEB-9751, FR-3.6):* `PUT …/session` also answers `422` with *That holds no sign-in cookie for
  `<host>`. …* for a paste that lacks the cookies the site's reader names. The failed investigation's view and each
  site in `GET /api/autofetch` carry `signInHost`: the host the site's reader names, or null when it names none. It is
  an added field, admin-only, and not on the Ravilo wire;
- *Amended 2026-12-22 (DEB-10143, FR-3.6 *A sign-in auto-fetch cannot take*):* `signInHost` keeps its name and type.
  It now means the site's sign-in is one auto-fetch cannot take, and the admin offers no session where it is set. The
  `422` above for a missing sign-in cookie goes. `PUT …/session` on such a site answers `422` with *Auto-fetch can't
  sign in to `<site>`, so it takes no session for it.*;
- *Added 2027-01-01 (DEB-11810, FR-10.2):* each fetcher in `GET /api/autofetch` carries `attention`. It is null when
  the row needs nothing from the admin. Otherwise it is `{kind, sentence}`:
  - `kind` is `"sign_in"` or `"waiting"`;
  - `sentence` is FR-10.2's sentence, written by the server. The admin draws it as given and derives nothing.

  No migration is needed: `state` is an existing text column. The server fills `attention` in the order FR-10.2's *Which shows* gives. `"sign_in"` follows `state:
  "needs_sign_in"`, which is a new value of the existing `state` field. `"waiting"` follows the waiting items already
  on the view. `state`, `stateReason`, `waiting` and every other field keep their names, types and meanings. This is
  an added field, admin-only, and not on the Ravilo wire. *Try again* is the existing `POST /api/autofetch/{id}/run`,
  so there is no new route. The Dashboard rows come from the existing dashboard route;
- `POST /api/autofetch/{id}/items/{itemId}/number` `{season, episode}` and `…/propose`;
- `GET /api/autofetch/queue/{episodeId}/still/{n}`, `POST /api/autofetch/queue/{episodeId}/submitted`.
- *Added 2026-11-01 (DEB-2477):* `POST /api/autofetch/queue/{episodeId}/still/{n}` `{at}` cuts still `n` again at `at` seconds
  (FR-9.4's *Pick a different moment*), and answers `422` when no frame can be cut there.
  `GET /api/autofetch` also carries the queue (not the cleared rows) and, on each site, how many fetchers it stops. The retention
  preview answers `{deletes, keeps, onPage}`: what the next run would delete, how many of the listing's items it keeps, and how
  many the page lists. The screen words those counts and adds none of its own (FR-16.1).

The admin renders server-pushed state only.

### FR-13 — Configuration

`[autofetch]` in `config.toml`: `enabled` (default **false**; off means no fetcher runs and no investigation starts).
Fetchers, recipes, sites' state and the queue live in the database, not in `config.toml`. The pacing numbers of FR-2.3 are constants in code, not
settings: a household that wants to fetch faster than a site allows is not a case to support. Ignoring `robots.txt`
is a setting on each fetcher (FR-2.8), not in `config.toml`, and it changes none of those numbers (amended 2026-11-04,
DEB-3591).
*Amended 2026-11-05 (DEB-3695):* `[ai.autofetch] max_turns` (default 12, from 6 to 30) is the investigation's step
limit (FR-5.10). It is edited on the job's card, like the job's other settings, and it changes none of FR-2.3's
numbers. FR-5.1's 20 reads stay a constant. *(Amended 2026-12-20, DEB-8850: 60 with the sandbox on, FR-17.13.)*

*Amended 2026-12-17 (DEB-8850):* `max_turns` is 40 by default, from 6 to 100 (FR-17.9). `[ai.autofetch] repair`
(`true` by default) turns FR-17.8's repair of a broken run on or off for every fetcher.

### FR-14 — Design work this file needs

Round 2's design stands. Three additions are not drawn, and the CSS is not promoted:

1. the *Site stopped* and *n items waiting for a number* row states (FR-10.2);
2. the proof line and the accept ticks on the review state (FR-10.1);
3. a still, non-animated *Investigating* step marker, and the promotion of `ai.css` into the production stylesheets
   with its `SCOPED_FILES` row and wrapper class (round 2's `MANIFEST.md`).

Those are one round for Rannvá, briefed from this file, with the stand-in corpus only.

4. **Added 2026-10-27 (DEB-2626):** the page-only tick, the page-only review state, the **Keep** control on the
   review state and on the open row, the deletion lines, and the list row's retention note (FR-10.6). The round of
   items 1–3 has already been drawn and promoted, so this one is a small addendum round of its own. It must land
   before slice 3 builds the Fetchers tab. Slice 2 needs no picture.

### FR-15 — A page-only fetcher (amended 2026-10-27, DEB-2626)

A programme the household wants may never reach TMDB (owner, 2026-10-27). A **page-only** fetcher is one saved with
no TMDB id, on purpose. Everything in this file holds for it except what this FR changes.

1. **Chosen, never inferred.** The admin ticks *This programme is not on TMDB* (FR-10.6), and the investigation is
   started with `pageOnly: true`. A blank id without the tick is refused: *Auto-fetch needs a TMDB id, or tick "not on
   TMDB"*. So a forgotten id never makes a page-only fetcher. A page-only fetcher stays page-only. Giving it a TMDB id
   later means making a new fetcher (*Non-goals*).
2. **What still holds:**
   - FR-3.1's page test: a listing with one item and no recurrence is *Not a series*;
   - FR-3.2, FR-3.3 and FR-3.5;
   - the whole of FR-2;
   - FR-6, with FR-4.5's numbering when the recipe uses `date`.

   FR-3.4's Sonarr check uses the target folder's path only, because there is no id to look up.
3. **The series' own metadata comes from the page.** The recipe's `series` block (FR-4.1) says where the programme
   page gives its name, description and image. They are read at save and on *Re-investigate page*, never on a
   scheduled run, so a run asks the site for nothing more than the listing.
   - **Name.** It fills the review's *Name* field. The admin may edit it. What is saved becomes the series folder's
     name and `tvshow.nfo`'s title.
   - **Description.** It is the `tvshow.nfo` plot, verbatim or empty.
   - **Image.** It becomes the series poster. It is downloaded once from a host recorded in `source`, and never
     upscaled.

   No TMDB, IMDb or TVDB id is written (`NfoWriter.buildTvShowXml` already writes those only when present). The page's
   name and description are never translated, shortened or joined, just as FR-8.2 rules for episodes.
4. **An episode's metadata is always FR-8.2's.** Its title and overview are the page's words, verbatim or empty. Its
   air date is the item's published date. They live on the fetcher's item row in jellystructure's database (FR-8.3),
   and reach the library only through the NFO jellystructure writes.
5. **Nothing asks TMDB about it, ever.**
   - A series fed by a page-only fetcher is marked as such in the database. The scan reads the mark: it never
     searches TMDB for that series, and never takes a TMDB id for it from Jellyfin's provider ids.
   - The metadata re-pull and the season sync leave its episodes alone. The scan takes each episode's title, overview
     and air date from the fetcher's item row, matched by the placed path.
   - Today a series with no TMDB id is searched by its title (`Scanner.kt:589-590`, and the re-pull at `:1365`). A
     short programme name can match a stranger's series on TMDB, and that match would overwrite the page's words.
     This mark is FR-8.4's marker made permanent and moved up to the series.
   - *Metadata & artwork* still writes the NFOs and the thumbnails, from that text.
6. **FR-9 does not apply.** A page-only fetcher's episodes never enter *Not on TMDB yet*, and nothing re-checks TMDB
   for them. FR-8.4 does not apply either: there is no TMDB arrival to wait for. A permanent queue of a daily
   programme, emptied again by retention, would only be noise.
7. **The thumbnail follows FR-9.4's rule.** The engine picks frames by FR-9.4's rule and writes the first as the
   episode's `<base>-thumb.jpg`, the still Ravilo already serves (R133). There are no three stills to choose from and
   no *Pick a different moment*, because those belong to the queue. The page's own image is the programme's, never an
   episode's.
   - **Amended 2026-11-24 (DEB-5432, owner's answer on card `92d6b313`): under `datetime`, the lead story.** A
     programme that airs several times a day is a news bulletin. Its episode is the whole bulletin, and its title is
     the bulletin's lead story. A frame from the middle shows whichever story is on air then, so the picture matches
     a different headline from the title. Under `datetime` numbering, for a file longer than 150 s, the engine tries
     90 s, 120 s and 150 s first. That is past the opening headlines and still outside FR-9.4's first minute. Each try
     is kept only if it passes FR-9.4's black-frame check. If none passes, the engine falls back to FR-9.4's order.
     Under `date`, `source` and `mapped`, and for a shorter file, nothing changes.
     - Only episodes placed or replaced after the change get the new frame. Episodes already placed keep their
       thumbnails until FR-16's retention ages them out, and no run re-cuts them.
     - Rejected: finding the lead story by scene detection or by reading the caption. Both are guesses that cost more
       than a fixed early moment, and the moment is right for the common shape of a bulletin.
8. **The proof (FR-4.2) without TMDB.** All of these must hold:
   - the listing yields at least two items, each with a link and with either a title or a published date;
   - every item maps to exactly one identity, and no two items to the same one. For a `ytdlp` listing whose entries
     carry no date, this holds for the items the proof dated (FR-4.1's *An item with no date*, amended 2026-11-02,
     DEB-3405);
   - one manifest probes;
   - the `series` block yields a non-empty name.

   The TMDB agreement check is skipped. Q1's *proven* has nothing to decide, because nothing goes to the queue.
   `mapped` numbering is not offered, because it maps onto TMDB's episodes. The numbering is `source` or `date`,
   or `datetime` for a programme that airs more than once a day (FR-4.5, amended 2026-11-04, DEB-3567).
9. **The investigation (FR-5).**
   - The `tmdb_series` tool is not offered.
   - The model is told the fetcher is page-only, and that it must find the `series` block.
   - For this fetcher, FR-5.2's line reads: *the page URL and what this server read from that site during the
     investigation. Nothing from TMDB, and nothing from the library.*

### FR-16 — Retention: keep the newest N (amended 2026-10-27, DEB-2626)

Owner, 2026-10-27: *"support for some max number of episodes"*, and *"Let's make 12 the default, but this should be a
configuration within the auto-fetcher setup"*. Until now nothing in this file deleted a file (FR-6.8). This FR is the
one path that does, and its rules are what make that safe.

1. **The setting.** Each fetcher has **Keep**: *All episodes*, or *The newest N* (an integer from 1 to 999, 12 when
   first shown). Under *The newest N* there is one more choice, **Also delete an episode once it leaves the page**.
   - It is set on the review state and edited later on the fetcher's open row (FR-10.6). It is stored on the fetcher
     (FR-4.1's `retention`), and editing it does not need *Re-investigate page*.
   - **The default depends on the fetcher.** A page-only fetcher starts at *The newest 12*, with *leaves the page* on,
     so its folder is what the page lists. A TMDB fetcher starts at *All episodes*. On a TMDB fetcher, retention is
     the admin's choice, never a default. A default that deleted a series' back-catalogue would be a break every
     viewer of that series notices. When the admin chooses *The newest* on a TMDB fetcher, *leaves the page* starts
     **off** (added 2026-10-27, DEB-2631): a TMDB series' older episodes scrolling off its page is not evidence the
     household is done with them.
   - Before a change is saved, the server counts what it would delete at the next run (FR-12's preview). The screen
     shows that count, and never a count of its own.
2. **It deletes only what this fetcher placed.**
   - Every placed episode is recorded on the fetcher's item row: the placed path and the item id. Retention considers
     only those rows.
   - A file a processing feature rewrote in place under phase 311's swap is still the fetcher's, because its path is
     unchanged.
   - When the recorded path no longer holds a file, the row is released and nothing is deleted. That covers a file
     moved or renamed by hand, and one deleted by someone else.
   - A file placed by hand in the same folder is never counted and never deleted, whatever its number. Neither is
     anything another fetcher placed.
   - *Amended 2026-11-05 (DEB-3695):* a row whose episode a re-upload replaced is `replaced` and has no placed path, so
     retention never counts it. A row FR-4.5 re-filed keeps being the fetcher's under its new path.
3. **What *the newest N* means.**
   - The episodes are ordered by air date (the item's published date), newest first, and ties go by listing order.
   - N counts episodes **in the library**, not items on the page. A download that failed never makes room by deleting
     an older episode, so the folder never drops below the N it already had.
   - Episodes past the N-th are deleted at the end of the run.
4. **What a run downloads.** Only an item that is among the newest N of everything this fetcher knows: the episodes it
   has placed that are still in the library, together with the items on the page, ordered as in FR-16.3.
   - A first run on a page with 64 items and *the newest 12* downloads 12. It never downloads 20 and then deletes 8.
   - An episode retention deleted is older than the N the fetcher still holds. So it is never downloaded again, and no
     separate mark is needed (FR-6.1).
   - Raising N lets older items that are still on the page back in at the next run. That is what raising it means.
     Lowering N deletes at the next run, and the preview has already said how many (FR-16.1).
5. ***Leaves the page.*** When this is on, an episode whose item is no longer in the listing is deleted, but only when
   **all** of the following hold, so a bad read can never empty the library:
   - the listing was read in full in this run: a `2xx`, parsed by the recipe, every page of a paged listing read;
   - the listing yielded at least one item;
   - at least one of its items is one this fetcher has already placed, so a listing that shares nothing with the
     library is a changed page (FR-2.6, *Needs re-investigation*) and deletes nothing;
   - the item was missing from this read and from the previous full read, at least 6 hours apart, so one odd read
     deletes nothing.

   A failed read, a blocked site (FR-2.5), a `429` (FR-2.4), an empty listing (FR-2.6) or a run stopped part-way is
   never evidence that something has gone. Such a run **applies no retention at all**, neither rule. *The newest N*
   needs no page evidence, but it still waits for a run whose listing read succeeded.
6. **How a file is deleted.** jellystructure has no delete path for a library file today. The only deletion that tells
   Jellyfin is Dolby Vision version removal (`FileFixService.runRemove`, `filefix/FileFixService.kt:637`, notified at
   `Main.kt:520-526`). This slice builds one, modelled on it.
   - **What goes.** The episode file, and exactly the sidecars jellystructure wrote for it: its `<base>.nfo` and its
     `<base>-thumb.jpg`, named in full and never matched by a prefix. A season folder is removed only when nothing is
     left in it except jellystructure's own empty `.jellystructure/` work folder.
   - **What happens after.** The episode leaves jellystructure's database. Jellyfin is told by path with
     `"Deleted"`, the same call FR-6.7 makes with `"Created"`. The title's history records it, as `runRemove` does.
   - **Never while it plays.** An episode open in a playback session on any device is never deleted. It waits for the
     next run, and that includes *Run now*.
   - **Each deletion is recorded.** It is a line on the fetcher's run record (*−1 · S2026E286 (2026-10-13) · newest 12
     kept*, or *· left the page*) and a line under the run's Activity entry (FR-11). A deletion that fails is a line
     too. It is retried at the next run, and is never retried in a loop.
7. **It is never a notification.** A deletion is the setting doing what it says. The run record and Activity are
   where it is seen. A run that wanted to delete and found that it could not, because of one of FR-16.5's guards, says
   so on its run line: *left the page: not deleted, the listing could not be read in full*.

### FR-17 — The agent: a sandbox of its own, and a run that repairs itself (amended 2026-12-17, DEB-8850)

> Owner, 2026-12-16 (DEB-8850), on a screenshot of a DR investigation that ended on yt-dlp's *No video formats
> found!*: *"Once again this didn't work. We want it to be AI based, so it won't have issues. The AI should even be
> able to generate scripts or install use cli tools or run docker commands or whatever. So it will work. It should
> always work, even when unexpected things happen."*

**What happened (2026-12-17).** DR now plays that programme only to a signed-in viewer. Its play button reads *Log ind
for at afspille*, and pressing it in a browser goes to DR's sign-in. The programme has no DRM and no geo restriction.
DR's API still gives the anonymous token a clear HLS address, and that address answers `404`. This happened on both
listed episodes and for every device profile tried. An older DR programme's address answers `200` from the same
server. yt-dlp's DR reader always uses the anonymous token and has no cookie or login support, both in the pinned
2026.10.26 build and in 2026.12.12. So no yt-dlp upgrade fixes it, and neither does FR-3.6's pasted session. FR-3.6
gives *Needs a sign-in* only after a `401` or `403`, so the screen showed yt-dlp's message. This is the third time a
change at DR has needed an amendment and a build (DEB-3831's double slash, DEB-3838's `400`, now this). A fixed tool
list and a fixed recipe format break whenever a site changes in a way they did not foresee. The owner's answer is to
let the AI work the site out with real tools.

1. **The sandbox.** The investigation gets a container of its own, separate from the backend's.
   - **What is in it.** Python 3, Node, ffmpeg and ffprobe, a current yt-dlp (the model may upgrade it, nightly
     included), and Playwright with Chromium. The model may install anything else with `pip`, `npm` or a downloaded
     binary into the sandbox's own home.
   - **How it runs.** It runs as a non-root user. Each fetcher has its own workspace, which holds its script recipe
     (FR-17.4) and whatever that script installed. An investigation that does not end in a saved recipe leaves nothing
     behind.
   - **What it cannot touch.** It holds no library, no database, no `/config`, no API key and no Jellyfin. It has no
     Docker socket. It reaches the internet only. It never reaches the house network, the server, the backend or
     Jellyfin: every private, link-local and carrier-grade range is refused. Where the container runs, and how that
     refusal is made, is the estate's answer (Munin).
   - **Limits.** CPU, memory and disk are capped. A command stops after 5 minutes unless it asks for up to 30. A whole
     investigation stops after 45 minutes of wall-clock time, and ends as *Out of steps* with that reason.
   - **Rejected: Docker on the server for the model.** Access to the server's Docker is root on the host that serves
     prod to viewers outside the household. A model that reads arbitrary web pages must not hold that. Everything
     Docker would give the model (any tool, language or version), it gets inside the sandbox.
2. **The tools.** `fetch`, `probe` and `tmdb_series` stay as FR-5.1 has them. The model gains three more:
   - `shell(command, timeout)` runs in the sandbox. It answers with the exit code and the last 30 kB of output.
   - `write_file(path, text)` writes a file inside the fetcher's workspace.
   - `prove(recipe)` runs FR-4.2's proof on a recipe and answers with the proof's report, the same words a refused
     answer gets today. It is how the model tries a recipe before answering. A recipe that is answered is still proved
     again, and is accepted only if that proof passes.
   - The system prompt names the job: find how the videos reach a viewer, with whatever tools that takes. Use the
     browser when the page is built in one. Prefer a declarative recipe when one can say it, and write a script recipe
     when none can. Stop at DRM.
3. **Every request still goes through the site's lane.** The sandbox's only way out is an outbound proxy that the
   backend runs. That proxy applies FR-2 to every request: the pacing, the request cap, `robots.txt` (unless the
   site's tick says otherwise) and being blocked. It also records each host the way FR-2.7 does for the recipe.
   - Package registries and release downloads (PyPI, npm, GitHub releases) go through the same proxy on a fixed
     allowlist. They are not counted as requests to the site.
   - At a run, the proxy lets through only the recipe's recorded hosts and that allowlist.
4. **A script recipe.** Today's recipe kinds stay, and FR-4.1 gains `script` for `list.kind` and `media.kind`.
   - **What it holds.** The files the model wrote (200 kB at most in all), the command that runs each part, and the
     install steps that set its tools up in a fresh workspace.
   - **The listing part** prints one JSON object per item, with the fields FR-4.1's listing yields: id, title, link,
     and the number, date and duration where the page has them.
   - **The media part** is called with one item and a staging path. It writes one media file there, or prints a
     manifest URL for the engine's own ffmpeg to read.
   - **Everything else is the engine's, as before.** The proof against TMDB or the date (FR-4.2, FR-4.3, FR-4.5), the
     DRM refusal (FR-3.3, now also read from the produced file's encryption markers), the file checks and the language
     tag at the engine's mux (FR-6), atomic placement over nothing, retention (FR-16) and Activity. Nothing a script
     writes reaches the library except through the engine.
   - The review (FR-10) shows a script recipe's header as *script · `<n>` lines · `<tools>`*, in the place of the
     selectors. It uses the existing recipe block's classes.
5. **The engine keeps today's recipes.** A fetcher saved before this amendment runs as it does now. Its `ytdlp` parts
   still use the backend image's pinned yt-dlp (FR-6.3) until a re-investigation or a repair (FR-17.8) saves a new
   recipe.
6. **The session stays out of the model's sight.** FR-3.6's promise holds: a signed-in page never reaches Anthropic.
   - The model's `shell`, `fetch` and `probe` run **without** the site's session.
   - The session exists only when the engine runs a script recipe, in the proof (including `prove`) and in a run. It
     is a `cookies.txt` file at a fixed path in the sandbox, readable by that run and removed after it.
   - Everything a proof or a run reports back to the model is scrubbed first: every cookie value, every
     token-shaped string (three base64url parts joined by dots, or any value of 24 or more characters that matches a
     header the session produced) and every e-mail address.
   - The model writes a script that uses the session without ever reading what it holds. The prompt tells it the
     session's path and that the session is set.
7. **A sign-in wall is found, not guessed (amends FR-3.6's *Only on proof*).** A read also counts as refused for a
   sign-in when the proof's anonymous media read fails (any `4xx`, or a reader that finds no playable format) on at
   least two items the listing yields, and the model has answered `needs_sign_in`. A page whose media plays to the
   anonymous viewer still never counts, whatever its text says. That keeps DEB-3831's case: DR's news page served its
   videos anonymously despite the text. With a session pasted, the investigation that follows runs its proof with that
   session (FR-17.6).
   - **Another program's message is never the reason on screen.** A failed state's sentence is the server's, naming the
     step and the site, as in FR-10.4. A message from yt-dlp, ffmpeg or a script goes to the autofetch log only. The
     bug report still leaves it out, as FR-10.4 says.
8. **A run that breaks repairs itself.** When a scheduled run or *Run now* fails, the agent starts by itself. It starts
   from the saved recipe as FR-5.11 describes, with the run's failure in the server's words and the same tools. A run
   fails here when its listing yields nothing or falls below FR-4.2's floor, when the media read fails on every new
   item, or when a script part exits non-zero.
   - **Not for these.** A site stopped for being blocked (FR-2.5), a session that has run out (FR-3.6), DRM, Sonarr
     taking the series (FR-3.4), or the job's spending limit (phase 270). Each of these still stops as it does today.
     *(Amended 2027-01-01, DEB-11810: on a site with a reader the team wrote (FR-17.15), the repair's reader try costs
     nothing and runs first. It runs whether or not AI is on and whether or not the month's limit is spent. The AI
     switch, the key and the limit gate only the model's part, which starts after the reader fails, exactly as
     today. `[ai.autofetch] repair`, the once-a-day guard and the free investigation slot still gate the whole
     repair. Today, `Investigations.failed` returns before the reader when the month is spent, and the investigation
     fails at `ai.settings()` before the reader when AI is off. So a DR fetcher in a spent month never learns it
     needs a sign-in, and it never reaches FR-3.6's* Can't sign in.*)*
   - **At most once a day.** There is one repair per fetcher in 24 hours, on the job's model. It counts against the
     job's limit like any investigation. `[ai.autofetch] repair` (on by default) turns it off for every fetcher.
   - **Saved without asking only when nothing moves.** If the repaired recipe proves, and every item this fetcher
     already placed gets the same season and episode (or date) it has today, the recipe is saved. The run is tried
     again at once. Activity says *Auto-fetch repaired `<fetcher>`: `<step>` changed on `<site>`.*
   - **Otherwise it waits for the admin.** The proposed recipe waits in the fetcher's open row as the review state,
     with *Keep* and *Re-investigate page* (FR-10). The run's failure stands, and Activity says *Auto-fetch found a
     repair for `<fetcher>` that changes its numbering. It waits for you on AI ▸ Fetchers.*
   - This replaces the non-goal *a model call on a schedule* for this case only.
   - *(Amended 2026-12-22, DEB-8850: a repair that ends* Needs a sign-in *says so in Activity, and the fetcher gets no
     further repair until a session is saved for its site; FR-17.16.)*
9. **More steps.** FR-5.10's `max_turns` is 40 by default and may be set from 6 to 100. A saved value stays as it is.
   *(Amended 2026-12-20, DEB-8850: a value below 40 saved before FR-17.14's build is raised to 40 once; FR-17.14.)*
   FR-5.9's notice, its two correction turns and FR-5.4's worst case follow the setting as before.
10. **What leaves the house** (FR-5.2's line for phase 270, FR-270-8, gains): *what the investigation's sandbox printed,
    with every session value, token and e-mail address removed.* Nothing from the library, as before.
11. **What can never "always work".** DRM is refused always (FR-3.3), and the sandbox holds no decryption module. A
    site that plays only to a signed-in viewer needs the admin's session once (FR-3.6), and a new one when that runs
    out. No password is stored, and the model never works a sign-in form. Both stay true. *(Amended 2026-12-22,
    DEB-10143: a site whose sign-in lives on a host of its own takes no session at all, and its *Needs a sign-in* is
    final; FR-3.6* A sign-in auto-fetch cannot take*.)*
12. **The log says where the session went, and `needs_sign_in` waits for a proof that had it (amended 2026-12-19, DEB-9293, on
    DEB-9097's finding).** DR's episode page ended *Needs a sign-in* with the owner's session stored, and the backend log could not say whether
    the session had run out or never reached a read. Two things follow.
    - **A line per read, per script run and per script request**, in the autofetch log (`INFO`, never in Activity), with no value and no cookie name:
      - an engine read (a page, listing or API request in a lane): `read <host><path> · session attached (n cookies) | not attached (<why>) · status <n>`.
        The address is host and path, never the query. *Why* is one of: this view sends none, no session is stored, the host is not one the session may
        go to, no stored cookie matches the host, all matching cookies have run out. A redirect adds its own note.
      - a script part: `the listing|media script in <workspace> ran · session placed (n cookies) | no session placed (<why>) · exit <n>`.
      - a request a script makes through the sandbox proxy on a site's lane: `script request <host><path> · session placed in the sandbox | not placed ·
        cookie or authorization header sent | no cookie or authorization header sent · status <n>`. A `401` with the header sent and the session placed
        says the session was offered and refused; with no header sent, the script did not use it.
    - **`needs_sign_in` with a session stored (and the sandbox on) is accepted only after a proof that had the session attached was itself refused
      for a sign-in.** The model's own `fetch`, `probe` and `shell` send no session (FR-3.6, FR-17.6), so their `401` is the anonymous read's answer
      and no proof that the stored session fails. Until such a proof, the answer is refused on one of FR-5.9's correction turns, with the sentence
      *A session is stored for this site, and none of your own reads sent it, so their refusals do not show that it fails.* and the instruction to write a
      script recipe that reads `/tmp/session/cookies.txt`, `prove` it, and answer `series` if it proves. The opening message's session line says the
      same in one more sentence. A site with no session stored, or no sandbox, is unchanged.
      *(Amended 2026-12-22, DEB-8850: a `try_script` request that sent the session opens this gate too, and the
      instruction asks for that, not for a whole script recipe; FR-17.16.)*
    - **Not in this amendment.** The cap passing (a control run ended at turn 26 of 24) and the cost of two investigations ($9.76 together) are
      their own rows; nothing here changes either.

13. **A budget that fits an agent (amended 2026-12-20, DEB-8850, on DEB-9297's finding).** With the owner's session
    reaching DR (`session attached (12 cookies) · status 200`), the DR investigation wrote a script recipe. It then
    ended *failed* with *The listing script exited with 1.*, on turn 23 of 24, having used 20 of 20 site requests. The
    script had failed on an answer it did not parse. The budget, not the site, ended the run. FR-5.1's 20 reads were set
    for a model that only `fetch`es pages. Since FR-17.3, the 20 also counts every request a script makes in `prove`, so
    each try of a script spends the reads that the next correction needs.
    With the sandbox on, three things change. Without it, nothing changes.
    - **60 reads for the model's own tools.** `fetch`, `probe` and the requests made by `shell` share a cap of 60
      (FR-5.1's 20 without the sandbox). The run line reads *site requests: n of 60*.
    - **A proof's requests are the engine's.** The requests a script part makes during `prove` or during the proof of an
      answer never count on the 60, just as the saved recipe's proof never counted on the 20 (FR-5.11). Each proof
      may make at most 30 requests. More than that refuses the proof with *the script made more than 30 requests in one
      proof*. That refusal goes back to the model like any other.
    - **FR-2.3's 25 per investigation does not apply.** Every request is still paced on its site's lane (one every 10 s,
      or the site's `Crawl-delay`), with `robots.txt` (unless ticked), the back-off and the stop on a block. FR-17.1's
      45 minutes of wall-clock time bounds the whole investigation.
    - **A script that fails is a correction, never the end.** A script part that exits non-zero, or leaves no item or no
      file, refuses the proof. The model reads the exit code and the last 4 kB of the script's error output, scrubbed as
      FR-17.6 says. The answer uses one of FR-5.9's correction turns, so it gets that turn even when it was answered on
      the last turn. Only when no correction is left does the investigation end on the proof's reason. *The listing
      script exited with 1* on turn 23 of 24, with corrections left, is the defect this closes.
    - Unchanged: `max_turns` (a value saved on the card stays), the 20 episodes per run, the per-site pacing, the
      spending limit, and a run, which has no request cap (FR-2.3).

14. **The agent tries with the session, keeps what it learned, and has the steps for it (amended 2026-12-20, DEB-8850,
    on DEB-9490's finding).** On the DEB-9474 build, the DR investigation stopped at *24 steps, its limit, while on
    Find how the videos are served*. It had used 57 of 60 reads, and the review was never reached. All 55 of its script
    requests went out without the session, because the model's own tools never carry it (FR-17.6). The only way it
    could see what DR answers a signed-in viewer was `prove`, and `prove` wants a whole recipe. So it probed DR
    anonymously until the steps ran out. It also started blind: DEB-9297's run, the day before, had written a script
    that reached DR with the session, and nothing of that run was kept. Three changes, all with the sandbox on only:
    - **`try_script(path, args)`.** A tool that runs one script from the fetcher's workspace the way a proof runs a
      script part: the session is placed (FR-17.6), the requests go through the proxy on the site's lanes, and they
      count on that call's own 30 (FR-17.13), never on the 60. It answers with the exit code and, scrubbed as FR-17.6
      says, the last 4 kB of standard output and the last 4 kB of error output.
      - This is how the model sees a signed-in answer without the session ever being in its hands. It is the same
        channel FR-17.13 already opened for a failing script's error output.
      - The prompt tells the model to print the shape of an answer (status, keys, hosts and paths), never the body of
        an account or profile endpoint. The scrub still removes every cookie value, token and e-mail address whatever
        the script prints.
      - FR-3.6's *a signed-in page never reaches Anthropic* now reads: *no signed-in page is sent whole. What reaches
        the model from a signed-in read is what a model-written script printed, at most 8 kB per call, scrubbed.*
      - `try_script` is one step, like any tool. At most 15 calls are allowed per investigation.
    - **What an investigation learned is kept for the site's next one.** When an investigation on a site ends in any
      way other than a saved recipe (failed, out of steps, *Needs a sign-in*, discarded), the engine keeps three things
      for that site (FR-2's registrable domain):
      - its last script files, at most 200 kB, as the model wrote them;
      - the list of hosts and paths its reads and script requests reached, each with its status and whether the session
        went with it. These are FR-17.12's log lines, with no query and no value;
      - the ending's reason.
      The next investigation on that site, of any fetcher, starts with all three in its opening message, under *An
      earlier investigation on this site got this far*. The scripts are in its workspace before turn 1. Only the
      latest is kept, replaced by the next. *Forget session* (FR-3.6) also forgets it, and a saved recipe clears it.
      Nothing in it is a model's prose.
    - **The step limit fits an agent.** A value of `[ai.autofetch] max_turns` below 40 that was saved before this build
      is raised to 40 once, at the first start of the build. It was chosen under the 6–30 bounds, for a model that
      could only `fetch`; prod's saved 24 is such a value. After that, a value the admin saves stays as it is
      (FR-17.9). This replaces FR-17.9's *A saved value stays as it is* for that one rewrite. The Activity line says
      *Steps per investigation raised from 24 to 40 for the AI's new tools.*
    - Unchanged: the 60 and the 30 (FR-17.13), the 45 minutes, the pacing, and the spending limit. The two correction
      turns past the limit (FR-5.9) still apply.
    - **How it is built (2026-12-21, DEB-9621).** `try_script`'s `args` is a list of strings, each handed to the script
      quoted, never a shell line; the interpreter follows the extension (`.py` Python, `.js`/`.mjs`/`.cjs` Node, `.sh`
      bash), and any other file is refused. The session goes to the page's own host and to the hosts of its registrable
      domain that the investigation has seen. What is kept is written when a sandbox investigation ends, whatever the
      ending (a stopped one and one that reached the review too), and only when it wrote a script or reached a host; one
      that learned nothing leaves what the one before kept. The scripts it was handed stay its own, so they carry on to the
      next. The opening message holds each script's text up to 20 kB in all; every script is in the workspace. The raise of
      `max_turns` is marked in the database (`autofetch_once`), not in the file, and happens at the first start with the
      sandbox on; a save that fails is tried again at the next start.
    - **The session working is a measurement the model is told (2026-12-21, DEB-9662, on DEB-9652).** On the DEB-9621
      build both DR samples ended *Out of steps* on *Find how the videos are served* with no proof. In the first, the
      model's `try_script` calls had already got DR's videos API to answer `200` with the session sent, and at turn 38
      it still answered `needs_sign_in`; the refusal said only that none of *its own reads* sent the session, which
      told it nothing it could act on. In the second, 42 of 44 reads were anonymous probes and two were `try_script`.
      *(Amended 2026-12-22, DEB-8850: the premise was wrong. The stored session held no sign-in cookie (DEB-9750), so
      those `200`s were not signed-in answers and `needs_sign_in` was right. The engine still records such a request.
      FR-17.16 replaces the sentence in the second bullet below and the refusal in the third.)*
      With the sandbox on and a session stored:
      - **The engine counts what the session opened.** A request made with the session placed (in `try_script` or in a
        proof) that got a `2xx` and whose path is not a page asset (a script, style, image or font file) is recorded,
        by host and path, with its status. This is the engine's measure, never the model's.
      - **`try_script` says so.** A call in which such a request was made ends its answer with *Your script reached
        `<host><path>` with the session and got `<status>` (measured by the engine). The session works here. Write the
        recipe from that script and `prove` it.*
      - **`needs_sign_in` is refused with that sentence** once any such request was recorded, in place of FR-17.12's
        *none of your own reads sent it*, which stays for an investigation that has none.
      - **Once, at half the steps,** a run that has not yet called `prove` is told, at the end of a tool answer, the turn
        it is on and: the sentence above when a request was recorded; else, with a session stored and fewer than three
        `try_script` calls, that only `try_script` and `prove` place the session and the model should run its scripts
        with `try_script` now; else to stop probing, write the recipe and `prove` it. FR-5.9's notice three turns
        from the end takes its place when both fall on one answer.
      - **The earlier investigation's record says the same.** With a session stored, the opening message's *earlier
        investigation* text adds: *run a kept script with `try_script` before reading anything with your own fetch,
        probe or shell, which send none.*
      - **The bug report names the verdict.** *Refused turns* names the verdict the model gave (`needs_sign_in`,
        `videos_not_found`, `not_a_series`), where it named `not_a_series` for every one of them.
      - Tested by `TryScriptTest` and `InvestigationBugReportTest`, which run in `:linuxX64Test`. Whether DR's investigation
        now reaches the review is QA's, on prod.

15. **A site reader we wrote, as the agent's starting point (amended 2026-12-21, DEB-8850, on DEB-9652 and DEB-9647).**
    Four DR investigations reached no review: DEB-9097, DEB-9297, DEB-9490 and both DEB-9652 samples. Together they
    cost about $40. In DEB-9652's first sample the model's own `try_script` calls got DR's videos API to answer
    `200` with the session sent, and it still did not turn that into a recipe in 40 steps. Meanwhile DEB-9647 found the
    cause is wider than one page. Around 2026-12-04 DR moved DRTV to `api.drtv-platform.dr.dk`, and sign-in is now
    mandatory for every on-demand video (`mandatoryLoginEnabled: true` in DR's public `/api/config`, upstream yt-dlp
    #18212, open). Every DR fetcher has placed nothing since, both the household's series fetcher and its date-numbered
    news fetcher. A model that has to rediscover a broadcaster's sign-in flow from nothing, at about $9 a try, is
    the wrong tool for the first time. It is the right tool for every time after that.
    - **A seed per site.** The repository may carry a **site reader** for a registrable domain: a script recipe's
      `list` and `media` parts and their install steps, as FR-17.4 defines them, written and tested by an engineer. It
      lives under `autofetch/seeds/<domain>/` in the backend's resources. Its tests run in CI against a stub of the
      site's API, with no real titles. The first is `dr.dk`. It covers a series or season page and a date-numbered
      programme page, and it uses the stored session through the sign-in flow DR's own web player uses.
    - **Tried before turn 1.** An investigation on a site that has a seed proves the seed against today's page, with
      the session, before any model call, as FR-5.11 does for a saved recipe. These reads are the proof's own: not on
      the 60, and no turn spent.
      - If the seed proves, the investigation goes on to the series and numbering steps with the seed as its recipe.
        The model is used only for what the seed does not answer, such as FR-4.3's mapping.
      - If the seed fails, the model starts with the seed in its workspace, the proof's refusal in its opening message
        (*The team's reader for this site failed today: <reason>*), and FR-17.14's kept record. Its job is then to
        repair the seed, not to start blind.
    - **A broken run starts there too.** FR-17.8's repair of a fetcher on a site with a seed tries the seed first, with
      no model call, when the fetcher's own recipe fails. A seed that proves and numbers every placed episode as before
      is saved as the fetcher's recipe, under FR-17.8's rule. This is how the two dead DR fetchers come back without an
      admin.
    - **When the agent mends a seed,** the repaired script is kept as the fetcher's recipe like any other. Activity says
      *Auto-fetch repaired the team's reader for <site>.* The seed in the repository is updated by an engineer, and that
      line is the signal to do it.
    - **What stays AI.** Every site without a seed, every page the seed does not cover, the numbering and mapping, and
      every repair after a site changes are still the agent's (FR-17.1 to FR-17.14). A seed is a starting point. It
      is never a fixed reader that fails with no one to repair it.
    - **How it is built (2026-12-21, DEB-9662).** A reader is the directory `src/linuxX64Main/seeds/<domain>/`: its script
      files, a `seed.json` (the files it names, the hosts it records, the listing and media commands with `{url}` for the page's
      address, quoted, and the numbering: `source`, or for a page-only fetcher `date`), and its own `test_*.py`. A Gradle task embeds
      everything but the tests in the backend; `scripts/check-site-seeds.sh` runs the tests in CI against a stand-in of the site.
      - **Where it runs.** In `Investigator.run`, after the saved recipe's own proof and before turn 1, on a site that has a reader,
        with the sandbox on, and unless the fetcher's saved recipe still proves. Its proof is the one a model's `prove` runs
        (the proof's own 30 requests, none of the 60, no turn). A repair (FR-17.8) runs the same way, so it tries the reader before
        any model call, and FR-17.8's rule on a placed episode that would move is unchanged.
      - **It proves.** The investigation ends at the review, with the reader as the recipe, and no model call.
      - **It fails.** The reader's files are in the workspace, and the opening message says *The team's reader for this site failed
        today: <the server's reason, then the last 4 kB of the reader's error output, scrubbed>*. The model repairs it.
      - **The reader says the site refused the session.** A script that writes `SESSION_REFUSED` to its error output (exit 3) is the
        team's own proof of FR-17.12's kind: the engine marks the session refused, and when the listing yielded the floor's items the
        investigation ends as *Needs a sign-in* with FR-3.6's sentence, with no model call.
      - **The activity line.** A repair saved on a site with a reader, whose script files are no longer the reader's own byte for byte,
        says *Auto-fetch repaired the team's reader for <site>.* in place of FR-17.8's *repaired <fetcher>* line.
      - **`dr.dk`.** `drtv.py` does what DRTV's web player does, read from the player's public script and `/api/config` (client
        `283ba39a2cf31d3b81e922b8`): `login.dr.dk/oidc/authorize` with the viewer's session cookies, `response_type=code`, PKCE,
        `prompt=none`; `login.dr.dk/oidc/token`; `api.drtv-platform.dr.dk/api/authorization/exchange`; then
        `production.dr-massive.com/api/account/items/<id>/videos` with the account token, whose clear HLS address it prints as
        `MANIFEST <url>`. The listing reads the catalogue (`/api/items/<id>` and `/children`, show to seasons to episodes) with an
        anonymous catalogue token and needs no session; an episode whose `AvailableFrom` is in the future is left out. Its hosts
        include the CDN names `drod20a` to `drod29f` on `akamaized.net`, because a recipe records the host a manifest is on (FR-2) and DR varies it.
      - **The sign-in a reader needs (amended 2026-12-21, DEB-9751).** A `seed.json` may name the site's sign-in host and the
        cookies that carry the sign-in. FR-3.6's save then refuses a paste without them. The field's shape is the engineer's.
        `dr.dk`'s names `login.dr.dk` with `session` and `session.sig`, the pair `drtv.py`'s authorize step needs, as DEB-9750
        read from an anonymous `login.dr.dk/oidc/authorize`.
      - *(Amended 2026-12-22, DEB-10143, FR-3.6* A sign-in auto-fetch cannot take*.)* A `seed.json`'s sign-in host now
        marks a site that takes no session. The cookie names are no longer read, and may go with the check that read
        them. **`drtv.py`'s signed-in half goes**: the `login.dr.dk` authorize and token steps, the exchange and the
        account-token `videos` read. No session can reach it any more, it was never run against the real DR with a
        sign-in, and git keeps it. Its media step instead reads whether DRTV requires a sign-in for on-demand video
        (the `mandatoryLoginEnabled` that DEB-9647 found in DRTV's public config; the place is the engineer's). When it
        does, the step writes `SESSION_REFUSED dr.dk plays this only to someone signed in` and exits 3. FR-3.6 then
        ends the investigation at once. Otherwise it exits 5 with *DRTV no longer requires a sign-in*, and the model
        starts from the reader as above. The listing half is unchanged. The *What is measured* bullet below and the
        DEB-9713 counts line describe the half that goes.
      - **What is measured, and what is not.** The listing half was read against DR's live catalogue (anonymous). The sign-in half
        is checked only against the stand-in: nobody but the stored session's owner can run it, so the first prod run (QA's step
        below) is its first real test. `sub` is not known for a free account, so the reader asks with none, then `Subscriber`,
        `Free`, `Anonymous`. If any step differs, the reader fails with a status and a path, never a value, and the model starts
        from it as above.
      - *(Amended 2026-12-21, DEB-9713: the first real run, on prod, sent no cookie to `login.dr.dk`. Cause: a cookie with no
        expiry is stored as `0`, and the file the engine places wrote that `0` as it was; Python's `http.cookiejar` reads `0`
        as already expired and never sends it. The stored `dr.dk` session held 12 cookies, all on `dr.dk` (so all covering
        `login.dr.dk`), all with no expiry. So the session had not run out and the paste was right.)* *(Corrected the same
        day, DEB-9750: the session had not run out, but the paste was not right. It was a `Cookie:` header copied from a
        `www.dr.dk` request, and it held neither of `login.dr.dk`'s own sign-in cookies, so DR answers `login_required`
        however fresh it is. FR-3.6's amendment of 2026-12-21, DEB-9751, refuses such a paste at save.)* **The file a program is
        given** (`SessionJar.fileFor`) writes a cookie with no expiry with the expiry `4102444800` (2100-01-01): a program
        reads the file for one call and the file is removed after, so a session cookie lasts as long as the call. The
        stored text still holds `0`. `drtv.py` also reads a `0` as no expiry, whatever the engine placed. Before it asks
        `login.dr.dk`, `drtv.py` prints one line to its error output: how many of the placed cookies cover `login.dr.dk`
        and how many of those have run out, as counts, never a name or a value. `SESSION_REFUSED` says which it saw:
        *no cookie for login.dr.dk in the stored session* (none covers it), *every cookie for login.dr.dk has run out*
        (all that cover it are past their expiry), or *login.dr.dk answered <error>: the stored session has run out*
        (cookies were sent and DR refused them).
    - **The misleading refusal (DEB-9662).** When the model answers `needs_sign_in` after a `try_script` or proof read
      that **sent the session and got a `2xx`**, the refusal says so: *Your script reached `<host><path>` with the
      session and got `<status>`. The session works here. Write the recipe from that script and `prove` it.* It no
      longer says that none of the model's reads sent it. *(Replaced 2026-12-22, DEB-8850: that answer is now accepted,
      and the engine no longer says the session works; FR-17.16.)*

16. **A `2xx` with the cookies sent is not a sign-in, and the model may say the session does not sign in (amended
    2026-12-22, DEB-8850, on DEB-9750).** DEB-9750 read the stored `dr.dk` session by name. It holds twelve front-end
    cookies and neither of `login.dr.dk`'s sign-in pair (FR-3.6, DEB-9751), so it could never sign in, and no DR
    investigation ever had a signed-in read. The `200`s that DEB-9297 and DEB-9652 recorded *with the session sent*
    came from addresses that answer without a sign-in, and this file read them as proof that the session worked. The
    model's `needs_sign_in` was the right answer each time: DEB-9097's ending, and turn 38 of both DEB-9652 samples.
    FR-17.12 refused it. FR-17.14 (DEB-9662) then had the engine tell the model *The session works here* and not to
    answer `needs_sign_in`. About $40 went on investigations that were not allowed to end the way they should have.
    The team's reader found the same thing in 21 seconds with no model call (DEB-9664), because it asks the sign-in
    host and says what it was told. A site without a reader has only the model to say it. This replaces FR-17.12's
    *accepted only after a proof that had the session attached was itself refused* and FR-17.14's *The session working
    is a measurement the model is told*, as follows.
    - **The engine says what it measured, and no more.** A `try_script` or proof request that sent the session and
      got a `2xx` on a non-asset path is still recorded (FR-17.14). The sentence is now: *Your script reached
      `<host><path>` with the stored cookies sent and got `<status>` (measured by the engine). That shows the address
      answers. It does not show that the viewer is signed in: many sites answer anyone. Look at what the answer
      holds.* The half-steps note uses the same sentence. The engine never tells the model that the session works, and
      never tells it not to answer `needs_sign_in`.
    - **What the model is told to look for.** The opening message's session line adds two things. A signed-in answer
      holds what only a signed-in viewer gets, such as a media address that plays or the account's entitlement. A
      site whose sign-in host or API answers that a login is required, with the cookies sent, has refused the
      session. As before, a script prints shapes and statuses, never an account's values.
    - **`needs_sign_in` with a session stored** (and the sandbox on) passes FR-17.12's gate when any of these holds:
      - a proof that had the session was refused for a sign-in (FR-17.12, unchanged);
      - the site's reader said `SESSION_REFUSED` (FR-17.15, unchanged);
      - **new:** the engine has recorded, in this investigation, at least one `try_script` or proof request to one of
        the site's hosts on which a cookie or authorization header was sent (FR-17.12's log measure), whatever its
        status. The model has then tried with the session, and what it concludes stands.

      Before any such request, the answer is refused with FR-17.12's sentence, as today. The instruction with it
      becomes: run a script with `try_script` that reads `/tmp/session/cookies.txt` and asks the site for what a
      signed-in viewer gets, then answer again. It no longer asks for a whole script recipe and its proof.
    - **The wall itself is still proved.** FR-3.6's *Only on proof* and FR-17.7 are unchanged. Some read must have
      been refused for a sign-in, or the engine's own anonymous media read of two listed items must fail. A page whose
      media plays to the anonymous viewer never ends this way, whatever the model says.
    - **The ending says the session was tried.** When an investigation ends *Needs a sign-in* with a session stored
      for the site, by any of the three ways above, FR-3.6's sentence is: *It didn't work: `<site>` lists `<n>`
      episodes but plays them only to someone signed in, and the session stored for `<site>` did not open them. Paste
      a new one.* The view and FR-10.8's two buttons are unchanged. With no session stored, the sentence is unchanged.
    - **The log line.** That ending writes one line to the autofetch log: how many session-sent requests the
      investigation made, and the host, path and status of the last. No name and no value.
    - **A repair that ends this way** (FR-17.8). Activity says, as a warning, *Auto-fetch could not repair
      `<fetcher>`: `<site>` plays it only to someone signed in. Paste a session for `<site>` on AI ▸ Fetchers.* With a
      session stored it says *Auto-fetch could not repair `<fetcher>`: the session stored for `<site>` did not open
      it. Paste a new one on AI ▸ Fetchers.*
      - The fetcher gets no further repair until a session is saved for its site after that repair started. Its
        scheduled runs go on and fail as before, with no model call.
      - The site is not stopped: its other fetchers may read pages that play to anyone.
      - Once a session is saved, the fetcher's next failed run starts a repair at once, whatever is left of FR-17.8's
        24 hours.
      - *(Amended 2026-12-22, DEB-10143, FR-3.6* A sign-in auto-fetch cannot take*.)* On such a site no session can
        be saved, so the hold above does not apply. The repair keeps FR-17.8's one try a day. It tries the reader first,
        and while the reader says the site needs a sign-in it ends there with no model call. Its Activity warning is
        *Auto-fetch could not repair `<fetcher>`: `<site>` plays it only to someone signed in, and auto-fetch can't
        sign in to `<site>`.* It is written once, and again only after a repair of that fetcher has ended some other
        way. If the site drops its sign-in, the reader says so and the repair goes on as FR-17.8 says.
      - *(Amended 2027-01-01, DEB-11810.)* Such a repair now also puts the fetcher into FR-3.6's *Can't sign in*: its
        schedule stops, the strikes of the run that started the repair are given back, and the row, the Dashboard and
        one notification say so (FR-10.2). The Activity warning above is the state's one Activity line, so it is
        not written twice. A fetcher in that state has no scheduled runs and starts no repair, so the daily try
        above does not recur. *Try again* is the check for whether the site has dropped its wall. The reader's try
        runs whatever the month's limit (FR-17.8's amendment of this date).
    - **What it costs.** A model that gives up too early can now end *Needs a sign-in* on a site whose session was
      good, and the admin then pastes a session that was not needed. That is cheaper than an investigation that
      cannot end, and the log line says what the model had tried.
    - No route, DTO, screen, CSS class or migration: the repair's own record carries its ending, and the time a
      session was saved is already stored. Tested in `TryScriptTest` (`:linuxX64Test`). *Acceptance* 28, *A session
      that does not sign in*.

**How FR-17.1 and FR-17.3 are realised (2026-12-17, DEB-8874, on Munin's estate answer, DEB-8873).** The sandbox is a
compose service of the backend's stack. Where Munin proposes an `internal` Docker network with the backend as its one
other member, the build goes one step further: the sandbox has **no network at all** (`network_mode: none`), and the
backend and the sandbox share one directory that holds two unix sockets. That closes the open item *what the backend's
connectors bind to*: the API port is not reachable from the sandbox, because nothing but those sockets is.
- `exec.sock` is served by the sandbox. The backend sends `shell`, `write_file` and the workspace clean-up to it.
- `proxy.sock` is served by the backend. A small relay in the sandbox listens on `127.0.0.1:3128` and hands every
  request to it. The proxy answers **absolute-URI requests only**: it refuses `CONNECT`, so it never carries a tunnel it
  cannot see into. The relay ends TLS inside the sandbox with a certificate authority that only the sandbox trusts and
  forwards each decrypted request as `GET https://…`, so the backend sees, paces and counts every request, HTTPS included.
- The proxy resolves the name itself and refuses the request when any address is private, loopback, link-local,
  carrier-grade, multicast or reserved, in IPv4, IPv6 and IPv4-mapped forms. It follows no redirect: a `3xx` goes back
  to the program, whose next request comes through the proxy and is checked and paced again.
- The proxy counts each request against the investigation's request cap (FR-5.1's 20 reads, shared with `fetch` and
  `probe`) and records each host it reaches in the investigation's seen hosts (FR-2.7). Each host is paced on its own
  site's lane, with that lane's `robots.txt`, back-off and stop. Package registries (PyPI, npm, GitHub releases) bypass
  the cap and the lane and are served from a fixed list.
- What `shell` prints is scrubbed before the model reads it (FR-17.10): a token (three base64url parts joined by dots,
  the first opening like a JSON header, `eyJ`, so that a host name of three long labels is left alone) and every
  e-mail address are replaced. The session's own values join the scrub when a script runs with the session
  (FR-17.6); until then the sandbox holds none.
- `scripts/check-sandbox-reach.sh` runs the image as compose runs it and checks, from inside, that the direct
  addresses of acceptance 28 are unreachable, that the exec daemon keeps to its workspace and its limits, and that the
  relay hands the proxy an absolute-URI request for both HTTP and HTTPS. The proxy's own half is `SandboxProxyTest` and
  `SandboxWireTest`.
- `[autofetch] sandbox_dir` names the shared directory. Blank (the default) means no sandbox: `shell` and `write_file`
  are not offered, and an investigation runs as it did before. It is read when the process starts.

**How FR-17.2's `prove`, FR-17.4, FR-17.5 and FR-17.9 are realised (2026-12-18, DEB-8875).**
- **The recipe.** `list.kind` and `media.kind` each gain `script`; a recipe holds `script` (the *files*, as path and text, 200 kB in
  all; the *install* steps; the *tools* it names, for the review's header) and `list.command` and `media.command`, the shell command
  that runs each part in the workspace. All of it is data until the engine hands it to the sandbox; `RecipeValidator` refuses a
  script part with no command, a command over 2 000 characters, more than 40 files, a path that leaves the workspace and a total
  over 200 kB. A script part needs `[autofetch] sandbox_dir`: with none set, a run says *This recipe runs a script, and this server has no
  sandbox for it* and fails without a request, and `prove` and an answer with a script part are refused in the same words.
- **The model writes the files with `write_file`; the answer names them.** The answer's `script` lists the paths the engine takes from what
  the investigation wrote (the last text written to each path), so a script is never sent twice. A re-investigation from a saved recipe
  starts with the saved files written back to the workspace.
  *(Amended 2026-12-18, DEB-9126.)* In the model's answer and its `prove` call, `script.files`, `script.install` and `script.tools` are each
  **one string, an entry to a line** (blank = none), not an array: the API compiles the answer's schema to a grammar and refused it, with a 400
  on every investigation, once those three were arrays. The engine still reads an array if the model passes one; the saved recipe is unchanged.
  *(Amended 2026-12-18, DEB-9205.)* That was not enough: the API compiles the answer's schema together with the tools' calls, and the first
  model call, tools beside the schema, was still refused with the same 400 (the schema alone had been accepted, which is all DEB-9126 probed).
  `date_pattern.months` is now also **one string, a `name=month` to a line** (`nov=11`; blank = none), not an array of `{name, month}`; the engine
  still reads the array. The answer holds four arrays, which the API accepted with the six tools in the request and refused at five. Any change to the answer's
  schema is probed with the tools in the request.
- **Where a script runs.** In the fetcher's own workspace (`fetcher-<id>`; the investigation's, `inv-<id>`, for a proof). The engine writes the
  files, runs the install steps once for that content (a marker file records them), then the part's command. The listing part is
  run as `<command>` and prints JSON lines (at most 500 kB, read back in 20 kB pieces so the 30 kB tail never cuts it): `id`, `title`,
  `link`, `published` (or `date`), `description`, `image`, `season`, `episode` and `duration` (seconds). A line that is not a JSON
  object is skipped, and a listing of no lines is *the listing yields 0 videos* as for any recipe. The media part is run as
  `<command> <item.json> <staging>`; `item.json` holds that item's listing line; `<staging>` is a workspace path. It leaves one file
  there, which the engine pulls out of the sandbox (a streamed `/pull` on `exec.sock`, never a mount), or prints a last line
  `MANIFEST <url>`, which the engine reads as a manifest of the recipe's `media.script_kind` (`hls` by default; `dash`). A manifest URL
  on a host the recipe does not record is refused, as FR-4.1 says of a template.
- **Pacing.** A script's own requests go through the proxy and the lane (FR-17.3); the engine adds none. A script part that exits non-zero, or
  stops at its 5-minute limit, fails the run for the item with the exit code and the scrubbed last lines (to the autofetch log, not the
  screen, FR-17.7); the failed item follows FR-6.5's three-attempt rule.
- **Everything after the script is the engine's.** The pulled file goes through the same check as a yt-dlp download: ffprobe, audio language,
  duration against the listing, `Tracks` before the first `Cluster`, atomic placement over nothing. **DRM from the file:** before those
  checks the engine reads the produced file's encryption markers (ffprobe's `encryption_scheme`/`cenc` and a `pssh`/`tenc` box in the
  first 1 MB), and a file that carries them is refused as DRM (FR-3.3), whatever the script printed.
- **`prove(recipe)`.** The model passes the recipe object it would answer with. The server runs FR-4.2's proof on it, in the site's lane, and
  answers with the proof's report, the same sentence a refused answer gets, or *The recipe proves: N items, …*. It is a tool call, so it
  counts as a turn and its reads count against FR-5.1's cap; a recipe whose proof passes is still proved again when it is answered.
- **The review.** A script recipe's block reads *script · `<n>` lines · `<tools>`* in the place of the selectors, with the existing recipe
  classes. `n` is the lines of the recipe's files.
- **FR-5.10 / FR-17.9.** `[ai.autofetch] max_turns` reads 40 when absent and is clamped to 6..100; a save outside it answers `400`.
  A value already in the file stays.
- **Not in this piece.** The session in the sandbox (FR-17.6), the sign-in wall (FR-17.7) and the repair (FR-17.8). A script that
  needs the session therefore runs without it until piece 3.

**How FR-17.6 and FR-17.7 are realised (2026-12-18, DEB-8876).**
- **Where the session is.** `/tmp/session/cookies.txt` in the sandbox (`Sandbox.SESSION_PATH`), a Netscape file of the cookies that match the recipe's
  recorded hosts. The engine hands it to the sandbox's exec daemon with the command (`session` in `POST /exec`); the daemon writes it just before the
  command and removes it just after, **under the one lock that every command takes**, so no `shell` of the model's can run while it exists. It is there
  for a script part's own command (the listing's, the media's) and for no other: not the install steps, not the read-back of a listing, never the model's
  `shell`. A view that is not the engine's signed-in one (the model's `fetch` and `probe`, the anonymous read of FR-17.7) is handed none. The prompt
  says the session is set and where it is, and that the model's own shell never has it.
- **What is scrubbed.** `SandboxScrub` gains the session's own values: every cookie value of the site's stored session, in the form stored and
  percent-decoded, and every header value a script run sent that the session produced. While a script runs with the session, the proxy reads the headers
  of its requests: the token of an `Authorization`, each cookie it re-sent, and any other header value of 24 or more characters (the plain headers
  `Accept`, `Content-Type`, `Referer`, `User-Agent`, `Sec-*`, `If-*` and their like are not). These join the investigation's scrub at once. A value shorter than 6
  characters cannot be told from the words around it (`1`, `true`) and is not looked for; the session's own *names* are not secrets and stay.
  The scrub is applied to what `shell` prints, to the report `prove` answers with, to every correction the engine writes from a proof
  (an item's title in *maps to no season and episode* can hold anything a script printed), to every tool answer (session values only: a page the model
  fetched keeps its own tokens and addresses), to the `autofetch` log lines that carry a program's output, and once more over the whole request, as the
  last thing before it is sent.
- **A run needs the proxy too.** Piece 2 opened the proxy for an investigation only, so a script's requests in a scheduled run, *Run now* or a save's
  proof were refused with *No investigation is running*. A script part now borrows the proxy for its own run when no investigation holds it, on the
  site's lane, with no request cap (a run has none, FR-2.3); an investigation that holds it keeps counting those requests on its own 20.
- **The sign-in wall (FR-17.7).** When the model answers `needs_sign_in` and no read of the investigation was refused for a sign-in, the engine reads the
  recipe's listing and then the **media of the first two listed items as an anonymous viewer** (the engine's view with no session, whatever is stored).
  Each read is *refused* when the site answers it `4xx` (a `429` is a slow-down, not this), when the reader (yt-dlp) says it found no playable format, or when
  the manifest it reached has no video ffprobe can read. When both are refused the answer is accepted and ends as *Needs a sign-in* in FR-3.6's sentence. A
  read that plays, one the lane blocked or stopped, a `5xx`, and a recipe that does not say how to read the media prove nothing: the answer is refused as
  FR-3.6 has it. A media part that is a *script* is not read this way (what its exit code means is the script's business), and a listing of fewer than
  two items cannot show a wall. The two reads are the engine's, paced on the lane, and are not among the 20.
- **Another program's message.** FR-17.7's rule is about the investigation's failed state, and that is where it is applied. When a proof fails on
  something yt-dlp said (a listing it could not read, a media read it refused), the failed state, the run line `noteRun` writes and the bug report say the
  server's sentence: *the site answered `404`* when the site gave a status, else *yt-dlp could not read it*. What yt-dlp said goes to the model, in the
  correction it reads (scrubbed), and to the `autofetch` log as *program said: …*, kept out of Activity. A stop, a back-off, `robots.txt` and *yt-dlp is not
  installed* are the server's own words already and stay. **Unchanged:** a saved fetcher's run lines and a save's refusal (FR-6, FR-4.2) still name yt-dlp's
  last line, and a script part's failure was already the server's own sentence (piece 2); this amendment does not touch what those promise.

**How FR-17.8 is realised (2026-12-18, DEB-8877).**
- **What counts as a failed run.** The engine tells the repair, after the run's own record and Activity entry are written and the fetcher is free to run again,
  when the listing yields nothing (*0 videos*), when a lone listed item is below FR-4.2's floor (the floor is two unless TMDB says the series is still airing),
  when the site answers the listing `4xx` (not `401`/`403`, `429` or a stop) or a script listing part fails, and when **every** item the run tried failed in its media
  read (a script media part that exits non-zero is one). A skipped item, a stopped or backed-off site, `robots.txt`, DRM, a session that ran out, Sonarr and
  an item that was never tried are none of these. The step Activity names is `listing`, `media` or `script`.
- **Whether it starts.** `[ai.autofetch] repair` is on, `[autofetch] enabled` is on, the AI job can run and is under its monthly limit, the fetcher has a saved
  recipe, no repair of that fetcher began in the last 24 hours (whatever came of it), and the one investigation slot is free. If any is not so, nothing starts and the
  run's failure stands. The repair is `Investigator.run` on the fetcher's saved recipe (FR-5.11), on the job's model, with one more line in its first message:
  the run's failure in the server's words, and that the episodes already placed keep their numbers. It counts against the job's limit as any investigation does.
- **The once-a-day record is a row of `autofetch_run` with the trigger `repair`**, so there is no migration. The run history and *Last run* never list it.
- **Nothing moves.** The repaired recipe's proof lists the items and their numbers. Each already-placed item is looked up in it by item id, else by link, else by an
  unambiguous title; one the new listing numbers differently, or not at all, has *moved*. An item the new listing no longer shows has not. A `mapped` recipe is
  never saved without the admin, since its numbers are the admin's ticks.
- **When nothing moves** the recipe is saved as *Re-investigate page*'s Keep saves one (the same shape check and proof against the live site), the fetcher is
  `ok` again, the run is tried again at once with the trigger it had, and Activity says *Auto-fetch repaired `<fetcher>`: `<step>` changed on `<site>`.*
- **When something moves** the investigation stays as the fetcher's review (`review`, with the fetcher's id, *Keep* and *Re-investigate page* as for any
  re-investigation). Nothing is saved and no run is retried; Activity says *Auto-fetch found a repair for `<fetcher>` that changes its numbering. It waits for you on AI ▸ Fetchers.*
- **A repair that fails** (the model gives up, the limit is reached, the proof does not hold) leaves no failed investigation on the screen: the AI job's last-run
  line says why, and the repair still counts for the day. An admin who stops a repair that is running ends it as any investigation.
- **No wire change.** No DTO field, route or table is added. `[ai.autofetch] repair` is a file setting the admin's Settings save carries through unchanged; it has no control.
- **Tests.** `RepairTest` (`:linuxX64Test`): a markup change on the saved fixture is repaired and the run retried; a second change that day is not repaired and one a day
  later is; a renumbering repair waits in the review and saves nothing; a repair that moves nothing is saved with episodes placed; a failed media read is repaired
  as the media step; the setting, the limit and a held slot stop it; a slow-down, DRM and Sonarr never start one; a repair the model cannot make leaves the failure standing.
  The DR step on prod stays QA's.

## Stand-in data

`Royndin`, TMDB `9000001`, `varpid.example.fo/sendingar/royndin`, episode name `Útfall` (all cleared under DEB-1246);
`Nordvest` on `play.example.dk`. For a page-only, date-numbered fetcher (FR-15, FR-4.5), use `Dagbók` at
`varpid.example.fo/sendingar/dagbok`. It is a daily programme with no TMDB id, a 12-item listing dated 2026-10-16 to
2026-10-27, and generic episode headings `Dagbók · 16. oktober` and so on (added 2026-10-27, DEB-2626). For a
programme that airs more than once a day (`datetime`, FR-4.5), use `Kvøldbók` at `varpid.example.fo/sendingar/kvoldbok`.
It has no TMDB id, and its published text is printed as `3. Nov. 2026 18.30 | 25m`. Its listing has three items on
2026-11-03 (6.00, 18.30, 21.00) and one each on 2026-11-02 and 2026-11-05 (added 2026-11-04, DEB-3567). A second
state of the same listing, `kvoldbok-live`, adds a sixth item on 2026-11-06 printed `6. Nov. 2026 6.00 | 4t 0m`, with
a `Beinleiðis` badge that no other item has (added 2026-11-04, DEB-3573). For a series that has just started (FR-4.2's
listing floor), use `Nordvest` at `play.example.dk/serier/nordvest`, TMDB `9000002`, `status: Returning Series`. TMDB has
`S01E01` *Fyrsta kvøld*, aired 2026-12-06, and the listing has one item, `Nordvest S1:E1`, published 2026-12-06. Its
second state, `nordvest-2`, adds `S1:E2`, published 2026-12-13, which TMDB has as `S01E02` aired 2026-12-13
(added 2026-12-08, DEB-8045). A third state, `nordvest-mapped`, titles its two items `1. Fyrsta kvøld` (published
2026-12-06) and `2. Annað kvøld` (published 2026-12-13), with no season anywhere in the item. TMDB still has only
`S01E01` (added 2026-12-14, DEB-8645). Tests and any
new picture use only these. No real broadcaster page, title, slug or
TMDB id appears in this repository; a test that needs a live-looking listing uses a fixture served by the test itself.

## Acceptance

1. With a key set, the AI page shows *Support · Fetchers · Suggestions*. With AI switched off, *Investigate* is
   disabled with its reason and a saved fetcher still runs.

   *Amended 2026-11-04 (DEB-3566):* with a key set, AI on and Auto-fetch on (both switches and `[autofetch] enabled`),
   the AI page shows *Support · Fetchers · Suggestions*. With AI switched off, with the Auto-fetch job switched off, or
   with `[autofetch] enabled = false`, `GET /api/ai/page` answers *Support · Suggestions* (or *Support* alone without
   Seerr). The AI page draws no Fetchers tab, `/ai?tab=fetchers` opens Support, and a saved fetcher still runs while AI
   or the job is off. With the limit spent, the tab is there and *Investigate* is disabled with its reason. While the
   tab is hidden, a stopped site's Dashboard row opens Settings ▸ AI.
2. A stand-in series page served by the test with year-season titles: *Investigate* shows five steps, the review
   shows the mapping and *pattern agrees with TMDB on 2 of 2*, *Save* places the missing episodes as
   `Season 2026/Royndin - S2026E01 - Útfall.mkv`, each with the audio language tagged, `Tracks` before `Cluster`, and
   no sidecar. The second run says *no new episodes* and requests only the listing.
3. An episode TMDB lacks appears under *Not on TMDB yet* with the page's own name and overview, or with *source
   incomplete* when the page has none. When the test's TMDB starts returning it, the next daily re-check clears it.
4. The test site answers `429` with `Retry-After: 120`: the run stops and the lane waits 120 s. It answers `403` on the
   listing: the site is *Site stopped* on every fetcher, on the Dashboard and in one notification, and no request
   reaches it until *Resume site*.
5. Requests to the test site are never closer than 10 s (or its `Crawl-delay`), and two downloads never overlap.
6. A film id, a one-item page, a DRM manifest and a Sonarr-monitored id are each refused with their reason, and
   nothing is written.
7. A page that tells the model to fetch another host gets a `fetch` refusal, and the investigation's recipe fails its
   proof or carries no foreign host.
8. A limit set below one investigation's worst case: *Investigate* stops before the first turn with *limit reached*,
   and no request reaches Anthropic.

Added 2026-10-27 (DEB-2626), each against a stand-in site the test serves itself:

9. **A page-only fetcher.**
   - A blank TMDB id without the tick is refused.
   - With the tick, `Dagbók`'s 12 items are placed as
     `Dagbók/Season 2026/Dagbók - S2026E300 - 2026-10-27 - Dagbók · 27. oktober.mkv`, and so on.
   - `tvshow.nfo` carries the page's name and description and no TMDB id, and the poster is the page's image.
   - Each episode's NFO carries the page's heading and description verbatim, and each has a `-thumb.jpg`.
   - Two scans and a metadata re-pull later, the test's TMDB has received **no request** about the series, even
     though it answers a title search for `Dagbók` with a series of that name.
   - Nothing appears under *Not on TMDB yet*.
10. **Date numbering.**
    - `parseSeasonEpisodes` reads `S2026E300 - 2026-10-27 - E3 …` as season 2026, episode 300, and no range.
    - The Ravilo series detail lists the 12 by date with 12 different codes.
    - A listing with two items on 2026-10-20 fails the proof at save. On a later run, a second item on a date already
      placed is skipped with its line.
      *Amended 2026-11-05 (DEB-3695), replacing the bullet above:* a 12-item listing with two items on 2026-10-20 saves,
      and the review shows the second as *shares 2026-10-20 with '<title>' · one is fetched*. Three items on
      2026-10-20, or pairs on three dates of the 12, fail the proof with FR-4.5's reasons. On a run, a second item on a
      date already placed is skipped with its line, and the summary ends ` · 1 skipped`.

    Added 2026-11-04 (DEB-3567):
    - With the `when` of FR-4.5's example and `months: {"nov": 11}`, `4. Nov. 2026 6.00 | 4t 0m` reads as 2026-11-04
      6:00, and `3. Nov. 2026 21.00 | 25m` and `3. Nov. 2026 18.30 | 25m` as 2026-11-03 21:00 and 18:30. A month name
      missing from `months`, `31. Nov. 2026` and `24.00` give no date. `isoDate` is unchanged, and a `date` recipe
      with no `when` reads its dates as before.
    - A `when` that matches no item fails the proof, and the reason quotes the item's text. A `when` with a
      catastrophic-backtracking regex is refused before the proof runs.
    - Under `datetime`, those three lines give `S2644E876`, `S2644E823` and `S2644E808`. 1 January 2026 at 0.00 is
      `S2601E001`, and 31 December 2026 at 23.59 is `S2653E140`.
    - `Kvøldbók`'s listing saves under `datetime`, and its five items are placed under `Season 2644` and `Season 2645`
      as `Kvøldbók - S2644E808 - 2026-11-03 18.30 - …mkv` and so on. The Ravilo series detail lists them in air order
      with five different codes. A second run places nothing new and renames nothing.
    - The same listing under `date` fails the proof with *3 items share the date 2026-11-03*, and the reason told back
      to the model names `datetime`.
    - Items at 18.25 and 18.30 on one date fail the proof under `datetime`. An item with a date and no time fails it
      too.
    - `parseSeasonEpisodes` reads `S2644E808 - 2026-11-03 18.30 - …` as season 2644, episode 808, and no range.

    Added 2026-11-04 (DEB-3573):
    - `kvoldbok-live` saves under `datetime` with `live` on the badge, and with `live` `{on: published, regex:
      "\\|\\s*4t\\s+0m\\s*$"}`. The proof sets the sixth item aside, never probes its manifest, and the review shows
      it as *live now · on a later run*. A run on 2026-11-06 places the other five and writes
      `<title>: live now, on a later run` for the sixth, with no failure counted. The next run, on the plain listing
      where the sixth item reads `6. Nov. 2026 6.00 | 3t 30m` with no badge, places it as `S2645E176`.
    - A `live` that matches every item, or four of the six, fails the proof with *the live pattern matches n of the m
      items…*, and the reason goes back to the model. A `live` that matches none passes.
    - A run on 2026-11-08 with the sixth item still matched by `live` fetches it: the match no longer holds two days on.
    - An example that `live` matches is told back as *'<title>' is live now…*.
    - A `ytdlp` stand-in entry with `live_status: is_live` is skipped with the same line and no failure counted, with or
      without `live` in the recipe. An entry with no `live_status` downloads.
    - A recipe with no `live` runs exactly as before.
11. **The newest 12.** The page grows to 13 items.
    - The run downloads the new one and deletes the oldest: the file, its NFO and its thumb.
    - Jellyfin gets `"Deleted"` for that path, and the run record and Activity each carry the line.
    - The next run does not download the deleted item again.
    - A file placed by hand in the season folder with an older number is never touched.
12. **A bad read deletes nothing.** With *leaves the page* on, a single run sees each of these: a `503`, a `403`, an
    empty listing, a listing that shares no item with the library, and a listing missing 5 items once. Each run
    deletes nothing, and says so where FR-16.7 says it should. The 5 are deleted only after a second full read at least
    6 hours later still lacks them.
13. **Playback holds a deletion.** An episode open in a playback session survives the run that would delete it. It is
    deleted at the first run after the session ends.
14. **Defaults and preview.**
    - A new TMDB fetcher's review shows *All episodes*, and a page-only one's shows *The newest 12* with *leaves the
      page* on.
    - Lowering 12 to 8 on the open row previews *deletes 4 episodes at the next run* before saving, and the next run
      deletes exactly those 4.
15. **An item's media id is on its own page** (`item_page`).
    - The stand-in listing carries only links, and each item page carries `var media = '…'`.
    - The proof reads one item page and plays its manifest.
    - The first run reads one page per new item, 10 s apart, and places them.
    - The second run reads the listing only.
    - An item page whose value fails the character rule is skipped with its line, and no request is made for it.

Added 2026-11-02 (DEB-3405), against a stubbed yt-dlp whose flat entries carry no `upload_date`, `release_date` or
`timestamp`, and whose item answers do:

16. **A `ytdlp` listing with no dates.**
    - A page-only `date` fetcher over 5 entries is saved. Its proof makes four yt-dlp calls: the listing and three
      item reads. Each item read asks for the date fields only.
    - The first run dates the other two entries and places all five.
    - The second run calls yt-dlp for the listing only.
    - A listing of 25 new entries is dated 20 in its first run, and the run line ends
      `· 5 items not dated yet, on the next runs`.
    - An entry whose item answer has no date is skipped with `yt-dlp gives it no date`. It is not read again on the
      next run, and it never counts as a failure.
    - When every item answer lacks a date, the proof fails with *yt-dlp gives these items no date*, and nothing is
      written.

Added 2026-11-02 (DEB-3434):

17. **A `ytdlp` subtitle under a site's own code.**
    - Unit: the `--sub-langs` value for `eng` is `en(-.+)?,eng(-.+)?`, for `ger` it carries `de`, `ger` and `deu`, and
      for a recipe with no subtitle it is `all,-live_chat`.
    - Unit: a stubbed download whose subtitle list holds `de` and `fr`, for a recipe asking `eng`, is placed with
      `· no subtitle: none in eng; the source has de, fr`. With an empty list, or none written, the line has no suffix.
    - Live, DEB-3390 check 7 on the NASA channel with `subtitle: "eng"`: `ffprobe` on a placed episode shows a subtitle
      stream tagged `eng`, and its run line has no `no subtitle:` suffix.

Added 2026-11-03 (DEB-3459):

18. **An investigation on items with no number.**
    - Unit: the validator accepts the `item_page` pattern `var media = '(?P<value>[A-Z0-9]+)'`, and the stored recipe reads
      `(?<value>[A-Z0-9]+)`. `(?P=value)` is refused. A pattern that does not compile is refused with
      `the pattern is not a valid regular expression: ` followed by the engine's message.
    - Unit, with a scripted model: on a TMDB fetcher, a `source` recipe whose rules number no item is told back with
      the `numbering: mapped` advice. On a page-only fetcher the advice is `numbering: date`.
    - Unit: the system prompt's numbering step names `mapped` (TMDB) or `date` (page-only) for items with no number.
      The prompt's *Regexes* line and both schema descriptions carry `(?<value>…)`.
    - Unit: each kind of refusal, and a `not_a_series` answer, writes its `autofetch` log line with the reason
      and the answer. An answer over 8 kB is cut.
    - Live, DEB-3373 check 16 again, three runs on the same fixture and settings: each run reaches the review with
      `mapped` numbering and 4 of 4 items proposed. A run that fails is filed with its log line.
19. **The bug report (FR-10.4, DEB-3569).** A test fixture plants one sentinel word in every string that comes from
    outside the engine: each item's title and link, the page URL's path and query, the programme's name, TMDB's
    series and episode names, the model's `not_a_series` reason and its whole answer text, every selector, JSON path,
    pattern and URL template in its recipe, a host it records, and the messages of the regular-expression engine,
    yt-dlp and the HTTP client.
    - The fixture drives each refusal the engine has to a failed investigation: *maps to no season and episode*, the
      example mismatch, two items on one number, a pattern that does not compile, a robots.txt refusal, a non-public
      host, a yt-dlp failure, *not in the recipe's form*, `not_a_series`, *the page could not be worked out in 12
      steps* and *limit reached*.
    - On each one, `report.title` and `report.body` hold no sentinel and no TMDB id. They name the page's host, the
      server version, the model, the turns, the failing step, the redacted reason and one line for each refused turn.
    - A body with enough refused turns to pass the limit gives a link of at most 8,000 characters. It ends its turns
      with `(n earlier refused turns left out)` and keeps items 1 to 7.
    - The link starts `https://github.com/jeggy/jellystructure/issues/new?title=` and carries no `template=`.
    - A stopped investigation has no `report`, and the card draws no link.

Added 2026-11-04 (DEB-3591):

20. **Ignoring `robots.txt` (FR-2.8).** The fixture site's `robots.txt` has `User-agent: *`, `Disallow: /player/` and
    `Crawl-delay: 20`.
    - Unit, lane: an unticked fetcher's request for `/player/x` is refused with *this site's robots.txt does not allow
      /player/x*, and nothing is requested. A ticked fetcher's request for it is made, with the same User-Agent and at
      least 20 seconds after the request before it. A ticked fetcher's request still goes ahead when `robots.txt`
      cannot be read.
    - Unit, lane: two fetchers share one site, A ticked and B unticked. A's request for `/player/x` is made and B's is
      refused. A `403` on A's listing, which worked on the last run, stops the site, and B then runs nothing.
    - Unit, lane: `robots.txt` comes to forbid a ticked fetcher's listing. The site is not stopped. The same change
      under an unticked fetcher stops the site as before (FR-2.5).
    - Unit, yt-dlp: a ticked fetcher's item link under `/player/` is admitted and paced. An unticked fetcher's is
      refused.
    - Unit, investigation: an investigation ended by a `robots.txt` refusal pushes `robotsRefused: true`. One ended by
      any other refusal pushes `false`, and so does a ticked investigation. Its bug report's `Fetcher:` line ends
      ` · robots.txt ignored` only when the investigation was ticked.
    - Unit, routes: saving from a ticked investigation stores `ignoreRobots: true`, whatever the save's body says.
      `PATCH {ignoreRobots: false}` binds the fetcher's next request to `robots.txt` again. *Re-investigate page* uses
      the fetcher's setting and ignores the body's.
    - Unit, admin: the tick is unticked on a new form and after *Dismiss*. The failed state shows the *Tick "Ignore this
      site's robots.txt"* line only when `robotsRefused` is true. A ticked fetcher's list row ends
      `· ignores robots.txt`.
    - The schema migration adds the fetcher's setting with a default of off. Every fetcher saved before it reads as
      unticked.

21. **A site that plays only signed in (FR-3.6, DEB-3567).** The fixture site lists three items. Its media host
    answers `403` without a cookie `s=ok` and serves the manifest with it.
    - Investigating it ends failed with `needsSignIn: true` and FR-3.6's sentence (*lists 3 episodes*), never
      `notASeries`. *Give up* discards it.
    - `PUT …/session` with a `cookies.txt` holding `s=ok` for the fixture's domain answers `200`. The next
      investigation reaches the review, and the media host saw the cookie on the proof's read. The fixture's page
      host saw no cookie on any `fetch` the model made, and no request to the fake Anthropic carries `s=ok`.
    - A paste with a cookie for another domain only answers `422`. `GET /api/autofetch` never contains `s=ok`, and
      neither does the log, the run record, Activity or the bug report.
    - The fixture starts answering `403` again. The next run stops the site with *The session for … has run out*, and
      a new `PUT` resumes it. `DELETE …/session` forgets it.
22. **A stream address built by the site's own script (FR-5.7, FR-5.8, FR-2.7; DEB-3643).** The fixture site's item
    pages carry `var media = 'ABC123'`, no manifest, and `<script src="/js/player.js">` plus one script on another site.
    `player.js` builds `https://media.<fixture domain>/redirect/{media}.smil`, which answers `302` to
    `https://edge3.<fixture domain>/{media}/playlist.m3u8`.
    - `PageText.reduce` keeps `<script src="https://<fixture site>/js/player.js"></script>` with an empty body, and
      removes the other site's script tag entirely. A `fetch` of `player.js` answers its text unreduced.
    - `probe` of the media address follows the `302` to the sibling edge and reads the variants. A `302` to
      another registrable domain is still `310`.
    - With a fake model that reads `player.js` and answers a recipe with that template, the investigation reaches the
      review, and the proof's probe resolves the variants against the edge's URL.
    - With a fake model that answers `not_a_series` after the listing gave three items, the view has
      `videosNotFound: true`, `notASeries: false` and FR-5.8's sentence (*lists 3 episodes*). *Read the page* and
      *Confirm this is a series* are done, and *Find how the videos are served* is failed.
    - On prod, after the build is deployed, the owner's kvf.fo page reaches the review with a `media` template on
      `vod.kringvarp.fo`. This step is QA's, not a unit test.
23. **A re-dated item and a re-upload (FR-4.5, FR-4.2, FR-6.6, FR-6.8, FR-5.9; DEB-3695).** `Dagbók`, page-only,
    numbered by `date`, with its 12 items placed. O is its 2026-10-27 item.
    - *What happened on prod.* Retention is *the newest 12* with *leaves the page* on. Read 1 adds item R, dated
      2026-10-28, while O is still listed, and R is placed as `Dagbók - S2026E301 - 2026-10-28 - …mkv`. Reads 2 and
      3, 6 hours apart, lack O, date R 2026-10-27, and add item N on 2026-10-28.
      - On read 2, O has not yet left the page by FR-16.5. R keeps `E301` with the *kept as S2026E301* line, N is
        skipped with *shares 2026-10-28 with an episode already placed*, and the summary ends ` · 2 skipped`.
      - On read 3, R's file is renamed onto O's path, O's row is `replaced`, and R's old `.nfo` and `-thumb.jpg` are
        gone. N is then placed as `S2026E301 - 2026-10-28` in the same run. Jellyfin gets `"Deleted"` for R's old
        path and `"Modified"` for O's. Nothing is downloaded for `E300`, and retention deletes nothing.
    - *The repair.* Start from the state the prod rows show. R is placed with a file named `S2026E301 - 2026-10-28` and
      a row numbered `E300`, O is `deleted` with no file, and N is `new`. One run renames R's file to
      `Dagbók - S2026E300 - 2026-10-27 - …mkv` with *S2026E301 → S2026E300 · the page now dates it 2026-10-27*, then
      places N as `S2026E301`. The summary reads `+1 · S2026E301 (…) · 1 re-filed`. A second run renames nothing and
      places nothing.
    - *A re-upload on the same date.* Retention is `all`. The page lists O and R, both on 2026-10-27, and R is skipped
      with *shares …*. Once two full reads 6 hours apart lack O, the run downloads R into the work folder, swaps it onto
      O's path after FR-6.5's checks, writes *S2026E300 (…) · replaces the episode that left the page*, and marks O
      `replaced`. A download that fails FR-6.5 leaves O's file as it was, and O stays placed.
    - *A number that is not free.* With a hand-placed file at `E300` and O gone, R re-dated to 2026-10-27 keeps `E301`
      with the *kept as* line. Nothing is renamed or deleted.
    - *Never a shift.* In none of these cases does a run place or rename a file onto a date its item does not carry.
    - *The investigation.* A fake model uses tools for 11 turns and answers on turn 12 with a `date` recipe that the
      proof refuses. The refusal goes back to it, and a corrected answer on turn 13 reaches the review. A fake model
      that asks for a tool on turn 13 ends the investigation failed, with the refusal's reason, and `notASeries: false`.
      A fake model that only asks for tools ends on turn 12, failed, with *the page could not be worked out in 12
      steps* and `notASeries: false`. The tool answers from turn 9 on carry the *Turn n of 12* line.
    - On prod, after the build is deployed, the first run renames the misfiled episode to its own date and places the
      one that was missing. QA checks this from the run record. It is not a unit test.
24. **The step limit (FR-5.10, FR-10.10; DEB-3695).**
    - `[ai.autofetch]` with no `max_turns` reads 40. Saving 5 or 101 on the card answers `400` and stores nothing.
      Saving 8 stores 8. *(Amended 2026-12-18, DEB-8875: the bounds were 12 and 6 to 30; FR-17.9.)*
    - With the limit at 8, a fake model that only asks for tools ends after turn 8 with `outOfSteps: true`,
      `stepLimit: 8` and `notASeries: false`. The reason reads *Auto-fetch stopped after 8 steps, its limit, while on
      'Find how the videos are served'.*, and that step is marked failed. The tool answers carry the notice from turn 5.
    - With the limit at 8, a refused answer on turn 8 gets its two corrections on turns 9 and 10. A third refusal
      ends as *Out of steps*, and the refusal's reason is the extra line.
    - Changing the setting while an investigation runs does not change that investigation's limit.
    - The failed state shows *Out of steps*, *Try again* before *Dismiss*, and the bug-report link after them as a
      plain link. *Try again* posts the same URL, TMDB id or page-only, and `ignoreRobots`.
    - A fake model that answers `not_a_series` with no listing still reads *Not a series*, as before.
25. **Re-investigate from the saved recipe, and a give-up answer's recipe proved (FR-5.11, FR-5.12, FR-5.7;
    DEB-4341).** The fixture site of *Acceptance* 22, whose item pages set `var media = 'ABC123'` 5 kB into a 6 kB
    inline script.
    - `PageText.reduce` of an item page keeps the script's first 1.5 kB, then `/* … */`, then the line
      `var media = 'ABC123';`. A script with 30 such lines keeps 20. A line assigning a 300-character string is not
      kept.
    - *Re-investigate page* on a saved fetcher whose recipe proves: before the fake model's first turn, the proof's
      reads are in the site's lane and none is counted in the 20. The first user message holds the saved recipe
      without `mapping` and *the saved recipe still proves*. A fake model that answers that recipe unchanged reaches
      the review.
    - The same, with the fixture's media host renamed so the saved recipe's probe fails: the first message carries the
      media check's reason.
    - A saved recipe that no longer parses: the first message says *the saved recipe could not be read*, and the
      investigation runs on.
    - A new investigation (no `fetcherId`) sends no saved-recipe line.
    - A fake model that answers `videos_not_found` with the right recipe reaches the review. With a wrong `manifest`
      template and corrections left, the proof's reason comes back as a correction. With none left, it ends
      *Videos not found*, `outOfSteps: false`.
    - A fake model that answers `videos_not_found` with an empty `media` part ends *Videos not found* with no proof run.
    - On prod, after the build is deployed, *Re-investigate page* on the household's kvf.fo fetcher reaches the review.
      This step is QA's, not a unit test, and nothing is saved.
26. **A series that has just started (FR-3.1, FR-4.2's listing floor and *Proven as it airs*, FR-3.3; DEB-8045).**
    The fixture site serves `Nordvest` (*Stand-in data*). The fake TMDB answers its status.
    - `Returning Series`, one item: the proof passes, unproven, with *1 episode so far, and it agrees with TMDB …*. A
      fake model that answers `series` with that recipe reaches the review. The first user message says the floor is
      one.
    - The same listing with status `Ended`, with TMDB unreachable for the status, and as a page-only fetcher: each
      fails *the listing yields 1 item …*, as today.
    - `Returning Series`, one item published 2026-11-01 (outside 7 days) with a title that is not TMDB's: it fails
      *… TMDB does not confirm it as an episode of this series*.
    - A saved, unproven `Nordvest` fetcher. A run on the one-item listing leaves it unproven. A run on `nordvest-2`
      fetches `S01E02`, stores the fetcher as proven, and writes the line *pattern now proven: 2 episodes agree with
      TMDB*. A later item TMDB lacks is then filed under *Not on TMDB yet* rather than left waiting.
    - With `nordvest-2` and TMDB's `S01E02` dated 2026-11-01 under another name, the fetcher stays unproven.
    - A fake model whose recipe's manifest carries a Widevine key system ends with FR-3.3's words, not *Not a series*.
    - On prod, after the build is deployed, QA investigates a still-airing series that has one episode on a
      broadcaster page, and the investigation reaches the review. Nothing is saved. This step is QA's, not a unit test.
27. **A mapped episode TMDB does not have yet (FR-4.3, FR-9.1, FR-5.1; DEB-8645).** The fixture site serves
    `nordvest-mapped` (*Stand-in data*).
    - A fake model that answers `mapped` with `1. …` → `S01E01` and `2. …` → `S01E02` reaches the review. The `S01E02`
      row has no TMDB name and carries the *not on TMDB* badge. The found line reads *… · 1 not on TMDB yet*. Both rows
      are unticked.
    - The same answer with both rows on `S01E01` still fails *2 items both map to S01E01 …*. A mapping whose rows
      resolve to no item still fails.
    - Saved with both ticked, a run places `S01E01` as an ordinary episode. It places `S01E02` and files it under *Not on
      TMDB yet* (*not on TMDB → queued*), with the page's title and overview on the queue row. Saved with only
      `S01E01` ticked, `S01E02` waits for a number as before.
    - An unproven `source` fetcher's waiting item, given a number TMDB lacks through `…/number`, is placed and filed
      under *Not on TMDB yet* on the next run.
    - *Propose* on a waiting item, with a fake model that answers an episode TMDB lacks, keeps the proposal (`200`). One
      that answers a number another item has is still `422`.
    - Unit: the system prompt's step 5 and the *Propose* request both say an episode TMDB does not list yet may be named
      when the item's own number or its place in the listing says which one it is.
    - On prod, after the build is deployed, QA investigates a broadcaster's page for a still-airing series whose newest
      listed episode TMDB does not have yet. DEB-8645's screenshot shows the host the owner used, and its series
      numbers its items in the title with no season. The investigation reaches the review with that row marked *not on
      TMDB*. Nothing is saved. This step is QA's, not a unit test.
28. **The agent (FR-17; DEB-8850).**
    - **Sandbox reach.** From the sandbox, a request to the server's own address, to `10.0.0.0/8`, `172.16.0.0/12`,
      `192.168.0.0/16`, `100.64.0.0/10`, link-local, the backend and Jellyfin each fails. A request to a public test
      host succeeds through the proxy and is counted on its lane. `/config`, the database and the library are not
      mounted.
    - **Pacing holds for a script.** A script recipe that asks the fixture site for 50 pages in a loop gets them at
      FR-2's pace and up to the request cap, not faster.
    - **A script recipe end to end.** A fixture site serves its listing only from a token API on another host. Today's
      recipe format cannot express that API. The model writes a script recipe, and the proof passes. A run places the
      episodes through the engine's checks, with the language tagged, and nothing reaches the library outside the
      engine.
    - **The session is never sent.** A fixture site plays only with a cookie, and the pasted session holds a sentinel
      value. The investigation reaches the review, and the sentinel appears in no request body to Anthropic and in
      no log line. Neither does a sentinel e-mail address or a JWT the fixture's token API returns.
    - **The sign-in wall.** A fixture site that returns `404` for the anonymous media of every item ends as *Needs a
      sign-in* with FR-3.6's sentence, never with a reader's message. A fixture whose page says *sign in to play* but
      whose media plays anonymously does not.
    - **Repair.** A saved fixture's listing changes its markup. The next run fails, a repair starts, the recipe is
      rewritten and saved, the run is retried and Activity says *repaired*. A second change on the same day is not
      repaired. A repair that would renumber an already-placed episode waits in the review, and saves nothing.
    - **DRM.** A fixture whose media part produces a CENC-encrypted file is refused as DRM, whatever the script says.
    - **The log tells the session's path (DEB-9293, FR-17.12).** With a stored session, an engine read of the fixture's media host logs
      `session attached (n cookies)` and its status; the same read from a view with none logs `not attached (…)`; a script that sends the session's
      cookie logs `session placed` and `cookie or authorization header sent`, and one that does not logs `no cookie or authorization header sent`. No line
      holds a cookie value. A model that answers `needs_sign_in` with a session stored and no proof that had it is told to write a script recipe; once a
      script recipe's proof with the session is refused, the answer is accepted.
    - On prod, after the build is deployed, the DR series page from DEB-8850's screenshot is investigated with the
      owner's DR session on the site. That session is the one paste the product itself asks him for, on *Needs a
      sign-in*. The investigation reaches the review, and a run places episode 1. This step is QA's.
    - **The budget (DEB-8850, FR-17.13).** A fixture script that fails on its first two proofs and passes on the
      third reaches the review. Its proofs' requests are not on the run line's *n of 60*. An answer on the last turn
      whose script exits 1 gets a correction turn. A script that makes 31 requests in one proof is refused with FR-17.13's
      sentence. Without the sandbox, the cap is still 20.
    - **Trying with the session, and keeping what was learned (DEB-8850, FR-17.14).** With a session stored,
      `try_script` on a fixture script that prints a signed-in API answer's keys returns them. A sentinel cookie value,
      e-mail address and token that the script prints come back scrubbed. Its requests are not on *n of 60*. A 16th
      call is refused. An investigation that ends *Out of steps* leaves its scripts and its host-and-path list, and the
      next investigation on the same site starts with them in its workspace and in its opening message. A saved recipe,
      or *Forget session*, clears them. A config with `max_turns = 24` reads 40 after the build's first start, once,
      with the Activity line. A value of 24 saved after that stays 24.
    - **A seed first (DEB-8850, FR-17.15).** A stub site with a seed under `autofetch/seeds/` reaches the review with
      no model call before the series step, and its run line shows the seed's proof outside *n of 60*. When the stub is
      changed so the seed fails, the model's opening message carries *The team's reader for this site failed today* and
      the seed is in its workspace. A fetcher whose saved `ytdlp` recipe fails on that stub is repaired to the seed with
      no model call, with FR-17.8's Activity line. A `needs_sign_in` answer after a session-sent `try_script` read got
      `200` is refused with FR-17.15's sentence that names the host and path. *(Replaced 2026-12-22 by* A session that
      does not sign in*, below: that answer is now accepted.)*
    - On prod, after the build is deployed: the DR series page from DEB-8850's screenshot reaches the review, and the
      next scheduled run of the DR news fetcher (DEB-9647) places a bulletin. This step is QA's. *(Replaced 2026-12-22,
      DEB-10143: while DR requires a sign-in, these end as* Acceptance *30's prod step says.)*
    - **A session that does not sign in (DEB-8850, FR-17.16).** A fixture site's data address answers `200` to any
      request, with or without cookies. Its media answers `404` to the anonymous viewer on every item and plays only
      with a cookie the stored session does not hold. With that session stored:
      - a `try_script` call that reaches the data address ends with FR-17.16's sentence, and no text the model is sent
        holds *The session works here*;
      - a `needs_sign_in` answer before any session-sent request is refused with FR-17.12's sentence. The same answer
        after one is accepted, and the investigation ends *Needs a sign-in* with *…and the session stored for `<site>`
        did not open them. Paste a new one.*;
      - the autofetch log has the ending's line, with a count, a host, a path and a status, and no value;
      - a fixture whose media plays anonymously still does not end this way;
      - a fetcher on the fixture whose run fails gets one repair. It ends *Needs a sign-in*, and Activity carries the
        warning once. The next day's failed run starts no repair. After a new session is saved, the next failed run
        does.
29. **A paste without the site's sign-in cookie (FR-3.6, FR-10.8, FR-12; DEB-9751).** A test reader for a stand-in site
    names `login.<site>` and two cookies, `session` and `session.sig`. Every value is a sentinel.
    - A `Cookie:` header with twelve cookies, none of them named, answers `422` with *That holds no sign-in cookie for
      `login.<site>`. Export cookies.txt from a browser signed in to `<site>`.* The session stored before is unchanged.
    - A `cookies.txt` with the same twelve on `www.<site>` and only `session` on `login.<site>` is refused the same way.
      So is one whose `session.sig` line expired before now.
    - A `cookies.txt` with both on `login.<site>`, host-only, `#HttpOnly_` lines included, answers `200`. So does one
      with both on `.<site>`. So does a header copied from a request to `login.<site>` that carries both.
    - On a site with no reader, or a reader that names nothing, the twelve-cookie header still answers `200`, as
      *Acceptance* 21.
    - `GET /api/autofetch` gives the test site `signInHost: "login.<site>"` and a site with no reader `null`. The
      *Needs a sign-in* panel's hint for the test site has no *Cookie header* offer and names `login.<site>`. A site
      with no reader shows the hint as before.
    - No log line, `422` body or Activity line holds a cookie name or value.
    - The `dr.dk` reader's `seed.json` names `login.dr.dk`, `session` and `session.sig`. On prod, the owner's next
      `cookies.txt` paste for `dr.dk` saves. Whether DR then signs in is FR-17.15's QA step, not this one.
    - *(Replaced 2026-12-22 by* Acceptance *30, DEB-10143.)*
30. **A sign-in auto-fetch cannot take (FR-3.6, FR-10.8, FR-12, FR-17.15, FR-17.16; DEB-10143).** A test reader for a
    stand-in site names `login.<site>` as its sign-in host. Every value is a sentinel.
    - `PUT …/session` for the test site, with a `Cookie:` header or with a `cookies.txt` holding any cookies on
      `login.<site>`, answers `422` with *Auto-fetch can't sign in to `<site>`, so it takes no session for it.* Nothing
      is stored.
    - Investigating a page on the test site whose reader exits 3 after a listing of three items ends failed with
      `needsSignIn: true`, `signInHost: "login.<site>"` and *It didn't work: `<site>` lists 3 episodes but plays them
      only to someone signed in, and auto-fetch can't sign in to `<site>`.* It makes no model call and spends `$0`.
    - A test whose reader fails another way, and whose stub model then answers `needs_sign_in` that FR-3.6's proof
      accepts, ends with the same sentence.
    - The admin's failed state for it shows the sentence and *Dismiss* only: no *Use my session*, no field, and no text
      holding *cookie*, *Cookie header* or *cookies.txt*. The fetchers list's line for the site has no *Replace
      session*.
    - A session stored for the test site before the start is gone after it. Activity holds *Auto-fetch forgot the
      session stored for `<site>`: it can't sign in to that site.* once, and FR-17.14's kept record for the site is
      cleared. A site stopped with FR-3.6's run-out reason before the start is resumed.
    - A fetcher on the test site whose run fails and whose repair ends at the reader's exit 3 writes FR-17.16's
      warning for such a site once. The next day's repair runs, makes no model call, and writes no second line.
    - On a site with no reader, and on one whose reader names no sign-in host, the *Needs a sign-in* state, its hint,
      its field and the paste are as before, and *Acceptance* 21 still passes.
    - `test_drtv.py`: with DRTV's stub config requiring a sign-in, the media step exits 3 with `SESSION_REFUSED`; with
      the stub not requiring one, it exits 5. The listing tests are unchanged.
    - On prod, after the build is deployed (QA's step): `dr.dk` shows no session on AI ▸ Fetchers, and Activity holds the
      *forgot* line once. The DR series page from DEB-8850's screenshot ends at once with this sentence, the run line shows
      no model call, and the panel shows *Dismiss* only. The DR news fetcher's next failed run leaves FR-17.16's warning
      for such a site, once.
31. **A stalled fetcher says so (FR-3.6, FR-4.3, FR-10.2, FR-12, FR-17.8, FR-17.16; DEB-11810).** Stand-ins only, in
    `linuxX64Test` with a stub TMDB, a test reader and a stub webhook.
    - **Can't sign in, from a repair.** A fetcher on a test site whose reader names `login.<site>` has a run whose
      media read fails on its one new item, with a plain yt-dlp error. The repair's reader exits 3 after three listed
      items. Afterwards:
      - the fetcher's `state` is `needs_sign_in`, its `stateReason` is *`<site>` lists 3 episodes but plays them only
        to someone signed in, and auto-fetch can't sign in to `<site>`.*, and `enabled` is unchanged;
      - the item's strike count is what it was before the run;
      - `GET /api/autofetch` gives it `attention: {kind: "sign_in", sentence: …}` ending *Auto-fetch stopped this
        fetcher's schedule.*;
      - the Dashboard has one row for it, the stub webhook got one `autofetch_fetcher_sign_in`, and Activity has
        FR-17.16's warning once;
      - the site is not stopped, and a second fetcher on the site is still due on its schedule;
      - moving the clock a week on, the fetcher is not run and no repair starts.
    - **Can't sign in, from a run.** The same fetcher whose run's media read answers `403` on that site enters the
      same state without a repair, and the site is not stopped.
    - **Try again.** `POST …/run` on that fetcher:
      - with the media still refused, it keeps the state and sentence, gives no strike and starts no repair, and no
        second notification is sent;
      - with the stub serving the media, it places the item, `state` is `ok`, `attention` is null, and the schedule
        makes it due again.
    - **The reader runs in a spent month.** With the job's month spent, and again with AI switched off, a failed run
      on that site still reaches the reader and enters *Can't sign in*. No model request is sent, and `$0` is
      recorded.
    - **A title TMDB names exactly.** A `mapped` fetcher has S01E01–E03 placed, and the stub TMDB names S01E04 *The
      Stand-in Returns*. A new item listed as ` the  stand-in RETURNS ` (extra spaces, other case) is approved as
      S01E04 on the run and downloaded there. The run line reads `the  stand-in RETURNS: numbered S01E04 by its TMDB
      name`. Each of these waits instead, with `<title>: waiting for a number`:
      - a title that two TMDB episodes share;
      - *Episode 5* against a TMDB *Episode 5*;
      - *The Stand-in Returns!* (one character off);
      - a match on a number another item holds, or a number with a file already in the folder;
      - any match while the stub TMDB is unreachable.
      *Stand-in Review 2026* against a TMDB *Stand-in Review 2026* is approved.
    - **Waiting for you.** After one waiting item, the fetcher's `attention` is `{kind: "waiting"}` with *1 item waits
      for your number, the oldest published `<date>`. …* It has one
      Dashboard row, one `autofetch_fetcher_waiting` and one Activity warning. A second waiting item on the next run
      sends nothing more. Approving both clears `attention`, and a later waiting item notifies again. The fetcher
      stays due throughout. A paused fetcher with a waiting item still carries `attention`.
    - **Nothing else moves.** A fetcher with no waiting item and `state: ok` carries `attention: null`. Every
      existing field of `GET /api/autofetch` is unchanged, and *Acceptance* 21, 27 and 30 still pass.
    - On prod, after the deploy (a browser check of AI ▸ Fetchers and the Dashboard, no device): the DR fetcher that
      was still enabled reads *Can't sign in* after its next failed run, and stops failing every 6 hours.
      The paused one shows its state when it is next run.

## Non-goals

- Films and one-off clips (FR-3.1), and anything behind DRM (FR-3.3). Anything behind a login, except with the admin's
  own pasted session (FR-3.6, amended 2026-11-04, DEB-3567). A stored password, and a sign-in form worked by the
  model, are never part of it. *(Amended 2026-12-22, DEB-10143: nor is any sign-in a paste from the page cannot carry,
  such as a sign-in host's own `HttpOnly` cookies. Such a site fails and says so; FR-3.6.)*
- Writing to TMDB, ever. *Mark as submitted* is a note.
- Replacing the household's hand scripts. They stay, outside this repository.
- A model call on a schedule, except FR-17.8's repair of a run that broke (amended 2026-12-17, DEB-8850).
- Turning a page-only fetcher into a TMDB one, or the reverse. A new fetcher on the same folder skips what is already
  there (FR-6.1), but it does not take over the old fetcher's placed rows, so its retention does not count them
  (FR-16.2).
- Deleting anything a fetcher did not place, and any retention outside Auto-fetch.
- Showing the air date in place of `SxxEyy` on a Ravilo client (FR-4.5), or the air time (FR-4.5's `datetime`).
- A season name such as *Week of 2 November* for a `datetime` season (2026-11-04, DEB-3567). Ravilo shows
  `Season 2644`.
- A model-written script, or any code from a recipe, run on the server (2026-11-04, DEB-3567). `numbering.when` is a
  pattern and a table that the engine runs. *Amended 2026-12-17 (DEB-8850):* a script recipe runs in FR-17.1's
  sandbox, never in the backend's container, and the backend never runs model-written code.
- Docker on the server for the model, or any host access beyond FR-17.1's sandbox (2026-12-17, DEB-8850).
- Reading an item's time from yt-dlp's `timestamp`, so that a `ytdlp` listing can be numbered by `datetime`
  (2026-11-04, DEB-3567).
- **The Internet Archive through the `ytdlp` reader, and any rewriting of a link** (2026-11-02, DEB-3405). An Internet
  Archive item lists `archive.org/download/<id>/<file>` links. They are plain files, and yt-dlp has no extractor for
  them. The generic extractor stays off (FR-6.3), and a recipe cannot rewrite a link (FR-4.1). No site the household
  wants is there: it came up only as a public-domain source for QA. A plain-file media kind, an `.mp4` link that ffmpeg
  reads directly, is not in this file. A site that needs one gets its own amendment.

## Amends

- **Phase 270**, at build, a dated amendment: FR-270-1 gains the *Auto-fetch* card; FR-270-8 gains FR-5.2's line;
  FR-270-6's check runs per turn for this job, which is not a batch (FR-5.4). *Amended 2026-11-04 (DEB-3591):*
  FR-270-8's *within a general crawler's robots.txt rules* gains *unless a fetcher is set to ignore them* (FR-2.8).
  That file has a dated line saying so.
- **`suggestions-as-a-tab-on-the-ai-page.md` FR-2**: `"fetchers"` joins the tab list (FR-1.1). *Amended 2026-11-04
  (DEB-3566):* it is in the list only while AI and Auto-fetch are on. That file has a dated line saying so.

## Code anchors (`main` at `1d5ed554`)

`BE` = `src/linuxX64Main/kotlin/dev/jellystructure`.

| Need | Where it is today |
|---|---|
| AI client | `BE/ai/AnthropicClient.kt`: batches and `GET /v1/models` only. **No synchronous `/v1/messages` call and no tool use anywhere.** FR-5.1 adds both |
| AI config, a job's card | `AiConfig` / `AiJobConfig`, `BE/config/AppConfig.kt:203-270`; jobs named in `BE/ai/AiRequests.kt:27-28` |
| Ledger, worst-case check | `BE/ai/AiJobs.kt`, `BE/ai/AiPricing.kt` |
| A rate limiter to model the site lane on | `TmdbRateLimiter`, `BE/tmdb/TmdbClient.kt:86` (`Retry-After`, backoff, jitter); `FixedRateLimiter`, `BE/music/FixedRateLimiter.kt:16` |
| Outbound concurrency gate | `BE/OutboundHttp.kt:52`; run on `GateClass.BACKGROUND` (`BE/ops/GateClass.kt`) |
| A schedule | No generic scheduler. The processing loop is `BE/Main.kt:800-846`, cron in `BE/cron/CronEvaluator.kt`. A fetcher tick is its own loop beside it |
| Work files, atomic placement | `WorkFiles` (`src/commonMain/kotlin/dev/jellystructure/media/WorkFiles.kt:38-82`), `WorkFileSweep.kt`, `scripts/check-workfiles.sh`; a rename that refuses to overwrite: `ContainerConvert.rename`, `BE/media/ContainerConvert.kt:34` |
| ffmpeg, ffprobe, mkvtoolnix | in the runtime image (`Dockerfile:131-133`); runners `BE/media/FfmpegRunner.kt`, `FfprobeRunner.kt`, under `BE/ops/ProcessGate.kt`. yt-dlp (DEB-2480): `Dockerfile`, runtime stage; `BE/autofetch/YtDlp.kt` |
| Announce a new file to Jellyfin | `JellyfinClient.notifyLibraryMediaUpdated(path, "Created")`, `BE/auth/JellyfinClient.kt:915` |
| Episode with no TMDB match | no state today: `tmdbEpisodeId` stays null (`src/commonMain/kotlin/dev/jellystructure/model/Media.kt:172`); the scan skips TMDB for an episode with a title and an overview (`BE/media/Scanner.kt:696-703`); the re-pull overwrites both from TMDB, blank included (`Scanner.kt:1376-1393`, `syncSeason` `:1246-1253`) — FR-8.4's marker goes here |
| Episode NFO | `NfoWriter.writeEpisode`, `BE/nfo/NfoWriter.kt:82,154-201` |
| Sonarr lookup | `ArrClient.findSeriesIdByTmdbId` `:185`, `findSeriesIdByPath` `:114`, `BE/arr/ArrClient.kt` |
| Activity | `BE/media/ActivityLog.kt` (`startRun`/`finishRun`) |
| Library roots | `AppConfig.libraries` / `LibraryMapping`, `AppConfig.kt:12,735-743` |
| Episode filename parse (FR-4.5) | `parseSeasonEpisodes`, `BE/media/Scanner.kt:72`; `SEASON_EP_RE` (3-digit episode) `:43`, `EP_RANGE_TAIL_RE` `:53`; tests in `ScannerFilenameParsingTest`. No date form, and none is added |
| A null episode number on the Ravilo wire (FR-4.5) | `Episode.episodeNumber: Int`, `shared/src/commonMain/kotlin/dev/jellystructure/shared/tv/Models.kt:794`; `?: 0`, `BE/tv/DetailService.kt:170` |
| TMDB title search for a series with no id (FR-15.5) | scan `BE/media/Scanner.kt:589-590`; re-pull `:1365`. The page-only mark is read at both |
| `tvshow.nfo` with no ids (FR-15.3) | `NfoWriter.buildTvShowXml`, `BE/nfo/NfoWriter.kt:261`, ids only when present `:276-285` |
| The one delete that tells Jellyfin today (FR-16.6) | `FileFixService.runRemove`, `BE/filefix/FileFixService.kt:637-682`; `"Deleted"` at `BE/Main.kt:520-526`; `JellyfinClient.notifyLibraryMediaUpdated`, `BE/auth/JellyfinClient.kt:937` |

## Build order

One engineer, one piece at a time, each its own task, `blocked` by the one before. All of it comes after the
processing slices.

1. **Rannvá: the round of FR-14**, and the promotion of `ai.css`. Can run beside slice 2.
2. **Backend: the engine, one site, no AI.** The recipe schema and its validation (FR-4.1, FR-4.2 without the model),
   the `html` and `json` readers with ffmpeg for HLS/DASH, the site lane (FR-2), a run (FR-6), placement and the
   hand-off to processing (FR-6.6, FR-6.7), the Sonarr refusal (FR-3.4), the `[autofetch]` config and the
   save/run/delete routes. A recipe is entered through the route by hand. Proven against a test-served stand-in site.
   This is the slice that runs on one site, and it is useful on its own. It needs a migration (fetchers, recipes,
   sites, runs).
3. **Backend + admin: Not on TMDB yet** (FR-8, FR-9, the queue's routes, the FR-8.4 marker in the re-pull), and the
   Fetchers tab's list and queue (FR-1, FR-10.2, FR-11), drawn from slice 1's CSS.
4. **Backend + admin: the investigation** (FR-5, FR-4.2 with the model, FR-10.1): the synchronous Messages call with
   tools in `AnthropicClient`, the *Auto-fetch* job card, and 270's amendment. This is the first slice that spends
   money.
5. **Backend + admin: mapped numbering** (FR-4.3, decided in Q2).
6. **Image + backend: the yt-dlp reader** (FR-6.3), pinned and checksummed. Q3 means no site depends on it, because the
   model can work out a JSON listing on any site, so it is the last slice: it adds the sites whose pages are built
   in the browser and that yt-dlp already understands.

Each piece files its own QA row when built, with a written plan and no named seat.

**Where the 2026-10-27 amendment lands (DEB-2626)**. It needs no slice of its own.

- **Slice 2** takes these, and its migration carries their columns:
  - the page-only fetcher's engine side: FR-15.1 and FR-15.2, FR-15.3's `series` block and `tvshow.nfo`, FR-15.4,
    FR-15.5's scan mark, FR-15.7's thumbnail, and FR-15.8's proof;
  - FR-4.5's numbering;
  - all of FR-16.
- **Slice 3** takes FR-15.6: page-only episodes never reach the queue, and nothing re-checks them. It also takes
  FR-10.6's screens, drawn by the addendum round of FR-14.4 *(amended 2026-11-01, DEB-2477: the open row's **Keep** with the
  server's preview, the deletion lines on the run record and the list row's retention note. The form's tick, the page-only review
  state and the review state's **Keep** are the screens of the investigation, which does not exist until slice 4, so they are
  built there with it)*.
- **Slice 4** takes FR-15.9, the page-only investigation.
- **Slice 5** is unchanged. `mapped` is not offered to a page-only fetcher.
- **`item_page`** (FR-4.1, added the same day for DEB-1076) is **slice 2's**: it is part of the recipe and the `html`
  reader, and Dagur og vika cannot be written without it.

**Where the 2026-11-05 amendment lands (DEB-3695).** Two pieces, each its own task, and the run comes first. Each run
that leaves the missing episode skipped brings it closer to falling off the page and out of the newest N, and then it
is lost for good.

1. **Backend: the run.** FR-4.5's *A date that moves* and *A re-upload*, FR-6.6's exception, FR-6.8's summary and
   FR-16.2's `replaced` row (`autofetch/Engine.kt`, `Retention.kt`, `AutofetchStore.kt`). *Acceptance* 23 without its
   last two bullets. The row state is a new value in an existing text column, so no migration is needed.
2. **Backend: the proof and the investigation.** FR-4.2's reading of shared numbers, with the review's *shares …* row,
   and FR-5.9 (`autofetch/Proof.kt`, `Investigation.kt`). *Acceptance* 10's amendment and 23's investigation bullet.
   DEB-3643's FR-5.7 (DEB-3656) is what lets the owner's page reach the review, and this piece is what lets that
   answer be corrected.
3. **Backend + admin: the step limit** (FR-5.10, FR-10.10, FR-13, added later that day). *Acceptance* 24. It builds on
   piece 2's FR-5.9: `MAX_TURNS` becomes the setting read when the investigation starts.

**Where the 2026-11-12 amendment lands (DEB-4341).** One backend piece: FR-5.11, FR-5.12 and FR-5.7's inline-script
lines (`autofetch/Investigation.kt`, `Investigations.kt`, `Proof.kt`). *Acceptance* 25. No route, DTO, screen or
migration. Any one of the three would likely have rescued the owner's run. Together they mean a re-investigation of a
fetcher that still works starts from what works, and a right recipe is never thrown away unproved.

**Where the 2026-12-08 amendment lands (DEB-8045).** One backend piece: the listing floor, *Proven as it airs*, and the
instructions' series and DRM lines (`autofetch/Proof.kt`, `Investigation.kt`, `Engine.kt`, `Ports.kt`,
`ProductionPorts.kt`, and `tmdb/TmdbClient.kt`'s `TmdbTvDetails`, which gains `status`, `in_production` and
`next_episode_to_air`, all read-only and defaulted). *Acceptance* 26. No route, DTO, screen or migration: `proven` is
already a column.

**Where the 2026-12-14 amendment lands (DEB-8645).** One backend piece: FR-4.3's kept row and *Propose*, FR-9.1's
filing of an approved number, and FR-5.1's step 5 (`autofetch/Proof.kt` `proveMapped`, `Proposals.kt`,
`Investigation.kt`'s mapped review rows and instructions, `Engine.kt`'s `queued` condition, and
`ui/AutofetchInvestigationHtml.kt`'s `mappedRows`, which gains the badge). *Acceptance* 27. No route,
DTO, screen or migration: the review row's `notOnTmdb` and its badge already exist.


**Where the 2026-12-17 amendment lands (DEB-8850).** Four pieces, one after another, each its own task, `blocked` by
the one before. None of them is junior work: a new container, a security boundary, and the session.

1. **Estate + backend: the sandbox and its tools** (FR-17.1, FR-17.2 without `prove`, FR-17.3, FR-17.10). The sandbox
   image, the outbound proxy on the site lane, and `shell` and `write_file` in `autofetch/Investigation.kt`'s tool set.
   Munin's answer on placement and the network comes first. Acceptance 28's *Sandbox reach* and *Pacing holds*.
2. **Backend + admin: the script recipe and `prove`** (FR-17.2's `prove`, FR-17.4, FR-17.5, FR-17.9). FR-4.1's
   `script` kind in the recipe schema, the engine running a script part in the sandbox, the DRM read from the produced
   file, the review's script header, and the `max_turns` bounds. Acceptance 28's *A script recipe* and *DRM*.
3. **Backend: the session in the sandbox and the sign-in wall** (FR-17.6, FR-17.7). The scrub, the cookie file for a
   script's run, and the widened proof. Acceptance 28's *The session is never sent* and *The sign-in wall*.
4. **Backend: the repair** (FR-17.8). The trigger after a failed run, the once-a-day guard, the unchanged-numbering
   check, the review hand-off and Activity's lines. Acceptance 28's *Repair*, then the DR step on prod.
5. **Backend: the budget** (FR-17.13, 2026-12-20). The 60-read cap with the sandbox on, the proof's own count of 30,
   FR-2.3's 25 lifted for a sandbox investigation, and a failing script as a correction (`autofetch/Investigation.kt`,
   `Proof.kt`, the sandbox proxy's counter). *Acceptance* 28's *The budget*. No route, DTO, screen or migration: the
   run line's *of 60* is text.
6. **Backend: try with the session, keep what was learned, and 40 steps** (FR-17.14, 2026-12-20). `try_script` in the
   tool set, the per-site record of the last failed investigation and its hand-over to the next one, and the one-time
   raise of `max_turns` (`autofetch/Investigation.kt`, `Investigations.kt`, `AutofetchStore.kt`, the config loader).
   *Acceptance* 28's *Trying with the session*. The per-site record is a new table, so this piece carries a migration:
   it ends the retag-only rollback for its deploy.
7. **Backend: the DR reader as a seed, and seeds before turn 1** (FR-17.15, 2026-12-21). The seed mechanism (resources,
   the proof before turn 1, the repair's first try, the Activity line), the `dr.dk` seed itself, which starts from the
   scripts DEB-9652's first sample kept in `autofetch_site_learning` (no secrets, checked by QA) and from yt-dlp
   #18212's notes on the new API, and the refusal sentence. *Acceptance* 28's *A seed first*. No route, DTO, screen or
   migration.
8. **Backend + admin: the sign-in cookie a reader names** (FR-3.6, FR-10.8, FR-12, FR-17.15; 2026-12-21, DEB-9751). The
   field in `seed.json` and the `dr.dk` reader's entry, the check in `AutofetchService.setSession` after
   `SiteSessions.parse`, `signInHost` on the investigation view and the site entry (`ui/AutofetchWire.kt`), and the hint
   and placeholder in `ui/AutofetchInvestigationHtml.kt`'s `afSessionHint` and `afSessionPaste`. *Acceptance* 29. An
   added DTO field, no migration, no CSS class.
9. **Backend: the model may say the session does not sign in** (FR-17.16, 2026-12-22, DEB-8850). The engine's sentence
   and the `needs_sign_in` gate (`autofetch/Investigation.kt`: `sessionWorks`, `halfwayNotice`, the gate at the
   `needs_sign_in` answer, `SignIn.sentence`, the opening message's session line), the ending's log line, and the
   repair's Activity warning and its hold until a session is saved (`autofetch/Investigations.kt`: `failed`,
   `settleRepair`). *Acceptance* 28's *A session that does not sign in*. No route, DTO, screen or migration.
10. **Backend + admin: a sign-in auto-fetch cannot take** (FR-3.6, FR-10.8, FR-12, FR-17.15, FR-17.16; 2026-12-22,
    DEB-10143). `AutofetchService.setSession`'s `422` for a site whose reader names a sign-in host, in place of
    DEB-9751's cookie check (`SiteSessions.carriesSignIn`, `noSignInCookieFor`); the ending's sentence where a reader's
    exit 3 or an accepted `needs_sign_in` ends the investigation on such a site (`autofetch/Investigation.kt`); the
    forget at start with its Activity line and the resume of a run-out stop; a run's sign-in refusal that does not stop
    such a site; the repair's daily try and its once-only warning (`autofetch/Investigations.kt`, `settleRepair`);
    *Dismiss* only and no *Replace session* where `signInHost` is set (`ui/AutofetchInvestigationHtml.kt`,
    `ui/FetchersTab.kt`); `drtv.py`'s media step and its tests. *Acceptance* 30. No new route, DTO field, migration or
    CSS class.

**Where the 2027-01-01 amendment lands (DEB-11810).** Three pieces, each its own task. None needs a migration, a new
route or a CSS class. Piece 1 comes first, because a DR fetcher is failing every 6 hours on prod today. Piece 3 touches
no code the other two touch, so it may run beside them on another seat.

1. **Backend + admin: Can't sign in** (FR-3.6, FR-17.8, FR-17.16, FR-10.2's *Can't sign in*, FR-12's `attention` with
   `"sign_in"`).
   - The state and its sentence, set by the run's sign-in refusal on such a site and by a repair that ends *Needs a
     sign-in* there (`autofetch/Engine.kt`, `autofetch/Investigations.kt` `settleRepair`).
   - The strikes given back, and *Try again*'s way out (`Engine.kt`'s failure count and its `ok` on a placed item).
   - The reader's try ahead of the AI and limit gates (`Investigations.failed`, and `Investigation.kt`, where
     `ai.settings()` is read before `trySeed`).
   - The view, the Dashboard row and the webhook (`autofetch/Runtime.kt` `view` and `dashboardRows`,
     `ProductionPorts.kt` beside `notifySiteStopped`, `ui/AutofetchWire.kt`).
   - The row state and *Try again* (`src/wasmJsMain/.../ui/FetchersTab.kt`, `ui/AutofetchHtml.kt`).
   - *Acceptance* 31's first four bullets. Admin QA is a browser check, and no device is needed.
2. **Backend + admin: Waiting for you** (FR-10.2's *Waiting for you*, FR-12's `attention` with `"waiting"`). Built on
   piece 1's `attention`, Dashboard row and webhook. What it adds is the state's sentence from the waiting items, and
   the enter-once notification worked out at the end of a run. *Acceptance* 31's *Waiting for you*.
3. **Backend: a title TMDB names exactly** (FR-4.3). The check sits in `Engine.kt`'s `mapped` branch, before
   `waiting(f, item, "no number approved yet")`, and uses the TMDB episode names the run already reads. It reuses
   `…/number`'s `409` test for a free number. *Acceptance* 31's *A title TMDB names exactly*. It is one rule with a
   `linuxX64Test` as its proof and no wire change, so it is small enough for a junior brief.

## Amendment 2026-11-12 — the *Check* picker is the shared one (DEB-4387)

FR-6.2's *Every 6 h* · *Daily at* · *Weekly on* becomes the shared control of [`one-schedule-picker-for-every-recurring-job.md`](one-schedule-picker-for-every-recurring-job.md) FR-3: any set of weekdays, every N
days, weeks, months or years, and a cron. The column keeps its name. `every6h`, `daily@` and `weekly@` stay
readable for good and are rewritten in the new form at the fetcher's next save. FR-2.3's floor still holds (never
more often than every 6 hours), and so does its minute spread.
