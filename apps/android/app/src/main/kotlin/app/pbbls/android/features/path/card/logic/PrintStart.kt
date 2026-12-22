package app.pbbls.android.features.path.card.logic

import androidx.compose.ui.geometry.Rect

/**
 * How a completion's print starts (iOS `PrintStart`): the mark lands on the bare page's
 * object, so the print plays only with the whole object on screen. An object on screen is
 * printed on where it stands; one cut by the view's edge or off it is scrolled into view
 * first; one taller than the view, or one not measured yet, crossfades, as Reduce Motion
 * does.
 */
internal enum class PrintStart {
    PRINT,
    SCROLL_THEN_PRINT,
    CROSSFADE,
    ;

    companion object {
        /** How far the object may run past the view and still count as whole: layout rounding. */
        private const val SLOP = 1f

        /** Over the bare object's rect and the viewport's, in one space. */
        fun decide(
            place: Rect?,
            viewport: Rect?,
            reduceMotion: Boolean,
        ): PrintStart {
            if (reduceMotion || place == null || viewport == null) return CROSSFADE
            if (place.height > viewport.height + SLOP) return CROSSFADE
            val whole = place.top >= viewport.top - SLOP && place.bottom <= viewport.bottom + SLOP
            return if (whole) PRINT else SCROLL_THEN_PRINT
        }

        /** A recreation that finds [printingFor] set for this moment lands at rest rather than replaying the print. */
        fun cutsShort(
            printingFor: String?,
            momentId: String,
            hasPebble: Boolean,
        ): Boolean = hasPebble && printingFor == momentId
    }
}
