#if DEBUG
import SwiftUI
import os

/// The month's cover in the lab (#1934), Settings → Developer: the card at the sizes the app gives it, over
/// months made up here. No network. Verbatim text throughout.
///
/// `--cover` opens it at launch in place of the app, with `--cover-people 0|1|3|5|9`,
/// `--cover-pebbles 1|24|60`, `--cover-names usual|full351|full369|scripts`,
/// `--cover-card 351x440|369x640|416x740`, `--cover-text usual|larger|accessibility`,
/// `--cover-unloaded` for moments not yet loaded, `--cover-bare` for the card without the controls, and
/// `--night`. `--cover-intro` plays the opening at launch, everything drawn anew.
/// `--cover-measure` says what it costs, on screen, in the log and in Documents/cover-measures.txt.
/// `--cover-deck` shows the harness's October whole in place of the card, as the Path does.
struct CoverBench: View {
    static var isAsked: Bool { ProcessInfo.processInfo.arguments.contains("--cover") }

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "bench")

    @State private var people: Int
    @State private var names: CoverBenchMonth.Names
    @State private var pebbles: Int
    @State private var card: Card
    @State private var text: TextSize
    @State private var loaded: Bool
    @State private var night: Bool
    /// Raised to have everything drawn again.
    @State private var round = 0
    @State private var clock = ""
    /// What the last measure found, a line a case; nil when none was asked for.
    @State private var measured: String?
    @State private var meter = CoverMeter()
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
        _names = State(initialValue: asked("--cover-names").flatMap(CoverBenchMonth.Names.init) ?? .usual)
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
            let arguments = ProcessInfo.processInfo.arguments
            if arguments.contains("--cover-measure") { return await measure() }
            guard arguments.contains("--cover-intro") else { return }
            forget()
            play()
        }
        .task(id: "\(round) \(pebbles) \(night) \(card)") { await time() }
    }

    private var cover: some View {
        let month = CoverBenchMonth(people: people, pebbles: pebbles, loaded: loaded, named: names)
        return MonthCoverCard(wrap: month.wrap, cover: month.cover, lookups: month.lookups)
    }

    private var controls: some View {
        VStack(spacing: 6) {
            picker("People", $people, [0, 1, 3, 5, 9]) { "\($0)" }
            picker("Names", $names, CoverBenchMonth.Names.allCases) { $0.rawValue }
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
                Button { Task { await measure() } } label: { Text(verbatim: "Measure") }
                Spacer()
                Text(verbatim: clock).monospacedDigit()
            }
            .font(.footnote)
            if let measured {
                Text(verbatim: measured).font(.caption2.monospaced()).textSelection(.enabled)
            }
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

    /// Plays the opening with 24 and 60 stones, everything drawn anew then kept: how long it waits before its
    /// first frame, when its last stone was drawn after that, its longest frame, its late frames, and the memory
    /// it takes above rest.
    private func measure() async {
        measured = ""
        defer { meter.stop() }
        for count in [24, 60] {
            pebbles = count
            for kept in [false, true] {
                intro = nil
                round += 1
                if !kept { forget() }
                try? await Task.sleep(for: .seconds(1))
                let rest = CoverMeter.footprint(), start = ContinuousClock.now
                meter.start()
                play()
                while intro?.isPlaying(.cover) == false, ContinuousClock.now - start < .seconds(5) {
                    try? await Task.sleep(for: .milliseconds(4))
                }
                let waited = Int((ContinuousClock.now - start) / .milliseconds(1))
                let before = Int((meter.longest * 1000).rounded())
                meter.restartFrames()
                let started = ContinuousClock.now
                var last = (drawn: StonePictures.shared.tally.drawn, at: started)
                while intro?.isPlaying(.cover) == true {
                    try? await Task.sleep(for: .milliseconds(20))
                    let drawn = StonePictures.shared.tally.drawn
                    if drawn > last.drawn { last = (drawn, .now) }
                }
                meter.stop()
                measured? += "\(count) \(kept ? "kept" : "new "): wait \(waited) ms (frame \(before)), "
                    + "stones \(Int((last.at - started) / .milliseconds(1))) ms, "
                    + "longest \(Int((meter.longest * 1000).rounded())) ms, late \(meter.late)/\(meter.frames), "
                    + "+\(Int(meter.memory - rest)) MB\n"
            }
        }
        Self.logger.notice("cover measures\n\(measured ?? "", privacy: .public)")
        let file = URL.documentsDirectory.appending(path: "cover-measures.txt")
        do { try measured?.write(to: file, atomically: true, encoding: .utf8) } catch {
            Self.logger.error("cover measures not written: \(error.localizedDescription, privacy: .public)")
        }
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
