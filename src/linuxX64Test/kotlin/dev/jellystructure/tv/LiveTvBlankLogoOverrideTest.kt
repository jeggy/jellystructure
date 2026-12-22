package dev.jellystructure.tv

import dev.jellystructure.auth.JellyfinClient
import dev.jellystructure.config.ConfigStore
import io.ktor.http.ContentType
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import platform.posix.getpid
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * DEB-10007 (Phase 147 B.1 — "use Jellyfin's channel logo; allow an override"). A fake Jellyfin lists one channel with a
 * logo of its own and one without. An override that is empty or blank is no override: the lineup sends Jellyfin's logo
 * for the first and null for the second, never the empty text.
 */
class LiveTvBlankLogoOverrideTest {
    private val run = getpid().toString()
    private val dir = "/tmp/jellystructure-test-blanklogo-$run"
    private val cfgPath = "$dir.toml"
    private val storePath = "$dir-store.json"

    @AfterTest fun tearDown() {
        for (f in listOf(cfgPath, storePath)) runCatching { platform.posix.remove(f) }
    }

    private fun harness(body: suspend (LiveTvService) -> Unit) = runBlocking {
        val server = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
            routing {
                get("/LiveTv/Channels") {
                    call.respondText(
                        """{"Items":[{"Id":"with","Name":"with","ImageTags":{"Primary":"tag"}},{"Id":"without","Name":"without"}]}""",
                        ContentType.Application.Json,
                    )
                }
                get("/LiveTv/Programs") { call.respondText("""{"Items":[]}""", ContentType.Application.Json) }
                get("/LiveTv/Info") { call.respondText("{}", ContentType.Application.Json) }
            }
        }.start(wait = false)
        val base = "http://127.0.0.1:${server.engine.resolvedConnectors().first().port}"
        val configStore = ConfigStore(cfgPath)
        configStore.update(configStore.current.copy(apiKeys = configStore.current.apiKeys.copy(jellyfinUrl = base, jellyfinToken = "server-key")))
        val service = LiveTvService(dir, LiveTvStore(storePath), JellyfinClient(), configStore)
        try {
            body(service)
        } finally {
            server.stop(100, 500)
        }
    }

    private fun LiveTvService.logoOf(id: String) = lineup().single { it.channelId == id }.logoUrl

    @Test fun `an empty or blank logo override gives Jellyfin's logo or none`() = harness { service ->
        service.sync()
        for (blank in listOf("", "   ")) {
            service.updateChannel("with", logoOverrideUrl = blank)
            service.updateChannel("without", logoOverrideUrl = blank)
            assertEquals("/api/tv/livetv/logo/with", service.logoOf("with"), "override '$blank'")
            assertNull(service.logoOf("without"), "override '$blank'")
        }
    }

    @Test fun `a logo override that names a logo still wins over Jellyfin's`() = harness { service ->
        service.sync()
        service.updateChannel("with", logoOverrideUrl = "/api/tv/channel-logos/a.png")
        service.updateChannel("without", logoOverrideUrl = "/api/tv/channel-logos/b.png")
        assertEquals("/api/tv/channel-logos/a.png", service.logoOf("with"))
        assertEquals("/api/tv/channel-logos/b.png", service.logoOf("without"))
    }
}
