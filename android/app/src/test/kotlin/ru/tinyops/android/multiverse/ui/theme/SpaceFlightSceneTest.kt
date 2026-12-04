package ru.tinyops.android.multiverse.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.DownloadJob
import ru.tinyops.android.multiverse.core.domain.DownloadMode
import ru.tinyops.android.multiverse.core.domain.DownloadStatus
import ru.tinyops.android.multiverse.core.domain.Platform
import ru.tinyops.android.multiverse.core.domain.Quality
import java.time.Instant

class SpaceFlightSceneTest {
    @Test
    fun `fleet completes a cycle before repeating and avoids a ship still in flight`() {
        val deck = SpaceShipDeck()
        val firstCycle = List(SPACE_SHIP_COUNT) { checkNotNull(deck.take(emptySet())) }
        assertEquals(SPACE_SHIP_COUNT, firstCycle.toSet().size)

        val busy = firstCycle.takeLast(2).toSet()
        val secondCycle = List(SPACE_SHIP_COUNT - busy.size) { checkNotNull(deck.take(busy)) }
        assertEquals(SPACE_SHIP_COUNT - busy.size, secondCycle.toSet().size)
        assertTrue(secondCycle.none { it in busy })
        assertEquals(null, deck.take(busy))
        assertTrue(deck.take(emptySet()) in busy)
    }

    @Test
    fun `only running jobs fly and simultaneous downloads get separate tracks`() {
        val scene = SpaceFlightScene(SpaceShipDeck())
        val running = List(4) { flightJob(it.toString()) }
        val jobs = running + flightJob("queued", DownloadStatus.QUEUED)
        val flights = scene.update(jobs, now = 0)
        assertEquals(3, flights.size)
        assertEquals(3, flights.map { it.track }.toSet().size)
        assertEquals(3, flights.map { it.ship }.toSet().size)
        assertEquals(running.take(3).map { it.id }, flights.map { it.jobId })

        val withCancelled = listOf(running.first().copy(status = DownloadStatus.CANCELLED)) + jobs.drop(1)
        val next = scene.update(withCancelled, now = 100)
        assertEquals(running.drop(1).map { it.id }, next.map { it.jobId })
        assertEquals(flights.first().track, next.last().track)
    }

    @Test
    fun `progress bursts are bounded and a stalled download keeps its last position`() {
        val scene = SpaceFlightScene(SpaceShipDeck())
        val job = flightJob("test")
        var last = scene.update(listOf(job), now = 0).single().motion
        var animatedMillis = last.end - last.start
        for (progress in 1..100) {
            val motion = scene.update(listOf(job.copy(progress = progress)), now = progress * 1_000L).single().motion
            if (motion != last) {
                assertEquals(0, progress % 5)
                animatedMillis += motion.end - motion.start
            }
            last = motion
        }
        val stalled = scene.update(listOf(job.copy(progress = 100)), now = 600_000).single().motion
        assertEquals(last, stalled)
        assertEquals(last.to, stalled.position(600_000))
        assertEquals(last.to, stalled.position(3_600_000))
        assertTrue(animatedMillis < 6_000)
    }

    @Test
    fun `only visible completions get a finite departure`() {
        val scene = SpaceFlightScene(SpaceShipDeck())
        val job = flightJob("first")
        val launched = scene.update(listOf(job), now = 0).single()
        val finished = job.copy(status = DownloadStatus.COMPLETED)
        val departing = scene.update(listOf(finished), now = 500).single()
        assertTrue(departing.exiting)
        assertEquals(launched.motion.position(500), departing.motion.from)
        assertEquals(1f, departing.motion.to)
        assertTrue(scene.update(listOf(finished), departing.motion.end).isEmpty())

        val retry = job.copy(createdAt = job.createdAt.plusSeconds(1))
        val renewed = scene.update(listOf(retry), now = 2_000).single()
        assertFalse(renewed.exiting)
        assertNotEquals(launched.ship, renewed.ship)
        scene.pause()
        assertTrue(scene.update(listOf(retry.copy(status = DownloadStatus.COMPLETED)), 2_100).isEmpty())
    }
}

internal fun flightJob(
    id: String,
    status: DownloadStatus = DownloadStatus.RUNNING,
): DownloadJob =
    DownloadJob(
        id = id,
        sourceUrl = "https://youtu.be/example",
        platform = Platform.YOUTUBE,
        mode = DownloadMode.VIDEO,
        quality = Quality.default,
        status = status,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )
