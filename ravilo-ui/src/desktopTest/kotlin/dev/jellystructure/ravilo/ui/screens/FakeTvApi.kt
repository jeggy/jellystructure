package dev.jellystructure.ravilo.ui.screens

import dev.jellystructure.shared.tv.TvApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * R350 — a [TvApiClient] for Compose focus tests that never touches a network: OkHttp answers every request from
 * [route] (the request's path → a JSON body, or null for a 404) inside an interceptor.
 */
internal fun fakeTvApiClient(route: (path: String) -> String?): TvApiClient =
    fakeTvApiClientWithStatus { path -> route(path)?.let { 200 to it } }

/** The same, with the status chosen per path (DEB-7285: a 403 `sso_only`); null is a 404 with no body. */
internal fun fakeTvApiClientWithStatus(route: (path: String) -> Pair<Int, String>?): TvApiClient {
    val client = HttpClient(OkHttp) {
        engine {
            addInterceptor { chain ->
                val request = chain.request()
                val answer = route(request.url.encodedPath)
                val body = answer?.second
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(answer?.first ?: 404)
                    .message(if (answer != null) "OK" else "Not Found")
                    .body((body ?: "").toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
    }
    return TvApiClient(client, baseUrl = "http://fake.invalid", deviceToken = { "test" }, platform = "tv")
}
