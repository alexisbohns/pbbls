package app.pbbls.android.core.model

import java.time.OffsetDateTime

/**
 * What Edit moment's form holds: the date and the words. An immutable value, changed by [copy] (D4), and not the wire's:
 * [MomentSavePayload] is built from it. The pebble half is [PebbleEdit].
 */
data class PebbleDraft(
    val happenedAt: OffsetDateTime = OffsetDateTime.now(),
    val name: String = "",
    val description: String = "",
) {
    companion object {
        fun from(moment: MomentDetail): PebbleDraft =
            PebbleDraft(happenedAt = moment.happenedAt, name = moment.name.orEmpty(), description = moment.description.orEmpty())
    }
}
