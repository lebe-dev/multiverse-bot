package ru.tinyops.android.multiverse.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** [HttpEngine] backed by a standard OkHttp client. */
class OkHttpHttpEngine(
    private val client: OkHttpClient = defaultClient(),
    override val userAgent: String = HttpEngines.MOBILE_USER_AGENT,
) : HttpEngine {
    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    }

    override suspend fun execute(request: HttpRequest): HttpResponse =
        withContext(Dispatchers.IO) {
            val activeClient = if (request.followRedirects) client else noRedirectClient
            val call = activeClient.newCall(toOkHttpRequest(request))
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { if (it != null) call.cancel() }
            try {
                call.execute().use { response ->
                    HttpResponse(
                        statusCode = response.code,
                        body = response.body.bytes(),
                        finalUrl = response.request.url.toString(),
                        headers = response.headers.toMap(),
                    )
                }
            } finally {
                cancelHandle?.dispose()
            }
        }

    override suspend fun download(
        request: HttpRequest,
        target: File,
    ): Long =
        withContext(Dispatchers.IO) {
            val call = client.newCall(toOkHttpRequest(request))
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { if (it != null) call.cancel() }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("unexpected status ${response.code} for ${request.url}")
                    }
                    target.parentFile?.mkdirs()
                    try {
                        response.body.byteStream().use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                    } catch (error: Throwable) {
                        target.delete()
                        throw error
                    }
                    target.length()
                }
            } finally {
                cancelHandle?.dispose()
            }
        }

    private fun toOkHttpRequest(request: HttpRequest): Request {
        val builder = Request.Builder().url(request.url)
        var hasUserAgent = false
        request.headers.forEach { (name, value) ->
            builder.header(name, value)
            if (name.equals("User-Agent", true)) {
                hasUserAgent = true
            }
        }
        if (!hasUserAgent) {
            builder.header("User-Agent", userAgent)
        }
        builder.method(request.method, request.body?.toRequestBody())
        return builder.build()
    }

    companion object {
        /** Client with browser-like timeouts and redirects enabled. */
        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
    }
}

private fun HttpRequestBody.toRequestBody(): RequestBody =
    when (this) {
        is HttpRequestBody.Text -> text.toRequestBody(contentType.toMediaTypeOrNull())
        is HttpRequestBody.Bytes -> bytes.toRequestBody(contentType.toMediaTypeOrNull())
        is HttpRequestBody.Form -> encoded.toRequestBody(contentType.toMediaTypeOrNull())
    }
