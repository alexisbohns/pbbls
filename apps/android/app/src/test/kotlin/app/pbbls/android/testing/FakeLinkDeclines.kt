package app.pbbls.android.testing

import app.pbbls.android.core.data.LinkDeclining

class FakeLinkDeclines : LinkDeclining {
    /** `(ownerId, soulId, connectionId)` of every No that stands. */
    val declined = mutableSetOf<Triple<String, String, String>>()

    override fun isDeclined(
        ownerId: String,
        soulId: String,
        connectionId: String,
    ): Boolean = Triple(ownerId, soulId, connectionId) in declined

    override fun decline(
        ownerId: String,
        soulId: String,
        connectionId: String,
    ) {
        declined += Triple(ownerId, soulId, connectionId)
    }

    override fun clearAll() = declined.clear()
}
