package app.pbbls.android.testing

import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.ClothPictureStoring
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.stones.StonePictureStoring
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A [ClothPicturing] with no picture unless [picture] is set, that says what the app told it. */
class FakeClothPictures : ClothPicturing {
    /** What every piece gets. */
    var picture: ClothPicture = ClothPicture.Waiting

    /** The pictures asked for, in order. */
    val asked = mutableListOf<ClothJob>()

    /** What every month's stones get. */
    var seating: (List<RingPebble>) -> List<ClothSeat> = { emptyList() }

    /** Every name is sewn whole, each sign half as wide as its size. */
    override var names: ClothNames =
        object : ClothNames {
            override fun sewn(
                name: String,
                size: Double,
                widest: Double,
            ) = name

            override fun width(
                text: String,
                size: Double,
            ) = text.length * size / 2
        }

    /** The pauses asked for, in order. */
    val pauses = mutableListOf<Boolean>()

    var trimCount = 0
        private set

    /** Run at each [forget] and [sessionStarted], so that a test can see what came before. */
    var onForget: () -> Unit = {}
    var onSessionStarted: () -> Unit = {}

    override var era = 0

    override fun peek(job: ClothJob): ClothPicture = picture

    override fun ask(job: ClothJob): Flow<ClothPicture> {
        asked += job
        return flowOf(picture)
    }

    override suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat> = seating(pebbles)

    override fun forget() = onForget()

    override fun sessionStarted() = onSessionStarted()

    /** How often a page asked for the programs. */
    var prepareCount = 0
        private set

    override fun prepare() {
        prepareCount += 1
    }

    override fun setPaused(paused: Boolean) {
        pauses += paused
    }

    override fun trimMemory() {
        trimCount += 1
    }
}

/** In-memory [ClothPictureStoring]: [FakeStonePictureStore]'s, which holds the same contract. */
class FakeClothPictureStore(
    val kept: FakeStonePictureStore = FakeStonePictureStore(),
) : ClothPictureStoring,
    StonePictureStoring by kept {
    val clearAllCount get() = kept.clearAllCount
}
