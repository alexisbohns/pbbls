package app.pbbls.android.features.path.card.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.features.path.card.block.logic.PebbleBlockCell
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.card.block.logic.PebbleBlockWords
import app.pbbls.android.features.path.card.block.logic.SealNames
import kotlin.math.ceil
import kotlin.math.roundToInt

private val LABEL_TO_SEALS = 6.dp
private val SEALS_TO_NAMES = 3.dp
private val NAMES_GAP = 4.dp
private val LIST_GAP = 8.dp
private val LIST_HOLLOW_GAP = 6.dp

/** How far a word may shrink under its seal before the seals stand in a list, and beside one before it goes under. */
private const val ROW_SHRINK = 0.8f
private const val LIST_SHRINK = 0.6f

/** Room kept when a name is scaled down: text does not scale to the exact pixel. */
private const val FIT_MARGIN = 0.98f

/** One domain's name measured: its words, their widths in px, and the space between two. */
private class MeasuredName(
    val domain: DomainRef,
    val words: List<String>,
    val widths: List<Float>,
    val space: Float,
) {
    val widest: Float = widths.maxOrNull() ?: 0f

    /** The name broken between words to fit [room] px at [scale] of its size. */
    fun broken(
        room: Float,
        scale: Float,
    ): String =
        SealNames
            .lines(widths.map { it * scale }, space * scale, room)
            .joinToString("\n") { line -> line.joinToString(" ") { words[it] } }
}

private fun measure(
    measurer: TextMeasurer,
    domain: DomainRef,
    name: String,
): MeasuredName {
    fun width(text: String): Float =
        measurer
            .measure(text, SpineTypography.blockDomain, softWrap = false, maxLines = 1)
            .size.width
            .toFloat()
    val words = name.split(' ').filter { it.isNotEmpty() }
    // Measured between two letters: a lone space measures as nothing.
    return MeasuredName(domain, words, words.map(::width), width("n n") - width("nn"))
}

/** The widest a name's room lets it be set: its own size, or smaller until its widest word fits [room]. */
internal fun fit(
    room: Float,
    widest: Float,
): Float = if (widest <= room || widest == 0f) 1f else room * FIT_MARGIN / widest

/**
 * The block's domains cell: its label, then one round hollow per domain in a row of three thirds, a wax seal in each and
 * the domain's name centred under it. A name breaks only between its words; a word too wide for its room scales down to
 * 0.8, and the names share the cell's width ([SealNames]). From [PebbleBlockLayout.FIGURES_UNDER_AT_FONT_SCALE], or
 * when a word would not fit even so, the seals stand in a list, each name beside its seal (under it when it must), so
 * no word is ever cut or split.
 *
 * The empty block shows three blind hollows under its question, and so does a pebble whose domains have not arrived.
 * The names' area is at least a question's line tall, so the empty box stands as tall as the filled one.
 */
@Composable
internal fun DomainsCell(
    content: PebbleBlockContent,
    pulp: PulpPalette,
    references: List<Domain>,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val names =
        remember(content.domains, resources, locale, density) {
            content.domains.map { measure(measurer, it, PebbleBlockWords.domainName(it, resources, locale)) }
        }
    val widthPx = with(density) { width.roundToPx() }
    val rooms =
        remember(names, widthPx, density) {
            val gap = with(density) { NAMES_GAP.toPx() }
            SealNames.rooms(widthPx.toFloat(), PebbleBlockContent.MAX_DOMAINS, gap, names.map { it.widest })
        }
    val list =
        density.fontScale >= PebbleBlockLayout.FIGURES_UNDER_AT_FONT_SCALE ||
            names.indices.any { fit(rooms[it].width, names[it].widest) < ROW_SHRINK }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(LABEL_TO_SEALS)) {
        BlockCellText(PebbleBlockCell.DOMAINS, content, pulp.color(pulp.ink), pulp)
        if (list) {
            SealList(names, references, pulp, widthPx)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(SEALS_TO_NAMES)) {
                Row(Modifier.fillMaxWidth()) {
                    repeat(PebbleBlockContent.MAX_DOMAINS) { index ->
                        // A filled cell shows only its own seals; an empty slot keeps its third of the row.
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            val name = names.getOrNull(index)
                            if (name != null) {
                                key(name.domain.id) { SealHollow(name.domain, references, pulp) }
                            } else if (names.isEmpty()) {
                                SealHollow(null, references, pulp)
                            }
                        }
                    }
                }
                // The empty block asks above its hollows and prints no names' line.
                if (!content.isEmpty) NamesLine(names, rooms, widthPx, pulp)
            }
        }
    }
}

/** A round hollow, with [domain]'s wax seal resting in it. */
@Composable
private fun SealHollow(
    domain: DomainRef?,
    references: List<Domain>,
    pulp: PulpPalette,
) {
    val sidePx = with(LocalDensity.current) { PebbleBlockLayout.SEAL.roundToPx() }
    val reference = domain?.let { ref -> references.firstOrNull { it.id == ref.id } }
    val seal =
        remember(domain?.id, reference, sidePx) {
            domain?.let { WaxSealImages.image(it.id, reference?.strokes, reference?.viewBox, sidePx) }
        }
    Spacer(
        Modifier
            .size(PebbleBlockLayout.SEAL_HOLLOW)
            .pulpHollow(PulpShape.ROUND, pulp)
            .drawBehind {
                seal?.let { drawImage(it, topLeft = Offset((size.width - it.width) / 2, (size.height - it.height) / 2)) }
            },
    )
}

/** A name set at [scale] of its size: the density carries the scale, so its tracking follows and no size is named. */
@Composable
private fun DomainName(
    text: String,
    scale: Float,
    align: TextAlign,
    pulp: PulpPalette,
) {
    val density = LocalDensity.current
    val scaled = if (scale < 1f) Density(density.density * scale, density.fontScale) else density
    CompositionLocalProvider(LocalDensity provides scaled) {
        Text(
            text = text,
            style = SpineTypography.blockDomain,
            color = pulp.color(pulp.ink),
            textAlign = align,
            // The breaks are the string's own, between words.
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}

/** The names under the seals, each in its [rooms] entry and centred on its seal as far as that allows. */
@Composable
private fun NamesLine(
    names: List<MeasuredName>,
    rooms: List<SealNames.Room>,
    widthPx: Int,
    pulp: PulpPalette,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // A question's line, held whatever the names are, so nothing that arrives later moves the box.
    val minHeight = remember(density) { measurer.measure(" ", SpineTypography.blockValue).size.height }
    Layout(
        content = {
            names.forEachIndexed { index, name ->
                val scale = fit(rooms[index].width, name.widest)
                key(name.domain.id) { DomainName(name.broken(rooms[index].width, scale), scale, TextAlign.Center, pulp) }
            }
        },
    ) { measurables, _ ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val height = maxOf(minHeight, placeables.maxOfOrNull { it.height } ?: 0)
        layout(widthPx, height) {
            val third = widthPx.toFloat() / PebbleBlockContent.MAX_DOMAINS
            placeables.forEachIndexed { index, placeable ->
                val x = SealNames.start((index + 0.5f) * third, placeable.width.toFloat(), rooms[index])
                placeable.placeRelative(x.roundToInt(), 0)
            }
        }
    }
}

/** One seal per line, its name beside it; a word that will not fit beside sends the name under its seal. */
@Composable
private fun SealList(
    names: List<MeasuredName>,
    references: List<Domain>,
    pulp: PulpPalette,
    widthPx: Int,
) {
    val density = LocalDensity.current
    val beside = widthPx - with(density) { ceil((PebbleBlockLayout.SEAL_HOLLOW + LIST_HOLLOW_GAP).toPx()) }
    Column(verticalArrangement = Arrangement.spacedBy(LIST_GAP)) {
        if (names.isEmpty()) {
            repeat(PebbleBlockContent.MAX_DOMAINS) { SealHollow(null, references, pulp) }
        }
        names.forEach { name ->
            key(name.domain.id) {
                val scale = fit(beside, name.widest)
                if (scale >= LIST_SHRINK) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(LIST_HOLLOW_GAP),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SealHollow(name.domain, references, pulp)
                        DomainName(name.broken(beside, scale), scale, TextAlign.Start, pulp)
                    }
                } else {
                    val under = fit(widthPx.toFloat(), name.widest)
                    Column {
                        SealHollow(name.domain, references, pulp)
                        DomainName(name.broken(widthPx.toFloat(), under), under, TextAlign.Start, pulp)
                    }
                }
            }
        }
    }
}
