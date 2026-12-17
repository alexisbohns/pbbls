package app.pbbls.android.testing

import app.pbbls.android.core.data.voice.VoiceFetching
import kotlinx.coroutines.CompletableDeferred
import java.io.File

/** Downloads in memory: a stub file per request, with a failure or a wait to arm. */
class FakeVoiceFetcher : VoiceFetching {
    val urls = mutableListOf<String>()
    val files = mutableListOf<File>()

    /** One entry per request, oldest first: null succeeds, an exception is thrown. An empty queue succeeds. */
    val results = ArrayDeque<Throwable?>()

    /** Holds a request until completed. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun fetch(
        url: String,
        into: File,
    ) {
        urls += url
        files += into
        into.parentFile?.mkdirs()
        into.writeText("partial")
        gate?.await()
        results.removeFirstOrNull()?.let { throw it }
        into.writeText("stub")
    }
}
