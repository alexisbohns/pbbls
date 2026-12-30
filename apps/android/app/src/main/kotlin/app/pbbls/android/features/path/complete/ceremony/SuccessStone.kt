package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.stones.stoneJob

/** The finished stone the success step shows: the saved pebble's, at the hero's size and at the size it lands. */
data class SuccessStone(
    val pebbleId: String,
    val valence: Valence,
    val glyph: PebbleGlyph?,
    /** Null while they are not known. */
    val families: List<String>?,
) {
    val size get() = valence.sizeGroup

    /** The two pictures it asks for: to have them drawn ahead, and waited for. */
    class Jobs(
        val hero: StonePictureJob,
        val landing: StonePictureJob,
    )

    /** Null while the [families] are not known. */
    fun jobs(
        density: Density,
        night: Boolean,
    ): Jobs? =
        families?.let {
            fun at(width: Dp) = stoneJob(valence, pebbleId, it, glyph, width, density, night)
            Jobs(at(StoneCeremonyLayout.heroSize(size).width), at(StoneCeremonyLayout.landingSize(size).width))
        }
}
