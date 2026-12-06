package ru.tinyops.android.multiverse.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.chromium.net.CronetEngine
import org.chromium.net.CronetException
import org.chromium.net.UploadDataProviders
import org.chromium.net.UrlRequest
import org.chromium.net.UrlResponseInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [HttpEngine] backed by Chromium's Cronet, which reproduces the Chrome TLS
 * fingerprint that Meta requires for Threads page scraping.
 */
class CronetHttpEngine(
    private val engine: CronetEngine,
    override val userAgent: String,
) : HttpEngine {
    private val executor: ExecutorService = Executors.newCachedThreadPool()

    override suspend fun execute(request: HttpRequest): HttpResponse =
        withContext(Dispatchers.IO) {
            val followRedirects = request.followRedirects
            val body = ByteArrayOutputStream()
            suspendCancellableCoroutine { continuation ->
                val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
                val callback =
                    object : UrlRequest.Callback() {
                        override fun onRedirectReceived(
                            urlRequest: UrlRequest,
                            info: UrlResponseInfo,
                            newLocationUrl: String,
                        ) {
                            if (followRedirects) {
                                urlRequest.followRedirect()
                                return
                            }
                            if (continuation.isActive) {
                                val headers =
                                    info.allHeaders
                                        .mapValues { (_, values) -> values.firstOrNull().orEmpty() }
                                        .toMutableMap()
                                if (newLocationUrl.isNotEmpty() && headers.keys.none { it.equals("Location", true) }) {
                                    headers["Location"] = newLocationUrl
                                }
                                continuation.resume(
                                    HttpResponse(
                                        statusCode = info.httpStatusCode,
                                        body = ByteArray(0),
                                        finalUrl = info.url,
                                        headers = headers,
                                    ),
                                )
                            }
                            urlRequest.cancel()
                        }

                        override fun onResponseStarted(
                            urlRequest: UrlRequest,
                            info: UrlResponseInfo,
                        ) {
                            urlRequest.read(buffer)
                        }

                        override fun onReadCompleted(
                            urlRequest: UrlRequest,
                            info: UrlResponseInfo,
                            byteBuffer: ByteBuffer,
                        ) {
                            byteBuffer.flip()
                            if (byteBuffer.hasRemaining()) {
                                val chunk = ByteArray(byteBuffer.remaining())
                                byteBuffer.get(chunk)
                                body.write(chunk)
                            }
                            byteBuffer.clear()
                            urlRequest.read(byteBuffer)
                        }

                        override fun onSucceeded(
                            urlRequest: UrlRequest,
                            info: UrlResponseInfo,
                        ) {
                            if (continuation.isActive) {
                                continuation.resume(
                                    HttpResponse(
                                        statusCode = info.httpStatusCode,
                                        body = body.toByteArray(),
                                        finalUrl = info.url,
                                        headers =
                                            info.allHeaders.mapValues { (_, values) ->
                                                values.firstOrNull().orEmpty()
                                            },
                                    ),
                                )
                            }
                        }

                        override fun onFailed(
                            urlRequest: UrlRequest,
                            info: UrlResponseInfo?,
                            error: CronetException,
                        ) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(IOException("cronet: ${error.message}", error))
                            }
                        }

                        override fun onCanceled(
                            urlRequest: UrlRequest,
                            info: UrlResponseInfo?,
                        ) {
                            if (continuation.isActive) {
                                continuation.cancel()
                            }
                        }
                    }
                val urlRequest = buildRequest(request, callback)
                continuation.invokeOnCancellation { urlRequest.cancel() }
                urlRequest.start()
            }
        }

    override suspend fun download(
        request: HttpRequest,
        target: File,
    ): Long =
        withContext(Dispatchers.IO) {
            val streamLock = Any()
            var output: OutputStream? = null
            var aborted = false

            fun closeAndAbort() {
                synchronized(streamLock) {
                    aborted = true
                    output?.closeQuietly()
                    output = null
                }
            }
            try {
                suspendCancellableCoroutine<UrlResponseInfo> { continuation ->
                    val buffer = ByteBuffer.allocateDirect(BUFFER_SIZE)
                    val callback =
                        object : UrlRequest.Callback() {
                            override fun onRedirectReceived(
                                request: UrlRequest,
                                info: UrlResponseInfo,
                                newLocationUrl: String,
                            ) {
                                request.followRedirect()
                            }

                            override fun onResponseStarted(
                                request: UrlRequest,
                                info: UrlResponseInfo,
                            ) {
                                if (info.httpStatusCode !in 200..299) {
                                    if (continuation.isActive) {
                                        continuation.resumeWithException(
                                            IOException(
                                                "unexpected status ${info.httpStatusCode} for ${info.url}",
                                            ),
                                        )
                                    }
                                    request.cancel()
                                    return
                                }
                                synchronized(streamLock) {
                                    if (aborted) {
                                        request.cancel()
                                        return
                                    }
                                    target.parentFile?.mkdirs()
                                    output = target.outputStream()
                                }
                                request.read(buffer)
                            }

                            override fun onReadCompleted(
                                request: UrlRequest,
                                info: UrlResponseInfo,
                                byteBuffer: ByteBuffer,
                            ) {
                                byteBuffer.flip()
                                val chunk = ByteArray(byteBuffer.remaining())
                                byteBuffer.get(chunk)
                                byteBuffer.clear()
                                val shouldContinue =
                                    synchronized(streamLock) {
                                        if (aborted) {
                                            false
                                        } else {
                                            output?.write(chunk)
                                            true
                                        }
                                    }
                                if (shouldContinue) {
                                    request.read(byteBuffer)
                                } else {
                                    request.cancel()
                                }
                            }

                            override fun onSucceeded(
                                request: UrlRequest,
                                info: UrlResponseInfo,
                            ) {
                                synchronized(streamLock) {
                                    output?.flush()
                                    output?.closeQuietly()
                                    output = null
                                }
                                if (continuation.isActive) {
                                    continuation.resume(info)
                                }
                            }

                            override fun onFailed(
                                request: UrlRequest,
                                info: UrlResponseInfo?,
                                error: CronetException,
                            ) {
                                closeAndAbort()
                                if (continuation.isActive) {
                                    continuation.resumeWithException(
                                        IOException("cronet: ${error.message}", error),
                                    )
                                }
                            }

                            override fun onCanceled(
                                request: UrlRequest,
                                info: UrlResponseInfo?,
                            ) {
                                closeAndAbort()
                                continuation.cancel()
                            }
                        }
                    val urlRequest = buildRequest(request, callback)
                    continuation.invokeOnCancellation {
                        closeAndAbort()
                        urlRequest.cancel()
                    }
                    urlRequest.start()
                }
                target.length()
            } catch (error: Throwable) {
                closeAndAbort()
                target.delete()
                throw error
            } finally {
                synchronized(streamLock) {
                    output?.closeQuietly()
                    output = null
                }
            }
        }

    private fun buildRequest(
        request: HttpRequest,
        callback: UrlRequest.Callback,
    ): UrlRequest {
        val builder = engine.newUrlRequestBuilder(request.url, callback, executor)
        builder.setHttpMethod(request.method)
        var hasContentType = false
        request.headers.forEach { (name, value) ->
            builder.addHeader(name, value)
            if (name.equals("Content-Type", ignoreCase = true)) {
                hasContentType = true
            }
        }
        request.body?.let { body ->
            if (!hasContentType) {
                builder.addHeader("Content-Type", body.contentType)
            }
            builder.setUploadDataProvider(UploadDataProviders.create(body.toByteArray()), executor)
        }
        return builder.build()
    }

    private fun OutputStream.closeQuietly() {
        try {
            close()
        } catch (ignored: IOException) {
            // Nothing to do: the stream is already unusable.
        }
    }

    private fun HttpRequestBody.toByteArray(): ByteArray =
        when (this) {
            is HttpRequestBody.Bytes -> bytes
            is HttpRequestBody.Text -> text.toByteArray(Charsets.UTF_8)
            is HttpRequestBody.Form -> encoded.toByteArray(Charsets.UTF_8)
        }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
