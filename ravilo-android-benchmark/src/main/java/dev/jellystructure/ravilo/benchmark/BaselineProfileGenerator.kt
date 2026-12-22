package dev.jellystructure.ravilo.benchmark

import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/**
 * R213 (FR-RV-R213-1, FR-RV-R213-3, as amended 2026-10-23) and it-feels-fast.md FR-6 (as amended 2026-12-21, DEB-9825) —
 * generates `ravilo-android/src/main/generated/baselineProfiles/baseline-prof.txt` and `startup-prof.txt` from the **TV**
 * activity, signed in. [generate] fails unless it reached Home, opened a film page **and** a series page with its episode
 * rail, started a play, and opened Search and typed into it; [startup] fails unless it reached Home.
 *
 * Run it with `./gradlew :ravilo-android:generateBaselineProfile -Pravilo.releaseAsDebugId` plus the three
 * instrumentation arguments below (README.md has the exact command) on a claimed `TV`-type device, API 33 or later.
 * The target package is whatever the build installed (`dev.jellystructure.ravilo.debug`): the plugin hands it to this
 * test as [ARG_TARGET_PACKAGE], so there is no package literal here.
 *
 * Nothing about the household is committed: the server address, user name and password arrive as instrumentation
 * arguments at run time and are used only if server setup or sign-in is on screen. The Search query is one letter.
 *
 * DEB-9879 — the journey is paced by the app, not by the test. The library resets the app's compiled code before every
 * pass, so on the lab's emulated TV a page takes seconds to come up, and a key answered a frame later on a real set is
 * answered half a second later there. `waitForIdle()` returns before that answer, and UiAutomation's node cache goes on
 * describing the page that was there before it. So every look at the screen is one fresh [read], every [press] waits
 * for focus to move before the next key is chosen, a page that has just come back is left to [settle] before it is
 * steered, and a step that finds its screen not ready hands back to its loop instead of failing on the spot. A failure
 * says what held focus and which tags were on screen, and leaves the screen in the log and in a picture ([abort]).
 */
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    /** When the last Back was sent ([back]). */
    private var lastBack = 0L

    /** The start-up profile: launch to a drawn Home and nothing after it, so the DEX layout leads with what a cold start loads. */
    @Test
    fun startup() {
        val run = Run.fromArguments()
        baselineProfileRule.collect(packageName = run.targetPackage, includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait(Intent().setClassName(packageName, TV_ACTIVITY))
            reachHome(device, run.server, run.user, run.password)
        }
    }

    @Test
    fun generate() {
        val run = Run.fromArguments()
        baselineProfileRule.collect(packageName = run.targetPackage) {
            pressHome()
            // The TV activity by explicit component: with no intent this launches the phone LAUNCHER activity.
            startActivityAndWait(Intent().setClassName(packageName, TV_ACTIVITY))
            reachHome(device, run.server, run.user, run.password)

            // Down through five rows, with the row scroll and focus detail run in the first two.
            stage("Home's rows")
            repeat(2) {
                press(device) { pressDPadDown() }
                repeat(TILES_PER_ROW) { press(device) { pressDPadRight() } }
                repeat(TILES_PER_ROW) { press(device) { pressDPadLeft() } }
            }
            repeat(3) { press(device) { pressDPadDown() } }
            // Back up to the hero.
            repeat(5) { press(device) { pressDPadUp() } }

            // A title page from a Home row, whichever kind the row holds: walked, played, and back out to Home.
            stage("a title page from Home")
            val played = mutableSetOf<String>()
            val fromHome = openTitlePage(device)
            walkTitlePage(device, fromHome)
            playAndReturn(device, fromHome, played)
            leavePage(device, fromHome)
            if (await(device, UI_WAIT_MS) { it.has(HOME_TAG) } == null) {
                abort(device, "Back from the title page opened from Home did not return to Home ($HOME_TAG)")
            }

            // Then one of each kind from its own tab, so the profile holds the film page and the series page whatever
            // Home's rows held. A kind already played is walked and not played again.
            stage("a film from the Movies tab")
            openTab(device, TAB_MOVIES, "Movies")
            openFilm(device)
            walkTitlePage(device, MOVIE_PLAY_TAG)
            playAndReturn(device, MOVIE_PLAY_TAG, played)
            leavePage(device, MOVIE_PLAY_TAG)

            stage("a series from the Series tab")
            openTab(device, TAB_SERIES, "Series")
            openSeries(device)
            walkTitlePage(device, SERIES_PLAY_TAG)
            playAndReturn(device, SERIES_PLAY_TAG, played)
            leavePage(device, SERIES_PLAY_TAG)

            stage("Search")
            search(device)
            backToHome(device, packageName)
            stage("done")
        }
    }

    /** The instrumentation arguments, read once per test. */
    private class Run(val targetPackage: String, val server: String?, val user: String?, val password: String?) {
        companion object {
            fun fromArguments(): Run {
                val args = InstrumentationRegistry.getArguments()
                val target = args.getString(ARG_TARGET_PACKAGE)
                    ?: throw AssertionError("No $ARG_TARGET_PACKAGE instrumentation argument: run through :ravilo-android:generateBaselineProfile.")
                return Run(target, args.getString(ARG_SERVER), args.getString(ARG_USER), args.getString(ARG_PASSWORD))
            }
        }
    }

    /** A node of the window as one [read] saw it: its test tag (the resource id), its text or description, whether it holds focus, and where it is. */
    private class Seen(val tag: String?, val text: String?, val focused: Boolean, val bounds: Rect, val depth: Int)

    /** One [read] of the window in front: the package it belongs to and every node a viewer could see, parents before children. */
    private class Tree(val pkg: String?, val nodes: List<Seen>, displayArea: Long) {
        /**
         * What holds focus. The view that hosts the app's own nodes reports focus whenever one of them has it, so a focused
         * node with a focused node inside it is left out, and so is an untagged one that covers the whole display. Empty
         * while nothing in the app holds focus: a page that has not handed focus out yet, or a window caught mid-change.
         */
        val focus: List<Seen> = nodes.filterIndexed { i, node ->
            node.focused &&
                (node.tag != null || node.bounds.width().toLong() * node.bounds.height() < displayArea) &&
                nodes.asSequence().drop(i + 1).takeWhile { it.depth > node.depth }.none { it.focused }
        }

        /** Changes whenever focus moves: the tag and the place of what holds it. */
        val mark: String = focus.joinToString { "${it.tag}@${it.bounds.toShortString()}" }

        /** Which of the bar's tabs holds focus, by its index. */
        val tab: Int? get() = focused(BAR_TAB)?.removePrefix(TAB_PREFIX)?.toIntOrNull()

        /**
         * Whether focus is on the top bar: on a tab, Search or the avatar by tag, or on one of the bar's untagged pills
         * (now playing, Apps), which sit between them in the tabs' own band.
         */
        val onBar: Boolean
            get() {
                if (tab != null || focusOn(BAR_SEARCH_TAG) || focusOn(BAR_AVATAR_TAG)) return true
                val band = nodes.firstOrNull { it.tag != null && BAR_TAB.matcher(it.tag).matches() }?.bounds ?: return false
                return focus.any { it.bounds.centerY() in band.top..band.bottom }
            }

        fun has(tag: String): Boolean = nodes.any { it.tag == tag }

        fun count(tags: Pattern): Int = nodes.count { it.tag != null && tags.matcher(it.tag).matches() }

        fun focusOn(tag: String): Boolean = focus.any { it.tag == tag }

        /** The tag of the focused node whose tag matches [tags]. */
        fun focused(tags: Pattern): String? = focus.firstNotNullOfOrNull { it.tag?.takeIf { tag -> tags.matcher(tag).matches() } }
    }

    /**
     * One look at the window in front, asked of the app and not of UiAutomation's node cache. The cache is what
     * `UiDevice.findObject` searches, and it is brought up to date by events the app sends some time after it has
     * changed: on the lab TV it went on showing the first tab focused through eight Rights, and a sign-in screen the
     * app had already left (DEB-9879). The cache is dropped first where the platform has a call for that (API 34);
     * below that every node is asked for again as the walk reaches it.
     *
     * A window that cannot be read (none active, or it changed under the walk) reads as an empty [Tree]: nothing is on
     * it and nothing holds focus, which every caller takes as "not yet".
     */
    private fun read(device: UiDevice): Tree {
        val displayArea = device.displayWidth.toLong() * device.displayHeight
        return try {
            // The flags UiDevice asks with: other flags would make the instrumentation hand out a new UiAutomation and drop the one UiDevice holds.
            val automation = InstrumentationRegistry.getInstrumentation().getUiAutomation(Configurator.getInstance().uiAutomationFlags)
            val dropped = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && automation.clearCache()
            val root = automation.rootInActiveWindow ?: return Tree(null, emptyList(), displayArea)
            val nodes = ArrayList<Seen>()
            collect(root, 0, !dropped, nodes)
            Tree(root.packageName?.toString(), nodes, displayArea)
        } catch (e: RuntimeException) {
            Log.w(LOG_TAG, "the window could not be read: $e")
            Tree(null, emptyList(), displayArea)
        }
    }

    /** [node] and what is under it, skipping what a viewer cannot see, as `By` selectors do. */
    private fun collect(node: AccessibilityNodeInfo, depth: Int, refresh: Boolean, into: MutableList<Seen>) {
        if (refresh && !node.refresh()) return
        if (!node.isVisibleToUser) return
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        into += Seen(node.viewIdResourceName, (node.text ?: node.contentDescription)?.toString(), node.isFocused, bounds, depth)
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, depth + 1, refresh, into) }
    }

    /** Reads the screen every [pollMs] until [seen] holds: that read, or null once [timeoutMs] is over. */
    private inline fun await(device: UiDevice, timeoutMs: Long, pollMs: Long = POLL_MS, seen: (Tree) -> Boolean): Tree? {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (true) {
            val tree = read(device)
            if (seen(tree)) return tree
            if (SystemClock.uptimeMillis() >= deadline) return null
            SystemClock.sleep(pollMs)
        }
    }

    /** Waits until [tag] is off the screen on two reads in a row; a window that reads empty mid-change proves nothing. */
    private fun awaitGone(device: UiDevice, tag: String, timeoutMs: Long): Boolean {
        var gone = 0
        return await(device, timeoutMs, KEY_POLL_MS) {
            if (it.nodes.isNotEmpty() && !it.has(tag)) ++gone >= 2 else { gone = 0; false }
        } != null
    }

    /** Waits for something in the app to hold focus: a screen hands focus out a few frames after it is drawn. Goes on either way. */
    private fun awaitFocus(device: UiDevice) {
        await(device, UI_WAIT_MS) { it.focus.isNotEmpty() }
    }

    /**
     * One key, then the app's answer to it: waits until focus is somewhere it was not, and returns whether it got
     * there within [waitMs]. A key at the end of a row moves nothing and costs the whole wait, which is what keeps the
     * next key from landing on a page that has not answered this one.
     */
    private inline fun press(device: UiDevice, waitMs: Long = KEY_WAIT_MS, key: UiDevice.() -> Unit): Boolean {
        val before = read(device).mark
        device.key()
        return await(device, waitMs, KEY_POLL_MS) { it.mark.isNotEmpty() && it.mark != before } != null
    }

    /**
     * Back, never within [BACK_GAP_MS] of the one before. The TV hears one press through two entrances and pairs them
     * for 1.5 s (`BackPressGate`): a second Back inside that window can be taken for the echo of the first and pop nothing.
     */
    private fun back(device: UiDevice) {
        SystemClock.sleep((lastBack + BACK_GAP_MS - SystemClock.uptimeMillis()).coerceAtLeast(0))
        press(device) { pressBack() }
        lastBack = SystemClock.uptimeMillis()
    }

    /**
     * Leaves a page that has just come (back) on screen until it has handed focus to something and left it there for
     * [SETTLE_QUIET_MS]. A grid restores focus to the tile a page was opened from, and Home to its row or its hero,
     * some frames after they are drawn; a key sent before that has nothing to move from, and one sent while it is
     * happening is undone by it. Goes on after [SETTLE_MAX_MS] either way, and says so in the log.
     */
    private fun settle(device: UiDevice, where: String) {
        val deadline = SystemClock.uptimeMillis() + SETTLE_MAX_MS
        var mark = ""
        var since = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() < deadline) {
            val now = read(device).mark
            if (now != mark) {
                mark = now
                since = SystemClock.uptimeMillis()
            } else if (now.isNotEmpty() && SystemClock.uptimeMillis() - since >= SETTLE_QUIET_MS) {
                return
            }
            SystemClock.sleep(KEY_POLL_MS)
        }
        Log.w(LOG_TAG, "$where: focus did not come to rest within ${SETTLE_MAX_MS / 1000}s (last on [$mark]); going on")
    }

    /**
     * Runs focus over a title page and leaves it on Play. A film page has nothing below Play, so its walk stays on the
     * action row: more Downs would find nothing and the Ups after them would leave the page for the top bar. A series
     * page has the season pills and the episode rail below, and [walkSeries] goes through them.
     */
    private fun walkTitlePage(device: UiDevice, play: String) {
        // Play holds focus on arrival, a few frames after the page is drawn: a Right sent before that goes nowhere, and the two Lefts after it would not end on Play.
        await(device, UI_WAIT_MS) { it.focusOn(play) }
        repeat(2) { press(device) { pressDPadRight() } }
        repeat(2) { press(device) { pressDPadLeft() } }
        if (play == SERIES_PLAY_TAG) {
            walkSeries(device)
        } else {
            press(device) { pressDPadDown() }
            press(device) { pressDPadUp() }
        }
        focusPlay(device, play)
    }

    /**
     * Down from Play is the season pills (or the rail, on a page that draws no pill row), focus on the season shown. On
     * the pills: Right, or Left where the season shown is the last, and OK only if what took focus is another season's
     * pill — the row ends in Shuffle on a TV, and OK there starts a play. Down from the pills is the episode rail: along
     * it and back, down to an episode's Watched toggle (never pressed) and up again. Up from the rail is Play. Fails if
     * the page drew no rail.
     */
    private fun walkSeries(device: UiDevice) {
        focusPlay(device, SERIES_PLAY_TAG)
        press(device) { pressDPadDown() }
        val from = focusedPill(device)
        if (from != null) {
            press(device) { pressDPadRight() }
            // Off the pills (Shuffle) or not moved (the last pill): one Left is back on the season shown, the next is the season before it.
            repeat(2) { if (focusedPill(device).let { it == null || it == from }) press(device) { pressDPadLeft() } }
            val to = focusedPill(device)
            if (to != null && to != from) {
                press(device) { pressDPadCenter() }
                SystemClock.sleep(STEP_SETTLE_MS)
                Log.i(LOG_TAG, "season change: $from to $to")
            } else {
                Log.i(LOG_TAG, "no season change: this series draws one season pill")
            }
            press(device) { pressDPadDown() }
        }
        if (await(device, UI_WAIT_MS) { it.has(SERIES_RAIL_TAG) } == null) {
            abort(device, "The series page drew no episode rail ($SERIES_RAIL_TAG)")
        }
        repeat(RAIL_STEPS) { press(device) { pressDPadRight() } }
        repeat(RAIL_STEPS) { press(device) { pressDPadLeft() } }
        press(device) { pressDPadDown() }
        press(device) { pressDPadUp() }
        repeat(4) {
            if (read(device).focusOn(SERIES_PLAY_TAG)) return
            press(device) { pressDPadUp() }
        }
    }

    /** Starts a play of a kind not played yet in this run and comes back to its page; a kind already played is left alone. */
    private fun playAndReturn(device: UiDevice, play: String, played: MutableSet<String>) {
        if (!played.add(play)) return
        startPlay(device, play)
        back(device)
        if (await(device, PAGE_WAIT_MS) { it.has(play) } == null) {
            abort(device, "Back from the player did not return to the title page ($play)")
        }
        awaitFocus(device)
    }

    /**
     * Back from the title page recognised by [play], until it is gone and the page under it has focus at rest again: the
     * tile it was opened from, or Home's hero. A Back that popped nothing is sent once more; fails if the page stays.
     */
    private fun leavePage(device: UiDevice, play: String) {
        back(device)
        if (!awaitGone(device, play, UI_WAIT_MS)) {
            Log.w(LOG_TAG, "Back did not leave the title page ($play) within ${UI_WAIT_MS / 1000}s: once more")
            back(device)
            if (!awaitGone(device, play, UI_WAIT_MS)) abort(device, "Two Backs did not leave the title page ($play)")
        }
        settle(device, "back from $play")
    }

    /**
     * Along the top bar to [tab] ([focusOnBar]), OK, and waits for the tab's grid to take focus from the bar (its first
     * cell does, once the first results compose). A grid that leaves focus on the bar is entered with two Downs: past
     * the facet chips to the tiles. Fails if focus is still on the bar after that.
     */
    private fun openTab(device: UiDevice, tab: Int, label: String) {
        focusOnBar(device, "The $label tab", "$TAB_PREFIX$tab", tab)
        press(device) { pressDPadCenter() }
        if (await(device, GRID_WAIT_MS) { it.focus.isNotEmpty() && !it.onBar } == null) {
            Log.w(LOG_TAG, "the $label tab's grid did not take focus within ${GRID_WAIT_MS / 1000}s: Down twice")
            repeat(2) { press(device, MOVE_WAIT_MS) { pressDPadDown() } }
        }
        settle(device, "the $label tab")
        val tree = read(device)
        if (tree.focus.isEmpty() || tree.onBar) abort(device, "OK on the $label tab ($TAB_PREFIX$tab) did not put focus in its grid")
    }

    /**
     * Puts focus on the bar item tagged [tag]: a tab (its index in [tab]) or Search (null). Up to the bar first
     * ([reachBar]); then one key at a time, each chosen from where focus is now and not sent until the last one has
     * moved it. Left of a tab is a lower tab; right of the tabs are the now-playing pill, Apps, Search and the avatar.
     * A page that takes focus back as it arrives (Home hands it to the hero) sends the walk up again. The item counts
     * as reached once it holds focus on two reads [HOLD_MS] apart. Fails after [BAR_KEYS] keys or [BAR_REACH_MS].
     */
    private fun focusOnBar(device: UiDevice, label: String, tag: String, tab: Int?) {
        val deadline = SystemClock.uptimeMillis() + BAR_REACH_MS
        var keys = 0
        var rightEnd = false
        while (keys < BAR_KEYS && SystemClock.uptimeMillis() < deadline) {
            val tree = read(device)
            if (tree.focusOn(tag)) {
                SystemClock.sleep(HOLD_MS)
                if (read(device).focusOn(tag)) return
                continue
            }
            if (!tree.onBar) {
                reachBar(device, label)
                continue
            }
            val at = tree.tab
            val right = when {
                tab != null -> at != null && at < tab
                at != null -> true
                tree.focusOn(BAR_AVATAR_TAG) -> false
                // On a pill between the tabs and Search: Search is to the right, unless a Right has already moved nothing.
                else -> !rightEnd
            }
            val moved = press(device, MOVE_WAIT_MS) { if (right) pressDPadRight() else pressDPadLeft() }
            if (!moved && right) rightEnd = true
            keys++
        }
        abort(device, "$label ($tag) did not take focus on the top bar after $keys keys along it")
    }

    /**
     * Up until focus is on the top bar: from a grid that is the facet chips first, from Home the hero, then the bar. An
     * Up waits for focus to move before the next one is sent, so a page that is still handing focus out is not run
     * through [BAR_REACH_MS] worth of Ups it never heard. Fails, saying where focus was left, when the time is up.
     */
    private fun reachBar(device: UiDevice, goal: String) {
        val deadline = SystemClock.uptimeMillis() + BAR_REACH_MS
        var ups = 0
        while (SystemClock.uptimeMillis() < deadline) {
            if (read(device).onBar) return
            press(device, MOVE_WAIT_MS) { pressDPadUp() }
            ups++
        }
        abort(device, "On the way to ${goal.replaceFirstChar { it.lowercase() }}: $ups Ups in ${BAR_REACH_MS / 1000}s never put focus on the top bar")
    }

    private fun focusedPill(device: UiDevice): String? = read(device).focused(SEASON_PILL)

    /**
     * OK on the focused tile of the Movies tab's grid, and the film page it opens. Fails if what opened is not one.
     */
    private fun openFilm(device: UiDevice) {
        press(device) { pressDPadCenter() }
        if (awaitPage(device, MOVIE_PLAY_TAG) == null) {
            abort(device, "OK on the Movies tab's first tile opened no film page ($MOVIE_PLAY_TAG)")
        }
    }

    /**
     * A series page from the Series tab, preferring one with more than one season so the walk can change season: up to
     * [MAX_TILES_TRIED] tiles along the first row are opened and the first that draws a second season pill is kept. A
     * series with no episode has no Play and is passed over. With no second season among them the last page that has a
     * Play is used and the run goes on without a season change; fails if none of them has a Play.
     */
    private fun openSeries(device: UiDevice) {
        var playable = -1
        var page: String? = null
        for (i in 0 until MAX_TILES_TRIED) {
            if (i > 0) {
                leave(device, page)
                press(device) { pressDPadRight() }
            }
            page = openSeriesTile(device, i)
            if (page != SERIES_PLAY_TAG) continue
            playable = i
            // Down from Play is the pill row, which brings it on screen where the hero fills it.
            await(device, UI_WAIT_MS) { it.focusOn(SERIES_PLAY_TAG) }
            press(device) { pressDPadDown() }
            val several = await(device, PILLS_WAIT_MS) { it.count(SEASON_PILL) > 1 } != null
            focusPlay(device, SERIES_PLAY_TAG)
            if (several) return
        }
        if (playable < 0) abort(device, "None of the first $MAX_TILES_TRIED series of the Series tab has an episode to play")
        if (page == SERIES_PLAY_TAG) return
        // The last tile had no episode: back along the row to the last one that did.
        leave(device, page)
        repeat(MAX_TILES_TRIED - 1 - playable) { press(device) { pressDPadLeft() } }
        if (openSeriesTile(device, playable) != SERIES_PLAY_TAG) {
            abort(device, "Tile ${playable + 1} of the Series tab had a Play and has none on a second visit")
        }
    }

    /** OK on the focused tile of the Series tab: the series page it opens, by its Play or by its no-episodes line. */
    private fun openSeriesTile(device: UiDevice, index: Int): String {
        press(device) { pressDPadCenter() }
        return awaitPage(device, SERIES_PLAY_TAG, SERIES_EMPTY_TAG)
            ?: abort(device, "OK on tile ${index + 1} of the Series tab opened no series page")
    }

    /** Back from the series page recognised by [page], and waits until it is gone and the tile it was opened from has focus again. */
    private fun leave(device: UiDevice, page: String?) {
        back(device)
        if (page != null) awaitGone(device, page, UI_WAIT_MS)
        settle(device, "back on the Series tab")
    }

    /** The first of [tags] to come on screen within [PAGE_WAIT_MS], or null. */
    private fun awaitPage(device: UiDevice, vararg tags: String): String? =
        await(device, PAGE_WAIT_MS) { tree -> tags.any(tree::has) }?.let { tree -> tags.first(tree::has) }

    /**
     * The bar's Search circle, OK, and the Search page: OK on the field makes it editable, the field takes one letter, and
     * the keyboard's Search (Enter) moves focus into the titles. Focus runs along the results and one of them is opened.
     * Fails if the field never came up or did not take the letter; what the results hold is the library's and is not asserted.
     */
    private fun search(device: UiDevice) {
        focusOnBar(device, "Search", BAR_SEARCH_TAG, null)
        press(device) { pressDPadCenter() }
        if (await(device, PAGE_WAIT_MS) { it.has(SEARCH_FIELD_TAG) } == null) {
            abort(device, "OK on the bar's Search did not open the Search page ($SEARCH_FIELD_TAG)")
        }
        SystemClock.sleep(STEP_SETTLE_MS)   // the page's suggestions load into the empty field's grid
        press(device) { pressDPadCenter() }
        type(device, SEARCH_FIELD_TAG, SEARCH_QUERY)
        SystemClock.sleep(STEP_SETTLE_MS)   // the debounce, the request and the results' first composition
        if (await(device, UI_WAIT_MS) { tree -> tree.nodes.any { it.tag == SEARCH_FIELD_TAG && it.text == SEARCH_QUERY } } == null) {
            abort(device, "The Search field did not take the query")
        }
        press(device) { pressEnter() }
        // With no title for the letter the keyboard's Search moves nothing; Down then leaves the field for the first group drawn.
        if (read(device).focusOn(SEARCH_FIELD_TAG)) press(device) { pressDPadDown() }
        repeat(3) { press(device) { pressDPadRight() } }
        repeat(3) { press(device) { pressDPadLeft() } }
        press(device) { pressDPadDown() }
        if (!read(device).focusOn(SEARCH_FIELD_TAG)) {
            press(device) { pressDPadCenter() }
            awaitTitlePage(device)
        }
    }

    /**
     * Back until Home is on screen, so the run ends where it began whatever the last OK opened. A grid's first Back goes
     * to its top and the next one leaves it, hence more Backs than pages. Never a Back on Home itself, which would leave
     * the app; a run that is not on Home after [HOME_BACKS] says so in the log and is not failed for it — the next launch
     * starts a new task.
     */
    private fun backToHome(device: UiDevice, pkg: String) {
        repeat(HOME_BACKS) {
            val tree = await(device, UI_WAIT_MS) { it.nodes.isNotEmpty() } ?: return
            if (tree.has(HOME_TAG) || tree.pkg != pkg) return
            back(device)
            await(device, UI_WAIT_MS) { it.has(HOME_TAG) }
        }
        if (!read(device).has(HOME_TAG)) Log.w(LOG_TAG, "the run did not end on Home${visible(read(device))}")
    }

    /**
     * What the app shows, for a failure message: which window is in front, what holds focus, every tag on screen and
     * the first [TEXTS_SHOWN] texts — enough to tell which screen a stuck run is on and where on it.
     */
    private fun visible(tree: Tree): String {
        val focus = tree.focus.map { it.tag ?: it.text?.take(TEXT_SHOWN) ?: "an untagged node at ${it.bounds.toShortString()}" }
        val tags = tree.nodes.mapNotNull { it.tag }.distinct()
        val text = tree.nodes.mapNotNull { node -> node.text?.takeIf { it.isNotBlank() }?.take(TEXT_SHOWN) }.distinct().take(TEXTS_SHOWN)
        return " (foreground package ${tree.pkg}, focus on $focus, tags on screen $tags, visible text $text)"
    }

    /**
     * Walks down from the hero one row at a time and opens the first tile that lands on a film or series page, found by
     * the page's Play tag. A row that opens something else (a channel, a collection) is left with Back and the walk goes
     * on, so the profile always holds a title page. Fails, naming the screen, if no row opens one.
     */
    private fun openTitlePage(device: UiDevice): String {
        repeat(MAX_ROWS_TRIED) {
            press(device) { pressDPadDown() }
            press(device) { pressDPadCenter() }
            val play = awaitTitlePage(device)
            if (play != null) return play
            // What opened is no title page: Back until Home is on screen again, and never while it is — that Back would leave the app.
            var backs = 0
            while (backs++ < 2 && await(device, UI_WAIT_MS) { it.has(HOME_TAG) } == null) back(device)
            settle(device, "back on Home")
        }
        abort(device, "No title page opened from the first $MAX_ROWS_TRIED rows (no $MOVIE_PLAY_TAG or $SERIES_PLAY_TAG on screen)")
    }

    private fun awaitTitlePage(device: UiDevice): String? = awaitPage(device, MOVIE_PLAY_TAG, SERIES_PLAY_TAG)

    /**
     * Play holds focus on arrival. If the walk moved it, one key at a time leads back, chosen from where focus is now:
     * Left from another button of the action row, Up from the season pills or the episode rail below it, Down from the
     * top bar above it. With Play scrolled off the screen it is above whatever holds focus, so Up — and Down once that
     * has reached the bar.
     */
    private fun focusPlay(device: UiDevice, play: String) {
        repeat(PLAY_KEYS) {
            val tree = read(device)
            if (tree.focusOn(play)) return
            val row = tree.nodes.firstOrNull { it.tag == play }?.bounds
            val at = tree.focus.firstOrNull()?.bounds?.centerY()
            press(device) {
                when {
                    tree.onBar -> pressDPadDown()
                    row == null || at == null || at > row.bottom -> pressDPadUp()
                    at < row.top -> pressDPadDown()
                    else -> pressDPadLeft()
                }
            }
        }
        if (!read(device).focusOn(play)) abort(device, "Play ($play) did not take focus on the title page")
    }

    /**
     * OK on Play. The player has no tag of its own, so it is reached when the title page is gone while the app is still
     * in front; it then plays for [PLAYER_RUN_MS] so its classes and the playback path are loaded before Back.
     */
    private fun startPlay(device: UiDevice, play: String) {
        press(device) { pressDPadCenter() }
        if (!awaitGone(device, play, PLAYER_OPEN_TIMEOUT_MS)) {
            abort(device, "Play was pressed but the title page ($play) never left the screen")
        }
        if (device.currentPackageName != InstrumentationRegistry.getArguments().getString(ARG_TARGET_PACKAGE)) {
            abort(device, "Play left the app")
        }
        SystemClock.sleep(PLAYER_RUN_MS)
    }

    private enum class Screen(val label: String) {
        HOME("Home"), SETUP("server setup"), CODE("the sign-in code screen"), LOGIN("sign-in"), PICKER("the profile picker"), OTHER("an unrecognised screen")
    }

    private fun screenOf(tree: Tree): Screen = when {
        tree.has(HOME_TAG) -> Screen.HOME
        tree.has(SETUP_ADDRESS_FIELD_TAG) || tree.has(SETUP_ADDRESS_TAG) -> Screen.SETUP
        tree.has(LOGIN_USERNAME_TAG) -> Screen.LOGIN
        tree.has(TV_SIGNIN_TAG) -> Screen.CODE
        tree.has(PICKER_TAG) -> Screen.PICKER
        else -> Screen.OTHER
    }

    /**
     * Drives whatever is between launch and Home — server setup, sign-in, the profile picker — then asserts Home.
     * Each step is driven at most twice, and after it the screen is given [STEP_WAIT_MS] to become another one (a slow
     * connect or sign-in must not be typed over); a step whose screen is not ready for it is not counted and is read
     * again. A run that is still not on Home after [HOME_TIMEOUT_MS] **fails**, naming the screen it is on, so no
     * profile is written from a short run.
     */
    private fun reachHome(device: UiDevice, server: String?, user: String?, password: String?) {
        val driven = mutableMapOf<Screen, Int>()
        val deadline = SystemClock.uptimeMillis() + HOME_TIMEOUT_MS
        var screen = Screen.OTHER
        var logged: Screen? = null
        while (SystemClock.uptimeMillis() < deadline) {
            val tree = read(device)
            screen = screenOf(tree)
            if (screen != logged) {
                stage("launch: on ${screen.label}")
                logged = screen
            }
            if (screen == Screen.HOME) {
                settle(device, "Home")
                return
            }
            val times = driven[screen] ?: 0
            val acted = times < 2 && when (screen) {
                Screen.SETUP -> setUpServer(device, need(device, ARG_SERVER, server))
                Screen.CODE -> openPasswordForm(device, tree)
                Screen.LOGIN -> signIn(device, need(device, ARG_USER, user), need(device, ARG_PASSWORD, password))
                Screen.PICKER -> {
                    // The first profile holds focus on arrival.
                    awaitFocus(device)
                    press(device) { pressDPadCenter() }
                    true
                }
                else -> false
            }
            if (acted) {
                driven[screen] = times + 1
                val was = screen
                await(device, STEP_WAIT_MS) { screenOf(it).let { now -> now != was && now != Screen.OTHER } }
            } else {
                SystemClock.sleep(POLL_MS)
            }
        }
        abort(device, "Home was not reached within ${HOME_TIMEOUT_MS / 1000}s: the app is on ${screen.label}")
    }

    private fun need(device: UiDevice, name: String, value: String?): String =
        value?.takeIf { it.isNotBlank() }
            ?: abort(device, "The app is on a screen that needs -Pandroid.testInstrumentationRunnerArguments.$name=…, and none was given")

    /**
     * Fails the run with [what], what the screen shows ([visible]) and the line every failure ends in. The same read
     * goes to the log under [LOG_TAG] node by node (`*` marks focus), and a screenshot and a window dump go to the
     * run's additional test output, which Gradle pulls beside the test results — the harness clears the device after
     * a run, so this is the only look at the screen a failed run leaves.
     */
    private fun abort(device: UiDevice, what: String): Nothing {
        val tree = read(device)
        val message = "$what${visible(tree)}. No profile is written from this run."
        Log.e(LOG_TAG, message)
        tree.nodes.filter { it.focused || it.tag != null || !it.text.isNullOrBlank() }.forEach {
            Log.e(LOG_TAG, "${"  ".repeat(it.depth.coerceAtMost(16))}${if (it.focused) "*" else "-"} ${it.tag ?: ""} ${it.bounds.toShortString()} ${it.text.orEmpty().take(TEXT_SHOWN)}")
        }
        keepPicture(device)
        throw AssertionError(message)
    }

    /** A screenshot and a window dump in the run's additional test output directory. Never the reason a run fails. */
    private fun keepPicture(device: UiDevice) {
        val dir = InstrumentationRegistry.getArguments().getString(ARG_OUTPUT_DIR)?.let(::File) ?: return
        val name = "generator-failure-${System.currentTimeMillis()}"
        try {
            dir.mkdirs()
            device.takeScreenshot(File(dir, "$name.png"))
            device.dumpWindowHierarchy(File(dir, "$name.xml"))
            Log.e(LOG_TAG, "the screen at the failure: $dir/$name.png and $name.xml")
        } catch (e: Exception) {
            Log.w(LOG_TAG, "no picture of the failure was kept: $e")
        }
    }

    private fun stage(name: String) {
        Log.i(LOG_TAG, name)
    }

    /** Sets the text of the field tagged [tag]; false if the field is not there to take it. */
    private fun type(device: UiDevice, tag: String, text: String): Boolean =
        try {
            val field = device.wait(Until.findObject(By.res(tag)), UI_WAIT_MS)
            field?.text = text
            field != null
        } catch (e: StaleObjectException) {
            false
        }

    /** OK on the focused address makes it editable; the field takes the text and Enter is the keyboard's Go. */
    private fun setUpServer(device: UiDevice, server: String): Boolean {
        awaitFocus(device)
        press(device) { pressDPadCenter() }
        type(device, SETUP_ADDRESS_FIELD_TAG, server)
        press(device) { pressEnter() }
        return true
    }

    /**
     * A TV opens sign-in on a code a viewer approves elsewhere; its "Sign in with a password instead" button leads to
     * the form. The button holds focus on arrival, so OK opens the form as it does for a viewer; it is tapped only if
     * focus is somewhere else. A code screen read without the button — not drawn yet, or the form opening over it — is
     * not a failure and not an attempt: false, and the launch loop reads the screen again.
     */
    private fun openPasswordForm(device: UiDevice, tree: Tree): Boolean {
        if (!tree.has(TV_SIGNIN_PASSWORD_TAG)) return false
        if (await(device, UI_WAIT_MS) { it.focusOn(TV_SIGNIN_PASSWORD_TAG) } != null) {
            press(device) { pressDPadCenter() }
            return true
        }
        return try {
            device.findObject(By.res(TV_SIGNIN_PASSWORD_TAG))?.click() != null
        } catch (e: StaleObjectException) {
            false
        }
    }

    /**
     * The user name field holds focus on arrival: OK to edit, type, Enter (Next) hands typing to the password, Enter
     * (Done) submits. A form that does not hand focus to the password is left as it is: the launch loop drives the
     * screen once more and the deadline decides.
     */
    private fun signIn(device: UiDevice, user: String, password: String): Boolean {
        // Opened over the code screen, the form is on screen a few frames before focus leaves the button that opened it.
        await(device, UI_WAIT_MS) { it.focusOn(LOGIN_USERNAME_TAG) } ?: awaitFocus(device)
        press(device) { pressDPadCenter() }
        type(device, LOGIN_USERNAME_TAG, user)
        press(device) { pressEnter() }
        if (await(device, UI_WAIT_MS) { it.focusOn(LOGIN_PASSWORD_TAG) } == null) {
            Log.w(LOG_TAG, "signing in: the password field did not take focus after the user name")
            return true
        }
        type(device, LOGIN_PASSWORD_TAG, password)
        press(device) { pressEnter() }
        return true
    }

    private companion object {
        /** Written by the baselineprofile plugin from the target variant's application id. */
        const val ARG_TARGET_PACKAGE = "androidx.benchmark.targetPackageName"
        const val ARG_SERVER = "ravilo.server"
        const val ARG_USER = "ravilo.user"
        const val ARG_PASSWORD = "ravilo.password"

        /** Written by the Android Gradle plugin: the directory on the device whose files it pulls when the run ends. */
        const val ARG_OUTPUT_DIR = "additionalTestOutputDir"

        /** The TV activity's class (the namespace, not the application id, which carries the `.debug` suffix). */
        const val TV_ACTIVITY = "dev.jellystructure.ravilo.android.MainActivity"

        // The tags the app exposes as resource ids (ServerSetupTags, LoginTags, HomeTags, ProfilePickerTags).
        const val SETUP_ADDRESS_TAG = "setup-address"
        const val SETUP_ADDRESS_FIELD_TAG = "setup-address-field"
        const val LOGIN_USERNAME_TAG = "login-username"
        const val LOGIN_PASSWORD_TAG = "login-password"
        const val TV_SIGNIN_TAG = "tv-signin"
        const val TV_SIGNIN_PASSWORD_TAG = "tv-signin-password"
        const val MOVIE_PLAY_TAG = "movie-play"
        const val SERIES_PLAY_TAG = "series-play"
        const val PICKER_TAG = "profile-picker"
        const val HOME_TAG = "home-loaded"

        // The top bar (appBarTabTag, APP_BAR_SEARCH_TAG, APP_BAR_AVATAR_TAG), the series page (SeriesDetailTags, SeasonPickerTags) and Search (SearchTags).
        const val TAB_PREFIX = "app-bar-tab-"
        val BAR_TAB: Pattern = Pattern.compile("app-bar-tab-\\d+")
        const val TAB_MOVIES = 1
        const val TAB_SERIES = 2
        const val BAR_SEARCH_TAG = "app-bar-search"
        const val BAR_AVATAR_TAG = "app-bar-avatar"
        val SEASON_PILL: Pattern = Pattern.compile("season-pill-\\d+")
        const val SERIES_RAIL_TAG = "series-rail"
        const val SERIES_EMPTY_TAG = "series-no-episodes"
        const val SEARCH_FIELD_TAG = "search-field"

        /** One letter: any library answers it, and it names nothing in one. */
        const val SEARCH_QUERY = "a"
        const val LOG_TAG = "RaviloProfile"

        const val TILES_PER_ROW = 8
        const val MAX_ROWS_TRIED = 6
        const val MAX_TILES_TRIED = 4
        const val RAIL_STEPS = 6
        const val BAR_KEYS = 24
        const val PLAY_KEYS = 8
        const val HOME_BACKS = 6
        const val TEXTS_SHOWN = 24
        const val TEXT_SHOWN = 60
        const val GRID_WAIT_MS = 10_000L
        const val PAGE_WAIT_MS = 10_000L
        const val PILLS_WAIT_MS = 2_000L
        const val PLAYER_OPEN_TIMEOUT_MS = 20_000L
        const val PLAYER_RUN_MS = 10_000L
        const val HOME_TIMEOUT_MS = 90_000L
        const val STEP_WAIT_MS = 15_000L
        const val BAR_REACH_MS = 30_000L
        const val SETTLE_MAX_MS = 8_000L
        const val SETTLE_QUIET_MS = 1_000L
        const val BACK_GAP_MS = 1_600L
        const val HOLD_MS = 400L
        const val KEY_WAIT_MS = 800L
        const val MOVE_WAIT_MS = 2_000L
        const val KEY_POLL_MS = 100L
        const val POLL_MS = 500L
        const val STEP_SETTLE_MS = 3_000L
        const val UI_WAIT_MS = 5_000L
    }
}
