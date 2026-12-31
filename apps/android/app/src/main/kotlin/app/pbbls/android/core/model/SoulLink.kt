package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A person of the journal and the connection they are, if any (F16). Private to the soul's owner. One soul per connection,
 * and one connection per soul.
 */
@Serializable
data class SoulLink(
    val id: String,
    val name: String,
    @SerialName("connection_id") val connectionId: String? = null,
)
