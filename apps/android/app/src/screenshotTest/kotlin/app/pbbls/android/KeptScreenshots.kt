package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.kept.KeptActions
import app.pbbls.android.features.path.kept.KeptContent
import app.pbbls.android.features.path.kept.KeptFields
import app.pbbls.android.features.path.kept.KeptUiState
import app.pbbls.android.features.path.kept.KeptWayOut
import app.pbbls.android.features.path.kept.ShareNotice
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.PeoplePhase
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.ShowProposal
import app.pbbls.android.features.path.voice.MomentVoiceContent
import app.pbbls.android.features.path.voice.VoiceBand
import app.pbbls.android.features.path.voice.machine.VoiceMachine
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import com.android.tools.screenshot.PreviewTest

/**
 * The page of a moment just kept, in its two drawings: the plain one, its share gone through, refused or unchecked, and
 * the one a moment kept at once has, with its fields and "Show to…". Render-to-view, as every preview here.
 */
private val lea = Connection("c-lea", "2026-10-01T00:00:00Z", ConnectionPeer(displayName = "Léa"))
private val tom = Connection("c-tom", "2026-10-02T00:00:00Z", ConnectionPeer(displayName = "Tom"))
private val note = VoiceNote(id = "voice-1", storagePath = "fixture/voice-1/voice.m4a", durationMs = 42_000)

/** A photo and a name, nobody noted, nothing made of it yet. */
private val photo: MomentDetail = PebbleCardFixtures.f4Photo.copy(name = "Le canal", description = null, souls = emptyList(), voice = null)
private val spoken: MomentDetail = photo.copy(name = null, snaps = emptyList(), voice = note)

private fun picks(vararg ids: String) =
    SharingChoiceState(
        connections = listOf(lea, tom),
        people = PeoplePhase.LOADED,
        photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(true)),
        pick = if (ids.isEmpty()) Pick.ME else Pick(MomentAudience.PEOPLE, ids.toList()),
    )

/** Tom just noted on a moment that Léa sees (F15). */
private val withTom: MomentDetail = photo.copy(souls = listOf(SoulRef("Sam", "Sam")))
private val seenByLea = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea"))
private val showToTom = ShowProposal("Sam", tom)

@Composable
private fun KeptPreview(
    detail: MomentDetail,
    keptAtOnce: Boolean = false,
    sharing: MomentSharing? = MomentSharing.ONLY_ME,
    choice: SharingChoiceState = picks(),
    notice: ShareNotice? = null,
    typing: MomentField? = null,
    @StringRes fieldsErrorRes: Int? = null,
    @StringRes takeErrorRes: Int? = null,
    wayOut: KeptWayOut = KeptWayOut.FREE,
    @StringRes peopleErrorRes: Int? = null,
    player: VoicePlayerState = VoicePlayerState.Idle,
    hasStartedPebble: Boolean = false,
    question: ShowProposal? = null,
    hasQuestionProblem: Boolean = false,
    isSharing: Boolean = false,
) {
    val fields = KeptFields.of(detail)
    CompositionLocalProvider(LocalReferenceDataService provides detailPreviewRefs) {
        KeptContent(
            uiState =
                KeptUiState.Content(
                    detail = detail.withSharing(sharing),
                    keptAtOnce = keptAtOnce,
                    canRecord = true,
                    fields = fields,
                    fieldsErrorRes = fieldsErrorRes,
                    peopleErrorRes = peopleErrorRes,
                    arePeopleKnown = peopleErrorRes == null,
                    takeErrorRes = takeErrorRes,
                    choice =
                        choice.copy(
                            hasText = fields.name.isNotBlank() || fields.description.isNotBlank(),
                            hasPhoto = detail.snaps.isNotEmpty(),
                            hasVoice = detail.voice != null,
                        ),
                    notice = notice,
                    hasStartedPebble = hasStartedPebble,
                    question = question,
                    hasQuestionProblem = hasQuestionProblem,
                    isSharing = isSharing,
                ),
            keptAtOnce = keptAtOnce,
            actions = KeptActions(),
            wayOut = wayOut,
            isKeyboardUp = typing != null,
            ratio = if (detail.snaps.isEmpty()) null else PebbleCardFixtures.ROOFTOP_RATIO,
            soulsById = PebbleCardFixtures.soulsById,
            initialField = typing,
            voice = {
                val snapshot = voiceMachineAt(VoiceMachinePhase.RECORDED, canPlay = true).copy(canRecord = false, canRedo = false)
                MomentVoiceContent(isUnavailable = false) { modifier ->
                    VoiceMachine(snapshot = { snapshot }, onIntent = { false }, modifier = modifier, reduceMotion = false)
                }
            },
            voiceBand = { VoiceBand(it.durationMs, player, onPlay = {}, onStop = {}) },
        )
    }
}

/** Canvas A4: shared with Léa, and the three doors. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1000, locale = "fr")
@Preview(name = "fr night", showBackground = true, widthDp = 390, heightDp = 1000, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1500, locale = "fr", fontScale = 2f)
@Composable
fun Kept_Plain() {
    PebblesTheme { KeptPreview(photo, sharing = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea"))) }
}

/** Its pebble was begun: the door says so. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1000, locale = "fr")
@Composable
fun Kept_Started() {
    PebblesTheme { KeptPreview(photo, hasStartedPebble = true) }
}

/** Refused: the line names Léa and Tom, and so does nothing else on the page. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1000, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1500, locale = "fr", fontScale = 2f)
@Composable
fun Kept_Refused() {
    PebblesTheme { KeptPreview(photo, choice = picks("c-lea", "c-tom"), notice = ShareNotice.Refused) }
}

/** Refused, and there is nothing to show any more: the line says why Try again waits. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1000, locale = "fr")
@Composable
fun Kept_RefusedNothingToShow() {
    val choice = picks("c-lea").copy(photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(false)))
    PebblesTheme { KeptPreview(photo.copy(name = null), choice = choice, notice = ShareNotice.Refused) }
}

/** The answer was lost: no audience is named. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1000, locale = "fr")
@Preview(
    name = "fr fs2 night",
    showBackground = true,
    widthDp = 390,
    heightDp = 1500,
    locale = "fr",
    fontScale = 2f,
    uiMode = UI_MODE_NIGHT_YES,
)
@Composable
fun Kept_Unchecked() {
    PebblesTheme { KeptPreview(photo, sharing = null, choice = picks("c-lea").copy(isUnchecked = true), notice = ShareNotice.Unchecked) }
}

/** Canvas B3: a photo kept at once, ready to be shown to Léa and Tom. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Preview(name = "fr night", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1800, locale = "fr", fontScale = 2f)
@Composable
fun Kept_AtOncePhoto() {
    PebblesTheme { KeptPreview(photo, keptAtOnce = true, choice = picks("c-lea", "c-tom")) }
}

/** The whole of it, scrolled out: the doors under the fields. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1500, locale = "fr")
@Composable
fun Kept_AtOncePhotoWhole() {
    PebblesTheme { KeptPreview(photo, keptAtOnce = true, fieldsErrorRes = R.string.moment_save_error_generic) }
}

/** Canvas C3: a voice kept at once. Léa would see nothing. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1300, locale = "fr")
@Composable
fun Kept_AtOnceVoice() {
    PebblesTheme { KeptPreview(spoken, keptAtOnce = true, choice = picks("c-lea")) }
}

/** Canvas B3k: the words being written over the keyboard. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 508, locale = "fr")
@Composable
fun Kept_AtOnceTypingWords() {
    PebblesTheme { KeptPreview(photo, keptAtOnce = true, choice = picks("c-lea"), typing = MomentField.WORDS) }
}

/** Canvas C3k: the name being written, its last save refused. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 508, locale = "fr")
@Composable
fun Kept_AtOnceTypingName() {
    PebblesTheme {
        KeptPreview(
            spoken,
            keptAtOnce = true,
            choice = picks("c-lea"),
            typing = MomentField.NAME,
            fieldsErrorRes = R.string.moment_save_error_generic,
        )
    }
}

/** The voice plays while the words are written; at night and in a large text, one that cannot be heard. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 508, locale = "fr")
@Composable
fun Kept_AtOnceTypingOverAVoice() {
    PebblesTheme { KeptPreview(spoken, keptAtOnce = true, typing = MomentField.WORDS, player = VoicePlayerState.Playing) }
}

@PreviewTest
@Preview(
    name = "fr fs2 night",
    showBackground = true,
    widthDp = 390,
    heightDp = 800,
    locale = "fr",
    fontScale = 2f,
    uiMode = UI_MODE_NIGHT_YES,
)
@Composable
fun Kept_AtOnceTypingUnheard() {
    PebblesTheme { KeptPreview(spoken, keptAtOnce = true, typing = MomentField.NAME, player = VoicePlayerState.Unavailable) }
}

/** Both failures at once on a small phone, in a large text: the fields stay within reach. */
@PreviewTest
@Preview(name = "fr fs2", showBackground = true, widthDp = 360, heightDp = 640, locale = "fr", fontScale = 2f)
@Preview(name = "fr", showBackground = true, widthDp = 360, heightDp = 640, locale = "fr")
@Composable
fun Kept_AtOnceBothFailed() {
    PebblesTheme {
        KeptPreview(
            photo,
            keptAtOnce = true,
            choice = picks("c-lea"),
            fieldsErrorRes = R.string.moment_save_error_generic,
            takeErrorRes = R.string.voice_save_error_failed,
        )
    }
}

/** The second way out with a text that will not save. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 844, locale = "fr")
@Preview(
    name = "fr fs2 night",
    showBackground = true,
    widthDp = 390,
    heightDp = 844,
    locale = "fr",
    fontScale = 2f,
    uiMode = UI_MODE_NIGHT_YES,
)
@Composable
fun Kept_AsksToLeave() {
    PebblesTheme { KeptPreview(photo, keptAtOnce = true, fieldsErrorRes = R.string.moment_save_error_generic, wayOut = KeptWayOut.ASKS) }
}

/** Offline after a voice and the people both failed: the page stays, each line with its answer. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 900, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1800, locale = "fr", fontScale = 2f)
@Composable
fun Kept_VoiceAndPeopleFailed() {
    PebblesTheme {
        KeptPreview(
            photo,
            notice = ShareNotice.Unchecked,
            takeErrorRes = R.string.voice_save_error_failed,
            peopleErrorRes = R.string.souls_load_error,
        )
    }
}

/** Canvas page 7: "Show this moment to Tom too?", under who was there. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 390, heightDp = 1100, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Kept_ShowToAsked() {
    PebblesTheme { KeptPreview(withTom, sharing = seenByLea, question = showToTom) }
}

/** On its way: the question stays, with its spinner. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 390, heightDp = 1100, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Kept_ShowToSending() {
    PebblesTheme { KeptPreview(withTom, sharing = seenByLea, question = showToTom, isSharing = true) }
}

/** The connections could not be read: nothing was sent, and the question stays. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 390, heightDp = 1100, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Kept_ShowToProblem() {
    PebblesTheme { KeptPreview(withTom, sharing = seenByLea, question = showToTom, hasQuestionProblem = true) }
}

/** Refused: they are named, with the way to try again. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 390, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 390, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 390, heightDp = 1100, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Kept_ShowToRefused() {
    PebblesTheme { KeptPreview(withTom, sharing = seenByLea, notice = ShareNotice.NotAdded(AddedPerson("Sam", "c-tom", "Tom"))) }
}
