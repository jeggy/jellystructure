package dev.jellystructure.ravilo.ui.screens

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.runtime.mutableIntStateOf
import dev.jellystructure.ravilo.ui.theme.DaylightColors
import dev.jellystructure.ravilo.ui.seams.CastLinkState
import dev.jellystructure.ravilo.ui.seams.PlayerAudioTrack
import dev.jellystructure.ravilo.ui.seams.PlayerSubtitleTrack
import dev.jellystructure.shared.tv.StreamTicket
import dev.jellystructure.shared.tv.TvApiClient
import dev.jellystructure.shared.tv.TvSegmentMarkers
import dev.jellystructure.shared.tv.VideoVersion
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DEB-10069 (DEB-9778 FR-5, FR-8) — the side-by-side Audio & Subs run through the player's own keys, on a state opened for the calm TV chrome: it opens in
 * Subtitles on the row that is on, Left and Right land on the other list's chosen row, nothing wraps, OK ticks and closes after 240 ms with the focus
 * on Audio & Subs, Back closes without choosing, a row with › opens its versions in place, and Picture is a list only with more than one version.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerCalmTracksPanelTest {
    private object NoHaptics : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {} }

    private val ready = PlayerSessionState.Ready(StreamTicket(
        jellyfinBaseUrl = "", accessToken = "", itemId = "item-1", container = "mkv", directPlay = true,
        hlsUrl = "/api/tv/stream/item-1/master.m3u8", expiresAt = 0L,
    ))

    /** Two audio rows against twenty subtitle languages, the way tv-11 draws them. Subtitle language [i] is `sub{i}`; the track at index 3 has two versions. */
    private fun state(subsOn: Int = -1, audioOn: Int = 0, versions: List<VideoVersion> = emptyList(), calm: Boolean = true): PlayerScreenState {
        val client = TvApiClient(HttpClient(OkHttp), "http://127.0.0.1:1", { "token" }, platform = "tv")
        val inputs = PlayerScreenInputs(
            itemId = "item-1", itemTitle = "t", itemKicker = null, nextEpisodeId = null, nextEpisodeLabel = null, nextEpisodeTitle = null,
            episodes = null, currentEpIndex = 0, seriesId = null, originalLanguage = null, posterUrl = null, segments = TvSegmentMarkers(),
            logoUrl = null, logoInk = null, seriesName = null, resume = PlayerResumeStore("", {}), store = PlayerStore(client, boundsStart = false),
            onBack = {}, onNavigateToEpisode = null, startAtMs = null, sessionState = ready, serverBaseUrl = "http://127.0.0.1:1",
            handset = false, lang = "en", nothingFollows = false, haptics = NoHaptics, castLink = CastLinkState.NONE, film = FilmEnd(),
        )
        val langs = listOf("da", "en", "sv", "fi", "de", "fr", "es", "it", "nl", "no", "pl", "pt", "cs", "hu", "ro", "tr", "el", "ru", "uk", "ja")
        val subs = langs.mapIndexed { i, l -> PlayerSubtitleTrack(i, l, l) } + PlayerSubtitleTrack(langs.size, "English SDH", "en")
        return PlayerScreenState(inputs, if (calm) CalmSurface.TV else null).also {
            it.audioTracks = listOf(PlayerAudioTrack(0, "Faroese", "fo"), PlayerAudioTrack(1, "English", "en"))
            it.subtitleTracks = subs
            it.selectedAudio = audioOn
            it.selectedSub = subsOn
            it.bk.videoVersions = versions
            it.bk.latchedForItemId = "item-1"   // playing, so Back takes the playing path
            it.chromeVisible = true
            it.focus = PlFocus.TRACKS
        }
    }

    private fun PlayerScreenState.open() { dpadSelect() }

    // DEB-12111 (FR-24) — who moved the focus in the panel decides the look of its row: a sheet the mouse opened lifts until a key moves, a key's OK on a hovered Audio & Subs opens it as a key's.
    @Test fun `a sheet the mouse opened keeps the mouse's flag until a key moves in it`() {
        val s = state(subsOn = 6)
        s.hoverFocus(PlFocus.TRACKS)
        s.controlClicked(PlFocus.TRACKS)
        assertTrue(s.pickerOpen)
        assertTrue(s.focusByPointer, "a click opens the sheet and leaves the mouse's flag")
        s.dpadDown()
        assertFalse(s.focusByPointer, "a key moving the row is a key's focus")
        s.hoverFocus(PlFocus.TRACKS)
        assertTrue(s.focusByPointer)
        s.dpadLeft()
        assertFalse(s.focusByPointer, "and so is Left and Right")
    }

    @Test fun `OK on a hovered Audio and Subs opens the sheet as a key's focus`() {
        val s = state(subsOn = 6)
        s.hoverFocus(PlFocus.TRACKS)
        s.open()
        assertTrue(s.pickerOpen)
        assertFalse(s.focusByPointer)
    }

    @Test fun `OK on Audio and Subs opens in Subtitles on Off when subtitles are off`() {
        val s = state(subsOn = -1)
        s.open()
        assertTrue(s.pickerOpen)
        assertEquals(CALM_LIST_SUBTITLES, s.pickerTab)
        assertEquals(0, s.pickerIdx, "Off is the first row")
    }

    @Test fun `it opens in Subtitles on the row that is on, and not on the list used last`() {
        val s = state(subsOn = 6)
        s.pickerTab = CALM_LIST_AUDIO   // the panel was last in Audio
        s.open()
        assertEquals(CALM_LIST_SUBTITLES, s.pickerTab)
        assertEquals(s.subGroupsWithOff.indexOfFirst { g -> g.versions.any { it.flatIndex == 6 } }, s.pickerIdx)
        assertTrue(s.pickerIdx > 1)
    }

    @Test fun `Left and Right change list and land on that list's chosen row`() {
        val s = state(subsOn = 6, audioOn = 1)
        s.open()
        s.dpadLeft()
        assertEquals(CALM_LIST_AUDIO, s.pickerTab)
        assertEquals(1, s.pickerIdx, "the audio that is on, not the row at the subtitle's height")
        s.dpadUp()
        assertEquals(0, s.pickerIdx)
        s.dpadRight()
        assertEquals(CALM_LIST_SUBTITLES, s.pickerTab)
        assertEquals(s.subGroupsWithOff.indexOfFirst { g -> g.versions.any { it.flatIndex == 6 } }, s.pickerIdx, "from the first audio row, Right is the subtitle that is on")
    }

    @Test fun `nothing wraps - Left at Audio, Right at Subtitles without a Picture list, Up at the top, Down at the foot`() {
        val s = state(subsOn = -1)
        s.open()
        s.dpadRight()
        assertEquals(CALM_LIST_SUBTITLES, s.pickerTab, "no Picture list for a film with one version")
        assertEquals(0, s.pickerIdx)
        s.dpadUp()
        assertEquals(0, s.pickerIdx)
        repeat(40) { s.dpadDown() }
        assertEquals(s.subGroupsWithOff.size - 1, s.pickerIdx)
        s.dpadLeft(); s.dpadLeft()
        assertEquals(CALM_LIST_AUDIO, s.pickerTab)
        assertTrue(s.pickerOpen)
    }

    @Test fun `Picture is a list only when the title has more than one version`() {
        val one = state(versions = listOf(VideoVersion("v1", "Version 1", current = true)))
        one.open(); one.dpadRight()
        assertEquals(CALM_LIST_SUBTITLES, one.pickerTab)

        val two = state(versions = listOf(VideoVersion("v1", "Version 1", current = true), VideoVersion("v2", "Version 2")))
        two.open(); two.dpadRight()
        assertEquals(CALM_LIST_PICTURE, two.pickerTab)
        assertEquals(0, two.pickerIdx, "the version that is playing")
        two.dpadRight()
        assertEquals(CALM_LIST_PICTURE, two.pickerTab, "Right at the last list does nothing")
    }

    @Test fun `OK ticks, holds 240 ms, then closes with the focus on Audio and Subs`() = runComposeUiTest {
        val s = state(subsOn = -1)
        mainClock.autoAdvance = false
        setContent { androidx.compose.runtime.LaunchedEffect(s.calmHoldRevision) { s.calmHoldTimer() } }
        s.open()
        s.dpadDown()   // the first language after Off
        s.dpadSelect()
        assertEquals(0, s.selectedSub, "the choice is applied at once")
        assertTrue(s.pickerOpen, "the panel is still up so the tick is seen")
        assertEquals(CalmPicked(CALM_LIST_SUBTITLES, 1, 0), s.calmPicked)
        mainClock.advanceTimeBy(CALM_CHOSEN_HOLD_MS - 20)
        assertTrue(s.pickerOpen, "still holding at 220 ms")
        mainClock.advanceTimeBy(40)
        assertFalse(s.pickerOpen, "closed by itself after the hold")
        assertEquals(null, s.calmPicked)
        assertEquals(PlFocus.TRACKS, s.focus)
    }

    @Test fun `a second OK during the hold is not a second choice, and the arrows are ignored`() {
        val s = state(subsOn = -1)
        s.open(); s.dpadDown(); s.dpadSelect()
        val picked = s.calmPicked
        s.dpadDown(); s.dpadRight(); s.dpadSelect()
        assertEquals(picked, s.calmPicked)
        assertEquals(0, s.selectedSub)
        assertEquals(CALM_LIST_SUBTITLES, s.pickerTab)
    }

    @Test fun `Back closes without choosing`() {
        val s = state(subsOn = -1)
        s.open(); s.dpadDown(); s.dpadDown()
        s.playerBack()
        assertFalse(s.pickerOpen)
        assertEquals(-1, s.selectedSub, "nothing was chosen")
        assertEquals(null, s.calmPicked)
    }

    @Test fun `a language with several versions opens them in place, and Back returns to the list`() {
        val s = state(subsOn = -1)
        s.open()
        val en = s.subGroupsWithOff.indexOfFirst { it.language == "en" }
        assertTrue(s.subGroupsWithOff[en].versions.size > 1, "English has two versions")
        repeat(en) { s.dpadDown() }
        s.dpadSelect()
        assertTrue(s.pickerOpen)
        assertEquals(1, s.pickerLevel, "the versions are open in place")
        assertEquals(-1, s.selectedSub, "opening versions chooses nothing")
        s.dpadRight()
        assertEquals(CALM_LIST_SUBTITLES, s.pickerTab, "no list change from inside versions")
        s.playerBack()
        assertTrue(s.pickerOpen, "Back returns to the list, it does not close the panel")
        assertEquals(0, s.pickerLevel)
        assertEquals(en, s.pickerIdx)
        s.playerBack()
        assertFalse(s.pickerOpen)
    }

    @Test fun `with the setting off the shipped tabs open as they did, on the list used last`() {
        val s = state(subsOn = 6, calm = false)
        s.pickerTab = CALM_LIST_AUDIO
        s.open()
        assertEquals(CALM_LIST_AUDIO, s.pickerTab, "the shipped picker opens on the tab last used")
        s.dpadSelect()
        assertFalse(s.pickerOpen, "and a choice closes at once, with no hold")
        assertEquals(null, s.calmPicked)
    }

    // ── Drawn ────────────────────────────────────────────────────────────────────────

    private fun PlayerScreenState.drawn(row: () -> Int, level: () -> Int = { 0 }, lit: () -> Int = { CALM_LIST_SUBTITLES }, surface: CalmSurface = CalmSurface.TV, onSize: ((Char) -> Unit)? = null, size: Char = 'M'): @androidx.compose.runtime.Composable () -> Unit = {
        CalmTrackPanel(
            colors = DaylightColors, lit = lit(), row = row(), level = level(), versionRow = 0,
            audioGroups = audioGroups, subGroups = subGroupsWithOff, pictureGroups = pictureVersionGroups(bk.videoVersions),
            selectedAudio = shownAudioNow, selectedSub = shownSubNow, selectedPicture = bk.videoVersions.indexOfFirst { it.current },
            picked = null, tail = emptyList(), soundRow = null, nightRow = null,
            onTapRow = { _, _ -> }, onTapVersion = {}, onTapBack = {}, onTapSound = {}, onTapNight = {}, surface = surface, subtitleSize = size, onSubtitleSize = onSize,
        )
    }

    @Test fun `the phone's sheet and the desktop's panel end the Subtitles list with S M L, and a tap picks`() = runComposeUiTest {
        for (surface in listOf(CalmSurface.PHONE, CalmSurface.DESKTOP)) {
            val s = state()
            val picked = ArrayList<Char>()
            setContent { s.drawn({ 0 }, surface = surface, onSize = { picked += it })() }
            onNodeWithTag(CALM_SUB_SIZE_TAG).assertExists()
            onNodeWithText("Applies on this phone only.").assertExists()
            onNodeWithText("Large").performClick()
            assertEquals(listOf('L'), picked, "$surface")
        }
    }

    @Test fun `the TV's panel has no size row, whatever the host passes`() = runComposeUiTest {
        val s = state()
        setContent { s.drawn({ 0 }, surface = CalmSurface.TV, onSize = {})() }
        onNodeWithTag(CALM_SUB_SIZE_TAG).assertDoesNotExist()
    }

    @Test fun `two lists for one version, three for more, and a long list draws seven rows that follow the focus`() = runComposeUiTest {
        val s = state()
        val row = mutableIntStateOf(0)
        setContent { s.drawn({ row.intValue })() }
        onNodeWithText("Audio").assertExists()
        onNodeWithText("Subtitles").assertExists()
        onNodeWithText("Picture").assertDoesNotExist()
        for (i in 0..6) onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, i)).assertExists()
        onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 7)).assertDoesNotExist()
        row.intValue = 12
        waitForIdle()
        onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 12)).assertExists()
        onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 0)).assertDoesNotExist()
        onNodeWithTag(calmListTag(CALM_LIST_AUDIO, 1)).assertExists()   // the short list shows all it has

    }

    @Test fun `a film with two versions draws Picture as a third list`() = runComposeUiTest {
        val s = state(versions = listOf(VideoVersion("v1", "Version 1", current = true), VideoVersion("v2", "Version 2")))
        setContent { s.drawn({ 0 }, lit = { CALM_LIST_PICTURE })() }
        onNodeWithText("Picture").assertExists()
        onNodeWithTag(calmListTag(CALM_LIST_PICTURE, 0)).assertExists()
        onNodeWithTag(calmListTag(CALM_LIST_PICTURE, 1)).assertExists()
        onNodeWithText("Version 2").assertExists()
    }

    /** The face of the focused Subtitles row, one pixel in from its left edge, on a [surface]. */
    private fun androidx.compose.ui.test.ComposeUiTest.focusedFace(s: PlayerScreenState, surface: CalmSurface): androidx.compose.ui.graphics.Color {
        setContent { s.drawn({ 0 }, surface = surface)() }
        val pm = onNodeWithTag(calmListTag(CALM_LIST_SUBTITLES, 0)).captureToImage().toPixelMap()
        return pm[2, pm.height / 2]
    }

    @Test fun `DEB-10380 - on the phone the focused row is a lifted grey and never the theme's face`() = runComposeUiTest {
        val face = focusedFace(state(subsOn = -1), CalmSurface.PHONE)
        assertTrue(face.red < 0.6f && face.green < 0.6f && face.blue < 0.6f, "a touch draws no white face, got $face")
        assertTrue(face != androidx.compose.ui.graphics.Color.Transparent)
    }

    // DEB-11753 (FR-24) — the white face became the theme's colour; the sheet is aurora here (the player stays dark in every skin).
    @Test fun `DEB-10380 - the TV draws the focused row as the theme's focusRing face`() = runComposeUiTest {
        val face = focusedFace(state(subsOn = -1), CalmSurface.TV)
        val ring = dev.jellystructure.ravilo.ui.theme.AuroraColors.focusRing
        assertTrue(kotlin.math.abs(face.red - ring.red) + kotlin.math.abs(face.green - ring.green) + kotlin.math.abs(face.blue - ring.blue) < 0.03f, "the TV's focus is the theme's focusRing ($ring), got $face")
    }
}
