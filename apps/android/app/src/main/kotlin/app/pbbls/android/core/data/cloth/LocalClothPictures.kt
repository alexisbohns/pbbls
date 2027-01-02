package app.pbbls.android.core.data.cloth

import androidx.compose.runtime.staticCompositionLocalOf
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * CompositionLocal for [ClothPicturing], one of five permanent ones: cloth is read where it is drawn. Without a
 * provider nothing is ever drawn, names measure nothing and the stones sit on their days, so previews stay still.
 */
val LocalClothPictures = staticCompositionLocalOf<ClothPicturing> { NoClothPictures }

private object NoClothPictures : ClothPicturing {
    override val names: ClothNames =
        object : ClothNames {
            override fun sewn(
                name: String,
                size: Double,
                widest: Double,
            ) = name

            override fun width(
                text: String,
                size: Double,
            ) = 0.0
        }

    override val era = 0

    override fun peek(job: ClothJob): ClothPicture = ClothPicture.Waiting

    override fun ask(job: ClothJob): Flow<ClothPicture> = flowOf(ClothPicture.Waiting)

    override suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat> = seatsOnTheirDays(pebbles)

    override fun prepare() = Unit

    override fun forget() = Unit

    override fun sessionStarted() = Unit

    override fun setPaused(paused: Boolean) = Unit

    override fun trimMemory() = Unit
}
