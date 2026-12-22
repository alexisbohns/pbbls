package app.pbbls.android.features.path.card

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.ui.render.stone.BLANK_STONE_PALETTE
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.features.path.card.logic.CardFlight
import app.pbbls.android.features.path.card.logic.TurnSettle
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.resolveDrawing
import app.pbbls.android.features.path.spine.SpineCardShell
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin

/** The band's paper: the spot into the stock, 19 % on paper and 24 % at Night (back-token3 `--band`). */
private const val BAND_PAPER = 0.19f
private const val BAND_PAPER_NIGHT = 0.24f

/** The turn's camera, in Skia's units per dp of density (pebble card spec §Behaviour). */
private const val TURN_CAMERA_DISTANCE = 12f

/** Pixels in one of Skia's camera units, the inch at 72 dpi (`SkCamera3D`), which HWUI's `cameraDistance` is in. */
private const val SKIA_CAMERA_UNIT = 72f

private const val HALF_TURN_DEG = 180f

/** The card's shell, for tests: its own content has no text to find it by. */
internal const val PEBBLE_CARD_TAG = "pebble_card"

/** What a bare object's verso layer has past its shell: the shell's shadow reaches 18 dp below, its lip a little less. */
private val BARE_ROOM = 32.dp

private enum class FaceSlot { RECTO, VERSO, VERSO_PROBE, BAND }

/**
 * The held card (pebble card spec): a still shell, a face that shows the recto or the
 * verso, the collection band wrapped across the face's foot on the verso, and the still
 * footer.
 *
 * Both faces are composed at the card's width and the face area takes the taller, so
 * turning never changes the card's size; the verso fills that height, so its stone
 * centres. Both faces are placed, ready to draw ([face]); only the face in front is seen,
 * and only it speaks to TalkBack.
 *
 * The turn (pebble card spec §Behaviour, [CardTurnState]): the face area alone rotates on
 * Y inside the still shell, by the footer's button, a horizontal drag toward the start
 * edge (a flick carries it, a release short of the half reverts), or a changed
 * request ([requestedFace], [faceRequest]); the face in front swaps at 90°, edge-on. For TalkBack the footer's
 * button is the turn: a custom action on the card would sit on a node TalkBack never
 * focuses. Under reduced motion the faces crossfade, and only the incoming one speaks.
 * While it turns, the face shrinks by exactly what perspective adds to its near edge, so
 * the near corners stay inside the shell's clip rather than being cut by it, and the far
 * edge recedes as on a real card.
 *
 * The footer names the face that is not in front: it switches at the half, with the
 * picture, so a drag held past the half offers the turn back. It reads the turn itself
 * ([TurnFooter]), so the half recomposes the footer alone.
 *
 * @param detail a moment with a pebble: only a pebble has a card.
 * @param ratio the photo's width / height; null until probed.
 * @param photoUrl the signed original; null until signed.
 * @param thumbUrl the signed thumb, the photo's placeholder.
 * @param soulsById the souls cache, for the recto's marks.
 * @param domains the reference domains, for the postmarks' glyphs.
 * @param requestedFace the face showing first, and the face the card turns to on each new
 *   request after: beside Path the detail entry stays while its key changes (a stone
 *   pressed after its card, or either pressed again).
 * @param faceRequest which press asked for [requestedFace]. A new one is a new request even
 *   for the same face, so pressing the card again turns back a card turned by hand since
 *   to the recto; a request for the face already showing turns nothing.
 * @param zone where the recto's day, time and dateline fall, as `SpineWeek` takes its own.
 * @param turnProgressOverride a turn frozen part way, for previews; it shows the rotation
 *   even where previews report reduced motion.
 * @param printing the mark is printing onto this object ([MarkPrint]): it holds no shared bounds (the bare object under
 *   the print is the other one of its key), a model change is at once, and a bare model is the object alone, its dateline
 *   and footer being the print's blocks ([PebbleCardBlocks]). `classic` keeps them, inside its shell.
 * @param printed this card has just been printed: its object (classic: its title) is a polite live region, so TalkBack
 *   says once that the pebble arrived.
 * @param leaving the moment has been deleted and its page is closing: the card fades rather
 *   than fly back into the slot of a row that is gone.
 *
 * Every model but `classic` brings its own ground ([MomentObjectSpec.wearsCardShell] false), so the recto is the object
 * itself, bare at the card's width and at its own size (the same drawing the Path made, so the flight runs object to object),
 * with its dateline and footer under it and no shell around the card; the verso, when the card turns, is its own shell at
 * the object's width.
 * A card whose object is shorter than its verso takes the verso's room only once it has turned (the verso overflows the area
 * while it turns, and the area grows when the turn lands), so a short object sits tight to its words. `classic` is the card
 * it always was: the shell around the faces and the footer, the leaf inside its recto. The turn works the same for every model.
 *
 * @param markLanding how far the pebble's mark has landed on the object, 0 (absent) to 1 (laid): the print's, handed to the
 *   models that carry a mark. `classic` carries none.
 * @param underChrome the alpha of what a bare model prints under its object (its leaf and footer), which does not fly with
 *   it ([rememberPageChrome]). `classic`'s flies inside its shell.
 * @param seed the Path's pressed moment while the moment loads, when [detail] is only what the Path knew of it. The object is
 *   resolved and drawn from this row, as the Path did ([MomentObjectSnapshot.from]): a detail made up of less (it cannot
 *   hold a voice note) would resolve another proposal, and the object that flew in would swap.
 * @param drawing the models' pictures; a seam for tests and the lab, never passed by the page.
 *
 * The shell is the far end of the Spine card's shared bounds (`sharedCardBounds`, pebble card
 * spec §Behaviour) while the recto is the face in front ([CardFlight.heldCardFlies]): opened
 * on the recto, it flies in from its slot, and it flies home on back unless it was turned to
 * its verso since, when it fades; opened on the verso by the stone and turned to the recto,
 * it flies home. Never while it prints ([printing]).
 */
@Composable
internal fun PebbleCard(
    detail: MomentDetail,
    palette: EmotionPalette?,
    ratio: Float?,
    photoUrl: String?,
    thumbUrl: String?,
    soulsById: Map<String, SoulWithGlyph>,
    domains: List<Domain>,
    modifier: Modifier = Modifier,
    requestedFace: CardFace = CardFace.RECTO,
    faceRequest: Int = 0,
    zone: ZoneId = ZoneId.systemDefault(),
    turnProgressOverride: Float? = null,
    printing: Boolean = false,
    printed: Boolean = false,
    leaving: Boolean = false,
    markLanding: Float = 1f,
    underChrome: () -> Float = { 1f },
    seed: PathMoment? = null,
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val pebble = requireNotNull(detail.pebble) { "only a pebble has a card" }
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion() && turnProgressOverride == null
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val turn =
        rememberSaveable(saver = CardTurnState.saver(scope)) {
            CardTurnState(requestedFace, scope, initialProgress = turnProgressOverride ?: 0f)
        }
    // Saved with the face, so a restored card turned by hand is not turned back to the request.
    var answered by rememberSaveable { mutableStateOf(requestedFace) }
    var answeredRequest by rememberSaveable { mutableIntStateOf(faceRequest) }
    LaunchedEffect(requestedFace, faceRequest) {
        if (requestedFace != answered || faceRequest != answeredRequest) {
            // A turn or a drag in flight finishes first; then the card turns if it will not land there.
            turn.awaitFree()
            turn.turnTo(requestedFace, reduceMotion)
            // Answered only once acted on: a request still waiting when the state is saved is not
            // saved as answered, so the restored card takes it up again.
            answered = requestedFace
            answeredRequest = faceRequest
        }
    }
    val colors = PebblesTheme.spine.colors
    val stone = remember(palette) { palette?.toStonePalette() ?: BLANK_STONE_PALETTE }
    val spot = StoneTones.spot(stone, colors.isNight)

    val (spec, snapshot) = rememberHeldLook(detail, seed, ratio, pebble.skin, reduceMotion)
    val objectContext = rememberOpenedContext(detail, palette, soulsById, markLanding)

    // A card changed elsewhere (or picked on this page) brings another model: the whole card cross-fades to it, whether it wears
    // the classic shell or not, its height easing with the fade so the words below never jump. One model, the usual case: one card.
    // Under a print the page is already changing: a second fade on top of it would show a third object.
    ModelCrossfade(target = spec, reduceMotion = reduceMotion || printing, modifier = modifier.fillMaxWidth()) { shownSpec, incoming ->
        BoxWithConstraints(
            Modifier.fillMaxWidth().then(if (incoming) Modifier else Modifier.clearAndSetSemantics {}),
            contentAlignment = Alignment.TopCenter,
        ) {
            val shelled = resolveDrawing(shownSpec, drawing).spec.wearsCardShell
            val width = CardLayout.cardWidth(maxWidth)
            val u = width / CardLayout.U_DIVISOR
            // The committed face, which changes only when a turn lands, so the card does not
            // recompose through a turn's frames for this.
            val flies = incoming && CardFlight.heldCardFlies(turn.face, printing = printing, leaving = leaving)
            val area: @Composable (shown: () -> CardFace, areaModifier: Modifier) -> Unit = { shown, areaModifier ->
                FaceArea(
                    shown = shown,
                    u = u,
                    recto = {
                        FaceContent(inFront = shown() == CardFace.RECTO) {
                            if (shelled) {
                                CardRecto(
                                    detail,
                                    palette,
                                    u,
                                    ratio,
                                    photoUrl,
                                    thumbUrl,
                                    soulsById,
                                    zone = zone,
                                    announceTitle = printed,
                                )
                            } else {
                                HeldObject(
                                    spec = shownSpec,
                                    snapshot = snapshot,
                                    width = width,
                                    context = objectContext,
                                    drawing = drawing,
                                    // The shared bounds sit on the object, never on the area it is placed in.
                                    modifier = sharedCardBounds(detail.id, width, enabled = flies),
                                    announce = printed,
                                )
                            }
                        }
                    },
                    verso = { bandHeight, measureOnly ->
                        FaceContent(inFront = shown() == CardFace.VERSO) {
                            val face: @Composable () -> Unit = {
                                CardVerso(
                                    pebble,
                                    palette,
                                    u,
                                    domains,
                                    bandHeight,
                                    measureOnly = measureOnly,
                                )
                            }
                            if (shelled) {
                                face()
                            } else {
                                // A bare object has no shell round the card, so the verso brings its own, at the object's width.
                                SpineCardShell(
                                    palette,
                                    pebble.valence.polarity,
                                    pebble.valence.intensity,
                                    if (measureOnly) Modifier.fillMaxSize() else Modifier.padding(BARE_ROOM).fillMaxSize(),
                                ) { face() }
                            }
                        }
                    },
                    band = {
                        FaceContent(inFront = shown() == CardFace.VERSO) {
                            CollectionBand(
                                names = pebble.collections.map { it.name },
                                paper = StoneTones.mixOklab(spot, if (colors.isNight) BAND_PAPER_NIGHT else BAND_PAPER, colors.stock),
                                ink = colors.ink,
                                edge = spot,
                            )
                        }
                    },
                    // A bare object's card is as tall as the object until the card is turned to its verso.
                    fitRecto = { !shelled && turn.face == CardFace.RECTO },
                    bareRoom = if (shelled) 0.dp else BARE_ROOM,
                    modifier = areaModifier,
                )
            }
            val faces: @Composable () -> Unit = {
                if (reduceMotion) {
                    Crossfade(
                        targetState = turn.face,
                        modifier = Modifier.turnDrag(turn, reduceMotion = true, rtl = rtl),
                        animationSpec = tween(TURN_FADE_MS),
                        label = "card face",
                    ) { face ->
                        // The outgoing face fades out silent: only the incoming one speaks.
                        area({ face }, if (face == turn.face) Modifier else Modifier.clearAndSetSemantics {})
                    }
                } else {
                    area({ turn.front }, Modifier.turnDrag(turn, reduceMotion = false, rtl = rtl).turnLayer(turn, rtl))
                }
            }
            val footer: @Composable () -> Unit = {
                TurnFooter(turn, pebble.visibility, spot, reduceMotion)
            }
            if (shelled) {
                SpineCardShell(
                    palette = palette,
                    polarity = pebble.valence.polarity,
                    intensity = pebble.valence.intensity,
                    modifier =
                        sharedCardBounds(detail.id, width, enabled = flies)
                            .width(width)
                            .testTag(PEBBLE_CARD_TAG),
                ) {
                    Column {
                        faces()
                        footer()
                    }
                }
            } else {
                Column(Modifier.width(width).testTag(PEBBLE_CARD_TAG)) {
                    faces()
                    if (!printing) {
                        Column(Modifier.pageChrome(underChrome)) {
                            HeldObjectLeaf(turn, detail, u, zone)
                            footer()
                        }
                    }
                }
            }
        }
    }
}

/**
 * A bare model's dateline and footer apart from its object, for the print's blocks ([MarkPrint]): what [PebbleCard] shows
 * under the object at rest, on the recto, at the same width. Seen only under a print, so neither pressed nor read.
 */
@Composable
internal fun PebbleCardBlocks(
    detail: MomentDetail,
    palette: EmotionPalette?,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val pebble = requireNotNull(detail.pebble) { "only a pebble has a card" }
    val scope = rememberCoroutineScope()
    val turn = remember { CardTurnState(CardFace.RECTO, scope) }
    val colors = PebblesTheme.spine.colors
    val stone = remember(palette) { palette?.toStonePalette() ?: BLANK_STONE_PALETTE }
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val width = CardLayout.cardWidth(maxWidth)
        Column(Modifier.width(width)) {
            HeldObjectLeaf(turn, detail, width / CardLayout.U_DIVISOR, zone)
            TurnFooter(turn, pebble.visibility, StoneTones.spot(stone, colors.isNight), reduceMotion = false)
        }
    }
}

/**
 * The face area's turn: [turn]'s progress as a rotation on Y. The end edge lifts toward
 * the eye and swings over to the start edge, as a page turned by its edge does under a
 * finger dragging toward the start (negative degrees in LTR, mirrored in RTL). Past the
 * half the other face is in front, a half-turn on, so its rotation runs back from 90° to
 * 0° and its text reads the right way round. Drawn in the layer alone: no frame of a turn
 * re-measures, and only the half recomposes: the footer ([TurnFooter]) and the faces'
 * semantics.
 *
 * Perspective makes the near edge taller than the card by `d / (d - w/2 · sin θ)`; the
 * scale `d / (d + w/2 · sin θ)` brings the near edge back to exactly the card's height, so
 * the shell's clip never cuts its corners. `d` is the camera's distance in pixels: HWUI
 * takes `cameraDistance` in Skia's camera units, inches of [SKIA_CAMERA_UNIT] pixels.
 */
private fun Modifier.turnLayer(
    turn: CardTurnState,
    rtl: Boolean,
): Modifier =
    graphicsLayer {
        val t = turn.progress.value
        cameraDistance = TURN_CAMERA_DISTANCE * density
        rotationY = (if (t > TURN_HALF) t - 1f else t) * HALF_TURN_DEG * (if (rtl) 1f else -1f)
        val lean = sin(PI * t).toFloat() * size.width / 2f
        val fit = 1f / (1f + lean / (cameraDistance * SKIA_CAMERA_UNIT))
        scaleX = fit
        scaleY = fit
    }

/**
 * The drag that turns the card (pebble card spec §Behaviour): toward the start edge, in
 * turns of the face area's width ([TurnSettle.progress]); released, it settles by
 * [TurnSettle.target] on the finger's speed in turns a second. A horizontal detector, so
 * the page's vertical scroll keeps every drag that starts vertical. Read outside the
 * rotating layer, so the finger is measured on the page, not on the turned face.
 */
private fun Modifier.turnDrag(
    turn: CardTurnState,
    reduceMotion: Boolean,
    rtl: Boolean,
): Modifier =
    pointerInput(turn, reduceMotion, rtl) {
        val tracker = VelocityTracker()
        val toStart = if (rtl) -1f else 1f
        var dragPx = 0f
        var taken = false
        val width = { size.width.toFloat() }
        try {
            detectHorizontalDragGestures(
                onDragStart = {
                    tracker.resetTracking()
                    dragPx = 0f
                    taken = turn.startDrag()
                },
                onDragEnd = {
                    if (taken) {
                        val velocity = if (width() > 0f) -tracker.calculateVelocity().x * toStart / width() else 0f
                        turn.release(TurnSettle.progress(dragPx, width()), velocity, reduceMotion)
                    }
                    taken = false
                },
                onDragCancel = {
                    if (taken) turn.cancelDrag()
                    taken = false
                },
            ) { change, dragAmount ->
                if (taken) {
                    change.consume()
                    tracker.addPointerInputChange(change)
                    dragPx += dragAmount * toStart
                    turn.drag(TurnSettle.progress(dragPx, width()), reduceMotion)
                }
            }
        } finally {
            // The gesture's coroutine was cancelled mid-drag (the modifier's keys changed, the
            // card left): no callback will end the drag, and a held drag blocks every turn.
            if (taken) turn.cancelDrag()
        }
    }

/**
 * The still footer for [turn]: it names the face not in front. Reading the turn here
 * rather than in [PebbleCard] keeps the recomposition at the half to the footer.
 */
@Composable
private fun TurnFooter(
    turn: CardTurnState,
    visibility: Visibility,
    stone: Color,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    CardFooter(
        visibility = visibility,
        turnTo = turn.front.other().toTarget(),
        stone = stone,
        // Ignored while a turn runs; the button has nothing to report.
        onTurn = { turn.turn(reduceMotion) },
        modifier = modifier,
    )
}

/**
 * One face's content, silent to TalkBack while it is not in front: both faces stay
 * composed, so the hidden one would otherwise still be read. Passes the face area's
 * least size on, which the faces are measured with.
 */
@Composable
private fun FaceContent(
    inFront: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.then(if (inFront) Modifier else Modifier.clearAndSetSemantics {}), propagateMinConstraints = true) { content() }
}

/**
 * The verso's two contents for one band height: the real face, and a probe that
 * measures without painting (`measureOnly`) and says nothing to TalkBack. Rebuilt only
 * when the band's height changes, so `subcompose` is not handed a new lambda every pass.
 */
private class VersoSlots(
    private val verso: @Composable (bandHeight: Dp, measureOnly: Boolean) -> Unit,
) {
    private var bandHeight: Dp? = null
    var face: @Composable () -> Unit = {}
        private set
    var probe: @Composable () -> Unit = {}
        private set

    fun at(height: Dp): VersoSlots {
        if (height != bandHeight) {
            bandHeight = height
            face = { verso(height, false) }
            probe = { Box(Modifier.clearAndSetSemantics {}) { verso(height, true) } }
        }
        return this
    }
}

/**
 * The face slot: both faces composed at one width, the area as tall as the taller, both
 * placed and the one in front seen ([face]). On the verso the band, measured first so the
 * verso can leave it room, lies over the face's foot, edge to edge.
 *
 * One probe, the verso measured free without its stone painted, gives the verso's own
 * height; the recto is measured once with that as its least height, so its height is the
 * taller of the two, and the verso is measured once at it. Each real face is composed
 * once, so the photo is fetched and the stone painted once.
 *
 * Neither the measure block nor the placement reads the turn's progress (only [fitRecto], the committed face, which a
 * landed turn changes once). Which face is in front
 * ([shown], derived from the turn's progress) is read only in the faces' layers, so the
 * half changes two layers' alpha and neither re-measures nor re-places the area; the
 * rotation itself is in the caller's layer.
 */
@Composable
private fun FaceArea(
    shown: () -> CardFace,
    u: Dp,
    recto: @Composable () -> Unit,
    verso: @Composable (bandHeight: Dp, measureOnly: Boolean) -> Unit,
    band: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    fitRecto: () -> Boolean = { false },
    bareRoom: Dp = 0.dp,
) {
    val slots = remember(verso) { VersoSlots(verso) }
    SubcomposeLayout(modifier) { constraints ->
        val width = constraints.maxWidth
        val bandPlaceable = subcompose(FaceSlot.BAND, band).firstOrNull()?.measure(Constraints.fixedWidth(width))
        val bandHeight = bandPlaceable?.height ?: 0
        val versoSlots = slots.at(bandHeight.toDp())
        // Not intrinsics: the stone's sized aspect box and the faces' custom layouts answer
        // them at the caller's width rather than their own.
        val versoNatural =
            subcompose(FaceSlot.VERSO_PROBE, versoSlots.probe)
                .first()
                .measure(Constraints(minWidth = width, maxWidth = width))
                .height
        // A bare object's card fits its recto ([fitRecto]); the verso is then as tall as it is, and runs past the area.
        val fit = fitRecto()
        val rectoPlaceable =
            subcompose(FaceSlot.RECTO, recto)
                .first()
                .measure(Constraints(minWidth = width, maxWidth = width, minHeight = if (fit) 0 else versoNatural))
        val height = rectoPlaceable.height
        // The verso is as tall as its own natural height or the recto's, whichever is more, wherever the area ends: the band
        // lies at the verso's foot, not the area's.
        val versoHeight = maxOf(height, versoNatural)
        // A bare object's verso brings its own shell; its layer is wider than the shell by [bareRoom] all round, so the
        // shell's shadow and lip are not cut at the layer's edge.
        val room = bareRoom.roundToPx()
        val versoPlaceable =
            subcompose(FaceSlot.VERSO, versoSlots.face).first().measure(Constraints.fixed(width + 2 * room, versoHeight + 2 * room))
        val bandTop = versoHeight - CardLayout.bandFoot(u).roundToPx() - bandHeight
        layout(width, height) {
            // A bare recto is drawn in no layer of its own: the object has its raster, and an offscreen layer would clip its
            // shadow and its tilted corners at the frame.
            rectoPlaceable.placeWithLayer(0, 0) { face(shown() == CardFace.RECTO, offscreen = bareRoom == 0.dp) }
            versoPlaceable.placeWithLayer(-room, -room) { face(shown() == CardFace.VERSO) }
            bandPlaceable?.placeWithLayer(0, bandTop) { face(shown() == CardFace.VERSO) }
        }
    }
}

/**
 * A face's own layer: drawn offscreen, seen only while [inFront].
 *
 * Offscreen, the face is rendered once into a texture of its own, and the turn rotates the
 * texture: drawn into the rotating layer itself, every frame of the turn redrew the verso's
 * mat print, rings, postmarks and lockup in perspective, two to three times the recto's GPU
 * time and past the frame on a Pixel 8. At rest the texture is drawn pixel for pixel; it
 * costs a face-sized texture per face while the card is shown.
 *
 * The hidden face stays placed at alpha 0 rather than unplaced: its display list is recorded
 * and its texture rendered when the card opens, while HWUI skips drawing a node at alpha 0,
 * so the half only swaps two alphas. Unplaced, the face was placed, recorded and rasterised
 * in the half's own frame, which dropped it.
 */
private fun GraphicsLayerScope.face(
    inFront: Boolean,
    offscreen: Boolean = true,
) {
    alpha = if (inFront) 1f else 0f
    if (offscreen) compositingStrategy = CompositingStrategy.Offscreen
}
