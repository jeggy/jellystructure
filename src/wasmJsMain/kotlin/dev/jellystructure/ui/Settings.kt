package dev.jellystructure.ui

import dev.jellystructure.api.AppConfig
import dev.jellystructure.copyToClipboard
import dev.jellystructure.api.ApiKeys
import dev.jellystructure.api.LanguageRules
import dev.jellystructure.api.Behavior
import dev.jellystructure.api.PipelineStep
import dev.jellystructure.api.ScanConfig
import dev.jellystructure.api.ConfigResponse
import dev.jellystructure.api.LibraryMapping
import dev.jellystructure.api.keptOutOfMatching
import dev.jellystructure.api.LibraryPathDiag
import dev.jellystructure.api.ChromecastConfig
import dev.jellystructure.api.ChromecastStatus
import dev.jellystructure.api.ConfigApi
import dev.jellystructure.api.ReceiverCheck
import dev.jellystructure.api.MediaApi
import dev.jellystructure.api.ArrConfig
import dev.jellystructure.api.AvSyncConfig
import dev.jellystructure.api.FileFixConfig
import dev.jellystructure.api.QBittorrentConfig
import dev.jellystructure.api.QBittorrentPathMapping
import dev.jellystructure.api.BazarrConfig
import dev.jellystructure.api.SeerrConfig
import dev.jellystructure.api.RequestLanguageConfig
import dev.jellystructure.api.RequestLanguageIntent
import dev.jellystructure.api.ProvisionPlanLine
import dev.jellystructure.api.MetadataConfig
import dev.jellystructure.resolver.CertificationCatalog
import dev.jellystructure.api.httpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.w3c.dom.Element
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import dev.jellystructure.Router

fun renderSettings(container: Element, scope: CoroutineScope, query: Map<String, String> = emptyMap()) {
    container.innerHTML = """
        <div class="set-head">
          <div class="pagebar" id="set-pagebar">
            <h1>Settings</h1>
            <span class="spacer"></span>
            <button id="test-connections" class="btn sm ghost"><span id="test-conn-label">Test connections</span><span id="test-conn-issues" class="set-issues"> — issues found</span><span id="test-conn-count" class="set-count" style="display:none"></span></button>
            <button id="save-settings" class="btn primary">Save</button>
          </div>
        </div>
        <p class="page-sub">Configuration is persisted to <code>config.toml</code> on the server.</p>
        <div id="settings-msg" style="display:none;margin-bottom:14px"></div>
        ${settingsTabStripHtml()}

        <div class="row" style="align-items:flex-start;gap:22px;flex-wrap:wrap">

          <nav class="set-rail" style="width:160px;flex-shrink:0;position:sticky;top:88px;">
            <div style="display:flex;flex-direction:column;gap:2px;">
              ${SETTINGS_TAB_LABELS.entries.joinToString("\n              ") { (tab, label) -> settingsNavItemHtml(tab, label) }}
            </div>
          </nav>

          <div class="col fill" style="min-width:280px">

            <div class="card set-section" id="sect-connections" data-tab="connections">
              <h3 style="font-size:1rem;margin:0 0 14px">Connections</h3>
              <div class="field">
                <label>Jellyfin URL</label>
                <input id="jellyfin-url" class="input" type="url" placeholder="http://localhost:8096" style="width:100%">
              </div>
              <div class="field">
                <label>Jellyfin machine token <span id="jf-token-badge" style="display:none;margin-left:8px"></span></label>
                <input id="jellyfin-token" class="input" type="password" placeholder="(unchanged)" style="width:100%">
                <span class="hint">Background jobs — not your login token</span>
              </div>
              <div class="field">
                <label>TMDB API key (v3) <span id="tmdb-key-badge" style="display:none;margin-left:8px"></span></label>
                <input id="tmdb-key" class="input" type="password" placeholder="(unchanged)" style="width:100%">
              </div>
              <div class="field">
                <label>Password page for accounts managed outside Jellyfin</label>
                <input id="pw-change-url" class="input mono" type="url" placeholder="https://" style="width:100%">
                <span class="hint" id="pw-change-hint">Optional. Where an account whose password Jellyfin does not keep changes it. Ravilo on a phone, in a browser or on a computer opens it in the browser.</span>
              </div>
              <div class="field">
                <label>Ravilo Web address</label>
                <input id="ravilo-web-url" class="input mono" type="url" placeholder="https://" style="width:100%">
                <span class="hint" id="ravilo-web-hint">Optional. Where Ravilo Web is served. A TV's sign-in code links here. Scheme and host, no query.</span>
              </div>
              <div class="field">
                <label>Jellyfin internal address</label>
                <input id="jellyfin-internal-url" class="input mono" type="url" placeholder="http://" style="width:100%">
                <span class="hint" id="jellyfin-internal-hint">Optional. The address jellystructure reaches Jellyfin at without going through a proxy. Blank uses the Jellyfin URL above.</span>
              </div>
              <div class="field" id="sign-in-sso-only-row">
                <div style="display:flex;align-items:center;justify-content:space-between">
                  <div>
                    <label style="margin:0">Sign in with single sign-on only</label>
                    <span class="hint" id="sign-in-sso-only-hint" style="display:block;margin-top:2px">Ravilo and this admin show only the single sign-on button and never ask for a password. Devices already signed in stay signed in. If single sign-on stops working, set <span class="mono">sign_in_sso_only = false</span> in the config file and restart jellystructure.</span>
                  </div>
                  <span id="sign-in-sso-only-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
                </div>
                <div id="sign-in-sso-only-error" style="display:none;margin-top:6px"><span class="badge bad" id="sign-in-sso-only-error-text"></span></div>
              </div>
              <div id="conn-result" style="display:none;margin-top:8px"></div>
            </div>

            <div class="card set-section" id="sect-apikeys" data-tab="connections">
              <h3 style="font-size:1rem;margin:0 0 14px">API keys</h3>
              <p class="hint" style="margin:0 0 12px">For external tools (Home Assistant etc.) to control Ravilo devices via <span class="mono">/api/remote/**</span> — a key acts as one Jellyfin user and can list/play/command that user's paired TVs.</p>
              <details style="margin-bottom:12px;font-size:.82rem;color:var(--ink-soft)">
                <summary style="cursor:pointer;user-select:none;color:var(--ink-soft)">What can an API key do? (full reference + curl examples)</summary>
                <div style="margin:8px 0 0;line-height:1.55">
                  <p style="margin:0 0 10px">A key is scoped to <b>one Jellyfin user</b> and can only ever see and control <b>that user's own paired Ravilo devices</b> — never anyone else's devices, and never any other part of jellystructure (no media, no config, no other admin surface). Everything below assumes this install is reachable at <span class="mono">http://YOUR-JELLYSTRUCTURE-HOST:9505</span> — swap in the real host/port (this is the same "where Jellyfin should reach this install" address used elsewhere on this page, or your reverse-proxy hostname if you've put one in front).</p>

                  <h4 style="margin:0 0 4px;font-size:.85rem;color:var(--ink)">Authentication</h4>
                  <p style="margin:0 0 6px">Every <span class="mono">/api/remote/**</span> request needs the key in <b>one</b> of these two headers — pick whichever's easier for your tool:</p>
                  <pre class="log" style="margin:0 0 10px;font-size:.72rem;padding:8px 10px;max-height:none">Authorization: Bearer jsk_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
# — or —
X-JS-Api-Key: jsk_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx</pre>
                  <p style="margin:0 0 10px">A missing or invalid key gets a plain <span class="mono">401 Unauthorized</span>. The key is only ever shown once, right after you click "Create key" above — jellystructure stores just a hash of it, the same way a password would be stored, so if you lose it there's no way to retrieve it; revoke it and create a new one.</p>

                  <h4 style="margin:0 0 4px;font-size:.85rem;color:var(--ink)">1. List this user's paired devices</h4>
                  <p style="margin:0 0 4px"><span class="mono">GET /api/remote/devices</span> — every Ravilo device paired to the key's Jellyfin user, whether it's currently online, when it was last seen, and the title it's playing right now (if any). Use this first to find a device's <span class="mono">device_id</span> for the two endpoints below.</p>
                  <pre class="log" style="margin:0 0 6px;font-size:.72rem;padding:8px 10px;max-height:none">curl http://YOUR-JELLYSTRUCTURE-HOST:9505/api/remote/devices \
  -H "Authorization: Bearer jsk_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"</pre>
                  <p style="margin:0 0 2px;color:var(--ink-soft)">Response — <span class="mono">200</span>, one row per paired device:</p>
                  <pre class="log" style="margin:0 0 10px;font-size:.72rem;padding:8px 10px;max-height:none">[
  {
    "device_id": "55f68c48-deb6-5fac-a200-f76d353cada3",
    "name": "Living Room TV",
    "connected": true,
    "last_seen": 1786724159,
    "now_playing": "Big Buck Bunny"
  }
]</pre>

                  <h4 style="margin:0 0 4px;font-size:.85rem;color:var(--ink)">2. Start playback on a device</h4>
                  <p style="margin:0 0 4px"><span class="mono">POST /api/remote/play</span> — starts one Jellyfin item on one of this user's devices. <span class="mono">jellyfin_item_id</span> is <b>Jellyfin's own item id</b> (not a jellystructure id) — the same GUID you'd see in Jellyfin's own web UI's URL when you open that title (<span class="mono">…/details?id=&lt;jellyfin_item_id&gt;</span>). <span class="mono">start_position_ms</span> is optional and defaults to <span class="mono">0</span> (start from the beginning).</p>
                  <pre class="log" style="margin:0 0 6px;font-size:.72rem;padding:8px 10px;max-height:none">curl -X POST http://YOUR-JELLYSTRUCTURE-HOST:9505/api/remote/play \
  -H "Authorization: Bearer jsk_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx" \
  -H "Content-Type: application/json" \
  -d '{
    "device_id": "55f68c48-deb6-5fac-a200-f76d353cada3",
    "jellyfin_item_id": "571b3d22-344d-4984-53c2-fa8ea89fafaf",
    "start_position_ms": 0
  }'</pre>
                  <p style="margin:0 0 2px;color:var(--ink-soft)">Response — <span class="mono">202 Accepted</span>: <span class="mono">{"ok": true}</span></p>
                  <p style="margin:0 0 10px;color:var(--ink-soft)">Errors: <span class="mono">404</span> if that <span class="mono">device_id</span> isn't paired to this key's user, <span class="mono">409</span> (<span class="mono">device_offline</span>) if it's not currently connected — this endpoint never queues, so an offline TV needs to come back online before retrying.</p>

                  <h4 style="margin:0 0 4px;font-size:.85rem;color:var(--ink)">3. Send a playback command</h4>
                  <p style="margin:0 0 4px"><span class="mono">POST /api/remote/command</span> — <span class="mono">command</span> is one of <span class="mono">stop</span>, <span class="mono">pause</span>, <span class="mono">unpause</span>, or <span class="mono">home</span> (backs out to the Ravilo home screen).</p>
                  <pre class="log" style="margin:0 0 6px;font-size:.72rem;padding:8px 10px;max-height:none">curl -X POST http://YOUR-JELLYSTRUCTURE-HOST:9505/api/remote/command \
  -H "Authorization: Bearer jsk_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx" \
  -H "Content-Type: application/json" \
  -d '{"device_id": "55f68c48-deb6-5fac-a200-f76d353cada3", "command": "pause"}'</pre>
                  <p style="margin:0 0 2px;color:var(--ink-soft)">Response — <span class="mono">202 Accepted</span>: <span class="mono">{"ok": true}</span></p>
                  <p style="margin:0;color:var(--ink-soft)">Errors: same <span class="mono">404</span>/<span class="mono">409</span> as above, plus <span class="mono">400</span> if <span class="mono">command</span> isn't one of the four listed.</p>
                </div>
              </details>
              <div class="row" style="gap:8px;flex-wrap:wrap;align-items:flex-end;margin-bottom:10px">
                <div class="field" style="flex:1;min-width:160px;margin:0">
                  <label>Key name</label>
                  <input id="apikey-name" class="input" type="text" placeholder="Home Assistant" style="width:100%">
                </div>
                <div class="field" style="flex:1;min-width:160px;margin:0">
                  <label>Acts as</label>
                  <select id="apikey-user" class="input" style="width:100%"></select>
                </div>
                <button id="apikey-create-btn" class="btn sm">+ Create key</button>
              </div>
              <div id="apikey-created" style="display:none;margin-bottom:12px;padding:10px 12px;border-radius:6px;background:var(--ok-soft,rgba(45,212,154,.1));border:1px solid var(--ok,#2dd49a)"></div>
              <div id="apikey-list"><span class="muted tiny">Loading…</span></div>
            </div>

            <!-- DEB-8533 (FR-1) — Monitor tokens: a jsm_ credential that is no one's account and reads the server read-only. The
                 API key card's markup, reused as it is (no new class). The plaintext shows once, in #montok-created. -->
            <div class="card set-section" id="sect-monitor-tokens" data-tab="connections">
              <h3 style="font-size:1rem;margin:0 0 14px">Monitor tokens</h3>
              <p class="hint" style="margin:0 0 12px">For a monitoring tool (the Home Assistant integration) to watch this server read-only — <span class="mono">GET /api/monitor/summary</span>, <span class="mono">/sessions</span> and the <span class="mono">/events</span> socket. A token is no one's account and can change nothing; send it as <span class="mono">Authorization: Bearer jsm_…</span>. Several can be live at once, and <b>Revoke</b> stops one on its next request. <a href="https://github.com/jeggy/jellystructure/blob/main/specs/plan.md" target="_blank" rel="noopener" id="montok-docs">The routes, frames and examples</a> are under <i>Monitor</i> in <span class="mono">specs/plan.md</span>.</p>
              <div class="row" style="gap:8px;flex-wrap:wrap;align-items:flex-end;margin-bottom:10px">
                <div class="field" style="flex:1;min-width:160px;margin:0">
                  <label>Token name</label>
                  <input id="montok-name" class="input" type="text" maxlength="80" placeholder="Home Assistant" style="width:100%">
                </div>
                <button id="montok-create-btn" class="btn sm">+ Create token</button>
              </div>
              <div id="montok-created" style="display:none;margin-bottom:12px;padding:10px 12px;border-radius:6px;background:var(--ok-soft,rgba(45,212,154,.1));border:1px solid var(--ok,#2dd49a)"></div>
              <div id="montok-list"><span class="muted tiny">Loading…</span></div>
            </div>

            <div id="advisor-server-wide" data-tab="libraries" style="display:none"></div>

            <!-- Phase 227 — ONE public address for the installation, configured once. An origin (https, host,
                 no path). Not gated on Chromecast: it is a property of the installation. Everything that must
                 be reached from outside derives from it server-side, never from a request's Host header. -->
            <div class="card set-section" id="sect-public" data-tab="connections">
              <div class="row center"><h3 style="font-size:1.05rem;margin:0;">Public address</h3><span class="spacer"></span><span id="pub-reach" class="tiny muted"></span></div>
              <div class="field" style="margin-top:12px;margin-bottom:0">
                <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">
                  <input id="pub-url" class="input mono" type="url" placeholder="https://your-public-address" style="flex:1;min-width:220px">
                  <button id="pub-check-btn" type="button" class="btn sm ghost" style="flex:none">Check</button>
                </div>
                <span class="hint" id="pub-hint"></span></div>
            </div>

            ${musicProvidersCardHtml()}

            <!-- Phase 218 (FR-218-4/6/13) — Settings → Connections → Chromecast, three states: off (switch +
                 one paragraph), on-but-unregistered (address, the three steps, empty ID, ceiling, status),
                 registered-and-verified (steps collapsed, ID with its use, status incl. the last cast).
                 Google is named here and nowhere else in the product, because the admin pays Google.
                 Page-local classes are cc- prefixed — deliberately NOT adv-*, which an ad blocker's
                 cosmetic filter list hides outright (2026-09-15). -->
            <div class="card set-section" id="sect-cast" data-tab="connections">
              <div class="row center"><h3 style="font-size:1.05rem;margin:0;">Chromecast</h3><span class="badge info" style="margin-left:8px;">Ravilo</span><span class="spacer"></span><span class="badge warn" id="cc-badge" style="display:none;">not finished</span><span class="badge ok" id="cc-badge-ok" style="display:none;">working</span><span class="muted tiny">enable</span><span class="toggle" id="cc-toggle" style="cursor:pointer"></span></div>
              <div class="tiny muted" id="cc-blurb" style="margin-top:10px;line-height:1.6;">Optional. Lets a phone cast to a Chromecast, with Jellystructure serving the receiver itself. While this is off, Ravilo shows <b>no cast button at all</b> — the phone is told there is nothing to cast to and never guesses.</div>

              <div id="cc-on" style="display:none;">
                <hr class="dash">
                <!-- Phase 226 — the registration, step by step, in GOOGLE's words: the admin is reading Google's
                     form, so each field carries the console's exact on-screen label (the 212 rule) and its
                     value, copyable. Phase 227 — the address itself lives in the Public address card above
                     and is rendered here exactly once, derived. -->
                <div class="box flat" id="cc-steps" style="padding:14px 15px;">
                  <div class="cc-step"><span class="step-n">1</span><p>Open the <a href="https://cast.google.com/publish" target="_blank" rel="noopener">Google Cast Developer Console</a> (cast.google.com/publish). Google charges a <b>one-time US$5</b> developer fee. Nothing else in Ravilo costs money.</p></div>
                  <div class="cc-step"><span class="step-n">2</span><p>Choose <b>Add New Application</b>, then <b>Custom Receiver</b>.</p></div>
                  <div class="cc-step"><span class="step-n">3</span><div style="flex:1;min-width:0"><p style="margin:0 0 8px">Fill in three fields. Name it anything; everything else can stay as it is.</p>
                    <div class="box" style="padding:0;overflow:hidden">
                      <div style="padding:10px 12px;border-bottom:1px solid var(--line)">
                        <div class="tiny"><b>Receiver Application URL</b> <span class="muted">· your public address + /cast/</span></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><code class="mono" id="cc-field-url" style="flex:1;min-width:0;overflow-wrap:anywhere"></code><button id="cc-copy-url" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                      <div style="padding:10px 12px">
                        <!-- Phase 237 (dev review item 4) — the qualifier drops the PLATFORM. Step 6
                             renders the same string for the Android TV field, and "on your phone" here
                             next to "on the TV" there reads as two different packages; an admin would
                             reasonably go looking for a second one that does not exist. -->
                        <div class="tiny"><b>Package Name</b> <span class="muted">· the Ravilo app</span></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><code class="mono" id="cc-field-pkg" style="flex:1;min-width:0"></code><button id="cc-copy-pkg" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                      <div style="padding:10px 12px;border-top:1px solid var(--line)">
                        <!-- DEB-11727 (FR-5) — the Cast console's Intent to Join URI: what Play services' Cast sheet opens the phone app through. The value is
                             :shared's CAST_INTENT_TO_JOIN_URI, the same constant the phone's manifest filter is tested against. -->
                        <div class="tiny"><b>Intent to Join URI</b> <span class="muted">· lets the Ravilo icon on Android&#39;s Cast controls open the app</span></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><code class="mono" id="cc-field-join" style="flex:1;min-width:0;overflow-wrap:anywhere"></code><button id="cc-copy-join" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                    </div>
                    <p class="cc-note" style="margin:8px 0 0">Works once the receiver is published and listed (steps 7–8).</p></div></div>
                  <div class="cc-step"><span class="step-n">4</span><p><b>Save.</b> The console now shows the <b>Application ID</b> — copy it into the field below.</p></div>
                  <div class="cc-step" style="margin-bottom:0;"><span class="step-n">5</span><div style="flex:1;min-width:0">
                    <p style="margin:0 0 6px">Add each TV as a <b>test device</b>. <b>This is enough for a household</b> — publishing (steps 7–8) is only needed if you want anyone else's Chromecast to be able to use it.</p>
                    <!-- Phase 237 FR-237-2 / dev review item 3 — the two device kinds want DIFFERENT
                         serials, and the old single parenthetical gave the wrong one for a TV with
                         Chromecast built in: the printed hardware serial is not what the console
                         wants. -->
                    <p class="tiny muted" style="margin:0 0 4px"><b>A Chromecast dongle:</b> the serial number is printed on the device and shown in the Google Home app.</p>
                    <p class="tiny muted" style="margin:0 0 10px"><b>A TV with Chromecast built in:</b> the <i>Cast software</i> serial, under <b>Settings › Device Preferences › Google Cast</b> on the TV itself — <b>not</b> the serial printed on the back, and it changes if the TV is factory reset.</p>
                  </div></div>
                  <!-- 286 (FR-286-1) — step 5a: one more box on the SAME application. No new Cast app, no second
                       fee, no new receiver URL; this is what lets Ravilo see the household's speakers. -->
                  <div class="cc-step" style="margin:12px 0 0;"><span class="step-n">5a</span><div style="flex:1;min-width:0">
                    <p style="margin:0 0 6px">For the household's speakers: on the console's <b>Applications</b> page, open Ravilo → <b>Edit</b> and tick <b>Supports casting to audio-only devices</b> — this is what lets Ravilo see the speakers. Same application ID, no second fee.</p>
                    <p class="tiny muted" style="margin:0 0 4px"><span class="badge">optional · music only</span> a speaker never gets video.</p>
                    <p class="tiny muted" style="margin:0">It can take up to 15 minutes to reach the devices, and a speaker may need a restart before it asks again.</p>
                  </div></div>
                </div>

                <!-- Phase 237 (FR-237-3) — group 2. The heading states the consequence, so an admin can
                     see what this group buys before reading it. -->
                <div class="tiny" style="margin:14px 0 6px;font-weight:600">A TV that runs Ravilo opens Ravilo itself · <span class="muted" style="font-weight:400">optional</span></div>
                <div class="box flat" id="cc-steps-cc" style="padding:14px 15px;">
                  <div class="cc-step" style="margin-bottom:0;"><span class="step-n">6</span><div style="flex:1;min-width:0">
                    <p style="margin:0 0 8px">If a TV in the house runs the Ravilo app, add it here and casting to that TV opens <b>Ravilo</b> rather than the web receiver.</p>
                    <div class="box" style="padding:0;overflow:hidden">
                      <div style="padding:10px 12px">
                        <div class="tiny"><b>Android TV Package Name</b> <span class="muted">· the same package as step 3 — the phone and the TV are one app</span></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><code class="mono" id="cc-field-tvpkg" style="flex:1;min-width:0"></code><button id="cc-copy-tvpkg" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                    </div>
                    <p class="tiny muted" style="margin:8px 0 0">A <b>sideloaded</b> Ravilo still needs that TV added as a test device in step 5; publishing does not change that.</p>
                  </div></div>
                </div>

                <!-- Phase 237 (FR-237-4) — group 3. -->
                <div class="tiny" style="margin:14px 0 6px;font-weight:600">Publish · <span class="muted" style="font-weight:400">optional</span></div>
                <div class="box flat" id="cc-steps-pub" style="padding:14px 15px;">
                  <div class="cc-step"><span class="step-n">7</span><div style="flex:1;min-width:0">
                    <p style="margin:0 0 4px">Fill in <b>Listing Details</b>. Google will not publish without a listing and at least one sender (step 3).</p>
                    <p class="tiny muted" style="margin:0 0 8px">The listing describes <b>Ravilo</b>, not your library — nothing about what you have reaches Google.</p>
                    <div class="box" style="padding:0;overflow:hidden">
                      <div style="padding:10px 12px;border-bottom:1px solid var(--line)">
                        <div class="tiny"><b>Category</b></div>
                        <div class="tiny muted" style="margin-top:4px">Choose <b>TV &amp; Movies</b> from the list.</div>
                      </div>
                      <div style="padding:10px 12px;border-bottom:1px solid var(--line)">
                        <div class="tiny"><b>Countries</b></div>
                        <!-- NOT derived from the Metadata tab's age-rating regions: that is a rating
                             cascade, not a residence, and a guessed country list that is wrong is worse
                             than asking. -->
                        <div class="tiny muted" style="margin-top:4px">Choose where your household is. Only the <i>listing</i> is limited to these — casting works everywhere.</div>
                      </div>
                      <div style="padding:10px 12px;border-bottom:1px solid var(--line)">
                        <div class="tiny"><b>Title</b></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><code class="mono" id="cc-field-title" style="flex:1;min-width:0">Ravilo</code><button id="cc-copy-title" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                      <div style="padding:10px 12px;border-bottom:1px solid var(--line)">
                        <div class="tiny"><b>Description</b></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><code class="mono" id="cc-field-desc" style="flex:1;min-width:0;overflow-wrap:anywhere">Your family&#39;s own film and series library, cast to the TV.</code><button id="cc-copy-desc" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                      <div style="padding:10px 12px;border-bottom:1px solid var(--line)">
                        <div class="tiny"><b>Icon</b> <span class="muted">· 512 × 512 · PNG</span></div>
                        <div style="display:flex;gap:10px;align-items:center;margin-top:6px">
                          <img id="cc-icon-thumb" src="/cast/icon-512.png" alt="" width="44" height="44" style="border-radius:8px;flex:none;background:#000B25">
                          <code class="mono tiny" style="flex:1;min-width:0">icon-512.png</code>
                          <a id="cc-icon-dl" class="btn sm ghost" style="flex:none" href="/cast/icon-512.png" download="icon-512.png">Download</a>
                        </div>
                      </div>
                      <div style="padding:10px 12px">
                        <div class="tiny"><b>Additional Translations</b> <span class="muted">· optional</span></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:5px"><span class="tiny muted" style="width:26px;flex:none">da</span><code class="mono tiny" id="cc-field-desc-da" style="flex:1;min-width:0;overflow-wrap:anywhere">Jeres eget film- og seriebibliotek, vist på tv&#39;et.</code><button id="cc-copy-desc-da" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                        <div style="display:flex;gap:8px;align-items:center;margin-top:6px"><span class="tiny muted" style="width:26px;flex:none">fo</span><code class="mono tiny" id="cc-field-desc-fo" style="flex:1;min-width:0;overflow-wrap:anywhere">Tykkara egna filma- og seriusavn, víst á sjónvarpinum.</code><button id="cc-copy-desc-fo" type="button" class="btn sm ghost" style="flex:none">Copy</button></div>
                      </div>
                    </div>
                  </div></div>
                  <div class="cc-step" style="margin-bottom:0;"><span class="step-n">8</span><div style="flex:1;min-width:0">
                    <p style="margin:0 0 4px">Choose <b>Publish</b>.</p>
                    <p class="tiny muted" style="margin:0"><b>Publishing is not instant</b> — Google reviews it, and it can take days. <b>Your test devices from step 5 keep working the whole time</b>, so nothing in the house stops while you wait.</p>
                  </div></div>
                </div>

                <div class="field" style="margin-top:14px;"><label>Application ID</label>
                  <div style="display:flex;gap:8px;align-items:center">
                    <input id="cc-appid" class="input mono" placeholder="8 hex characters, e.g. A1B2C3D4" maxlength="8" style="width:180px;text-transform:uppercase">
                    <span id="cc-appid-badge" class="tiny muted"></span>
                  </div>
                  <span class="hint" id="cc-appid-hint">From the console, after step 4.</span></div>

                <div class="row center" style="gap:14px;margin-bottom:14px;">
                  <div><b style="font-size:.9rem;">Concurrent cast sessions</b><div class="tiny muted" style="margin-top:3px;">Each cast is a transcode on your Jellyfin server.</div></div>
                  <span class="spacer"></span>
                  <div class="cc-num"><b id="cc-max-dec">−</b><span id="cc-max">2</span><b id="cc-max-inc">+</b></div>
                </div>

                <hr class="dash">
                <div class="cc-stat" id="cc-stat"></div>
                <div class="tiny muted" style="margin-top:8px"><span id="cc-steps-again" class="btn sm ghost" style="display:none;padding:0;cursor:pointer">Show the registration steps again</span></div>
              </div>
            </div>

            <!-- R270 (FR-R270-2) / R265 — how a phone reaches a TV, for the admin a household asks. No switch:
                 screens are served on every installation (236). AirPlay's caveat is said here in full, as
                 the phone says it once when a session starts; the phone's sheet carries only the footnote. -->
            <div class="card set-section" id="sect-screens-help" data-tab="connections">
              <div class="row center"><h3 style="font-size:1.05rem;margin:0;">Play on a TV</h3><span class="badge info" style="margin-left:8px;">Ravilo</span></div>
              <div class="tiny muted" style="margin-top:10px;line-height:1.6;">
                <p style="margin:0 0 6px">A phone sends a title to a TV from its cast button. A TV running the Ravilo receiver shows a six-character code; a viewer types it once under <b>Add a TV</b>, and that TV is theirs from then on. TVs on the same internet address as the phone are listed first.</p>
                <p style="margin:0">On an iPhone, <b>AirPlay</b> is offered too. Your phone has to stay on and in Ravilo — the TV stops when you close the app.</p>
              </div>
            </div>

            <div class="card set-section" id="sect-libraries" data-tab="libraries">
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:14px">
                <h3 style="font-size:1rem;margin:0">Library mapping</h3>
                <button id="fetch-libraries" class="btn sm ghost">Fetch libraries</button>
              </div>
              <p class="hint" style="margin:0 0 8px">Assign a local path for each Jellyfin library, or mark it as skip.</p>
              <details style="margin-bottom:12px;font-size:.82rem;color:var(--ink-soft)">
                <summary style="cursor:pointer;user-select:none;color:var(--ink-soft)">Path mapping help</summary>
                <p style="margin:6px 0 0;line-height:1.5">Jellyfin path is the path as Jellyfin sees the library root inside its container. Local path is the same location from Jellystructure's perspective. If both containers share an identical volume mount, these are the same value. If they differ, set both correctly — Jellyfin path is used to match scanned items, local path is used to access files.</p>
              </details>
              <div id="library-mapping-list">
                <span class="muted tiny">Run "Test connections" or click "Fetch libraries" to load.</span>
              </div>
            </div>

            <div class="card set-section" id="sect-scanning" data-tab="libraries">
              <div style="display:flex;align-items:center;gap:8px;margin-bottom:14px;flex-wrap:wrap">
                <h3 style="font-size:1rem;margin:0">Scanning</h3>
                <span id="tool-status-chip" style="font-size:.75rem;color:var(--ink-soft)"></span>
              </div>
              <details style="margin-bottom:14px;font-size:.84rem">
                <summary style="cursor:pointer;color:var(--ink-soft)">How scanning works</summary>
                <div class="hint" style="margin-top:8px;line-height:1.5">
                  Three things keep your library current:<br>
                  &bull; <b>Scan library</b> — finds new &amp; changed files from Jellyfin, adds/updates titles, and gives each one every feature that is switched on.<br>
                  &bull; <b>Processing</b> — the features that run by themselves, each on its own interval, set under <a href="#/settings?tab=processing">Settings ▸ Processing</a>.<br>
                  &bull; <b>Per-title actions</b> — on a movie/series page: <b>Re-pull from TMDB</b>, <b>Sync to Jellyfin</b>. Same engines, one title.<br>
                  Every run is logged and filterable on the <a href="#/activity">Activity</a> page by run.
                </div>
              </details>
              <div class="field">
                <label>Scan workers</label>
                <input id="scan-workers" class="input" type="number" min="1" max="100" style="width:90px">
                <span class="hint">Number of items processed concurrently. Changing this during a scan takes effect immediately.</span>
              </div>
              <div class="field">
                <label>Job workers</label>
                <input id="job-workers" class="input" type="number" min="1" max="3" style="width:90px">
                <span class="hint">Track edits, intro/credits detection and subtitle pre-warming (Activity ▸ Jobs &amp; workers) share one pool of this many workers, concurrently with everything else — a slow scan no longer holds up the rest of the pipeline. Each of the three queues only ever runs one job at a time no matter this number (a track edit's own file safety depends on that), so this really just decides how many of the three can be busy at once — 1 to 3. Takes effect on the next job dispatch, no restart needed.</span>
              </div>
              <div class="field">
                <label>Scan thread pool size</label>
                <input id="scan-threads" class="input" type="number" min="1" max="100" style="width:90px">
                <span class="hint">Thread pool the workers run on. <strong>Requires an application restart.</strong></span>
              </div>
              <div class="field">
                <label>Episode probe cap per series</label>
                <input id="scan-episode-cap" class="input" type="number" min="0" max="100000" style="width:90px">
                <span class="hint"><strong>0 = unlimited</strong> — probe every episode. Set a positive number to sample only that many files per series on a full scan (very large libraries). The on-demand "Re-probe episode files" button always probes everything.</span>
              </div>
              <div id="scan-threads-restart-banner" style="display:none;margin-top:10px;padding:8px 12px;border-radius:6px;background:var(--warn-fill,#7c5100);color:var(--warn-ink,#fff);font-size:.83rem"></div>
            </div>

${processingSectionHtml()}
            <div class="card set-section" id="sect-metadata" data-tab="metadata">
              <h3 style="font-size:1rem;margin:0 0 14px">Metadata</h3>
              <div class="field" style="margin-bottom:14px">
                <label>Fallback language</label>
                <input id="fallback-language" class="input" type="text" placeholder="en" style="width:100%">
                <span class="hint">BCP-47 code used when TMDB has no result in any of the file's track languages</span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">
                <span style="font-size:.9rem">Overwrite existing NFO fields</span>
                <span id="overwrite-nfo-toggle" class="toggle" style="cursor:pointer"></span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:2px">
                <span style="font-size:.9rem">Download missing artwork during a scan</span>
                <span id="fetch-images-toggle" class="toggle" style="cursor:pointer"></span>
              </div>
              <div class="hint" style="margin-bottom:8px">Each scanned title also gets its poster/fanart (and series stills + season posters) pulled from TMDB if not already on disk.</div>
              <div style="display:flex;align-items:center;justify-content:space-between">
                <div>
                  <span style="font-size:.9rem">Auto-tell Jellyfin to refresh</span>
                  <div class="hint" style="margin-top:2px">After writing NFO or artwork, trigger Jellyfin metadata refresh automatically</div>
                </div>
                <span id="tell-jellyfin-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
              </div>
            </div>

            <div class="card set-section" id="sect-ageratings" data-tab="metadata">
              <div class="row center"><h3 style="font-size:1rem;margin:0;">Age ratings</h3><span class="badge info" style="margin-left:8px;">region cascade</span></div>
              <div class="tiny muted" style="margin:8px 0 2px;line-height:1.6;">
                TMDB carries a separate certification per country. Jellystructure picks the one to store &amp; show by walking this
                <b>region cascade</b> top-to-bottom and using the <b>first region that has a rating</b> for a title — the same
                first-match idea as the language cascade. Reorder with &#9650;&#9660;; the top region wins whenever it has a certification.
                This is fetched from TMDB on scan and stored for Ravilo &amp; the filter workbench to use.
              </div>
              <ol class="rc-list" id="rc-list"></ol>
              <div class="rc-add" id="rc-add-wrap">
                <span class="btn sm" id="rc-add">&#65291; Add region</span>
                <div class="card rc-menu" id="rc-menu"></div>
                <span class="tiny muted">If none of these have a rating, the title's own primary certification is shown as a last resort.</span>
              </div>
            </div>


            <div class="card set-section" id="sect-crossseed" data-tab="downloads">
              <div style="display:flex;align-items:center;gap:10px;margin-bottom:14px">
                <h3 style="font-size:1rem;margin:0">Cross-seed safety</h3>
                <span class="badge" style="font-size:.7rem;background:var(--fill-2)">qBittorrent</span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:12px">
                <div>
                  <span style="font-size:.9rem;font-weight:500">Enable seeding guard</span>
                  <div class="hint" style="margin-top:2px">When off, no edit is ever blocked on qBittorrent's account</div>
                </div>
                <span id="qb-enabled-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
              </div>
              <div id="qb-fields" style="display:none">
                <div class="field">
                  <label>qBittorrent URL</label>
                  <input id="qb-url" class="input" type="url" placeholder="http://localhost:8080" style="width:100%">
                </div>
                <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:12px">
                  <div>
                    <span style="font-size:.9rem">No authentication</span>
                    <div class="hint" style="margin-top:2px">Skip login — for instances with auth disabled or localhost bypass</div>
                  </div>
                  <span id="qb-no-auth-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
                </div>
                <div id="qb-credential-fields">
                <div class="field">
                  <label>Username</label>
                  <input id="qb-username" class="input" type="text" style="width:100%">
                </div>
                <div class="field">
                  <label>Password</label>
                  <input id="qb-password" class="input" type="password" placeholder="(unchanged)" style="width:100%">
                  <span class="hint">Leave blank to keep the stored password</span>
                </div>
                </div>
                <div style="margin-bottom:12px">
                  <div style="display:flex;align-items:center;gap:8px;margin-bottom:6px">
                    <button id="qb-test-btn" class="btn sm ghost">Test connection</button>
                    <span id="qb-test-result" class="tiny muted"></span>
                  </div>
                </div>
                <div>
                  <div style="font-size:.85rem;font-weight:500;margin-bottom:6px">Path mappings <span class="muted tiny">(longest match wins)</span></div>
                  <p class="hint" style="margin:0 0 8px">Map local paths to the paths qBittorrent sees. Leave empty if paths are identical.</p>
                  <div id="qb-path-mappings"></div>
                  <button id="qb-add-mapping" class="btn sm ghost" style="margin-top:6px">+ Add mapping</button>
                </div>
                <div style="margin-top:14px">
                  <div style="font-size:.85rem;font-weight:500;margin-bottom:4px">Snapshot refresh every</div>
                  <div style="display:flex;align-items:center;gap:8px">
                    <input id="qb-cache-ttl" class="input" type="number" min="30" max="3600" step="30" style="width:90px" placeholder="600">
                    <span class="muted tiny">seconds (default 600 = 10 min). The seeding surface reads this shared snapshot — lower = fresher data, more load.</span>
                  </div>
                </div>
                <hr class="dash">
                <div style="display:flex;align-items:center;justify-content:space-between">
                  <div>
                    <span style="font-size:.9rem">Throttle while a TV is playing</span>
                    <div class="hint" style="margin-top:2px">Flips qBittorrent's own <b>alternative speed limits</b> on while any Ravilo device is playing, and restores whatever mode it was in beforehand once playback stops (Phase 178). Off by default — this mutates a service you own, so it's opt-in, unlike deferring Jellystructure's own scans above.</div>
                  </div>
                  <span id="qb-throttle-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
                </div>
                <div class="hint" style="margin-top:12px;color:var(--warn)">When enabled but unreachable, edits are blocked until qBittorrent responds or the guard is disabled.</div>
              </div>
            </div>

            <div class="card set-section" id="sect-arr" data-tab="downloads">
              <div style="display:flex;align-items:center;gap:10px;margin-bottom:6px">
                <h3 style="font-size:1rem;margin:0">Download tools</h3>
                <span class="badge" style="font-size:.7rem;background:var(--fill-2)">Radarr · Sonarr</span>
              </div>
              <p class="hint" style="margin:0 0 14px">Connect Radarr/Sonarr so Jellystructure can import their root folders as library mappings and nudge a rescan after editing a title. <strong>Read + rescan only</strong> — it never adds, grabs, or deletes.</p>
              ${arrBoxHtml("radarr", "Radarr", "movies", "http://radarr:7878")}
              ${arrBoxHtml("sonarr", "Sonarr", "tvshows", "http://sonarr:8989")}
              <!-- Phase 284 (dev review 4) — Lidarr, read-only: what it writes, which release it chose, a rescan after ours. -->
              ${arrBoxHtml("lidarr", "Lidarr", "music", "http://lidarr:8686")}
              <div class="hint" style="margin-top:2px">Root-folder paths reconcile with <strong>Library mapping</strong> by longest prefix.</div>
            </div>

            <div class="card set-section" id="sect-seerr" data-tab="downloads">
              <div class="row center"><h3 style="font-size:1.05rem;margin:0;">Jellyseerr / Overseerr</h3><span class="badge info" style="margin-left:8px;">requests</span><span class="spacer"></span><span class="muted tiny">enable</span><span id="seerr-enabled-toggle" class="toggle" style="cursor:pointer"></span></div>
              <div class="tiny muted" style="margin:8px 0 0;">Optional. The <strong>connection</strong> to your Seerr server — Jellystructure uses it to search, browse and place requests from the TV, and shows live request status. Seerr owns request &amp; approval rules and hands approved titles to Radarr / Sonarr. <strong>Where the Request tab appears</strong> and <strong>which discover rows it shows</strong> is set per user in Ravilo config → Request.</div>
              <div id="seerr-on" style="display:none;margin-top:14px">
                <div class="field"><label>Seerr URL</label><input id="seerr-url" class="input" type="url" placeholder="http://jellyseerr:5055" style="width:100%"></div>
                <div class="field"><label>API key <span id="seerr-key-badge" style="display:none;margin-left:8px"></span></label>
                  <div style="display:flex;gap:8px;align-items:center">
                    <input id="seerr-key" class="input" type="password" style="flex:1;min-width:0">
                    <button id="seerr-key-reveal" type="button" class="btn sm ghost" style="flex:none">Show</button>
                  </div>
                  <span class="hint">Jellyseerr/Overseerr → Settings → General → API Key. The saved key is pre-filled — clear it to remove.</span>
                </div>
                <div style="display:flex;align-items:center;gap:8px">
                  <button id="seerr-test-btn" class="btn sm ghost">Test connection</button>
                  <span id="chk-seerr" class="tiny muted"></span>
                </div>
                <!-- Phase 282 (owner decision 2026-10-04) — a standing hint, shown always; no Seerr call detects the setting. -->
                <div id="seerr-hide-hint" class="hint" style="margin-top:6px">Seerr's "Hide requested media" only hides titles in Seerr's own pages; Ravilo's Request rows and suggestions still show them.</div>
              </div>
            </div>

            <div class="card set-section" id="sect-bazarr" data-tab="downloads">
              <div class="row center"><h3 style="font-size:1.05rem;margin:0;">Bazarr</h3><span class="badge info" style="margin-left:8px;">subtitles</span><span class="spacer"></span><span class="muted tiny">enable</span><span id="bazarr-enabled-toggle" class="toggle" style="cursor:pointer"></span></div>
              <div class="tiny muted" style="margin:8px 0 0;">Optional. Jellystructure <strong>stores nothing about subtitles</strong> — it reads Bazarr live and issues commands to it. Bazarr keeps owning providers, scoring and language profiles; matched to titles by IMDb/TVDB id, same as Radarr/Sonarr.</div>
              <div id="bazarr-on" style="display:none;margin-top:14px">
                <div class="field"><label>Bazarr URL</label><input id="bazarr-url" class="input" type="url" placeholder="http://bazarr:6767" style="width:100%"></div>
                <div class="field"><label>API key <span id="bazarr-key-badge" style="display:none;margin-left:8px"></span></label>
                  <div style="display:flex;gap:8px;align-items:center">
                    <input id="bazarr-key" class="input" type="password" style="flex:1;min-width:0">
                    <button id="bazarr-key-reveal" type="button" class="btn sm ghost" style="flex:none">Show</button>
                  </div>
                  <span class="hint">Bazarr → Settings → General → Security → API Key. Leave it blank to keep the saved key.</span>
                </div>
                <div style="display:flex;align-items:center;gap:8px;margin-bottom:10px">
                  <button id="bazarr-test-btn" class="btn sm ghost">Test connection</button>
                  <span id="chk-bazarr" class="tiny muted"></span>
                </div>
                <div class="row center" style="margin-top:2px"><span class="tiny">Auto-search when new media is added</span><span class="spacer"></span><span id="bazarr-autosearch-toggle" class="toggle" style="cursor:pointer"></span></div>
                <div class="row center" style="margin-top:8px"><span class="tiny">Show subtitle history on title pages</span><span class="spacer"></span><span id="bazarr-history-toggle" class="toggle" style="cursor:pointer"></span></div>
                <!-- Phase 273 — does each subtitle fit its video, and what jellystructure asks Bazarr to do about it. -->
                <div id="subcheck-block" style="margin-top:16px;border-top:1px solid var(--line);padding-top:14px">
                  <div class="row center"><b style="font-size:.92rem">Subtitles that fit their video</b><span class="spacer"></span><span id="subcheck-mode-badge"></span></div>
                  <div class="tiny muted" style="margin:6px 0 10px;line-height:1.6">jellystructure checks every subtitle beside a video against the video itself, and steers Bazarr until it fits: it asks Bazarr to sync one that is out of time, gives one filed under the wrong episode to the right one, and has Bazarr replace one that belongs to another video. Rather nothing than wrong: a subtitle for another video is never offered to a viewer.</div>
                  <div class="tiny muted" style="margin:0 0 12px">What to do when a subtitle does not fit is set under <a href="#/settings?tab=processing">Processing ▸ Subtitles</a>.</div>
                  <div class="field"><label for="subcheck-budget">Subtitle downloads jellystructure may cause a day</label>
                    <input id="subcheck-budget" class="input" type="number" min="0" max="1000" style="width:120px">
                    <span class="hint">Each replacement makes Bazarr download from its provider. OpenSubtitles VIP allows 1,000 a day.</span>
                  </div>
                  <div class="field"><label for="subcheck-reach">Address Bazarr reaches jellystructure at</label>
                    <input id="subcheck-reach" class="input" type="url" placeholder="Blank = the address the Jellyfin webhook uses" style="width:100%">
                    <span class="hint">Goes into the command Bazarr runs after each download.</span>
                  </div>
                  <div style="display:flex;align-items:center;gap:8px"><button id="subcheck-save" class="btn sm">Save</button><span id="subcheck-save-out" class="tiny muted"></span></div>
                  <div id="subcheck-would" class="tiny" style="margin-top:10px;line-height:1.6"></div>
                  <div id="subcheck-hook" class="tiny" style="margin-top:12px;line-height:1.6"></div>
                  <div id="subcheck-advisor"></div>
                </div>
              </div>
            </div>

            <div class="card set-section" id="sect-request-lang" data-tab="downloads">
              <div class="row center"><h3 style="font-size:1.05rem;margin:0;">Request languages</h3><span class="badge info" style="margin-left:8px;">Nordic / Danish etc.</span></div>
              <div class="tiny muted" style="margin:8px 0 14px;">Lets a viewer request a title in a chosen language (e.g. <b>Dansk / Nordic</b> vs <b>Original</b>) — Jellystructure auto-creates a matching custom format + quality profile in Radarr/Sonarr so the grab lands the right release. See the Ravilo config editor's Request tab for each viewer's default.</div>
              <div id="rl-rows"></div>
              <button id="rl-add" class="btn sm ghost" style="margin-top:8px">+ Add language</button>
              <div class="field" style="margin-top:14px"><label>Kids default</label>
                <select id="rl-kids-default" class="input" style="max-width:260px"></select>
                <span class="hint">Which language a Kids-profile TV requests in, unless the viewer has their own default set.</span>
              </div>
              <div style="display:flex;align-items:center;gap:8px;margin-top:14px">
                <button id="rl-preview-btn" class="btn sm ghost">Preview</button>
                <button id="rl-provision-btn" class="btn sm">Set up profiles in Radarr/Sonarr</button>
                <span id="chk-rl" class="tiny muted"></span>
              </div>
              <div id="rl-plan" style="margin-top:10px;display:none"></div>
            </div>

            <div class="card set-section" id="sect-ingest" data-tab="downloads">
              <div style="display:flex;align-items:center;gap:10px;margin-bottom:6px">
                <h3 style="font-size:1rem;margin:0">Realtime ingest</h3>
                <span id="ingest-status-badge" class="badge" style="font-size:.7rem;background:var(--fill-2)">…</span>
              </div>
              <p class="hint" style="margin:0 0 12px">New imports reach Ravilo within minutes instead of waiting for the next scheduled scan. Jellyfin's own <b>Webhook plugin</b> notifies this install the moment it has finished identifying a new movie or episode.</p>

              <div id="ingest-jellyfin-card"><span class="muted tiny">Loading…</span></div>

              <div class="field" style="margin-top:14px">
                <label>Where Jellyfin should reach this install</label>
                <div style="display:flex;gap:8px">
                  <input id="ingest-reach-url" class="input mono input-fs78" type="text" placeholder="http://192.0.2.10:9505" style="width:100%;">
                  <button id="ingest-reach-url-save" class="btn sm ghost">Save</button>
                </div>
                <span class="hint">The address <b>Jellyfin itself</b> can reach — not necessarily what your browser sees here. Required before "Set up Jellyfin webhook" can complete.</span>
                <span class="tiny" id="ingest-reach-url-msg" style="margin-left:8px"></span>
              </div>

              <div class="hint" id="ingest-webhook-detail" style="margin-top:10px"></div>
              <div class="hint" id="ingest-listener-detail" style="margin-top:4px"></div>
            </div>

            <div class="card set-section" id="sect-notifications" data-tab="notifications">
              <h3 style="font-size:1rem;margin:0 0 14px">Notifications</h3>
              <div class="field">
                <label>Webhook URL</label>
                <input id="notif-webhook" class="input" type="url" placeholder="https://…/webhook" style="width:100%">
                <span class="hint">POST with JSON body; leave blank to disable webhooks</span>
                <!-- Phase 221 (FR-221-2) — the standing delivery line: last delivery, ok/failed, reason. -->
                <span class="hint" id="notif-webhook-status" style="display:block;margin-top:4px"></span>
              </div>
              <div style="margin-bottom:12px">
                <button id="notif-test-btn" class="btn sm ghost">Test</button>
                <span id="notif-test-result" class="tiny muted" style="margin-left:8px"></span>
              </div>
              <!-- Phase 221 (FR-221-3/4) — advisor-style findings; empty while deliveries succeed. -->
              <div id="notif-findings"></div>
              <div style="font-size:.83rem;font-weight:500;margin-bottom:8px;color:var(--ink-soft)">Fire for…</div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">
                <span style="font-size:.9rem">Scan finished</span>
                <span id="notif-scan-done-toggle" class="toggle" style="cursor:pointer"></span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">
                <div>
                  <span style="font-size:.9rem">No TMDB match found</span>
                  <div class="hint" style="margin-top:2px">Fires once per scan if any items remain unmatched</div>
                </div>
                <span id="notif-no-match-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">
                <span style="font-size:.9rem">Track write failed</span>
                <span id="notif-write-failed-toggle" class="toggle" style="cursor:pointer"></span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">
                <span style="font-size:.9rem">Drift detected</span>
                <span id="notif-drift-toggle" class="toggle" style="cursor:pointer"></span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between">
                <span style="font-size:.9rem">Server recovered from a crash</span>
                <span id="notif-crash-toggle" class="toggle" style="cursor:pointer"></span>
              </div>
            </div>

${aiSectionHtml()}
            <div class="card set-section" id="sect-advanced" data-tab="advanced">
              <h3 style="font-size:1rem;margin:0 0 10px">Advanced</h3>
              <div class="field">
                <label>TV image cache size (MB)</label>
                <input id="tv-image-cache" class="input" type="number" min="0" max="1000000" style="width:110px">
                <span class="hint">Disk cache for Ravilo TV artwork (the image proxy). <strong>0 = unlimited.</strong> Once over the cap the oldest images are evicted. Applies live — no restart.</span>
              </div>
              <hr class="dash">
              <!-- Phase 317 (FR-317-13) — Settings holds settings only (285 FR-285-12): the switch, the
                   address, and ONE status line the server writes. No counts, no sweep button. -->
              <div style="font-size:.83rem;font-weight:500;margin:14px 0 8px;color:var(--ink-soft)">A/V sync</div>
              <div style="display:flex;align-items:center;justify-content:space-between">
                <div>
                  <span style="font-size:.9rem">Measure whether the sound is in step with the picture</span>
                  <div class="hint" style="margin-top:2px">Needs the <span class="mono">avsync</span> sidecar (<span class="mono">docker-compose.avsync.yml</span>) and a GPU. It follows the lips against the speech — nothing in a file's own header can find this. Off means nothing is measured and nothing is counted.</div>
                </div>
                <span id="avsync-enabled-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
              </div>
              <div id="avsync-on" style="display:none;margin-top:10px">
                <div class="field">
                  <label>Sidecar address</label>
                  <input id="avsync-url" class="input" type="url" placeholder="http://avsync:8000" style="width:100%">
                  <span class="hint">On the compose network. Every library root must be mounted there at the same path as here — the status line below says so when one is missing.</span>
                </div>
                <div class="field">
                  <label>Timeout per file (seconds)</label>
                  <input id="avsync-timeout" class="input" type="number" min="5" max="3600" style="width:110px">
                  <span class="hint">One file is three 45-second windows, about 8 seconds on a free card.</span>
                </div>
              </div>
              <!-- Phase 317 (FR-317-16, amendment 2026-10-12) — OUTSIDE #avsync-on: the status line is the
                   one place that says WHY nothing is being measured, so a card whose switch is off must not
                   go silent on the question. Nested in the hidden block, the server's "Off — nothing is
                   measured and nothing is counted." was unreachable. -->
              <div id="avsync-status" class="tiny muted" style="margin-top:10px">Checking…</div>
              <hr class="dash">
              <!-- Phase 314 (FR-314-15, DEB-875) — the Dolby Vision version's home. Settings holds the setting
                   only: the kind's own switch lives on the Libraries card, and this is the path it needs. -->
              <div style="font-size:.83rem;font-weight:500;margin:14px 0 8px;color:var(--ink-soft)">Dolby Vision versions</div>
              <div class="field">
                <label>Versions library folder</label>
                <input id="dv-versions-root" class="input" type="text" placeholder="/mnt/media/jellyfin/versions" style="width:100%">
                <span class="hint">Where a Dolby Vision 8.1 version is written, <strong>as this server sees it</strong> — the same path as a library's <em>local path</em>, not the name Jellyfin uses. Jellyfin's name for the same folder goes on the <strong>Libraries</strong> card, on that library's row: without it the version cannot be grouped and the kind refuses to run. The folder must be its own Jellyfin library, and <strong>no Radarr or Sonarr root folder may hold it</strong> in Jellyfin's view — Jellyfin groups the version with the film itself, and Radarr never sees a file to import. Left empty, the kind cannot run: beside the original, Radarr takes the version for the film's own file and nothing can put that back. Every viewer's home screen keeps that library hidden automatically; an account that cannot see it is named in the log, never granted access. <strong>Saving a new folder here asks Jellyfin to validate its libraries once</strong> — a library Jellyfin has never scanned cannot resolve its own first version at all, so that one validation is part of configuring this and is the only scan the kind ever causes.</span>
              </div>
              <hr class="dash">
              <div style="font-size:.83rem;font-weight:500;margin:14px 0 8px;color:var(--ink-soft)">Memory budget calculator (Phase 215)</div>
              <p class="hint" style="margin:0 0 10px">Enter how much of this host's memory the media stack (jellystructure + Jellyfin) may use, and get back exact changes — a Jellyfin <code>mem_limit</code>, a <code>/dev/shm</code> cap, a swappiness setting. Suggest-only: nothing here writes to Jellyfin, edits a compose file, or runs a sysctl. Page cache is never counted as spare capacity.</p>
              <div class="field">
                <label>Budget for jellystructure + Jellyfin (GB)</label>
                <input id="mem-budget-input" class="input" type="number" min="1" max="1000" step="0.5" style="width:110px">
                <button id="mem-budget-calc-btn" class="btn sm ghost" style="margin-left:8px">Calculate</button>
              </div>
              <div id="mem-budget-output"></div>

              <div style="border:1px solid var(--bad);border-radius:8px;padding:14px 16px;margin-top:14px">
                <div style="font-size:.9rem;font-weight:600;color:var(--bad);margin-bottom:4px">Danger zone</div>
                <p class="hint" style="margin:0 0 12px">Permanently deletes all scanned media data and resets scan state. Your media files and NFOs on disk are not touched. You will need to run a full scan afterwards.</p>
                <button id="clear-all-data-btn" class="btn sm" style="background:var(--bad);color:#fff;border-color:var(--bad)">Clear all scanned data</button>
                <span id="clear-all-msg" class="tiny muted" style="margin-left:10px;display:none"></span>
              </div>
            </div>

          </div>

          <div class="card" style="width:300px;flex-shrink:0">
            <h3 style="font-size:1rem;margin:0 0 10px">config.toml preview</h3>
            <pre class="log" id="toml-preview" style="max-height:480px;font-size:.73rem;line-height:1.5"></pre>
          </div>
        </div>
        <div class="set-bar" id="set-bar" role="status"></div>
    """.trimIndent()

    scope.launch {
        val response = ConfigApi.get()
        // DEB-9469 — populateForm launches the no-match-series fetch on settingsScope, which attachListeners used to set only afterwards,
        // so on a fresh page load that launch was a silent no-op.
        settingsScope = scope
        if (response != null) populateForm(response)
        installLanguagePickerById("fallback-language")
        attachListeners(scope)
        if (response != null) settingsRebaseline()   // DEB-8240 (FR-2) — what the server sent is what "unsaved" is measured from
    }
    scope.launch { loadApiKeysCard(scope) }
    scope.launch { loadMonitorTokensCard(scope) }   // DEB-8533 (FR-1)
    wireMusicProvidersCard(scope)   // Phase 276 (FR-276-8)
    scope.launch { loadIngestCard() }

    wireSettingsTabs(container)
    wireSettingsUnsaved(container, scope)   // DEB-8240 (FR-2, FR-3, FR-5)
    showTab(query["tab"]) // Phase 55 — URL-addressable tab (?tab=…), defaults to connections
}

/** Left-nav button with a hidden failure badge (Phase: health-check bubbling). */
// Phase 54 — one Radarr/Sonarr box (enable toggle + URL + masked key + test chip + import + rescan).
private fun arrBoxHtml(kind: String, label: String, kindBadge: String, urlPlaceholder: String): String = """
              <div class="box" style="border:1px solid var(--line);border-radius:8px;padding:14px 16px;margin-bottom:14px">
                <div style="display:flex;align-items:center;justify-content:space-between">
                  <div style="display:flex;align-items:center;gap:8px">
                    <span style="font-size:.92rem;font-weight:600">$label</span>
                    <span class="badge" style="font-size:.68rem;background:var(--fill-2)">$kindBadge</span>
                  </div>
                  <span id="$kind-enabled-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
                </div>
                <div id="$kind-on" style="display:none;margin-top:12px">
                  <div class="field"><label>$label URL</label><input id="$kind-url" class="input" type="url" placeholder="$urlPlaceholder" style="width:100%"></div>
                  <div class="field"><label>API key <span id="$kind-key-badge" style="display:none;margin-left:8px"></span></label>
                    <div style="display:flex;gap:8px;align-items:center">
                      <input id="$kind-key" class="input" type="password" style="flex:1;min-width:0">
                      <button id="$kind-key-reveal" type="button" class="btn sm ghost" style="flex:none">Show</button>
                    </div>
                    <span class="hint">$label → Settings → General → API Key. The saved key is pre-filled — clear it to remove.</span></div>
                  <div style="display:flex;align-items:center;gap:8px;margin-bottom:10px">
                    <button id="$kind-test-btn" class="btn sm ghost">Test connection</button>
                    <span id="chk-$kind" class="tiny muted"></span>
                  </div>
                  <div style="margin-bottom:10px">
                    <button id="$kind-import-btn" class="btn sm ghost arr-import">Import root folders → libraries</button>
                    <div id="$kind-roots" class="tiny muted" style="margin-top:6px"></div>
                  </div>
                  <div style="display:flex;align-items:center;justify-content:space-between">
                    <div><span style="font-size:.9rem">Rescan in $label after writes</span><div class="hint" style="margin-top:2px">Refreshes $label's MediaInfo after a track edit (best-effort)</div></div>
                    <span id="$kind-rescan-toggle" class="toggle" style="cursor:pointer;flex-shrink:0;margin-left:12px"></span>
                  </div>
                </div>
              </div>
"""

/** The tabs, in the order the rail and the phone strip draw them, with the words on them. */
internal val SETTINGS_TAB_LABELS = linkedMapOf(
    "connections" to "Connections", "libraries" to "Libraries", "processing" to "Processing", "metadata" to "Metadata",
    "downloads" to "Download tools", "notifications" to "Notifications", "ai" to "AI", "advanced" to "Advanced",
)

/** DEB-8240 (FR-1) — the phone's one row of chips. The red count is the same `nav-badge` node the rail carries, so [applyHealthFailures] fills both. */
private fun settingsTabStripHtml(): String =
    """<div class="set-tabwrap"><div class="set-tabs" role="tablist">${SETTINGS_TAB_LABELS.entries.joinToString("") { (tab, label) ->
        """<button data-tab="$tab" class="set-tab" role="tab"><span>$label</span><span class="nav-badge" data-badge="$tab" style="display:none"></span></button>"""
    }}</div></div>"""

private fun settingsNavItemHtml(tab: String, label: String): String =
    """<button data-tab="$tab" class="settings-nav-item" style="display:flex;align-items:center;gap:6px;background:none;border:none;text-align:left;padding:5px 8px;border-radius:5px;font-size:.85rem;cursor:pointer;color:var(--ink-soft);"><span style="flex:1">$label</span><span class="nav-badge" data-badge="$tab" style="display:none;background:var(--bad);color:#fff;border-radius:99px;padding:0 6px;font-size:.7rem;font-weight:600;flex-shrink:0"></span></button>"""

// Maps a HealthCheck.name to the settings section that owns it, for failure bubbling.
private val HEALTH_CHECK_SECTION = mapOf(
    "Jellyfin" to "sect-connections",
    "TMDB API key" to "sect-connections",
    "Disk space" to "sect-scanning",
    "mkvpropedit" to "sect-scanning",
    "ffprobe" to "sect-scanning",
    // Phase 318 (FR-318-2) — the name is CharacterEncoding.CHECK_NAME. Owned by the same section as
    // mkvpropedit because it is the reason mkvpropedit can be found, run, and still refuse a third of
    // the library. Without this row the check renders in the list and bubbles no badge, which is the
    // exact failure mode the phase exists to end.
    "Character encoding" to "sect-scanning",
    "Radarr" to "sect-arr",
    "Sonarr" to "sect-arr",
)
private fun healthCheckSection(checkName: String): String? =
    HEALTH_CHECK_SECTION[checkName]
        ?: if (checkName.startsWith("Jellyfin library:")) "sect-libraries" else null

// Phase 55 — which tab owns each settings section (for tab show/hide + health-badge bubbling).
private val SECTION_TAB = mapOf(
    "sect-connections" to "connections",
    "sect-libraries" to "libraries",
    "sect-scanning" to "libraries",
    "sect-metadata" to "metadata",
    "sect-crossseed" to "downloads",
    "sect-arr" to "downloads",
    "sect-seerr" to "downloads",
    "sect-bazarr" to "downloads",
    "sect-request-lang" to "downloads",
    "sect-notifications" to "notifications",
    "sect-advanced" to "advanced",
)
// Phase 217 — the phase-162 tab is gone; its old `?tab=` value is unknown and the Phase-55 contract sends it to the default.

internal val SETTINGS_TABS = listOf("connections", "libraries", "processing", "metadata", "downloads", "notifications", "ai", "advanced")   // Phase 270 — "ai"

private fun applyHealthFailures(failsBySection: Map<String, Int>) {
    // Phase 55 — bubble section failures up to their owning tab.
    val failsByTab = mutableMapOf<String, Int>()
    for ((sect, n) in failsBySection) {
        if (n <= 0) continue
        val tab = SECTION_TAB[sect] ?: continue
        failsByTab[tab] = (failsByTab[tab] ?: 0) + n
    }
    // Per-tab nav badges
    document.querySelectorAll(".nav-badge").let { nodes ->
        for (i in 0 until nodes.length) {
            val badge = nodes.item(i) as? HTMLElement ?: continue
            val tab = badge.getAttribute("data-badge") ?: continue
            val n = failsByTab[tab] ?: 0
            if (n > 0) { badge.textContent = n.toString(); badge.style.display = "inline-block" }
            else badge.style.display = "none"
        }
    }
    // Top "Test connections" button danger state + count
    val total = failsBySection.values.sum()
    val btn = document.getElementById("test-connections") as? HTMLElement
    val issues = document.getElementById("test-conn-issues") as? HTMLElement   // DEB-8240 (FR-9.3) — its own node, so a phone can drop it and keep the pill
    val countEl = document.getElementById("test-conn-count") as? HTMLElement
    if (total > 0) {
        issues?.classList?.add("on")
        countEl?.let { it.textContent = total.toString(); it.style.display = "inline-block" }
        btn?.style?.setProperty("border-color", "var(--bad)")
        btn?.style?.setProperty("color", "var(--bad)")
    } else {
        issues?.classList?.remove("on")
        countEl?.style?.display = "none"
        btn?.style?.removeProperty("border-color")
        btn?.style?.removeProperty("color")
    }
    // Phase 55 — switch to the first failing tab (was: smooth-scroll to the section).
    if (total > 0) {
        val firstSect = failsBySection.entries.firstOrNull { it.value > 0 }?.key
        firstSect?.let { SECTION_TAB[it] }?.let { showTab(it) }
    }
}

private var overwriteNfo = false
private var fetchImages = true
private var tellJellyfin = true
private var signInSsoOnly = false   // DEB-6523 (FR-1)
private var scanWorkers = 1
private var jobWorkers = 2
// Phase 254 — no control (TOML only). Phase 261 retired it: read once, at the first boot after 261, to decide
// whether the seeded verify_files / check_track_lengths pipeline steps start on. Still carried through so a
// Settings save round-trips the file unchanged.
private var verifyFiles = true
private var scanThreads = 4
private var scanEpisodeCap = 0
private var tvImageCacheMb = 2048
private var effectiveScanThreads = 4
private var libraryMappings: MutableList<LibraryMapping> = mutableListOf()
/** DEB-9433 (FR-5) — per library id, the series the scan left out of a library kept out of matching. */
private var noMatchSeriesCounts: Map<String, Int> = emptyMap()
/** DEB-9433 (FR-4) — the libraries kept out of matching as the server last held them, so a save knows which ones it just switched on. */
private var keptOutOnServer: Set<String> = emptySet()
private var qbEnabled = false
private var qbNoAuth = false
private var qbThrottleWhilePlaying = false
private var deferWhilePlaying = true
private var qbPathMappings: MutableList<QBittorrentPathMapping> = mutableListOf()
private var radarrEnabled = false
private var radarrRescan = true
private var sonarrEnabled = false
private var sonarrRescan = true
private var lidarrEnabled = false   // Phase 284
private var lidarrRescan = true
private var seerrEnabled = false
// Phase 218 — Chromecast card state (mirrors the bazarr pattern above).
private var ccEnabled = false
private var ccMaxSessions = 2
private var ccShowSteps = true
private var bazarrEnabled = false
// Phase 317 (FR-317-13) — the A/V sync sidecar (Settings → Advanced); the url/timeout live in their inputs.
private var avSyncEnabled = false
private var bazarrAutoSearch = false
private var bazarrShowHistory = true
// Phase 139 — request-language intents (rebuilt into the DOM on every change; simple list, no
// drag-reorder — order doesn't affect behaviour here the way it does for content rows/feeds).
private val requestLanguageIntents: MutableList<RequestLanguageIntent> = mutableListOf()
private var requestLanguageKidsDefault: String? = null
private var notifScanDone = true
private var notifNoMatch = false
private var notifWriteFailed = true
private var notifDrift = false
private var notifCrash = true
// DEB-1664 (FR-2.5) — the legacy pipeline and schedule are not edited here any more (Settings ▸ Processing edits `[processing]`).
// They are sent back exactly as the server last gave them, so a save that did not touch them does not look to the server as if it had.
private var legacyPipeline: List<PipelineStep> = emptyList()
private var legacySchedule = ""
private var settingsScope: CoroutineScope? = null

// Phase 106 — age-rating region cascade (ordered ISO-3166-1 codes; empty = feature off).
private val ageRatingCascade: MutableList<String> = mutableListOf()
private var rcDragFrom: String? = null

internal fun populateForm(response: ConfigResponse) {
    val config = response.config
    effectiveScanThreads = response.effectiveScanThreads
    populateAi(config.ai)   // Phase 270

    setInputValue("jellyfin-url", config.apiKeys.jellyfinUrl)
    // Security fix (2026-08-02 review, finding H3) — GET /config now masks secrets with a "##KEEP##"
    // sentinel rather than sending the real value, so this must NOT be pushed into the input (it'd
    // show the literal placeholder text instead of the token). Leave the field blank — matching the
    // qb-password/radarr-key/sonarr-key/seerr-key pattern below — and show a "stored" indicator
    // instead; readForm() below already treats a blank field as "keep the stored value".
    setStoredBadgeById("jf-token-badge", config.apiKeys.jellyfinToken.isNotBlank())
    setArrKeyBadge("tmdb", config.apiKeys.tmdbV3Key.isNotBlank())
    setInputValue("fallback-language", config.languageRules.fallbackLanguage)

    ageRatingCascade.clear()
    ageRatingCascade.addAll(config.metadata.ageRatingCascade)
    renderAgeRatingCascade()

    // Phase 136 — Jellyseerr/Overseerr (API key left blank; "(unchanged)" placeholder, ##KEEP## on save)
    val seerr = config.seerr
    seerrEnabled = seerr?.enabled ?: false
    updateToggle("seerr-enabled-toggle", seerrEnabled)
    // Security fix (H3): the apiKey value is now the "##KEEP##" mask sentinel, not the real key — do
    // not push it into the input (see the jellyfin-token/tmdb-key comment above for why).
    if (seerr != null) { setInputValue("seerr-url", seerr.url) }
    setArrKeyBadge("seerr", (seerr?.apiKey ?: "").isNotBlank())
    (document.getElementById("seerr-on") as? HTMLElement)?.style?.display = if (seerrEnabled) "block" else "none"

    // Phase 157 — Bazarr (same "##KEEP##"-mask + blank-key pattern as Seerr above).
    val bazarr = config.bazarr
    bazarrEnabled = bazarr?.enabled ?: false
    bazarrAutoSearch = bazarr?.autoSearchOnAdd ?: false
    bazarrShowHistory = bazarr?.showHistoryOnTitle ?: true
    updateToggle("bazarr-enabled-toggle", bazarrEnabled)
    updateToggle("bazarr-autosearch-toggle", bazarrAutoSearch)
    updateToggle("bazarr-history-toggle", bazarrShowHistory)
    if (bazarr != null) { setInputValue("bazarr-url", bazarr.url) }
    setArrKeyBadge("bazarr", (bazarr?.apiKey ?: "").isNotBlank())
    (document.getElementById("bazarr-on") as? HTMLElement)?.style?.display = if (bazarrEnabled) "block" else "none"

    // Phase 218 — Chromecast.
    val cc = config.chromecast
    ccEnabled = cc?.enabled ?: false
    ccMaxSessions = (cc?.maxSessions ?: 2).takeIf { it in 1..5 } ?: 2
    updateToggle("cc-toggle", ccEnabled)
    setInputValue("cc-appid", cc?.appId ?: "")
    // The page's own origin is the natural default for the public address, but only as a pre-fill the
    // admin saves — the reachability check never trusts it (FR-218-5).
    // Phase 227 — the root key; an old response may still carry the nested one (pre-migration server).
    setInputValue("pub-url", config.publicUrl.ifBlank { cc?.publicUrl.orEmpty() })
    setInputValue("pw-change-url", config.passwordChangeUrl)   // DEB-1854 (FR-4)
    renderPasswordChangeHint()
    setInputValue("ravilo-web-url", config.raviloWebUrl)   // DEB-2233 (FR-1)
    setInputValue("jellyfin-internal-url", config.jellyfinInternalUrl)
    renderServiceAddressHints()
    signInSsoOnly = config.signInSsoOnly   // DEB-6523 (FR-1)
    updateToggle("sign-in-sso-only-toggle", signInSsoOnly)
    showSignInSsoOnlyError(null)
    renderPublicAddress()
    (document.getElementById("cc-max") as? HTMLElement)?.textContent = ccMaxSessions.toString()
    renderChromecastState()

    // Phase 139 — request-language intents (Original/Dansk-Nordic etc.)
    requestLanguageIntents.clear()
    requestLanguageIntents.addAll(config.requestLanguage.intents)
    requestLanguageKidsDefault = config.requestLanguage.kidsDefault
    renderRequestLanguageRows()

    overwriteNfo = config.behavior.overwriteNfo
    fetchImages = config.behavior.fetchImages
    tellJellyfin = config.behavior.tellJellyfin
    scanWorkers = config.behavior.scanWorkers
    jobWorkers = config.behavior.jobWorkers
    verifyFiles = config.behavior.verifyFiles
    scanThreads = config.behavior.scanThreads
    scanEpisodeCap = config.behavior.scanEpisodeCap
    tvImageCacheMb = config.behavior.tvImageCacheMb
    updateToggle("overwrite-nfo-toggle", overwriteNfo)
    updateToggle("fetch-images-toggle", fetchImages)
    updateToggle("tell-jellyfin-toggle", tellJellyfin)
    setInputValue("scan-workers", scanWorkers.toString())
    setInputValue("job-workers", jobWorkers.toString())
    setInputValue("scan-threads", scanThreads.toString())
    setInputValue("scan-episode-cap", scanEpisodeCap.toString())
    setInputValue("tv-image-cache", tvImageCacheMb.toString())
    // Phase 317 (FR-317-13)
    avSyncEnabled = config.avsync.enabled
    updateToggle("avsync-enabled-toggle", avSyncEnabled)
    setInputValue("avsync-url", config.avsync.url)
    setInputValue("avsync-timeout", config.avsync.timeoutS.toString())
    setInputValue("dv-versions-root", config.fileFix.dvVersionsRoot)
    (document.getElementById("avsync-on") as? HTMLElement)?.style?.display = if (avSyncEnabled) "block" else "none"
    updateRestartBanner()
    deferWhilePlaying = config.scan.deferWhilePlaying
    updateToggle("defer-while-playing-toggle", deferWhilePlaying)

    libraryMappings = config.libraries.toMutableList()
    keptOutOnServer = config.libraries.filter { it.keptOutOfMatching() }.map { it.jellyfinId }.toSet()
    if (libraryMappings.isNotEmpty()) {
        renderLibraryList()
        settingsScope?.launch {
            // DEB-9458 (DEB-9433 FR-5) — the "n series here are not indexed" line must be on the card of a normal visit, not only after
            // Fetch libraries, so the counts are asked here too; the cards are drawn again only when a kept-out library has some.
            if (keptOutOnServer.isNotEmpty()) {
                val counts = ConfigApi.getNoMatchSeries()
                if (counts != noMatchSeriesCounts) { noMatchSeriesCounts = counts; renderLibraryList() }
            }
            renderJellyfinAdvisor()
        }
    }

    val qb = config.qbittorrent
    qbEnabled = qb?.enabled ?: false
    qbNoAuth = qb?.noAuth ?: false
    qbThrottleWhilePlaying = qb?.throttleWhilePlaying ?: false
    qbPathMappings = (qb?.pathMappings ?: emptyList()).toMutableList()
    updateToggle("qb-enabled-toggle", qbEnabled)
    updateToggle("qb-no-auth-toggle", qbNoAuth)
    updateToggle("qb-throttle-toggle", qbThrottleWhilePlaying)
    if (qb != null) {
        setInputValue("qb-url", qb.url)
        setInputValue("qb-username", qb.username)
        setInputValue("qb-cache-ttl", if (qb.seedingCacheTtl == 600L) "" else qb.seedingCacheTtl.toString())
    }
    val qbFields = document.getElementById("qb-fields") as? HTMLElement
    qbFields?.style?.display = if (qbEnabled) "block" else "none"
    val qbCredFields = document.getElementById("qb-credential-fields") as? HTMLElement
    qbCredFields?.style?.display = if (qbNoAuth) "none" else "block"
    renderQbPathMappings()

    // Phase 54 — Radarr / Sonarr (API key left blank; "(unchanged)" placeholder, ##KEEP## on save)
    val radarr = config.radarr
    radarrEnabled = radarr?.enabled ?: false
    radarrRescan = radarr?.rescanAfterWrite ?: true
    updateToggle("radarr-enabled-toggle", radarrEnabled)
    updateToggle("radarr-rescan-toggle", radarrRescan)
    // Security fix (H3): apiKey is now the "##KEEP##" mask sentinel — do not push it into the input.
    if (radarr != null) { setInputValue("radarr-url", radarr.url) }
    setArrKeyBadge("radarr", (radarr?.apiKey ?: "").isNotBlank())
    (document.getElementById("radarr-on") as? HTMLElement)?.style?.display = if (radarrEnabled) "block" else "none"
    val sonarr = config.sonarr
    sonarrEnabled = sonarr?.enabled ?: false
    sonarrRescan = sonarr?.rescanAfterWrite ?: true
    val lidarr = config.lidarr   // Phase 284
    lidarrEnabled = lidarr?.enabled ?: false
    lidarrRescan = lidarr?.rescanAfterWrite ?: true
    updateToggle("lidarr-enabled-toggle", lidarrEnabled)
    updateToggle("lidarr-rescan-toggle", lidarrRescan)
    if (lidarr != null) { setInputValue("lidarr-url", lidarr.url) }
    setArrKeyBadge("lidarr", (lidarr?.apiKey ?: "").isNotBlank())
    (document.getElementById("lidarr-on") as? HTMLElement)?.style?.display = if (lidarrEnabled) "block" else "none"
    updateToggle("sonarr-enabled-toggle", sonarrEnabled)
    updateToggle("sonarr-rescan-toggle", sonarrRescan)
    // Security fix (H3): apiKey is now the "##KEEP##" mask sentinel — do not push it into the input.
    if (sonarr != null) { setInputValue("sonarr-url", sonarr.url) }
    setArrKeyBadge("sonarr", (sonarr?.apiKey ?: "").isNotBlank())
    (document.getElementById("sonarr-on") as? HTMLElement)?.style?.display = if (sonarrEnabled) "block" else "none"

    notifScanDone = config.behavior.notifyOnScanDone
    notifNoMatch = config.behavior.notifyOnNoMatch
    notifWriteFailed = config.behavior.notifyOnWriteFailed
    notifDrift = config.behavior.notifyOnDrift
    notifCrash = config.behavior.notifyOnCrash
    setInputValue("notif-webhook", config.behavior.notificationsWebhook)
    updateToggle("notif-scan-done-toggle", notifScanDone)
    updateToggle("notif-no-match-toggle", notifNoMatch)
    updateToggle("notif-write-failed-toggle", notifWriteFailed)
    updateToggle("notif-drift-toggle", notifDrift)
    updateToggle("notif-crash-toggle", notifCrash)

    legacyPipeline = config.scan.pipeline
    legacySchedule = config.scanSchedule
    populateProcessing(config)

    refreshTomlPreview(config)
}

private suspend fun populateToolChips() {
    val chipEl = document.getElementById("tool-status-chip") as? HTMLElement ?: return
    val report = ConfigApi.getHealthFull() ?: return
    val tools = listOf("ffmpeg", "ffprobe", "mkvpropedit")
    val chips = tools.joinToString("") { name ->
        val check = report.checks.find { it.name == name }
        val cls = if (check?.ok == true) "ok" else "bad"
        """<span class="badge $cls" style="font-size:.72rem;margin-right:4px">$name</span>"""
    }
    chipEl.innerHTML = chips
}

private fun attachListeners(scope: CoroutineScope) {
    settingsScope = scope
    scope.launch { populateToolChips() }
    document.getElementById("overwrite-nfo-toggle")?.addEventListener("click") {
        overwriteNfo = !overwriteNfo
        updateToggle("overwrite-nfo-toggle", overwriteNfo)
        refreshTomlPreview(readForm())
    }
    document.getElementById("fetch-images-toggle")?.addEventListener("click") {
        fetchImages = !fetchImages
        updateToggle("fetch-images-toggle", fetchImages)
        refreshTomlPreview(readForm())
    }
    document.getElementById("sign-in-sso-only-toggle")?.addEventListener("click") {
        signInSsoOnly = !signInSsoOnly
        updateToggle("sign-in-sso-only-toggle", signInSsoOnly)
        showSignInSsoOnlyError(null)
        refreshTomlPreview(readForm())
    }
    document.getElementById("tell-jellyfin-toggle")?.addEventListener("click") {
        tellJellyfin = !tellJellyfin
        updateToggle("tell-jellyfin-toggle", tellJellyfin)
        refreshTomlPreview(readForm())
    }
    document.getElementById("defer-while-playing-toggle")?.addEventListener("click") {
        deferWhilePlaying = !deferWhilePlaying
        updateToggle("defer-while-playing-toggle", deferWhilePlaying)
        refreshTomlPreview(readForm())
    }
    wireAgeRatingCascade()

    listOf("jellyfin-url", "jellyfin-token", "tmdb-key", "fallback-language").forEach { id ->
        document.getElementById(id)?.addEventListener("input") {
            refreshTomlPreview(readForm())
        }
    }

    document.getElementById("scan-workers")?.addEventListener("input") {
        scanWorkers = (document.getElementById("scan-workers") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceIn(1, 100) ?: 1
        refreshTomlPreview(readForm())
    }
    document.getElementById("job-workers")?.addEventListener("input") {
        jobWorkers = (document.getElementById("job-workers") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceIn(1, 3) ?: 2
        refreshTomlPreview(readForm())
    }
    document.getElementById("scan-threads")?.addEventListener("input") {
        scanThreads = (document.getElementById("scan-threads") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceIn(1, 100) ?: 4
        updateRestartBanner()
        refreshTomlPreview(readForm())
    }
    document.getElementById("scan-episode-cap")?.addEventListener("input") {
        scanEpisodeCap = (document.getElementById("scan-episode-cap") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        refreshTomlPreview(readForm())
    }
    document.getElementById("tv-image-cache")?.addEventListener("input") {
        tvImageCacheMb = (document.getElementById("tv-image-cache") as? HTMLInputElement)?.value?.toIntOrNull()?.coerceAtLeast(0) ?: 2048
        refreshTomlPreview(readForm())
    }

    document.getElementById("qb-enabled-toggle")?.addEventListener("click") {
        qbEnabled = !qbEnabled
        updateToggle("qb-enabled-toggle", qbEnabled)
        val qbFields = document.getElementById("qb-fields") as? HTMLElement
        qbFields?.style?.display = if (qbEnabled) "block" else "none"
        refreshTomlPreview(readForm())
    }
    document.getElementById("qb-no-auth-toggle")?.addEventListener("click") {
        qbNoAuth = !qbNoAuth
        updateToggle("qb-no-auth-toggle", qbNoAuth)
        val qbCredFields = document.getElementById("qb-credential-fields") as? HTMLElement
        qbCredFields?.style?.display = if (qbNoAuth) "none" else "block"
        refreshTomlPreview(readForm())
    }
    document.getElementById("qb-throttle-toggle")?.addEventListener("click") {
        qbThrottleWhilePlaying = !qbThrottleWhilePlaying
        updateToggle("qb-throttle-toggle", qbThrottleWhilePlaying)
        refreshTomlPreview(readForm())
    }
    listOf("qb-url", "qb-username", "qb-password", "qb-cache-ttl").forEach { id ->
        document.getElementById(id)?.addEventListener("input") { refreshTomlPreview(readForm()) }
    }
    document.getElementById("qb-test-btn")?.addEventListener("click") {
        scope.launch {
            val resultEl = document.getElementById("qb-test-result") as? HTMLElement ?: return@launch
            resultEl.textContent = "Testing…"
            val url = getInputValue("qb-url")
            val username = getInputValue("qb-username")
            val password = getInputValue("qb-password")
            val r = ConfigApi.testQBittorrent(url, username, password)
            if (r == null) {
                resultEl.innerHTML = """<span class="badge bad">Request failed</span>"""
            } else if (r.ok) {
                resultEl.innerHTML = """<span class="badge ok">Connected — ${r.torrentCount ?: 0} torrents</span>"""
            } else {
                resultEl.innerHTML = """<span class="badge bad">${r.detail.esc()}</span>"""
            }
        }
    }
    document.getElementById("qb-add-mapping")?.addEventListener("click") {
        qbPathMappings.add(QBittorrentPathMapping())
        renderQbPathMappings()
        refreshTomlPreview(readForm())
    }

    wireArr(scope, "radarr")
    wireArr(scope, "sonarr")
    wireArr(scope, "lidarr")   // Phase 284
    wireSeerr(scope)
    wireBazarr(scope)
    wireSubtitleCheck(scope)   // Phase 273
    wireChromecast(scope)
    wireRequestLanguage(scope)
    wireAi(scope) { refreshTomlPreview(readForm()) }   // Phase 270
    wireFileFix(scope)   // Phase 314 — Make files play directly (its controls live in Processing's last row)
    wireProcessing(scope)   // DEB-1664 (FR-4)

    document.getElementById("notif-scan-done-toggle")?.addEventListener("click") {
        notifScanDone = !notifScanDone
        updateToggle("notif-scan-done-toggle", notifScanDone)
        refreshTomlPreview(readForm())
    }
    document.getElementById("notif-no-match-toggle")?.addEventListener("click") {
        notifNoMatch = !notifNoMatch
        updateToggle("notif-no-match-toggle", notifNoMatch)
        refreshTomlPreview(readForm())
    }
    document.getElementById("notif-write-failed-toggle")?.addEventListener("click") {
        notifWriteFailed = !notifWriteFailed
        updateToggle("notif-write-failed-toggle", notifWriteFailed)
        refreshTomlPreview(readForm())
    }
    document.getElementById("notif-drift-toggle")?.addEventListener("click") {
        notifDrift = !notifDrift
        updateToggle("notif-drift-toggle", notifDrift)
        refreshTomlPreview(readForm())
    }
    document.getElementById("notif-crash-toggle")?.addEventListener("click") {
        notifCrash = !notifCrash
        updateToggle("notif-crash-toggle", notifCrash)
        refreshTomlPreview(readForm())
    }
    document.getElementById("notif-webhook")?.addEventListener("input") { refreshTomlPreview(readForm()) }
    // Phase 317 (FR-317-13) — the switch and the address; the status line is re-asked whenever either moves.
    document.getElementById("avsync-enabled-toggle")?.addEventListener("click") {
        avSyncEnabled = !avSyncEnabled
        updateToggle("avsync-enabled-toggle", avSyncEnabled)
        (document.getElementById("avsync-on") as? HTMLElement)?.style?.display = if (avSyncEnabled) "block" else "none"
        refreshTomlPreview(readForm())
        // FR-317-16 — asked in both directions and whatever the switch now reads: the line describes the
        // SAVED config (the only one the server can act on), and *off* is a thing it has to be able to say.
        scope.launch { loadAvSyncStatus() }
    }
    for (id in listOf("avsync-url", "avsync-timeout")) {
        document.getElementById(id)?.addEventListener("input") { refreshTomlPreview(readForm()) }
    }
    scope.launch { loadAvSyncStatus() }
    // Phase 221 (FR-221-2) — the test is delivered by the SERVER (the machine that will deliver the real
    // ones), not by this browser: status code or connect error and elapsed ms, inline.
    document.getElementById("notif-test-btn")?.addEventListener("click") {
        scope.launch {
            val resultEl = document.getElementById("notif-test-result") as? HTMLElement ?: return@launch
            resultEl.textContent = "Sending…"
            val webhookUrl = getInputValue("notif-webhook")
            if (webhookUrl.isBlank()) { resultEl.textContent = "No URL set."; return@launch }
            val r = ConfigApi.testWebhook(webhookUrl)
            resultEl.innerHTML = when {
                r == null -> """<span class="badge bad">Request failed</span>"""
                r.ok -> """<span class="badge ok">Delivered · ${r.detail.esc()} · ${r.elapsedMs} ms</span>"""
                else -> """<span class="badge bad">Failed · ${r.detail.esc()} · ${r.elapsedMs} ms</span>"""
            }
            renderWebhookStatus()
        }
    }
    scope.launch { renderWebhookStatus() }

    document.getElementById("save-settings")?.addEventListener("click") {
        scope.launch { saveSettings(scope) }
    }

    document.getElementById("fetch-libraries")?.addEventListener("click") {
        scope.launch { fetchAndRenderLibraries() }
    }

    document.getElementById("mem-budget-calc-btn")?.addEventListener("click") {
        scope.launch { runMemoryBudgetCalculator() }
    }

    document.getElementById("clear-all-data-btn")?.addEventListener("click") {
        if (window.confirm("This will permanently delete all scanned media data and reset scan state. Your files on disk are not touched. Continue?")) {
            scope.launch {
                val msgEl = document.getElementById("clear-all-msg") as? HTMLElement
                val btn = document.getElementById("clear-all-data-btn") as? HTMLElement
                btn?.setAttribute("disabled", "")
                msgEl?.let { it.style.display = "inline"; it.textContent = "Clearing…" }
                val resp = runCatching { httpClient.delete("/api/media/all") }.getOrNull()
                val ok = resp?.status == HttpStatusCode.NoContent
                msgEl?.textContent = if (ok) "Done — run a scan to repopulate." else "Failed — check server logs."
                btn?.removeAttribute("disabled")
            }
        }
    }

    document.getElementById("test-connections")?.addEventListener("click") {
        val el = document.getElementById("conn-result") as? HTMLElement ?: return@addEventListener
        el.style.display = "block"
        el.innerHTML = """<span class="muted tiny">Running health checks…</span>"""
        scope.launch {
            val report = ConfigApi.getHealthFull()
            el.style.display = "block"
            if (report == null) {
                el.innerHTML = """<span class="badge bad">Health check failed — server unreachable</span>"""
                return@launch
            }
            el.innerHTML = report.checks.joinToString("") { check ->
                val cls = if (check.ok) "ok" else "bad"
                val icon = if (check.ok) "✓" else "✗"
                """<div style="display:flex;align-items:center;gap:8px;padding:4px 0;">
                     <span class="badge $cls" style="min-width:80px;text-align:center;">$icon</span>
                     <span style="font-weight:600;font-size:.85rem;">${check.name.esc()}</span>
                     <span class="muted tiny">${check.detail.esc()}</span>
                   </div>"""
            }
            // Bubble failures up to the per-section nav badges + the top button (scroll to first failure)
            val failsBySection = mutableMapOf<String, Int>()
            report.checks.filter { !it.ok }.forEach { check ->
                val sect = healthCheckSection(check.name) ?: return@forEach
                failsBySection[sect] = (failsBySection[sect] ?: 0) + 1
            }
            applyHealthFailures(failsBySection)

            val jellyfinOk = report.checks.find { it.name == "Jellyfin" }?.ok == true
            // Update per-field inline badges
            val jfBadge = document.getElementById("jf-token-badge") as? HTMLElement
            if (jfBadge != null) {
                jfBadge.style.display = "inline"
                jfBadge.innerHTML = if (jellyfinOk) """<span class="badge ok" style="font-size:.72rem">valid ✓</span>""" else """<span class="badge bad" style="font-size:.72rem">invalid ✗</span>"""
            }
            val tmdbOk = report.checks.find { it.name == "TMDB API key" }?.ok == true
            val tmdbBadge = document.getElementById("tmdb-key-badge") as? HTMLElement
            if (tmdbBadge != null) {
                tmdbBadge.style.display = "inline"
                tmdbBadge.innerHTML = if (tmdbOk) """<span class="badge ok" style="font-size:.72rem">valid ✓</span>""" else """<span class="badge bad" style="font-size:.72rem">invalid ✗</span>"""
            }
            // Phase 54 — Radarr/Sonarr probes (present only when enabled) drive the key badge
            report.checks.find { it.name == "Radarr" }?.let { setArrKeyBadgeResult("radarr", it.ok) }
            report.checks.find { it.name == "Sonarr" }?.let { setArrKeyBadgeResult("sonarr", it.ok) }
            if (jellyfinOk) {
                fetchAndRenderLibraries()
                renderPathCheckInline(ConfigApi.pathCheck())
            }
        }
    }
}

/**
 * The page's one Save — the page bar's button and the phone's save bar both end here (DEB-8240, FR-3), so they cannot differ.
 * What was sent is what the server now holds: on success every tab is measured from it again (FR-2).
 */
internal suspend fun saveSettings(scope: CoroutineScope) {
    if (!settingsSaveStarted()) return
    val config = readForm()
    val sent = settingsTabSignatures(config)
    val result = ConfigApi.save(config)
    val ok = result.ok
    // Phase 276/281 (2026-09-28 amendment) — the Metadata providers card has no Save of its own; this one
    // sends it too, after the config, since both writes rewrite config.toml.
    val providersOk = !ok || saveMetadataProviders()
    // Phase 166 (FR-166-4) — the save-path backstop: surface the backend's own rejection reason
    // rather than a bare "Save failed" if an invalid schedule somehow reached PUT /api/config
    // (the live check above should already have caught it and disabled this button, but a stale
    // client-side check must never leave the admin without an explanation).
    val message = when {
        !ok -> result.error ?: "Save failed."
        !providersOk -> "Saved, except the Metadata providers — couldn't save those."
        else -> "Saved."
    }
    showSettingsMsg(message, ok && providersOk)
    settingsSaveFinished(sent, ok, providersOk, message, scope)   // DEB-8240 (FR-2, FR-4) — the bar says it where Save was pressed
    if (result.field == "password_change_url") {
        (document.getElementById("pw-change-hint") as? HTMLElement)?.innerHTML =
            """<span class="set-hint-bad">${(result.error ?: "That does not look like a web address").esc()}</span>"""
    }
    if (result.field == "ravilo_web_url" || result.field == "jellyfin_internal_url") {
        val hintId = if (result.field == "ravilo_web_url") "ravilo-web-hint" else "jellyfin-internal-hint"
        (document.getElementById(hintId) as? HTMLElement)?.innerHTML =
            """<span class="set-hint-bad">${(result.error ?: "That does not look like a web address").esc()}</span>"""
    }
    // DEB-6523 (FR-1) — the refusal sits beside the toggle, in the server's words.
    if (result.field == "sign_in_sso_only") showSignInSsoOnlyError(result.error ?: "No single sign-on is set up on this server, so nobody could sign in.")
    showProcessingScheduleError(result.field, result.error ?: "Invalid schedule")
    if (ok) startScanForNewlyKeptOut(config)   // DEB-9433 (FR-4)
    if (ok) {
        renderPathCheckInline(ConfigApi.pathCheck())
        // The server derives the legacy pipeline and schedule from `[processing]` on every save (FR-2.4): take them
        // as they are now, or the next save would send the old ones and look like a change to them (FR-2.5).
        ConfigApi.get()?.config?.let { legacyPipeline = it.scan.pipeline; legacySchedule = it.scanSchedule }
        processingSaved(scope)
    }
    if (ok) refreshAiNav()   // DEB-1253 (FR-3): a key saved or cleared swaps AI and Suggestions in the sidebar without a reload
    // Phase 317 (FR-317-16) — the A/V sync line describes the SAVED config, so it is re-asked here
    // rather than left describing the one before the save (switching the check off, or correcting
    // the sidecar's address, changes what that line says).
    if (ok) loadAvSyncStatus()
}

/**
 * DEB-9433 (FR-4) — saving the switch on starts that library's Scan, as if its card's Scan were pressed, over every title (a row not due for a
 * recheck is still replaced by its home video). A scan already running is not cancelled: the server holds the library's rows from matching until
 * a scan reaches them (FR-3), and the card says so.
 */
private suspend fun startScanForNewlyKeptOut(saved: AppConfig) {
    val now = saved.libraries.filter { it.keptOutOfMatching() && !it.skip && it.jellyfinId.isNotBlank() }.map { it.jellyfinId }.toSet()
    val fresh = now - keptOutOnServer
    keptOutOnServer = saved.libraries.filter { it.keptOutOfMatching() }.map { it.jellyfinId }.toSet()
    for (id in fresh) {
        val name = saved.libraries.firstOrNull { it.jellyfinId == id }?.name ?: "this library"
        val msg = when (dev.jellystructure.api.ProcessingApi.startScan(dev.jellystructure.api.ScanRunRequest(library = id, recheckAll = true))) {
            is dev.jellystructure.api.ScanStart.Started -> "Scan started for $name: its titles become home videos."
            dev.jellystructure.api.ScanStart.Busy -> "A scan is running. $name is held out of matching until the next scan reaches it."
            dev.jellystructure.api.ScanStart.Failed -> "Couldn't start the scan for $name. It is held out of matching until a scan reaches it."
        }
        showSettingsMsg("Saved. $msg", true)
    }
}

private suspend fun fetchAndRenderLibraries() {
    val listEl = document.getElementById("library-mapping-list") as? HTMLElement ?: return
    listEl.innerHTML = """<span class="muted tiny">Loading…</span>"""

    // Phase 298 (FR-298-4) — the backend reconciles the saved mappings with Jellyfin (by location first, so a
    // library renamed in Jellyfin keeps its paths and takes its new name and id) and saves the result. The page
    // adopts that list rather than merging on its own, so a Save can never write a differently merged list back.
    val reconciled = ConfigApi.getReconciledLibraries()
    if (reconciled == null) {
        listEl.innerHTML = """<span class="badge bad">Failed to fetch libraries. Check URL and token.</span>"""
        return
    }
    // The server already holds this list (it saved the reconciliation), so a clean Libraries tab stays clean (DEB-8240, FR-2).
    settingsAdopt("libraries") { libraryMappings = reconciled.toMutableList() }
    keptOutOnServer = reconciled.filter { it.keptOutOfMatching() }.map { it.jellyfinId }.toSet()
    noMatchSeriesCounts = ConfigApi.getNoMatchSeries()

    renderLibraryList()
    renderJellyfinAdvisor()
    refreshTomlPreview(readForm())
}

/** Phase 212 — fetches the Jellyfin settings advisor and renders its findings: a "Server-wide" card
 *  pinned above the library list (§3 of the spec), plus each library's own findings inside its existing
 *  card (`#lib-advisor-$i`, added by [buildLibraryCardHtml]). Must run AFTER [renderLibraryList] so
 *  those per-library placeholder divs already exist. Silent by design (FR-212-2): a library/section
 *  with no findings gets no card, no "all clear" message — nothing at all. */
private suspend fun renderJellyfinAdvisor() {
    val serverWideEl = document.getElementById("advisor-server-wide") as? HTMLElement ?: return
    val result = ConfigApi.getJellyfinAdvisor()
    if (result == null || !result.reachable) {
        serverWideEl.style.display = "none"
        return
    }

    // FR-246-9 — `info` findings are real and worth showing, but they ask for nothing, so they must not
    // inflate the count an operator uses to decide whether the page is worth opening.
    val actionable = result.serverWide.count { it.severity != "info" }
    val informational = result.serverWide.size - actionable
    if (result.serverWide.isEmpty()) {
        serverWideEl.style.display = "none"
    } else {
        serverWideEl.style.display = "block"
        // Phase 285 (FR-285-12) — Settings holds settings only: the findings live on the Dashboard, one indicator here.
        serverWideEl.innerHTML = settingsIndicator("jf", actionable + informational, "Jellyfin settings advisor")
    }

    for (section in result.perLibrary) {
        val idx = libraryMappings.indexOfFirst { it.name == section.libraryName }
        if (idx < 0) continue
        val el = document.getElementById("lib-advisor-$idx") as? HTMLElement ?: continue
        // Phase 242 FR-242-7 — the one case where the advisor says something about a library with no
        // findings: it could not read that library's options, so "nothing to report" would be a claim it
        // has not earned.
        val body = if (section.optionsUnavailable) """
            <div class="note blue" style="margin-top:8px;display:flex;gap:9px;align-items:flex-start;">
              <span style="flex:none;">ℹ</span>
              <div class="tiny" style="line-height:1.65">
                <b>Nothing was checked for this library.</b><br>
                Jellyfin returned no settings for it, so none of the checks below ran. This is not the
                same as "no findings" — try again, and if it persists it usually means Jellyfin has
                renamed or stopped returning the field this reads.
              </div>
            </div>"""
        else settingsIndicator("jf", section.findings.size, null)   // Phase 285 (FR-285-12)
        el.innerHTML = if (body.isBlank()) "" else """<div style="margin-top:8px;padding-top:8px;border-top:1px dashed var(--border)">""" + body + "</div>"
    }
}

/** Phase 215 — reads the budget input, calls the calculator, and renders FR-215-1's arithmetic followed
 *  by its findings (reusing [advisorFindingHtml] — same shape as Phase 212's, same visual language) and
 *  FR-215-8's survival note. FR-215-7's refusal renders only the arithmetic plus why it doesn't fit —
 *  never a best-effort set of numbers with a warning on top. */
private suspend fun runMemoryBudgetCalculator() {
    val outEl = document.getElementById("mem-budget-output") as? HTMLElement ?: return
    val budget = (document.getElementById("mem-budget-input") as? HTMLInputElement)?.value?.toDoubleOrNull()
    if (budget == null || budget <= 0) {
        outEl.innerHTML = """<p class="hint" style="color:var(--bad);margin-top:8px">Enter a positive number of GB first.</p>"""
        return
    }
    outEl.innerHTML = """<p class="hint" style="margin-top:8px">Calculating…</p>"""
    val result = ConfigApi.calculateMemoryBudget(budget)
    if (result == null) {
        outEl.innerHTML = """<p class="hint" style="color:var(--bad);margin-top:8px">Couldn't reach the server.</p>"""
        return
    }

    val arithmeticHtml = """
        <table style="width:100%;border-collapse:collapse;margin-top:10px;font-size:.82rem">
          ${result.arithmetic.joinToString("") { line ->
              """<tr><td style="padding:3px 10px 3px 0;color:var(--ink-soft);white-space:nowrap;vertical-align:top">${line.label.esc()}</td><td style="padding:3px 0">${line.value.esc()}</td></tr>"""
          }}
        </table>"""

    if (!result.ok) {
        outEl.innerHTML = arithmeticHtml + """
            <div class="note red" style="margin-top:10px;display:flex;gap:9px;align-items:flex-start;">
              <span style="flex:none;">✗</span>
              <div class="tiny" style="line-height:1.6;">${(result.refusalReason ?: "This budget doesn't fit.").esc()}</div>
            </div>"""
        return
    }

    outEl.innerHTML = arithmeticHtml +
        result.findings.joinToString("") { advisorFindingHtml(it) } +
        if (result.survivalNote.isBlank()) "" else """
            <div class="note blue" style="margin-top:10px;display:flex;gap:9px;align-items:flex-start;">
              <span style="flex:none;">ℹ</span>
              <div class="tiny" style="line-height:1.6;">${result.survivalNote.esc()}</div>
            </div>"""
}

/**
 * Phase 244 FR-244-4 / phase 257 FR-257-4 — wires every *Re-check* button [advisorFindingHtml] drew for
 * [findings]. Shared by Settings and the Dashboard so an action works identically in both places;
 * [onClosed] re-renders whichever page asked once the check says the finding is closed.
 */
internal fun wireAdvisorActions(findings: List<dev.jellystructure.api.AdvisorFinding>, scope: CoroutineScope?, onClosed: suspend () -> Unit) {
    for (f in findings) {
        // Phase 273 (FR-273-19) — *Apply in Bazarr*: exactly this finding's keys; the finding disappearing on the
        // reload that follows is the confirmation.
        if (f.action == "apply_bazarr") {
            val btn = document.getElementById("advisor-action-${f.id}") as? HTMLElement ?: continue
            val out = document.getElementById("advisor-action-out-${f.id}") as? HTMLElement
            btn.addEventListener("click", {
                out?.textContent = "Applying\u2026"
                scope?.launch {
                    val r = dev.jellystructure.api.SubtitleCheckApi.apply(f.id)
                    out?.textContent = r?.message ?: "Couldn't reach the server."
                    if (r?.applied == true) onClosed()
                }
            })
            continue
        }
        if (f.action != "recheck_exposure") continue
        val btn = document.getElementById("advisor-action-${f.id}") as? HTMLElement ?: continue
        val out = document.getElementById("advisor-action-out-${f.id}") as? HTMLElement
        btn.addEventListener("click", {
            out?.textContent = "Checking\u2026"
            // The page's own scope, not a throwaway MainScope() — cancelled when the admin navigates away.
            scope?.launch {
                val rechecked = ConfigApi.recheckJellyfinExposure()
                // FR-244-4 — the operator confirms the fix rather than being told it worked: the finding
                // disappearing IS the confirmation, and a wrong value leaves it standing.
                val stillOpen = rechecked?.any { it.id == "known_proxies_empty" || it.id == "known_proxies_ignored" }
                out?.textContent = when {
                    rechecked == null -> "Couldn't reach the server."
                    stillOpen == true -> "Still reported open. Jellyfin may need a restart before the change takes effect \u2014 do that when nobody is watching."
                    else -> "Closed. Reloading the advisor\u2026"
                }
                if (rechecked != null && stillOpen != true) onClosed()
            }
        })
    }
}

/** Phase 246 FR-246-9 — a finding's severity decides its glyph, its tint and its place in the list.
 *  `info` exists because two of phase 212's findings recommend doing nothing, and a page that warns
 *  about things it does not want changed teaches the reader to skim it. The backend has already sorted
 *  by severity; this only has to render the distinction. */
internal fun advisorFindingHtml(f: dev.jellystructure.api.AdvisorFinding): String {
    val info = f.severity == "info"
    val critical = f.severity == "critical"
    val cls = if (info) "note blue" else "note warn"
    val glyph = if (info) "ℹ" else "⚠"
    val border = if (critical) "border-left:3px solid var(--bad);padding-left:9px;" else ""
    // An `info` row states a fact and asks for nothing, so the two action-shaped rows are suppressed
    // rather than filled with "n/a" the way phase 212's restart finding had to.
    val actionRows = if (info && f.tradeoff == "n/a") """
        <b>Note:</b> ${f.recommendation.esc()}"""
    else """
        <b>Set to:</b> ${f.recommendation.esc()}<br>
        <b>You lose:</b> ${f.tradeoff.esc()}"""
    // Phase 244 FR-244-4 — a finding that carries an action gets a button that re-runs its own check,
    // so a fix is confirmed in place rather than taken on trust.
    val actionLabel = when (f.action) {
        "recheck_exposure" -> "Re-check"
        "apply_bazarr" -> "Apply in Bazarr"   // Phase 273 (FR-273-19)
        else -> null
    }
    val actionButton = if (actionLabel != null) """
        <br><button class="btn" id="advisor-action-${f.id.esc()}" style="margin-top:6px;font-size:.78rem;padding:2px 10px">$actionLabel</button>
        <span id="advisor-action-out-${f.id.esc()}" class="tiny" style="margin-left:8px"></span>"""
    else ""
    return """
    <div class="$cls" style="margin-top:8px;display:flex;gap:9px;align-items:flex-start;$border">
      <span style="flex:none;">$glyph</span>
      <div class="tiny" style="line-height:1.65">
        <b>${f.summary.esc()}</b>${if (critical) """ <span class="badge bad" style="font-size:.68rem">act on this first</span>""" else ""}<br>
        <b>Now:</b> ${f.currentValue.esc()}<br>
        <b>Costs here:</b> ${f.costHere.esc()}<br>
        <b>Where:</b> ${f.navigationPath.esc()} → ${f.fieldLabel.esc()}<br>$actionRows$actionButton
      </div>
    </div>
    """.trimIndent()
}

/** Phase 314 (FR-314-17) — `skip` greys out the controls it governs, and the paths are not among them.
 *  A skipped library still needs its `local_path` → `jellyfin_path` mapping read: FR-314-15's versions
 *  library is mapped **while** `skip = true`, and the write path's `jellyfinViewOrNull` never looks at
 *  `skip`. So the two path fields stay editable at full strength and the inline `pointer-events:none`
 *  is gone — it hid them from a pointer without any rule refusing the value, which made the owner's
 *  own step 4 untypeable (DEB-937). What `skip` really governs — the per-library fallback language and
 *  the metadata-provider rows — is dimmed (`.lib-skip-gov`) and, for the input, genuinely `disabled`. */
private fun buildLibraryCardHtml(i: Int, lib: LibraryMapping): String {
    val skipped = lib.skip
    val typeLabel = lib.collectionType.ifEmpty { "?" }
    val govDisabled = if (skipped) "disabled" else ""
    return """
    <div class="lib-card${if (skipped) " skipped" else ""}" style="border:1.5px solid var(--border);border-radius:6px;padding:10px 12px;margin-bottom:10px">
      <div style="display:flex;align-items:center;gap:8px;margin-bottom:8px">
        <strong style="font-size:.9rem;flex:1">${lib.name}</strong>
        <span class="badge" style="font-size:.72rem;padding:1px 7px;background:var(--fill-2)">$typeLabel</span>
        <span id="lib-path-status-$i"></span>
        <label style="display:flex;align-items:center;gap:5px;font-size:.82rem;cursor:pointer">
          <input type="checkbox" id="lib-skip-$i" ${if (skipped) "checked" else ""}>
          Skip
        </label>
      </div>
      <div style="display:flex;gap:6px;align-items:center;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Jellyfin path</span>
        <input id="lib-jellyfin-path-$i" class="input" type="text" placeholder="/media/movies/"
          value="${lib.jellyfinPath}" style="flex:1">
      </div>
      <div style="display:flex;gap:6px;align-items:center;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Local path</span>
        <input id="lib-path-$i" class="input" type="text" placeholder="/mnt/host/movies/"
          value="${lib.localPath}" style="flex:1">
      </div>
      ${if (skipped) """
      <div style="display:flex;gap:6px;align-items:baseline;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0"></span>
        <span class="tiny muted">Skipped: titles from this library are left alone — its paths are still read, so a library jellystructure writes into keeps its mapping here.</span>
      </div>""" else ""}
      ${if (lib.collectionType.equals("books", ignoreCase = true)) """
      <div class="lib-skip-gov" style="display:flex;gap:6px;align-items:baseline;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Metadata</span>
        <span style="font-size:.78rem">The files, then you · Suggestions: <a href="#/settings?tab=connections" title="The Metadata providers card (Audiobooks)">iTunes · Open Library · Audnexus · Google Books</a>
          <span style="color:var(--ink-soft)">— Jellyfin makes one item per file; here the folder is the book.</span></span>
      </div>
      <div class="lib-skip-gov" style="display:flex;gap:6px;align-items:baseline;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Audiobooks</span>
        <span class="tiny muted mono lib-ab-count" data-lib-id="${lib.jellyfinId}">…</span>
      </div>""" else if (lib.collectionType.equals("music", ignoreCase = true)) """
      <div class="lib-skip-gov" style="display:flex;gap:6px;align-items:baseline;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Metadata</span>
        <span style="font-size:.78rem"><a href="#/settings?tab=connections" title="The Metadata providers card (Music)">MusicBrainz · Covers: Cover Art Archive, then Discogs · Artist images: fanart.tv, Wikimedia Commons, then Discogs · Lyrics: LRCLIB</a>
          <span style="color:var(--ink-soft)">— music has no language cascade. Not the Music videos library.</span></span>
      </div>""" else """
      <div class="lib-skip-gov" style="display:flex;gap:6px;align-items:center;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Fallback lang</span>
        <input id="lib-fallback-$i" class="input" type="text" placeholder="(global default)"
          value="${lib.fallbackLanguage ?: ""}" maxlength="10" $govDisabled
          style="width:110px">
        <span style="font-size:.72rem;color:var(--ink-soft)">overrides global fallback for this library</span>
      </div>"""}
      ${if (lib.collectionType.equals("music", ignoreCase = true) || lib.collectionType.equals("books", ignoreCase = true)) "" else {
        // DEB-9433 (FR-5) — Matching: a home-videos library is always kept out of matching (its type says so), shown on and locked.
        val alwaysOn = lib.collectionType.equals("homevideos", ignoreCase = true)
        val kept = lib.keptOutOfMatching()
        val series = noMatchSeriesCounts[lib.jellyfinId] ?: 0
        """
      <div class="lib-skip-gov" style="display:flex;gap:6px;align-items:baseline;margin-bottom:6px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Matching</span>
        <span>
          <label style="display:flex;align-items:center;gap:5px;font-size:.82rem;cursor:pointer">
            <input type="checkbox" id="lib-nomatch-$i" ${if (kept) "checked" else ""} ${if (alwaysOn) "disabled" else ""}>
            No TMDB or Bazarr matching
          </label>
          <span class="tiny muted" id="lib-nomatch-help-$i">${when {
            alwaysOn -> "Always on for a home-videos library."
            kept -> "Every title here is indexed as Jellyfin has it, as a home video. Nothing is looked up, written or matched. Text an earlier match already wrote stays until you edit it."
            else -> ""
        }}${if (kept && series > 0) " $series series here are not indexed: a library kept out of matching indexes single videos only." else ""}</span>
        </span>
      </div>"""
      }}
      <div style="display:flex;gap:6px;align-items:center;margin-top:2px">
        <span style="font-size:.75rem;color:var(--ink-soft);width:80px;flex-shrink:0">Match prefix</span>
        <code id="match-prefix-$i" style="font-size:.72rem;color:var(--ink-soft)">${lib.jellyfinPath.ifBlank { lib.localPath }}</code>
      </div>
      ${if (!skipped) """
      <div style="display:flex;gap:6px;margin-top:8px;padding-top:8px;border-top:1px solid var(--border)">
        <button class="btn sm ghost lib-scan-btn" data-lib-id="${lib.jellyfinId}" data-lib-idx="$i">Scan</button>
        ${if (lib.collectionType.equals("music", ignoreCase = true)) """<a class="btn sm ghost" href="#/library?kind=music">Open in Library</a>"""   // Phase 278 (FR-278-9)
          else if (lib.collectionType.equals("books", ignoreCase = true)) """<a class="btn sm ghost" href="#/library?kind=audiobooks">Open in Library</a>"""   // Phase 280 (FR-280-6)
          else """<button class="btn sm ghost lib-push-btn" data-lib-idx="$i">Push all to Jellyfin</button>"""}
        <span id="lib-action-result-$i" class="tiny muted"></span>
      </div>""" else ""}
      <div id="lib-advisor-$i"></div>
    </div>
    """.trimIndent()
}

private fun renderLibraryList() {
    val listEl = document.getElementById("library-mapping-list") as? HTMLElement ?: return
    if (libraryMappings.isEmpty()) {
        listEl.innerHTML = """<span class="muted tiny">No libraries found.</span>"""
        return
    }

    val activeCards = libraryMappings.mapIndexedNotNull { i, lib -> if (!lib.skip) buildLibraryCardHtml(i, lib) else null }.joinToString("")
    val skippedEntries = libraryMappings.mapIndexedNotNull { i, lib -> if (lib.skip) Pair(i, lib) else null }
    val skippedCards = if (skippedEntries.isEmpty()) "" else buildString {
        append("""<details style="margin-top:4px"><summary style="cursor:pointer;font-size:.82rem;color:var(--ink-soft);user-select:none;padding:4px 2px">Skipped libraries (${skippedEntries.size})</summary><div style="margin-top:8px">""")
        for ((i, lib) in skippedEntries) append(buildLibraryCardHtml(i, lib))
        append("</div></details>")
    }
    listEl.innerHTML = activeCards + skippedCards
    // Phase 280 (FR-280-6) — an audiobook library card says what the files became: *14 audiobook files → 1 book · 0 ebooks*.
    if (listEl.querySelector(".lib-ab-count") != null) settingsScope?.launch {
        val h = dev.jellystructure.api.AudiobooksApi.status()
        val nodes = listEl.querySelectorAll(".lib-ab-count")
        for (k in 0 until nodes.length) (nodes.item(k) as? HTMLElement)?.textContent =
            if (h == null || (h.books == 0 && h.parts == 0)) "not scanned yet — the next scan groups the files into books"
            else "${h.parts} audiobook file${if (h.parts == 1) "" else "s"} → ${h.books} book${if (h.books == 1) "" else "s"} · ${h.ebooks} ebook${if (h.ebooks == 1) "" else "s"} (left alone)"
    }

    // Attach change listeners after DOM is built
    libraryMappings.forEachIndexed { i, _ ->
        document.getElementById("lib-skip-$i")?.addEventListener("change") {
            val checked = (document.getElementById("lib-skip-$i") as? HTMLInputElement)?.checked ?: false
            val current = libraryMappings[i]
            libraryMappings[i] = current.copy(skip = checked)
            renderLibraryList()
            refreshTomlPreview(readForm())
        }
        document.getElementById("lib-nomatch-$i")?.addEventListener("change") {
            val box = document.getElementById("lib-nomatch-$i") as? HTMLInputElement ?: return@addEventListener
            // DEB-9433 (FR-4): turning matching back on is a decision — the next scan searches TMDB by these titles and may change them.
            if (!box.checked && !window.confirm("The next scan will search TMDB by these titles and may change their title, text and poster. Turn matching back on?")) {
                box.checked = true
                return@addEventListener
            }
            libraryMappings[i] = libraryMappings[i].copy(noMatch = box.checked)
            renderLibraryList()
            refreshTomlPreview(readForm())
        }
        document.getElementById("lib-jellyfin-path-$i")?.addEventListener("input") {
            val value = (document.getElementById("lib-jellyfin-path-$i") as? HTMLInputElement)?.value?.trim() ?: ""
            libraryMappings[i] = libraryMappings[i].copy(jellyfinPath = value)
            document.getElementById("match-prefix-$i")?.textContent = value.ifBlank { libraryMappings[i].localPath }
            refreshTomlPreview(readForm())
        }
        document.getElementById("lib-path-$i")?.addEventListener("input") {
            val value = (document.getElementById("lib-path-$i") as? HTMLInputElement)?.value?.trim() ?: ""
            libraryMappings[i] = libraryMappings[i].copy(localPath = value)
            if (libraryMappings[i].jellyfinPath.isBlank()) {
                document.getElementById("match-prefix-$i")?.textContent = value
            }
            refreshTomlPreview(readForm())
        }
        document.getElementById("lib-fallback-$i")?.addEventListener("input") {
            val value = (document.getElementById("lib-fallback-$i") as? HTMLInputElement)?.value?.trim() ?: ""
            libraryMappings[i] = libraryMappings[i].copy(fallbackLanguage = value.ifEmpty { null })
            refreshTomlPreview(readForm())
        }
        installLanguagePickerById("lib-fallback-$i")
        settingsScope ?: return@forEachIndexed
        val lib = libraryMappings[i]
        if (!lib.skip) {
            document.getElementById("lib-scan-btn")?.let { } // no-op; use querySelectorAll below
        }
    }
    // Wire scan/push buttons
    listEl.querySelectorAll(".lib-scan-btn").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            val jellyfinId = btn.getAttribute("data-lib-id") ?: continue
            val idx = btn.getAttribute("data-lib-idx")?.toIntOrNull() ?: continue
            // DEB-1664 (FR-5.1, FR-5.6) — the card's Scan opens the Scan dialog scoped to this library; the dialog says what it started.
            btn.addEventListener("click") {
                val scope = settingsScope ?: return@addEventListener
                openScanDialog(scope, library = jellyfinId) {
                    (document.getElementById("lib-action-result-$idx") as? HTMLElement)?.innerHTML = """<span class="badge ok">Scan started</span>"""
                }
            }
        }
    }
    listEl.querySelectorAll(".lib-push-btn").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            val idx = btn.getAttribute("data-lib-idx")?.toIntOrNull() ?: continue
            btn.addEventListener("click") {
                val scope = settingsScope ?: return@addEventListener
                scope.launch {
                    val resultEl = document.getElementById("lib-action-result-$idx") as? HTMLElement ?: return@launch
                    btn.setAttribute("disabled", "")
                    resultEl.textContent = "Pushing…"
                    val ok = runCatching { MediaApi.batchJellyfinPush() }.getOrDefault(false)
                    resultEl.innerHTML = if (ok) """<span class="badge ok">Push queued</span>""" else """<span class="badge bad">Failed</span>"""
                    btn.removeAttribute("disabled")
                }
            }
        }
    }
}

internal fun readForm(): AppConfig = AppConfig(
    apiKeys = ApiKeys(
        jellyfinUrl = getInputValue("jellyfin-url"),
        // Security fix (H3): these inputs are now always blank unless the admin is actively typing a
        // new value (populateForm no longer pre-fills them with the real secret) — ifBlank keeps the
        // stored value via the same "##KEEP##" sentinel qbittorrent/radarr/sonarr/seerr already use.
        jellyfinToken = getInputValue("jellyfin-token").ifBlank { "##KEEP##" },
        tmdbV3Key = getInputValue("tmdb-key").ifBlank { "##KEEP##" },
    ),
    languageRules = LanguageRules(
        fallbackLanguage = getInputValue("fallback-language").ifEmpty { "en" },
    ),
    metadata = MetadataConfig(
        ageRatingCascade = ageRatingCascade.toList(),
    ),
    behavior = Behavior(
        overwriteNfo = overwriteNfo,
        fetchImages = fetchImages,
        tellJellyfin = tellJellyfin,
        scanWorkers = scanWorkers,
        jobWorkers = jobWorkers,
        verifyFiles = verifyFiles,
        scanThreads = scanThreads,
        scanEpisodeCap = scanEpisodeCap,
        tvImageCacheMb = tvImageCacheMb,
        scanIntervalHours = 0,
        notificationsWebhook = getInputValue("notif-webhook"),
        notifyOnScanDone = notifScanDone,
        notifyOnNoMatch = notifNoMatch,
        notifyOnWriteFailed = notifWriteFailed,
        notifyOnDrift = notifDrift,
        notifyOnCrash = notifCrash,
    ),
    // Phase 317 (FR-317-13) — carried on the global Save, like every other block on this form.
    avsync = AvSyncConfig(
        enabled = avSyncEnabled,
        url = getInputValue("avsync-url").ifBlank { "http://avsync:8000" },
        timeoutS = getInputValue("avsync-timeout").toIntOrNull()?.coerceIn(5, 3600) ?: 180,
    ),
    // Phase 314 (FR-314-15) — carried on the same global Save; trimmed, because the path is compared to
    // Radarr's root folders and a stray space would make a root that looks clear and is not.
    fileFix = FileFixConfig(dvVersionsRoot = getInputValue("dv-versions-root").trim()),
    libraries = libraryMappings.toList(),
    qbittorrent = if (qbEnabled) QBittorrentConfig(
        enabled = true,
        url = getInputValue("qb-url"),
        noAuth = qbNoAuth,
        username = if (qbNoAuth) "" else getInputValue("qb-username"),
        password = if (qbNoAuth) "" else getInputValue("qb-password").ifBlank { "##KEEP##" },
        pathMappings = qbPathMappings.toList(),
        seedingCacheTtl = getInputValue("qb-cache-ttl").toLongOrNull()?.coerceIn(30L, 86400L) ?: 600L,
        throttleWhilePlaying = qbThrottleWhilePlaying,
    ) else null,
    radarr = if (radarrEnabled) ArrConfig(
        enabled = true,
        url = getInputValue("radarr-url"),
        apiKey = getInputValue("radarr-key").ifBlank { "##KEEP##" },
        rescanAfterWrite = radarrRescan,
    ) else null,
    sonarr = if (sonarrEnabled) ArrConfig(
        enabled = true,
        url = getInputValue("sonarr-url"),
        apiKey = getInputValue("sonarr-key").ifBlank { "##KEEP##" },
        rescanAfterWrite = sonarrRescan,
    ) else null,
    lidarr = if (lidarrEnabled) ArrConfig(   // Phase 284
        enabled = true,
        url = getInputValue("lidarr-url"),
        apiKey = getInputValue("lidarr-key").ifBlank { "##KEEP##" },
        rescanAfterWrite = lidarrRescan,
    ) else null,
    seerr = if (seerrEnabled) SeerrConfig(
        enabled = true,
        url = getInputValue("seerr-url"),
        apiKey = getInputValue("seerr-key").ifBlank { "##KEEP##" },
    ) else null,
    // FR-BZ1-7 — off keeps the block as `enabled = false` so switching it back on reconnects; off with a
    // blank URL has nothing to keep and writes no block.
    bazarr = if (!bazarrEnabled && getInputValue("bazarr-url").isBlank()) null else BazarrConfig(
        enabled = bazarrEnabled,
        url = getInputValue("bazarr-url"),
        apiKey = getInputValue("bazarr-key").ifBlank { "##KEEP##" },
        autoSearchOnAdd = bazarrAutoSearch,
        showHistoryOnTitle = bazarrShowHistory,
    ),
    // Phase 218 (FR-218-2) — the block is written only while enabled; off is absent (null), which is
    // what makes the phone's cast button absent rather than greyed (FR-218-3).
    chromecast = if (ccEnabled) ChromecastConfig(
        enabled = true,
        appId = getInputValue("cc-appid").trim().uppercase(),
        maxSessions = ccMaxSessions,
    ) else null,
    publicUrl = getInputValue("pub-url").trim().trimEnd('/'),   // Phase 227 — root, not inside [chromecast]
    passwordChangeUrl = getInputValue("pw-change-url").trim(),   // DEB-1854 (FR-4)
    raviloWebUrl = getInputValue("ravilo-web-url").trim(),   // DEB-2233 (FR-1)
    jellyfinInternalUrl = getInputValue("jellyfin-internal-url").trim(),
    signInSsoOnly = signInSsoOnly,   // DEB-6523 (FR-1)
    scanSchedule = legacySchedule,
    scan = ScanConfig(pipeline = legacyPipeline, deferWhilePlaying = deferWhilePlaying),
    processing = readProcessing(),   // DEB-1664 (FR-2.5) — every [processing] key round-trips
    requestLanguage = RequestLanguageConfig(intents = requestLanguageIntents.toList(), kidsDefault = requestLanguageKidsDefault?.takeIf { it.isNotBlank() }),
    ai = readAi(),   // Phase 270
)

private fun refreshTomlPreview(config: AppConfig) {
    val el = document.getElementById("toml-preview") ?: return
    el.textContent = buildToml(config)
}

private fun buildToml(c: AppConfig): String = buildString {
    appendLine("[api_keys]")
    appendLine("""jellyfin_url = "${c.apiKeys.jellyfinUrl}"""")
    appendLine("""jellyfin_token = "${c.apiKeys.jellyfinToken}"""")
    appendLine("""tmdb_v3_key = "${c.apiKeys.tmdbV3Key}"""")
    appendLine()
    appendLine("[language_rules]")
    appendLine("""fallback_language = "${c.languageRules.fallbackLanguage}"""")
    appendLine()
    appendLine("[metadata]")
    appendLine("age_rating_cascade = [${c.metadata.ageRatingCascade.joinToString(", ") { "\"$it\"" }}]")
    appendLine()
    appendLine("[behavior]")
    appendLine("overwrite_nfo = ${c.behavior.overwriteNfo}")
    appendLine("fetch_images = ${c.behavior.fetchImages}")
    appendLine("tell_jellyfin = ${c.behavior.tellJellyfin}")
    appendLine("scan_workers = ${c.behavior.scanWorkers}")
    appendLine("job_workers = ${c.behavior.jobWorkers}")
    appendLine("scan_threads = ${c.behavior.scanThreads}")
    appendLine("tv_image_cache_mb = ${c.behavior.tvImageCacheMb}")
    if (c.scanSchedule.isNotBlank()) {
        appendLine("scan_schedule = \"${c.scanSchedule}\"")
        if (c.publicUrl.isNotBlank()) appendLine("public_url = \"${c.publicUrl}\"")   // Phase 227
    }
    appendLine("defer_while_playing = ${c.scan.deferWhilePlaying}")
    if (c.avsync.enabled) {   // Phase 317 (FR-317-13)
        appendLine()
        appendLine("[avsync]")
        appendLine("enabled = true")
        appendLine("""url = "${c.avsync.url}"""")
        appendLine("timeout_s = ${c.avsync.timeoutS}")
    }
    if (c.behavior.notificationsWebhook.isNotBlank()) {
        appendLine()
        appendLine("[notifications]")
        appendLine("""webhook = "${c.behavior.notificationsWebhook}"""")
        appendLine("notify_on_scan_done = ${c.behavior.notifyOnScanDone}")
        appendLine("notify_on_no_match = ${c.behavior.notifyOnNoMatch}")
        appendLine("notify_on_write_failed = ${c.behavior.notifyOnWriteFailed}")
        appendLine("notify_on_drift = ${c.behavior.notifyOnDrift}")
        appendLine("notify_on_crash = ${c.behavior.notifyOnCrash}")
    }
    for (lib in c.libraries) {
        appendLine()
        appendLine("[[libraries]]")
        appendLine("""jellyfin_id = "${lib.jellyfinId}"""")
        appendLine("""name = "${lib.name}"""")
        appendLine("""collection_type = "${lib.collectionType}"""")
        if (lib.jellyfinPath.isNotBlank()) appendLine("""jellyfin_path = "${lib.jellyfinPath}"""")
        appendLine("""local_path = "${lib.localPath}"""")
        appendLine("skip = ${lib.skip}")
        if (!lib.fallbackLanguage.isNullOrBlank()) appendLine("""fallback_language = "${lib.fallbackLanguage}"""")
        if (lib.noMatch) appendLine("no_match = true")   // DEB-9433 (FR-1): written only when set
    }
    val qb = c.qbittorrent
    if (qb != null) {
        appendLine()
        appendLine("[qbittorrent]")
        appendLine("""url = "${qb.url}"""")
        appendLine("enabled = ${qb.enabled}")
        appendLine("no_auth = ${qb.noAuth}")
        if (!qb.noAuth) {
            appendLine("""username = "${qb.username}"""")
            appendLine("""password = "***"""")
        }
        appendLine("throttle_while_playing = ${qb.throttleWhilePlaying}")
        for (m in qb.pathMappings) {
            appendLine()
            appendLine("[[qbittorrent.path_mappings]]")
            appendLine("""local = "${m.local}"""")
            appendLine("""remote = "${m.remote}"""")
        }
    }
    c.radarr?.let { r ->
        appendLine()
        appendLine("[radarr]")
        appendLine("enabled = ${r.enabled}")
        appendLine("""url = "${r.url}"""")
        appendLine("""api_key = "***"""")
        appendLine("rescan_after_write = ${r.rescanAfterWrite}")
    }
    c.sonarr?.let { s ->
        appendLine()
        appendLine("[sonarr]")
        appendLine("enabled = ${s.enabled}")
        appendLine("""url = "${s.url}"""")
        appendLine("""api_key = "***"""")
        appendLine("rescan_after_write = ${s.rescanAfterWrite}")
    }
    c.lidarr?.let { l ->   // Phase 284
        appendLine()
        appendLine("[lidarr]")
        appendLine("enabled = ${l.enabled}")
        appendLine("""url = "${l.url}"""")
        appendLine("""api_key = "***"""")
        appendLine("rescan_after_write = ${l.rescanAfterWrite}")
    }
    c.seerr?.let { sr ->
        appendLine()
        appendLine("[seerr]")
        appendLine("enabled = ${sr.enabled}")
        appendLine("""url = "${sr.url}"""")
        appendLine("""api_key = "***"""")
    }
    c.bazarr?.let { bz ->
        appendLine()
        appendLine("[bazarr]")
        appendLine("enabled = ${bz.enabled}")
        appendLine("""url = "${bz.url}"""")
        appendLine("""api_key = "***"""")
        appendLine("auto_search_on_add = ${bz.autoSearchOnAdd}")
        appendLine("show_history_on_title = ${bz.showHistoryOnTitle}")
    }
    c.chromecast?.let { cc ->
        appendLine()
        appendLine("[chromecast]")
        appendLine("enabled = ${cc.enabled}")
        appendLine("""app_id = "${cc.appId}"""")
        appendLine("max_sessions = ${cc.maxSessions}")
    }
    append(aiTomlPreview(c.ai))   // Phase 270 — the key is never echoed
}

// Phase 54 — wire one Radarr/Sonarr box (enable + rescan toggles, inputs, test, import root folders).
private fun wireArr(scope: CoroutineScope, kind: String) {
    document.getElementById("$kind-enabled-toggle")?.addEventListener("click") {
        val newVal = !(when (kind) { "radarr" -> radarrEnabled; "lidarr" -> lidarrEnabled; else -> sonarrEnabled })
        when (kind) { "radarr" -> radarrEnabled = newVal; "lidarr" -> lidarrEnabled = newVal; else -> sonarrEnabled = newVal }
        updateToggle("$kind-enabled-toggle", newVal)
        (document.getElementById("$kind-on") as? HTMLElement)?.style?.display = if (newVal) "block" else "none"
        refreshTomlPreview(readForm())
    }
    document.getElementById("$kind-rescan-toggle")?.addEventListener("click") {
        val newVal = !(when (kind) { "radarr" -> radarrRescan; "lidarr" -> lidarrRescan; else -> sonarrRescan })
        when (kind) { "radarr" -> radarrRescan = newVal; "lidarr" -> lidarrRescan = newVal; else -> sonarrRescan = newVal }
        updateToggle("$kind-rescan-toggle", newVal)
        refreshTomlPreview(readForm())
    }
    listOf("$kind-url", "$kind-key").forEach { id ->
        document.getElementById(id)?.addEventListener("input") { refreshTomlPreview(readForm()) }
    }
    document.getElementById("$kind-test-btn")?.addEventListener("click") {
        scope.launch {
            val el = document.getElementById("chk-$kind") as? HTMLElement ?: return@launch
            if (getInputValue("$kind-key").isBlank()) {
                el.innerHTML = """<span class="badge" style="font-size:.72rem">Key hidden — Save, then use “Test connections” (top) to verify the stored key</span>"""
                return@launch
            }
            el.textContent = "Testing…"
            val r = when (kind) {
                "radarr" -> ConfigApi.testRadarr(getInputValue("$kind-url"), getInputValue("$kind-key"))
                "lidarr" -> ConfigApi.testLidarr(getInputValue("$kind-url"), getInputValue("$kind-key"))   // Phase 284
                else -> ConfigApi.testSonarr(getInputValue("$kind-url"), getInputValue("$kind-key"))
            }
            when {
                r == null -> el.innerHTML = """<span class="badge bad">Request failed</span>"""
                r.ok -> { el.innerHTML = """<span class="badge ok">${r.detail.esc()}</span>"""; renderArrRoots(kind, r.rootFolders ?: emptyList()) }
                else -> el.innerHTML = """<span class="badge bad">${r.detail.esc()}</span>"""
            }
        }
    }
    document.getElementById("$kind-import-btn")?.addEventListener("click") {
        scope.launch { importArrRoots(kind) }
    }
    document.getElementById("$kind-key-reveal")?.addEventListener("click") {
        val inp = document.getElementById("$kind-key") as? HTMLInputElement ?: return@addEventListener
        val btn = document.getElementById("$kind-key-reveal") as? HTMLElement
        if (inp.type == "password") { inp.type = "text"; btn?.textContent = "Hide" }
        else { inp.type = "password"; btn?.textContent = "Show" }
    }
}

// Phase 136 — wire the Jellyseerr/Overseerr card (enable toggle, inputs, test, key reveal). Simpler
// than wireArr: no rescan toggle, no root-folder import — Seerr isn't a library-mapping source.
private fun wireSeerr(scope: CoroutineScope) {
    document.getElementById("seerr-enabled-toggle")?.addEventListener("click") {
        seerrEnabled = !seerrEnabled
        updateToggle("seerr-enabled-toggle", seerrEnabled)
        (document.getElementById("seerr-on") as? HTMLElement)?.style?.display = if (seerrEnabled) "block" else "none"
        refreshTomlPreview(readForm())
    }
    listOf("seerr-url", "seerr-key").forEach { id ->
        document.getElementById(id)?.addEventListener("input") { refreshTomlPreview(readForm()) }
    }
    document.getElementById("seerr-test-btn")?.addEventListener("click") {
        scope.launch {
            val el = document.getElementById("chk-seerr") as? HTMLElement ?: return@launch
            if (getInputValue("seerr-key").isBlank()) {
                el.innerHTML = """<span class="badge" style="font-size:.72rem">Key hidden — Save, then use “Test connections” (top) to verify the stored key</span>"""
                return@launch
            }
            el.textContent = "Testing…"
            val r = ConfigApi.testSeerr(getInputValue("seerr-url"), getInputValue("seerr-key"))
            when {
                r == null -> el.innerHTML = """<span class="badge bad">Request failed</span>"""
                r.ok -> el.innerHTML = """<span class="badge ok">${r.detail.esc()}</span>"""
                else -> el.innerHTML = """<span class="badge bad">${r.detail.esc()}</span>"""
            }
        }
    }
    document.getElementById("seerr-key-reveal")?.addEventListener("click") {
        val inp = document.getElementById("seerr-key") as? HTMLInputElement ?: return@addEventListener
        val btn = document.getElementById("seerr-key-reveal") as? HTMLElement
        if (inp.type == "password") { inp.type = "text"; btn?.textContent = "Hide" }
        else { inp.type = "password"; btn?.textContent = "Show" }
    }
}

/**
 * Phase 317 (FR-317-13) — the A/V sync card's one status line. Every word is the server's: it is the only
 * party that can reach the sidecar, and the mount check is a `/stat` per library root through it.
 */
private suspend fun loadAvSyncStatus() {
    val el = document.getElementById("avsync-status") as? HTMLElement ?: return
    val s = MediaApi.avSyncSettings()
    if (s == null) { el.innerHTML = """<span class="muted">Couldn't ask the server.</span>"""; return }
    // FR-317-16 — the line now renders with the switch off too, and a switched-off check is not a failure:
    // a plain badge there, the red one kept for a sidecar that cannot do the work it was asked to do.
    val badge = when {
        s.reachable -> """<span class="badge ok tiny">Ready</span>"""
        !s.enabled -> """<span class="badge tiny">Off</span>"""
        else -> """<span class="badge bad tiny">Not measuring</span>"""
    }
    el.innerHTML = """$badge ${s.status.esc()}"""
}

// Phase 157 — wire the Bazarr card. Same shape as wireSeerr (no rescan/root-folder — Bazarr isn't a
// library-mapping source either), plus the two plain-boolean service toggles.
private fun wireBazarr(scope: CoroutineScope) {
    document.getElementById("bazarr-enabled-toggle")?.addEventListener("click") {
        bazarrEnabled = !bazarrEnabled
        updateToggle("bazarr-enabled-toggle", bazarrEnabled)
        (document.getElementById("bazarr-on") as? HTMLElement)?.style?.display = if (bazarrEnabled) "block" else "none"
        refreshTomlPreview(readForm())
    }
    document.getElementById("bazarr-autosearch-toggle")?.addEventListener("click") {
        bazarrAutoSearch = !bazarrAutoSearch
        updateToggle("bazarr-autosearch-toggle", bazarrAutoSearch)
        refreshTomlPreview(readForm())
    }
    document.getElementById("bazarr-history-toggle")?.addEventListener("click") {
        bazarrShowHistory = !bazarrShowHistory
        updateToggle("bazarr-history-toggle", bazarrShowHistory)
        refreshTomlPreview(readForm())
    }
    listOf("bazarr-url", "bazarr-key").forEach { id ->
        document.getElementById(id)?.addEventListener("input") { refreshTomlPreview(readForm()) }
    }
    document.getElementById("bazarr-test-btn")?.addEventListener("click") {
        scope.launch {
            val el = document.getElementById("chk-bazarr") as? HTMLElement ?: return@launch
            if (getInputValue("bazarr-key").isBlank()) {
                el.innerHTML = """<span class="badge" style="font-size:.72rem">Key hidden — Save, then use “Test connections” (top) to verify the stored key</span>"""
                return@launch
            }
            el.textContent = "Testing…"
            val r = ConfigApi.testBazarr(getInputValue("bazarr-url"), getInputValue("bazarr-key"))
            when {
                r == null -> el.innerHTML = """<span class="badge bad">Request failed</span>"""
                r.ok -> el.innerHTML = """<span class="badge ok">${r.detail.esc()}</span>"""
                else -> el.innerHTML = """<span class="badge bad">${r.detail.esc()}</span>"""
            }
        }
    }
    document.getElementById("bazarr-key-reveal")?.addEventListener("click") {
        val inp = document.getElementById("bazarr-key") as? HTMLInputElement ?: return@addEventListener
        val btn = document.getElementById("bazarr-key-reveal") as? HTMLElement
        if (inp.type == "password") { inp.type = "text"; btn?.textContent = "Hide" }
        else { inp.type = "password"; btn?.textContent = "Show" }
    }
}

// ── Phase 273 — the subtitle check on the Bazarr card ─────────────────────────────────────────────

private fun wireSubtitleCheck(scope: CoroutineScope) {
    document.getElementById("subcheck-save")?.addEventListener("click", {
        scope.launch {
            val out = document.getElementById("subcheck-save-out") as? HTMLElement
            out?.textContent = "Saving\u2026"
            // The action is chosen under Processing ▸ Subtitles and saved through this same route: read it back rather than send a stale one.
            val action = dev.jellystructure.api.SubtitleCheckApi.settings()?.action ?: "report"
            val saved = dev.jellystructure.api.SubtitleCheckApi.saveSettings(dev.jellystructure.api.SubtitleCheckSettings(
                action = action,
                dailyDownloadBudget = getInputValue("subcheck-budget").toIntOrNull() ?: 100,
                bazarrReachUrl = getInputValue("subcheck-reach"),
            ))
            out?.textContent = if (saved != null) "Saved" else "Couldn't save"
            if (saved != null) loadSubtitleCheck(scope, fresh = true)
        }
    })
    scope.launch { loadSubtitleCheck(scope) }
}

/** Asks the Bazarr card for its current state again — after Processing ▸ Subtitles changed what it does about a subtitle that does not fit. */
internal fun refreshSubtitleCheck(scope: CoroutineScope) {
    scope.launch { loadSubtitleCheck(scope, fresh = true) }
}

private suspend fun loadSubtitleCheck(scope: CoroutineScope, fresh: Boolean = false) {
    val settings = dev.jellystructure.api.SubtitleCheckApi.settings() ?: return
    setInputValue("subcheck-budget", settings.dailyDownloadBudget.toString())
    setInputValue("subcheck-reach", settings.bazarrReachUrl)
    (document.getElementById("subcheck-mode-badge") as? HTMLElement)?.innerHTML = when (settings.action) {
        "fix" -> """<span class="badge ok" style="font-size:.72rem">Fix it</span>"""
        "ask" -> """<span class="badge warn" style="font-size:.72rem">Ask me first</span>"""
        else -> """<span class="badge" style="font-size:.72rem">Only report</span>"""
    }
    // Dev review item 8 — while it only reports, say what *Fix it* would do with the verdicts so far.
    val would = if (settings.action == "report") dev.jellystructure.api.SubtitleCheckApi.summary()?.fixWould else null
    (document.getElementById("subcheck-would") as? HTMLElement)?.innerHTML = if (would == null) "" else {
        val parts = listOfNotNull(
            would.sync.takeIf { it > 0 }?.let { "sync $it" },
            would.replace.takeIf { it > 0 }?.let { "replace $it" },
            would.move.takeIf { it > 0 }?.let { "move $it to their own episode" },
            would.ask.takeIf { it > 0 }?.let { "ask you about $it" },
            would.hide.takeIf { it > 0 }?.let { "hide $it from viewers" },
        )
        if (parts.isEmpty()) """<span class="muted">So far every checked subtitle fits: <b>Fix it</b> would have nothing to do.</span>"""
        else "With <b>Fix it</b>, the checks so far would: ${parts.joinToString(" · ")}."
    }
    val advice = dev.jellystructure.api.SubtitleCheckApi.advice(fresh)
    val hookEl = document.getElementById("subcheck-hook") as? HTMLElement
    val advEl = document.getElementById("subcheck-advisor") as? HTMLElement
    if (advice == null || !advice.configured) { hookEl?.innerHTML = ""; advEl?.innerHTML = ""; return }
    val last = advice.hookLastCalledAt
    val cmd = advice.hookCommand
    hookEl?.innerHTML = buildString {
        append("<b>Bazarr's call after each download:</b> ")
        append(if (last == null) "Waiting for Bazarr's first call." else "Last called ${dev.jellystructure.formatStoredTs((last / 1000).toString())}.")
        if (cmd != null) append("""<div style="display:flex;gap:6px;align-items:flex-start;margin-top:6px"><code id="subcheck-cmd" style="flex:1;min-width:0;overflow-wrap:anywhere;font-size:.72rem">${cmd.esc()}</code><button id="subcheck-copy" class="btn sm ghost" style="flex:none">Copy</button></div>""")
        else append("""<div class="muted" style="margin-top:4px">Set the address above (or the Jellyfin webhook's) to get the command.</div>""")
    }
    document.getElementById("subcheck-copy")?.addEventListener("click", {
        val text = document.getElementById("subcheck-cmd")?.textContent ?: ""
        runCatching { dev.jellystructure.copyToClipboard(text) }
        (document.getElementById("subcheck-copy") as? HTMLElement)?.textContent = "Copied"
    })
    advEl?.innerHTML = when {
        !advice.reachable -> """<div class="note warn" style="margin-top:10px"><span class="tiny">Couldn't reach Bazarr.</span></div>"""
        advice.findings.isEmpty() -> ""
        else -> settingsIndicator("subs", advice.findings.size, null)   // Phase 285 (FR-285-12) — the findings live on the Dashboard
    }
}

// Phase 139 — request-language intents (Original/Dansk-Nordic etc.). Plain list, no drag-reorder (order
// doesn't affect behaviour here); rebuilt into the DOM on every add/remove/default-change, with
// event-delegated input/change/click listeners on the container (matches the codebase's `data-act`
// delegation convention, e.g. TrackEditor.kt) so a rebuild never needs to re-bind per-row listeners.
private fun renderRequestLanguageRows() {
    val rows = document.getElementById("rl-rows") as? HTMLElement ?: return
    rows.innerHTML = requestLanguageIntents.mapIndexed { i, intent ->
        """<div class="row" data-i="$i" style="gap:8px;align-items:center;padding:8px 0;border-bottom:1px solid var(--line);flex-wrap:wrap">
          <input class="input rl-f" data-f="id" data-i="$i" value="${intent.id.esc()}" placeholder="id" style="width:90px" title="Sent by the app, e.g. nordic">
          <input class="input rl-f" data-f="label" data-i="$i" value="${intent.label.esc()}" placeholder="Label" style="width:110px" title="Shown on TV, e.g. Dansk">
          <input class="input rl-f" data-f="flag" data-i="$i" value="${intent.flag.esc()}" placeholder="cc" style="width:52px" title="ISO-639-1 language code for the flag, e.g. da — blank = original-language flag">
          <input class="input rl-f" data-f="base_profile" data-i="$i" value="${intent.baseProfile.esc()}" placeholder="Base profile" style="width:130px" title="An existing Radarr/Sonarr quality profile name to clone">
          <input class="input rl-f input-fs82" data-f="match" data-i="$i" value="${intent.match.esc()}" placeholder="Release-title regex (blank = use base profile as-is)" style="flex:1;min-width:220px;font-family:'JetBrains Mono',monospace;">
          <label class="tiny row center" style="gap:4px;white-space:nowrap;cursor:pointer"><input type="checkbox" class="rl-f" data-f="strict" data-i="$i"${if (intent.strict) " checked" else ""}> strict</label>
          <label class="tiny row center" style="gap:4px;white-space:nowrap;cursor:pointer"><input type="radio" name="rl-default" class="rl-f" data-f="default" data-i="$i"${if (intent.default) " checked" else ""}> default</label>
          <button class="btn sm ghost btn-ico" data-act="rl-remove" data-i="$i" type="button">✕</button>
        </div>"""
    }.joinToString("")

    val kidsSel = document.getElementById("rl-kids-default") as? HTMLSelectElement
    kidsSel?.innerHTML = """<option value="">(none — use each viewer's/global default)</option>""" +
        requestLanguageIntents.joinToString("") { """<option value="${it.id.esc()}"${if (it.id.isNotBlank() && it.id == requestLanguageKidsDefault) " selected" else ""}>${it.label.esc()}</option>""" }
}

private fun wireRequestLanguage(scope: CoroutineScope) {
    document.getElementById("rl-add")?.addEventListener("click") {
        requestLanguageIntents.add(RequestLanguageIntent(default = requestLanguageIntents.isEmpty()))
        renderRequestLanguageRows()
        refreshTomlPreview(readForm())
    }
    document.getElementById("rl-rows")?.addEventListener("input") { ev ->
        val target = ev.target as? HTMLInputElement ?: return@addEventListener
        if (!target.classList.contains("rl-f")) return@addEventListener
        val i = target.getAttribute("data-i")?.toIntOrNull() ?: return@addEventListener
        val f = target.getAttribute("data-f") ?: return@addEventListener
        val cur = requestLanguageIntents.getOrNull(i) ?: return@addEventListener
        requestLanguageIntents[i] = when (f) {
            "id" -> cur.copy(id = target.value)
            "label" -> cur.copy(label = target.value)
            "flag" -> cur.copy(flag = target.value)
            "base_profile" -> cur.copy(baseProfile = target.value)
            "match" -> cur.copy(match = target.value)
            else -> cur
        }
        refreshTomlPreview(readForm())
    }
    document.getElementById("rl-rows")?.addEventListener("change") { ev ->
        val target = ev.target as? HTMLInputElement ?: return@addEventListener
        val i = target.getAttribute("data-i")?.toIntOrNull() ?: return@addEventListener
        when (target.getAttribute("data-f")) {
            "strict" -> requestLanguageIntents[i] = requestLanguageIntents[i].copy(strict = target.checked)
            "default" -> {
                for (j in requestLanguageIntents.indices) requestLanguageIntents[j] = requestLanguageIntents[j].copy(default = j == i)
                renderRequestLanguageRows()
            }
        }
        refreshTomlPreview(readForm())
    }
    document.getElementById("rl-rows")?.addEventListener("click") { ev ->
        val btn = (ev.target as? HTMLElement)?.closest("[data-act='rl-remove']") as? HTMLElement ?: return@addEventListener
        val i = btn.getAttribute("data-i")?.toIntOrNull() ?: return@addEventListener
        requestLanguageIntents.removeAt(i)
        renderRequestLanguageRows()
        refreshTomlPreview(readForm())
    }
    document.getElementById("rl-kids-default")?.addEventListener("change") {
        requestLanguageKidsDefault = (document.getElementById("rl-kids-default") as? HTMLSelectElement)?.value?.takeIf { it.isNotBlank() }
        refreshTomlPreview(readForm())
    }
    document.getElementById("rl-preview-btn")?.addEventListener("click") { scope.launch { runRequestLanguagePlan(preview = true) } }
    document.getElementById("rl-provision-btn")?.addEventListener("click") { scope.launch { runRequestLanguagePlan(preview = false) } }
}

private suspend fun runRequestLanguagePlan(preview: Boolean) {
    val chk = document.getElementById("chk-rl") as? HTMLElement
    val planEl = document.getElementById("rl-plan") as? HTMLElement
    chk?.textContent = if (preview) "Checking…" else "Applying…"
    val lines = if (preview) ConfigApi.previewRequestLanguage() else ConfigApi.provisionRequestLanguage()
    if (lines == null) {
        chk?.innerHTML = """<span class="badge bad">Request failed — check Radarr/Sonarr are connected above</span>"""
        return
    }
    chk?.innerHTML = if (preview) "" else """<span class="badge ok">Done — reload this page to see the stored profile ids</span>"""
    planEl?.style?.display = "block"
    planEl?.innerHTML = if (lines.isEmpty())
        """<span class="tiny muted">Nothing to provision — every intent's "match" is blank (Original-shaped needs no custom format).</span>"""
    else buildString {
        append("""<table class="wf-table"><tbody>""")
        for (l in lines) {
            val cls = when (l.action) { "create", "created" -> "ok"; "failed" -> "bad"; else -> "warn" }
            append("""<tr><td class="muted tiny">${l.arrKind.esc()}</td><td class="tiny">${l.kind.esc()}</td><td>${l.name.esc()}</td><td><span class="badge $cls" style="font-size:.7rem">${l.action.esc()}</span></td></tr>""")
        }
        append("</tbody></table>")
    }
}

// "stored ✓" on load when a key is on file (the field stays masked/blank); "valid/invalid" after a test.
private fun setArrKeyBadge(kind: String, stored: Boolean) = setStoredBadgeById("$kind-key-badge", stored)

// Security fix (H3) — same "stored ✓ / hidden" indicator as setArrKeyBadge, addressable by the
// element's literal id for badges that don't follow the "$kind-key-badge" naming (jf-token-badge).
private fun setStoredBadgeById(badgeId: String, stored: Boolean) {
    val b = document.getElementById(badgeId) as? HTMLElement ?: return
    if (stored) { b.style.display = "inline"; b.innerHTML = """<span class="badge ok" style="font-size:.72rem">stored ✓</span>""" }
    else { b.style.display = "none"; b.innerHTML = "" }
}

private fun setArrKeyBadgeResult(kind: String, ok: Boolean) {
    val b = document.getElementById("$kind-key-badge") as? HTMLElement ?: return
    b.style.display = "inline"
    b.innerHTML = if (ok) """<span class="badge ok" style="font-size:.72rem">valid ✓</span>"""
                  else """<span class="badge bad" style="font-size:.72rem">invalid ✗</span>"""
}

// Phase 106 — age-rating region cascade card (Settings ▸ Metadata). Mirrors design/app/settings.html's
// rc-list/rc-item/rc-add/rc-menu markup: reorder (▲▼ + drag), remove, add-from-catalog.
private fun renderAgeRatingCascade() {
    val listEl = document.getElementById("rc-list") as? HTMLElement ?: return
    listEl.innerHTML = ""
    if (ageRatingCascade.isEmpty()) {
        val empty = document.createElement("div") as HTMLElement
        empty.className = "tiny muted"
        empty.style.padding = "6px 2px"
        empty.textContent = "No regions added — age ratings won't be shown until you add at least one."
        listEl.appendChild(empty)
    }
    ageRatingCascade.forEachIndexed { i, cc ->
        val region = CertificationCatalog.BY_CODE[cc] ?: return@forEachIndexed
        val li = document.createElement("li") as HTMLElement
        li.className = "rc-item" + (if (i == 0) " top" else "")
        li.setAttribute("draggable", "true")

        // DEB-8241 (FR-3, FR-5) — one DOM for both layouts: `.rcp-head` and `.rcp-meta` are `display: contents` above the
        // switch width and the row's two lines below it (wf.css). `.rc-actions` stays a direct child of the li.
        val head = document.createElement("span"); head.className = "rcp-head"
        val meta = document.createElement("span"); meta.className = "rcp-meta"
        val grip = document.createElement("span"); grip.className = "rc-grip"; grip.textContent = "⠿"
        val ord = document.createElement("span"); ord.className = "rc-ord"; ord.textContent = (i + 1).toString()
        val ccEl = document.createElement("span"); ccEl.className = "rc-cc"; ccEl.textContent = region.code
        val nameEl = document.createElement("span"); nameEl.className = "rc-name rcp-name"; nameEl.textContent = region.name
        val sysEl = document.createElement("span"); sysEl.className = "rc-sys"; sysEl.textContent = region.system
        val scaleEl = document.createElement("span"); scaleEl.className = "rc-scale"
        scaleEl.innerHTML = region.scale.joinToString("") { "<span>${it}</span>" }
        val last = ageRatingCascade.size - 1
        val moveUp = { if (i > 0) { ageRatingCascade.add(i - 1, ageRatingCascade.removeAt(i)); renderAgeRatingCascade() } }
        val moveDown = { if (i < last) { ageRatingCascade.add(i + 1, ageRatingCascade.removeAt(i)); renderAgeRatingCascade() } }
        val remove = { ageRatingCascade.removeAt(i); renderAgeRatingCascade() }
        val moveTop = { if (i > 0) { ageRatingCascade.add(0, ageRatingCascade.removeAt(i)); renderAgeRatingCascade() } }
        head.appendChild(grip); head.appendChild(ord); head.appendChild(ccEl); head.appendChild(nameEl)
        // FR-4 — the ⋯ and its popover: the shipped `.menu-wrap` / `.menu-btn` / `.menu` / `.menu-item`, wired by muWireMenus() below.
        val more = document.createElement("span") as HTMLElement; more.className = "menu-wrap rcp-more"
        val moreBtn = document.createElement("span"); moreBtn.className = "rc-btn rcp-more-btn menu-btn"; moreBtn.textContent = "⋯"
        moreBtn.setAttribute("title", "More actions")
        val menu = document.createElement("span"); menu.className = "menu rcp-menu"
        listOf(
            Triple("⤒", "Move to top", i == 0) to moveTop,
            Triple("▲", "Move up", i == 0) to moveUp,
            Triple("▼", "Move down", i == last) to moveDown,
            Triple("✕", "Remove", false) to remove,
        ).forEach { (item, act) ->
            val (glyph, label, disabled) = item
            val mi = document.createElement("span") as HTMLElement
            mi.className = "menu-item rcp-mi" + (if (label == "Remove") " rcp-mi-bad" else "") + (if (disabled) " dis" else "")
            val ic = document.createElement("span"); ic.className = "mi-ic"; ic.textContent = glyph
            mi.appendChild(ic); mi.appendChild(document.createTextNode(label))
            mi.addEventListener("click") { act() }
            menu.appendChild(mi)
        }
        more.appendChild(moreBtn); more.appendChild(menu)
        head.appendChild(more)
        meta.appendChild(sysEl); meta.appendChild(scaleEl)
        if (i == 0) {
            val tag = document.createElement("span"); tag.className = "rc-top-tag"; tag.textContent = "shown by default"
            meta.appendChild(tag)
        }
        li.appendChild(head); li.appendChild(meta)
        val actions = document.createElement("span"); actions.className = "rc-actions"
        val up = document.createElement("span") as HTMLElement
        up.className = "rc-btn up" + (if (i == 0) " dis" else ""); up.textContent = "▲"; up.title = "Move up"
        up.addEventListener("click") { moveUp() }
        val down = document.createElement("span") as HTMLElement
        down.className = "rc-btn down" + (if (i == last) " dis" else ""); down.textContent = "▼"; down.title = "Move down"
        down.addEventListener("click") { moveDown() }
        val rm = document.createElement("span") as HTMLElement
        rm.className = "rc-btn rm"; rm.textContent = "✕"; rm.title = "Remove"
        rm.addEventListener("click") { remove() }
        actions.appendChild(up); actions.appendChild(down); actions.appendChild(rm)
        li.appendChild(actions)

        li.addEventListener("dragstart") { rcDragFrom = cc; li.classList.add("dragging") }
        li.addEventListener("dragend") { rcDragFrom = null; renderAgeRatingCascade() }
        li.addEventListener("dragover") { e -> e.preventDefault(); if (rcDragFrom != null && rcDragFrom != cc) li.classList.add("drag-over") }
        li.addEventListener("dragleave") { li.classList.remove("drag-over") }
        li.addEventListener("drop") { e ->
            e.preventDefault()
            val from = rcDragFrom
            if (from != null && from != cc) {
                ageRatingCascade.remove(from)
                ageRatingCascade.add(ageRatingCascade.indexOf(cc), from)
                renderAgeRatingCascade()
            }
        }
        listEl.appendChild(li)
    }
    muWireMenus(listEl)   // DEB-8241 (FR-4) — the rows were just rebuilt, so their ⋯ menus are wired again
    renderAgeRatingMenu()
}

private fun renderAgeRatingMenu() {
    val menuEl = document.getElementById("rc-menu") as? HTMLElement ?: return
    val avail = CertificationCatalog.REGIONS.filter { it.code !in ageRatingCascade }
    if (avail.isEmpty()) {
        menuEl.innerHTML = """<div class="tiny muted" style="padding:8px 9px;">All regions added.</div>"""
        return
    }
    menuEl.innerHTML = avail.joinToString("") { r ->
        """<div class="rc-mi" data-add="${r.code}"><span class="rc-cc">${r.code}</span><span class="rc-name">${r.name}</span><span class="rc-sys">${r.system}</span></div>"""
    }
    menuEl.querySelectorAll("[data-add]").let { els ->
        for (i in 0 until els.length) {
            val el = els.item(i) as? HTMLElement ?: continue
            el.addEventListener("click") {
                val code = el.getAttribute("data-add") ?: return@addEventListener
                ageRatingCascade.add(code)
                (document.getElementById("rc-add-wrap") as? HTMLElement)?.classList?.remove("open")
                renderAgeRatingCascade()
            }
        }
    }
}

private fun wireAgeRatingCascade() {
    val addBtn = document.getElementById("rc-add") as? HTMLElement ?: return
    val addWrap = document.getElementById("rc-add-wrap") as? HTMLElement ?: return
    addBtn.addEventListener("click") { e ->
        e.stopPropagation()
        addWrap.classList.toggle("open")
    }
    document.addEventListener("click") { addWrap.classList.remove("open") }
}

private fun renderArrRoots(kind: String, roots: List<String>) {
    val el = document.getElementById("$kind-roots") as? HTMLElement ?: return
    el.innerHTML = if (roots.isEmpty()) "" else "Root folders: " + roots.joinToString(", ") { """<code>${it.esc()}</code>""" }
}

/** Fetch the *arr's root folders (saved creds) and pre-fill blank local paths of matching-type libraries. */
private suspend fun importArrRoots(kind: String) {
    val rootsEl = document.getElementById("$kind-roots") as? HTMLElement ?: return
    rootsEl.textContent = "Fetching root folders…"
    val roots = ConfigApi.getArrRootFolders(kind)
    if (roots.isEmpty()) { rootsEl.innerHTML = """<span class="badge bad">No root folders — save &amp; test the connection first</span>"""; return }
    renderArrRoots(kind, roots)
    val wantMovies = kind == "radarr"
    var filled = 0
    libraryMappings = libraryMappings.map { lib ->
        val isMovie = lib.collectionType.contains("movie", ignoreCase = true)
        val isTv = lib.collectionType.contains("tv", ignoreCase = true) || lib.collectionType.contains("show", ignoreCase = true)
        val matchesKind = if (wantMovies) isMovie else isTv
        if (matchesKind && lib.localPath.isBlank()) {
            val best = roots.firstOrNull { it.contains(lib.name, ignoreCase = true) } ?: roots.first()
            filled++
            lib.copy(localPath = best)
        } else lib
    }.toMutableList()
    if (libraryMappings.isNotEmpty()) { renderLibraryList(); renderJellyfinAdvisor() }
    refreshTomlPreview(readForm())
    if (filled > 0) rootsEl.innerHTML += """ <span class="badge ok">Pre-filled $filled librar${if (filled == 1) "y" else "ies"}</span>"""
}

private fun showSettingsMsg(msg: String, ok: Boolean) {
    val el = document.getElementById("settings-msg") as? HTMLElement ?: return
    el.style.display = "block"
    el.innerHTML = """<span class="badge ${if (ok) "ok" else "bad"}">$msg</span>"""
}

// Phase 111 — Settings ▸ Connections ▸ "API keys" card.
@Serializable
private data class ApiKeySummary(
    val id: String,
    val name: String,
    @SerialName("jellyfin_user_id") val jellyfinUserId: String,
    @SerialName("jellyfin_username") val jellyfinUsername: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("last_used_at") val lastUsedAt: Long? = null,
)

private var apiKeyUsers: List<dev.jellystructure.api.JellyfinUser> = emptyList()

private suspend fun loadApiKeysCard(scope: CoroutineScope) {
    apiKeyUsers = runCatching { dev.jellystructure.api.RaviloApi.getUsers() }.getOrDefault(emptyList())
    (document.getElementById("apikey-user") as? HTMLSelectElement)?.innerHTML =
        apiKeyUsers.joinToString("") { u -> """<option value="${u.id}" data-name="${u.displayName.esc()}">${u.displayName.esc()}</option>""" }
    refreshApiKeyList(scope)

    document.getElementById("apikey-create-btn")?.addEventListener("click") {
        scope.launch {
            val name = (document.getElementById("apikey-name") as? HTMLInputElement)?.value?.trim().orEmpty()
            val userSel = document.getElementById("apikey-user") as? HTMLSelectElement
            val userId = userSel?.value.orEmpty()
            val userName = apiKeyUsers.firstOrNull { it.id == userId }?.displayName.orEmpty()
            if (name.isBlank() || userId.isBlank()) return@launch
            // Bug fix: this used to hand-build the JSON body via string interpolation, stripping only
            // `"` — a name/username containing a backslash or control character would still produce
            // malformed JSON. A same-type Map<String, String> serializes safely (matches the
            // reach-url-save pattern elsewhere on this page).
            val body = mapOf("name" to name, "jellyfin_user_id" to userId, "jellyfin_username" to userName)
            val token = runCatching {
                val resp = httpClient.post("/api/settings/api-keys") { contentType(ContentType.Application.Json); setBody(body) }
                if (resp.status.value in 200..299) resp.body<Map<String, String>>()["token"] else null
            }.getOrNull()
            if (token != null) {
                (document.getElementById("apikey-created") as? HTMLElement)?.let {
                    it.style.display = "block"
                    it.innerHTML = """<b>Key created — copy it now, it won't be shown again:</b><div class="input mono" style="margin-top:6px;user-select:all;word-break:break-all;">${token.esc()}</div>"""
                }
                (document.getElementById("apikey-name") as? HTMLInputElement)?.value = ""
                refreshApiKeyList(scope)
            }
        }
    }
}

// Bug fix: this used to spin up its own throwaway kotlinx.coroutines.MainScope() on every call instead
// of reusing the page's own scope — every other async action on this page (and the rest of Settings.kt)
// launches on the scope handed to it by the tab's own load function, which gets cancelled when the admin
// navigates away. Now consistent with that.
private fun refreshApiKeyList(scope: CoroutineScope) {
    val listEl = document.getElementById("apikey-list") as? HTMLElement ?: return
    scope.launch {
        val keys = runCatching { httpClient.get("/api/settings/api-keys").body<List<ApiKeySummary>>() }.getOrDefault(emptyList())
        if (keys.isEmpty()) {
            listEl.innerHTML = """<span class="muted tiny">No API keys yet.</span>"""
            return@launch
        }
        listEl.innerHTML = keys.joinToString("") { k ->
            val lastUsed = k.lastUsedAt?.let { dev.jellystructure.formatStoredTs(it.toString()) } ?: "never"
            """<div class="row center" style="padding:8px 0;border-top:1px solid var(--line);">
                 <div style="flex:1;min-width:0;">
                   <b style="font-size:.88rem;">${k.name.esc()}</b>
                   <div class="tiny muted">acts as ${k.jellyfinUsername.esc()} · last used $lastUsed</div>
                 </div>
                 <button class="btn sm ghost apikey-revoke-btn" data-id="${k.id}">Revoke</button>
               </div>"""
        }
        listEl.querySelectorAll(".apikey-revoke-btn").let { nodes ->
            for (i in 0 until nodes.length) {
                val btn = nodes.item(i) as? HTMLElement ?: continue
                btn.addEventListener("click") {
                    val id = btn.getAttribute("data-id") ?: return@addEventListener
                    scope.launch {
                        runCatching { httpClient.delete("/api/settings/api-keys/$id") }
                        refreshApiKeyList(scope)
                    }
                }
            }
        }
    }
}

// DEB-8533 (FR-1) — Settings ▸ Connections ▸ "Monitor tokens" card. Renders what the server sends; nothing is kept here.
private suspend fun loadMonitorTokensCard(scope: CoroutineScope) {
    refreshMonitorTokenList(scope)
    document.getElementById("montok-create-btn")?.addEventListener("click") {
        scope.launch {
            val nameEl = document.getElementById("montok-name") as? HTMLInputElement
            val name = nameEl?.value?.trim().orEmpty()
            if (name.isBlank()) return@launch
            val issued = runCatching {
                val resp = httpClient.post("/api/settings/monitor-tokens") { contentType(ContentType.Application.Json); setBody(dev.jellystructure.model.CreateMonitorTokenRequest(name)) }
                if (resp.status.value in 200..299) resp.body<dev.jellystructure.model.MonitorTokenIssued>() else null
            }.getOrNull()
            if (issued != null) {
                (document.getElementById("montok-created") as? HTMLElement)?.let {
                    it.style.display = "block"
                    it.innerHTML = """<b>Token created — copy it now, it won't be shown again:</b><div class="input mono" id="montok-plaintext" style="margin-top:6px;user-select:all;word-break:break-all;">${issued.token.esc()}</div>"""
                }
                nameEl?.value = ""
                refreshMonitorTokenList(scope)
            }
        }
    }
}

private fun refreshMonitorTokenList(scope: CoroutineScope) {
    val listEl = document.getElementById("montok-list") as? HTMLElement ?: return
    scope.launch {
        val tokens = runCatching { httpClient.get("/api/settings/monitor-tokens").body<List<dev.jellystructure.model.MonitorTokenSummary>>() }.getOrDefault(emptyList())
        if (tokens.isEmpty()) {
            listEl.innerHTML = """<span class="muted tiny">No monitor tokens yet.</span>"""
            return@launch
        }
        listEl.innerHTML = tokens.joinToString("") { t ->
            val lastUsed = t.lastUsedAt?.let { dev.jellystructure.formatStoredTs(it.toString()) } ?: "never"
            """<div class="row center montok-row" style="padding:8px 0;border-top:1px solid var(--line);">
                 <div style="flex:1;min-width:0;">
                   <b style="font-size:.88rem;">${t.name.esc()}</b>
                   <div class="tiny muted">created ${dev.jellystructure.formatStoredTs(t.createdAt.toString())} · last used $lastUsed</div>
                 </div>
                 <button class="btn sm ghost montok-revoke-btn" data-id="${t.id.esc()}">Revoke</button>
               </div>"""
        }
        listEl.querySelectorAll(".montok-revoke-btn").let { nodes ->
            for (i in 0 until nodes.length) {
                val btn = nodes.item(i) as? HTMLElement ?: continue
                btn.addEventListener("click") {
                    val id = btn.getAttribute("data-id") ?: return@addEventListener
                    scope.launch {
                        runCatching { httpClient.delete("/api/settings/monitor-tokens/$id") }
                        (document.getElementById("montok-created") as? HTMLElement)?.style?.display = "none"
                        refreshMonitorTokenList(scope)
                    }
                }
            }
        }
    }
}

// Phase 114 — Settings ▸ Download tools ▸ "Realtime ingest" card.
// Phase 165 — mirrors dev.jellystructure.server.routes.JellyfinWebhookStatus/IngestStatus.
@Serializable
private data class JellyfinWebhookStatus(
    val reachable: Boolean,
    @SerialName("plugin_installed") val pluginInstalled: Boolean = false,
    @SerialName("plugin_version") val pluginVersion: String? = null,
    @SerialName("plugin_available_version") val pluginAvailableVersion: String? = null,
    @SerialName("destination_configured") val destinationConfigured: Boolean = false,
    @SerialName("destination_url") val destinationUrl: String? = null,
    @SerialName("restart_pending") val restartPending: Boolean = false,
)

@Serializable
private data class IngestStatus(
    @SerialName("webhook_secret") val webhookSecret: String,
    val realtime: Boolean,
    @SerialName("jellyfin_reach_url") val jellyfinReachUrl: String = "",
    val jellyfin: JellyfinWebhookStatus? = null,
    @SerialName("last_webhook_received_at") val lastWebhookReceivedAt: Long? = null,
    // Phase 181 — replaces the deleted change-feed listener's listener_connected/last_event_at (that
    // socket never delivered a usable event on this Jellyfin version). last_successful_ingest_at covers
    // every realtime-ingest path (webhook, library sweep, dirty-set retry) uniformly.
    @SerialName("last_successful_ingest_at") val lastSuccessfulIngestAt: Long? = null,
    @SerialName("outstanding_retry_count") val outstandingRetryCount: Long = 0,
)

@Serializable
private data class TestLiveResult(val delivered: Boolean, val message: String)

private suspend fun loadIngestCard() {
    val status = runCatching { httpClient.get("/api/settings/ingest-status").body<IngestStatus>() }.getOrNull() ?: return
    renderIngestCard(status)
    (document.getElementById("ingest-reach-url") as? HTMLInputElement)?.value = status.jellyfinReachUrl

    // Phase 181 — every scan cycle also converges on Jellyfin's actual catalog directly (a set-difference
    // sweep), independent of the webhook plugin above and of whether "Realtime ingest" itself is on; this
    // line reports THAT backstop, not a second live listener (the old change-feed socket never worked and
    // was removed).
    (document.getElementById("ingest-listener-detail") as? HTMLElement)?.textContent = buildString {
        append("Backstop: every scan also checks Jellyfin's catalog directly, so a missed item is never permanently lost")
        if (status.lastSuccessfulIngestAt != null) append(" — last successful ingest ${dev.jellystructure.formatStoredTs(status.lastSuccessfulIngestAt.toString())}")
        if (status.outstandingRetryCount > 0) append(" · ${status.outstandingRetryCount} item(s) awaiting retry")
    }

    // 2026-08-14 amendment (FR-165-7) — the fallback line above only ever reflected the change-feed
    // listener; this is the primary Jellyfin-webhook path's own signal, shown separately so a dead
    // primary path can never again hide behind the fallback's own traffic.
    (document.getElementById("ingest-webhook-detail") as? HTMLElement)?.textContent =
        if (status.lastWebhookReceivedAt != null) "Jellyfin webhook: last received ${dev.jellystructure.formatStoredTs(status.lastWebhookReceivedAt.toString())}"
        else "Jellyfin webhook: nothing received yet"

    document.getElementById("ingest-reach-url-save")?.addEventListener("click") {
        settingsScope?.launch {
            val url = (document.getElementById("ingest-reach-url") as? HTMLInputElement)?.value?.trim() ?: return@launch
            val msgEl = document.getElementById("ingest-reach-url-msg") as? HTMLElement
            msgEl?.textContent = "Saving…"
            val ok = runCatching {
                httpClient.post("/api/settings/ingest/reach-url") {
                    contentType(ContentType.Application.Json)
                    setBody(mapOf("url" to url))
                }.status == HttpStatusCode.NoContent
            }.getOrDefault(false)
            msgEl?.textContent = if (ok) "Saved ✓" else "Failed"
            if (ok) loadIngestCard()
        }
    }
}

/** Phase 165 (FR-165-4) — the five states, each with its own single next action. */
private fun renderIngestCard(status: IngestStatus) {
    val badge = document.getElementById("ingest-status-badge") as? HTMLElement
    val card = document.getElementById("ingest-jellyfin-card") as? HTMLElement ?: return
    val jf = status.jellyfin

    fun setBadge(text: String, cls: String) {
        badge?.textContent = text
        badge?.setAttribute("style", "font-size:.7rem;$cls")
    }

    when {
        jf == null || !jf.reachable -> {
            setBadge("Jellyfin unreachable", "background:var(--bad-soft,rgba(240,80,80,.15));color:var(--bad,#f05050)")
            card.innerHTML = """<p class="hint" style="margin:0">Connect Jellyfin first — see the <a href="#/settings?tab=connections">Connections</a> tab.</p>"""
        }
        !jf.pluginInstalled -> {
            setBadge("Plugin not installed", "background:var(--warn-soft,rgba(240,180,60,.15));color:var(--warn,#f0b43c)")
            card.innerHTML = """
                <p class="hint" style="margin:0 0 8px">The Jellyfin <b>Webhook</b> plugin isn't installed${jf.pluginAvailableVersion?.let { " (v$it available)" } ?: " — and isn't offered by this server's repositories; install it manually in Jellyfin's own Dashboard ▸ Plugins ▸ Catalog"}.</p>
                ${if (jf.pluginAvailableVersion != null) """<button id="ingest-install-plugin" class="btn sm primary">Install the Webhook plugin</button>""" else ""}
                <div class="tiny" id="ingest-setup-msg" style="margin-top:6px"></div>"""
            document.getElementById("ingest-install-plugin")?.addEventListener("click") { runIngestSetup() }
        }
        jf.restartPending -> {
            setBadge("Restart pending", "background:var(--warn-soft,rgba(240,180,60,.15));color:var(--warn,#f0b43c)")
            card.innerHTML = """
                <p class="hint" style="margin:0 0 8px">The plugin is installed (v${jf.pluginVersion?.esc() ?: "?"}) but Jellyfin hasn't loaded it yet — it needs a restart. Every stream on the household drops for a moment.</p>
                <button id="ingest-restart-jellyfin" class="btn sm bad">Restart Jellyfin now</button>
                <span class="tiny muted" style="margin-left:8px">or restart it yourself, whenever's convenient</span>
                <div class="tiny" id="ingest-setup-msg" style="margin-top:6px"></div>"""
            document.getElementById("ingest-restart-jellyfin")?.addEventListener("click") { runIngestRestart() }
        }
        !jf.destinationConfigured -> {
            setBadge("Not configured", "background:var(--warn-soft,rgba(240,180,60,.15));color:var(--warn,#f0b43c)")
            card.innerHTML = """
                <p class="hint" style="margin:0 0 8px">Plugin v${jf.pluginVersion?.esc() ?: "?"} is installed but has no destination pointed at this install yet.</p>
                <button id="ingest-setup-jellyfin" class="btn sm primary">Set up Jellyfin webhook</button>
                <div class="tiny" id="ingest-setup-msg" style="margin-top:6px"></div>"""
            document.getElementById("ingest-setup-jellyfin")?.addEventListener("click") { runIngestSetup() }
        }
        else -> {
            setBadge("Configured", "background:var(--ok-soft,rgba(45,212,154,.15));color:var(--ok,#2dd49a)")
            card.innerHTML = """
                <div class="row center" style="gap:8px;flex-wrap:wrap">
                  <span class="mono tiny ing-url">${jf.destinationUrl?.esc() ?: ""}</span>
                  <button class="btn sm ghost" id="ingest-test-url">Test delivery now</button>
                </div>
                <div class="tiny" id="ingest-setup-msg" style="margin-top:6px"></div>"""
            // 2026-08-14 amendment (FR-165-8) — replaces the old self-loop test (this server curling its
            // own destination URL, which only ever proved the URL was reachable FROM ITSELF and missed a
            // real live failure where Jellyfin's plugin never delivered despite a correct, reachable
            // config). This asks Jellyfin to send a real webhook through its own runtime and watches for
            // it to actually arrive — see the phase-165 spec amendment for the incident this replaced it.
            document.getElementById("ingest-test-url")?.addEventListener("click") {
                settingsScope?.launch {
                    val msgEl = document.getElementById("ingest-setup-msg") as? HTMLElement
                    msgEl?.textContent = "Asking Jellyfin to send a live webhook — this can take up to 10 seconds…"
                    val response = runCatching { httpClient.post("/api/settings/ingest/test-live") }.getOrNull()
                    val result = response?.let { runCatching { it.body<TestLiveResult>() }.getOrNull() }
                    if (result != null) {
                        msgEl?.textContent = (if (result.delivered) "✓ " else "✗ ") + result.message
                        if (result.delivered) loadIngestCard()
                    } else {
                        val err = response?.let { runCatching { it.body<Map<String, String>>() }.getOrNull() }
                        msgEl?.textContent = err?.get("error") ?: "Couldn't run the test"
                    }
                }
            }
        }
    }
}

private fun runIngestSetup() {
    settingsScope?.launch {
        val msgEl = document.getElementById("ingest-setup-msg") as? HTMLElement
        msgEl?.textContent = "Working…"
        val response = runCatching { httpClient.post("/api/settings/ingest/setup-jellyfin") }.getOrNull()
        if (response != null && response.status.value in 200..299) {
            msgEl?.textContent = "Done ✓"
            loadIngestCard()
        } else {
            val body = response?.let { runCatching { it.body<Map<String, String>>() }.getOrNull() }
            msgEl?.textContent = body?.get("error") ?: "Failed — set it up manually in Jellyfin's own Dashboard ▸ Plugins ▸ Webhook"
        }
    }
}

private fun runIngestRestart() {
    settingsScope?.launch {
        val msgEl = document.getElementById("ingest-setup-msg") as? HTMLElement
        msgEl?.textContent = "Restarting…"
        val ok = runCatching { httpClient.post("/api/settings/ingest/restart-jellyfin").status.value in 200..299 }.getOrDefault(false)
        msgEl?.textContent = if (ok) "Restart requested — checking again in a moment…" else "Failed — restart it yourself"
        if (ok) { kotlinx.coroutines.delay(15_000); loadIngestCard() }
    }
}

/** DEB-6523 (FR-1) — the one line beside the *single sign-on only* toggle; null hides it. */
private fun showSignInSsoOnlyError(message: String?) {
    val box = document.getElementById("sign-in-sso-only-error") as? HTMLElement ?: return
    (document.getElementById("sign-in-sso-only-error-text") as? HTMLElement)?.textContent = message.orEmpty()
    box.style.display = if (message == null) "none" else "block"
}

private fun updateToggle(id: String, on: Boolean) {
    val el = document.getElementById(id) as? HTMLElement ?: return
    if (on) el.className = "toggle on" else el.className = "toggle"
}

// Phase 107 — country-chart multi-select for Discover/Top 10 (design/app/settings.html .reg-grid).


private fun setInputValue(id: String, value: String) {
    (document.getElementById(id) as? HTMLInputElement)?.value = value
}

private fun getInputValue(id: String): String =
    (document.getElementById(id) as? HTMLInputElement)?.value?.trim() ?: ""

private fun updateRestartBanner() {
    val banner = document.getElementById("scan-threads-restart-banner") as? HTMLElement ?: return
    if (scanThreads != effectiveScanThreads) {
        banner.style.display = "block"
        banner.innerHTML = "⚠ Thread pool size has changed — restart the application for this to take effect.<br>" +
            "Current: $effectiveScanThreads thread${if (effectiveScanThreads != 1) "s" else ""} · " +
            "Pending: $scanThreads thread${if (scanThreads != 1) "s" else ""}"
    } else {
        banner.style.display = "none"
    }
}

// Phase 55 — one panel visible at a time, selected by the rail and addressable in the URL.
internal fun showTab(name: String?) {
    val tab = name?.takeIf { it in SETTINGS_TABS } ?: "connections"
    if (tab != "ai") leaveAiSettingsTab()   // DEB-3558 — the one-time Hervør token goes when the AI section is left
    document.querySelectorAll(".settings-nav-item[data-tab]").let { nodes ->
        for (i in 0 until nodes.length) {
            val b = nodes.item(i) as? HTMLElement ?: continue
            val active = b.getAttribute("data-tab") == tab
            b.style.color = if (active) "var(--ink)" else "var(--ink-soft)"
            b.style.fontWeight = if (active) "600" else ""
            b.style.background = if (active) "var(--hi-soft)" else "transparent"
        }
    }
    document.querySelectorAll(".set-tab[data-tab]").let { nodes ->
        for (i in 0 until nodes.length) {
            val b = nodes.item(i) as? HTMLElement ?: continue
            val active = b.getAttribute("data-tab") == tab
            b.classList.toggle("on", active)
            b.setAttribute("aria-selected", active.toString())
        }
    }
    document.querySelectorAll(".set-section[data-tab]").let { nodes ->
        for (i in 0 until nodes.length) {
            val s = nodes.item(i) as? HTMLElement ?: continue
            if (s.getAttribute("data-tab") == tab) s.classList.add("tab-show") else s.classList.remove("tab-show")
        }
    }
    settingsTabShown(tab)   // DEB-8240 (FR-1, FR-3) — the chip scrolls into view, the bar re-words itself
    // ?tab= via replaceState — same Router contract as detail/metadata tabs (Phase 28); no hashchange.
    Router.updateQuery(mapOf("tab" to tab), replace = true)
}

private fun wireSettingsTabs(container: Element) {
    val navBtns = container.querySelectorAll(".settings-nav-item[data-tab], .set-tab[data-tab]")
    for (i in 0 until navBtns.length) {
        val btn = navBtns.item(i) as? HTMLElement ?: continue
        btn.addEventListener("click") { _ -> btn.getAttribute("data-tab")?.let { showTab(it); if (btn.classList.contains("set-tab")) settingsTabChosen() } }
    }
}

private fun renderQbPathMappings() {
    val container = document.getElementById("qb-path-mappings") as? HTMLElement ?: return
    if (qbPathMappings.isEmpty()) {
        container.innerHTML = """<span class="muted tiny">No mappings — paths are passed through unchanged.</span>"""
        return
    }
    container.innerHTML = qbPathMappings.mapIndexed { i, m ->
        """<div class="qbm-row" data-qb-mapping="$i">
             <input class="input qb-local input-fs82" placeholder="local path" value="${m.local.esc()}">
             <span class="muted tiny">→</span>
             <input class="input qb-remote input-fs82" placeholder="remote path" value="${m.remote.esc()}">
             <button class="btn sm ghost qb-remove-mapping btn-ico" data-idx="$i">✕</button>
           </div>"""
    }.joinToString("")
    container.querySelectorAll(".qb-local,.qb-remote").let { nodes ->
        for (i in 0 until nodes.length) {
            (nodes.item(i) as? HTMLInputElement)?.addEventListener("input") {
                syncQbMappingsFromDom()
                refreshTomlPreview(readForm())
            }
        }
    }
    container.querySelectorAll(".qb-remove-mapping").let { nodes ->
        for (i in 0 until nodes.length) {
            val btn = nodes.item(i) as? HTMLElement ?: continue
            btn.addEventListener("click") {
                val idx = btn.getAttribute("data-idx")?.toIntOrNull() ?: return@addEventListener
                qbPathMappings.removeAt(idx)
                renderQbPathMappings()
                refreshTomlPreview(readForm())
            }
        }
    }
}

private fun syncQbMappingsFromDom() {
    val container = document.getElementById("qb-path-mappings") as? HTMLElement ?: return
    container.querySelectorAll("[data-qb-mapping]").let { nodes ->
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? HTMLElement ?: continue
            val local = (el.querySelector(".qb-local") as? HTMLInputElement)?.value ?: ""
            val remote = (el.querySelector(".qb-remote") as? HTMLInputElement)?.value ?: ""
            if (i < qbPathMappings.size) qbPathMappings[i] = QBittorrentPathMapping(local, remote)
        }
    }
}

private fun renderPathCheckInline(diags: List<LibraryPathDiag>?) {
    if (diags == null) return
    val diagsByName = diags.associateBy { it.name }
    libraryMappings.forEachIndexed { i, lib ->
        val statusEl = document.getElementById("lib-path-status-$i") as? HTMLElement ?: return@forEachIndexed
        val diag = diagsByName[lib.name] ?: return@forEachIndexed
        statusEl.innerHTML = if (diag.localExists) {
            """<span class="badge ok" style="font-size:.7rem">path ✓</span>"""
        } else {
            """<span class="badge bad" style="font-size:.7rem" title="Local path not found — check mount">path ✗</span>"""
        }
    }
}

// ── Phase 218 — Chromecast card ─────────────────────────────────────────────────

private const val CC_APP_ID_HEX = "^[0-9A-Fa-f]{8}$"

/** Renders the card's state from what the form holds + the server's honest status (FR-218-4/7). */
private fun renderChromecastState() {
    val on = document.getElementById("cc-on") as? HTMLElement
    val blurb = document.getElementById("cc-blurb") as? HTMLElement
    val badgeWarn = document.getElementById("cc-badge") as? HTMLElement
    val badgeOk = document.getElementById("cc-badge-ok") as? HTMLElement
    on?.style?.display = if (ccEnabled) "block" else "none"
    if (!ccEnabled) {
        blurb?.innerHTML = "Optional. Lets a phone cast to a Chromecast, with Jellystructure serving the receiver itself. While this is off, Ravilo shows <b>no cast button at all</b> — the phone is told there is nothing to cast to and never guesses."
        badgeWarn?.style?.display = "none"; badgeOk?.style?.display = "none"
        return
    }
    val appId = getInputValue("cc-appid").trim()
    val idOk = Regex(CC_APP_ID_HEX).matches(appId)
    (document.getElementById("cc-appid-badge") as? HTMLElement)?.innerHTML = when {
        appId.isBlank() -> ""
        idOk -> """<span class="badge ok">looks right</span>"""
        else -> """<span class="badge warn">8 hex characters</span>"""
    }
    blurb?.innerHTML = "Five one-time steps. Nothing recurring, and nothing leaves this page except the address you paste at Google."
    badgeWarn?.style?.display = if (idOk) "none" else ""
    badgeOk?.style?.display = "none"
    // Phase 237 — the card is three groups now, and they hide and show together: an admin who has
    // finished registering does not want group 1 gone and groups 2-3 still hanging there. The group
    // HEADINGS are siblings of these boxes, so they are hidden with them.
    for (id in listOf("cc-steps", "cc-steps-cc", "cc-steps-pub")) {
        (document.getElementById(id) as? HTMLElement)?.style?.display = if (ccShowSteps) "" else "none"
        ((document.getElementById(id) as? HTMLElement)?.previousElementSibling as? HTMLElement)
            ?.style?.display = if (ccShowSteps) "" else "none"
    }
    (document.getElementById("cc-steps-again") as? HTMLElement)?.style?.display = if (ccShowSteps) "none" else ""
}

/** FR-218-7 — the status list. Jellystructure cannot verify an application ID with Google (there is
 *  no API), so until a real cast has enrolled a receiver the list says so in words. */
private fun renderChromecastStatus(st: ChromecastStatus?, reach: ReceiverCheck?) {
    val stat = document.getElementById("cc-stat") as? HTMLElement ?: return
    val appId = getInputValue("cc-appid").trim()
    val idOk = Regex(CC_APP_ID_HEX).matches(appId)
    val verified = st?.verified == true
    val blurb = document.getElementById("cc-blurb") as? HTMLElement
    val badgeOk = document.getElementById("cc-badge-ok") as? HTMLElement
    val badgeWarn = document.getElementById("cc-badge") as? HTMLElement
    if (verified && idOk) {
        blurb?.innerHTML = "Ravilo shows a cast button on every screen. A Chromecast appears in <b>Users &amp; devices</b> as its own device, and the Jellyfin dashboard can pause and seek it like any other client."
        badgeOk?.style?.display = ""; badgeWarn?.style?.display = "none"
        if (ccShowSteps) { ccShowSteps = false; renderChromecastState() }
        (document.getElementById("cc-appid-hint") as? HTMLElement)?.innerHTML = "Registered with Google · confirmed by a real cast."
    } else {
        (document.getElementById("cc-appid-hint") as? HTMLElement)?.innerHTML = "From the console, after step 4."
    }
    val reachLine = when {
        reach == null -> """<div><span class="cc-dot off"></span> Receiver at your public address + <span class="mono">/cast/</span> — <b>not checked yet</b> (press Check above)</div>"""
        reach.reachable -> """<div><span class="cc-dot"></span> Receiver <b>reachable</b> at your public address + <span class="mono">/cast/</span></div>"""
        else -> """<div><span class="cc-dot wait"></span> Receiver <b>${reach.detail.esc()}</b></div>"""
    }
    val idLine = when {
        !idOk -> """<div><span class="cc-dot wait"></span> Application ID <b>not set yet</b></div>"""
        verified -> """<div><span class="cc-dot"></span> Application ID <b>set and confirmed by a real cast</b></div>"""
        else -> """<div><span class="cc-dot off"></span> <b>Cast from your phone once to confirm it works.</b> Jellystructure can't check an application ID with Google — only a real cast can.</div>"""
    }
    // 286 (FR-286-2) — the speakers, said honestly: only a real cast to an audio-only device confirms the box.
    val speakerLine = when {
        st == null || !verified -> ""
        st.speakersConfirmedAt != null -> """<div><span class="cc-dot"></span> Speakers <b>reachable</b> · ${(st.speakerName ?: "a speaker").esc()} played music ${formatRelativeTime(st.speakersConfirmedAt).esc()} — only a real cast confirms it; jellystructure can't ask Google</div>"""
        else -> """<div><span class="cc-dot off"></span> Speakers <b>not confirmed</b> — tick step 5a, then cast a song to one once.</div>"""
    }
    // R266 (acceptance 8, carved out of 237 FR-237-7) — said only once an Android TV app really took a Cast Connect
    // launch; never on the strength of step 6 being filled in, which jellystructure cannot see.
    val tvLine = chromecastTvOpensRaviloLine(st?.tvOpensRaviloName, st?.tvOpensRaviloAt?.let { formatRelativeTime(it) })
        ?.let { """<div><span class="cc-dot"></span> $it</div>""" } ?: ""
    val castLines = if (st != null && st.devices.isNotEmpty()) {
        val last = st.lastCastAt?.let { formatRelativeTime(it) } ?: "—"
        val n = st.devices.size
        """<div><span class="cc-dot"></span> Last cast <b>$last</b> · ${st.devices.first().name.esc()}</div>""" +
        """<div><span class="cc-dot"></span> <b>$n device${if (n == 1) "" else "s"}</b> ${if (n == 1) "has" else "have"} cast · <a href="#/ravilo-users">Users &amp; devices</a></div>""" +
        """<div><span class="cc-dot"></span> Jellyfin shows it as <b>Chromecast via Ravilo · ${st.devices.first().name.esc()}</b></div>""" +
        (if (st.activeSessions > 0) """<div><span class="cc-dot"></span> <b>${st.activeSessions} of ${st.maxSessions}</b> cast sessions in use right now</div>""" else "")
    } else ""
    stat.innerHTML = reachLine + idLine + castLines + tvLine + speakerLine
}

/** R266 (acceptance 8) — the line, or null while no Cast Connect launch is on record. */
internal fun chromecastTvOpensRaviloLine(tvName: String?, whenText: String?): String? {
    val name = tvName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return "<b>${name.esc()}</b> opens Ravilo itself when cast to" + (whenText?.let { " · last ${it.esc()}" } ?: "")
}

private fun ccNowMs(): Double = js("Date.now()")

private fun formatRelativeTime(epochMs: Long): String {
    val diff = (ccNowMs().toLong() - epochMs).coerceAtLeast(0L)
    val min = diff / 60_000
    return when {
        min < 2 -> "just now"
        min < 60 -> "$min min ago"
        min < 60 * 48 -> "${min / 60} h ago"
        else -> "${min / (60 * 24)} days ago"
    }
}

private fun wireChromecast(scope: CoroutineScope) {
    var lastReach: ReceiverCheck? = null
    var lastStatus: ChromecastStatus? = null
    fun refreshStatus() {
        scope.launch {
            lastStatus = ConfigApi.chromecastStatus()
            renderChromecastStatus(lastStatus, lastReach)
        }
    }
    document.getElementById("cc-toggle")?.addEventListener("click") {
        ccEnabled = !ccEnabled
        updateToggle("cc-toggle", ccEnabled)
        renderChromecastState()
        if (ccEnabled) refreshStatus()
        refreshTomlPreview(readForm())
    }
    document.getElementById("cc-appid")?.addEventListener("input") {
        renderChromecastState()
        renderChromecastStatus(lastStatus, lastReach)
        refreshTomlPreview(readForm())
    }
    document.getElementById("pw-change-url")?.addEventListener("input") {
        renderPasswordChangeHint()
        refreshTomlPreview(readForm())
    }
    for (id in listOf("ravilo-web-url", "jellyfin-internal-url")) document.getElementById(id)?.addEventListener("input") {
        renderServiceAddressHints()
        refreshTomlPreview(readForm())
    }
    document.getElementById("pub-url")?.addEventListener("input") {
        lastReach = null
        (document.getElementById("pub-reach") as? HTMLElement)?.innerHTML = ""
        renderPublicAddress()
        renderChromecastStatus(lastStatus, lastReach)
        refreshTomlPreview(readForm())
    }
    document.getElementById("cc-max-dec")?.addEventListener("click") {
        ccMaxSessions = (ccMaxSessions - 1).coerceIn(1, 5)
        (document.getElementById("cc-max") as? HTMLElement)?.textContent = ccMaxSessions.toString()
        refreshTomlPreview(readForm())
    }
    document.getElementById("cc-max-inc")?.addEventListener("click") {
        ccMaxSessions = (ccMaxSessions + 1).coerceIn(1, 5)
        (document.getElementById("cc-max") as? HTMLElement)?.textContent = ccMaxSessions.toString()
        refreshTomlPreview(readForm())
    }
    document.getElementById("cc-steps-again")?.addEventListener("click") {
        ccShowSteps = true
        renderChromecastState()
    }
    // Phase 226 (FR-226-2) — the two console fields, each with its own Copy.
    document.getElementById("cc-copy-url")?.addEventListener("click") {
        publicReceiverUrl()?.let { copyToClipboard(it); flashCopied("cc-copy-url") }
    }
    document.getElementById("cc-copy-pkg")?.addEventListener("click") {
        copyToClipboard(dev.jellystructure.BuildInfo.androidApplicationId); flashCopied("cc-copy-pkg")
    }
    // Phase 237 (FR-237-3) — the Android TV field takes the SAME value as step 3's Package Name. One
    // property (`ravilo.applicationId`) feeds both rows through BuildInfo, so they cannot drift.
    // DEB-11727 (FR-5) — step 3's Intent to Join URI, from :shared, so the Copy and the phone's manifest filter cannot disagree.
    document.getElementById("cc-copy-join")?.addEventListener("click") {
        copyToClipboard(dev.jellystructure.shared.tv.CAST_INTENT_TO_JOIN_URI); flashCopied("cc-copy-join")
    }
    document.getElementById("cc-copy-tvpkg")?.addEventListener("click") {
        copyToClipboard(dev.jellystructure.BuildInfo.androidApplicationId); flashCopied("cc-copy-tvpkg")
    }
    // Phase 237 (FR-237-4) — the Listing Details fields. Fixed strings, copied verbatim from the
    // markup above so the Copy and what the admin reads cannot disagree.
    for ((btn, el) in listOf(
        "cc-copy-title" to "cc-field-title",
        "cc-copy-desc" to "cc-field-desc",
        "cc-copy-desc-da" to "cc-field-desc-da",
        "cc-copy-desc-fo" to "cc-field-desc-fo",
    )) {
        document.getElementById(btn)?.addEventListener("click") {
            val text = (document.getElementById(el) as? HTMLElement)?.textContent.orEmpty()
            if (text.isNotBlank()) { copyToClipboard(text); flashCopied(btn) }
        }
    }
    document.getElementById("pub-check-btn")?.addEventListener("click") {
        scope.launch {
            val el = document.getElementById("pub-reach") as? HTMLElement ?: return@launch
            el.textContent = "Checking…"
            // The SERVER fetches its own /cast/ through this address — from outside, never from this browser.
            val r = ConfigApi.checkChromecast(getInputValue("pub-url"))
            lastReach = r
            el.innerHTML = when {
                r == null -> """<span class="badge bad">Request failed</span>"""
                r.reachable -> """<span class="badge ok">${r.detail.esc()}</span>"""
                else -> """<span class="badge bad">${r.detail.esc()}</span>"""
            }
            renderChromecastStatus(lastStatus, lastReach)
        }
    }
    renderPublicAddress()
    if (ccEnabled) refreshStatus()
}

// ── Phase 227 / 226 — the one public address, and what the Chromecast card derives from it ─────────

/** `PublicUrl.problem` is commonMain, so this is literally the function the server's 400 uses; the server
 *  stays the authority — this only lets the field say why BEFORE the save. */
private fun publicUrlProblem(): String? = dev.jellystructure.model.PublicUrl.problem(getInputValue("pub-url"))

/** FR-227-4 — the one derivation, rendered client-side: `null` when unset or invalid. */
private fun publicReceiverUrl(): String? = dev.jellystructure.model.PublicUrl.receiverUrl(getInputValue("pub-url"))

/** DEB-1854 (FR-4) — `PasswordChangeUrl.problem` is commonMain, the function the server's 400 uses; the server stays the authority. */
private fun renderPasswordChangeHint() {
    val hint = document.getElementById("pw-change-hint") as? HTMLElement ?: return
    val problem = dev.jellystructure.model.PasswordChangeUrl.problem(getInputValue("pw-change-url"))
    hint.innerHTML = if (problem != null) """<span style="color:var(--bad)">${problem.esc()}</span>"""
    else "Optional. Where an account whose password Jellyfin does not keep changes it. Ravilo on a phone, in a browser or on a computer opens it in the browser."
}

/** DEB-2233 (FR-1) — `ServiceAddress.problem` is commonMain, the function the server's 400 uses; the server stays the authority. */
private fun renderServiceAddressHints() {
    fun hint(inputId: String, hintId: String, what: String, plain: String) {
        val el = document.getElementById(hintId) as? HTMLElement ?: return
        val problem = dev.jellystructure.model.ServiceAddress.problem(getInputValue(inputId), what)
        el.innerHTML = if (problem != null) """<span style="color:var(--bad)">${problem.esc()}</span>""" else plain
    }
    hint("ravilo-web-url", "ravilo-web-hint", "Ravilo Web address",
        "Optional. Where Ravilo Web is served. A TV's sign-in code links here. Scheme and host, no query.")
    hint("jellyfin-internal-url", "jellyfin-internal-hint", "Jellyfin internal address",
        "Optional. The address jellystructure reaches Jellyfin at without going through a proxy. Blank uses the Jellyfin URL above.")
}

private fun flashCopied(buttonId: String) {
    val b = document.getElementById(buttonId) as? HTMLElement ?: return
    b.textContent = "Copied"
    window.setTimeout({ b.textContent = "Copy"; null }, 1400)
}

/** FR-227-3/6 + FR-226-2 — the field's hint, and the card's *Receiver Application URL* row. Unset is a
 *  first-class state: the row says where to set it and offers no Copy; the enable switch stays operable. */
private fun renderPublicAddress() {
    val problem = publicUrlProblem()
    val url = publicReceiverUrl()
    (document.getElementById("pub-hint") as? HTMLElement)?.innerHTML = when {
        problem != null -> """<span style="color:var(--bad)">${problem.esc()}</span>"""
        url == null -> "How Jellystructure is reached from outside your network — scheme and host only, no trailing slash. Nothing that has to be reached from outside (a Chromecast loading the receiver) can work until this is set."
        else -> "How Jellystructure is reached from outside your network — scheme and host only, no trailing slash. <b>Check</b> asks the server to fetch its own receiver through this address, from outside. Used by: the Chromecast receiver."
    }
    (document.getElementById("cc-field-url") as? HTMLElement)?.let { el ->
        if (url != null) { el.textContent = url; el.style.opacity = "1" }
        else { el.textContent = "Set your public address above first"; el.style.opacity = ".6" }
    }
    (document.getElementById("cc-copy-url") as? HTMLElement)?.style?.display = if (url != null) "" else "none"
    (document.getElementById("cc-field-pkg") as? HTMLElement)?.textContent = dev.jellystructure.BuildInfo.androidApplicationId
    (document.getElementById("cc-field-tvpkg") as? HTMLElement)?.textContent = dev.jellystructure.BuildInfo.androidApplicationId
    (document.getElementById("cc-field-join") as? HTMLElement)?.textContent = dev.jellystructure.shared.tv.CAST_INTENT_TO_JOIN_URI
}

// ── Phase 221 — webhook delivery status + findings ─────────────────────────────

/** FR-221-2 — "Last delivery 14:02 · failed · could not connect" / "… · ok" / "Never delivered". */
internal suspend fun renderWebhookStatus() {
    val line = document.getElementById("notif-webhook-status") as? HTMLElement
    val findingsEl = document.getElementById("notif-findings") as? HTMLElement
    val st = ConfigApi.webhookStatus()
    if (st == null) { line?.textContent = ""; findingsEl?.innerHTML = ""; return }
    val t = st.target
    line?.innerHTML = when {
        !st.configured -> ""
        t == null || t.lastAttemptAt == null -> "Never delivered"
        t.lastSuccessAt != null && (t.lastFailureAt == null || t.lastSuccessAt >= t.lastFailureAt) ->
            "Last delivery ${clockOf(t.lastSuccessAt)} · <span class=\"badge ok\">ok</span>${t.lastElapsedMs?.let { " · $it ms" } ?: ""}"
        else -> "Last delivery ${clockOf(t.lastFailureAt ?: t.lastAttemptAt)} · <span class=\"badge bad\">failed</span> · ${(t.lastFailureReason ?: "unknown").esc()}"
    }
    // FR-221-3/4 — silent while nothing is wrong: the container is simply empty.
    findingsEl?.innerHTML = st.findings.joinToString("") { advisorFindingHtml(it) }
}

private fun clockOf(epochMs: Long): String = hhmmOf(epochMs.toDouble())
private fun hhmmOf(epochMs: Double): String = js("new Date(epochMs).toTimeString().slice(0, 5)")


/** Phase 285 (FR-285-12) — Settings holds settings only: where an advisor card stood, one line pointing at the Dashboard
 *  filtered to that domain; nothing at all at zero. */
internal fun settingsIndicator(domain: String, n: Int, title: String?): String {
    if (n <= 0) return ""
    val head = title?.let { """<b>${it.esc()}</b> · """ } ?: ""
    return """<div class="set-find note blue" style="margin-top:8px;display:flex;gap:8px;align-items:center"><span>ℹ</span><span class="tiny">$head$n ${if (n == 1) "finding" else "findings"} · <a href="#/?domain=${domain.esc()}">see the Dashboard →</a></span></div>"""
}
