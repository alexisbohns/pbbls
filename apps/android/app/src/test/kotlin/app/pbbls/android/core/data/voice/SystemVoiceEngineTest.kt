package app.pbbls.android.core.data.voice

import android.app.Application
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.io.IOException
import java.time.Duration

/**
 * [SystemVoiceEngine] against Robolectric's `MediaPlayer`, which keeps the documented states, throws on a call made in
 * the wrong one and runs a clock instead of sound.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SystemVoiceEngineTest {
    private val file = File("/cache/voice/take.m4a")
    private val source = DataSource.toDataSource(file.path)
    private val looper = shadowOf(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val opened = CompletableDeferred<VoiceEngine>()
    private val players = mutableListOf<ShadowMediaPlayer>()
    private var finishes = 0
    private var failures = 0

    private val shadow: ShadowMediaPlayer get() = players.single()

    @Before
    fun prepare() {
        ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo(10_000, 20))
        ShadowMediaPlayer.setCreateListener { _: MediaPlayer, shadow: ShadowMediaPlayer ->
            shadow.invalidStateBehavior = ShadowMediaPlayer.InvalidStateBehavior.ASSERT
            players += shadow
        }
    }

    @After
    fun reset() {
        ShadowMediaPlayer.resetStaticState()
    }

    private fun opening(): Job =
        scope.launch {
            try {
                opened.complete(SystemVoiceEngine.open(file, { finishes += 1 }, { failures += 1 }))
            } catch (e: IOException) {
                opened.completeExceptionally(e)
            }
        }

    private fun open(): VoiceEngine {
        opening()
        looper.idleFor(Duration.ofMillis(50))
        return opened.getCompleted()
    }

    @Test
    fun `it opens prepared, as speech on the media volume, and knows its length`() {
        val engine = open()
        assertEquals(10_000, engine.durationMs)
        assertFalse(engine.isPlaying)
        assertEquals(ShadowMediaPlayer.State.PREPARED, shadow.state)
        assertEquals(AudioAttributes.USAGE_MEDIA, shadow.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SPEECH, shadow.audioAttributes.contentType)
    }

    @Test
    fun `every transport call is legal in every state it can meet`() {
        val engine = open()
        // Pausing or rewinding a voice that never started is an error on MediaPlayer itself.
        engine.pause()
        engine.rewind()
        looper.idle()
        assertTrue(engine.play())
        assertTrue(engine.isPlaying)
        looper.idleFor(Duration.ofSeconds(3))
        assertEquals(3_000, engine.positionMs)
        engine.pause()
        engine.pause()
        assertFalse(engine.isPlaying)
        engine.rewind()
        looper.idle()
        assertEquals(0, engine.positionMs)
        assertTrue(engine.play())
        looper.idleFor(Duration.ofSeconds(11))
        assertEquals(1, finishes)
        assertEquals(ShadowMediaPlayer.State.PLAYBACK_COMPLETED, shadow.state)
        engine.pause()
        engine.rewind()
        looper.idle()
        assertTrue("it plays again after its end", engine.play())
        engine.release()
        engine.release()
        assertEquals(ShadowMediaPlayer.State.END, shadow.state)
        assertEquals(0, failures)
    }

    @Test
    fun `a file that cannot be read fails to open and is released`() {
        ShadowMediaPlayer.addException(source, IOException("no such file"))
        opening()
        looper.idle()
        assertTrue(opened.getCompletionExceptionOrNull() is IOException)
        assertEquals(ShadowMediaPlayer.State.END, shadow.state)
    }

    @Test
    fun `an error while preparing fails to open and is released`() {
        ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo(10_000, -1))
        opening()
        looper.idle()
        shadow.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        looper.idle()
        assertTrue(opened.getCompletionExceptionOrNull() is IOException)
        assertEquals(0, failures)
        assertEquals(ShadowMediaPlayer.State.END, shadow.state)
    }

    @Test
    fun `an error after opening is reported once, and not as the end`() {
        val engine = open()
        engine.play()
        shadow.invokeErrorListener(MediaPlayer.MEDIA_ERROR_SERVER_DIED, 0)
        looper.idle()
        assertEquals(1, failures)
        assertEquals(0, finishes)
        // MediaPlayer answers a call on a broken player with the same error again, or throws: neither reaches the owner's call.
        shadow.invalidStateBehavior = ShadowMediaPlayer.InvalidStateBehavior.EMULATE
        engine.play()
        looper.idle()
        assertEquals(2, failures)
        engine.pause()
        engine.rewind()
        engine.release()
    }

    @Test
    fun `cancelling while it prepares releases the player`() {
        ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo(10_000, -1))
        val load = opening()
        looper.idle()
        assertEquals(ShadowMediaPlayer.State.PREPARING, shadow.state)
        load.cancel()
        assertEquals(ShadowMediaPlayer.State.END, shadow.state)
        looper.idle()
        assertFalse(opened.isCompleted)
    }

    @Test
    fun `cancelling after it prepared, before the load resumes, releases the player`() {
        ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo(10_000, -1))
        val load = opening()
        looper.idle()
        shadow.invokePreparedListener()
        load.cancel()
        looper.idle()
        assertFalse(opened.isCompleted)
        assertEquals(ShadowMediaPlayer.State.END, shadow.state)
    }
}
