package app.pbbls.android.features.path.voice.machine.magneto

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.MagnetoColors
import app.pbbls.android.core.designsystem.MagnetoRadii
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot

/** The body's natural size, in the machine's units: one to a dp at full size. */
internal const val MAGNETO_WIDTH = 340f
internal const val MAGNETO_HEIGHT = 226f

/** What the record key sends: it stops its own take, and is dead wherever recording is not allowed. */
internal val VoiceMachineSnapshot.recordKeyIntent: VoiceMachineIntent?
    get() =
        when {
            phase == VoiceMachinePhase.RECORDING -> VoiceMachineIntent.STOP
            canRecord -> VoiceMachineIntent.RECORD
            else -> null
        }

/** What the keys look like, which changes with a press or a phase and never with a frame. */
private data class KeyStates(
    val phase: VoiceMachinePhase,
    val recordIntent: VoiceMachineIntent?,
    val canStop: Boolean,
    val canPlay: Boolean,
    val canRedo: Boolean,
)

/**
 * The magnéto (ports iOS `MagnetoSkin`): a cream moulded reel-to-reel recorder, a smoked window over two turning
 * reels, a display and four keys. Draws [snapshot] and sends intents; it has no state and no clock, and says nothing
 * to TalkBack.
 *
 * Built in layers so that a frame costs little: the body and the pane are still textures, only [MagnetoReels] reads
 * [elapsedMs], and the whole is a layer, so a new digit does not draw the screen around it again.
 */
@Composable
internal fun MagnetoSkin(
    snapshot: () -> VoiceMachineSnapshot,
    elapsedMs: () -> Int,
    reduceMotion: Boolean,
    colors: MagnetoColors,
    onIntent: (VoiceMachineIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.requiredSize(MAGNETO_WIDTH.dp, MAGNETO_HEIGHT.dp).graphicsLayer()) {
        MagnetoPart(0f, 0f, MAGNETO_WIDTH, MAGNETO_HEIGHT, margin = BODY_MARGIN) { drawBody(colors) }
        MagnetoReels(snapshot, elapsedMs, reduceMotion, colors)
        MagnetoPart(MagnetoWindow.X, MagnetoWindow.Y, MagnetoWindow.WIDTH, MagnetoWindow.HEIGHT) { drawPane(colors) }
        MagnetoDisplay(snapshot, colors)
        Keys(snapshot, reduceMotion, colors, onIntent)
    }
}

@Composable
private fun Keys(
    snapshot: () -> VoiceMachineSnapshot,
    reduceMotion: Boolean,
    colors: MagnetoColors,
    onIntent: (VoiceMachineIntent) -> Unit,
) {
    val keys by remember(snapshot) {
        derivedStateOf {
            snapshot().let { KeyStates(it.phase, it.recordKeyIntent, it.canStop, it.canPlay, it.canRedo) }
        }
    }
    val playing = keys.phase == VoiceMachinePhase.PLAYING
    MagnetoKey(
        place = MagnetoKeyPlace.RECORD,
        glyph = MagnetoGlyph.RECORD,
        isLatched = keys.phase == VoiceMachinePhase.RECORDING,
        isEnabled = keys.recordIntent != null,
        reduceMotion = reduceMotion,
        colors = colors,
        onClick = { keys.recordIntent?.let(onIntent) },
    )
    MagnetoKey(
        place = MagnetoKeyPlace.STOP,
        glyph = MagnetoGlyph.STOP,
        isLatched = false,
        isEnabled = keys.canStop,
        reduceMotion = reduceMotion,
        colors = colors,
        onClick = { onIntent(VoiceMachineIntent.STOP) },
    )
    MagnetoKey(
        place = MagnetoKeyPlace.PLAY,
        glyph = if (playing) MagnetoGlyph.PAUSE else MagnetoGlyph.PLAY,
        isLatched = playing,
        isEnabled = playing || keys.canPlay,
        reduceMotion = reduceMotion,
        colors = colors,
        onClick = { onIntent(if (playing) VoiceMachineIntent.PAUSE else VoiceMachineIntent.PLAY) },
    )
    MagnetoKey(
        place = MagnetoKeyPlace.REDO,
        glyph = MagnetoGlyph.REDO,
        isLatched = false,
        isEnabled = keys.canRedo,
        reduceMotion = reduceMotion,
        colors = colors,
        onClick = { onIntent(VoiceMachineIntent.REDO) },
    )
}

// ---- The still body ----

/** Room for the shadow the body throws on the ground. */
private const val BODY_MARGIN = 46f

private const val TRAY_WIDTH = 104f
private const val TRAY_HEIGHT = 116f
private const val SLOT_WIDTH = 176f
private const val SLOT_HEIGHT = 6f

private fun DrawScope.drawBody(colors: MagnetoColors) {
    val ground = Path().apply { addOval(Rect(Offset(18f, 202f), Size(MAGNETO_WIDTH - 36f, 30f))) }
    cast(ground, colors.groundCast, blur = 24f)
    drawShell(colors)
    translate(MagnetoWindow.X, MagnetoWindow.Y) { drawGlass(colors) }
    translate(24f, 178f) { drawGrille(colors) }
    translate(222f, 14f) { drawDisplayWell(colors) }
    translate(222f, 78f) { drawTray(colors) }
}

/** A moulded shell on a two-step edge, lit from above. */
private fun DrawScope.drawShell(colors: MagnetoColors) {
    val shape = roundRect(MAGNETO_WIDTH, MAGNETO_HEIGHT, MagnetoRadii.BODY)
    cast(roundRect(MAGNETO_WIDTH, MAGNETO_HEIGHT, MagnetoRadii.BODY, spread = -10f), colors.cast, y = 16f, blur = 24f)
    cast(shape, colors.bodyContact, y = 5f, blur = 3f)
    cast(shape, colors.bodyEdgeFar, y = 3f)
    cast(shape, colors.bodyEdgeNear, y = 1f)
    drawPath(
        shape,
        Brush.verticalGradient(
            0f to colors.bodyTop,
            0.46f to colors.bodyMiddle,
            1f to colors.bodyBottom,
            startY = 0f,
            endY = MAGNETO_HEIGHT,
        ),
    )
    inset(shape, colors.bodySideGlint, x = 4f, blur = 8f)
    inset(shape, colors.bodyShade, y = -5f, blur = 10f)
    inset(shape, colors.bodyGlint, y = 2f, blur = 1f)
}

/** The recess the keys stand in. */
private fun DrawScope.drawTray(colors: MagnetoColors) {
    val shape = roundRect(TRAY_WIDTH, TRAY_HEIGHT, MagnetoRadii.TRAY)
    cast(shape, colors.trayLip, y = 1f)
    drawPath(shape, Brush.verticalGradient(listOf(colors.trayTop, colors.trayBottom), startY = 0f, endY = TRAY_HEIGHT))
    inset(shape, colors.trayFoot, y = -1f)
    inset(shape, colors.trayDepth, y = 3f, blur = 5f)
}

/** Three slots under the window, the outer two shorter. */
private fun DrawScope.drawGrille(colors: MagnetoColors) {
    listOf(10f, 0f, 10f).forEachIndexed { index, indent ->
        val slot = roundRect(SLOT_WIDTH - indent * 2, SLOT_HEIGHT, MagnetoRadii.GRILLE)
        translate(indent, index * SLOT_HEIGHT * 2) {
            cast(slot, colors.grilleLip, y = 1f)
            drawPath(slot, colors.grilleSlot)
            inset(slot, colors.grilleDepth, y = 2f, blur = 2f)
        }
    }
}
