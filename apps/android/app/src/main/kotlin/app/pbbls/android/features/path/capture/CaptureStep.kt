package app.pbbls.android.features.path.capture

import androidx.annotation.StringRes
import app.pbbls.android.R

/** Capture's two pages: the start page, with a picture, then the moment page, where the moment is kept (F3). */
enum class CaptureStep(
    @StringRes val titleRes: Int,
) {
    PHOTO(R.string.capture_new_title),
    MOMENT(R.string.capture_moment_title),
    ;

    val next: CaptureStep? get() = entries.getOrNull(ordinal + 1)
    val previous: CaptureStep? get() = if (ordinal == 0) null else entries[ordinal - 1]
}
