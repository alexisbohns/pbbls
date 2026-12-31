package app.pbbls.android.core.data

import android.util.Log
import io.github.jan.supabase.SupabaseClientBuilder
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Logs a failed request, or a stored text that does not read, without the throwable. supabase-kt puts the whole URL of a
 * request in its exceptions, and a read filters by name and by user id; a decoding error quotes what it was reading. So
 * what a person wrote would be in logcat, release builds included. [what] is a constant or holds ids alone, never one of
 * an account.
 */
fun logFailure(
    tag: String,
    what: String,
    failure: Throwable,
    priority: Int = Log.ERROR,
) {
    Log.println(priority, tag, "$what: ${failure.forLog()}")
}

/** Its class and its causes', the server's status and state, and the [DataError]: enough to tell a failure from another. */
internal fun Throwable.forLog(): String {
    val classes = generateSequence(this) { it.cause }.take(MAX_CAUSES).joinToString(" < ") { it.javaClass.simpleName }
    val answer =
        when (this) {
            is PostgrestRestException -> " $statusCode/$code"
            is RestException -> " $statusCode"
            else -> ""
        }
    return "$classes$answer (${kind()})"
}

private fun Throwable.kind(): String {
    if (this is CancellationException) return "cancelled"
    return when (val error = if (this is SaveUnchecked) why else toDataError()) {
        // Anything the server says at 4xx is a `Conflict`: only a condition raised by name is known to quote nothing.
        is DataError.Conflict -> error.code.takeIf(CONDITION::matches) ?: "Conflict"
        // Its own words would be the cause's.
        is DataError.Unknown -> "Unknown"
        else -> error.toString()
    }
}

/** `raise exception 'moment_empty'`. */
private val CONDITION = Regex("[a-z]+(_[a-z]+)+")

private const val MAX_CAUSES = 4

/** The library's own logger quotes the answers it cannot read, from `INFO` down: a gateway's page may hold the URL. */
fun SupabaseClientBuilder.logNoAnswers() {
    defaultLogLevel = LogLevel.WARNING
}
