import SwiftUI

/// The block's domains cell: its label, then one round hollow per domain in a
/// row of three thirds, a wax seal in each and the domain's name centred under
/// it. A name wraps only between its words: a word too wide for its room
/// scales down to 0.8 rather than break, and the names share the cell's width
/// (`SealNames`), so a long word borrows room a shorter neighbour leaves. The
/// seals keep their thirds. At accessibility sizes the seals stand in a list
/// instead, each name beside its seal across the cell.
///
/// The empty block shows three blind hollows under its question, and so does
/// a pebble whose domains have not arrived yet (a seeded open), with no
/// question: it keeps a line of names' height instead, so the box does not
/// grow when they land; the seals and names fade in. The names' line holds a
/// question's height, so the empty box stands as tall as the filled one.
struct DomainsCell: View {
    let content: PebbleBlockContent
    let ink: Color
    let pulp: PulpPalette
    /// The reference domains, for each seal's glyph.
    let references: [Domain]

    @Environment(\.displayScale) private var displayScale
    @Environment(\.dynamicTypeSize) private var typeSize

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            BlockCellText(cell: .domains, content: content, valueInk: pulp.color(pulp.ink), pulp: pulp)
            Group {
                if typeSize.isAccessibilitySize {
                    list
                } else {
                    row
                }
            }
            .animation(.easeOut(duration: 0.25), value: content.domains)
        }
        .blockCell(.domains, content, pulp: pulp)
    }

    /// The domains, or three blind slots while there are none.
    private var slots: [DomainRef?] {
        content.domains.isEmpty ? Array(repeating: nil, count: PebbleBlockContent.maxDomains) : content.domains
    }

    /// Default sizes: the seals in thirds, the names under them.
    private var row: some View {
        VStack(spacing: 3) {
            HStack(spacing: 0) {
                ForEach(0..<PebbleBlockContent.maxDomains, id: \.self) { index in
                    Group {
                        if index < slots.count {
                            hollow(slots[index])
                        } else {
                            // A filled cell shows only its own seals; the slot keeps its third of the row.
                            Color.clear.frame(height: 0)
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            // The empty block asks above its hollows and prints no names' line.
            if !content.isEmpty {
                namesLine
            }
        }
    }

    /// The names under the seals, on a line at least a question's height (`blockValue`), held while
    /// no name is there to hold it: the seeded box, the filled one and the empty one, whose question
    /// takes the same room above its hollows, all stand one height, so neither the domains' arrival
    /// nor the completion's crossfade moves the box.
    private var namesLine: some View {
        ZStack(alignment: .top) {
            Text(verbatim: " ").spineType(.blockValue).hidden()
            if !content.domains.isEmpty {
                SealNames(slots: PebbleBlockContent.maxDomains, gap: 4) {
                    ForEach(content.domains, id: \.id) { domain in
                        name(domain, alignment: .center, shrink: Self.rowShrink)
                    }
                }
            }
        }
    }

    /// Accessibility sizes: one seal per line, its name beside it.
    private var list: some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(slots.enumerated()), id: \.offset) { _, domain in
                HStack(spacing: 8) {
                    hollow(domain)
                    if let domain {
                        name(domain, alignment: .leading, shrink: Self.listShrink)
                    } else {
                        Text(verbatim: " ").spineType(.blockDomain).hidden()
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    private func hollow(_ domain: DomainRef?) -> some View {
        ZStack {
            Color.clear
            if let domain, let seal = WaxSealImage.image(
                domain: domain.id, strokes: references.first { $0.id == domain.id }?.strokes,
                side: PebbleBlockLayout.seal, scale: displayScale) {
                seal
                    .frame(width: PebbleBlockLayout.seal, height: PebbleBlockLayout.seal)
                    .transition(.opacity)
            }
        }
        .frame(width: PebbleBlockLayout.sealHollow, height: PebbleBlockLayout.sealHollow)
        .pulpHollow(.round, pulp: pulp)
        .accessibilityHidden(true)
    }

    /// How far a word may shrink before it would break: 0.8 under the seals. Beside a seal at
    /// accessibility sizes a long word (« développement ») needs more, and 0.6 of those sizes is
    /// still larger than the default type.
    private static let rowShrink: CGFloat = 0.8
    private static let listShrink: CGFloat = 0.6

    private func name(_ domain: DomainRef, alignment: HorizontalAlignment, shrink: CGFloat) -> some View {
        WholeWords(alignment: alignment) {
            ForEach(Array(PebbleBlockWords.domainName(domain, locale: locale).split(separator: " ").enumerated()),
                    id: \.offset) { _, word in
                Text(verbatim: String(word))
                    .spineType(.blockDomain)
                    .foregroundStyle(pulp.color(pulp.ink))
                    .lineLimit(1)
                    .minimumScaleFactor(shrink)
            }
        }
        .transition(.opacity)
    }
}

/// A name laid word by word, breaking lines only between words, each line
/// aligned by `alignment`. A word wider than the line is offered the line's
/// width, where its `minimumScaleFactor` shrinks it. Offered no width at all
/// (the minimum probe), it answers its widest word's own width.
private struct WholeWords: Layout {
    var alignment: HorizontalAlignment

    private func lines(maxWidth: CGFloat, subviews: Subviews) -> [[(index: Int, size: CGSize)]] {
        let space = 3.0
        var lines: [[(index: Int, size: CGSize)]] = [[]]
        var lineWidth: CGFloat = 0
        for index in subviews.indices {
            var size = subviews[index].sizeThatFits(.unspecified)
            if size.width > maxWidth {
                size = subviews[index].sizeThatFits(ProposedViewSize(width: maxWidth, height: nil))
            }
            let needed = lines[lines.count - 1].isEmpty ? size.width : lineWidth + space + size.width
            if needed > maxWidth, !lines[lines.count - 1].isEmpty {
                lines.append([(index, size)])
                lineWidth = size.width
            } else {
                lines[lines.count - 1].append((index, size))
                lineWidth = needed
            }
        }
        return lines
    }

    private static func width(of line: [(index: Int, size: CGSize)]) -> CGFloat {
        line.map(\.size.width).reduce(0, +) + 3 * CGFloat(max(0, line.count - 1))
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        if proposal.width == 0 {
            let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
            return CGSize(width: sizes.map(\.width).max() ?? 0, height: sizes.map(\.height).max() ?? 0)
        }
        let laid = lines(maxWidth: proposal.width ?? .infinity, subviews: subviews)
        let width = laid.map(Self.width).max() ?? 0
        let height = laid.map { $0.map(\.size.height).max() ?? 0 }.reduce(0, +)
        return CGSize(width: alignment == .leading ? (proposal.width ?? width) : width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for line in lines(maxWidth: bounds.width, subviews: subviews) {
            let lineHeight = line.map(\.size.height).max() ?? 0
            var x = alignment == .leading ? bounds.minX : bounds.midX - Self.width(of: line) / 2
            for word in line {
                subviews[word.index].place(at: CGPoint(x: x, y: y + (lineHeight - word.size.height) / 2),
                                           anchor: .topLeading, proposal: ProposedViewSize(word.size))
                x += word.size.width + 3
            }
            y += lineHeight
        }
    }
}

/// The names under seals standing in `slots` equal thirds: each name centred
/// on its seal, in a room that starts as its third less `gap`. A name whose
/// widest word needs more takes it from a neighbour whose own widest word
/// leaves some (an empty slot leaves all of it), and shifts off its seal's
/// centre only as far as its room forces it.
private struct SealNames: Layout {
    var slots: Int
    var gap: CGFloat

    private func frames(width: CGFloat, subviews: Subviews) -> [CGRect] {
        let third = width / CGFloat(slots)
        let wants = (0..<slots).map { index in
            index < subviews.count ? subviews[index].sizeThatFits(ProposedViewSize(width: 0, height: nil)).width : 0
        }
        // Each room's edges, from the cell's; the inner boundaries start between the seals.
        var bounds = (0...slots).map { CGFloat($0) * third }
        for _ in 0..<2 {
            for boundary in 1..<slots {
                let left = bounds[boundary] - bounds[boundary - 1] - gap
                let right = bounds[boundary + 1] - bounds[boundary] - gap
                let leftNeeds = wants[boundary - 1] - left
                let rightNeeds = wants[boundary] - right
                if leftNeeds > 0, right - wants[boundary] > 0 {
                    bounds[boundary] += min(leftNeeds, right - wants[boundary])
                } else if rightNeeds > 0, left - wants[boundary - 1] > 0 {
                    bounds[boundary] -= min(rightNeeds, left - wants[boundary - 1])
                }
            }
        }
        return subviews.indices.map { index in
            let room = CGRect(x: bounds[index] + (index == 0 ? 0 : gap / 2), y: 0,
                              width: bounds[index + 1] - bounds[index] - (index == 0 ? 0 : gap / 2)
                                  - (index == slots - 1 ? 0 : gap / 2), height: 0)
            let size = subviews[index].sizeThatFits(ProposedViewSize(width: room.width, height: nil))
            let centre = (CGFloat(index) + 0.5) * third
            let x = min(max(centre - size.width / 2, room.minX), room.maxX - size.width)
            return CGRect(x: x, y: 0, width: min(size.width, room.width), height: size.height)
        }
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 0
        let height = frames(width: width, subviews: subviews).map(\.height).max() ?? 0
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (index, frame) in frames(width: bounds.width, subviews: subviews).enumerated() {
            subviews[index].place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY),
                                  anchor: .topLeading, proposal: ProposedViewSize(width: frame.width, height: nil))
        }
    }
}

#if DEBUG
#Preview("Light") {
    PebbleBlockPreview.page(.light, DomainsCell(content: PebbleBlockPreview.content, ink: .clear, pulp: .light,
                                                references: PebbleBlockPreview.domains).frame(width: 160))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, DomainsCell(content: PebbleBlockPreview.content, ink: .clear, pulp: .dark,
                                               references: PebbleBlockPreview.domains).frame(width: 160))
}
#endif
