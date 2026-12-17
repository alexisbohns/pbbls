package app.pbbls.android.core.data.voice

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/** [VoiceFetcher] over a mock engine: the bytes land in the file, and an error page never does. */
class VoiceFetcherTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val signed = "https://fake.supabase.test/storage/v1/object/sign/pebbles-voice/u/v/voice.m4a?token=secret"

    private fun TestScope.fetcher(engine: MockEngine) = VoiceFetcher(StandardTestDispatcher(testScheduler)) { engine }

    @Test
    fun `the voice is written to the file, with no session header sent`() =
        runTest {
            val bytes = ByteArray(2_048) { it.toByte() }
            val engine = MockEngine { respond(bytes) }
            val file = folder.root.resolve("voice.m4a")
            fetcher(engine).fetch(signed, file)

            assertArrayEquals(bytes, file.readBytes())
            val request = engine.requestHistory.single()
            assertEquals(signed, request.url.toString())
            assertNull(request.headers[HttpHeaders.Authorization])
        }

    @Test
    fun `an answer that is not a success throws, writes nothing and does not name the URL`() =
        runTest {
            val file = folder.root.resolve("voice.m4a")
            val error =
                runCatching {
                    fetcher(MockEngine { respond("""{"error":"not_found"}""", HttpStatusCode.BadRequest) }).fetch(signed, file)
                }.exceptionOrNull()
            assertTrue("$error", error is IOException)
            assertFalse(error.toString().contains("secret"))
            assertFalse(file.exists())
        }
}
