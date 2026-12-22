package app.pbbls.android.features.path.spine.daytag

import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.features.path.spine.logic.DayDates
import java.text.BreakIterator
import java.time.LocalDate
import java.util.Locale

/** The words a day's tag carries (iOS `DayTagStyle.words`). They are printed on a material, never resources. */
internal object DayTagWords {
    /**
     * The locale's weekday and day of the month ("lundi 14"), set as the material writes it: capitals on the tape, a
     * capital first letter on the typed strip and the card, as the locale writes it on the masking tape.
     */
    fun words(
        style: DayTagStyle,
        date: LocalDate,
        locale: Locale,
    ): String {
        val text = DayDates.weekdayDay(date, locale)
        return when (style) {
            DayTagStyle.EMBOSSED -> text.uppercase(locale)
            DayTagStyle.TYPED, DayTagStyle.CORNERS -> capitalizedFirst(text, locale)
            DayTagStyle.MASKING -> text
        }
    }

    /** [text] with its first letter in capitals and the rest as it is. */
    fun capitalizedFirst(
        text: String,
        locale: Locale,
    ): String {
        val first = letters(text).firstOrNull() ?: return text
        return first.uppercase(locale) + text.substring(first.length)
    }

    /** [text] one grapheme at a time, as iOS's `Character`: a tag that sets its letters apart never cuts one in two. */
    fun letters(text: String): List<String> {
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        return generateSequence(breaks.first()) { breaks.next().takeIf { it != BreakIterator.DONE } }
            .zipWithNext { start, end -> text.substring(start, end) }
            .toList()
    }
}
