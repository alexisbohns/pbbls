#if DEBUG
import SwiftUI

/// The lab's "Forms" section and `ObjectFormsReferences`' sheets (#1751): the
/// pebble's three shared forms on a material swatch, as board l5 lays them
/// out: a dark rough stone, a pale soft one and a bright faceted one, side
/// by side. Fixed data (the Spine fixture's palettes and glyphs), verbatim
/// captions, nothing reaches the string catalogue.
struct MomentObjectFormsSheet: View {
    enum Kind: String, CaseIterable, Identifiable {
        case stamps, postmarks, laid, bare

        var id: String { rawValue }

        var title: String {
            switch self {
            case .stamps: "Ink stamp · 60 pt by size, 40 pt, own emotions at 48 pt"
            case .postmarks: "Postmark · 80 pt, then 64 pt"
            case .laid: "Laid stone · 70 pt on kraft"
            case .bare: "Without a glyph · stamp 60 pt, postmark 80 pt"
            }
        }
    }

    let kind: Kind
    let width: CGFloat

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text(verbatim: kind.title)
                .font(.caption.monospaced())
                .foregroundStyle(Color.pebbles.outline)
                .padding(.horizontal, CardLayout.pageMargin)
            VStack(spacing: 22) { rows }
                .padding(.vertical, 22)
                .frame(maxWidth: .infinity)
                .background { swatch }
                .padding(.horizontal, CardLayout.pageMargin)
                .objectRaster()
        }
        .frame(width: width, alignment: .leading)
    }

    @ViewBuilder
    private var rows: some View {
        switch kind {
        case .stamps:
            ForEach(ValenceSizeGroup.allCases.reversed()) { group in stampRow(group: group, width: 60) }
            stampRow(group: .medium, width: 40)
            row { polarity in
                PebbleInkStamp(valence: .at(polarity: polarity, size: .medium), glyph: Self.glyph(polarity),
                               palette: Self.own(polarity).map(StonePalette.init(emotion:)) ?? .brand,
                               seed: Self.seed(polarity), width: 48)
            }
        case .postmarks:
            postmarkRow(diameter: 80, glyphs: true)
            postmarkRow(diameter: 64, glyphs: true)
        case .laid:
            row { polarity in
                LaidStone(valence: .at(polarity: polarity, size: .medium), glyph: Self.glyph(polarity),
                          families: ["pride"], pebbleId: Self.stoneId(polarity, row: 0), width: 70)
            }
            row { polarity in
                LaidStone(valence: .at(polarity: polarity, size: .large), glyph: Self.glyph(polarity),
                          families: [Self.ownFamily(polarity)], pebbleId: Self.stoneId(polarity, row: 1), width: 70)
            }
        case .bare:
            row { polarity in
                PebbleInkStamp(valence: .at(polarity: polarity, size: .medium), glyph: nil,
                               palette: Self.stone, seed: Self.seed(polarity), width: 60)
            }
            postmarkRow(diameter: 80, glyphs: false)
        }
    }

    private func stampRow(group: ValenceSizeGroup, width: CGFloat) -> some View {
        row { polarity in
            PebbleInkStamp(valence: .at(polarity: polarity, size: group), glyph: Self.glyph(polarity),
                           palette: Self.stone, seed: Self.seed(polarity), width: width)
        }
    }

    private func postmarkRow(diameter: CGFloat, glyphs: Bool) -> some View {
        row { polarity in
            PebblePostmark(valence: .at(polarity: polarity, size: .medium),
                           glyph: glyphs ? Self.glyph(polarity) : nil, palette: Self.stone,
                           seed: Self.seed(polarity), emotionName: Self.name(polarity), date: Self.date,
                           diameter: diameter)
        }
    }

    /// Dark rough, pale soft, bright faceted: lowlight, neutral, highlight, left to right.
    private func row<Content: View>(@ViewBuilder _ content: @escaping (ValencePolarity) -> Content) -> some View {
        HStack(spacing: 0) {
            ForEach(ValencePolarity.allCases, id: \.self) { polarity in
                content(polarity).frame(maxWidth: .infinity)
            }
        }
    }

    /// Paper, or kraft for the laid stone, dimmed at night, with its grain.
    private var swatch: some View {
        let grain: ObjectGrain = kind == .laid ? .kraft : .paper
        let ground = kind == .laid ? ObjectMaterials.hex(0xB98D5F) : ObjectMaterials.hex(0xF5F0E6)
        return ZStack {
            ground
            ObjectGrainLayer(kind: grain)
        }
        .colorMultiply(ObjectMaterials.dim(scheme))
        .clipShape(RoundedRectangle(cornerRadius: 2))
        .shadow(color: ObjectMaterials.cast(scheme), radius: 3, y: 2)
    }

    // MARK: - Samples

    private static func emotion(_ slug: String) -> EmotionRef? {
        SpineFixtureWeek.moments.lazy.compactMap { $0.pebble?.emotion }.first { $0.slug == slug }
    }

    private static func palette(_ slug: String) -> EmotionPalette? {
        emotion(slug).flatMap { SpineFixtureWeek.palettes[$0.id] }
    }

    /// One colour for the three stones, as the board: pride's berry.
    static var proud: EmotionPalette? { palette("proud") }
    static var stone: StonePalette { proud.map(StonePalette.init(emotion:)) ?? .brand }

    /// Each charge in its own emotion: sad, peaceful, joyful.
    private static func own(_ polarity: ValencePolarity) -> EmotionPalette? {
        palette(polarity == .lowlight ? "sad" : polarity == .neutral ? "peaceful" : "joyful")
    }

    private static func ownFamily(_ polarity: ValencePolarity) -> String {
        polarity == .lowlight ? "sadness" : polarity == .neutral ? "peace" : "joy"
    }

    /// A fixed pebble id per laid stone, so each draws the same every time.
    private static func stoneId(_ polarity: ValencePolarity, row: Int) -> UUID {
        let number = row * 3 + (ValencePolarity.allCases.firstIndex(of: polarity) ?? 0)
        return UUID(uuidString: String(format: "00000000-0000-4000-e000-%012ld", number)) ?? UUID()
    }

    private static func name(_ polarity: ValencePolarity) -> String {
        polarity == .lowlight ? "Sad" : polarity == .neutral ? "Peaceful" : "Proud"
    }

    /// A different glyph per stone, as the board: family, friends, travel.
    static func glyph(_ polarity: ValencePolarity) -> PebbleGlyph? {
        let mark = polarity == .lowlight ? "family" : polarity == .neutral ? "friends" : "travel"
        return SpineFixtureWeek.moments.lazy.compactMap { $0.pebble?.glyph }.first { $0.name == mark }
    }

    private static func seed(_ polarity: ValencePolarity) -> UInt32 {
        switch polarity {
        case .lowlight: 0x1F3A_9C21
        case .neutral: 0x7B20_44E6
        case .highlight: 0xC5D1_0B7F
        }
    }

    private static let date = ISO8601Flexible.parse("2026-10-06T16:30:00+02:00") ?? .distantPast
}
#endif
