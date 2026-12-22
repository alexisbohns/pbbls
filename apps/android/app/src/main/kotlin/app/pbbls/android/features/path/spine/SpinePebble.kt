package app.pbbls.android.features.path.spine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.render.stone.LitStone
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.StoneMotion
import app.pbbls.android.core.ui.render.stone.StoneRipple
import app.pbbls.android.core.ui.render.stone.rememberStonePressState
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.SpineLayout.CARD_ANCHOR
import app.pbbls.android.features.path.spine.SpineLayout.COL_X
import app.pbbls.android.features.path.spine.SpineLayout.PAD_R
import app.pbbls.android.features.path.spine.SpineLayout.SPINE_X
import app.pbbls.android.features.path.spine.logic.EntryTypes
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import java.time.ZoneId

/** The leader from the line to a card. */
private val LEADER = 1.dp

/**
 * Where the stone's centre sits below the row's top: [CARD_ANCHOR] for a moment drawn as an object, 0.6 × the name's size
 * for the text line. The row and the contents' scroll both place the stone by it.
 */
internal fun stoneAnchor(
    moment: PathMoment,
    drawsObject: Boolean = MomentObjects.drawsObject(moment),
): Dp = if (drawsObject) CARD_ANCHOR else EntryTypes.entry(moment.valence.intensity, moment.valence.polarity).anchorDp.dp

/**
 * One moment on the Spine (#1122, spec §The feed): its lit stone on the margin
 * line and, in the column, its slot ([SpineSlot]): the moment's object, or the entry set
 * as type for a stored `classic` with no photo. Pressing the stone dips it, ripples the ground and
 * glints, then opens the moment once the dip has landed (`OPEN_DELAY_MS`);
 * pressing the slot opens at once and plays the stone's press all the same. A long
 * press on the slot offers to delete, as the row did.
 *
 * A moment that is not a pebble yet (`pebble == null`) is a blank stone at
 * medium size and is announced as "not a pebble yet". Every id here is the
 * moment's; the stone's grain is seeded by the pebble's id when there is one.
 *
 * @param palette the pebble's emotion palette; null for a blank stone.
 * @param soulsById the souls by lowercased id (see [slotSouls]; the week does it once).
 * @param personsOrder soul ids in persons-of-the-week order, lowercased ([slotOrder]), for the people line.
 * @param aspect the session's ratio cache; null in previews.
 * @param column the width the column gives the slot: the row's, less the leader's [COL_X] and the right padding [PAD_R].
 * @param zone the zone the date and time print in: the week's.
 * @param pressRequests the week's asks to press a stone without opening it; this stone
 *   claims the one that names it.
 * @param ratioOverride a primed photo ratio, for previews with no cache.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23), from the Path's ViewModel:
 *   asked at each press tick and for the long press's own buzz.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SpinePebble(
    moment: PathMoment,
    palette: EmotionPalette?,
    soulsById: Map<String, SoulWithGlyph>,
    personsOrder: List<String>,
    aspect: SnapAspectCache?,
    column: Dp,
    zone: ZoneId,
    pressRequests: StonePressRequests,
    onOpen: (PathMoment, CardFace) -> Unit,
    onRequestDelete: (PathMoment) -> Unit,
    hapticsOn: () -> Boolean,
    modifier: Modifier = Modifier,
    ratioOverride: Float? = null,
) {
    val colors = PebblesTheme.spine.colors
    val scope = rememberCoroutineScope()
    val reduceMotion by rememberUpdatedState(rememberReduceMotion())
    val haptics = rememberTapHaptics(hapticsOn)
    val press = rememberStonePressState()

    val pebble = moment.pebble
    val valence = moment.valence
    val blank = pebble == null
    // Every moment but a stored `classic` with no photo draws an object, and an object hangs off its stone by a leader.
    val hasCard = remember(moment) { MomentObjects.drawsObject(moment) }
    val size = valence.sizeGroup
    val anchor = remember(moment, hasCard) { stoneAnchor(moment, drawsObject = hasCard) }
    val stoneWidth = StoneGeometry.STONE_WIDTH_DP.getValue(size).dp
    val stoneHeight = StoneGeometry.outlineBox(size).let { stoneWidth * (it.height / it.width) }
    val seed = remember(pebble?.id, moment.id) { UuidHash.fnv1a(pebble?.id ?: moment.id) }

    // The stone says what its slot says.
    val description = rememberSlotDescription(moment, zone)

    // The press choreography (spec §Press, ripple, glint): the stone opens once the dip
    // has landed; the card or entry opens at once and plays the press all the same.
    // One open at a time: a second tap on the stone replaces the pending open.
    var openJob by remember { mutableStateOf<Job?>(null) }
    val pressStone = {
        haptics(TapHaptic.SELECTION)
        scope.launch { press.press(reduceMotion) }
        openJob?.cancel()
        openJob =
            scope.launch {
                delay(if (reduceMotion) 0L else StoneMotion.OPEN_DELAY_MS)
                // A bare moment has no verso, so its stone opens the recto too.
                onOpen(moment, if (moment.pebble != null) CardFace.VERSO else CardFace.RECTO)
            }
    }
    // The slot's tap (card or entry) opens at once and plays the stone's press all the same.
    val pressForSlot = {
        // A stone tap followed by a card tap within the delay opens once.
        openJob?.cancel()
        openJob = null
        scope.launch { press.press(reduceMotion) }
        Unit
    }
    // The ask is state, not a flow: a stone the scroll has just composed reads it on its
    // first frame, where a flow emitted before its collector started would be lost. Claimed
    // once, so a stone scrolled away and back does not press again on the same ask.
    LaunchedEffect(pressRequests, moment.id) {
        snapshotFlow { pressRequests.pending?.takeIf { it.momentId == moment.id } }
            .filterNotNull()
            .collect { request ->
                pressRequests.claim(request)
                haptics(TapHaptic.SELECTION)
                launch { press.press(reduceMotion) }
            }
    }

    // Where the stone and its hit box sit: the web's geometry, overhang and all (see
    // StoneRowGeometry for why nothing here may clip).
    val geometry = remember(anchor, stoneWidth, stoneHeight) { stoneRowGeometry(anchor, stoneWidth, stoneHeight) }

    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = geometry.minHeight)
            .testTag(JourneyTags.PATH_PEBBLE_ROW)
            .drawBehind {
                // A card hangs off its stone by a leader, from the line to the column's edge.
                if (hasCard) {
                    val y = anchor.toPx()
                    drawLine(colors.line, Offset(SPINE_X.toPx(), y), Offset(COL_X.toPx(), y), LEADER.toPx())
                }
            },
    ) {
        SpineSlot(
            moment = moment,
            palette = palette,
            soulsById = soulsById,
            personsOrder = personsOrder,
            aspect = aspect,
            column = column,
            description = description,
            hapticsOn = hapticsOn,
            onPress = pressForSlot,
            onOpen = { onOpen(it, CardFace.RECTO) },
            onRequestDelete = onRequestDelete,
            modifier = Modifier.padding(start = COL_X, end = PAD_R),
            ratioOverride = ratioOverride,
        )

        // The stone, centred on the line at the anchor: the ripple under it, overflowing
        // freely, then the lit stone in its exact box. Neither carries a click.
        press.rippleToken?.let { token ->
            StoneRipple(
                valence = valence,
                blank = blank,
                token = token,
                onDone = press::rippleDone,
                modifier = Modifier.offset(geometry.stoneLeft, geometry.stoneTop),
            )
        }
        LitStone(
            valence = valence,
            palette = palette,
            glyph = pebble?.glyph,
            seed = seed,
            press = press,
            modifier = Modifier.offset(geometry.stoneLeft, geometry.stoneTop),
        )
        // The hit box over it, invisible and wider than the stone: the box the stone
        // draws in stays exact, so growing the target never moves it off the line. The
        // stone is its own touch feedback, so no indication here.
        Box(
            Modifier
                .offset(geometry.hitLeft, geometry.hitTop)
                .size(geometry.hitWidth, geometry.hitHeight)
                .testTag(JourneyTags.PATH_PEBBLE_STONE)
                .semantics { contentDescription = description }
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = pressStone),
        )
    }
}

/** One ask from the week's contents to press a stone without opening it; [seq] tells two asks for one stone apart. */
internal data class PressRequest(
    val momentId: String,
    val seq: Int,
)

/**
 * The contents' asks (spec D8): the week sets one, the stone it names claims it. State
 * rather than a `SharedFlow`, so a stone composed by the scroll that precedes the ask
 * still sees it; claimed, so it is pressed once.
 */
internal class StonePressRequests {
    private var seq = 0

    var pending by mutableStateOf<PressRequest?>(null)
        private set

    /** The last ask made, claimed or not: what a test reads to know the week asked, when the row has already taken it. */
    var lastAsked: PressRequest? = null
        private set

    fun request(momentId: String) {
        pending = PressRequest(momentId, ++seq).also { lastAsked = it }
    }

    /**
     * Takes [request] if it is still the pending one, and says so (iOS `claim`): a row acts only on `true`, so a stale or
     * repeated claim never acts twice.
     */
    fun claim(request: PressRequest): Boolean {
        if (pending != request) return false
        pending = null
        return true
    }

    /** Drops a pending ask: the week it belonged to is gone. */
    fun cancel() {
        pending = null
    }
}
