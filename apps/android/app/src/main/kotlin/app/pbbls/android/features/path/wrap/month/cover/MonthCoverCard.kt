package app.pbbls.android.features.path.wrap.month.cover

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.core.ui.cloth.ClothAwaited
import app.pbbls.android.core.ui.cloth.ClothImage
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.intro.IntroClock
import app.pbbls.android.features.path.wrap.intro.IntroHost
import app.pbbls.android.features.path.wrap.intro.IntroKey
import app.pbbls.android.features.path.wrap.intro.IntroScore
import app.pbbls.android.features.path.wrap.intro.IntroSequence
import app.pbbls.android.features.path.wrap.intro.currentIntroReveal
import app.pbbls.android.features.path.wrap.intro.introReveal
import app.pbbls.android.features.path.wrap.month.MonthDeckLayout
import app.pbbls.android.features.path.wrap.month.MonthDeckPaper
import app.pbbls.android.features.path.wrap.week.rememberWrapCopy

/**
 * The month's cover as a card of the size given: paper, the ring of stones in raked sand, and the band of cotton with the
 * most present people across it, a little wider than the card. Nothing for a wrap without a cover. `MonthCoverCard` of
 * the iPhone.
 *
 * The ring is held to the card's shape; the band and the paper's shadow run past it, so no parent may clip it.
 *
 * With a [clock] it is the deck's cover: its intro waits for the pictures ([CoverWait]), then the stones land, the sand
 * follows them round and the band comes last. Nothing shows while it waits, and the places do not move while it plays.
 */
@Composable
internal fun MonthCoverCard(
    wrap: MonthWrap,
    lookups: WrapLookups,
    modifier: Modifier = Modifier,
    clock: IntroClock? = null,
) {
    val cover = wrap.cover ?: return
    val names = LocalClothPictures.current.names
    val textScale = coverTextScale()
    var isReady by remember { mutableStateOf(false) }
    CoverSeating(cover, isHeld = clock?.isPlaying(IntroSequence.Cover) == true) { seated, seats ->
        BoxWithConstraints(modifier.fillMaxSize()) {
            val (band, layout) = rememberCoverMeasures(cover, lookups, maxWidth, maxHeight, textScale, names)
            val beats = { IntroScore.cover(CoverStone.beats(seated, seats.orEmpty(), lookups), band != null) }
            IntroHost(clock, IntroSequence.Cover, beats, ready = isReady) {
                val reveal = currentIntroReveal()
                MonthDeckPaper(Modifier.matchParentSize(), inset = PaddingValues())
                Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.medium), contentAlignment = Alignment.TopCenter) {
                    CoverRing(
                        wrap.copy(cover = seated),
                        lookups,
                        seats.orEmpty(),
                        layout.side.dp,
                        Modifier.padding(top = layout.ringTop.dp),
                    )
                }
                if (band != null) {
                    Cotton(
                        band,
                        lookups,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = CoverLayout.FOOT.dp)
                            .introReveal(reveal, IntroKey.Band, unclipped = true),
                    )
                }
            }
            if (clock != null && !isReady && seats != null && layout.side > 0) {
                Wait(seated, seats, lookups, band, layout.side, clock.isSeen) { isReady = true }
            }
        }
    }
}

/** [CoverWait] on the pictures of this card: its sand, its band and its stones. */
@Composable
private fun Wait(
    cover: MonthCover,
    seats: List<ClothSeat>,
    lookups: WrapLookups,
    band: CoverBand?,
    side: Int,
    isSeen: Boolean,
    onReady: () -> Unit,
) {
    val density = LocalDensity.current.density
    val night = PebblesTheme.spine.colors.isNight
    val pieces = listOfNotNull(ClothSand(side.toDouble(), CoverStone.pebbles(cover)), band?.piece)
    val stones = CoverStone.of(cover, seats, lookups, side.toDouble())
    CoverWait(
        pieces.map { ClothJob(it, density, night) },
        CoverStone.jobs(stones, density, night),
        expected = seats.size,
        isSeen = isSeen,
        onReady = onReady,
    )
}

/** How far the reader's text size takes the names. */
@Composable
internal fun coverTextScale(): Double =
    with(LocalDensity.current) {
        CoverBand.NAME_SIZE.sp
            .toDp()
            .value / CoverBand.NAME_SIZE
    }

/** [coverMeasures], worked out again only when what it reads changes: it measures names, too slow for each composition. */
@Composable
internal fun rememberCoverMeasures(
    cover: MonthCover,
    lookups: WrapLookups,
    width: Dp,
    height: Dp,
    textScale: Double,
    names: ClothNames,
): Pair<CoverBand?, CoverLayout> {
    // Derived, for the souls that load later.
    val measures =
        remember(cover, lookups, width, height, textScale, names) {
            derivedStateOf { coverMeasures(cover, lookups, width, height, textScale, names) }
        }
    return measures.value
}

/** The band and the ring's place on a card of this size. [textScale] is [coverTextScale]. */
internal fun coverMeasures(
    cover: MonthCover,
    lookups: WrapLookups,
    width: Dp,
    height: Dp,
    textScale: Double,
    names: ClothNames,
): Pair<CoverBand?, CoverLayout> {
    val band = CoverBand.of(cover, lookups, width.value.toDouble(), textScale, names)
    return band to CoverLayout.fitting(width.value.toDouble(), height.value.toDouble(), band?.piece?.height)
}

/**
 * The cover on the plain page: the card at the width the page gives, as tall as a ring that wide and its band ask,
 * inset as the deck's paper is. `MonthCoverOnPage` of the iPhone.
 */
@Composable
internal fun MonthCoverOnPage(
    wrap: MonthWrap,
    lookups: WrapLookups,
    modifier: Modifier = Modifier,
) {
    val cover = wrap.cover ?: return
    val names = LocalClothPictures.current.names
    val textScale = coverTextScale()
    BoxWithConstraints(modifier.fillMaxWidth().padding(MonthDeckLayout.INSET)) {
        // The band's height does not depend on the card's.
        val (band, _) = rememberCoverMeasures(cover, lookups, maxWidth, 0.dp, textScale, names)
        val height = CoverLayout.height(maxWidth.value.toDouble(), band?.piece?.height)
        MonthCoverCard(wrap, lookups, Modifier.height(height.dp).testTag(MONTH_COVER_TAG))
    }
}

/** The plain page's cover card. */
internal const val MONTH_COVER_TAG = "month-cover"

/** The band, wider than the card: held to the card's width, it runs as far past each side. */
@Composable
private fun Cotton(
    band: CoverBand,
    lookups: WrapLookups,
    modifier: Modifier,
) {
    val people = rememberWrapCopy().withPeople(band.people.mapNotNull { lookups.soul(it)?.name })
    Box(
        modifier
            .fillMaxWidth()
            .wrapContentWidth(unbounded = true)
            .clearAndSetSemantics { contentDescription = people },
    ) {
        ClothImage(band.piece, awaited = ClothAwaited.NOTHING)
    }
}
