#if DEBUG
import SwiftUI

/// The band of people under an opened pebble (#1966), in the lab, Settings → Developer: each of the six objects,
/// drawn as the page draws it, over its band. No network. Verbatim text throughout.
///
/// `--band` opens it at launch in place of the app, with `--band-people 0|1|2|3|4|6|12|60`,
/// `--band-object classic|instant|old-print|tag|telegram|cassette`, `--band-no-photo`,
/// `--band-stitch back|stem|satin|mix`,
/// `--band-scripts` for Chinese and Arabic names among the others, `--band-night`, `--band-rtl`,
/// `--band-text usual|larger|accessibility`,
/// `--band-bare` for the page without the controls, and `--band-play` to play the opening at launch.
/// `--band-hard` puts the nine difficult drawings on the band: the package's `golden/inputs.json`, copied to
/// `Documents/golden` as for the cloth bench.
struct PebbleBandBench: View {
    static var isAsked: Bool { ProcessInfo.processInfo.arguments.contains("--band") }

    /// Everyone's stitch, or one of each in turn.
    private enum Sewing: String, CaseIterable {
        case back, stem, satin, mix

        func stitch(_ number: Int) -> ClothBand.Stitch {
            ClothBand.Stitch(rawValue: rawValue) ?? ClothBand.Stitch.allCases[number % ClothBand.Stitch.allCases.count]
        }
    }

    private static let names = [
        "Mara", "Alexandre", "Grand-Maman", "Elio", "Béa", "Bruno",
        "Jules", "Inès", "Maximilienne", "Zoé", "Bartholomé", "Marguerite"
    ]
    /// Among these, the names the font writes, since the thread's alphabet lacks their signs.
    private static let scripts = [
        "Mara", "李娜", "Alexandre", "محمد", "Zoé", "王小明",
        "Elio", "فاطمة", "Grand-Maman", "张伟", "Béa", "عبد الله"
    ]
    private static let drawings = SpineFixtureMarks.strokes.sorted { $0.key < $1.key }.map(\.value)
    private static let difficult = ["trait", "point", "fouillis", "mot", "coin", "spirale", "long", "points", "epais"]

    @State private var count: Int
    @State private var slug: String
    @State private var photo: Bool
    @State private var sewing: Sewing
    @State private var text: CoverBench.TextSize
    @State private var night: Bool
    @State private var rightToLeft: Bool
    @State private var hard: Bool
    @State private var foreign: Bool
    /// Off to see them arrive after the band is drawn: it changes once, with nothing between.
    @State private var drawn = true
    /// The opening, as the host's: the object's flight and what fades in under it.
    @State private var flight = 1.0
    @State private var chrome = 1.0
    @State private var rest: CGRect?
    /// Nil without the package's drawings.
    private let difficultPeople: [PebbleBand.Person]?
    private let bare: Bool

    init() {
        let arguments = ProcessInfo.processInfo.arguments
        func asked(_ name: String) -> String? {
            arguments.firstIndex(of: name).flatMap { arguments.indices.contains($0 + 1) ? arguments[$0 + 1] : nil }
        }
        _count = State(initialValue: asked("--band-people").flatMap(Int.init) ?? 6)
        _slug = State(initialValue: asked("--band-object") ?? ClassicObject.slug)
        _photo = State(initialValue: !arguments.contains("--band-no-photo"))
        _sewing = State(initialValue: asked("--band-stitch").flatMap(Sewing.init) ?? .back)
        _text = State(initialValue: asked("--band-text").flatMap(CoverBench.TextSize.init) ?? .usual)
        _night = State(initialValue: arguments.contains("--band-night"))
        _rightToLeft = State(initialValue: arguments.contains("--band-rtl"))
        _foreign = State(initialValue: arguments.contains("--band-scripts"))
        _hard = State(initialValue: arguments.contains("--band-hard"))
        bare = arguments.contains("--band-bare")
        difficultPeople = Self.loadDifficult()
    }

    var body: some View {
        VStack(spacing: 8) {
            if !bare { controls }
            GeometryReader { room in
                ScrollView {
                    page(width: room.size.width)
                        .padding(.top, 8)
                        .padding(.bottom, 32)
                }
                .scrollClipDisabled()
                .dynamicTypeSize(text.size)
                .environment(\.layoutDirection, rightToLeft ? .rightToLeft : .leftToRight)
            }
        }
        .background(Color.pebbles.surface.ignoresSafeArea())
        .preferredColorScheme(night ? .dark : .light)
        .environment(\.spineSnapSource, MomentObjectLabPhotos.source)
        .environment(CardFrameRegistry?.none)
        .task {
            ObjectGrain.prewarm()
            if ProcessInfo.processInfo.arguments.contains("--band-play") { await play() }
        }
    }

    private func page(width: CGFloat) -> some View {
        VStack(spacing: 0) {
            object(width: CardLayout.cardWidth(available: width))
                .modifier(FlightEffect(progress: flight, slot: rest.map(slot), rest: rest))
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { rest = $0 }
                // Over the band, with its own shadow.
                .zIndex(1)
            PebbleBandView(people: people)
                .padding(.top, -PebbleBand.overlap)
                .opacity(chrome)
            Text(verbatim: hard && difficultPeople == nil
                ? "Nothing to draw: copy packages/cloth/golden/inputs.json to Documents/golden."
                : "The note stands here, and does not move.")
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .padding(.top, CardLayout.blocksGap)
                .opacity(chrome)
        }
        .frame(width: width)
    }

    /// The object as the held card draws it, over one of the lab's moments it can draw.
    @ViewBuilder
    private func object(width: CGFloat) -> some View {
        let type = MomentObjects.registered(slug) ?? ClassicObject.self
        let charge = MomentObjectLabCharge.positive
        let samples = MomentObjectLabSample.allCases.filter { sample in
            let moment = sample.moment(charge: charge, skin: type.slug)
            return type.needs.met(by: MomentObjectSnapshot(summary: moment, ratio: sample.ratio))
        }
        if let sample = samples.first(where: { $0.hasPhoto == photo }) ?? samples.first,
           let detail = MomentDetail(seed: sample.moment(charge: charge, skin: type.slug)),
           let pebble = detail.pebble {
            PebbleCard(detail: detail, pebble: pebble, palette: charge.palette, families: charge.families,
                       ratio: sample.ratio, width: width, soulGlyphs: MomentObjectLabSample.soulGlyphs,
                       soulOrder: [], model: type)
                .id("\(type.slug) \(sample.rawValue)")
        }
    }

    private var people: [PebbleBand.Person] {
        if hard {
            return (difficultPeople ?? []).enumerated().map { number, person in
                var person = person
                person.stitch = sewing.stitch(number)
                return person
            }
        }
        return (0..<count).map { number in
            let known = foreign ? Self.scripts : Self.names
            let turn = number / known.count
            let name = known[number % known.count] + (turn > 0 ? " \(turn + 1)" : "")
            return PebbleBand.Person(
                id: "\(number)", name: name, strokes: drawn ? Self.drawings[number % Self.drawings.count] : nil,
                stitch: sewing.stitch(number))
        }
    }

    private static func loadDifficult() -> [PebbleBand.Person]? {
        guard let inputs = try? ClothBenchInputs.load(from: ClothBench.inputsURL) else { return nil }
        return try? difficult.map { PebbleBand.Person(id: $0, name: $0, strokes: try inputs.drawing($0)) }
    }

    /// Where the object flies from: a card of the Path, lower and to one side.
    private func slot(_ rest: CGRect) -> CGRect {
        CGRect(x: rest.minX + rest.width * 0.3, y: rest.minY + 260,
               width: rest.width * 0.55, height: rest.height * 0.55)
    }

    /// The opening with `HeldCardHost`'s own times.
    private func play() async {
        flight = 0
        chrome = 0
        try? await Task.sleep(for: .seconds(1))
        withAnimation(.spring(duration: 0.45, bounce: 0)) { flight = 1 }
        withAnimation(.easeOut(duration: 0.27).delay(0.18)) { chrome = 1 }
    }

    private var controls: some View {
        VStack(spacing: 6) {
            picker("Object", $slug, MomentObjects.all.map { $0.slug }) { $0 }
            picker("People", $count, [0, 1, 2, 3, 4, 6, 12, 60]) { "\($0)" }
            picker("Stitch", $sewing, Sewing.allCases) { $0.rawValue }
            picker("Text", $text, CoverBench.TextSize.allCases) { $0.rawValue }
            HStack {
                Toggle(isOn: $photo) { Text(verbatim: "Photo") }
                Toggle(isOn: $night) { Text(verbatim: "Dark") }
                Toggle(isOn: $rightToLeft) { Text(verbatim: "RTL") }
            }
            HStack {
                Toggle(isOn: $drawn) { Text(verbatim: "Drawings") }
                Toggle(isOn: $hard) { Text(verbatim: "Difficult") }
                Toggle(isOn: $foreign) { Text(verbatim: "Scripts") }
                Button { Task { await play() } } label: { Text(verbatim: "Play") }
            }
        }
        .font(.footnote)
        .dynamicTypeSize(...DynamicTypeSize.large)
        .padding(.horizontal)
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
