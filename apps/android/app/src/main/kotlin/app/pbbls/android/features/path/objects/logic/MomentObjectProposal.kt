package app.pbbls.android.features.path.objects.logic

/**
 * The card model the app proposes for a moment (spec "The proposal"): content
 * first, domains second, and domains only weigh with a photo. The proposal is
 * always a model whose needs the moment meets. Port of iOS `MomentObjectProposal`.
 *
 * Domains are known only at completion; every read path passes an empty set,
 * so a Path-built and a detail-built card propose the same model.
 */
object MomentObjectProposal {
    /** A photo moment in any of these domains proposes `old-print`. Checked before [TAG_DOMAINS]. */
    val OLD_PRINT_DOMAINS: Set<String> = setOf("family", "identity", "spirituality")

    /** A photo moment in any of these domains (and none of [OLD_PRINT_DOMAINS]) proposes `tag`. */
    val TAG_DOMAINS: Set<String> = setOf("travel", "hobbies", "fitness")

    /**
     * The rules, in order: 1. voice and no photo → cassette; 2. no photo, words
     * → telegram; 3. no photo, no words → tag; 4. photo: old-print for an
     * [OLD_PRINT_DOMAINS] domain, else tag for a [TAG_DOMAINS] domain, else instant.
     */
    fun slug(
        hasPhoto: Boolean,
        hasWords: Boolean,
        hasVoice: Boolean,
        domainSlugs: Set<String>,
    ): String {
        if (!hasPhoto) {
            return when {
                hasVoice -> MomentObjects.CASSETTE.slug
                hasWords -> MomentObjects.TELEGRAM.slug
                else -> MomentObjects.TAG.slug
            }
        }
        if (domainSlugs.any { it in OLD_PRINT_DOMAINS }) return MomentObjects.OLD_PRINT.slug
        if (domainSlugs.any { it in TAG_DOMAINS }) return MomentObjects.TAG.slug
        return MomentObjects.INSTANT.slug
    }

    /**
     * The proposal for a snapshot. "Words" is `excerpt != null`, the same
     * predicate [MomentObjectNeeds.metBy] reads, so the two never disagree.
     */
    fun slug(
        snapshot: MomentObjectSnapshot,
        domainSlugs: Set<String>,
    ): String = slug(snapshot.hasPhoto, snapshot.excerpt != null, snapshot.hasVoice, domainSlugs)
}
