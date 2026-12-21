package app.pbbls.android.core.data

import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pbbls.android.testing.InMemoryPreferencesStore
import app.pbbls.android.testing.inMemorySettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Path's two stored choices (iOS `PathLayoutTests` and the storage cases of `DayTagTests`). */
class PathPreferencesTest {
    @Test
    fun `stored values are stable`() {
        assertEquals(listOf("rail", "open"), PathLayout.entries.map { it.raw })
        assertEquals(listOf("embossed", "typed", "corners", "masking"), DayTagStyle.entries.map { it.raw })
    }

    @Test
    fun `the keys are ios's`() {
        assertEquals("path.layout", PathPreferences.LAYOUT.name)
        assertEquals("path.dayTag.style", PathPreferences.DAY_TAG_STYLE.name)
    }

    @Test
    fun `defaults are open and embossed`() {
        val prefs = PathPreferences(inMemorySettings())
        assertEquals(PathLayout.OPEN, prefs.layout)
        assertEquals(DayTagStyle.EMBOSSED, prefs.dayTagStyle)
    }

    @Test
    fun `an unknown stored value falls back`() {
        val store =
            InMemoryPreferencesStore(
                preferencesOf(
                    stringPreferencesKey("path.layout") to "frames",
                    stringPreferencesKey("path.dayTag.style") to "sticker",
                ),
            )
        val prefs = PathPreferences(inMemorySettings(store))
        assertEquals(PathLayout.OPEN, prefs.layout)
        assertEquals(DayTagStyle.EMBOSSED, prefs.dayTagStyle)
    }

    @Test
    fun `a choice round-trips`() =
        runTest {
            val store = InMemoryPreferencesStore()
            val prefs = PathPreferences(inMemorySettings(store))
            prefs.setLayout(PathLayout.RAIL)
            prefs.setDayTagStyle(DayTagStyle.MASKING)
            assertEquals(PathLayout.RAIL, prefs.layout)
            assertEquals(DayTagStyle.MASKING, prefs.dayTagStyle)
            val saved = store.data.first()
            assertEquals("rail", saved[stringPreferencesKey("path.layout")])
            assertEquals("masking", saved[stringPreferencesKey("path.dayTag.style")])
            val again = PathPreferences(inMemorySettings(store))
            assertEquals(PathLayout.RAIL, again.layout)
            assertEquals(DayTagStyle.MASKING, again.dayTagStyle)
        }
}
