package app.pbbls.android.core.data

import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton

/** How the Path lays a week out (iOS `PathLayout`). [raw] is what is stored: never rename it. */
enum class PathLayout(
    val raw: String,
) {
    RAIL("rail"),
    OPEN("open"),
}

/** The open Path's day label material (iOS `DayTagStyle`). [raw] is what is stored: never rename it. */
enum class DayTagStyle(
    val raw: String,
) {
    EMBOSSED("embossed"),
    TYPED("typed"),
    CORNERS("corners"),
    MASKING("masking"),
}

/**
 * The Path's two settings, kept on this device (iOS `PathLayout` and `DayTagStyle` storage): the
 * layout, with or without the rail, and the material of each day's label on the open layout.
 * Written by Settings (`features/profile`) and read by the Path (`features/path`), so it lives in
 * `core/data`. On [SettingsStore], so each read is Compose state and follows a change at once. An
 * unknown or absent stored value reads as the default.
 */
@Singleton
class PathPreferences
    @Inject
    constructor(
        private val settings: SettingsStore,
    ) {
        /** Open by default (iOS `PathLayout.fallback`). */
        val layout: PathLayout
            get() = PathLayout.entries.firstOrNull { it.raw == settings[LAYOUT] } ?: PathLayout.OPEN

        /** Embossed by default. */
        val dayTagStyle: DayTagStyle
            get() = DayTagStyle.entries.firstOrNull { it.raw == settings[DAY_TAG_STYLE] } ?: DayTagStyle.EMBOSSED

        fun setLayout(value: PathLayout) = settings.set(LAYOUT, value.raw)

        fun setDayTagStyle(value: DayTagStyle) = settings.set(DAY_TAG_STYLE, value.raw)

        companion object {
            /** iOS's keys, so the two surfaces read alike. */
            val LAYOUT = stringPreferencesKey("path.layout")
            val DAY_TAG_STYLE = stringPreferencesKey("path.dayTag.style")
        }
    }
