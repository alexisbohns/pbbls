package app.pbbls.android.features.path.spine.daytag

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

// The tags' outlines (iOS `DayTagShapes.swift`), their insets in px. "Leading" is the left and "start" too, in every
// layout direction: a tag is a printed object, pinned left to right.

/** A length of tape cut by scissors: a rectangle whose ends lean by [cuts]. */
internal class CutTapeShape(
    val cuts: TapeCuts,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline =
        Outline.Generic(
            Path().apply {
                moveTo(cuts.leadingTop, 0f)
                lineTo(size.width - cuts.trailingTop, 0f)
                lineTo(size.width - cuts.trailingBottom, size.height)
                lineTo(cuts.leadingBottom, size.height)
                close()
            },
        )
}

/**
 * A piece of masking tape torn at both ends: straight factory edges along its length, each end a zigzag through its
 * profile's insets, top to bottom ([DayTagMarks.tear]).
 */
internal class TornTapeShape(
    val leading: List<Float>,
    val trailing: List<Float>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val lead = leading.ifEmpty { STRAIGHT_END }
        val trail = trailing.ifEmpty { STRAIGHT_END }

        fun y(
            index: Int,
            count: Int,
        ) = size.height * index / (count - 1).coerceAtLeast(1)

        return Outline.Generic(
            Path().apply {
                moveTo(lead[0], 0f)
                lineTo(size.width - trail[0], 0f)
                for (index in 1..trail.lastIndex) lineTo(size.width - trail[index], y(index, trail.size))
                lineTo(lead.last(), size.height)
                for (index in lead.lastIndex - 1 downTo 0) lineTo(lead[index], y(index, lead.size))
                close()
            },
        )
    }

    private companion object {
        val STRAIGHT_END = listOf(0f, 0f)
    }
}

/** The corner of the card a [PhotoCornerShape] holds. */
internal enum class Corner { TOP_START, TOP_END, BOTTOM_START, BOTTOM_END }

/**
 * A photo corner: a right triangle whose right angle sits at its box's [corner], its two legs along the box's edges, its
 * long side the pocket's mouth. [mouthOnly] is that long side alone: the fold, to stroke in light.
 */
internal class PhotoCornerShape(
    val corner: Corner,
    val mouthOnly: Boolean = false,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val topLeft = Offset.Zero
        val topRight = Offset(size.width, 0f)
        val bottomLeft = Offset(0f, size.height)
        val bottomRight = Offset(size.width, size.height)
        // The right angle first, then the two ends of the mouth.
        val (angle, from, to) =
            when (corner) {
                Corner.TOP_START -> Triple(topLeft, topRight, bottomLeft)
                Corner.TOP_END -> Triple(topRight, bottomRight, topLeft)
                Corner.BOTTOM_END -> Triple(bottomRight, bottomLeft, topRight)
                Corner.BOTTOM_START -> Triple(bottomLeft, topLeft, bottomRight)
            }
        return Outline.Generic(
            Path().apply {
                if (mouthOnly) {
                    moveTo(from.x, from.y)
                    lineTo(to.x, to.y)
                } else {
                    moveTo(angle.x, angle.y)
                    lineTo(from.x, from.y)
                    lineTo(to.x, to.y)
                    close()
                }
            },
        )
    }
}
