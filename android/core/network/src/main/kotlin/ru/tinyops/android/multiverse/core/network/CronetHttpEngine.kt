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
            val body = ByteArrayOutputStream()
            val info =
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
                                request.read(buffer)
                            }

                            override fun onReadCompleted(
                                request: UrlRequest,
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
                                request.read(byteBuffer)
                            }

                            override fun onSucceeded(
                                request: UrlRequest,
                                info: UrlResponseInfo,
                            ) {
                                if (continuation.isActive) {
                                    continuation.resume(info)
                                }
                            }

                            override fun onFailed(
                                request: UrlRequest,
                                info: UrlResponseInfo?,
                                error: CronetException,
                            ) {
                                if (continuation.isActive) {
                                    continuation.resumeWithException(IOException("cronet: ${error.message}", error))
                                }
                            }

                            override fun onCanceled(
                                request: UrlRequest,
                                info: UrlResponseInfo?,
                            ) {
                                continuation.cancel()
                            }
                        }
                    val urlRequest = buildRequest(request, callback)
                    continuation.invokeOnCancellation { urlRequest.cancel() }
                    urlRequest.start()
                }

            HttpResponse(
                statusCode = info.httpStatusCode,
                body = body.toByteArray(),
                finalUrl = info.url,
                headers = info.allHeaders.mapValues { (_, values) -> values.firstOrNull().orEmpty() },
            )
        }

    override suspend fun download(
        request: HttpRequest,
        target: File,
    ): Long =
        withContext(Dispatchers.IO) {
            var output: OutputStream? = null
            try {
                val info =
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
                                    target.parentFile?.mkdirs()
                                    output = target.outputStream()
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
                                    output?.write(chunk)
                                    request.read(byteBuffer)
                                }

                                override fun onSucceeded(
                                    request: UrlRequest,
                                    info: UrlResponseInfo,
                                ) {
                                    if (continuation.isActive) {
                                        continuation.resume(info)
                                    }
                                }

                                override fun onFailed(
                                    request: UrlRequest,
                                    info: UrlResponseInfo?,
                                    error: CronetException,
                                ) {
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
                                    continuation.cancel()
                                }
                            }
                        val urlRequest = buildRequest(request, callback)
                        continuation.invokeOnCancellation { urlRequest.cancel() }
                        urlRequest.start()
                    }
                info.httpStatusCode
                output?.flush()
                target.length()
            } catch (error: Throwable) {
                output?.closeQuietly()
                target.delete()
                throw error
            } finally {
                output?.closeQuietly()
            }
        }

    private fun buildRequest(
        request: HttpRequest,
        callback: UrlRequest.Callback,
    ): UrlRequest {
        val builder = engine.newUrlRequestBuilder(request.url, callback, executor)
        builder.setHttpMethod(request.method)
        request.headers.forEach { (name, value) -> builder.addHeader(name, value) }
        request.body?.let { body ->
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
