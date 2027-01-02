package app.pbbls.android.core.data.cloth

import android.util.Log
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.common.runCatchingCancellable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "cloth"

/** Months whose places are remembered. */
private const val KEPT = 12

/**
 * Where a month's stones sit, asked of [ring], which is the one the sand is raked around. Twelve months are remembered,
 * the longest unasked going first. It holds no names: a sign-out leaves it alone.
 */
internal class ClothRings(
    private val computing: CoroutineDispatcher,
    private val ring: (List<RingPebble>) -> List<ClothSeat>,
) {
    /** Held while a month is worked out, so that a second ask for it waits and finds the answer. */
    private val one = Mutex()

    /** The longest unasked first. Under [one]. */
    private val answers = LinkedHashMap<List<RingPebble>, List<ClothSeat>>()

    /** One seat for each pebble, in the order asked. */
    suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat> {
        if (pebbles.isEmpty()) return emptyList()
        val month = pebbles.toList()
        return one.withLock {
            // Kept inside, so that a caller who left meanwhile does not take the answer with it.
            withContext(computing) {
                answers.remove(month)?.also { answers[month] = it } ?: work(month)
            }
        }
    }

    private fun work(month: List<RingPebble>): List<ClothSeat> =
        runCatchingCancellable { ring(month) }
            .onSuccess {
                answers[month] = it
                if (answers.size > KEPT) answers.remove(answers.keys.first())
            }.getOrElse {
                // Not kept: the next ask tries again.
                Log.e(TAG, "could not place a month's stones", it)
                seatsOnTheirDays(month)
            }
}

/**
 * Without the ring: each stone on its day, as wide as the ring would have it, but with no room made between neighbours.
 * The figures are `packages/cloth/src/ring.ts`'s.
 */
internal fun seatsOnTheirDays(pebbles: List<RingPebble>): List<ClothSeat> {
    val centre = ClothSand.MONTH_SIDE / 2
    val radius = 131.0
    val widths = pebbles.map { listOf(22.0, 32.0, 46.0)[(it.intensity - 1).coerceIn(0, 2)] }
    // A crowded month's stones are all smaller.
    val shrink = 0.87 * min(1.0, sqrt(2 * PI * radius * 1.35 / widths.sum()))
    return pebbles.zip(widths) { pebble, width ->
        // From the foot, clockwise, 32 places around.
        val angle = PI / 2 + pebble.day / 32.0 * 2 * PI
        ClothSeat(x = centre + radius * cos(angle), y = centre + radius * sin(angle), width = width * shrink)
    }
}
