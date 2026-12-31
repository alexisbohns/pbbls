import Foundation

/// The sentence's rules of time, for the flow that makes a pebble and the page that edits one: a tap
/// counts once, and what has just come on screen takes none yet.
struct SentenceTaps {
    /// One tap is one answer: a second one this soon is the same (F17).
    static let settling: Duration = .milliseconds(300)

    /// An answer is being seen, before its question leaves.
    var isAnswering = false
    private var restsUntil: ContinuousClock.Instant?
    private var lastToggle: (id: UUID, at: ContinuousClock.Instant)?

    /// Nothing answers while an answer settles, or something has just come.
    func areTaken(at instant: ContinuousClock.Instant) -> Bool {
        !isAnswering && restsUntil.map { instant >= $0 } ?? true
    }

    mutating func rest(from instant: ContinuousClock.Instant) { restsUntil = instant + Self.settling }

    /// Whatever the clock says. What it brings on screen rests.
    mutating func move(_ sentence: inout SentenceState, _ action: SentenceState.Action,
                       at instant: ContinuousClock.Instant) {
        let before = sentence
        sentence.reduce(action)
        if sentence.question != before.question || sentence.showsAll != before.showsAll { rest(from: instant) }
    }

    /// A tap or a swipe, and what it feels like. Nil: the second tap of a double one, not counted.
    mutating func send(_ action: SentenceState.Action, to sentence: inout SentenceState,
                       at instant: ContinuousClock.Instant) -> TapHaptic? {
        switch action {
        case .emotion(let id), .domain(let id): guard isFirst(on: id, at: instant) else { return nil }
        default: break
        }
        let before = sentence
        move(&sentence, action, at: instant)
        if sentence == before { return .warning }
        return sentence.draft == before.draft ? .advance : .selection
    }

    /// A double tap on one cell is one tap; two cells may follow each other fast.
    private mutating func isFirst(on id: UUID, at instant: ContinuousClock.Instant) -> Bool {
        if let lastToggle, lastToggle.id == id, instant < lastToggle.at + Self.settling { return false }
        lastToggle = (id, instant)
        return true
    }
}
