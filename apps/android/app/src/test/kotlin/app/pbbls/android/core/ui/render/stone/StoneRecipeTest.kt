package app.pbbls.android.core.ui.render.stone

import app.pbbls.android.core.model.ValenceSizeGroup
import org.junit.Assert.assertEquals
import org.junit.Test

/** `stone-recipe.test.ts`'s glint, with the web's verbatim numbers. */
class StoneRecipeTest {
    @Test
    fun `glint matches the mock's medium glint`() {
        val glint = StoneRecipes.glint(ValenceSizeGroup.MEDIUM)
        assertEquals(98.8f, glint.sheen.cx, 1e-4f)
        assertEquals(78f, glint.sheen.cy, 1e-4f)
        assertEquals(78f, glint.sheen.rx, 1e-4f)
        assertEquals(-24f, glint.sheen.rotate, 0f)
        assertEquals(416f, glint.travel, 1e-4f)
        assertEquals(-143f, glint.sweep.x, 1e-4f)
        assertEquals(-104f, glint.sweep.y, 1e-4f)
        assertEquals(468f, glint.sweep.height, 1e-4f)
    }

    @Test
    fun `starPath draws the mock's four-point spark`() {
        assertEquals(
            "M82.5 28.75Q85.9 46.6 103.75 50Q85.9 53.4 82.5 71.25Q79.1 53.4 61.25 50Q79.1 46.6 82.5 28.75Z",
            StoneRecipes.starPath(82.5f, 50f, 21.25f),
        )
    }
}
