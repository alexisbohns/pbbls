package app.pbbls.android.features.path.objects.cassette

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import kotlin.math.max

/**
 * The cassette's moulded body (port of iOS `CassetteShell`, board i5): a rounded rectangle with 3u corners, in units of its
 * width (`u = rect.width / 100`). The foot, the raised trapezoid where the tape meets the head (60u at its base, 46u at its
 * top, 13u tall, centred on the lower edge), is [footPath]: drawn over the body, it shares its lower edge.
 */
internal object CassetteShell {
    /** The foot's widths at its base and its top, and its height, in pixels. */
    data class Foot(
        val base: Float,
        val top: Float,
        val height: Float,
    )

    /** The foot's measures for a shell drawn in [rect]. */
    fun foot(rect: Rect): Foot {
        val u = rect.width / 100f
        return Foot(CassetteLayout.FOOT_BASE * u, CassetteLayout.FOOT_TOP * u, CassetteLayout.FOOT_HEIGHT * u)
    }

    /**
     * The shell's rounded rectangle in [rect]. With an [inset] (iOS's `strokeBorder`) the rectangle shrinks by it on every
     * side and the corners keep the shell's own radius less the inset.
     */
    fun shellPath(
        rect: Rect,
        inset: Float = 0f,
    ): Path {
        val u = rect.width / 100f
        val radius = max(CassetteLayout.CORNER * u - inset, 0f)
        return Path().apply { addRoundRect(RoundRect(rect.deflate(inset), CornerRadius(radius))) }
    }

    /** The foot's trapezoid, standing on the body's lower edge. */
    fun footPath(rect: Rect): Path {
        val foot = foot(rect)
        val top = rect.bottom - foot.height
        val middle = rect.center.x
        return Path().apply {
            moveTo(middle - foot.base / 2f, rect.bottom)
            lineTo(middle - foot.top / 2f, top)
            lineTo(middle + foot.top / 2f, top)
            lineTo(middle + foot.base / 2f, rect.bottom)
            close()
        }
    }
}
