package app.pbbls.android.features.path.objects

import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleSkinFixtures
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectStubs
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import app.pbbls.android.features.path.spine.logic.CardSizes
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Ports of iOS `ClassicObjectTests` "The seeded open", "Aspect" and "Forms". */
class ClassicObjectTest {
    // supabase-kt's default decoder configuration.
    private val json = Json { ignoreUnknownKeys = true }

    private fun snapshot(
        intensity: Int,
        ratio: Float?,
    ): MomentObjectSnapshot =
        ObjectSnapshots.snapshot(
            photo = ratio != null,
            words = false,
            voice = false,
            intensity = intensity,
            positiveness = 0,
            ratio = ratio,
        )

    @Test
    fun `classic is registered under its own spec`() {
        assertSame(MomentObjects.CLASSIC, ClassicObject.spec)
        assertSame(ClassicObject, MomentObjectDrawings.of(MomentObjects.CLASSIC))
    }

    @Test
    fun `a seeded open keeps the model the Path drew`() {
        for (skin in listOf("null", "\"classic\"", "\"future-model\"", "\"test-words\"")) {
            val row = json.decodeFromString<List<PathMoment>>(PebbleSkinFixtures.pathRow(skin)).single()
            val detail = json.decodeFromString<MomentDetail>(PebbleSkinFixtures.detailRow(skin))
            val registry = MomentObjectStubs.registry
            val onPath = MomentObjects.resolve(row.pebble?.skin, MomentObjectSnapshot.from(row, null), registry)
            val opened = MomentObjects.resolve(detail.pebble?.skin, MomentObjectSnapshot.from(detail, null), registry)
            assertEquals("skin $skin", onPath, opened)
        }
    }

    @Test
    fun `classic's aspect is the Spine card's at its intensity's cap`() {
        for (intensity in 1..3) {
            for (ratio in listOf(2f / 3f, 1f, 16f / 9f, null)) {
                val size = CardSizes.size(intensity, ratio, Float.MAX_VALUE)
                val aspect = ClassicObject.aspect(snapshot(intensity, ratio))
                assertTrue("intensity $intensity ratio $ratio", abs(aspect - size.width / size.height) < 1e-4f)
            }
        }
    }

    @Test
    fun `a portrait photo makes a taller card than a landscape one`() {
        val portrait = ClassicObject.aspect(snapshot(2, 2f / 3f))
        val square = ClassicObject.aspect(snapshot(2, null))
        val landscape = ClassicObject.aspect(snapshot(2, 16f / 9f))
        assertTrue(portrait < square)
        assertTrue(square < landscape)
    }

    @Test
    fun `units by form`() {
        assertEquals(4.dp, ClassicObject.u(280.dp, MomentObjectForm.PATH))
        assertEquals(4.4.dp, ClassicObject.u(400.dp, MomentObjectForm.PATH))
        assertEquals(5.dp, ClassicObject.u(350.dp, MomentObjectForm.OPENED))
        // The opened form is not capped.
        assertTrue(ClassicObject.u(440.dp, MomentObjectForm.OPENED) > 4.4.dp)
    }

    @Test
    fun `a moment with no pebble is drawn as a bare card moment`() {
        val bare = ObjectSnapshots.snapshot(photo = true, words = false, voice = true, pebble = false)
        val moment = bare.toCardMoment()
        assertEquals(bare.momentId, moment.id)
        assertEquals(null, moment.pebble)
        assertEquals(bare.photoPath, moment.firstSnapPath)
        assertTrue(moment.hasVoice)
        assertEquals(bare.happenedAt, moment.happenedAt.toInstant())
    }

    @Test
    fun `the card moment keeps the second emotion`() {
        val second = EmotionRef(id = "e-2", slug = "disgusted", name = "Disgust")
        val s = ObjectSnapshots.snapshot(photo = false, words = false, voice = false).copy(secondaryEmotion = second)

        assertEquals(second, s.toCardMoment().pebble?.secondaryEmotion)
    }

    @Test
    fun `a pebble's content reaches the card moment`() {
        val s = ObjectSnapshots.snapshot(photo = false, words = false, voice = false, intensity = 3, positiveness = -1)
        val pebble = s.toCardMoment().pebble
        assertNotNull(pebble)
        assertEquals(s.pebbleId, pebble!!.id)
        assertEquals(3, pebble.intensity)
        assertEquals(-1, pebble.positiveness)
        assertTrue(pebble.souls.isEmpty())
    }
}
