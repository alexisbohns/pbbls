package app.pbbls.android.core.data

import android.app.Application
import android.util.Log
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.MockSupabase
import app.pbbls.android.testing.MockSupabase.Companion.json
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.testSession
import io.github.jan.supabase.auth.auth
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.IOException
import java.time.OffsetDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant

/** What a failure leaves in the log: never a name, words, a user id, a URL or a piece of an answer. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class FailureLogTest {
    private val supabase = MockSupabase()
    private val eight = OffsetDateTime.parse("2026-12-31T08:00:00Z")

    @Before
    fun clearLog() = ShadowLog.clear()

    private fun TestScope.reads() = MomentReadService(supabase.service(backgroundScope))

    /** Everything logcat would print, whoever wrote it: the message, then the throwable with its causes. */
    private fun printed() = ShadowLog.getLogs().joinToString("\n") { "${it.tag} ${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" }

    private fun assertNothingOfTheMoment() {
        val printed = printed()
        for (secret in listOf("Zanzibar", "Il pleuvait", "user-zed", "zed@", "fake.supabase.test", "http")) {
            assertFalse("\"$secret\" is in the log:\n$printed", secret in printed)
        }
    }

    @Test
    fun `the look-up of a lost save that fails says nothing of the moment`() =
        runTest {
            supabase.signIn("user-zed")
            supabase.answer = { throw IOException("offline") }
            val writes = FakeMomentWriteService().apply { failNext = IOException("the answer was lost") }
            val keep = KeepOnce(writes, reads())
            val payload = MomentSavePayload(name = "Zanzibar", description = "Il pleuvait", happenedAt = eight)
            runCatching { keep.save(payload) }

            val error = runCatching { keep.save(payload) }.exceptionOrNull()

            assertTrue("$error", error is SaveUnchecked)
            assertTrue("it is logged", ShadowLog.getLogsForTag("keep-once").isNotEmpty())
            assertNothingOfTheMoment()
            assertFalse("nor does the error carry it on", "Zanzibar" in requireNotNull(error).stackTraceToString())
        }

    @Test
    fun `a moment that does not decode is not quoted`() =
        runTest {
            supabase.signIn("user-zed")
            supabase.answer =
                { json("""[{"id":"m-1","name":"Zanzibar","description":["Il pleuvait"],"happened_at":"2026-12-31T08:00:00Z"}]""") }

            assertTrue(reads().momentsNamed("Zanzibar", eight).isEmpty())

            assertTrue("it is logged", ShadowLog.getLogsForTag("moments").isNotEmpty())
            assertNothingOfTheMoment()
        }

    /** A gateway's page is no answer of PostgREST's: the library then prints the start of it. */
    @Test
    fun `the library's own logger does not quote an answer it cannot read`() =
        runTest {
            supabase.signIn("user-zed")
            supabase.answer = { request -> respond("<html>502 for ${request.url}", HttpStatusCode.BadGateway) }

            assertTrue(runCatching { reads().momentsNamed("Zanzibar", eight) }.isFailure)

            assertNothingOfTheMoment()
        }

    /** A phone out of sleep: the library then prints the session, with the account's address, before it refreshes it. */
    @Test
    fun `an expired session is not printed`() =
        runTest {
            val old =
                testSession("user-zed").let {
                    it.copy(user = it.user?.copy(email = "zed@example.test"), expiresAt = Instant.fromEpochSeconds(0))
                }
            supabase.client.auth.importSession(old, autoRefresh = false)
            supabase.answer = { respond("{}", HttpStatusCode.InternalServerError) }

            runCatching { reads().momentsNamed("Zanzibar", eight) }

            assertTrue("it is logged", ShadowLog.getLogs().isNotEmpty())
            assertNothingOfTheMoment()
        }

    @Test
    fun `a failure keeps its class, the server's code and a condition raised by name, and none of its words`() {
        assertEquals("IOException (Network)", IOException("offline").forLog())
        assertEquals("PostgrestRestException 400/P0001 (moment_empty)", postgrestException("moment_empty").forLog())
        assertEquals(
            "PostgrestRestException 400/22P02 (Conflict)",
            postgrestException("invalid input syntax for type uuid: \"Zanzibar\"", "22P02").forLog(),
        )
        val nested = IllegalStateException("Zanzibar", IOException("Il pleuvait"))
        assertEquals("IllegalStateException < IOException (Unknown)", nested.forLog())
        assertEquals("CancellationException (cancelled)", CancellationException("Zanzibar").forLog())
        assertEquals("why nobody could tell", "SaveUnchecked (Network)", SaveUnchecked(DataError.Network).forLog())
        logFailure("a-tag", "it failed", IOException("offline"), Log.WARN)
        val line = ShadowLog.getLogsForTag("a-tag").single()
        assertEquals(Log.WARN to "it failed: IOException (Network)", line.type to line.msg)
    }
}
