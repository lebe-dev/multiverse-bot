package ru.tinyops.android.multiverse.core.network

import android.content.Context
import okhttp3.OkHttpClient
import org.chromium.net.CronetEngine

/**
 * Picks the HTTP engine for a use case.
 *
 * Threads scraping needs the Chrome TLS fingerprint of Cronet; every other
 * caller and every environment without Cronet (JVM tests, devices without the
 * embedded provider) uses OkHttp with a mobile browser User-Agent.
 */
object HttpEngines {
    const val MOBILE_USER_AGENT: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /** OkHttp engine, optionally with a custom client. */
    fun okHttp(
        client: OkHttpClient = OkHttpHttpEngine.defaultClient(),
        userAgent: String = MOBILE_USER_AGENT,
    ): HttpEngine = OkHttpHttpEngine(client, userAgent)

    /** Cronet engine, or null when the provider is unavailable in this process. */
    fun cronet(
        context: Context,
        userAgent: String,
    ): HttpEngine? =
        runCatching {
            val engine =
                CronetEngine.Builder(context)
                    .enableQuic(true)
                    .enableHttp2(true)
                    .setUserAgent(userAgent)
                    .build()
            CronetHttpEngine(engine, userAgent)
        }.getOrNull()

    /**
     * Cronet with [browserUserAgent] when [context] is present, otherwise OkHttp
     * with the mobile User-Agent. A Cronet initialization failure falls back the
     * same way.
     */
    fun create(
        context: Context?,
        browserUserAgent: String? = null,
    ): HttpEngine {
        if (context != null && browserUserAgent != null) {
            cronet(context, browserUserAgent)?.let { return it }
        }
        return okHttp()
    }
}
