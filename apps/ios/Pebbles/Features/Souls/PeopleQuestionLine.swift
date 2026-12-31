import SwiftUI

/// A question about someone just noted, with its two answers: "Show this moment
/// to Tom too?" (F15) and "Is Inès also your connection?" (F16). One at a time;
/// the caller gives each its own identity, `.id(question)`.
struct PeopleQuestionLine<Drawing: View>: View {
    let question: String
    var detail: String?
    let yes: LocalizedStringResource
    /// The answer is being sent.
    var isSending = false
    /// Why the last Yes failed.
    var error: String?
    let onYes: () -> Void
    let onNo: () -> Void
    @ViewBuilder let drawing: () -> Drawing

    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var shown: AskedAt?

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.md) {
            HStack(spacing: Spacing.md) {
                // The words need the whole width there.
                if !typeSize.isAccessibilitySize { drawing().accessibilityHidden(true) }
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: question)
                        .pebblesFont(.bodyEmphasized)
                        .foregroundStyle(Color.pebbles.onSurface)
                    if let detail {
                        Text(verbatim: detail)
                            .pebblesFont(.subhead)
                            .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .combine)
            }
            answers
            if let error { PeopleQuestionError(text: error) }
        }
        .onAppear {
            guard shown == nil else { return }
            shown = AskedAt()
            AccessibilityNotification.Announcement(question).post()
        }
    }

    private var answers: some View {
        HStack(spacing: Spacing.sm) {
            Button { answer(onYes) } label: {
                Text(yes)
                    .opacity(isSending ? 0 : 1)
                    .overlay { if isSending { ProgressView() } }
            }
            .buttonStyle(PebblesTonalButtonStyle())
            // The wheel replaces the words: VoiceOver keeps them.
            .accessibilityLabel(Text(yes))
            Button { answer(onNo) } label: {
                Text("No")
                    .pebblesFont(.buttonLabel)
                    .foregroundStyle(Color.pebbles.primary)
                    .fixedSize()
                    .padding(.horizontal, typeSize.isAccessibilitySize ? Spacing.md : Spacing.xl)
                    .frame(minHeight: 48)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .disabled(isSending)
    }

    private func answer(_ action: () -> Void) {
        guard shown?.accepts(.now) == true else { return }
        action()
    }
}

/// When a question came up. The second of two quick taps on the one before lands
/// where this one's buttons are now: it answers nothing.
struct AskedAt {
    static let pause: TimeInterval = 0.5
    var at = Date.now

    func accepts(_ tap: Date) -> Bool { tap.timeIntervalSince(at) >= Self.pause }
}
