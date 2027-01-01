package app.pbbls.android.features.path.sharing

import android.content.res.Resources
import androidx.compose.runtime.Immutable
import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.model.MomentAudience

/** One face of the row that says who sees a moment, from closed to open (F7). Rules of `apps/web/lib/sharing/faces.ts`. */
sealed interface Face {
    /** Me, Connections or Public. */
    data class Level(
        val level: MomentAudience,
        val on: Boolean,
    ) : Face

    data class Person(
        val id: String,
        val on: Boolean,
    ) : Face

    /** Three people or more, in the place of the suggestions. */
    data class Stack(
        val ids: List<String>,
        val more: Int,
    ) : Face

    data object Other : Face
}

/** Who the moment is for, as tapped. [connectionIds] are in the order tapped, and count at `people` only. */
@Immutable
data class Pick(
    val level: MomentAudience,
    val connectionIds: List<String>,
) {
    /** The people it names: nobody at another level, whoever was picked before. */
    val people: List<String> get() = if (level == MomentAudience.PEOPLE) connectionIds else emptyList()

    /** `people` with nobody is read by nobody: Me. */
    val isMe: Boolean get() = level == MomentAudience.SECRET || (level == MomentAudience.PEOPLE && connectionIds.isEmpty())

    companion object {
        val ME = Pick(MomentAudience.SECRET, emptyList())
    }
}

/** Suggested people drawn on the row, and picked ones before they stack. */
private const val ROW_PEOPLE = 2

/** The people a stack draws in full; one more, and it draws [STACK_COUNTED] then the count. */
private const val STACK_FULL = 4
private const val STACK_COUNTED = 3

/** The people the folded line draws in full; one more, and it draws [ROW_PEOPLE] then the count. */
private const val FOLDED_FULL = 3

/** [connectionIds] is null while the connections are not known, or could not be read. */
fun facesFor(
    pick: Pick,
    connectionIds: List<String>?,
    suggested: List<String>,
): List<Face> {
    val picked = pick.people.filter { connectionIds == null || it in connectionIds }
    val people =
        if (picked.size > ROW_PEOPLE) {
            val shown = picked.take(if (picked.size > STACK_FULL) STACK_COUNTED else STACK_FULL)
            listOf(Face.Stack(shown, more = picked.size - shown.size))
        } else {
            personFaces(picked, suggested.filter { connectionIds != null && it in connectionIds }) + Face.Other
        }
    return buildList {
        add(
            Face.Level(
                MomentAudience.SECRET,
                on = pick.level == MomentAudience.SECRET || (pick.level == MomentAudience.PEOPLE && picked.isEmpty()),
            ),
        )
        addAll(people)
        // With no connection there is nothing to offer, unless it is the level in force.
        if (connectionIds == null || connectionIds.isNotEmpty() || pick.level == MomentAudience.CONNECTIONS) {
            add(Face.Level(MomentAudience.CONNECTIONS, on = pick.level == MomentAudience.CONNECTIONS))
        }
        add(Face.Level(MomentAudience.PUBLIC, on = pick.level == MomentAudience.PUBLIC))
    }
}

/**
 * One or two people. A picked one is always drawn; a suggested one keeps their place when picked, so the faces do not
 * swap under a finger.
 */
private fun personFaces(
    picked: List<String>,
    suggested: List<String>,
): List<Face.Person> {
    val top = suggested.take(ROW_PEOPLE)
    var room = ROW_PEOPLE - picked.size
    val kept = top.filter { it in picked || room-- > 0 }
    return (picked.filter { it !in top } + kept).map { Face.Person(it, on = it in picked) }
}

/** A tap on a person's face. From any other level it picks them alone. */
fun Pick.afterPersonTap(id: String): Pick {
    val next = if (id in people) people - id else people + id
    return if (next.isEmpty()) Pick.ME else Pick(MomentAudience.PEOPLE, next)
}

/** The people in the folded line over the keyboard (F11), then how many more. */
fun foldedFaces(pick: Pick): Pair<List<String>, Int> {
    val shown = pick.people.take(if (pick.people.size > FOLDED_FULL) ROW_PEOPLE else FOLDED_FULL)
    return shown to pick.people.size - shown.size
}

/** Who to suggest (F13): the server's order, or the newest connections when it could not say (null). */
fun orderSuggestions(
    server: List<String>?,
    connections: List<Connection>,
): List<String> {
    val ids = connections.map { it.connectionId }
    return server?.filter { it in ids } ?: ids
}

/**
 * A newer answer to whom to suggest, for a row already on screen: those [picked] keep their place in it, and the best
 * guess takes the first one left.
 */
internal fun suggestAgain(
    shown: List<String>,
    next: List<String>,
    picked: List<String>,
): List<String> {
    val held = personFaces(picked, shown).withIndex().filter { it.value.on }
    val order = next.filter { id -> held.none { it.value.id == id } }.toMutableList()
    held.forEach { (place, face) -> order.add(place.coerceAtMost(order.size), face.id) }
    return order
}

/**
 * The server's newer answer, to keep whole: it may come before the connections are read, and [orderSuggestions] leaves
 * out strangers when the row is drawn.
 */
internal fun serverAnswerAgain(
    shown: List<String>?,
    server: List<String>,
    connections: List<Connection>,
    picked: List<String>,
): List<String> {
    // Nobody is drawn yet: no one to keep in place.
    if (connections.isEmpty()) return server
    val row = suggestAgain(orderSuggestions(shown, connections), orderSuggestions(server, connections), picked)
    return row + server.filter { it !in row }
}

/** Names in the ids' order. Someone whose name is not known yet is left out, for [saveWords] to count. */
internal fun faceNames(
    ids: List<String>,
    connections: List<Connection>,
    unnamed: String,
): List<String> =
    ids.mapNotNull { id ->
        connections.firstOrNull { it.connectionId == id }?.let { peer ->
            peer.peer.displayName
                ?.trim()
                ?.ifEmpty { null } ?: unnamed
        }
    }

/** The names printed under a stack. */
internal fun stackLabel(
    names: List<String>,
    more: Int,
): String = names.joinToString(", ") + if (more > 0) " +$more" else ""

/** What is printed under the face. */
internal fun Face.label(
    resources: Resources,
    connections: List<Connection>,
): String {
    val someone = resources.getString(R.string.connections_unnamed_peer)

    fun nameOf(id: String) = faceNames(listOf(id), connections, someone).firstOrNull() ?: someone
    return when (this) {
        is Face.Level ->
            resources.getString(
                when (level) {
                    MomentAudience.SECRET -> R.string.sharing_face_me
                    MomentAudience.PEOPLE -> R.string.sharing_some_people
                    MomentAudience.CONNECTIONS -> R.string.sharing_face_connections
                    MomentAudience.PUBLIC -> R.string.sharing_face_public
                },
            )
        is Face.Person -> nameOf(id)
        is Face.Stack -> stackLabel(ids.map(::nameOf), more)
        Face.Other -> resources.getString(R.string.sharing_face_other)
    }
}
