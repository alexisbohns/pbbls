package app.pbbls.android.core.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test

class BlankPaletteTest {
    @Test
    fun `the blank stone is a grey outline over a tenth of the same grey`() {
        assertEquals(Color(0xFF868686).toArgb(), BlankPalette.primary.toArgb())
        assertEquals(Color(0x1A868686).toArgb(), BlankPalette.surface.toArgb())
    }
}
