package app.pbbls.android.features.connections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

class ConnectedSinceTest {
    private val today = LocalDate.of(2026, 12, 24)

    @Test
    fun `the largest whole unit wins`() {
        assertEquals(Ago(0, ChronoUnit.DAYS), agoBetween(today, today))
        assertEquals(Ago(6, ChronoUnit.DAYS), agoBetween(today.minusDays(6), today))
        assertEquals(Ago(1, ChronoUnit.WEEKS), agoBetween(today.minusDays(7), today))
        assertEquals(Ago(2, ChronoUnit.MONTHS), agoBetween(today.minusDays(70), today))
        assertEquals(Ago(1, ChronoUnit.YEARS), agoBetween(today.minusMonths(20), today))
    }

    @Test
    fun `a clock behind the server reads as today`() {
        assertEquals(Ago(0, ChronoUnit.DAYS), agoBetween(today.plusDays(1), today))
    }

    @Test
    fun `an unreadable date is left out`() {
        assertNull(connectedSince("soon", today, locale = Locale.FRANCE))
    }
}
