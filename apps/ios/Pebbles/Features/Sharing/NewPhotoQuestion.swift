import SwiftUI

/// "The photo too?" for a new photo on a shared moment, under who would see it.
struct NewPhotoQuestion: View {
    let answer: PhotoAnswer
    let sharing: MomentSharing
    let connections: [Connection]

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.md) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Who can see it")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                Text(verbatim: sharing.summary(connections: connections))
                    .foregroundStyle(Color.pebbles.onSurface)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .accessibilityElement(children: .combine)
            PhotoTooQuestion(answer: answer)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The question again, once the moment is saved, when it reaches more people than
/// the first one named: the photo stays private until Yes.
struct WiderPhotoQuestion: View {
    let sharing: MomentSharing
    let connections: [Connection]
    let isSending: Bool
    let onAnswer: (Bool) -> Void

    @State private var answer = PhotoAnswer()

    var body: some View {
        List {
            Section {
                NewPhotoQuestion(answer: answer, sharing: sharing, connections: connections)
                    .pebblesListRow(position: .only)
            } header: {
                Text("Photo").pebblesSectionHeader()
            }
        }
        .pebblesList()
        .disabled(isSending)
        // Nothing is picked in advance, whatever the usual answer.
        .task { await answer.load { nil } }
        .onChange(of: answer.picked) { _, picked in
            if let picked { onAnswer(picked) }
        }
    }
}
