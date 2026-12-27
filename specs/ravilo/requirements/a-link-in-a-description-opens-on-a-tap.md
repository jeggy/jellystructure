# A link in a description opens on a tap

Task: DEB-11070

## The ask

The owner, 2026-12-27, with a screenshot of a film's page in Ravilo Web whose description ends in a video URL on a
line of its own: *"For everything except TVs, let's make links clickable. Here's an example of a url in the
description. We want to make it clickable on ravilo web, desktop and mobile."*

## Scope

- **Applies to** Ravilo on the phone, Ravilo Web and the Mac/Linux apps: every build where `isTvPlatform` is false.
  That includes Ravilo Web in a wide window, which draws the TV *layout* (`LayoutFamily.TV`) but is not a TV; the
  test is the platform, never the layout family (FR-4).
- **Not on a TV:** Android TV (`isTvPlatform` true), the Samsung/webOS app (`ravilo-screen`, its own HTML, untouched)
  and the Chromecast receiver (draws no description). They show exactly what they show today.
- **Builds on R387** (tapping the IMDb rating opens the title on IMDb), and takes its rules for pointer-only presses,
  focus, opening a URL and the TV over unchanged. R387's out-of-scope line *"links to any other source"* is about the
  IMDb chip, and does not need an amendment.
- **No wire change, no backend change.** The description text reaches the client as it does today. Nothing is
  stored, rewritten or fetched.
- **No design round.** The link look (FR-5) is the inline link Ravilo's rounds already draw (`.re-under a` in
  `design/ravilo/mobile/ravilo-music.css`, `.dx-sfrom` in `design/ravilo/desktop/ravilo-desktop.css`): body ink,
  semibold, underlined. Nothing else on any page moves.

## What is there today

- Description text is drawn as a plain `Text` everywhere. No `AnnotatedString` link, `LinkAnnotation` or
  `SelectionContainer` touches it, so a URL in it is inert text on every client.
- Ravilo already opens external URLs through Compose's default `LocalUriHandler` inside `runCatching` (R387's chip,
  the update line, the desktop trailer). No module overrides the handler. On the web it calls `window.open(url,
  "_blank")`, which opens a new tab. On the Mac and Linux it opens the default browser (`java.awt.Desktop.browse` or
  `xdg-open`). On Android it sends an `ACTION_VIEW` intent.
- **Compose 1.9.3's built-in text links are focus stops.** `TextLinkScope` (foundation 1.9.3, read from its bytecode
  on 2026-12-27) wraps each `LinkAnnotation` range in `combinedClickable` and gives it a focused style. Used as is,
  they add a stop to the arrow-key / Tab order on every link, and FR-7 forbids that.

## Decisions

**D1 — Pointer only, as R387.** A link is opened by a tap or a mouse click and by nothing else. It is never in the
D-pad / arrow / Tab focus graph, so nothing about how focus moves on any page changes. A keyboard-only viewer on the
web or the Mac cannot open a link, as with the IMDb chip.

**D2 — Description text that sits on its own, not text inside a card that already does something.** A link is live
where the description is the thing being read: the title page's synopsis and *Details*, Discover and Upcoming,
person biographies, and music and audiobook descriptions. It stays plain where the text is a preview on a card whose
tap already plays or opens something (an episode card, a phone episode row, the Home hero, the player's paused card).
There, a press on the text has to keep doing what a press on the card does. Those previews are also cut at two lines,
so a URL in them rarely shows whole.

**D3 — Only web addresses, and the drawn text never changes.** A run starting `http://`, `https://` or `www.` is a
link. The characters on screen are exactly today's, in the same order. Only their style changes, and the URL is never
shortened, previewed or replaced by a title. E-mail addresses, bare domains (`example.com`) and every other scheme are
plain text. Only `http` and `https` are ever opened.

**D4 — The operating system picks the app** (R387 D6). Ravilo opens the URL and stops there. On Android, YouTube or
any other app that Android routes the link to opens it; otherwise the default browser does. Ravilo never names a
package and never checks what is installed.

## Requirements

**FR-1 — One description text.** `ravilo-ui` gains one composable for drawing description text with live links.
It takes the text, its style (colour, size, line height, font, `maxLines`, overflow) and `onTextLayout`, as `Text` does
today. Every site in FR-3 draws through it, and keeps its current style, line limit, ellipsis and layout callbacks
exactly (the hero's `onCut` still reports a cut).

**FR-2 — What is a link.** One pure function in `ravilo-ui` `commonMain` finds the links in a string. It returns, in
order, each link's character range in the string and the URL to open:

1. A link starts at `http://` or `https://` (any letter case) or `www.` (any letter case). The start must be at the
   start of the string or straight after whitespace or one of `( [ { < " '`.
2. It runs to the next whitespace, `<`, `>` or `"`, or to the end of the string.
3. Its end is then trimmed: while the last character is one of `. , ; : ! ? '` it is dropped, and while it is `)`,
   `]` or `}` and the run holds more of that closer than its opener, it is dropped.
4. After trimming, a link must have at least one character after `://` (or after `www.`), and that character is not
   `/`. Otherwise there is no link.
5. A run longer than 2,048 characters is not a link.
6. The URL to open is the run as written; a run starting `www.` gets `https://` in front.
7. Nothing else is a link: no `mailto:`, `tel:`, `javascript:`, `intent:`, `file:` or `ftp:`, no bare domain, no
   e-mail address.

**FR-3 — Where links are live.** On the builds in Scope, the FR-1 text draws:

| Surface | Today's site |
|---|---|
| Title page hero synopsis (film and series, every layout) | `TitleHeroPieces.kt` `TitleSynopsis` |
| Title page *Details* synopsis, wide layouts | `SeriesTabsPage.kt` `DetailsTab` |
| Title page *Details* synopsis, phone | `PhoneTitleParts.kt` `PhoneDetailsTab` |
| Discover / Request detail | `DiscoverDetailScreen.kt` `DetailContent` |
| Upcoming detail | `UpcomingDetailScreen.kt` `UpcomingDetailContent` |
| Person biography, phone (the three-line block and the sheet) | `PersonProfile.kt` `PersonBioBlock`, `PersonBioSheet` |
| Person biography, wide layouts (the panel) | `PersonProfile.kt` `PersonProfilePanel` |
| Music artist biography (both layouts) | `MusicDetailScreens.kt` `MusicArtistScreen` |
| Audiobook description (both layouts) | `AudiobookScreens.kt` `AudiobookDetailScreen` |
| Audiobook author biography (both layouts) | `AudiobookScreens.kt` `AudiobookAuthorScreen` |

Not here (D2): `EpisodeCard`, `PhoneEpisodeRow`, `HeroCarouselContent`, `PlayerCalmChrome`'s paused card, and
`FocusDetailPanel` (TV-only). The unused `DetailSynopsis` is left alone.

**FR-4 — Not on a TV.** When `isTvPlatform` is true, the FR-1 text draws exactly what `Text` draws today: no link
style, no tap handler, no link semantics. `LocalLayoutFamily` plays no part. Ravilo Web in a wide window, a desktop
window and a phone all get links.

**FR-5 — How a link looks.** The link's characters are drawn in `RaviloTheme.colors.text` (the body around it is
usually `textSecondary`), at `FontWeight.SemiBold`, underlined, at the surrounding size and line height. There is no
ripple, no pressed or hover colour, and no "opens externally" glyph. The text wraps and cuts as it does today. When a
cut falls inside a link, the visible part is still the link (FR-6).

**FR-6 — A press opens it.** A tap, or a primary-button mouse click, on a link's characters opens its FR-2 URL through
`LocalUriHandler`, inside `runCatching`. A press anywhere else on the text does what it does today. A failed open
(nothing can handle the URL) does nothing visible: no error, no toast, no crash. A long press adds nothing: no menu,
no copy.

**FR-7 — Focus is untouched** (D1). The FR-1 text is never a focus target, and neither is a link in it. On every
platform:

- D-pad / arrow-key / Tab movement on every FR-3 page lands exactly where it lands today;
- Enter, OK or Space never opens a link;
- a press on a link does not move focus. Otherwise it is an ordinary press: R337's keyboard mode goes off on it as on
  any press (FR-R350-17), no more and no less.

Compose 1.9's `LinkAnnotation` / `withLink` makes each link a focus stop (see *What is there today*), so it is not
used as is. The link style is a plain span, and the press is a pointer tap detector that maps the press position to a
character offset through the text's layout.

**FR-8 — The hand cursor.** On the web and desktop clients, a mouse over a link's characters shows the platform's hand
cursor. Over the rest of the text, the cursor is today's.

**FR-9 — Screen readers can follow it.** The text keeps today's reading. Each link in it adds one custom accessibility
action labelled by a new string `desc.link_open`, with the link's host as `{host}` (the part between `://` and the
next `/`, `?` or `#`, without a leading `www.`). It opens that link as FR-6 does. This is accessibility semantics only
and adds nothing to the focus order (FR-7).

| Key | en | da (draft) | fo (draft) |
|---|---|---|---|
| `desc.link_open` | Open {host} | Åbn {host} | Opna {host} |

The note on the key: *"DEB-11070 — read aloud as the action for a web link inside a description; never drawn.
{host} is a web address such as youtube.com."* The shipped table wins over the drafts.

**FR-10 — Tests.**

- Unit tests for FR-2. The text `"see https://example.com/a?b=1."` gives one link, `https://example.com/a?b=1`,
  without the full stop. Also covered:
  - `(https://example.com/x)`, with the brackets left out of the link;
  - `https://en.example.org/wiki/A_(b)`, with the balanced bracket kept;
  - `www.example.com`, opening `https://www.example.com`;
  - `HTTPS://EXAMPLE.COM`;
  - two links in one string, in order;
  - a link on its own line after a blank line;
  - a link straight after a non-ASCII letter with no space, which is not a link;
  - `https://`, `https:///x` and `www.` alone, which are not links;
  - `mailto:a@example.com`, `a@example.com`, `example.com`, `javascript:alert(1)` and `ftp://example.com`, which are
    not links;
  - a 2,049-character run, which is not a link;
  - `href="https://example.com"`, giving `https://example.com`.
- A desktop UI test of the FR-1 text with a recording `UriHandler`:
  - a click on the link's characters opens its URL once;
  - a click on the plain words opens nothing;
  - with `isTvPlatform` true, nothing opens and the drawn string has no link span.
- A desktop UI test that the FR-1 text adds no focus target: moving focus with Tab past a text holding a link reaches
  the same next element as past one holding none.

## Who it reaches

Everyone on the phone, the web and the Mac/Linux apps who opens a title, a person, an artist or an audiobook whose
description has a web address in it. TV viewers, the Samsung app and the Chromecast see no change. An installed app on
an older version sees no change until it updates. Nothing it reads is altered.

## Acceptance

On a build with this change, with the title from the owner's screenshot on DEB-11070 (its description ends in a video
URL) and any person or artist whose biography holds a URL:

1. **Phone (Android).** On the title page, open *Details*: the URL is drawn underlined in the body ink. Tap it: the
   app Android routes the link to opens on that video (the YouTube app, if installed), otherwise the default browser
   does. Back returns to the same Ravilo page. Tapping the words before it does nothing.
2. **Web, wide window.** Click the URL in *Details*: it opens in a **new tab**, and the Ravilo tab stays where it was.
   The cursor is the hand over the URL and the arrow over the other words.
3. **Mac and Linux.** Click the URL: the default browser opens it. The cursor is the hand over the URL.
4. **Keyboard (web or Mac).** Walk the title page with the arrow keys and Tab, before and after the change: the focus
   order is identical, the URL is never highlighted, and Enter never opens it.
5. **Android TV.** The same title's page draws the URL as plain text, as on the release before this one. D-pad
   movement is unchanged, and OK opens nothing.
6. **Samsung app.** Unchanged.
7. A description with no URL looks exactly as it does today on every client.
8. **Phone, TalkBack** (optional): the description reads as before and offers the action *Open youtube.com*.

## Out of scope

- Every TV client (FR-4), and the previews in FR-3's *Not here* line (D2). If the owner wants links in episode
  overviews, that is a follow-up with its own answer to "what does a press on the card do".
- Shortening the drawn URL, link previews, favicons, and a title fetched for the link.
- E-mail and phone-number links; text selection and copy.
- HTML or Markdown in a description. An `<a href="…">` in a description is not parsed as HTML, but the address
  inside it is still found by FR-2.
- The admin frontend.
