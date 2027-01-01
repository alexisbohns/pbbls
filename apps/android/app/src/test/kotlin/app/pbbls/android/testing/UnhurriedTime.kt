package app.pbbls.android.testing

import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit

/** A clock on which a second goes by between any two looks: every tap comes on a screen that has settled. */
class UnhurriedTime : AbstractLongTimeSource(DurationUnit.SECONDS) {
    private var now = 0L

    override fun read(): Long = ++now
}
