package app.pbbls.android.testing

import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A [StonePicturing] that never has a picture, and says what the app told it. */
class FakeStonePictures : StonePicturing {
    /** The pauses asked for, in order. */
    val pauses = mutableListOf<Boolean>()

    var trimCount = 0
        private set

    /** Runs at each [forget], so that a test can see what came before it. */
    var onForget: () -> Unit = {}

    override fun peek(job: StonePictureJob): StonePicture = StonePicture.Waiting

    override fun ask(
        job: StonePictureJob,
        away: () -> Float,
    ): Flow<StonePicture> = flowOf(StonePicture.Waiting)

    override suspend fun warm(
        job: StonePictureJob,
        patienceMs: Long,
    ) = Unit

    override fun prepare(materials: Set<StoneMaterial>) = Unit

    override fun forget() = onForget()

    override fun setPaused(paused: Boolean) {
        pauses += paused
    }

    override fun trimMemory() {
        trimCount += 1
    }
}
