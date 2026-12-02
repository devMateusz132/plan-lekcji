package pl.planlekcji.librus

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class SessionRenewalTest {

    private fun expired(): Nothing = throw LibrusException(LibrusErrorKind.SESSION_EXPIRED)

    /** Sposób odnowienia sesji (lambda `suspend`). */
    private fun step(action: suspend (String) -> String): suspend (String) -> String = action

    /** Blok działa tylko z sesją „good”. */
    private val needsGood: suspend (String) -> String = { if (it == "good") "plan" else expired() }

    @Test
    fun `valid session is used directly`() = runBlocking {
        val calls = mutableListOf<String>()
        val result = withRenewal("good", { false }, listOf(step { calls += "refresh"; it }), needsGood)
        assertEquals("plan", result)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `rejected session is refreshed`() = runBlocking {
        val result = withRenewal("old", { false }, listOf(step { "good" }), needsGood)
        assertEquals("plan", result)
    }

    @Test
    fun `when refresh fails, saved login is used`() = runBlocking {
        val calls = mutableListOf<String>()
        val result = withRenewal(
            "old",
            { false },
            listOf(
                step { calls += "refresh"; expired() },
                step { calls += "relogin"; "good" },
            ),
            needsGood,
        )
        assertEquals("plan", result)
        assertEquals(listOf("refresh", "relogin"), calls)
    }

    @Test
    fun `refreshed but still rejected session falls back to relogin`() = runBlocking {
        val result = withRenewal("old", { true }, listOf(step { "still-bad" }, step { "good" }), needsGood)
        assertEquals("plan", result)
    }

    @Test
    fun `without saved login the session expires`() = runBlocking {
        try {
            withRenewal("old", { false }, listOf(step { expired() }), needsGood)
            fail("should expire")
        } catch (e: LibrusException) {
            assertEquals(LibrusErrorKind.SESSION_EXPIRED, e.kind)
        }
    }

    @Test
    fun `network errors are not treated as expired session`() = runBlocking {
        val calls = mutableListOf<String>()
        try {
            withRenewal("old", { false }, listOf(step { calls += "refresh"; "good" })) { _: String ->
                throw LibrusException(LibrusErrorKind.NETWORK)
            }
            fail("should fail")
        } catch (e: LibrusException) {
            assertEquals(LibrusErrorKind.NETWORK, e.kind)
            assertEquals(emptyList<String>(), calls)
        }
    }
}
