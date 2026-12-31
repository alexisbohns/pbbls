import SwiftUI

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
