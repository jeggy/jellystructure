package dev.jellystructure

import dev.jellystructure.api.AuthApi
import dev.jellystructure.api.UserProfile
import dev.jellystructure.ui.askLeaveSettings
import dev.jellystructure.ui.installDelegatedActions
import dev.jellystructure.ui.leaveSettingsPage
import dev.jellystructure.ui.settingsHasUnsaved
import dev.jellystructure.ui.settingsRoute
import dev.jellystructure.ui.showTab
import dev.jellystructure.ui.leaveAiPage
import dev.jellystructure.ui.renderAudioVersions
import dev.jellystructure.ui.renderArtworkMissing
import dev.jellystructure.ui.renderJellyfinCollections
import dev.jellystructure.ui.renderActivity
import dev.jellystructure.ui.renderAiPage
import dev.jellystructure.ui.renderDashboard
import dev.jellystructure.ui.renderLibrary
import dev.jellystructure.ui.renderLogin
import dev.jellystructure.ui.renderBulkReorderWizard
import dev.jellystructure.ui.renderMediaDetail
import dev.jellystructure.ui.renderMusicAlbum
import dev.jellystructure.ui.renderMusicArtist
import dev.jellystructure.ui.renderAudiobookAuthor
import dev.jellystructure.ui.renderAudiobookPage
import dev.jellystructure.ui.renderMetadata
import dev.jellystructure.ui.renderSegments
import dev.jellystructure.ui.renderSetup
import dev.jellystructure.ui.renderLiveTv
import dev.jellystructure.ui.renderRaviloConfig
import dev.jellystructure.ui.renderRaviloUsers
import dev.jellystructure.ui.renderSamsungTvRequests
import dev.jellystructure.ui.renderSettings
import dev.jellystructure.ui.renderShell
import dev.jellystructure.ui.renderSubtitles
import dev.jellystructure.ui.renderSuggestionsRoute
import dev.jellystructure.ui.updateActiveNav
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

fun main() {
    installDelegatedActions()
    val scope = MainScope()
    scope.launch {
        App.start()
    }
}

object App {
    private val scope = MainScope()

    // Phase 163 — /segments is a fullscreen, chrome-less route (same technique as Login/Setup: it
    // replaces document.body wholesale, tearing down the sidebar/topbar). shellMounted tracks whether
    // the shell currently exists so handleRoute() knows to rebuild it before dispatching into
    // #page-content again once the user navigates away.
    private var shellMounted = false
    private var currentUser: UserProfile? = null

    suspend fun start() {
        if (AuthApi.isSetupNeeded()) {
            renderSetup { start() }
            return
        }

        val user = AuthApi.me()
        if (user == null) {
            renderLogin { start() }
            return
        }
        currentUser = user
        AuthApi.releaseSso()   // DEB-6523 (FR-8) — signed in: the next fresh load of the sign-in page may start single sign-on by itself

        renderShell(user)
        shellMounted = true
        Router.init { _ -> handleRoute() }
        if (window.location.hash.isEmpty()) {
            Router.navigate("/dashboard")
        } else {
            handleRoute()
        }
    }

    fun navigate(route: String) {
        Router.navigate(route)
    }

    /** DEB-1253 (FR-4) — lands on the live home of an old address: rewrites the URL with replaceState (so Back never bounces) and routes again. */
    fun redirect(route: String) {
        Router.replaceRoute(route)
        handleRoute()
    }

    /** The route last drawn, so a leave can tell where it is leaving from (DEB-8240, FR-5). */
    private var shownRoute = ""

    private fun handleRoute() {
        val path = Router.currentPath()
        val query = Router.currentQuery()
        // DEB-8240 (FR-5) — Settings with edits that were never sent is not left without asking, whichever way the admin goes (a link, the
        // palette, Back). The URL goes back to Settings first, then the dialog asks; *Leave without saving* takes the way they chose.
        if (shownRoute.substringBefore('?') == "/settings" && settingsHasUnsaved()) {
            if (path != "/settings") {
                val target = Router.current()
                Router.replaceRoute(settingsRoute())
                askLeaveSettings { navigate(target) }
            } else {
                showTab(query["tab"])   // a ?tab= link to this very page: drawing it again would throw the edits away
            }
            return
        }
        shownRoute = Router.current()
        if (path != "/settings") leaveSettingsPage()
        if (path != "/ai") leaveAiPage()
        if (path == "/segments") {
            shellMounted = false
            renderSegments(scope, query)
            return
        }
        if (!shellMounted) {
            currentUser?.let { renderShell(it) }
            shellMounted = true
        }
        val container = document.getElementById("page-content") ?: return
        // Phase 278 — an album or artist page belongs to the Library in the sidebar.
        updateActiveNav(if (path.startsWith("/album/") || path.startsWith("/artist/") || path.startsWith("/audiobook/") || path.startsWith("/audiobook-author/") || path.startsWith("/jellyfin-collections") || path.startsWith("/audio-versions") || path.startsWith("/artwork-missing")) "/library" else Router.current())
        when {
            path == "/" || path.isEmpty() || path == "/dashboard" -> renderDashboard(container, scope)
            path.startsWith("/library") -> renderLibrary(container, scope, query)
            path.startsWith("/jellyfin-collections") -> renderJellyfinCollections(container, scope, query)   // DEB-4075 (DEB-4032, FR-6)
            path == "/audio-versions" -> renderAudioVersions(container, scope)   // DEB-10766 (DEB-10754, FR-6)
            path == "/artwork-missing" -> renderArtworkMissing(container, scope)   // DEB-10850 (DEB-10826, FR-12)
            path.startsWith("/media/") && path.contains("/bulk-reorder") -> {
                val id = path.removePrefix("/media/").substringBefore('/')
                if (id.isNotEmpty()) renderBulkReorderWizard(container, scope, id)
                else renderLibrary(container, scope, query)
            }
            path.startsWith("/media/") -> {
                val id = path.removePrefix("/media/").substringBefore('?')
                if (id.isNotEmpty()) renderMediaDetail(container, scope, id, query["tab"])
                else renderLibrary(container, scope, query)
            }
            // Phase 278 — music's own pages (not MediaKinds, so not /media/).
            path.startsWith("/album/") -> renderMusicAlbum(container, scope, path.removePrefix("/album/").substringBefore('/'), query)
            path.startsWith("/artist/") -> renderMusicArtist(container, scope, path.removePrefix("/artist/").substringBefore('/'), query)
            // Phase 281 — an audiobook and its author (the folder is the book; ids may carry `:` and `~`).
            path.startsWith("/audiobook/") -> renderAudiobookPage(container, scope, dev.jellystructure.decodeURIComponent(path.removePrefix("/audiobook/").substringBefore('/')), query)
            path.startsWith("/audiobook-author/") -> renderAudiobookAuthor(container, scope, dev.jellystructure.decodeURIComponent(path.removePrefix("/audiobook-author/").substringBefore('/')), query)
            path == "/activity" -> renderActivity(container, scope, query)
            path.startsWith("/suggestions") -> renderSuggestionsRoute(container, scope, query)  // Phase 274; DEB-1253 (FR-4) asks which home first
            path == "/ai" -> renderAiPage(container, scope, query)  // DEB-1253
            path == "/subtitles" -> renderSubtitles(container, scope, query)  // Phase 302: ?fit=<group>
            path.startsWith("/samsung-tv-requests") -> renderSamsungTvRequests(container, scope)
            path.startsWith("/ravilo-users") -> renderRaviloUsers(container, scope)
            path.startsWith("/ravilo") -> renderRaviloConfig(container, scope)
            path.startsWith("/livetv") -> renderLiveTv(container, scope)
            path == "/settings" -> renderSettings(container, scope, query)
            path.startsWith("/metadata") -> renderMetadata(container, scope, query["tab"] ?: "studios")
            else -> renderDashboard(container, scope)
        }
    }
}
