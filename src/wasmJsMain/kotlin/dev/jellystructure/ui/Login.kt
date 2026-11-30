package dev.jellystructure.ui

import dev.jellystructure.api.AuthApi
import dev.jellystructure.api.SsoOnlyRefused
import dev.jellystructure.api.SsoSignIn
import dev.jellystructure.api.httpClient
import io.ktor.client.request.get
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

fun renderLogin(onSuccess: suspend () -> Unit) {
    val body = document.body ?: return
    body.innerHTML = """
        <div style="display:flex;align-items:center;justify-content:center;min-height:100vh;padding:40px 20px">
          <div style="width:100%;max-width:408px">
            <div style="display:flex;align-items:center;gap:13px;justify-content:center;margin-bottom:26px">
              ${brandMarkSvg("jsg-login", "style=\"width:40px;height:40px;flex:none;border-radius:12px;filter:drop-shadow(0 6px 20px rgba(123,110,240,.5))\"")}
              <strong style="font-family:'Space Grotesk',sans-serif;font-size:1.5rem;font-weight:600;letter-spacing:-.01em">Jellystructure</strong>
            </div>
            <div class="card" style="padding:34px 32px">
              <h2 style="font-size:1.35rem;margin:0 0 4px">Sign in</h2>
              <p id="login-lead" class="muted" style="margin:0 0 22px;font-size:.92rem">Use your <b>Jellyfin administrator</b> account. Only admin accounts can manage metadata.</p>
              <div id="sso-buttons" style="display:none"></div>
              <p id="sso-only-none" class="muted" style="display:none;margin:0;font-size:.92rem"></p>
              <form id="login-form">
                <div class="field">
                  <label>Jellyfin username</label>
                  <input id="username" class="input" type="text" autocomplete="username" style="width:100%">
                </div>
                <div class="field" style="margin-bottom:8px">
                  <label>Password</label>
                  <input id="password" class="input" type="password" autocomplete="current-password" style="width:100%">
                </div>
                <div id="login-error" style="display:none;margin:6px 0 14px">
                  <span class="badge bad" id="login-error-text"></span>
                </div>
                <button type="submit" class="btn primary" style="width:100%;justify-content:center;margin-top:8px;padding:11px">Sign in</button>
              </form>
              <hr class="dash" style="margin:20px 0 14px">
              <div id="login-conn-row" class="row center" style="gap:8px;font-size:.84rem">
                <span class="dot" id="conn-dot"></span>
                <span class="muted">Connected to</span>
                <span class="mono" id="conn-host" style="color:var(--ink)">—</span>
                <span class="spacer"></span>
                <span class="badge" id="conn-badge">checking…</span>
              </div>
            </div>
            <div id="login-footer" class="tiny muted" style="text-align:center;margin-top:22px">
              Authenticates via Jellyfin <span class="mono">/Users/AuthenticateByName</span>. Session lasts 7 days.
            </div>
          </div>
        </div>
    """.trimIndent()

    // DEB-2233 (FR-13) — *Sign in with ‹name›* from the same list the viewers' clients read. No name, no button: the page is as it was.
    // DEB-6523 (FR-8) — with `passwordSignIn: false` the form goes and the buttons are all there is.
    MainScope().launch { applySignIn(AuthApi.ssoSignIn()) }

    document.getElementById("login-form")?.addEventListener("submit") { e ->
        e.preventDefault()
        val username = (document.getElementById("username") as? HTMLInputElement)?.value ?: ""
        val password = (document.getElementById("password") as? HTMLInputElement)?.value ?: ""

        if (username.isBlank()) return@addEventListener

        val btn = document.querySelector("#login-form button") as? HTMLElement
        btn?.setAttribute("disabled", "true")
        hideError()

        // Async: check Jellyfin connection and show status
    MainScope().launch {
        val (host, ok) = runCatching {
            val resp = httpClient.get("/api/health")
            val h = resp.headers["X-Jellyfin-Host"] ?: "jellyfin"
            Pair(h, resp.status.value in 200..299)
        }.getOrDefault(Pair("jellyfin", false))
        val dot = document.getElementById("conn-dot") as? HTMLElement
        val badge = document.getElementById("conn-badge") as? HTMLElement
        val hostEl = document.getElementById("conn-host") as? HTMLElement
        hostEl?.textContent = host
        if (ok) {
            dot?.className = "dot ok"
            badge?.className = "badge ok"
            badge?.textContent = "online"
        } else {
            dot?.className = "dot bad"
            badge?.className = "badge bad"
            badge?.textContent = "offline"
        }
    }

    MainScope().launch {
            AuthApi.login(username, password)
                .onSuccess { onSuccess() }
                .onFailure { err ->
                    // DEB-6523 (FR-3, FR-8) — the switch went on after this page was drawn: read the list again and redraw, never "Login failed".
                    if (err is SsoOnlyRefused) { applySignIn(AuthApi.ssoSignIn()); return@onFailure }
                    showError(err.message ?: "Login failed")
                    btn?.removeAttribute("disabled")
                }
        }
    }
}

private fun showError(msg: String) {
    val el = document.getElementById("login-error") ?: return
    val text = document.getElementById("login-error-text") ?: return
    text.textContent = msg
    (el as? HTMLElement)?.style?.display = "block"
}

private fun hideError() {
    val el = document.getElementById("login-error") ?: return
    (el as? HTMLElement)?.style?.display = "none"
}

/**
 * DEB-6523 (FR-8) — draws the page for what the server said. With a password allowed it is as DEB-2233 (FR-13) drew it. With
 * `passwordSignIn: false` there is no form and no divider: the buttons alone, or, with none, the sentence that names the config key.
 * One provider and no [AuthApi.ssoHeld] marker starts it by itself, in this tab.
 */
private fun applySignIn(state: SsoSignIn) {
    val only = !state.passwordSignIn
    (document.getElementById("login-form") as? HTMLElement)?.style?.display = if (only) "none" else "block"
    (document.getElementById("login-footer") as? HTMLElement)?.style?.display = if (only) "none" else "block"
    if (only) (document.getElementById("login-lead") as? HTMLElement)?.innerHTML = "Sign in with <b>single sign-on</b>. Only Jellyfin administrator accounts can manage metadata."
    val box = document.getElementById("sso-buttons") as? HTMLElement
    box?.innerHTML = ""
    val none = document.getElementById("sso-only-none") as? HTMLElement
    none?.style?.display = "none"
    if (state.providers.isEmpty()) {
        if (only && none != null) {
            none.innerHTML = "Single sign-on isn’t answering, and password sign-in is turned off. To sign in with a password, set <span class=\"mono\">sign_in_sso_only = false</span> in the config file and restart jellystructure."
            none.style.display = "block"
        }
        return
    }
    showSsoButtons(state.providers, withDivider = !only)
    if (only && state.providers.size == 1 && !AuthApi.ssoHeld()) startSso(state.providers[0], null)
}

/** An attempt: the hold marker goes up first, so coming back from the identity provider without being signed in (refused, failed, cancelled) waits on the button. */
private fun startSso(name: String, btn: HTMLElement?) {
    hideError()
    btn?.setAttribute("disabled", "true")
    AuthApi.holdSso()
    MainScope().launch {
        AuthApi.ssoStart(name)
            .onSuccess { url -> window.location.href = url }
            .onFailure { err ->
                showError(err.message ?: "Single sign-on can’t be started")
                btn?.removeAttribute("disabled")
            }
    }
}

/**
 * DEB-2233 (FR-13) — one outlined `.btn` per name above the form, an *or* divider after them. The form's own `Sign in` stays the page's one
 * `.btn.primary`. The names come from the server's operator, so they go in as text, never as markup. A tap starts the attempt and leaves this page
 * for the identity provider; the return, the cookie and the redirect to `/admin` are the server's.
 */
private fun showSsoButtons(names: List<String>, withDivider: Boolean = true) {
    val box = document.getElementById("sso-buttons") as? HTMLElement ?: return
    if (names.isEmpty()) return
    box.style.display = "block"
    names.forEach { name ->
        val btn = document.createElement("button") as HTMLElement
        btn.className = if (withDivider) "btn" else "btn primary"   // alone, the button is the page's one primary action
        btn.setAttribute("type", "button")
        btn.setAttribute("style", "width:100%;justify-content:center;padding:11px;margin-bottom:10px")
        btn.textContent = "Sign in with $name"
        btn.addEventListener("click") { startSso(name, btn) }
        box.appendChild(btn)
    }
    if (!withDivider) return
    val divider = document.createElement("div") as HTMLElement
    divider.setAttribute("style", "display:flex;align-items:center;gap:14px;margin:18px 0 16px")
    divider.innerHTML = "<hr class=\"dash\" style=\"flex:1;margin:0\"><span class=\"tiny muted\" style=\"letter-spacing:.08em;text-transform:uppercase;font-weight:600\">or</span><hr class=\"dash\" style=\"flex:1;margin:0\">"
    box.appendChild(divider)
}
