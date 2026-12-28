package app.pbbls.android.features.connections

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime

/** Someone else's moment with no photo: a neutral stone that tells nothing, in pictures or in words. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w400dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class SharedMomentStoneTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `it has no stone drawn, and never says that it is not a pebble`() {
        val stones = FakeStonePictures()
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(stones = stones) {
                    SharedMomentRow(
                        moment = SharedMoment(id = "m1", name = "Bread", happenedAt = OffsetDateTime.parse("2026-10-12T06:40:00Z")),
                        ownerName = "Mo",
                        onReport = {},
                        loadPhoto = { null },
                    )
                }
            }
        }
        compose.waitForIdle()

        assertEquals(emptyList<Any>(), stones.asked)
        val described = SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)
        val said =
            compose.onAllNodes(described).fetchSemanticsNodes().flatMap {
                it.config
                    .getOrNull(
                        SemanticsProperties.ContentDescription,
                    ).orEmpty()
            }
        assertEquals("only the row's menu", listOf("More options for Bread"), said)
    }
}
