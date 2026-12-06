package ru.tinyops.android.multiverse.feature.downloader.threadsurl

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.tinyops.android.multiverse.core.network.HttpEngine
import ru.tinyops.android.multiverse.core.network.HttpRequest

/** Status code and Location header of a single HTTP hop. */
data class ThreadsHttpResponse(
    val statusCode: Int,
    val location: String?,
)

/** Minimal HTTP GET transport used to walk Threads share redirects. */
fun interface ThreadsHttpTransport {
    suspend fun get(
        url: String,
        headers: Map<String, String>,
    ): ThreadsHttpResponse
}

/** [ThreadsHttpTransport] backed by an [HttpEngine] (e.g. Cronet for Chrome TLS). */
class EngineThreadsHttpTransport(
    private val engine: HttpEngine,
) : ThreadsHttpTransport {
    override suspend fun get(
        url: String,
        headers: Map<String, String>,
    ): ThreadsHttpResponse {
        val response =
            engine.execute(
                HttpRequest(
                    url = url,
                    headers = headers,
                    followRedirects = false,
                ),
            )
        return ThreadsHttpResponse(
            statusCode = response.statusCode,
            location = response.header("Location"),
        )
    }
}

/** [ThreadsHttpTransport] backed by an OkHttp client that does not follow redirects. */
class OkHttpThreadsHttpTransport(
    private val client: OkHttpClient = defaultClient(),
) : ThreadsHttpTransport {
    override suspend fun get(
        url: String,
        headers: Map<String, String>,
    ): ThreadsHttpResponse =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(url).get()
            headers.forEach { (name, value) -> builder.header(name, value) }
            client.newCall(builder.build()).execute().use { response ->
                ThreadsHttpResponse(
                    statusCode = response.code,
                    location = response.header("Location"),
                )
            }
        }

    private companion object {
        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
    }
}
