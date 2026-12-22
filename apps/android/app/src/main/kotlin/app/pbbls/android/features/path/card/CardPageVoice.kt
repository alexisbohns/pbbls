package app.pbbls.android.features.path.card

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val CARD_TO_VOICE = 24.dp

/** The machine's shadow falls about 40 dp below it: the page's scroll keeps that much room under it. */
private val VOICE_FOOT = 40.dp

/**
 * The moment's voice on a pebble's page, in the scrolling column under the card (iOS prints it among the page's
 * blocks; Android keeps the words on the card). At the card's width, centred.
 */
@Composable
internal fun CardPageVoice(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = CardLayout.PAGE_MARGIN)
            .wrapContentWidth()
            .widthIn(max = CardLayout.MAX_WIDTH)
            .padding(top = CARD_TO_VOICE, bottom = VOICE_FOOT),
    ) {
        content()
    }
}
