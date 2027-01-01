package app.pbbls.android.features.path.kept

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.DeleteErrorDialog
import app.pbbls.android.features.path.people.WhoWasThereSheet
import app.pbbls.android.features.path.people.WhoWasThereViewModel
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.FaceActions
import app.pbbls.android.features.path.sharing.PeopleFacesSheet
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.SharingPage
import app.pbbls.android.features.path.sharing.SharingSheet
import app.pbbls.android.features.path.sharing.SharingViewModel
import app.pbbls.android.features.path.sharing.ShowProposal
import app.pbbls.android.features.path.voice.MomentVoiceBand
import app.pbbls.android.features.path.voice.MomentVoiceMachine
import app.pbbls.android.features.path.voice.OnAppStopped
import app.pbbls.android.features.path.voice.OnLeft
import app.pbbls.android.features.path.voice.VoiceFormSheets
import java.time.OffsetDateTime

/** What the kept page reports; every default is a no-op, for previews. */
class KeptActions(
    val onDone: () -> Unit = {},
    val onLeaveWithoutSaving: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onDoor: (KeptDoor) -> Unit = {},
    val onPeople: () -> Unit = {},
    val onSharing: () -> Unit = {},
    /** The bar's button, and Try again on what it asked for: with the choice it was drawn from. */
    val onShow: (SharingChoiceState) -> Unit = {},
    /** Try again, on the line that names this person. */
    val onShowAgain: (AddedPerson) -> Unit = {},
    val onShowToo: (ShowProposal) -> Unit = {},
    val onNotToo: (ShowProposal) -> Unit = {},
    val onCheckAgain: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onRetryFields: () -> Unit = {},
    val onRetryTake: () -> Unit = {},
    val onRemoveTake: () -> Unit = {},
    val onOpenTake: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onWords: (String) -> Unit = {},
    val onWhen: (OffsetDateTime) -> Unit = {},
    val onFieldLeft: () -> Unit = {},
    val onPhotoAnswer: (Boolean) -> Unit = {},
    val faces: FaceActions = FaceActions(),
)

/**
 * The kept page (F4, F5, F12): a full-screen modal entry. [onDone] goes back to where the flow started, system back
 * included, once everything typed is saved or given up; [onGone] closes the page of a moment deleted elsewhere; [onMakePebble] opens
 * the flow that makes its pebble, over this page; [onInvite] is where Other leads with no connection to pick.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeptScreen(
    momentId: String,
    keptAtOnce: Boolean,
    onDone: () -> Unit,
    onGone: () -> Unit,
    onMakePebble: () -> Unit,
    onInvite: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: KeptViewModel = hiltViewModel(),
    sharing: SharingViewModel = hiltViewModel(),
    people: WhoWasThereViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val wayOut by viewModel.wayOut.collectAsStateWithLifecycle()
    val haptic = rememberTapHaptics { viewModel.hapticsOn }
    val focus = LocalFocusManager.current
    LaunchedEffect(momentId) { viewModel.start(momentId, keptAtOnce) }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            KeptEffect.Done -> onDone()
            KeptEffect.Gone -> onGone()
            KeptEffect.MakePebble -> onMakePebble()
            is KeptEffect.AskPeople -> people.open(effect.detail)
            is KeptEffect.ChangeSharing -> sharing.open(effect.detail, SharingPage.PARTS, effect.picked)
        }
    }

    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.onDone() }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }
    OnAppStopped(viewModel::onAppStopped)
    OnLeft(viewModel::stopVoice)

    fun chosen(change: () -> Unit) {
        haptic(TapHaptic.SELECTION)
        change()
    }

    // The keyboard goes first: what answers the press is under it.
    fun leaving(press: () -> Unit) {
        focus.clearFocus()
        press()
    }
    var picksPeople by rememberSaveable { mutableStateOf(false) }
    var sharingUnavailable by rememberSaveable { mutableStateOf(false) }
    var saidBySheet by remember { mutableStateOf<Int?>(null) }
    val content = uiState as? KeptUiState.Content
    val sharingSheet by sharing.sheet.collectAsStateWithLifecycle()
    val voice by viewModel.voiceForm.state.collectAsStateWithLifecycle()
    val peopleSheet by people.sheet.collectAsStateWithLifecycle()

    val souls = LocalReferenceDataService.current.souls
    val prefix =
        content
            ?.detail
            ?.sortedSnaps
            ?.firstOrNull()
            ?.storagePath
    var ratio by remember(prefix) { mutableStateOf(prefix?.let(viewModel.snapAspect::cached)) }
    LaunchedEffect(prefix) { if (ratio == null && prefix != null) ratio = viewModel.snapAspect.ratio(prefix) }

    KeptContent(
        uiState = uiState,
        keptAtOnce = keptAtOnce,
        actions =
            KeptActions(
                onDone = { leaving(viewModel::onDone) },
                onLeaveWithoutSaving = viewModel::onLeaveWithoutSaving,
                onKeepEditing = viewModel::onKeepEditing,
                onDoor = { door -> leaving { viewModel.onDoor(door) } },
                onPeople = { leaving(viewModel::onPeopleRow) },
                onSharing = { leaving(viewModel::onSharingRow) },
                onShow = { said -> leaving { viewModel.onShow(said) } },
                onShowAgain = { person -> leaving { viewModel.onShowAgain(person) } },
                onShowToo = viewModel::onShowToo,
                onNotToo = viewModel::onNotToo,
                onCheckAgain = viewModel::onCheckAgain,
                onRetryLoad = viewModel::retry,
                onRetryFields = viewModel::onRetryFields,
                onRetryTake = viewModel::onRetryTake,
                onRemoveTake = viewModel.voiceForm::askToRemoveFromPage,
                onOpenTake = viewModel.voiceForm::openListening,
                onName = viewModel::onNameChange,
                onWords = viewModel::onWordsChange,
                onWhen = viewModel::onWhenChange,
                onFieldLeft = viewModel::onFieldLeft,
                onPhotoAnswer = { chosen { viewModel.onPhotoAnswer(it) } },
                faces =
                    FaceActions(
                        onLevel = { chosen { viewModel.onLevel(it) } },
                        onPerson = { chosen { viewModel.onPerson(it) } },
                        onPeople = { if (content?.choice?.hasNoConnection == true) onInvite() else picksPeople = true },
                    ),
            ),
        wayOut = wayOut,
        isKeyboardUp = WindowInsets.isImeVisible,
        ratio = ratio,
        soulsById = remember(souls) { souls.associateBy { it.id } },
        voice = { note ->
            MomentVoiceMachine(
                voice = note,
                player = viewModel.player,
                onFirstPlay = viewModel::playVoice,
                hapticsOn = { viewModel.hapticsOn },
            )
        },
        saidBySheet = saidBySheet ?: sharingSheet?.errorRes,
        isCovered = voice.sheet != null || picksPeople || sharingUnavailable || sharingSheet != null || peopleSheet != null,
        voiceBand = { note -> MomentVoiceBand(note, viewModel.player, onFirstPlay = viewModel::playVoice) },
        modifier = modifier,
    )

    VoiceFormSheets(viewModel.voiceForm, hapticsOn = { viewModel.hapticsOn }, onSays = { saidBySheet = it })
    if (picksPeople && content?.showsBar == true) {
        PeopleFacesSheet(
            choice = content.choice,
            onPerson = { chosen { viewModel.onPerson(it) } },
            onRetry = viewModel::onReloadPeople,
            onDismiss = { picksPeople = false },
        )
    }
    SharingSheet(
        viewModel = sharing,
        haptics = haptic,
        onSaved = viewModel::onAudienceSaved,
        onUnchecked = viewModel::onAudienceUnknown,
        onUnavailable = { sharingUnavailable = true },
    )
    if (sharingUnavailable) {
        DeleteErrorDialog(message = stringResource(R.string.sharing_unavailable), onDismiss = { sharingUnavailable = false })
    }
    WhoWasThereSheet(
        viewModel = people,
        haptics = haptic,
        onPeople = viewModel::onPeople,
        onAdded = viewModel::onAdded,
        onPeopleUnknown = viewModel::onPeopleUnknown,
        onMomentGone = viewModel::onMomentGone,
    )
}
