package app.pbbls.android.features.path

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.designsystem.DeleteErrorDialog
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.designsystem.rememberTouchExploration
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SharedPebbleLink
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.MomentDeleteDialog
import app.pbbls.android.core.ui.sharedCardBounds
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.card.CardPlaceholder
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.features.path.card.OpenedPage
import app.pbbls.android.features.path.card.PebbleCard
import app.pbbls.android.features.path.card.PebblePageBlocks
import app.pbbls.android.features.path.card.block.blockStoneJob
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.card.logic.CardFlight
import app.pbbls.android.features.path.card.logic.CardHeaderDate
import app.pbbls.android.features.path.card.logic.MarkPrintMotion
import app.pbbls.android.features.path.card.logic.PrintStart
import app.pbbls.android.features.path.card.markPrintViewport
import app.pbbls.android.features.path.card.pageChrome
import app.pbbls.android.features.path.card.rememberPageChrome
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.people.WhoWasThereLine
import app.pbbls.android.features.path.people.WhoWasThereSheet
import app.pbbls.android.features.path.people.WhoWasThereViewModel
import app.pbbls.android.features.path.people.peopleNames
import app.pbbls.android.features.path.sharing.SharingLine
import app.pbbls.android.features.path.sharing.SharingPage
import app.pbbls.android.features.path.sharing.SharingSheet
import app.pbbls.android.features.path.sharing.SharingViewModel
import app.pbbls.android.features.path.sharing.ShowToEffect
import app.pbbls.android.features.path.sharing.ShowToState
import app.pbbls.android.features.path.sharing.ShowToViewModel
import app.pbbls.android.features.path.sharing.sharingSummary
import app.pbbls.android.features.path.voice.MomentVoiceMachine
import app.pbbls.android.features.path.voice.OnAppStopped
import app.pbbls.android.features.path.voice.OnLeft
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.time.ZoneId
import kotlin.math.min

/**
 * The moment read page (#852, ports iOS `PebbleDetailSheet`, D7): a page on
 * phones (#1135) and a pane beside Path on large screens (#940). The scene
 * decides which. Loads a `MomentDetail` through [PebbleDetailViewModel], owns
 * its loading/error/retry state, hosts the top bar, and shows a pebble as the
 * held [PebbleCard], a bare moment as its object, both on the [OpenedPage].
 * System back is `NavDisplay`'s own: the delete runs uncancellable in the
 * ViewModel. Only while the moment is being shown to one more person
 * ([ShowToViewModel]) does back wait, for what came of it to be read.
 *
 * The object signs its photo through the ambient `LocalSnapURLCache`, and the ratio
 * comes from the Spine's own probe ([PebbleDetailViewModel.snapAspect]),
 * so a card opened from the Spine finds both already known.
 *
 * The top bar carries the moment's date. Its ⋮ menu (R7, [DetailMenu]) shares a public moment, says who can see it ([SharingSheet]), opens Edit moment ([onEditMoment]) and, when the moment
 * carries your pebble, Edit pebble ([onEditPebble]); returning from either is
 * picked up by [PebbleDetailViewModel.onResumed] rather than a callback. Its
 * last item, Delete, asks what to delete (R8): the moment closes the page
 * ([onMomentDeleted]), only the pebble leaves it open as a bare moment.
 *
 * A bare moment opens on its object, unsealed, flying from the Path as a pebble's does, and offers
 * "Make it a pebble" under it ([onCompleteRequested], A-8). The resume refresh brings the pebble back already
 * [PebbleDetailUiState.Content.completing], and the mark prints onto the object where it stands
 * ([MarkPrint], iOS `MarkPrint`): the page renders the print from the very frame the pebble arrives
 * in, plays it once, with one tick as the mark presses, and reports it shown
 * ([PebbleDetailViewModel.onCompletionShown]). It lands on the pebble's card. Interrupted:
 * - back leaves with the entry, and the print with it;
 * - a configuration change mid-print lands at rest (the print that was cut short is
 *   saved, so the new composition does not replay it);
 * - the object not whole on screen: the page scrolls it into view, then the mark prints;
 *   an object taller than the screen: a crossfade instead; reduced motion: at rest at once.
 *
 * @param showBack False beside Path on a large screen (#940): the list is the
 *   way back, and system back still pops.
 * @param haptics plays the print's tick; a seam for tests.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PebbleDetailScreen(
    momentId: String,
    modifier: Modifier = Modifier,
    isLanding: Boolean = false,
    onEditMoment: () -> Unit = {},
    onEditPebble: () -> Unit = {},
    onMomentDeleted: () -> Unit = {},
    onCompleteRequested: () -> Unit = {},
    showBack: Boolean = true,
    onBack: () -> Unit = {},
    viewModel: PebbleDetailViewModel = hiltViewModel(),
    sharing: SharingViewModel = hiltViewModel(),
    people: WhoWasThereViewModel = hiltViewModel(),
    showing: ShowToViewModel = hiltViewModel(),
    haptics: (TapHaptic) -> Unit = rememberTapHaptics { viewModel.hapticsOn },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val cardChoice by viewModel.cardChoice.collectAsStateWithLifecycle()
    val isDeleting by viewModel.isDeleting.collectAsStateWithLifecycle()
    val didDeleteFail by viewModel.didDeleteFail.collectAsStateWithLifecycle()
    val connections by sharing.connections.collectAsStateWithLifecycle()
    var sharingUnavailable by rememberSaveable { mutableStateOf(false) }
    val palettes = LocalEmotionPaletteService.current
    val context = LocalContext.current

    // Before the load, so the page's seals are pressed at the size the block asks them at.
    val sealSidePx = with(LocalDensity.current) { PebbleBlockLayout.SEAL.roundToPx() }
    LaunchedEffect(sealSidePx) { viewModel.sizeSeals(sealSidePx) }
    // And which picture its stone will ask for, at the block's size: the page's width is read when the moment lands.
    var pageWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val night = PebblesTheme.spine.colors.isNight
    val stones = LocalStonePictures.current
    LaunchedEffect(density, night, palettes, stones) {
        viewModel.dressStone { moment ->
            moment.pebble
                ?.let { blockStoneJob(it, palettes.familiesOf(it), night, pageWidthPx, density) }
                ?.let { stones.warm(it, PAGE_WARM_WAIT_MS) }
        }
    }
    LaunchedEffect(momentId) {
        showing.start(momentId)
        viewModel.start(momentId, isAsked = !isLanding)
    }
    val showTo by showing.state.collectAsStateWithLifecycle()

    // Every way out silences the voice: leaving the page for good (a rotation is not one), the app going, and the
    // back arrow and the entries this page opens (the callbacks below); the delete dialog does it in the ViewModel.
    // System back has no callback here: NavDisplay stops a popped entry's lifecycle before the page has slid away,
    // which [OnAppStopped] hears.
    OnLeft(viewModel::stopVoice)
    OnAppStopped(viewModel::stopVoice)
    val back = {
        viewModel.stopVoice()
        onBack()
    }
    // Nothing leaves the page while it shows the moment to one more person: what came of it is to be read here.
    val editMoment = {
        viewModel.stopVoice()
        if (!showTo.isRunning) onEditMoment()
    }
    val editPebble = {
        viewModel.stopVoice()
        if (!showTo.isRunning) onEditPebble()
    }
    val complete = {
        viewModel.stopVoice()
        if (!showTo.isRunning) onCompleteRequested()
    }
    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState, isBackEnabled = showTo.isRunning) { showing.leaveOnceSent() }
    ObserveUiEffects(showing.effects) { effect ->
        when (effect) {
            ShowToEffect.Changed -> viewModel.onOneMoreAnswered()
            is ShowToEffect.Gone -> viewModel.onMomentGone(effect.momentId)
            is ShowToEffect.ChangeSharing -> sharing.open(effect.detail, SharingPage.PARTS, effect.picked)
            ShowToEffect.Leave -> back()
        }
    }

    // The moment is deleted and the page closing: its card fades out with the page rather
    // than fly back into the slot of a row that is gone. Set before the pop, so the frame
    // that starts the close already has no shared bounds on the card.
    var leaving by remember { mutableStateOf(false) }
    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            PebbleDetailEffect.MomentDeleted -> {
                leaving = true
                onMomentDeleted()
            }
        }
    }

    // Returning from an edit entry must re-read the moment: the ViewModel is
    // scoped to the back stack entry, which survives that round trip.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    val detail = (uiState as? PebbleDetailUiState.Content)?.detail
    val pebble = detail?.pebble
    val palette = pebble?.emotion?.id?.let(palettes::palette)
    val families = rememberFamilies(pebble?.let { palettes.familiesOf(it) })
    val audiencesNamed by viewModel.audiencesNamed.collectAsStateWithLifecycle()
    val seedSharing = remember(audiencesNamed, momentId) { viewModel.audienceOf(momentId) }
    val namedSharing = if (detail != null) detail.sharing else seedSharing
    LaunchedEffect(namedSharing) { sharing.nameRow(namedSharing) }

    // The cover photo's ratio, from the same process-wide probe as the Path's; the object signs the photo itself.
    // Keyed on the prefix, so an edit that swaps the photo never keeps the last one's. While the moment loads, the
    // Path's seed names it (the object it drew is on this page already).
    val seed = viewModel.seedFor(momentId)
    val prefix =
        if (detail == null) {
            seed?.firstSnapPath
        } else {
            detail.sortedSnaps
                .firstOrNull()
                ?.storagePath
        }
    var ratio by remember(prefix) { mutableStateOf(prefix?.let(viewModel.snapAspect::cached)) }
    LaunchedEffect(prefix) {
        if (ratio == null && prefix != null) ratio = viewModel.snapAspect.ratio(prefix)
    }
    // The print (iOS `MarkPrint`). The print under way is saved, so a recreation mid-print lands at rest rather than
    // printing twice.
    val completing = (uiState as? PebbleDetailUiState.Content)?.completing == true
    val reduceMotion = rememberReduceMotion()
    var printingFor by rememberSaveable { mutableStateOf<String?>(null) }
    var cutShort by remember { mutableStateOf(printingFor) }
    // The arrival, from the print's start until just after it lands: the block's stone says it once ([ANNOUNCE_HOLD_MS]).
    var announcing by remember { mutableStateOf(false) }
    val printing =
        completing &&
            detail != null &&
            pebble != null &&
            !PrintStart.cutsShort(cutShort, detail.id, hasPebble = true)
    val print = remember(detail?.id, printing) { if (printing) MarkPrintState() else null }
    LaunchedEffect(print, completing) {
        when {
            print != null -> {
                printingFor = detail?.id
                announcing = true
                print.play(reduceMotion)
                // Cleared only where the print ends in this composition: here, or below when
                // the state stops completing (a pebble deleted mid-print, another moment
                // opened). Never on cancellation: a disposed screen has already saved this
                // very state object (a recreation, Nav3's saveable holder), and a write from a
                // cancelled coroutine would reach the saved copy and replay the print.
                printingFor = null
                viewModel.onCompletionShown()
            }
            completing -> {
                // A print cut short lands on the same page, and says so the same way.
                announcing = pebble != null
                printingFor = null
                viewModel.onCompletionShown()
            }
            else -> {
                cutShort = null
                printingFor = null
            }
        }
    }
    LaunchedEffect(announcing, completing) {
        if (announcing && !completing) {
            delay(ANNOUNCE_HOLD_MS)
            announcing = false
        }
    }
    // One tick as the mark presses in (iOS `HeldCardPage`): never in a crossfade or under reduced motion, and never for
    // `classic`, which carries no mark.
    val marked =
        remember(detail, ratio) {
            detail?.pebble?.let { MomentObjects.resolve(it.skin, { MomentObjectSnapshot.from(detail, ratio) }) }
        } != MomentObjects.CLASSIC
    val currentlyMarked by rememberUpdatedState(marked)
    val currentHaptics by rememberUpdatedState(haptics)
    LaunchedEffect(print) {
        if (print == null) return@LaunchedEffect
        snapshotFlow { print.progress >= MarkPrintMotion.PRESS_AT }.first { it }
        if (!print.crossfade && !reduceMotion && currentlyMarked) currentHaptics(TapHaptic.SELECTION)
    }
    val reference = LocalReferenceDataService.current
    val souls = reference.souls
    val soulsById = remember(souls) { souls.associateBy { it.id } }

    // Share is in the menu for a public moment only (M51, [DetailMenu]): the /p link opens nothing else. It carries the
    // pebble's id when there is one, as links already sent do (A-9), else the moment's own.
    val menuItem: (DetailMenuItem) -> Unit = { item ->
        if (item == DetailMenuItem.SHARE && detail != null) {
            viewModel.stopVoice()
            val send =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, SharedPebbleLink.url(pebble?.id ?: detail.id))
                }
            context.startActivity(Intent.createChooser(send, null))
        }
    }

    val sharingSheet by sharing.sheet.collectAsStateWithLifecycle()
    val peopleSheet by people.sheet.collectAsStateWithLifecycle()
    val isCovered =
        sharingSheet != null ||
            peopleSheet != null ||
            cardChoice != null ||
            pendingDelete ||
            didDeleteFail ||
            sharingUnavailable ||
            WindowInsets.isImeVisible

    PebbleDetailContent(
        uiState = uiState,
        palette = palette,
        families = families,
        showTo = showTo,
        showToActions = ShowToActions(onShow = showing::show, onNo = showing::decline, onRetry = showing::retry),
        isCovered = isCovered,
        saidBySheet = sharingSheet?.errorRes,
        onEditMoment = editMoment,
        onEditPebble = editPebble,
        onChangeCard = { viewModel.openCardChoice(ratio) },
        onDelete = viewModel::requestDelete,
        onMenuItem = menuItem,
        onRetry = viewModel::retry,
        ratio = ratio,
        soulsById = soulsById,
        domains = reference.domains,
        showBack = showBack,
        onBack = { if (showTo.isRunning) showing.leaveOnceSent() else back() },
        modifier = modifier.onSizeChanged { pageWidthPx = it.width },
        onComplete = complete,
        print = print,
        printed = announcing,
        // A moment pressed on the Spine flies in from the open's first frame, onto a blank
        // card while it loads with nothing seeded to draw.
        flightMomentId = momentId,
        seed = seed,
        seedSharing = seedSharing,
        seedPalette =
            remember(seed, palettes) {
                seed
                    ?.pebble
                    ?.emotion
                    ?.id
                    ?.let(palettes::palette)
            },
        seedFamilies = rememberFamilies(seed?.let { palettes.familiesOf(it) }),
        leaving = leaving,
        deleting = isDeleting,
        connections = connections,
        onWhoCanSee = {
            viewModel.stopVoice()
            detail?.let { sharing.open(it, SharingPage.PARTS) }
        },
        onCheckAudience = viewModel::checkAudience,
        onWhoWasThere = {
            viewModel.stopVoice()
            detail?.let(people::open)
        },
        voice = { note ->
            MomentVoiceMachine(
                voice = note,
                player = viewModel.player,
                onFirstPlay = viewModel::playVoice,
                hapticsOn = { viewModel.hapticsOn },
            )
        },
    )

    // The picker draws with the card's own palette and souls, at the opened form.
    val cardContext =
        remember(palette, families, soulsById) {
            MomentObjectContext(palette = palette, families = families, soulsById = soulsById, form = MomentObjectForm.OPENED)
        }
    CardChoiceSheet(
        state = cardChoice,
        context = cardContext,
        onSelect = viewModel::selectCard,
        onStep = viewModel::stepCard,
        onConfirm = viewModel::confirmCard,
        onClose = viewModel::closeCardChoice,
    )

    SharingSheet(
        viewModel = sharing,
        haptics = haptics,
        onSaved = viewModel::onAudienceSaved,
        onUnchecked = viewModel::onAudienceUnknown,
        onUnavailable = { sharingUnavailable = true },
    )
    if (sharingUnavailable) {
        DeleteErrorDialog(message = stringResource(R.string.sharing_unavailable), onDismiss = { sharingUnavailable = false })
    }

    WhoWasThereSheet(
        viewModel = people,
        haptics = haptics,
        onPeople = { id, now ->
            showing.onPeople(now)
            viewModel.onPeople(id, now)
        },
        onAdded = { _, added -> showing.onAdded(added) },
        onPeopleUnknown = viewModel::onPeopleUnknown,
        onMomentGone = viewModel::onMomentGone,
    )

    if (pendingDelete && detail != null) {
        MomentDeleteDialog(
            hasPebble = pebble != null,
            isShared = detail.sharing?.isShared == true,
            onConfirm = viewModel::confirmDelete,
            onDismiss = viewModel::cancelDelete,
        )
    }
    if (didDeleteFail) {
        DeleteErrorDialog(message = stringResource(R.string.moment_delete_error), onDismiss = viewModel::dismissDeleteError)
    }
}

/**
 * One moment without its ViewModel (#940): the top bar and the three states.
 * [PebbleDetailScreen] wires it; screenshots drive it.
 *
 * It is a page on `surface`, as on a phone it is no longer a sheet (#1135). A
 * pebble shows as the held [PebbleCard] and a bare moment as the
 * [OpenedPage]; both cap their own width, so the page column is not
 * `readableWidth`.
 * [palette] is the emotion's, null while loading or on a palette-cache miss. [families] are the pebble's emotions', for its
 * stone; null while they or the moment are not loaded.
 *
 * @param ratio the cover's width / height; null until probed. The object signs the photo itself.
 * @param soulsById the souls cache, for the object's marks.
 * @param domains the reference domains, for the block's seals.
 * @param showBack False beside Path on a large screen (#940).
 * @param print the print under way while the state is
 *   [PebbleDetailUiState.Content.completing]: the bare page's object and blocks give way to the pebble's ([MarkPrint]).
 *   Null, or done, a completing state shows the pebble at rest.
 * @param printed the mark has just printed on this page: once it has landed, the block's stone says the pebble arrived,
 *   and under TalkBack takes its focus.
 * @param flightMomentId the moment whose card may be flying in from the Spine: while it loads,
 *   the page holds a blank card for the flight to land on ([CardPlaceholder]). Null, the
 *   spinner alone.
 * @param seed the moment the Path pressed to open this page, drawn as its object where the blank card would stand
 *   ([CardPlaceholder]); null for any other way in.
 * @param seedSharing who sees the seed's moment, when this phone can say it; null says nothing until the load.
 * @param seedPalette the seed's emotion palette.
 * @param seedFamilies the seed's emotions' families.
 * @param leaving the moment has been deleted and the page is closing: the card does not fly.
 * @param voice draws the moment's voice machine, under the words on either page. Null draws none (previews that are not
 *   about the voice).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PebbleDetailContent(
    uiState: PebbleDetailUiState,
    palette: EmotionPalette?,
    families: List<String>?,
    onEditMoment: () -> Unit,
    onEditPebble: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    ratio: Float?,
    soulsById: Map<String, SoulWithGlyph>,
    domains: List<Domain>,
    showBack: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** "Make it a pebble", a bare moment's one call to action. */
    onComplete: () -> Unit = {},
    /** "Change card" in the ⋮ menu, a pebble only: opens the card picker. */
    onChangeCard: () -> Unit = {},
    /** An entry of the ⋮ menu with no callback of its own here: Share. */
    onMenuItem: (DetailMenuItem) -> Unit = {},
    /** Opens the ⋮ menu on first composition; for previews of the open menu only. */
    initialMenuOpen: Boolean = false,
    /** Where the header's date and time fall; previews pin it. */
    zone: ZoneId = ZoneId.systemDefault(),
    print: MarkPrintState? = null,
    printed: Boolean = false,
    flightMomentId: String? = null,
    seed: PathMoment? = null,
    seedSharing: MomentSharing? = null,
    seedPalette: EmotionPalette? = null,
    seedFamilies: List<String>? = null,
    leaving: Boolean = false,
    /** A delete is on its way: the menu rests. */
    deleting: Boolean = false,
    /** The caller's connections, for the names on the sharing row. */
    connections: List<Connection> = emptyList(),
    /** The sharing row and its menu entry: who sees each part. */
    onWhoCanSee: () -> Unit = {},
    /** "Check again", when nobody can say who sees the moment. */
    onCheckAudience: () -> Unit = {},
    /** The people row: who was there. Null draws no row (previews and tests that are not about it). */
    onWhoWasThere: (() -> Unit)? = null,
    /** "Show this moment to Tom too?", and what became of it, under the people row. */
    showTo: ShowToState = ShowToState(),
    showToActions: ShowToActions = ShowToActions(),
    /** A sheet or a dialog is over the page: no question is asked behind. */
    isCovered: Boolean = false,
    /** The failure that a sheet over the page says by itself. */
    @StringRes saidBySheet: Int? = null,
    voice: (@Composable (VoiceNote) -> Unit)? = null,
    /** The models' pictures; a seam for tests and the lab, never passed by the page. */
    drawing: (MomentObjectSpec) -> MomentObject? = MomentObjectDrawings::of,
) {
    val detail = (uiState as? PebbleDetailUiState.Content)?.detail
    // The print under way: it ends with its own last frame, a moment before the state stops completing.
    val running =
        print?.takeIf { (uiState as? PebbleDetailUiState.Content)?.completing == true && detail?.pebble != null && !it.done }

    // The arrival (iOS `HeldCardPage`, `.task(id: announcing)`): the print was silent, so the stone speaks at rest.
    val announce = printed && running == null && detail?.pebble != null
    val stoneFocus = remember { FocusRequester() }
    val touchExploration by rememberUpdatedState(rememberTouchExploration())
    LaunchedEffect(announce) {
        // TalkBack's focus alone: asking for it brings the block into view, which a sighted reader must not see.
        if (announce && touchExploration) {
            withFrameNanos {}
            stoneFocus.requestFocus()
        }
    }

    // Once the page is still: nothing is asked of a moment that loads, prints or goes.
    val content = uiState as? PebbleDetailUiState.Content
    val asked = content?.takeIf { !it.completing && !leaving && !deleting }?.let { showToLine(showTo, it, isCovered) } ?: ShowToLine()

    // The page's own blocks, held back while the Path's object is still flying to the one they stand under.
    val chrome = rememberPageChrome(remember { seed != null && CardFlight.spineCardFlies(MomentObjects.drawsObject(seed)) })

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        ShowToAnnounced(
            asked,
            isAudienceUnsure = content?.isAudienceUnsure == true,
            showTo.failures,
            content?.failedChecks ?: 0,
            saidBySheet,
        )
        val locale = LocalConfiguration.current.locales[0]
        // The Path's pressed moment, as a detail with what the Path knew: drawn while the moment loads, in the very place
        // the loaded card takes, so the object that flew in is one node from the first frame to the loaded page.
        val seeded = remember(seed, seedSharing) { seed?.toSeedDetail()?.withSharing(seedSharing) }
        // The header's date is there from that first frame too (iOS `shownDetail`); none with no seed, or on error.
        val dated = detail ?: seeded.takeIf { uiState is PebbleDetailUiState.Loading }
        DetailTopBar(
            date = dated?.let { CardHeaderDate.header(it.happenedAt, zone, locale) },
            spokenDate = dated?.let { CardHeaderDate.spoken(it.happenedAt, zone, locale) },
            showBack = showBack,
            onBack = onBack,
            // Off while the moment loads (no detail), prints, deletes or leaves: nothing in it may pull the page from
            // under itself.
            menuEnabled = detail != null && running == null && !deleting && !leaving && !showTo.isRunning,
            items =
                DetailMenu.items(
                    hasPebble = detail?.pebble != null,
                    canShare = detail?.sharing?.level == MomentAudience.PUBLIC,
                ),
            onItem = { item ->
                when (item) {
                    DetailMenuItem.SHARE -> onMenuItem(item)
                    DetailMenuItem.WHO_CAN_SEE -> onWhoCanSee()
                    DetailMenuItem.EDIT_MOMENT -> onEditMoment()
                    DetailMenuItem.EDIT_PEBBLE -> onEditPebble()
                    DetailMenuItem.CHANGE_CARD -> onChangeCard()
                    DetailMenuItem.DELETE -> onDelete()
                }
            },
            initialMenuOpen = initialMenuOpen,
        )
        // One branch for the seeded loading and the loaded page: a second composable under the same shared key would fade
        // the first out and the second in, and the object would blink as the load landed during the flight. Not a `when`
        // over the sealed state, which would also give each case its own place in the composition: a new case still
        // needs its branch here.
        if (uiState is PebbleDetailUiState.Error) {
            DetailLoadError(onRetry = onRetry)
        } else if (uiState is PebbleDetailUiState.Loading && seeded == null) {
            if (flightMomentId != null) {
                CardPlaceholder(flightMomentId)
            } else {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }
            }
        } else {
            // Content, or the seed while it loads.
            val shown = content?.detail ?: requireNotNull(seeded) { "a loading page here has a seed" }
            val loading = content == null
            val hasPebble = shown.pebble != null
            // The bare side of a print is the page as it stood, not the completed moment with its pebble taken off: what
            // the flow changed (its draft cleared, words added) must not change under the mark.
            val kept = remember(shown.id) { KeptBare() }
            if (!hasPebble && !loading) kept.page = BarePage(shown, ratio, content?.hasDraft == true)
            val bare =
                if (hasPebble) {
                    kept.page ?: BarePage(shown.copy(pebble = null), ratio, hasDraft = false)
                } else {
                    BarePage(shown, ratio, content?.hasDraft == true)
                }
            val showsBare = !hasPebble || running != null
            val shownPalette = palette ?: seedPalette
            val shownFamilies = families ?: seedFamilies
            // `classic` is a card under a shell of its own and takes no mark; every other model is a bare object.
            val classic =
                remember(shown, ratio) {
                    shown.pebble?.let { MomentObjects.resolve(it.skin, { MomentObjectSnapshot.from(shown, ratio) }) }
                } == MomentObjects.CLASSIC
            // The page grows as the load lands (iOS `HeldCardPageBlocks`), and at no other time.
            var settled by remember { mutableStateOf(!loading) }
            val rowsHeight = remember { RowsHeight() }
            LaunchedEffect(loading) {
                if (!loading && !settled) {
                    // The growth ends itself (below). Rows the load left at their height start none: two frames tell.
                    repeat(2) { withFrameNanos {} }
                    // A loading page with no rows (a bare seed) laid none out: there is no height to grow from.
                    if (rowsHeight.loading == null || rowsHeight.now == rowsHeight.loading) settled = true
                }
            }
            // Attached only until then: at rest it would clip the shadows under the rows.
            val growth =
                if (settled || rememberReduceMotion()) {
                    Modifier
                } else {
                    Modifier
                        .animateContentSize(tween(GROW_MS, easing = EaseOut)) { _, _ -> settled = true }
                        .onSizeChanged {
                            rowsHeight.now = it.height
                            if (loading) rowsHeight.loading = it.height
                        }
                }
            // Its tap waits for the loaded moment, and for the print to end.
            val line: @Composable (MomentDetail) -> SharingLine? = { moment ->
                moment.sharing?.let {
                    SharingLine(
                        label = sharingSummary(it, connections),
                        level = it.level,
                        photoStaysPrivate = moment.photoStaysPrivate,
                        onTap = onWhoCanSee.takeIf { !loading && running == null && !showTo.isRunning },
                    )
                } ?: SharingLine(
                    label = stringResource(R.string.sharing_unchecked),
                    level = null,
                    check = stringResource(R.string.kept_check_again),
                    isChecking = content?.isCheckingAudience == true,
                    onTap = onCheckAudience.takeIf { running == null && content?.isCheckingAudience != true },
                ).takeIf { content?.isAudienceUnsure == true }
            }
            // None while the moment loads: the Path's seed does not know its people, and the question would be a wrong answer.
            val peopleLine: @Composable (MomentDetail) -> WhoWasThereLine? = { moment ->
                onWhoWasThere?.takeIf { !loading }?.let { open ->
                    WhoWasThereLine(
                        names = peopleNames(moment.people),
                        onTap = open.takeIf { running == null && !showTo.isRunning },
                        below = { ShowToBlock(asked, showTo, showToActions) },
                    )
                }
            }
            val pageVoice: (@Composable (MomentDetail) -> Unit) = { moment ->
                moment.voice?.let { note -> voice?.let { draw -> key(note.id) { draw(note) } } }
            }
            Box(Modifier.fillMaxSize()) {
                // Off under a print: a finger already dragging is past the print's own hold on touches. The print's
                // bring-into-view scrolls all the same.
                PageColumn(scrollEnabled = running == null) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val objectWidth = CardLayout.cardWidth(maxWidth)
                        // The Path's object lands on this one; never while the mark prints, nor once deleted.
                        val flight =
                            if (showsBare) {
                                sharedCardBounds(
                                    shown.id,
                                    objectWidth,
                                    enabled =
                                        CardFlight.heldCardFlies(printing = running != null, leaving = leaving),
                                )
                            } else {
                                Modifier
                            }
                        OpenedPage(
                            detail = bare.detail,
                            ratio = bare.ratio,
                            soulsById = soulsById,
                            // Mid-print the page is silent and untouchable: nothing on it acts.
                            onComplete = if (running != null) ({}) else onComplete,
                            hasDraft = bare.hasDraft,
                            // Edit moment, where the words go; the page offers it only while there are none.
                            onAddWords = onEditMoment,
                            voice = bare.detail.voice?.let { { pageVoice(bare.detail) } },
                            modifier = if (hasPebble) Modifier else Modifier.loadingSemantics(loading),
                            objectModifier = flight,
                            seed = seed.takeIf { loading && !hasPebble },
                            drawing = drawing,
                            bare = showsBare,
                            sharing = line(bare.detail),
                            people = peopleLine(bare.detail),
                            print = running,
                            blocksModifier = Modifier.pageChrome(chrome),
                            marked = !classic,
                            sealed =
                                if (hasPebble) {
                                    { markLanding ->
                                        PebbleCard(
                                            detail = shown,
                                            palette = shownPalette,
                                            families = shownFamilies,
                                            ratio = ratio,
                                            soulsById = soulsById,
                                            printing = running != null,
                                            // A deleted moment's card fades with the page.
                                            leaving = leaving,
                                            markLanding = markLanding,
                                            seed = seed.takeIf { loading },
                                            drawing = drawing,
                                            modifier = Modifier.loadingSemantics(loading),
                                        )
                                    }
                                } else {
                                    null
                                },
                            pebbleBlocks =
                                if (hasPebble) {
                                    {
                                        PebblePageBlocks(
                                            detail = shown,
                                            palette = shownPalette,
                                            families = shownFamilies,
                                            domains = domains,
                                            voice = voice,
                                            sharing = line(shown),
                                            people = peopleLine(shown),
                                            width = PebbleBlockLayout.boxWidth(this@BoxWithConstraints.maxWidth),
                                            rows = growth,
                                            stoneFocus = stoneFocus,
                                            announce = announce,
                                            modifier =
                                                Modifier
                                                    .pageChrome(chrome)
                                                    // Drawn from the seed while the moment loads, and not read.
                                                    .then(if (loading) Modifier.clearAndSetSemantics {} else Modifier),
                                        )
                                    }
                                } else {
                                    null
                                },
                        )
                        if (running == null && shown.photoStaysPrivate) {
                            PhotoLockBadge(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .pageChrome(chrome)
                                    .width(objectWidth)
                                    .padding(PebblesTheme.spacing.sm),
                            )
                        }
                    }
                }
                // What the reader sees of the page: outside its scroll, clear of the navigation bar.
                if (running != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                            .markPrintViewport(running),
                    )
                }
            }
        }
    }
}

/** The moment is shared and its photo is not. */
internal val MomentDetail.photoStaysPrivate: Boolean
    get() = snaps.isNotEmpty() && sharing?.let { it.isShared && !it.photosShared } == true

/**
 * A small lock on the corner of a shared moment's object when its photo is not shared (iOS `PhotoLockBadge`): the photo
 * sits above the sharing row with what is. It fades with the page's blocks and never flies; TalkBack hears it on the row.
 */
@Composable
private fun PhotoLockBadge(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier, Alignment.TopEnd) {
        Box(Modifier.size(LOCK_BADGE).background(colors.surface.copy(alpha = LOCK_BADGE_ALPHA), CircleShape), Alignment.Center) {
            PbblsGlyphImage(glyph = PbblsGlyph.LOCK, size = LOCK_GLYPH, contentDescription = null, tint = colors.onSurface)
        }
    }
}

/** The bare page as it stood: what a print's unsealed side shows. */
private data class BarePage(
    val detail: MomentDetail,
    val ratio: Float?,
    val hasDraft: Boolean,
)

/** The height of the rows above the pebble block, while the moment loaded and now; read after the frames, never drawn. */
private class RowsHeight {
    /** Null until a loading page lays rows out. */
    var loading: Int? = null
    var now = 0
}

/** The last bare page one moment showed; not state, as it is written while the page composes and read only after. */
private class KeptBare {
    var page: BarePage? = null
}

/**
 * The loading page is announced as it always was, by one progress bar: the card (or the bare page) itself, which has a size
 * (a node of no size is not returned to TalkBack); the object it draws is not read.
 */
private fun Modifier.loadingSemantics(loading: Boolean): Modifier =
    if (loading) {
        clearAndSetSemantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
    } else {
        this
    }

/** One layer of the moment: the page's scroll, its foot clear of the navigation bar. */
@Composable
private fun PageColumn(
    scrollEnabled: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberHeldScrollState(), enabled = scrollEnabled)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .padding(vertical = 8.dp),
        content = content,
    )
}

/**
 * A layer's scroll that comes back where the reader left it. A plain [rememberScrollState]
 * saves its value, and the value is clamped to the content's reach whenever the reach
 * shrinks: an entry pushed without the bar (Edit moment, Make it a pebble) snaps the bar
 * away while this page is still laid out under the transition, so its viewport grows by
 * the bar, a page read to its foot is pulled up by as much, and that is what is saved.
 * Back on the page the bar returns and the page sits a bar's height higher than it was
 * left: at its top when it was scarcely taller than the screen, and with a bare moment's
 * place half under the bar when the print starts.
 *
 * So the reader's position is held apart from the value, and is what is saved. A clamp
 * that comes with a grown viewport (the bar going, or the first layout of a restored page,
 * grown from nothing) pins the value and leaves the position as it was; while pinned, a
 * reach growing back (the bar returning, a restored page laid out short for a frame)
 * returns the value toward the position, frame by frame as the transition resizes the
 * page, until it is reached. Any other change takes the position: a scroll, and a
 * clamp by content that really got shorter (text edited away, a photo removed), so a later
 * longer page never moves the reader without a touch.
 */
@Composable
internal fun rememberHeldScrollState(): ScrollState {
    var held by rememberSaveable { mutableIntStateOf(0) }
    val scroll = remember { ScrollState(Snapshot.withoutReadObservation { held }) }
    LaunchedEffect(scroll) {
        var pinnedAt = NOT_PINNED
        var lastViewport = 0
        snapshotFlow { Triple(scroll.value, scroll.maxValue, scroll.viewportSize) }.collect { (value, reach, viewport) ->
            val viewportGrew = viewport > lastViewport
            lastViewport = viewport
            when {
                // Pinned and untouched: follow the reach back toward the position. Pinned still
                // until it is reached, as the viewport shrinks back over a transition's frames.
                pinnedAt != NOT_PINNED && value == pinnedAt -> {
                    if (reach > value) {
                        val to = min(held, reach)
                        scroll.dispatchRawDelta((to - value).toFloat())
                        pinnedAt = if (to < held) to else NOT_PINNED
                    }
                }
                value == reach && value < held && viewportGrew -> pinnedAt = value
                else -> {
                    pinnedAt = NOT_PINNED
                    held = value
                }
            }
        }
    }
    return scroll
}

private const val NOT_PINNED = -1

/**
 * The page's top bar (iOS `CardTopBar`), a stock Material 3 one on a clear container, so it sits on whatever hosts the
 * page with no seam: back when it is a page of its own ([showBack]; beside Path on a large screen the list is the way
 * back, #940), the moment's date as the title, and the ⋮ menu ([DetailMenu]). The bar grows with the font so two lines
 * of date are never cut. TalkBack reads back, the date, then the menu.
 *
 * @param date the date as printed; null while a moment with no seed loads, or after a failed load: the title slot is
 *   empty.
 * @param spokenDate the date as TalkBack reads it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopBar(
    date: String?,
    spokenDate: String?,
    showBack: Boolean,
    onBack: () -> Unit,
    menuEnabled: Boolean,
    items: List<DetailMenuItem>,
    onItem: (DetailMenuItem) -> Unit,
    initialMenuOpen: Boolean,
) {
    val twoLines =
        rememberTextMeasurer()
            .measure("0\n0", SpineTypography.entryTime)
            .size.height
    val height = max(TopAppBarDefaults.TopAppBarExpandedHeight, with(LocalDensity.current) { twoLines.toDp() } + DATE_ROOM)
    CenterAlignedTopAppBar(
        title = {
            if (date != null) {
                Text(
                    text = date,
                    style = SpineTypography.entryTime,
                    color = PebblesTheme.spine.colors.ink,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier.testTag(DETAIL_DATE_TAG).semantics {
                            contentDescription = spokenDate ?: date
                            heading()
                            traversalIndex = DATE_ORDER
                        },
                )
            }
        },
        modifier = Modifier.testTag(DETAIL_BAR_TAG).semantics { isTraversalGroup = true },
        navigationIcon = {
            if (showBack) {
                IconButton(onClick = onBack, modifier = Modifier.semantics { traversalIndex = BACK_ORDER }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = stringResource(R.string.profile_back_a11y),
                    )
                }
            }
        },
        actions = {
            // Keyed on menuEnabled: a retry flipping to Loading closes the menu, and it stays closed after.
            var menuOpen by remember(menuEnabled) { mutableStateOf(initialMenuOpen) }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    enabled = menuEnabled,
                    modifier = Modifier.semantics { traversalIndex = MENU_ORDER },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.more_actions_a11y),
                    )
                }
                DropdownMenu(expanded = menuOpen && menuEnabled, onDismissRequest = { menuOpen = false }) {
                    items.forEach { item ->
                        if (item == DetailMenuItem.DELETE) HorizontalDivider()
                        DetailMenuEntry(item) {
                            menuOpen = false
                            onItem(item)
                        }
                    }
                }
            }
        },
        expandedHeight = height,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

/** One line of the ⋮ menu, with its glyph (iOS `HeldCardMenu`); Delete in the error colour. */
@Composable
private fun DetailMenuEntry(
    item: DetailMenuItem,
    onClick: () -> Unit,
) {
    val (label, glyph) =
        when (item) {
            DetailMenuItem.SHARE -> R.string.pebble_share to PbblsGlyph.UPLOAD_BOX
            DetailMenuItem.WHO_CAN_SEE -> R.string.richer_who_can_see to PbblsGlyph.ABSTRACT_KEY
            DetailMenuItem.EDIT_MOMENT -> R.string.edit_moment to PbblsGlyph.DRAW_DOTTED
            DetailMenuItem.EDIT_PEBBLE -> R.string.edit_pebble_title to PbblsGlyph.PEBBLE_ROUND
            DetailMenuItem.CHANGE_CARD -> R.string.path_objects_change_card to PbblsGlyph.POSTCARD
            DetailMenuItem.DELETE -> R.string.action_delete to PbblsGlyph.TRASH
        }
    val error = MaterialTheme.colorScheme.error.takeIf { item == DetailMenuItem.DELETE }
    DropdownMenuItem(
        text = { Text(stringResource(label), color = error ?: Color.Unspecified) },
        onClick = onClick,
        leadingIcon = {
            PbblsGlyphImage(
                glyph = glyph,
                size = PbblsGlyphSize.ROW,
                contentDescription = null,
                tint = error ?: LocalContentColor.current,
            )
        },
    )
}

/** Centered error view with a Retry action — mirrors `PebbleDetailSheet.content`'s error branch. */
@Composable
private fun DetailLoadError(onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.pebble_detail_load_error),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
        )
        TextButton(onClick = onRetry) {
            Text(
                stringResource(R.string.pebble_detail_retry),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
            )
        }
    }
}

/** The top bar and its date, for tests. */
internal const val DETAIL_BAR_TAG = "detail_bar"
internal const val DETAIL_DATE_TAG = "detail_date"

/** TalkBack's order in the top bar, whatever the date's height puts first on screen. */
private const val BACK_ORDER = 0f
private const val DATE_ORDER = 1f
private const val MENU_ORDER = 2f

private val LOCK_BADGE = 28.dp
private val LOCK_GLYPH = 16.dp
private const val LOCK_BADGE_ALPHA = 0.9f

/** The room above and below two lines of date in the bar. */
private val DATE_ROOM = 16.dp

/** How long the pebble's page takes to grow as the moment lands (iOS 0.25 s). */
private const val GROW_MS = 250

/** How long the block's stone says the pebble arrived, after a print: long enough for its one announcement. */
private const val ANNOUNCE_HOLD_MS = 1_000L
