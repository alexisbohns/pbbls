package app.pbbls.android.core.data.cloth

import android.content.Context
import android.graphics.Bitmap
import app.pbbls.android.core.data.stones.StonePictureStore
import app.pbbls.android.core.data.stones.StonePictureStoring
import app.pbbls.android.di.IoApplicationScope
import app.pbbls.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val DIRECTORY = "cloth-pictures"
private const val MAX_BYTES = 64L * 1024 * 1024
private const val KEPT_BYTES = 52L * 1024 * 1024

/** For a lossless WebP this is the effort, not a loss: the higher, the smaller the file and the slower the write. */
private const val EFFORT = 50

/** The cloth's pictures on the device, faked in the tests that need one: the contract of [StonePictureStoring]. */
interface ClothPictureStoring : StonePictureStoring

/**
 * The stones' store, for cloth: `cacheDir/cloth-pictures/<CLOTH_PICTURE_VERSION>/`, 64 MB at most. Lossless, since a
 * lossy picture bands the faint sand. The pictures bear people's names: a sign-out calls [clearAll].
 */
@Singleton
class ClothPictureStore private constructor(
    kept: StonePictureStore,
) : ClothPictureStoring,
    StonePictureStoring by kept {
    constructor(
        root: File,
        io: CoroutineDispatcher,
        scope: CoroutineScope,
        maxBytes: Long,
        keptBytes: Long,
    ) : this(
        StonePictureStore(
            root,
            io,
            scope,
            maxBytes,
            keptBytes,
            version = CLOTH_PICTURE_VERSION,
            format = Bitmap.CompressFormat.WEBP_LOSSLESS,
            quality = EFFORT,
            tag = "cloth",
            asDrawn = true,
        ),
    )

    @Inject
    constructor(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher,
        @IoApplicationScope scope: CoroutineScope,
    ) : this(File(context.cacheDir, DIRECTORY), io, scope, MAX_BYTES, KEPT_BYTES)
}
