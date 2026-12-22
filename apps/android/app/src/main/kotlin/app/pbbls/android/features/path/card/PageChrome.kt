package app.pbbls.android.features.path.card

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.ui.LocalSharedTransitionScope

/** iOS `HeldCardHost`: the chrome fades in over the end of the flight. */
private const val CHROME_DELAY_MS = 180
private const val CHROME_MS = 270

/**
 * How much of the page's own blocks shows while an object flies in (iOS `HeldCardHostModel.chrome`): 0 as the flight
 * starts, coming in as the object lands, and 1 from the first frame when nothing flies (no shared scope, the entry not
 * arriving, reduced motion, a page come back to).
 *
 * @param flies the open may fly: the Path pressed a moment that draws an object. Read at the first composition only.
 * @return the alpha, to be read in a layer or a derived state.
 */
@Composable
internal fun rememberPageChrome(flies: Boolean): () -> Float {
    val scope = LocalSharedTransitionScope.current
    val arriving = scope != null && LocalNavAnimatedContentScope.current.transition.currentState != EnterExitState.Visible
    val reduceMotion = rememberReduceMotion()
    // Saved: a page restored or returned to has landed already.
    var landed by rememberSaveable { mutableStateOf(false) }
    val chrome = remember { Animatable(if (flies && arriving && !reduceMotion && !landed) 0f else 1f) }
    LaunchedEffect(chrome) {
        if (chrome.value < 1f) chrome.animateTo(1f, tween(CHROME_MS, delayMillis = CHROME_DELAY_MS, easing = EaseOut))
        landed = true
    }
    return remember(chrome) { { chrome.value } }
}

/**
 * Fades what it is put on by [chrome]; while it cannot be seen it is neither pressed, focused nor read (iOS
 * `allowsHitTesting`). The alpha modulates each draw rather than a layer of the node's size, so no shadow is cut at
 * its edge.
 */
@Composable
internal fun Modifier.pageChrome(chrome: () -> Float): Modifier {
    val hidden by remember(chrome) { derivedStateOf { chrome() == 0f } }
    return graphicsLayer {
        alpha = chrome()
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }.then(if (hidden) Untouchable else Modifier)
}

/** Takes every touch before anything under it sees it, refuses focus and says nothing. */
private val Untouchable =
    Modifier
        .clearAndSetSemantics {}
        .focusProperties { onEnter = { cancelFocusChange() } }
        .focusGroup()
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
