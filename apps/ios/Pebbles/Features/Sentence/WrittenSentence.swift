import SwiftUI

/// A pebble's sentence written out (spec F24), each answer a button to its question.
struct WrittenSentence: View {
    let draft: CompleteDraft
    /// Where VoiceOver returns once a question closes.
    let focus: AccessibilityFocusState<SentenceQuestion?>.Binding
    let onOpen: (SentenceQuestion) -> Void

    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(ReferenceDataService.self) private var refs
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let lines = SentenceLines(draft: draft, emotions: Array(palettes.byEmotionId.values), domains: refs.domains,
                                  isDark: scheme == .dark)
        VStack(spacing: 0) {
            ForEach(SentenceQuestion.allCases) { question in
                Button { onOpen(question) } label: {
                    lines.link(question, size: 24)
                        .padding(.vertical, Spacing.xs + 2)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(SentencePressStyle())
                .accessibilityFocused(focus, equals: question)
            }
        }
    }
}
