import SwiftUI

/// The last page of a pebble: ✕ alone.
struct RecordFlowChrome: View {
    let onClose: () -> Void

    var body: some View {
        Button(action: onClose) {
            Image(systemName: "xmark")
                .font(.body.weight(.medium))
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .frame(width: 44, height: 44)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Close")
        .frame(maxWidth: .infinity, alignment: .trailing)
        .padding(.horizontal, Spacing.sm)
    }
}

/// The bar of the pages that keep a moment: one round button, and the page's
/// title in the middle. No dots: there are no steps to count.
struct RecordPageBar: View {
    enum Leading { case back, close }

    let title: LocalizedStringResource
    let leading: Leading
    let action: () -> Void

    var body: some View {
        HStack(spacing: Spacing.sm) {
            Button(action: action) {
                Image(systemName: leading == .back ? "chevron.left" : "xmark")
                    .font(.body.weight(.medium))
                    .foregroundStyle(Color.pebbles.onSurface)
                    .dynamicTypeSize(.large)
                    .frame(width: 44, height: 44)
                    .background(Circle().fill(Color.pebbles.surfaceContainerLowest))
                    .shadow(color: Color.pebbles.scrim.opacity(0.1), radius: 3, y: 1)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(leading == .back ? Text("Back") : Text("Close"))
            Text(title)
                .pebblesFont(.buttonLabel)
                .foregroundStyle(Color.pebbles.onSurface)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity)
                .accessibilityAddTraits(.isHeader)
            Color.clear.frame(width: 44, height: 1)
        }
        .padding(.horizontal, Spacing.lg)
        .padding(.vertical, Spacing.xs + 2)
    }
}
