package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.connectionOf
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SoulLink

/** "Show this moment to Tom too?" (F15), for one person just noted. They are named as their connection is: they would see it. */
data class ShowProposal(
    val soulId: String,
    val connection: Connection,
)

/** What a tap on Show does, from the moment and the connections as they are then. */
sealed interface ShowAnswer {
    data class Share(
        val sharing: MomentSharing,
    ) : ShowAnswer

    /** The photo is theirs to decide about first: the sharing sheet opens with [connection] picked. */
    data class Sheet(
        val connection: Connection,
    ) : ShowAnswer

    data object Seen : ShowAnswer

    data object NotConnected : ShowAnswer
}

/**
 * For the people just [added], in the order of adding. [moment] as the page knows it: someone taken off since, or who sees
 * it already, is not asked about.
 */
fun showProposals(
    added: List<String>,
    links: List<SoulLink>,
    connections: List<Connection>,
    moment: MomentDetail,
): List<ShowProposal> {
    val noted = moment.people.map { it.id }.toSet()
    return added.filter { it in noted }.mapNotNull { soulId ->
        links
            .connectionOf(soulId, connections)
            ?.takeIf { moment.canShowTo(it.connectionId) }
            ?.let { ShowProposal(soulId, it) }
    }
}

/** Null on an audience this build does not know: it is never widened from a guess. */
fun acceptShow(
    moment: MomentDetail,
    connectionId: String,
    connections: List<Connection>,
): ShowAnswer? {
    val sharing = moment.sharing ?: return null
    // Anyone with the link, connected or not.
    if (sharing.level == MomentAudience.PUBLIC) return ShowAnswer.Seen
    val known = connections.map { it.connectionId }.toSet()
    val connection = connections.find { it.connectionId == connectionId } ?: return ShowAnswer.NotConnected
    if (sharing.level == MomentAudience.CONNECTIONS || connectionId in sharing.connectionIds) return ShowAnswer.Seen
    val mustAsk = sharing.level == MomentAudience.SECRET && moment.snaps.isNotEmpty()
    // The photo made private meanwhile, with nothing else to see: theirs to decide too.
    if (mustAsk || !moment.canShowTo(connectionId)) return ShowAnswer.Sheet(connection)
    // Someone removed since is left out: the server would refuse the whole choice.
    val ids = sharing.connectionIds.intersect(known) + connectionId
    return ShowAnswer.Share(MomentSharing.of(MomentAudience.PEOPLE, ids, sharing.photosShared))
}

/**
 * Whether they would see something they cannot see yet. A voice is never theirs to hear, and a photo kept private at the
 * last answer stays so.
 */
private fun MomentDetail.canShowTo(connectionId: String): Boolean {
    val now = sharing ?: return false
    val isAtMe = now.level == MomentAudience.SECRET
    if (!isAtMe && now.level != MomentAudience.PEOPLE || connectionId in now.connectionIds) return false
    return !name.isNullOrBlank() || hasWords || (snaps.isNotEmpty() && (isAtMe || now.photosShared))
}
