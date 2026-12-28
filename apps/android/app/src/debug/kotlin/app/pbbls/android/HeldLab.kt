package app.pbbls.android

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.features.path.PebbleDetailContent
import app.pbbls.android.features.path.PebbleDetailUiState
import app.pbbls.android.features.path.card.MarkPrintState
import kotlinx.coroutines.delay

/**
 * The opened page ("the held card") for the fixture week's moments, one model at a time: the lab's Held tab. The page is the
 * real [PebbleDetailContent], with no service behind it: the photos are beds (no snap cache), the ratios primed. The seeded
 * placeholder is the second row: the page while its moment loads, with the Path's pressed moment drawn. "complete" shows
 * the chosen moment bare: "Make it a pebble" then prints its mark onto it, as the page does after the flow.
 */
@Composable
internal fun HeldLab(modifier: Modifier = Modifier) {
    var pick by rememberSaveable { mutableStateOf(HELD.first().name) }
    var loading by rememberSaveable { mutableStateOf(false) }
    var completes by rememberSaveable { mutableStateOf(false) }
    var completed by remember(pick, completes) { mutableStateOf(false) }
    var print by remember(pick, completes) { mutableStateOf<MarkPrintState?>(null) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(print) {
        print?.play(reduceMotion)
        print = null
    }
    val chosen = HELD.first { it.name == pick }
    Column(modifier) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(selected = completes, onClick = { completes = !completes }, label = { Text("complete") })
            HELD.forEach { held ->
                FilterChip(selected = held.name == pick, onClick = { pick = held.name }, label = { Text(held.name) })
            }
            FilterChip(selected = loading, onClick = { loading = !loading }, label = { Text("loading") })
        }
        val moment = chosen.moment
        val detail = if (completes && !completed) chosen.detail.copy(pebble = null) else chosen.detail
        PebbleDetailContent(
            uiState = if (loading) PebbleDetailUiState.Loading else PebbleDetailUiState.Content(detail, completing = print != null),
            print = print,
            onComplete = {
                completed = true
                print = MarkPrintState()
            },
            palette = SpineFixtureWeek.palettes(moment),
            families = SpineFixtureWeek.stoneFamilies(moment),
            onEditMoment = {},
            onEditPebble = {},
            onDelete = {},
            onRetry = {},
            ratio = moment.firstSnapPath?.let(SpineFixtureWeek.ratios::get),
            soulsById = SpineFixtureWeek.soulsById,
            domains = emptyList(),
            showBack = true,
            onBack = {},
            zone = SpineFixtureWeek.zone,
            flightMomentId = if (loading) moment.id else null,
            seed = if (loading) moment else null,
            seedPalette = SpineFixtureWeek.palettes(moment),
            seedFamilies = SpineFixtureWeek.stoneFamilies(moment),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private class Held(
    val name: String,
    val moment: PathMoment,
    words: String? = HELD_WORDS,
    voice: Boolean = false,
) {
    val detail: MomentDetail = moment.toDetail(words, voice)
}

internal const val HELD_WORDS = "Elio wobbled it all through dinner, then it came out in the apple. We kept the tooth in a matchbox."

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
        Held("tall instant", fixture(9, "instant")),
        Held("proposal", fixture(9, null)),
    )

internal fun PathMoment.toDetail(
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
                    secondaryEmotion = it.secondaryEmotion,
                    glyph = it.glyph,
                    souls = it.souls.map { soul -> SoulRef(soul.id, soul.name) },
                    skin = it.skin,
                )
            },
        voice = if (voice) VoiceNote(id = "voice-lab", storagePath = "fixture/voice-lab.m4a", durationMs = 42_000) else null,
    )

/** Opening moments from the objects week, the page loading after [delays]: for filming the flight and the load landing in it. */
@Composable
internal fun FlyLab(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var delayMs by rememberSaveable { mutableLongStateOf(0L) }
    // The card the load brings back: as stored, or changed on another device (a voice moment's cassette comes back a telegram).
    var loadsAsTelegram by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(0L, 250L, 500L, 800L, 1500L).forEach { ms ->
                FilterChip(selected = delayMs == ms, onClick = { delayMs = ms }, label = { Text("load ${ms}ms") })
            }
            FilterChip(selected = loadsAsTelegram, onClick = { loadsAsTelegram = !loadsAsTelegram }, label = { Text("loads as telegram") })
        }
        // The week keeps its scroll while a moment is open, as a NavDisplay entry does: without it the close has no slot to fly to.
        val saved = rememberSaveableStateHolder()
        SharedTransitionLayout(Modifier.weight(1f)) {
            AnimatedContent(targetState = open, label = "fly") { id ->
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this@SharedTransitionLayout,
                    LocalNavAnimatedContentScope provides this,
                ) {
                    if (id == null) {
                        saved.SaveableStateProvider("week") {
                            val openMoment = { moment: PathMoment -> open = moment.id }
                            SpineLabWeek(Modifier.fillMaxSize(), entry = SpineFixtureObjects.entry, onOpen = openMoment)
                        }
                    } else {
                        val moment = SpineFixtureObjects.entry.moments.first { it.id == id }
                        val detail =
                            remember(id, loadsAsTelegram) {
                                // A bare moment keeps its own words (or none): the loaded page is the one its Path row promised.
                                val words = if (moment.pebble == null) moment.excerpt else HELD_WORDS
                                moment.toDetail(words, voice = moment.hasVoice).let { shown ->
                                    if (loadsAsTelegram) shown.copy(pebble = shown.pebble?.copy(skin = "telegram")) else shown
                                }
                            }
                        var loaded by remember(id) { mutableStateOf(false) }
                        LaunchedEffect(id, delayMs) {
                            delay(delayMs)
                            loaded = true
                        }
                        PebbleDetailContent(
                            uiState = if (loaded) PebbleDetailUiState.Content(detail) else PebbleDetailUiState.Loading,
                            palette = SpineFixtureWeek.palettes(moment).takeIf { loaded },
                            families = SpineFixtureWeek.stoneFamilies(moment).takeIf { loaded },
                            onEditMoment = {},
                            onEditPebble = {},
                            onDelete = {},
                            onRetry = {},
                            ratio = moment.firstSnapPath?.let(SpineFixtureWeek.ratios::get),
                            soulsById = SpineFixtureWeek.soulsById,
                            domains = emptyList(),
                            showBack = true,
                            onBack = { open = null },
                            zone = SpineFixtureWeek.zone,
                            flightMomentId = id,
                            seed = moment,
                            seedPalette = SpineFixtureWeek.palettes(moment),
                            seedFamilies = SpineFixtureWeek.stoneFamilies(moment),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}
