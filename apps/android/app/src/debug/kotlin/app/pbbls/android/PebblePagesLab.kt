package app.pbbls.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleEdit
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.features.path.EditPebbleActions
import app.pbbls.android.features.path.EditPebbleContent
import app.pbbls.android.features.path.EditPebbleUiState
import app.pbbls.android.features.path.flow.steps.RecordRicherStep
import app.pbbls.android.features.path.sentence.SentenceModel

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

    override suspend fun loadIfMissing() = Unit

    override suspend fun refreshSouls() = true

    override suspend fun refreshCollections() = true

    override suspend fun refreshDomains() = true

    override suspend fun createSoul(name: String) = null
}

/**
 * The fixtures' emotions behind the app's own service, which only a server can fill: its private setters are called
 * instead, on an instance that is not the app's. Nothing is read.
 */
internal fun labPalettes(supabase: SupabaseService): EmotionPaletteService =
    EmotionPaletteService(supabase).also { service ->
        val type = EmotionPaletteService::class.java
        type
            .getDeclaredMethod(
                "setByEmotionId",
                Map::class.java,
            ).apply { isAccessible = true }
            .invoke(service, SpineFixtureWeek.emotionsById)
        type.getDeclaredMethod("setHasLoaded", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(service, true)
    }

/** Edit pebble over the fixtures: its stone follows the sentence. Nothing is saved, and nothing asks. */
@Composable
internal fun EditLab(modifier: Modifier = Modifier) =
    Picked(modifier) { detail ->
        val pebble = requireNotNull(detail.pebble)
        val stored = remember(detail) { PebbleEdit.from(pebble) }
        val model = remember(detail) { SentenceModel(haptic = {}).apply { restore(stored.sentence) } }
        val sentence by model.state.collectAsState()
        var openedAt by remember(detail) { mutableStateOf<SentenceQuestion?>(null) }
        val state =
            EditPebbleUiState.Content(
                sentence = sentence,
                collectionIds = stored.collectionIds,
                possible = listOf(stored),
                glyph = pebble.glyph,
                pebbleId = pebble.id,
                momentName = detail.name,
                peopleIds = detail.people.map { it.id },
                isSentenceOpen = openedAt != null,
                openedAt = openedAt ?: sentence.question,
            )
        val ids = sentence.draft.emotionIds
        CompositionLocalProvider(LocalReferenceDataService provides LabReferenceData) {
            EditPebbleContent(
                uiState = state,
                model = model,
                families = familiesOf(ids.getOrNull(0), ids.getOrNull(1), SpineFixtureWeek.emotionsById),
                actions =
                    EditPebbleActions(
                        onOpen = {
                            model.openAt(it)
                            openedAt = it
                        },
                        onBack = { if (!model.back(first = state.openedAt)) openedAt = null },
                        onClose = { openedAt = null },
                        onSave = { openedAt = null },
                    ),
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
