package app.pbbls.android.features.path.wrap.month.cover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.core.ui.cloth.ClothAwaited
import app.pbbls.android.core.ui.cloth.ClothImage
import app.pbbls.android.core.ui.stones.StonePictureImage
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.intro.IntroKey
import app.pbbls.android.features.path.wrap.intro.IntroLanding
import app.pbbls.android.features.path.wrap.intro.IntroReveal
import app.pbbls.android.features.path.wrap.intro.currentIntroReveal
import app.pbbls.android.features.path.wrap.intro.introReveal
import app.pbbls.android.features.path.wrap.week.rememberWrapCopy
import kotlinx.coroutines.launch
import java.time.YearMonth
import kotlin.math.min
import kotlin.math.roundToInt

/** Nearer than any stone on a screen: the ring's are drawn first. */
private const val AHEAD = 1000f

/**
 * The cover's ring: the raked sand, the month's stones in it, and the month in its middle. Nothing stands in for what is
 * not drawn yet. [seats] are where the stones sit, as `CoverSeating` gives them; none until they are known. [side] is the
 * sand's square, in whole dp. `CoverRing` of the iPhone.
 *
 * In the month's intro the title rises, the stones land day after day, and the sand comes round after them.
 *
 * One heading for TalkBack, and nothing else.
 */
@Composable
internal fun CoverRing(
    wrap: MonthWrap,
    lookups: WrapLookups,
    seats: List<ClothSeat>,
    side: Dp,
    modifier: Modifier = Modifier,
) {
    val cover = wrap.cover ?: return
    val spoken = rememberWrapCopy().coverSpoken(wrap)
    val stones = CoverStone.of(cover, seats, lookups, side.value.toDouble())
    val reveal = currentIntroReveal()
    val origin = CoverSweep.origin(CoverStone.turns(cover, seats))
    val ink = PebblesTheme.spine.colors.ink
    DrawnInOrder(stones)
    Box(
        modifier.size(side).clearAndSetSemantics {
            heading()
            contentDescription = spoken
        },
        contentAlignment = Alignment.Center,
    ) {
        if (side <= 0.dp) return@Box
        // As the sand is raked, whatever the language reads.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            ClothImage(
                ClothSand(side.value.toDouble(), CoverStone.pebbles(cover)),
                awaited = ClothAwaited.NOTHING,
                mask = sandSweep(reveal, origin, ink),
            )
            Stones(stones, side, reveal)
        }
        // Over it, not beside it: the title is laid out wider than a small ring.
        Title(wrap.month, side, reveal)
    }
}

/**
 * Has the month's stones drawn in the order of its days. Each asks for its own by its distance from the middle of the
 * screen, much the same all around a ring: these asks are nearer than any of them.
 */
@Composable
private fun DrawnInOrder(stones: List<CoverStone>) {
    val pictures = LocalStonePictures.current
    val jobs = CoverStone.jobs(stones, LocalDensity.current.density, PebblesTheme.spine.colors.isNight)
    LaunchedEffect(pictures, jobs) {
        jobs.forEachIndexed { i, job -> launch { pictures.ask(job) { i - AHEAD }.collect {} } }
    }
}

/** Each stone upright, its middle at its seat. */
@Composable
private fun Stones(
    stones: List<CoverStone>,
    side: Dp,
    reveal: IntroReveal,
) {
    Layout(
        content = {
            for (stone in stones) {
                key(stone.rank) {
                    StonePictureImage(
                        stone.inputs,
                        stone.size,
                        stone.polarity,
                        stone.width.dp,
                        Modifier.introReveal(reveal, IntroKey.Stone(stone.rank), IntroLanding.POP, unclipped = true),
                        hiddenUntilDrawn = true,
                    )
                }
            }
        },
        modifier = Modifier.size(side),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, placeable ->
                val stone = stones[i]
                placeable.place(
                    (stone.x * density - placeable.width / 2.0).roundToInt(),
                    (stone.y * density - placeable.height / 2.0).roundToInt(),
                )
            }
        }
    }
}

/** The month's place in the year, its name, the year. It shrinks with the ring and grows no further. */
@Composable
private fun Title(
    month: YearMonth,
    side: Dp,
    reveal: IntroReveal,
) {
    val colors = PebblesTheme.spine.colors
    val type = PebblesTheme.spine.type
    val copy = rememberWrapCopy()
    val density = LocalDensity.current
    // No further than the default text size: the ring has no more room for a reader who asks for larger.
    CompositionLocalProvider(LocalDensity provides Density(density.density, min(density.fontScale, 1f))) {
        Column(
            // Laid out once, for the ring at its full size.
            Modifier.requiredWidth(ClothSand.MONTH_SIDE.dp).graphicsLayer {
                val shrunk = side.value / ClothSand.MONTH_SIDE.toFloat()
                scaleX = shrunk
                scaleY = shrunk
            },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                copy.monthKicker(month),
                style = type.sectionLabel,
                color = colors.ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.introReveal(reveal, IntroKey.Kicker),
            )
            Text(
                copy.monthName(month),
                style = type.monthName,
                color = colors.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.introReveal(reveal, IntroKey.MonthName),
            )
            Text(
                month.year.toString(),
                style = type.contentsTime,
                color = colors.ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.introReveal(reveal, IntroKey.Year),
            )
        }
    }
}
