package app.pbbls.android.core.data.voice

import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.testing.FakeVoiceAudioFocus
import app.pbbls.android.testing.FakeVoiceEngine
import app.pbbls.android.testing.FakeVoiceEngines
import app.pbbls.android.testing.FakeVoiceFetcher
import app.pbbls.android.testing.FakeVoiceRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * [VoicePlayer], ported from the iOS suite (and `VoicePlayback`'s first-play rule) minus seeking and the sound
 * level, which the machine does not use. Virtual time, a fake engine, fake audio focus and a fake download.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoicePlayerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private inner class Rig(
        private val test: TestScope,
        private val dispatcher: TestDispatcher = StandardTestDispatcher(test.testScheduler),
    ) {
        val focus = FakeVoiceAudioFocus()
        val engines = FakeVoiceEngines()
        val repo = FakeVoiceRepository()
        val fetcher = FakeVoiceFetcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val player =
            VoicePlayer(
                engines = engines,
                focus = focus,
                files = VoiceFileStore(folder.root.resolve("voice"), dispatcher, System::currentTimeMillis),
                repo = repo,
                fetcher = fetcher,
                scope = scope,
            )
        val local: File = folder.newFile("take.m4a").also { it.writeText("stub") }

        val state: VoicePlayerState get() = player.state.value
        val progress: Float get() = player.progress.value
        val finishCount: Int get() = player.finishCount.value
        val engine: FakeVoiceEngine get() = engines.last

        val isAtRest: Boolean get() =
            scope.coroutineContext.job.children
                .none()

        fun loadLocal() {
            player.load(local)
            test.runCurrent()
            assertEquals(VoicePlayerState.Ready, state)
        }

        fun playLocal() {
            loadLocal()
            player.play()
            test.runCurrent()
            assertEquals(VoicePlayerState.Playing, state)
        }

        fun assertSilent() {
            assertNull("audio focus is held", focus.held)
            assertTrue("something plays", engines.engines.none { it.isPlaying })
            assertTrue("work is left running", isAtRest)
        }
    }

    private val note = VoiceNote("v1", "u1/v1/voice.m4a", 10_000)

    private fun playerTest(block: suspend TestScope.(Rig) -> Unit) = runTest { block(Rig(this)) }

    // ---- Loading ----

    @Test
    fun `nothing is fetched before the caller asks`() =
        playerTest { rig ->
            advanceTimeBy(5.seconds)
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(rig.repo.signedUrlRequests.isEmpty())
            assertTrue(rig.fetcher.urls.isEmpty())
        }

    @Test
    fun `a stored voice downloads, then is ready to play from the local copy`() =
        playerTest { rig ->
            rig.player.load(note)
            assertEquals(VoicePlayerState.Loading, rig.state)
            runCurrent()

            assertEquals(VoicePlayerState.Ready, rig.state)
            assertEquals(listOf(note.storagePath), rig.repo.signedUrlRequests)
            assertEquals(listOf(rig.repo.signedUrlResult.getOrThrow()), rig.fetcher.urls)
            assertEquals(rig.fetcher.files, rig.engines.files)
            assertEquals(0f, rig.progress)
            rig.assertSilent()
        }

    @Test
    fun `a stored voice whose signed URL fails is unavailable`() =
        playerTest { rig ->
            rig.repo.signedUrlResult = Result.failure(IOException("gone"))
            rig.player.load(note)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertTrue(rig.fetcher.urls.isEmpty())
            assertTrue(rig.engines.files.isEmpty())
        }

    @Test
    fun `a stored voice whose download fails is unavailable and leaves no file`() =
        playerTest { rig ->
            rig.fetcher.results += IOException("offline")
            rig.player.load(note)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertFalse(
                rig.fetcher.files
                    .single()
                    .exists(),
            )
            rig.assertSilent()
        }

    @Test
    fun `a request that times out is unavailable, not a cancelled load`() =
        playerTest { rig ->
            val timeout: TimeoutCancellationException =
                try {
                    withTimeout(1) { CompletableDeferred<Unit>().await() }
                    error("unreachable")
                } catch (e: TimeoutCancellationException) {
                    e
                }
            rig.fetcher.results += timeout
            rig.player.load(note)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
        }

    @Test
    fun `a file the engine cannot open is unavailable`() =
        playerTest { rig ->
            rig.engines.openError = IOException("corrupt")
            rig.player.load(note)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertFalse(
                rig.fetcher.files
                    .single()
                    .exists(),
            )

            rig.player.load(rig.local)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertTrue("the recording is the caller's", rig.local.exists())
        }

    @Test
    fun `playing an unavailable voice fetches it again and plays`() =
        playerTest { rig ->
            rig.fetcher.results += IOException("offline")
            rig.player.load(note)
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)

            rig.player.toggle()
            assertEquals(VoicePlayerState.Loading, rig.state)
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(2, rig.repo.signedUrlRequests.size)
            assertEquals(2, rig.fetcher.urls.size)
            rig.player.release()
        }

    @Test
    fun `a second failure is unavailable again and can be tried again`() =
        playerTest { rig ->
            rig.fetcher.results += listOf(IOException("offline"), IOException("offline"))
            rig.player.load(note)
            runCurrent()
            rig.player.play()
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            rig.player.play()
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.state)
            rig.player.release()
        }

    @Test
    fun `play during the load plays when ready, a toggle changes nothing`() =
        playerTest { rig ->
            rig.fetcher.gate = CompletableDeferred()
            rig.player.load(note)
            runCurrent()
            rig.player.play()
            rig.player.toggle()
            assertEquals(VoicePlayerState.Loading, rig.state)
            assertNull("focus is only taken to play", rig.focus.held)

            rig.fetcher.gate?.complete(Unit)
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(1, rig.fetcher.urls.size)
            rig.player.release()
        }

    @Test
    fun `a pause during the load takes the play back`() =
        playerTest { rig ->
            rig.fetcher.gate = CompletableDeferred()
            rig.player.load(note)
            rig.player.play()
            runCurrent()
            rig.player.pause()
            rig.fetcher.gate?.complete(Unit)
            runCurrent()
            assertEquals(VoicePlayerState.Ready, rig.state)
            rig.assertSilent()
        }

    @Test
    fun `stopping during a download cancels the load`() =
        playerTest { rig ->
            rig.fetcher.gate = CompletableDeferred()
            rig.player.load(note)
            rig.player.play()
            runCurrent()

            rig.player.stop()
            assertEquals(VoicePlayerState.Idle, rig.state)
            rig.fetcher.gate?.complete(Unit)
            runCurrent()

            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(rig.engines.files.isEmpty())
            assertTrue(rig.focus.requests.isEmpty())
            assertFalse(
                rig.fetcher.files
                    .single()
                    .exists(),
            )
            rig.player.toggle()
            runCurrent()
            assertEquals(VoicePlayerState.Idle, rig.state)
            rig.assertSilent()
        }

    @Test
    fun `stopping while the file opens cancels the load`() =
        playerTest { rig ->
            rig.engines.gate = CompletableDeferred()
            rig.player.load(note)
            rig.player.play()
            runCurrent()
            assertEquals(1, rig.engines.files.size)

            rig.player.stop()
            runCurrent()
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertFalse(
                rig.fetcher.files
                    .single()
                    .exists(),
            )
            rig.assertSilent()
        }

    @Test
    fun `a superseded load never publishes, even when it cannot be cancelled`() =
        playerTest { rig ->
            for (failure in listOf(null, IOException("late"))) {
                val held = CompletableDeferred<Unit>()
                val stubborn =
                    object : VoiceFetching {
                        override suspend fun fetch(
                            url: String,
                            into: File,
                        ) {
                            withContext(NonCancellable) { held.await() }
                            into.writeText("stub")
                            failure?.let { throw it }
                        }
                    }
                val files = VoiceFileStore(folder.root.resolve("late"), StandardTestDispatcher(testScheduler), System::currentTimeMillis)
                val player = VoicePlayer(rig.engines, rig.focus, files, rig.repo, stubborn, rig.scope)
                player.load(note)
                player.play()
                runCurrent()
                player.load(rig.local)
                runCurrent()
                assertEquals(VoicePlayerState.Ready, player.state.value)
                val opened = rig.engines.files.size

                held.complete(Unit)
                runCurrent()
                assertEquals(VoicePlayerState.Ready, player.state.value)
                assertEquals(opened, rig.engines.files.size)
                assertTrue(
                    folder.root
                        .resolve("late")
                        .listFiles()
                        .orEmpty()
                        .isEmpty(),
                )
            }
        }

    @Test
    fun `a local voice is ready without a request and its file is left alone`() =
        playerTest { rig ->
            rig.loadLocal()
            assertEquals(listOf(rig.local), rig.engines.files)
            assertTrue(rig.repo.signedUrlRequests.isEmpty())
            rig.player.release()
            assertTrue(rig.local.exists())
        }

    @Test
    fun `the download goes when a new source loads and on release`() =
        playerTest { rig ->
            rig.player.load(note)
            runCurrent()
            val first = rig.fetcher.files[0]
            assertTrue(first.exists())
            rig.player.load(note)
            assertFalse(first.exists())
            runCurrent()
            val second = rig.fetcher.files[1]
            assertTrue(second.exists())
            rig.player.release()
            assertFalse(second.exists())
        }

    @Test
    fun `toggling before anything is loaded does nothing`() =
        playerTest { rig ->
            rig.player.toggle()
            rig.player.play()
            rig.player.pause()
            runCurrent()
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(rig.focus.requests.isEmpty())
        }

    @Test
    fun `load and play fetches a stored voice, then plays it`() =
        playerTest { rig ->
            rig.player.loadAndPlay(note)
            assertEquals(VoicePlayerState.Loading, rig.state)
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(1, rig.fetcher.urls.size)
            assertEquals(1, rig.engine.playCalls)
            rig.player.release()
        }

    /** On the main thread a load can fail before the call returns: it must not be taken for an older failure. */
    @Test
    fun `load and play tries once, also when the load fails at once`() =
        runTest {
            val rig = Rig(this, UnconfinedTestDispatcher(testScheduler))
            rig.fetcher.results += IOException("offline")
            rig.player.loadAndPlay(note)
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertEquals(1, rig.fetcher.urls.size)

            rig.engines.openError = IOException("corrupt")
            rig.player.loadAndPlay(rig.local)
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertEquals(listOf(rig.local), rig.engines.files)
            rig.assertSilent()
        }

    // ---- Playing ----

    @Test
    fun `toggle plays, pauses and plays again, with focus only while playing`() =
        playerTest { rig ->
            rig.loadLocal()
            rig.player.toggle()
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(VoiceAudioFocus.Use.PLAYBACK, rig.focus.held)
            assertEquals(1, rig.engine.playCalls)

            rig.player.toggle()
            assertEquals(VoicePlayerState.Paused, rig.state)
            runCurrent()
            rig.assertSilent()

            rig.player.toggle()
            assertEquals(VoicePlayerState.Playing, rig.state)
            assertEquals(VoiceAudioFocus.Use.PLAYBACK, rig.focus.held)
            assertEquals(2, rig.engine.playCalls)
            rig.player.release()
        }

    @Test
    fun `playing twice starts once`() =
        playerTest { rig ->
            rig.playLocal()
            rig.player.play()
            assertEquals(1, rig.engine.playCalls)
            rig.player.release()
        }

    @Test
    fun `progress follows the engine every 100 ms while playing`() =
        playerTest { rig ->
            rig.playLocal()
            rig.engine.position = 2_500
            advanceTimeBy(99.milliseconds)
            runCurrent()
            assertEquals(0f, rig.progress)
            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(0.25f, rig.progress)
            rig.engine.position = 12_000
            advanceTimeBy(100.milliseconds)
            runCurrent()
            assertEquals("never past the end", 1f, rig.progress)
            rig.player.release()
        }

    @Test
    fun `no ticker runs unless it plays`() =
        playerTest { rig ->
            rig.loadLocal()
            advanceTimeBy(2.seconds)
            assertEquals(0, rig.engine.positionReads)
            assertTrue(rig.isAtRest)

            rig.player.play()
            advanceTimeBy(1.seconds)
            runCurrent()
            assertEquals(10, rig.engine.positionReads)

            rig.player.pause()
            val reads = rig.engine.positionReads
            advanceTimeBy(2.seconds)
            assertEquals(reads, rig.engine.positionReads)
            assertTrue(rig.isAtRest)
        }

    @Test
    fun `an engine that does not know its length leaves the progress at zero`() =
        playerTest { rig ->
            rig.playLocal()
            rig.engine.durationMs = 0
            rig.engine.position = 2_500
            advanceTimeBy(100.milliseconds)
            runCurrent()
            assertEquals(0f, rig.progress)
            rig.player.release()
        }

    @Test
    fun `pausing keeps the exact progress`() =
        playerTest { rig ->
            rig.playLocal()
            rig.engine.position = 4_000
            rig.player.pause()
            assertEquals(VoicePlayerState.Paused, rig.state)
            assertEquals(0.4f, rig.progress)
        }

    @Test
    fun `finishing by itself returns to ready, rewound, and counts`() =
        playerTest { rig ->
            rig.playLocal()
            rig.engine.position = 9_000
            advanceTimeBy(100.milliseconds)
            runCurrent()
            rig.engine.finish()
            runCurrent()

            assertEquals(VoicePlayerState.Ready, rig.state)
            assertEquals(0f, rig.progress)
            assertEquals(0, rig.engine.position)
            assertEquals(1, rig.finishCount)
            rig.assertSilent()

            rig.player.toggle()
            assertEquals(VoicePlayerState.Playing, rig.state)
            rig.player.release()
        }

    @Test
    fun `the finish counter moves only when the voice ends by itself`() =
        playerTest { rig ->
            rig.playLocal()
            rig.player.stop()
            // The end was already on its way when the user stopped.
            rig.engine.finish()
            rig.player.play()
            rig.player.pause()
            assertEquals(0, rig.finishCount)
            val old = rig.engine
            rig.playLocal()
            old.finish()
            assertEquals(0, rig.finishCount)
            assertEquals(VoicePlayerState.Playing, rig.state)
            rig.player.release()
        }

    @Test
    fun `stopping halts playback, rewinds and gives focus back`() =
        playerTest { rig ->
            rig.playLocal()
            rig.engine.position = 6_000
            advanceTimeBy(100.milliseconds)
            runCurrent()
            rig.player.stop()
            runCurrent()

            assertEquals(VoicePlayerState.Ready, rig.state)
            assertEquals(0f, rig.progress)
            assertEquals(0, rig.engine.position)
            rig.assertSilent()
        }

    @Test
    fun `stopping is safe in every state`() =
        playerTest { rig ->
            rig.player.stop()
            assertEquals(VoicePlayerState.Idle, rig.state)
            rig.repo.signedUrlResult = Result.failure(IOException("gone"))
            rig.player.load(note)
            runCurrent()
            rig.player.stop()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            rig.loadLocal()
            rig.player.stop()
            assertEquals(VoicePlayerState.Ready, rig.state)
        }

    @Test
    fun `clearing forgets the voice, and the next one loads as the first did`() =
        playerTest { rig ->
            rig.playLocal()
            rig.player.clear()
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertTrue(rig.engine.isReleased)
            runCurrent()
            rig.assertSilent()
            rig.player.play()
            runCurrent()
            assertEquals("nothing is left to play", VoicePlayerState.Idle, rig.state)
            rig.loadLocal()
        }

    @Test
    fun `loading a new source stops the old one first`() =
        playerTest { rig ->
            rig.playLocal()
            val old = rig.engine
            rig.engine.position = 5_000
            rig.player.pause()
            rig.player.play()
            rig.player.load(note)

            assertTrue(old.isReleased)
            assertNull(rig.focus.held)
            assertEquals(0f, rig.progress)
            runCurrent()
            assertEquals("it waits for a play", VoicePlayerState.Ready, rig.state)
            rig.assertSilent()
        }

    @Test
    fun `losing audio focus pauses, and play resumes`() =
        playerTest { rig ->
            rig.playLocal()
            rig.focus.lose()
            runCurrent()
            assertEquals(VoicePlayerState.Paused, rig.state)
            rig.assertSilent()
            rig.player.play()
            assertEquals(VoicePlayerState.Playing, rig.state)
            rig.player.release()
        }

    @Test
    fun `refused audio focus leaves the voice ready`() =
        playerTest { rig ->
            rig.loadLocal()
            rig.focus.isGranted = false
            rig.player.toggle()
            runCurrent()
            assertEquals(VoicePlayerState.Ready, rig.state)
            assertEquals(0, rig.engine.playCalls)
            rig.assertSilent()
        }

    @Test
    fun `an engine that stops on its own leaves the voice paused`() =
        playerTest { rig ->
            rig.playLocal()
            rig.engine.isPlaying = false
            advanceTimeBy(100.milliseconds)
            runCurrent()
            assertEquals("the end may be on its way", VoicePlayerState.Playing, rig.state)
            advanceTimeBy(100.milliseconds)
            runCurrent()
            assertEquals(VoicePlayerState.Paused, rig.state)
            rig.assertSilent()
        }

    @Test
    fun `an engine that fails while playing is unavailable, and play loads it again`() =
        playerTest { rig ->
            rig.player.load(note)
            runCurrent()
            rig.player.play()
            val broken = rig.engine
            broken.fail()
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            assertEquals(0f, rig.progress)
            assertTrue(broken.isReleased)
            rig.assertSilent()

            rig.player.play()
            runCurrent()
            assertEquals(VoicePlayerState.Playing, rig.state)
            rig.player.release()
        }

    @Test
    fun `an engine that will not start is unavailable, with focus back`() =
        playerTest { rig ->
            rig.loadLocal()
            rig.engine.starts = false
            rig.player.play()
            runCurrent()
            assertEquals(VoicePlayerState.Unavailable, rig.state)
            rig.assertSilent()
        }

    // ---- Release ----

    @Test
    fun `release silences a playing voice before it returns`() =
        playerTest { rig ->
            rig.playLocal()
            rig.player.release()
            assertTrue(rig.engine.isReleased)
            assertNull(rig.focus.held)
            assertEquals(VoicePlayerState.Idle, rig.state)
            runCurrent()
            rig.assertSilent()
        }

    @Test
    fun `release during a load attaches nothing, and nothing loads after it`() =
        playerTest { rig ->
            rig.engines.gate = CompletableDeferred()
            rig.player.load(note)
            rig.player.play()
            runCurrent()
            rig.player.release()
            rig.player.release()
            rig.engines.gate?.complete(Unit)
            rig.player.load(rig.local)
            runCurrent()
            assertEquals(VoicePlayerState.Idle, rig.state)
            assertEquals(1, rig.engines.files.size)
            rig.assertSilent()
        }
}
