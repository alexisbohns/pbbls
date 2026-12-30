package app.pbbls.android.testing

import androidx.compose.ui.graphics.ImageBitmap
import app.pbbls.android.core.common.stones.StoneBirth
import app.pbbls.android.core.common.stones.StoneBirthClock
import app.pbbls.android.core.common.stones.StoneBirthFeel
import app.pbbls.android.core.common.stones.StoneBirthFilm
import app.pbbls.android.core.data.stones.BirthSession
import kotlinx.coroutines.CompletableDeferred

/** A birth of 3 s that says what was asked of it. */
class FakeBirth : BirthSession {
    override val film =
        StoneBirthFilm(
            StoneBirth.DAWN,
            StoneBirthClock(emptyList(), 1.0, 1.0, 3.0, emptyList(), 0.02, emptyList()),
            StoneBirthFeel(listOf(StoneBirthFeel.Tap(at = 1.0, force = 1.0, edge = 1.0)), emptyList()),
        )
    val draws = mutableListOf<Double>()
    var closes = 0
        private set
    var failure: Exception? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun draw(seconds: Double): ImageBitmap {
        gate?.await()
        failure?.let { throw it }
        draws += seconds
        return ImageBitmap(1, 1)
    }

    override fun close() {
        closes++
    }
}
