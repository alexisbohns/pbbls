package app.pbbls.android.di

import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.data.cloth.ClothStudios
import app.pbbls.android.core.data.cloth.seatsOnTheirDays
import app.pbbls.android.core.data.stones.StoneGlException
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/*
 * PLACEHOLDER: the painter, the letters and the ring are written elsewhere. Replace this whole file when they are
 * joined: `ClothStudios` by `GlClothStudios`, `ClothNames` by `ClothLetters`, `clothRing` by `::ringOf`.
 */

/** PLACEHOLDER for `ringOf`: each stone on its day. */
val clothRing: (List<RingPebble>) -> List<ClothSeat> = ::seatsOnTheirDays

@Module
@InstallIn(SingletonComponent::class)
object ClothEngineBindings {
    /** PLACEHOLDER: no studio opens, so every picture not already kept fails. */
    @Provides
    fun clothStudios(): ClothStudios = ClothStudios { throw StoneGlException("no cloth painter yet", lost = false) }

    /** PLACEHOLDER: names are left whole and measure nothing. */
    @Provides
    fun clothNames(): ClothNames =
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
}
