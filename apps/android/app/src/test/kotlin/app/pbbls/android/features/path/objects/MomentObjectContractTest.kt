package app.pbbls.android.features.path.objects

import app.pbbls.android.features.path.objects.logic.MomentObjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentObjectContractTest {
    @Test
    fun `a context built without a landing has its mark laid`() {
        assertEquals(1f, MomentObjectContext(palette = null).markLanding, 0f)
    }

    // Vacuous until Task 5 registers `classic`'s drawing and each model part its own (accepted, R-D).
    @Test
    fun `every drawn model is registered under its own slug`() {
        assertTrue(
            MomentObjectDrawings.all.all { (slug, model) ->
                model.spec.slug == slug && MomentObjects.registered(slug) == model.spec
            },
        )
    }
}
