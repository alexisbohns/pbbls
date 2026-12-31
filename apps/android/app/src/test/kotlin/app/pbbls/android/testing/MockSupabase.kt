package app.pbbls.android.testing

import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.core.data.logWithoutWords
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import java.util.Collections

/** The real supabase-kt client over a mock engine: every request is kept in [requests] and answered by [answer]. */
class MockSupabase(
    var answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { json("[]") },
) {
    val requests: MutableList<HttpRequestData> = Collections.synchronizedList(mutableListOf())

    @OptIn(SupabaseInternal::class)
    val client: SupabaseClient =
        createSupabaseClient(supabaseUrl = "https://fake.supabase.test", supabaseKey = "not-a-real-key") {
            httpEngine =
                MockEngine { request ->
                    requests += request
                    answer(request)
                }
            logWithoutWords()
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

    fun service(scope: CoroutineScope) = SupabaseService(client, scope)

    suspend fun signIn(userId: String = "user-1") = client.auth.importSession(testSession(userId), autoRefresh = false)

    companion object {
        fun MockRequestHandleScope.json(
            body: String,
            status: HttpStatusCode = HttpStatusCode.OK,
        ): HttpResponseData = respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
    }
}
