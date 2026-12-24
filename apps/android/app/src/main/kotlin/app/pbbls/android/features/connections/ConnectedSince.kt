package app.pbbls.android.features.connections

import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** How long ago, in the largest unit that has passed whole. Pure; JVM-tested. */
internal data class Ago(
    val count: Int,
    val unit: ChronoUnit,
)

internal fun agoBetween(
    then: LocalDate,
    today: LocalDate,
): Ago {
    val unit =
        listOf(ChronoUnit.YEARS, ChronoUnit.MONTHS, ChronoUnit.WEEKS)
            .firstOrNull { it.between(then, today) >= 1 }
            ?: ChronoUnit.DAYS
    return Ago(unit.between(then, today).toInt().coerceAtLeast(0), unit)
}

/** "today", "yesterday", "3 weeks ago"; null when [connectedAt] is unreadable. */
internal fun connectedSince(
    connectedAt: String,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale,
): String? {
    val then = runCatching { OffsetDateTime.parse(connectedAt).atZoneSameInstant(zone).toLocalDate() }.getOrNull() ?: return null
    val ago = agoBetween(then, today)
    val format = RelativeDateTimeFormatter.getInstance(locale)
    if (ago.unit == ChronoUnit.DAYS && ago.count == 0) return format.format(Direction.THIS, AbsoluteUnit.DAY)
    if (ago.unit == ChronoUnit.DAYS && ago.count == 1) return format.format(Direction.LAST, AbsoluteUnit.DAY)
    val unit =
        when (ago.unit) {
            ChronoUnit.YEARS -> RelativeUnit.YEARS
            ChronoUnit.MONTHS -> RelativeUnit.MONTHS
            ChronoUnit.WEEKS -> RelativeUnit.WEEKS
            else -> RelativeUnit.DAYS
        }
    return format.format(ago.count.toDouble(), Direction.LAST, unit)
}
