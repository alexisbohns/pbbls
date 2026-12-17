package app.pbbls.android.core.data.voice

import android.content.Context
import app.pbbls.android.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Makes the recorder and the player a ViewModel owns: they live in its scope and hold platform resources, so they
 * cannot be injected themselves. The ViewModel releases both in `onCleared`. The scope is a main-thread one.
 */
interface VoiceMachineFactory {
    fun recorder(scope: CoroutineScope): VoiceRecorder

    fun player(scope: CoroutineScope): VoicePlayer
}

/** The real microphone, speaker and download. */
@Singleton
class SystemVoiceMachineFactory
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val files: VoiceFileStore,
        private val repo: VoiceRepositing,
        private val fetcher: VoiceFetcher,
        @IoDispatcher private val io: CoroutineDispatcher,
    ) : VoiceMachineFactory {
        override fun recorder(scope: CoroutineScope) =
            VoiceRecorder(SystemVoiceCapture(context), SystemVoiceAudioFocus(context), files, scope, io)

        override fun player(scope: CoroutineScope) =
            VoicePlayer(SystemVoiceEngine, SystemVoiceAudioFocus(context), files, repo, fetcher, scope)
    }
