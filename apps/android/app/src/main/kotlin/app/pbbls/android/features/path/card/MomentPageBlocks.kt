package app.pbbls.android.features.path.card

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.iconRes
import app.pbbls.android.core.ui.labelRes
import app.pbbls.android.features.path.card.block.PebbleBlock
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.logic.PageBlock
import app.pbbls.android.features.path.card.logic.PageBlocks

private val HAIRLINE = 1.dp
private val PRIVACY_GLYPH = 16.dp
private val PRIVACY_GLYPH_GAP = 8.dp

/**
 * What the opened page prints below the card, on the page's ground with no container (iOS `MomentPageBlocks`): a pebble's
 * sharing row, the note, the voice and a pebble's collections, in [PageBlocks.shown] order with a hairline between neighbours, never before the
 * first or after the last. TalkBack reads them top to bottom. With none it emits nothing, so no gap is left for it.
 *
 * @param voice draws the moment's voice machine; the row shows when the moment has a voice and this is not null.
 */
@Composable
internal fun MomentPageBlocks(
    detail: MomentDetail,
    voice: (@Composable (VoiceNote) -> Unit)?,
    isPebble: Boolean,
    modifier: Modifier = Modifier,
) {
    val note = detail.voice.takeIf { voice != null }
    val collections = detail.pebble?.collections.orEmpty()
    val blocks = PageBlocks.shown(detail.description, note != null, isPebble, collections.isNotEmpty())
    if (blocks.isEmpty()) return
    val colors = PebblesTheme.spine.colors

    Column(modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            // Keyed by its kind: a note that arrives with the load must not remake the voice's machine under it.
            key(block) {
                if (index > 0) HorizontalDivider(thickness = HAIRLINE, color = colors.cardRule)
                when (block) {
                    PageBlock.SHARING -> detail.pebble?.let { SharingRow(it.visibility) }
                    PageBlock.NOTE ->
                        Text(
                            text = detail.description.orEmpty(),
                            style = SpineTypography.cardLeafBody,
                            color = colors.ink,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CardLayout.FOOTER_PADDING_H, vertical = CardLayout.FOOTER_PADDING_V),
                        )
                    PageBlock.VOICE ->
                        note?.let {
                            Box(Modifier.fillMaxWidth().padding(vertical = CardLayout.FOOTER_PADDING_V)) {
                                // A replaced recording gets a fresh machine.
                                key(it.id) { voice?.invoke(it) }
                            }
                        }
                    PageBlock.COLLECTIONS ->
                        CollectionsLine(
                            collections,
                            Modifier.padding(horizontal = CardLayout.FOOTER_PADDING_H, vertical = CardLayout.FOOTER_PADDING_V),
                        )
                }
            }
        }
    }
}

/**
 * The pebble page's blocks under its object (iOS `HeldCardPageBlocks`): [MomentPageBlocks], then the [PebbleBlock], at
 * the card's [width], centred. It carries the gap under the card and the page's foot itself, so the page at rest and the
 * print ([MarkPrint]) put them in the same place.
 *
 * @param stoneFocus moves TalkBack to the block's stone when a completion lands; see [PebbleBlock].
 * @param announce the stone cell says that the pebble arrived.
 * @param rows goes on the area above the box, which is empty with no rows: the page eases its growth there, so the box is
 *   pushed down rather than jumping.
 */
@Composable
internal fun PebblePageBlocks(
    detail: MomentDetail,
    palette: EmotionPalette?,
    domains: List<Domain>,
    voice: (@Composable (VoiceNote) -> Unit)?,
    width: Dp,
    modifier: Modifier = Modifier,
    rows: Modifier = Modifier,
    stoneFocus: FocusRequester? = null,
    announce: Boolean = false,
) {
    Column(
        modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .width(width)
            .padding(top = CardLayout.BLOCKS_GAP, bottom = CardLayout.PAGE_FOOT),
    ) {
        Box(rows.fillMaxWidth()) {
            MomentPageBlocks(detail, voice, isPebble = true, modifier = Modifier.padding(bottom = CardLayout.BLOCKS_GAP))
        }
        PebbleBlock(
            content = PebbleBlockContent.of(detail.pebble),
            pebble = detail.pebble,
            palette = palette,
            domains = domains,
            width = width,
            stoneFocus = stoneFocus,
            announce = announce,
        )
    }
}

/** The grade's glyph and its name in small caps; what it means is only for TalkBack (iOS `MomentPageBlocks.sharing`). */
@Composable
private fun SharingRow(
    visibility: Visibility,
    modifier: Modifier = Modifier,
) {
    val colors = PebblesTheme.spine.colors
    val grade = stringResource(visibility.labelRes)
    val spoken = stringResource(R.string.visibility_badge_a11y, grade) + ". " + stringResource(visibility.explanationRes)
    Row(
        modifier
            .fillMaxWidth()
            // The stop is the whole row, its padding included.
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(horizontal = CardLayout.FOOTER_PADDING_H, vertical = CardLayout.FOOTER_PADDING_V),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(visibility.iconRes),
            contentDescription = null,
            tint = colors.ink,
            modifier = Modifier.size(PRIVACY_GLYPH),
        )
        Spacer(Modifier.width(PRIVACY_GLYPH_GAP))
        Text(grade, style = SpineTypography.cardFooterGrade, color = colors.ink)
    }
}

/** The shipped sentence per grade, from the record flow's privacy step. */
@get:StringRes
private val Visibility.explanationRes: Int
    get() =
        when (this) {
            Visibility.SECRET -> R.string.record_privacy_secret_explanation
            Visibility.PRIVATE -> R.string.record_privacy_private_explanation
            Visibility.PUBLIC -> R.string.record_privacy_public_explanation
        }
