import SwiftUI

/// The flow's top bar: back chevron, progress dots, close.
///
/// Minimal by design (D2) — picking is the advance, so there is no Next button
/// competing with the dots, and "Save as draft" lives in the close
/// confirmation rather than taking permanent residence here (D9).
struct RecordFlowChrome: View {
    let dotCount: Int
    /// 0-based; nil on an uncounted step.
    let dotIndex: Int?
    let canGoBack: Bool
    let onBack: () -> Void
    let onClose: () -> Void

    var body: some View {
        HStack {
            Button(action: onBack) {
                Image(systemName: "chevron.left")
                    .font(.body.weight(.medium))
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .opacity(canGoBack ? 1 : 0)
            .disabled(!canGoBack)
            .accessibilityLabel("Back")
            .accessibilityHidden(!canGoBack)

            Spacer()

            dots

            Spacer()

            Button(action: onClose) {
                Image(systemName: "xmark")
                    .font(.body.weight(.medium))
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close")
        }
        .padding(.horizontal, Spacing.sm)
    }

    /// One element to VoiceOver, not ten: "Step 4 of 10" is the useful reading,
    /// and ten unlabeled dots is not.
    private var dots: some View {
        HStack(spacing: Spacing.xs + 2) {
            ForEach(0..<dotCount, id: \.self) { index in
                Circle()
                    .fill(fill(for: index))
                    .frame(width: 6, height: 6)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(stepAnnouncement)
        // The success step has no dots: nothing to announce, least of all "Done".
        .accessibilityHidden(dotCount == 0)
    }

    private func fill(for index: Int) -> Color {
        index <= (dotIndex ?? -1) ? Color.pebbles.primary : Color.pebbles.outlineVariant
    }

    private var stepAnnouncement: Text {
        guard let dotIndex else { return Text("Done") }
        return Text("Step \(dotIndex + 1) of \(dotCount)")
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

