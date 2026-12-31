package app.pbbls.android.features.path.people

import android.icu.text.ListFormatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.ui.souls.SoulChooserSheet

/** Who was there, as the opened page's row says it. */
@Immutable
internal data class WhoWasThereLine(
    /** "Léa and Tom"; null for nobody, and the row asks. */
    val names: String?,
    /** Opens the chooser; null while the page cannot (the print). */
    val onTap: (() -> Unit)? = null,
    /** What follows from who was there, under the row. */
    val below: (@Composable () -> Unit)? = null,
)

/** Their names as one phrase in this language, or null when there is none. */
@Composable
internal fun peopleNames(people: List<SoulRef>): String? {
    val locale = LocalConfiguration.current.locales[0]
    return remember(people, locale) {
        if (people.isEmpty()) null else ListFormatter.getInstance(locale).format(people.map { it.name })
    }
}

/** The souls chooser over the opened page, for the moment [viewModel] holds. Only Done writes. */
@Composable
internal fun WhoWasThereSheet(
    viewModel: WhoWasThereViewModel,
    haptics: (TapHaptic) -> Unit,
    onPeople: (String, List<SoulRef>) -> Unit,
    /** Who was added by the Done that was just written, in the order chosen. */
    onAdded: (String, List<String>) -> Unit,
    onPeopleUnknown: (String) -> Unit,
    onMomentGone: (String) -> Unit,
) {
    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is WhoWasThereEffect.Saved -> {
                haptics(TapHaptic.SELECTION)
                onPeople(effect.momentId, effect.people)
                onAdded(effect.momentId, effect.added)
            }
            is WhoWasThereEffect.Reread -> onPeople(effect.momentId, effect.people)
            is WhoWasThereEffect.Unknown -> onPeopleUnknown(effect.momentId)
            is WhoWasThereEffect.MomentGone -> onMomentGone(effect.momentId)
        }
    }
    val sheet by viewModel.sheet.collectAsStateWithLifecycle()
    val state = sheet ?: return
    SoulChooserSheet(
        title = stringResource(R.string.souls_who_was_there),
        currentSelection = state.before.map { it.id },
        allowsSkip = false,
        startsPartial = true,
        onDismiss = viewModel::close,
        onConfirm = viewModel::save,
        hapticsOn = viewModel.hapticsOn,
        onAchievementCheck = viewModel::onAchievementCheck,
        isSaving = state.isSaving,
        gone = state.gone,
        error = state.errorRes?.let { stringResource(it) },
        failures = state.failures,
        linking = state.linking,
    )
}
