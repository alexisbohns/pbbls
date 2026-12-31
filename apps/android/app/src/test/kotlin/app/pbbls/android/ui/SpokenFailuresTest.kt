package app.pbbls.android.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.ui.souls.SoulChooserMode
import app.pbbls.android.core.ui.souls.SoulChooserSheetContent
import app.pbbls.android.core.ui.souls.SoulChooserState
import app.pbbls.android.features.home.HomeContent
import app.pbbls.android.features.home.HomeUiState
import app.pbbls.android.features.home.camera.CameraMomentUiState
import app.pbbls.android.features.path.EditMomentContent
import app.pbbls.android.features.path.EditMomentUiState
import app.pbbls.android.features.path.EditPebbleActions
import app.pbbls.android.features.path.EditPebbleContent
import app.pbbls.android.features.path.EditPebbleUiState
import app.pbbls.android.features.path.capture.AtOnce
import app.pbbls.android.features.path.capture.CaptureDraft
import app.pbbls.android.features.path.capture.CaptureFlowContent
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.features.path.capture.CaptureFlowState
import app.pbbls.android.features.path.capture.CaptureFlowUiState
import app.pbbls.android.features.path.capture.CaptureStep
import app.pbbls.android.features.path.complete.CompleteFlowContent
import app.pbbls.android.features.path.complete.CompleteFlowUiState
import app.pbbls.android.features.path.complete.CompleteResult
import app.pbbls.android.features.path.kept.KeptActions
import app.pbbls.android.features.path.kept.KeptContent
import app.pbbls.android.features.path.kept.KeptFailures
import app.pbbls.android.features.path.kept.KeptUiState
import app.pbbls.android.features.path.kept.KeptWayOut
import app.pbbls.android.features.path.kept.ShareNotice
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentenceState
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingActions
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.SharingPage
import app.pbbls.android.features.path.sharing.SharingSheetContent
import app.pbbls.android.features.path.sharing.SharingState
import app.pbbls.android.features.path.voice.VoiceSheet
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.afterAnnouncement
import app.pbbls.android.testing.announced
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** Every page that shows a failure says it by itself, once, and once more when it comes back after a retry (contract 4). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h900dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class SpokenFailuresTest {
    @get:Rule
    val compose = createComposeRule()

    private fun str(
        id: Int,
        vararg args: Any,
    ): String = ApplicationProvider.getApplicationContext<Application>().getString(id, *args)

    /** Each state of a page, one after the other, and what is said as it comes. */
    private fun <T> assertSaid(
        page: @Composable (T) -> Unit,
        vararg steps: Pair<T, List<String>>,
    ) {
        var state by mutableStateOf(steps.first().first)
        compose.setContent { PebblesTestHarness { PebblesTheme { page(state) } } }
        steps.forEachIndexed { place, (now, said) ->
            state = now
            assertEquals("step $place", said, compose.announced())
            compose.afterAnnouncement()
        }
    }

    // ---- The kept page ----

    private val kept = KeptUiState.Content(detail = UiFixtures.momentDetail(pebble = null, sharing = null))

    private val keptPage: @Composable (KeptUiState.Content) -> Unit = {
        KeptContent(uiState = it, keptAtOnce = true, actions = KeptActions(), drawing = { null })
    }

    @Test
    fun `the kept page says its text, its voice and its people`() {
        val text = kept.copy(fieldsErrorRes = R.string.moment_save_error_generic, failures = KeptFailures(fields = 1))
        val voice = text.copy(takeErrorRes = R.string.voice_save_error_failed, failures = KeptFailures(fields = 1, take = 1))
        val people = voice.copy(peopleErrorRes = R.string.souls_load_error)
        assertSaid(
            keptPage,
            kept to emptyList(),
            text to listOf(str(R.string.moment_save_error_generic)),
            text.copy(failures = KeptFailures(fields = 2)) to listOf(str(R.string.moment_save_error_generic)),
            voice.copy(failures = KeptFailures(fields = 2, take = 1)) to listOf(str(R.string.voice_save_error_failed)),
            people.copy(failures = KeptFailures(fields = 2, take = 1)) to listOf(str(R.string.souls_load_error)),
        )
    }

    @Test
    fun `the kept page says a share that failed once the moment is known to be there`() {
        val refused = kept.copy(notice = ShareNotice.NotAdded("Léa"), failures = KeptFailures(share = 1))
        assertSaid(
            keptPage,
            refused.copy(isNoticeSettled = false) to emptyList(),
            refused to listOf(str(R.string.kept_not_added, "Léa")),
            refused.copy(failures = KeptFailures(share = 2), isNoticeSettled = false) to emptyList(),
            refused.copy(failures = KeptFailures(share = 2)) to listOf(str(R.string.kept_not_added, "Léa")),
        )
    }

    @Test
    fun `a page not read yet says why it stays, and the question over it says the rest`() {
        assertSaid(
            { KeptContent(uiState = KeptUiState.Loading, keptAtOnce = true, actions = KeptActions(), wayOut = it) },
            KeptWayOut.FREE to emptyList(),
            KeptWayOut.HELD to listOf(str(R.string.moment_save_error_generic)),
        )
    }

    // ---- Capture ----

    private val capturePage: @Composable (CaptureFlowUiState) -> Unit = {
        CaptureFlowContent(
            uiState = it,
            model = CaptureFlowModel(haptic = {}, initial = it.flow),
            onSave = {},
            onBack = {},
            onClose = {},
            onSaveFromClose = {},
            onKeepGoing = {},
            onDiscard = {},
        )
    }

    private fun snap(state: AttachedSnap.UploadState) = FormSnap.Pending(AttachedSnap("s-1", ByteArray(0), state))

    private fun voice(state: AttachedVoice.UploadState) = FormVoice.Pending(AttachedVoice("v-1", "user-1/v-1", null, 5_000, state))

    @Test
    fun `the start page says a photo it could not read, and why several must wait`() {
        val unreadable = CaptureFlowUiState(photoErrorRes = R.string.photo_unreadable, photoFailures = 1)
        val waiting = CaptureFlowUiState(snapBlockedMessageRes = R.string.pebble_save_error_photo_uploading)
        assertSaid(
            capturePage,
            CaptureFlowUiState() to emptyList(),
            unreadable to listOf(str(R.string.photo_unreadable)),
            unreadable.copy(photoFailures = 2) to listOf(str(R.string.photo_unreadable)),
            waiting to emptyList(),
            waiting.copy(isSeveralRefused = true, severalRefusals = 1) to listOf(str(R.string.pebble_save_error_photo_uploading)),
        )
    }

    @Test
    fun `the moment page says a photo, a voice and a save that failed, and never a wait`() {
        val page =
            CaptureFlowUiState(flow = CaptureFlowState(draft = CaptureDraft(name = "Canal"), step = CaptureStep.MOMENT))
        val photo = page.copy(snapBlockedMessageRes = R.string.pebble_save_error_photo_failed)
        val both = photo.copy(voiceBlockedMessageRes = R.string.voice_save_error_failed)

        fun lost(times: Int) = page.copy(flow = page.flow.copy(errorRes = R.string.moment_error_unchecked, failures = times))
        assertSaid(
            capturePage,
            page.copy(snapBlockedMessageRes = R.string.pebble_save_error_photo_uploading) to emptyList(),
            photo to listOf(str(R.string.pebble_save_error_photo_failed)),
            both to listOf(str(R.string.voice_save_error_failed)),
            lost(1) to listOf(str(R.string.moment_error_unchecked)),
            lost(2) to listOf(str(R.string.moment_error_unchecked)),
            page.copy(photoErrorRes = R.string.photo_unreadable) to listOf(str(R.string.photo_unreadable)),
        )
    }

    @Test
    fun `the bar says what stops its button when that comes, words alone or nothing to show`() {
        val page = CaptureFlowUiState(flow = CaptureFlowState(step = CaptureStep.MOMENT))
        val photo = page.copy(flow = page.flow.copy(hasSnap = true))
        assertSaid(
            capturePage,
            page to emptyList(),
            page.copy(flow = page.flow.copy(draft = CaptureDraft(description = "Cold water"))) to listOf(str(R.string.moment_error_empty)),
            photo to emptyList(),
            photo.copy(
                choice =
                    SharingChoiceState(
                        hasPhoto = true,
                        pick = Pick(MomentAudience.PUBLIC, emptyList()),
                        photo = PhotoAnswer(picked = false),
                    ),
            ) to listOf(str(R.string.sharing_shows_nothing_photo)),
        )
    }

    @Test
    fun `a photo kept at once says that it was not`() {
        val page =
            CaptureFlowUiState(
                flow = CaptureFlowState(step = CaptureStep.MOMENT, hasSnap = true),
                snap = snap(AttachedSnap.UploadState.UPLOADING),
                atOnce = AtOnce.PHOTO,
            )
        assertSaid(
            capturePage,
            page to emptyList(),
            page.copy(snap = snap(AttachedSnap.UploadState.FAILED)) to listOf(str(R.string.home_camera_upload_failed)),
        )
    }

    // ---- Edit moment and Edit pebble ----

    @Test
    fun `edit moment says its save, its photo and its voice`() {
        val page = EditMomentUiState.Content(draft = PebbleDraft(happenedAt = kept.detail.happenedAt, name = "Canal"))
        val unsaved = page.copy(saveErrorRes = R.string.moment_error_unchecked, saveFailures = 1)
        assertSaid(
            { EditMomentContent(uiState = it, onDraftChange = {}, onCancel = {}, onSave = {}, onRetry = {}) },
            page to emptyList(),
            unsaved to listOf(str(R.string.moment_error_unchecked)),
            unsaved.copy(saveFailures = 2) to listOf(str(R.string.moment_error_unchecked)),
            page.copy(snap = snap(AttachedSnap.UploadState.FAILED)) to listOf(str(R.string.pebble_save_error_photo_failed)),
            page.copy(voice = voice(AttachedVoice.UploadState.FAILED)) to listOf(str(R.string.voice_save_error_failed)),
        )
    }

    private val sentence = SentenceState(SentenceDraft(intensity = 2, positiveness = 1), SentenceQuestion.DURATION)

    @Test
    fun `edit pebble says its save, from the page and from the sentence over it`() {
        val page =
            EditPebbleUiState.Content(
                sentence = sentence,
                collectionIds = emptyList(),
                possible = emptyList(),
                glyph = UiFixtures.pebbleGlyph(),
                pebbleId = "pebble-1",
            )

        fun unsaved(times: Int) = page.copy(saveErrorRes = R.string.pebble_error_gone, saveFailures = times)
        assertSaid(
            {
                EditPebbleContent(
                    uiState = it,
                    model = SentenceModel(haptic = {}, initial = sentence),
                    families = null,
                    actions = EditPebbleActions(),
                )
            },
            page to emptyList(),
            unsaved(1) to listOf(str(R.string.pebble_error_gone)),
            unsaved(1).copy(isSentenceOpen = true) to emptyList(),
            unsaved(2).copy(isSentenceOpen = true) to listOf(str(R.string.pebble_error_gone)),
        )
    }

    // ---- The pebble's flow ----

    @Test
    fun `the pebble's flow says a pebble that was not made, then an edit that failed`() {
        val asked = CompleteFlowUiState(sentence = sentence)
        val unmade = asked.copy(errorRes = R.string.complete_partial_failure, failures = 1)
        val made = asked.copy(completed = CompleteResult("pebble-1", 4, null), isMomentLoaded = true)
        assertSaid(
            {
                CompleteFlowContent(
                    uiState = it,
                    model = SentenceModel(haptic = {}, initial = sentence),
                    souls = emptyList(),
                    palette = null,
                    families = listOf("joy"),
                    onBack = {},
                    onClose = {},
                    onComplete = {},
                    onDone = {},
                    hapticsOn = false,
                )
            },
            asked to emptyList(),
            unmade to listOf(str(R.string.complete_partial_failure)),
            unmade.copy(failures = 2) to listOf(str(R.string.complete_partial_failure)),
            made.copy(editErrorRes = R.string.sharing_unavailable, failures = 3) to listOf(str(R.string.sharing_unavailable)),
        )
    }

    // ---- Home, the sharing sheet and the people ----

    @Test
    fun `home says a photo that was not kept`() {
        val failed = CameraMomentUiState(errorRes = R.string.home_camera_upload_failed, canRetry = true)
        assertSaid(
            { (camera, failures) ->
                HomeContent(
                    state = HomeUiState(name = "Mo"),
                    now = LocalDateTime.of(2026, 10, 31, 21, 0),
                    monthSlot = { _, _, _ -> },
                    onWeek = {},
                    camera = camera,
                    cameraFailures = failures,
                )
            },
            (CameraMomentUiState() to 0) to emptyList(),
            (failed to 1) to listOf(str(R.string.home_camera_upload_failed)),
            (failed to 2) to listOf(str(R.string.home_camera_upload_failed)),
        )
    }

    @Test
    fun `the sharing sheet says a save that failed`() {
        val page =
            SharingState(
                momentId = "m",
                hasPhoto = false,
                hasText = true,
                saved = MomentSharing.ONLY_ME,
                root = SharingPage.CHOICES,
                level = MomentAudience.PUBLIC,
            )

        fun unsaved(times: Int) = page.copy(errorRes = R.string.sharing_error, failures = times)
        assertSaid(
            { SharingSheetContent(it, SharingActions()) },
            page to emptyList(),
            unsaved(1) to listOf(str(R.string.sharing_error)),
            unsaved(2) to listOf(str(R.string.sharing_error)),
        )
    }

    private data class Chooser(
        val error: String? = null,
        val failures: Int = 0,
        val createFailures: Int = 0,
    )

    @Test
    fun `the chooser says a choice that was not saved, and a person who was not created`() {
        val chooser = SoulChooserState(SoulChooserMode.Pick(allowsSkip = false), souls = listOf(UiFixtures.soul()))
        val saved = str(R.string.moment_save_error_generic)
        val created = str(R.string.soul_save_error)
        assertSaid(
            { now ->
                LaunchedEffect(now.createFailures) {
                    if (now.createFailures > 0) chooser.didFailToCreate("Mo", R.string.soul_save_error)
                }
                SoulChooserSheetContent(
                    state = chooser,
                    title = "",
                    isLoaded = true,
                    loadFailed = false,
                    hapticsOn = false,
                    onBack = {},
                    onDone = {},
                    onCreate = {},
                    onRetry = {},
                    error = now.error,
                    failures = now.failures,
                )
            },
            Chooser() to emptyList(),
            Chooser(saved, 1) to listOf(saved),
            Chooser(saved, 2) to listOf(saved),
            Chooser(createFailures = 1) to listOf(created),
            Chooser(createFailures = 2) to listOf(created),
        )
    }

    // ---- Behind the voice's sheets ----

    /** TalkBack hears nothing of a page behind a sheet: the listening sheet says its own failure, and the page the rest. */
    private fun <T> assertHeldBehindSheets(
        page: @Composable (T, VoiceSheet?) -> Unit,
        before: T,
        voice: T,
        voiceAndPhoto: T,
        photoLine: Int,
    ) = assertSaid<Pair<T, VoiceSheet?>>(
        { (state, sheet) -> page(state, sheet) },
        (before to VoiceSheet.LISTENING) to emptyList(),
        (voice to VoiceSheet.LISTENING) to emptyList(),
        (voice to null) to emptyList(),
        (voice to VoiceSheet.RECORDER) to emptyList(),
        (voiceAndPhoto to VoiceSheet.RECORDER) to emptyList(),
        (voiceAndPhoto to null) to listOf(str(photoLine)),
        (before to VoiceSheet.RECORDER) to emptyList(),
        (voice to VoiceSheet.RECORDER) to emptyList(),
        (voice to null) to listOf(str(R.string.voice_save_error_failed)),
    )

    @Test
    fun `behind a sheet edit moment waits, and leaves the voice to its own sheet`() {
        val page = EditMomentUiState.Content(draft = PebbleDraft(happenedAt = kept.detail.happenedAt, name = "Canal"))
        val voice = page.copy(voice = voice(AttachedVoice.UploadState.FAILED))
        assertHeldBehindSheets(
            { state, sheet ->
                EditMomentContent(state, onDraftChange = {}, onCancel = {}, onSave = {}, onRetry = {}, voiceSheet = sheet)
            },
            before = page,
            voice = voice,
            voiceAndPhoto = voice.copy(snap = snap(AttachedSnap.UploadState.FAILED)),
            photoLine = R.string.pebble_save_error_photo_failed,
        )
    }

    @Test
    fun `behind a sheet the moment page waits, and leaves the voice to its own sheet`() {
        val page = CaptureFlowUiState(flow = CaptureFlowState(draft = CaptureDraft(name = "Canal"), step = CaptureStep.MOMENT))
        val voice = page.copy(voiceBlockedMessageRes = R.string.voice_save_error_failed)
        assertHeldBehindSheets(
            { state, sheet ->
                CaptureFlowContent(
                    uiState = state,
                    model = CaptureFlowModel(haptic = {}, initial = state.flow),
                    onSave = {},
                    onBack = {},
                    onClose = {},
                    onSaveFromClose = {},
                    onKeepGoing = {},
                    onDiscard = {},
                    voiceSheet = sheet,
                )
            },
            before = page,
            voice = voice,
            voiceAndPhoto = voice.copy(snapBlockedMessageRes = R.string.pebble_save_error_photo_failed),
            photoLine = R.string.pebble_save_error_photo_failed,
        )
    }

    @Test
    fun `behind a sheet the kept page waits, and leaves the voice to its own sheet`() {
        val voice = kept.copy(takeErrorRes = R.string.voice_save_error_failed, failures = KeptFailures(take = 1))
        assertHeldBehindSheets(
            { state, sheet ->
                KeptContent(uiState = state, keptAtOnce = true, actions = KeptActions(), drawing = { null }, voiceSheet = sheet)
            },
            before = kept,
            voice = voice,
            voiceAndPhoto = voice.copy(fieldsErrorRes = R.string.moment_save_error_generic),
            photoLine = R.string.moment_save_error_generic,
        )
    }

    /** The sheet has no line for a voice that is in Storage and not on the moment. */
    @Test
    fun `a voice in Storage that did not join the moment is said by the page once its sheet is gone`() {
        val lost = kept.copy(takeErrorRes = R.string.moment_save_error_generic, failures = KeptFailures(take = 1))
        assertSaid<Pair<KeptUiState.Content, VoiceSheet?>>(
            { (state, sheet) ->
                KeptContent(uiState = state, keptAtOnce = true, actions = KeptActions(), drawing = { null }, voiceSheet = sheet)
            },
            (lost to VoiceSheet.LISTENING) to emptyList(),
            (lost to null) to listOf(str(R.string.moment_save_error_generic)),
        )
    }

    /** The save's own line goes with the first letter: what is still in the way was said already. */
    @Test
    fun `typing after a refused save does not say again what stops it`() {
        val page = CaptureFlowUiState(flow = CaptureFlowState(draft = CaptureDraft(name = "Canal"), step = CaptureStep.MOMENT))
        val photo = page.copy(snapBlockedMessageRes = R.string.pebble_save_error_photo_failed)
        val words = page.copy(flow = page.flow.copy(draft = CaptureDraft(description = "Cold water")))
        assertSaid(
            capturePage,
            photo to listOf(str(R.string.pebble_save_error_photo_failed)),
            photo.copy(flow = page.flow.copy(errorRes = R.string.pebble_save_error_photo_failed, failures = 1)) to emptyList(),
            photo to emptyList(),
            page to emptyList(),
            words to listOf(str(R.string.moment_error_empty)),
            words.copy(flow = words.flow.copy(errorRes = R.string.moment_error_empty, failures = 2)) to emptyList(),
            words to emptyList(),
        )
    }
}
