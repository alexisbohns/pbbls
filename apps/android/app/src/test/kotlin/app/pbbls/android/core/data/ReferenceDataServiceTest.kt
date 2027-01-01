package app.pbbls.android.core.data

import app.pbbls.android.testing.testSession
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** The real [ReferenceDataService] over a [MockEngine]: one load at a time, and none that ends with nothing said. */
class ReferenceDataServiceTest {
    /** How many times the domains were asked for: once a load. */
    private val loads = AtomicInteger()

    /** Parks every answer until completed. */
    private var gate: CompletableDeferred<Unit>? = null
    private var arrived = CompletableDeferred<Unit>()

    /** What a load meets instead of its lists. */
    private var trouble: ((Int) -> Throwable?) = { null }

    private lateinit var signIn: suspend (String) -> Unit

    @OptIn(SupabaseInternal::class)
    private fun TestScope.service(): ReferenceDataService {
        val client =
            createSupabaseClient(supabaseUrl = "https://fake.supabase.test", supabaseKey = "not-a-real-key") {
                httpEngine =
                    MockEngine { request ->
                        val isDomains = request.url.encodedPath.endsWith("v_domains_with_glyph")
                        val load = if (isDomains) loads.incrementAndGet() else loads.get()
                        arrived.complete(Unit)
                        gate?.await()
                        if (isDomains) trouble(load)?.let { throw it }
                        val body = if (isDomains) """[{"id":"d-$load","slug":"work","name":"Work","label":""}]""" else "[]"
                        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    }
                install(Auth) {
                    sessionManager = MemorySessionManager()
                    codeVerifierCache = MemoryCodeVerifierCache()
                    autoLoadFromStorage = false
                    autoSetupPlatform = false
                }
                install(Postgrest)
            }
        val supabase = SupabaseService(client, backgroundScope)
        backgroundScope.launch { supabase.start() }
        signIn = { user ->
            client.auth.importSession(testSession(user), autoRefresh = false)
            // Real time: the status travels through the client's own coroutines.
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { while (supabase.session?.user?.id != user) delay(5) }
            }
        }
        return ReferenceDataService(supabase)
    }

    private fun ReferenceDataService.ids() = domains.map { it.id }

    @Test
    fun `what is missing is loaded once, and what is there is left alone`() =
        runTest {
            val service = service()
            service.loadIfMissing()
            service.loadIfMissing()
            assertEquals(listOf("d-1"), service.ids())
            assertEquals(1, loads.get())
        }

    @Test
    fun `a page that opens during a load waits for it and asks for nothing more`() =
        runTest {
            val service = service()
            gate = CompletableDeferred()
            val launched = launch { service.load() }
            arrived.await()
            val pages = List(2) { launch { service.loadIfMissing() } }
            val again = launch { service.load() }
            testScheduler.runCurrent()
            gate?.complete(Unit)
            (pages + launched + again).forEach { it.join() }
            assertTrue(service.hasLoaded)
            assertEquals(1, loads.get())
        }

    /** Another account's load: the one it replaces is cancelled, and may not have let go yet. */
    @Test
    fun `a load that follows a cancelled one is not lost`() =
        runTest {
            val service = service()
            service.load()
            gate = CompletableDeferred()
            arrived = CompletableDeferred()
            val cancelled = launch { service.load() }
            arrived.await()
            val next = launch { service.load() }
            testScheduler.runCurrent()
            cancelled.cancelAndJoin()
            gate?.complete(Unit)
            next.join()
            assertEquals(listOf("d-3"), service.ids())
        }

    /** Rethrown, it would end the launch's effect with nothing said, and nobody would load again. */
    @Test
    fun `a request the client cancelled by itself is a failure`() =
        runTest {
            trouble = { load -> if (load == 1) CancellationException("dropped") else null }
            val service = service()
            service.load()
            assertTrue(service.loadFailed)
            assertFalse(service.hasLoaded)
            service.loadIfMissing()
            assertTrue(service.hasLoaded)
            assertFalse(service.loadFailed)
        }

    @Test
    fun `its own cancellation travels, and the next one loads`() =
        runTest {
            val service = service()
            gate = CompletableDeferred()
            val load = launch { service.load() }
            arrived.await()
            load.cancelAndJoin()
            assertFalse(service.loadFailed)
            gate = null
            service.loadIfMissing()
            assertTrue(service.hasLoaded)
        }

    /** Its people and its collections are the account's own. */
    @Test
    fun `a load behind another account's is not skipped`() =
        runTest {
            val service = service()
            signIn("user-1")
            testScheduler.runCurrent()
            gate = CompletableDeferred()
            val first = launch { service.load() }
            arrived.await()
            signIn("user-2")
            testScheduler.runCurrent()
            val second = launch { service.load() }
            testScheduler.runCurrent()
            gate?.complete(Unit)
            first.join()
            second.join()
            assertEquals(listOf("d-2"), service.ids())
        }
}
