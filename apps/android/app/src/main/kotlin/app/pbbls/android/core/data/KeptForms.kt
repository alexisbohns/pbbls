package app.pbbls.android.core.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "kept-forms"
private const val PREFS_NAME = "pebbles_prefs"
private const val KEY = "keptForms"
private const val CAP = 8

/**
 * The last forms whose moment is kept, by an id of their own. A form's saved state is copied by the system when the
 * app stops: a save answered after that copy is not in it, so a form that comes back asks here whether it is finished.
 * Random ids only, nothing of the moment.
 */
@Singleton
class KeptForms internal constructor(
    private val prefs: SharedPreferences,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    fun isKept(formId: String): Boolean = formId in ids()

    /** On the disk before this returns: the process may die at the next network call. */
    fun note(formId: String) {
        val last = (ids() + formId).distinct().takeLast(CAP)

        // Not the ktx `edit(commit = true)`, which drops the answer.
        @SuppressLint("UseKtx")
        val isOnDisk = prefs.edit().putString(KEY, Json.encodeToString(serializer, last)).commit()
        if (!isOnDisk) Log.e(TAG, "a kept form could not be noted: after a kill it would come back as a draft")
    }

    private fun ids(): List<String> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            Json.decodeFromString(serializer, raw)
        } catch (e: IllegalArgumentException) {
            logFailure(TAG, "discarding unreadable kept forms", e, Log.WARN)
            emptyList()
        }
    }

    private companion object {
        val serializer = ListSerializer(String.serializer())
    }
}
