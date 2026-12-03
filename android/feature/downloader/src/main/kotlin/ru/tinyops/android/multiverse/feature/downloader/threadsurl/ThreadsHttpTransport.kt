package ru.tinyops.android.multiverse.feature.downloader.threadsurl

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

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
