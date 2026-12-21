package app.pbbls.android

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.SpineCardShell
import app.pbbls.android.features.path.spine.logic.CardSizes

private val LAB_MARGIN = 16.dp

/** One row of the lab: a drawn [model] over a [snapshot] of the fixtures; [proposal] when it is what the registry proposes for it. */
internal class ObjectLabEntry(
    val model: MomentObject,
    val snapshot: MomentObjectSnapshot,
    val proposal: Boolean = false,
)

/** The fixtures' name, and whether it is a pebble yet: what a row's heading says about its moment. */
private fun MomentObjectSnapshot.label(): String = (name ?: "Untitled") + if (hasPebble) "" else " (unsealed)"

/**
 * What the lab lists, in order: for every spec of the registry this build draws, every fixture its needs are met by;
 * then a "Proposals" run drawing each fixture as the model [MomentObjects.resolve] gives it for no stored model.
 */
internal fun objectLabEntries(): List<ObjectLabEntry> {
    val perModel =
        MomentObjects.all.flatMap { spec ->
            val model = MomentObjectDrawings.of(spec)
            if (model == null) emptyList() else ObjectFixtures.all.filter { spec.needs.metBy(it) }.map { ObjectLabEntry(model, it) }
        }
    val proposals =
        ObjectFixtures.all.mapNotNull { snapshot ->
            MomentObjectDrawings.of(MomentObjects.resolve(null, snapshot))?.let { ObjectLabEntry(it, snapshot, proposal = true) }
        }
    return perModel + proposals
}

/**
 * Every drawn model over the fixtures, as the Path draws it (the model's width by its aspect and intensity in this
 * phone's column) or as the opened page does (the held card's width), in its shell when it wears one. [night] and
 * [fontScale] are laid over the theme: an object never reflows with either, and the lab is where that is looked at. [rtl]
 * lays the whole lab out right to left, to see what mirrors on an object and what is pinned.
 */
@Composable
internal fun ObjectLabContent(
    night: Boolean,
    fontScale: Float,
    form: MomentObjectForm,
    modifier: Modifier = Modifier,
    rtl: Boolean = false,
) {
    val base = LocalConfiguration.current
    val density = LocalDensity.current
    val configuration =
        remember(base, night, fontScale) {
            Configuration(base).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                this.fontScale = fontScale
            }
        }
    CompositionLocalProvider(
        LocalConfiguration provides configuration,
        LocalDensity provides Density(density.density, fontScale),
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
        PebblesTheme {
            Surface(color = PebblesTheme.spine.colors.ground, modifier = modifier) {
                val entries = remember { objectLabEntries() }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val available = maxWidth
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        item { ObjectLabForms() }
                        val (proposals, stored) = entries.partition { it.proposal }
                        items(stored) { entry ->
                            ObjectLabRow(entry.model, entry.snapshot, form, available)
                        }
                        if (proposals.isNotEmpty()) {
                            item { ObjectLabHeading(PROPOSALS_HEADING) }
                            items(proposals) { entry ->
                                ObjectLabRow(entry.model, entry.snapshot, form, available, proposal = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What a section of the lab is called: the first of these rows is what the app draws for a moment with no stored model. */
internal const val PROPOSALS_HEADING = "Proposals"

@Composable
private fun ObjectLabHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = LAB_MARGIN),
    )
}

/** The model's name and the moment's, over [model] drawing [snapshot] at the width the host would give it in a column [available] wide. */
@Composable
internal fun ObjectLabRow(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    form: MomentObjectForm,
    available: Dp,
    modifier: Modifier = Modifier,
    proposal: Boolean = false,
) {
    val heading = (if (proposal) "Proposal: " else "") + stringResource(model.spec.displayName) + " · " + snapshot.label()
    val spec = model.spec
    val context = remember(snapshot, form) { ObjectFixtures.context(snapshot, form) }
    val width = objectLabWidth(model, snapshot, form, available)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            heading,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = LAB_MARGIN),
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (spec.wearsCardShell) {
                SpineCardShell(
                    palette = context.palette,
                    polarity = snapshot.valence.polarity,
                    intensity = snapshot.valence.intensity,
                    modifier = Modifier.width(width),
                ) {
                    model.Draw(snapshot, width, context, Modifier)
                }
            } else {
                model.Draw(snapshot, width, context, Modifier)
            }
        }
    }
}

/**
 * The width a host gives [model] for [snapshot]: on the Path its intensity's share of the column (this one is
 * [available] less the margins), the card's own rule for `classic` (the Spine sizes it with [CardSizes], not from an
 * aspect); opened, the held card's width.
 */
internal fun objectLabWidth(
    model: MomentObject,
    snapshot: MomentObjectSnapshot,
    form: MomentObjectForm,
    available: Dp,
): Dp =
    when (form) {
        MomentObjectForm.OPENED -> ObjectSizes.openedWidth(available)
        MomentObjectForm.PATH -> {
            val column = (available - LAB_MARGIN * 2).value
            if (model.spec.wearsCardShell) {
                CardSizes.size(snapshot.valence.intensity, snapshot.photoRatio, column).width.dp
            } else {
                ObjectSizes.pathWidth(model.aspect(snapshot), snapshot.intensity, column, model.spec.slug).dp
            }
        }
    }
