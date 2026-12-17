package app.pbbls.android.features.path.card

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

private val CARD_TO_VOICE = 24.dp

/** The machine's shadow falls about 40 dp below it: the page's scroll keeps that much room under it. */
private val VOICE_FOOT = 40.dp

/**
 * The moment's voice on a pebble's page, in the scrolling column under the card (iOS prints it among the page's
 * blocks; Android keeps the words on the card). At the card's width, centred.
 *
 * While the card prints in ([completion]) it arrives on the footer's window, seen but neither pressed nor read.
 * It is laid out at rest the whole time, so the print never moves the card.
 */
@Composable
internal fun CardPageVoice(
    completion: CardCompletionState?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = CardLayout.PAGE_MARGIN)
            .wrapContentWidth()
            .widthIn(max = CardLayout.MAX_WIDTH)
            .padding(top = CARD_TO_VOICE, bottom = VOICE_FOOT)
            .printing(completion, PrintPart.FOOTER)
            .then(if (completion != null) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        content()
    }
}
