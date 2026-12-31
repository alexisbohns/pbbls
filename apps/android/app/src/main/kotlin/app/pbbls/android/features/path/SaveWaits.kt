package app.pbbls.android.features.path

import app.pbbls.android.R
import app.pbbls.android.features.path.voice.VoiceBlock

/** What a save is told to wait for, or to settle first. Each is a line of the page only for as long as it is true. */
internal val SAVE_WAITS: Set<Int> =
    setOf(R.string.pebble_save_error_photo_uploading, R.string.pebble_save_error_photo_failed) + VoiceBlock.entries.map { it.messageRes }
