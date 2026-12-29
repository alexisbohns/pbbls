package app.pbbls.android.core.data.stones

import androidx.compose.runtime.staticCompositionLocalOf
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.StoneMaterial
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * CompositionLocal for [StonePicturing], one of four permanent ones: every stone reads it where it is drawn. Without a
 * provider nothing is ever drawn, so previews show silhouettes.
 */
val LocalStonePictures = staticCompositionLocalOf<StonePicturing> { NoStonePictures }

private object NoStonePictures : StonePicturing {
    override fun peek(job: StonePictureJob): StonePicture = StonePicture.Waiting

    override fun ask(
        job: StonePictureJob,
        away: () -> Float,
    ): Flow<StonePicture> = flowOf(StonePicture.Waiting)

    override suspend fun warm(
        job: StonePictureJob,
        patienceMs: Long,
    ) = Unit

    override suspend fun openLight(job: StonePictureJob): LightSession? = null

    override suspend fun openBirth(job: StonePictureJob): BirthSession? = null

    override suspend fun prepareBirth(like: StoneInputs) = Unit

    override fun prepare(materials: Set<StoneMaterial>) = Unit

    override fun forget() = Unit

    override fun setPaused(paused: Boolean) = Unit

    override fun trimMemory() = Unit
}
