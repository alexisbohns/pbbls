package app.pbbls.android.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.LocalListDetailSceneScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.pbbls.android.core.model.AuthMode
import app.pbbls.android.core.model.GlyphShelf
import app.pbbls.android.core.model.ReportTarget
import app.pbbls.android.core.ui.GlyphCarveSlot
import app.pbbls.android.core.ui.GlyphPickerSlot
import app.pbbls.android.core.ui.HomeMonthSlot
import app.pbbls.android.core.ui.HomeWrapLineSlot
import app.pbbls.android.core.ui.HomeWrapSlot
import app.pbbls.android.features.achievements.AchievementsScreen
import app.pbbls.android.features.auth.AuthScreen
import app.pbbls.android.features.connections.AcceptInviteScreen
import app.pbbls.android.features.connections.ConnectionDetailScreen
import app.pbbls.android.features.connections.ConnectionsScreen
import app.pbbls.android.features.connections.InviteScreen
import app.pbbls.android.features.glyph.carve.GlyphCarveScreen
import app.pbbls.android.features.glyph.carve.GlyphCarveViewModel
import app.pbbls.android.features.glyph.picker.GlyphPickerContent
import app.pbbls.android.features.glyph.store.GlyphDetailScreen
import app.pbbls.android.features.glyph.store.GlyphsListScreen
import app.pbbls.android.features.home.HomeScreen
import app.pbbls.android.features.home.guides.GuideScreen
import app.pbbls.android.features.home.wraps.HomeWrapScreen
import app.pbbls.android.features.lab.AnnouncementDetailScreen
import app.pbbls.android.features.lab.LabScreen
import app.pbbls.android.features.lab.LogListMode
import app.pbbls.android.features.lab.LogListScreen
import app.pbbls.android.features.onboarding.OnboardingScreen
import app.pbbls.android.features.path.EditMomentScreen
import app.pbbls.android.features.path.EditPebbleScreen
import app.pbbls.android.features.path.PathScreen
import app.pbbls.android.features.path.PebbleDetailScreen
import app.pbbls.android.features.path.batch.BatchExit
import app.pbbls.android.features.path.batch.BatchScreen
import app.pbbls.android.features.path.capture.CaptureFlowScreen
import app.pbbls.android.features.path.complete.CompleteFlowScreen
import app.pbbls.android.features.path.kept.KeptScreen
import app.pbbls.android.features.path.wrap.month.HomeMonthGrid
import app.pbbls.android.features.path.wrap.month.HomeWrapPage
import app.pbbls.android.features.path.wrap.month.homeWrapLine
import app.pbbls.android.features.profile.CollectionDetailScreen
import app.pbbls.android.features.profile.CollectionFormScreen
import app.pbbls.android.features.profile.CollectionsListScreen
import app.pbbls.android.features.profile.ProfileScreen
import app.pbbls.android.features.profile.SettingsScreen
import app.pbbls.android.features.profile.SoulDetailScreen
import app.pbbls.android.features.profile.SoulFormScreen
import app.pbbls.android.features.profile.SoulsListScreen
import app.pbbls.android.features.profile.support.CrisisResourcesScreen
import app.pbbls.android.features.report.ReportScreen
import app.pbbls.android.features.welcome.WelcomeScreen
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Key → screen (#852).
 *
 * Part 1 wired exactly what the two NavHosts reached, with the same IA, so
 * that PR was a move and not a redesign (D11). Part 3 promoted the
 * five write-path covers (detail, edit, both composers, drafts). * folds in the funnel (`Welcome`, `Auth`) that used to live in its own
 * `NavDisplay`, plus `Onboarding` and `AcceptInvite` — the last two were
 * previously composed outside any back stack as `RootScreen` overlays; now
 * they are ordinary entries `RootViewModel`-driven navigation pushes onto
 * this one stack (design §5, D8).
 *
 * Each `entry` carries its transition metadata via [NavTransitions.forKey], so
 * the animation travels with the key rather than living in a `when` at the
 * display.
 */
fun EntryProviderScope<NavKey>.pebblesEntries(
    navigator: Navigator,
    onSignOut: () -> Unit,
    welcomeContentRevealed: () -> Boolean,
    onOnboardingFinished: () -> Unit,
) {
    entry<PebblesKey.Home>(metadata = NavTransitions.forKey(PebblesKey.Home)) {
        val reselected = remember(navigator) { navigator.reselectEvents.filter { it == PebblesKey.Home }.map {} }
        // The camera moment is Home's own; New pebble chains Capture into Complete (#1383 D7), and the
        // quick moment is Capture opened on its moment page (record-flow D13).
        HomeScreen(
            reselected = reselected,
            monthSlot = homeMonth,
            onOpenPath = { navigator.navigate(PebblesKey.Path) },
            onPebble = { navigator.navigate(PebblesKey.Capture(chainsComplete = true)) },
            onQuickMoment = { reason -> navigator.navigate(PebblesKey.Capture(startsAtMomentPage = true, promptReason = reason)) },
            onOpenComplete = { navigator.navigate(PebblesKey.CompletePebble(it, CompleteOrigin.HOME_TASK)) },
            onKept = { navigator.navigate(PebblesKey.Kept(it, CompleteOrigin.HOME_NEW_PEBBLE, keptAtOnce = true)) },
            // The first five's tab tasks (D11): their intent is taken by the tab's root, so it opens there.
            onOpenCollections = { navigator.openAtRoot(PebblesKey.Collections) },
            onOpenPeople = { navigator.openAtRoot(PebblesKey.People) },
            onOpenGlyphs = {
                navigator.openAtRoot(PebblesKey.You)
                navigator.navigate(PebblesKey.Glyphs(GlyphShelf.MINE))
            },
            onOpenWrap = { month -> navigator.navigate(PebblesKey.HomeWrap(month.toString())) },
            onOpenGuide = { slug -> navigator.navigate(PebblesKey.Guide(slug)) },
        )
    }

    // A page pushed over Home, the bar kept (#1383 D13).
    entry<PebblesKey.Guide>(metadata = NavTransitions.forKey(PebblesKey.Guide(""))) { key ->
        GuideScreen(slug = key.slug, onBack = navigator::goBack)
    }

    // A docked sheet over Home on every window (#1383 D12): Home has no list-detail pair to make it a pane.
    entry<PebblesKey.HomeWrap>(
        metadata = NavTransitions.push + BottomSheetSceneStrategy.bottomSheet(),
    ) { key ->
        HomeWrapScreen(
            month = key.month,
            wrapSlot = homeWrapSlot,
            wrapLine = homeWrapLineSlot,
            onClose = navigator::goBack,
            onOpenPath = {
                navigator.goBack()
                navigator.navigate(PebblesKey.Path)
            },
        )
    }

    entry<PebblesKey.Path>(
        metadata = NavTransitions.forKey(PebblesKey.Path) + PanePairs.metadataFor(PebblesKey.Path),
    ) {
        PathScreen(
            onOpenDetail = { navigator.navigateToDetail(PebblesKey.PebbleDetail(it)) },
            onCreatePebble = { navigator.navigate(PebblesKey.Capture()) },
            onDeleteConfirmed = { navigator.closeMomentDetail(it) },
        )
    }

    entry<PebblesKey.You>(metadata = NavTransitions.forKey(PebblesKey.You)) {
        ProfileScreen(
            onOpenGlyphs = { navigator.navigate(PebblesKey.Glyphs(it)) },
            onOpenLab = { navigator.navigate(PebblesKey.Lab) },
            onOpenAnnouncement = { navigator.navigate(PebblesKey.LabAnnouncement(it)) },
            onOpenAchievements = { navigator.navigate(PebblesKey.Achievements) },
            onOpenSettings = { navigator.navigate(PebblesKey.Settings) },
        )
    }

    entry<PebblesKey.People>(
        metadata = NavTransitions.forKey(PebblesKey.People) + PanePairs.metadataFor(PebblesKey.People),
    ) {
        SoulsListScreen(
            onOpenSoul = { navigator.navigateToDetail(PebblesKey.SoulDetail(it.id)) },
            onOpenCircle = { navigator.navigate(PebblesKey.Connections) },
            onDeleteConfirmed = { navigator.closeDetail(PebblesKey.SoulDetail(it)) },
        )
    }

    entry<PebblesKey.Collections>(
        metadata = NavTransitions.forKey(PebblesKey.Collections) + PanePairs.metadataFor(PebblesKey.Collections),
    ) {
        CollectionsListScreen(
            onBack = navigator::goBack,
            onOpenCollection = { navigator.navigateToDetail(PebblesKey.CollectionDetail(it.id)) },
            onCreateCollection = { navigator.navigate(PebblesKey.CollectionForm()) },
            onDeleteConfirmed = { navigator.closeDetail(PebblesKey.CollectionDetail(it)) },
        )
    }

    entry<PebblesKey.SoulDetail>(
        metadata = NavTransitions.forKey(PebblesKey.SoulDetail("")) + PanePairs.metadataFor<PebblesKey.SoulDetail>(),
    ) { key ->
        SoulDetailScreen(
            soulId = key.soulId,
            onBack = navigator::goBack,
            onEditSoul = { navigator.navigate(PebblesKey.SoulForm(key.soulId)) },
            // The moment's read page, not the edit form (R9).
            onOpenMoment = { navigator.navigate(PebblesKey.PebbleDetail(it)) },
            onInvite = { navigator.navigate(PebblesKey.Invite) },
            showBack = !isInListDetailPane(),
        )
    }

    entry<PebblesKey.CollectionDetail>(
        metadata = NavTransitions.forKey(PebblesKey.CollectionDetail("")) + PanePairs.metadataFor<PebblesKey.CollectionDetail>(),
    ) { key ->
        CollectionDetailScreen(
            collectionId = key.collectionId,
            onBack = navigator::goBack,
            onEditCollection = { navigator.navigate(PebblesKey.CollectionForm(key.collectionId)) },
            // The moment's read page, not the edit form (R9).
            onOpenMoment = { navigator.navigate(PebblesKey.PebbleDetail(it)) },
            showBack = !isInListDetailPane(),
        )
    }

    entry<PebblesKey.Connections>(metadata = NavTransitions.forKey(PebblesKey.Connections)) {
        ConnectionsScreen(
            onDismiss = navigator::goBack,
            onOpenConnection = { navigator.navigate(PebblesKey.ConnectionDetail(it.connectionId)) },
            onOpenInvite = { navigator.navigate(PebblesKey.Invite) },
            onReport = { row ->
                navigator.navigate(PebblesKey.Report(ReportTarget.Connection(row.connectionId, row.peer.displayName)))
            },
        )
    }

    entry<PebblesKey.ConnectionDetail>(metadata = NavTransitions.forKey(PebblesKey.ConnectionDetail(""))) { key ->
        ConnectionDetailScreen(
            connectionId = key.connectionId,
            onBack = navigator::goBack,
            onReport = { navigator.navigate(PebblesKey.Report(ReportTarget.Moment(it.id))) },
        )
    }

    entry<PebblesKey.Glyphs>(
        metadata = NavTransitions.forKey(PebblesKey.Glyphs()) + PanePairs.metadataFor<PebblesKey.Glyphs>(),
    ) { key ->
        GlyphsListScreen(
            initialTab = key.tab,
            onBack = navigator::goBack,
            onCarve = { navigator.navigate(PebblesKey.GlyphCarve) },
            onOpenGlyph = { navigator.navigateToDetail(PebblesKey.GlyphDetail(it)) },
            isInListPane = isInListDetailPane(),
        )
    }

    // A sheet on phones, a pane beside the store on large screens (#940). The
    // store and its placeholder are already a list-detail scene there, so
    // opening a glyph stays inside one scene and the push spec never plays;
    // it is the motion for the scene boundaries that remain.
    //
    // The content key is the glyph id. The default is the key's toString(),
    // which here is the whole grid item, every stroke's path data included, and
    // it keys the saved state, the view model store and the sheet scene.
    entry<PebblesKey.GlyphDetail>(
        clazzContentKey = { key -> "glyph-detail:${key.item.id}" },
        metadata = NavTransitions.push + PanePairs.metadataFor<PebblesKey.GlyphDetail>(),
    ) { key ->
        GlyphDetailScreen(
            item = key.item,
            // Report is a full page: BottomSheetSceneStrategy claims only an entry that asks for the sheet,
            // so pushed on top it replaces the sheet scene, and Back brings the sheet back.
            onReport = { navigator.navigate(PebblesKey.Report(ReportTarget.Glyph(key.item.id))) },
        )
    }

    entry<PebblesKey.Lab>(metadata = NavTransitions.forKey(PebblesKey.Lab)) {
        LabScreen(
            onBack = navigator::goBack,
            onOpenAnnouncement = { navigator.navigate(PebblesKey.LabAnnouncement(it)) },
            onSeeAll = { navigator.navigate(PebblesKey.LabLogList(it.name)) },
        )
    }

    entry<PebblesKey.Achievements>(metadata = NavTransitions.forKey(PebblesKey.Achievements)) {
        AchievementsScreen(
            onBack = navigator::goBack,
            // A sheet's row opens its pebble: the held card, as the soul and collection details do.
            onOpenMoment = { navigator.navigate(PebblesKey.PebbleDetail(it)) },
        )
    }

    // ---- Modal covers promoted to entries (#852) ----

    entry<PebblesKey.SoulForm>(metadata = NavTransitions.forKey(PebblesKey.SoulForm())) { key ->
        SoulFormScreen(
            soulId = key.soulId,
            onDismiss = navigator::goBack,
            onSaved = navigator::goBack,
            glyphPicker = glyphPicker,
        )
    }

    entry<PebblesKey.CollectionForm>(metadata = NavTransitions.forKey(PebblesKey.CollectionForm())) { key ->
        CollectionFormScreen(
            collectionId = key.collectionId,
            onDismiss = navigator::goBack,
            onSaved = navigator::goBack,
            glyphPicker = glyphPicker,
        )
    }

    entry<PebblesKey.Settings>(metadata = NavTransitions.forKey(PebblesKey.Settings)) {
        SettingsScreen(
            onDismiss = navigator::goBack,
            // The saved values used to be folded straight into ProfileViewModel's
            // state; an entry has no such handle back to its parent, so the
            // parent picks them up on its own resume refresh instead (#852).
            onSaved = { _, _, _, _ -> navigator.goBack() },
            glyphPicker = glyphPicker,
            onSignOut = onSignOut,
            onOpenCrisisResources = { navigator.navigate(PebblesKey.CrisisResources) },
        )
    }

    entry<PebblesKey.CrisisResources>(metadata = NavTransitions.forKey(PebblesKey.CrisisResources)) {
        CrisisResourcesScreen(onDismiss = navigator::goBack)
    }

    entry<PebblesKey.GlyphCarve>(metadata = NavTransitions.forKey(PebblesKey.GlyphCarve)) {
        GlyphCarveScreen(onSaved = { navigator.goBack() }, onCancel = navigator::goBack)
    }

    entry<PebblesKey.Invite>(metadata = NavTransitions.forKey(PebblesKey.Invite)) {
        InviteScreen(onDismiss = navigator::goBack)
    }

    // ---- Lab's content swaps promoted to entries (#852) ----

    entry<PebblesKey.LabAnnouncement>(metadata = NavTransitions.forKey(PebblesKey.LabAnnouncement(""))) { key ->
        AnnouncementDetailScreen(logId = key.logId, onBack = navigator::goBack)
    }

    entry<PebblesKey.LabLogList>(
        metadata = NavTransitions.forKey(PebblesKey.LabLogList(LogListMode.CHANGELOG.name)),
    ) { key ->
        LogListScreen(mode = key.mode, onBack = navigator::goBack)
    }

    // ---- The write path promoted to entries (#852) ----

    entry<PebblesKey.PebbleDetail>(
        // Keyed by the moment's id alone, so the page's ViewModel and saved state hold
        // whatever the key may come to carry besides.
        clazzContentKey = { key -> "PebbleDetail:${key.momentId}" },
        // Fade-through, not the push BarKeys get: beside Path this is a scene
        // change, not a lateral move (#940). It also carries the phone page
        // (#1135), while the card itself flies from its slot on the Spine
        // (`sharedCardBounds`, provided only on one pane by RootScreen).
        metadata = NavTransitions.split + PanePairs.metadataFor<PebblesKey.PebbleDetail>(),
    ) { key ->
        PebbleDetailScreen(
            momentId = key.momentId,
            isLanding = key.isLanding,
            onEditMoment = { navigator.navigate(PebblesKey.EditMoment(key.momentId)) },
            onEditPebble = { navigator.navigate(PebblesKey.EditPebble(key.momentId)) },
            onMomentDeleted = { navigator.closeMomentDetail(key.momentId) },
            onCompleteRequested = { navigator.navigateOnce(PebblesKey.CompletePebble(key.momentId)) },
            showBack = !isInListDetailPane(),
            onBack = navigator::goBack,
        )
    }

    // Edit moment and Edit pebble (R5): popping back to the still-open read
    // page is the reveal — its own resume refresh (mirroring
    // PathViewModel.onResumed) is what re-reads the moment (M58 D5, #852).
    entry<PebblesKey.EditMoment>(metadata = NavTransitions.forKey(PebblesKey.EditMoment(""))) { key ->
        EditMomentScreen(momentId = key.momentId, onDismiss = navigator::goBack, onSaved = navigator::goBack)
    }

    entry<PebblesKey.EditPebble>(metadata = NavTransitions.forKey(PebblesKey.EditPebble(""))) { key ->
        // Closing is idempotent: two ways out pressed together must not pop what is beneath.
        EditPebbleScreen(momentId = key.momentId, onLeave = { navigator.closeDetail(key) })
    }

    entry<PebblesKey.Capture>(metadata = NavTransitions.forKey(PebblesKey.Capture())) { key -> CaptureEntry(key, navigator) }

    // A stack saved while the quick moment was a sheet of its own: the same page now.
    entry<PebblesKey.QuickMoment>(metadata = NavTransitions.forKey(PebblesKey.QuickMoment())) { key ->
        CaptureEntry(key.asCapture, navigator)
    }

    // Several photos at once, over the start page: left, it lands on the Path or on the page of one of its moments.
    entry<PebblesKey.Batch>(metadata = NavTransitions.forKey(PebblesKey.Batch())) { key -> BatchEntry(key, navigator) }

    // The moment just kept. Done goes back to where its flow started; the pebble's flow opens over it and comes back.
    // Closing is idempotent: Done and Back together must not pop what is beneath.
    entry<PebblesKey.Kept>(metadata = NavTransitions.forKey(PebblesKey.Kept(""))) { key ->
        KeptScreen(
            momentId = key.momentId,
            keptAtOnce = key.keptAtOnce,
            onDone = { navigator.closeDetail(key) },
            onGone = { navigator.closeDetail(key) },
            onMakePebble = { navigator.navigateOnce(PebblesKey.CompletePebble(key.momentId, key.origin)) },
            onInvite = { navigator.navigate(PebblesKey.Invite) },
        )
    }

    entry<PebblesKey.CompletePebble>(metadata = NavTransitions.forKey(PebblesKey.CompletePebble(""))) { key ->
        // With questions left, ✕ and back return to whatever opened it: the read page (which reloads on resume) or the page of
        // the moment just kept. Once the pebble is made, that second page is over too: they return to where the capture began.
        // "Looks good" lands: back onto the page that opened the flow, or on the moment's page on the Path (#1744).
        // The key is the same each time a moment's flow opens, so reopening it while it slides away reuses this
        // entry's ViewModel: the ViewModel forgets that it was leaving when the screen resumes.
        CompleteFlowScreen(
            momentId = key.momentId,
            onDismiss = navigator::goBack,
            onClosed = { navigator.closeWithKept(key.momentId) },
            onFinished = { if (key.origin.landsOnPath) navigator.landOnMoment(key.momentId) else navigator.goBack() },
            onOpenSupport = { navigator.navigate(PebblesKey.CrisisResources) },
            onAddWords = { navigator.navigate(PebblesKey.EditMoment(key.momentId)) },
            // Replaces this entry, so leaving the fresh capture lands where the first one was opened.
            onRecordAnother =
                key.origin.restart()?.let { next ->
                    {
                        navigator.closeWithKept(key.momentId)
                        navigator.navigate(next)
                    }
                },
        )
    }

    // ---- The unauthenticated funnel promoted to entries (#852) ----

    entry<PebblesKey.Welcome>(metadata = NavTransitions.forKey(PebblesKey.Welcome)) {
        WelcomeScreen(
            // Read here, inside the entry, not captured by the caller: see
            // `RootScreen`'s class doc for why a plain Boolean froze Welcome.
            contentRevealed = welcomeContentRevealed(),
            onCreateAccount = { navigator.navigate(PebblesKey.Auth(AuthMode.SIGNUP)) },
            onLogin = { navigator.navigate(PebblesKey.Auth(AuthMode.LOGIN)) },
        )
    }

    entry<PebblesKey.Auth>(metadata = NavTransitions.forKey(PebblesKey.Auth(AuthMode.LOGIN))) { key ->
        AuthScreen(initialMode = key.mode)
    }

    // ---- Onboarding + the pending-invite accept surface (#852) ----
    // Both used to be `RootScreen` overlays composed outside any back stack;
    // now `RootViewModel`'s destination/pendingInvite state pushes them onto
    // this one stack instead (design §5, D8).

    entry<PebblesKey.Onboarding>(metadata = NavTransitions.forKey(PebblesKey.Onboarding)) {
        OnboardingScreen(onFinish = onOnboardingFinished, carve = glyphCarve)
    }

    entry<PebblesKey.AcceptInvite>(metadata = NavTransitions.forKey(PebblesKey.AcceptInvite(""))) { key ->
        AcceptInviteScreen(
            token = key.token,
            onDismiss = navigator::goBack,
            // RootScreen already cleared the parked token when it pushed this entry.
            onReport = { name -> navigator.navigate(PebblesKey.Report(ReportTarget.Invite(key.token, name))) },
        )
    }

    entry<PebblesKey.Report>(metadata = NavTransitions.forKey(PebblesKey.Report(ReportTarget.Glyph("")))) { key ->
        ReportScreen(
            target = key.target,
            // Both exits are idempotent: a double tap, or Done and Back together, must not pop what is beneath.
            onCancel = { navigator.closeDetail(key) },
            // A reported invite is not accepted, so its accept sheet closes with the report.
            onFinished = { navigator.closeReport(key) },
        )
    }
}

/**
 * The glyph picker's body, for the path and profile screens that host it
 * (#914). The picker is glyph's and a feature may not import another feature,
 * so the hosts take it as a slot and this file, which sees every feature, is
 * where it gets filled.
 */
private val glyphPicker: GlyphPickerSlot = { currentGlyphId, onSelected, state, modifier ->
    GlyphPickerContent(
        currentGlyphId = currentGlyphId,
        onSelected = onSelected,
        modifier = modifier,
        state = state,
    )
}

/**
 * The carve studio for the onboarding flow (#1510 D8), hosted as a content swap inside the
 * `Onboarding` entry the way [glyphPicker] hosts it. Its ViewModel is the entry's, so it is
 * released when the slot leaves composition, and an abandoned drawing never resurfaces under the
 * next carve. Same reason as [glyphPicker]: a feature may not import another, so this file fills the slot.
 */
private val glyphCarve: GlyphCarveSlot = { onSaved, onCancel, modifier ->
    val carveViewModel: GlyphCarveViewModel = hiltViewModel()
    // The slot leaves composition on every exit (save, cancel, the host's system back), so this
    // is the one release path; a reset on a save or discard that already reset costs nothing.
    DisposableEffect(Unit) { onDispose { carveViewModel.reset() } }
    GlyphCarveScreen(onSaved = onSaved, onCancel = onCancel, modifier = modifier, viewModel = carveViewModel)
}

/**
 * Home's month grid (#1383 D8): the Path's week columns, for the Home tab that hosts them. Same reason as
 * [glyphPicker]: a feature may not import another, so this file fills the slot.
 */
private val homeMonth: HomeMonthSlot = { wrap, onWeek, modifier -> HomeMonthGrid(wrap, onWeek, modifier) }

/** Home's revealed wrap (#1383 D12): the Path's month page, intro once per launch. Same reason as [glyphPicker]. */
private val homeWrapSlot: HomeWrapSlot = { wrap, moments, dayView, onDayView, hapticsOn, onWeek, modifier ->
    HomeWrapPage(wrap, moments, dayView, onDayView, hapticsOn, onWeek, modifier)
}

/** A folded month's line in Home's wrap sheet (#1383 D12): the Path's words. */
private val homeWrapLineSlot: HomeWrapLineSlot = { pebbles, people -> homeWrapLine(pebbles, people) }

/**
 * Whether this entry is being shown as a pane of a list-detail scene (#940).
 * The strategy only builds that scene with two panes visible, so inside it a
 * detail always has its list beside it (no back arrow), and a list is only as
 * wide as its pane (the glyph store's toolbar goes back to the bottom).
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun isInListDetailPane(): Boolean = LocalListDetailSceneScope.current != null

@Composable
private fun CaptureEntry(
    key: PebblesKey.Capture,
    navigator: Navigator,
) {
    // Says where Complete came from: Home's New pebble, the quick moment, or Path's + (D12).
    val origin =
        when {
            key.chainsComplete -> CompleteOrigin.HOME_NEW_PEBBLE
            key.startsAtMomentPage -> CompleteOrigin.QUICK_MOMENT
            else -> CompleteOrigin.CAPTURE
        }
    CaptureFlowScreen(
        startsAtMomentPage = key.startsAtMomentPage,
        promptReason = key.promptReason,
        onDismiss = navigator::goBack,
        // Its page takes this one's place, so Done lands where Capture was opened from.
        onKept = { momentId, keptAtOnce ->
            navigator.goBack()
            navigator.navigate(PebblesKey.Kept(momentId, origin, keptAtOnce))
        },
        onSeveral = navigator::openBatch,
        onInvite = { navigator.navigate(PebblesKey.Invite) },
    )
}

/** Every way out is said once, and the page it leads to is opened only by the one that closed the batch. */
@Composable
private fun BatchEntry(
    key: PebblesKey.Batch,
    navigator: Navigator,
) = BatchScreen(
    onBack = { navigator.closeDetail(key) },
    onExit = { exit ->
        if (navigator.closeBatch(key)) {
            when (exit) {
                is BatchExit.Moment ->
                    if (key.keepsPage) {
                        // Over the moment still being written, which Done comes back to. So does its pebble, as from a card:
                        // landing on the Path, or another start page, would lose or cover what is written.
                        navigator.navigate(PebblesKey.Kept(exit.momentId, CompleteOrigin.CARD))
                    } else {
                        navigator.openAtRoot(PebblesKey.Path)
                        navigator.navigateToDetail(PebblesKey.PebbleDetail(exit.momentId))
                    }
                is BatchExit.Path -> if (exit.momentId != null && !key.keepsPage) navigator.openAtRoot(PebblesKey.Path)
            }
        }
    },
    onLost = { if (navigator.closeBatch(key) && !key.keepsPage) navigator.openAtRoot(PebblesKey.Path) },
)
