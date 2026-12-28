package app.pbbls.android.features.path.objects.forms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.stones.MomentStone
import kotlinx.coroutines.delay

/** A width that has not moved for this long is the stone's own: more than a few frames, less than anyone waits for. */
private const val SETTLED_MS = 120L

/**
 * The real stone laid on an object (port of iOS `LaidStone`): the moment's stone ([MomentStone]) with its own contact and
 * cast shadows, and nothing else, so no rings and no halo (they are not part of the stone), no press, no ripple. Never
 * pinned, clipped or stuck. Framed as [PebbleMarkGeometry.frame] says ([width] wide); the shadow falls past the frame, so a
 * parent must not clip it.
 *
 * An object grows or narrows with its photo's shape, once that is known: the stone follows it with the picture it has, and
 * asks for its own size when [width] rests.
 *
 * Always laid left to right: a physical picture never mirrors.
 */
@Composable
fun LaidStone(
    valence: Valence,
    pebbleId: String?,
    families: List<String>?,
    glyph: PebbleGlyph?,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    // Another size of pebble has another box: its stone never had the old width.
    var settled by remember(valence.sizeGroup) { mutableStateOf(width) }
    LaunchedEffect(valence.sizeGroup, width) {
        if (settled == width) return@LaunchedEffect
        delay(SETTLED_MS)
        settled = width
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        MomentStone(
            valence = valence,
            pebbleId = pebbleId,
            families = families,
            glyph = glyph,
            width = width,
            modifier = modifier,
            askedWidth = settled,
        )
    }
}
