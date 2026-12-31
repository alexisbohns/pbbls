import SwiftUI

/// "Is Inès also your connection?", or the link just made and its Undo.
struct SoulLinkQuestionLine: View {
    let linking: SoulLinking
    let staged: [SoulWithGlyph]

    var body: some View {
        let ids = staged.map(\.id)
        let question = linking.question(staged: ids)
        let failure = linking.shownFailure(staged: ids)
        if let question {
            PeopleQuestionLine(
                question: String(localized: "Is \(question.name) also your connection?"),
                detail: String(localized: "One of your connections has the same name."), yes: "Yes, link",
                isSending: linking.isSaving, error: failure?.soulId == question.soulId ? failure?.message : nil,
                onYes: { Task { await linking.link(question) } }, onNo: { Task { await linking.decline(question) } }, drawing: {
                    drawing(staged.first { $0.id == question.soulId })
                })
                .id(question.soulId)
        } else if let made = linking.made {
            SoulLinkMadeLine(name: made.connection.displayName, isSaving: linking.isSaving) {
                Task { await linking.undo() }
            }
        }
        // Alone when there is no longer a question to say it under.
        if let failure, failure.soulId != question?.soulId { PeopleQuestionError(text: failure.message) }
    }

    @ViewBuilder
    private func drawing(_ soul: SoulWithGlyph?) -> some View {
        if let soul {
            GlyphThumbnail(strokes: soul.glyph.strokes, side: 34, strokeColor: Color.pebbles.onPrimaryContainer)
                .frame(width: 46, height: 46)
                .background(RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(Color.pebbles.primaryContainer))
        }
    }
}

/// "Connection: Inès Moreau", and Undo.
private struct SoulLinkMadeLine: View {
    let name: String
    let isSaving: Bool
    let onUndo: () -> Void

    var body: some View {
        HStack(spacing: Spacing.sm) {
            PbblsGlyphView(.link, .row, style: AnyShapeStyle(Color.pebbles.primary)).accessibilityHidden(true)
            Text("Connection: \(Text(verbatim: name).bold())")
                .pebblesFont(.subhead)
                .foregroundStyle(Color.pebbles.onSurface)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button(action: onUndo) {
                Text("soul.link.undo")
                    .pebblesFont(.subheadEmphasized)
                    .opacity(isSaving ? 0 : 1)
                    .overlay { if isSaving { ProgressView() } }
                    .foregroundStyle(Color.pebbles.primary)
                    .padding(.horizontal, Spacing.sm)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(isSaving)
            .accessibilityLabel(Text("Undo the link with \(name)"))
        }
    }
}
