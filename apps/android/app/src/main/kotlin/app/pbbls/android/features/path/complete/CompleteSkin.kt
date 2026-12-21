package app.pbbls.android.features.path.complete

import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.features.path.objects.logic.MomentObjectProposal
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot

/**
 * Port of iOS `CompleteSkin`: the card model the first `complete_pebble` carries, and the one the
 * pebble holds after it. The flow opens on a bare moment, so the proposal is sent unless the
 * pre-write read shows a pebble that already chose a model (a stale read, a retry after a lost
 * answer): that choice is kept, and the key is omitted so the server keeps it.
 */
object CompleteSkin {
    /** What the pre-write read found on the moment. */
    sealed interface Existing {
        /** The read found no pebble. */
        data object None : Existing

        /** The read found a pebble, with its stored skin (null when it never chose one). */
        data class Pebble(
            val skin: String?,
        ) : Existing

        /** The read failed. */
        data object Unknown : Existing
    }

    /** The skin to send: the proposal, or null (omit, keep) only when the pebble already has one. */
    fun firstCall(
        proposal: String,
        existing: Existing,
    ): String? = if (existing is Existing.Pebble && existing.skin != null) null else proposal

    /** The model the pebble holds after the first call: its stored skin, else the proposal that call sent. */
    fun kept(
        proposal: String,
        existing: Existing,
    ): String = (existing as? Existing.Pebble)?.skin ?: proposal

    /** A failed read is [Existing.Unknown]; a moment with no pebble is [Existing.None]. */
    fun existing(detail: MomentDetail?): Existing =
        when {
            detail == null -> Existing.Unknown
            detail.pebble == null -> Existing.None
            else -> Existing.Pebble(detail.pebble.skin)
        }

    /** The slugs of the picked domains; an id the list does not know is skipped. */
    fun domainSlugs(
        domainIds: List<String>,
        domains: List<Domain>,
    ): Set<String> {
        val slugById = domains.associate { it.id to it.slug }
        return domainIds.mapNotNull { slugById[it] }.toSet()
    }

    /** What stack 1's proposal rules say for this moment's content and the pebble's domains. */
    fun proposal(
        detail: MomentDetail,
        domainSlugs: Set<String>,
    ): String = MomentObjectProposal.slug(MomentObjectSnapshot.from(detail, null), domainSlugs)
}
