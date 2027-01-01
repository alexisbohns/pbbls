package app.pbbls.android.testing

import android.content.SharedPreferences

/** Minimal SharedPreferences for booleans and strings. */
internal class InMemoryPrefs : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()

    /** Writes on the disk before they returned, and the others, which a kill right after loses. */
    var commits = 0
        private set
    var applies = 0
        private set

    /** The disk is full: `commit` says so. */
    var commitsFail = false

    override fun getBoolean(
        key: String?,
        defValue: Boolean,
    ) = values[key] as? Boolean ?: defValue

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()

            override fun putBoolean(
                key: String?,
                value: Boolean,
            ) = apply { pending[key!!] = value }

            private val removed = mutableSetOf<String>()

            override fun apply() {
                applies += 1
                write()
            }

            private fun write() {
                removed.forEach { values.remove(it) }
                values.putAll(pending)
            }

            override fun commit(): Boolean {
                commits += 1
                write()
                return !commitsFail
            }

            override fun putString(
                key: String?,
                value: String?,
            ) = apply { pending[key!!] = value }

            override fun putStringSet(
                key: String?,
                values: MutableSet<String>?,
            ) = this

            override fun putInt(
                key: String?,
                value: Int,
            ) = this

            override fun putLong(
                key: String?,
                value: Long,
            ) = this

            override fun putFloat(
                key: String?,
                value: Float,
            ) = this

            override fun remove(key: String?) = apply { removed += key!! }

            override fun clear() = this
        }

    override fun getAll(): MutableMap<String, *> = values

    override fun getString(
        key: String?,
        defValue: String?,
    ) = values[key] as? String ?: defValue

    override fun getStringSet(
        key: String?,
        defValues: MutableSet<String>?,
    ) = defValues

    override fun getInt(
        key: String?,
        defValue: Int,
    ) = defValue

    override fun getLong(
        key: String?,
        defValue: Long,
    ) = defValue

    override fun getFloat(
        key: String?,
        defValue: Float,
    ) = defValue

    override fun contains(key: String?) = values.containsKey(key)

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
}
