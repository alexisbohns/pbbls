package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The invariant of the opened page's first frames, over every kind of moment and with the real models: the page seeded
 * with the Path's pressed moment draws the very model and snapshot the Path drew, and once the load lands it draws the
 * same model (a card changed elsewhere is the only way it may differ). A seeded detail built from less than the Path knew
 * (a voice note it cannot have) would resolve another proposal: a cassette flew in as a tag.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w900dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeededPageInvariantTest {
    @get:Rule
    val compose = createComposeRule()

    /** What the real model was asked to draw, recorded as it draws: the model's spec and the snapshot it got. */
    private class Spy(
        private val real: MomentObject,
        private val seen: MutableList<Pair<String, MomentObjectSnapshot>>,
    ) : MomentObject {
        override val spec: MomentObjectSpec = real.spec

        override fun aspect(snapshot: MomentObjectSnapshot): Float = real.aspect(snapshot)

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            seen += spec.slug to snapshot
            real.Draw(snapshot, width, context, modifier)
        }
    }

    private class Kind(
        val name: String,
        val moment: PathMoment,
        val ratio: Float?,
    )

    private fun moment(
        id: String,
        name: String? = "Morning walk",
        skin: String? = null,
        photo: Boolean = false,
        words: String? = null,
        voice: Boolean = false,
    ) = UiFixtures.pathMoment(id = id, name = name, firstSnapPath = if (photo) "user/snap-$id" else null).let {
        it.copy(pebble = it.pebble?.copy(skin = skin), excerpt = words, hasVoice = voice)
    }

    private fun bare(
        id: String,
        photo: Boolean = false,
        words: String? = null,
        voice: Boolean = false,
    ) = moment(id, photo = photo, words = words, voice = voice).copy(pebble = null)

    private val kinds =
        listOf(
            Kind("a voice note and no stored card", moment("k1", voice = true), null),
            Kind("words", moment("k2", words = "Coffee with Ana before the train."), null),
            Kind("a photo", moment("k3", photo = true), 1.5f),
            Kind("a photo and words", moment("k4", photo = true, words = "Coffee with Ana before the train."), 1.5f),
            Kind("no name", moment("k5", name = null, words = "Coffee with Ana."), null),
            Kind("a voice note and words", moment("k6", voice = true, words = "Coffee with Ana before the train."), null),
            Kind("a voice note and a photo", moment("k7", voice = true, photo = true), 1.5f),
            Kind("a stored classic with a photo", moment("k8", skin = "classic", photo = true), 1.5f),
            Kind("a stored classic with no photo", moment("k9", skin = "classic"), null),
            Kind("a stored instant", moment("k10", skin = "instant", photo = true), 1.5f),
            Kind("a stored old print", moment("k11", skin = "old-print", photo = true), 1.5f),
            Kind("a stored tag", moment("k12", skin = "tag"), null),
            Kind("a stored telegram", moment("k13", skin = "telegram", words = "Coffee with Ana before the train."), null),
            Kind("a stored cassette", moment("k14", skin = "cassette", voice = true), null),
            Kind("an unknown stored slug", moment("k15", skin = "future-model", voice = true), null),
            Kind("a stored cassette whose voice is gone", moment("k16", skin = "cassette"), null),
            Kind("a bare moment with words", bare("b1", words = "Coffee with Ana before the train."), null),
            Kind("a bare moment with a voice note", bare("b2", voice = true), null),
            Kind("a bare moment with a photo", bare("b3", photo = true), 1.5f),
            Kind("a bare moment with nothing", bare("b4"), null),
        )

    /** The detail the load brings for [moment]: all it knew, and the voice note a Path row only flags. */
    private fun loaded(moment: PathMoment): MomentDetail {
        val pebble = moment.pebble
        return MomentDetail(
            id = moment.id,
            name = moment.name,
            description = moment.excerpt,
            happenedAt = moment.happenedAt,
            createdAt = moment.createdAt,
            snaps = moment.firstSnapPath?.let { listOf(MomentSnap("snap", it, 0)) } ?: emptyList(),
            pebble =
                pebble?.let {
                    MomentPebble(
                        id = pebble.id,
                        intensity = pebble.intensity,
                        positiveness = pebble.positiveness,
                        visibility = pebble.visibility,
                        emotion = requireNotNull(pebble.emotion),
                        secondaryEmotion = pebble.secondaryEmotion,
                        glyph = pebble.glyph,
                        souls = pebble.souls.map { SoulRef(it.id, it.name) },
                        skin = pebble.skin,
                    )
                },
            voice = if (moment.hasVoice) VoiceNote("voice", "user/voice.m4a", 42_000) else null,
        )
    }

    private var ui by mutableStateOf<PebbleDetailUiState>(PebbleDetailUiState.Loading)
    private var current by mutableStateOf(kinds.first())

    @Test
    fun `the seeded page draws what the path drew, and the loaded page the same model`() {
        val seen = mutableListOf<Pair<String, MomentObjectSnapshot>>()
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    key(current.moment.id) {
                        Box(Modifier.size(390.dp, 800.dp)) {
                            PebbleDetailContent(
                                uiState = ui,
                                palette = null,
                                families = null,
                                onEditMoment = {},
                                onEditPebble = {},
                                onDelete = {},
                                onRetry = {},
                                ratio = current.ratio,
                                soulsById = emptyMap(),
                                domains = emptyList(),
                                showBack = true,
                                onBack = {},
                                flightMomentId = current.moment.id,
                                seed = current.moment,
                                drawing = { spec -> MomentObjectDrawings.of(spec)?.let { Spy(it, seen) } },
                            )
                        }
                    }
                }
            }
        }

        val failures = mutableListOf<String>()
        for (kind in kinds) {
            ui = PebbleDetailUiState.Loading
            current = kind
            compose.waitForIdle()
            // What this moment's object was last asked to draw (a model draws again only when its inputs change).
            val drawn = { seen.lastOrNull { it.second.momentId == kind.moment.id } }
            val seeded = drawn()

            // The Path's own: what its slot resolves and hands the model.
            val pathSnapshot = MomentObjectSnapshot.from(kind.moment, kind.ratio)
            val pathSpec = MomentObjects.resolve(kind.moment.pebble?.skin, pathSnapshot)

            if (seeded == null) {
                failures += "${kind.name}: the seeded page drew nothing"
                continue
            } else {
                if (seeded.first !=
                    pathSpec.slug
                ) {
                    failures += "${kind.name}: the seeded page drew ${seeded.first}, the Path ${pathSpec.slug}"
                }
                if (seeded.second != pathSnapshot) failures += "${kind.name}: the seeded snapshot is not the Path's"
            }

            ui = PebbleDetailUiState.Content(loaded(kind.moment))
            compose.waitForIdle()
            val shown = drawn()
            if (shown?.first != pathSpec.slug) {
                failures += "${kind.name}: the loaded page drew ${shown?.first}, the Path ${pathSpec.slug}"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** The tag's stone and the block's, before and after the load: each may then stand in for the others. */
    @Test
    fun `the seeded page asks for the very stone the loaded page asks for`() {
        val palettes = fakeEmotionPaletteService(EmotionRows("joy", "fear").engine).also { runBlocking { it.load() } }
        val stones = FakeStonePictures()
        val seed =
            moment("two", skin = "tag").let {
                it.copy(pebble = it.pebble?.copy(secondaryEmotion = EmotionRef("emotion-fear", "fear", "Fear")))
            }
        assertTrue(
            "it has a glyph",
            !seed.pebble
                ?.glyph
                ?.strokes
                .isNullOrEmpty(),
        )
        compose.setContent {
            PebblesTestHarness(palettes = palettes, stones = stones) {
                PebblesTheme {
                    Box(Modifier.size(390.dp, 800.dp)) {
                        PebbleDetailContent(
                            uiState = ui,
                            palette = null,
                            // As the screen gives them: the pebble's once it is loaded, the seed's until then.
                            families = rememberFamilies((ui as? PebbleDetailUiState.Content)?.detail?.pebble?.let(palettes::familiesOf)),
                            seedFamilies = rememberFamilies(palettes.familiesOf(seed)),
                            onEditMoment = {},
                            onEditPebble = {},
                            onDelete = {},
                            onRetry = {},
                            ratio = null,
                            soulsById = emptyMap(),
                            domains = emptyList(),
                            showBack = true,
                            onBack = {},
                            flightMomentId = seed.id,
                            seed = seed,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(listOf(listOf("joy", "fear")), stones.asked.map { it.inputs.families }.distinct())

        ui = PebbleDetailUiState.Content(loaded(seed))
        compose.waitForIdle()
        assertTrue(
            "the tag's and the block's, at their own sizes",
            stones.asked
                .map { it.inputs.displayed }
                .distinct()
                .size > 1,
        )
        assertEquals(
            1,
            stones.asked
                .map { it.face }
                .distinct()
                .size,
        )
        assertEquals(listOf(listOf("joy", "fear")), stones.asked.map { it.inputs.families }.distinct())
    }
}
