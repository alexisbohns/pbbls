#if DEBUG
import SwiftUI

/// The month's cover in the lab (#1934), Settings → Developer: the card at the sizes the app gives it, over
/// months made up here. No network. Verbatim text throughout.
///
/// `--cover` opens it at launch in place of the app, with `--cover-people 0|1|3|5|9`,
/// `--cover-pebbles 1|24|60`, `--cover-card 351x440|369x640|416x740`, `--cover-text usual|larger|accessibility`,
/// `--cover-unloaded` for moments not yet loaded, `--cover-bare` for the card without the controls, and
/// `--night`. `--cover-intro` plays the opening at launch, everything drawn anew.
/// `--cover-deck` shows the harness's October whole in place of the card, as the Path does.
struct CoverBench: View {
    static var isAsked: Bool { ProcessInfo.processInfo.arguments.contains("--cover") }

    @State private var people: Int
    @State private var pebbles: Int
    @State private var card: Card
    @State private var text: TextSize
    @State private var loaded: Bool
    @State private var night: Bool
    /// Raised to have everything drawn again.
    @State private var round = 0
    @State private var clock = ""
    /// The opening being played; nil shows the cover settled.
    @State private var intro: IntroClock?
    private let bare: Bool

    enum Card: String, CaseIterable {
        case small = "351x440", phone = "369x640", large = "416x740"

        var size: CGSize {
            switch self {
            case .small: CGSize(width: 351, height: 440)
            case .phone: CGSize(width: 369, height: 640)
            case .large: CGSize(width: 416, height: 740)
            }
        }
    }

    enum TextSize: String, CaseIterable {
        case usual, larger, accessibility

        var size: DynamicTypeSize {
            switch self {
            case .usual: .large
            case .larger: .xxxLarge
            case .accessibility: .accessibility3
            }
        }
    }

    init() {
        let arguments = ProcessInfo.processInfo.arguments
        func asked(_ name: String) -> String? {
            arguments.firstIndex(of: name).flatMap { arguments.indices.contains($0 + 1) ? arguments[$0 + 1] : nil }
        }
        _people = State(initialValue: asked("--cover-people").flatMap(Int.init) ?? 9)
        _pebbles = State(initialValue: asked("--cover-pebbles").flatMap(Int.init) ?? 24)
        _card = State(initialValue: asked("--cover-card").flatMap(Card.init) ?? .phone)
        _text = State(initialValue: asked("--cover-text").flatMap(TextSize.init) ?? .usual)
        _loaded = State(initialValue: !arguments.contains("--cover-unloaded"))
        _night = State(initialValue: arguments.contains("--night"))
        bare = arguments.contains("--cover-bare")
    }

    var body: some View {
        if ProcessInfo.processInfo.arguments.contains("--cover-deck") {
            deck
        } else {
            bench
        }
    }

    @ViewBuilder
    private var deck: some View {
        if let october = SpineFixtureMonth.october {
            MonthPage(wrap: october, lookups: SpineFixtureMonth.lookups(october), isFocused: true,
                      returnFocus: .constant(nil), onWeek: { _ in }, onOpen: { _ in },
                      intro: IntroContext(ledger: IntroLedger(), haptics: IntroHaptics.shared))
                .padding(.vertical, 60)
                .background(Color.pebbles.surface.ignoresSafeArea())
                .preferredColorScheme(night ? .dark : .light)
                .dynamicTypeSize(text.size)
        }
    }

    private var bench: some View {
        VStack(spacing: 8) {
            if !bare { controls }
            GeometryReader { room in
                let size = card.size
                // A card too big for this phone is shown smaller, its cloth and stones laid out at its own size.
                let fit = min(1, room.size.width / (size.width + 6), room.size.height / (size.height + 12))
                cover
                    .environment(\.introClock, intro)
                    .id(round)
                    .frame(width: size.width, height: size.height)
                    .dynamicTypeSize(text.size)
                    .scaleEffect(fit)
                    .position(x: room.size.width / 2, y: room.size.height / 2)
            }
        }
        .padding(.top, 8)
        .background(Color.pebbles.surface.ignoresSafeArea())
        .preferredColorScheme(night ? .dark : .light)
        .task {
            guard ProcessInfo.processInfo.arguments.contains("--cover-intro") else { return }
            forget()
            play()
        }
        .task(id: "\(round) \(pebbles) \(night) \(card)") { await time() }
    }

    private var cover: some View {
        let month = CoverBenchMonth(people: people, pebbles: pebbles, loaded: loaded)
        return MonthCoverCard(wrap: month.wrap, cover: month.cover, lookups: month.lookups)
    }

    private var controls: some View {
        VStack(spacing: 6) {
            picker("People", $people, [0, 1, 3, 5, 9]) { "\($0)" }
            picker("Pebbles", $pebbles, [1, 24, 60]) { "\($0)" }
            picker("Card", $card, Card.allCases) { $0.rawValue }
            picker("Text", $text, TextSize.allCases) { $0.rawValue }
            HStack {
                Toggle(isOn: $loaded) { Text(verbatim: "Moments loaded") }
                Toggle(isOn: $night) { Text(verbatim: "Dark") }.fixedSize()
            }
            .font(.footnote)
            HStack {
                Button { play() } label: { Text(verbatim: "Play") }
                Button {
                    forget()
                    play()
                } label: { Text(verbatim: "Draw again and play") }
                Spacer()
                Text(verbatim: clock).monospacedDigit()
            }
            .font(.footnote)
        }
        .dynamicTypeSize(...DynamicTypeSize.large)
        .padding(.horizontal)
    }

    /// Forgets the kept pictures, as after an install.
    private func forget() {
        StonePictures.shared.forget()
        StonePictures.shared.sessionStarted()
        ClothPictures.shared.forget()
        ClothPictures.shared.sessionStarted()
    }

    /// The month's opening, as the deck plays it.
    private func play() {
        intro?.isActive = false
        let clock = IntroClock(month: CalendarMonth(year: 2026, month: 10), order: [.cover], ledger: IntroLedger(),
                               haptics: IntroHaptics.shared)
        clock.isActive = true
        clock.show(.cover)
        intro = clock
        round += 1
    }

    /// How long the stones took to be drawn, until none has come for two seconds.
    private func time() async {
        let start = ContinuousClock.now, before = StonePictures.shared.tally.drawn
        var last = (drawn: 0, at: start)
        clock = ""
        while !Task.isCancelled, ContinuousClock.now - last.at < .seconds(2) {
            try? await Task.sleep(for: .milliseconds(20))
            let drawn = StonePictures.shared.tally.drawn - before
            if drawn > last.drawn { last = (drawn, .now) }
        }
        guard !Task.isCancelled else { return }
        clock = last.drawn == 0 ? "kept" : "\(last.drawn) stones in \(Int((last.at - start) / .milliseconds(1))) ms"
    }

    private func picker<Value: Hashable>(
        _ title: String, _ value: Binding<Value>, _ values: [Value], name: @escaping (Value) -> String
    ) -> some View {
        Picker(selection: value) {
            ForEach(values, id: \.self) { Text(verbatim: name($0)).tag($0) }
        } label: {
            Text(verbatim: title)
        }
        .pickerStyle(.segmented)
    }
}
#endif
