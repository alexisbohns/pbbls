package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionPeer
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.MomentDeleteDialog
import app.pbbls.android.features.path.PebbleDetailContent
import app.pbbls.android.features.path.PebbleDetailUiState
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.ShowProposal
import app.pbbls.android.features.path.sharing.ShowToState
import app.pbbls.android.features.path.voice.MomentVoiceContent
import app.pbbls.android.features.path.voice.machine.VoiceMachine
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import com.android.tools.screenshot.PreviewTest
import java.time.OffsetDateTime

/**
 * Previews for the moment detail page (#540, #1048, #1135): the real
 * [PebbleDetailContent] as a phone shows it, where a pebble is the held card and
 * a bare moment is its plain page, plus the print into a completed moment, the
 * open ⋮ menu and the R8 [MomentDeleteDialog] with and without a pebble. Light
 * and dark, driven with fixture [MomentDetail]s and a fixed souls cache so no
 * services are needed. The stateful `PebbleDetailScreen` (service-backed) is
 * deliberately not previewed.
 *
 * The strokes below are simple and in range (0..200), so each soul carves a
 * distinct mark.
 */
private val waveStrokes: List<GlyphStroke> =
    listOf(
        GlyphStroke(d = "M 20 120 Q 100 40 180 120", width = 6.0),
    )

private val crossStrokes: List<GlyphStroke> =
    listOf(
        GlyphStroke(d = "M 50 50 L 150 150", width = 6.0),
        GlyphStroke(d = "M 150 50 L 50 150", width = 6.0),
    )

private val peakStrokes: List<GlyphStroke> =
    listOf(
        GlyphStroke(d = "M 40 150 L 100 50 L 160 150", width = 6.0),
    )

private fun soulWithGlyph(
    name: String,
    strokes: List<GlyphStroke>,
): SoulWithGlyph =
    SoulWithGlyph(
        id = name,
        name = name,
        glyphId = "g-$name",
        glyph = Glyph(id = "g-$name", strokes = strokes, viewBox = "0 0 200 200"),
    )

/**
 * The souls cache the detail takes soul glyphs from (A-15): `v_moments_full`
 * projects souls as `{id, name}` only. Internal so the list-detail renders
 * provide the same cache.
 */
internal val detailPreviewRefs =
    PreviewReferenceData(
        souls =
            listOf(
                soulWithGlyph("Alex", waveStrokes),
                soulWithGlyph("Sam", crossStrokes),
                soulWithGlyph("Wave", waveStrokes),
                soulWithGlyph("Cross", crossStrokes),
                soulWithGlyph("Peak", peakStrokes),
            ),
    )

/** A photo-only capture without its pebble yet: no name, so the page's title reads "untitled" (A-8). */
private val untitledBareMoment: MomentDetail =
    MomentPreviewFixtures.momentDetail(
        name = null,
        description = "Saved from the bus stop, to finish later.",
        happenedAt = OffsetDateTime.parse("2026-07-08T14:23:00+00:00"),
        snaps = listOf(MomentSnap(id = "snap-bus-stop", storagePath = "fixture/snap-bus-stop")),
        pebble = null,
    )

/**
 * The detail page as a phone shows it (#1135): a page of its own, no longer a
 * sheet, with its back arrow, over the real [PebbleDetailContent]. A pebble is
 * the held card (F1 from [PebbleCardFixtures], its photo unsigned so the field
 * shows its tint); a bare moment is its object over the empty pebble block and the call.
 */
@Composable
private fun PagePreview(
    detail: MomentDetail = PebbleCardFixtures.f1,
    initialMenuOpen: Boolean = false,
    printProgress: Float? = null,
    voiceUnavailable: Boolean = false,
    hasDraft: Boolean = false,
    isAudienceUnsure: Boolean = false,
    showTo: ShowToState = ShowToState(),
) {
    val print = remember(printProgress) { printProgress?.let { MarkPrintState(frozenAt = it) } }
    CompositionLocalProvider(LocalReferenceDataService provides detailPreviewRefs) {
        PebbleDetailContent(
            uiState =
                PebbleDetailUiState.Content(
                    detail,
                    completing = print != null,
                    hasDraft = hasDraft,
                    isAudienceUnsure = isAudienceUnsure,
                ),
            palette =
                detail.pebble
                    ?.emotion
                    ?.id
                    ?.let(PebbleCardFixtures.palettes::get),
            families = listOf("joy"),
            onEditMoment = {},
            onEditPebble = {},
            onDelete = {},
            onRetry = {},
            onWhoWasThere = {},
            showTo = showTo,
            ratio = if (detail.snaps.isEmpty()) null else PebbleCardFixtures.ROOFTOP_RATIO,
            soulsById = PebbleCardFixtures.soulsById,
            domains = PebbleCardFixtures.domains,
            connections = listOf(Connection("c-lea", "2026-10-01T00:00:00Z", ConnectionPeer(displayName = "Léa"))),
            showBack = true,
            onBack = {},
            initialMenuOpen = initialMenuOpen,
            zone = PebbleCardFixtures.zone,
            print = print,
            // The page's machine as a listening-only one reads: stopped at its start, over a stored voice.
            voice = {
                val phase = if (voiceUnavailable) VoiceMachinePhase.UNAVAILABLE else VoiceMachinePhase.RECORDED
                val snapshot = voiceMachineAt(phase, canPlay = true).copy(canRecord = false, canRedo = false)
                MomentVoiceContent(isUnavailable = voiceUnavailable) { modifier ->
                    // Reduced motion, which every preview reports, would leave the reels at 0 degrees.
                    VoiceMachine(snapshot = { snapshot }, onIntent = { false }, modifier = modifier, reduceMotion = false)
                }
            },
        )
    }
}

private val voiceNote = VoiceNote(id = "voice-1", storagePath = "fixture/voice-1/voice.m4a", durationMs = 42_000)

/** F4 come back from Complete with F1's pebble: the moment of the print frames below. */
private val f4Completed = PebbleCardFixtures.f4.copy(pebble = PebbleCardFixtures.f1.pebble)

/** The print (iOS `MarkPrint`), half way through the swap: the bare object giving way to the pebble's, its mark absent. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun PebbleDetail_MarkPrintSwap() {
    PebblesTheme { PagePreview(detail = f4Completed, printProgress = 0.15f) }
}

/** At the press: the mark pressed into the object, the bare blocks just starting to leave. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun PebbleDetail_MarkPrintPress() {
    PebblesTheme { PagePreview(detail = f4Completed, printProgress = 0.6f) }
}

/** A print at its end, which draws as the pebble's page at rest; at night. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_MarkPrintLanded() {
    PebblesTheme { PagePreview(detail = f4Completed, printProgress = 1f) }
}

/** A pebble opens as the card (#1135). */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun PebbleDetailCardLight() {
    PebblesTheme { PagePreview() }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailCardDark() {
    PebblesTheme { PagePreview() }
}

/** F1 held as a tag: the object itself, bare. */
private val f1Tag: MomentDetail = PebbleCardFixtures.f1.copy(pebble = PebbleCardFixtures.f1.pebble?.copy(skin = "tag"))

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun PebbleDetailTagLight() {
    PebblesTheme { PagePreview(detail = f1Tag) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailTagDark() {
    PebblesTheme { PagePreview(detail = f1Tag) }
}

/** F4, a bare moment, as the page shows it: no card, the place its card will print into, and "Make it a pebble" (A-8). */
@PreviewTest
@Preview(showBackground = true)
@PreviewFrench
@Composable
fun PebbleDetail_BareMoment() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_BareMomentDark() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4) }
}

/** A photo-only capture: its object an "untitled" print of the photo (unsigned here). */
@PreviewTest
@Preview(showBackground = true)
@Composable
fun PebbleDetail_BareMomentUntitled() {
    PebblesTheme { PagePreview(detail = untitledBareMoment) }
}

/** The ⋮ menu (R7) over the card: Edit moment, Edit pebble because this moment has one, a divider, and Delete. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@PreviewFrench
@Composable
fun PebbleDetail_MenuOpenWithDelete() {
    PebblesTheme { PagePreview(initialMenuOpen = true) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_MenuOpenWithDeleteDark() {
    PebblesTheme { PagePreview(initialMenuOpen = true) }
}

/** R8 with your pebble: keep the moment, or delete it too. */
@PreviewTest
@Preview(showBackground = true)
@PreviewFrench
@Composable
fun MomentDeleteDialog_WithPebble() {
    PebblesTheme { MomentDeleteDialog(hasPebble = true, onConfirm = {}, onDismiss = {}) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun MomentDeleteDialog_WithPebbleDark() {
    PebblesTheme { MomentDeleteDialog(hasPebble = true, onConfirm = {}, onDismiss = {}) }
}

/** R8 for a bare moment: one destructive action. */
@PreviewTest
@Preview(showBackground = true)
@PreviewFrench
@Composable
fun MomentDeleteDialog_BareMoment() {
    PebblesTheme { MomentDeleteDialog(hasPebble = false, onConfirm = {}, onDismiss = {}) }
}

// ---- A moment's voice on its page (#1729) ----

/** A moment with only a voice: no name, no photo, no pebble. The machine sits under the heading (iOS `bare-voice-only`). */
@PreviewTest
@Preview(showBackground = true, widthDp = 393, heightDp = 760)
@Preview(showBackground = true, widthDp = 393, heightDp = 760, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_BareVoiceOnly() {
    PebblesTheme {
        PagePreview(detail = untitledBareMoment.copy(description = null, snaps = emptyList(), voice = voiceNote))
    }
}

/** A voice that cannot be fetched: the machine stays, the line says so, the rest of the page works (iOS `bare-voice-unavailable`). */
@PreviewTest
@Preview(showBackground = true, widthDp = 393, heightDp = 760)
@Composable
fun PebbleDetail_BareVoiceUnavailable() {
    PebblesTheme {
        PagePreview(
            detail = untitledBareMoment.copy(description = null, snaps = emptyList(), voice = voiceNote),
            voiceUnavailable = true,
        )
    }
}

/** Under the photo, before the words. */
@PreviewTest
@Preview(showBackground = true, widthDp = 393, heightDp = 1000)
@Preview(showBackground = true, widthDp = 393, heightDp = 1000, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_BarePhotoAndVoice() {
    PebblesTheme { PagePreview(detail = untitledBareMoment.copy(voice = voiceNote)) }
}

/** A pebble's page: the machine under the card, in the scrolling column. */
@PreviewTest
@Preview(showBackground = true, widthDp = 393, heightDp = 1200)
@Preview(showBackground = true, widthDp = 393, heightDp = 1200, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_CardWithVoice() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f1.copy(voice = voiceNote)) }
}

/** F1 with a voice and two collections: under the object the words, the machine, the collections, then the block. */
private fun pageWithBlocks(skin: String): MomentDetail =
    PebbleCardFixtures.f1.copy(
        description = "Nadia turned forty on the roof of her building. We lit matches and sang too fast.",
        voice = voiceNote,
        // Shared with Léa, its photo not: the row, and the lock on the object's corner.
        audience = MomentAudience.PEOPLE.wire,
        audienceConnectionIds = listOf("c-lea"),
        pebble =
            PebbleCardFixtures.f1.pebble?.copy(
                skin = skin,
                collections =
                    listOf(
                        PebbleCollection(id = "collection-birthdays", name = "Birthdays"),
                        PebbleCollection(id = "collection-rooftops", name = "Rooftop evenings"),
                    ),
            ),
    )

/** Tall, so the block under the rows is drawn too. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksTagLight() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("tag")) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailBlocksTagDark() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("tag")) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksClassicLight() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("classic")) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailBlocksClassicDark() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("classic")) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksTelegramLight() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("telegram")) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailBlocksTelegramDark() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("telegram")) }
}

/** The print in its middle, the blocks' swap: the bare ones leaving, the pebble's not yet in, then coming in. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksPrintOut() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("tag"), printProgress = 0.7f) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksPrintIn() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("tag"), printProgress = 0.92f) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksPrintClassic() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("classic"), printProgress = 0.92f) }
}

// ---- A bare moment's page ends on the empty block (#1814) ----

/** F4 with no words: the object, the five questions, "Make it a pebble" and "Add a few words". Tall, for the whole page. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1400, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1400, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailEmptyBlockNoWords() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4.copy(description = null)) }
}

/** Words and a voice over the empty block. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailEmptyBlockWordsAndVoice() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4.copy(voice = voiceNote)) }
}

/** A Complete draft waits: "You started this" over "Continue". */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1200, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1200, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailEmptyBlockDraft() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4, hasDraft = true) }
}

/** The print in the blocks' swap, first half: the empty box fading where it stood. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailEmptyBlockPrintMiddle() {
    PebblesTheme { PagePreview(detail = f4Completed, printProgress = 0.7f) }
}

/** Its second half: the empty box gone, the filled one coming in. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailEmptyBlockPrintIn() {
    PebblesTheme { PagePreview(detail = f4Completed, printProgress = 0.9f) }
}

/** The print at its end: the box filled, the emotion inked. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1300, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetailEmptyBlockPrintEnd() {
    PebblesTheme { PagePreview(detail = f4Completed, printProgress = 1f) }
}

// ---- The header's date (#1814) ----

/** A Wednesday in September, the longest of the French header dates. */
private val wednesday: MomentDetail =
    pageWithBlocks("classic").copy(happenedAt = OffsetDateTime.parse("2026-09-30T18:30:00+00:00"))

/** At the largest font the date takes two centred lines between back and the menu, and the bar grows with it. */
@PreviewTest
@Preview(name = "w412", showBackground = true, widthDp = 412, heightDp = 915, locale = "fr", fontScale = 2f)
@Preview(name = "w320", showBackground = true, widthDp = 320, heightDp = 700, locale = "fr", fontScale = 2f)
@Composable
fun PebbleDetailHeaderLargeFont() {
    PebblesTheme { PagePreview(detail = wednesday) }
}

/** Right to left: back trails and the menu leads. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 915, locale = "ar")
@Composable
fun PebbleDetailHeaderRightToLeft() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("tag")) }
}

/** The classic card with no photo: the slip stands in the field. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1500)
@Composable
fun PebbleDetailBlocksClassicNoPhoto() {
    PebblesTheme { PagePreview(detail = pageWithBlocks("classic").copy(snaps = emptyList())) }
}

/** A bare page at the largest font. */
@PreviewTest
@Preview(showBackground = true, widthDp = 320, heightDp = 1800, locale = "fr", fontScale = 2f)
@Composable
fun PebbleDetailBareLargeFont() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4) }
}

// ---- Who was there (#1871, #1915) ----

/** A shared moment with two people: the row under who can see it (canvas A8). */
private val momentWithPeople: MomentDetail =
    PebbleCardFixtures.f4.copy(
        description = null,
        audience = MomentAudience.PEOPLE.wire,
        audienceConnectionIds = listOf("c-lea"),
        souls = listOf(SoulRef("s-lea", "Léa"), SoulRef("s-tom", "Tom")),
    )

@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1000, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1000, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_WhoWasThere() {
    PebblesTheme { PagePreview(detail = momentWithPeople) }
}

/** Nobody can say who sees the moment: the row says so and offers to read it again. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1000, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 1200, locale = "fr", fontScale = 2f)
@Composable
fun PebbleDetail_AudienceUnsure() {
    PebblesTheme {
        PagePreview(
            detail = momentWithPeople.copy(audience = null, audienceConnectionIds = emptyList()),
            isAudienceUnsure = true,
        )
    }
}

/** Large text and many people: the names wrap in their row. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 1200, fontScale = 2f)
@Composable
fun PebbleDetail_WhoWasThereLargeText() {
    val people = listOf("Camille", "Inès", "Léa", "Mamie Jo", "Théo", "Tom").map { SoulRef("s-$it", it) }
    PebblesTheme { PagePreview(detail = momentWithPeople.copy(souls = people)) }
}

private val showToTom = ShowProposal("soul-tom", Connection("c-tom", "2026-10-02T00:00:00Z", ConnectionPeer(displayName = "Tom")))

/** "Show this moment to Tom too?" (F15), on a pebble. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 412, heightDp = 1500, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 412, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 412, heightDp = 1500, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_ShowToAsked() {
    PebblesTheme { PagePreview(showTo = ShowToState(sending = showToTom)) }
}

/** Refused, on a bare moment. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 412, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 412, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 412, heightDp = 1100, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_ShowToRefused() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4, showTo = ShowToState(owed = AddedPerson("soul-tom", "c-tom", "Tom"))) }
}

/** They are no longer a connection. */
@PreviewTest
@Preview(name = "fr", showBackground = true, widthDp = 412, heightDp = 1100, locale = "fr")
@Preview(name = "fr fs2", showBackground = true, widthDp = 412, heightDp = 1900, locale = "fr", fontScale = 2f)
@Preview(name = "night", showBackground = true, widthDp = 412, heightDp = 1100, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleDetail_ShowToGone() {
    PebblesTheme { PagePreview(detail = PebbleCardFixtures.f4, showTo = ShowToState(isSomeoneGone = true)) }
}
