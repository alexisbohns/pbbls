import SwiftUI

/// Several photos at once (F6): the board, naming, the summary, in the cover
/// that keeps a moment. Its rules are `BatchModel`'s.
struct BatchFlowView: View {
    let model: BatchModel
    /// Back from the board, before anything is kept.
    let onBack: () -> Void
    /// Left, and where to.
    let onExit: (BatchModel.Exit) -> Void

    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        page
            .background(Color.pebbles.surface)
            .pebblesScreen()
            .task { await model.read() }
            .onChange(of: scenePhase) { _, phase in
                // It may not come back.
                if phase != .active { model.validate() }
            }
            // Whatever takes the page away. Signing out takes the text on screen with it.
            .onDisappear { model.close() }
            .alert("Some photos are still on their way", isPresented: asking(.photos)) {
                Button("Leave", role: .destructive) { leaveAnyway(.photos) }
                Button("Stay", role: .cancel) { model.stay(.photos) }
            } message: {
                Text("Those already kept stay kept. The others may not make it.")
            }
            .alert("What you wrote on \(max(model.unsavedCount, 1)) moments isn’t saved.",
                   isPresented: asking(.texts)) {
                Button("Leave", role: .destructive) { leaveAnyway(.texts) }
                Button("Stay", role: .cancel) { model.stay(.texts) }
            }
    }

    @ViewBuilder
    private var page: some View {
        switch model.phase {
        case .board, .keeping:
            BatchReviewPage(model: model) {
                if model.phase == .board { onBack() } else { leave(to: nil) }
            }
        case .naming:
            if let naming = model.naming { BatchNamingPage(model: model, naming: naming) }
        case .summary:
            BatchSummaryPage(model: model, onLeave: leave)
        }
    }

    private func asking(_ question: BatchModel.Question) -> Binding<Bool> {
        Binding(get: { model.question == question }, set: { if !$0 { model.stay(question) } })
    }

    private func leave(to momentId: UUID?) {
        Task { if let exit = await model.leave(to: momentId) { onExit(exit) } }
    }

    private func leaveAnyway(_ question: BatchModel.Question) {
        Task { if let exit = await model.leaveAnyway(question) { onExit(exit) } }
    }
}
