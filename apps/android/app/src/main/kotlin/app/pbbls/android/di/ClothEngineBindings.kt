package app.pbbls.android.di

import android.content.Context
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.common.cloth.ringOf
import app.pbbls.android.core.data.cloth.ClothLetters
import app.pbbls.android.core.data.cloth.ClothStudios
import app.pbbls.android.core.data.cloth.GlClothStudios
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

/** Where the stones of a month sit. */
val clothRing: (List<RingPebble>) -> List<ClothSeat> = ::ringOf

/** The engine of the cloth: what draws it, and what measures its names. */
@Module
@InstallIn(SingletonComponent::class)
object ClothEngineBindings {
    @Provides
    @Singleton
    fun clothStudios(
        @ApplicationContext context: Context,
        @ClothDispatcher thread: CoroutineDispatcher,
    ): ClothStudios = GlClothStudios(context, thread)

    @Provides
    @Singleton
    fun clothNames(
        @ApplicationContext context: Context,
    ): ClothNames = ClothLetters(context)
}
