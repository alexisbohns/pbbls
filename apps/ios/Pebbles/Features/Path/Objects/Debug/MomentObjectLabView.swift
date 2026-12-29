#if DEBUG
import SwiftUI

/// Settings → Developer → Moment objects: every registered card model over a
/// few fixed moments, each drawn twice, as the Path draws it (the Spine card at
/// a mid intensity in this phone's column) and as the opened page draws it (the
/// held card's recto at its width). Both go through the app's own hosts
/// (`SpineCard`, `CardRecto`, in its shell for a model that wears one), each
/// given the listed model, so the lab shows what the app shows and a model
/// draws as itself whatever the sample's skin.
/// A model whose needs a moment does not meet stands as a greyed slot with
/// the reason (the hosts would draw `classic` in its place).
/// Fixed data, no network: the photos are drawn in code
/// (`MomentObjectLabPhotos`). Verbatim text throughout, so nothing reaches the
/// string catalogue.
struct MomentObjectLabView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var sample: MomentObjectLabSample = .portrait
    @State private var charge: MomentObjectLabCharge = .positive
    /// The moment before it became a pebble: every model drawn without its mark.
    @State private var unsealed = false
    /// How far the mark has landed (`PebbleMarkLanding`), 1 laid.
    @State private var landing = 1.0
    /// The card picker over the selected sample (`MomentObjectLabPicker`).
    @State private var picker: MomentObjectLabPicker?

    var body: some View {
        NavigationStack {
            GeometryReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: Spacing.md) {
                        Picker(selection: $sample) {
                            ForEach(MomentObjectLabSample.allCases) { Text(verbatim: $0.label).tag($0) }
                        } label: { Text(verbatim: "Moment") }
                        .pickerStyle(.menu)
                        Picker(selection: $charge) {
                            ForEach(MomentObjectLabCharge.allCases) { Text(verbatim: $0.rawValue).tag($0) }
                        } label: { Text(verbatim: "Charge") }
                        .pickerStyle(.segmented)
                        Toggle(isOn: $unsealed) { Text(verbatim: "Unsealed") }
                        HStack {
                            Text(verbatim: "Landing")
                            Slider(value: $landing, in: 0...1)
                            Text(verbatim: String(format: "%.2f", landing))
                                .font(.caption.monospacedDigit())
                        }
                        .disabled(unsealed)
                    }
                    .padding(.horizontal, CardLayout.pageMargin)
                    MomentObjectLabContent(sample: sample, charge: charge, width: proxy.size.width,
                                           unsealed: unsealed, landing: landing)
                    formsSection(width: proxy.size.width)
                }
            }
            .background(Color.pebbles.surface)
            .task { ObjectGrain.prewarm() }
            .navigationTitle(Text(verbatim: "Moment objects"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Text(verbatim: "Close") }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button { picker = MomentObjectLabPicker(sample: sample, charge: charge) } label: {
                        Text(verbatim: "Picker")
                    }
                }
            }
            .sheet(item: $picker) { picker in
                MomentCardPicker(model: picker.model, context: picker.context) { self.picker = nil }
                    .environment(\.spineSnapSource, MomentObjectLabPhotos.source)
                    .environment(CardFrameRegistry?.none)
                    .presentationDetents([.large])
            }
        }
    }

    /// The pebble's shared forms (ink stamp, postmark, laid stone), as `ObjectFormsReferences` draws them.
    private func formsSection(width: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            Text(verbatim: "Forms")
                .font(.headline.monospaced())
                .foregroundStyle(Color.pebbles.onSurface)
                .padding(.horizontal, CardLayout.pageMargin)
            ForEach(MomentObjectFormsSheet.Kind.allCases) { kind in
                MomentObjectFormsSheet(kind: kind, width: width)
            }
        }
        .padding(.bottom, Spacing.xxl)
    }
}

/// The card picker over a lab sample, as the flow opens it: on the proposal
/// (no domains). Saving waits a moment; the first save fails and the next
/// succeeds, so the error line, "Try again" and the spinner all show. No network.
struct MomentObjectLabPicker: Identifiable {
    let id = UUID()
    let model: CardChoiceModel
    let context: MomentObjectContext

    @MainActor
    init(sample: MomentObjectLabSample, charge: MomentObjectLabCharge) {
        let moment = sample.moment(charge: charge, skin: ClassicObject.slug)
        let snapshot = MomentObjectSnapshot(summary: moment, ratio: sample.ratio)
        let attempts = MomentObjectLabAttempts()
        model = CardChoiceModel(momentId: moment.id, snapshot: snapshot,
                                drawn: MomentObjectProposal.slug(for: snapshot, domainSlugs: [])) { _ in
            try await Task.sleep(for: .milliseconds(800))
            if attempts.next() == 1 { throw MomentObjectLabAttempts.Failed() }
        }
        context = MomentObjectContext(
            palette: charge.palette, families: charge.families, soulNames: MomentObjectLabSample.soulNames,
            soulGlyphs: MomentObjectLabSample.soulGlyphs, soulOrder: [])
    }
}

/// Counts the lab picker's saves, so its first one fails.
@MainActor
final class MomentObjectLabAttempts {
    struct Failed: Error {}
    private var count = 0

    func next() -> Int {
        count += 1
        return count
    }
}

/// The lab's models over one sample, without the controls or the scroll, so a
/// test can render it.
struct MomentObjectLabContent: View {
    let sample: MomentObjectLabSample
    let charge: MomentObjectLabCharge
    /// The page's width: the Path's column and the held card's width come from it.
    let width: CGFloat
    /// The moment with no pebble: the models draw no mark (part C2).
    var unsealed = false
    /// The mark's landing, 1 laid. Below 1, or unsealed, a model other than
    /// `classic` is drawn by itself rather than through the hosts, which
    /// always lay the mark.
    var landing = 1.0

    private var drawsDirect: Bool { unsealed || landing < 1 }

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xxl) {
            ForEach(MomentObjects.all.map(ObjectIdentifier.init), id: \.self) { id in
                if let type = MomentObjects.all.first(where: { ObjectIdentifier($0) == id }) {
                    model(type)
                }
            }
        }
        .padding(.vertical, Spacing.lg)
        .frame(width: width, alignment: .leading)
        // The lab's moments are not the app's: no signed fetch (its own drawn
        // photos), no frame reported to the flight's registry.
        .environment(\.spineSnapSource, MomentObjectLabPhotos.source)
        .environment(CardFrameRegistry?.none)
    }

    private func model(_ type: any MomentObject.Type) -> some View {
        let moment = sample.moment(charge: charge, skin: type.slug, sealed: !unsealed)
        let snapshot = MomentObjectSnapshot(summary: moment, ratio: sample.ratio)
        let direct = drawsDirect && ObjectIdentifier(type) != ObjectIdentifier(ClassicObject.self)
        // The contract decides; the lab's reason only words it.
        let unmet: String? = type.needs.met(by: snapshot)
            ? nil
            : MomentObjectLabNeeds.reason(type.needs, snapshot: snapshot) ?? "needs not met"
        return VStack(alignment: .leading, spacing: Spacing.md) {
            Text(verbatim: type.slug)
                .font(.headline.monospaced())
                .foregroundStyle(Color.pebbles.onSurface)
                .padding(.horizontal, CardLayout.pageMargin)
            if let unmet {
                // The hosts would fall back to `classic`: the model's own slot stands empty and greyed.
                placeholder(type, snapshot: snapshot, reason: unmet)
                    .padding(.horizontal, CardLayout.pageMargin)
            } else if direct {
                form("Path", note: unsealed ? "unsealed" : "landing") {
                    directly(type, snapshot: snapshot, form: .path)
                        .padding(.leading, SpineLayout.colX)
                }
                form("Opened", note: nil) {
                    directly(type, snapshot: snapshot, form: .opened)
                        .frame(width: width)
                }
            } else {
                let line = !sample.hasPhoto && ObjectIdentifier(type) == ObjectIdentifier(ClassicObject.self)
                form("Path", note: line ? "the Path draws this moment as a text line today" : nil) {
                    path(moment, type)
                        .padding(.leading, SpineLayout.colX)
                }
                form("Opened", note: nil) {
                    opened(moment, type)
                        .frame(width: width)
                }
            }
        }
    }

    /// The model by itself, at the width its host would give it, with the
    /// lab's landing: the hosts always lay the mark.
    private func directly(_ type: any MomentObject.Type, snapshot: MomentObjectSnapshot,
                          form: MomentObjectForm) -> some View {
        var context = MomentObjectContext(palette: snapshot.hasPebble ? charge.palette : nil,
                                          families: snapshot.hasPebble ? charge.families : [],
                                          soulNames: MomentObjectLabSample.soulNames,
                                          soulGlyphs: MomentObjectLabSample.soulGlyphs, soulOrder: [], form: form)
        context.markLanding = landing
        let objectWidth = form == .path
            ? ObjectSizes.pathWidth(aspect: type.aspect(for: snapshot), intensity: snapshot.intensity,
                                    column: SpineLayout.column(width: width), slug: type.slug)
            : ObjectSizes.openedWidth(available: width)
        return MomentObjects.view(type, snapshot: snapshot, width: objectWidth, context: context)
    }

    /// A model that cannot draw this moment: its natural shape at the Path's
    /// width, greyed, with the reason.
    private func placeholder(_ type: any MomentObject.Type, snapshot: MomentObjectSnapshot,
                             reason: String) -> some View {
        let side = CardSizes.cardSize(intensity: snapshot.intensity, ratio: snapshot.photoRatio,
                                      column: SpineLayout.column(width: width)).width
        return RoundedRectangle(cornerRadius: Spacing.sm)
            .strokeBorder(Color.pebbles.outline, style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
            .frame(width: side, height: side / max(type.aspect(for: snapshot), 0.1))
            .overlay {
                Text(verbatim: reason)
                    .font(.caption.monospaced())
                    .foregroundStyle(Color.pebbles.outline)
            }
            .opacity(0.5)
    }

    private func form<Content: View>(_ title: String, note: String?,
                                     @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(verbatim: note.map { "\(title) · \($0)" } ?? title)
                .font(.caption.monospaced())
                .foregroundStyle(Color.pebbles.outline)
                .padding(.horizontal, CardLayout.pageMargin)
            content()
        }
    }

    /// The Spine's card, as `SpinePebble` draws one: a mid intensity in this phone's column.
    private func path(_ moment: MomentSummary, _ type: any MomentObject.Type) -> some View {
        SpineCard(moment: moment, emotion: charge.palette, families: charge.families, ratio: sample.ratio,
                  column: SpineLayout.column(width: width), soulNames: MomentObjectLabSample.soulNames,
                  soulGlyphs: MomentObjectLabSample.soulGlyphs, soulOrder: [], model: type)
    }

    /// The held card's recto as `PebbleCard` draws it at rest: in its shell for
    /// a model that wears one, bare otherwise.
    @ViewBuilder
    private func opened(_ moment: MomentSummary, _ type: any MomentObject.Type) -> some View {
        if let detail = MomentDetail(seed: moment), let pebble = detail.pebble {
            let recto = CardRecto(detail: detail, pebble: pebble, palette: charge.palette, families: charge.families,
                                  ratio: sample.ratio, width: ObjectSizes.openedWidth(available: width),
                                  soulGlyphs: MomentObjectLabSample.soulGlyphs, soulOrder: [], model: type)
            if type.wearsCardShell {
                SpineCardShell(emotion: charge.palette, polarity: pebble.valence.polarity,
                               intensity: pebble.intensity) {
                    recto
                }
            } else {
                recto
            }
        }
    }
}

/// Why a model's needs are not met by a moment, in one line; nil when it has
/// no words for it. Text only: `MomentObjectNeeds.met(by:)` is the gate.
enum MomentObjectLabNeeds {
    static func reason(_ needs: MomentObjectNeeds, snapshot: MomentObjectSnapshot) -> String? {
        if needs.photo == .required && !snapshot.hasPhoto { return "needs a photo" }
        if needs.photo == .forbidden && snapshot.hasPhoto { return "takes no photo" }
        if needs.words && snapshot.excerpt == nil { return "needs words" }
        if needs.voice && !snapshot.hasVoice { return "needs a voice" }
        return nil
    }
}

/// The lab's charges: the pebble's positiveness, each worn by one fixture emotion.
enum MomentObjectLabCharge: String, CaseIterable, Identifiable {
    case positive, neutral, negative

    var id: String { rawValue }

    var positiveness: Int {
        switch self {
        case .positive: 1
        case .neutral: 0
        case .negative: -1
        }
    }

    /// The Spine fixture's emotion for the charge: joyful, peaceful, sad.
    var emotion: EmotionRef? {
        let slug = switch self {
        case .positive: "joyful"
        case .neutral: "peaceful"
        case .negative: "sad"
        }
        return SpineFixtureWeek.moments.lazy.compactMap { $0.pebble?.emotion }.first { $0.slug == slug }
    }

    var palette: EmotionPalette? { emotion.flatMap { SpineFixtureWeek.palettes[$0.id] } }
    var families: [String] { [SpineFixtureWeek.family(of: emotion)].compactMap { $0 } }
}

/// The lab's fixed moments: a portrait photo, a landscape photo, words with no
/// photo, a voice with no photo, and nothing at all. Every one is a pebble of a
/// mid intensity (2) with the Spine fixture's souls and glyph.
enum MomentObjectLabSample: String, CaseIterable, Identifiable {
    case portrait, landscape, words, voice, nothing

    var id: String { rawValue }

    var label: String {
        switch self {
        case .portrait: "Photo, portrait"
        case .landscape: "Photo, landscape"
        case .words: "No photo, words"
        case .voice: "No photo, voice"
        case .nothing: "No photo, nothing"
        }
    }

    var hasPhoto: Bool { photoPath != nil }

    /// The lab's drawn photos (`MomentObjectLabPhotos`), by path.
    private var photoPath: String? {
        switch self {
        case .portrait: MomentObjectLabPhotos.portraitPath
        case .landscape: MomentObjectLabPhotos.landscapePath
        case .words, .voice, .nothing: nil
        }
    }

    /// The photo's ratio, as the probe would give it.
    var ratio: CGFloat? {
        switch self {
        case .portrait: 2 / 3
        case .landscape: 3 / 2
        case .words, .voice, .nothing: nil
        }
    }

    private var name: String? {
        switch self {
        case .portrait: "Mara on the seawall"
        case .landscape: "Forest walk, all of us"
        case .words: "Said no to the extra project"
        case .voice: "Grandma’s call went quiet"
        case .nothing: nil
        }
    }

    private static let note = """
        We walked until the path ran out, then sat on the rocks and shared the last of the bread. \
        Nobody said much. Elio counted the boats and got a different number every time, \
        and that was the best part of the day.
        """

    private var excerpt: String? {
        switch self {
        case .portrait, .landscape, .words: MomentExcerpt.make(Self.note)
        case .voice, .nothing: nil
        }
    }

    /// The fixture moment whose souls and glyph the samples wear: the forest walk.
    private static var source: MomentSummary.PebbleSummary? {
        SpineFixtureWeek.moments.first { $0.name == "Forest walk, all of us" }?.pebble
    }

    static var soulNames: [String: String] { SpineFixtureWeek.soulNames }
    static var soulGlyphs: [String: [GlyphStroke]] { SpineFixtureWeek.soulGlyphs }

    /// Fixed ids, one per sample: the lab's moments are never the app's.
    private var momentId: UUID {
        let index = Self.allCases.firstIndex(of: self).map { $0 + 1 } ?? 0
        return UUID(uuidString: String(format: "00000000-0000-4000-F0B1-%012ld", index)) ?? UUID()
    }

    private static let happenedAt = ISO8601Flexible.parse("2026-10-06T16:30:00+02:00") ?? .distantPast

    /// With `sealed` false, the moment before it became a pebble.
    func moment(charge: MomentObjectLabCharge, skin: String, sealed: Bool = true) -> MomentSummary {
        let pebble = MomentSummary.PebbleSummary(
            id: momentId, intensity: 2, positiveness: charge.positiveness, visibility: .private,
            emotion: charge.emotion, glyph: Self.source?.glyph, souls: Self.source?.souls ?? [], skin: skin
        )
        return MomentSummary(id: momentId, name: name, happenedAt: Self.happenedAt, createdAt: Self.happenedAt,
                             firstSnapPath: photoPath, pebble: sealed ? pebble : nil, hasVoice: self == .voice,
                             excerpt: excerpt)
    }
}
#endif
