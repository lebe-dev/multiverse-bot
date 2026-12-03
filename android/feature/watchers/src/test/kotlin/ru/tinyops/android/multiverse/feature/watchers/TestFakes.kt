package ru.tinyops.android.multiverse.feature.watchers

import ru.tinyops.android.multiverse.core.domain.CookieMaterializer
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProcessRunner
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpProgressListener
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpRequest
import ru.tinyops.android.multiverse.feature.downloader.ytdlp.YtDlpResult
import java.io.File

internal class FakeYtDlpRunner(
    var result: YtDlpResult,
) : YtDlpProcessRunner {
    val requests = mutableListOf<YtDlpRequest>()

    override suspend fun execute(
        request: YtDlpRequest,
        onProgress: YtDlpProgressListener?,
    ): YtDlpResult {
        requests += request
        return result
    }

    override fun cancel(processId: String): Boolean = false
}

internal class FakeCookieMaterializer(
    private val file: File? = null,
) : CookieMaterializer {
    override suspend fun materialize(platform: Platform): File? = file

    override suspend fun clear() {
        // Not used by the tests.
    }
}
