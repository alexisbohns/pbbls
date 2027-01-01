package app.pbbls.android.features.path.batch

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.Locale

/** What TalkBack is told of a batch, and how its days are said. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h2000dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class BatchSpokenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun str(id: Int): String = ApplicationProvider.getApplicationContext<Application>().getString(id)

    private fun item(
        place: Int,
        status: BatchStatus,
    ) = BatchItem(
        snapId = "snap-$place",
        uri = Uri.parse("content://photos/$place"),
        happenedAt = OffsetDateTime.parse("2026-12-19T10:0$place:00Z"),
        fromPhoto = true,
        status = status,
        momentId = "moment-$place".takeIf { status == BatchStatus.KEPT },
    )

    private fun show(state: BatchUiState) {
        compose.setContent { PebblesTheme { BatchContent(state, BatchActions()) } }
        compose.waitForIdle()
    }

    /** All that is said by itself, on the page as it is. */
    private fun announced(): List<String> =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.single()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
            }

    private fun tiles(state: String) =
        compose
            .onAllNodes(hasContentDescription(str(R.string.photo_label), substring = true) and hasStateDescription(state))
            .fetchSemanticsNodes()
            .size

    @Test
    fun `while photos go, each one says whether it is kept or on its way`() {
        show(
            BatchUiState(
                items = listOf(item(0, BatchStatus.KEPT), item(1, BatchStatus.SENDING), item(2, BatchStatus.WAITING)),
                isRead = true,
                phase = BatchPhase.KEEPING,
                isSending = true,
            ),
        )
        assertEquals(1, tiles(str(R.string.batch_tile_kept)))
        assertEquals(1, tiles(str(R.string.batch_tile_going)))
    }

    private fun summary(hasRetried: Boolean) =
        BatchUiState(
            items = listOf(item(0, BatchStatus.KEPT), item(1, BatchStatus.FAILED)),
            isRead = true,
            phase = BatchPhase.SUMMARY,
            hasRetried = hasRetried,
        )

    @Test
    fun `what failed is announced as the summary comes`() {
        show(summary(hasRetried = false))
        assertEquals(1, announced().size)
    }

    @Test
    fun `a retry that still fails is said once`() {
        show(summary(hasRetried = true))
        assertEquals(listOf(str(R.string.batch_retry_failed)), announced())
    }

    @Test
    fun `a day says its year only when it is another one`() {
        val today = LocalDate.of(2027, 1, 2)

        fun day(
            date: LocalDate,
            tag: String,
        ) = BatchWhen.day(date, Locale.forLanguageTag(tag), today)
        assertEquals("Friday, January 1", day(LocalDate.of(2027, 1, 1), "en"))
        assertEquals("Vendredi 1 janvier", day(LocalDate.of(2027, 1, 1), "fr"))
        assertEquals("Thursday, December 31, 2026", day(LocalDate.of(2026, 12, 31), "en"))
        assertEquals("Jeudi 31 décembre 2026", day(LocalDate.of(2026, 12, 31), "fr"))
    }
}
