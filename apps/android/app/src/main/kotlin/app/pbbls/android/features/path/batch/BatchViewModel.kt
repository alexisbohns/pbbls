package app.pbbls.android.features.path.batch

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.LandedMoments
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.di.ApplicationScope
import app.pbbls.android.features.path.ComposerMedia
import app.pbbls.android.features.path.PathChange
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.PathFocusRequests
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.time.OffsetDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.TimeSource

private const val TAG = "batch-view-model"

/**
 * The photos just picked, from the start page to the batch. In memory only, and taken once: a phone that restores the batch
 * in a new process finds nothing here, and must not resume (F6).
 */
@Singleton
class BatchHandOver
    @Inject
    constructor() {
        private var photos: List<Uri> = emptyList()

        fun give(photos: List<Uri>) {
            this.photos = photos
        }

        fun take(): List<Uri> = photos.also { photos = emptyList() }

        private var isLeft = false

        /** The batch was left for the pages behind it, or lost with its process: not by back from its board. */
        fun left() {
            isLeft = true
        }

        /** Said once, to the page under it. */
        fun takeLeft(): Boolean = isLeft.also { isLeft = false }
    }

sealed interface BatchEffect {
    data class Haptic(
        val flavor: TapHaptic,
    ) : BatchEffect

    data class Leave(
        val exit: BatchExit,
    ) : BatchEffect

    /** To the start page, nothing kept. */
    data object Back : BatchEffect

    /** The photos went with the process that held them. */
    data object Lost : BatchEffect
}

/**
 * Holds the [BatchModel] of one batch across a rotation, and tells the pages behind. What the model runs is the
 * application's: a photo under way when this goes still finishes.
 */
@HiltViewModel
class BatchViewModel
    @Inject
    constructor(
        private val handOver: BatchHandOver,
        supabase: SupabaseServicing,
        media: ComposerMedia,
        snapRepo: SnapWriteRepositing,
        writes: MomentWriteServicing,
        reads: MomentReadServicing,
        achievements: AchievementsServicing,
        private val focusRequests: PathFocusRequests,
        pathChanges: PathChanges,
        landed: LandedMoments,
        private val haptics: HapticsPreference,
        time: TimeSource,
        @ApplicationScope scope: CoroutineScope,
    ) : ViewModel() {
        private val effectsOut = UiEffects<BatchEffect>(viewModelScope)
        val effects: Flow<BatchEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23). */
        val hapticsOn: Boolean get() = haptics.isOn

        private val model =
            BatchModel(
                uris = handOver.take(),
                now = OffsetDateTime.now(),
                server = BatchServer(account = { supabase.session?.user?.id }, snapRepo, writes, reads, load = media::read),
                scope = scope,
                time = time,
                haptic = { effectsOut.emit(BatchEffect.Haptic(it)) },
                onAchievements = achievements::fireCheck,
                onLanded = {
                    pathChanges.send(PathChange.Kept(it.orEmpty()))
                    landed.tell()
                },
                onExit = ::leave,
            )
        val uiState: StateFlow<BatchUiState> = model.state

        val actions =
            BatchActions(
                onBack = ::onBack,
                onKeepAll = model::keepAll,
                onName = model::editName,
                onWords = model::editWords,
                onNext = model::next,
                onSkip = model::skip,
                onFinishLater = model::finishLater,
                onNameOthers = model::nameOthers,
                onRetry = model::retry,
                onLeave = model::leave,
                onLeaveAnyway = model::leaveAnyway,
                onStay = model::stay,
            )

        init {
            if (uiState.value.items.isEmpty()) {
                Log.w(TAG, "no photo was handed over; the batch closes")
                handOver.left()
                effectsOut.emit(BatchEffect.Lost)
            } else {
                model.read()
            }
        }

        /** Back walks to where nothing is lost: the start page, the summary, or out. */
        fun onBack() {
            when (uiState.value.phase) {
                BatchPhase.BOARD -> {
                    model.close()
                    effectsOut.emit(BatchEffect.Back)
                }
                BatchPhase.NAMING -> model.finishLater()
                BatchPhase.KEEPING, BatchPhase.SUMMARY -> model.leave()
            }
        }

        fun onAppStopped() = model.validate()

        private fun leave(exit: BatchExit) {
            when (exit) {
                is BatchExit.Path -> exit.momentId
                is BatchExit.Moment -> exit.momentId
            }?.let(focusRequests::request)
            handOver.left()
            effectsOut.emit(BatchEffect.Leave(exit))
        }

        override fun onCleared() = model.close()
    }
