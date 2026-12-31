import SwiftUI

/// Everyone the person is connected with, any number of them picked. Opened by
/// "Other" and by a stack; a tap is a pick at once, as on the row.
struct PeopleFacesSheet: View {
    let choice: AudienceChoice

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            content
                .pebblesToolbarTitle("Some people")
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        PebbleToolbarButton("Done") { dismiss() }
                    }
                }
                .pebblesScreen()
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.pebbles.surface)
        .task { if choice.connections == nil { await choice.loadPeople() } }
    }

    @ViewBuilder
    private var content: some View {
        if let connections = choice.connections {
            ScrollView {
                PeopleFacesList(choice: choice, connections: connections)
                    .padding(.horizontal, Spacing.lg)
                    .padding(.bottom, Spacing.lg)
            }
        } else if choice.peopleFailed {
            ContentUnavailableView {
                Label("Couldn't load connections", systemImage: "person.2.slash")
            } actions: {
                Button("Try again") { Task { await choice.loadPeople() } }
            }
        } else {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

/// The rows, apart from their scroll so a render can draw them.
struct PeopleFacesList: View {
    let choice: AudienceChoice
    let connections: [Connection]

    var body: some View {
        VStack(spacing: Spacing.xs + 3) {
            ForEach(connections) { row($0) }
        }
    }

    private func row(_ connection: Connection) -> some View {
        let isPicked = choice.pick.level == .people && choice.pick.people.contains(connection.id)
        return Button {
            TapHaptics.play(.selection)
            choice.tap(connection.id)
        } label: {
            HStack(spacing: Spacing.md) {
                PersonFace(connection: connection, tone: isPicked ? .lit : .faded, side: 40)
                Text(verbatim: connection.displayName)
                    .pebblesFont(.bodyEmphasized)
                    .foregroundStyle(isPicked ? Color.pebbles.onPrimaryContainer : Color.pebbles.onSurface)
                Spacer(minLength: 0)
                if isPicked {
                    PbblsGlyphView(.checkmark, size: 20, style: AnyShapeStyle(Color.pebbles.onPrimaryContainer))
                }
            }
            .padding(.horizontal, Spacing.md)
            .frame(minHeight: 56)
            .background(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(isPicked ? Color.pebbles.primaryContainer : Color.pebbles.surfaceContainerLow)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isPicked ? .isSelected : [])
    }
}
