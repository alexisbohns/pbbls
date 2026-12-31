import Foundation

/// The sentence's answers (spec F17 to F21): complete with a duration, a polarity,
/// an emotion and a domain.
struct CompleteDraft: Equatable {
    /// How many domains a pebble carries at most (D10).
    static let domainCap = 3
    /// The main one, and one more (F18).
    static let emotionCap = 2

    /// One key of `complete_pebble`: an edit sends those that changed.
    enum Answer: CaseIterable { case intensity, positiveness, emotions, domains, collection }

    /// The pebble Edit pebble opened on, whole: it may hold more domains than `domainCap`, and
    /// several collections (#1099 D8).
    struct Prefill: Equatable {
        let intensity: Int
        let positiveness: Int
        let emotionIds: [UUID]
        let domainIds: [UUID]
        let collectionIds: [UUID]
    }

    /// How long the moment marked (1 to 3), and how (-1 to 1). Apart: each is
    /// answered, and kept, alone.
    var intensity: Int?
    var positiveness: Int?
    /// The main one first, `emotionCap` at most.
    var emotionIds: [UUID] = []
    /// In tap order, `domainCap` at most, unless an older pebble came with more.
    var domainIds: [UUID] = []
    /// People chosen in a flow of the previous version, and not on the moment yet. Who
    /// was there is the moment's: nobody is chosen here, and `complete_pebble` never
    /// gets them. They wait until `set_moment_souls` has them.
    var pendingSoulIds: [UUID] = []
    var collectionId: UUID?
    /// Set only by `init(from:)`; nil in the Complete flow, so a first
    /// completion sends everything. Never counts toward `isEmpty`. Not carried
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

    /// What an edit changed; empty for a pebble being made. The order of the emotions counts, the
    /// main one is first; the domains have none.
    var changed: Set<Answer> {
        guard let prefill else { return [] }
        return Set(Answer.allCases.filter { answer in
            switch answer {
            case .intensity: intensity != prefill.intensity
            case .positiveness: positiveness != prefill.positiveness
            case .emotions: emotionIds != prefill.emotionIds
            case .domains: Set(domainIds) != Set(prefill.domainIds)
            case .collection: collectionId != prefill.collectionIds.first
            }
        })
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
    /// Edit pebble's (R5): the caller's pebble as it is, with every domain it holds and, of its
    /// collections, the first.
    init(from pebble: MomentDetail.Pebble) {
        self.init()
        intensity = pebble.intensity
        positiveness = pebble.positiveness
        emotionIds = [pebble.emotion.id, pebble.secondaryEmotion?.id].compactMap { $0 }
        domainIds = pebble.domains.map(\.id)
        collectionId = pebble.collections.first?.id
        prefill = Prefill(intensity: pebble.intensity, positiveness: pebble.positiveness, emotionIds: emotionIds,
                          domainIds: domainIds, collectionIds: pebble.collections.map(\.id))
    }
}
