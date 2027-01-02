package app.pbbls.android.core.data

import app.pbbls.android.testing.MockSupabase
import app.pbbls.android.testing.MockSupabase.Companion.json
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.RefreshFailureCause
import io.github.jan.supabase.auth.status.SessionStatus
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime

class MomentReadServiceTest {
    @Test
    fun `the soul filter is a jsonb containment on the moment's own people`() {
        assertEquals(
            Json.parseToJsonElement("""[{"id":"50000000-0000-4000-8000-000000000004"}]"""),
            Json.parseToJsonElement(MomentReadService.withSoul("50000000-0000-4000-8000-000000000004")),
        )
    }

    @Test
    fun `the collection filter is a jsonb containment on the caller's pebble`() {
        assertEquals(
            Json.parseToJsonElement("""{"collections":[{"id":"c-1"}]}"""),
            Json.parseToJsonElement(MomentReadService.inCollection("c-1")),
        )
    }

    @Test
    fun `the view is read through an explicit column list`() {
        assertEquals(
            "id, name, description, happened_at, created_at, snaps, pebble, voice, audience, audience_connection_ids, photos_shared, souls",
            MomentReadService.COLUMNS,
        )
        assertTrue("souls" in MomentReadService.COLUMNS.split(",").map(String::trim))
    }

    @Test
    fun `the select is the one the recorded production read used, so the page gets its voice, plus who can see it and who was there`() {
        // GET v_moments_full?select=… as captured in MomentProductionPayloadTest.V_MOMENTS_FULL_VOICED (#1729).
        // Without `voice` here the page never sees a voice, whatever MomentDetail can decode.
        assertEquals(
            "id,name,description,happened_at,created_at,snaps,pebble,voice,audience,audience_connection_ids,photos_shared,souls",
            MomentReadService.COLUMNS.replace(" ", ""),
        )
    }

    @Test
    fun `the moments between two instants are path_moments filtered on the day they happened, in whole seconds`() =
        runTest {
            supabase.signIn()

            reads().loadPathBetween(
                Instant.parse("2026-09-30T00:00:00.123456Z"),
                Instant.parse("2026-11-03T00:00:00Z"),
            )

            val url = supabase.requests.single().url
            assertEquals("/rest/v1/rpc/path_moments", url.encodedPath)
            assertEquals(listOf("gte.2026-09-30T00:00:00Z", "lt.2026-11-03T00:00:00Z"), url.parameters.getAll("happened_at"))
        }

    // ---- The look-ups that decide whether a file goes or a save is sent again ----

    private val supabase = MockSupabase()
    private val eight = OffsetDateTime.parse("2026-12-31T09:00:00.75+01:00")

    private fun TestScope.reads() = MomentReadService(supabase.service(backgroundScope))

    private suspend fun failure(read: suspend () -> Any?): Throwable? = runCatching { read() }.exceptionOrNull()

    @Test
    fun `the look-up by name filters user_id, name and happened_at, newest first, with the user's own token`() =
        runTest {
            supabase.signIn("user-1")
            reads().momentsNamed("Coffee, black", eight)
            val sent = supabase.requests.single()
            assertEquals("/rest/v1/v_moments_full", sent.url.encodedPath)
            val query = sent.url.parameters
            assertEquals("eq.user-1", query["user_id"])
            assertEquals("eq.Coffee, black", query["name"])
            assertEquals("eq.2026-12-31T08:00:00Z", query["happened_at"])
            assertTrue(query["order"].orEmpty().startsWith("created_at.desc"))
            assertEquals("Bearer token", sent.headers["Authorization"])
        }

    @Test
    fun `a photo and a voice lead to their moment, and to none when no row names them`() =
        runTest {
            supabase.signIn()
            supabase.answer = { json("""[{"moment_id":"m-1"}]""") }
            assertEquals("m-1", reads().momentIdOfSnap("ABC"))
            assertEquals("m-1", reads().momentIdOfVoice("DEF"))
            assertEquals(listOf("/rest/v1/snaps", "/rest/v1/voice_notes"), supabase.requests.map { it.url.encodedPath })
            assertEquals(listOf("eq.abc", "eq.def"), supabase.requests.map { it.url.parameters["id"] })
            supabase.answer = { json("[]") }
            assertNull(reads().momentIdOfSnap("abc"))
            assertNull(reads().momentIdOfVoice("def"))
        }

    /** Signed out, the server answers "no rows" (200) to a read of `snaps`: that must never read as "on no moment". */
    @Test
    fun noSessionIsAFailedRead() =
        runTest {
            val reads = reads()
            assertNotNull(failure { reads.momentIdOfSnap("abc") })
            assertNotNull(failure { reads.momentIdOfVoice("def") })
            assertNotNull(failure { reads.momentsNamed("Swim", eight) })
            assertNotFoundOut(failure { reads.loadMoment("m-1") })
            var deleted = false
            assertEquals(Discarded.UNKNOWN, discardUnused(owner = { reads.momentIdOfSnap("abc") }, deleteFiles = { deleted = true }))
            assertFalse(deleted)
            assertTrue("nothing left the phone signed out", supabase.requests.isEmpty())
        }

    /** The pages, the edit and the making flow read [NoSuchElementException] as "deleted elsewhere": only the user's own token can say it. */
    private fun assertNotFoundOut(failure: Throwable?) {
        assertNotNull(failure)
        assertFalse("$failure", failure is NoSuchElementException)
    }

    @Test
    fun `a moment is gone when a signed-in read finds none`() =
        runTest {
            supabase.signIn()
            assertTrue(failure { reads().loadMoment("m-1") } is NoSuchElementException)
            assertEquals("Bearer token", supabase.requests.single().headers["Authorization"])
        }

    /**
     * What the library does to its session when the app leaves the screen, and when a refresh fails. The app's own copy
     * still says signed in, and an ordinary read goes out with the public key: that is asserted too, since it is why
     * these reads need a client of their own.
     */
    @OptIn(SupabaseInternal::class)
    @Test
    fun `a session the library has put aside is a failed read`() =
        runTest {
            val gone =
                listOf(
                    SessionStatus.Initializing,
                    SessionStatus.RefreshFailure(RefreshFailureCause.NetworkError(IOException("offline"))),
                )
            for (status in gone) {
                supabase.signIn()
                val reads = reads()
                reads.momentIdOfSnap("abc")
                supabase.requests.clear()
                supabase.client.auth.setSessionStatus(status)
                assertNotNull("$status", failure { reads.momentIdOfSnap("abc") })
                assertNotNull("$status", failure { reads.momentIdOfVoice("def") })
                assertNotNull("$status", failure { reads.momentsNamed("Swim", eight) })
                assertNotFoundOut(failure { reads.loadMoment("m-1") })
                assertTrue(supabase.requests.isEmpty())

                reads.loadMomentsWithSoul("s")
                assertEquals("Bearer not-a-real-key", supabase.requests.single().headers["Authorization"])
            }
        }

    @Test
    fun `a token the server no longer takes is a failed read`() =
        runTest {
            supabase.signIn()
            supabase.answer = { json("""{"code":"PGRST303","message":"JWT expired"}""", HttpStatusCode.Unauthorized) }
            assertNotNull(failure { reads().momentIdOfSnap("abc") })
            assertNotNull(failure { reads().momentsNamed("Swim", eight) })
        }

    @Test
    fun anUnreadableRowIsSkipped() =
        runTest {
            supabase.signIn()
            supabase.answer = {
                json(
                    """[{"id":"broken","name":"Swim"},""" +
                        """{"id":"m-1","name":"Swim","happened_at":"2026-12-31T08:00:00+00:00",""" +
                        """"created_at":"2026-12-31T08:00:03.123456+00:00","audience":"secret","souls":[]}]""",
                )
            }
            assertEquals(listOf("m-1"), reads().momentsNamed("Swim", eight).map { it.id })
        }
}
