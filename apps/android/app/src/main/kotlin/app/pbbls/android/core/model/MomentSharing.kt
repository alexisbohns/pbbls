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

    /** The levels at which someone else can see a photo: all but Only you. */
    val canCarryPhoto: Boolean get() = this != SECRET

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
    /** Never true at `secret`. */
    val photosShared: Boolean,
) {
    val isShared: Boolean get() = level != MomentAudience.SECRET

    /** Nobody sees the moment who would not under [other]: the people are compared one by one, never counted. */
    fun reachesNoMoreThan(other: MomentSharing): Boolean =
        when (level) {
            MomentAudience.SECRET -> true
            MomentAudience.PEOPLE ->
                other.level == MomentAudience.PUBLIC ||
                    other.level == MomentAudience.CONNECTIONS ||
                    other.connectionIds.containsAll(connectionIds)
            MomentAudience.CONNECTIONS -> other.level == MomentAudience.CONNECTIONS || other.level == MomentAudience.PUBLIC
            MomentAudience.PUBLIC -> other.level == MomentAudience.PUBLIC
        }

    companion object {
        val ONLY_ME = of(MomentAudience.SECRET)

        /** `people` with nobody left (their connections were removed) is read by nobody, so it is Only you here. */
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
