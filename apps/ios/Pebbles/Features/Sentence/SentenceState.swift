import Foundation

/// The four questions that turn a moment into a pebble, one at a time (spec F17).
enum SentenceQuestion: Int, CaseIterable, Identifiable {
    case duration, polarity, emotion, domain

    var id: Self { self }
    var previous: SentenceQuestion? { SentenceQuestion(rawValue: rawValue - 1) }
    var next: SentenceQuestion? { SentenceQuestion(rawValue: rawValue + 1) }
}

/// The sentence's rules, without a screen or a clock (spec F17 to F21; the web's `sentence.ts`).
struct SentenceState: Equatable {
    /// What is shown, and stored only when accepted (F17).
    static let paleDuration = 1
    static let palePolarity = 0

    enum Action: Equatable {
        case duration(Int), polarity(Int)
        /// Picks, or clears a pick.
        case emotion(UUID), domain(UUID)
        case accept, validate, closeAll, back
        case open(SentenceQuestion)
    }

    var question: SentenceQuestion = .duration
    var draft = CompleteDraft()
    /// The full list of the last two questions is open.
    private(set) var showsAll = false

    /// The first question with no answer; the last one once all are given.
    static func firstUnanswered(_ draft: CompleteDraft) -> SentenceQuestion {
        if draft.intensity == nil { return .duration }
        if draft.positiveness == nil { return .polarity }
        return draft.emotionIds.isEmpty ? .emotion : .domain
    }

    /// The action answers the question on screen.
    func takes(_ action: Action) -> Bool {
        switch action {
        case .duration: question == .duration
        case .polarity: question == .polarity
        case .emotion: question == .emotion
        case .domain: question == .domain
        default: false
        }
    }

    mutating func reduce(_ action: Action) {
        switch action {
        // Of its own question only: a double tap must not answer the next one.
        case .duration, .polarity, .emotion, .domain: guard takes(action) else { return }
        default: break
        }
        switch action {
        // Seen before the question leaves: `accept` moves on.
        case .duration(let value):
            draft.intensity = value
        case .polarity(let value):
            draft.positiveness = value
        // Clearing the main one leaves the second in its place.
        case .emotion(let id):
            Self.toggle(id, in: &draft.emotionIds, cap: CompleteDraft.emotionCap)
        case .domain(let id):
            Self.toggle(id, in: &draft.domainIds, cap: CompleteDraft.domainCap)
        case .accept:
            accept()
        // Emotions lead to the domains; the domains' list only returns to the sentence.
        case .validate:
            if question == .domain { showsAll = false }
            if question == .emotion, !draft.emotionIds.isEmpty { open(.domain) }
        case .closeAll:
            showsAll = false
        case .back:
            open(question.previous ?? question)
        case .open(let question):
            open(question)
        }
    }

    /// The answer shown, given or pale, is the one: on to the next question. The last two open their list.
    private mutating func accept() {
        switch question {
        case .duration:
            draft.intensity = draft.intensity ?? Self.paleDuration
            open(.polarity)
        case .polarity:
            draft.positiveness = draft.positiveness ?? Self.palePolarity
            open(.emotion)
        case .emotion, .domain:
            showsAll = true
        }
    }

    private mutating func open(_ question: SentenceQuestion) {
        self.question = question
        showsAll = false
    }

    /// A picked one leaves, another joins the end; none past `cap`.
    private static func toggle(_ id: UUID, in ids: inout [UUID], cap: Int) {
        if let index = ids.firstIndex(of: id) {
            ids.remove(at: index)
        } else if ids.count < cap {
            ids.append(id)
        }
    }
}

extension SentenceState {
    /// A sentence comes back where it was left.
    init(reopening draft: CompleteDraft) {
        self.init(question: Self.firstUnanswered(draft), draft: draft)
    }
}
