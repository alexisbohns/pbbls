package app.pbbls.android.features.path.wrap.month.cover

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull

/** The longest the cover waits for its pictures. The places take up to 50 ms before it: 0.6 s in all. */
private const val LONGEST_MS = 550L

/**
 * Says that the cover may come in: its cloth and all its stones are drawn, or cannot be, or it has waited long enough.
 * [expected] is how many stones the month has: more than [stones] while moments are missing. The time runs only while
 * the page [isSeen], and a change of light, which asks for other pictures, does not start it again. Composed only
 * while the cover waits, so that nothing is looked at afterwards. `CoverWait` of the iPhone.
 */
@Composable
internal fun CoverWait(
    cloths: List<ClothJob>,
    stones: List<StonePictureJob>,
    expected: Int,
    isSeen: Boolean,
    onReady: () -> Unit,
) {
    val cloth = LocalClothPictures.current
    val pictures = LocalStonePictures.current
    val ready by rememberUpdatedState(onReady)
    var isDrawn by remember { mutableStateOf(false) }

    LaunchedEffect(cloth, pictures, cloths, stones, expected) {
        if (stones.size != expected) return@LaunchedEffect
        // Held beside the card's own asks, until each is drawn or cannot be.
        val came =
            coroutineScope {
                val sewn = cloths.map { job -> async { cloth.ask(job).firstOrNull { it !is ClothPicture.Waiting } != null } }
                val cut = stones.map { job -> async { pictures.ask(job) { 0f }.firstOrNull { it != StonePicture.Waiting } != null } }
                (sewn + cut).awaitAll().all { it }
            }
        if (came) isDrawn = true
    }
    LaunchedEffect(isDrawn) { if (isDrawn) ready() }
    LaunchedEffect(isSeen) {
        if (!isSeen) return@LaunchedEffect
        delay(LONGEST_MS)
        ready()
    }
}
