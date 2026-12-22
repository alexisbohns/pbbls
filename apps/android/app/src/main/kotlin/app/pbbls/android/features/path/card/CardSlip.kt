package app.pbbls.android.features.path.card

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.spine.logic.EntryTypes

/** The slip's least height and padding, in card units (the synthesis's `.plate .slip`). */
private const val SLIP_MIN_UNITS = 26f
private const val SLIP_PAD_V_UNITS = 5f
private const val SLIP_PAD_H_UNITS = 4f

/** The slip's foot line: the mock's `0 1px 0` spot at 22 %. */
private const val SLIP_FOOT_ALPHA = 0.22f
private val SLIP_FOOT = 1.dp

/**
 * The opened page's photo-less face (F3): the name in the valence's cut on the stock,
 * with a foot line in the emotion's [spot]. Stands in the field's mat in place of the
 * photo, set as the entry sets it. [u] is the card unit.
 */
@Composable
internal fun CardSlip(
    name: String,
    valence: Valence,
    spot: Color,
    u: Dp,
    modifier: Modifier = Modifier,
    /** The name is a polite live region (a card just printed). */
    announceTitle: Boolean = false,
) {
    val colors = PebblesTheme.spine.colors
    val uSp = with(LocalDensity.current) { u.toSp().value }
    val nameType = remember(valence) { EntryTypes.entry(valence.intensity, valence.polarity).name }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = u * SLIP_MIN_UNITS)
            .drawBehind {
                val foot = SLIP_FOOT.toPx()
                drawRect(spot.copy(alpha = SLIP_FOOT_ALPHA), Offset(0f, size.height), size.copy(height = foot))
            }.background(colors.stock)
            .padding(vertical = u * SLIP_PAD_V_UNITS, horizontal = u * SLIP_PAD_H_UNITS),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name,
            style =
                SpineTypography
                    .cardSlipName(uSp, nameType.fontWeight, nameType.italic)
                    .copy(lineBreak = LineBreak.Heading, textAlign = TextAlign.Center),
            color = colors.ink,
            modifier =
                Modifier.fillMaxWidth().semantics {
                    heading()
                    if (announceTitle) liveRegion = LiveRegionMode.Polite
                },
        )
    }
}
