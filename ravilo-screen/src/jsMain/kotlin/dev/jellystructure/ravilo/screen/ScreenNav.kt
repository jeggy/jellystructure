package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/**
 * The same bar appears on every browsing route; there is no Discover or cast target. DEB-9860 (FR-65): [context] is the page the bar is
 * over, drawn `· {name}` after the tabs (Android TV's `PageContextLabel`); null on every page but a collection's.
 */
internal fun renderScreenNav(current: String, language: String, context: String? = null) {
    for (name in listOf("home", "movies", "series", "search")) {
        val item = document.getElementById("nav-$name") as HTMLElement
        item.textContent = t("nav.$name", language)
        item.classList.toggle("cur", current == name)
    }
    (document.getElementById("nav-profile") as HTMLElement).classList.toggle("cur", current == "profile")
    (document.getElementById("shell-context") as? HTMLElement)?.let { label ->
        label.textContent = if (context.isNullOrBlank()) "" else "\u00B7 $context"
        label.hidden = context.isNullOrBlank()
    }
    // DEB-6629 — the bar's last target is the viewer's face, not the word "Profile"; the word stays as its accessible name.
    val profile = ScreenProfileStore().let { store -> store.get(store.activeId()) }
    val avatar = document.getElementById("nav-profile") as HTMLElement
    avatar.setAttribute("aria-label", t("nav.profile", language))
    if (profile != null) drawProfileFace(avatar, profile)
    else { avatar.textContent = ""; avatar.removeAttribute("data-initial"); avatar.style.backgroundImage = "" }
}

internal fun isBackKey(event: KeyboardEvent): Boolean =
    event.key == "Backspace" || event.key == "Escape" || event.key == "Exit" ||
        event.key == "XF86Back" || event.key == "GoBack" || event.keyCode == 10009
