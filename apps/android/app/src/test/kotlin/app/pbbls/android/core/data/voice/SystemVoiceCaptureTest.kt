package app.pbbls.android.core.data.voice

import android.app.Application
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.ShadowMediaRecorder
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * [SystemVoiceCapture] against Robolectric's `MediaRecorder`, which refuses calls out of their documented order but
 * records nothing: this pins the sequence, the settings and what is closed when, not the sound.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [SystemVoiceCaptureTest.RecorderShadow::class])
class SystemVoiceCaptureTest {
    /** `MediaRecorder` with a failure armed, and the last instance made. */
    @Implements(MediaRecorder::class)
    class RecorderShadow : ShadowMediaRecorder() {
        @Implementation
        public override fun setAudioSource(audioSource: Int) {
            last = this
            super.setAudioSource(audioSource)
        }

        @Implementation
        public override fun prepare() {
            duringPrepare?.invoke()
            super.prepare()
        }

        @Implementation
        public override fun start() {
            startError?.let { throw it }
            super.start()
        }

        @Implementation
        public override fun stop() {
            stopError?.let { throw it }
            super.stop()
        }

        companion object {
            var last: RecorderShadow? = null
            var startError: RuntimeException? = null
            var stopError: RuntimeException? = null
            var duringPrepare: (() -> Unit)? = null
        }
    }

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val capture = SystemVoiceCapture(context)
    private val file by lazy { folder.root.resolve("take.m4a") }
    private var ends = 0

    private val recorder: RecorderShadow get() = checkNotNull(RecorderShadow.last)

    @Before
    fun clear() {
        RecorderShadow.last = null
        RecorderShadow.startError = null
        RecorderShadow.stopError = null
        RecorderShadow.duringPrepare = null
    }

    private fun begin() = capture.begin(file, VoiceLimits.MAX_MS) { ends += 1 }

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        val thrown = runCatching(block).exceptionOrNull()
        assertTrue("expected ${T::class.simpleName}, got $thrown", thrown is T)
    }

    @Test
    fun `it records mono AAC in MP4 with the platform's own cap`() {
        begin()
        assertEquals(ShadowMediaRecorder.STATE_RECORDING, recorder.state)
        assertEquals(MediaRecorder.AudioSource.MIC, recorder.audioSource)
        assertEquals(MediaRecorder.OutputFormat.MPEG_4, recorder.outputFormat)
        assertEquals(MediaRecorder.AudioEncoder.AAC, recorder.audioEncoder)
        assertEquals(1, recorder.audioChannels)
        assertEquals(22_050, recorder.audioSamplingRate)
        assertEquals(48_000, recorder.audioEncodingBitRate)
        assertEquals(60_000, recorder.maxDuration)
    }

    @Test
    fun `the length is the file's own, and the microphone is released`() {
        ShadowMediaMetadataRetriever.addMetadata(file.path, MediaMetadataRetriever.METADATA_KEY_DURATION, "4321")
        begin()
        assertEquals(4_321, capture.end())
        assertEquals(ShadowMediaRecorder.STATE_RELEASED, recorder.state)
    }

    @Test
    fun `a file that does not say its length is measured by the clock`() {
        begin()
        ShadowSystemClock.advanceBy(Duration.ofMillis(2_500))
        assertEquals(2_500, capture.end())
    }

    @Test
    fun `a stop the encoder refuses is thrown, with the microphone released`() {
        begin()
        RecorderShadow.stopError = RuntimeException("stop failed: -1007")
        assertThrows<RuntimeException> { capture.end() }
        assertEquals(ShadowMediaRecorder.STATE_RELEASED, recorder.state)
        // And the next take can open it.
        RecorderShadow.stopError = null
        begin()
        assertEquals(ShadowMediaRecorder.STATE_RECORDING, recorder.state)
    }

    @Test
    fun `a start that fails is thrown, with the microphone released`() {
        RecorderShadow.startError = RuntimeException("start failed: -38")
        assertThrows<RuntimeException> { begin() }
        assertEquals(ShadowMediaRecorder.STATE_RELEASED, recorder.state)
        assertThrows<IllegalStateException> { capture.end() }
    }

    @Test
    fun `only the limit and an error report the end`() {
        begin()
        recorder.infoListener.onInfo(null, MediaRecorder.MEDIA_RECORDER_INFO_UNKNOWN, 0)
        assertEquals(0, ends)
        recorder.infoListener.onInfo(null, MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED, 0)
        assertEquals(1, ends)
        recorder.errorListener.onError(null, MediaRecorder.MEDIA_RECORDER_ERROR_UNKNOWN, 0)
        assertEquals(2, ends)
    }

    @Test
    fun `release closes a running take and nothing opens afterwards`() {
        begin()
        val running = recorder
        capture.release()
        assertEquals(ShadowMediaRecorder.STATE_RELEASED, running.state)

        RecorderShadow.last = null
        assertThrows<IllegalStateException> { begin() }
        assertNull("no recorder is even made", RecorderShadow.last)
        capture.release()
    }

    @Test
    fun `release waits for a microphone that is opening and closes it`() {
        val opening = CountDownLatch(1)
        val mayOpen = CountDownLatch(1)
        RecorderShadow.duringPrepare = {
            opening.countDown()
            mayOpen.await(5, TimeUnit.SECONDS)
        }
        val io = thread { begin() }
        assertTrue(opening.await(5, TimeUnit.SECONDS))
        val releasing = thread { capture.release() }
        releasing.join(100)
        assertTrue("release has to wait", releasing.isAlive)

        mayOpen.countDown()
        io.join(5_000)
        releasing.join(5_000)
        assertFalse(releasing.isAlive)
        assertEquals(ShadowMediaRecorder.STATE_RELEASED, recorder.state)
    }
}
