package app.pbbls.android.core.data.voice

import app.pbbls.android.core.data.Discarded
import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.testing.FakeMomentReadService
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Collections

class PebbleVoiceRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class Seen(
        val method: HttpMethod,
        val path: String,
        val contentType: String?,
        val body: String,
    )

    private val requests: MutableList<Seen> = Collections.synchronizedList(mutableListOf())

    /** What the next request answers; the default is Storage's success body. */
    private var status = HttpStatusCode.OK
    private var answer = """{"Key":"pebbles-voice/x","Id":"1"}"""

    @OptIn(SupabaseInternal::class)
    private fun newClient(): SupabaseClient =
        createSupabaseClient(supabaseUrl = "https://fake.supabase.test", supabaseKey = "not-a-real-key") {
            httpEngine =
                MockEngine { request ->
                    requests +=
                        Seen(
                            request.method,
                            request.url.encodedPath,
                            request.body.contentType
                                ?.toString(),
                            request.body.toByteArray().decodeToString(),
                        )
                    respond(answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            install(Auth) {
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
                autoLoadFromStorage = false
                autoSetupPlatform = false
            }
            // The default cache is a device settings store, which a JVM test does not have.
            install(Storage) { resumable { cache = MemoryResumableCache() } }
        }

    private val reads = FakeMomentReadService()

    private fun TestScope.repository() =
        PebbleVoiceRepository(SupabaseService(newClient(), backgroundScope), reads, StandardTestDispatcher(testScheduler))

    private suspend inline fun <reified T : Throwable> thrown(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        fail("expected ${T::class.simpleName}")
        error("unreachable")
    }

    private fun file(byteCount: Int): File = folder.newFile().also { it.writeBytes(ByteArray(byteCount) { 7 }) }

    @Test
    fun `the path is lowercase and exact`() {
        assertEquals(
            "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a",
            VoiceFiles.storagePath("6F7265EA-320E-4231-B94C-1F3F37BDF18C", "02886352-41ED-44FD-85D9-4211EEFAFFA3"),
        )
    }

    @Test
    fun `an empty file is refused before any request`() =
        runTest {
            val repo = repository()
            thrown<VoiceUploadError.EmptyFile> { repo.upload(file(0), "voice", "user") }
            assertTrue(requests.isEmpty())
        }

    @Test
    fun `one byte over the maximum is refused before any request`() =
        runTest {
            val repo = repository()
            val error = thrown<VoiceUploadError.FileTooLarge> { repo.upload(file(VoiceFiles.MAX_BYTES + 1), "voice", "user") }
            assertEquals(1_048_577L, error.byteCount)
            assertTrue(requests.isEmpty())
        }

    @Test
    fun `one byte and exactly the maximum are accepted`() {
        VoiceFiles.validate(1)
        VoiceFiles.validate(VoiceFiles.MAX_BYTES.toLong())
    }

    @Test
    fun `an upload posts audio mp4 to the lowercase path and never upserts`() =
        runTest {
            val repo = repository()
            repo.upload(file(10), "02886352-41ED-44FD-85D9-4211EEFAFFA3", "6F7265EA-320E-4231-B94C-1F3F37BDF18C")
            testScheduler.advanceUntilIdle()

            val sent = requests.single()
            assertEquals(HttpMethod.Post, sent.method)
            assertEquals(
                "/storage/v1/object/pebbles-voice/6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a",
                sent.path,
            )
            assertTrue(sent.contentType, sent.contentType == "audio/mp4")
        }

    @Test
    fun `Storage's duplicate answer is already exists`() =
        runTest {
            val repo = repository()
            status = HttpStatusCode.Conflict
            answer = """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}"""
            thrown<VoiceUploadError.AlreadyExists> { repo.upload(file(10), "voice", "user") }
        }

    @Test
    fun `a duplicate answered as a 400 is already exists too`() =
        runTest {
            val repo = repository()
            status = HttpStatusCode.BadRequest
            answer = """{"statusCode":"400","error":"Duplicate","message":"The resource already exists"}"""
            thrown<VoiceUploadError.AlreadyExists> { repo.upload(file(10), "voice", "user") }
        }

    @Test
    fun `another refusal is not a duplicate`() =
        runTest {
            val repo = repository()
            status = HttpStatusCode.Forbidden
            answer = """{"statusCode":"403","error":"Unauthorized","message":"new row violates row-level security policy"}"""
            val error = thrown<RestException> { repo.upload(file(10), "voice", "user") }
            assertEquals(403, error.statusCode)
        }

    @Test
    fun `a failing delete is swallowed`() =
        runTest {
            val repo = repository()
            status = HttpStatusCode.InternalServerError
            answer = """{"message":"boom"}"""
            repo.delete("u/v/voice.m4a")
            assertEquals(HttpMethod.Delete, requests.single().method)
            assertTrue(requests.single().body.contains("u/v/voice.m4a"))
        }

    @Test
    fun `a signed url is made absolute`() =
        runTest {
            val repo = repository()
            answer = """[{"error":null,"path":"u/v/voice.m4a","signedURL":"/object/sign/pebbles-voice/u/v/voice.m4a?token=t"}]"""
            assertEquals(
                "https://fake.supabase.test/storage/v1/object/sign/pebbles-voice/u/v/voice.m4a?token=t",
                repo.signedUrl("u/v/voice.m4a"),
            )
            assertTrue(requests.single().body.contains("3600"))
        }

    // ---- Letting a take go ----

    @Test
    fun `a take goes once no moment uses it, and stays when one does or nobody can tell`() =
        runTest {
            val path = "u/v-1/voice.m4a"
            assertEquals(Discarded.REMOVED, repository().discardUnused("v-1", path))
            assertEquals(HttpMethod.Delete, requests.single().method)
            assertTrue(requests.single().body.contains(path))

            requests.clear()
            reads.momentOfMedia["v-1"] = "moment-1"
            assertEquals(Discarded.IN_USE, repository().discardUnused("v-1", path))
            reads.failLookups = IOException("offline")
            assertEquals(Discarded.UNKNOWN, repository().discardUnused("v-1", path))
            assertTrue(requests.isEmpty())
        }

    @Test
    fun `a take whose removal fails is not said to be gone`() =
        runTest {
            status = HttpStatusCode.InternalServerError
            answer = "{}"
            assertEquals(Discarded.UNKNOWN, repository().discardUnused("v-1", "u/v-1/voice.m4a"))
        }
}
