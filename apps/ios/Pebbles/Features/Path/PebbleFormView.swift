import SwiftUI

/// Edit pebble's page (spec F24): the sentence written out, then its collection. Holds no answer and
/// knows nothing of the save. The moment's fields edit in `EditMomentSheet`.
struct PebbleFormView: View {
    let draft: CompleteDraft
    let collections: [PebbleCollection]
    let failure: SentenceFailure?
    let focus: AccessibilityFocusState<SentenceQuestion?>.Binding
    let onOpen: (SentenceQuestion) -> Void
    let onFile: (UUID?) -> Void
    let onRetry: () -> Void

    var body: some View {
        List {
            Section {
                WrittenSentence(draft: draft, focus: focus, onOpen: onOpen)
                    .pebblesListRow(position: .only)
            } header: {
                Text("Mood").pebblesSectionHeader()
            }

            Section {
                Picker("Collection", selection: Binding(get: { draft.collectionId }, set: onFile)) {
                    Text("None").tag(UUID?.none)
                    ForEach(collections) { collection in
                        Text(collection.name).tag(UUID?.some(collection.id))
                    }
                }
                .pickerStyle(.menu)
                .pebblesListRow(position: .only)
            } header: {
                Text("Optional").pebblesSectionHeader()
            }
        }
        .pebblesList()
        // Never under the fold: a save that failed is seen from anywhere in the list.
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if let failure {
                KeptNotice(text: failure.message, action: failure.canRetry ? "Retry" : nil, onAction: onRetry)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, Spacing.lg)
                    .padding(.top, Spacing.md)
                    .background(Color.pebbles.surface)
            }
        }
    }
}
