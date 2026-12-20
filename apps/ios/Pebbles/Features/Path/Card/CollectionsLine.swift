import SwiftUI

/// The pebble's collections laid flat on the opened page (spec §Collections):
/// the collection band's content without its paper, each collection its mark
/// and its italic name, laid from the leading edge and wrapping by
/// `BandLines`, with no knots. Nothing when the pebble is in no collection.
/// One VoiceOver element: "Collections: Autumn and …".
struct CollectionsLine: View {
    let collections: [MomentDetail.CollectionRef]
    let glyphs: [UUID: Glyph]

    init(collections: [MomentDetail.CollectionRef], glyphs: [UUID: Glyph]) {
        self.collections = collections
        self.glyphs = glyphs
    }

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        if !collections.isEmpty {
            LeadingFlow(gap: 14, lineGap: 4) {
                ForEach(collections) { collection in
                    HStack(spacing: 6) {
                        CollectionMark(glyph: glyphs[collection.id], ink: Color.pebbles.onSurface)
                        Text(verbatim: collection.name)
                            .spineType(.cardBandName)
                            .foregroundStyle(Color.pebbles.onSurface)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(CardStrings.collectionsA11y)
                + Text(verbatim: ": " + collections.map(\.name).formatted(.list(type: .and).locale(locale))))
        }
    }
}

/// Names laid from the leading edge, `gap` apart, onto as many lines as
/// `BandLines` makes with no knots. A name wider than the line wraps inside its own line.
private struct LeadingFlow: Layout {
    var gap: CGFloat
    var lineGap: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let (lines, sizes) = arrange(maxWidth: proposal.width ?? .infinity, subviews: subviews)
        let widths = lines.map { BandLines.width(of: $0, widths: sizes.map(\.width), knotRun: gap) }
        let height = lines.map { line in line.map { sizes[$0].height }.max() ?? 0 }.reduce(0, +)
            + lineGap * CGFloat(max(0, lines.count - 1))
        return CGSize(width: proposal.width ?? widths.max() ?? 0, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let (lines, sizes) = arrange(maxWidth: bounds.width, subviews: subviews)
        var y = bounds.minY
        for line in lines {
            let lineHeight = line.map { sizes[$0].height }.max() ?? 0
            var x = bounds.minX
            for index in line {
                let size = sizes[index]
                subviews[index].place(at: CGPoint(x: x, y: y + (lineHeight - size.height) / 2),
                                      anchor: .topLeading, proposal: ProposedViewSize(size))
                x += size.width + gap
            }
            y += lineHeight + lineGap
        }
    }

    private func arrange(maxWidth: CGFloat, subviews: Subviews) -> ([[Int]], [CGSize]) {
        let proposal = ProposedViewSize(width: maxWidth.isFinite ? maxWidth : nil, height: nil)
        let sizes = subviews.map { $0.sizeThatFits(proposal) }
        return (BandLines.lines(widths: sizes.map(\.width), knotRun: gap, maxWidth: maxWidth), sizes)
    }
}

#if DEBUG
#Preview("Light and dark") {
    let collections = (try? JSONDecoder().decode([MomentDetail.CollectionRef].self, from: Data("""
    [{"id": "55555555-5555-4555-8555-555555555501", "name": "Autumn", "glyph_id": null},
     {"id": "55555555-5555-4555-8555-555555555502", "name": "Things I want to remember next year", "glyph_id": null}]
    """.utf8))) ?? []
    return VStack(spacing: 0) {
        ForEach([ColorScheme.light, .dark], id: \.self) { scheme in
            CollectionsLine(collections: collections, glyphs: [:])
                .padding()
                .background(Color.pebbles.surface)
                .environment(\.colorScheme, scheme)
        }
    }
}
#endif
