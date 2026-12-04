package ru.tinyops.android.multiverse.feature.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import ru.tinyops.android.multiverse.core.domain.AppSettings
import ru.tinyops.android.multiverse.core.domain.DownloadedMedia
import ru.tinyops.android.multiverse.core.domain.MediaLibraryStore
import ru.tinyops.android.multiverse.core.domain.SettingsRepository
import ru.tinyops.android.multiverse.core.usecase.retention.LibraryFileStore
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

internal class FakeMediaLibraryStore(
    initial: List<DownloadedMedia> = emptyList(),
) : MediaLibraryStore {
    val items: MutableMap<String, DownloadedMedia> = initial.associateBy { it.id }.toMutableMap()
    val exported: MutableList<String> = mutableListOf()
    var failure: Throwable? = null
    private val state = MutableStateFlow(sorted())

    override fun observeAll(): Flow<List<DownloadedMedia>> = state

    override suspend fun all(): List<DownloadedMedia> = sorted()

    override suspend fun get(id: String): DownloadedMedia? = items[id]

    override suspend fun save(media: DownloadedMedia) {
        failIfNeeded()
        items[media.id] = media
        state.value = sorted()
    }

    override suspend fun delete(id: String) {
        failIfNeeded()
        items.remove(id)
        state.value = sorted()
    }

    override suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ) {
        failIfNeeded()
        items[id]?.let { items[id] = it.copy(pinned = pinned) }
        state.value = sorted()
    }

    override suspend fun markExportedToGallery(id: String) {
        exported.add(id)
        items[id]?.let { items[id] = it.copy(exportedToGallery = true) }
        state.value = sorted()
    }

    override suspend fun markSeen(id: String) {
        failIfNeeded()
        items[id]?.let { items[id] = it.copy(seen = true) }
        state.value = sorted()
    }

    override suspend fun deleteExpired(now: Instant): Int {
        val expired = items.values.filter { it.isExpired(now) }
        expired.forEach { items.remove(it.id) }
        state.value = sorted()
        return expired.size
    }

    override suspend fun usedBytes(): Long = items.values.sumOf { it.sizeBytes }

    override suspend fun deleteAll(includePinned: Boolean): Int {
        val removed = items.values.filter { includePinned || !it.pinned }
        removed.forEach { items.remove(it.id) }
        state.value = sorted()
        return removed.size
    }

    private fun failIfNeeded() {
        failure?.let { throw it }
    }

    private fun sorted(): List<DownloadedMedia> = items.values.sortedByDescending { it.createdAt }
}

internal class FakeSettingsRepository(
    initial: AppSettings = AppSettings(),
) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = state

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(settings: AppSettings) {
        state.value = settings
    }
}

internal class FakeLibraryFileStore(
    private val existing: MutableSet<String> = mutableSetOf(),
) : LibraryFileStore {
    val deleted: MutableList<String> = mutableListOf()
    val deletedDirectories: MutableList<String> = mutableListOf()

    fun add(vararg paths: String) {
        existing.addAll(paths)
    }

    override fun exists(path: String): Boolean = path in existing

    override fun deleteFiles(paths: Collection<String>): Int {
        var count = 0
        paths.forEach { path ->
            if (existing.remove(path)) {
                deleted.add(path)
                count++
            }
        }
        return count
    }

    override fun deleteItemDirectory(itemId: String): Boolean {
        deletedDirectories.add(itemId)
        return true
    }

    override fun sweepScratch(olderThan: Instant): Int = 0
}
