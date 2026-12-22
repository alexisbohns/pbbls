package app.pbbls.android.features.path.spine.daytag

import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.features.path.objects.logic.ObjectGrain

/** The shared grain tiles each tag draws (iOS `DayTagStyle.grains`), warmed with the objects' before a tag needs them. */
internal object DayTagGrains {
    fun of(style: DayTagStyle): Set<ObjectGrain> =
        when (style) {
            DayTagStyle.EMBOSSED -> setOf(ObjectGrain.PLASTIC)
            DayTagStyle.TYPED, DayTagStyle.CORNERS -> setOf(ObjectGrain.PAPER)
            DayTagStyle.MASKING -> setOf(ObjectGrain.FIBRE)
        }
}
