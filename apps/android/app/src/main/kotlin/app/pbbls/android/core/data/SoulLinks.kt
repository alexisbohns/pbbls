package app.pbbls.android.core.data

import androidx.annotation.StringRes
import app.pbbls.android.R
import app.pbbls.android.core.model.SoulLink
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.Normalizer
import java.util.Locale

/** "Is Inès also your connection?" (F16). */
data class LinkQuestion(
    val soulId: String,
    val name: String,
    val connection: Connection,
)

/** The connection this person is; one missing from [connections] is no link any more. */
fun List<SoulLink>.connectionOf(
    soulId: String,
    connections: List<Connection>,
): Connection? {
    val id = firstOrNull { it.id == soulId }?.connectionId ?: return null
    return connections.firstOrNull { it.connectionId == id }
}

/** The other person [connectionId] is already, or null. */
fun List<SoulLink>.otherOn(
    connectionId: String,
    soulId: String,
): SoulLink? = firstOrNull { it.connectionId == connectionId && it.id != soulId }

/**
 * The connection this name is, by its full name or its first word. Null when two could be, rather than the wrong one, or
 * when it is already taken.
 */
fun List<SoulLink>.matching(
    name: String,
    connections: List<Connection>,
): Connection? {
    val wanted = nameKey(name)
    if (wanted.isEmpty()) return null
    val candidates =
        connections.filter { connection ->
            val full = nameKey(connection.peer.displayName.orEmpty())
            full == wanted || full.substringBefore(' ') == wanted
        }
    // Counted before the taken ones are left out: the other Léa is not a better guess.
    val only = candidates.singleOrNull() ?: return null
    return only.takeIf { none { link -> link.connectionId == only.connectionId } }
}

/**
 * Whom to ask about while noting who was there: picked since the choice started, the latest first. [connections] is null
 * while they are not known, and then nothing is asked.
 */
fun linkQuestion(
    before: List<String>,
    staged: List<String>,
    links: List<SoulLink>,
    connections: List<Connection>?,
    isDeclined: (soulId: String, connectionId: String) -> Boolean,
): LinkQuestion? {
    if (connections == null) return null
    return staged.asReversed().firstNotNullOfOrNull { id ->
        val soul = links.firstOrNull { it.id == id }
        if (soul == null || id in before || links.connectionOf(id, connections) != null) return@firstNotNullOfOrNull null
        links
            .matching(soul.name, connections)
            ?.takeUnless { isDeclined(id, it.connectionId) }
            ?.let { LinkQuestion(id, soul.name, it) }
    }
}

/**
 * The arguments of `link_soul`. The server has no default for `p_connection_id`, so unlinking sends an explicit null: a
 * missing key is an unknown function.
 */
internal fun linkSoulParams(
    soulId: String,
    connectionId: String?,
): JsonObject =
    buildJsonObject {
        put("p_soul_id", soulId.lowercase())
        put("p_connection_id", connectionId?.lowercase())
    }

/** The refusals of `link_soul` that say the lists on screen are out of date. */
enum class SoulLinkRefusal(
    private val condition: String,
) {
    ALREADY_LINKED("connection_already_linked"),
    CONNECTION_GONE("connection_not_found"),
    ;

    companion object {
        fun of(failure: Throwable): SoulLinkRefusal? =
            (failure as? PostgrestRestException)?.let { refusal -> entries.firstOrNull { it.condition == refusal.error } }
    }
}

private val accents = Regex("\\p{Mn}+")
private val blanks = Regex("\\s+")

/** Trimmed, inner spaces collapsed, without accents or case. */
private fun nameKey(name: String): String =
    Normalizer
        .normalize(name, Normalizer.Form.NFD)
        .replace(accents, "")
        .trim()
        .replace(blanks, " ")
        .lowercase(Locale.ROOT)

/** Why a link was not written, or not undone ([fallback]). */
@StringRes
fun soulLinkErrorMessage(
    failure: Throwable,
    @StringRes fallback: Int,
): Int =
    when (SoulLinkRefusal.of(failure)) {
        SoulLinkRefusal.ALREADY_LINKED -> R.string.soul_link_error_taken
        SoulLinkRefusal.CONNECTION_GONE -> R.string.soul_link_error_gone
        null -> if (failure.toDataError() == DataError.Unauthorized) R.string.connections_error_session else fallback
    }
