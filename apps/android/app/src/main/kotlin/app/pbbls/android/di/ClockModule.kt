package app.pbbls.android.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlin.time.TimeSource

/** The clock of what waits for a screen to settle. On its own so that a test can replace it. */
@Module
@InstallIn(SingletonComponent::class)
object ClockModule {
    @Provides
    fun provideTimeSource(): TimeSource = TimeSource.Monotonic
}
