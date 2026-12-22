package app.pbbls.android.features.path.objects.logic

import android.util.Log
import app.pbbls.android.R
import app.pbbls.android.core.model.PathMoment

/**
 * The registry of moment objects: every model this build can draw, and the one
 * a stored slug resolves to. Port of iOS `MomentObjects`.
 *
 * Readers are tolerant: no slug (a moment with no pebble has none), one this
 * build does not know, or a model whose needs the content no longer meets draws
 * the proposal for the content (no domains), without saving it; only a stored
 * `classic` draws `classic` (decision log 2026-12-17). A moment with no pebble
 * draws its proposal unsealed.
 *
 * The six slug strings live here and nowhere else in `src/main`.
 */
object MomentObjects {
    private const val TAG_LOG = "objects"

    val CLASSIC =
        MomentObjectSpec(
            "classic",
            R.string.path_objects_name_classic,
            MomentObjectNeeds(PhotoNeed.EITHER, words = false, voice = false),
            wearsCardShell = true,
        )
    val INSTANT =
        MomentObjectSpec(
            "instant",
            R.string.path_objects_name_instant,
            MomentObjectNeeds(PhotoNeed.REQUIRED, words = false, voice = false),
            setOf(ObjectGrain.PAPER),
        )
    val OLD_PRINT =
        MomentObjectSpec(
            "old-print",
            R.string.path_objects_name_old_print,
            MomentObjectNeeds(PhotoNeed.REQUIRED, words = false, voice = false),
            setOf(ObjectGrain.PAPER),
        )
    val TAG =
        MomentObjectSpec(
            "tag",
            R.string.path_objects_name_tag,
            MomentObjectNeeds(PhotoNeed.EITHER, words = false, voice = false),
            setOf(ObjectGrain.KRAFT, ObjectGrain.FIBRE, ObjectGrain.PAPER),
        )
    val TELEGRAM =
        MomentObjectSpec(
            "telegram",
            R.string.path_objects_name_telegram,
            MomentObjectNeeds(PhotoNeed.FORBIDDEN, words = true, voice = false),
            setOf(ObjectGrain.FIBRE),
        )
    val CASSETTE =
        MomentObjectSpec(
            "cassette",
            R.string.path_objects_name_cassette,
            MomentObjectNeeds(PhotoNeed.FORBIDDEN, words = false, voice = true),
            setOf(ObjectGrain.PLASTIC, ObjectGrain.PAPER),
        )

    /** Registry order: what [resolve] searches and the lab lists. Not the picker's order. */
    val all: List<MomentObjectSpec> = listOf(CLASSIC, INSTANT, OLD_PRINT, TAG, TELEGRAM, CASSETTE)

    /**
     * The snapshot is built for every slug but `classic`: the proposal and the
     * needs are read on it. A stored `classic` resolves without building one.
     * [among] lets tests register stubs; the proposal is always a registered model.
     */
    fun resolve(
        slug: String?,
        snapshot: () -> MomentObjectSnapshot,
        among: List<MomentObjectSpec> = all,
    ): MomentObjectSpec {
        if (slug == CLASSIC.slug) return CLASSIC
        val built = snapshot()
        if (slug != null) {
            among.firstOrNull { it.slug == slug }?.takeIf { it.needs.metBy(built) }?.let { return it }
        }
        return proposal(built, emptySet())
    }

    fun resolve(
        slug: String?,
        snapshot: MomentObjectSnapshot,
        among: List<MomentObjectSpec> = all,
    ): MomentObjectSpec = resolve(slug, { snapshot }, among)

    /**
     * Whether the Path draws this moment as an object rather than its text line:
     * a moment with a photo, or one whose resolved model is not `classic`. That
     * is every moment but a stored `classic` with no photo; a moment with no
     * pebble always draws its proposal.
     */
    fun drawsObject(
        moment: PathMoment,
        among: List<MomentObjectSpec> = all,
    ): Boolean {
        if (moment.firstSnapPath != null) return true
        return resolve(moment.pebble?.skin, { MomentObjectSnapshot.from(moment, null) }, among) != CLASSIC
    }

    /**
     * The grains the moments' models draw: the union over every moment's
     * resolved model, proposals included. Empty for a Path of stored `classic`
     * cards only, so it makes no tile.
     */
    fun grains(
        moments: List<PathMoment>,
        among: List<MomentObjectSpec> = all,
    ): Set<ObjectGrain> {
        val kinds = mutableSetOf<ObjectGrain>()
        for (moment in moments) {
            val skin = moment.pebble?.skin
            if (skin == CLASSIC.slug) continue
            kinds += resolve(skin, { MomentObjectSnapshot.from(moment, null) }, among).grains
        }
        return kinds
    }

    /** The registered model for a slug, or null for one this build does not know. */
    fun registered(slug: String): MomentObjectSpec? = all.firstOrNull { it.slug == slug }

    /**
     * The model the app proposes for this content ([MomentObjectProposal]).
     * Domains are known only at completion; read paths pass an empty set.
     */
    fun proposal(
        snapshot: MomentObjectSnapshot,
        domainSlugs: Set<String>,
    ): MomentObjectSpec {
        val slug = MomentObjectProposal.slug(snapshot, domainSlugs)
        return registered(slug) ?: CLASSIC.also {
            Log.e(TAG_LOG, "proposal $slug is not registered; drawing classic")
        }
    }

    /**
     * The models the picker offers: those whose needs the snapshot meets, in
     * registry order, `classic` last (so a user can go back to today's card).
     */
    fun allowed(snapshot: MomentObjectSnapshot): List<MomentObjectSpec> {
        val met = all.filter { it.needs.metBy(snapshot) }
        return met.filter { it != CLASSIC } + met.filter { it == CLASSIC }
    }
}
