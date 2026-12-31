import Foundation

/// The sentence's answers (spec F17 to F21): complete with a duration, a polarity,
/// an emotion and a domain.
struct CompleteDraft: Equatable {
    /// How many domains a pebble carries at most (D10).
    static let domainCap = 3
    /// The main one, and one more (F18).
    static let emotionCap = 2

    /// What Edit pebble prefilled (#1099 D8): the pebble's domains and its
    /// first collection. `CompletePebblePayload` omits a set the user left as
    /// prefilled, so `complete_pebble` keeps the pebble's whole set.
    struct Prefill: Equatable {
        let domainIds: [UUID]
        let collectionId: UUID?
    }

    /// How long the moment marked (1 to 3), and how (-1 to 1). Apart: each is
    /// answered, and kept, alone.
    var intensity: Int?
    var positiveness: Int?
    /// The main one first, `emotionCap` at most.
    var emotionIds: [UUID] = []
    /// In tap order, `domainCap` at most.
    var domainIds: [UUID] = []
    /// People chosen in a flow of the previous version, and not on the moment yet. Who
    /// was there is the moment's: nobody is chosen here, and `complete_pebble` never
    /// gets them. They wait until `set_moment_souls` has them.
    var pendingSoulIds: [UUID] = []
    var collectionId: UUID?
    /// Set only by `init(from:)`; nil in the Complete flow, so a first
    /// completion sends both sets. Never counts toward `isEmpty`. Not carried
    /// by `CompleteDraftSnapshot`: Edit pebble never persists its draft.
    var prefill: Prefill?

    /// Both answers, once both are given.
    var valence: Valence? {
        get {
            guard let intensity, let positiveness else { return nil }
            return Valence.from(positiveness: positiveness, intensity: intensity)
        }
        set {
            intensity = newValue?.intensity
            positiveness = newValue?.positiveness
        }
    }

    /// The main emotion. Setting it keeps the second, unless they are the same.
    var emotionId: UUID? {
        get { emotionIds.first }
        set { emotionIds = [newValue].compactMap { $0 } + emotionIds.dropFirst().filter { $0 != newValue } }
    }

    var isComplete: Bool { valence != nil && emotionId != nil && !domainIds.isEmpty }

    /// Nothing the user picked.
    var isEmpty: Bool {
        intensity == nil && positiveness == nil && emotionIds.isEmpty && domainIds.isEmpty
            && pendingSoulIds.isEmpty && collectionId == nil
    }

    /// Whatever has no answer here takes `other`'s; the people waiting in either are kept.
    mutating func fill(from other: CompleteDraft) {
        intensity = intensity ?? other.intensity
        positiveness = positiveness ?? other.positiveness
        if emotionIds.isEmpty { emotionIds = other.emotionIds }
        if domainIds.isEmpty { domainIds = other.domainIds }
        collectionId = collectionId ?? other.collectionId
        pendingSoulIds = MomentPeople.merged(pendingSoulIds, adding: other.pendingSoulIds)
    }
}

extension CompleteDraft {
    /// Prefill Edit pebble from the caller's pebble (R5). Keeps the domains
    /// up to the cap and the first collection, as the pre-split edit did (A6).
    init(from pebble: MomentDetail.Pebble) {
        self.init()
        valence = pebble.valence
        emotionIds = [pebble.emotion.id, pebble.secondaryEmotion?.id].compactMap { $0 }
        domainIds = Array(pebble.domains.map(\.id).prefix(Self.domainCap))
        collectionId = pebble.collections.first?.id
        prefill = Prefill(domainIds: domainIds, collectionId: collectionId)
    }
}
