# Samsung TV install requests and release readiness
Task: DEB-4842

> Owner approved the Samsung TV install plan on 2026-11-17 in DEB-13, with implementation after the existing Tizen work. This file specifies the backend and admin-site half. DEB-4843 owns the Android guide and installer; DEB-4844 owns device QA. Sjúrður approved the migration and additive DTOs on DEB-4842 on 2026-11-17, with the contract details in the amendment below.

## Scope

A signed-in Ravilo viewer asks the owner to add one Samsung TV's DUID to the release certificate. The owner approves or rejects in the jellystructure admin site. A request becomes Ready when the current public release's Tizen package contains that DUID. This page is for the owner; the viewer flow is Android phone only. No release workflow or certificate-signing change is part of this task.

## Requirements

**FR-1 · Persist requests per viewer and TV.** Store one `samsung_tv_requests` row per `(account, duid)`, with a server-issued id; the lowercase, dash-free Jellyfin `account_id` from the device token, DUID, model, Tizen version and friendly name; state; created and decision times and actor; optional decision note; `ready_from_release` and the verified `ready_wgt_url`. Preserve withdrawn and rejected decisions in the row. A new request for the same account and DUID after withdrawal or rejection replaces its request details and returns to Requested; an already active request returns its existing row. A different account's row is separate. Times are UTC epoch seconds. Never log request bodies or DUIDs.

**FR-2 · Viewer routes require a device token and reveal only the caller's rows.** The prefix is `/api/tv/samsung-requests`, which the existing `/api/tv/` auth fence handles. The contract is additive; no existing route or DTO changes.

| Method and path | Request | Success | Refusal |
| --- | --- | --- | --- |
| `POST /api/tv/samsung-requests` | JSON `{duid, model, tizen_version, name}` | `201` with the viewer row when newly requested; `200` with the existing active row | `400` invalid/oversize fields; `409` active-request cap; `401` absent or invalid device token |
| `GET /api/tv/samsung-requests` | none | `200` JSON `{requests: [row]}` newest first | `401` absent or invalid device token |
| `DELETE /api/tv/samsung-requests/{id}` | none | `200` with Withdrawn after a Requested row, or the unchanged Rejected/Withdrawn row; repeat is idempotent | `404` unknown id or another viewer's row; `409` if the decision is Approved or Ready |

The viewer row has `id`, `duid`, `model`, `tizen_version`, `name`, `state`, `created_at`, `decided_at`, `decision_note`, `ready_from_release`, and `wgt_url`. DTO properties use `@SerialName` for these snake_case wire names. States are `REQUESTED`, `APPROVED`, `READY`, `REJECTED`, `WITHDRAWN`. `wgt_url` is non-null only in Ready and points to the `.wgt` asset of `ready_from_release`; the phone downloads that exact asset. DUID is case-normalized to uppercase and must match `[A-Z0-9]{8,32}`. `model` and `name` are 1–120 characters, `tizen_version` is 1–32, and a decision `note` is at most 500; control characters are refused. A viewer may have at most 10 active (`REQUESTED`, `APPROVED`, or `READY`) rows; a new active request above that cap answers `409`. The server derives account identity from the device token, never from the body. Withdrawal of Requested changes it to Withdrawn. DELETE on Rejected returns 200 with the row unchanged; repeat DELETE on Withdrawn does too. The owner no longer needs to act on a Withdrawn row. `state` is a string on the wire, so old installed phones can decode a future state.

**FR-3 · Admin routes require the existing admin cookie session.** The prefix is `/api/samsung-tv/requests`; it is outside `/api/tv/` and therefore cannot be reached with a viewer device token. The list returns all rows, newest first, including withdrawn rows, with the viewer's display name and account id. `release` is `{tag: String?, checked_at: epochSeconds?, error: String?}`. `certificates` is `{author_expires_on: "2027-09-18", author_days_left: Int, distributor_expires_on: "2027-11-16", distributor_days_left: Int}`; days left are computed from the server clock. The admin page warns when either value is at most 60. The error field reports a release-check failure without changing the last verified state.

| Method and path | Request | Success | Refusal |
| --- | --- | --- | --- |
| `GET /api/samsung-tv/requests` | none | `200` JSON `{requests: [adminRow], release: releaseStatus, certificates: certificateStatus}` | `401` no admin session; device token alone cannot enter |
| `POST /api/samsung-tv/requests/{id}/decision` | JSON `{decision: "APPROVE" | "REJECT", note: String?}` | `200` updated admin row, read from persisted state | `400` invalid decision/note; `404` unknown id; `409` already decided or withdrawn; `401` no admin session |

An admin row extends the viewer row with `requester_name`, `account_id`, and `decided_by`. A decision is one conditional `UPDATE … WHERE id=? AND state='REQUESTED'` with `changes()` checked, so only a Requested row can be decided. Withdrawal uses a guarded `UPDATE … WHERE id=? AND state IN ('REQUESTED','REJECTED')`; the Rejected branch leaves its row unchanged. Reconciliation uses `WHERE state IN ('APPROVED','READY')` so it cannot undo a concurrent decision or withdrawal. Approve sets Approved; Reject sets Rejected. A note is optional and visible to the requester. Admin actions and the page never infer a new state locally: render the server response, then refresh the server list.

**FR-4 · Readiness follows the latest release's signed package.** On startup and at most hourly, fetch metadata for the latest published GitHub release of `jeggy/jellystructure`, select its `ravilo-tizen-*.wgt` asset, download it with size and timeout bounds, and read `signature1.xml` from inside the ZIP. Parse `URN:tizen:deviceid=` values from the distributor certificate in that signature. The certificate parser reads exact ASN.1 URI lengths and accepts only 8–32 uppercase alphanumeric device IDs, matching request validation. An Approved row whose DUID occurs there becomes Ready with `ready_from_release` equal to the release tag. A Ready row whose DUID is absent from a later latest release becomes Approved again and loses its ready tag and URL; this prevents the phone installing a package that does not cover its TV. Send `If-None-Match` with the saved ETag; `304` keeps the last verified state. A failed check preserves the last verified state and reports a release-check error to the admin page. The parser fails closed on missing or malformed signatures and never treats a release asset name alone as proof. The URL is only built from the GitHub release asset for the verified tag, using HTTPS under `github.com/jeggy/jellystructure/releases/download/`; no client input supplies it. No CI or certificate-signing change is needed. The v1.70 public `.wgt` is a regression fixture: both `EXCKEBBVWCGFC` and `XTCJYJZXZBZVK` must be detected.

**FR-5 · Admin page: Samsung TV requests.** A Ravilo-section navigation item opens a page listing requester, friendly name, model, Tizen version, DUID with a Copy button, state, request/decision dates, note, and Ready release. Requested rows have Approve and Reject controls with an optional note. A button copies the DUIDs of all Approved and Ready requests for certificate issuance, once per DUID. The page warns beginning 60 days before the author certificate expiry (2027-09-18) and the distributor certificate expiry (2027-11-16), including which certificate and its date. Its copy comes from shipped `i18n/*.json` for all admin languages. Clipboard results and server errors are announced accessibly. The UI renders server state after each decision and release refresh.

**FR-6 · Verification.** Automated `:linuxX64Test` route tests cover create/list/withdraw, account isolation, input validation, decision transitions, and non-admin refusal. A parser/reconciliation test uses the real v1.70 `.wgt` or a byte-identical frozen fixture, so Ready changes without an admin checkbox and only for a covered DUID. The admin page is built in the existing Wasm CI job. QA checks its copy controls, state changes, and certificate warning dates, then DEB-4844 covers the Pixel 7 and Tizen emulator end-to-end flow.

## Amendment — 2026-11-17 (Sjúrður protocol and migration review)

The approved wire uses snake_case names with `@SerialName` in `:shared`, and state remains an open string. `samsung_tv_requests` uses `UNIQUE(account_id, duid)` and is created in the next free `.sqm` and byte-identically in `SamsungTvRequests.sq`; both migration replay tests drop it before replay. All decisions, withdrawals and release reconciliation are guarded SQL writes with `changes()` checks. FR-2/FR-3 now fix validation limits, the ten-active-request cap, Rejected DELETE idempotence, release/certificate status shapes, and the verified GitHub-only asset URL. Release polling is at most hourly with ETag revalidation. These clarify the owner-approved behavior; no existing DTO or route is changed.

## Amendment — 2026-11-23 (DEB-5409): an approved TV the current release already covers is Ready at once

On DEB-5356 the owner approved his own set, whose DUID `URN:tizen:deviceid=` already carried in the current release. His phone then read *Approved, waiting for release* until the next hourly FR-4 check. His words (15:48Z): *"no need for this state … as this device is already approved."* The server already holds the device ids of the last verified release in memory (`SamsungTvRelease`'s verified tag, URL and covered set). This amendment uses them at the moment of the approval, without waiting for the next poll.

**FR-7 · The last verified release decides at approval.** The owner answered on DEB-5409 (2026-11-23): a TV already in the certificate is still approved by him; once approved, it is ready at once.
- **At create, nothing changes.** Every new or reopened request (FR-1) is `REQUESTED` and waits for the owner's decision, covered or not.
- **At approval.** An APPROVE of a DUID in the last verified latest release's covered set writes `READY`, that release's tag and verified `wgt_url`, `decided_at` now and `decided_by` the approver, in the one guarded `UPDATE … WHERE id=? AND state='REQUESTED'` of FR-3. An uncovered DUID is `APPROVED` as before.
- **Reconciliation is unchanged** (FR-4): it still touches only `APPROVED` and `READY` rows, so a covered `REQUESTED` row stays with the owner.
- **When nothing is verified yet** (startup before the first check, or a failed check), APPROVE writes `APPROVED` and the next check moves it, as before FR-7.
- **Demotion is unchanged.** A Ready row whose DUID a later release drops goes back to `APPROVED`.
- The covered set is never written to the database or the log (FR-1's rule on DUIDs).

**FR-8 · The admin page.** `samsung_requests.state_approved` (*Approved, waiting for release*) keeps its meaning, but only a TV that is not covered yet can still show it. Approve and Reject on a Requested row are unchanged.

**Verification.** `:linuxX64Test`, against the frozen v1.70 fixture:
- a create of `EXCKEBBVWCGFC` answers `REQUESTED`, as every create does;
- an APPROVE of that row answers `READY` with the fixture's tag and URL;
- an APPROVE of an uncovered DUID answers `APPROVED`;
- a reconciliation leaves a covered Requested row `REQUESTED`;
- with no verified release, APPROVE answers `APPROVED`.

**No wire change.** The states, fields and routes are FR-2's and FR-3's, and every installed phone from v1.72 decodes `READY` already.

## Amendment — 2026-11-27 (DEB-5905): the admin page follows the push and shows each viewer's TVs together

The owner, on DEB-5905, after a second TV's request never reached this page: *"So it's easier to see a list of all my Samsung TVs and all my TV requests."* The page loads its list once, when it opens, and again only on *Refresh*. So it can't show a request that arrives while it is open. The constitution says the admin renders server-pushed state, and the support tickets (DEB-1500) and the Dashboard (DEB-2498) already work that way. Nothing tells the owner a request is waiting either. The phone half is the amendment of the same date in `samsung-tv-install-from-the-phone.md`.

**FR-9 · The list follows the push.** Each of these writes publishes a new `JobEvent.SamsungTvRequestsChanged` on the admin `/ws` socket, the way `SupportTicketChanged` does:
- a create or reopen that saves a row (FR-1);
- a withdrawal that changes a row (FR-2);
- a decision (FR-3);
- a reconciliation that changes at least one row (FR-4, FR-7).

The event carries only `requested`, the count of rows in `REQUESTED`. It carries no DUID, name or account. An open Samsung TV requests page then re-reads `GET /api/samsung-tv/requests` and renders that answer. *Refresh* stays.

**FR-10 · A count on the menu item.** The Ravilo section's *Samsung TV requests* item shows the number of Requested rows, with the same `count` badge the Triage and AI items use. It is hidden at zero. The count is read when the shell loads (an additive `requested` field on the FR-3 list, or the event's count) and follows every FR-9 event.

**FR-11 · One block per viewer.** The page groups its rows by requester. Each block is headed by the viewer's display name and how many TVs they have in each state. Inside a block the rows stay newest first, and the blocks are ordered by their newest row. Withdrawn rows are in their block under a quiet *Withdrawn (n)* that is closed by default. Every row keeps FR-5's columns and controls.

**Verification.** `:linuxX64Test`: each of FR-9's four writes publishes one event with the right count, a refused or unchanged write publishes none, and the list carries `requested`. The page is built in the existing Wasm CI job. QA checks that a request sent from the phone appears on an open page without *Refresh*, and that the menu count rises with the request and falls with its decision.

**Wire.** These changes are additive: a new admin push event and a new field on the admin list. The viewer routes and every DTO an installed phone reads are unchanged. An old admin page ignores the event.

## Amendment — 2026-11-28 (DEB-6184): the distributor certificate expires 2027-11-28

The distributor certificate was re-issued on 2026-11-28 (DEB-6170, `SamsungCertificate-Ravilo-3`). v1.75's `.wgt` is signed with it and its `notAfter` is 2027-11-28, verified on DEB-6172; the author certificate is unchanged (2027-09-18). So the distributor date in FR-3's `certificates` and in FR-5's warning is **2027-11-28**, not 2027-11-16. FR-3 and FR-5 above read 2027-11-16 as shipped in v1.74 and earlier.

**No wire change.** Same field, new value. The 60-day warning threshold is unchanged.

**Verification.** `:linuxX64Test`: `samsungCertificateStatus` answers `distributor_expires_on` `2027-11-28`, and its days left reach 0 at that date.

## Amendment — 2026-11-29 (DEB-6231): both certificate dates are read from the release package

The distributor certificate was re-issued again on 2026-11-29 (DEB-6226, `Ravilo-4`, adding the lab Tizen 3.0 emulator). Its `notAfter` is 2027-11-29, a day after DEB-6184's hard-coded 2027-11-28. Every re-issue moves the date, and a date written into the code is wrong from the first release signed after it. So the dates in FR-3's `certificates` and FR-5's warning are no longer constants.

**FR-12 · The certificate dates come from the verified release.** When FR-4's release check verifies a package, it also reads `notAfter` from the leaf certificate of `signature1.xml` (the distributor, the same certificate whose device ids it already reads) and of `author-signature.xml` (the author). `distributor_expires_on` and `author_expires_on` are those dates in UTC as `YYYY-MM-DD`, and days left are computed from them as today. Both UTCTime and GeneralizedTime are read. A 304 revalidation keeps the dates of the last verified package.
- **Before any check has succeeded**, or when a package's date can't be read, the field answers a built-in fallback: author 2027-09-18 and distributor 2027-11-29. An unreadable date never fails the release check, which still decides on device ids alone.
- The fallback is only a floor for a fresh server. A re-issue no longer needs a code change or an amendment.

**No wire change.** The fields, types and the 60-day threshold are FR-3's and FR-5's.

**Verification.** `:linuxX64Test`. The public v1.70 fixture (`src/linuxX64Test/resources/samsung/ravilo-tizen-v1.70.wgt`) reads distributor `2027-11-16` and author `2027-09-18`. A package whose signature lacks either certificate falls back to the built-in date for that field, and its device ids are read as before. `samsungCertificateStatus` with no verified release answers the fallbacks. Days left reach 0 at the date read.

## Amendment — 2026-12-12 (DEB-8243): every viewer's block is headed by a name a person can read

The admin-on-a-phone audit (DEB-8238) found the page 469 px wide on a 375 px phone. FR-11 heads each block with the viewer's display name, but FR-3's list takes that name only from the viewer's **paired devices**. When none of a viewer's devices is still paired, `requester_name` falls back to the raw `account_id`: 32 hex characters with no break opportunity. That word sets the page width, and nobody can recognise it. The owner picked option A of the round on 2026-12-11. The drawing of record is `design/incoming/2026-12-11-phone-overflows/`, option A. Where the drawing and this file disagree, this file wins.

**FR-13 · The name comes from Jellyfin when no device has it.** For each row, the server resolves `requester_name` in this order:
1. the Jellyfin user name of a paired device for that account, as today;
2. otherwise, the `Name` of the Jellyfin user with that id, from the users list (`getUsersOrNull`), matched lowercase and dash-free like `account_id`;
3. otherwise, `account_id`, as today.

The users list is read at most once per request, and only when some row's account has no paired device. `POST /api/samsung-tv/requests/{id}/decision` resolves its one row the same way.

**FR-14 · An account Jellyfin no longer has is a *Removed viewer*.** The admin row gains `requester_removed: Boolean` (`@SerialName("requester_removed")`, default `false`). It is `true` only when step 2 read the users list successfully and found no user with that id. A failed or skipped read leaves it `false`, because an unreachable Jellyfin does not prove the account is gone. On the page:
- A block whose rows are `requester_removed` is headed ***Removed viewer*** (new key `samsung_requests.removed_viewer`: en *Removed viewer*, da *Fjernet seer*, fo *Burturtikin áskoðari*). Under the heading, a `tiny muted` monospace line holds the `account_id` with `.wrap-any`. Each card's *Requester:* line says *Removed viewer* too.
- Every other block is headed by `requester_name`, as today. The `<h2>` carries `.wrap-any`, so an id that is still a fallback (step 3 with a failed read) wraps instead of widening the page.
- The DUID `<code>` carries `.wrap-any` as a guard. FR-2 caps a DUID at 32 characters, which fit today.

The state counts, the *Withdrawn (n)* fold and every FR-5 column and control are unchanged. The build needs no CSS: `.wrap-any` is already shipped in `design/app/app.css`.

**FR-15 · The page fits a phone.** At a 375 × 667 and a 412 × 915 viewport, with a removed viewer, a viewer named only by Jellyfin and a viewer with a paired device, `document.documentElement.scrollWidth` equals the viewport width on `#/samsung-tv-requests`. At 1280 px the page looks as it does today, apart from the new heading text.

**Wire.** The change is additive: one new field on the admin row, read only by the admin page of the same build. `requester_name` keeps its type and its id fallback, so an older admin page renders exactly as before. The viewer routes and every DTO an installed phone reads are unchanged. No migration.

**Verification.**
- `:linuxX64Test` in `SamsungTvRoutesTest`:
  - a paired device's name wins;
  - with no paired device, the Jellyfin user's name is used and `requester_removed` is `false`;
  - an account the users list lacks answers its id and `requester_removed` `true`;
  - a failed users read answers the id and `false`;
  - the users list is not read when every account has a paired device;
  - the decision response resolves the same way.
- A Playwright spec at 375 and 412 asserts FR-15's widths and the *Removed viewer* heading.
- QA on the Pixel 7 in Chrome against prod's admin, plus a desktop check.

## Amendment — 2026-12-18 (DEB-9203): a Ready row carries its package version

`a-samsung-tv-takes-its-app-from-the-server.md` gives the Samsung package a version of its own (its FR-9), separate
from the release tag. The phone compares a TV against that version (its FR-12).

**FR-16 · `package_version`.** When FR-4's check verifies a release `.wgt`, it also reads `config.xml`'s `version`
attribute from inside the ZIP. The viewer row (FR-2) and the admin row (FR-3) gain `package_version: String?`
(`@SerialName("package_version")`). It is non-null only in `READY`, and it is the version of the `ready_from_release`
package. Like the covered set, it is held in memory with the last verified release: a `304` keeps it, and a failed
check keeps the last one. It is never written to the database. A package whose `config.xml` is missing or carries no
version leaves the field `null` and still decides readiness on device ids alone.

**Wire.** One additive, nullable field. Every installed phone ignores it. No migration.

**Verification.** `:linuxX64Test`:
- the v1.70 fixture reads `1.70.0`;
- a fixture without a version reads `null` and still answers Ready for a covered DUID;
- a Requested or Approved row carries `null`.

## Amendment — 2026-12-24 (DEB-8406): the admin draws a TV's name decoded, as the phone does

Høgni found it on QA row DEB-8282 (2026-12-12): FR-5's page shows a TV's friendly name with a literal entity, for
example `[TV] Someone&apos;s TV`. Samsung's `:8001/api/v2/` HTML-escapes the name. The phone stores and sends it raw
on purpose, and decodes it only to draw it (`samsung-tv-install-from-the-phone.md`, DEB-6188 FR-10, `fc9d7cbbb`).
The admin page prints the stored text as it is.

**FR-17 · A TV's name is drawn decoded.** FR-5's page draws each row's `name` through the same one-pass decode the
phone uses:
- the named references `&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;` and `&nbsp;` are decoded;
- so are the numeric references `&#n;` and `&#xh;`, for a code point from 1 to 0x10FFFF outside the surrogates;
- one pass only, so `&amp;lt;` reads `&lt;`, not `<`;
- an unknown or out-of-range entity stays as written.

The decoded text is then HTML-escaped exactly as today, so a name that decodes to `<b>` draws as the text `<b>`,
never as markup.

The decoder moves from `ravilo-ui`'s `samsungtv/TvFacts.kt` into `:shared` (`dev.jellystructure.shared.tv`), so the
phone and the admin call one function. The phone's behaviour does not change.

Only the drawing changes. The stored row, the DUID match, the wire and both Copy buttons (they copy DUIDs only) are
unchanged. No CSS, no migration.

**Verification.**
- `:shared:desktopTest`: a new `HtmlEntitiesTest` carries the decode cases now in `TvFactsTest`, which are every
  named entity, decimal and hex references, an emoji above U+FFFF, the one-pass `&amp;lt;` case, and an unknown, a
  zero and a surrogate reference left as written. A plain string comes back unchanged.
- `:ravilo-ui:desktopTest --tests '*TvFactsTest*'` stays green with the function imported from `:shared`.
- QA: in a desktop browser on the prod admin's *Samsung TV requests*, a row whose TV name holds an apostrophe reads
  `'`, not `&apos;`.
