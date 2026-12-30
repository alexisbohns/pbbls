package app.pbbls.android

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.stones.GoldenStones
import app.pbbls.android.core.data.stones.BirthSession
import app.pbbls.android.core.data.stones.GlStoneStudios
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.stones.stoneInputs
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyLayout
import app.pbbls.android.features.path.complete.ceremony.rememberStoneCeremonyVibrator
import app.pbbls.android.features.path.flow.steps.RecordRicherStep
import dagger.hilt.android.AndroidEntryPoint
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

private const val TAG = "ceremony-lab"

/** One of each pair of a stone and a birth comes first; the rest are signs, to feel the tool. */
private const val PAIRS = 23

/**
 * « Cérémonies » (#1692): every birth in the end step it belongs to, with no account and no network. A row plays one, a new
 * pebble each time, so that it is drawn as a first time; back, or its last Continue, returns to the list. `am start -n
 * <app>/app.pbbls.android.CeremonyLabActivity --ei birth 3` opens one at once.
 *
 * Above the list, the two ways the hand may feel it: « Continu », the app's own, one wave of changing strength, and « Sec »,
 * the phone's ready-made blows (`--ez dry true`). To time a birth whose programs were never built, first forget this app's
 * files, the lab's alone: `adb shell pm clear app.pbbls.android.lab`.
 *
 * `--ef scale 0.5` draws the births that follow in fewer samples; the app's own is two thirds of the side.
 *
 * Two log lines each, tag `ceremony-lab`: how long the birth took to make ready, which the flow does ahead, then how long to
 * open, its images, their pace, the longest.
 */
@AndroidEntryPoint
class CeremonyLabActivity : ComponentActivity() {
    @Inject
    lateinit var pictures: StonePicturing

    @Inject
    internal lateinit var studios: GlStoneStudios

    private var open by mutableIntStateOf(NONE)
    private var played by mutableIntStateOf(0)
    private var isDry by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A phone that locks itself between two births spoils both.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val timed = TimedPictures(pictures)
        setContent {
            PebblesTheme {
                Surface(color = PebblesTheme.spine.colors.ground, modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalStonePictures provides timed) {
                        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                            val birth = GoldenStones.births.getOrNull(open)
                            if (birth == null) {
                                Births(isDry, onDry = { isDry = it }) { play(it) }
                            } else {
                                BackHandler { open = NONE }
                                key(played) { Ceremony(birth, isDry) { open = NONE } }
                            }
                        }
                    }
                }
            }
        }
        open(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent) {
        if (intent.hasExtra("dry")) isDry = intent.getBooleanExtra("dry", false)
        if (intent.hasExtra("scale")) studios.birthScale = intent.getFloatExtra("scale", studios.birthScale)
        if (intent.hasExtra("birth")) play(intent.getIntExtra("birth", 0))
    }

    private fun play(birth: Int) {
        played++
        open = birth
    }

    private companion object {
        const val NONE = -1
    }
}

private val GoldenStones.Birth.valence: Valence
    get() = Valence.entries.first { it.positiveness == input.positiveness && it.intensity == input.intensity }

@Composable
private fun Births(
    isDry: Boolean,
    onDry: (Boolean) -> Unit,
    onPlay: (Int) -> Unit,
) {
    LazyColumn {
        item {
            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !isDry, onClick = { onDry(false) }, label = { Text("Continu") })
                FilterChip(selected = isDry, onClick = { onDry(true) }, label = { Text("Sec") })
            }
        }
        itemsIndexed(GoldenStones.births) { index, birth ->
            val name = "${birth.expect.birth} · ${birth.expect.material}"
            ListItem(
                headlineContent = { Text(if (index < PAIRS) name else "$name · ${birth.input.sign}") },
                supportingContent = {
                    val seconds = "%.1f s".format(birth.expect.clock.ends)
                    Text("${birth.valence.name.lowercase().replace('_', ' ')} · ${birth.input.families.joinToString()} · $seconds")
                },
                modifier = Modifier.clickable { onPlay(index) },
            )
        }
    }
}

@Composable
private fun Ceremony(
    birth: GoldenStones.Birth,
    isDry: Boolean,
    onDone: () -> Unit,
) {
    val valence = birth.valence
    val pebbleId = remember { UUID.randomUUID().toString() }
    val strokes =
        birth.input
            .toStoneInputs(displayed = 1)
            .strokes
            .map { GlyphStroke(it.d, it.width) }
    val glyph = remember { PebbleGlyph(id = "lab", strokes = strokes, viewBox = "0 0 200 200").takeIf { strokes.isNotEmpty() } }
    val pictures = LocalStonePictures.current
    // The flow has this ready long before its end, while the last questions are answered.
    var isReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val asked = SystemClock.elapsedRealtime()
        val hero = StoneCeremonyLayout.heroSize(valence.sizeGroup).width
        pictures.prepareBirth(stoneInputs(valence, "", birth.input.families, null, hero))
        Log.i(TAG, "${birth.expect.birth} on ${birth.expect.material}: ready in ${SystemClock.elapsedRealtime() - asked} ms")
        isReady = true
    }
    if (!isReady) return
    RecordRicherStep(
        pebbleId = pebbleId,
        name = birth.expect.birth,
        nameLoaded = true,
        happenedAt = LocalDate.now(),
        glyph = glyph,
        karmaDelta = 4,
        valence = valence,
        families = birth.input.families,
        collections = emptyList(),
        collectionId = null,
        sharing = "Only me",
        hasWords = false,
        hasVoice = false,
        isEditing = false,
        editError = null,
        quiet = valence.quietSuccess,
        hapticsOn = { true },
        onEditCollection = {},
        onWhoCanSee = {},
        onAddWords = {},
        onDone = onDone,
        onOpenSupport = {},
        haptics = if (isDry) rememberCeremonyBlows() else rememberStoneCeremonyVibrator { true },
    )
}

/** The app's own pictures, whose births say how they went. */
private class TimedPictures(
    private val pictures: StonePicturing,
) : StonePicturing by pictures {
    override suspend fun openBirth(job: StonePictureJob): BirthSession? {
        val asked = SystemClock.elapsedRealtime()
        val session = pictures.openBirth(job) ?: return null.also { Log.w(TAG, "no birth") }
        return Timed(session, SystemClock.elapsedRealtime() - asked)
    }

    private class Timed(
        private val session: BirthSession,
        private val opened: Long,
    ) : BirthSession by session {
        private val spent = mutableListOf<Long>()
        private var from = 0L

        override suspend fun draw(seconds: Double): ImageBitmap {
            val began = SystemClock.elapsedRealtime()
            return session.draw(seconds).also {
                val now = SystemClock.elapsedRealtime()
                // The first is drawn ahead, while the ceremony waits.
                if (spent.size == 1) from = began
                spent += now - began
            }
        }

        override fun close() {
            session.close()
            val pace = (spent.size - 1) * 1000.0 / (SystemClock.elapsedRealtime() - from)
            val sorted = spent.drop(1).sorted()
            Log.i(
                TAG,
                "${session.film.birth.id}: opened in $opened ms, first image ${spent.firstOrNull()} ms, " +
                    "${spent.size} images, %.0f a second, ".format(pace) +
                    "median ${sorted.getOrNull(sorted.size / 2)} ms, longest ${sorted.lastOrNull()} ms",
            )
        }
    }
}
