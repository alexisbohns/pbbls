package app.pbbls.android.features.path.voice

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import java.util.Locale

/** How a voice's time is written and spoken (ports iOS `VoiceTimeFormat`). */
object VoiceTimeFormat {
    /** `m:ss`, whole seconds rounded down: 42 000 is "0:42". */
    fun clock(ms: Int): String {
        val total = ms.coerceAtLeast(0) / 1_000
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }

    /** A voice's length in whole seconds as the machine counts it: to the nearest, and never none. */
    fun nearestSeconds(ms: Int): Int = ((ms + 500) / 1_000).coerceAtLeast(1)

    /** The time in words, for TalkBack: "42 seconds", "1 minute, 5 seconds". The platform owns the plurals. */
    fun spoken(
        ms: Int,
        locale: Locale,
    ): String {
        val total = ms.coerceAtLeast(0) / 1_000
        val measures =
            buildList {
                if (total >= 60) add(Measure(total / 60, MeasureUnit.MINUTE))
                if (total % 60 > 0 || total == 0) add(Measure(total % 60, MeasureUnit.SECOND))
            }
        return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(*measures.toTypedArray())
    }
}
