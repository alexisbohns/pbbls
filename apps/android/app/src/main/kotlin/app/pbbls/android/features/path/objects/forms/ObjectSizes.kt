package app.pbbls.android.features.path.objects.forms

import android.util.Log
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.spine.logic.CardSizes
import kotlin.math.max
import kotlin.math.min

/**
 * How a model that brings its own ground is sized by the hosts. The model gives
 * its aspect; the Path gives it a width by intensity, under the intensity's
 * height cap ([CardSizes.cap]); the opened page gives it the held card's width.
 * Port of iOS `ObjectSizes`. Today's card (`classic`) keeps [CardSizes].
 */
object ObjectSizes {
    private const val TAG = "objects"

    /** The photo ratios a model draws: a panorama or a screenshot is cropped to these. */
    const val RATIO_MIN = 0.5f
    const val RATIO_MAX = 2f

    /** No object is narrower than this on the Path (unless the column is). */
    const val MIN_PATH_WIDTH = 120f

    private const val SHARE_LOW = 0.84f
    private const val SHARE_MEDIUM = 0.92f

    private val badAspects = mutableSetOf<String>()

    /** The photo's ratio clamped to [RATIO_MIN]..[RATIO_MAX]; null, non-finite or not positive holds the pending square. */
    fun clampedRatio(ratio: Float?): Float {
        if (ratio == null || !ratio.isFinite() || ratio <= 0f) return CardSizes.PENDING_RATIO
        return ratio.coerceIn(RATIO_MIN, RATIO_MAX)
    }

    private fun share(intensity: Int): Float =
        when {
            intensity <= 1 -> SHARE_LOW
            intensity == 2 -> SHARE_MEDIUM
            else -> 1f
        }

    /**
     * The object's width on the Path: its intensity's share of the column,
     * narrowed so its height stays under the intensity's cap, and not under
     * [CardSizes.MIN_WIDTH] (or the column, if narrower), except where that
     * floor would pass the cap: the cap wins, down to [MIN_PATH_WIDTH] (the
     * aspect used is at least `MIN_PATH_WIDTH / cap`). An unusable aspect
     * (zero, negative, not finite) is a model's bug: logged once per [slug],
     * and drawn as the pending square.
     */
    fun pathWidth(
        aspect: Float,
        intensity: Int,
        column: Float,
        slug: String = "",
    ): Float {
        val cap = CardSizes.cap(intensity.coerceIn(1, 3))
        var usable = aspect
        if (!(aspect.isFinite() && aspect > 0f)) {
            if (firstBadAspect(slug)) Log.e(TAG, "pathWidth: $slug gave an unusable aspect $aspect, drawn square")
            usable = CardSizes.PENDING_RATIO
        }
        val capped = cap * max(usable, MIN_PATH_WIDTH / cap)
        val floored = max(min(share(intensity) * column, capped), min(CardSizes.MIN_WIDTH, column))
        return min(floored, capped)
    }

    /** True the first time [slug] gives an unusable aspect in this process. */
    fun firstBadAspect(slug: String): Boolean = synchronized(badAspects) { badAspects.add(slug) }

    /** The object's width on the opened page: the held card's. */
    fun openedWidth(available: Dp): Dp = CardLayout.cardWidth(available)
}

/**
 * The width the Path gives this model for [snapshot] in a column [column] dp wide: the card's own rule for `classic`
 * (the Spine sizes it with [CardSizes], not from an aspect), the intensity's share of the column for any other model.
 * The picker's options and the Path both size a model with it.
 */
fun MomentObject.pathWidth(
    snapshot: MomentObjectSnapshot,
    column: Float,
): Dp =
    if (spec.wearsCardShell) {
        CardSizes.size(snapshot.valence.intensity, snapshot.photoRatio, column).width.dp
    } else {
        ObjectSizes.pathWidth(aspect(snapshot), snapshot.intensity, column, spec.slug).dp
    }
