package app.pbbls.android.features.path.objects.forms

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.features.path.objects.ObjectPhotoOverride
import coil3.compose.AsyncImage

/** How a moment's photo is printed on an object. */
enum class ObjectPhotoLook {
    COLOUR,

    /**
     * Black and white with a slight warm tone: the board's `grayscale(1) sepia(.13)`, with its blacks lifted a little
     * (contrast 1.06, brightness +0.02, not the board's 1.1 and .97) so a dark photo (a forest, a room at night) keeps its
     * faces and its ground instead of crushing to black.
     */
    SILVER,
}

private const val SILVER_CONTRAST = 1.06f
private const val SILVER_BRIGHTNESS = 0.02f
private const val SILVER_SEPIA_OPACITY = 0.13f
private const val CHANNEL_MAX = 255f
private const val MID = 0.5f

// The luminance weights `ColorMatrix.setToSaturation(0)` uses, the greyscale of every platform's own filter.
private const val LUMA_R = 0.213f
private const val LUMA_G = 0.715f
private const val LUMA_B = 0.072f

/**
 * The silver print as one colour matrix: greyscale, then contrast and brightness about mid grey, then
 * [ObjectMaterials.SEPIA] multiplied over at 13 %. A multiply of a colour `s` at opacity `a` over an opaque pixel `p` is
 * `p × (1 − a + a × s)`, a scale of each channel, so the overlay folds into the matrix exactly: the photo is filtered in
 * one pass, with no second full-bleed draw and no blend inside the object's layer, and the bed under a photo still
 * loading is not toned.
 */
internal fun silverMatrix(): ColorMatrix {
    val sepia = ObjectMaterials.SEPIA
    val tone = floatArrayOf(sepia.red, sepia.green, sepia.blue)
    // grey' = contrast × (grey − .5) + .5 + brightness
    val shift = (MID - MID * SILVER_CONTRAST + SILVER_BRIGHTNESS) * CHANNEL_MAX
    val rows = FloatArray(20)
    for (channel in 0..2) {
        val scale = 1f - SILVER_SEPIA_OPACITY + SILVER_SEPIA_OPACITY * tone[channel]
        val row = channel * 5
        rows[row] = scale * SILVER_CONTRAST * LUMA_R
        rows[row + 1] = scale * SILVER_CONTRAST * LUMA_G
        rows[row + 2] = scale * SILVER_CONTRAST * LUMA_B
        rows[row + 4] = scale * shift
    }
    rows[18] = 1f
    return ColorMatrix(rows)
}

/**
 * A moment's first photo as an object prints it: cropped to [ratio] ([ContentScale.Crop]), in colour or as a silver
 * print. [photos] stands in where nothing is signed (the lab, previews); otherwise the signed original loads through
 * Coil, its thumb already in the memory cache as the placeholder. Until it decodes, a `surfaceContainerHighest` bed.
 * A photo that cannot be signed (offline, no cache in the composition, a signing error) leaves the bed, logged once per
 * path, never retried here. Hidden from TalkBack: the object's one label speaks for it.
 *
 * The only state a model may hold is this photo (the plan's binding decisions).
 */
@Composable
fun ObjectPhoto(
    path: String,
    ratio: Float,
    look: ObjectPhotoLook,
    photos: ObjectPhotoOverride?,
    modifier: Modifier = Modifier,
) {
    val filter = remember(look) { if (look == ObjectPhotoLook.SILVER) ColorFilter.colorMatrix(silverMatrix()) else null }
    val override = remember(photos, path) { photos?.image(path) }
    Box(
        modifier
            .aspectRatio(ratio)
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics { },
    ) {
        if (override != null) {
            Image(override, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = filter)
        } else {
            val request = rememberObjectPhotoRequest(path)
            if (request != null) {
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    colorFilter = filter,
                    onError = { ObjectPhotoSource.loadFailed(request.data, it.result.throwable) },
                )
            }
        }
    }
}
