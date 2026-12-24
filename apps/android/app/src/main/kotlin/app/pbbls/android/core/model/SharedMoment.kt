package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.OffsetDateTime

/**
 * One item of `list_shared_moments` (#1849, mirrors iOS `SharedMoment`): a moment a connection lets the
 * caller see. The projection never holds what the moment meant to them (emotion, valence, glyph), nor who
 * else it is shared with.
 */
@Serializable
data class SharedMoment(
    val id: String,
    val name: String? = null,
    val description: String? = null,
    @SerialName("happened_at")
    @Serializable(with = WholeSecondTimestampSerializer::class)
    val happenedAt: OffsetDateTime,
    /** `you`, `connections` or `public`; raw, so a level added later still decodes. */
    @SerialName("shared_as")
    val sharedAs: String? = null,
    val photos: List<SharedPhoto> = emptyList(),
) {
    /** The owner picked the caller by name. */
    val isSharedWithYou: Boolean get() = sharedAs == "you"
}

/** A photo names its author on its own, so one added by someone else than the owner draws without an app update. */
@Serializable
data class SharedPhoto(
    val id: String,
    /** Storage prefix `{author}/{snap}`; append `/thumb.jpg`. */
    @SerialName("storage_path")
    val storagePath: String,
    val author: SharedPhotoAuthor? = null,
) {
    /** Who to credit under the photo: nobody when it is the moment's [owner], whose page this is. */
    fun credit(owner: String?): String? = author?.displayName?.takeIf { it.isNotEmpty() && it != owner }
}

@Serializable
data class SharedPhotoAuthor(
    @SerialName("display_name")
    val displayName: String? = null,
)

/**
 * One page of a connection's moments. An item this build cannot read is dropped, and the page still counts
 * as full: it filled a place in it.
 */
data class SharedMomentsPage(
    val moments: List<SharedMoment>,
    val hasMore: Boolean,
) {
    companion object {
        const val SIZE = 30

        private val json =
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = true
            }

        /** [onDropped] is told of each unreadable item, for the log. */
        fun decode(
            items: JsonArray,
            onDropped: (Throwable) -> Unit = {},
        ): SharedMomentsPage =
            SharedMomentsPage(
                moments =
                    items.mapNotNull { item ->
                        runCatching { json.decodeFromJsonElement<SharedMoment>(item) }.onFailure(onDropped).getOrNull()
                    },
                hasMore = items.size == SIZE,
            )
    }
}
