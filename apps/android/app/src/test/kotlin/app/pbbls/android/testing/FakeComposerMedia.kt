package app.pbbls.android.testing

import android.graphics.Bitmap
import android.net.Uri
import app.pbbls.android.core.data.CropSource
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.crop.CropGeometry
import app.pbbls.android.features.path.ComposerMedia
import app.pbbls.android.features.path.ReadPhoto
import kotlinx.coroutines.CompletableDeferred
import java.time.OffsetDateTime

/**
 * [ComposerMedia] for a ViewModel test (#849).
 *
 * The photo methods throw until [processed] is armed rather than returning a plausible nothing: a test
 * that reaches them unarmed has wandered into territory it does not assert on. Armed, a pick reads as a
 * small Robolectric bitmap (so the crop editor opens on it), and Done returns [processed].
 */
class FakeComposerMedia : ComposerMedia {
    /** The picks sent up whole, oldest first. */
    val wholes = mutableListOf<CropSource>()

    /** What [processWhole] and [processCropped] return once armed; unarmed, the photo methods throw as above. */
    var processed: ProcessedImage? = null

    /** Holds [cropSource] until completed, for "a pick still being read" cases. */
    var loadGate: CompletableDeferred<Unit>? = null

    /** Gates taken one per [cropSource] call, first come first served, before [loadGate]: picks read out of order. */
    val loadGates = ArrayDeque<CompletableDeferred<Unit>>()

    /** Holds [processWhole] and [processCropped] until completed, for "a cropped photo still being processed" cases. */
    var processGate: CompletableDeferred<Unit>? = null

    /** Gates taken one per photo processed, first come first served, before [processGate]. */
    val processGates = ArrayDeque<CompletableDeferred<Unit>>()

    /** The pick's EXIF date, carried by the crop source; none by default. */
    var captureDateResult: OffsetDateTime? = null

    /** Thrown by the next [cropSource], then cleared: a photo that does not decode. */
    var failNextRead: Exception? = null

    /** The geometry each Done rendered, in order. */
    val renderedGeometries = mutableListOf<CropGeometry>()

    /** The dates of the photos read several at once, by their `Uri`; one that is not there has none. */
    val takenAt = mutableMapOf<Uri, OffsetDateTime>()

    /** Every photo read several at once, in order. */
    val severalRead = mutableListOf<Uri>()

    override suspend fun read(uri: Uri): ReadPhoto {
        severalRead += uri
        return ReadPhoto(processed ?: error("the photo path is not armed: set processed first"), takenAt[uri])
    }

    override suspend fun cropSource(uri: Uri): CropSource {
        if (processed == null) error("the photo path is not armed: set processed first")
        (loadGates.removeFirstOrNull() ?: loadGate)?.await()
        failNextRead?.let {
            failNextRead = null
            throw it
        }
        return CropSource(image = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888), captureDate = captureDateResult)
    }

    override suspend fun processWhole(source: CropSource): ProcessedImage {
        val armed = processed ?: error("the photo path is not armed: set processed first")
        wholes += source
        (processGates.removeFirstOrNull() ?: processGate)?.await()
        return armed
    }

    override suspend fun processCropped(
        source: CropSource,
        geometry: CropGeometry,
    ): ProcessedImage {
        val armed = processed ?: error("the photo path is not armed: set processed first")
        renderedGeometries += geometry
        (processGates.removeFirstOrNull() ?: processGate)?.await()
        return armed
    }
}
