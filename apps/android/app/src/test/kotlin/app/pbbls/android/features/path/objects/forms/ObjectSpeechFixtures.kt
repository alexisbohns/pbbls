package app.pbbls.android.features.path.objects.forms

import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.ObjectSoul
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

/** iOS `ObjectSpeechTests`' fixture: Sunday 12 July 2026, 22:40 in Paris, eight named souls to take from. */
internal object ObjectSpeechFixtures {
    val paris: ZoneId = ZoneId.of("Europe/Paris")
    val date = ZonedDateTime.of(2026, 7, 12, 22, 40, 0, 0, paris).toInstant()
    val names = listOf("Ana", "Elio", "Nour", "Mara", "Bruno", "Ines", "Yann", "Lou")

    fun snapshot(
        name: String?,
        souls: Int = 2,
        excerpt: String? = null,
        emotion: Boolean = true,
        slug: String = "test-joy",
        soulNames: List<String> = names,
    ): MomentObjectSnapshot =
        MomentObjectSnapshot(
            momentId = UUID.randomUUID().toString(),
            pebbleId = UUID.randomUUID().toString(),
            name = name,
            happenedAt = date,
            photoPath = null,
            photoRatio = null,
            excerpt = excerpt,
            hasVoice = false,
            intensity = 2,
            positiveness = 1,
            emotion = if (emotion) EmotionRef(UUID.randomUUID().toString(), slug, "Joy") else null,
            secondaryEmotion = null,
            glyph = null,
            souls = soulNames.take(souls).map { ObjectSoul(UUID.randomUUID().toString(), it) },
        )
}
