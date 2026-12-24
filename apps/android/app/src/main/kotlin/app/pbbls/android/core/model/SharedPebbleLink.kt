package app.pbbls.android.core.model

/**
 * The share-by-link URL of a public moment (M51), by its pebble's id or its own. Canonical host (invite-link
 * convention, see ConnectionsService's INVITE_HOST); the uuid is the
 * capability, lowercased to match how the web app prints ids.
 */
object SharedPebbleLink {
    fun url(id: String): String = "https://www.pbbls.app/p/${id.lowercase()}"
}
