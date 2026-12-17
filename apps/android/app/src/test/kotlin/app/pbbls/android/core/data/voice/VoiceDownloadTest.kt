package app.pbbls.android.core.data.voice

import android.app.Application
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.testing.FakeVoiceAudioFocus
import app.pbbls.android.testing.FakeVoiceEngines
import app.pbbls.android.testing.FakeVoiceRepository
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/** [VoicePlayer] over the real [VoiceFetcher]: what a load that does not succeed leaves on disk and in the log. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class VoiceDownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory get() = folder.root.resolve("voice")
    private val secret = "signed-secret"
    private val signed = "https://fake.supabase.test/storage/v1/object/sign/pebbles-voice/u/v/voice.m4a?token=$secret"
    private val note = VoiceNote("v", "u/v/voice.m4a", 10_000)
    private val engines = FakeVoiceEngines()

    private fun files() = directory.listFiles().orEmpty().toList()

    /** Everything, HTTP included, runs on the test's scheduler. [afterIo] follows each block of I/O, before its caller resumes. */
    private fun TestScope.player(
        signedUrl: Result<String> = Result.success(signed),
        afterIo: () -> Unit = {},
        answer: suspend MockRequestHandleScope.() -> HttpResponseData,
    ): VoicePlayer {
        val main = StandardTestDispatcher(testScheduler)
        val io =
            object : CoroutineDispatcher() {
                override fun dispatch(
                    context: CoroutineContext,
                    block: Runnable,
                ) = main.dispatch(context) {
                    block.run()
                    afterIo()
                }
            }
        val http =
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = main
                    addHandler { answer() }
                },
            )
        return VoicePlayer(
            engines = engines,
            focus = FakeVoiceAudioFocus(),
            files = VoiceFileStore(directory, main, System::currentTimeMillis),
            repo = FakeVoiceRepository().also { it.signedUrlResult = signedUrl },
            fetcher = VoiceFetcher(io) { http },
            scope = CoroutineScope(SupervisorJob() + main),
        )
    }

    @Test
    fun `a download cancelled while it waits leaves no file`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            var asked = false
            val player =
                player {
                    asked = true
                    answer.await()
                    respond(ByteArray(64))
                }
            player.load(note)
            runCurrent()
            assertTrue(asked)
            player.stop()
            answer.complete(Unit)
            runCurrent()

            assertEquals(VoicePlayerState.Idle, player.state.value)
            assertEquals(emptyList<Any>(), files())
        }

    @Test
    fun `a download cancelled just after it was written leaves no file`() =
        runTest {
            lateinit var player: VoicePlayer
            var wasWritten = false
            player =
                player(
                    afterIo = {
                        if (!wasWritten && files().any { it.length() > 0 }) {
                            wasWritten = true
                            player.stop()
                        }
                    },
                ) { respond(ByteArray(64)) }
            player.load(note)
            runCurrent()

            assertTrue(wasWritten)
            assertEquals(VoicePlayerState.Idle, player.state.value)
            assertEquals(emptyList<Any>(), files())
            assertTrue(engines.files.isEmpty())
        }

    @Test
    fun `a failed load logs neither the signed URL nor an exception holding it`() =
        runTest {
            val leaky = IOException("failed: $signed", IllegalStateException(signed))
            val failures =
                listOf(
                    player(Result.failure(leaky)) { respond(ByteArray(0)) },
                    player { throw leaky },
                    player { respond("no", HttpStatusCode.BadRequest) },
                )
            for (player in failures) {
                ShadowLog.reset()
                player.load(note)
                runCurrent()
                assertEquals(VoicePlayerState.Unavailable, player.state.value)

                val logs = ShadowLog.getLogs()
                assertTrue("the failure is logged", logs.any { it.tag == "voice-player" })
                logs.forEach { log ->
                    assertFalse(log.msg, log.msg.contains(secret))
                    assertFalse(
                        "${log.throwable}",
                        log.throwable
                            ?.stackTraceToString()
                            .orEmpty()
                            .contains(secret),
                    )
                }
                assertEquals(emptyList<Any>(), files())
            }
        }
}
