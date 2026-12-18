import Foundation

/// The card model the app proposes for a moment (spec "The proposal"):
/// content first, domains second, and domains only weigh with a photo. The
/// proposal is always a model whose needs the moment meets.
///
/// Domains are known only at completion; every read path passes an empty set,
/// so a summary-built and a detail-built card propose the same model.
enum MomentObjectProposal {
    /// A photo moment in any of these domains proposes `old-print`. Checked
    /// before `tagDomains`.
    static let oldPrintDomains: Set<String> = ["family", "identity", "spirituality"]
    /// A photo moment in any of these domains (and none of `oldPrintDomains`)
    /// proposes `tag`.
    static let tagDomains: Set<String> = ["travel", "hobbies", "fitness"]

    /// The rules, in order: 1. voice and no photo → `cassette`; 2. no photo,
    /// words → `telegram`; 3. no photo, no words → `tag`; 4. photo:
    /// `old-print` for an `oldPrintDomains` domain, else `tag` for a
    /// `tagDomains` domain, else `instant`.
    static func slug(hasPhoto: Bool, hasWords: Bool, hasVoice: Bool, domainSlugs: Set<String>) -> String {
        guard hasPhoto else {
            if hasVoice { return CassetteObject.slug }
            return hasWords ? TelegramObject.slug : TagObject.slug
        }
        if !domainSlugs.isDisjoint(with: oldPrintDomains) { return OldPrintObject.slug }
        if !domainSlugs.isDisjoint(with: tagDomains) { return TagObject.slug }
        return InstantObject.slug
    }

    /// The proposal for a snapshot. "Words" is `excerpt != nil`, the same
    /// predicate `MomentObjectNeeds.met(by:)` reads, so the two never disagree.
    static func slug(for snapshot: MomentObjectSnapshot, domainSlugs: Set<String>) -> String {
        slug(hasPhoto: snapshot.hasPhoto, hasWords: snapshot.excerpt != nil, hasVoice: snapshot.hasVoice,
             domainSlugs: domainSlugs)
    }
}
