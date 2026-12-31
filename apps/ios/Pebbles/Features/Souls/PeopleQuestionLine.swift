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

struct PeopleQuestionError: View {
    let text: String

    var body: some View {
        Text(verbatim: text)
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.error)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - Under who was there, on both pages of a moment

/// "Show this moment to Tom too?", or what became of it, under the row that says
/// who was there.
struct ShowToOneMoreLine {
    let question: ShowProposal?
    let pending: PendingShares.Pending?
    /// Someone is no longer a connection.
    let note: String?
    let problem: String?
    let isSending: Bool
    let isChecking: Bool
    /// The page is doing something else.
    let isDisabled: Bool
    let onShow: (ShowProposal) -> Void
    let onNo: (ShowProposal) -> Void
    let onRetry: () -> Void
    let onCheck: () -> Void

    @MainActor
    init(_ model: ShowToOneMore, question: ShowProposal?, isChecking: Bool, isDisabled: Bool = false,
         onShow: @escaping (ShowProposal) -> Void, onRetry: @escaping () -> Void, onCheck: @escaping () -> Void) {
        self.question = question
        pending = model.pending
        note = model.note
        problem = model.problem
        isSending = model.isRunning
        self.isChecking = isChecking
        self.isDisabled = isDisabled
        self.onShow = onShow
        onNo = model.decline
        self.onRetry = onRetry
        self.onCheck = onCheck
    }

    var isEmpty: Bool { question == nil && pending == nil && note == nil && problem == nil }
}

struct ShowToOneMoreView: View {
    let line: ShowToOneMoreLine

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.md) {
            if let pending = line.pending {
                let isRefused = pending.failure == .refused
                KeptNotice(text: pending.message, action: isRefused ? "Retry" : "Check again",
                           isRunning: line.isSending || line.isChecking,
                           onAction: isRefused ? line.onRetry : line.onCheck)
            }
            if let note = line.note { KeptNotice(text: note, isError: false) }
            if let question = line.question {
                PeopleQuestionLine(
                    question: String(localized: "Show this moment to \(question.name) too?"), yes: "Show",
                    isSending: line.isSending, error: line.problem,
                    onYes: { line.onShow(question) }, onNo: { line.onNo(question) }, drawing: {
                        PersonFace(connection: question.connection, tone: .open, side: 46)
                    })
                    .id(question)
            } else if let problem = line.problem {
                PeopleQuestionError(text: problem)
            }
        }
        .disabled(line.isDisabled)
        .padding(.horizontal, CardLayout.footerPaddingH)
        .padding(.bottom, CardLayout.footerPaddingV)
    }
}

// MARK: - Under the chooser

/// "Is Inès also your connection?", or the link just made and its Undo.
struct SoulLinkQuestionLine: View {
    let linking: SoulLinking
    let staged: [SoulWithGlyph]

    var body: some View {
        let question = linking.question(staged: staged.map(\.id))
        let failure = linking.failure.flatMap { failed in staged.contains { $0.id == failed.soulId } ? failed : nil }
        if let question {
            PeopleQuestionLine(
                question: String(localized: "Is \(question.name) also your connection?"),
                detail: String(localized: "One of your connections has the same name."), yes: "Yes, link",
                isSending: linking.isSaving, error: failure?.soulId == question.soulId ? failure?.message : nil,
                onYes: { Task { await linking.link(question) } }, onNo: { linking.decline(question) }, drawing: {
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
