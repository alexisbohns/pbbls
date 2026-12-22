package app.pbbls.android.features.path.spine.daytag

import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.features.path.objects.forms.SplitMix64
import java.time.LocalDate

/**
 * A day's marks, all from its date (iOS `DayTagMarks`): its tilt, each letter's small drift and ink, where the scissors
 * cut the tape's ends and how the masking tape tore. The same day looks the same on every visit and on both phones,
 * never random. Lengths are in the caller's unit.
 */
internal data class DayTagMarks(
    val seed: ULong,
) {
    /** The tag's tilt in degrees, in ±[range], never closer to straight than a fifth of it. */
    fun tilt(range: Double): Double {
        val random = random(0x7417uL)
        val magnitude = range * (0.2 + 0.8 * random.nextUnit())
        return if (random.nextUnit() < 0.5) -magnitude else magnitude
    }

    /** [count] offsets in ±[amplitude]: each letter's drift off the line. */
    fun drifts(
        count: Int,
        amplitude: Float,
        salt: ULong,
    ): List<Float> {
        val random = random(0xD21FuL xor salt)
        return List(count.coerceAtLeast(0)) { (amplitude * (2 * random.nextUnit() - 1)).toFloat() }
    }

    /** [count] ink strengths in [low]…1: how hard each key struck. */
    fun inks(
        count: Int,
        low: Double,
    ): List<Double> {
        val random = random(0x1A4CuL)
        return List(count.coerceAtLeast(0)) { low + (1 - low) * random.nextUnit() }
    }

    /** Where the scissors cut both ends, as insets from a straight end, up to [slant]. */
    fun cuts(slant: Float): TapeCuts {
        val random = random(0xC075uL)

        fun next() = (slant * random.nextUnit()).toFloat()
        // One corner of each end is the cut's start (0), the other runs back by up to the slant. The draws keep iOS's order.
        val leadingTop = random.nextUnit() < 0.5
        val trailingTop = random.nextUnit() < 0.5
        val lead = next()
        val trail = next()
        return TapeCuts(
            leadingTop = if (leadingTop) lead else 0f,
            leadingBottom = if (leadingTop) 0f else lead,
            trailingTop = if (trailingTop) trail else 0f,
            trailingBottom = if (trailingTop) 0f else trail,
        )
    }

    /** A torn end's profile: `teeth + 1` insets in 0…[depth], top to bottom, alternately shallower and deeper. */
    fun tear(
        teeth: Int,
        depth: Float,
        salt: ULong,
    ): List<Float> {
        val random = random(0x7EA2uL xor salt)
        return List(teeth.coerceAtLeast(1) + 1) { index ->
            val base = if (index % 2 == 0) 0.15 else 0.55
            (depth * (base + 0.45 * random.nextUnit())).toFloat()
        }
    }

    /** One generator per use, so adding a mark never moves another. */
    private fun random(salt: ULong) = SplitMix64(seed xor salt)

    companion object {
        /** The marks of a calendar day: the caller resolves the zone. */
        fun of(date: LocalDate): DayTagMarks {
            val key = "${date.year}-${date.monthValue}-${date.dayOfMonth}"
            val high = UuidHash.fnv1a(key).toULong()
            val low = UuidHash.fnv1a(key.reversed()).toULong()
            return DayTagMarks(high shl 32 or low)
        }
    }
}

/** How far each corner of a cut tape's ends runs back from a straight end. */
internal data class TapeCuts(
    val leadingTop: Float,
    val leadingBottom: Float,
    val trailingTop: Float,
    val trailingBottom: Float,
) {
    companion object {
        val STRAIGHT = TapeCuts(0f, 0f, 0f, 0f)
    }
}
