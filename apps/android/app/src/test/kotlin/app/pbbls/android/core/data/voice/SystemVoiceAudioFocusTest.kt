package app.pbbls.android.core.data.voice

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** [SystemVoiceAudioFocus] against Robolectric's `AudioManager`: what is asked for, what counts as losing it, and that it is given back. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SystemVoiceAudioFocusTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val audio = shadowOf(application.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    private val focus = SystemVoiceAudioFocus(application)
    private var losses = 0

    private fun request(use: VoiceAudioFocus.Use): Boolean = focus.request(use) { losses += 1 }

    private val asked: AudioFocusRequest get() = audio.lastAudioFocusRequest.audioFocusRequest

    private fun change(value: Int) = audio.lastAudioFocusRequest.listener.onAudioFocusChange(value)

    private fun unplug() {
        application.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        shadowOf(application.mainLooper).idle()
    }

    @Test
    fun `recording silences the others, playing only pauses them`() {
        assertTrue(request(VoiceAudioFocus.Use.RECORDING))
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE, asked.focusGain)

        assertTrue(request(VoiceAudioFocus.Use.PLAYBACK))
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, asked.focusGain)
        assertEquals(AudioAttributes.USAGE_MEDIA, asked.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SPEECH, asked.audioAttributes.contentType)
    }

    @Test
    fun `a refusal holds nothing`() {
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        assertFalse(request(VoiceAudioFocus.Use.PLAYBACK))
        unplug()
        assertEquals(0, losses)
        focus.abandon()
        assertNull(audio.lastAbandonedAudioFocusRequest)
    }

    /** TalkBack asks for ducking each time it speaks, so right after a key is pressed. */
    @Test
    fun `a loss for good or for a moment both stop a take and a voice, ducking stops neither`() {
        for (use in VoiceAudioFocus.Use.entries) {
            losses = 0
            request(use)
            assertFalse("$use", asked.willPauseWhenDucked())
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            change(AudioManager.AUDIOFOCUS_GAIN)
            assertEquals("$use", 0, losses)
            change(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            assertEquals("$use", 1, losses)
            change(AudioManager.AUDIOFOCUS_LOSS)
            assertEquals("$use", 2, losses)
        }
    }

    @Test
    fun `headphones going stop a voice that plays, not a recording`() {
        request(VoiceAudioFocus.Use.RECORDING)
        unplug()
        assertEquals(0, losses)

        request(VoiceAudioFocus.Use.PLAYBACK)
        unplug()
        assertEquals(1, losses)
    }

    @Test
    fun `abandoning gives back the request, once, and hears nothing more`() {
        request(VoiceAudioFocus.Use.PLAYBACK)
        val request = asked
        focus.abandon()
        focus.abandon()
        assertSame(request, audio.lastAbandonedAudioFocusRequest)

        change(AudioManager.AUDIOFOCUS_LOSS)
        unplug()
        assertEquals(0, losses)
    }

    @Test
    fun `a change meant for the previous request is ignored`() {
        request(VoiceAudioFocus.Use.RECORDING)
        val late = audio.lastAudioFocusRequest.listener
        request(VoiceAudioFocus.Use.RECORDING)
        late.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(0, losses)
    }
}
