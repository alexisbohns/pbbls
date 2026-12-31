import SwiftUI

/// The button after the last question.
struct SentenceEnd {
    let label: LocalizedStringResource
    var isBusy = false
    /// Stays shown until a press succeeds.
    var failure: SentenceFailure?
    let press: () -> Void

    /// Not while a press is under way, nor once there is nothing left to try.
    var takesPress: Bool { !isBusy && failure?.canRetry != false }
}

struct SentenceActions {
    /// An answer to one of the first two questions: seen, then the question leaves.
    let answer: (SentenceState.Action) -> Void
    let send: (SentenceState.Action) -> Void
    /// The list's sheet was pulled down.
    let closeAll: () -> Void
    let back: () -> Void
    let close: () -> Void
}

/// Four questions, one at a time (spec F17 to F22), and the full list behind the last two. Holds no
/// answer: the rules are `SentenceState`'s, the clock and the draft its owner's. Nothing here shows
/// the stone.
struct SentenceView: View {
    enum Focus {
        case question, all

        /// Where VoiceOver goes once a full list has left.
        init(closedOn question: SentenceQuestion, openedOn opener: SentenceQuestion) {
            self = question == opener ? .all : .question
        }
    }

    let state: SentenceState
    /// Someone is noted on the moment: the domains start with them (F19).
    let withPeople: Bool
    /// The moment's name.
    let name: String?
    /// Who was there, beside the name.
    var people: [UUID] = []
    /// The first question here: nothing is shown before it, and Back from it leaves.
    var opensAt = SentenceQuestion.duration
    let end: SentenceEnd
    let actions: SentenceActions

    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(ReferenceDataService.self) private var refs
    @Environment(\.colorScheme) private var scheme
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// The cells on screen, which no pick moves.
    @State private var emotionCells: SentenceChoices.ShownCells?
    @State private var domainCells: SentenceChoices.ShownCells?
    /// The question on screen; while it changes, still the one before: which way the next one comes.
    @State private var cameFrom: SentenceQuestion?
    @State private var isLoadingAgain = false
    /// The question whose full list is up, until that list has left the screen.
    @State private var listOpener: SentenceQuestion?
    @AccessibilityFocusState private var focus: Focus?

    private var emotions: [EmotionWithPalette] { Array(palettes.byEmotionId.values) }
    private var previousQuestion: SentenceQuestion? {
        state.question == opensAt ? nil : state.question.previous
    }
    private var lines: SentenceLines {
        SentenceLines(draft: state.draft, emotions: emotions, domains: refs.domains, isDark: scheme == .dark)
    }

    var body: some View {
        VStack(spacing: 0) {
            SentenceBar(name: name, souls: people.compactMap { id in refs.souls.first { $0.id == id } },
                        onBack: actions.back, onClose: previousQuestion == nil ? nil : actions.close)
            ZStack {
                page
                    .id(state.question)
                    .transition(arrival)
            }
            .animation(reduceMotion ? .easeInOut(duration: 0.3) : .timingCurve(0.2, 0.8, 0.2, 1, duration: 0.42),
                       value: state.question)
            .clipped()
        }
        .accessibilityAction(.escape, actions.back)
        .sheet(item: list, onDismiss: focusAfterList) { question in
            Group {
                if question == .emotion {
                    AllEmotionsSheet(lines: lines, name: name, rows: emotions, send: actions.send)
                } else {
                    AllDomainsSheet(lines: lines, rows: refs.domains, withPeople: withPeople, send: actions.send)
                }
            }
            .presentationDetents([.large])
            .presentationDragIndicator(.visible)
            .presentationBackground(Color.pebbles.surface)
        }
        .onChange(of: shownEmotions, initial: true) { emotionCells = $1 }
        .onChange(of: shownDomains, initial: true) { domainCells = $1 }
        .onChange(of: state.question, initial: true) { cameFrom = $1 }
        .onChange(of: state.showsAll) { if state.showsAll { listOpener = state.question } }
        .onChange(of: isMissing) { if !isMissing, isLoadingAgain { focus = .question } }
        .onChange(of: end.failure) { _, failure in
            if let failure { AccessibilityNotification.Announcement(failure.message).post() }
        }
        // The question is read out as it comes; after a list, once that list has left.
        .task(id: state.question) {
            focus = nil
            try? await Task.sleep(for: .milliseconds(450))
            if !Task.isCancelled, listOpener == nil { focus = .question }
        }
    }

    private var list: Binding<SentenceQuestion?> {
        Binding(get: { state.showsAll ? state.question : nil }, set: { if $0 == nil { actions.closeAll() } })
    }

    private func focusAfterList() {
        guard let opener = listOpener else { return }
        listOpener = nil
        // Not `state`: the sheet keeps this action as it was while the list was up, `state` included.
        focus = Focus(closedOn: cameFrom ?? opener, openedOn: opener)
    }

    // MARK: - One question

    private var page: some View {
        VStack(spacing: 0) {
            if typeSize.isAccessibilitySize {
                // Everything scrolls, "All" included: two buttons this tall would leave no room above them.
                ScrollView {
                    VStack(spacing: Spacing.xl) {
                        previous
                        question
                        hint
                        VStack(spacing: Spacing.lg) {
                            answers
                            if !isFigures { allButton }
                        }
                        .padding(.horizontal, 20)
                    }
                    .padding(.bottom, Spacing.lg)
                    .frame(maxWidth: .infinity)
                }
                .scrollBounceBehavior(.basedOnSize)
            } else {
                // Equal shares above and below keep the question in the middle.
                VStack(spacing: Spacing.sm) {
                    previous.frame(maxHeight: .infinity, alignment: .top)
                    question
                    hint.frame(maxHeight: .infinity, alignment: .top)
                }
                .padding(.horizontal, 20)
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
                .highPriorityGesture(swipe)
                if isFigures {
                    // As tall as the ten answers of the next questions, so the question keeps its place;
                    // half the page at most.
                    answers
                        .padding(.horizontal, Spacing.md)
                        .frame(minHeight: 112, maxHeight: 370, alignment: .bottom)
                        .contentShape(Rectangle())
                        .highPriorityGesture(swipe)
                } else {
                    grabber
                    ViewThatFits(in: .vertical) {
                        answers.padding(.horizontal, 20).highPriorityGesture(swipe)
                        // Too short a page: the answers scroll, and only the question takes a swipe.
                        ScrollView { answers.padding(.horizontal, 20) }
                    }
                    .frame(minHeight: 104)
                    .layoutPriority(1)
                }
            }
            if isFigures { Color.clear.frame(height: Spacing.sm) } else { bottomBar }
        }
    }

    private var isFigures: Bool { state.question.rawValue < SentenceQuestion.emotion.rawValue }

    @ViewBuilder
    private var previous: some View {
        if let previous = previousQuestion {
            Button(action: actions.back) {
                lines.line(previous, size: 24, isPast: true)
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(SentencePressStyle())
            .modifier(ArrivingOffset(distance: 96))
            .accessibilityHint(Text("Previous question"))
            .padding(.top, 6)
        } else {
            Color.clear.frame(height: 1)
        }
    }

    private var question: some View {
        lines.line(state.question, size: 34)
            .accessibilityAddTraits(.isHeader)
            .accessibilityFocused($focus, equals: .question)
            .modifier(ArrivingOffset(distance: 64))
    }

    /// Until the second emotion: the first alone would not say that another tap adds one.
    @ViewBuilder
    private var hint: some View {
        Group {
            if state.question == .emotion, state.draft.emotionIds.count < CompleteDraft.emotionCap {
                Text("one, or two if you like")
            } else if state.question == .domain, state.draft.domainIds.isEmpty {
                Text("up to three")
            } else {
                Color.clear.frame(height: 1)
            }
        }
        .pebblesFont(.callout)
        .foregroundStyle(Color.pebbles.onSurfaceVariant)
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
    }

    private var grabber: some View {
        Capsule()
            .fill(Color.pebbles.outlineVariant)
            .frame(width: 38, height: 4)
            .padding(.bottom, Spacing.sm)
            .accessibilityHidden(true)
    }

    // MARK: - Its answers

    @ViewBuilder
    private var answers: some View {
        switch state.question {
        case .duration:
            SentenceFigures(question: .duration, picked: state.draft.intensity) { actions.answer(.duration($0)) }
        case .polarity:
            SentenceFigures(question: .polarity, picked: state.draft.positiveness) { actions.answer(.polarity($0)) }
        case .emotion:
            if emotions.isEmpty { missing(isEmotion: true) } else {
                EmotionCells(rows: shownEmotions.cells.compactMap { slug in emotions.first { $0.slug == slug } },
                             picked: state.draft.emotionIds) { actions.send(.emotion($0)) }
            }
        case .domain:
            if refs.domains.isEmpty { missing(isEmotion: false) } else {
                DomainCells(rows: shownDomains.cells.compactMap { slug in refs.domains.first { $0.slug == slug } },
                            picked: state.draft.domainIds) { actions.send(.domain($0)) }
            }
        }
    }

    private var shownEmotions: SentenceChoices.ShownCells {
        let ten = SentenceChoices.tenEmotions(intensity: state.draft.intensity ?? SentenceState.paleDuration,
                                              positiveness: state.draft.positiveness ?? SentenceState.palePolarity)
        return shown(emotionCells, ten, picked: lines.emotions.map(\.slug))
    }

    private var shownDomains: SentenceChoices.ShownCells {
        shown(domainCells, SentenceChoices.tenDomains(withPeople: withPeople), picked: lines.domains.map(\.slug))
    }

    private func shown(_ cells: SentenceChoices.ShownCells?, _ ten: [String],
                       picked: [String]) -> SentenceChoices.ShownCells {
        var cells = cells ?? SentenceChoices.ShownCells(ten, picked: picked)
        cells.update(ten, picked: picked)
        return cells
    }

    /// The question on screen has nothing to choose from.
    private var isMissing: Bool {
        switch state.question {
        case .duration, .polarity: false
        case .emotion: emotions.isEmpty
        case .domain: refs.domains.isEmpty
        }
    }

    private func missing(isEmotion: Bool) -> some View {
        Group {
            if isEmotion ? palettes.didFinishLoading : refs.didFinishLoading {
                KeptNotice(text: isEmotion ? String(localized: "The emotions couldn't be loaded.")
                               : String(localized: "The domains couldn't be loaded."),
                           action: "Retry", isRunning: isLoadingAgain, onAction: loadAgain)
            } else {
                Text("Loading…").pebblesFont(.subhead).foregroundStyle(Color.pebbles.onSurfaceVariant)
            }
        }
        .frame(maxWidth: .infinity, minHeight: 200)
    }

    /// One press reads both: offline, they fail together.
    private func loadAgain() {
        guard !isLoadingAgain else { return }
        isLoadingAgain = true
        Task {
            async let emotions: Void = palettes.hasLoaded ? () : palettes.load()
            async let domains: Void = refs.domains.isEmpty ? refs.load() : ()
            _ = await (emotions, domains)
            isLoadingAgain = false
        }
    }

    // MARK: - The buttons

    private var bottomBar: some View {
        VStack(spacing: Spacing.sm) {
            if state.question == .domain, let failure = end.failure {
                KeptNotice(text: failure.message, action: failure.canRetry ? "Retry" : nil, isRunning: end.isBusy,
                           onAction: end.press)
            }
            HStack(spacing: Spacing.sm) {
                if !typeSize.isAccessibilitySize { allButton }
                if state.question == .emotion {
                    Button { actions.send(.validate) } label: { Text("Validate") }
                        .buttonStyle(PebblesPrimaryButtonStyle())
                        .disabled(state.draft.emotionIds.isEmpty)
                } else {
                    Button(action: end.press) {
                        Text(end.label).multilineTextAlignment(.center).minimumScaleFactor(0.75)
                    }
                    .buttonStyle(PebblesPrimaryButtonStyle(isLoading: end.isBusy))
                    .disabled(!state.draft.isComplete || !end.takesPress)
                    // While it works, the spinner takes the words' place.
                    .accessibilityLabel(Text(end.label))
                }
            }
            .pebblesFont(.headline)
        }
        .padding(.horizontal, 20)
        .padding(.top, Spacing.md)
        .padding(.bottom, Spacing.sm)
    }

    private var allButton: some View {
        Button { actions.send(.accept) } label: {
            Text(state.question == .emotion ? LocalizedStringResource("sentence.all.emotion")
                 : LocalizedStringResource("sentence.all.domain"))
        }
        .buttonStyle(SentenceQuietButtonStyle())
        .disabled(isMissing)
        .accessibilityFocused($focus, equals: .all)
    }

    // MARK: - Moving between questions

    /// The page before fades; this one's lines slide in, from below going on, from above going back.
    private var arrival: AnyTransition {
        guard !reduceMotion else { return .opacity }
        let isBack = cameFrom.map { state.question.rawValue < $0.rawValue } ?? false
        return .asymmetric(
            insertion: .opacity.combined(with: .modifier(active: Arrival(offset: isBack ? -1 : 1),
                                                         identity: Arrival(offset: 0))),
            removal: .opacity)
    }

    /// Up goes on, or opens the full list. Down goes back, and never leaves: on the first question it
    /// does nothing.
    private var swipe: some Gesture {
        DragGesture(minimumDistance: 20).onEnded { drag in
            switch SentenceSwipe(drag.translation) {
            case .up: if !isMissing { actions.send(.accept) }
            case .down: if previousQuestion != nil { actions.back() }
            case nil: break
            }
        }
    }
}

/// A swipe is at least 60 points, and more up or down than sideways.
enum SentenceSwipe {
    case up, down

    init?(_ translation: CGSize) {
        guard abs(translation.height) >= 60, abs(translation.height) > abs(translation.width) else { return nil }
        self = translation.height < 0 ? .up : .down
    }
}

private struct ArrivalKey: EnvironmentKey {
    static let defaultValue: CGFloat = 0
}

private extension EnvironmentValues {
    /// How far a page's lines are from their place, 0 once there.
    var sentenceArrival: CGFloat {
        get { self[ArrivalKey.self] }
        set { self[ArrivalKey.self] = newValue }
    }
}

private struct Arrival: ViewModifier {
    let offset: CGFloat
    func body(content: Content) -> some View { content.environment(\.sentenceArrival, offset) }
}

private struct ArrivingOffset: ViewModifier {
    let distance: CGFloat
    @Environment(\.sentenceArrival) private var arrival
    func body(content: Content) -> some View { content.offset(y: arrival * distance) }
}
