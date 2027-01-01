#!/usr/bin/env bash
# Regression fence for hand-authored CSS that a design-sync silently strips.
#
# design/app/*.css is exported wholesale by the separate design-mockup project on every "updated
# designs" sync (see CLAUDE.md "Watch the loop") — a rule added here, in the repo, with no matching
# source in that project gets clobbered on the next export with no warning.
#
# This has now happened THIRTEEN times (2026-07-13, 07-31, 08-02, 08-07, 08-10 ×2, 08-11, 08-13,
# 08-28, 09-02, 09-05, 09-12, 09-16), wiping the same blocks over and over. Prose warnings did not
# stop it: the CLAUDE.md warning added after the 3rd incident was followed by five more. This script
# is the technical fence instead — it was created after the 2nd incident (Phase 138) but only ever
# tracked ONE rule, so it kept passing while everything else was being wiped. It now covers every
# block a sync has actually destroyed.
#
# 13th incident (2026-09-16) also deleted the 3 font .woff2 binaries AGAIN (see the font-existence
# check below — wf.css referencing the right URL isn't enough if the file itself is gone) and, for
# the first time, reintroduced REAL de-anonymized infrastructure values (real IPs, a real domain, a
# real private-tracker name + its announce passkey) across ~20 spec files and design/app/{metadata,
# library,seeding}.js — see scripts/check-deanonymization.sh, a separate fence for that class.
#
# The 9th incident (08-28) also hit two files this script didn't cover at all: it reverted the
# 2026-08-13 .sx-scoping fix in segments.css wholesale (caught by check-css-scoping.sh, run alongside
# this script) AND quietly dropped ravilo-player.js's R208 episode-rail auto-hide, which no fence
# caught since that file isn't CSS. Both are now tracked below.
#
# ADD A LINE HERE whenever a design-sync-fragile CSS fix lands in this repo. That is the whole point of
# this file; a fix that isn't listed here is one sync away from silently disappearing again.
set -euo pipefail
cd "$(dirname "$0")/.."

fail=0

# check <file> <description> <literal-substring-that-must-be-present>
check() {
  local file="$1" desc="$2" pattern="$3"
  if ! grep -qF "$pattern" "$file"; then
    echo "MISSING      $desc"
    echo "             (not found in $file: $pattern)"
    fail=1
  fi
}

APP="design/app/app.css"
DETAIL="design/app/detail.css"
WF="design/app/wf.css"

# ---- app.css -------------------------------------------------------------------------------------
# Phase 138 — "Recently processed" + "Quick actions" are desktop-only on the Dashboard.
check "$APP" "dashboard mobile-hide (.dash-sidecol)" \
  ".dash-sidecol { display: none; }"
# minmax(0, 1fr), not bare 1fr: without it any unwrapped long string (a series title, a raw filename)
# becomes the main column's automatic minimum and blows the whole page wider than the viewport.
check "$APP" "shell grid width fix, desktop (.shell minmax)" \
  "grid-template-columns: 248px minmax(0, 1fr)"
check "$APP" "shell grid width fix, mobile (.shell minmax)" \
  ".shell { grid-template-columns: minmax(0, 1fr); }"
# DEB-6410 (DEB-6347, FR Acceptance 8) — a release-style file name has no break opportunity and widened the
# page at 412 px; the damaged-file banner's rows carry this class.
check "$APP" "unbreakable file names wrap (.wrap-any)" \
  ".wrap-any { overflow-wrap: anywhere; min-width: 0; }"
# Phase 148 — collapsible sidebar nav groups (.group-label doubles as a <button>).
check "$APP" "sidebar collapsible nav groups (.nav-group)" \
  ".app-side .nav-group { display: flex; flex-direction: column; }"
check "$APP" "sidebar nav group toggle (.group-toggle)" \
  ".app-side .group-label.group-toggle"
check "$APP" "sidebar nav group chevron (.grp-chev)" \
  ".app-side .nav-group.collapsed .grp-chev"
# DEB-1492 (2026-10-16) — the AI page's shared chrome, promoted from round 5 by hand: the tab strip came
# from the design project's support.css and the lost-connection strip from ai.html's inline <style>, and
# NEITHER of those two files is served, so app.css is the only copy that ships. The design project's own
# app.css has no idea these rules exist.
check "$APP" "AI page tab strip (.tk-tabs)" ".tk-tabs { display:flex; gap:4px;"
check "$APP" "AI page lost-connection strip, FR-7 (.ai-offl)" ".ai-offl { display:none; align-items:flex-start;"
check "$APP" "AI page lost-connection strip is revealed by main.ws-lost" "main.ws-lost .ai-offl { display:flex; }"
check "$APP" "AI page lost-connection disables Download/No thanks/Rebuild, FR-7" \
  "main.ws-lost #ai-suggestions :is([data-dl],[data-no],#sg-rebuild)"

# DEB-8244 (FR-10) — the admin's touch tier: one pointer-keyed block, and the chip's 44 px hit area inside it.
check "$APP" "touch tier (@media (pointer: coarse))" "@media (pointer: coarse) {"
check "$APP" "touch tier chip hit area (.chip::after)" "html .chip::after {"
# DEB-8522 (FR-7) — the schedule control's fields: wf.css's `.sch .input` and processing.css's `.pfx .pf-age` rules outrank the generic field rule.
check "$APP" "touch tier schedule fields (.sch)" "html .sch .input,"
check "$APP" "touch tier Processing tier fields (.sch-n)" "html .pfx .pf-age .pf-agectl .sch-n { font-size: 16px; min-height: 44px; }"
# DEB-8784 (FR-2) — the controls the table never named: burger, ＋ Add, ✕, the Layout nav, bare checkboxes, ranges, summary, and the two in-line hit areas.
check "$APP" "touch tier burger 44 x 44" "html .app-topbar .burger { width: 44px; height: 44px; }"
check "$APP" "touch tier ＋ Add" "html .cw-add { height: auto; min-height: 44px; min-width: 44px; }"
check "$APP" "touch tier tag chip ✕ hit area" "html .cw-chip .x::after {"
# DEB-9366 (FR-4 amendment) — a tag / genre chip's ✕ sits above the chip's 44 px overlay; without it the tap lands on the chip and nothing is removed.
check "$APP" "touch tier chip ✕ above the chip overlay (.rm, .genre-rm)" "html .chip .genre-rm { position: relative; z-index: 1; }"
check "$APP" "touch tier chip ✕ above the chip overlay, selector (.chip .rm)" "html .chip .rm,"
check "$APP" "touch tier chip ✕ hit area (.rm::after, .genre-rm::after)" "html .chip .rm::after,"
check "$APP" "touch tier nav item / summary / range floor" "html input[type=\"range\"] { min-height: 44px; }"
check "$APP" "touch tier bare checkbox label row" "html label:has(> input[type=\"checkbox\"]) { min-height: 44px; align-items: center; }"
check "$APP" "touch tier bare checkbox keeps its size beside a long label (flex: none)" "html input[type=\"checkbox\"] { width: 22px; height: 22px; flex: none; }"
check "$APP" "touch tier file-fix tick 44 x 44 hit area" "html .tick-hit { display: inline-flex; align-items: center; justify-content: center; min-width: 44px; min-height: 44px; }"
check "$APP" "touch tier in-line hit areas (.ov-more, a.badge.info)" "html a.badge.info::after {"

# DEB-8242 (FR-4, FR-5) — a title page on a phone: the one-line tab strip and the Option 1 header.
# FR-4's strip: `flex-wrap: wrap` put seven tabs on two or three lines and pushed the strip off the
# first screen under a banner. The fade is a CLASS THE KOTLIN TOGGLES (`more-l` / `more-r`), because
# FR-4 says an edge fades only while there is more strip past it and CSS cannot ask that question —
# so the three mask rules and the toggling are one fix in two halves, and the two-edge one is the
# combination no single-edge test would notice.
check "$APP" "tab strip is one scrolling line on a phone, FR-4" \
  "flex-wrap: nowrap; overflow-x: auto;"
check "$APP" "tab strip tabs do not shrink or wrap, FR-4" \
  ".tabs2 a, .tabs2 span { flex: none; white-space: nowrap; }"
check "$APP" "tab strip fades only where more strip is left, both edges, FR-4" \
  ".tabs2.more-l.more-r {"
# FR-5's header: the four rows are made by three 100 %-basis children of a wrapping flex row, scoped
# to `.pagebar:has(.pb-more)` — a bare `.pagebar` is every page's header and would break the title
# onto its own line on the Dashboard, Library, Activity and Settings too.
check "$APP" "title header rows: the title takes a line of its own, FR-5" \
  ".pagebar:has(.pb-more) > h1 { flex: 0 0 100%; font-size: 1.45rem; line-height: 1.18; text-wrap: balance; }"
check "$APP" "title header rows: the spacer is the line break, FR-5" \
  ".pagebar:has(.pb-more) > .spacer { flex: 0 0 100%; height: 0; margin: 0; }"
check "$APP" "title header: one primary takes the width left, FR-5" \
  ".pagebar:has(.pb-more) > .split > .btn.primary:first-child { flex: 1; justify-content: center; }"
# FR-5's ⋯: three labelled sections, drawn at every width and hidden above 640 px, plus the two
# things the round's pictures caught and no fence can — the undone `white-space: nowrap` (a `.mi-sub`
# ran 389 px of text off the right edge of a 325 px menu) and the menu pinned to the viewport (three
# sections ran past the bottom of a 667 px screen with Re-pull unreachable).
check "$APP" "⋯ menu sections appear on a phone only, FR-5" \
  ".pb-more .pb-sect { display: block; }"
check "$APP" "⋯ menu items wrap instead of running off the edge, FR-5" \
  ".pb-more .menu-item { white-space: normal; }"
# The title page's ⋯ moved inside `.pb-acts` (DEB-8583), so the pinned menu and the ⋯ surface are keyed on both parents: the album's ⋯ is still a
# direct child of its `.pagebar`. Each guard line below is the line that ENDS the selector list, because the check is a one-line substring.
check "$APP" "⋯ menu is pinned to the viewport on a phone, FR-5" \
  ".pb-acts > .pb-more .menu {"
check "$APP" "the album's ⋯ menu is still pinned to the viewport on a phone, FR-5" \
  ".pagebar > .pb-more .menu,"
check "$APP" "⋯ takes the plain .btn surface beside a full-bleed primary, on a title page, FR-5" \
  ".pb-acts > .pb-more > .btn.ghost {"

# DEB-8583 (FR-1–FR-7) — a title page's header: Pull from TMDB, Save & sync and one ⋯ in `.pb-acts`, the facts in `.pb-facts`, the reason
# in `.pb-why`. Every rule is keyed to one of the three (or to `.pagebar:has(.pb-more)` above) and never to a bare `.pagebar`, so the
# Dashboard, Library, Activity, Settings and album headers do not move (FR-7).
check "$APP" "the three actions are one group that wraps as a unit, DEB-8583 FR-6" \
  ".pb-acts { display: flex; align-items: center; gap: 9px; margin-left: auto; }"
check "$APP" "the ⋯ is drawn at every width on a title page, DEB-8583 FR-4" \
  ".pb-acts > .pb-more { display: inline-flex; }"
check "$APP" "the ⋯ shows its sections at every width on a title page, DEB-8583 FR-4" \
  ".pb-acts .pb-more .pb-sect { display: block; }"
check "$APP" "the desktop ⋯ has a floor, a ceiling and a scroll, DEB-8583 FR-4" \
  ".pb-acts > .pb-more .menu { min-width: 320px; max-width: 360px; max-height: calc(100vh - 170px); overflow: auto; }"
check "$APP" "Pull from TMDB is a plain button that does not shrink, DEB-8583 FR-1" \
  ".pb-tmdb { flex: none; }"
check "$APP" "Save & sync's short label is phone-only, DEB-8583 FR-1" \
  ".pb-lab-min { display: none; }"
check "$APP" "Save & sync's long label is hidden on a phone, DEB-8583 FR-1" \
  ".pb-lab-full { display: none; }"
check "$APP" "the facts are one full-width line, DEB-8583 FR-5" \
  ".pb-facts {"
check "$APP" "TMDB matched is a tick and the words, not a pill, DEB-8583 FR-5" \
  ".pb-facts > .badge.ok::before { content: '✓'; color: var(--ok); font-weight: 700; }"
check "$APP" "the size chip is a fact, not a 44 px tap target, DEB-8583 FR-5" \
  "html .pb-facts > .chip { min-height: 0; }"
check "$APP" "the seeding pill drops its tracker count on a phone, DEB-8583 FR-5" \
  ".pb-facts .sd-pill .sd-sub { display: none; }"
check "$APP" "the reason line is a block paragraph, not a flex row, DEB-8583 FR-3" \
  "flex: 0 0 100%; display: block;"
check "$APP" "on a phone the actions sort after the facts, DEB-8583 FR-6" \
  ".pagebar > .pb-acts { order: 1; flex: 0 0 100%; margin-left: 0; flex-wrap: wrap; gap: 8px 6px; }"
check "$APP" "on a phone the reason sorts after the actions, DEB-8583 FR-3" \
  ".pagebar > .pb-why { order: 2; }"
check "$APP" "on a phone Pull from TMDB and the primary share the line, DEB-8583 FR-6" \
  ".pb-acts > .pb-tmdb { flex: 1 1 auto; justify-content: center; padding-left: 8px; padding-right: 8px; }"
check "$APP" "on a phone the primary takes the width left, DEB-8583 FR-6" \
  ".pb-acts > .split > .btn.primary:first-child { flex: 1; justify-content: center; }"
check "$APP" "at 375 px the ⟲ glyph is dropped so the row fits on one line, DEB-8583 FR-1" \
  ".pb-acts > .pb-tmdb > .mi-ic { display: none; }"

# ---- detail.css ----------------------------------------------------------------------------------
# Phase 44 — the NFO raw viewer (tree + pane) on media/series detail.
check "$DETAIL" "NFO raw viewer layout (.nfo-layout)" ".nfo-layout {"
check "$DETAIL" "NFO raw viewer tree (.nfo-tree)"     ".nfo-tree {"
check "$DETAIL" "NFO raw viewer caret (.nfo-caret)"   ".nfo-caret {"
# DEB-2051 (FR-10) — the AVI→MKV notice's hand-authored rules, promoted by DEB-2137: a later copy over detail.css must
# not lose them silently.
check "$DETAIL" "container-conversion notice (.cv-card)"          ".cv-card {"
check "$DETAIL" "container-conversion scoped focus ring"          ".cv-card .btn:focus-visible, .cv-dlg .btn:focus-visible"
check "$DETAIL" "container-conversion light-theme tints"          "[data-theme=\"light\"] .cv-keep"
check "$DETAIL" "track row restacks at phone width (FR-9 narrow)" ".trk-main > :nth-child(2), .trk-main > :nth-child(3)"
# DEB-2916 (FR-17) — the Episode order control at the top of the episodes card, promoted from the
# design round `newest-first` by DEB-2935. Three hand-authored rules, one line each. The field's
# un-stretched .seg and its zeroed margin are a fix, not scaffolding: without them the segmented
# control stretches to the column and reads as a third, unlabelled option.
check "$DETAIL" "Episode order row (.eporder)"                  ".eporder {"
check "$DETAIL" "Episode order field does not stretch its .seg" ".eporder .field {"
check "$DETAIL" "Episode order provenance note (.eporder-prov)" ".eporder .eporder-prov {"
check "$DETAIL" "Episode order note, light theme"               "[data-theme=\"light\"] .eporder .eporder-prov"
# DEB-6461 (DEB-6297, FR-5 / FR-10) — the Age rating card on the title page, promoted by hand from the
# design round `age-rating-overrides` revision 2. Two of these are corrections to rules that shipped
# BEFORE the round and are the spec's FR-10, so they are the ones to read first if this block ever goes
# red: `.cert`'s three declarations (without them `US PG-13` is clipped to `P 13` in the 240 px rail,
# which was live on prod) and the light-theme amber (without it `--warn` text is unreadable on white).
check "$DETAIL" "age rating card: .cert may not shrink, FR-10 fix 1" \
  "vertical-align: middle; flex: none; }"
check "$DETAIL" "age rating card: .cert's two halves stay whole, FR-10 fix 1" \
  "background: var(--fill-3); padding: 0 6px; white-space: nowrap; }"
check "$DETAIL" "age rating card: the stepper popover's anchor (.ar-wrap)" ".ar-wrap { position: relative; }"
check "$DETAIL" "age rating card: the three state variants (.override.ar-*)" ".override.ar-took {"
check "$DETAIL" "age rating card: the band does NOT flex-wrap (the age is not a stray digit)" \
  ".ar-band { display: flex; align-items: center; gap: 10px; margin-top: 10px;"
check "$DETAIL" "age rating card: the band's text column (.ar-band .ar-bt)" ".ar-band .ar-bt { min-width: 0; flex: 1; }"
check "$DETAIL" "age rating card: the state note (.ar-note)" ".ar-note {"
check "$DETAIL" "age rating card: the cascade walk strip (.ar-walk)" ".ar-walk {"
check "$DETAIL" "age rating card: the side-by-side comparison (.ar-cmp)" ".ar-cmp {"
check "$DETAIL" "age rating card: TMDB-took-over tints the OTHER row (.ar-took .ar-cmp-r.use)" \
  ".ar-took .ar-cmp-r.use {"
check "$DETAIL" "age rating card: the stepper popover (.ar-menu)" ".ar-menu { position: absolute;"
check "$DETAIL" "age rating card: the shipped .age-step one size up (.ar-step)" ".age-step.ar-step .st-btn {"
check "$DETAIL" "age rating card: light-theme amber, FR-10 fix 2" \
  "[data-theme=\"light\"] .ar-took .ar-cmp-r.use .ar-src { color: #9a6a06; }"
check "$DETAIL" "age rating card: the stepper is a PANEL at phone width, not a popover" \
  ".ar-menu { position: static; width: 100%; margin-top: 8px;"
# DEB-6468 (DEB-6297, FR-10, third bullet) — in the title page's narrow left rail a cascade-trace row
# painted its outcome OUTSIDE the trace box, live on prod, because none of the row's three flex cells
# may shrink. In the rail the row stops being one line. The condition is the trace's OWN inline size
# (the rail has no class of its own and the same card at full width keeps one line), so the two halves
# go together: without the container-type the @container block never applies and the defect is back
# with nothing to show for it.
check "$DETAIL" "cascade trace is its own query container, FR-10 fix 3" \
  ".rc-trace { display: flex; flex-direction: column; container-type: inline-size; }"
check "$DETAIL" "cascade trace row stops being one line in the rail, FR-10 fix 3" \
  "@container (max-width: 300px) {"
# DEB-8242 (FR-1, FR-2) — a title page's side column at phone width. The two halves go together: the
# 220 px has to live in a CLASS before any media query can retire it (an inline width cannot be
# beaten from a stylesheet), so losing either line puts Poster / Series language / Identity back at
# ~218 px on a 412 px screen. The poster cap is scoped to the Poster card, not to the image class.
check "$DETAIL" "title-page rail carries the 220 px in a class, FR-1" \
  ".det-rail { width: 220px; flex: none; }"
check "$DETAIL" "title-page rail spans the content width on a phone, FR-1" \
  ".det-rail { width: auto; flex: 1 1 100%; }"
check "$DETAIL" "title-page poster stays a 150 px thumbnail on a phone, FR-2" \
  ".det-poster .det-poster-img { width: 150px; }"
# DEB-8271 (FR-1, FR-4) — small rows on a title page hold together on a phone.
check "$WF" "season stepper never splits, DEB-8271 FR-1" \
  ".sp-group { display: inline-flex; align-items: center; gap: 12px; flex: none; }"
check "$APP" "back row aligns on the first baseline on a phone, DEB-8271 FR-4" \
  "@media (max-width: 640px) { .backrow { align-items: baseline; } }"
# DEB-8271 (FR-11, guarded by FR-14) — a series' episode row takes two lines on a phone. The scope
# class is part of the pattern on purpose: `buildMultiEpisodeRow` writes the same `.ep-toggle-row`
# and is not in that change, so a check that passed on the bare selector would pass while the rule
# was doing damage. Its two companions are in the music.css section below.
check "$DETAIL" "a series' episode row takes two lines on a phone, DEB-8271 FR-11" \
  ".ep-toggle-row.ep-one { flex-wrap: wrap; row-gap: 7px; }"

# DEB-8568 (DEB-8291, FR-5) — the ⋯ menu's height is in `dvh`. `100vh` is the LARGE viewport on Android
# Chrome, so with the URL bar showing the menu was 80 px taller than the screen and its top sat under
# the sticky top bar. The `vh` line before it is the fallback for a browser that lacks `dvh`.
check "$APP" "the ⋯ menu's height follows the visible viewport, DEB-8568 FR-5" \
  "max-height: calc(100dvh - 110px);"
check "$APP" "an unbroken token may break anywhere (.wrap-any), DEB-8568 FR-7" \
  ".wrap-any { overflow-wrap: anywhere; min-width: 0; }"
check "src/wasmJsMain/kotlin/dev/jellystructure/ui/MediaDetail.kt" "a History row's text breaks anywhere, DEB-8568 FR-7" \
  '<div class="wrap-any" style="flex:1;">'
check "src/wasmJsMain/kotlin/dev/jellystructure/ui/TrackEditor.kt" "the Tracks file name breaks anywhere, DEB-8568 FR-7" \
  '<span class="mono tiny muted wrap-any" id="$prefix-file">'

# ---- wf.css --------------------------------------------------------------------------------------
# Phase 117/146 — dashboard "Needs your attention" breakdown grid.
check "$WF" "dashboard attention breakdown (.attn-breakdown)" ".attn-breakdown {"
check "$WF" "dashboard attention breakdown item (.abk)"       ".abk {"
# Selected-filter-chip state — Library's .active-chip and Activity's .act.
# DEB-11094 / DEB-11095 (DEB-11072 FR-2) — the home video title page's Recorded field: the source word, the one inline error line and the invalid input.
check "$WF" "Recorded field: the source word (.field .rec-src)" ".field .rec-src {"
check "$WF" "Recorded field: the inline error line (.field .rec-err)" ".field .rec-err {"
check "$WF" "Recorded field: the error line on the light theme" '[data-theme="light"] .field .rec-err {'
check "$WF" "Recorded field: the invalid input (.field .input.rec-bad)" ".field .input.rec-bad {"
check "$WF" "selected filter chip (.active-chip / .act)" ".chip.active-chip, .chip.act"
# Activity — worker dots + job rows + the job-queue block.
check "$WF" "activity worker dot (.wk-dot)" ".wk-dot {"
check "$WF" "activity job row (.jobrow)"    ".jobrow {"
check "$WF" "activity job-queue block (.jq-*)" ".jq-"
# Dashboard/Library hero thumbnail.
check "$WF" "hero thumbnail (.hero-thumb)" ".hero-thumb {"
# DEB-8242 (FR-3) — the shared title-page banner and its phone stack. The leading `html` on every
# selector of the phone block is load-bearing, not style: `.mu-note` is defined in music.css, which
# loads AFTER wf.css at the same specificity, so a bare `.mu-note { display: grid }` in a media query
# loses on source order and the album's banners keep the desktop three-part layout at 375 px. A media
# query adds no specificity. Guarding the `html` form is guarding the fix.
check "$WF" "shared title-page banner (.pnote)" ".pnote {"
check "$WF" "banner ✕ keeps 1rem rather than inheriting the note's type, FR-3" \
  ".pnote > .x { cursor: pointer; color: var(--ink-soft); flex: none; font-size: 1rem; }"
check "$WF" "banners stack on a phone, and the album's .mu-note with them, FR-3" \
  "html .pnote, html .mu-note {"
check "$WF" "stacked banner puts the sentence on its own row, FR-3" \
  "html .pnote > .t,     html .mu-note > .t     { grid-column: 1 / -1; }"
# Settings — age-rating cascade editor (Phase 155).
check "$WF" "age-rating cascade list (.rc-list)" ".rc-list {"
check "$WF" "age-rating cascade item (.rc-item)" ".rc-item {"
# DEB-8241 (FR-2..FR-5, FR-9) — the age-rating row on a phone: option C, two lines and a ⋯ menu. The block sits at the END of
# wf.css on purpose, and the ⋯ / menu rules are TWO classes (`.rc-item .rcp-more`): detail.css loads after wf.css and repeats
# `.menu-wrap { display: inline-flex }` / `.menu-item { padding; align-items }` at one class, so a bare `.rcp-more { display: none }`
# lost on source order and drew the ⋯ on a 1920 px desktop row (DEB-8267, FR-5). Losing the `.rc-item` prefix brings that back.
# `container-type` makes `.rc-list` a stacking context, so the :has() lift on the list is what keeps an open menu over the rows below.
check "$WF" "age-rating list is a size container, FR-2" ".rc-list { container-type: inline-size; container-name: rclist; }"
check "$WF" "age-rating row switches on the list's width: 680 px, measured over all ten regions, FR-2" \
  "@container rclist (max-width: 679px) {"
check "$WF" "the wrappers vanish on desktop, FR-5" ".rcp-head, .rcp-meta { display: contents; }"
check "$WF" "desktop row order is restored from the wrappers, FR-5" ".rc-item > .rcp-meta > .rc-top-tag { order: 7; }"
check "$WF" "the ⋯ is not drawn on the desktop row, FR-5" ".rc-item .rcp-more { display: none; }"
check "$WF" "the ⋯ is drawn on the narrow row, FR-3" ".rc-item .rcp-more { display: inline-flex; order: 5; margin-left: auto; flex: none; }"
check "$WF" "narrow row hides ▲▼✕, FR-3" ".rc-item > .rc-actions { display: none; }"
check "$WF" "narrow row's second line is indented under the code chip, FR-3" "padding-left: 32px;"
check "$WF" "⋯ is 44 × 44, FR-3" "width: 44px; height: 44px; border-radius: var(--radius-s);"
check "$WF" "menu items are 44 px tall, FR-4" ".rc-item .rcp-mi {"
check "$WF" "Remove is --bad, FR-4" ".rc-item .rcp-mi-bad, .rc-item .rcp-mi-bad .mi-ic { color: var(--bad); opacity: 1; }"
check "$WF" "a disabled menu item is faded and inert, FR-4" ".rcp-mi.dis { opacity: .3; pointer-events: none; }"
check "$WF" "an open ⋯ lifts the list over the rows below it, FR-4" ".rc-list:has(.rcp-more.open) { position: relative; z-index: 30; }"
# DEB-8241 (FR-3a, FR-9) — a MOUSE keeps ▲ ▼ ✕ and the drag handle on the narrow row: eight rules in one
# `@media (pointer: fine)` nested in the `@container rclist` block, AFTER the narrow block (they answer rules of equal specificity
# in it, and a container or media query adds none). The patterns carry their 4-space nesting indent on purpose: `.rc-item .rcp-more
# { display: none; }` is also the desktop rule above, and a check that passed on that one would pass with the fence
# gone. `order: 2` is what keeps ▲ ▼ ✕ on line 1 (the desktop `order: 8` strands them on line 3); `.rc-item .rc-btn` is the lift over a
# bare `.rc-btn` 44 px square; `.rc-item > .rc-actions` needs its child combinator to beat `.rc-item > .rc-actions { order: 8 }`.
check "$WF" "FR-3a: the narrow row's mouse rules sit in a (pointer: fine) block" "  @media (pointer: fine) {"
check "$WF" "FR-3a: the row advertises drag again" "    .rc-item { cursor: grab; }"
check "$WF" "FR-3a: the grip comes back (both selectors, the :active one is the heavier)" \
  "    .rc-item:active .rc-grip, .rc-item .rc-grip { display: inline; }"
check "$WF" "FR-3a: the ⋯ is not drawn on a mouse (two classes, indented)" "    .rc-item .rcp-more { display: none; }"
check "$WF" "FR-3a: ▲ ▼ ✕ come back on line 1 (child combinator, order 2)" \
  "    .rc-item > .rc-actions { display: flex; order: 2; }"
check "$WF" "FR-3a: ▲ ▼ ✕ are the shipped 24 px square" "      width: 24px; height: 24px; border-radius: 6px;"
check "$WF" "FR-3a: the 44 px line-height goes with the 44 px button" "      font-size: .74rem; line-height: normal;"
check "$WF" "FR-3a: line 1 is the shipped row's height (padding)" "    .rc-item { padding: 10px 12px; }"
check "$WF" "FR-3a: line 1 is the shipped row's height (head min-height)" "    .rcp-head { min-height: 0; }"
# DEB-8241 (FR-6, FR-7) — the AI job card. The three widths LEFT SettingsAi.kt's inline styles for these classes, because an inline
# width cannot be beaten from a stylesheet without !important, and the inline 340 px is why the card was 392 px wide at 375.
check "$WF" "AI job card is a size container, FR-6" ".aim-box { container-type: inline-size; container-name: aicard; }"
check "$WF" "AI Model is 340 px at desktop width, FR-7" ".aim-row .aim-model  { width: 340px; max-width: 100%; }"
check "$WF" "AI Effort is 120 px at desktop width, FR-7" ".aim-row .aim-effort { width: 120px; }"
check "$WF" "AI Monthly limit and Steps are 110 px at desktop width, FR-7" ".aim-row .aim-steps  { width: 110px; }"
# DEB-8785 (FR-15) — Settings ▸ Downloads fits a phone.
check "$WF" "Ingest address breaks anywhere, FR-13" ".ing-url { overflow-wrap: anywhere; min-width: 0; }"
check "$WF" "Path-mapping row, FR-14" ".qbm-row { display: flex; gap: 6px; align-items: center; margin-bottom: 6px; }"
check "$WF" "Path-mapping inputs shrink, FR-14" ".qbm-row .input { flex: 1; min-width: 0; }"
check "$WF" "Path-mapping remove button does not shrink, FR-14" ".qbm-row .qb-remove-mapping { flex: none; }"
check "$WF" "AI card goes to one column of full-width Model + two-up fields below 598 px, FR-6" \
  "@container aicard (max-width: 597px) {"
check "$WF" "AI Effort, Limit and Steps take half a line each, FR-6" ".aim-row .aim-f      { flex: 0 1 calc(50% - 7px); min-width: 0; }"
check "$WF" "AI Model takes the whole line, FR-6" ".aim-row .aim-f-wide { flex: 0 1 100%; }"
# DEB-6461 (DEB-6297, FR-5) — the Age rating card's stepper popover joins the :has() lift list. Without
# it the card holding an open stepper keeps its own stacking context and the NEXT card paints over the
# popover and takes its clicks (the DEB-5688 FR-3 class of bug). One token, easy to lose in a copy.
check "$WF" "an open age-rating stepper lifts its card (.ar-menu.open in the :has list)" \
  ".mu-fc.open, .ar-menu.open, .help-dot:hover)"
# Error/alert banner.
check "$WF" "alert banner (.alert-bad)" ".alert-bad {"
# FR-167-3 — self-hosted fonts (design/app/fonts/*.woff2), replacing the Google Fonts @import the CSP
# was silently blocking. A design sync reverting this to the @import breaks admin typography again with
# no visible error, so it's fenced the same as everything else here.
check "$WF" "self-hosted fonts, not the Google Fonts @import" "url('fonts/jetbrains-mono.woff2')"
# wf.css referencing the right URL doesn't help if the binary itself is gone — a sync has deleted
# these three outright (not just the CSS rule) at least twice (9th, 10th, 12th, 13th incidents).
for font in jetbrains-mono sora space-grotesk; do
  f="design/app/fonts/$font.woff2"
  if [ ! -s "$f" ]; then
    echo "MISSING      self-hosted font file ($f)"
    fail=1
  fi
done

# R239 — every flag rule in flags.css must have its SVG on disk. The 13th AND 14th incidents both
# deleted design/flags/4x3/ct.svg (Catalan, hand-authored, a deliberately non-ISO code) while leaving
# flags.css's own .fi-ct rule alone in one of them — so a selector check
# alone would not have noticed. A missing asset renders an empty box, not an
# error. Checked generically so any future flag loss trips this too, not just Catalan.
missing_flags=""
while IFS= read -r code; do
  [ -s "design/flags/4x3/$code.svg" ] || missing_flags="$missing_flags $code"
done < <(grep -oE '^\.fi-[a-z]{2,3}' design/flags.css | sed 's/^\.fi-//' | sort -u)
if [ -n "$missing_flags" ]; then
  echo "MISSING      flag asset(s) for flags.css rule(s):$missing_flags  (design/flags/4x3/<code>.svg)"
  fail=1
fi
# 15th incident (2026-09-25) removed BOTH the .fi-ct rule and ct.svg in one export, so the generic
# rule→asset check above passed vacuously. The Catalan flag exists only in this repo (the design tool
# ships lipis's 99), so it is asserted positively: the rule and the file, each on its own.
check "design/flags.css" "Catalan flag rule .fi-ct (R239 amendment; repo-only, not in the design tool)" \
  '.fi-ct { background-image: url("flags/4x3/ct.svg"); }'
if [ ! -s "design/flags/4x3/ct.svg" ]; then
  echo "MISSING      design/flags/4x3/ct.svg (Catalan flag, hand-authored — restore from git, it is not in the design tool)"
  fail=1
fi

# ---- segments.css / ravilo-player.js --------------------------------------------------------------
SEGCSS="design/app/segments.css"
PLAYER="design/ravilo/ravilo-player.js"

# 2026-08-13 — .sx must actually BE the viewport-bounded flex column its children's flex:1/min-height:0
# assume, or the trim view's <video style="height:100%"> falls back to its intrinsic size and balloons
# to fill the whole screen. Scoping-only checks (check-css-scoping.sh) don't catch this since .sx's own
# rule body losing content doesn't change its selector.
check "$SEGCSS" "trim-view viewport-bounded flex column (.sx height:100dvh)" \
  "height:100vh;height:100dvh;display:flex;flex-direction:column;overflow:hidden;font-family:'Sora'"
# R208 (ex-R196) — episode rail auto-closes after 30s of inactivity.
check "$PLAYER" "episode-rail 30s auto-hide (EPRAIL_HIDE_MS)" "EPRAIL_HIDE_MS = 30000"

# 2026-09-05 (11th incident) — R222 FR-R222-5: the "slow to start" note rides EPISODE rows, since a
# decode ceiling is per device and a bitrate is per file, so a series hero cannot speak for episodes
# that are different files. The sync kept only the movie-detail half (FR-R222-4) and dropped the
# episode half wholesale on TV and phone. FR-R222-5 is ✅ Built in the Compose app, so the mockups
# silently disagreeing with shipped code is the regression.
RAVCSS="design/ravilo/ravilo.css"
RAVAPP="design/ravilo/ravilo-app.js"
RAVDATA="design/ravilo/ravilo-data.js"
RAVMOB="design/ravilo/Ravilo Mobile.html"
check "$RAVCSS"  "R222 episode-row note, TV (.ep-playnote)"        ".ep-playnote {"
check "$RAVAPP"  "R222 episode-row note render, TV (epNoteHTML)"   "function epNoteHTML(item, season, ep)"
check "$RAVAPP"  "R222 series hero never carries the note"         "if (item.kind === 'series') return '';"
check "$RAVDATA" "R222 per-episode note keys (title|SxxEyy — S01E05 form since 2026-09-28)" "'Nordvest|S01E08'"
check "$RAVDATA" "R222 note-key builder pads to S01E05 form (the 2026-09-28 sync renamed the keys but not the builder)" "String((season || 0) + 1).padStart(2, '0') + 'E' + String(ep.n).padStart(2, '0')"
check "$RAVDATA" "R222 note lookup takes season+episode"           "function playbackNoteFor(item, season, ep)"
check "$RAVMOB"  "R222 episode-row note, phone (.meslow)"          ".meslow{"
check "$RAVMOB"  "R222 episode-row note render, phone"             "function epSlowHTML(it, ep)"

# 2026-09-05 — Users & devices (Phase 143/185/187): .usr-cap/.usr-av never made it into a served
# stylesheet at all until now (found while building 187's admin photo chip, on the same page).
# DEB-7902 / DEB-7938 (FR-6) — the page's own rules, direction A: `.usr-cap`, `.usr-cap.unstable` and
# `.usr-cap.behind` are replaced by their successors (the key/value list that holds the decode ceiling and
# the version; the never-folded warning strips; the person card with its status rail and the per-device
# *Details* fold). The old `.usr-cap*` and `.usr-vh-btn` rules are still in wf.css, no longer drawn — the prune
# goes to Rannvá on its own row (see the comment after the Users & devices checks).
check "$WF" "Users & devices: key/value list behind Details (.usr-kvs)" ".usr-kvs {"
check "$WF" "Users & devices: person card status rail (.usr-p::before)" ".usr-p::before {"
check "$WF" "Users & devices: device row (.usr-d)" ".usr-d {"
check "$WF" "Users & devices: Details fold (.usr-det.open)" ".usr-det.open {"
check "$WF" "Users & devices: avatar gradients (.usr-g0)" ".usr-g0 {"
check "$WF" "Users & devices: read-only photo chip (.usr-av)" ".usr-av {"
# Phase 259 — the per-device version history's timeline lives in the served wf.css, not only in the
# mockup's inline <style>; a sync that strips it leaves the toggle opening an unstyled block.
check "$WF" "Users & devices: version history (.usr-vh)" ".usr-vh {"
check "$WF" "Users & devices: version history rows (.vh-r)" ".vh-r {"
# Phase 256 — the unstable-connection and releases-behind lines on a device row (server-decided).
check "$WF" "Users & devices: warning strip, unstable / behind / quality (.usr-flag.warn)" ".usr-flag.warn {"
check "$WF" "Admin: shared badge ink reaches 4.5:1 (DEB-7909)" "[data-theme=\"light\"] .badge.ok   { color: #0f7852; }"
DASHCSS="design/app/dashboard.css"
check "$DASHCSS" "Dashboard: One click here reads at 4.5:1 in light (DEB-8258)" '[data-theme="light"] .ov-fix.k-here { color: #0f7852; }'
# DEB-7938 — after the Kotlin for direction A landed, these classes are no longer drawn by RaviloUsers.kt and
# are Rannvá's to prune from wf.css (with their fences, in the same commit): `.usr-cap`, `.usr-cap b`,
# `.usr-cap.unknown`, `.usr-cap.unstable`, `.usr-cap.behind` (replaced by `.usr-kvs` and `.usr-flag`) and
# `.usr-vh-btn` (the version toggle is a `.usr-fold-btn` now). Still drawn: `.usr-av`, `.usr-vh*`, `.vh-*`.
# Phase 304 (R368) — Users & devices ▸ *Playing now*: the session table was hand-ported into the served
# wf.css from ravilo-users.html and amended 2026-10-12 (FR-304-8/9). The first full mirror of the design
# project (DEB-792, 2026-10-12) found the studio's wf.css is this repo's minus exactly this block, and
# nothing in the repo would have noticed it going missing — so it is fenced here.
check "$WF" "Playing now: session rows (.ses-tbl)" ".ses-tbl td { vertical-align: middle; }"
check "$WF" "Playing now: what-is-playing cell (.ses-what)" ".ses-what {"
check "$WF" "Playing now: progress bar (.ses-pg)" ".ses-pg {"
check "$WF" "Playing now: *Ended today* fold, FR-304-8 (.ses-fold)" ".ses-tbl tr.usr-hd.ses-fold td { cursor: pointer;"
check "$WF" "Playing now: expanded-row controls (.ses-ctl)" ".ses-ctl {"
check "$WF" "Playing now: per-session picker (.ses-sel)" ".ses-sel {"
# Phase 260 — the empty-queues panel on Activity ▸ Jobs & workers lives in the served wf.css.
check "$WF" "Jobs & workers: empty-queues panel (.qe)" ".qe {"
check "$WF" "Jobs & workers: empty-queues option row (.qe-opt)" ".qe-opt {"
# Phase 218 — the Chromecast card's page-local rules live in the served wf.css, not only in the
# design's inline <style>; a sync that strips them leaves the Settings card unstyled.
check "$WF" "Chromecast card steps (.cc-step)" \
  ".cc-step { display: grid; grid-template-columns: 28px 1fr;"
check "$WF" "Chromecast card status dots (.cc-dot)" \
  ".cc-dot { width: 8px; height: 8px; border-radius: 50%;"
# Phase 314 (FR-314-17) — a skipped library's card dims only what `skip` governs and leaves its two
# path fields editable; without these rules the dim disappears and a disabled field looks typeable.
check "$WF" "Skipped library card: only the governed rows dim (.lib-skip-gov)" \
  ".lib-card.skipped .lib-skip-gov { opacity: .5; }"

# DEB-2628 (FR-12, promoted 2026-10-27 from round `radio`/DEB-2640) — Live TV's lineup marks a radio
# station, and a hidden row still badged `new` is NOT faded. Four hand-authored rules, none of which
# exists in any mockup: the Live TV view's own CSS is injected from LiveTv.kt at runtime, so these
# cannot live there without being retyped in Kotlin, and `.radiomark` is shared with the filter chip.
# The `tr.off.new` rule is the one most at risk: it is an override of a page-local rule, so deleting
# it looks like removing a redundant line and silently restores the 50 % dim on brand-new stations.
check "$WF" "radio mark: the inline wrapper (.radiomark)" \
  ".radiomark { display: inline-flex; align-items: center; vertical-align: -2px;"
check "$WF" "radio mark: the glyph's stroke treatment (.radiomark svg)" \
  "fill: none; stroke: currentColor; stroke-width: 2.1; stroke-linecap: round;"
check "$WF" "radio mark: takes the chip's own ink and gap in the filter row (.chip .radiomark)" \
  ".chip .radiomark { margin-right: 0; color: inherit; }"
check "$WF" "lineup: a hidden row still badged new is drawn at full strength (FR-12)" \
  ".lineup tr.off.new td { opacity: 1; }"

# DEB-8273 (DEB-8239, A4/B4–B10/D3, promoted 2026-12-12 from round `2026-12-11-livetv-lineup-on-a-phone`) —
# the Live TV page fits a phone and its lineup fits its card on a desktop. The page-local <style> block
# that used to carry the lineup's rules is gone from LiveTv.kt, so wf.css is the ONLY place any of these
# lives: a sync that drops one draws a 894 px page that mobile Chrome zooms out to 45 %.
check "$WF" "Live TV lineup: the moved cell rule (.lineup td), no longer page-local" \
  ".lineup td { padding:10px;border-bottom:1px solid var(--line);vertical-align:middle; }"
check "$WF" "Live TV: the Guide card's 340 px is a class, not an inline style (.ltv-guidecard)" \
  ".ltv-guidecard { width: 340px; }"
check "$WF" "Live TV: the Guide card takes the column on a phone" \
  ".ltv-guidecard { width: auto; flex: 1 1 100%; }"
check "$WF" "Live TV: the lineup's name field takes the Channel column's width, not its default size (B9)" \
  ".lineup .nameinput { width: 0; }"
check "$WF" "Live TV: the lineup scrolls inside its own box between 641 and 1279 px (B9, .ltv-tablebox)" \
  ".ltv-tablebox { overflow-x: auto; }"
check "$WF" "Live TV: the No-longer-in-Jellyfin badge is shown at every width (B8, 147 B11)" \
  ".ltv-gone-say { display: inline-flex; }"
check "$WF" "Live TV desktop: a hidden row carries a dashed left rule, not a fade (147 B11)" \
  ".lineup tr.off td:first-child {"
check "$WF" "Live TV desktop: an unavailable row carries a solid bad left rule (147 B11)" \
  ".lineup tr.removed td:first-child { box-shadow: inset 3px 0 0 var(--bad); }"
check "$WF" "Live TV on a phone: option A's card per channel, four grid columns (B5)" \
  "grid-template-columns: 68px 86px minmax(0, 1fr) 44px;"
check "$WF" "Live TV on a phone: a hidden or unavailable card is marked, not faded (B7)" \
  ".lineup tr.removed td { opacity: 1; }"

# DEB-8286 (DEB-8285, 147 B9's second pass, promoted 2026-12-12 from round `2026-12-12-livetv-desktop-name-field`) —
# the desktop lineup's column widths are declared on the <th>, so the name field is 200 px or more at 1024 and 1280
# instead of taking the whole squeeze. The inline widths and the &nbsp; are gone from LiveTv.kt for the same reason.
check "$WF" "Live TV lineup: the desktop column widths are declared, not emergent (147 B9)" \
  ".lineup { table-layout: fixed; }"
check "$WF" "Live TV lineup: the Type select is 70 px, not the Category field's 110 (147 B9)" \
  ".lineup select.catinput { width: 70px; }"
check "$WF" "Live TV lineup: the Channel column's width is what the other seven leave (147 B9)" \
  ".lineup thead th:nth-child(8) { width: 174px; }"
check "$WF" "Live TV lineup: 641-1279 scrolls in the shape the table has at 1280 (147 B9)" \
  ".ltv-tablebox > .lineup { min-width: 920px; }"

# Phase 223 — the segment editor's drag engine keeps its rules in the served segments.css; a sync that
# drops them leaves touch users with 11 px handles, no bubble and an inert zoom strip.
check "$SEGCSS" "Phase 223 coarse-pointer hit areas" "@media (pointer:coarse){.sx .track{height:56px}"
check "$SEGCSS" "Phase 223 drag timecode bubble (.dragtip)" ".sx .dragtip{"
check "$SEGCSS" "Phase 223 zoom-strip overlay bar (.zseg)" ".sx .wave .zseg{"
check "$SEGCSS" "Phase 223 bars no longer clip their handles" "cursor:grab;overflow:visible;white-space:nowrap}"

# 2026-09-17 — season sheet: `.stat` is ALSO app.css's dashboard stat card, whose overflow:hidden let
# .sxstage squash the strip to a clipped sliver; and the drawer's thumbnail inherited the trim view's
# min-height:230px, which the 16/9 aspect ratio turned into a 409px min-WIDTH spilling over the text.
# The mockup loads no app.css and so never shows either; only the served page does.
check "$SEGCSS" "season sheet stats strip resets app.css's .stat card" \
  ".sx .stat{display:flex;gap:10px;flex-wrap:wrap;flex:none;padding:0;border:0;"
check "$SEGCSS" "drawer thumbnail stays in its 250px column" \
  ".sx .drawer .vid{flex:none;aspect-ratio:16/9;min-height:0;width:100%;align-self:start}"
check "$SEGCSS" "season sheet State column wide enough for one line" \
  "grid-template-columns:26px 62px 186px 1fr 196px 128px"

# Phase 287 (FR-287-4) — the split preview's rules live inline in the design's audiobook.html; the served page loads
# only the synced stylesheets, so music.css carries a copy the next export will not have.
MUSICCSS="design/app/music.css"
check "$MUSICCSS" "audiobook split preview columns (.ab-scols)" \
  ".ab-scols{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}"
check "$MUSICCSS" "audiobook split preview part row (.ab-spart)" \
  ".ab-spart{display:grid;grid-template-columns:18px 26px minmax(0,1fr) auto;"
check "$MUSICCSS" "audiobook split preview empty column (.ab-sempty)" \
  ".ab-sempty{padding:26px 8px;text-align:center;"

# DEB-8271 (FR-7, FR-8, guarded by FR-14) — the album header and the album's Tracks table at phone
# width. Both rules carry a scope class, and the class is part of the pattern: `.mu-pb` is also the
# artist and audiobook header and `.mu-tbl` is also the songs list, the audiobook tables, editions
# and versions, so a check that passed on the bare selector would pass while the rule was doing
# damage one page over. The third of the three, FR-11's, is in the detail.css section above.
check "$MUSICCSS" "album header is a 96 px thumbnail on a phone, DEB-8271 FR-7" \
  ".mu-pb.al-pb { grid-template-columns: 96px minmax(0, 1fr); gap: 14px; }"
check "$MUSICCSS" "album Tracks table is a row per track on a phone, DEB-8271 FR-8" \
  ".mu-tbl.al-trk tr {"

# R332 (2026-09-29) — a finished audiobook can be marked not finished. Made repo-side in the phone mockup and its
# string table; the 2026-09-30 export (18th incident) dropped both, the strings under R340's new ones.
check "design/ravilo/mobile/ravilo-books.js" "R332 book sheet: Mark as not finished row" \
  "row('unfinish', t('ab.mark_unfinished'))"
check "design/ravilo/ravilo-i18n.js" "R332 string ab.mark_unfinished (en)" "'ab.mark_unfinished': 'Mark as not finished'"
check "design/ravilo/ravilo-i18n.js" "R332 string ab.mark_unfinished (da)" "'ab.mark_unfinished': 'Markér som ikke færdig'"
check "design/ravilo/ravilo-i18n.js" "R332 string ab.mark_unfinished (fo)" "'ab.mark_unfinished': 'Merk sum ikki liðugt'"

# Phase 292 (dev review 16, 17, 2026-10-01) — versions.css is served; made repo-side: the chip is 11 px, and its text is
# 45 % colour on a light theme (58 % fails 4.5 : 1). The design tool's copy has neither.
VERCSS="design/app/versions.css"
check "$VERCSS" "292 version chip 11 px" ".vr-b{display:inline-flex;align-items:center;font-size:11px;"
check "$VERCSS" "292 version chip 45 % on light" '[data-theme="light"] .vr-b{color:color-mix(in oklch,var(--c) 45%,var(--ink))}'
check "$VERCSS" "292 +N chip 11 px" ".vr-more{display:inline-flex;align-items:center;font-size:11px;"

# DEB-1492 (2026-10-16) — the Suggestions page hosted as the AI page's third tab, promoted from round 5.
SUGCSS="design/app/suggestions.css"
check "$SUGCSS" "in-tab toolbar (.sg-tb)" ".sg-tb{display:flex;align-items:center;gap:8px 12px;"
check "$SUGCSS" "in-tab Dismissed view replaces the list, FR-6.2" \
  '[data-sg-host="tab"].sg-dview>:is(.page-sub,#sg-who,#sg-grp,#sg-main){display:none}'
check "$SUGCSS" "Dismissed table stacks at <=560px INSIDE THE TAB ONLY, FR-6.2" \
  '@media (max-width:560px){[data-sg-host="tab"] .sg-dtable thead{display:none}'
# FR-274-18 (7e2a2283, DEB-1368) — the Download dialog is bounded by its FLEX PARENT, not the viewport.
# `calc(100vh - 60px)` lets a phone's browser toolbar clip the primary button; the design project's copy
# of suggestions.css predates that fix and still carries the calc(), so round 5 offered it back as if it
# were new work and DEB-1492 refused it at the gate. Fenced so the next round cannot land it quietly.
check "$SUGCSS" "Download dialog height is max-height:100%, NOT calc(100vh - 60px)" \
  ".sg-dl{width:min(520px,100%);max-height:100%;"
if grep -qF "max-height:calc(100vh - 60px)" "$SUGCSS"; then
  echo "REVERTED     .sg-dl max-height is back to calc(100vh - 60px) — that is FR-274-18 undone"
  echo "             (in $SUGCSS; restore max-height:100%, see 7e2a2283 / DEB-1368)"
  fail=1
fi

# DEB-1503 (2026-10-16, FR-17) — the admin's Support surface, promoted from round 3 (support-lane) into a
# new page-scoped file plus two rules in app.css. Everything listed here was authored BY HAND during the
# promotion: the design project's own support.css has none of it, so a future round offering that file
# back would be a straight regression of all of it.
SUPCSS="design/app/support.css"
check "$SUPCSS" "Support is scoped under .tksup, not under the bare .tk- prefix" \
  ".tksup .tk-row { display:grid;"
check "$SUPCSS" "FR-3 lane strip, closed state (.tk-lane.closed)" \
  ".tksup .tk-lane.closed { background:var(--warn-soft);"
check "$SUPCSS" "FR-8 admin-only tag, and its unfilled bubble (.tk-bdg.adm)" \
  ".tksup .tk-m.adm .t { background:transparent; border:1px dashed var(--line-2);"
check "$SUPCSS" "FR-6/FR-10.4 overdue badge is warn, never bad (.tk-od)" \
  ".tksup .tk-od { display:inline-flex;"
check "$SUPCSS" "FR-10.9 transcript panel rides the shared dialog (.modal.tk-tr)" \
  ".tksup .modal.tk-tr { width:760px; }"
# FIX 1 — the holder slot had its own unstyled block overlapping the title in round 3's frames.
check "$SUPCSS" "thread header is a 2-column grid so the holder cannot overlap the title" \
  ".tksup .tk-dh { display:grid; grid-template-columns:minmax(0,1fr) auto;"
check "$SUPCSS" "holder chip sits in the header's second column" \
  ".tksup .tk-dh .tk-hold { grid-column:2; grid-row:1 / span 2;"
# FIX 2 — FR-8: Show the rest sits INSIDE the clamped bubble, and the clamp is by line, not by height.
check "$SUPCSS" "clamped bubble clamps 14 LINES (never mid-glyph)" \
  "display:-webkit-box; -webkit-box-orient:vertical; -webkit-line-clamp:14;"
check "$SUPCSS" "Show the rest is a child of the bubble (.tk-m .t .more)" \
  ".tksup .tk-m .t .more { align-self:flex-start;"
# FIX 3 — the log's action column was squeezed to the right edge and wrapped three lines deep.
check "$SUPCSS" "log row has no fixed columns and #n cannot wrap (.tk-lg)" \
  ".tksup .tk-lg { display:grid; grid-template-columns:max-content max-content minmax(0,1fr) max-content;"
check "$SUPCSS" "FR-10 rail moves under the thread, unstuck, at <=900px" \
  "@media (max-width:900px) {"
check "$SUPCSS" "FR-6 list stacks at <=560px" \
  ".tksup .tk-row { display:flex; flex-wrap:wrap;"
# app.css's half of the same promotion.
check "$APP" "AI tab strip count badge (.tk-cnt)" ".tk-cnt { display:inline-flex; align-items:center;"
check "$APP" "FR-16 lost connection disables every Support write" \
  "main.ws-lost #ai-support :is([data-tk-w],.tk-cp textarea)"

# DEB-2193 (2026-10-23) — the admin's PROCESSING surfaces, promoted by hand from design round
# `processing-features` revision 1 for processing-runs-as-nine-features.md. Every rule in this file
# was authored during the promotion: the round's own stylesheet is a mockup that links wf.css and
# styles a canvas, so a future copy of ANY file over this one is a straight regression of all of it.
# Nine of the rules below exist only because a rendered picture showed the defect they fix — the
# fences cannot see any of those, which is exactly why they are pinned here.
PROCCSS="design/app/processing.css"
check "$PROCCSS" "Processing is scoped under .pfx, not under the bare .pf- prefix" \
  ".pfx .pf-head { display: grid;"
# DEB-6397 (2026-11-30, FR-4.3) — the FLOOR under the feature row's two flexible tracks. A zero
# minimum on an `fr` track, plus the `min-width: 0` on the item in it, is what lets a word be
# painted outside its own column; `min-content` is the whole guard. It changes no geometry the nine
# shipped feature names produce at any width, so no rendered diff and no other guard would ever
# notice it going back.
check "$PROCCSS" "the name and interval tracks keep their min-content floor (.pf-head)" \
  "grid-template-columns: 44px minmax(min-content, 1.25fr) minmax(min-content, 1fr) auto 26px;"
check "$PROCCSS" "a feature that is off is dimmed and explained, never hidden (.pf-row.off)" \
  ".pfx .pf-row.off .pf-name"
check "$PROCCSS" "the interval LABEL is uppercased, not the shipped .select beside it" \
  ".pfx .pf-age > span:first-child"
check "$PROCCSS" "the queues-work note is the info rail (.pf-note.q)" \
  ".pfx .pf-note.q { border-left: 3px solid var(--info); }"
check "$PROCCSS" "the Scan dialog's scrim is a real fixed overlay, revealed by .open" \
  ".pfx.pf-scrim { position: fixed; inset: 0; z-index: 120;"
check "$PROCCSS" "the dialog is bounded by the viewport and its panes scroll, not the page" \
  ".pfx .pf-dlg { width: 760px; max-width: 100%; max-height: 100%;"
check "$PROCCSS" "the owner's two panes (.sd-two 292px + 1fr)" \
  ".pfx .sd-two { display: grid; grid-template-columns: 292px minmax(0, 1fr);"
check "$PROCCSS" "the left row keeps its own tick, count and marker on a second line" \
  ".pfx .sd-two .pick { display: grid; grid-template-columns: 19px minmax(0, 1fr) 10px;"
check "$PROCCSS" "the drill-in chevron appears in the one-pane face only (.sd-two.one .go)" \
  ".pfx .sd-two.one .pick .go { display: block; }"
check "$PROCCSS" "step two does not print the feature name twice (.sd-one-pane h3)" \
  ".pfx .sd-one-pane .sd-pane-head h3 { display: none; }"
check "$PROCCSS" "a feature off in Settings is inert in the RIGHT pane too (.sd-parts.off)" \
  ".pfx .sd-parts.off .sd-one .n { color: var(--ink-soft); }"
check "$PROCCSS" "the queues-work legend sits once, under both panes (.sd-legend)" \
  ".pfx .sd-legend { padding: 14px 20px 0; flex: none; }"
check "$PROCCSS" "a partly-ticked feature's own tick state (.tick.part)" \
  ".pfx .tick.part { background: var(--hi-soft); border-color: var(--hi); color: var(--acc-ink); font-weight: 700; }"
check "$PROCCSS" "the full-rescan switch is warn-tinted when on (.pf-all.on)" \
  ".pfx .pf-all.on { border-color: var(--warn); background: var(--warn-soft); }"
check "$PROCCSS" "Queued work overrides wf.css's 8 px .dot inside its own row only" \
  ".pfx .lane .dot { width: 10px; height: 10px; box-shadow: none;"
check "$PROCCSS" "the Queued work list is ruled off from the card's lede (.pf-queued)" \
  ".pfx .pf-queued { border-top: 1px solid var(--line); margin-top: 10px; }"
check "$PROCCSS" "in the Schedule table the popover opens BESIDE the button, not over the next row" \
  ".pfx .sched .pf-pop { top: -7px; right: calc(100% + 11px); width: 258px; }"
check "$PROCCSS" "a title's own checks indent under their feature (.chk-sub)" \
  ".pfx .chk-sub { padding-left: 18px; border-left: 2px solid var(--line); margin-left: 4px; }"
check "$PROCCSS" "\`can't tell\` is a neutral badge, never warn or bad (.badge.flat)" \
  ".pfx .badge.flat { background: var(--fill-3);"
check "$PROCCSS" "a control that can do nothing new is shown and disabled (.btn.dis)" \
  ".pfx .btn.dis { opacity: .5; border-style: dashed; }"
check "$PROCCSS" "the one switch that cannot be turned off is shown and disabled (.toggle.dis)" \
  ".pfx .toggle.dis { opacity: .55; border-style: dashed; }"
check "$PROCCSS" "a Refresh ▾ item carries a wrapping sentence, so the shipped nowrap is undone" \
  "align-items: center; font-size: .88rem; white-space: normal; }"
check "$PROCCSS" "the toast's queued and cancelled variants (.pf-toast.warn)" \
  ".pfx .pf-toast.warn { border-left-color: var(--warn); }"
check "$PROCCSS" "the loading skeleton row (.sk-row)" \
  ".pfx .sk-row { display: grid;"
# DEB-6348 (2026-11-29, FR-11 / FR-12.1) — legible dim text. Every one of these is a hand edit that a
# copy of ANY other file over this one would put straight back to 1.75 : 1, and none of them changes
# a layout, so no other guard and no rendered diff would notice. The rule they all serve: information
# text is --ink-soft, never --ink-dim, and nothing that holds a reason sentence carries an opacity.
check "$PROCCSS" "a feature's own reason reads (.pf-why is --ink-soft, not --ink-dim)" \
  ".pfx .pf-name .pf-why { display: block; font-weight: 400; font-size: .78rem; color: var(--ink-soft);"
check "$PROCCSS" "an unmapped feature recedes by its NAME — the row carries no opacity (.pf-row.inert)" \
  ".pfx .pf-row.inert .pf-name { color: var(--ink-soft); }"
check "$PROCCSS" "the dialog's n of m counts read (.pick .c, .sd-pane-head .c)" \
  ".pfx .sd-two .pick .c { font-size: .72rem; color: var(--ink-soft);"
check "$PROCCSS" "Schedule's column heads read (.sched th)" \
  ".pfx .sched th { text-align: left; font-size: .64rem; text-transform: uppercase; letter-spacing: .07em;
  color: var(--ink-soft); font-weight: 700; padding: 0 10px 9px 0; }"
check "$PROCCSS" "a value as old as the last push still reads (.pf-stale, FR-7.4)" \
  ".pfx .pf-stale { color: var(--ink-soft); }"
check "$PROCCSS" "a disabled Refresh ▾ item dims its NAME, never its reason (.menu-item.dis)" \
  ".pfx .pf-menu .menu-item.dis { color: var(--ink-soft); }"
check "$PROCCSS" "…and the icon carries the only opacity left on it" \
  ".pfx .pf-menu .menu-item.dis .mi-ic { opacity: .45; }"
# Two uppercase micro-labels share a two-line fragment to the character, so each of these names its
# own selector: a check that matched either one would go green on half a regression.
check "$PROCCSS" "the re-check interval label reads (.pf-age > span:first-child)" \
  ".pfx .pf-age > span:first-child { font-size: .64rem; text-transform: uppercase; letter-spacing: .06em;
  color: var(--ink-soft); font-weight: 700; }"
check "$PROCCSS" "LAST RAN / NEXT DUE read in the Checks card (.chk-row .when b)" \
  ".pfx .chk-row .when b { display: block; font-size: .64rem; text-transform: uppercase; letter-spacing: .06em;
  color: var(--ink-soft); font-weight: 700; }"
# DEB-6397 (2026-11-30, FR-4.3) — the two things that say a row OPENS. They are non-text controls,
# so 3 : 1 is the bar, and --ink-dim composites to 1.75 : 1 on light. Pinned individually because
# the value they take is the one fifteen other rules in this file already use: a copy that put
# either of them back to --ink-dim would leave every other check here green.
check "$PROCCSS" "the ⌄ that says a Settings row opens is a control, not decoration (.pf-chev)" \
  ".pfx .pf-chev { color: var(--ink-soft); text-align: center; font-size: .8rem; }"
check "$PROCCSS" "the › that says a dialog row opens a screen is one too (.sd-two .pick .go)" \
  ".pfx .sd-two .pick .go { display: none; color: var(--ink-soft); }"
# DEB-8253 (FR-11) — the age-rating codes on Settings → Metadata are information text, so --ink-soft
# (5.95 : 1 dark, 5.47 : 1 light on --fill-2), never --ink-dim. No layout check would notice a regression.
check "$WF" "the age-rating codes read (.rc-scale span is --ink-soft, not --ink-dim)" \
  "font-family: 'JetBrains Mono', monospace; font-size: .66rem; color: var(--ink-soft);"
# The light-theme twins. --ok/--warn/--bad/--info are not re-tinted per theme, so each of these is
# the difference between the shipped colour and a pale mint or amber on white.
check "$PROCCSS" "light theme: a failing check's reason" \
  '[data-theme="light"] .pfx .chk-row .why.bad { color: #c23b2d; }'
check "$PROCCSS" "light theme: the socket-is-gone banner" \
  '[data-theme="light"] .pfx .pf-offline { color: #9a6a06; }'
check "$PROCCSS" "light theme: the queues-work marker in the left pane" \
  '[data-theme="light"] .pfx .sd-two .pick .c .q { color: #1f7fb8; }'
check "$PROCCSS" "light theme: a toast's own icon" \
  '[data-theme="light"] .pfx .pf-toast .ic { color: #128a5f; }'
# The narrow faces, at the house breakpoint. Four of the five were found by rendering at 412 px.
check "$PROCCSS" "the narrow block is at the house breakpoint" "@media (max-width: 640px) {"
check "$PROCCSS" "the feature row stacks instead of keeping five columns" \
  ".pfx .pf-when { flex-basis: 100%; order: 9; padding-left: 56px;"
check "$PROCCSS" "Queued work's controls drop to their own line" \
  ".pfx .lane .acts { grid-column: 2; margin-top: 10px; }"
check "$PROCCSS" "a long chip does not split the feature name on a Schedule card" \
  ".pfx .sched-card .r1 .f { flex-basis: 100%; }"
check "$PROCCSS" "the Checks row folds last-ran and next-due under the name" \
  ".pfx .chk-row { grid-template-columns: minmax(0, 1fr) 34px; }"
check "$PROCCSS" "…and reveals the folded line, which is not a grid child" \
  ".pfx .when-ph { display: block; }"
# Three things that must never come back into this file, each one a decision rather than a tidy-up.
# Read with the comments stripped: this file's own header explains both of the first two by name, and
# a guard that trips on the explanation of why a rule is absent is a guard nobody can keep green.
PROCCODE=$(perl -0777 -pe 's{/\*.*?\*/}{}gs' "$PROCCSS")
if printf '%s' "$PROCCODE" | grep -qF "Cancel starts nothing"; then
  echo "REVERTED     the Scan dialog's foot note is back in $PROCCSS"
  echo "             (\"Cancel starts nothing\" is a rule the Cancel button must OBEY, not copy the"
  echo "              dialog carries — dropped as correction 4 of the round)"
  fail=1
fi
if printf '%s' "$PROCCODE" | grep -qF -- "--blur: none"; then
  echo "REVERTED     $PROCCSS carries --blur: none"
  echo "             (that is the round's CANVAS substitution for the screenshot tool; the live admin"
  echo "              keeps the glass wf.css gives every .card)"
  fail=1
fi
if printf '%s' "$PROCCODE" | grep -qE "https?:"; then
  echo "REVERTED     $PROCCSS carries a network reference"
  echo "             (a served stylesheet never gains one — hosted fonts are a mockup thing only)"
  fail=1
fi

# ---- metadata.css --------------------------------------------------------------------------------
# DEB-6461 (DEB-6297, FR-8 / FR-9 / FR-10) — the Age ratings tab's two new views, promoted by hand from
# the design round `age-rating-overrides` revision 2. This file had no row here at all before, which is
# the usual reason a block goes missing unnoticed. Three of these are decisions rather than scaffolding:
# the sticky selection bar (148 titles have no rating on the instance this was measured on, so a bar at
# the end of the list is unreachable while ticking), the Set here view's own grid (its columns answer
# different questions from the no-rating list's), and the light-theme amber on `.age-chip.warn b`, which
# is a SHIPPED chip the round corrected and the spec's FR-10 second fix.
METACSS="design/app/metadata.css"
check "$METACSS" "age ratings tab: the section (.ar-sec)"               ".ar-sec { margin-top: 26px; }"
check "$METACSS" "age ratings tab: the no-rating row grid (.ar-row)"    ".ar-row { display: grid; grid-template-columns: 20px 34px"
check "$METACSS" "age ratings tab: the tick (.ar-chk)"                  ".ar-chk { width: 18px; height: 18px;"
check "$METACSS" "age ratings tab: the Set here row's own grid (.ar-srow)" ".ar-row.ar-srow { grid-template-columns: 34px"
check "$METACSS" "age ratings tab: a TMDB-took-over row is amber (.ar-srow.took)" ".ar-row.ar-srow.took {"
check "$METACSS" "age ratings tab: the kind column (.ar-kindc)"         ".ar-kindc {"
check "$METACSS" "age ratings tab: the group heading (.ar-grp)"         ".ar-grp {"
check "$METACSS" "age ratings tab: the selection bar STAYS IN VIEW (FR-9)" \
  "position: sticky; bottom: 14px; z-index: 6; }"
check "$METACSS" "age ratings tab: the bulk stepper opens UPWARD (.ar-menu.ar-panel)" \
  ".ar-menu.ar-panel { width: 420px; left: auto; right: 0; top: auto; bottom: calc(100% + 8px);"
check "$METACSS" "age ratings tab: the empty state (.ar-empty)"         ".ar-empty {"
check "$METACSS" "age ratings tab: the ladder's no-rating chip (.ar-nochip)" ".age-chip.ar-nochip b {"
check "$METACSS" "age ratings tab: light-theme amber incl. the SHIPPED unmapped chip, FR-10 fix 2" \
  "[data-theme=\"light\"] .age-chip.warn b { color: #9a6a06; }"
check "$METACSS" "age ratings tab: the narrow tier restacks both row grids" \
  ".ar-row.ar-srow { grid-template-columns: 34px minmax(0,1fr) auto; }"

# ---- ai.css --------------------------------------------------------------------------------------
# The AI page's Auto-fetch surfaces. Round 2 (`admin-ai`) drew the page; round `auto-fetch-states`
# revision 2 drew the states it did not, and the promotion of 2026-10-25 (DEB-2484, FR-14.3) turned
# the mockup file into the production one by hand; round `auto-fetch-retention` added the page-only
# fetcher and Keep on 2026-10-27 (DEB-2641). Every rule below is hand-authored, and many of them are
# fixes found only by opening a render, which no fence can see for itself.
AICSS="design/app/ai.css"
check "$AICSS" "Auto-fetch is scoped under .afx, not under the bare .af-/.tq- prefixes" \
  ".afx .af-form{display:grid;grid-template-columns:minmax(0,1fr) 220px auto;"
check "$AICSS" "a control that cannot do anything new is shown and disabled (.af-dis)" \
  ".afx .af-dis{opacity:.5;border-style:dashed;pointer-events:none}"
check "$AICSS" "…and the one switch that cannot be flipped reads as disabled too (.toggle.af-dis)" \
  ".afx .toggle.af-dis{opacity:.55}"
check "$AICSS" "one status slot per row: the badge says the state, the line under it where and when" \
  ".afx .af-stat{display:flex;flex-direction:column;gap:3px;align-items:flex-start}"
check "$AICSS" "the stopped row's tint, on the row and not on the Last run cell" \
  ".afx .af-tbl tr.af-stopped td{background:color-mix(in oklch,var(--bad) 6%,transparent)}"
# Found by opening the first render: the icon's row span ran out and the band's next child was
# placed in column 1, where Resume site drew half off the frame's left edge.
check "$AICSS" "every child of the Site stopped band but its icon sits in column 2" \
  ".afx .af-band > :not(.bi){grid-column:2}"
check "$AICSS" "the band's actions are .af-acts, so this file's own .af-tbl .acts cannot centre them" \
  ".afx .af-band .af-acts{display:flex;"
check "$AICSS" "the stop is never retried, so the band carries a no-timer line instead of a countdown" \
  ".afx .af-band .no-timer{"
check "$AICSS" "the four stop causes in one block (.af-causes)" \
  ".afx .af-causes{display:grid;grid-template-columns:150px minmax(0,1fr);"
check "$AICSS" "a waiting item's two number fields are one flex row, not a 1fr column and a 96 px one" \
  ".afx .af-item .ctl{display:flex;align-items:flex-end;"
check "$AICSS" "the proposed number reads as a proposal, not as a stored value (.af-prop)" \
  ".afx .af-prop{margin-top:10px;"
check "$AICSS" "the proof chip on the review state (.af-proof .mk)" \
  ".afx .af-proof .mk{display:inline-flex;"
check "$AICSS" "…and what an agreement is, said in the line under it (.af-proof .means)" \
  ".afx .af-proof .means{display:block;"
check "$AICSS" "the disagreeing rows under a failed proof (.af-against .off)" \
  ".afx .af-against .off{color:var(--bad);font-weight:600}"
check "$AICSS" "accept ticks on a mapped review (.af-tick.on)" \
  ".afx .af-tick.on{border-color:var(--hi);background:var(--hi);color:#fff}"
check "$AICSS" "a run waiting for the admin's number is a neutral dot, not wf.css's glowing one" \
  ".afx .af-run .dot.wait{background:var(--ink-soft);box-shadow:none}"
# The still Investigating marker, option `mark` — the owner's pick on 2026-10-25 (DEB-2481). It says
# running in shape, fill and label and keeps the step's number; nothing here animates.
check "$AICSS" "the four step marks are outlined circles, not round 2's filled squares" \
  ".afx .af-step .ic{width:22px;height:22px;border-radius:50%;"
check "$AICSS" "the running step is a filled accent SQUARE with a halo, which is option \`mark\`" \
  ".afx .af-step.run .ic{border-radius:5px;border-color:transparent;background:var(--hi);color:#fff;box-shadow:0 0 0 3px var(--hi-soft)}"
check "$AICSS" "…and its label says so in words too (.af-now)" \
  ".afx .af-now{color:var(--acc-ink);font-weight:600}"
check "$AICSS" "the done and failed marks lose the outline the waiting one keeps" \
  ".afx .af-step.done .ic{border-color:transparent;background:var(--ok-soft);color:var(--ok)}"
# The light-theme twins. --ok/--warn/--bad/--info are not re-tinted per theme, so each of these is
# the difference between the shipped colour and a pale mint or amber on white.
check "$AICSS" "light theme: the proven chip" \
  '[data-theme="light"] .afx .af-proof .mk{color:#128a5f}'
check "$AICSS" "light theme: the not-proven chip" \
  '[data-theme="light"] .afx .af-proof.unproven .mk{color:#9a6a06}'
check "$AICSS" "light theme: the confirmed-series pill, which must match the proven chip beside it" \
  '[data-theme="light"] .afx .af-conf{color:#128a5f}'
check "$AICSS" "light theme: the tick on a finished investigation step" \
  '[data-theme="light"] .afx .af-step.done .ic{color:#128a5f}'
check "$AICSS" "light theme: a waiting step is readable, not --ink-dim's 25% ink" \
  '[data-theme="light"] .afx .af-step:not(.done):not(.run):not(.fail){color:#5d6378}'
check "$AICSS" "light theme: the running step's own word" \
  '[data-theme="light"] .afx .af-now{color:#6240cf}'
check "$AICSS" "light theme: a disagreeing row's distance" \
  '[data-theme="light"] .afx .af-against .off{color:#c23b2d}'
check "$AICSS" "light theme: the resuming band's icon glyph stays white on the info fill" \
  '[data-theme="light"] .afx .af-band.hold .bi{color:#fff}'
check "$AICSS" "light theme: the proposal's reason" \
  '[data-theme="light"] .afx .af-prop .why{color:#6240cf}'
check "$AICSS" "light theme: the waiting run's neutral dot" \
  '[data-theme="light"] .afx .af-run .dot.wait{background:#5d6378}'
# The narrow faces, at the house breakpoint. Every one of these was found by rendering at 412 px.
check "$AICSS" "the narrow block is at the house breakpoint" "@media (max-width:640px){"
check "$AICSS" "the fetchers table becomes a card per fetcher instead of keeping five columns" \
  ".afx .af-tbl tr.af-row{border:1px solid var(--line-2);border-radius:var(--radius-s);background:var(--fill-2);padding:12px 13px;"
check "$AICSS" "the band and the detail share one card, so neither sits outside its padding (.af-open)" \
  ".afx .af-tbl tr.af-det .af-open{"
check "$AICSS" "the stopped tint is the row's, not each cell's — per cell it drew as stripes" \
  ".afx .af-tbl tr.af-row.af-stopped td{background:transparent}"
check "$AICSS" "the mapping table becomes a row per mapping instead of keeping six columns" \
  ".afx .af-map tr{position:relative;padding:10px 0 10px 30px;"
check "$AICSS" "…and the kept-row tint there is the row's too" \
  ".afx .af-map tr.keep td{background:transparent}"
check "$AICSS" "the key/value block stacks rather than holding two narrow columns" \
  ".afx .af-kv{grid-template-columns:minmax(0,1fr);gap:0}"
check "$AICSS" "the read-only recipe cannot widen the page (white-space: pre has no own min-width)" \
  ".afx .af-det-in > *{min-width:0}"
# Round `auto-fetch-retention`, promoted 2026-10-27 (DEB-2641, FR-10.6 and FR-16). Three of these
# correct rules this file had already shipped — each was found by opening a render, and the third
# was a live defect at 412 on the Royndin review state.
check "$AICSS" "the form TOP-aligns, so a three-line hint cannot lift the TMDB id input out of line" \
  ".afx .af-form{display:grid;grid-template-columns:minmax(0,1fr) 220px auto;gap:12px;align-items:start}"
check "$AICSS" "the open row's config row TOP-aligns, so Name and Check stay level beside Keep" \
  ".afx .af-cfg{display:flex;gap:10px;flex-wrap:wrap;align-items:flex-start;margin-top:8px}"
check "$AICSS" "…and the buttons take a line of their own there, since nothing bottom-aligns them now" \
  ".afx .af-cfg-go{display:flex;align-items:center;gap:8px;flex-wrap:wrap;flex:1 1 100%}"
check "$AICSS" "a mapping table with no tick column loses the ≤640 accept-tick gutter (.af-map.no-tick)" \
  ".afx .af-map.no-tick tr{padding-left:0}"
check "$AICSS" "Keep's number lives inside the option it belongs to (.af-keep .seg span)" \
  ".afx .af-keep .seg span{padding:6px 10px;display:inline-flex;align-items:center;gap:7px}"
check "$AICSS" "…and the unchosen option's value is dimmed at the same width, not a live field" \
  ".afx .af-keep .seg span:not(.on) .af-num{background:transparent;border-color:transparent;color:inherit;opacity:.6;pointer-events:none}"
check "$AICSS" "a tick's label is a sentence, not wf.css's small-uppercase .field label (.af-opt)" \
  ".afx .af-opt{display:flex;align-items:flex-start;gap:9px;cursor:pointer;font-size:.8rem;line-height:1.45;color:var(--ink);margin:2px 0 0;text-transform:none;letter-spacing:0;font-weight:400}"
check "$AICSS" "the delete preview IS the warning — no dialog, no toast (.af-prev)" \
  ".afx .af-prev{display:flex;align-items:flex-start;gap:9px;margin-top:9px;"
check "$AICSS" "a refused TMDB id is refused in the field, not in a banner (.input.af-err)" \
  ".afx .input.af-err{border-color:var(--bad);box-shadow:0 0 0 3px var(--bad-soft)}"
check "$AICSS" "a run and its deletion/guard lines are one record, so the border is the group's" \
  ".afx .af-runx{border-bottom:1px solid var(--line);padding-bottom:6px}"
check "$AICSS" "the per-deletion and guard lines under a run (.af-sub)" \
  ".afx .af-sub{margin-left:25px;padding:3px 0 3px 11px;border-left:2px solid var(--line-2);"
check "$AICSS" "the list row's retention note sits under the schedule, no sixth column" \
  ".afx .af-tbl .sched .keep{font-size:.72rem;color:var(--ink-soft);margin-top:2px}"
check "$AICSS" "a page-only echo is two lines, because the page answers in two (.af-echo.page)" \
  ".afx .af-echo.page{align-items:flex-start}"
check "$AICSS" "the date beside the code in Becomes is the body face, not the mono one" \
  ".afx .af-map .se .d{font-family:'Sora',system-ui,sans-serif;"
check "$AICSS" "light theme: the field refusal's text" \
  '[data-theme="light"] .afx .hint.af-err{color:#c23b2d}'
check "$AICSS" "stacked, the tick keeps the line under its own field and Investigate goes last" \
  ".afx .af-form .af-opt{grid-column:1;margin-top:0;order:1}"
check "$AICSS" "at 412 the two Keep options split the seg in half each, so the longest label fits" \
  ".afx .af-keep .seg span{flex:1 1 0;justify-content:center}"
check "$AICSS" "…and a run's own lines lose the dot column's indent there" \
  ".afx .af-sub{margin-left:0;padding-left:9px}"
# wf.css's share of the same promotion.
check "$WF" "the settled-neutral badge, needed by two page stylesheets (.badge.flat)" \
  ".badge.flat{ background: var(--fill-3); border-color: var(--line-2); color: var(--ink-soft); }"
# DEB-4402 (DEB-4387 FR-3) — the shared schedule control, written once in wf.css because the auto-fetcher panel, Settings ▸ Processing and the
# Live TV page all need it. The time field is 138 px: Chromium draws a 12-hour locale as `08:00 PM` plus its picker button (~134 px), and the two
# old fields (100 px and 112 px) cut both in half. A refusal is one block with one --bad edge, never a .badge (a wrapped .badge draws two boxes).
check "$WF" "schedule control: the time field is 138 px wide, for a 12-hour locale (.sch-at)" \
  ".sch-at { width: 138px; }"
check "$WF" "schedule control: a refusal is one block with a single --bad edge (.sch-err)" \
  "border-left: 3px solid var(--bad); border-radius: 0 var(--radius-s) var(--radius-s) 0; padding: 8px 12px; }"
check "$WF" "schedule control: each on-weekday keeps its own edge (.sch-days span.on)" \
  ".sch-days span.on { background: var(--hi-soft); color: var(--acc-ink); border-right-color: var(--line-2); }"
check "$WF" "schedule control: the lines wrap, one markup for a 280 px panel and a feature row (.sch-lines)" \
  ".sch-lines { display: flex; flex-wrap: wrap;"
# DEB-2830 (DEB-2823) — the admin half of the per-viewer AI round (`2026-10-29-ai-per-viewer-and-schedule`, DEB-2828). Its stylesheet is a mockup and these
# blocks were written into the served files by hand: the viewer list and Activity's AI card in wf.css, the quiet choice and the Scan dialog's lines in
# processing.css. The round's two other live defects (the 112 px time field, the nowrap schedule badge) were already fixed by DEB-4402's shared control.
check "$WF" "viewer list: the switch column is 92 px, so RE-RANK WITH AI stays one line (.vw-row)" \
  ".vw-head, .vw-row { display: grid; grid-template-columns: minmax(0, 1.5fr) 150px minmax(0, 1fr) 92px;"
check "$WF" "viewer list: at 640 px the four columns stack and the switch keeps the right-hand end (.vw-row)" \
  ".vw-row { grid-template-columns: minmax(0, 1fr) 54px; gap: 4px 12px; padding: 13px 2px; }"
check "$WF" "viewer list: the fold stacks at 640 px, or its sentence breaks into a three-line column (.vw-fold)" \
  ".vw-fold { grid-template-columns: minmax(0, 1fr); gap: 10px; }"
check "$WF" "viewer list: the column heads and the none-values have a light twin, --ink-dim being 2:1 on white" \
  '[data-theme="light"] .vw-head span { color: #5d6378; }'
check "$WF" "Activity's AI card: .jobrow wraps at 640 px, or its text is left about 40 px wide" \
  ".jobrow { flex-wrap: wrap; row-gap: 9px; }"
check "$WF" "Activity's AI card: the held-back sentence has a light twin (.aiq-held)" \
  '[data-theme="light"] .aiq-held { color: #9a6a06; }'
# DEB-8240 — Settings on a phone: the tab strip never snaps, and the save bar is sticky at the end of the content (not fixed).
check "$WF" "Settings tab strip: one scrolling row of chips (.set-tabs)" \
  ".set-tabs { display: flex; gap: 7px; margin: 0 -18px; padding: 2px 18px; overflow-x: auto;"
if grep -F ".set-tabs {" "$WF" | grep -qF "scroll-snap"; then
  echo "REVERTED     the Settings tab strip (.set-tabs) carries scroll-snap-*"
  echo "             (a snap container re-snaps after the programmatic scrollLeft that brings the current chip into view and eats the"
  echo "              strip's own padding, so the current chip is drawn dissolving into the page — DEB-8240, FR-1)"
  fail=1
fi
check "$WF" "Settings save bar: position: sticky at the end of the content, z-index 85 between the dock (80) and the drawer (90/95), not fixed (.set-bar)" \
  "position: sticky; bottom: 0; z-index: 85;"
check "$WF" "Settings save bar: the dock rises by the bar's measured height (--set-bar-h)" \
  "body.set-has-bar .dock { bottom: calc(12px + var(--set-bar-h, 0px) + 12px); }"
# DEB-8256 FR-2 — the dock is a strip on a phone, not a 340 px sheet that leaves 11 px of page at 375.
check "$APP" "Scan dock: a strip across the bottom on a phone (.dock, FR-2)" \
  "@media (max-width: 640px) { .dock { left: 12px; right: 12px; bottom: 12px; width: auto; } }"
check "$WF" "Settings: the refusal hint has a light ink that reads on a card (.set-hint-bad)" \
  '[data-theme="light"] .set-hint-bad { color: #ad3528; }'
check "$WF" "Own people: a person's round face (.ownp-face)" ".ownp-face {"
check "$WF" "Own people: Add person's section label (.ownp-sec)" ".ownp-sec {"
check "$WF" "Own people: Add person's result row (.ownp-res)" ".ownp-res {"
check "$WF" "Own people: the New person row's plus (.ownp-plus)" ".ownp-plus {"
check "$WF" "Own people: the optional word beside a label (.ownp-opt)" ".ownp-opt {"
check "$WF" "Own people: the square crop wrapper (.ownp-crop)" ".ownp-crop {"
check "$WF" "Own people: the crop source (.ownp-src)" ".ownp-src {"
check "$WF" "Own people: the round crop preview (.ownp-prev-c)" ".ownp-prev-c {"
check "$WF" "Own people: Metadata > People rows (.ownp-row)" ".ownp-row {"
check "$WF" "Own people: the People row wraps at every width so its buttons stay inside the card (.ownp-row, DEB-11383, DEB-11483)" \
  ".ownp-row { display: flex; flex-wrap: wrap; align-items: center;"
check "$PROCCSS" "quiet choice: the label is the soft ink, not a second part name (.qv .pn)" \
  ".pfx .qv .pn { font-size: .82rem; font-weight: 600; color: var(--ink-soft); }"
check "$PROCCSS" "Scan dialog: the summary is a band above the foot, not a line inside it (.sd-sum)" \
  ".pfx .sd-sum { flex: none; padding: 13px 20px; border-top: 1px solid var(--line);"
check "$PROCCSS" "Scan dialog: the and-ask-AI tick is shown disabled with its reason, never hidden (.sd-ai.dis)" \
  ".pfx .sd-ai.dis { opacity: .5; border-style: dashed; cursor: default; }"
check "$PROCCSS" "Scan dialog: the untick line and the AI reason have a light twin" \
  '[data-theme="light"] .pfx .sd-ai .why { color: #9a6a06; }'
check "$APP" "Artwork studio: nothing a finger lands on in the stage lets the browser pinch the page (FR-6.3, DEB-11376)" \
  ".as-stage, .as-stage *, .as-ph-stage, .as-ph-stage * { touch-action: none; }"
# Three things that must never come back into ai.css, each one a decision rather than a tidy-up.
AICODE=$(perl -0777 -pe 's{/\*.*?\*/}{}gs' "$AICSS")
if printf '%s' "$AICODE" | grep -qF "af-spin"; then
  echo "REVERTED     the spinning Investigating marker is back in $AICSS"
  echo "             (an infinite animation cannot ship — it breaks the screenshot render and it is"
  echo "              motion nobody asked for; the still marker replaces it, round auto-fetch-states)"
  fail=1
fi
if printf '%s' "$AICODE" | grep -qF "main[data-state="; then
  echo "REVERTED     the mockup's state switcher is back in $AICSS"
  echo "             (it is ai.html's own preview toggle, unscoped by nature and not product; it"
  echo "              lives in that page's <style> block)"
  fail=1
fi
if printf '%s' "$AICODE" | grep -qF -- "--blur: none"; then
  echo "REVERTED     $AICSS carries --blur: none"
  echo "             (that is a round's CANVAS substitution for the screenshot tool; the live admin"
  echo "              keeps the glass wf.css gives every .card)"
  fail=1
fi
if printf '%s' "$AICODE" | grep -qE "https?:"; then
  echo "REVERTED     $AICSS carries a network reference"
  echo "             (a served stylesheet never gains one — hosted fonts are a mockup thing only)"
  fail=1
fi

# DEB-11384 (2026-12-28, DEB-11072 FR-11) — the admin's shared .diff-modal (Add person, the diff popups)
# takes its surface and its text from the theme. It once read var(--surface, #1a1d27): --surface is
# defined by no theme, so the dark fallback won in the light theme and the light theme's dark --ink sat on it (1.1 : 1).
check "src/wasmJsMain/kotlin/dev/jellystructure/ui/MediaDetail.kt" "the .diff-modal follows the theme (--fill surface, --ink text)" \
  "background: var(--fill); color: var(--ink); border: 1px solid var(--line-2);"
if grep -qF "var(--surface, #1a1d27)" src/wasmJsMain/kotlin/dev/jellystructure/ui/MediaDetail.kt; then
  echo "REVERTED     .diff-modal is back on the undefined --surface (dark in the light theme)"
  fail=1
fi

# DEB-11328 (2026-12-28, DEB-11324 FR-1..FR-3; design/PROCESS.md promotion gate item 2) — Rannvá's round DEB-9945 ("one focus look on the TV")
# is promoted into design/ravilo/ravilo.css as one block scoped to #stage (bf020ba80, fd90c6a5f). Its first rule is the secondary
# button's resting fill, the soft text-at-14% with no edge; a design sync that replaces the file takes the whole block with it.
check "$RAVCSS" "DEB-11324 the TV's one focus look block (a secondary button rests on --rest-soft, no edge)" \
  "#stage .btn, #stage .btn.ghost { background: var(--rest-soft)"

# DEB-11446 (2026-12-29, FR-7..FR-11 of every-admin-badge-reads-at-4-5-to-1.md) — Admin inks at their floor: a placeholder is --ink-soft,
# the bad badge on the unavailable row's wash is lighter in dark, and a bad edge in light is #ad3528 (--bad is 2.50 : 1 there).
check "$WF" "Admin inks at their floor (DEB-11446): a placeholder is --ink-soft" "::placeholder { color: var(--ink-soft); opacity: 1; }"
check "$WF" "Admin inks at their floor (DEB-11446): the bad badge on the unavailable row, dark" ".lineup tr.removed .badge.bad { color:#ffa29c; }"
check "$WF" "Admin inks at their floor (DEB-11446): the invalid field's edge, light" "[data-theme=\"light\"] .field .input.rec-bad { border-color: #ad3528; }"

# DEB-11750 (a-title-shows-its-extras FR-12, decision 334abeb8) — Arrange extras is one table, promoted into the served wf.css as one block under `.xa .xa-tbl`.
# At 640 px each file row is a block and a cell is a line with its column label from data-label; an empty cell takes no line.
check "$WF" "Arrange extras (DEB-11750): the 640 px label of each cell comes from data-label" \
  ".xa .xa-tbl tr.xa-fr td:not(.xa-fc)::before { content: attr(data-label)"
check "$WF" "Arrange extras (DEB-11750): an empty cell takes no line at 640 px" \
  ".xa .xa-tbl tr.xa-fr td:not(.xa-fc):empty { display: none; }"
check "$WF" "Arrange extras (DEB-11750): a title's Apply is a dashed disabled button, its reason in full ink" \
  ".xa .xa-tga .btn:disabled { border-style: dashed; }"
# DEB-11925, DEB-12014 (a-title-shows-its-extras FR-12, amendments 2027-01-01) — the block layout runs to 1049 px; the fixed columns leave File too narrow above that for a path in three lines.
check "$WF" "Arrange extras (DEB-12014): the table is blocks at 1049 px and below" \
  "@media (max-width: 1049px) {
  .xa .xa-tbl, .xa .xa-tbl tbody, .xa .xa-tbl tr, .xa .xa-tbl td { display: block; width: auto; }"
# DEB-12015 (a-title-shows-its-extras FR-12) — the folder line is one unbreakable string on a real library; it wraps inside the card.
check "$WF" "Arrange extras (DEB-12015): a folder name with no break wraps inside the card" \
  ".xa .xa-folder { font-size: .76rem; color: var(--ink-soft); overflow-wrap: anywhere; min-width: 0; }"

if [ "$fail" -eq 0 ]; then
  echo "OK — every design-sync-fragile CSS rule tracked here is present."
else
  echo
  echo "A design sync has almost certainly clobbered hand-authored CSS again."
  echo "Fix: git diff <pre-sync-ref> <sync-ref> -- design/app/{app,detail,wf}.css to confirm it is pure"
  echo "regression, then restore with:  git diff <sync-ref> <pre-sync-ref> -- design/app/*.css | git apply"
fi
exit "$fail"
