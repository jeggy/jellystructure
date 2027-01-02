#!/usr/bin/env bash
# R338 (FR-R338-2) — no white is hard-coded in Ravilo's shared UI where it sits on a theme surface.
#
# In a light theme (Daylight) a hard-coded Color.White on the page, a sheet or a card is white on white. Every
# translucent fill, border, track and line of text on a theme surface is drawn in `colors.fg` (white in every dark
# theme, near-black in Daylight). White is right only over artwork, video, an accent or brand fill, a coloured badge
# or a fixed dark panel (the film player, the hero, the cast mini bar, the toasts) — and those are the counts below.
#
# This fails when a file draws more Color.White than it is allowed. A new white over artwork: raise that file's count
# here with the reason in the commit. A new white on a theme surface: use RaviloTheme.colors.fg instead.
set -euo pipefail
cd "$(dirname "$0")/.."

ROOT=ravilo-ui/src/commonMain/kotlin/dev/jellystructure/ravilo/ui
# file (under $ROOT)                            allowed
ALLOWED="
  components/AppBar.kt                          1
  components/Cast.kt                            9
  components/CertBadge.kt                       4
  components/ChannelCard.kt                     2
  components/DesktopNav.kt                      4
  components/EpisodeCard.kt                     5   # DEB-2938 — the NEW ribbon (FR-12), white on the accent gradient it draws itself
  components/HeroCarousel.kt                    1
  components/MultiEpisodeCard.kt                3
  components/ProfileFace.kt                     1   # DEB-2596 — the initials, white on the face's own gradient in every skin (FR-1)
  components/RaviloBottomNav.kt                 1
  components/RaviloButton.kt                    1   # DEB-11327 — a destructive TV button's label, white on its own fixed red fill (FR-2)
  components/ServerMessageHost.kt               1
  screens/TitleExtras.kt                        4   # DEB-11525 — an extra's card, over its own picture or its surfaceVariant plate: the watched tick over badgeWatched, the progress track (white at 30 %), the hover scrim and the hover play disc's glyph, as Tile.kt's
  screens/PhoneTitleLists.kt                    1   # DEB-10872 — the watched tick over its own badgeWatched fill on an episode row's still (the card's, EpisodeCard.kt)
  components/SoftwareUpdate.kt                  5   # R386 — all on the accent's own fill: the buttons' labels, the switch's knob, the ready mark
  components/Tile.kt                            7
  samsungtv/SamsungGuideScreen.kt               1   # DEB-4843 — the switch art's knob, white on the accent fill it sits on
  downloads/DownloadsScreen.kt                  3   # DEB-4071 — over poster art / a coloured fill: the thumb initials, the episode number, the watched tick
  music/BookPlayerScreens.kt                    2
  music/DesktopMusicBar.kt                      1
  music/MusicCommon.kt                          4
  music/MusicDetailScreens.kt                   3
  music/MusicPlayerScreens.kt                   3
  music/RadioMusic.kt                           3   # DEB-2659 — the LIVE mark's dot and word on its own red fill, and a logo-less station's initials on its gradient
  music/PlaylistPage.kt                         3   # DEB-2254 — the swipe panel's glyph and word and the confirm's *Delete*, all on the destructive fill (--pl-bad)
  components/RadioMark.kt                       2   # DEB-2658 — the radio mark's plate ring and glyph, over the plate's own fixed dark fill (design rd-markA)
  qr/QrCodeImage.kt                             1   # DEB-2324 — the QR tile: white in every skin on purpose, a scanner wants the contrast (DEB-2319)
  screens/BrowserSoundHint.kt                   1
  screens/OneRemoteScreen.kt                    2
  screens/HomeScreen.kt                         1
  screens/LiveTvPlayerScreen.kt                 1
  screens/PlayerHandsetChrome.kt                36   # DEB-12097 (FR-6) — the double-tap run's bar over the video: its 24 % track, the 60 % pending stretch and the knob
  screens/PlayerCalmFocus.kt                    2   # DEB-11753 — the new player's label ink at rest and the focused bar's buffered part (white 12 %), over the film on the player's fixed dark surface (KeepDark)
  screens/PlayerCalmChrome.kt                   25  # DEB-10072 — the phone's and the desktop's top strip, skip buttons, volume slider, ⋯ and icon-only buttons' ink, over the film on the player's fixed dark surface; DEB-10068, DEB-10070 — the calm TV chrome over the film: the clock, times, labels, glyphs, knob and bar tracks, and the paused card's hint, key plate and next-episode line and rule, on the player's fixed dark surface (KeepDark); the focus face is its own #ffffff constant
  screens/PlayerCalmSlot.kt                     9   # DEB-10072 — the touch button's ink, over the same fixed dark shade; DEB-10071 — Skip Intro and the Next-up card over the film: ink, outlines, ring, glyphs and the focus face's counterpart, on the slot's own fixed dark shade and card plate (0xF20E1119), never on a theme surface
  screens/PlayerCalmMore.kt                     10  # DEB-10072 — the phone's ⋯ menu over the film: its title, glyphs and words, on its own fixed dark plate (0xF50E111B); DEB-11096 — the Full screen and Rotate rows' glyphs and the Rotate glyph's outline, on the same plate
  screens/PlayerCalmTracksPanel.kt              11  # DEB-11096 — the rule above the Subtitles list's S / M / L foot row, as the Audio list's; DEB-10069 — the calm Audio & Subs panel over the film: headings, ticks, row ink, thumb and the rule, on the panel's own fixed dark plate (0xF50E111B), as the shipped picker's rows are
  screens/PlayerIdent.kt                        1
  screens/RadioNowPlaying.kt                    6   # DEB-2658 — the audio layout draws its own dark gradient in every skin: plate ring and glyph, initials, the LIVE dot and badge on red, the stopped panel's ring
  screens/PlayerScreen.kt                       74
  screens/ScrubPreviewTile.kt                   3   # DEB-5849 (FR-6) — the tile's edge and the time under it, over the video and the tile's own fixed dark fill (the drawn .pl-trick); DEB-12097 — the speed mark's solid white chevrons beside the time, over the video
  screens/ProfileScreen.kt                      1
  screens/SettingsScreen.kt                     4
  screens/TvApproveScreen.kt                    2   # DEB-2325 — the label on the accent-gradient button and the initials on the gradient avatar
  screens/SpeakerDropDialog.kt                  14  # DEB-8499 — the question and its choices over the film player's own paused dim (a fixed dark surface, the drawn .pl-fail face), and the 5 s line's fixed dark plate; DEB-10281 — the volume readout's fixed dark plate over the film
  screens/TvSoundPicker.kt                      8   # DEB-8499 — Sound plays on, drawn in the film player's fixed dark Audio & Subs panel with the same white fills and rings as its sibling rows; DEB-10062 — Night sound's row above it, its divider and its focus fill, in the same panel
  screens/UpcomingScreen.kt                     8   # DEB-2183 — the stack's chips and edge line, all over the poster or a dark scrim
  theme/Colors.kt                               1
"

fail=0
while IFS=: read -r path count; do
  rel=${path#$ROOT/}
  allowed=$(printf '%s\n' "$ALLOWED" | awk -v f="$rel" '$1 == f { print $2 }')
  allowed=${allowed:-0}
  if [ "$count" -gt "$allowed" ]; then
    echo "MORE WHITE  $rel: $count Color.White (allowed $allowed)"
    fail=1
  fi
done < <(grep -rc "Color.White" "$ROOT" --include=*.kt | grep -v ':0$')

if [ "$fail" -eq 0 ]; then
  echo "OK — no new hard-coded white in Ravilo's shared UI."
else
  echo
  echo "On a theme surface, draw it in RaviloTheme.colors.fg (white in a dark theme, ink in Daylight)."
  echo "Over artwork, video or a coloured fill, raise the file's count in this script."
fi
exit "$fail"
