import SwiftUI

/// Back, what is being written, and ✕ where Back alone would take several presses.
struct SentenceBar: View {
    /// Over a list, the sentence stops growing where the longest French word still fits a 375 pt phone.
    static let lineCeiling = DynamicTypeSize.accessibility1

    var name: String?
    /// What VoiceOver says in place of the name, for a moment without one.
    var untitled: LocalizedStringResource = "Make it a pebble, one question at a time"
    var souls: [SoulWithGlyph] = []
    /// The sentence itself, over a full list, in place of the name.
    var line: SentenceLine?
    let onBack: () -> Void
    var onClose: (() -> Void)?

    var body: some View {
        HStack(alignment: .top, spacing: Spacing.sm) {
            Button(action: onBack) {
                Image(systemName: "chevron.left")
                    .modifier(BarIcon(color: Color.pebbles.onSurface))
                    .background(Circle().fill(Color.pebbles.surfaceContainerLowest))
                    .shadow(color: Color.pebbles.scrim.opacity(0.1), radius: 3, y: 1)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Back"))
            middle.frame(maxWidth: .infinity, minHeight: 44)
            if let onClose {
                Button(action: onClose) {
                    Image(systemName: "xmark").modifier(BarIcon(color: Color.pebbles.onSurfaceVariant))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Close"))
            } else {
                Color.clear.frame(width: 44, height: 1)
            }
        }
        // A long sentence keeps its height: the list under it is what gives way.
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, Spacing.lg)
        .padding(.vertical, Spacing.xs + 2)
    }

    @ViewBuilder
    private var middle: some View {
        if let line {
            line.dynamicTypeSize(...Self.lineCeiling).accessibilityAddTraits(.isHeader)
        } else if let name {
            HStack(spacing: Spacing.sm) {
                if !souls.isEmpty { faces }
                // The hand's last letter runs past its width: the spaces give it room.
                Text(verbatim: " \(name) ")
                    .spineType(SpineType.Style(size: 22, weight: 600, scaling: .text(.title2), face: .caveat))
                    .foregroundStyle(Color.pebbles.onSurface)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .accessibilityLabel(Text(verbatim: name))
            }
        } else {
            Color.clear.accessibilityElement().accessibilityLabel(Text(untitled))
        }
    }

    /// Three at most: the name needs the room.
    private var faces: some View {
        HStack(spacing: -8) {
            ForEach(souls.prefix(3)) { soul in
                FaceMark(shape: .person, tone: .open, side: 30) { ink, size in
                    let side = size * 1.25
                    GlyphThumbnail(
                        strokes: soul.glyph.strokes.map {
                            GlyphStroke(d: $0.d, width: max($0.width, 1.4 * 200 / side))
                        },
                        side: side, strokeColor: ink)
                }
            }
        }
    }
}

private struct BarIcon: ViewModifier {
    let color: Color

    func body(content: Content) -> some View {
        content
            .font(.body.weight(.medium))
            .foregroundStyle(color)
            .dynamicTypeSize(.large)
            .frame(width: 44, height: 44)
            .contentShape(Circle())
    }
}

/// The quiet button beside the main one.
struct SentenceQuietButtonStyle: ButtonStyle {
    var isRound = false
    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.dynamicTypeSize) private var typeSize
    @ScaledMetric(relativeTo: .body) private var height: CGFloat = 52

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .pebblesFont(.headline)
            .foregroundStyle(isEnabled ? Color.pebbles.onPrimaryContainer : Color.pebbles.onSurface.opacity(0.38))
            .padding(.horizontal, isRound ? 0 : Spacing.lg)
            .frame(minWidth: isRound ? height : 104, minHeight: height)
            .frame(maxWidth: !isRound && typeSize.isAccessibilitySize ? .infinity : nil)
            .background(Capsule().fill(
                isEnabled ? Color.pebbles.primaryContainer : Color.pebbles.onSurface.opacity(0.12)))
            .opacity(configuration.isPressed ? 0.85 : 1)
    }
}
