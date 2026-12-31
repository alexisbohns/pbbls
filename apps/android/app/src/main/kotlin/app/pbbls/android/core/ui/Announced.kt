package app.pbbls.android.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Longer than Compose gathers semantics changes for: each step is one that a screen reader sees. */
internal const val ANNOUNCE_BEAT_MS = 200L

/** Then it is no longer there to be found by a swipe: the page's own line is. */
private const val SAID_FOR_MS = 5_000L

/** Said by TalkBack each time [text] changes, and never seen; nothing while it is null. */
@Composable
internal fun Announced(text: String?) {
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            text?.let { contentDescription = it }
        },
    )
}

/**
 * What did not go through, as the page writes it, or a question it asks. [times] moves when the same thing fails again, which
 * is said again.
 */
internal data class Failure(
    val text: String,
    val times: Int = 0,
    /** Something over the page says it as it comes: it is never said here. */
    val isSaidOver: Boolean = false,
    /** It stands, and does not show for now: said when it does, unless it was already. */
    val isHidden: Boolean = false,
) {
    /** What is remembered of one that was said. */
    val mark: String get() = "$times $text"
}

@Composable
internal fun failure(
    @StringRes messageRes: Int?,
    times: Int = 0,
    /** The line that a sheet over the page says by itself. */
    @StringRes saidOver: Int? = null,
): Failure? = messageRes?.let { Failure(stringResource(it), times, isSaidOver = it == saidOver) }

/**
 * Says each failure of a page once, as it comes: TalkBack reads a live region that changes, not one that appears with its
 * text, so this one stands on the page from the start and the lines that show the failures carry none.
 *
 * TalkBack hears nothing of a page behind a sheet or a question, which are windows of their own: what comes meanwhile is
 * said once the page has the focus again.
 *
 * @param failures one place for each thing that can fail, always the same; null while it has not.
 * @param isCovered something else says it, a question over the page: what comes meanwhile is not said here, nor after.
 */
@Composable
internal fun AnnouncedFailures(
    vararg failures: Failure?,
    isCovered: Boolean = false,
) {
    val now = failures.toList()
    val isHeard = LocalWindowInfo.current.isWindowFocused
    // Kept through a rotation and a page opened over this one: what was heard is not said again on the way back.
    var heard by rememberSaveable { mutableStateOf<List<String?>>(emptyList()) }
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(now, isCovered, isHeard) {
        said = null
        val before = heard
        if (!isHeard && !isCovered) {
            heard = now.mapIndexed { place, it -> if (it == null || it.isSaidOver) it?.mark else before.getOrNull(place) }
            return@LaunchedEffect
        }
        val marks = now.mapIndexed { place, it -> if (it?.isHidden == true) before.getOrNull(place) else it?.mark }
        val fresh = now.filterIndexed { place, it -> it != null && !it.isSaidOver && marks[place] != before.getOrNull(place) }
        if (fresh.isEmpty() || isCovered) {
            heard = marks
            return@LaunchedEffect
        }
        // One that went is forgotten, even if another change cuts this short.
        heard = now.mapIndexed { place, it -> before.getOrNull(place).takeIf { _ -> it != null } }
        delay(ANNOUNCE_BEAT_MS)
        said = fresh.joinToString(" ") { it?.text.orEmpty() }
        delay(ANNOUNCE_BEAT_MS)
        heard = marks
        delay(SAID_FOR_MS)
        said = null
    }
    Announced(said)
}
