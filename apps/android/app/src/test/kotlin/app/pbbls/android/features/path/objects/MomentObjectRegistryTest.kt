package app.pbbls.android.features.path.objects

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** What closes the stack: every model the registry lists is drawn, keeps its aspect when it is not a pebble yet, and is named. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class MomentObjectRegistryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `every registered model is drawn`() {
        assertTrue(MomentObjects.all.all { MomentObjectDrawings.of(it) != null })
        assertEquals(MomentObjects.all.map { it.slug }.toSet(), MomentObjectDrawings.all.keys)
    }

    @Test
    fun `an unsealed object keeps the sealed one's aspect`() {
        val sealed = ObjectFixtures.coverage(true)
        val unsealed = ObjectFixtures.coverage(false)
        assertEquals(sealed.size, unsealed.size)
        for (spec in MomentObjects.all) {
            val model = checkNotNull(MomentObjectDrawings.of(spec))
            var compared = 0
            for ((with, without) in sealed.zip(unsealed)) {
                if (!spec.needs.metBy(with)) continue
                assertFalse("${spec.slug} ${with.name}: an unsealed object is no pebble", without.hasPebble)
                assertEquals("${spec.slug} ${with.name}", model.aspect(with), model.aspect(without), 0f)
                compared++
            }
            assertTrue("${spec.slug} met no fixture of the coverage: nothing proves its unsealed aspect", compared > 0)
        }
    }

    @Test
    fun `every model has its own name`() {
        for (locale in listOf(Locale.ENGLISH, Locale.FRENCH)) {
            val resources =
                context
                    .createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
                    .resources
            val names = MomentObjects.all.map { resources.getString(it.displayName) }
            names.forEach { assertTrue("$locale: blank name", it.isNotBlank()) }
            assertEquals("$locale: $names", names.size, names.toSet().size)
        }
    }
}
