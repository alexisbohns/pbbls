package app.pbbls.android.features.path.wrap.month.cover

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.model.wrap.MonthCover

private class Seated(
    val cover: MonthCover,
    val pebbles: List<RingPebble>,
    val seats: List<ClothSeat>,
)

/**
 * Hands its content where the month's stones sit, null until it is known. When the month changes while it is shown, the
 * former one stays until the new places are known, and as long as [isHeld]: the ring never empties. `CoverSeating` of
 * the iPhone.
 */
@Composable
internal fun CoverSeating(
    cover: MonthCover,
    isHeld: Boolean = false,
    content: @Composable (MonthCover, List<ClothSeat>?) -> Unit,
) {
    val pictures = LocalClothPictures.current
    val pebbles = CoverStone.pebbles(cover)
    var seated by remember(pictures) { mutableStateOf<Seated?>(null) }
    LaunchedEffect(pictures, pebbles, isHeld) {
        if (seated != null && isHeld) return@LaunchedEffect
        seated = Seated(cover, pebbles, pictures.seats(pebbles))
    }
    // The same places: whatever else the cover says is the latest.
    content(seated?.takeIf { it.pebbles != pebbles }?.cover ?: cover, seated?.seats)
}
