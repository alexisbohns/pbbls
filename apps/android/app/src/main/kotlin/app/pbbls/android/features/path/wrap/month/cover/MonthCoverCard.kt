package app.pbbls.android.features.path.wrap.month.cover

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.core.ui.cloth.ClothAwaited
import app.pbbls.android.core.ui.cloth.ClothImage
import app.pbbls.android.features.path.wrap.WrapLookups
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
    // How far the reader's text size takes the names.
    val textScale =
        with(LocalDensity.current) {
            CoverBand.NAME_SIZE.sp
                .toDp()
                .value / CoverBand.NAME_SIZE
        }
    CoverSeating(cover) { seated, seats ->
        BoxWithConstraints(modifier.fillMaxSize()) {
            val width = maxWidth.value.toDouble()
            val band = CoverBand.of(cover, lookups, width, textScale, names)
            val layout = CoverLayout.fitting(width, maxHeight.value.toDouble(), band?.piece?.height)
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
