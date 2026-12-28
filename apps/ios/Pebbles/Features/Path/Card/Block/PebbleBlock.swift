import SwiftUI

/// The pebble block (spec §The pebble block): a moulded-pulp box under the
/// opened page, its cells hollowed into it. The stone spans the first column's
/// two top rows; the emotion and the domains sit beside it; the polarity and
/// the intensity make the bottom band. One colour, the emotion's ink
/// (`BlockInk`), on the chosen name, curve and figure; every other value in
/// the pulp's plain ink. Static at rest: flat fills, the shared fibre tile,
/// seals from `WaxSealImage`'s cache.
///
/// VoiceOver reads one element per cell, in `PebbleBlockCell.allCases` order.
struct PebbleBlock: View {
    let content: PebbleBlockContent
    let pebble: MomentDetail.Pebble?
    let palette: EmotionPalette?
    /// The emotions' families for the stone, the main one first.
    let families: [String]
    let domains: [Domain]
    let width: CGFloat
    var focus: AccessibilityFocusState<CardFocus?>.Binding?
    var onEmptyTap: (() -> Void)?

    @Environment(\.colorScheme) private var scheme

    init(content: PebbleBlockContent, pebble: MomentDetail.Pebble?, palette: EmotionPalette?, families: [String],
         domains: [Domain], width: CGFloat, focus: AccessibilityFocusState<CardFocus?>.Binding? = nil,
         onEmptyTap: (() -> Void)? = nil) {
        self.content = content
        self.pebble = pebble
        self.palette = palette
        self.families = families
        self.domains = domains
        self.width = width
        self.focus = focus
        self.onEmptyTap = onEmptyTap
    }

    private typealias Metrics = PebbleBlockLayout

    var body: some View {
        let pulp = PulpPalette.of(scheme)
        let ink = BlockInk.emotion(palette, scheme: scheme).color
        let column = Metrics.column(boxWidth: width)
        VStack(spacing: Metrics.gap) {
            HStack(alignment: .top, spacing: Metrics.gap) {
                StoneCell(content: content, ink: ink, pulp: pulp, pebble: pebble, families: families, column: column)
                    .frame(width: column)
                    .frame(minHeight: Metrics.stoneCellHeight, maxHeight: .infinity)
                    .cardFocus(focus, .pebbleBlock)
                    .accessibilitySortPriority(priority(.stone))
                VStack(spacing: Metrics.gap) {
                    EmotionCell(content: content, ink: ink, pulp: pulp)
                        .frame(minHeight: Metrics.rowHeight)
                        .accessibilitySortPriority(priority(.emotion))
                    DomainsCell(content: content, ink: ink, pulp: pulp, references: domains)
                        .frame(minHeight: Metrics.rowHeight)
                        // Its names' lines first: the emotion takes what is left, never the names' room.
                        .layoutPriority(1)
                        .accessibilitySortPriority(priority(.domains))
                }
                .frame(width: column)
            }
            .fixedSize(horizontal: false, vertical: true)
            HStack(alignment: .top, spacing: Metrics.gap) {
                PolarityCell(content: content, ink: ink, pulp: pulp)
                    .frame(width: column)
                    .frame(minHeight: Metrics.bandHeight, maxHeight: .infinity)
                    .accessibilitySortPriority(priority(.polarity))
                IntensityCell(content: content, ink: ink, pulp: pulp)
                    .frame(width: column)
                    .frame(minHeight: Metrics.bandHeight, maxHeight: .infinity)
                    .accessibilitySortPriority(priority(.intensity))
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .padding(Metrics.gap)
        .frame(width: width)
        .background { PulpSlab(pulp: pulp) }
        .contentShape(PulpShape(kind: .slab))
        // Only an empty block answers a tap: it asks to be filled.
        .simultaneousGesture(TapGesture().onEnded { onEmptyTap?() },
                             including: content.isEmpty && onEmptyTap != nil ? .all : .subviews)
        .accessibilityElement(children: .contain)
    }

    /// Higher reads first: the cells in `allCases` order.
    private func priority(_ cell: PebbleBlockCell) -> Double {
        let index = PebbleBlockCell.allCases.firstIndex(of: cell) ?? 0
        return Double(PebbleBlockCell.allCases.count - index)
    }
}

/// One cell's grammar (spec §The pebble block): the small-caps label at the
/// top leading corner, the italic lowercase value under it; then whatever the
/// cell draws. On an empty block the value is the cell's question, in the
/// muted ink.
struct BlockCellText: View {
    let cell: PebbleBlockCell
    let content: PebbleBlockContent
    let valueInk: Color
    let pulp: PulpPalette

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            if let label = PebbleBlockWords.label(cell) {
                Text(label)
                    .spineType(.blockLabel)
                    .foregroundStyle(pulp.color(pulp.muted))
                    // The small caps stop growing at xxxLarge; the values go on.
                    .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
            }
            if let value = PebbleBlockWords.value(cell, content, locale: locale) {
                Text(verbatim: value)
                    .spineType(.blockValue)
                    .foregroundStyle(content.isEmpty ? pulp.color(pulp.muted) : valueInk)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

extension View {
    /// A cell's frame: its content at the top leading corner, `cellPadding` in,
    /// pressed into the pulp, read as one VoiceOver element.
    func blockCell(_ cell: PebbleBlockCell, _ content: PebbleBlockContent, pulp: PulpPalette) -> some View {
        padding(PebbleBlockLayout.cellPadding)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .pulpHollow(.cell, pulp: pulp)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: PebbleBlockWords.accessibilityLabel(
                cell, content, locale: SpineStrings.appLocale)))
    }
}

#if DEBUG
/// A pebble for the block's previews, after `HeldCardFixtures.f1` (the test
/// target's fixtures are out of the app's reach): joy, a positive
/// week event, Friends and Work.
enum PebbleBlockPreview {
    static let palette = EmotionPalette(primaryHex: "#E8A23AFF", secondaryHex: "#F2C46DFF", lightHex: "#FBE7C2FF",
                                        surfaceHex: "#E8A23A1A", darkHex: "#5C3A0EFF", shadedHex: "#A4691FFF")
    static let families = ["joy"]
    static let friends = UUID(uuidString: "33333333-3333-4333-8333-333333333302") ?? UUID()
    static let work = UUID(uuidString: "33333333-3333-4333-8333-333333333301") ?? UUID()

    static let domains: [Domain] = [
        Domain(id: work, slug: "zoe", name: "Work", label: "Your job and your craft",
               strokes: [GlyphStroke(d: "M 40,160 L 100,40 L 160,160 Z", width: 6)], viewBox: "0 0 200 200"),
        Domain(id: friends, slug: "amis", name: "Friends", label: "The people you choose",
               strokes: [GlyphStroke(d: "M 60,100 A 30,30 0 1 1 140,100", width: 6)], viewBox: "0 0 200 200")
    ]

    static let pebble: MomentDetail.Pebble? = try? JSONDecoder().decode(MomentDetail.Pebble.self, from: Data("""
    {"id": "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a01", "intensity": 2, "positiveness": 1, "visibility": "private",
     "emotion": {"id": "22222222-2222-4222-8222-222222222222", "slug": "joy", "name": "Joy"},
     "glyph": {"id": "66666666-6666-4666-8666-666666666666", "name": null,
               "strokes": [{"d": "M 20,100 Q 100,20 180,100", "width": 6}], "view_box": "0 0 200 200",
               "source": "collection"},
     "souls": [], "collections": [],
     "domains": [{"id": "33333333-3333-4333-8333-333333333302", "slug": "amis", "name": "Friends"},
                 {"id": "33333333-3333-4333-8333-333333333301", "slug": "zoe", "name": "Work"}]}
    """.utf8))

    static var content: PebbleBlockContent { .of(pebble) }

    static func ink(_ scheme: ColorScheme) -> Color { BlockInk.emotion(palette, scheme: scheme).color }

    /// A view on the page's ground at the phone's column, in `scheme`.
    static func page(_ scheme: ColorScheme, _ view: some View) -> some View {
        view
            .padding()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color.pebbles.surface)
            .environment(\.colorScheme, scheme)
    }
}

#Preview("Light") {
    PebbleBlockPreview.page(.light, PebbleBlock(
        content: PebbleBlockPreview.content, pebble: PebbleBlockPreview.pebble, palette: PebbleBlockPreview.palette,
        families: PebbleBlockPreview.families, domains: PebbleBlockPreview.domains, width: 342))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, PebbleBlock(
        content: PebbleBlockPreview.content, pebble: PebbleBlockPreview.pebble, palette: PebbleBlockPreview.palette,
        families: PebbleBlockPreview.families, domains: PebbleBlockPreview.domains, width: 342))
}
#endif
