package app.pbbls.android.features.path.objects.choosing

import android.util.Log
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.features.path.objects.ClassicObject
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.SpineCardShell
import app.pbbls.android.features.path.spine.logic.CardSizes

private const val TAG = "objects"

private val undrawn = mutableSetOf<String>()

/** True the first time [slug] has no drawing in this process. */
private fun firstUndrawn(slug: String): Boolean = synchronized(undrawn) { undrawn.add(slug) }

/**
 * The drawing of [spec]; one this build does not draw is logged once and drawn as `classic`
 * (a registered model with no picture is a build mistake, never a reason to draw nothing).
 */
internal fun resolveDrawing(
    spec: MomentObjectSpec,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
): MomentObject =
    drawing(spec) ?: run {
        if (firstUndrawn(spec.slug)) Log.e(TAG, "no drawing for ${spec.slug}; drawing classic")
        drawing(MomentObjects.CLASSIC) ?: ClassicObject
    }

/**
 * One registered model drawn at [width] over [snapshot], the way a host draws a resolved model outside a card:
 * `classic` inside its [SpineCardShell] (the emotion's palette, the moment's polarity and intensity), any other
 * model bare. The picker's preview and options use it, and so do the Path and the opened page.
 *
 * [drawing] is the registry of pictures; tests pass a fake.
 */
@Composable
internal fun DrawnObject(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    width: Dp,
    context: MomentObjectContext,
    modifier: Modifier = Modifier,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val model = resolveDrawing(spec, drawing)
    if (model.spec.wearsCardShell) {
        SpineCardShell(
            palette = context.palette,
            polarity = snapshot.valence.polarity,
            intensity = snapshot.valence.intensity,
            modifier = modifier.width(width),
        ) {
            model.Draw(snapshot, width, context, Modifier)
        }
    } else {
        model.Draw(snapshot, width, context, modifier)
    }
}

/**
 * The width the Path gives this model for [snapshot] in a column [column] dp wide: the card's own rule for `classic`
 * (the Spine sizes it with [CardSizes], not from an aspect), the intensity's share of the column for any other model.
 */
internal fun MomentObject.pathWidth(
    snapshot: MomentObjectSnapshot,
    column: Float,
): Dp =
    if (spec.wearsCardShell) {
        CardSizes.size(snapshot.valence.intensity, snapshot.photoRatio, column).width.dp
    } else {
        ObjectSizes.pathWidth(aspect(snapshot), snapshot.intensity, column, spec.slug).dp
    }
