package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A `classic` print's leaf, read in pixels as an alpha has no semantics: while the bare page's words leave, the card's are
 * not drawn at all, so two moments that differ only in their words look the same; once they are gone, the card's come.
 * In its own class, the print pinned: natively drawn frames still rendering at a test's end have blanked a later pixel test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailPrintLeafTest {
    @get:Rule
    val compose = createComposeRule()

    private var words by mutableStateOf(WORDS)
    private var print by mutableStateOf(MarkPrintState(WHILE_THE_BARE_WORDS_LEAVE))

    @Before
    fun fullMotion() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun show() {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    val detail =
                        UiFixtures.momentDetail(
                            description = words,
                            snaps = listOf(MomentSnap(id = "snap-1", storagePath = "user/snap-1")),
                            pebble = UiFixtures.momentPebble().copy(skin = "classic"),
                        )
                    PebbleDetailContent(
                        uiState = PebbleDetailUiState.Content(detail, completing = true),
                        palette = null,
                        onEditMoment = {},
                        onEditPebble = {},
                        onDelete = {},
                        onShare = null,
                        onRetry = {},
                        photo = null,
                        ratio = null,
                        soulsById = emptyMap(),
                        domains = emptyList(),
                        showBack = true,
                        onBack = {},
                        print = print,
                    )
                }
            }
        }
    }

    private fun picture(
        of: String,
        at: Float,
    ): List<Int> {
        compose.runOnUiThread {
            words = of
            print = MarkPrintState(at)
            Snapshot.sendApplyNotifications()
        }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().toPixelMap()
        return image.buffer.toList()
    }

    @Test
    fun `the card's words are not drawn until the bare ones are gone`() {
        show()

        val first = picture(WORDS, WHILE_THE_BARE_WORDS_LEAVE)
        val second = picture(OTHER_WORDS, WHILE_THE_BARE_WORDS_LEAVE)
        assertEquals("pixels that tell the words apart", 0, first.indices.count { first[it] != second[it] })

        // The control: near the swap's end the card's words are there, and the same two moments differ.
        val later = picture(WORDS, AFTER_THEY_ARE_GONE)
        val laterOther = picture(OTHER_WORDS, AFTER_THEY_ARE_GONE)
        assertTrue("the words are never drawn", later.indices.any { later[it] != laterOther[it] })
    }

    private companion object {
        /** Half way through the swap: the bare words just gone, the card's not begun. */
        const val WHILE_THE_BARE_WORDS_LEAVE = .15f
        const val AFTER_THEY_ARE_GONE = .29f

        /** One line each, so the page is laid out alike. */
        const val WORDS = "Coffee with Ana."
        const val OTHER_WORDS = "Supper with Bob."
    }
}
