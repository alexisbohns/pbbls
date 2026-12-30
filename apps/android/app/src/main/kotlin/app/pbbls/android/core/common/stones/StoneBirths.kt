package app.pbbls.android.core.common.stones

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/*
 * What a birth is made of, and its clock. A port of `packages/stones/src/reveal-birth.ts` and `reveals/which.ts`: the
 * tool cuts at one pace whatever the sign, and the film waits for it. What differs between two births is read from
 * `assets/stones/births.json`, which the package writes.
 */

/** A stone's birth. [id] names it in `births.json`. */
enum class StoneBirth(
    val id: String,
) {
    LONG_DAWN("long-dawn"),
    DAWN("dawn"),
    EMBER("ember"),
    BREATH("breath"),
    SHORT_DAWN("short-dawn"),
    SHORT_EMBER("short-ember"),
    SHORT_BREATH("short-breath"),
    SILENCE("silence"),
    BREAK("break"),
    QUARTZ_GROWING("quartz-growing"),
}

/** One stroke of the sign under the tool, seconds. */
data class StoneBirthStroke(
    /** From the first image. */
    val at: Double,
    val lasts: Double,
)

/** When everything happens, in seconds from the first image. */
class StoneBirthClock(
    val strokes: List<StoneBirthStroke>,
    /** The first touch of the tool, its last, the end. Without a sign the first two are one. */
    val begins: Double,
    val closes: Double,
    val ends: Double,
    /** Where something gives way. */
    val shocks: List<Double>,
    /** How far ahead and behind the tool the cut opens, as a share of the sign: the shaders' `uSoft`. */
    internal val soft: Double,
    /** The tool's speed over its pace, sampled evenly from [begins] to [closes]. */
    val pressure: List<Double>,
)

/** How a birth plays. */
class StoneBirthFilm(
    val birth: StoneBirth,
    val clock: StoneBirthClock,
    val feel: StoneBirthFeel,
)

/** One image of a birth. */
internal class StoneBirthInstant(
    /** The film's progress, 0 to 1. */
    val progress: Double,
    /** How much of the sign is cut. */
    val cut: Double,
    val lean: Pair<Float, Float>,
)

/** One stretch of a birth: the progress it reaches, and the seconds it takes. */
private typealias Steps = List<List<Double>>

@Serializable
internal class BirthCourse(
    val before: Steps,
    /** The progress the film spends while the tool works. */
    val cut: List<Double>,
    val after: Steps,
    /** Progress follows the tool itself. */
    val tied: Boolean = false,
    val shocks: List<Double> = emptyList(),
)

/** A birth, as `packages/stones/scripts/births-table.ts` writes it. */
@Serializable
internal class BirthRow(
    val course: BirthCourse,
    /** Its light shader is `<material>~<shader>`. */
    val shader: String,
    /** Its stone was hiding something: its bake has that name too. */
    val ownBake: Boolean,
    /** The progress from which it dissolves into the stone at rest; null when it ends on it. */
    val settleFrom: Double?,
    /** The light's lean, sampled evenly over the progress. */
    val lean: List<List<Double>>?,
    /** What the hand feels of it besides the tool. */
    val felt: List<Felt>,
)

/** The births, by [open]'s `births.json`. */
internal class StoneBirths(
    private val open: (String) -> InputStream,
) {
    private val json = Json { classDiscriminator = "kind" }

    private val rows by lazy {
        open("births.json").use { json.decodeFromString<Map<String, BirthRow>>(it.readBytes().decodeToString()) }
    }

    fun row(birth: StoneBirth): BirthRow = rows.getValue(birth.id)
}

/** Which birth a moment gets. */
internal fun birthFor(
    polarity: StonePolarity,
    size: StoneIntensity,
    emotions: List<StoneFamily>,
): StoneBirth {
    val material = materialFor(polarity, size, emotions)
    val angry = emotions.first() == StoneFamily.ANGER
    if (size == StoneIntensity.SMALL) {
        return when (polarity) {
            StonePolarity.NEUTRAL -> StoneBirth.SHORT_BREATH
            StonePolarity.LOWLIGHT -> if (angry) StoneBirth.SHORT_EMBER else StoneBirth.SILENCE
            StonePolarity.HIGHLIGHT -> StoneBirth.SHORT_DAWN
        }
    }
    return when {
        material == StoneMaterial.VEINED_PEBBLE -> StoneBirth.QUARTZ_GROWING
        material == StoneMaterial.MENDED_BASALT && !angry -> StoneBirth.BREAK
        material == StoneMaterial.STARRY_OPAL || material == StoneMaterial.NIGHT_OPAL -> StoneBirth.DAWN
        material == StoneMaterial.HOT_CRACK || (polarity == StonePolarity.LOWLIGHT && angry) -> StoneBirth.EMBER
        polarity == StonePolarity.HIGHLIGHT -> StoneBirth.LONG_DAWN
        else -> StoneBirth.BREATH
    }
}

/** Halves of the drawing the tool cuts in a second. */
private const val PACE = 2.6

/** The seconds a joint between two strokes costs, and how far it is felt, in halves. */
private const val EASE = 0.07
private const val NEAR = 0.2

/** The seconds a point takes to open, and the longest cut. */
private const val SOFT = 0.1
private const val LONGEST = 9.0

/** How many samples of the tool's pressure a clock holds. */
private const val SAMPLES = 200

private const val WITHOUT_A_SIGN = 0.02

/** Points a film that follows the tool is held to while it cuts. */
private const val TIES = 12

private class Cutting(
    val strokes: List<StoneBirthStroke>,
    val soft: Double,
    val pressure: List<Double>,
    val lasts: Double,
)

private fun secondsOf(steps: Steps) = steps.sumOf { (_, seconds) -> seconds }

private fun lengthOf(stroke: DoubleArray): Double {
    var length = 0.0
    for (i in 2 until stroke.size step 2) length += hypot(stroke[i] - stroke[i - 2], stroke[i + 1] - stroke[i - 1])
    return length
}

/** The tool on this sign: its strokes, the length of the cut and its pressure, all from the first touch. */
private fun toolOn(sign: StoneSign): Cutting {
    val joints = sign.strokes.runningFold(0.0) { at, stroke -> at + lengthOf(stroke) / sign.half }
    val long = maxOf(joints.last(), 0.01)
    // The cut opens a little before a point is reached and closes a little after, at both ends of the sign too.
    val lead = SOFT * PACE
    val way = long + 2 * lead
    val drag = EASE * PACE / (NEAR * sqrt(Math.PI))
    val steps = ceil(way / 0.02).toInt().coerceIn(200, 4000)
    // The time at every step of the way. A joint slows the tool, it never holds it.
    val times = DoubleArray(steps + 1)
    val slowness = DoubleArray(steps)
    var first = 0
    for (i in 0 until steps) {
        val at = way * (i + 0.5) / steps - lead
        while (first < joints.size && joints[first] < at - 4 * NEAR) first++
        var slow = 1.0
        var j = first
        while (j < joints.size && joints[j] < at + 4 * NEAR) {
            val far = (at - joints[j]) / NEAR
            slow += drag * StrictMath.exp(-(far * far))
            j++
        }
        slowness[i] = slow
        times[i + 1] = times[i] + slow * way / steps / PACE
    }
    // A sign that would never end is cut faster, all along.
    val shrink = minOf(1.0, LONGEST / times[steps])
    val lasts = times[steps] * shrink

    fun timeAt(joint: Double): Double {
        val share = (minOf(joint, long) + lead) / way * steps
        val step = minOf(steps - 1, floor(share).toInt())
        return (times[step] + (times[step + 1] - times[step]) * (share - step)) * shrink
    }
    var step = 0
    val pressure =
        List(SAMPLES) { i ->
            val time = lasts * i / (SAMPLES - 1) / shrink
            while (step < steps - 1 && times[step + 1] < time) step++
            1 / slowness[step]
        }
    val strokes = joints.zipWithNext { from, to -> StoneBirthStroke(timeAt(from), timeAt(to) - timeAt(from)) }
    return Cutting(strokes, lead / long, pressure, lasts)
}

/** When everything happens. Without a sign there is no cut, and the film goes from `before` to `after`. */
internal fun clockOf(
    course: BirthCourse,
    sign: StoneSign?,
): StoneBirthClock {
    val begins = secondsOf(course.before)
    val tool = sign?.let(::toolOn) ?: Cutting(emptyList(), WITHOUT_A_SIGN, emptyList(), 0.0)
    val closes = begins + tool.lasts

    fun clock(shocks: List<Double>) =
        StoneBirthClock(
            strokes = tool.strokes.map { it.copy(at = begins + it.at) },
            begins = begins,
            closes = closes,
            ends = closes + secondsOf(course.after),
            shocks = shocks,
            soft = tool.soft,
            pressure = tool.pressure,
        )
    val progress = progressOf(course, clock(emptyList()))
    return clock(course.shocks.map { whenAt(progress, clock(emptyList()).ends, it) })
}

/** When the film first reaches a progress. */
internal fun whenAt(
    course: BirthCourse,
    clock: StoneBirthClock,
): (Double) -> Double {
    val progress = progressOf(course, clock)
    return { whenAt(progress, clock.ends, it) }
}

/** The first moment the film has reached [wanted], within a millisecond. */
private fun whenAt(
    progress: (Double) -> Double,
    ends: Double,
    wanted: Double,
): Double {
    var low = 0.0
    var high = ends
    while (high - low > 0.001) {
        val middle = (low + high) / 2
        if (progress(middle) < wanted) low = middle else high = middle
    }
    return high
}

/** How much of the sign is cut [seconds] after the first touch: the tool's speed, added up. */
private fun cutOf(
    clock: StoneBirthClock,
    seconds: Double,
): Double {
    val lasts = clock.closes - clock.begins
    if (seconds <= 0) return 0.0
    if (seconds >= lasts) return 1.0
    val pressure = clock.pressure
    val at = seconds / lasts * (pressure.size - 1)
    var done = 0.0
    var whole = 0.0
    for (i in 0 until pressure.size - 1) {
        val part = (at - i).coerceIn(0.0, 1.0)
        done += part * (pressure[i] + (pressure[i + 1] - pressure[i]) * part / 2)
        whole += (pressure[i] + pressure[i + 1]) / 2
    }
    return minOf(1.0, done / whole)
}

private fun progressOf(
    course: BirthCourse,
    clock: StoneBirthClock,
): (Double) -> Double {
    val (from, to) = course.cut
    val points = mutableListOf(Pt(0.0, 0.0))

    fun follow(steps: Steps) = steps.forEach { (progress, seconds) -> points += Pt(points.last().x + seconds, progress) }
    follow(course.before)
    val lasts = clock.closes - clock.begins
    if (lasts > 0) {
        if (course.tied) {
            for (i in 1 until TIES) {
                val time = lasts * i / TIES
                points += Pt(clock.begins + time, from + (to - from) * cutOf(clock, time))
            }
        }
        points += Pt(clock.closes, to)
    }
    follow(course.after)
    return smooth(points)
}

/** A curve through points that only go up: no sudden change of speed, no step back. */
private fun smooth(points: List<Pt>): (Double) -> Double {
    val last = points.size - 1

    fun rise(i: Int) = (points[i + 1].y - points[i].y) / (points[i + 1].x - points[i].x)
    // Monotone cubic (Fritsch and Carlson): each slope is a mean of its neighbours', flat at both ends.
    val slopes =
        List(points.size) { i ->
            if (i == 0 || i == last || rise(i - 1) * rise(i) <= 0) {
                0.0
            } else {
                val h0 = points[i].x - points[i - 1].x
                val h1 = points[i + 1].x - points[i].x
                3 * (h0 + h1) / ((2 * h1 + h0) / rise(i - 1) + (h1 + 2 * h0) / rise(i))
            }
        }
    return { x ->
        when {
            x <= points[0].x -> points[0].y
            x >= points[last].x -> points[last].y
            else -> {
                val i = (0 until last).first { x <= points[it + 1].x }
                val h = points[i + 1].x - points[i].x
                val u = (x - points[i].x) / h
                val v = 1 - u
                points[i].y * v * v * (1 + 2 * u) + points[i + 1].y * u * u * (3 - 2 * u) +
                    h * u * v * (slopes[i] * v - slopes[i + 1] * u)
            }
        }
    }
}

/** The whole film: what to draw at any number of seconds from its first image. The last is the stone at rest. */
internal fun filmOf(
    row: BirthRow,
    clock: StoneBirthClock,
): (Double) -> StoneBirthInstant {
    val progress = progressOf(row.course, clock)
    return { seconds ->
        val at = if (seconds >= clock.ends) 1.0 else progress(seconds)
        val cut = if (seconds >= clock.ends) 1.0 else cutOf(clock, seconds - clock.begins)
        StoneBirthInstant(at, cut, leanAt(row, at))
    }
}

private fun leanAt(
    row: BirthRow,
    progress: Double,
): Pair<Float, Float> {
    val lean = row.lean ?: return 0f to 0f
    val at = progress.coerceIn(0.0, 1.0) * (lean.size - 1)
    val i = minOf(lean.size - 2, floor(at).toInt())

    fun along(axis: Int) = (lean[i][axis] + (lean[i + 1][axis] - lean[i][axis]) * (at - i)).toFloat()
    return along(0) to along(1)
}
