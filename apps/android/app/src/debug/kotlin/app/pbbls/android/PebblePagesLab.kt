package app.pbbls.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.features.path.EditPebbleContent
import app.pbbls.android.features.path.EditPebbleUiState
import app.pbbls.android.features.path.flow.steps.RecordRicherStep

/** A small, a medium and a large stone of the fixture week; the large one has two emotions. */
private val PICKS = listOf("spine-fixture-05", "spine-fixture-02", "spine-fixture-04")

@Composable
private fun Picked(
    modifier: Modifier,
    content: @Composable (MomentDetail) -> Unit,
) {
    var pick by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("small", "medium", "large").forEachIndexed { index, name ->
                FilterChip(selected = pick == index, onClick = { pick = index }, label = { Text(name) })
            }
        }
        content(
            SpineFixtureWeek.entry.moments
                .first { it.id == PICKS[pick] }
                .toDetail(HELD_WORDS, voice = false),
        )
    }
}

/** The fixtures' people and domains, for the form's pickers. No network. */
private object LabReferenceData : ReferenceDataServicing {
    override val domains = SpineFixtureWeek.domainsById.values.toList()
    override val souls = SpineFixtureWeek.soulsById.values.toList()
    override val collections = emptyList<PebbleCollection>()
    override val hasLoaded = true
    override val loadFailed = false

    override suspend fun load() = Unit

    override suspend fun refreshSouls() = true

    override suspend fun refreshCollections() = true

    override suspend fun refreshDomains() = true

    override suspend fun createSoul(name: String) = null
}

/** Edit pebble over the fixtures: its stone follows the draft. */
@Composable
internal fun EditLab(modifier: Modifier = Modifier) =
    Picked(modifier) { detail ->
        val pebble = requireNotNull(detail.pebble)
        var state by remember(detail) {
            mutableStateOf(
                EditPebbleUiState.Content(
                    draft = PebbleDraft.from(detail),
                    glyph = pebble.glyph,
                    pebbleId = pebble.id,
                    storedSecondEmotionId = pebble.secondaryEmotion?.id,
                ),
            )
        }
        CompositionLocalProvider(LocalReferenceDataService provides LabReferenceData) {
            EditPebbleContent(
                uiState = state,
                families = familiesOf(state.draft.emotionId, state.secondEmotionId, SpineFixtureWeek.emotionsById),
                selectedEmotion = state.draft.emotionId?.let(SpineFixtureWeek.emotionsById::get),
                onDraftChange = { state = state.copy(draft = it) },
                onCancel = {},
                onSave = {},
                onRetry = {},
                hapticsOn = { true },
            )
        }
    }

/** The success step over the fixtures. */
@Composable
internal fun SuccessLab(modifier: Modifier = Modifier) =
    Picked(modifier) { detail ->
        val pebble = requireNotNull(detail.pebble)
        key(pebble.id) {
            RecordRicherStep(
                pebbleId = pebble.id,
                name = detail.name,
                nameLoaded = true,
                happenedAt = detail.happenedAt.toLocalDate(),
                glyph = pebble.glyph,
                karmaDelta = 3,
                valence = pebble.valence,
                families = familiesOf(pebble.emotion.id, pebble.secondaryEmotion?.id, SpineFixtureWeek.emotionsById),
                collections = emptyList(),
                collectionId = null,
                sharing = null,
                hasWords = true,
                hasVoice = false,
                isEditing = false,
                editError = null,
                quiet = false,
                hapticsOn = { true },
                onEditCollection = {},
                onWhoCanSee = {},
                onAddWords = {},
                onDone = {},
                onOpenSupport = {},
            )
        }
    }
