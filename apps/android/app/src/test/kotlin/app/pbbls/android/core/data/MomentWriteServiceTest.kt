package app.pbbls.android.core.data

import app.pbbls.android.core.data.MomentWriteService.Companion.wire
import app.pbbls.android.core.data.voice.PebbleVoiceRepository
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeSnapWriteRepository
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class MomentWriteServiceTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `delete_moment answers with the files the client removes`() {
        val result =
            json.decodeFromString<DeleteMomentResult>(
                """{"storage_paths":["3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"]}""",
            )
        assertEquals(listOf("3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"), result.storagePaths)
        assertEquals(emptyList<String>(), json.decodeFromString<DeleteMomentResult>("""{"storage_paths":[]}""").storagePaths)
        assertEquals(emptyList<String>(), result.voiceStoragePaths)
    }

    @Test
    fun `karma reasons use the karma_events wire names`() {
        assertEquals("pebble_created", KarmaReason.PEBBLE_CREATED.wire())
        assertEquals("pebble_enriched", KarmaReason.PEBBLE_ENRICHED.wire())
    }

    // ---- over a mock client ----

    private class Seen(
        val method: HttpMethod,
        val path: String,
        val body: String,
    )

    private val requests: MutableList<Seen> = Collections.synchronizedList(mutableListOf())
    private var storageStatus = HttpStatusCode.OK
    private var rpcAnswer = ""

    @OptIn(SupabaseInternal::class)
    private fun newClient(): SupabaseClient =
        createSupabaseClient(supabaseUrl = "https://fake.supabase.test", supabaseKey = "not-a-real-key") {
            httpEngine =
                MockEngine { request ->
                    requests += Seen(request.method, request.url.encodedPath, request.body.toByteArray().decodeToString())
                    if (request.url.encodedPath.contains("/rpc/")) {
                        respond(rpcAnswer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    } else {
                        respond("[]", storageStatus, headersOf(HttpHeaders.ContentType, "application/json"))
                    }
                }
            install(Auth) {
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
                autoLoadFromStorage = false
                autoSetupPlatform = false
            }
            install(Postgrest)
            // The default cache is a device settings store, which a JVM test does not have.
            install(Storage) { resumable { cache = MemoryResumableCache() } }
        }

    private fun TestScope.service(snapshots: CompleteSnapshotStoring = FakeCompleteSnapshotStore()): MomentWriteService {
        val supabase = SupabaseService(newClient(), backgroundScope)
        return MomentWriteService(
            supabase = supabase,
            snapFiles = FakeSnapWriteRepository(),
            completeSnapshots = snapshots,
            voiceFiles = PebbleVoiceRepository(supabase, FakeMomentReadService(), StandardTestDispatcher(testScheduler)),
        )
    }

    @Test
    fun `who was there is one set_moment_souls call with the whole set`() =
        runTest {
            service().setMomentSouls("moment-1", listOf("soul-1", "soul-2"))
            val sent = requests.single()
            assertTrue(sent.path, sent.path.endsWith("/rpc/set_moment_souls"))
            assertEquals(
                Json.parseToJsonElement("""{"p_moment_id":"moment-1","p_soul_ids":["soul-1","soul-2"]}"""),
                Json.parseToJsonElement(sent.body),
            )
        }

    private fun storageDeletes() = requests.filter { it.method == HttpMethod.Delete }

    @Test
    fun `deleting a moment deletes each voice file the server returns`() =
        runTest {
            rpcAnswer = """{"storage_paths": [], "voice_storage_paths": ["u/v1/voice.m4a", "u/v2/voice.m4a"]}"""
            service().deleteMoment("moment-1")

            val deletes = storageDeletes()
            assertEquals(2, deletes.size)
            assertTrue(deletes.all { it.path == "/storage/v1/object/pebbles-voice" })
            assertTrue(deletes[0].body.contains("u/v1/voice.m4a"))
            assertTrue(deletes[1].body.contains("u/v2/voice.m4a"))
        }

    @Test
    fun `an older reply without voice paths deletes no voice`() =
        runTest {
            rpcAnswer = """{"storage_paths": []}"""
            service().deleteMoment("moment-1")
            assertTrue(storageDeletes().isEmpty())
        }

    @Test
    fun `a failing voice delete does not fail the call`() =
        runTest {
            rpcAnswer = """{"storage_paths": [], "voice_storage_paths": ["u/v1/voice.m4a", "u/v2/voice.m4a"]}"""
            storageStatus = HttpStatusCode.InternalServerError
            service().deleteMoment("moment-1")
            // The first failure does not stop the second.
            assertEquals(2, storageDeletes().size)
        }

    @Test
    fun `the voice file goes even when the caller is cancelled after the call`() =
        runTest {
            rpcAnswer = """{"storage_paths": [], "voice_storage_paths": ["u/v1/voice.m4a"]}"""
            lateinit var caller: Job
            // `clear` runs right after the RPC answered: the caller leaves exactly there.
            val leaving =
                object : CompleteSnapshotStoring by FakeCompleteSnapshotStore() {
                    override fun clear(momentId: String) {
                        caller.cancel()
                    }
                }
            val service = service(leaving)
            caller = launch { service.deleteMoment("moment-1") }
            // The client answers on its own threads, so wait for the job rather than for the test scheduler.
            caller.join()

            assertTrue(caller.isCancelled)
            assertEquals(1, storageDeletes().size)
        }
}
