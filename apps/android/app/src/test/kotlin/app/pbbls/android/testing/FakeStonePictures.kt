package app.pbbls.android.testing

import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.data.stones.BirthSession
import app.pbbls.android.core.data.stones.LightSession
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeoutOrNull

/** A [StonePicturing] with no picture unless [picture] is set, that says what the app told it. */
class FakeStonePictures : StonePicturing {
    /** What every stone gets. */
    var picture: StonePicture = StonePicture.Waiting

    /** The pictures asked for, in order. */
    val asked = mutableListOf<StonePictureJob>()

    /** The pictures warmed, with the patience given, in order. */
    val warmed = mutableListOf<Pair<StonePictureJob, Long>>()

    /** Holds every [warm] until it completes; as the real one, never past the patience. */
    var warmGate: CompletableDeferred<Unit>? = null

    /** The matters to have ready, a set for each time the app said so. */
    val prepared = mutableListOf<Set<StoneMaterial>>()

    /** The pauses asked for, in order. */
    val pauses = mutableListOf<Boolean>()

    var trimCount = 0
        private set

    /** Runs at each [forget], so that a test can see what came before it. */
    var onForget: () -> Unit = {}

    override fun peek(job: StonePictureJob): StonePicture = picture

    override fun ask(
        job: StonePictureJob,
        away: () -> Float,
    ): Flow<StonePicture> {
        asked += job
        return flowOf(picture)
    }

    override suspend fun warm(
        job: StonePictureJob,
        patienceMs: Long,
    ) {
        warmed += job to patienceMs
        withTimeoutOrNull(patienceMs) { warmGate?.await() }
    }

    /** The lights opened, in order. */
    val lit = mutableListOf<StonePictureJob>()

    /** What every light gives; without one the stones stay still. */
    var light: () -> LightSession? = { null }

    override suspend fun openLight(job: StonePictureJob): LightSession? {
        lit += job
        return light()
    }

    /** The births opened, and those made ready, in order. */
    val born = mutableListOf<StonePictureJob>()
    val awaitedBirths = mutableListOf<StoneInputs>()

    /** What every birth gives; without one there is only the picture. */
    var birth: () -> BirthSession? = { null }

    override suspend fun openBirth(job: StonePictureJob): BirthSession? {
        born += job
        return birth()
    }

    override suspend fun prepareBirth(like: StoneInputs) {
        awaitedBirths += like
    }

    override fun prepare(materials: Set<StoneMaterial>) {
        prepared += materials
    }

    override fun forget() = onForget()

    override fun setPaused(paused: Boolean) {
        pauses += paused
    }

    override fun trimMemory() {
        trimCount += 1
    }
}
