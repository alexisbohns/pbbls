import SwiftUI

/// The picker as a sheet (souls spec S5): `.medium` + `.large` from a kept
/// moment, where at half height the tiles answer the usual case and the list
/// peeks underneath. Done hands the
/// selection over and waits; dragging the sheet down keeps the previous one.
struct SoulChooserSheet: View {
    let title: LocalizedStringResource
    let currentSelection: [UUID]
    /// Record flow: "Skip" with nothing chosen. A kept moment: "Done".
    let allowsSkip: Bool
    let detents: Set<PresentationDetent>
    /// The host is writing the choice: nothing can be touched or closed.
    var isConfirming = false
    /// Why the last Done failed; the button then offers to try again.
    var confirmError: String?
    /// People who no longer exist: they leave the choice.
    var gone: Set<UUID> = []
    /// Asks whether someone picked is also a connection (F16); nil asks nothing.
    var linking: SoulLinking?
    /// True closes the sheet; false keeps it open, with its choice.
    let onConfirm: ([UUID]) async -> Bool

    @Environment(ReferenceDataService.self) private var refs
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var model: SoulChooserModel?

    var body: some View {
        Group {
            if let model {
                SoulChooser(model: model, title: title, onConfirm: {
                    Task { if await onConfirm(model.selection) { dismiss() } }
                }, isConfirming: isConfirming, confirmError: confirmError, linking: linking)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(Color.pebbles.surface)
        // At half height the largest types leave no room for a question and Done.
        .presentationDetents(typeSize.isAccessibilitySize ? [.large] : detents)
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.pebbles.surface)
        .interactiveDismissDisabled(isConfirming || linking?.isSaving == true)
        .onChange(of: gone) { _, gone in model?.drop(gone) }
        .task {
            if model == nil {
                model = SoulChooserModel(mode: .pick(allowsSkip: allowsSkip), souls: refs.souls,
                                         selection: currentSelection)
            }
        }
    }
}
