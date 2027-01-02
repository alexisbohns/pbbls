package app.pbbls.android

import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.wrap.CoverDay
import app.pbbls.android.core.model.wrap.CoverPebble
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.month.cover.CoverBand
import app.pbbls.android.features.path.wrap.month.cover.CoverLayout
import app.pbbls.android.features.path.wrap.month.cover.CoverStone
import app.pbbls.android.features.path.wrap.month.cover.MonthCoverCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.time.DayOfWeek
import java.time.OffsetDateTime
import java.time.YearMonth
import java.util.Locale

/** The room round the card in a saved screenshot: the band runs past the card, and the paper has a shadow. */
private val AROUND = 16.dp

/** One month's cover, on a card of one size. */
internal data class CoverState(
    val people: Int = 3,
    val pebbles: Int = 24,
    val width: Int = 369,
    val height: Int = 640,
    val textScale: Float = 1f,
    val french: Boolean = false,
    val paper: ClothPaper = ClothPaper.DAY,
) {
    val night: Boolean get() = paper == ClothPaper.NIGHT || paper == ClothPaper.WALLPAPER_NIGHT

    val wallpaper: Boolean get() = paper == ClothPaper.WALLPAPER_DAY || paper == ClothPaper.WALLPAPER_NIGHT

    /** Also the screenshot's file name. */
    val name: String
        get() =
            "people$people-pebbles$pebbles-${width}x$height-text${(textScale * 10).toInt()}" +
                (if (french) "-fr" else "") + "-" + paper.name.lowercase().replace('_', '-')
}

private val BASES: List<CoverState> =
    listOf(0, 1, 2, 3, 9).map { CoverState(people = it) } +
        listOf(1, 60).map { CoverState(pebbles = it) } +
        listOf(
            CoverState(width = 351, height = 440),
            CoverState(width = 416, height = 740),
            CoverState(textScale = 1.5f),
            CoverState(width = 351, height = 440, textScale = 2f, people = 9),
            CoverState(french = true),
        )

internal val COVER_STATES: List<CoverState> =
    BASES.flatMap { listOf(it, it.copy(paper = ClothPaper.NIGHT)) } +
        listOf(CoverState(paper = ClothPaper.WALLPAPER_DAY), CoverState(paper = ClothPaper.WALLPAPER_NIGHT))

/** The lab's drawing names, the people of a band, some with a longer name than the package gives them. */
private val PEOPLE =
    listOf(
        "Mara" to "mara",
        "Élio" to "elio",
        "Jules" to "jules",
        "Marguerite" to "bea",
        "Bruno" to "bruno",
        "Jean-Baptiste" to "hugo",
        "Dora" to "dora",
        "Inès" to "ines",
        "Toi" to "toi",
    )

private val FAMILIES = listOf("joy", "peace", "pride", "anger", "sadness", "fear", "shame")

/** A made-up October: nothing here is anybody's. */
internal class CoverMonth(
    private val set: ClothLabSet,
    state: CoverState,
) {
    private val moments: Map<String, Pair<PathMoment, String>> =
        List(state.pebbles) { i ->
            val id = "00000000-0000-4000-8000-%012d".format(i + 1)
            val glyph = set.drawing(PEOPLE[i % PEOPLE.size].second).map { GlyphStroke(it.d, it.width) }
            val pebble =
                PathPebble(
                    id = id,
                    intensity = intensity(i),
                    positiveness = i % 3 - 1,
                    glyph = PebbleGlyph(id = "g$i", strokes = glyph, viewBox = "0 0 200 200"),
                )
            id to
                (
                    PathMoment(id = id, happenedAt = OffsetDateTime.MIN, createdAt = OffsetDateTime.MIN, pebble = pebble) to
                        FAMILIES[i % FAMILIES.size]
                )
        }.toMap()

    private val souls: Map<String, SoulWithGlyph> =
        PEOPLE.take(state.people).associate { (name, drawing) ->
            val glyph = Glyph(drawing, strokes = set.drawing(drawing).map { GlyphStroke(it.d, it.width) }, viewBox = "0 0 200 200")
            drawing to SoulWithGlyph(drawing, name, drawing, glyph)
        }

    val wrap: MonthWrap =
        MonthWrap(
            month = YearMonth.of(2026, 10),
            daysInMonth = 31,
            firstWeekday = DayOfWeek.THURSDAY,
            pebbles = state.pebbles,
            people = state.people,
            sections = emptyList(),
            cover =
                MonthCover(
                    // Spread over the month, in order: several share a day when there are more than it has.
                    moments.keys
                        .withIndex()
                        .groupBy { (i, _) -> i * 31 / state.pebbles }
                        .map { (day, list) ->
                            CoverDay(
                                day,
                                list.map { (i, id) ->
                                    CoverPebble(id, null, intensity(i), ValencePolarity.entries[i % 3])
                                },
                            )
                        },
                    souls.keys.toList(),
                    souls.keys.toList(),
                    emptyList(),
                    emptyList(),
                ),
            weeks = null,
            milestones = null,
            persons = null,
            previousMonth = null,
            gem = null,
            fineEmotions = null,
            domains = null,
            tone = null,
            hours = null,
        )

    val lookups =
        WrapLookups(
            moment = { moments[it]?.first },
            soul = { souls[it] },
            family = { null },
            domain = { null },
            paletteFor = { null },
            familiesFor = { moment -> moments[moment.id]?.let { listOf(it.second) } },
        )

    private fun intensity(index: Int) = (index * 7 % 5).coerceAtMost(2) % 3 + 1
}

/** Waits until every picture of [state]'s card is drawn, or cannot be, and has faded in. */
private suspend fun drawn(
    state: CoverState,
    month: CoverMonth,
    cloth: ClothPicturing,
    stones: StonePicturing,
    density: Density,
) {
    val cover = checkNotNull(month.wrap.cover)
    val textScale =
        with(density) {
            CoverBand.NAME_SIZE.sp
                .toDp()
                .value / CoverBand.NAME_SIZE
        }
    // The card as it is laid out: whole pixels, and so not quite the size asked for. The pictures are asked for by it.
    val width =
        with(density) {
            state.width.dp
                .roundToPx()
                .toDp()
                .value
                .toDouble()
        }
    val height =
        with(density) {
            state.height.dp
                .roundToPx()
                .toDp()
                .value
                .toDouble()
        }
    val band = CoverBand.of(cover, month.lookups, width, textScale, cloth.names)
    val layout = CoverLayout.fitting(width, height, band?.piece?.height)
    val pebbles = CoverStone.pebbles(cover)
    val seats = cloth.seats(pebbles)
    val pieces = listOfNotNull(ClothSand(layout.side.toDouble(), pebbles), band?.piece)
    val cloths = pieces.map { ClothJob(it, density.density, state.night) }
    val jobs = CoverStone.jobs(CoverStone.of(cover, seats, month.lookups, layout.side.toDouble()), density.density, state.night)
    // Not drawn in time, nothing is taken, and the run says which state it waited on.
    withTimeout(60_000) {
        while (cloths.any { cloth.peek(it) is ClothPicture.Waiting } || jobs.any { stones.peek(it) is StonePicture.Waiting }) {
            delay(100)
        }
    }
    delay(1200)
}

/**
 * The cloth lab's cover page (#2012): the month's cover on made-up months, by [state], with the text size, the language
 * and the paper each asks for, whatever the phone is set to. [onShot], when given, takes the card once it is drawn.
 */
@Composable
internal fun CoverLab(
    set: ClothLabSet,
    state: CoverState,
    cloth: ClothPicturing,
    stones: StonePicturing,
    onChoose: (CoverState) -> Unit,
    onShot: (suspend (ImageBitmap) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            COVER_STATES.forEach {
                FilterChip(selected = it == state, onClick = { onChoose(it) }, label = { Text(it.name) })
            }
        }
        Box(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
            key(state) { Card(set, state, cloth, stones, onShot) }
        }
    }
}

// A debug lab, never in a bundle: its French comes from the APK's own resources.
@SuppressLint("AppBundleLocaleChanges")
@Composable
private fun Card(
    set: ClothLabSet,
    state: CoverState,
    cloth: ClothPicturing,
    stones: StonePicturing,
    onShot: (suspend (ImageBitmap) -> Unit)?,
) {
    val month = remember { CoverMonth(set, state) }
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val density = Density(LocalDensity.current.density, state.textScale)
    val configuration =
        Configuration(LocalConfiguration.current).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (state.night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            setLocale(if (state.french) Locale.FRANCE else Locale.US)
        }
    val resources = remember(state) { context.createConfigurationContext(configuration).resources }

    if (onShot != null) {
        LaunchedEffect(Unit) {
            drawn(state, month, cloth, stones, density)
            onShot(layer.toImageBitmap())
        }
    }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalConfiguration provides configuration,
        LocalResources provides resources,
        LocalClothPictures provides cloth,
        LocalStonePictures provides stones,
    ) {
        PebblesTheme(dynamicColor = state.wallpaper) {
            Box(
                Modifier
                    .requiredSize(state.width.dp + AROUND * 2, state.height.dp + AROUND * 2)
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }.background(PebblesTheme.spine.colors.ground),
                contentAlignment = Alignment.Center,
            ) {
                MonthCoverCard(month.wrap, month.lookups, Modifier.requiredSize(state.width.dp, state.height.dp))
            }
        }
    }
}
