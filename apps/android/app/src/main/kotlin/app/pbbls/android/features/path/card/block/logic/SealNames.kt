package app.pbbls.android.features.path.card.block.logic

/**
 * How the domains' names share the cell's width (port of iOS `SealNames` and `WholeWords`). Plain numbers in the
 * leading edge's coordinates, so the arrangement is tested without a composable.
 */
internal object SealNames {
    private const val PASSES = 2

    /** A name's room: [width] px from [left]. */
    data class Room(
        val left: Float,
        val width: Float,
    )

    /**
     * The rooms of [slots] names standing in equal thirds of [width], [gap] apart: each starts as its third, and a name
     * whose widest word ([wants]) needs more takes it from a neighbour whose own widest word leaves some (an empty slot
     * leaves all of it).
     */
    fun rooms(
        width: Float,
        slots: Int,
        gap: Float,
        wants: List<Float>,
    ): List<Room> {
        val needs = List(slots) { wants.getOrElse(it) { 0f } }
        // Each room's edges; the inner boundaries start between the seals.
        val edges = FloatArray(slots + 1) { it * width / slots }
        repeat(PASSES) {
            for (boundary in 1 until slots) {
                val left = edges[boundary] - edges[boundary - 1] - gap
                val right = edges[boundary + 1] - edges[boundary] - gap
                val leftNeeds = needs[boundary - 1] - left
                val rightNeeds = needs[boundary] - right
                if (leftNeeds > 0 && right - needs[boundary] > 0) {
                    edges[boundary] += minOf(leftNeeds, right - needs[boundary])
                } else if (rightNeeds > 0 && left - needs[boundary - 1] > 0) {
                    edges[boundary] -= minOf(rightNeeds, left - needs[boundary - 1])
                }
            }
        }
        return List(wants.size) { index ->
            val from = edges[index] + if (index == 0) 0f else gap / 2
            val to = edges[index + 1] - if (index == slots - 1) 0f else gap / 2
            Room(from, to - from)
        }
    }

    /** Where a name [nameWidth] px wide starts: centred on [centre], shifted only as far as its [room] forces it. */
    fun start(
        centre: Float,
        nameWidth: Float,
        room: Room,
    ): Float = (centre - nameWidth / 2).coerceAtMost(room.left + room.width - nameWidth).coerceAtLeast(room.left)

    /** The words (by index, of [widths]) laid onto lines of [maxWidth] at most, [space] apart; a lone wide word stands. */
    fun lines(
        widths: List<Float>,
        space: Float,
        maxWidth: Float,
    ): List<List<Int>> {
        val lines = mutableListOf(mutableListOf<Int>())
        var lineWidth = 0f
        widths.forEachIndexed { index, width ->
            val line = lines.last()
            val needed = if (line.isEmpty()) width else lineWidth + space + width
            if (needed > maxWidth && line.isNotEmpty()) {
                lines += mutableListOf(index)
                lineWidth = width
            } else {
                line += index
                lineWidth = needed
            }
        }
        return lines
    }
}
