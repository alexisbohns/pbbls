package app.pbbls.android.core.data

import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.MockSupabase
import app.pbbls.android.testing.MockSupabase.Companion.json
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The photo's files over a mock Storage: what an upload counts as landed, and when its files may go (F5). */
class PebbleSnapRepositoryTest {
    private val supabase = MockSupabase()
    private val reads = FakeMomentReadService()
    private val processed = ProcessedImage(original = ByteArray(10), thumb = ByteArray(4))

    private fun TestScope.repository() = PebbleSnapRepository(supabase.service(backgroundScope), reads)

    private suspend fun TestScope.upload(): Throwable? =
        runCatching { repository().uploadProcessed(processed, snapId = "s-1", userId = "u") }.exceptionOrNull()

    private val stored = """{"Key":"pebbles-media/x","Id":"1"}"""

    /** Storage's two ways of saying it: a 409, or a 400 whose error is Duplicate. */
    private val taken =
        listOf(
            HttpStatusCode.Conflict to """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}""",
            HttpStatusCode.BadRequest to """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}""",
        )

    @Test
    fun alreadyExistsIsUploaded() =
        runTest {
            for ((status, body) in taken) {
                for (file in listOf("original.jpg", "thumb.jpg")) {
                    supabase.requests.clear()
                    supabase.answer = { if (it.url.encodedPath.endsWith(file)) json(body, status) else json(stored) }
                    assertEquals("$file, $status", null, upload())
                    assertEquals("both files were sent", 2, supabase.requests.size)
                }
                supabase.answer = { json(body, status) }
                assertEquals("both there", null, upload())
            }
        }

    /** One file already there says nothing of the other, which is still awaited. */
    @Test
    fun `a file already there does not hide the failure of the other`() =
        runTest {
            val (status, body) = taken.first()
            for (file in listOf("original.jpg", "thumb.jpg")) {
                supabase.answer = {
                    if (it.url.encodedPath.endsWith(file)) {
                        json(body, status)
                    } else {
                        delay(100)
                        json("{}", HttpStatusCode.InternalServerError)
                    }
                }
                assertTrue(file, upload() is RestException)
            }
        }

    @Test
    fun `any other error fails the upload`() =
        runTest {
            supabase.answer = { json("""{"statusCode":"403","error":"Unauthorized","message":"no"}""", HttpStatusCode.Forbidden) }
            assertTrue(upload() is RestException)
        }

    @Test
    fun `a photo's files go once no moment uses it, and stay when one does or nobody can tell`() =
        runTest {
            assertEquals(Discarded.REMOVED, repository().discardUnused("S-1", "U"))
            val sent = supabase.requests.single()
            assertEquals(HttpMethod.Delete, sent.method)
            val body = sent.body.toByteArray().decodeToString()
            assertTrue(body, "u/s-1/original.jpg" in body && "u/s-1/thumb.jpg" in body)

            supabase.requests.clear()
            reads.momentOfMedia["s-1"] = "moment-1"
            assertEquals(Discarded.IN_USE, repository().discardUnused("s-1", "u"))
            reads.failLookups = IOException("offline")
            assertEquals(Discarded.UNKNOWN, repository().discardUnused("s-1", "u"))
            assertTrue(supabase.requests.isEmpty())
        }

    @Test
    fun `files whose removal fails are not said to be gone`() =
        runTest {
            supabase.answer = { json("{}", HttpStatusCode.InternalServerError) }
            assertEquals(Discarded.UNKNOWN, repository().discardUnused("s-1", "u"))
        }
}
