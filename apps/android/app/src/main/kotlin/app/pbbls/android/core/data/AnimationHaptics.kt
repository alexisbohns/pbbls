package app.pbbls.android.core.data

import android.os.VibrationAttributes

/**
 * What a vibration that belongs to an animation is to Android: media, as a game's. The touch feedback setting is for taps
 * and the keyboard, and many turn it off without wanting a silent birth. Android's media vibration setting governs these,
 * and Pebbles' own switch. A tap's buzz stays [TapHaptics], which follows touch feedback.
 */
val ANIMATION_VIBRATION: VibrationAttributes =
    VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_MEDIA).build()
