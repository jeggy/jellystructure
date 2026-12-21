package dev.jellystructure.ravilo.benchmark

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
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
 */
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    /** The start-up profile: launch to a drawn Home and nothing after it, so the DEX layout leads with what a cold start loads. */
    @Test
    fun startup() {
        val run = Run.fromArguments()
        baselineProfileRule.collect(packageName = run.targetPackage, includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait(Intent().setClassName(packageName, TV_ACTIVITY))
            reachHome(device, packageName, run.server, run.user, run.password)
        }
    }

    @Test
    fun generate() {
        val run = Run.fromArguments()
        baselineProfileRule.collect(packageName = run.targetPackage) {
            pressHome()
            // The TV activity by explicit component: with no intent this launches the phone LAUNCHER activity.
            startActivityAndWait(Intent().setClassName(packageName, TV_ACTIVITY))
            reachHome(device, packageName, run.server, run.user, run.password)

            // Down through five rows, with the row scroll and focus detail run in the first two.
            repeat(2) {
                press(device) { pressDPadDown() }
                repeat(TILES_PER_ROW) { press(device) { pressDPadRight() } }
                repeat(TILES_PER_ROW) { press(device) { pressDPadLeft() } }
            }
            repeat(3) { press(device) { pressDPadDown() } }
            // Back up to the hero.
            repeat(5) { press(device) { pressDPadUp() } }

            // A title page from a Home row, whichever kind the row holds: walked, played, and back out to Home.
            val played = mutableSetOf<String>()
            val fromHome = openTitlePage(device)
            walkTitlePage(device, fromHome)
            playAndReturn(device, fromHome, played)
            press(device) { pressBack() }
            device.wait(Until.hasObject(By.res(HOME_TAG)), UI_WAIT_MS)

            // Then one of each kind from its own tab, so the profile holds the film page and the series page whatever
            // Home's rows held. A kind already played is walked and not played again.
            openTab(device, TAB_MOVIES, "Movies")
            openFilm(device)
            walkTitlePage(device, MOVIE_PLAY_TAG)
            playAndReturn(device, MOVIE_PLAY_TAG, played)
            press(device) { pressBack() }

            openTab(device, TAB_SERIES, "Series")
            openSeries(device)
            walkTitlePage(device, SERIES_PLAY_TAG)
            playAndReturn(device, SERIES_PLAY_TAG, played)
            press(device) { pressBack() }

            search(device)
            backToHome(device, packageName)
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

    /**
     * Runs focus over a title page and leaves it on Play. A film page has nothing below Play, so its walk stays on the
     * action row: more Downs would find nothing and the Ups after them would leave the page for the top bar. A series
     * page has the season pills and the episode rail below, and [walkSeries] goes through them.
     */
    private fun walkTitlePage(device: UiDevice, play: String) {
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
                device.waitForIdle()
                Log.i(LOG_TAG, "season change: $from to $to")
            } else {
                Log.i(LOG_TAG, "no season change: this series draws one season pill")
            }
            press(device) { pressDPadDown() }
        }
        if (!device.wait(Until.hasObject(By.res(SERIES_RAIL_TAG)), UI_WAIT_MS)) {
            abort("The series page drew no episode rail ($SERIES_RAIL_TAG)${visible(device)}. No profile is written from this run.")
        }
        repeat(RAIL_STEPS) { press(device) { pressDPadRight() } }
        repeat(RAIL_STEPS) { press(device) { pressDPadLeft() } }
        press(device) { pressDPadDown() }
        press(device) { pressDPadUp() }
        repeat(4) {
            if (device.hasObject(By.res(SERIES_PLAY_TAG).focused(true))) return
            press(device) { pressDPadUp() }
        }
    }

    /** Starts a play of a kind not played yet in this run and comes back to its page; a kind already played is left alone. */
    private fun playAndReturn(device: UiDevice, play: String, played: MutableSet<String>) {
        if (!played.add(play)) return
        startPlay(device, play)
        press(device) { pressBack() }
        if (!device.wait(Until.hasObject(By.res(play)), UI_WAIT_MS)) {
            abort("Back from the player did not return to the title page ($play)${visible(device)}. No profile is written from this run.")
        }
    }

    /**
     * Up to the top bar, along it to [tab], OK, and waits for the tab's grid to take focus from the bar (its first cell
     * does, once the first results compose). A grid that leaves focus on the bar is entered with two Downs: past the
     * facet chips to the tiles.
     */
    private fun openTab(device: UiDevice, tab: Int, label: String) {
        reachBar(device, label)
        var steps = 0
        while (steps++ < BAR_STEPS) {
            val at = focusedTab(device)
            if (at == tab) break
            // Right of the tabs are the bar's pills, Search and the avatar: from there (no tab focused) the tabs are to the left.
            press(device) { if (at != null && at < tab) pressDPadRight() else pressDPadLeft() }
        }
        if (focusedTab(device) != tab) abort("The $label tab ($TAB_PREFIX$tab) did not take focus on the top bar${visible(device)}. No profile is written from this run.")
        press(device) { pressDPadCenter() }
        val deadline = SystemClock.uptimeMillis() + GRID_WAIT_MS
        while (SystemClock.uptimeMillis() < deadline && focusedTab(device) != null) SystemClock.sleep(POLL_MS)
        SystemClock.sleep(STEP_SETTLE_MS)
        device.waitForIdle()
        if (focusedTab(device) != null) repeat(2) { press(device) { pressDPadDown() } }
    }

    /** Up until one of the bar's tabs holds focus: from a grid or a row that is the facet chips or the hero first, then the bar. */
    private fun reachBar(device: UiDevice, goal: String) {
        repeat(BAR_REACH_STEPS) {
            if (focusedTab(device) != null) return
            press(device) { pressDPadUp() }
        }
        if (focusedTab(device) == null) abort("On the way to $goal: Up never reached a tab on the top bar${visible(device)}. No profile is written from this run.")
    }

    private fun focusedPill(device: UiDevice): String? = device.findObject(By.res(SEASON_PILL).focused(true))?.resourceName

    private fun focusedTab(device: UiDevice): Int? =
        device.findObject(By.res(BAR_TAB).focused(true))?.resourceName?.removePrefix(TAB_PREFIX)?.toIntOrNull()

    /**
     * OK on the focused tile of the Movies tab's grid, and the film page it opens. Fails if what opened is not one.
     */
    private fun openFilm(device: UiDevice) {
        press(device) { pressDPadCenter() }
        if (awaitPage(device, MOVIE_PLAY_TAG) == null) {
            abort("OK on the Movies tab's first tile opened no film page ($MOVIE_PLAY_TAG)${visible(device)}. No profile is written from this run.")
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
            press(device) { pressDPadDown() }
            val seasons = device.findObjects(By.res(SEASON_PILL)).size
            focusPlay(device, SERIES_PLAY_TAG)
            if (seasons > 1) return
        }
        if (playable < 0) abort("None of the first $MAX_TILES_TRIED series of the Series tab has an episode to play${visible(device)}. No profile is written from this run.")
        if (page == SERIES_PLAY_TAG) return
        // The last tile had no episode: back along the row to the last one that did.
        leave(device, page)
        repeat(MAX_TILES_TRIED - 1 - playable) { press(device) { pressDPadLeft() } }
        if (openSeriesTile(device, playable) != SERIES_PLAY_TAG) {
            abort("Tile ${playable + 1} of the Series tab had a Play and has none on a second visit${visible(device)}. No profile is written from this run.")
        }
    }

    /** OK on the focused tile of the Series tab: the series page it opens, by its Play or by its no-episodes line. */
    private fun openSeriesTile(device: UiDevice, index: Int): String {
        press(device) { pressDPadCenter() }
        return awaitPage(device, SERIES_PLAY_TAG, SERIES_EMPTY_TAG)
            ?: abort("OK on tile ${index + 1} of the Series tab opened no series page${visible(device)}. No profile is written from this run.")
    }

    /** Back from the series page recognised by [page], and waits until it is gone: the tile it was opened from has focus again. */
    private fun leave(device: UiDevice, page: String?) {
        press(device) { pressBack() }
        if (page != null) device.wait(Until.gone(By.res(page)), UI_WAIT_MS)
        device.waitForIdle()
    }

    /** The first of [tags] to come on screen within [TITLE_PAGE_WAIT_MS], or null. */
    private fun awaitPage(device: UiDevice, vararg tags: String): String? {
        val deadline = SystemClock.uptimeMillis() + TITLE_PAGE_WAIT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            tags.firstOrNull { device.hasObject(By.res(it)) }?.let { return it }
            SystemClock.sleep(POLL_MS)
        }
        return null
    }

    /**
     * The bar's Search circle, OK, and the Search page: OK on the field makes it editable, the field takes one letter, and
     * the keyboard's Search (Enter) moves focus into the titles. Focus runs along the results and one of them is opened.
     * Fails if the field never came up or did not take the letter; what the results hold is the library's and is not asserted.
     */
    private fun search(device: UiDevice) {
        reachBar(device, "Search")
        var steps = 0
        while (steps++ < BAR_STEPS && !device.hasObject(By.res(BAR_SEARCH_TAG).focused(true))) press(device) { pressDPadRight() }
        if (!device.hasObject(By.res(BAR_SEARCH_TAG).focused(true))) {
            abort("Search ($BAR_SEARCH_TAG) did not take focus on the top bar${visible(device)}. No profile is written from this run.")
        }
        press(device) { pressDPadCenter() }
        if (!device.wait(Until.hasObject(By.res(SEARCH_FIELD_TAG)), UI_WAIT_MS)) {
            abort("OK on the bar's Search did not open the Search page ($SEARCH_FIELD_TAG)${visible(device)}. No profile is written from this run.")
        }
        SystemClock.sleep(STEP_SETTLE_MS)   // the page's suggestions load into the empty field's grid
        press(device) { pressDPadCenter() }
        val field = device.wait(Until.findObject(By.res(SEARCH_FIELD_TAG)), UI_WAIT_MS)
        field?.text = SEARCH_QUERY
        SystemClock.sleep(STEP_SETTLE_MS)   // the debounce, the request and the results' first composition
        device.waitForIdle()
        if (device.findObject(By.res(SEARCH_FIELD_TAG))?.text != SEARCH_QUERY) {
            abort("The Search field did not take the query${visible(device)}. No profile is written from this run.")
        }
        press(device) { pressEnter() }
        // With no title for the letter the keyboard's Search moves nothing; Down then leaves the field for the first group drawn.
        if (device.hasObject(By.res(SEARCH_FIELD_TAG).focused(true))) press(device) { pressDPadDown() }
        repeat(3) { press(device) { pressDPadRight() } }
        repeat(3) { press(device) { pressDPadLeft() } }
        press(device) { pressDPadDown() }
        if (!device.hasObject(By.res(SEARCH_FIELD_TAG).focused(true))) {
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
            if (device.hasObject(By.res(HOME_TAG)) || device.currentPackageName != pkg) return
            press(device) { pressBack() }
            device.wait(Until.hasObject(By.res(HOME_TAG)), UI_WAIT_MS)
        }
        if (!device.hasObject(By.res(HOME_TAG))) Log.w(LOG_TAG, "the run did not end on Home${visible(device)}")
    }

    /** What the app shows, for a failure message: enough to tell which screen a stuck run is on. */
    private fun visible(device: UiDevice): String {
        val text = device.findObjects(By.pkg(device.currentPackageName)).mapNotNull { it.text ?: it.contentDescription }.distinct().take(8)
        return " (foreground package ${device.currentPackageName}, visible text $text)"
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
            if (!device.hasObject(By.res(HOME_TAG))) {
                press(device) { pressBack() }
                device.wait(Until.hasObject(By.res(HOME_TAG)), UI_WAIT_MS)
            }
        }
        abort("No title page opened from the first $MAX_ROWS_TRIED rows (no $MOVIE_PLAY_TAG or $SERIES_PLAY_TAG on screen). No profile is written from this run.")
    }

    private fun awaitTitlePage(device: UiDevice): String? = awaitPage(device, MOVIE_PLAY_TAG, SERIES_PLAY_TAG)

    /**
     * Play holds focus on arrival. If the walk moved it, Down then Up alternate until it is back: Down returns from the top
     * bar (which Up cannot leave), Up returns from an episode rail below the action row.
     */
    private fun focusPlay(device: UiDevice, play: String) {
        repeat(6) { i ->
            if (device.hasObject(By.res(play).focused(true))) return
            press(device) { if (i % 2 == 0) pressDPadDown() else pressDPadUp() }
        }
        if (!device.hasObject(By.res(play).focused(true))) abort("Play ($play) did not take focus on the title page. No profile is written from this run.")
    }

    /**
     * OK on Play. The player has no tag of its own, so it is reached when the title page is gone while the app is still
     * in front; it then plays for [PLAYER_RUN_MS] so its classes and the playback path are loaded before Back.
     */
    private fun startPlay(device: UiDevice, play: String) {
        press(device) { pressDPadCenter() }
        if (!device.wait(Until.gone(By.res(play)), PLAYER_OPEN_TIMEOUT_MS)) {
            abort("Play was pressed but the title page ($play) never left the screen. No profile is written from this run.")
        }
        if (device.currentPackageName != InstrumentationRegistry.getArguments().getString(ARG_TARGET_PACKAGE)) {
            abort("Play left the app (foreground package ${device.currentPackageName}). No profile is written from this run.")
        }
        SystemClock.sleep(PLAYER_RUN_MS)
        device.waitForIdle()
    }

    private enum class Screen(val label: String) {
        HOME("Home"), SETUP("server setup"), CODE("the sign-in code screen"), LOGIN("sign-in"), PICKER("the profile picker"), OTHER("an unrecognised screen")
    }

    private fun screenOf(device: UiDevice): Screen = when {
        device.hasObject(By.res(HOME_TAG)) -> Screen.HOME
        device.hasObject(By.res(SETUP_ADDRESS_FIELD_TAG)) || device.hasObject(By.res(SETUP_ADDRESS_TAG)) -> Screen.SETUP
        device.hasObject(By.res(LOGIN_USERNAME_TAG)) -> Screen.LOGIN
        device.hasObject(By.res(TV_SIGNIN_TAG)) -> Screen.CODE
        device.hasObject(By.res(PICKER_TAG)) -> Screen.PICKER
        else -> Screen.OTHER
    }

    /**
     * Drives whatever is between launch and Home — server setup, sign-in, the profile picker — then asserts Home.
     * Each step runs at most twice; a run that is still not on Home after [HOME_TIMEOUT_MS] **fails**, naming the screen
     * it is on, so no profile is written from a short run.
     */
    private fun reachHome(device: UiDevice, pkg: String, server: String?, user: String?, password: String?) {
        val attempts = mutableMapOf<Screen, Int>()
        val deadline = SystemClock.uptimeMillis() + HOME_TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            val screen = screenOf(device)
            when (screen) {
                Screen.HOME -> {
                    device.waitForIdle()
                    return
                }
                Screen.OTHER -> SystemClock.sleep(POLL_MS)
                else -> {
                    // Each step is driven at most twice; after that the screen is left to finish (a slow sign-in
                    // must not be typed over) and the deadline decides.
                    val n = (attempts[screen] ?: 0) + 1
                    attempts[screen] = n
                    if (n <= 2) {
                        when (screen) {
                            Screen.SETUP -> setUpServer(device, need(ARG_SERVER, server))
                            Screen.CODE -> openPasswordForm(device)
                            Screen.LOGIN -> signIn(device, need(ARG_USER, user), need(ARG_PASSWORD, password))
                            Screen.PICKER -> press(device) { pressDPadCenter() }   // the first profile holds focus on arrival
                            else -> Unit
                        }
                    }
                    SystemClock.sleep(STEP_SETTLE_MS)
                }
            }
        }
        failOn(device, pkg, screenOf(device))
    }

    private fun need(name: String, value: String?): String =
        value?.takeIf { it.isNotBlank() }
            ?: abort("The app is on a screen that needs -Pandroid.testInstrumentationRunnerArguments.$name=…, and none was given.")

    private fun failOn(device: UiDevice, pkg: String, screen: Screen): Nothing {
        val visible = device.findObjects(By.pkg(pkg)).mapNotNull { it.text ?: it.contentDescription }.distinct().take(8)
        abort(
            "Home was not reached within ${HOME_TIMEOUT_MS / 1000}s: the app is on ${screen.label}" +
                " (foreground package ${device.currentPackageName}, visible text $visible). No profile is written from this run.",
        )
    }

    /** JUnit's `fail()` returns Unit; this one ends the expression, so `?: abort(…)` types. */
    private fun abort(message: String): Nothing = throw AssertionError(message)

    /** OK on the focused address makes it editable; the field takes the text and Enter is the keyboard's Go. */
    private fun setUpServer(device: UiDevice, server: String) {
        press(device) { pressDPadCenter() }
        device.wait(Until.findObject(By.res(SETUP_ADDRESS_FIELD_TAG)), UI_WAIT_MS)?.text = server
        press(device) { pressEnter() }
    }

    /** A TV opens sign-in on a code a viewer approves elsewhere; its "Sign in with a password instead" button leads to the form. */
    private fun openPasswordForm(device: UiDevice) {
        val button = device.wait(Until.findObject(By.res(TV_SIGNIN_PASSWORD_TAG)), UI_WAIT_MS)
            ?: abort("The sign-in code screen is up but its password button ($TV_SIGNIN_PASSWORD_TAG) is not.")
        button.click()
    }

    /** The user name field holds focus on arrival: OK to edit, type, Enter (Next) hands typing to the password, Enter (Done) submits. */
    private fun signIn(device: UiDevice, user: String, password: String) {
        press(device) { pressDPadCenter() }
        device.wait(Until.findObject(By.res(LOGIN_USERNAME_TAG)), UI_WAIT_MS)?.text = user
        press(device) { pressEnter() }
        val field = device.wait(Until.findObject(By.res(LOGIN_PASSWORD_TAG).focused(true)), UI_WAIT_MS)
            ?: abort("Signing in: the password field never took focus after the user name.")
        field.text = password
        press(device) { pressEnter() }
    }

    private inline fun press(device: UiDevice, key: UiDevice.() -> Unit) {
        device.key()
        device.waitForIdle()
    }

    private companion object {
        /** Written by the baselineprofile plugin from the target variant's application id. */
        const val ARG_TARGET_PACKAGE = "androidx.benchmark.targetPackageName"
        const val ARG_SERVER = "ravilo.server"
        const val ARG_USER = "ravilo.user"
        const val ARG_PASSWORD = "ravilo.password"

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

        // The top bar (appBarTabTag, APP_BAR_SEARCH_TAG), the series page (SeriesDetailTags, SeasonPickerTags) and Search (SearchTags).
        const val TAB_PREFIX = "app-bar-tab-"
        val BAR_TAB: Pattern = Pattern.compile("app-bar-tab-\\d+")
        const val TAB_MOVIES = 1
        const val TAB_SERIES = 2
        const val BAR_SEARCH_TAG = "app-bar-search"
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
        const val BAR_STEPS = 8
        const val BAR_REACH_STEPS = 12
        const val HOME_BACKS = 6
        const val GRID_WAIT_MS = 10_000L
        const val TITLE_PAGE_WAIT_MS = 5_000L
        const val PLAYER_OPEN_TIMEOUT_MS = 20_000L
        const val PLAYER_RUN_MS = 10_000L
        const val HOME_TIMEOUT_MS = 90_000L
        const val POLL_MS = 500L
        const val STEP_SETTLE_MS = 3_000L
        const val UI_WAIT_MS = 5_000L
    }
}
