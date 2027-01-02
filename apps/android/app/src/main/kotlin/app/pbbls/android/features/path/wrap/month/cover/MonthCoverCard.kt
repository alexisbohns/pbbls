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
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.core.ui.cloth.ClothAwaited
import app.pbbls.android.core.ui.cloth.ClothImage
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.month.MonthDeckLayout
import app.pbbls.android.features.path.wrap.month.MonthDeckPaper
import app.pbbls.android.features.path.wrap.week.rememberWrapCopy

/**
 * The month's cover as a card of the size given: paper, the ring of stones in raked sand, and the band of cotton with the
 * most present people across it, a little wider than the card. Nothing for a wrap without a cover. `MonthCoverCard` of
 * the iPhone.
 *
 * The ring is held to the card's shape; the band and the paper's shadow run past it, so no parent may clip it.
 */
@Composable
internal fun MonthCoverCard(
    wrap: MonthWrap,
    lookups: WrapLookups,
    modifier: Modifier = Modifier,
) {
    val cover = wrap.cover ?: return
    val names = LocalClothPictures.current.names
    val textScale = coverTextScale()
    CoverSeating(cover) { seated, seats ->
        BoxWithConstraints(modifier.fillMaxSize()) {
            val (band, layout) = coverMeasures(cover, lookups, maxWidth, maxHeight, textScale, names)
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
                Cotton(band, lookups, Modifier.align(Alignment.BottomCenter).padding(bottom = CoverLayout.FOOT.dp))
            }
        }
    }
}

/** How far the reader's text size takes the names. */
@Composable
internal fun coverTextScale(): Double =
    with(LocalDensity.current) {
        CoverBand.NAME_SIZE.sp
            .toDp()
            .value / CoverBand.NAME_SIZE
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
        val (band, _) = coverMeasures(cover, lookups, maxWidth, 0.dp, textScale, names)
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
