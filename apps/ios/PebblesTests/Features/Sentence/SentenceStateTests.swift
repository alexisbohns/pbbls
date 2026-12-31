import Supabase
import SwiftUI
import Testing
@testable import Pebbles

/// The sentence's rules, without a screen (the web's `sentence.test.ts`).
@Suite("Sentence state")
struct SentenceStateTests {
    private let joy = UUID(), calm = UUID(), fear = UUID()
    private let domains = (0..<4).map { _ in UUID() }

    private func state(at question: SentenceQuestion = .duration, _ draft: CompleteDraft = .init()) -> SentenceState {
        SentenceState(question: question, draft: draft)
    }

    @Test func untouchedSentenceStoresNothing() {
        var state = SentenceState()
        #expect(state.question == .duration)
        #expect(state.draft.isEmpty)
        state.reduce(.open(.polarity))
        state.reduce(.back)
        #expect(state.draft.isEmpty, "the pale answers on screen are nobody's")
    }

    @Test func acceptStoresThePaleDefault() {
        var state = SentenceState()
        state.reduce(.accept)
        #expect(state.draft.intensity == 1)
        #expect(state.draft.positiveness == nil, "each default is accepted alone")
        #expect(state.question == .polarity)
        state.reduce(.accept)
        #expect(state.draft.positiveness == 0)
        #expect(state.question == .emotion)
    }

    @Test func acceptKeepsTheAnswerGiven() {
        var state = SentenceState()
        state.reduce(.duration(3))
        #expect(state.question == .duration, "the answer is seen before the question leaves")
        state.reduce(.accept)
        #expect(state.draft.intensity == 3)
        state.reduce(.polarity(-1))
        state.reduce(.accept)
        #expect(state.draft.valence == .lowlightLarge)
    }

    @Test func acceptOpensTheListOnTheLastTwo() {
        for question in [SentenceQuestion.emotion, .domain] {
            var state = state(at: question)
            state.reduce(.accept)
            #expect(state.showsAll)
            #expect(state.question == question)
            state.reduce(.closeAll)
            #expect(!state.showsAll)
        }
    }

    @Test func anAnswerBelongsToItsOwnQuestion() {
        var state = state(at: .polarity)
        state.reduce(.duration(3))
        #expect(state.draft.isEmpty)
        state.reduce(.emotion(joy))
        state.reduce(.domain(domains[0]))
        #expect(state.draft.isEmpty)
    }

    @Test func clearingTheMainPromotesTheSecond() {
        var state = state(at: .emotion)
        state.reduce(.emotion(joy))
        state.reduce(.emotion(calm))
        #expect(state.draft.emotionIds == [joy, calm])
        state.reduce(.emotion(joy))
        #expect(state.draft.emotionIds == [calm])
        #expect(state.draft.emotionId == calm)
    }

    @Test func aThirdEmotionIsRefused() {
        var state = state(at: .emotion)
        [joy, calm, fear].forEach { state.reduce(.emotion($0)) }
        #expect(state.draft.emotionIds == [joy, calm])
    }

    @Test func threeDomainsInTheOrderTapped() {
        var state = state(at: .domain)
        domains.reversed().forEach { state.reduce(.domain($0)) }
        #expect(state.draft.domainIds == [domains[3], domains[2], domains[1]])
    }

    @Test func backErasesNothing() {
        var draft = CompleteDraft()
        draft.valence = .highlightSmall
        draft.emotionIds = [joy, calm]
        draft.domainIds = [domains[0]]
        var state = state(at: .domain, draft)
        for question in [SentenceQuestion.emotion, .polarity, .duration, .duration] {
            state.reduce(.back)
            #expect(state.question == question)
            #expect(state.draft == draft)
        }
    }

    @Test func changingAnAnswerKeepsThePicks() {
        var draft = CompleteDraft()
        draft.valence = .highlightSmall
        draft.emotionIds = [joy, calm]
        var state = state(at: .duration, draft)
        state.reduce(.duration(3))
        state.reduce(.accept)
        state.reduce(.polarity(-1))
        state.reduce(.accept)
        #expect(state.question == .emotion)
        #expect(state.draft.emotionIds == [joy, calm])
    }

    @Test func validatingEmotionsNeedsOneAndLeadsToTheDomains() {
        var state = state(at: .emotion)
        state.reduce(.validate)
        #expect(state.question == .emotion)
        state.reduce(.accept)
        state.reduce(.emotion(joy))
        state.reduce(.validate)
        #expect(state.question == .domain)
        #expect(!state.showsAll)
    }

    @Test func validatingTheDomainListReturnsToTheSentence() {
        var state = state(at: .domain)
        state.reduce(.accept)
        state.reduce(.domain(domains[0]))
        state.reduce(.validate)
        #expect(state.question == .domain)
        #expect(!state.showsAll)
        #expect(state.draft.domainIds == [domains[0]])
    }

    @Test func reopensOnTheFirstUnansweredQuestion() {
        var draft = CompleteDraft()
        #expect(SentenceState(reopening: draft).question == .duration)
        draft.positiveness = 1
        #expect(SentenceState(reopening: draft).question == .duration, "one answered out of order does not hide it")
        draft.intensity = 2
        #expect(SentenceState(reopening: draft).question == .emotion)
        draft.emotionIds = [joy]
        #expect(SentenceState(reopening: draft).question == .domain)
        draft.domainIds = [domains[0]]
        #expect(SentenceState(reopening: draft).question == .domain)
    }

    @Test func threeMinusOneIsQuiet() {
        var state = SentenceState()
        state.reduce(.duration(3))
        state.reduce(.accept)
        state.reduce(.polarity(-1))
        #expect(state.draft.valence?.quietSuccess == true)
    }

    @Test func theFormsEmotionReplacesTheMainOne() {
        var draft = CompleteDraft()
        draft.emotionIds = [joy, calm]
        draft.emotionId = fear
        #expect(draft.emotionIds == [fear, calm])
        draft.emotionId = calm
        #expect(draft.emotionIds == [calm], "the second becoming the main one is not there twice")
    }
}

@Suite("Sentence swipe")
struct SentenceSwipeTests {
    @Test func sixtyPointsUpOrDownCount() {
        #expect(SentenceSwipe(CGSize(width: 0, height: -60)) == .up)
        #expect(SentenceSwipe(CGSize(width: 30, height: 61)) == .down)
    }

    @Test func aShortOrSidewaysDragDoesNothing() {
        #expect(SentenceSwipe(CGSize(width: 0, height: -20)) == nil)
        #expect(SentenceSwipe(CGSize(width: 0, height: 59)) == nil)
        #expect(SentenceSwipe(CGSize(width: 90, height: -70)) == nil)
    }
}

/// The two answers of a line, each in its colour, as the language joins them.
@Suite("Sentence lines")
struct SentenceLinesTests {
    @Test func eachEmotionKeepsItsColour() {
        let line = SentenceLines.list([("calm", .green), ("angry", .orange)])
        #expect(String(line.characters) == ["calm", "angry"].formatted(.list(type: .and)))
        #expect(line.runs.compactMap(\.foregroundColor) == [.green, .orange])
    }

    @Test func aFormInsideTheOtherIsNotTakenForIt() {
        let line = SentenceLines.list([("of joy", .green), ("joy", .orange)])
        #expect(line.runs.compactMap(\.foregroundColor) == [.green, .orange])
    }

    /// Shame's grey is too light on its own tint.
    @Test func smallWordsReadOnTheirTint() throws {
        let row = { (slug: String) in try #require(SentenceFixtures.emotions.first { $0.slug == slug }).palette }
        #expect(try row("ashamed").ink == row("ashamed").shaded)
        #expect(try row("calm").ink == row("calm").primary)
    }
}

/// The line over the full lists.
@Suite("Sentence over a list") @MainActor
struct SentenceOverAListTests {
    /// At the ordinary text size, on the narrowest phone.
    @Test(arguments: [
        (SentenceQuestion.emotion, [[], ["embarrassed"], ["embarrassed", "indifferent"]]),
        (SentenceQuestion.domain, [[], ["friends"], ["friends", "work"], ["health", "selfcare", "spirituality"]])
    ])
    func noPickChangesItsHeight(question: SentenceQuestion, picks: [[String]]) throws {
        let heights = try picks.map { try height(question, $0) }
        #expect((heights.max() ?? 0) - (heights.min() ?? 0) < 0.5, "\(heights)")
    }

    /// A longer sentence takes all the height it needs: nothing is drawn over what is under it.
    @Test(arguments: [DynamicTypeSize.large, .xxxLarge, .accessibility2, .accessibility5])
    func aLongSentenceHasItsWholeHeight(type: DynamicTypeSize) throws {
        for (question, slugs) in [(SentenceQuestion.emotion, ["joyful", "amazed"]),
                                  (.domain, ["health", "selfcare", "spirituality"])] {
            let needed = try height(question, slugs, type: type, page: 3000)
            let given = try height(question, slugs, type: type, page: 300)
            #expect(given >= needed - 0.5, "\(given) for \(needed)")
        }
    }

    /// On a 375 pt phone no French word breaks, and the next text size up would break one.
    @Test func theLineGrowsAsFarAsItsLongestWord() throws {
        let path = try #require(Bundle.main.path(forResource: "fr", ofType: "lproj"))
        let french = try #require(Bundle(path: path))
        let words = (SentenceFixtures.emotions.map { SentenceCopy.emotion($0.slug, name: "", in: french) }
            + SentenceFixtures.domains.map { SentenceCopy.domain($0.slug, name: "", in: french) })
            .flatMap { $0.split(separator: " ") }
        let room = 375 - 2 * (Spacing.lg + 44 + Spacing.sm)
        func widest(_ type: DynamicTypeSize) -> CGFloat {
            let style = SpineType.Style(size: 23, weight: 600, scaling: .text(SpineType.textStyle(forSize: 23)))
            let font = SpineType.resolve(style, dynamicTypeSize: type, legibilityWeight: nil).uiFont
            return words.map { (String($0) as NSString).size(withAttributes: [.font: font]).width }.max() ?? 0
        }
        let cap = SentenceBar.lineCeiling
        let next = try #require(DynamicTypeSize.allCases.first { $0 > cap })
        #expect(widest(cap) <= room, "\(widest(cap)) in \(room)")
        #expect(widest(next) > room, "\(widest(next)) in \(room)")
    }

    private func height(_ question: SentenceQuestion, _ slugs: [String], type: DynamicTypeSize = .large,
                        page: CGFloat = 647) throws -> CGFloat {
        var draft = CompleteDraft()
        let ids = slugs.map(SentenceFixtures.id)
        if question == .emotion { draft.emotionIds = ids } else { draft.domainIds = ids }
        let lines = SentenceLines(draft: draft, emotions: SentenceFixtures.emotions,
                                  domains: SentenceFixtures.domains, isDark: false)
        // As in the sheets: a list shares the height with it.
        var height: CGFloat = 0
        let sheet = VStack(spacing: 0) {
            SentenceBar(line: lines.line(question, size: 23, keepsRoom: true)) {}
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
            ScrollView { Color.clear.frame(height: 2000) }
        }
        .dynamicTypeSize(type)
        let scene = try #require(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let window = UIWindow(windowScene: scene)
        window.frame = CGRect(x: 0, y: 0, width: 375, height: page)
        window.rootViewController = UIHostingController(rootView: sheet)
        window.isHidden = false
        defer { window.isHidden = true }
        window.layoutIfNeeded()
        RunLoop.current.run(until: Date(timeIntervalSinceNow: 0.05))
        return try #require(height > 0 ? height : nil)
    }
}

/// What the page does around its last button and its lists.
@Suite("Sentence page")
struct SentencePageTests {
    @Test func aMomentThatIsGoneLeavesNothingToPress() {
        let gone = PostgrestError(code: "P0002", message: "moment_not_found")
        #expect(!end(failure: SentenceFailure(gone)).takesPress)
        #expect(end(failure: SentenceFailure(URLError(.notConnectedToInternet))).takesPress)
        #expect(end(failure: nil).takesPress)
        #expect(!end(failure: nil, isBusy: true).takesPress)
    }

    @Test func afterAListVoiceOverGoesToTheNewQuestionOrBackToAll() {
        #expect(SentenceView.Focus(closedOn: .domain, openedOn: .emotion) == .question)
        #expect(SentenceView.Focus(closedOn: .emotion, openedOn: .emotion) == .all)
        #expect(SentenceView.Focus(closedOn: .domain, openedOn: .domain) == .all)
    }

    private func end(failure: SentenceFailure?, isBusy: Bool = false) -> SentenceEnd {
        SentenceEnd(label: "See my pebble", isBusy: isBusy, failure: failure) {}
    }
}

@Suite("Written sentence") @MainActor
struct WrittenSentenceTests {
    @Test("every line shows it can be pressed, one with no answer too")
    func underlined() {
        var draft = CompleteDraft()
        draft.intensity = 2
        let lines = SentenceLines(draft: draft, emotions: [], domains: [], isDark: false)
        #expect(lines.link(.domain, size: 24).underlinesStem)
        #expect(!lines.link(.duration, size: 24).underlinesStem, "its answer is")
        #expect(!lines.line(.domain, size: 24).underlinesStem, "nothing to press")
    }
}
