package app.pbbls.android.features.path.objects.choosing

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** iOS `MomentObjectNamesTests`: the picker's names, in both languages. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en")
class MomentObjectNamesTest {
    private fun name(slug: String): String =
        ApplicationProvider.getApplicationContext<Application>().getString(MomentObjectNames.nameRes(slug))

    private val rows =
        listOf(
            Triple("classic", "Classic", "Classique"),
            Triple("instant", "Instant", "Instantané"),
            Triple("old-print", "Old print", "Vieux tirage"),
            Triple("tag", "Tag", "Étiquette"),
            Triple("telegram", "Telegram", "Télégramme"),
            Triple("cassette", "Cassette", "Cassette"),
        )

    @Test
    fun `each model has its english name`() {
        rows.forEach { (slug, en, _) -> assertEquals(slug, en, name(slug)) }
    }

    @Test
    @Config(qualifiers = "fr")
    fun `each model has its french name`() {
        rows.forEach { (slug, _, fr) -> assertEquals(slug, fr, name(slug)) }
    }

    @Test
    fun `a model this build does not know is named classic`() {
        assertEquals(R.string.path_objects_pick_classic, MomentObjectNames.nameRes("future-model"))
    }

    @Test
    fun `every registered model has a name that is not its slug`() {
        MomentObjects.all.forEach {
            assertTrue(it.slug, name(it.slug).isNotBlank())
            if (it != MomentObjects.CASSETTE) assertNotEquals(it.slug, name(it.slug))
        }
    }
}
