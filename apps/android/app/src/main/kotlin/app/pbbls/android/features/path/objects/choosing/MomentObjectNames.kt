package app.pbbls.android.features.path.objects.choosing

import androidx.annotation.StringRes
import app.pbbls.android.R
import app.pbbls.android.features.path.objects.logic.MomentObjects

/**
 * The models' names as the picker shows them, keyed by slug: the row's labels and
 * its TalkBack value. Kept apart from the models' own `displayName`, which their
 * TalkBack labels speak (port of iOS `MomentObjectNames`).
 */
object MomentObjectNames {
    /** The picker's name for a slug; one this build does not know is "Classic". */
    @StringRes
    fun nameRes(slug: String): Int =
        when (slug) {
            MomentObjects.INSTANT.slug -> R.string.path_objects_pick_instant
            MomentObjects.OLD_PRINT.slug -> R.string.path_objects_pick_old_print
            MomentObjects.TAG.slug -> R.string.path_objects_pick_tag
            MomentObjects.TELEGRAM.slug -> R.string.path_objects_pick_telegram
            MomentObjects.CASSETTE.slug -> R.string.path_objects_pick_cassette
            else -> R.string.path_objects_pick_classic
        }
}
