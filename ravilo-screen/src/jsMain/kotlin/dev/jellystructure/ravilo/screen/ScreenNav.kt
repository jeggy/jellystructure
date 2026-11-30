package dev.jellystructure.ravilo.screen

import dev.jellystructure.ravilo.i18n.t
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.KeyboardEvent

/** The same bar appears on every browsing route; there is no Discover or cast target. */
internal fun renderScreenNav(current: String, language: String) {
    for (name in listOf("home", "movies", "series", "search")) {
        val item = document.getElementById("nav-$name") as HTMLElement
        item.textContent = t("nav.$name", language)
        item.classList.toggle("cur", current == name)
    }
    (document.getElementById("nav-profile") as HTMLElement).classList.toggle("cur", current == "profile")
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
