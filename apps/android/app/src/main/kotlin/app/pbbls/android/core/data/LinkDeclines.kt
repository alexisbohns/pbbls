package app.pbbls.android.core.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The "No" to "Is Inès also your connection?" (F16), one per person and connection. */
interface LinkDeclining {
    fun isDeclined(
        ownerId: String,
        soulId: String,
        connectionId: String,
    ): Boolean

    fun decline(
        ownerId: String,
        soulId: String,
        connectionId: String,
    )

    /** Every account's, on sign-out. */
    fun clearAll()
}

/** On this phone, in the `pebbles_prefs` file, one entry per account. Ids only, never names. */
@Singleton
class LinkDeclines
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : LinkDeclining {
        override fun isDeclined(
            ownerId: String,
            soulId: String,
            connectionId: String,
        ): Boolean = pair(soulId, connectionId) in pairs(ownerId)

        override fun decline(
            ownerId: String,
            soulId: String,
            connectionId: String,
        ) {
            val pairs = pairs(ownerId) + pair(soulId, connectionId)
            prefs().edit { putStringSet(key(ownerId), pairs) }
        }

        override fun clearAll() {
            val prefs = prefs()
            val keys = prefs.all.keys.filter { it.startsWith(PREFIX) }
            prefs.edit { keys.forEach { remove(it) } }
        }

        private fun pairs(ownerId: String): Set<String> =
            try {
                prefs().getStringSet(key(ownerId), null).orEmpty()
            } catch (e: ClassCastException) {
                Log.w(TAG, "nothing declined: the entry is unreadable", e)
                emptySet()
            }

        private fun prefs() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        private companion object {
            const val TAG = "link-declines"
            const val PREFS_NAME = "pebbles_prefs"
            const val PREFIX = "linkDeclines."

            fun key(ownerId: String) = PREFIX + ownerId.lowercase()

            fun pair(
                soulId: String,
                connectionId: String,
            ) = "$soulId:$connectionId".lowercase()
        }
    }
