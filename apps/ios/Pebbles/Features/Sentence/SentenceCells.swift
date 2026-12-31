import SwiftUI

/// Emotions to pick, in two columns; one where the text is large.
struct EmotionCells: View {
    let rows: [EmotionWithPalette]
    let picked: [UUID]
    let onToggle: (UUID) -> Void
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        SentenceGrid(rows: rows, picked: picked, cap: CompleteDraft.emotionCap, onToggle: onToggle) { row, isPicked in
            HStack(spacing: Spacing.sm) {
                Text(verbatim: row.emoji).pebblesFont(.body).accessibilityHidden(true)
                Text(verbatim: row.localizedName)
            }
            .foregroundStyle(isPicked ? row.palette.light : row.palette.word(isDark: scheme == .dark))
            .sentenceCell(isPicked ? row.palette.ink : scheme == .dark ? row.palette.surface : row.palette.light)
        }
    }
}

struct DomainCells: View {
    let rows: [Domain]
    let picked: [UUID]
    let onToggle: (UUID) -> Void

    var body: some View {
        SentenceGrid(rows: rows, picked: picked, cap: CompleteDraft.domainCap, onToggle: onToggle) { row, isPicked in
            HStack(spacing: Spacing.sm) {
                DomainSign(domain: row, isPicked: isPicked)
                Text(verbatim: row.localizedName)
            }
            .foregroundStyle(isPicked ? Color.pebbles.onPrimary : Color.pebbles.onSurface)
            .sentenceCell(isPicked ? Color.pebbles.primary : Color.pebbles.surfaceContainerLow)
        }
    }
}

/// A domain's glyph, beside its name.
struct DomainSign: View {
    let domain: Domain
    let isPicked: Bool
    @ScaledMetric(relativeTo: .callout) private var side: CGFloat = 22

    var body: some View {
        if let strokes = domain.strokes {
            GlyphThumbnail(strokes: strokes, side: side,
                           strokeColor: isPicked ? Color.pebbles.onPrimary : Color.pebbles.primary)
                .accessibilityHidden(true)
        }
    }
}

/// Answers that are picked and cleared in place. As many picked as can be: the others fade.
private struct SentenceGrid<Row: Identifiable, Cell: View>: View where Row.ID == UUID {
    let rows: [Row]
    let picked: [UUID]
    let cap: Int
    let onToggle: (UUID) -> Void
    @ViewBuilder let cell: (Row, Bool) -> Cell
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let columns = Array(repeating: GridItem(.flexible(), spacing: 8), count: typeSize.isAccessibilitySize ? 1 : 2)
        LazyVGrid(columns: columns, spacing: 8) {
            ForEach(rows) { row in
                let isPicked = picked.contains(row.id)
                Button { onToggle(row.id) } label: { cell(row, isPicked) }
                    .buttonStyle(SentencePressStyle())
                    .modifier(Pickable(isPicked: isPicked, isFull: picked.count >= cap))
            }
        }
    }
}

/// Picked, or out of reach once as many as can be are.
struct Pickable: ViewModifier {
    let isPicked: Bool
    let isFull: Bool

    func body(content: Content) -> some View {
        content
            .disabled(isFull && !isPicked)
            .opacity(isFull && !isPicked ? 0.4 : 1)
            .accessibilityAddTraits(isPicked ? .isSelected : [])
    }
}

struct SentencePressStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

private extension View {
    func sentenceCell(_ ground: Color) -> some View {
        pebblesFont(.calloutEmphasized)
            .multilineTextAlignment(.leading)
            .lineLimit(2)
            .minimumScaleFactor(0.8)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(ground))
    }
}
