package app.pbbls.android.features.path.objects.instant

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.features.path.objects.assertObjectStable
import app.pbbls.android.features.path.objects.forms.ObjectSpeech
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** `instant` drawn through the contract: Review Focus 4 for every fixture the board shows, and the stamp's corner. A guard, not a proof of HWUI. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InstantObjectUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    /** The one sentence TalkBack reads for [snapshot], as [ObjectSpeech] makes it for the lab's context. */
    private fun label(
        snapshot: MomentObjectSnapshot,
        context: MomentObjectContext,
    ): String =
        ObjectSpeech.label(
            modelName = resources.getString(InstantObject.spec.displayName),
            snapshot = snapshot,
            soulNames = context.soulsById.mapValues { it.value.name },
            soulOrder = context.soulOrder,
            resources = resources,
            locale = Locale.getDefault(),
            carries = false,
            namedInFull = InstantLayout.NAMED_IN_FULL,
        )

    private fun stable(snapshot: MomentObjectSnapshot) {
        val context = ObjectFixtures.context(snapshot)
        compose.assertObjectStable(InstantObject, snapshot, expectsLabel = label(snapshot, context), context = context)
    }

    @Test
    fun sameBoundsAtFontScaleTwoAndRtl() = stable(ObjectFixtures.photo(Photo.SQUARE))

    @Test
    fun `a portrait and a landscape print are stable too`() {
        stable(ObjectFixtures.photo(Photo.PORTRAIT))
    }

    @Test
    fun `the longest title and eight people stay inside the print`() = stable(ObjectFixtures.longest)

    @Test
    fun `an emoji title is stable`() = stable(ObjectFixtures.emojiTitle)

    @Test
    fun `a stone without a glyph is stable`() = stable(ObjectFixtures.noGlyph)

    @Test
    fun `an unsealed print is stable and reads as the print`() = stable(ObjectFixtures.photo(Photo.SQUARE, pebble = false))

    @Test
    fun `the label names the print first and the moment second`() {
        val snapshot = ObjectFixtures.photo(Photo.SQUARE)
        val text = label(snapshot, ObjectFixtures.context(snapshot))
        assertTrue(text, text.startsWith("Instant print. The last evening."))
    }

    /** The print drawn for [sealed], then for the same moment before it was a pebble, in one composition: [direction]'s two pictures. */
    private fun sealedAndBare(direction: LayoutDirection): Pair<PixelMap, PixelMap> {
        val sealed = ObjectFixtures.photo(Photo.SQUARE)
        var snapshot by mutableStateOf(sealed)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalLayoutDirection provides direction) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            InstantObject.Draw(snapshot, 300.dp, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val with = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        // The people stay (the souls are kept); only the pebble is gone.
        snapshot = sealed.copy(pebbleId = null)
        compose.waitForIdle()
        val without = compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
        assertEquals(with.width, without.width)
        assertEquals(with.height, without.height)
        return with to without
    }

    /** How many pixels of columns [from] until [to] differ between [a] and [b]. */
    private fun differing(
        a: PixelMap,
        b: PixelMap,
        from: Int,
        to: Int,
    ): Int {
        var count = 0
        for (y in 0 until a.height) for (x in from until to) if (a[x, y] != b[x, y]) count++
        return count
    }

    @Test
    fun `the stamp sits in the bottom trailing corner - on the right when the layout reads left to right`() {
        val (with, without) = sealedAndBare(LayoutDirection.Ltr)
        val half = with.width / 2
        assertEquals("nothing changes on the left", 0, differing(with, without, 0, half))
        assertTrue("the stamp is on the right", differing(with, without, half, with.width) > 200)
    }

    @Test
    fun `the stamp sits in the bottom trailing corner - on the left when the layout reads right to left`() {
        val (with, without) = sealedAndBare(LayoutDirection.Rtl)
        val half = with.width / 2
        assertEquals("nothing changes on the right", 0, differing(with, without, half, with.width))
        assertTrue("the stamp is on the left", differing(with, without, 0, half) > 200)
    }
}
