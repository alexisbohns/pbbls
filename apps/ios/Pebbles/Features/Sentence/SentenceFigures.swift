import SwiftUI

/// The three answers of one of the first two questions, each a figure over its words. The figures of a
/// duration are signs, never the person's stone (F22).
struct SentenceFigures: View {
    let question: SentenceQuestion
    /// The answer given: the pale one is not.
    let picked: Int?
    let onPick: (Int) -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    private var isDuration: Bool { question == .duration }

    var body: some View {
        let isLarge = typeSize.isAccessibilitySize
        let layout = isLarge ? AnyLayout(VStackLayout(spacing: Spacing.sm)) : AnyLayout(HStackLayout(spacing: 0))
        layout {
            ForEach(isDuration ? [1, 2, 3] : [-1, 0, 1], id: \.self) { value in
                Button { onPick(value) } label: { label(value, isLarge: isLarge) }
                    .buttonStyle(SentencePressStyle())
                    .accessibilityAddTraits(picked == value ? .isSelected : [])
            }
        }
    }

    private func label(_ value: Int, isLarge: Bool) -> some View {
        let layout = isLarge
            ? AnyLayout(HStackLayout(spacing: Spacing.lg)) : AnyLayout(VStackLayout(spacing: Spacing.md))
        return layout {
            figure(value)
            Text(isDuration ? SentenceCopy.duration(value) : SentenceCopy.polarity(value))
                .spineType(SpineType.Style(size: 22, weight: 500, scaling: .text(.title2)))
                .lineLimit(isLarge ? nil : 1)
                .minimumScaleFactor(0.7)
                .fixedSize(horizontal: false, vertical: true)
        }
        .foregroundStyle(Color.pebbles.onSurface)
        .padding(.horizontal, 4)
        .padding(.vertical, Spacing.sm)
        .frame(maxWidth: .infinity, minHeight: isLarge ? 64 : 112, alignment: isLarge ? .leading : .bottom)
        .background {
            if picked == value {
                RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.pebbles.primary.opacity(0.1))
            }
        }
    }

    @ViewBuilder
    private func figure(_ value: Int) -> some View {
        Group {
            if value == 1, isDuration {
                VStack(spacing: 0) {
                    // Less the margin the icon keeps under itself.
                    PbblsGlyphView(.pebbleFlat, size: 30, form: .solid).padding(.bottom, -5)
                    Capsule().frame(width: 36, height: 3)
                }
            } else if isDuration {
                // These two stand on a ground of their own.
                PbblsGlyphView(value == 2 ? .menhir : .dolmen2, size: 48, form: .solid).padding(.bottom, -3)
            } else {
                PolarityCurve(value: value)
                    .stroke(style: StrokeStyle(lineWidth: 3.5, lineCap: .round, lineJoin: .round))
                    .frame(width: 46, height: 32)
            }
        }
        .frame(width: 54, height: 48, alignment: .bottom)
        .dynamicTypeSize(.large)
        .accessibilityHidden(true)
    }
}

/// A line that dips, runs flat, or rises.
private struct PolarityCurve: Shape {
    let value: Int

    func path(in rect: CGRect) -> Path {
        let drawing = switch value {
        case 1: "M3 17 C10 17 11 6 17 6 C23 6 24 17 31 17"
        case -1: "M3 7 L12 7 L17 18 L22 7 L31 7"
        default: "M3 12 L31 12"
        }
        return SVGPath.path(from: drawing)
            .applying(CGAffineTransform(scaleX: rect.width / 34, y: rect.height / 24))
    }
}
