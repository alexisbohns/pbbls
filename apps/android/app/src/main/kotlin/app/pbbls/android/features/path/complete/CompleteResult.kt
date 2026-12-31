package app.pbbls.android.features.path.complete

import app.pbbls.android.core.model.PebbleGlyph

data class CompleteResult(
    val pebbleId: String,
    val karmaDelta: Int?,
    val glyph: PebbleGlyph?,
)

/** The success step's two pages: the end screen's rows, then "Sa carte" (no way back). */
enum class SuccessPhase { RICHER, CARD }
