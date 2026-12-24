package app.pbbls.android.core.model

/** Who can read a moment (`moments.audience`, #1849). [PEOPLE] is the connections named in `moment_audience`. */
enum class MomentAudience(
    val wire: String,
) {
    SECRET("secret"),
    PEOPLE("people"),
    CONNECTIONS("connections"),
    PUBLIC("public"),
    ;

    /** The two levels at which a photo can be shown to someone else. */
    val canCarryPhoto: Boolean get() = this == PEOPLE || this == CONNECTIONS

    companion object {
        fun fromWire(value: String?): MomentAudience? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * A moment's sharing as its owner reads and sets it (iOS `MomentSharing`): the level, the named connections and
 * whether its photos follow. Written only by `set_moment_audience`. Built with [of], which keeps it consistent.
 */
@ConsistentCopyVisibility
data class MomentSharing private constructor(
    val level: MomentAudience,
    /** Empty at every level but `people`. */
    val connectionIds: Set<String>,
    /** Never true at `secret` or `public`. */
    val photosShared: Boolean,
) {
    val isShared: Boolean get() = level != MomentAudience.SECRET

    companion object {
        val ONLY_ME = of(MomentAudience.SECRET)

        /** `people` with nobody left (their connections were removed) is read by nobody, so it is Only me here. */
        fun of(
            level: MomentAudience,
            connectionIds: Set<String> = emptySet(),
            photosShared: Boolean = false,
        ): MomentSharing {
            val effective = if (level == MomentAudience.PEOPLE && connectionIds.isEmpty()) MomentAudience.SECRET else level
            return MomentSharing(
                level = effective,
                connectionIds = if (effective == MomentAudience.PEOPLE) connectionIds else emptySet(),
                photosShared = effective.canCarryPhoto && photosShared,
            )
        }
    }
}
