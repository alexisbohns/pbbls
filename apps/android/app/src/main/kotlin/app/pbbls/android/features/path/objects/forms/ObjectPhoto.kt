package app.pbbls.android.features.path.objects.forms

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.DrawScope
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
     * faces and its ground instead of crushing to black. Two steps, as iOS draws it: the colour matrix, then the tone.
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
 * The silver print's first step as a colour matrix: greyscale, then contrast and brightness about mid grey (iOS's
 * `grayscale(1).contrast(1.06).brightness(0.02)`). The tone is the second step ([drawSilverTone]), a multiply after this
 * one has been clamped to 8 bits, as iOS composites it: folding the tone into this matrix would clamp only at the end and
 * leave the whites up to 12/255 lighter than iOS's (a white came out 248, 241, 236 against 236, 231, 224).
 */
internal fun silverMatrix(): ColorMatrix {
    // grey' = contrast × (grey − .5) + .5 + brightness
    val shift = (MID - MID * SILVER_CONTRAST + SILVER_BRIGHTNESS) * CHANNEL_MAX
    val rows = FloatArray(20)
    for (channel in 0..2) {
        val row = channel * 5
        rows[row] = SILVER_CONTRAST * LUMA_R
        rows[row + 1] = SILVER_CONTRAST * LUMA_G
        rows[row + 2] = SILVER_CONTRAST * LUMA_B
        rows[row + 4] = shift
    }
    rows[18] = 1f
    return ColorMatrix(rows)
}

/**
 * The silver print's second step: [ObjectMaterials.SEPIA] at 13 % multiplied over the photo's own bounds, which is what
 * iOS's `Rectangle().fill(sepia).opacity(0.13).blendMode(.multiply)` does over the grey image. Draw it only where the
 * photo is: over the bed it would tone what iOS leaves untoned.
 */
internal fun DrawScope.drawSilverTone() {
    drawRect(ObjectMaterials.SEPIA, alpha = SILVER_SEPIA_OPACITY, blendMode = BlendMode.Multiply)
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
    // Whether a picture (the thumb standing in, or the original) is drawn over the bed: the tone multiplies it, never the bed.
    var pictured by remember(path) { mutableStateOf(false) }
    val toned = look == ObjectPhotoLook.SILVER
    Box(
        modifier
            .aspectRatio(ratio)
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clearAndSetSemantics { }
            .drawWithContent {
                drawContent()
                if (toned && (override != null || pictured)) drawSilverTone()
            },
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
                    onLoading = { pictured = it.painter != null },
                    onSuccess = { pictured = true },
                    onError = {
                        pictured = false
                        ObjectPhotoSource.loadFailed(path, it.result.throwable)
                    },
                )
            }
        }
    }
}
