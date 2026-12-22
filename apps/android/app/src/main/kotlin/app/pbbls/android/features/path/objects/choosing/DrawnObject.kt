package app.pbbls.android.features.path.objects.choosing

import android.util.Log
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.pbbls.android.features.path.objects.ClassicObject
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.forms.objectImage
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.SpineCardShell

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
 * `classic` inside a [SpineCardShell] (the emotion's palette, the moment's polarity and intensity), any other
 * model bare. The picker and, in stack 3, the Path use it.
 *
 * - [button] is the host's click: for `classic` it goes inside the shell's clip, so the ripple ends at the corners;
 *   for any other model it is applied to the drawn object.
 * - The opened page's own shell (`PebbleCard`: a turning face and its footer) is not this one.
 * - A photo-less `classic` moment on the Path is drawn by the host as its text line, so the Path checks that
 *   before it calls here.
 * - The classic card brings no merged TalkBack label (the other models do); its host gives one as [label]. Never put
 *   `objectImage(label)` in [modifier]: it clears the semantics of everything after it, the host's click included.
 *   [label] is applied after [button], so the card reads as one picture and keeps its click. Ignored by the other models.
 * - [drawing] is a seam for tests and the lab; hosts never pass it.
 */
@Composable
internal fun DrawnObject(
    spec: MomentObjectSpec,
    snapshot: MomentObjectSnapshot,
    width: Dp,
    context: MomentObjectContext,
    modifier: Modifier = Modifier,
    button: Modifier = Modifier,
    label: String? = null,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val model = resolveDrawing(spec, drawing)
    if (model.spec.wearsCardShell) {
        SpineCardShell(
            palette = context.palette,
            polarity = snapshot.valence.polarity,
            intensity = snapshot.valence.intensity,
            modifier = modifier.width(width),
            button = if (label != null) button.objectImage(label) else button,
        ) {
            model.Draw(snapshot, width, context, Modifier)
        }
    } else {
        model.Draw(snapshot, width, context, modifier.then(button))
    }
}
