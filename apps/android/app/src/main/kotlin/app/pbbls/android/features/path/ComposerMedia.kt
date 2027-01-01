package app.pbbls.android.features.path

import android.content.Context
import android.net.Uri
import app.pbbls.android.core.data.CropSource
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.SnapProcessor
import app.pbbls.android.core.model.crop.CropGeometry
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The composers' Android-only work, behind an interface (#849).
 *
 * Every method here needs a `Context`, and a `Context` in a `ViewModel` is what
 * makes it untestable on the JVM — not because holding one leaks (the
 * application context does not), but because a test cannot produce one. Pushing
 * the calls behind this seam is what lets the edit and flow ViewModel tests run
 * with no device at all.
 *
 * The photo methods take a `Uri` and a `Bitmap`, which only exist under
 * Robolectric; the fake refuses them loudly until a test arms it, rather than
 * returning a plausible-looking nothing.
 */
interface ComposerMedia {
    /**
     * One photo of several (#1915), straight to its upload renditions: no image is held, so twenty can follow each other.
     * Throws when the photo does not decode, or its `Uri` no longer answers.
     */
    suspend fun read(uri: Uri): ReadPhoto

    /**
     * A pick or a shot, read (#1659): the working image and its EXIF capture date, read
     * before the decode drops the metadata. Throws when the photo does not decode.
     */
    suspend fun cropSource(uri: Uri): CropSource

    /** The pick as it is, uncropped, as the upload renditions. [source] can still be cropped afterwards. */
    suspend fun processWhole(source: CropSource): ProcessedImage

    /** Done in the crop editor: what the window shows, as the upload renditions. */
    suspend fun processCropped(
        source: CropSource,
        geometry: CropGeometry,
    ): ProcessedImage
}

/** What is sent of a photo, and when it was taken, if it says so. */
class ReadPhoto(
    val processed: ProcessedImage,
    val takenAt: OffsetDateTime?,
)

/** [ComposerMedia] over the real processors, holding the one application context. */
@Singleton
class AndroidComposerMedia
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val snapProcessor: SnapProcessor,
    ) : ComposerMedia {
        override suspend fun read(uri: Uri): ReadPhoto {
            // Before the pipeline, which writes no metadata.
            val takenAt = snapProcessor.captureDate(context, uri)
            return ReadPhoto(snapProcessor.process(context, uri), takenAt)
        }

        override suspend fun cropSource(uri: Uri): CropSource = snapProcessor.cropSource(context, uri)

        override suspend fun processWhole(source: CropSource): ProcessedImage = snapProcessor.processWhole(source)

        override suspend fun processCropped(
            source: CropSource,
            geometry: CropGeometry,
        ): ProcessedImage = snapProcessor.processCropped(source, geometry)
    }
