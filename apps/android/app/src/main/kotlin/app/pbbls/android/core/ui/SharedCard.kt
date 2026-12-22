package app.pbbls.android.core.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * The scope a card flies in between its slot on the Spine and the held card (#1135, pebble
 * card spec §Behaviour, open and close): `RootScreen`'s `SharedTransitionLayout` around the
 * one `NavDisplay`, provided only while a detail covers its list (one pane). Beside the list
 * on two panes it is null, and the detail fades through as before. A window change mid-flight
 * (a fold, a resize to two panes) withdraws the scope and drops the bounds: the card jumps.
 *
 * This is UI plumbing, not a service: nothing calls it, and leaf modifiers read it where
 * they lay out, as `LocalSheetOverlaySlot` is read. The android CLAUDE.md rule of exactly
 * three locals governs services a screen calls, which still come through `hiltViewModel()`.
 * Null by default, so previews, screenshot tests and the debug Spine Lab need no setup and
 * get no flight. (A decision-log entry records this in the card stack's last part.)
 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** The bounds key both ends of a card's flight share: one per moment. */
fun sharedCardKey(momentId: String): String = "card-$momentId"

/**
 * The card shell's end of the flight, for the moment [momentId]: the Spine's card and the
 * held card each put it on their shell, outside its shadow and clip, so the whole card
 * flies. A no-op without a [LocalSharedTransitionScope], or when not [enabled] (a stone's
 * press opens the verso with no flight; a card printing into its place stays put).
 *
 * Scaled, not remeasured: each card keeps the layout it has at rest and is scaled to the
 * flying bounds' width, top aligned, so the photo grows in place while the rest of the held
 * card is revealed under it. Remeasuring would lay out the held card's two faces (one of
 * them subcomposed twice) at a new width on every frame. Not clipped to the card's corners:
 * the held card's foot overhangs the flying bounds while it fades, but with an
 * `OverlayClip` the detail page drew nothing from the first frame of the close on a Pixel 8,
 * a black flash until the Path faded in; without one it fades out as it should. The bounds
 * hold the card's shadow too: see [SHADOW_ROOM_SHARE].
 *
 * [enter] and [exit] are the content's own transitions while it flies (Compose's defaults: a cross-fade of the two ends); tests hold
 * both ends visible to compare them.
 *
 * Reads `LocalNavAnimatedContentScope`, so it must sit inside a `NavDisplay` entry whenever
 * the scope is provided, which the root guarantees.
 */
@Suppress("ModifierFactoryExtensionFunction") // It heads each shell's chain, from composition locals.
@Composable
fun sharedCardBounds(
    momentId: String,
    width: Dp,
    enabled: Boolean = true,
    enter: EnterTransition = fadeIn(),
    exit: ExitTransition = fadeOut(),
): Modifier {
    val scope = LocalSharedTransitionScope.current
    if (scope == null || !enabled) return Modifier
    val visibility = LocalNavAnimatedContentScope.current
    val room = with(LocalDensity.current) { (width * SHADOW_ROOM_SHARE).roundToPx() }
    val shared =
        with(scope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(sharedCardKey(momentId)),
                animatedVisibilityScope = visibility,
                enter = enter,
                exit = exit,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            )
        }
    // The shared bounds are a layer of their own size, and what a card paints past its frame (the cast shadow, an object's tilted
    // corners) is cut at that size for the whole flight and pops in when it lands. So the bounds are made [SHADOW_ROOM_SHARE] of the card's width larger on
    // every side than the card, as `objectRaster` grows its layer, and nothing else sees it: the first layout shrinks what it
    // reports and places the bigger node over the room, the second gives the card the constraints it would have had, unchanged.
    return Modifier
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.offset(2 * room, 2 * room))
            layout(placeable.width - 2 * room, placeable.height - 2 * room) { placeable.place(-room, -room) }
        }.then(shared)
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.offset(-2 * room, -2 * room))
            layout(placeable.width + 2 * room, placeable.height + 2 * room) { placeable.place(room, room) }
        }
}

/**
 * What the flight's bounds hold past a card's frame on every side, as a share of the card's own [sharedCardBounds] width.
 *
 * A share, not a fixed length: the bounds are scaled by their width, so the two ends only stay one object if the room is the same
 * share of both widths (a fixed 40 dp showed the object twice, 11 to 15 dp apart, while it flew).
 *
 * Measured from the models' own shadow rooms at 100 units of width (`ObjectShadowLayer.room` and the tag's tilt, the worst side):
 * instant 8.7, old print 8.4, cassette 8.7, telegram 10.2, tag with a photo 9.8, tag with no photo 13.0 (its tilted corners). So
 * 0.14 holds every model. The classic card's shadow is a length, not a share (about 32 dp below, `SpineCardShell`): 0.14 holds it
 * from a card 230 dp wide up; a narrower one (the Path's least is 180) loses the faintest tail of it for the flight.
 */
internal const val SHADOW_ROOM_SHARE = 0.14f
