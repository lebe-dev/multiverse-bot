package ru.tinyops.android.multiverse.ui.theme

import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import java.time.Instant

internal const val SPACE_SHIP_COUNT = 10

private const val ALL_SHIPS = (1 shl SPACE_SHIP_COUNT) - 1
private const val LAUNCH_MILLIS = 650L
private const val APPROACH_MILLIS = 230L
private const val EXIT_MILLIS = 950L
private const val PROGRESS_STEP = 5

internal class SpaceShipDeck(
    var usedMask: Int = 0,
    var lastShip: Int = -1,
) {
    fun take(occupied: Set<Int>): Int? {
        val nextCycle = usedMask == ALL_SHIPS
        val unavailable = if (nextCycle) 1 shl lastShip else usedMask
        val available =
            (0 until SPACE_SHIP_COUNT).filter { ship -> ship !in occupied && unavailable and (1 shl ship) == 0 }
        val ship = available.randomOrNull() ?: return null
        if (nextCycle) usedMask = 0
        usedMask = usedMask or (1 shl ship)
        lastShip = ship
        return ship
    }
}

internal enum class SpaceFlightTrack(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val bend: Float,
) {
    UPPER(.07f, .07f, 1.25f, .54f, -.025f),
    MIDDLE(.94f, .70f, -.25f, .21f, .022f),
    LOWER(.21f, .63f, 1.25f, 1.13f, .035f),
}

internal data class SpaceFlightMotion(
    val from: Float,
    val to: Float,
    val start: Long,
    private val duration: Long,
) {
    val end: Long get() = start + duration

    fun position(now: Long): Float {
        val fraction = ((now - start).toFloat() / duration).coerceIn(0f, 1f)
        return from + (to - from) * fraction
    }
}

internal data class SpaceFlight(
    val jobId: String,
    val attempt: Instant,
    val ship: Int,
    val track: SpaceFlightTrack,
    val mirrored: Boolean,
    val motion: SpaceFlightMotion,
    val progress: Int,
    val exiting: Boolean = false,
)

internal class SpaceFlightScene(
    private val deck: SpaceShipDeck,
) {
    private var flights = emptyList<SpaceFlight>()
    private var resuming = true
    private var group = -1

    fun pause() {
        resuming = true
    }

    fun update(
        jobs: List<DownloadJob>,
        now: Long,
    ): List<SpaceFlight> {
        val updated =
            flights.mapNotNullTo(mutableListOf()) { flight ->
                val job = jobs.firstOrNull { it.id == flight.jobId && it.createdAt == flight.attempt }
                updateFlight(flight, job, now)
            }
        resuming = false

        val waiting =
            jobs
                .filter { job -> job.status == DownloadStatus.RUNNING && updated.none { it.jobId == job.id } }
                .sortedBy { it.createdAt }
        if (updated.isEmpty() && waiting.isNotEmpty()) group = (group + 1) % (SpaceFlightTrack.entries.size * 2)

        val tracks = SpaceFlightTrack.entries
        val occupiedShips = updated.mapTo(mutableSetOf()) { it.ship }
        val freeTracks =
            tracks.indices
                .map { tracks[(group.coerceAtLeast(0) + it) % tracks.size] }
                .filter { track -> updated.none { it.track == track } }
        for ((track, job) in freeTracks.zip(waiting)) {
            val ship = deck.take(occupiedShips) ?: break
            val progress = job.progress.flightProgress()
            updated +=
                SpaceFlight(
                    jobId = job.id,
                    attempt = job.createdAt,
                    ship = ship,
                    track = track,
                    mirrored = group % 2 == 1,
                    motion = SpaceFlightMotion(0f, approachTarget(progress), now, LAUNCH_MILLIS),
                    progress = progress,
                )
            occupiedShips += ship
        }
        flights = updated
        return flights
    }

    private fun updateFlight(
        flight: SpaceFlight,
        job: DownloadJob?,
        now: Long,
    ): SpaceFlight? =
        when (job?.status) {
            DownloadStatus.RUNNING -> {
                val progress = job.progress.flightProgress()
                if (progress > flight.progress) {
                    val start = flight.motion.position(now)
                    flight.copy(
                        motion = SpaceFlightMotion(start, approachTarget(progress), now, APPROACH_MILLIS),
                        progress = progress,
                    )
                } else {
                    flight
                }
            }

            DownloadStatus.COMPLETED ->
                when {
                    resuming -> null
                    flight.exiting -> flight.takeIf { now < it.motion.end }
                    else ->
                        flight.copy(
                            exiting = true,
                            motion = SpaceFlightMotion(flight.motion.position(now), 1f, now, EXIT_MILLIS),
                        )
                }

            else -> null
        }

    private fun Int.flightProgress(): Int = coerceIn(0, 100) / PROGRESS_STEP * PROGRESS_STEP

    private fun approachTarget(progress: Int): Float = .14f + .54f * progress / 100
}
