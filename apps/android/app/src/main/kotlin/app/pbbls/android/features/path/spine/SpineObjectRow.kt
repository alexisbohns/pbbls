package app.pbbls.android.features.path.spine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.render.stone.StoneMotion.Dip
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.logic.OpenLayout
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import java.time.ZoneId

/** The nudge's low, and where in the stone press's length it lands (iOS: 1 → 0.97 over the first 30 %, back over the other 70 %). */
private const val NUDGE_SCALE = 0.97f
private const val NUDGE_AT = 0.3f

/**
 * One moment on the open Path (iOS `SpineObjectRow`): its slot alone ([SpineSlot]), with no stone and no leader. An object
 * sits straight, centred in the page; an entry (a stored `classic` with no photo) leads at the page's margin, its own measure
 * unchanged, and mirrors in RTL. The row is the list's unit, so it carries the row tag and the pad under it
 * ([OpenLayout.objectPadBottom]); the slot carries the button.
 *
 * - A tap on the slot opens at once ([onOpen]), as the rail's slot does.
 * - A press request for this moment (a contents tap) is claimed when the row appears, and plays a nudge on the object (1 →
 *   0.97 → 1 over the stone press's length; none under Reduce Motion). It never opens. The nudge is a layer effect: it moves
 *   no layout and no reported frame, and the animation is idle at rest.
 *
 * @param families as in [SpineSlot].
 * @param width the week's width, measured once by the week: the object's column and its centring come from it.
 * @param lastOfDay the day's last moment: a day's gap follows it, not an object's.
 * @param lastDay the week's last day: the week's end follows it.
 * @param ratioOverride a primed photo ratio, for previews with no cache.
 */
@Composable
internal fun SpineObjectRow(
    moment: PathMoment,
    lastOfDay: Boolean,
    lastDay: Boolean,
    palette: EmotionPalette?,
    families: List<String>?,
    soulsById: Map<String, SoulWithGlyph>,
    personsOrder: List<String>,
    aspect: SnapAspectCache?,
    width: Dp,
    zone: ZoneId,
    pressRequests: StonePressRequests,
    hapticsOn: () -> Boolean,
    onOpen: (PathMoment) -> Unit,
    onRequestDelete: (PathMoment) -> Unit,
    modifier: Modifier = Modifier,
    ratioOverride: Float? = null,
) {
    val reduceMotion by rememberUpdatedState(rememberReduceMotion())
    val drawsObject = remember(moment) { MomentObjects.drawsObject(moment) }
    val description = rememberSlotDescription(moment, zone)
    val nudge = remember { Animatable(1f) }

    // A claimed request, not a flow: a row the scroll has just composed reads the ask on its first frame. Claimed once, so a row
    // scrolled away and back does not nudge again; a newer ask restarts the nudge from rest (`collectLatest`, as iOS's trigger does).
    LaunchedEffect(pressRequests, moment.id) {
        snapshotFlow { pressRequests.pending?.takeIf { it.momentId == moment.id } }
            .filterNotNull()
            .collectLatest { request ->
                if (!pressRequests.claim(request) || reduceMotion) return@collectLatest
                nudge.snapTo(1f)
                nudge.animateTo(
                    1f,
                    keyframes {
                        durationMillis = Dip.DURATION
                        // Cubic both ways, as iOS: the easing leaves each keyframe for the next.
                        1f at 0 using FastOutSlowInEasing
                        NUDGE_SCALE at (Dip.DURATION * NUDGE_AT).toInt() using FastOutSlowInEasing
                    },
                )
            }
    }

    Box(
        modifier
            .fillMaxWidth()
            .testTag(JourneyTags.PATH_PEBBLE_ROW)
            .padding(
                start = OpenLayout.MARGIN.dp,
                end = OpenLayout.MARGIN.dp,
                bottom = OpenLayout.objectPadBottom(lastOfDay, lastDay).dp,
            ),
        contentAlignment = if (drawsObject) Alignment.TopCenter else Alignment.TopStart,
    ) {
        SpineSlot(
            moment = moment,
            palette = palette,
            families = families,
            soulsById = soulsById,
            personsOrder = personsOrder,
            aspect = aspect,
            column = OpenLayout.column(width.value).dp,
            description = description,
            hapticsOn = hapticsOn,
            onPress = {},
            onOpen = onOpen,
            onRequestDelete = onRequestDelete,
            modifier =
                Modifier.graphicsLayer {
                    val scale = nudge.value
                    scaleX = scale
                    scaleY = scale
                },
            ratioOverride = ratioOverride,
        )
    }
}
