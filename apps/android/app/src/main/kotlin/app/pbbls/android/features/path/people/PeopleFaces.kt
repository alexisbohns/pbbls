package app.pbbls.android.features.path.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.ui.SoulMark
import app.pbbls.android.features.path.sharing.FaceMark
import app.pbbls.android.features.path.sharing.FaceShapes
import app.pbbls.android.features.path.sharing.FaceTone

private const val SHOWN = 3
private val SIDE = 28.dp
private val DRAWING = 14.dp
private val OVERLAP = 8.dp

/** Who was there, small, beside the moment's name: three faces at most, then "+N". Silent: the moment's page names them. */
@Composable
internal fun PeopleFaces(
    people: List<SoulWithGlyph>,
    modifier: Modifier = Modifier,
) {
    if (people.isEmpty()) return
    Row(modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(-OVERLAP)) {
        people.take(SHOWN).forEach { soul ->
            FaceMark(FaceShapes.Connections, FaceTone.OPEN, SIDE) { tint -> SoulMark(soul.glyph, tint, Modifier.size(DRAWING)) }
        }
        if (people.size > SHOWN) {
            FaceMark(FaceShapes.Connections, FaceTone.COUNT, SIDE) { tint ->
                Text("+${people.size - SHOWN}", style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, softWrap = false)
            }
        }
    }
}
