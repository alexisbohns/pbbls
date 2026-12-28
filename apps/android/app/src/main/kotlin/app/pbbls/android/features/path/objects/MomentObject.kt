package app.pbbls.android.features.path.objects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.spine.logic.PeopleLines

/** The two places a model is drawn: the Path's card, and the opened page. */
enum class MomentObjectForm { PATH, OPENED }

/** A photo standing in where nothing is signed (the lab, previews), by storage path. */
fun interface ObjectPhotoOverride {
    fun image(path: String): ImageBitmap?
}

/**
 * What a model takes beyond its snapshot. Port of iOS `MomentObjectContext`
 * (the held card's VoiceOver reading and title focus stay with `classic`, which
 * Android's page reads its own way).
 */
@Immutable
data class MomentObjectContext(
    /** The emotion's palette; null for a bare moment or an unknown emotion. */
    val palette: EmotionPalette?,
    /** The pebble's emotions' families, for its stone (`EmotionPaletteService.familiesOf`); null while they are not loaded. */
    val families: List<String>?,
    /** Names (they win over the snapshot's) and glyphs, by soul id. */
    val soulsById: Map<String, SoulWithGlyph> = emptyMap(),
    /** The persons-of-the-week order, so the strip names people as the page does. */
    val soulOrder: List<String> = emptyList(),
    /** `classic` only: 3 on the Path, 8 opened; the other models use their own count. */
    val namedInFull: Int = PeopleLines.NAMED_IN_FULL,
    val form: MomentObjectForm = MomentObjectForm.PATH,
    /** How far the pebble's mark has landed: 0 absent … 1 laid. Only the completion's print moves it. */
    val markLanding: Float = 1f,
    /** The lab and previews only: when it has the path, it is drawn instead of the signed photo. */
    val photos: ObjectPhotoOverride? = null,
)

/**
 * A moment's card model, like a voice machine skin: it draws a snapshot at a
 * width and nothing else. No state, no service, no coroutine (the one thing a
 * model may hold is the photo it fetches itself). The hosts own the flight, the
 * ratio's probe and ease. The same composable draws the Path size
 * and the opened size, by width.
 */
interface MomentObject {
    val spec: MomentObjectSpec

    /** Width over height for this snapshot and its photo ratio. */
    fun aspect(snapshot: MomentObjectSnapshot): Float

    /** Draws the snapshot at [width]; the same composable at Path and opened size. */
    @Composable
    fun Draw(
        snapshot: MomentObjectSnapshot,
        width: Dp,
        context: MomentObjectContext,
        modifier: Modifier,
    )
}
