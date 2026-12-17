package app.pbbls.android.core.data.voice

import app.pbbls.android.di.IoDispatcher
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Downloads a stored voice. */
interface VoiceFetching {
    /**
     * Writes what [url] answers into [into]. Throws otherwise, and may then leave a partial file. [url] is signed: it
     * opens the recording to whoever reads it, and an exception's message can carry it, so neither is ever logged.
     */
    suspend fun fetch(
        url: String,
        into: File,
    )
}

/**
 * [VoiceFetching] on the Ktor client and engine supabase-kt runs on, without the session headers: the URL's
 * signature is the whole authorisation. A voice is at most a megabyte, so it goes through memory.
 */
@Singleton
class VoiceFetcher(
    private val io: CoroutineDispatcher,
    makeEngine: () -> HttpClientEngine,
) : VoiceFetching {
    @Inject
    constructor(
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(io, { OkHttp.create() })

    private val client by lazy {
        HttpClient(makeEngine()) {
            install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS }
        }
    }

    override suspend fun fetch(
        url: String,
        into: File,
    ) {
        withContext(io) {
            val response = client.get(url)
            if (!response.status.isSuccess()) throw IOException("the voice answered ${response.status.value}")
            into.writeBytes(response.readRawBytes())
        }
    }

    private companion object {
        const val TIMEOUT_MS = 60_000L
    }
}
