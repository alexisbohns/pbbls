import Foundation

/// What the Complete flow knows of the moment's content when it opens: the
/// note, the first photo and whether there is a voice. Every host passes it,
/// so the flow can propose a card model without reading the moment back.
struct CompletingContent: Equatable {
    let description: String?
    /// The first snap's storage path; nil without a photo.
    let photoPath: String?
    let hasVoice: Bool
    /// Who the moment says was there; nil when the host does not know.
    let people: [UUID]?

    init(description: String?, photoPath: String?, hasVoice: Bool, people: [UUID]? = nil) {
        self.description = description
        self.photoPath = photoPath
        self.hasVoice = hasVoice
        self.people = people
    }

    /// `peopleInDoubt`: the detail's people may be old, so the host does not know them.
    init(detail: MomentDetail, peopleInDoubt: Bool = false) {
        self.init(description: detail.description, photoPath: detail.snaps.first?.storagePath,
                  hasVoice: detail.voice != nil,
                  people: peopleInDoubt ? nil : detail.people.map(\.id))
    }
}

extension MomentSummary {
    /// The moment as the Complete flow knows it (plan Decision 4), so its
    /// snapshot goes through `MomentObjectSnapshot(summary:ratio:)`, the one
    /// mapping. Before the write `result` is nil and the pebble id is the
    /// moment's, a placeholder; the proposal reads only the content flags.
    /// The excerpt is cut as `MomentSummary(detail:)` cuts it.
    init(
        completing content: CompletingContent,
        id: UUID,
        name: String?,
        happenedAt: Date,
        draft: CompleteDraft,
        result: CompletionResult?,
        emotion: EmotionRef?,
        second: EmotionRef? = nil,
        souls: [PathSoul],
        skin: String?
    ) {
        let valence = draft.valence ?? .neutralMedium
        let pebble = PebbleSummary(id: result?.pebbleId ?? id, intensity: valence.intensity,
                                   positiveness: valence.positiveness, visibility: .secret,
                                   emotion: emotion, glyph: result?.glyph, souls: souls, skin: skin,
                                   secondaryEmotion: second)
        self.init(id: id, name: name, happenedAt: happenedAt, createdAt: happenedAt,
                  firstSnapPath: content.photoPath, pebble: pebble, hasVoice: content.hasVoice,
                  excerpt: MomentExcerpt.make(content.description))
    }
}
