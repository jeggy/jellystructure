package dev.jellystructure.ui

import dev.jellystructure.api.RaviloApi
import dev.jellystructure.api.RaviloInvite
import dev.jellystructure.copyToClipboard
import dev.jellystructure.shared.qr.QrEncoder
import dev.jellystructure.shared.qr.QrSvg
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

// DEB-5850 (FR-2) — Users & devices ▸ Invite a viewer: the link for this server, a QR of it, and what to type on a TV. Drawn by round DEB-5861,
// option A1 (the link and Copy first, the QR under it). Every value comes from `GET /api/tv/admin/invite`; nothing here assembles a link.

private const val INV_ID = "inv-sheet"
private const val INV_COPIED_MS = 2_000

private const val IC_LINK = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M10 13a5 5 0 0 0 7.07 0l2.12-2.12a5 5 0 0 0-7.07-7.07L10.5 5.5"/><path d="M14 11a5 5 0 0 0-7.07 0L4.8 13.1a5 5 0 0 0 7.07 7.07L13.5 18.5"/></svg>"""
private const val IC_COPY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="9" y="9" width="12" height="12" rx="2"/><path d="M15 5.5A2.5 2.5 0 0 0 12.5 3H5.5A2.5 2.5 0 0 0 3 5.5v7A2.5 2.5 0 0 0 5.5 15"/></svg>"""
private const val IC_TICK = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M4.5 12.5 9.5 17.5 19.5 6.5"/></svg>"""
private const val IC_TV = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="2.5" y="4" width="19" height="13" rx="2"/><path d="M8 20.5h8"/></svg>"""
private const val IC_WARN = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M12 3.6 2.6 20h18.8L12 3.6Z"/><path d="M12 9.5v4.4"/><path d="M12 17h.01"/></svg>"""

/** The sheet's content for [invite]: the link, Copy, the QR, the TV line and the account line; with no `url`, only the way to the setting that makes one; with no answer at all, a line that says so. */
internal fun inviteSheetHtml(invite: RaviloInvite?): String {
    val head = """<div class="inv-head"><div class="inv-ic">$IC_LINK</div><div class="inv-t"><h2>Invite a viewer</h2><p>Send this link, or let them scan it.</p></div><span class="x" id="inv-close" role="button" aria-label="Close" tabindex="0">&#10005;</span></div>"""
    if (invite == null) return head + """<p class="inv-err">Couldn&rsquo;t reach the server &mdash; close this and try again.</p>"""
    val url = invite.url
    if (url == null) {
        return head + """<div class="inv-unset"><div class="inv-unset-ic">$IC_WARN</div><h3>No public address yet</h3><p>Set the Public address in Settings &rarr; Connections first. Until then there is no link to send and no address for a TV to type.</p><a class="btn primary" id="inv-settings" href="#/settings?tab=connections" data-act="link">Open Settings &rarr; Connections</a></div>"""
    }
    // A link too long for any QR version leaves the sheet without a code rather than without a link.
    val qr = runCatching { QrSvg.svg(QrEncoder.encode(url)) }.getOrNull()
    val address = invite.address
    return head +
        """<div class="inv-label">Invite link</div>""" +
        """<div class="inv-linkrow"><div class="inv-linkbox" id="inv-link">${url.esc()}</div><button class="btn inv-copy" id="inv-copy" type="button" data-url="${url.esc()}">${copyLabel(false)}</button></div>""" +
        (if (qr != null) """<div class="inv-qrwrap"><div class="inv-qrplate" id="inv-qr">$qr</div><div class="inv-qrcap">Scan to open</div></div>""" else "") +
        """<div class="inv-lines">""" +
        (if (address != null) """<div class="inv-line inv-tv"><span class="inv-tv-ic">$IC_TV</span><span>TVs can&rsquo;t open links. On a TV, open Ravilo and type <span class="inv-mono">${address.esc()}</span></span></div>""" else "") +
        """<div class="inv-line">The link holds no password. The viewer signs in with their own account, which must exist on this server first (or is made at their first single sign-on).</div>""" +
        """</div>"""
}

private fun copyLabel(done: Boolean) = if (done) "$IC_TICK Copied" else "$IC_COPY Copy"

private fun closeInviteSheet() {
    document.removeEventListener("keydown", inviteSheetKey)
    document.getElementById(INV_ID)?.remove()
}

// One handler object, so the listener added on open is the one removed on close.
private val inviteSheetKey: (org.w3c.dom.events.Event) -> Unit = { ev ->
    if ((ev as? org.w3c.dom.events.KeyboardEvent)?.key == "Escape") closeInviteSheet()
}

/** Opens the sheet over the page. */
internal fun openInviteSheet(scope: CoroutineScope) {
    if (document.getElementById(INV_ID) != null) return
    scope.launch {
        val invite = runCatching { RaviloApi.getInvite() }.getOrNull()
        val back = document.createElement("div") as HTMLElement
        back.id = INV_ID
        back.className = "pair-back open"
        back.setAttribute("role", "dialog")
        back.setAttribute("aria-modal", "true")
        back.setAttribute("aria-label", "Invite a viewer")
        back.innerHTML = """<div class="card pair-modal">${inviteSheetHtml(invite)}</div>"""
        document.body?.appendChild(back)
        document.addEventListener("keydown", inviteSheetKey)
        back.addEventListener("click") { ev ->
            val t = ev.target as? Element ?: return@addEventListener
            when {
                t === back || t.closest("#inv-close") != null || t.closest("#inv-settings") != null -> closeInviteSheet()
                t.closest("#inv-copy") != null -> flashCopied(t.closest("#inv-copy") ?: return@addEventListener)
            }
        }
        (back.querySelector("#inv-copy") as? HTMLElement ?: back.querySelector("#inv-close") as? HTMLElement)?.focus()
    }
}

/** Copy puts the link on the clipboard and reads *Copied* for two seconds. That is a confirmation of the admin's own press, not server state. */
private fun flashCopied(btn: Element) {
    val url = btn.getAttribute("data-url") ?: return
    copyToClipboard(url)
    btn.innerHTML = copyLabel(true)
    btn.classList.add("done")
    window.setTimeout({ btn.innerHTML = copyLabel(false); btn.classList.remove("done"); null }, INV_COPIED_MS)
}
