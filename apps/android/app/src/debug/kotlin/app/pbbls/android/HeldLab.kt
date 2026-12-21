package app.pbbls.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.PebbleDetailContent
import app.pbbls.android.features.path.PebbleDetailUiState

/**
 * The opened page ("the held card") for the fixture week's moments, one model at a time: the lab's Held tab. The page is the
 * real [PebbleDetailContent], with no service behind it: the photos are beds (no snap cache), the ratios primed. The seeded
 * placeholder is the second row: the page while its moment loads, with the Path's pressed moment drawn.
 */
@Composable
internal fun HeldLab(modifier: Modifier = Modifier) {
    var pick by rememberSaveable { mutableStateOf(HELD.first().name) }
    var loading by rememberSaveable { mutableStateOf(false) }
    val chosen = HELD.first { it.name == pick }
    Column(modifier) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HELD.forEach { held ->
                FilterChip(selected = held.name == pick, onClick = { pick = held.name }, label = { Text(held.name) })
            }
            FilterChip(selected = loading, onClick = { loading = !loading }, label = { Text("loading") })
        }
        val moment = chosen.moment
        PebbleDetailContent(
            uiState = if (loading) PebbleDetailUiState.Loading else PebbleDetailUiState.Content(chosen.detail),
            palette = SpineFixtureWeek.palettes(moment),
            onEditMoment = {},
            onEditPebble = {},
            onDelete = {},
            onShare = null,
            onRetry = {},
            photo = null,
            ratio = moment.firstSnapPath?.let(SpineFixtureWeek.ratios::get),
            soulsById = SpineFixtureWeek.soulsById,
            domains = emptyList(),
            showBack = true,
            onBack = {},
            zone = SpineFixtureWeek.zone,
            flightMomentId = if (loading) moment.id else null,
            seed = if (loading) moment else null,
            seedPalette = SpineFixtureWeek.palettes(moment),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private class Held(
    val name: String,
    val moment: PathMoment,
    words: String? = WORDS,
    voice: Boolean = false,
) {
    val detail: MomentDetail = moment.toDetail(words, voice)
}

private const val WORDS = "Elio wobbled it all through dinner, then it came out in the apple. We kept the tooth in a matchbox."

private fun fixture(
    n: Int,
    skin: String?,
    configure: PathMoment.() -> PathMoment = { this },
): PathMoment {
    val moment = SpineFixtureObjects.entry.moments.first { it.id == "spine-fixture-" + n.toString().padStart(2, '0') }
    return moment.copy(pebble = moment.pebble?.copy(skin = skin)).configure()
}

private val HELD =
    listOf(
        Held("classic", fixture(7, "classic")),
        Held("tag", fixture(6, "tag")),
        Held("tag, no photo", fixture(2, "tag")),
        Held("telegram", fixture(2, "telegram")),
        Held("cassette", fixture(10, "cassette"), voice = true),
        Held("old print", fixture(4, "old-print")),
        Held("instant", fixture(1, "instant")),
        Held("proposal", fixture(9, null)),
    )

private fun PathMoment.toDetail(
    words: String?,
    voice: Boolean,
): MomentDetail =
    MomentDetail(
        id = id,
        name = name,
        description = words,
        happenedAt = happenedAt,
        createdAt = createdAt,
        snaps = firstSnapPath?.let { listOf(MomentSnap("snap-$id", it, 0)) } ?: emptyList(),
        pebble =
            pebble?.let {
                MomentPebble(
                    id = it.id,
                    intensity = it.intensity,
                    positiveness = it.positiveness,
                    visibility = Visibility.PRIVATE,
                    emotion = requireNotNull(it.emotion),
                    glyph = it.glyph,
                    souls = it.souls.map { soul -> SoulRef(soul.id, soul.name) },
                    skin = it.skin,
                )
            },
        voice = if (voice) VoiceNote(id = "voice-lab", storagePath = "fixture/voice-lab.m4a", durationMs = 42_000) else null,
    )
