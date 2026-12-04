package ru.tinyops.android.multiverse.observability

import io.sentry.Breadcrumb
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.protocol.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SentryBootstrapTest {
    @After
    fun tearDown() {
        SentryBootstrap.setEnabled(true)
    }

    @Test
    fun `initialize skips sentry when dsn is blank`() {
        Sentry.close()
        val context = RuntimeEnvironment.getApplication()
        SentryBootstrap.initialize(
            context = context,
            dsn = "   ",
            environment = "test",
            release = "1.0.0",
        )
        assertFalse(Sentry.isEnabled())
    }

    @Test
    fun `filterEvent scrubs sensitive headers breadcrumbs and extras`() {
        val event =
            SentryEvent().apply {
                request =
                    Request().apply {
                        headers =
                            mutableMapOf(
                                "Authorization" to "Bearer secret",
                                "Cookie" to "sessionid=abc",
                                "Set-Cookie" to "csrftoken=xyz",
                                "X-CSRF-Token" to "token",
                                "X-Instagram-AJAX" to "123",
                                "User-Agent" to "Multiverse/1.0",
                            )
                    }
                addBreadcrumb(
                    Breadcrumb().apply {
                        setData("cookie", "raw-cookie")
                        setData("url", "https://example.com")
                    },
                )
                setExtra("authorization", "secret-extra")
                setExtra("platform", "threads")
            }

        SentryBootstrap.setEnabled(true)
        val filtered = SentryBootstrap.filterEvent(event)

        assertNotNull(filtered)
        val headers = filtered!!.request!!.headers!!
        assertEquals("[Filtered]", headers["Authorization"])
        assertEquals("[Filtered]", headers["Cookie"])
        assertEquals("[Filtered]", headers["Set-Cookie"])
        assertEquals("[Filtered]", headers["X-CSRF-Token"])
        assertEquals("[Filtered]", headers["X-Instagram-AJAX"])
        assertEquals("Multiverse/1.0", headers["User-Agent"])

        val breadcrumbData = filtered.breadcrumbs!!.single().data!!
        assertEquals("[Filtered]", breadcrumbData["cookie"])
        assertEquals("https://example.com", breadcrumbData["url"])

        assertEquals("[Filtered]", filtered.getExtra("authorization"))
        assertEquals("threads", filtered.getExtra("platform"))
    }

    @Test
    fun `filterEvent drops events while disabled`() {
        SentryBootstrap.setEnabled(false)
        assertNull(SentryBootstrap.filterEvent(SentryEvent()))
    }
}
