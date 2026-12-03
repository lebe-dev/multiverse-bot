package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import ru.tinyops.android.multiverse.core.usecase.watch.WatchError

class InstagramUsernameResolverTest {
    @Test
    fun `extracts usernames from profiles, handles, and bare names`() {
        val cases =
            listOf(
                "https://www.instagram.com/natgeo/" to "natgeo",
                "https://instagram.com/natgeo" to "natgeo",
                "http://instagram.com/nasa/" to "nasa",
                "instagram.com/user.name" to "user.name",
                "instagram.com/user_123" to "user_123",
                "@natgeo" to "natgeo",
                "natgeo" to "natgeo",
                "https://instagram.com/p/ABC123" to "",
                "https://instagram.com/reel/ABC123" to "",
                "" to "",
                "https://example.com/foo" to "",
            )

        cases.forEach { (input, expected) ->
            assertEquals(input, expected, InstagramUsernameInput.extract(input))
        }
    }

    @Test
    fun `resolver strips query parameters`() =
        runTest {
            val username = InstagramUsernameResolver().resolve("https://instagram.com/natgeo?igsh=abc")

            assertEquals("natgeo", username)
        }

    @Test
    fun `post urls and reserved paths are rejected`() =
        runTest {
            val resolver = InstagramUsernameResolver()

            listOf("https://instagram.com/p/ABC123", "stories", "reels", "").forEach { input ->
                assertThrows(WatchError.UsernameNotFound::class.java) {
                    kotlinx.coroutines.runBlocking { resolver.resolve(input) }
                }
            }
        }
}
