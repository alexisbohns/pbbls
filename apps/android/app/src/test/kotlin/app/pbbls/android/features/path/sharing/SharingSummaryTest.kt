package app.pbbls.android.features.path.sharing

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.testing.connection
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Contract point 7: a list of people that cannot name them all counts them. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SharingSummaryTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources
    private val lea = connection("lea", "Léa")
    private val tom = connection("tom", "Tom")
    private val ines = connection("ines", "Inès")

    private fun people(vararg ids: String) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet())

    private fun MomentSharing.says(vararg known: Connection) = summary(resources, known.toList())

    @Test
    fun `everyone known is named, two at most`() {
        assertEquals("Léa", people("lea").says(lea, tom))
        assertEquals("Léa and Tom", people("lea", "tom").says(lea, tom, ines))
        assertEquals("Léa, Tom +1", people("lea", "tom", "ines").says(lea, tom, ines))
    }

    @Test
    fun `someone whose name is not known is counted`() {
        assertEquals("Léa +1", people("lea", "gone").says(lea, tom))
        assertEquals("Léa, Tom +1", people("lea", "tom", "gone").says(lea, tom))
        assertEquals("Léa, Tom +2", people("lea", "tom", "ines", "gone").says(lea, tom, ines))
    }

    @Test
    fun `with no name known they are still counted`() {
        assertEquals("Someone", people("lea").says())
        assertEquals("Some people (3)", people("lea", "tom", "ines").says())
    }

    @Test
    fun `a level says its own name`() {
        assertEquals("My connections", MomentSharing.of(MomentAudience.CONNECTIONS).says(lea))
        assertEquals("Only you", MomentSharing.ONLY_ME.says(lea))
    }
}
