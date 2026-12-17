package app.pbbls.android.features.path.voice.machine.magneto

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.voice.VoiceLimits
import app.pbbls.android.core.designsystem.MagnetoColors
import app.pbbls.android.core.designsystem.MagnetoRadii
import app.pbbls.android.core.designsystem.MagnetoTypography
import app.pbbls.android.features.path.voice.VoiceTimeFormat
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot
import app.pbbls.android.features.path.voice.machine.listeningSeconds

/** What the display reads (ports iOS `MagnetoReadout`): the time left to record, or the time into the voice. */
internal data class MagnetoReadout(
    val time: String,
    /** The voice's length; null under a countdown, where the caption is a word. */
    val total: String?,
    val isRecording: Boolean,
    val isWarning: Boolean,
) {
    companion object {
        fun of(snapshot: VoiceMachineSnapshot): MagnetoReadout {
            val recording = snapshot.phase == VoiceMachinePhase.RECORDING
            val listening = if (recording) null else snapshot.listeningSeconds
            val shownMs =
                when {
                    recording -> snapshot.secondsLeft * 1_000
                    listening != null -> listening.first * 1_000
                    else -> VoiceLimits.MAX_MS
                }
            return MagnetoReadout(
                time = VoiceTimeFormat.clock(shownMs),
                total = listening?.let { "/ " + VoiceTimeFormat.clock(it.second * 1_000) },
                isRecording = recording,
                isWarning = snapshot.isNearCap,
            )
        }
    }
}

private const val X = 222f
private const val Y = 14f
private const val WIDTH = 104f
private const val HEIGHT = 54f
private const val TEXT_X = 12f

/** Where iOS's centred stack puts the two lines: the caption's two faces are not the same height. */
private const val COUNTDOWN_BASELINE = 29.5f
private const val WORD_BASELINE = 44f
private const val LISTENING_BASELINE = 28f
private const val TOTAL_BASELINE = 44.5f
private const val LAMP_RADIUS = 4.5f
private val LAMP = Offset(WIDTH - 11f - LAMP_RADIUS, 11f + LAMP_RADIUS)
private val SHAPE = roundRect(WIDTH, HEIGHT, MagnetoRadii.DISPLAY)

/** The dark recess the display sits in, part of the still body. */
internal fun DrawScope.drawDisplayWell(colors: MagnetoColors) {
    cast(SHAPE, colors.recessLight, y = 1f)
    cast(SHAPE, colors.recessShadeSoft, y = -1f)
    drawPath(SHAPE, Brush.verticalGradient(listOf(colors.displayTop, colors.displayBottom), startY = 0f, endY = HEIGHT))
    inset(SHAPE, colors.displayDepth, y = 3f, blur = 6f)
}

/** The digits, their caption, and the lamp that lights while recording. Composes again when a digit does, not before. */
@Composable
internal fun MagnetoDisplay(
    snapshot: () -> VoiceMachineSnapshot,
    colors: MagnetoColors,
) {
    val readout by remember(snapshot) { derivedStateOf { MagnetoReadout.of(snapshot()) } }
    val measurer = rememberTextMeasurer()
    val word = stringResource(R.string.voice_display_left)
    val shown = readout
    Spacer(
        Modifier
            .offset(X.dp, Y.dp)
            .size(WIDTH.dp, HEIGHT.dp)
            .drawWithCache {
                val isCountdown = shown.total == null
                val digits = measurer.measure(shown.time, MagnetoTypography.digits)
                val caption =
                    measurer.measure(shown.total ?: word, if (isCountdown) MagnetoTypography.word else MagnetoTypography.total)
                val digitsAt = digits.at(if (isCountdown) COUNTDOWN_BASELINE else LISTENING_BASELINE, density)
                val captionAt = caption.at(if (isCountdown) WORD_BASELINE else TOTAL_BASELINE, density)
                val ink =
                    when {
                        shown.isWarning -> colors.digitsWarning
                        shown.isRecording -> colors.digitsRecording
                        else -> colors.digits
                    }
                onDrawBehind {
                    drawText(digits, ink, topLeft = digitsAt)
                    drawText(caption, colors.caption, topLeft = captionAt)
                }
            },
    )
    MagnetoLamp(isLit = shown.isRecording, colors)
}

/** The corner, in pixels, that puts this line on [baseline]. */
private fun TextLayoutResult.at(
    baseline: Float,
    density: Float,
) = Offset(TEXT_X * density, baseline * density - firstBaseline)

@Composable
private fun MagnetoLamp(
    isLit: Boolean,
    colors: MagnetoColors,
) = MagnetoPart(X + LAMP.x - LAMP_RADIUS, Y + LAMP.y - LAMP_RADIUS, LAMP_RADIUS * 2, LAMP_RADIUS * 2, margin = 28f) {
    val centre = Offset(LAMP_RADIUS, LAMP_RADIUS)
    val spot = Offset(3.6f, 3.15f)
    if (isLit) {
        cast(circle(LAMP_RADIUS + 4f, centre), colors.lampGlowFar, blur = 14f)
        cast(circle(LAMP_RADIUS + 2f, centre), colors.lampGlowNear, blur = 6f)
        drawCircle(
            Brush.radialGradient(
                0f to colors.lampOnCore,
                0.55f to colors.lampOnMiddle,
                1f to colors.lampOnEdge,
                center = spot,
                radius = 7f,
            ),
            LAMP_RADIUS,
            centre,
        )
    } else {
        drawCircle(Brush.radialGradient(listOf(colors.lampOffLight, colors.lampOffDark), center = spot, radius = 7f), LAMP_RADIUS, centre)
        inset(circle(LAMP_RADIUS, centre), colors.lampDepth, y = 1f, blur = 1f)
    }
}
