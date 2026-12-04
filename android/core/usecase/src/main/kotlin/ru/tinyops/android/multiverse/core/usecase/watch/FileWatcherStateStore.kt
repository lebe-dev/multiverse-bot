package ru.tinyops.android.multiverse.core.usecase.watch

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.time.Instant

/**
 * File backed [WatcherStateStore].
 *
 * The state is a single JSON document so the recent feed and the poll times survive process
 * restarts between periodic worker runs.
 */
class FileWatcherStateStore(
    private val file: File,
    private val maxEvents: Int = DEFAULT_MAX_EVENTS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WatcherStateStore {
    private val mutex = Mutex()
    private val snapshot = read()

    private val mutableEvents = MutableStateFlow(snapshot.events)
    private val mutableLastChecked = MutableStateFlow(snapshot.lastChecked)

    override val events: StateFlow<List<WatcherEvent>> = mutableEvents.asStateFlow()

    override val lastChecked: StateFlow<Map<WatcherKind, Instant>> = mutableLastChecked.asStateFlow()

    override suspend fun addEvent(event: WatcherEvent) =
        mutex.withLock {
            val next = (listOf(event) + mutableEvents.value.filterNot { it.id == event.id }).take(maxEvents)
            mutableEvents.value = next
            persist(next, mutableLastChecked.value)
        }

    override suspend fun markChecked(
        kind: WatcherKind,
        at: Instant,
    ) = mutex.withLock {
        val next = mutableLastChecked.value + (kind to at)
        mutableLastChecked.value = next
        persist(mutableEvents.value, next)
    }

    override suspend fun clearEvents() =
        mutex.withLock {
            mutableEvents.value = emptyList()
            persist(emptyList(), mutableLastChecked.value)
        }

    private suspend fun persist(
        events: List<WatcherEvent>,
        lastChecked: Map<WatcherKind, Instant>,
    ) {
        val document =
            buildJsonObject {
                putJsonArray(EVENTS_KEY) {
                    events.forEach { event ->
                        add(
                            buildJsonObject {
                                put(ID_KEY, event.id)
                                put(KIND_KEY, event.kind.name)
                                put(TITLE_KEY, event.title)
                                put(SUBTITLE_KEY, event.subtitle)
                                put(URL_KEY, event.url)
                                put(DETECTED_AT_KEY, event.detectedAt.toEpochMilli())
                            },
                        )
                    }
                }
                putJsonObject(LAST_CHECKED_KEY) {
                    lastChecked.forEach { (kind, at) -> put(kind.name, at.toEpochMilli()) }
                }
            }
        withContext(ioDispatcher) {
            runCatching {
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, "${file.name}.tmp")
                try {
                    temp.writeText(document.toString())
                    if (!temp.renameTo(file)) {
                        file.writeText(temp.readText())
                    }
                } finally {
                    if (temp.exists()) temp.delete()
                }
            }
        }
    }

    private fun read(): Snapshot {
        val text = runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()
        if (text.isNullOrBlank()) return Snapshot()
        return runCatching {
            val root = Json.parseToJsonElement(text) as? JsonObject ?: return@runCatching Snapshot()
            val events =
                (root[EVENTS_KEY] as? JsonArray)
                    ?.mapNotNull { element -> (element as? JsonObject)?.toEvent() }
                    .orEmpty()
            val lastChecked =
                (root[LAST_CHECKED_KEY] as? JsonObject)
                    ?.mapNotNull { (key, value) ->
                        val kind = WatcherKind.entries.firstOrNull { it.name == key } ?: return@mapNotNull null
                        val millis = (value as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                        kind to Instant.ofEpochMilli(millis)
                    }?.toMap()
                    .orEmpty()
            Snapshot(events.take(maxEvents), lastChecked)
        }.getOrDefault(Snapshot())
    }

    private fun JsonObject.toEvent(): WatcherEvent? {
        val id = (this[ID_KEY] as? JsonPrimitive)?.contentOrNull ?: return null
        val kindName = (this[KIND_KEY] as? JsonPrimitive)?.contentOrNull
        val kind = WatcherKind.entries.firstOrNull { it.name == kindName } ?: return null
        val detectedAt = (this[DETECTED_AT_KEY] as? JsonPrimitive)?.longOrNull ?: return null
        return WatcherEvent(
            id = id,
            kind = kind,
            title = (this[TITLE_KEY] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            subtitle = (this[SUBTITLE_KEY] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            url = (this[URL_KEY] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            detectedAt = Instant.ofEpochMilli(detectedAt),
        )
    }

    private data class Snapshot(
        val events: List<WatcherEvent> = emptyList(),
        val lastChecked: Map<WatcherKind, Instant> = emptyMap(),
    )

    private companion object {
        const val DEFAULT_MAX_EVENTS = 50
        const val EVENTS_KEY = "events"
        const val LAST_CHECKED_KEY = "lastChecked"
        const val ID_KEY = "id"
        const val KIND_KEY = "kind"
        const val TITLE_KEY = "title"
        const val SUBTITLE_KEY = "subtitle"
        const val URL_KEY = "url"
        const val DETECTED_AT_KEY = "detectedAt"
    }
}
