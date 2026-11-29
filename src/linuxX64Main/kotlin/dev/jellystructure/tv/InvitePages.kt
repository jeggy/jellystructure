package dev.jellystructure.tv

/**
 * DEB-5850 (FR-3) — `GET /join`, the page a viewer with no app yet lands on from an invite link, drawn by round DEB-5861 (owner's pick
 * L1, *Open in Ravilo* first). Same shape as [SingleSignOnPages]: ONE self-contained document, inline CSS and SVG, a system font stack,
 * no script, `noindex`, `no-referrer`, the language from `Accept-Language`.
 *
 * It names the word Ravilo and the server's host, and never the server software's name, a version or a status code (Key Invariant 12;
 * DEB-2233 FR-15); `InvitePagesTest` pins that over every language. Its query string is never read: the page is built from [publicUrl]
 * and [webBase], which are configuration. The Danish and Faroese are drafts — *draft, review before release* (the DEB-2078 pattern).
 */
object InvitePages {
    /** Where the three installable clients are: the newest release's page, the address the apps' own update lines open. */
    const val RELEASES_URL = "https://github.com/jeggy/jellystructure/releases/latest"

    /** The private scheme the phone app claims (`AndroidManifest.xml`); FR-5 reads `s` from `/join`. */
    const val APP_SCHEME_JOIN = "dev.jellystructure.ravilo:/join"

    val LANGUAGES = SingleSignOnPages.LANGUAGES

    fun languageFor(acceptLanguage: String?): String = SingleSignOnPages.languageFor(acceptLanguage)

    private class Words(val en: String, val da: String, val fo: String) { fun get(lang: String) = when (lang) { "da" -> da; "fo" -> fo; else -> en } }

    private val INVITED = Words("You’ve been invited to", "Du er inviteret til", "Tú ert innbodin til")
    private val HAVE_APP = Words("Have the app?", "Har du appen?", "Hevur tú appina?")
    private val OPEN = Words("Open in Ravilo", "Åbn i Ravilo", "Lat upp í Ravilo")
    private val AGAIN = Words("Installed the app? Open this link again.", "Har du installeret appen? Åbn linket igen.", "Hevur tú lagt appina inn? Lat leinkjuna upp aftur.")
    private val GET_APP = Words("Get the app", "Hent appen", "Tak appina")
    private val AFTER_INSTALL = Words("After installing, open this link again.", "Åbn linket igen, når appen er installeret.", "Lat leinkjuna upp aftur, tá appin er innlagd.")
    private val NO_APP = Words("No app needed", "Ingen app nødvendig", "Eingin app neyðugur")
    private val BROWSER = Words("Use Ravilo in the browser", "Brug Ravilo i browseren", "Brúka Ravilo í kagaranum")
    private val TV_LINE = Words("On a TV, open Ravilo and type", "På et tv: åbn Ravilo og skriv", "Á einum TV: lat Ravilo upp og skriva")
    private val NOT_SET_UP = Words("This invite link isn’t set up", "Dette invitationslink er ikke sat op", "Henda innbjóðingarleinkja er ikki sett upp")
    private val NOT_SET_UP_BODY = Words("Ask whoever sent it to try again.", "Bed afsenderen prøve igen.", "Bið tann, sum sendi hana, royna aftur.")

    /** `s=` is the invite's whole payload: the origin, written from configuration. Only what a URL query cannot carry is escaped, so an ordinary origin stays readable. */
    private fun queryValue(s: String): String = buildString {
        for (c in s) if (c.isLetterOrDigit() && c.code < 128 || c in "-._~:/") append(c) else for (b in c.toString().encodeToByteArray()) append('%').append("0123456789ABCDEF"[(b.toInt() shr 4) and 15]).append("0123456789ABCDEF"[b.toInt() and 15])
    }

    /** The phone app's own address for the invite. */
    fun openLink(publicUrl: String): String = "$APP_SCHEME_JOIN?s=${queryValue(publicUrl)}"

    /** The Android button: Ravilo Web's `/join`, which the installed app claims as an App Link (FR-5a) and any other phone serves as Ravilo Web. */
    fun androidLink(publicUrl: String, webBase: String): String = "${webBase.trimEnd('/')}/join?s=${queryValue(publicUrl)}"

    /** The page for a configured server. [publicUrl] is the origin (`https://host[:port]`); [webBase] is Ravilo Web's address, or null (no Android button, no browser part). */
    fun render(lang: String, publicUrl: String, webBase: String?): String {
        val host = SingleSignOnPages.esc(publicUrl.substringAfter("://"))
        val e = SingleSignOnPages::esc
        val body = StringBuilder()
        body.append("""<main class="in"><div class="head">${SingleSignOnPages.MARK}<b>Ravilo</b></div>""")
        body.append("""<p class="lead">${e(INVITED.get(lang))}</p><p class="host">$host</p>""")
        body.append("""<section><div class="lbl">${e(HAVE_APP.get(lang))}</div><a class="btn" href="${e(openLink(publicUrl))}">${ICON_PLAY}${e(OPEN.get(lang))}</a><p class="again">${e(AGAIN.get(lang))}</p></section>""")
        body.append("""<section><div class="lbl">${e(GET_APP.get(lang))}</div><div class="rows">""")
        if (webBase != null) body.append("""<a class="sbtn" href="${e(androidLink(publicUrl, webBase))}">${ICON_PHONE}Android</a>""")
        body.append("""<div class="two"><a class="sbtn half" href="$RELEASES_URL">${ICON_LAPTOP}macOS</a><a class="sbtn half" href="$RELEASES_URL">${ICON_PENGUIN}Linux</a></div>""")
        body.append("""<a class="sbtn half" href="$RELEASES_URL">${ICON_TV}Samsung TV</a></div>""")
        body.append("""<p class="note">${ICON_DOWN} ${e(AFTER_INSTALL.get(lang))}</p></section>""")
        if (webBase != null) {
            body.append("""<section><div class="lbl">${e(NO_APP.get(lang))}</div><a class="sbtn" href="${e(webBase)}">${ICON_GLOBE}${e(BROWSER.get(lang))}</a></section>""")
        }
        body.append("""<div class="tv">${e(TV_LINE.get(lang))} <span class="mono">$host</span></div></main>""")
        return document(lang, "Ravilo", body.toString())
    }

    /** The page with no `public_url`: served with a 404 (FR-3). Nothing on it says so. */
    fun renderNotSetUp(lang: String): String {
        val title = SingleSignOnPages.esc(NOT_SET_UP.get(lang))
        val body = """<main class="in"><div class="head">${SingleSignOnPages.MARK}<b>Ravilo</b></div><div class="glyph">$ICON_WARN</div><h1>$title</h1><p>${SingleSignOnPages.esc(NOT_SET_UP_BODY.get(lang))}</p></main>"""
        return document(lang, title, body)
    }

    private fun document(lang: String, title: String, body: String) = """<!doctype html>
<html lang="$lang"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="no-referrer"><meta name="robots" content="noindex">
<title>$title</title><style>${SingleSignOnPages.CSS}$CSS</style></head><body>$body</body></html>"""

    private fun icon(path: String, fill: Boolean = false) =
        if (fill) """<span class="ic"><svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">$path</svg></span>"""
        else """<span class="ic"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" aria-hidden="true">$path</svg></span>"""

    private val ICON_PLAY = icon("""<path d="M8 5.2 19 12 8 18.8V5.2Z"/>""", fill = true)
    private val ICON_PHONE = icon("""<rect x="6" y="3.5" width="12" height="17" rx="2.4"/><path d="M10.5 17.5h3"/>""")
    private val ICON_LAPTOP = icon("""<rect x="3" y="4.5" width="18" height="12" rx="1.8"/><path d="M1.5 19.5h21"/>""")
    private val ICON_PENGUIN = icon("""<path d="M12 3c3 0 4 3 3.4 6.2-.3 1.6 3 4.4 3 7.3 0 2.6-2.8 4-6.4 4s-6.4-1.4-6.4-4c0-2.9 3.3-5.7 3-7.3C8 6 9 3 12 3Z"/>""")
    private val ICON_TV = icon("""<rect x="2.5" y="5" width="19" height="12" rx="1.8"/><path d="M9 20.5h6"/>""")
    private val ICON_GLOBE = icon("""<circle cx="12" cy="12" r="9"/><path d="M3 12h18"/><path d="M12 3c2.6 3 2.6 15 0 18-2.6-3-2.6-15 0-18Z"/>""")
    private val ICON_DOWN = icon("""<path d="M12 3.5v12"/><path d="M7.5 11.5 12 16l4.5-4.5"/><path d="M4.5 19.5h15"/>""")
    private const val ICON_WARN = """<svg viewBox="0 0 24 24" width="58" height="58" fill="none" stroke="#f5b542" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3.5l9.5 16.5h-19z"/><path d="M12 10v4.5M12 17.4v.1"/></svg>"""

    /** The round's `.iv-page` rules, written out beside the sign-in pages' own (`SingleSignOnPages.CSS`): top-aligned because this page is longer than a phone's viewport can promise. */
    private const val CSS = """body{align-items:flex-start}.in{padding:6px 0}.head{margin-bottom:26px}.head svg{width:34px;height:34px}.lead{margin:0 0 6px}.host{font-family:'JetBrains Mono',ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-weight:600;font-size:21px;letter-spacing:-.01em;color:#f3f4fb;margin:0 0 4px;overflow-wrap:anywhere}section{margin-top:30px}section:first-of-type{margin-top:26px}.lbl{font-size:11.5px;font-weight:700;letter-spacing:.13em;text-transform:uppercase;color:#7a8099;margin-bottom:11px}.btn,.sbtn{display:flex;align-items:center;justify-content:center;gap:9px;width:100%;margin-top:0;min-height:50px;padding:0 22px;border-radius:14px;font-size:15.5px;font-weight:600;text-decoration:none}.sbtn{border:1px solid rgba(255,255,255,.17);background:rgba(255,255,255,.045);color:#f3f4fb}.sbtn.half{min-height:46px;font-size:14.5px}.ic{width:17px;height:17px;flex:none;display:inline-block;vertical-align:-3px}.ic svg{width:100%;height:100%;display:block}.sbtn .ic{opacity:.85}.rows{display:flex;flex-direction:column;gap:10px}.two{display:flex;gap:10px}.two>*{flex:1;min-width:0}.again{font-size:13px;line-height:1.55;color:#aeb4cb;margin:11px 0 0}.note{font-size:12.5px;line-height:1.5;color:#7a8099;margin:9px 0 0}.note .ic{width:14px;height:14px;vertical-align:-2px;opacity:.8}.tv{margin-top:30px;padding-top:18px;border-top:1px solid rgba(255,255,255,.09);font-size:13.5px;line-height:1.6;color:#aeb4cb}.tv .mono{font-family:'JetBrains Mono',ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;color:#f3f4fb;font-size:13px;overflow-wrap:anywhere}.glyph svg{width:54px;height:54px}@media(min-width:900px){.host{font-size:25px}}"""
}
