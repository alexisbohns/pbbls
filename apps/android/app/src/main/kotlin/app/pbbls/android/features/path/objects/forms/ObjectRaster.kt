package app.pbbls.android.features.path.objects.forms

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.ceil

/** Room round an object, in dp, for what it draws past its bounds (shadows, tilts). */
@Immutable
data class ObjectInsets(
    val top: Float = 0f,
    val leading: Float = 0f,
    val bottom: Float = 0f,
    val trailing: Float = 0f,
)

/**
 * A moment object's last modifier, applied after its semantics
 * ([objectImage]): one offscreen hardware layer, so an object at rest is one
 * texture while the Path scrolls. The grain, the photo's tone and every blend
 * inside the object are composited once into that layer, never per frame.
 *
 * A hardware layer clips to its bounds: whatever falls past the object (its cast
 * shadows, a tilted part) must lie inside [room]. The layer is the object's size
 * grown by [room] (each side rounded up to a whole dp, so the object stays on the
 * pixel grid whatever its width) and the content is placed back at its slot, so
 * room grows the layer and never the layout. Derive the room from the shadows
 * themselves. Use it once per object, never on a part of one.
 *
 * Cost: an offscreen buffer of about (width + leading + trailing) × (height +
 * top + bottom) × density² × 4 bytes per visible object, freed when the object
 * scrolls away.
 */
fun Modifier.objectRaster(room: ObjectInsets = ObjectInsets()): Modifier {
    val top = ceil(room.top).dp
    val leading = ceil(room.leading).dp
    val bottom = ceil(room.bottom).dp
    val trailing = ceil(room.trailing).dp
    return this
        // Outside the layer: the host sees the object's own size, the layer is placed over the room.
        .layout { measurable, constraints ->
            val h = (leading + trailing).roundToPx()
            val v = (top + bottom).roundToPx()
            val placeable = measurable.measure(constraints.offset(h, v))
            layout(placeable.width - h, placeable.height - v) {
                placeable.place(-leading.roundToPx(), -top.roundToPx())
            }
        }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        // Inside the layer: the content at its slot, the layer grown round it.
        .layout { measurable, constraints ->
            val h = (leading + trailing).roundToPx()
            val v = (top + bottom).roundToPx()
            val placeable = measurable.measure(constraints.offset(-h, -v))
            layout(placeable.width + h, placeable.height + v) {
                placeable.place(leading.roundToPx(), top.roundToPx())
            }
        }
}
