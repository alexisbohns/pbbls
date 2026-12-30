package app.pbbls.android.features.path.complete.ceremony

import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePicturing
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Holds the ceremony back until its hero can be seen (#1692), as iOS's `StoneCeremonyGate`. */
internal object StoneCeremonyGate {
    /** The longest the ceremony waits for its hero. */
    const val LIMIT_MS = 1_500L

    /** The same with a birth: to lose it is worse than a short wait. */
    const val BIRTH_LIMIT_MS = 3_000L

    /**
     * Returns when the hero is drawn or cannot be, or once its time has passed. [birth] then has its first image, or has
     * nothing and will not. [jobs] waits until the stone is known.
     *
     * Call it while the app is in front, and again on each return: nothing is drawn otherwise, and time away does not count.
     */
    suspend fun await(
        jobs: suspend () -> SuccessStone.Jobs,
        pictures: StonePicturing,
        birth: StoneBirthPlayer?,
    ) {
        withTimeoutOrNull(if (birth == null) LIMIT_MS else BIRTH_LIMIT_MS) {
            val stone = jobs()
            coroutineScope {
                val hero = MutableStateFlow<StonePicture>(StonePicture.Waiting)
                // The hero first: of two stones as near, the one asked first is drawn first.
                launch { pictures.ask(stone.hero) { 0f }.collect { hero.value = it } }
                launch { pictures.ask(stone.landing) { 0f }.collect {} }
                val seen = hero.first { it == StonePicture.Failed || (it as? StonePicture.Ready)?.exact == true }
                // The kept picture first: it is what is shown if the birth is lost.
                if (seen is StonePicture.Ready) birth?.ready(stone.hero, pictures)
                coroutineContext.cancelChildren()
            }
        }
        birth?.giveUp()
    }
}
